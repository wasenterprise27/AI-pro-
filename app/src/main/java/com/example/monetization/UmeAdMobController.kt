package com.example.monetization

import android.app.Activity
import android.content.Context
import android.util.Log
import com.example.data.admob.AdMobManager
import com.example.data.auth.AuthManager
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.gms.ads.rewarded.ServerSideVerificationOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Coordinates Google AdMob Banner, Interstitial, Rewarded, and Native ads
 * under UME 1.0 policies:
 * - Honors server-configured unit IDs with automatic fallback to official Google Test Ad Unit IDs.
 * - Never rewards users for ad clicks or unverified fallback playback.
 * - Enforces ad frequency caps, cooldowns, and Pro/Business ad reduction/removal.
 * - Reports impressions, load errors, and verified completions to Cloud Functions.
 */
object UmeAdMobController {
    private const val TAG = "UmeAdMobController"
    private val scope = CoroutineScope(Dispatchers.IO)

    private var cachedRewardedAd: RewardedAd? = null
    private var cachedInterstitialAd: InterstitialAd? = null
    private var lastInterstitialShownAtMs: Long = 0L
    private var generationEventsSinceAd: Int = 0

    private val _isRewardedReady = MutableStateFlow(false)
    val isRewardedReady: StateFlow<Boolean> = _isRewardedReady.asStateFlow()

    private val _lastAdError = MutableStateFlow<String?>(null)
    val lastAdError: StateFlow<String?> = _lastAdError.asStateFlow()

    fun resolveBannerUnitId(config: UmeMonetizationConfig): String {
        if (config.adTestModeEnabled || config.bannerAdUnitId.isBlank()) {
            return AdMobManager.TEST_BANNER_AD_UNIT_ID
        }
        return config.bannerAdUnitId.trim()
    }

    fun resolveInterstitialUnitId(config: UmeMonetizationConfig): String {
        if (config.adTestModeEnabled || config.interstitialAdUnitId.isBlank()) {
            return AdMobManager.TEST_INTERSTITIAL_AD_UNIT_ID
        }
        return config.interstitialAdUnitId.trim()
    }

    fun resolveRewardedUnitId(config: UmeMonetizationConfig): String {
        if (config.adTestModeEnabled || config.rewardedAdUnitId.isBlank()) {
            return AdMobManager.TEST_REWARDED_AD_UNIT_ID
        }
        return config.rewardedAdUnitId.trim()
    }

    fun resolveNativeUnitId(config: UmeMonetizationConfig): String {
        if (config.adTestModeEnabled || config.nativeAdUnitId.isBlank()) {
            return AdMobManager.TEST_NATIVE_AD_UNIT_ID
        }
        return config.nativeAdUnitId.trim()
    }

    fun shouldShowAdsForTier(tier: UmePlanTier, config: UmeMonetizationConfig): Boolean {
        if (!config.monetizationEnabled) return false
        return when (tier) {
            UmePlanTier.PREMIUM, UmePlanTier.BUSINESS -> !config.adsRemovedForBusiness
            UmePlanTier.STANDARD, UmePlanTier.PRO -> !config.adsReducedForPro
            UmePlanTier.BASIC, UmePlanTier.FREE -> true
        }
    }

