package com.example.music

import android.app.Activity
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.monetization.UmeAdMobController
import com.example.monetization.UmeApiResult
import com.example.monetization.UmeBillingEvent
import com.example.monetization.UmeBillingService
import com.example.monetization.UmeMonetizationConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.UUID

class MusicViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext

    private val _homeState = MutableStateFlow(MusicHomeState())
    val homeState: StateFlow<MusicHomeState> = _homeState.asStateFlow()

    private val _artistDashboard = MutableStateFlow(ArtistDashboardState())
    val artistDashboard: StateFlow<ArtistDashboardState> = _artistDashboard.asStateFlow()

    private val _adminState = MutableStateFlow(MusicAdminState())
    val adminState: StateFlow<MusicAdminState> = _adminState.asStateFlow()

    private val _selectedArtistPage = MutableStateFlow<ArtistPageData?>(null)
    val selectedArtistPage: StateFlow<ArtistPageData?> = _selectedArtistPage.asStateFlow()

    private val _localDownloads = MutableStateFlow<List<LocalDownloadedTrack>>(emptyList())
    val localDownloads: StateFlow<List<LocalDownloadedTrack>> = _localDownloads.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedGenre = MutableStateFlow("")
    val selectedGenre: StateFlow<String> = _selectedGenre.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _uploadProgress = MutableStateFlow<Float?>(null)
    val uploadProgress: StateFlow<Float?> = _uploadProgress.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _errorBanner = MutableStateFlow<String?>(null)
    val errorBanner: StateFlow<String?> = _errorBanner.asStateFlow()

    val playerController = MusicPlayerController(appContext) { trackId, sessionId, playedSeconds ->
        viewModelScope.launch {
            val res = MusicRepository.recordStreamEvent(trackId, sessionId, playedSeconds)
            if (res is UmeApiResult.Success && res.data) {
                refreshHome(silent = true)
            }
        }
    }

    val playerState: StateFlow<MusicPlayerUiState> = playerController.state

    init {
        refreshLocalDownloads()
        observeBillingPurchases()
    }

    private fun observeBillingPurchases() {
        viewModelScope.launch {
            UmeBillingService.events.collectLatest { event ->
                if (event is UmeBillingEvent.MusicPurchaseReady) {
                    _isBusy.value = true
                    when (
                        val res = MusicRepository.verifyMusicPurchase(
                            targetType = event.targetType,
                            targetId = event.targetId,
                            productId = event.productId,
                            purchaseToken = event.purchaseToken,
                            orderId = event.orderId,
                            packageName = event.packageName,
                            reportedAmountUsd = event.reportedAmountUsd,
                            currencyCode = event.currencyCode
                        )
                    ) {
                        is UmeApiResult.Success -> {
                            if (!event.alreadyAcknowledged) {
                                UmeBillingService.acknowledgePurchaseToken(event.purchaseToken)
                            }
                            _statusBanner.value = "Purchase verified via Google Play API! Download unlocked."
                            refreshHome(silent = true)
                        }
                        is UmeApiResult.Error -> {
                            _errorBanner.value = res.message
                        }
                    }
                    _isBusy.value = false
                }
            }
        }
    }

    fun clearBanners() {
        _statusBanner.value = null
        _errorBanner.value = null
    }

    fun refreshLocalDownloads() {
        _localDownloads.value = MusicRepository.listLocalDownloads(appContext)
    }

    fun updateSearch(query: String, genre: String) {
        _searchQuery.value = query
        _selectedGenre.value = genre
        refreshHome(silent = false)
    }

    fun refreshHome(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) _isBusy.value = true
            when (val res = MusicRepository.getHome(_searchQuery.value, _selectedGenre.value)) {
                is UmeApiResult.Success -> {
                    _homeState.value = res.data
                    playerController.updateMinStreamSeconds(res.data.royaltySettings.minValidStreamSeconds)
                    if (res.data.artistStatus == ArtistStatus.APPROVED) {
                        refreshArtistDashboard(silent = true)
                    }
                    if (res.data.isAdmin) {
                        refreshAdminOverview(silent = true)
                    }
                }
                is UmeApiResult.Error -> {
                    if (!silent) _errorBanner.value = res.message
                }
            }
            if (!silent) _isBusy.value = false
        }
    }

    fun refreshArtistDashboard(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) _isBusy.value = true
            when (val res = MusicRepository.getArtistDashboard()) {
                is UmeApiResult.Success -> _artistDashboard.value = res.data
                is UmeApiResult.Error -> if (!silent) _errorBanner.value = res.message
            }
            if (!silent) _isBusy.value = false
        }
    }

    fun refreshAdminOverview(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) _isBusy.value = true
            when (val res = MusicRepository.adminGetOverview()) {
                is UmeApiResult.Success -> _adminState.value = res.data
                is UmeApiResult.Error -> if (!silent) _errorBanner.value = res.message
            }
            if (!silent) _isBusy.value = false
        }
    }

    fun openArtistPage(artistId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.getArtistPage(artistId)) {
                is UmeApiResult.Success -> _selectedArtistPage.value = res.data
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun closeArtistPage() {
        _selectedArtistPage.value = null
    }

    fun playFromList(tracks: List<MusicTrack>, startIndex: Int, expandSheet: Boolean = false) {
        val dlMap = _localDownloads.value.associate { it.trackId to it.localFilePath }
        playerController.playTracks(tracks, startIndex, dlMap, expandSheet)
    }

    fun toggleFollow(artistId: String) {
        viewModelScope.launch {
            when (val res = MusicRepository.toggleFollow(artistId)) {
                is UmeApiResult.Success -> {
                    val (following, count) = res.data
                    _selectedArtistPage.value = _selectedArtistPage.value?.let { page ->
                        if (page.artist.artistId == artistId) {
                            page.copy(
                                isFollowing = following,
                                artist = page.artist.copy(followersCount = count)
                            )
                        } else page
                    }
                    refreshHome(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
        }
    }

    fun toggleLike(trackId: String) {
        viewModelScope.launch {
            when (val res = MusicRepository.toggleLike(trackId)) {
                is UmeApiResult.Success -> refreshHome(silent = true)
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
        }
    }

    fun managePlaylist(
        action: String,
        playlistId: String = "",
        name: String = "",
        description: String = "",
        trackId: String = ""
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.managePlaylist(action, playlistId, name, description, trackId)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = when (action) {
                        "CREATE" -> "Playlist created."
                        "DELETE" -> "Playlist deleted."
                        "ADD_TRACK" -> "Track added to playlist."
                        "REMOVE_TRACK" -> "Track removed from playlist."
                        else -> "Playlist updated."
                    }
                    refreshHome(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    // ===================== DOWNLOADS: FREE / REWARDED AD / PAID =====================

    fun downloadTrack(
        activity: Activity?,
        track: MusicTrack,
        monetizationConfig: UmeMonetizationConfig
    ) {
        val isEntitled = _homeState.value.entitledTrackIds.contains(track.trackId) ||
            track.accessRule == TrackAccessRule.FREE

        if (isEntitled) {
            viewModelScope.launch {
                _isBusy.value = true
                when (val req = MusicRepository.requestDownload(track.trackId)) {
                    is UmeApiResult.Success -> {
                        MusicRepository.downloadAudioBinaryOffline(appContext, track)
                            .onSuccess {
                                refreshLocalDownloads()
                                refreshHome(silent = true)
                                _statusBanner.value = "'${track.title}' saved offline!"
                            }
                            .onFailure { _errorBanner.value = it.message ?: "Download failed." }
                    }
                    is UmeApiResult.Error -> _errorBanner.value = req.message
                }
                _isBusy.value = false
            }
            return
        }

        if (track.accessRule == TrackAccessRule.REWARDED_AD) {
            if (activity == null) {
                _errorBanner.value = "Activity context unavailable for Rewarded Ad."
                return
            }
            UmeAdMobController.showVerifiedRewardedAdWithNonce(
                activity = activity,
                config = monetizationConfig,
                onSuccess = { nonce, unitId, _, _ ->
                    viewModelScope.launch {
                        _isBusy.value = true
                        when (val unlock = MusicRepository.verifyRewardedDownload(track.trackId, nonce, unitId)) {
                            is UmeApiResult.Success -> {
                                MusicRepository.downloadAudioBinaryOffline(appContext, track)
                                    .onSuccess {
                                        refreshLocalDownloads()
                                        refreshHome(silent = true)
                                        _statusBanner.value = "Ad verified & '${track.title}' downloaded offline!"
                                    }
                                    .onFailure { _errorBanner.value = it.message }
                            }
                            is UmeApiResult.Error -> _errorBanner.value = unlock.message
                        }
                        _isBusy.value = false
                    }
                },
                onFailure = { err -> _errorBanner.value = err }
            )
            return
        }

        // Paid Track -> Google Play Billing checkout -> server Google Play API verification -> unlock
        if (activity == null) {
            _errorBanner.value = "Activity context unavailable for Google Play Billing."
            return
        }
        UmeBillingService.launchMusicProductPurchase(
            activity = activity,
            targetType = "TRACK",
            targetId = track.trackId,
            productId = track.playProductId,
            expectedPriceUsd = track.priceUsd
        )
    }

    fun reportTrack(trackId: String, reason: String, details: String, contact: String) {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.reportContent(trackId, reason, details, contact)) {
                is UmeApiResult.Success -> _statusBanner.value = "Report submitted for admin review."
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    // ===================== ARTIST APPLICATION & STUDIO =====================

    fun submitArtistApplication(
        stageName: String,
        legalName: String,
        bio: String,
        countryCode: String,
        preferredCurrency: String,
        primaryGenre: String,
        portfolioUrl: String,
        distributionRightsConfirmed: Boolean
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            when (
                val res = MusicRepository.applyAsArtist(
                    stageName, legalName, bio, countryCode, preferredCurrency,
                    primaryGenre, portfolioUrl, distributionRightsConfirmed
                )
            ) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "Artist application submitted and pending Admin approval."
                    refreshHome(silent = true)
                    refreshArtistDashboard(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun updateArtistProfile(
        stageName: String,
        bio: String,
        countryCode: String,
        preferredCurrency: String,
        primaryGenre: String,
        socialLink: String,
        notifyOnEarning: Boolean,
        notifyOnModeration: Boolean
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            when (
                val res = MusicRepository.updateArtistProfile(
                    stageName, bio, countryCode, preferredCurrency,
                    primaryGenre, socialLink, notifyOnEarning, notifyOnModeration
                )
            ) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "Artist profile saved."
                    refreshArtistDashboard(silent = true)
                    refreshHome(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun saveAlbum(
        title: String,
        description: String,
        genre: String,
        releaseDate: String,
        accessRule: TrackAccessRule,
        priceUsd: Double,
        playProductId: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.saveAlbum("", title, description, genre, releaseDate, accessRule, priceUsd, playProductId)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "Album '${res.data.title}' created."
                    refreshArtistDashboard(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun uploadNewTrack(
        title: String,
        albumId: String,
        albumTitle: String,
        genre: String,
        description: String,
        releaseDate: String,
        durationSeconds: Int,
        accessRule: TrackAccessRule,
        priceUsd: Double,
        playProductId: String,
        distributionRightsConfirmed: Boolean,
        audioUri: Uri,
        artworkUri: Uri?
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            _uploadProgress.value = 0.02f
            val audioRes = MusicRepository.readAudioFromUri(appContext, audioUri)
            if (audioRes.isFailure) {
                _errorBanner.value = audioRes.exceptionOrNull()?.message ?: "Failed reading audio file."
                _uploadProgress.value = null
                _isBusy.value = false
                return@launch
            }
            val audio = audioRes.getOrThrow()
            val artwork = if (artworkUri != null) {
                val artRes = MusicRepository.readArtworkFromUri(appContext, artworkUri)
                if (artRes.isFailure) {
                    _errorBanner.value = artRes.exceptionOrNull()?.message ?: "Invalid cover image."
                    _uploadProgress.value = null
                    _isBusy.value = false
                    return@launch
                }
                artRes.getOrThrow()
            } else null

            when (
                val initRes = MusicRepository.initiateTrackUpload(
                    title = title,
                    albumId = albumId,
                    albumTitle = albumTitle,
                    genre = genre,
                    description = description,
                    releaseDate = releaseDate,
                    audioFormat = audio.format,
                    fileSizeBytes = audio.bytes.size,
                    audioSha256 = audio.sha256,
                    durationSeconds = durationSeconds,
                    accessRule = accessRule,
                    priceUsd = priceUsd,
                    playProductId = playProductId,
                    distributionRightsConfirmed = distributionRightsConfirmed
                )
            ) {
                is UmeApiResult.Error -> {
                    _errorBanner.value = initRes.message
                }
                is UmeApiResult.Success -> {
                    val createdTrack = initRes.data
                    when (
                        val mediaRes = MusicRepository.uploadTrackMedia(
                            trackId = createdTrack.trackId,
                            audio = audio,
                            artwork = artwork
                        ) { progress ->
                            _uploadProgress.value = progress
                        }
                    ) {
                        is UmeApiResult.Success -> {
                            _statusBanner.value = "Track '${mediaRes.data.title}' uploaded & ready for moderation."
                            refreshArtistDashboard(silent = true)
                            refreshHome(silent = true)
                        }
                        is UmeApiResult.Error -> {
                            _errorBanner.value = mediaRes.message
                            refreshArtistDashboard(silent = true)
                        }
                    }
                }
            }
            _uploadProgress.value = null
            _isBusy.value = false
        }
    }

    fun retryTrackUpload(trackId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.retryTrackUpload(trackId)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = if (res.data) {
                        "Track reset to Awaiting Upload — re-select the audio file."
                    } else {
                        "Track audio re-validated and marked READY."
                    }
                    refreshArtistDashboard(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun deleteArtistTrack(trackId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.deleteTrack(trackId)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "Track deleted."
                    refreshArtistDashboard(silent = true)
                    refreshHome(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun savePayoutAccount(
        countryCode: String,
        currencyCode: String,
        providerId: String,
        accountHolderName: String,
        accountIdentifier: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.savePayoutAccount(countryCode, currencyCode, providerId, accountHolderName, accountIdentifier)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "Payout account added (${res.data.maskedDestination})."
                    refreshArtistDashboard(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun requestWithdrawal(payoutAccountId: String, amountUsd: Double) {
        viewModelScope.launch {
            _isBusy.value = true
            val idemKey = "wdr_${UUID.randomUUID()}"
            when (val res = MusicRepository.requestWithdrawal(payoutAccountId, amountUsd, idemKey)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "Withdrawal $${"%.2f".format(res.data.amountUsd)} requested (Status: PENDING)."
                    refreshArtistDashboard(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    // ===================== ADMIN ACTIONS =====================

    fun adminReviewArtist(applicationId: String = "", artistId: String = "", action: String, notes: String = "") {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.adminReviewArtist(applicationId, artistId, action, notes)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "Artist status updated ($action)."
                    refreshAdminOverview(silent = true)
                    refreshHome(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun adminModerateTrack(trackId: String, status: String, notes: String = "") {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.adminModerateTrack(trackId, status, notes)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "Track moderation updated -> $status."
                    refreshAdminOverview(silent = true)
                    refreshHome(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun adminSaveGenre(name: String, active: Boolean) {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.adminSaveGenre(name, active)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "Genre '$name' saved."
                    refreshAdminOverview(silent = true)
                    refreshHome(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun adminUpdateRoyaltySettings(settings: RoyaltySettings) {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.adminUpdateRoyaltySettings(settings)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "Royalty & withdrawal settings updated."
                    refreshAdminOverview(silent = true)
                    refreshHome(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun adminDistributeAdPool(periodKey: String, verifiedAdMobRevenueUsd: Double) {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.adminRecordAdRevenuePool(periodKey, verifiedAdMobRevenueUsd)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "Distributed $${"%.2f".format(res.data.artistPoolTotalUsd)} artist pool across ${res.data.totalEligibleDownloads} downloads."
                    refreshAdminOverview(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun adminReversePurchase(purchaseTxId: String, status: String, reason: String) {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.adminHandlePaymentAdjustment(purchaseTxId, status, reason)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "Purchase $status processed; earnings reversed & entitlement revoked."
                    refreshAdminOverview(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun adminProcessWithdrawal(
        withdrawalId: String,
        action: String,
        providerPayoutRef: String = "",
        providerConfirmed: Boolean = false,
        adminNotes: String = ""
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.adminProcessWithdrawal(withdrawalId, action, providerPayoutRef, providerConfirmed, adminNotes)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "Withdrawal updated ($action)."
                    refreshAdminOverview(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun adminResolveReport(reportId: String, status: String, reviewNotes: String) {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.adminResolveReport(reportId, status, reviewNotes)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "Report updated -> $status."
                    refreshAdminOverview(silent = true)
                    refreshHome(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    // ===================== LIVESTREAM ACTIONS =====================

    fun startLivestream(title: String, genre: String, streamUrl: String = "") {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.startLivestream(title, genre, streamUrl)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "🔴 Livestream started: '${res.data.title}'"
                    refreshArtistDashboard(silent = true)
                    refreshHome(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun endLivestream(streamId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            when (val res = MusicRepository.endLivestream(streamId)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "Broadcast '${res.data.title}' ended (Peak viewers: ${res.data.peakViewers})."
                    refreshArtistDashboard(silent = true)
                    refreshHome(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun joinLivestream(stream: MusicLivestream, onJoined: (MusicLivestream) -> Unit = {}) {
        viewModelScope.launch {
            when (val res = MusicRepository.joinLivestream(stream.streamId)) {
                is UmeApiResult.Success -> {
                    _statusBanner.value = "Joined live broadcast by ${res.data.artistName} (${res.data.viewerCount} viewers)"
                    onJoined(res.data)
                    refreshHome(silent = true)
                }
                is UmeApiResult.Error -> _errorBanner.value = res.message
            }
        }
    }

    override fun onCleared() {
        playerController.release()
        super.onCleared()
    }
}
