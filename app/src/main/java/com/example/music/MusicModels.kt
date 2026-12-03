package com.example.music

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.round

enum class MusicRole { LISTENER, ARTIST, ADMIN }
enum class ArtistStatus { NONE, PENDING, APPROVED, REJECTED, SUSPENDED }
enum class TrackAccessRule { FREE, REWARDED_AD, PAID }
enum class AudioFormat { MP3, WAV, FLAC, AAC }
enum class TrackProcessingStatus { AWAITING_UPLOAD, UPLOADING, VALIDATING, PROCESSING, READY, FAILED }
enum class TrackModerationStatus { PENDING_REVIEW, APPROVED, REJECTED, REMOVED }
enum class WithdrawalStatus { PENDING, PROCESSING, PAID, REJECTED }
enum class PlaybackRepeatMode { OFF, ALL, ONE }

data class MusicGenre(
    val genreId: String = "",
    val name: String = "",
    val slug: String = "",
    val active: Boolean = true,
    val trackCount: Int = 0
)

data class RoyaltySettings(
    val adRevenueArtistPoolPct: Double = 70.0,
    val adRevenuePlatformPct: Double = 30.0,
    val paidDownloadArtistPct: Double = 80.0,
    val paidDownloadPlatformPct: Double = 20.0,
    val estimatedStoreFeePct: Double = 15.0,
    val estimatedTaxReservePct: Double = 0.0,
    val minimumWithdrawalUsd: Double = 20.0,
    val requireVerifiedPayoutAccount: Boolean = true,
    val minValidStreamSeconds: Int = 30,
    val streamDedupeWindowSeconds: Int = 600,
    val maxDailyStreamsPerUserPerTrack: Int = 5
)

data class ArtistApplication(
    val applicationId: String = "",
    val userId: String = "",
    val stageName: String = "",
    val legalName: String = "",
    val bio: String = "",
    val countryCode: String = "",
    val preferredCurrency: String = "USD",
    val primaryGenre: String = "",
    val portfolioUrl: String = "",
    val distributionRightsConfirmed: Boolean = false,
    val status: ArtistStatus = ArtistStatus.PENDING,
    val reviewNotes: String = "",
    val createdAtMs: Long = 0L
)

data class ArtistProfile(
    val artistId: String = "",
    val userId: String = "",
    val stageName: String = "",
    val bio: String = "",
    val countryCode: String = "US",
    val preferredCurrency: String = "USD",
    val primaryGenre: String = "",
    val socialLink: String = "",
    val status: ArtistStatus = ArtistStatus.APPROVED,
    val followersCount: Int = 0,
    val totalUploads: Int = 0,
    val totalValidStreams: Int = 0,
    val totalEligibleDownloads: Int = 0,
    val notifyOnEarning: Boolean = true,
    val notifyOnModeration: Boolean = true
)

data class ArtistWallet(
    val artistId: String = "",
    val pendingEarningsUsd: Double = 0.0,
    val availableBalanceUsd: Double = 0.0,
    val paidEarningsUsd: Double = 0.0,
    val totalAdRevenueUsd: Double = 0.0,
    val totalPaidDownloadUsd: Double = 0.0,
    val totalStreamingUsd: Double = 0.0,
    val totalPremiumPurchaseUsd: Double = 0.0
)

data class ArtistEarningEntry(
    val entryId: String = "",
    val artistId: String = "",
    val trackId: String = "",
    val source: String = "",
    val grossAmountUsd: Double = 0.0,
    val feeAndTaxUsd: Double = 0.0,
    val artistSharePct: Double = 0.0,
    val netArtistAmountUsd: Double = 0.0,
    val status: String = "",
    val referenceId: String = "",
    val statementNote: String = "",
    val createdAtMs: Long = 0L
)

data class MusicAlbum(
    val albumId: String = "",
    val artistId: String = "",
    val artistName: String = "",
    val title: String = "",
    val description: String = "",
    val genre: String = "",
    val releaseDate: String = "",
    val accessRule: TrackAccessRule = TrackAccessRule.FREE,
    val priceUsd: Double = 0.0,
    val playProductId: String = "",
    val trackIds: List<String> = emptyList(),
    val moderationStatus: TrackModerationStatus = TrackModerationStatus.APPROVED
)