    fun canShowInterstitialNow(
        tier: UmePlanTier,
        config: UmeMonetizationConfig,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!shouldShowAdsForTier(tier, config)) return false
        val cooldownMs = config.interstitialCooldownSeconds.coerceAtLeast(15) * 1000L
        return (nowMs - lastInterstitialShownAtMs) >= cooldownMs
    }

    fun applyConfigToAdMobManager(config: UmeMonetizationConfig) {
        AdMobManager.setTestMode(config.adTestModeEnabled)
        AdMobManager.updateCustomIds(
            appId = config.admobAppId.ifBlank { AdMobManager.LIVE_APP_ID },
            bannerId = config.bannerAdUnitId.ifBlank { null },
            interstitialId = config.interstitialAdUnitId.ifBlank { null },
            rewardedId = config.rewardedAdUnitId.ifBlank { null },
            nativeId = config.nativeAdUnitId.ifBlank { null }
        )
    }

    fun preloadRewardedAd(context: Context, config: UmeMonetizationConfig) {
        if (!config.monetizationEnabled) return
        val unitId = resolveRewardedUnitId(config)
        val appContext = context.applicationContext
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (cachedRewardedAd != null) return@post
            try {
                RewardedAd.load(
                    appContext,
                    unitId,
                    AdRequest.Builder().build(),
                    object : RewardedAdLoadCallback() {
                        override fun onAdLoaded(ad: RewardedAd) {
                            cachedRewardedAd = ad
                            _isRewardedReady.value = true
                            _lastAdError.value = null
                        }

                        override fun onAdFailedToLoad(loadError: LoadAdError) {
                            cachedRewardedAd = null
                            _isRewardedReady.value = false
                            _lastAdError.value = "Rewarded ad unavailable (${loadError.message})"
                            scope.launch {
                                UmeBackendRepository.recordAdEvent(
                                    adFormat = "REWARDED",
                                    adUnitId = unitId,
                                    eventType = "LOAD_ERROR",
                                    errorCode = loadError.code,
                                    errorMessage = loadError.message
                                )
                            }
                        }
                    }
                )
            } catch (e: Exception) {
                Log.w(TAG, "Rewarded preload exception: ${e.message}")
            }
        }
    }

    fun preloadInterstitial(context: Context, config: UmeMonetizationConfig, tier: UmePlanTier) {
        if (!shouldShowAdsForTier(tier, config)) return
        val unitId = resolveInterstitialUnitId(config)
        val appContext = context.applicationContext
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (cachedInterstitialAd != null) return@post
            try {
                InterstitialAd.load(
                    appContext,
                    unitId,
                    AdRequest.Builder().build(),
                    object : InterstitialAdLoadCallback() {
                        override fun onAdLoaded(ad: InterstitialAd) {
                            cachedInterstitialAd = ad
                        }

                        override fun onAdFailedToLoad(loadError: LoadAdError) {
                            cachedInterstitialAd = null
                            scope.launch {
                                UmeBackendRepository.recordAdEvent(
                                    adFormat = "INTERSTITIAL",
                                    adUnitId = unitId,
                                    eventType = "LOAD_ERROR",
                                    errorCode = loadError.code,
                                    errorMessage = loadError.message
                                )
                            }
                        }
                    }
                )
            } catch (e: Exception) {
                Log.w(TAG, "Interstitial preload exception: ${e.message}")
            }
        }
    }

    fun maybeShowGenerationInterstitial(
        activity: Activity,
        tier: UmePlanTier,
        config: UmeMonetizationConfig
    ) {
        if (!shouldShowAdsForTier(tier, config)) return
        generationEventsSinceAd++
        if (generationEventsSinceAd < config.interstitialEveryNGenerations.coerceAtLeast(1)) return
        val nowMs = System.currentTimeMillis()
        if (!canShowInterstitialNow(tier, config, nowMs)) return

        val ad = cachedInterstitialAd
        val unitId = resolveInterstitialUnitId(config)
        if (ad == null) {
            preloadInterstitial(activity, config, tier)
            return
        }

        generationEventsSinceAd = 0
        lastInterstitialShownAtMs = nowMs
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                cachedInterstitialAd = null
                preloadInterstitial(activity, config, tier)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                cachedInterstitialAd = null
                preloadInterstitial(activity, config, tier)
            }

            override fun onAdShowedFullScreenContent() {
                scope.launch {
                    UmeBackendRepository.recordAdEvent(
                        adFormat = "INTERSTITIAL",
                        adUnitId = unitId,
                        eventType = "IMPRESSION",
                        estimatedRevenueUsd = 0.005
                    )
                }
            }
        }
        ad.show(activity)
    }

    /**
     * Launches a server-verified Rewarded Video Ad:
     * 1. Issues a single-use nonce from Cloud Functions.
     * 2. Attaches Google AdMob ServerSideVerificationOptions (userId + nonce customData).
     * 3. Credits wallet ONLY inside `onUserEarnedReward` after video completion.
     */
    fun showVerifiedRewardedAd(
        activity: Activity,
        config: UmeMonetizationConfig,
        onSuccess: (UmeWallet, Int) -> Unit,
        onFailure: (String) -> Unit
    ) {
        showVerifiedRewardedAdWithNonce(
            activity = activity,
            config = config,
            onSuccess = { _, _, wallet, rewardAmount -> onSuccess(wallet, rewardAmount) },
            onFailure = onFailure
        )
    }

    /**
     * Variant returning verified (nonce, adUnitId, wallet, rewardAmount) so callers such as
     * Artist Music Rewarded-Ad Downloads can claim single-use server download entitlements.
     */
    fun showVerifiedRewardedAdWithNonce(
        activity: Activity,
        config: UmeMonetizationConfig,
        onSuccess: (nonce: String, adUnitId: String, wallet: UmeWallet, rewardAmount: Int) -> Unit,
        onFailure: (String) -> Unit
    ) {
        if (!config.monetizationEnabled) {
            onFailure("Rewarded ads are currently paused by the administrator.")
            return
        }

        val ad = cachedRewardedAd
        val unitId = resolveRewardedUnitId(config)
        if (ad == null) {
            preloadRewardedAd(activity, config)
            onFailure("Rewarded video is still loading. Please try again in a few seconds (no reward without completed playback).")
            return
        }

        scope.launch {
            val nonceRes = UmeBackendRepository.issueRewardNonce(unitId)
            when (nonceRes) {
                is UmeApiResult.Error -> {
                    activity.runOnUiThread {
                        onFailure(nonceRes.message)
                    }
                }
                is UmeApiResult.Success -> {
                    val (nonce, _) = nonceRes.data
                    val uid = AuthManager.currentUser.value?.uid ?: ""
                    activity.runOnUiThread {
                        try {
                            if (uid.isNotBlank()) {
                                val ssvOptions = ServerSideVerificationOptions.Builder()
                                    .setUserId(uid)
                                    .setCustomData(nonce)
                                    .build()
                                ad.setServerSideVerificationOptions(ssvOptions)
                            }

                            var rewardCompleted = false
                            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                                override fun onAdDismissedFullScreenContent() {
                                    cachedRewardedAd = null
                                    _isRewardedReady.value = false
                                    preloadRewardedAd(activity, config)
                                    if (!rewardCompleted) {
                                        onFailure("Video closed before completion. Watch the full ad to earn rewards.")
                                    }
                                }

                                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                                    cachedRewardedAd = null
                                    _isRewardedReady.value = false
                                    preloadRewardedAd(activity, config)
                                    onFailure("Ad playback failed: ${adError.message}")
                                }

                                override fun onAdClicked() {
                                    scope.launch {
                                        UmeBackendRepository.recordAdEvent(
                                            adFormat = "REWARDED",
                                            adUnitId = unitId,
                                            eventType = "CLICK",
                                            estimatedRevenueUsd = 0.0
                                        )
                                    }
                                }
                            }

                            ad.show(activity) {
                                rewardCompleted = true
                                scope.launch {
                                    when (
                                        val verifyRes = UmeBackendRepository.verifyAndCreditRewardedAd(
                                            nonce = nonce,
                                            adUnitId = unitId,
                                            adPlaybackCompleted = true,
                                            estimatedRevenueUsd = 0.012
                                        )
                                    ) {
                                        is UmeApiResult.Success -> {
                                            val (wallet, rewardTx) = verifyRes.data
                                            activity.runOnUiThread {
                                                onSuccess(nonce, unitId, wallet, rewardTx.rewardAmount)
                                            }
                                        }
                                        is UmeApiResult.Error -> {
                                            if (verifyRes.code == 409) {
                                                val ssvCheck = UmeBackendRepository.verifyNonceWasCreditedBySsv(nonce)
                                                val ssvPair = (ssvCheck as? UmeApiResult.Success)?.data
                                                if (ssvPair != null) {
                                                    activity.runOnUiThread {
                                                        onSuccess(nonce, unitId, ssvPair.first, ssvPair.second.rewardAmount)
                                                    }
                                                } else {
                                                    activity.runOnUiThread {
                                                        onFailure("Reward verification failed: ${verifyRes.message}")
                                                    }
                                                }
                                            } else {
                                                activity.runOnUiThread {
                                                    onFailure("Reward verification failed: ${verifyRes.message}")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            cachedRewardedAd = null
                            _isRewardedReady.value = false
                            onFailure("Unable to show rewarded ad: ${e.message}")
                        }
                    }
                }
            }
        }
    }
}
