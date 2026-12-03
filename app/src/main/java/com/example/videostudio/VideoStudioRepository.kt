package com.example.videostudio

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import com.example.monetization.UmeApiResult
import com.example.monetization.UmeBackendRepository
import com.example.monetization.UmeWallet
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

data class CloudVoiceoverResult(
    val audioBytes: ByteArray,
    val mimeType: String,
    val voiceId: String,
    val languageCode: String,
    val wallet: UmeWallet
)

object VideoStudioRepository {
    private const val TAG = "VideoStudioRepository"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private suspend fun getIdToken(forceRefresh: Boolean = false): String? {
        val user = FirebaseAuth.getInstance().currentUser ?: return null
        return try {
            user.getIdToken(forceRefresh).await()?.token
        } catch (e: Exception) {
            Log.w(TAG, "Unable to fetch Firebase ID token: ${e.message}")
            null
        }
    }

    private suspend fun postEnvelope(
        functionName: String,
        payload: JSONObject = JSONObject()
    ): UmeApiResult<JSONObject> = withContext(Dispatchers.IO) {
        val initialToken = getIdToken(false)
            ?: return@withContext UmeApiResult.Error("Please sign in to access AI Video Studio.", 401)
        val url = "${UmeBackendRepository.resolveFunctionsBaseUrl()}/$functionName"
        val bodyStr = payload.toString()

        suspend fun runCall(token: String): UmeApiResult<JSONObject> {
            val req = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Accept", "application/json")
                .post(bodyStr.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            return try {
                client.newCall(req).execute().use { resp ->
                    UmeBackendRepository.parseBackendEnvelope(
                        statusCode = resp.code,
                        contentType = resp.header("Content-Type"),
                        rawBody = resp.body?.string().orEmpty(),
                        functionName = functionName
                    )
                }
            } catch (e: SocketTimeoutException) {
                UmeApiResult.Error("Request to '$functionName' timed out. Please retry.")
            } catch (e: IOException) {
                UmeApiResult.Error("Network error reaching '$functionName': ${e.message ?: "offline"}")
            } catch (e: Exception) {
                UmeApiResult.Error("Unexpected error calling '$functionName': ${e.message ?: "unknown"}")
            }
        }

        val first = runCall(initialToken)
        if (first is UmeApiResult.Error && first.code == 401) {
            val refreshed = getIdToken(true)
            if (!refreshed.isNullOrBlank() && refreshed != initialToken) {
                return@withContext runCall(refreshed)
            }
        }
        first
    }

    suspend fun getCapabilities(): UmeApiResult<VideoStudioCapabilitiesPayload> {
        return when (val env = postEnvelope("vsGetCapabilities")) {
            is UmeApiResult.Success -> {
                val data = env.data.optJSONObject("data") ?: JSONObject()
                UmeApiResult.Success(VideoStudioJsonParser.parseCapabilities(data))
            }
            is UmeApiResult.Error -> env
        }
    }

    suspend fun generateStoryboard(
        workflow: VideoWorkflow,
        ideaOrScript: String,
        productDetails: String,
        targetAudience: String,
        tone: String,
        sceneCount: Int,
        aspectRatio: String,
        idempotencyKey: String
    ): UmeApiResult<Pair<VideoStoryboard, UmeWallet>> {
        val body = JSONObject().apply {
            put("workflow", workflow.apiKey)
            put("ideaOrScript", ideaOrScript)
            put("productDetails", productDetails)
            put("targetAudience", targetAudience)
            put("tone", tone)
            put("sceneCount", sceneCount)
            put("aspectRatio", aspectRatio)
            put("idempotencyKey", idempotencyKey)
        }
        return when (val env = postEnvelope("vsGenerateStoryboard", body)) {
            is UmeApiResult.Success -> {
                val data = env.data.optJSONObject("data") ?: JSONObject()
                val sb = VideoStudioJsonParser.parseStoryboard(data.optJSONObject("storyboard") ?: JSONObject())
                val wallet = VideoStudioJsonParser.parseWallet(data.optJSONObject("wallet"))
                UmeApiResult.Success(sb to wallet)
            }
            is UmeApiResult.Error -> env
        }
    }

    suspend fun updateStoryboard(storyboard: VideoStoryboard): UmeApiResult<VideoStoryboard> {
        val scenesJson = JSONArray()
        storyboard.scenes.forEach { s ->
            scenesJson.put(
                JSONObject().apply {
                    put("sceneNumber", s.sceneNumber)
                    put("durationSeconds", s.durationSeconds)
                    put("cameraAngle", s.cameraAngle)
                    put("cameraMovement", s.cameraMovement)
                    put("lighting", s.lighting)
                    put("environment", s.environment)
                    put("visualPrompt", s.visualPrompt)
                    put("narration", s.narration)
                    put("dialogue", s.dialogue)
                    put("subtitles", s.subtitles)
                    put("sfxCue", s.sfxCue)
                    put("musicCue", s.musicCue)
                    put("transition", s.transition)
                }
            )
        }
        val body = JSONObject().apply {
            put("storyboardId", storyboard.storyboardId)
            put("title", storyboard.title)
            put("storyline", storyboard.storyline)
            put("screenplay", storyboard.screenplay)
            put("characterBible", storyboard.characterBible)
            put("visualConsistencyGuide", storyboard.visualConsistencyGuide)
            put("recommendedStyle", storyboard.recommendedStyle)
            put("recommendedTransitions", JSONArray(storyboard.recommendedTransitions))
            put("suggestedMusicAndSfx", storyboard.suggestedMusicAndSfx)
            put("scenes", scenesJson)
        }
        return when (val env = postEnvelope("vsUpdateStoryboard", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(
                VideoStudioJsonParser.parseStoryboard(env.data.optJSONObject("data") ?: JSONObject())
            )
            is UmeApiResult.Error -> env
        }
    }

    suspend fun approveStoryboard(storyboardId: String): UmeApiResult<VideoStoryboard> {
        return when (val env = postEnvelope("vsApproveStoryboard", JSONObject().put("storyboardId", storyboardId))) {
            is UmeApiResult.Success -> UmeApiResult.Success(
                VideoStudioJsonParser.parseStoryboard(env.data.optJSONObject("data") ?: JSONObject())
            )
            is UmeApiResult.Error -> env
        }
    }

    suspend fun listStoryboards(): UmeApiResult<List<VideoStoryboard>> {
        return when (val env = postEnvelope("vsListStoryboards")) {
            is UmeApiResult.Success -> {
                val arr = env.data.optJSONArray("data") ?: JSONArray()
                UmeApiResult.Success(
                    buildList {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { add(VideoStudioJsonParser.parseStoryboard(it)) }
                        }
                    }
                )
            }
            is UmeApiResult.Error -> env
        }
    }

    suspend fun createVideoJob(
        idempotencyKey: String,
        providerId: String,
        workflow: VideoWorkflow,
        prompt: String,
        approvedStoryboardId: String,
        style: String,
        cameraMotion: String,
        aspectRatio: String,
        resolution: String,
        durationSeconds: Int,
        productDetails: String,
        referenceImageBase64: String,
        referenceImageMimeType: String
    ): UmeApiResult<Pair<VideoJob, UmeWallet>> {
        val body = JSONObject().apply {
            put("idempotencyKey", idempotencyKey)
            put("providerId", providerId)
            put("workflow", workflow.apiKey)
            put("prompt", prompt)
            put("approvedStoryboardId", approvedStoryboardId)
            put("style", style)
            put("cameraMotion", cameraMotion)
            put("aspectRatio", aspectRatio)
            put("resolution", resolution)
            put("durationSeconds", durationSeconds)
            put("productDetails", productDetails)
            put("referenceImageBase64", referenceImageBase64)
            put("referenceImageMimeType", referenceImageMimeType)
        }
        return when (val env = postEnvelope("vsCreateVideoJob", body)) {
            is UmeApiResult.Success -> {
                val data = env.data.optJSONObject("data") ?: JSONObject()
                val job = VideoStudioJsonParser.parseJob(data.optJSONObject("job") ?: JSONObject())
                val wallet = VideoStudioJsonParser.parseWallet(data.optJSONObject("wallet"))
                UmeApiResult.Success(job to wallet)
            }
            is UmeApiResult.Error -> env
        }
    }

    suspend fun pollVideoJob(jobId: String): UmeApiResult<Triple<VideoJob, UmeWallet, VideoProject?>> {
        return when (val env = postEnvelope("vsPollVideoJob", JSONObject().put("jobId", jobId))) {
            is UmeApiResult.Success -> {
                val data = env.data.optJSONObject("data") ?: JSONObject()
                val job = VideoStudioJsonParser.parseJob(data.optJSONObject("job") ?: JSONObject())
                val wallet = VideoStudioJsonParser.parseWallet(data.optJSONObject("wallet"))
                val project = data.optJSONObject("project")?.let { VideoStudioJsonParser.parseProject(it) }
                UmeApiResult.Success(Triple(job, wallet, project))
            }
            is UmeApiResult.Error -> env
        }
    }

    suspend fun cancelVideoJob(jobId: String): UmeApiResult<Pair<VideoJob, UmeWallet>> {
        return when (val env = postEnvelope("vsCancelVideoJob", JSONObject().put("jobId", jobId))) {
            is UmeApiResult.Success -> {
                val data = env.data.optJSONObject("data") ?: JSONObject()
                val job = VideoStudioJsonParser.parseJob(data.optJSONObject("job") ?: JSONObject())
                val wallet = VideoStudioJsonParser.parseWallet(data.optJSONObject("wallet"))
                UmeApiResult.Success(job to wallet)
            }
            is UmeApiResult.Error -> env
        }
    }

    suspend fun listVideoJobs(): UmeApiResult<List<VideoJob>> {
        return when (val env = postEnvelope("vsListVideoJobs")) {
            is UmeApiResult.Success -> {
                val arr = env.data.optJSONArray("data") ?: JSONArray()
                UmeApiResult.Success(
                    buildList {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { add(VideoStudioJsonParser.parseJob(it)) }
                        }
                    }
                )
            }
            is UmeApiResult.Error -> env
        }
    }