data class MusicTrack(
    val trackId: String = "",
    val artistId: String = "",
    val artistName: String = "",
    val albumId: String = "",
    val albumTitle: String = "Single",
    val title: String = "",
    val genre: String = "",
    val description: String = "",
    val releaseDate: String = "",
    val audioFormat: AudioFormat = AudioFormat.MP3,
    val mimeType: String = "audio/mpeg",
    val fileSizeBytes: Long = 0L,
    val durationSeconds: Int = 0,
    val audioSha256: String = "",
    val streamUrl: String = "",
    val artworkUrl: String = "",
    val accessRule: TrackAccessRule = TrackAccessRule.FREE,
    val priceUsd: Double = 0.0,
    val currencyCode: String = "USD",
    val playProductId: String = "",
    val distributionRightsConfirmed: Boolean = false,
    val processingStatus: TrackProcessingStatus = TrackProcessingStatus.READY,
    val processingError: String = "",
    val moderationStatus: TrackModerationStatus = TrackModerationStatus.PENDING_REVIEW,
    val moderationNotes: String = "",
    val validStreamsCount: Int = 0,
    val flaggedFraudStreamsCount: Int = 0,
    val eligibleDownloadsCount: Int = 0,
    val paidPurchasesCount: Int = 0,
    val likesCount: Int = 0,
    val createdAtMs: Long = 0L
)

data class MusicPlaylist(
    val playlistId: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String = "",
    val trackIds: List<String> = emptyList(),
    val updatedAtMs: Long = 0L
)

data class ListeningHistoryEntry(
    val historyId: String = "",
    val trackId: String = "",
    val trackTitle: String = "",
    val artistId: String = "",
    val artistName: String = "",
    val playedSeconds: Int = 0,
    val playedAtMs: Long = 0L
)

data class DownloadEvent(
    val downloadId: String = "",
    val trackId: String = "",
    val artistId: String = "",
    val accessRule: TrackAccessRule = TrackAccessRule.FREE,
    val adPoolEligible: Boolean = false,
    val adPoolAllocated: Boolean = false,
    val createdAtMs: Long = 0L
)

data class LocalDownloadedTrack(
    val trackId: String = "",
    val title: String = "",
    val artistName: String = "",
    val genre: String = "",
    val audioFormat: String = "MP3",
    val localFilePath: String = "",
    val durationSeconds: Int = 0,
    val downloadedAtMs: Long = 0L
)

data class MusicPurchaseTransaction(
    val purchaseTxId: String = "",
    val userId: String = "",
    val artistId: String = "",
    val targetType: String = "TRACK",
    val targetId: String = "",
    val productId: String = "",
    val orderId: String = "",
    val grossAmountUsd: Double = 0.0,
    val platformFeeUsd: Double = 0.0,
    val taxWithheldUsd: Double = 0.0,
    val artistNetUsd: Double = 0.0,
    val platformNetUsd: Double = 0.0,
    val verificationStatus: String = "VERIFIED_PLAY_API",
    val createdAtMs: Long = 0L
)

data class AdRevenuePoolDistribution(
    val poolId: String = "",
    val periodKey: String = "",
    val verifiedAdMobRevenueUsd: Double = 0.0,
    val artistPoolSharePct: Double = 70.0,
    val platformSharePct: Double = 30.0,
    val artistPoolTotalUsd: Double = 0.0,
    val platformNetUsd: Double = 0.0,
    val totalEligibleDownloads: Int = 0,
    val distributionFormula: String = "",
    val allocatedArtistCount: Int = 0,
    val createdAtMs: Long = 0L
)

data class PayoutProviderCapability(
    val providerId: String = "",
    val displayName: String = "",
    val configured: Boolean = false,
    val supportedCurrencies: List<String> = emptyList(),
    val note: String = ""
)

data class PayoutAccount(
    val accountId: String = "",
    val artistId: String = "",
    val countryCode: String = "",
    val currencyCode: String = "",
    val providerId: String = "",
    val accountHolderName: String = "",
    val maskedDestination: String = "",
    val isVerified: Boolean = false
)

data class WithdrawalRequest(
    val withdrawalId: String = "",
    val artistId: String = "",
    val countryCode: String = "",
    val currencyCode: String = "",
    val providerId: String = "",
    val amountUsd: Double = 0.0,
    val status: WithdrawalStatus = WithdrawalStatus.PENDING,
    val providerPayoutRef: String = "",
    val providerConfirmed: Boolean = false,
    val adminNotes: String = "",
    val createdAtMs: Long = 0L,
    val paidAtMs: Long = 0L
)

data class MonthlyArtistStat(
    val monthKey: String = "",
    val earningsUsd: Double = 0.0,
    val streams: Int = 0,
    val downloads: Int = 0
)

data class MusicReport(
    val reportId: String = "",
    val reporterUid: String = "",
    val trackId: String = "",
    val artistId: String = "",
    val reason: String = "",
    val details: String = "",
    val status: String = "OPEN",
    val reviewNotes: String = "",
    val createdAtMs: Long = 0L
)

data class AdminAuditLog(
    val logId: String = "",
    val actorUid: String = "",
    val action: String = "",
    val targetType: String = "",
    val targetId: String = "",
    val summary: String = "",
    val createdAtMs: Long = 0L
)

data class ArtistPageData(
    val artist: ArtistProfile,
    val isFollowing: Boolean,
    val tracks: List<MusicTrack>,
    val albums: List<MusicAlbum>
)

