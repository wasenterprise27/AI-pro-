package com.example.music

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.example.monetization.UmeApiResult
import com.example.monetization.UmeBackendRepository
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class PickedAudioFile(
    val uri: Uri,
    val fileName: String,
    val mimeType: String,
    val format: AudioFormat,
    val bytes: ByteArray,
    val sha256: String
)

data class PickedArtworkFile(
    val uri: Uri,
    val mimeType: String,
    val bytes: ByteArray
)

object MusicRepository {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .build()

    private suspend fun fetchFreshIdToken(): String? {
        val user = FirebaseAuth.getInstance().currentUser ?: return null
        return try {
            user.getIdToken(false).await().token
        } catch (_: Exception) {
            null
        }
    }

    fun buildStreamUrl(trackId: String): String =
        "${UmeBackendRepository.resolveFunctionsBaseUrl()}/msStreamAudio?trackId=${java.net.URLEncoder.encode(trackId, "UTF-8")}"

    fun buildArtworkUrl(trackId: String): String =
        "${UmeBackendRepository.resolveFunctionsBaseUrl()}/msGetArtwork?trackId=${java.net.URLEncoder.encode(trackId, "UTF-8")}"

    suspend fun fetchFreshTokenBlockingSafe(): String? = withContext(Dispatchers.IO) {
        fetchFreshIdToken()
    }