    suspend fun synthesizeVoiceoverCloud(
        text: String,
        voiceId: String,
        speakingRate: Float,
        pitchSemitones: Float,
        idempotencyKey: String
    ): UmeApiResult<CloudVoiceoverResult> {
        val body = JSONObject().apply {
            put("text", text)
            put("voiceId", voiceId)
            put("speakingRate", speakingRate.toDouble())
            put("pitchSemitones", pitchSemitones.toDouble())
            put("idempotencyKey", idempotencyKey)
        }
        return when (val env = postEnvelope("vsSynthesizeVoiceover", body)) {
            is UmeApiResult.Success -> {
                val data = env.data.optJSONObject("data") ?: JSONObject()
                val base64Str = data.optString("audioBase64")
                val bytes = Base64.decode(base64Str, Base64.DEFAULT)
                UmeApiResult.Success(
                    CloudVoiceoverResult(
                        audioBytes = bytes,
                        mimeType = data.optString("mimeType", "audio/mpeg"),
                        voiceId = data.optString("voiceId", voiceId),
                        languageCode = data.optString("languageCode", "en-US"),
                        wallet = VideoStudioJsonParser.parseWallet(data.optJSONObject("wallet"))
                    )
                )
            }
            is UmeApiResult.Error -> env
        }
    }