data class MusicLivestream(
    val streamId: String = "",
    val artistId: String = "",
    val artistName: String = "",
    val title: String = "",
    val genre: String = "",
    val streamUrl: String = "",
    val status: String = "LIVE",
    val viewerCount: Int = 0,
    val peakViewers: Int = 0,
    val startedAtMs: Long = 0L,
    val endedAtMs: Long = 0L
)

data class MusicHomeState(
    val role: MusicRole = MusicRole.LISTENER,
    val artistStatus: ArtistStatus = ArtistStatus.NONE,
    val isAdmin: Boolean = false,
    val artistProfile: ArtistProfile? = null,
    val latestApplication: ArtistApplication? = null,
    val royaltySettings: RoyaltySettings = RoyaltySettings(),
    val genres: List<MusicGenre> = emptyList(),
    val trendingTracks: List<MusicTrack> = emptyList(),
    val recentTracks: List<MusicTrack> = emptyList(),
    val mostDownloadedTracks: List<MusicTrack> = emptyList(),
    val mostStreamedTracks: List<MusicTrack> = emptyList(),
    val recommendations: List<MusicTrack> = emptyList(),
    val popularArtists: List<ArtistProfile> = emptyList(),
    val albums: List<MusicAlbum> = emptyList(),
    val livestreams: List<MusicLivestream> = emptyList(),
    val likedTrackIds: Set<String> = emptySet(),
    val followedArtistIds: Set<String> = emptySet(),
    val playlists: List<MusicPlaylist> = emptyList(),
    val listeningHistory: List<ListeningHistoryEntry> = emptyList(),
    val entitledTrackIds: Set<String> = emptySet(),
    val downloads: List<DownloadEvent> = emptyList()
)

data class ArtistDashboardState(
    val artistStatus: ArtistStatus = ArtistStatus.NONE,
    val latestApplication: ArtistApplication? = null,
    val profile: ArtistProfile? = null,
    val wallet: ArtistWallet? = null,
    val tracks: List<MusicTrack> = emptyList(),
    val albums: List<MusicAlbum> = emptyList(),
    val earnings: List<ArtistEarningEntry> = emptyList(),
    val withdrawals: List<WithdrawalRequest> = emptyList(),
    val payoutAccounts: List<PayoutAccount> = emptyList(),
    val payoutProviders: List<PayoutProviderCapability> = emptyList(),
    val followerUids: List<String> = emptyList(),
    val royaltySettings: RoyaltySettings = RoyaltySettings(),
    val adRevenuePools: List<AdRevenuePoolDistribution> = emptyList(),
    val monthlyPerformance: List<MonthlyArtistStat> = emptyList(),
    val popularTracks: List<MusicTrack> = emptyList(),
    val livestreams: List<MusicLivestream> = emptyList()
)

data class MusicAdminState(
    val applications: List<ArtistApplication> = emptyList(),
    val artists: List<ArtistProfile> = emptyList(),
    val tracks: List<MusicTrack> = emptyList(),
    val genres: List<MusicGenre> = emptyList(),
    val royaltySettings: RoyaltySettings = RoyaltySettings(),
    val purchases: List<MusicPurchaseTransaction> = emptyList(),
    val withdrawals: List<WithdrawalRequest> = emptyList(),
    val reports: List<MusicReport> = emptyList(),
    val adRevenuePools: List<AdRevenuePoolDistribution> = emptyList(),
    val auditLogs: List<AdminAuditLog> = emptyList(),
    val unallocatedAdDownloadsCount: Int = 0,
    val payoutProviders: List<PayoutProviderCapability> = emptyList()
)

data class PaidSplitBreakdown(
    val grossAmountUsd: Double,
    val platformFeeUsd: Double,
    val taxWithheldUsd: Double,
    val netDistributableUsd: Double,
    val artistNetUsd: Double,
    val platformNetUsd: Double
)

object MusicPricingLogic {
    private fun roundUsd(value: Double): Double = round(value * 100.0) / 100.0

    fun computePaidPurchaseSplit(grossAmountUsd: Double, settings: RoyaltySettings): PaidSplitBreakdown {
        val gross = roundUsd(max(0.0, grossAmountUsd))
        val fee = roundUsd(gross * (settings.estimatedStoreFeePct / 100.0))
        val tax = roundUsd(gross * (settings.estimatedTaxReservePct / 100.0))
        val netDistributable = roundUsd(max(0.0, gross - fee - tax))
        val artistNet = roundUsd(netDistributable * (settings.paidDownloadArtistPct / 100.0))
        val platformNet = roundUsd(max(0.0, netDistributable - artistNet))
        return PaidSplitBreakdown(
            grossAmountUsd = gross,
            platformFeeUsd = fee,
            taxWithheldUsd = tax,
            netDistributableUsd = netDistributable,
            artistNetUsd = artistNet,
            platformNetUsd = platformNet
        )
    }

