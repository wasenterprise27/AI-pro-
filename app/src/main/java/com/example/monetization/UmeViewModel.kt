package com.example.monetization

import android.app.Activity
import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.auth.AuthManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class UmeViewModel(application: Application) : AndroidViewModel(application) {
    private val _wallet = MutableStateFlow(UmeWallet())
    val wallet: StateFlow<UmeWallet> = _wallet.asStateFlow()

    private val _subscription = MutableStateFlow(UmeSubscription())
    val subscription: StateFlow<UmeSubscription> = _subscription.asStateFlow()

    private val _transactions = MutableStateFlow<List<UmeWalletTransaction>>(emptyList())
    val transactions: StateFlow<List<UmeWalletTransaction>> = _transactions.asStateFlow()

    private val _rewards = MutableStateFlow<List<UmeRewardTransaction>>(emptyList())
    val rewards: StateFlow<List<UmeRewardTransaction>> = _rewards.asStateFlow()

    private val _purchases = MutableStateFlow<List<UmePurchaseTransaction>>(emptyList())
    val purchases: StateFlow<List<UmePurchaseTransaction>> = _purchases.asStateFlow()

    private val _config = MutableStateFlow(UmeMonetizationConfig())
    val config: StateFlow<UmeMonetizationConfig> = _config.asStateFlow()

    private val _dashboard = MutableStateFlow(UmeRevenueDashboardData())
    val dashboard: StateFlow<UmeRevenueDashboardData> = _dashboard.asStateFlow()

    private val _selectedPeriod = MutableStateFlow(UmeReportPeriod.DAILY)
    val selectedPeriod: StateFlow<UmeReportPeriod> = _selectedPeriod.asStateFlow()

    private val _affiliateCampaigns = MutableStateFlow<List<UmeAffiliateCampaign>>(emptyList())
    val affiliateCampaigns: StateFlow<List<UmeAffiliateCampaign>> = _affiliateCampaigns.asStateFlow()

    private val _adminOverview = MutableStateFlow<UmeAdminOverview?>(null)
    val adminOverview: StateFlow<UmeAdminOverview?> = _adminOverview.asStateFlow()

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _dailyUsed = MutableStateFlow(0)
    val dailyUsed: StateFlow<Int> = _dailyUsed.asStateFlow()

    private val _dailyLimit = MutableStateFlow(10)
    val dailyLimit: StateFlow<Int> = _dailyLimit.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        UmeBillingService.initialize(application, _config.value)
        refreshAll(application)
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun selectPeriod(period: UmeReportPeriod) {
        _selectedPeriod.value = period
        viewModelScope.launch {
            when (val res = UmeBackendRepository.fetchRevenueDashboard(period)) {
                is UmeApiResult.Success -> _dashboard.value = res.data
                is UmeApiResult.Error -> _statusMessage.value = res.message
            }
        }
    }

    fun syncSubscriptionNow(context: Context = getApplication()) {
        viewModelScope.launch {
            _isLoading.value = true
            when (val syncRes = UmeBackendRepository.syncSubscriptionStatus()) {
                is UmeApiResult.Success -> {
                    val (sub, wallet, limit) = syncRes.data
                    _subscription.value = sub
                    _wallet.value = wallet
                    _dailyLimit.value = limit
                    AuthManager.applyServerMonetizationSnapshot(
                        availableCredits = wallet.availableCredits,
                        planTier = sub.effectivePlanTier().displayName
                    )
                    _statusMessage.value = "Subscription synced: ${sub.effectivePlanTier().displayName} (${sub.status})."
                }
                is UmeApiResult.Error -> {
                    _statusMessage.value = syncRes.message
                }
            }
            _isLoading.value = false
        }
    }

    fun refreshWalletAndHistory(filter: String = "ALL") {
        viewModelScope.launch {
            when (val balRes = UmeBackendRepository.getWalletBalance()) {
                is UmeApiResult.Success -> {
                    val data = balRes.data
                    _wallet.value = data.wallet
                    _subscription.value = data.subscription
                    _dailyUsed.value = data.dailyUsed
                    _dailyLimit.value = data.dailyLimit
                    AuthManager.applyServerMonetizationSnapshot(
                        availableCredits = data.wallet.availableCredits,
                        planTier = data.subscription.effectivePlanTier().displayName
                    )
                }
                is UmeApiResult.Error -> Unit
            }
            when (val histRes = UmeBackendRepository.getTransactionHistory(filter = filter, limit = 50)) {
                is UmeApiResult.Success -> {
                    val hist = histRes.data
                    _wallet.value = hist.wallet
                    _transactions.value = hist.transactions
                    _rewards.value = hist.rewards
                    _purchases.value = hist.purchases
                }
                is UmeApiResult.Error -> Unit
            }
        }
    }

    fun refreshAll(context: Context = getApplication(), preserveStatusMessage: Boolean = false) {
        viewModelScope.launch {
            _isLoading.value = true
            when (val stateRes = UmeBackendRepository.fetchUserState()) {
                is UmeApiResult.Success -> {
                    val data = stateRes.data
                    var resolvedSub = data.subscription
                    var resolvedWallet = data.wallet
                    var resolvedLimit = data.dailyLimit

                    // Cross-device expiry/hold/refund check on active/non-lifetime subscriptions
                    if (data.subscription.planTier != UmePlanTier.FREE &&
                        data.subscription.billingCycle != UmeBillingCycle.LIFETIME
                    ) {
                        when (val synced = UmeBackendRepository.syncSubscriptionStatus()) {
                            is UmeApiResult.Success -> {
                                resolvedSub = synced.data.first
                                resolvedWallet = synced.data.second
                                resolvedLimit = synced.data.third
                            }
                            is UmeApiResult.Error -> Unit
                        }
                    }

                    _wallet.value = resolvedWallet
                    _subscription.value = resolvedSub
                    _transactions.value = data.transactions
                    _rewards.value = data.rewards
                    _purchases.value = data.purchases
                    _config.value = data.config
                    _isAdmin.value = data.isAdmin
                    _dailyUsed.value = data.dailyUsed
                    _dailyLimit.value = resolvedLimit
                    if (!preserveStatusMessage) {
                        _statusMessage.value = null
                    }

                    val effectiveTier = resolvedSub.effectivePlanTier()
                    AuthManager.applyServerMonetizationSnapshot(
                        availableCredits = resolvedWallet.availableCredits,
                        planTier = effectiveTier.displayName
                    )

                    UmeAdMobController.applyConfigToAdMobManager(data.config)
                    UmeAdMobController.preloadRewardedAd(context, data.config)
                    UmeAdMobController.preloadInterstitial(context, data.config, effectiveTier)
                    UmeBillingService.updateConfigAndRefresh(context, data.config)
                    if (UmeBillingService.isPlayReady.value && effectiveTier == UmePlanTier.FREE) {
                        UmeBillingService.restoreAndSyncPurchases(silent = true)
                    }

                    if (data.isAdmin) {
                        loadAdminOverview()
                    }

                    when (val dashRes = UmeBackendRepository.fetchRevenueDashboard(_selectedPeriod.value)) {
                        is UmeApiResult.Success -> _dashboard.value = dashRes.data
                        is UmeApiResult.Error -> {
                            _dashboard.value = _dashboard.value.copy(isConnectedToCloud = false)
                        }
                    }

                    when (val affRes = UmeBackendRepository.listAffiliateCampaigns()) {
                        is UmeApiResult.Success -> _affiliateCampaigns.value = affRes.data
                        is UmeApiResult.Error -> Unit
                    }
                }
                is UmeApiResult.Error -> {
                    val user = AuthManager.currentUser.value
                    _wallet.value = UmeWallet(
                        userId = user?.uid ?: "",
                        availableCredits = user?.aiCredits ?: 0
                    )
                    _subscription.value = UmeSubscription(
                        userId = user?.uid ?: "",
                        planTier = UmePlanTier.fromString(user?.planTier)
                    )
                    _dashboard.value = _dashboard.value.copy(isConnectedToCloud = false)
                    _statusMessage.value = stateRes.message
                    UmeAdMobController.preloadRewardedAd(context, _config.value)
                }
            }

            _isLoading.value = false
        }
    }

    fun watchVerifiedRewardedAd(
        activity: Activity,
        onFeedback: ((Boolean, String) -> Unit)? = null
    ) {
        UmeAdMobController.showVerifiedRewardedAd(
            activity = activity,
            config = _config.value,
            onSuccess = { updatedWallet, amount ->
                _wallet.value = updatedWallet
                AuthManager.applyServerMonetizationSnapshot(
                    availableCredits = updatedWallet.availableCredits
                )
                val msg = "Verified +$amount reward credits added to wallet."
                _statusMessage.value = msg
                onFeedback?.invoke(true, msg)
                refreshWalletAndHistory()
                refreshAll(activity, preserveStatusMessage = true)
            },
            onFailure = { errorMsg ->
                _statusMessage.value = errorMsg
                onFeedback?.invoke(false, errorMsg)
            }
        )
    }

    fun createAffiliateCampaign(title: String, productUrl: String, affiliateTag: String) {
        viewModelScope.launch {
            _isLoading.value = true
            when (val res = UmeBackendRepository.createAffiliateCampaign(title, productUrl, affiliateTag)) {
                is UmeApiResult.Success -> {
                    _affiliateCampaigns.value = listOf(res.data) + _affiliateCampaigns.value
                    _statusMessage.value = "Affiliate campaign created."
                }
                is UmeApiResult.Error -> _statusMessage.value = res.message
            }
            _isLoading.value = false
        }
    }

    fun trackAffiliateClick(campaignId: String) {
        viewModelScope.launch {
            when (val res = UmeBackendRepository.trackAffiliateClick(campaignId)) {
                is UmeApiResult.Success -> {
                    _affiliateCampaigns.value = _affiliateCampaigns.value.map {
                        if (it.campaignId == campaignId) res.data else it
                    }
                }
                is UmeApiResult.Error -> _statusMessage.value = res.message
            }
        }
    }

    fun loadAdminOverview() {
        viewModelScope.launch {
            when (val res = UmeBackendRepository.fetchAdminOverview()) {
                is UmeApiResult.Success -> {
                    _adminOverview.value = res.data
                    _config.value = res.data.config
                }
                is UmeApiResult.Error -> _statusMessage.value = res.message
            }
        }
    }

    fun saveAdminConfig(updatedConfig: UmeMonetizationConfig) {
        viewModelScope.launch {
            _isLoading.value = true
            when (val res = UmeBackendRepository.updateMonetizationConfig(updatedConfig)) {
                is UmeApiResult.Success -> {
                    _config.value = res.data
                    UmeAdMobController.applyConfigToAdMobManager(res.data)
                    UmeBillingService.updateConfigAndRefresh(getApplication(), res.data)
                    _statusMessage.value = "Monetization configuration saved."
                    loadAdminOverview()
                }
                is UmeApiResult.Error -> _statusMessage.value = res.message
            }
            _isLoading.value = false
        }
    }

    fun adminAdjustUser(targetUid: String, creditDelta: Int, planTier: UmePlanTier?, reason: String) {
        viewModelScope.launch {
            _isLoading.value = true
            when (val res = UmeBackendRepository.adminAdjustUser(targetUid, creditDelta, planTier, reason)) {
                is UmeApiResult.Success -> {
                    _statusMessage.value = "User $targetUid updated (Wallet: ${res.data.first.availableCredits})."
                    loadAdminOverview()
                }
                is UmeApiResult.Error -> _statusMessage.value = res.message
            }
            _isLoading.value = false
        }
    }

    fun adminRecordVerifiedAffiliateCommission(campaignId: String, amountUsd: Double, providerRef: String) {
        viewModelScope.launch {
            _isLoading.value = true
            when (val res = UmeBackendRepository.adminRecordAffiliateCommission(campaignId, amountUsd, providerRef)) {
                is UmeApiResult.Success -> {
                    _affiliateCampaigns.value = _affiliateCampaigns.value.map {
                        if (it.campaignId == campaignId) res.data else it
                    }
                    _statusMessage.value = "Verified commission recorded ($providerRef)."
                    loadAdminOverview()
                }
                is UmeApiResult.Error -> _statusMessage.value = res.message
            }
            _isLoading.value = false
        }
    }
}