    suspend fun listLibrary(): UmeApiResult<Pair<List<VideoProject>, List<VideoFolder>>> {
        return when (val env = postEnvelope("vsListLibrary")) {
            is UmeApiResult.Success -> {
                val data = env.data.optJSONObject("data") ?: JSONObject()
                val projectsArr = data.optJSONArray("projects") ?: JSONArray()
                val foldersArr = data.optJSONArray("folders") ?: JSONArray()
                val projects = buildList {
                    for (i in 0 until projectsArr.length()) {
                        projectsArr.optJSONObject(i)?.let { add(VideoStudioJsonParser.parseProject(it)) }
                    }
                }
                val folders = buildList {
                    for (i in 0 until foldersArr.length()) {
                        foldersArr.optJSONObject(i)?.let { add(VideoStudioJsonParser.parseFolder(it)) }
                    }
                }
                UmeApiResult.Success(projects to folders)
            }
            is UmeApiResult.Error -> env
        }
    }

    suspend fun saveProject(
        projectId: String?,
        folderId: String,
        title: String,
        workflow: VideoWorkflow,
        providerId: String,
        jobId: String,
        storyboardId: String,
        aspectRatio: String,
        durationSeconds: Int,
        clipCount: Int,
        status: String
    ): UmeApiResult<VideoProject> {
        val body = JSONObject().apply {
            if (!projectId.isNullOrBlank()) put("projectId", projectId)
            put("folderId", folderId)
            put("title", title)
            put("workflow", workflow.apiKey)
            put("providerId", providerId)
            put("jobId", jobId)
            put("storyboardId", storyboardId)
            put("aspectRatio", aspectRatio)
            put("durationSeconds", durationSeconds)
            put("clipCount", clipCount)
            put("status", status)
        }
        return when (val env = postEnvelope("vsSaveProject", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(
                VideoStudioJsonParser.parseProject(env.data.optJSONObject("data") ?: JSONObject())
            )
            is UmeApiResult.Error -> env
        }
    }

    suspend fun deleteProject(projectId: String): UmeApiResult<String> {
        return when (val env = postEnvelope("vsDeleteProject", JSONObject().put("projectId", projectId))) {
            is UmeApiResult.Success -> UmeApiResult.Success(
                env.data.optJSONObject("data")?.optString("deletedProjectId", projectId) ?: projectId
            )
            is UmeApiResult.Error -> env
        }
    }

    suspend fun createFolder(name: String): UmeApiResult<VideoFolder> {
        return when (val env = postEnvelope("vsCreateFolder", JSONObject().put("name", name))) {
            is UmeApiResult.Success -> UmeApiResult.Success(
                VideoStudioJsonParser.parseFolder(env.data.optJSONObject("data") ?: JSONObject())
            )
            is UmeApiResult.Error -> env
        }
    }

    suspend fun deleteFolder(folderId: String): UmeApiResult<String> {
        return when (val env = postEnvelope("vsDeleteFolder", JSONObject().put("folderId", folderId))) {
            is UmeApiResult.Success -> UmeApiResult.Success(
                env.data.optJSONObject("data")?.optString("deletedFolderId", folderId) ?: folderId
            )
            is UmeApiResult.Error -> env
        }
    }

    suspend fun recordExport(projectId: String, idempotencyKey: String): UmeApiResult<Pair<VideoProject, UmeWallet>> {
        val body = JSONObject().apply {
            put("projectId", projectId)
            put("idempotencyKey", idempotencyKey)
        }
        return when (val env = postEnvelope("vsRecordExport", body)) {
            is UmeApiResult.Success -> {
                val data = env.data.optJSONObject("data") ?: JSONObject()
                val project = VideoStudioJsonParser.parseProject(data.optJSONObject("project") ?: JSONObject())
                val wallet = VideoStudioJsonParser.parseWallet(data.optJSONObject("wallet"))
                UmeApiResult.Success(project to wallet)
            }
            is UmeApiResult.Error -> env
        }
    }

    suspend fun reportContent(
        jobId: String,
        projectId: String,
        reason: String,
        details: String
    ): UmeApiResult<String> {
        val body = JSONObject().apply {
            put("jobId", jobId)
            put("projectId", projectId)
            put("reason", reason)
            put("details", details)
        }
        return when (val env = postEnvelope("vsReportContent", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(
                env.data.optJSONObject("data")?.optString("reportId") ?: "submitted"
            )
            is UmeApiResult.Error -> env
        }
    }

    suspend fun fetchAdminDashboard(): UmeApiResult<VideoAdminDashboardData> {
        return when (val env = postEnvelope("vsAdminGetDashboard")) {
            is UmeApiResult.Success -> UmeApiResult.Success(
                VideoStudioJsonParser.parseAdminDashboard(env.data.optJSONObject("data") ?: JSONObject())
            )
            is UmeApiResult.Error -> env
        }
    }

    suspend fun adminSaveProviderConfig(
        providerId: String,
        type: String,
        displayName: String,
        enabled: Boolean,
        modelId: String,
        endpointOverride: String,
        priority: Int,
        apiKey: String?,
        projectId: String?,
        location: String?
    ): UmeApiResult<String> {
        val body = JSONObject().apply {
            put("providerId", providerId)
            put("type", type)
            put("displayName", displayName)
            put("enabled", enabled)
            put("modelId", modelId)
            put("endpointOverride", endpointOverride)
            put("priority", priority)
            if (apiKey != null) put("apiKey", apiKey)
            if (projectId != null) put("projectId", projectId)
            if (location != null) put("location", location)
        }
        return when (val env = postEnvelope("vsAdminSaveProviderConfig", body)) {
            is UmeApiResult.Success -> {
                val hint = env.data.optJSONObject("data")?.optString("maskedKeyHint").orEmpty()
                UmeApiResult.Success("Saved $displayName ($hint)")
            }
            is UmeApiResult.Error -> env
        }
    }

    suspend fun adminResolveJob(jobId: String, action: String, reason: String): UmeApiResult<VideoJob> {
        val body = JSONObject().apply {
            put("jobId", jobId)
            put("action", action)
            put("reason", reason)
        }
        return when (val env = postEnvelope("vsAdminResolveJob", body)) {
            is UmeApiResult.Success -> {
                val data = env.data.optJSONObject("data") ?: JSONObject()
                UmeApiResult.Success(VideoStudioJsonParser.parseJob(data.optJSONObject("job") ?: JSONObject()))
            }
            is UmeApiResult.Error -> env
        }
    }

    suspend fun adminResolveReport(reportId: String, status: String, reviewNotes: String): UmeApiResult<Unit> {
        val body = JSONObject().apply {
            put("reportId", reportId)
            put("status", status)
            put("reviewNotes", reviewNotes)
        }
        return when (val env = postEnvelope("vsAdminResolveReport", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(Unit)
            is UmeApiResult.Error -> env
        }
    }

    /**
     * Downloads completed video bytes via the authenticated Cloud Function proxy into app-private filesDir,
     * keeping upstream provider API keys completely off the device.
     */
    suspend fun downloadJobVideoToCache(context: Context, jobId: String): UmeApiResult<File> =
        withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, "video_studio/clips").apply { mkdirs() }
            val outFile = File(dir, "$jobId.mp4")
            if (outFile.exists() && outFile.length() > 1024L) {
                return@withContext UmeApiResult.Success(outFile)
            }
            val token = getIdToken(false)
                ?: return@withContext UmeApiResult.Error("Sign in required to download video.", 401)
            val url = "${UmeBackendRepository.resolveFunctionsBaseUrl()}/vsDownloadVideoAsset?jobId=${Uri.encode(jobId)}"
            val req = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()
            try {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val errText = resp.body?.string().orEmpty()
                        return@withContext UmeApiResult.Error(
                            "Unable to stream generated video (HTTP ${resp.code}): ${errText.take(180)}",
                            resp.code
                        )
                    }
                    val bytes = resp.body?.bytes() ?: return@withContext UmeApiResult.Error("Empty video response")
                    if (bytes.size < 256) {
                        return@withContext UmeApiResult.Error("Downloaded video payload is invalid.")
                    }
                    outFile.writeBytes(bytes)
                    UmeApiResult.Success(outFile)
                }
            } catch (e: Exception) {
                UmeApiResult.Error("Failed downloading video clip: ${e.message ?: "network error"}")
            }
        }

    /**
     * Saves a rendered/downloaded MP4 file to the user's shared Movies/AIPro001 gallery via MediaStore
     * without requiring legacy WRITE_EXTERNAL_STORAGE / READ_MEDIA_* permissions.
     */
    suspend fun saveMp4ToDeviceGallery(
        context: Context,
        sourceFile: File,
        displayName: String
    ): UmeApiResult<Uri> = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
            return@withContext UmeApiResult.Error("Rendered video file does not exist.")
        }
        val cleanName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48).ifBlank { "AIPro001_Video" }
        val fileName = "${cleanName}_${System.currentTimeMillis()}.mp4"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/AIPro001")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext UmeApiResult.Error("MediaStore failed to allocate gallery entry.")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            } ?: return@withContext UmeApiResult.Error("Unable to open gallery output stream.")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            }
            UmeApiResult.Success(uri)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            UmeApiResult.Error("Gallery save failed: ${e.message ?: "I/O error"}")
        }
    }
}