    fun detectAudioFormat(fileName: String, mimeType: String?): AudioFormat? {
        val lowerName = fileName.lowercase()
        val lowerMime = mimeType.orEmpty().lowercase()
        return when {
            lowerName.endsWith(".mp3") || lowerMime.contains("mpeg") || lowerMime.contains("mp3") -> AudioFormat.MP3
            lowerName.endsWith(".wav") || lowerMime.contains("wav") -> AudioFormat.WAV
            lowerName.endsWith(".flac") || lowerMime.contains("flac") -> AudioFormat.FLAC
            lowerName.endsWith(".aac") || lowerName.endsWith(".m4a") || lowerMime.contains("aac") || lowerMime.contains("mp4") -> AudioFormat.AAC
            else -> null
        }
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}

object MusicQueuePlanner {
    fun nextIndex(
        currentIndex: Int,
        queueSize: Int,
        repeatMode: PlaybackRepeatMode,
        shuffleEnabled: Boolean,
        randomSeed: Int = 1
    ): Int? {
        if (queueSize <= 0) return null
        if (repeatMode == PlaybackRepeatMode.ONE) return currentIndex.coerceIn(0, queueSize - 1)
        if (shuffleEnabled && queueSize > 1) {
            val candidate = ((currentIndex + 1 + (randomSeed % (queueSize - 1).coerceAtLeast(1))) % queueSize)
            return if (candidate == currentIndex) (currentIndex + 1) % queueSize else candidate
        }
        val next = currentIndex + 1
        return when {
            next < queueSize -> next
            repeatMode == PlaybackRepeatMode.ALL -> 0
            else -> null
        }
    }

    fun previousIndex(
        currentIndex: Int,
        queueSize: Int,
        positionMs: Long,
        repeatMode: PlaybackRepeatMode
    ): Int {
        if (queueSize <= 0) return 0
        if (positionMs > 4000L) return currentIndex.coerceIn(0, queueSize - 1)
        val prev = currentIndex - 1
        return when {
            prev >= 0 -> prev
            repeatMode == PlaybackRepeatMode.ALL -> queueSize - 1
            else -> 0
        }
    }

    fun moveTrack(queue: List<MusicTrack>, fromIndex: Int, toIndex: Int): List<MusicTrack> {
        if (fromIndex !in queue.indices || toIndex !in queue.indices || fromIndex == toIndex) return queue
        val mutable = queue.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        return mutable
    }
}

object MusicJsonParser {
    private fun parseEnumRole(raw: String): MusicRole =
        runCatching { MusicRole.valueOf(raw.uppercase()) }.getOrDefault(MusicRole.LISTENER)

    private fun parseArtistStatus(raw: String): ArtistStatus =
        runCatching { ArtistStatus.valueOf(raw.uppercase()) }.getOrDefault(ArtistStatus.NONE)

    private fun parseAccessRule(raw: String): TrackAccessRule =
        runCatching { TrackAccessRule.valueOf(raw.uppercase()) }.getOrDefault(TrackAccessRule.FREE)

    private fun parseAudioFormat(raw: String): AudioFormat =
        runCatching { AudioFormat.valueOf(raw.uppercase()) }.getOrDefault(AudioFormat.MP3)

    private fun parseProcessingStatus(raw: String): TrackProcessingStatus =
        runCatching { TrackProcessingStatus.valueOf(raw.uppercase()) }.getOrDefault(TrackProcessingStatus.READY)

    private fun parseModerationStatus(raw: String): TrackModerationStatus =
        runCatching { TrackModerationStatus.valueOf(raw.uppercase()) }.getOrDefault(TrackModerationStatus.PENDING_REVIEW)

    private fun parseWithdrawalStatus(raw: String): WithdrawalStatus =
        runCatching { WithdrawalStatus.valueOf(raw.uppercase()) }.getOrDefault(WithdrawalStatus.PENDING)

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return List(length()) { i -> optString(i) }.filter { it.isNotBlank() }
    }

    fun parseRoyaltySettings(obj: JSONObject?): RoyaltySettings {
        if (obj == null) return RoyaltySettings()
        return RoyaltySettings(
            adRevenueArtistPoolPct = obj.optDouble("adRevenueArtistPoolPct", 70.0),
            adRevenuePlatformPct = obj.optDouble("adRevenuePlatformPct", 30.0),
            paidDownloadArtistPct = obj.optDouble("paidDownloadArtistPct", 80.0),
            paidDownloadPlatformPct = obj.optDouble("paidDownloadPlatformPct", 20.0),
            estimatedStoreFeePct = obj.optDouble("estimatedStoreFeePct", 15.0),
            estimatedTaxReservePct = obj.optDouble("estimatedTaxReservePct", 0.0),
            minimumWithdrawalUsd = obj.optDouble("minimumWithdrawalUsd", 20.0),
            requireVerifiedPayoutAccount = obj.optBoolean("requireVerifiedPayoutAccount", true),
            minValidStreamSeconds = obj.optInt("minValidStreamSeconds", 30),
            streamDedupeWindowSeconds = obj.optInt("streamDedupeWindowSeconds", 600),
            maxDailyStreamsPerUserPerTrack = obj.optInt("maxDailyStreamsPerUserPerTrack", 5)
        )
    }