    private suspend fun postJson(
        endpoint: String,
        body: JSONObject = JSONObject(),
        onUploadProgress: ((Float) -> Unit)? = null
    ): UmeApiResult<JSONObject> = withContext(Dispatchers.IO) {
        val token = fetchFreshIdToken()
            ?: return@withContext UmeApiResult.Error("Sign in first to access the Music Platform.", 401)
        try {
            val payloadBytes = body.toString().toByteArray(Charsets.UTF_8)
            val reqBody: RequestBody = object : RequestBody() {
                override fun contentType() = jsonMediaType
                override fun contentLength() = payloadBytes.size.toLong()
                override fun writeTo(sink: BufferedSink) {
                    val chunkSize = 16 * 1024
                    var offset = 0
                    val total = payloadBytes.size.coerceAtLeast(1)
                    while (offset < payloadBytes.size) {
                        val len = minOf(chunkSize, payloadBytes.size - offset)
                        sink.write(payloadBytes, offset, len)
                        offset += len
                        onUploadProgress?.invoke((offset.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                    }
                }
            }

            val req = Request.Builder()
                .url("${UmeBackendRepository.resolveFunctionsBaseUrl()}/$endpoint")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Accept", "application/json")
                .post(reqBody)
                .build()

            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val trimmed = raw.trimStart()
                if (trimmed.startsWith("<")) {
                    val hint = if (res.code == 404) "Function '$endpoint' is not deployed yet on Cloud Functions."
                    else "Server returned HTML error page (${res.code})."
                    return@withContext UmeApiResult.Error(hint, res.code)
                }
                val json = if (raw.isBlank()) JSONObject() else runCatching { JSONObject(raw) }.getOrNull()
                    ?: return@withContext UmeApiResult.Error("Invalid server JSON (${res.code}).", res.code)

                if (!res.isSuccessful || !json.optBoolean("ok", false)) {
                    val errObj = json.optJSONObject("error")
                    val msg = errObj?.optString("message")?.ifBlank { null }
                        ?: json.optString("message").ifBlank { "Music service error (${res.code})." }
                    return@withContext UmeApiResult.Error(msg, res.code)
                }
                UmeApiResult.Success(json.optJSONObject("data") ?: JSONObject())
            }
        } catch (e: Exception) {
            UmeApiResult.Error("Network error: ${e.message ?: "Unable to connect"}", -1)
        }
    }

    // ===================== URI FILE READERS (ZERO BROAD STORAGE PERMISSIONS) =====================

    suspend fun readAudioFromUri(context: Context, uri: Uri): Result<PickedAudioFile> = withContext(Dispatchers.IO) {
        runCatching {
            val cr = context.contentResolver
            var displayName = "track.mp3"
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) displayName = c.getString(idx) ?: displayName
                }
            }
            val mimeType = cr.getType(uri) ?: "audio/mpeg"
            val bytes = cr.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Unable to read selected audio file.")
            require(bytes.size >= 128) { "Selected audio file is empty or too small." }
            require(bytes.size <= 15 * 1024 * 1024) { "Audio exceeds 15 MB direct-upload limit (${bytes.size / (1024 * 1024)} MB)." }
            val format = MusicPricingLogic.detectAudioFormat(displayName, mimeType)
                ?: error("Unsupported audio format. Pick MP3, WAV, FLAC, or AAC/M4A.")
            PickedAudioFile(
                uri = uri,
                fileName = displayName,
                mimeType = mimeType,
                format = format,
                bytes = bytes,
                sha256 = MusicPricingLogic.sha256Hex(bytes)
            )
        }
    }

    suspend fun readArtworkFromUri(context: Context, uri: Uri): Result<PickedArtworkFile> = withContext(Dispatchers.IO) {
        runCatching {
            val cr = context.contentResolver
            val mimeType = cr.getType(uri) ?: "image/jpeg"
            val bytes = cr.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Unable to read selected artwork image.")
            require(bytes.size <= 3 * 1024 * 1024) { "Cover artwork must be 3 MB or smaller." }
            PickedArtworkFile(uri = uri, mimeType = mimeType, bytes = bytes)
        }
    }

    // ===================== DISCOVERY, LIBRARY & STREAMING =====================

    suspend fun getHome(query: String = "", genre: String = ""): UmeApiResult<MusicHomeState> {
        val body = JSONObject().apply {
            if (query.isNotBlank()) put("query", query)
            if (genre.isNotBlank()) put("genre", genre)
        }
        return when (val r = postJson("msGetHome", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(MusicJsonParser.parseHomeState(r.data))
            is UmeApiResult.Error -> r
        }
    }

    suspend fun getArtistPage(artistId: String): UmeApiResult<ArtistPageData> {
        return when (val r = postJson("msGetArtistPage", JSONObject().put("artistId", artistId))) {
            is UmeApiResult.Success -> {
                val profile = MusicJsonParser.parseArtistProfile(r.data.optJSONObject("artist"))
                    ?: return UmeApiResult.Error("Artist profile missing", 404)
                val tracksArr = r.data.optJSONArray("tracks")
                val tracks = buildList {
                    if (tracksArr != null) for (i in 0 until tracksArr.length()) {
                        tracksArr.optJSONObject(i)?.let { add(MusicJsonParser.parseTrack(it)) }
                    }
                }
                val albumsArr = r.data.optJSONArray("albums")
                val albums = buildList {
                    if (albumsArr != null) for (i in 0 until albumsArr.length()) {
                        albumsArr.optJSONObject(i)?.let { add(MusicJsonParser.parseAlbum(it)) }
                    }
                }
                UmeApiResult.Success(
                    ArtistPageData(
                        artist = profile,
                        isFollowing = r.data.optBoolean("isFollowing", false),
                        tracks = tracks,
                        albums = albums
                    )
                )
            }
            is UmeApiResult.Error -> r
        }
    }

    suspend fun toggleFollow(artistId: String): UmeApiResult<Pair<Boolean, Int>> =
        when (val r = postJson("msToggleFollow", JSONObject().put("artistId", artistId))) {
            is UmeApiResult.Success -> UmeApiResult.Success(
                r.data.optBoolean("following", false) to r.data.optInt("followersCount", 0)
            )
            is UmeApiResult.Error -> r
        }

    suspend fun toggleLike(trackId: String): UmeApiResult<Pair<Boolean, Int>> =
        when (val r = postJson("msToggleLike", JSONObject().put("trackId", trackId))) {
            is UmeApiResult.Success -> UmeApiResult.Success(
                r.data.optBoolean("liked", false) to r.data.optInt("likesCount", 0)
            )
            is UmeApiResult.Error -> r
        }

    suspend fun managePlaylist(
        action: String,
        playlistId: String = "",
        name: String = "",
        description: String = "",
        trackId: String = ""
    ): UmeApiResult<MusicPlaylist?> {
        val body = JSONObject().apply {
            put("action", action)
            if (playlistId.isNotBlank()) put("playlistId", playlistId)
            if (name.isNotBlank()) put("name", name)
            if (description.isNotBlank()) put("description", description)
            if (trackId.isNotBlank()) put("trackId", trackId)
        }
        return when (val r = postJson("msManagePlaylist", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(
                r.data.optJSONObject("playlist")?.let { MusicJsonParser.parsePlaylist(it) }
            )
            is UmeApiResult.Error -> r
        }
    }

    suspend fun recordStreamEvent(trackId: String, sessionId: String, playedSeconds: Int): UmeApiResult<Boolean> {
        val body = JSONObject().apply {
            put("trackId", trackId)
            put("sessionId", sessionId)
            put("playedSeconds", playedSeconds)
        }
        return when (val r = postJson("msRecordStreamEvent", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(r.data.optBoolean("accepted", false))
            is UmeApiResult.Error -> r
        }
    }

    // ===================== DOWNLOADS, PURCHASES & OFFLINE STORAGE =====================

    suspend fun requestDownload(trackId: String): UmeApiResult<Boolean> =
        when (val r = postJson("msRequestDownload", JSONObject().put("trackId", trackId))) {
            is UmeApiResult.Success -> UmeApiResult.Success(r.data.optBoolean("unlocked", false))
            is UmeApiResult.Error -> r
        }

    suspend fun verifyRewardedDownload(
        trackId: String,
        nonce: String,
        adUnitId: String
    ): UmeApiResult<Boolean> {
        val body = JSONObject().apply {
            put("trackId", trackId)
            put("nonce", nonce)
            put("adUnitId", adUnitId)
            put("adPlaybackCompleted", true)
        }
        return when (val r = postJson("msVerifyRewardedDownload", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(r.data.optBoolean("unlocked", false))
            is UmeApiResult.Error -> r
        }
    }

    suspend fun verifyMusicPurchase(
        targetType: String,
        targetId: String,
        productId: String,
        purchaseToken: String,
        orderId: String,
        packageName: String,
        reportedAmountUsd: Double,
        currencyCode: String
    ): UmeApiResult<MusicPurchaseTransaction> {
        val body = JSONObject().apply {
            put("targetType", targetType)
            put("targetId", targetId)
            put("productId", productId)
            put("purchaseToken", purchaseToken)
            put("orderId", orderId)
            put("packageName", packageName)
            put("reportedAmountUsd", reportedAmountUsd)
            put("currencyCode", currencyCode)
        }
        return when (val r = postJson("msVerifyMusicPurchase", body)) {
            is UmeApiResult.Success -> {
                val pObj = r.data.optJSONObject("purchase") ?: return UmeApiResult.Error("Purchase response malformed", 500)
                UmeApiResult.Success(MusicJsonParser.parsePurchase(pObj))
            }
            is UmeApiResult.Error -> r
        }
    }

    suspend fun downloadAudioBinaryOffline(context: Context, track: MusicTrack): Result<LocalDownloadedTrack> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = fetchFreshIdToken() ?: error("Authentication expired. Please sign in again.")
                val url = "${UmeBackendRepository.resolveFunctionsBaseUrl()}/msDownloadAudio?trackId=${java.net.URLEncoder.encode(track.trackId, "UTF-8")}"
                val req = Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer $token")
                    .get()
                    .build()

                val bytes = client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) {
                        val errStr = res.body?.string().orEmpty()
                        val msg = runCatching {
                            JSONObject(errStr).optJSONObject("error")?.optString("message")
                        }.getOrNull()?.takeIf { !it.isNullOrBlank() } ?: "Download failed (${res.code})."
                        error(msg)
                    }
                    res.body?.bytes() ?: error("Empty download payload.")
                }

                val dir = File(context.filesDir, "music_downloads").apply { mkdirs() }
                val ext = track.audioFormat.name.lowercase()
                val outFile = File(dir, "${track.trackId}.$ext")
                outFile.writeBytes(bytes)

                val item = LocalDownloadedTrack(
                    trackId = track.trackId,
                    title = track.title,
                    artistName = track.artistName,
                    genre = track.genre,
                    audioFormat = track.audioFormat.name,
                    localFilePath = outFile.absolutePath,
                    durationSeconds = track.durationSeconds,
                    downloadedAtMs = System.currentTimeMillis()
                )
                upsertLocalDownloadManifest(context, item)
                item
            }
        }

    fun listLocalDownloads(context: Context): List<LocalDownloadedTrack> {
        val manifest = File(File(context.filesDir, "music_downloads"), "manifest.json")
        if (!manifest.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(manifest.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val path = o.optString("localFilePath")
                    if (File(path).exists()) {
                        add(
                            LocalDownloadedTrack(
                                trackId = o.optString("trackId"),
                                title = o.optString("title"),
                                artistName = o.optString("artistName"),
                                genre = o.optString("genre"),
                                audioFormat = o.optString("audioFormat", "MP3"),
                                localFilePath = path,
                                durationSeconds = o.optInt("durationSeconds", 0),
                                downloadedAtMs = o.optLong("downloadedAtMs", 0L)
                            )
                        )
                    }
                }
            }.sortedByDescending { it.downloadedAtMs }
        }.getOrDefault(emptyList())
    }

    private fun upsertLocalDownloadManifest(context: Context, item: LocalDownloadedTrack) {
        val dir = File(context.filesDir, "music_downloads").apply { mkdirs() }
        val manifest = File(dir, "manifest.json")
        val current = listLocalDownloads(context).filterNot { it.trackId == item.trackId } + item
        val arr = JSONArray()
        current.forEach { d ->
            arr.put(
                JSONObject().apply {
                    put("trackId", d.trackId)
                    put("title", d.title)
                    put("artistName", d.artistName)
                    put("genre", d.genre)
                    put("audioFormat", d.audioFormat)
                    put("localFilePath", d.localFilePath)
                    put("durationSeconds", d.durationSeconds)
                    put("downloadedAtMs", d.downloadedAtMs)
                }
            )
        }
        manifest.writeText(arr.toString())
    }

    // ===================== ARTIST STUDIO & UPLOADS =====================

    suspend fun applyAsArtist(
        stageName: String,
        legalName: String,
        bio: String,
        countryCode: String,
        preferredCurrency: String,
        primaryGenre: String,
        portfolioUrl: String,
        distributionRightsConfirmed: Boolean
    ): UmeApiResult<ArtistApplication> {
        val body = JSONObject().apply {
            put("stageName", stageName)
            put("legalName", legalName)
            put("bio", bio)
            put("countryCode", countryCode)
            put("preferredCurrency", preferredCurrency)
            put("primaryGenre", primaryGenre)
            put("portfolioUrl", portfolioUrl)
            put("distributionRightsConfirmed", distributionRightsConfirmed)
        }
        return when (val r = postJson("msApplyArtist", body)) {
            is UmeApiResult.Success -> {
                val app = MusicJsonParser.parseApplication(r.data.optJSONObject("application"))
                    ?: return UmeApiResult.Error("Invalid application response", 500)
                UmeApiResult.Success(app)
            }
            is UmeApiResult.Error -> r
        }
    }

    suspend fun getArtistDashboard(): UmeApiResult<ArtistDashboardState> =
        when (val r = postJson("msGetArtistDashboard")) {
            is UmeApiResult.Success -> UmeApiResult.Success(MusicJsonParser.parseArtistDashboard(r.data))
            is UmeApiResult.Error -> r
        }

    suspend fun updateArtistProfile(
        stageName: String,
        bio: String,
        countryCode: String,
        preferredCurrency: String,
        primaryGenre: String,
        socialLink: String,
        notifyOnEarning: Boolean,
        notifyOnModeration: Boolean
    ): UmeApiResult<ArtistProfile> {
        val body = JSONObject().apply {
            put("stageName", stageName)
            put("bio", bio)
            put("countryCode", countryCode)
            put("preferredCurrency", preferredCurrency)
            put("primaryGenre", primaryGenre)
            put("socialLink", socialLink)
            put("notifyOnEarning", notifyOnEarning)
            put("notifyOnModeration", notifyOnModeration)
        }
        return when (val r = postJson("msUpdateArtistProfile", body)) {
            is UmeApiResult.Success -> {
                val prof = MusicJsonParser.parseArtistProfile(r.data.optJSONObject("profile"))
                    ?: return UmeApiResult.Error("Invalid profile update", 500)
                UmeApiResult.Success(prof)
            }
            is UmeApiResult.Error -> r
        }
    }

    suspend fun saveAlbum(
        albumId: String = "",
        title: String,
        description: String,
        genre: String,
        releaseDate: String,
        accessRule: TrackAccessRule,
        priceUsd: Double,
        playProductId: String
    ): UmeApiResult<MusicAlbum> {
        val body = JSONObject().apply {
            if (albumId.isNotBlank()) put("albumId", albumId)
            put("title", title)
            put("description", description)
            put("genre", genre)
            put("releaseDate", releaseDate)
            put("accessRule", accessRule.name)
            put("priceUsd", priceUsd)
            put("playProductId", playProductId)
        }
        return when (val r = postJson("msSaveAlbum", body)) {
            is UmeApiResult.Success -> {
                val alb = r.data.optJSONObject("album")?.let { MusicJsonParser.parseAlbum(it) }
                    ?: return UmeApiResult.Error("Invalid album response", 500)
                UmeApiResult.Success(alb)
            }
            is UmeApiResult.Error -> r
        }
    }

    suspend fun initiateTrackUpload(
        title: String,
        albumId: String,
        albumTitle: String,
        genre: String,
        description: String,
        releaseDate: String,
        audioFormat: AudioFormat,
        fileSizeBytes: Int,
        audioSha256: String,
        durationSeconds: Int,
        accessRule: TrackAccessRule,
        priceUsd: Double,
        playProductId: String,
        distributionRightsConfirmed: Boolean
    ): UmeApiResult<MusicTrack> {
        val body = JSONObject().apply {
            put("title", title)
            put("albumId", albumId)
            put("albumTitle", albumTitle.ifBlank { "Single" })
            put("genre", genre)
            put("description", description)
            put("releaseDate", releaseDate)
            put("audioFormat", audioFormat.name)
            put("fileSizeBytes", fileSizeBytes)
            put("audioSha256", audioSha256)
            put("durationSeconds", durationSeconds)
            put("accessRule", accessRule.name)
            put("priceUsd", priceUsd)
            put("playProductId", playProductId)
            put("distributionRightsConfirmed", distributionRightsConfirmed)
        }
        return when (val r = postJson("msInitiateTrackUpload", body)) {
            is UmeApiResult.Success -> {
                val track = r.data.optJSONObject("track")?.let { MusicJsonParser.parseTrack(it) }
                    ?: return UmeApiResult.Error("Invalid initiate upload response", 500)
                UmeApiResult.Success(track)
            }
            is UmeApiResult.Error -> r
        }
    }

    suspend fun uploadTrackMedia(
        trackId: String,
        audio: PickedAudioFile,
        artwork: PickedArtworkFile?,
        onProgress: (Float) -> Unit
    ): UmeApiResult<MusicTrack> {
        val body = JSONObject().apply {
            put("trackId", trackId)
            put("audioBase64", Base64.encodeToString(audio.bytes, Base64.NO_WRAP))
            put("audioMimeType", audio.mimeType)
            if (artwork != null) {
                put("artworkBase64", Base64.encodeToString(artwork.bytes, Base64.NO_WRAP))
                put("artworkMimeType", artwork.mimeType)
            }
        }
        return when (val r = postJson("msUploadTrackMedia", body, onProgress)) {
            is UmeApiResult.Success -> {
                val track = r.data.optJSONObject("track")?.let { MusicJsonParser.parseTrack(it) }
                    ?: return UmeApiResult.Error("Invalid upload media response", 500)
                UmeApiResult.Success(track)
            }
            is UmeApiResult.Error -> r
        }
    }

    suspend fun retryTrackUpload(trackId: String): UmeApiResult<Boolean> =
        when (val r = postJson("msRetryTrackUpload", JSONObject().put("trackId", trackId))) {
            is UmeApiResult.Success -> UmeApiResult.Success(r.data.optBoolean("needsReupload", false))
            is UmeApiResult.Error -> r
        }

    suspend fun updateTrack(
        trackId: String,
        title: String,
        genre: String,
        description: String,
        accessRule: TrackAccessRule,
        priceUsd: Double,
        playProductId: String
    ): UmeApiResult<MusicTrack> {
        val body = JSONObject().apply {
            put("trackId", trackId)
            put("title", title)
            put("genre", genre)
            put("description", description)
            put("accessRule", accessRule.name)
            put("priceUsd", priceUsd)
            put("playProductId", playProductId)
        }
        return when (val r = postJson("msUpdateTrack", body)) {
            is UmeApiResult.Success -> {
                val track = r.data.optJSONObject("track")?.let { MusicJsonParser.parseTrack(it) }
                    ?: return UmeApiResult.Error("Invalid track response", 500)
                UmeApiResult.Success(track)
            }
            is UmeApiResult.Error -> r
        }
    }

    suspend fun deleteTrack(trackId: String): UmeApiResult<Boolean> =
        when (val r = postJson("msDeleteTrack", JSONObject().put("trackId", trackId))) {
            is UmeApiResult.Success -> UmeApiResult.Success(r.data.optBoolean("deleted", true))
            is UmeApiResult.Error -> r
        }

    suspend fun savePayoutAccount(
        countryCode: String,
        currencyCode: String,
        providerId: String,
        accountHolderName: String,
        accountIdentifier: String
    ): UmeApiResult<PayoutAccount> {
        val body = JSONObject().apply {
            put("countryCode", countryCode)
            put("currencyCode", currencyCode)
            put("providerId", providerId)
            put("accountHolderName", accountHolderName)
            put("accountIdentifier", accountIdentifier)
        }
        return when (val r = postJson("msSavePayoutAccount", body)) {
            is UmeApiResult.Success -> {
                val poa = r.data.optJSONObject("account")?.let { MusicJsonParser.parsePayoutAccount(it) }
                    ?: return UmeApiResult.Error("Invalid payout account response", 500)
                UmeApiResult.Success(poa)
            }
            is UmeApiResult.Error -> r
        }
    }

    suspend fun requestWithdrawal(
        payoutAccountId: String,
        amountUsd: Double,
        idempotencyKey: String
    ): UmeApiResult<WithdrawalRequest> {
        val body = JSONObject().apply {
            put("payoutAccountId", payoutAccountId)
            put("amountUsd", amountUsd)
            put("idempotencyKey", idempotencyKey)
        }
        return when (val r = postJson("msRequestWithdrawal", body)) {
            is UmeApiResult.Success -> {
                val w = r.data.optJSONObject("withdrawal")?.let { MusicJsonParser.parseWithdrawal(it) }
                    ?: return UmeApiResult.Error("Invalid withdrawal response", 500)
                UmeApiResult.Success(w)
            }
            is UmeApiResult.Error -> r
        }
    }

    suspend fun reportContent(
        trackId: String,
        reason: String,
        details: String,
        rightsOwnerContact: String
    ): UmeApiResult<MusicReport> {
        val body = JSONObject().apply {
            put("trackId", trackId)
            put("reason", reason)
            put("details", details)
            put("rightsOwnerContact", rightsOwnerContact)
        }
        return when (val r = postJson("msReportContent", body)) {
            is UmeApiResult.Success -> {
                val rep = r.data.optJSONObject("report")?.let { MusicJsonParser.parseReport(it) }
                    ?: return UmeApiResult.Error("Invalid report response", 500)
                UmeApiResult.Success(rep)
            }
            is UmeApiResult.Error -> r
        }
    }

    // ===================== ADMIN GOVERNANCE =====================

    suspend fun adminGetOverview(): UmeApiResult<MusicAdminState> =
        when (val r = postJson("msAdminGetOverview")) {
            is UmeApiResult.Success -> UmeApiResult.Success(MusicJsonParser.parseAdminState(r.data))
            is UmeApiResult.Error -> r
        }

    suspend fun adminReviewArtist(
        applicationId: String = "",
        artistId: String = "",
        action: String,
        notes: String = ""
    ): UmeApiResult<Unit> {
        val body = JSONObject().apply {
            if (applicationId.isNotBlank()) put("applicationId", applicationId)
            if (artistId.isNotBlank()) put("artistId", artistId)
            put("action", action)
            put("notes", notes)
        }
        return when (val r = postJson("msAdminReviewArtist", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(Unit)
            is UmeApiResult.Error -> r
        }
    }

    suspend fun adminModerateTrack(trackId: String, status: String, notes: String = ""): UmeApiResult<Unit> {
        val body = JSONObject().apply {
            put("trackId", trackId)
            put("status", status)
            put("notes", notes)
        }
        return when (val r = postJson("msAdminModerateTrack", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(Unit)
            is UmeApiResult.Error -> r
        }
    }

    suspend fun adminSaveGenre(name: String, active: Boolean): UmeApiResult<Unit> {
        val body = JSONObject().apply {
            put("name", name)
            put("active", active)
        }
        return when (val r = postJson("msAdminSaveGenre", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(Unit)
            is UmeApiResult.Error -> r
        }
    }

    suspend fun adminUpdateRoyaltySettings(settings: RoyaltySettings): UmeApiResult<RoyaltySettings> {
        val body = JSONObject().apply {
            put("adRevenueArtistPoolPct", settings.adRevenueArtistPoolPct)
            put("adRevenuePlatformPct", settings.adRevenuePlatformPct)
            put("paidDownloadArtistPct", settings.paidDownloadArtistPct)
            put("paidDownloadPlatformPct", settings.paidDownloadPlatformPct)
            put("estimatedStoreFeePct", settings.estimatedStoreFeePct)
            put("estimatedTaxReservePct", settings.estimatedTaxReservePct)
            put("minimumWithdrawalUsd", settings.minimumWithdrawalUsd)
            put("requireVerifiedPayoutAccount", settings.requireVerifiedPayoutAccount)
            put("minValidStreamSeconds", settings.minValidStreamSeconds)
            put("streamDedupeWindowSeconds", settings.streamDedupeWindowSeconds)
            put("maxDailyStreamsPerUserPerTrack", settings.maxDailyStreamsPerUserPerTrack)
        }
        return when (val r = postJson("msAdminUpdateRoyaltySettings", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(
                MusicJsonParser.parseRoyaltySettings(r.data.optJSONObject("royaltySettings"))
            )
            is UmeApiResult.Error -> r
        }
    }

    suspend fun adminRecordAdRevenuePool(periodKey: String, verifiedAdMobRevenueUsd: Double): UmeApiResult<AdRevenuePoolDistribution> {
        val body = JSONObject().apply {
            put("periodKey", periodKey)
            put("verifiedAdMobRevenueUsd", verifiedAdMobRevenueUsd)
        }
        return when (val r = postJson("msAdminRecordAdRevenuePool", body)) {
            is UmeApiResult.Success -> {
                val dist = r.data.optJSONObject("distribution")?.let { MusicJsonParser.parsePool(it) }
                    ?: return UmeApiResult.Error("Invalid pool response", 500)
                UmeApiResult.Success(dist)
            }
            is UmeApiResult.Error -> r
        }
    }

    suspend fun adminHandlePaymentAdjustment(purchaseTxId: String, status: String, reason: String): UmeApiResult<Unit> {
        val body = JSONObject().apply {
            put("purchaseTxId", purchaseTxId)
            put("status", status)
            put("reason", reason)
        }
        return when (val r = postJson("msAdminPaymentAdjustment", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(Unit)
            is UmeApiResult.Error -> r
        }
    }

    suspend fun adminProcessWithdrawal(
        withdrawalId: String,
        action: String,
        providerPayoutRef: String = "",
        providerConfirmed: Boolean = false,
        adminNotes: String = ""
    ): UmeApiResult<Unit> {
        val body = JSONObject().apply {
            put("withdrawalId", withdrawalId)
            put("action", action)
            put("providerPayoutRef", providerPayoutRef)
            put("providerConfirmed", providerConfirmed)
            put("adminNotes", adminNotes)
        }
        return when (val r = postJson("msAdminProcessWithdrawal", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(Unit)
            is UmeApiResult.Error -> r
        }
    }

    suspend fun adminResolveReport(reportId: String, status: String, reviewNotes: String = ""): UmeApiResult<Unit> {
        val body = JSONObject().apply {
            put("reportId", reportId)
            put("status", status)
            put("reviewNotes", reviewNotes)
        }
        return when (val r = postJson("msAdminResolveReport", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(Unit)
            is UmeApiResult.Error -> r
        }
    }

    // ===================== LIVESTREAMS =====================

    suspend fun startLivestream(
        title: String,
        genre: String,
        streamUrl: String = ""
    ): UmeApiResult<MusicLivestream> {
        val body = JSONObject().apply {
            put("title", title.trim())
            put("genre", genre.trim().ifBlank { "Afrobeats" })
            put("streamUrl", streamUrl.trim())
        }
        return when (val r = postJson("msStartLivestream", body)) {
            is UmeApiResult.Success -> {
                val stream = r.data.optJSONObject("livestream")?.let { MusicJsonParser.parseLivestream(it) }
                    ?: return UmeApiResult.Error("Invalid livestream response", 500)
                UmeApiResult.Success(stream)
            }
            is UmeApiResult.Error -> r
        }
    }

    suspend fun endLivestream(streamId: String): UmeApiResult<MusicLivestream> {
        val body = JSONObject().put("streamId", streamId.trim())
        return when (val r = postJson("msEndLivestream", body)) {
            is UmeApiResult.Success -> {
                val stream = r.data.optJSONObject("livestream")?.let { MusicJsonParser.parseLivestream(it) }
                    ?: return UmeApiResult.Error("Invalid livestream response", 500)
                UmeApiResult.Success(stream)
            }
            is UmeApiResult.Error -> r
        }
    }

    suspend fun joinLivestream(streamId: String): UmeApiResult<MusicLivestream> {
        val body = JSONObject().put("streamId", streamId.trim())
        return when (val r = postJson("msJoinLivestream", body)) {
            is UmeApiResult.Success -> {
                val stream = r.data.optJSONObject("livestream")?.let { MusicJsonParser.parseLivestream(it) }
                    ?: return UmeApiResult.Error("Invalid livestream response", 500)
                UmeApiResult.Success(stream)
            }
            is UmeApiResult.Error -> r
        }
    }
}