    fun parseGenre(obj: JSONObject): MusicGenre = MusicGenre(
        genreId = obj.optString("genreId"),
        name = obj.optString("name"),
        slug = obj.optString("slug"),
        active = obj.optBoolean("active", true),
        trackCount = obj.optInt("trackCount", 0)
    )

    fun parseApplication(obj: JSONObject?): ArtistApplication? {
        if (obj == null) return null
        return ArtistApplication(
            applicationId = obj.optString("applicationId"),
            userId = obj.optString("userId"),
            stageName = obj.optString("stageName"),
            legalName = obj.optString("legalName"),
            bio = obj.optString("bio"),
            countryCode = obj.optString("countryCode", "US"),
            preferredCurrency = obj.optString("preferredCurrency", "USD"),
            primaryGenre = obj.optString("primaryGenre"),
            portfolioUrl = obj.optString("portfolioUrl"),
            distributionRightsConfirmed = obj.optBoolean("distributionRightsConfirmed", false),
            status = parseArtistStatus(obj.optString("status", "PENDING")),
            reviewNotes = obj.optString("reviewNotes"),
            createdAtMs = obj.optLong("createdAtMs", 0L)
        )
    }

    fun parseArtistProfile(obj: JSONObject?): ArtistProfile? {
        if (obj == null) return null
        return ArtistProfile(
            artistId = obj.optString("artistId"),
            userId = obj.optString("userId"),
            stageName = obj.optString("stageName"),
            bio = obj.optString("bio"),
            countryCode = obj.optString("countryCode", "US"),
            preferredCurrency = obj.optString("preferredCurrency", "USD"),
            primaryGenre = obj.optString("primaryGenre"),
            socialLink = obj.optString("socialLink"),
            status = parseArtistStatus(obj.optString("status", "APPROVED")),
            followersCount = obj.optInt("followersCount", 0),
            totalUploads = obj.optInt("totalUploads", 0),
            totalValidStreams = obj.optInt("totalValidStreams", 0),
            totalEligibleDownloads = obj.optInt("totalEligibleDownloads", 0),
            notifyOnEarning = obj.optBoolean("notifyOnEarning", true),
            notifyOnModeration = obj.optBoolean("notifyOnModeration", true)
        )
    }

    fun parseWallet(obj: JSONObject?): ArtistWallet? {
        if (obj == null) return null
        return ArtistWallet(
            artistId = obj.optString("artistId"),
            pendingEarningsUsd = obj.optDouble("pendingEarningsUsd", 0.0),
            availableBalanceUsd = obj.optDouble("availableBalanceUsd", 0.0),
            paidEarningsUsd = obj.optDouble("paidEarningsUsd", 0.0),
            totalAdRevenueUsd = obj.optDouble("totalAdRevenueUsd", 0.0),
            totalPaidDownloadUsd = obj.optDouble("totalPaidDownloadUsd", 0.0),
            totalStreamingUsd = obj.optDouble("totalStreamingUsd", 0.0),
            totalPremiumPurchaseUsd = obj.optDouble("totalPremiumPurchaseUsd", 0.0)
        )
    }

    fun parseEarningEntry(obj: JSONObject): ArtistEarningEntry = ArtistEarningEntry(
        entryId = obj.optString("entryId"),
        artistId = obj.optString("artistId"),
        trackId = obj.optString("trackId"),
        source = obj.optString("source"),
        grossAmountUsd = obj.optDouble("grossAmountUsd", 0.0),
        feeAndTaxUsd = obj.optDouble("feeAndTaxUsd", 0.0),
        artistSharePct = obj.optDouble("artistSharePct", 0.0),
        netArtistAmountUsd = obj.optDouble("netArtistAmountUsd", 0.0),
        status = obj.optString("status"),
        referenceId = obj.optString("referenceId"),
        statementNote = obj.optString("statementNote"),
        createdAtMs = obj.optLong("createdAtMs", 0L)
    )

    fun parseAlbum(obj: JSONObject): MusicAlbum = MusicAlbum(
        albumId = obj.optString("albumId"),
        artistId = obj.optString("artistId"),
        artistName = obj.optString("artistName"),
        title = obj.optString("title"),
        description = obj.optString("description"),
        genre = obj.optString("genre"),
        releaseDate = obj.optString("releaseDate"),
        accessRule = parseAccessRule(obj.optString("accessRule", "FREE")),
        priceUsd = obj.optDouble("priceUsd", 0.0),
        playProductId = obj.optString("playProductId"),
        trackIds = obj.optJSONArray("trackIds").toStringList(),
        moderationStatus = parseModerationStatus(obj.optString("moderationStatus", "APPROVED"))
    )

    fun parseTrack(obj: JSONObject): MusicTrack = MusicTrack(
        trackId = obj.optString("trackId"),
        artistId = obj.optString("artistId"),
        artistName = obj.optString("artistName"),
        albumId = obj.optString("albumId"),
        albumTitle = obj.optString("albumTitle", "Single"),
        title = obj.optString("title"),
        genre = obj.optString("genre"),
        description = obj.optString("description"),
        releaseDate = obj.optString("releaseDate"),
        audioFormat = parseAudioFormat(obj.optString("audioFormat", "MP3")),
        mimeType = obj.optString("mimeType", "audio/mpeg"),
        fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
        durationSeconds = obj.optInt("durationSeconds", 0),
        audioSha256 = obj.optString("audioSha256"),
        streamUrl = obj.optString("streamUrl"),
        artworkUrl = obj.optString("artworkUrl"),
        accessRule = parseAccessRule(obj.optString("accessRule", "FREE")),
        priceUsd = obj.optDouble("priceUsd", 0.0),
        currencyCode = obj.optString("currencyCode", "USD"),
        playProductId = obj.optString("playProductId"),
        distributionRightsConfirmed = obj.optBoolean("distributionRightsConfirmed", false),
        processingStatus = parseProcessingStatus(obj.optString("processingStatus", "READY")),
        processingError = obj.optString("processingError"),
        moderationStatus = parseModerationStatus(obj.optString("moderationStatus", "PENDING_REVIEW")),
        moderationNotes = obj.optString("moderationNotes"),
        validStreamsCount = obj.optInt("validStreamsCount", 0),
        flaggedFraudStreamsCount = obj.optInt("flaggedFraudStreamsCount", 0),
        eligibleDownloadsCount = obj.optInt("eligibleDownloadsCount", 0),
        paidPurchasesCount = obj.optInt("paidPurchasesCount", 0),
        likesCount = obj.optInt("likesCount", 0),
        createdAtMs = obj.optLong("createdAtMs", 0L)
    )

    fun parsePlaylist(obj: JSONObject): MusicPlaylist = MusicPlaylist(
        playlistId = obj.optString("playlistId"),
        userId = obj.optString("userId"),
        name = obj.optString("name"),
        description = obj.optString("description"),
        trackIds = obj.optJSONArray("trackIds").toStringList(),
        updatedAtMs = obj.optLong("updatedAtMs", 0L)
    )

    fun parseHistory(obj: JSONObject): ListeningHistoryEntry = ListeningHistoryEntry(
        historyId = obj.optString("historyId"),
        trackId = obj.optString("trackId"),
        trackTitle = obj.optString("trackTitle"),
        artistId = obj.optString("artistId"),
        artistName = obj.optString("artistName"),
        playedSeconds = obj.optInt("playedSeconds", 0),
        playedAtMs = obj.optLong("playedAtMs", 0L)
    )

    fun parseDownloadEvent(obj: JSONObject): DownloadEvent = DownloadEvent(
        downloadId = obj.optString("downloadId"),
        trackId = obj.optString("trackId"),
        artistId = obj.optString("artistId"),
        accessRule = parseAccessRule(obj.optString("accessRule", "FREE")),
        adPoolEligible = obj.optBoolean("adPoolEligible", false),
        adPoolAllocated = obj.optBoolean("adPoolAllocated", false),
        createdAtMs = obj.optLong("createdAtMs", 0L)
    )

    fun parsePurchase(obj: JSONObject): MusicPurchaseTransaction = MusicPurchaseTransaction(
        purchaseTxId = obj.optString("purchaseTxId"),
        userId = obj.optString("userId"),
        artistId = obj.optString("artistId"),
        targetType = obj.optString("targetType", "TRACK"),
        targetId = obj.optString("targetId"),
        productId = obj.optString("productId"),
        orderId = obj.optString("orderId"),
        grossAmountUsd = obj.optDouble("grossAmountUsd", 0.0),
        platformFeeUsd = obj.optDouble("platformFeeUsd", 0.0),
        taxWithheldUsd = obj.optDouble("taxWithheldUsd", 0.0),
        artistNetUsd = obj.optDouble("artistNetUsd", 0.0),
        platformNetUsd = obj.optDouble("platformNetUsd", 0.0),
        verificationStatus = obj.optString("verificationStatus"),
        createdAtMs = obj.optLong("createdAtMs", 0L)
    )

    fun parsePool(obj: JSONObject): AdRevenuePoolDistribution = AdRevenuePoolDistribution(
        poolId = obj.optString("poolId"),
        periodKey = obj.optString("periodKey"),
        verifiedAdMobRevenueUsd = obj.optDouble("verifiedAdMobRevenueUsd", 0.0),
        artistPoolSharePct = obj.optDouble("artistPoolSharePct", 70.0),
        platformSharePct = obj.optDouble("platformSharePct", 30.0),
        artistPoolTotalUsd = obj.optDouble("artistPoolTotalUsd", 0.0),
        platformNetUsd = obj.optDouble("platformNetUsd", 0.0),
        totalEligibleDownloads = obj.optInt("totalEligibleDownloads", 0),
        distributionFormula = obj.optString("distributionFormula"),
        allocatedArtistCount = obj.optInt("allocatedArtistCount", 0),
        createdAtMs = obj.optLong("createdAtMs", 0L)
    )

    fun parsePayoutProvider(obj: JSONObject): PayoutProviderCapability = PayoutProviderCapability(
        providerId = obj.optString("providerId"),
        displayName = obj.optString("displayName"),
        configured = obj.optBoolean("configured", false),
        supportedCurrencies = obj.optJSONArray("supportedCurrencies").toStringList(),
        note = obj.optString("note")
    )

    fun parsePayoutAccount(obj: JSONObject): PayoutAccount = PayoutAccount(
        accountId = obj.optString("accountId"),
        artistId = obj.optString("artistId"),
        countryCode = obj.optString("countryCode"),
        currencyCode = obj.optString("currencyCode"),
        providerId = obj.optString("providerId"),
        accountHolderName = obj.optString("accountHolderName"),
        maskedDestination = obj.optString("maskedDestination"),
        isVerified = obj.optBoolean("isVerified", false)
    )

    fun parseWithdrawal(obj: JSONObject): WithdrawalRequest = WithdrawalRequest(
        withdrawalId = obj.optString("withdrawalId"),
        artistId = obj.optString("artistId"),
        countryCode = obj.optString("countryCode"),
        currencyCode = obj.optString("currencyCode"),
        providerId = obj.optString("providerId"),
        amountUsd = obj.optDouble("amountUsd", 0.0),
        status = parseWithdrawalStatus(obj.optString("status", "PENDING")),
        providerPayoutRef = obj.optString("providerPayoutRef"),
        providerConfirmed = obj.optBoolean("providerConfirmed", false),
        adminNotes = obj.optString("adminNotes"),
        createdAtMs = obj.optLong("createdAtMs", 0L),
        paidAtMs = obj.optLong("paidAtMs", 0L)
    )

    fun parseReport(obj: JSONObject): MusicReport = MusicReport(
        reportId = obj.optString("reportId"),
        reporterUid = obj.optString("reporterUid"),
        trackId = obj.optString("trackId"),
        artistId = obj.optString("artistId"),
        reason = obj.optString("reason"),
        details = obj.optString("details"),
        status = obj.optString("status", "OPEN"),
        reviewNotes = obj.optString("reviewNotes"),
        createdAtMs = obj.optLong("createdAtMs", 0L)
    )

    fun parseAuditLog(obj: JSONObject): AdminAuditLog = AdminAuditLog(
        logId = obj.optString("logId"),
        actorUid = obj.optString("actorUid"),
        action = obj.optString("action"),
        targetType = obj.optString("targetType"),
        targetId = obj.optString("targetId"),
        summary = obj.optString("summary"),
        createdAtMs = obj.optLong("createdAtMs", 0L)
    )

    private inline fun <T : Any> JSONArray?.mapObjects(transform: (JSONObject) -> T?): List<T> {
        if (this == null) return emptyList()
        val out = ArrayList<T>(length())
        for (i in 0 until length()) {
            optJSONObject(i)?.let { obj ->
                transform(obj)?.let { out.add(it) }
            }
        }
        return out
    }

    fun parseLivestream(obj: JSONObject): MusicLivestream = MusicLivestream(
        streamId = obj.optString("streamId"),
        artistId = obj.optString("artistId"),
        artistName = obj.optString("artistName"),
        title = obj.optString("title"),
        genre = obj.optString("genre"),
        streamUrl = obj.optString("streamUrl"),
        status = obj.optString("status", "LIVE"),
        viewerCount = obj.optInt("viewerCount", 0),
        peakViewers = obj.optInt("peakViewers", 0),
        startedAtMs = obj.optLong("startedAtMs", 0L),
        endedAtMs = obj.optLong("endedAtMs", 0L)
    )

    fun parseHomeState(data: JSONObject): MusicHomeState = MusicHomeState(
        role = parseEnumRole(data.optString("role", "LISTENER")),
        artistStatus = parseArtistStatus(data.optString("artistStatus", "NONE")),
        isAdmin = data.optBoolean("isAdmin", false),
        artistProfile = parseArtistProfile(data.optJSONObject("artistProfile")),
        latestApplication = parseApplication(data.optJSONObject("latestApplication")),
        royaltySettings = parseRoyaltySettings(data.optJSONObject("royaltySettings")),
        genres = data.optJSONArray("genres").mapObjects(::parseGenre),
        trendingTracks = data.optJSONArray("trendingTracks").mapObjects(::parseTrack),
        recentTracks = data.optJSONArray("recentTracks").mapObjects(::parseTrack),
        mostDownloadedTracks = data.optJSONArray("mostDownloadedTracks").mapObjects(::parseTrack),
        mostStreamedTracks = data.optJSONArray("mostStreamedTracks").mapObjects(::parseTrack),
        recommendations = data.optJSONArray("recommendations").mapObjects(::parseTrack),
        popularArtists = data.optJSONArray("popularArtists").mapObjects(::parseArtistProfile),
        albums = data.optJSONArray("albums").mapObjects(::parseAlbum),
        livestreams = data.optJSONArray("livestreams").mapObjects(::parseLivestream),
        likedTrackIds = data.optJSONArray("likedTrackIds").toStringList().toSet(),
        followedArtistIds = data.optJSONArray("followedArtistIds").toStringList().toSet(),
        playlists = data.optJSONArray("playlists").mapObjects(::parsePlaylist),
        listeningHistory = data.optJSONArray("listeningHistory").mapObjects(::parseHistory),
        entitledTrackIds = data.optJSONArray("entitledTrackIds").toStringList().toSet(),
        downloads = data.optJSONArray("downloads").mapObjects(::parseDownloadEvent)
    )

    fun parseArtistDashboard(data: JSONObject): ArtistDashboardState {
        val followerUids = mutableListOf<String>()
        val followersArr = data.optJSONArray("followers")
        if (followersArr != null) {
            for (i in 0 until followersArr.length()) {
                val item = followersArr.optJSONObject(i)
                val uid = item?.optString("followerUid").orEmpty()
                if (uid.isNotBlank()) followerUids.add(uid)
            }
        }
        return ArtistDashboardState(
            artistStatus = parseArtistStatus(data.optString("artistStatus", "NONE")),
            latestApplication = parseApplication(data.optJSONObject("latestApplication")),
            profile = parseArtistProfile(data.optJSONObject("profile")),
            wallet = parseWallet(data.optJSONObject("wallet")),
            tracks = data.optJSONArray("tracks").mapObjects(::parseTrack),
            albums = data.optJSONArray("albums").mapObjects(::parseAlbum),
            earnings = data.optJSONArray("earnings").mapObjects(::parseEarningEntry),
            withdrawals = data.optJSONArray("withdrawals").mapObjects(::parseWithdrawal),
            payoutAccounts = data.optJSONArray("payoutAccounts").mapObjects(::parsePayoutAccount),
            payoutProviders = data.optJSONArray("payoutProviders").mapObjects(::parsePayoutProvider),
            followerUids = followerUids,
            royaltySettings = parseRoyaltySettings(data.optJSONObject("royaltySettings")),
            adRevenuePools = data.optJSONArray("adRevenuePools").mapObjects(::parsePool),
            monthlyPerformance = data.optJSONArray("monthlyPerformance").mapObjects { m ->
                MonthlyArtistStat(
                    monthKey = m.optString("monthKey"),
                    earningsUsd = m.optDouble("earningsUsd", 0.0),
                    streams = m.optInt("streams", 0),
                    downloads = m.optInt("downloads", 0)
                )
            },
            popularTracks = data.optJSONArray("popularTracks").mapObjects(::parseTrack),
            livestreams = data.optJSONArray("livestreams").mapObjects(::parseLivestream)
        )
    }

    fun parseAdminState(data: JSONObject): MusicAdminState = MusicAdminState(
        applications = data.optJSONArray("applications").mapObjects(::parseApplication),
        artists = data.optJSONArray("artists").mapObjects(::parseArtistProfile),
        tracks = data.optJSONArray("tracks").mapObjects(::parseTrack),
        genres = data.optJSONArray("genres").mapObjects(::parseGenre),
        royaltySettings = parseRoyaltySettings(data.optJSONObject("royaltySettings")),
        purchases = data.optJSONArray("purchases").mapObjects(::parsePurchase),
        withdrawals = data.optJSONArray("withdrawals").mapObjects(::parseWithdrawal),
        reports = data.optJSONArray("reports").mapObjects(::parseReport),
        adRevenuePools = data.optJSONArray("adRevenuePools").mapObjects(::parsePool),
        auditLogs = data.optJSONArray("auditLogs").mapObjects(::parseAuditLog),
        unallocatedAdDownloadsCount = data.optInt("unallocatedAdDownloadsCount", 0),
        payoutProviders = data.optJSONArray("payoutProviders").mapObjects(::parsePayoutProvider)
    )
}
