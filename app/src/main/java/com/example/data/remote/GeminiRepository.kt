package com.example.data.remote

import android.util.Log
import com.example.data.local.BrandKitEntity
import com.example.data.models.AiGeneratedVideo
import com.example.data.models.AiVideoSceneShot
import com.example.monetization.UmeBackendRepository
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

data class GeneratedContentPackage(
    val title: String,
    val contentType: String,
    val platform: String,
    val hooks: List<String>,
    val captionsAndBody: String,
    val cta: String,
    val hashtags: List<String>,
    val videoScenes: List<VideoScene> = emptyList(),
    val imagePrompts: List<String> = emptyList(),
    val seoKeywords: List<String> = emptyList(),
    val viralScore: Int = 88,
    val benefits: List<String> = emptyList(),
    val introduction: String = "",
    val conclusion: String = ""
)

data class VideoScene(
    val sceneNumber: Int,
    val durationSeconds: Int,
    val visualDescription: String,
    val voiceoverText: String,
    val onScreenText: String
)

sealed class SocialGenerationResult {
    data class Success(
        val pkg: GeneratedContentPackage,
        val remainingCredits: Int,
        val dailyUsed: Int,
        val dailyLimit: Int
    ) : SocialGenerationResult()

    data class Error(
        val userMessage: String,
        val technicalDetails: String,
        val httpCode: Int = 0,
        val retryable: Boolean = true
    ) : SocialGenerationResult()
}

object GeminiRepository {
    private const val TAG = "GeminiRepository"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private suspend fun getFirebaseIdToken(forceRefresh: Boolean = false): String? {
        val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull() ?: return null
        return try {
            user.getIdToken(forceRefresh).await()?.token
        } catch (e: Exception) {
            Log.w(TAG, "Unable to fetch Firebase ID token (refresh=$forceRefresh): ${e.message}")
            null
        }
    }

    internal fun buildSocialContentPayload(
        topicOrUrl: String,
        platform: String,
        tone: String,
        contentType: String,
        brandKit: BrandKitEntity?
    ): JSONObject {
        return JSONObject().apply {
            put("topicOrUrl", topicOrUrl.trim())
            put("contentType", contentType.trim())
            put("platform", platform.trim())
            put("tone", tone.trim())
            put("useBrandKit", brandKit != null)
            if (brandKit != null) {
                put("brandKit", JSONObject().apply {
                    put("brandName", brandKit.brandName)
                    put("tagline", brandKit.tagline)
                    put("voiceTone", brandKit.voiceTone)
                    put("targetAudience", brandKit.targetAudience)
                    put("ctaTemplate", brandKit.ctaTemplate)
                    put("defaultHashtags", brandKit.defaultHashtags)
                    put("brandKeywords", brandKit.brandKeywords)
                    put("primaryFont", brandKit.primaryFont)
                })
            }
        }
    }

    internal fun parseSocialContentEnvelope(
        statusCode: Int,
        contentTypeHeader: String?,
        rawBody: String,
        fallbackContentType: String,
        fallbackPlatform: String
    ): SocialGenerationResult {
        val trimmed = rawBody.trim()
        val normalizedHeader = contentTypeHeader?.lowercase().orEmpty()
        val looksLikeHtml = normalizedHeader.contains("text/html") ||
            trimmed.startsWith("<!doctype", ignoreCase = true) ||
            trimmed.startsWith("<html", ignoreCase = true) ||
            trimmed.startsWith("<", ignoreCase = true)

        if (looksLikeHtml) {
            val message = when (statusCode) {
                404 -> "AI content backend function (cgGenerateContentPackage) is not deployed yet (HTTP 404). No credits were deducted."
                else -> "AI backend returned an unexpected HTML response (HTTP $statusCode). No credits were deducted."
            }
            return SocialGenerationResult.Error(
                userMessage = message,
                technicalDetails = "HTML response HTTP $statusCode from cgGenerateContentPackage",
                httpCode = statusCode,
                retryable = statusCode != 404
            )
        }

        if (trimmed.isEmpty()) {
            return SocialGenerationResult.Error(
                userMessage = "AI backend returned an empty response (HTTP $statusCode). Please retry.",
                technicalDetails = "Empty body HTTP $statusCode",
                httpCode = statusCode,
                retryable = true
            )
        }

        val root = try {
            JSONObject(trimmed)
        } catch (e: JSONException) {
            return SocialGenerationResult.Error(
                userMessage = "AI backend returned an unreadable response (HTTP $statusCode). Please retry.",
                technicalDetails = "Malformed JSON HTTP $statusCode: ${e.message}",
                httpCode = statusCode,
                retryable = true
            )
        }

        if (statusCode !in 200..299 || !root.optBoolean("ok", false)) {
            val errObj = root.optJSONObject("error")
            val code = errObj?.optString("code").orEmpty()
            val serverMessage = errObj?.optString("message")?.trim()?.takeIf { it.isNotEmpty() }
            val userMsg = serverMessage ?: when (statusCode) {
                400 -> "Please check your topic, content type, platform, and tone."
                401 -> "Your session expired. Please sign in again and retry."
                402 -> "Insufficient AI credits. Watch a rewarded ad or upgrade your plan."
                404 -> "AI content backend endpoint was not found (HTTP 404)."
                429 -> "Daily generation limit or rate limit reached. Please try again later."
                503 -> "Gemini AI backend is not configured yet on the server."
                504 -> "Gemini AI request timed out. No credits were deducted. Please retry."
                else -> "Unable to generate content (HTTP $statusCode). No credits were deducted."
            }
            val retryable = statusCode !in listOf(400, 401, 402, 429) && code != "INSUFFICIENT_CREDITS"
            return SocialGenerationResult.Error(
                userMessage = userMsg,
                technicalDetails = "HTTP $statusCode code=$code msg=${serverMessage ?: rawBody.take(300)}",
                httpCode = statusCode,
                retryable = retryable
            )
        }

        val data = root.optJSONObject("data")
            ?: return SocialGenerationResult.Error(
                userMessage = "AI response did not include content data. Please retry.",
                technicalDetails = "Missing data object in 200 OK payload",
                httpCode = statusCode,
                retryable = true
            )

        val pkgObj = data.optJSONObject("package")
            ?: return SocialGenerationResult.Error(
                userMessage = "AI response did not include generated package fields. Please retry.",
                technicalDetails = "Missing data.package in 200 OK payload",
                httpCode = statusCode,
                retryable = true
            )

        fun readStringList(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            val out = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val value = arr.optString(i).trim()
                if (value.isNotEmpty()) out.add(value)
            }
            return out
        }

        val pkg = GeneratedContentPackage(
            title = pkgObj.optString("title").trim().ifEmpty { "Generated Content Package" },
            contentType = pkgObj.optString("contentType").trim().ifEmpty { fallbackContentType },
            platform = pkgObj.optString("platform").trim().ifEmpty { fallbackPlatform },
            hooks = readStringList(pkgObj.optJSONArray("hooks")),
            captionsAndBody = pkgObj.optString("captionsAndBody").trim(),
            cta = pkgObj.optString("cta").trim(),
            hashtags = readStringList(pkgObj.optJSONArray("hashtags")),
            seoKeywords = readStringList(pkgObj.optJSONArray("seoKeywords")),
            viralScore = pkgObj.optInt("viralScore", 88).coerceIn(1, 100),
            benefits = readStringList(pkgObj.optJSONArray("benefits")),
            introduction = pkgObj.optString("introduction").trim(),
            conclusion = pkgObj.optString("conclusion").trim()
        )

        val hasBody = pkg.captionsAndBody.isNotEmpty() ||
            pkg.introduction.isNotEmpty() ||
            pkg.benefits.isNotEmpty() ||
            pkg.hooks.isNotEmpty()
        if (!hasBody) {
            return SocialGenerationResult.Error(
                userMessage = "Gemini returned empty copy. No credits were deducted. Please retry.",
                technicalDetails = "Parsed package contained no substantive text fields",
                httpCode = statusCode,
                retryable = true
            )
        }

        val walletObj = data.optJSONObject("wallet")
        val remainingCredits = walletObj?.optInt("availableCredits", 0) ?: 0
        val usageObj = data.optJSONObject("dailyUsage")
        val dailyUsed = usageObj?.optInt("used", 0) ?: 0
        val dailyLimit = usageObj?.optInt("limit", 10) ?: 10

        return SocialGenerationResult.Success(
            pkg = pkg,
            remainingCredits = remainingCredits,
            dailyUsed = dailyUsed,
            dailyLimit = dailyLimit
        )
    }

    internal fun resolveAiEndpoint(
        cloudRunPath: String,
        legacyFunctionName: String
    ): String {
        val cloudRunBase = GeminiWebhookClient.getConfiguredBaseUrl()
        return if (cloudRunBase.isNotEmpty()) {
            "$cloudRunBase$cloudRunPath"
        } else {
            "${UmeBackendRepository.resolveFunctionsBaseUrl()}/$legacyFunctionName"
        }
    }

    /**
     * Generates a complete Social Copy & Hooks package via the server-side Gemini backend
     * (Cloud Run `/api/ai/content-package` when configured, or `cgGenerateContentPackage`).
     * Keeps all Gemini API keys strictly on the backend and enforces atomic credit checks.
     */
    suspend fun generateSocialContentPackage(
        topicOrUrl: String,
        platform: String,
        tone: String,
        contentType: String = "CAPTION",
        brandKit: BrandKitEntity? = null
    ): SocialGenerationResult = withContext(Dispatchers.IO) {
        val initialToken = getFirebaseIdToken(forceRefresh = false)
            ?: return@withContext SocialGenerationResult.Error(
                userMessage = "Please sign in with your account before generating AI content.",
                technicalDetails = "FirebaseAuth currentUser or ID token is null",
                httpCode = 401,
                retryable = false
            )

        val endpointUrl = resolveAiEndpoint("/api/ai/content-package", "cgGenerateContentPackage")
        val payloadJson = buildSocialContentPayload(
            topicOrUrl = topicOrUrl,
            platform = platform,
            tone = tone,
            contentType = contentType,
            brandKit = brandKit
        ).toString()

        fun executeRequest(token: String): SocialGenerationResult {
            val request = Request.Builder()
                .url(endpointUrl)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Accept", "application/json")
                .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            return try {
                okHttpClient.newCall(request).execute().use { response ->
                    val contentTypeHeader = response.header("Content-Type")
                    val rawBody = response.body?.string().orEmpty()
                    parseSocialContentEnvelope(
                        statusCode = response.code,
                        contentTypeHeader = contentTypeHeader,
                        rawBody = rawBody,
                        fallbackContentType = contentType,
                        fallbackPlatform = platform
                    )
                }
            } catch (e: SocketTimeoutException) {
                Log.e(TAG, "Gemini backend timeout calling $endpointUrl", e)
                SocialGenerationResult.Error(
                    userMessage = "Request timed out while waiting for Gemini AI. No credits were deducted. Tap Retry.",
                    technicalDetails = "SocketTimeoutException: ${e.message}",
                    httpCode = 504,
                    retryable = true
                )
            } catch (e: UnknownHostException) {
                Log.e(TAG, "No internet / DNS error calling $endpointUrl", e)
                SocialGenerationResult.Error(
                    userMessage = "No internet connection detected. Check your network and tap Retry.",
                    technicalDetails = "UnknownHostException: ${e.message}",
                    retryable = true
                )
            } catch (e: ConnectException) {
                Log.e(TAG, "Connection refused calling $endpointUrl", e)
                SocialGenerationResult.Error(
                    userMessage = "Unable to connect to the AI backend server. Please retry shortly.",
                    technicalDetails = "ConnectException: ${e.message}",
                    retryable = true
                )
            } catch (e: SSLException) {
                Log.e(TAG, "TLS/SSL error calling $endpointUrl", e)
                SocialGenerationResult.Error(
                    userMessage = "Secure connection to AI server failed. Please verify device date/time and retry.",
                    technicalDetails = "SSLException: ${e.message}",
                    retryable = true
                )
            } catch (e: IOException) {
                Log.e(TAG, "Network I/O failure calling $endpointUrl", e)
                SocialGenerationResult.Error(
                    userMessage = "Network error while contacting Gemini AI. No credits were deducted. Tap Retry.",
                    technicalDetails = "IOException: ${e.message}",
                    retryable = true
                )
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected failure calling $endpointUrl", e)
                SocialGenerationResult.Error(
                    userMessage = "Unexpected error generating content. No credits were deducted.",
                    technicalDetails = "${e.javaClass.simpleName}: ${e.message}",
                    retryable = true
                )
            }
        }

        val firstAttempt = executeRequest(initialToken)
        if (firstAttempt is SocialGenerationResult.Error && firstAttempt.httpCode == 401) {
            val refreshedToken = getFirebaseIdToken(forceRefresh = true)
            if (!refreshedToken.isNullOrBlank() && refreshedToken != initialToken) {
                return@withContext executeRequest(refreshedToken)
            }
        }
        firstAttempt
    }

    suspend fun generateSocialContent(
        topicOrUrl: String,
        platform: String,
        tone: String,
        contentType: String = "CAPTION",
        brandKit: BrandKitEntity? = null
    ): GeneratedContentPackage {
        return when (
            val result = generateSocialContentPackage(
                topicOrUrl = topicOrUrl,
                platform = platform,
                tone = tone,
                contentType = contentType,
                brandKit = brandKit
            )
        ) {
            is SocialGenerationResult.Success -> result.pkg
            is SocialGenerationResult.Error -> throw IllegalStateException(result.userMessage)
        }
    }

    private suspend fun executeAuthenticatedBackendPost(
        functionName: String,
        payloadJson: String,
        cloudRunPath: String? = null
    ): Triple<Int, String?, String> = withContext(Dispatchers.IO) {
        val initialToken = getFirebaseIdToken(forceRefresh = false)
            ?: throw IllegalStateException("Please sign in with your account first.")
        val endpointUrl = if (!cloudRunPath.isNullOrBlank()) {
            resolveAiEndpoint(cloudRunPath, functionName)
        } else {
            "${UmeBackendRepository.resolveFunctionsBaseUrl()}/$functionName"
        }

        fun runCall(token: String): Triple<Int, String?, String> {
            val request = Request.Builder()
                .url(endpointUrl)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Accept", "application/json")
                .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                return Triple(response.code, response.header("Content-Type"), response.body?.string().orEmpty())
            }
        }

        val first = runCall(initialToken)
        if (first.first == 401) {
            val refreshed = getFirebaseIdToken(forceRefresh = true)
            if (!refreshed.isNullOrBlank() && refreshed != initialToken) {
                return@withContext runCall(refreshed)
            }
        }
        first
    }

    private fun parseBackendErrorOrData(
        functionName: String,
        statusCode: Int,
        contentTypeHeader: String?,
        rawBody: String
    ): JSONObject {
        val trimmed = rawBody.trim()
        val isHtml = contentTypeHeader?.lowercase()?.contains("text/html") == true || trimmed.startsWith("<")
        if (isHtml) {
            throw IllegalStateException(
                if (statusCode == 404) {
                    "Backend function '$functionName' is not deployed yet (HTTP 404). No credits were deducted."
                } else {
                    "Backend returned an HTML error page (HTTP $statusCode) from '$functionName'."
                }
            )
        }
        if (trimmed.isEmpty()) {
            throw IllegalStateException("Backend '$functionName' returned an empty response (HTTP $statusCode).")
        }
        val root = try {
            JSONObject(trimmed)
        } catch (_: JSONException) {
            throw IllegalStateException("Invalid JSON response from '$functionName' (HTTP $statusCode).")
        }
        if (statusCode !in 200..299 || !root.optBoolean("ok", false)) {
            val errObj = root.optJSONObject("error")
            val msg = errObj?.optString("message")?.trim()?.takeIf { it.isNotEmpty() }
                ?: "Request to '$functionName' failed (HTTP $statusCode)."
            throw IllegalStateException(msg)
        }
        return root.optJSONObject("data")
            ?: throw IllegalStateException("Missing 'data' payload from '$functionName'.")
    }

    internal fun parseVideoScriptEnvelope(
        statusCode: Int,
        contentTypeHeader: String?,
        rawBody: String,
        fallbackPlatform: String
    ): GeneratedContentPackage {
        val data = parseBackendErrorOrData("cgGenerateVideoScript", statusCode, contentTypeHeader, rawBody)
        val pkgObj = data.optJSONObject("package")
            ?: throw IllegalStateException("Video script response missing 'package'.")

        fun readList(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            return List(arr.length()) { i -> arr.optString(i).trim() }.filter { it.isNotEmpty() }
        }

        val scenesArr = pkgObj.optJSONArray("videoScenes")
        val scenes = mutableListOf<VideoScene>()
        if (scenesArr != null) {
            for (i in 0 until scenesArr.length()) {
                val sc = scenesArr.optJSONObject(i) ?: continue
                scenes.add(
                    VideoScene(
                        sceneNumber = sc.optInt("sceneNumber", i + 1),
                        durationSeconds = sc.optInt("durationSeconds", 5).coerceAtLeast(1),
                        visualDescription = sc.optString("visualCue").ifBlank { sc.optString("visualDescription") },
                        voiceoverText = sc.optString("voiceover").ifBlank { sc.optString("voiceoverText") },
                        onScreenText = sc.optString("onScreenText")
                    )
                )
            }
        }

        return GeneratedContentPackage(
            title = pkgObj.optString("title", "Video Script"),
            contentType = pkgObj.optString("contentType", "VIDEO_SCRIPT"),
            platform = pkgObj.optString("platform", fallbackPlatform),
            hooks = readList(pkgObj.optJSONArray("hooks")),
            captionsAndBody = pkgObj.optString("captionsAndBody"),
            cta = pkgObj.optString("cta", "Follow and save for more!"),
            hashtags = readList(pkgObj.optJSONArray("hashtags")),
            videoScenes = scenes,
            seoKeywords = readList(pkgObj.optJSONArray("seoKeywords")),
            viralScore = pkgObj.optInt("viralScore", 90).coerceIn(1, 100)
        )
    }

    internal fun parseVideoPromptPlanEnvelope(
        statusCode: Int,
        contentTypeHeader: String?,
        rawBody: String,
        userPrompt: String,
        targetDurationSeconds: Int,
        aspectRatio: String,
        style: String,
        cameraMotion: String,
        engine: String,
        musicTrack: String,
        voiceoverVoice: String,
        brandKit: BrandKitEntity?
    ): AiGeneratedVideo {
        val data = parseBackendErrorOrData("cgGenerateVideoPromptPlan", statusCode, contentTypeHeader, rawBody)
        val videoObj = data.optJSONObject("video")
            ?: throw IllegalStateException("Video prompt response missing 'video' object.")

        val primaryHex = brandKit?.primaryColorHex ?: "#6366F1"
        val secondaryHex = brandKit?.secondaryColorHex ?: "#06B6D4"
        val scenesArr = videoObj.optJSONArray("scenes")
        val scenes = mutableListOf<AiVideoSceneShot>()
        if (scenesArr != null) {
            for (i in 0 until scenesArr.length()) {
                val sc = scenesArr.optJSONObject(i) ?: continue
                val startSec = sc.optInt("startSec", i * 5)
                val endSec = sc.optInt("endSec", startSec + 5)
                val dur = (endSec - startSec).coerceAtLeast(3)
                scenes.add(
                    AiVideoSceneShot(
                        sceneNumber = sc.optInt("sceneNumber", i + 1),
                        startSecond = startSec,
                        endSecond = endSec,
                        durationSeconds = dur,
                        cameraAngle = sc.optString("cameraMove", cameraMotion),
                        visualPrompt = sc.optString("visualDescription", userPrompt),
                        onScreenSubtitle = sc.optString("captionOverlay", "SCENE ${i + 1}"),
                        voiceoverScript = sc.optString("captionOverlay", userPrompt),
                        primaryHex = primaryHex,
                        secondaryHex = secondaryHex,
                        motionType = if (i % 2 == 0) "ZOOM_IN" else "PAN_RIGHT"
                    )
                )
            }
        }
        val tagsArr = videoObj.optJSONArray("tags")
        val tags = if (tagsArr != null) {
            List(tagsArr.length()) { i -> tagsArr.optString(i).trim() }.filter { it.isNotEmpty() }
        } else {
            listOf("#AIVideo", "#${engine.split(" ").first()}", "#ViralShorts")
        }

        return AiGeneratedVideo(
            prompt = userPrompt,
            title = videoObj.optString("title", "AI Video: ${userPrompt.take(35)}"),
            durationSeconds = videoObj.optInt("durationSeconds", targetDurationSeconds),
            aspectRatio = videoObj.optString("aspectRatio", aspectRatio),
            resolution = videoObj.optString("resolution", "1080p Full HD (60 FPS)"),
            engine = videoObj.optString("engine", engine),
            style = videoObj.optString("style", style),
            cameraMotion = videoObj.optString("cameraMotion", cameraMotion),
            musicTrack = videoObj.optString("musicTrack", musicTrack),
            voiceoverVoice = videoObj.optString("voiceoverVoice", voiceoverVoice),
            scenes = scenes,
            viralScore = videoObj.optInt("viralScore", 90).coerceIn(1, 100),
            tags = tags,
            createdAtMs = System.currentTimeMillis()
        )
    }

    internal fun parseAssistantChatEnvelope(
        statusCode: Int,
        contentTypeHeader: String?,
        rawBody: String
    ): String {
        val data = parseBackendErrorOrData("cgAiAssistantChat", statusCode, contentTypeHeader, rawBody)
        return data.optString("reply").trim().ifEmpty {
            throw IllegalStateException("AI Assistant returned an empty reply.")
        }
    }

    suspend fun generateVideoScript(
        topic: String,
        platform: String,
        durationSeconds: Int,
        brandKit: BrandKitEntity? = null
    ): GeneratedContentPackage = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("topic", topic.trim())
            put("platform", platform.trim())
            put("tone", brandKit?.voiceTone?.ifBlank { "Viral" } ?: "Viral")
            put("durationSeconds", durationSeconds.coerceIn(5, 1800))
        }.toString()
        val (code, contentType, body) = executeAuthenticatedBackendPost(
            functionName = "cgGenerateVideoScript",
            payloadJson = payload,
            cloudRunPath = "/api/ai/video-script"
        )
        parseVideoScriptEnvelope(code, contentType, body, platform)
    }

    suspend fun generatePromptToAiVideo(
        userPrompt: String,
        targetDurationSeconds: Int = 30,
        aspectRatio: String = "9:16 Vertical (Reels / TikTok / Shorts)",
        style: String = "Cinematic 4K Ultra-Realism",
        cameraMotion: String = "Dynamic Pan & Dolly Tracking",
        engine: String = "Veo 2 (Google DeepMind)",
        musicTrack: String = "Upbeat Electronic Lo-Fi",
        voiceoverVoice: String = "Kore (High-Energy Pro)",
        brandKit: BrandKitEntity? = null
    ): AiGeneratedVideo = withContext(Dispatchers.IO) {
        val finalDuration = targetDurationSeconds.coerceAtLeast(30)
        val payload = JSONObject().apply {
            put("prompt", userPrompt.trim())
            put("engine", engine.trim())
            put("style", style.trim())
            put("durationSeconds", finalDuration)
            put("aspectRatio", aspectRatio.trim())
            put("resolution", "1080p")
            put("cameraMotion", cameraMotion.trim())
            put("voiceoverVoice", voiceoverVoice.trim())
            put("musicTrack", musicTrack.trim())
        }.toString()
        val (code, contentType, body) = executeAuthenticatedBackendPost(
            functionName = "cgGenerateVideoPromptPlan",
            payloadJson = payload,
            cloudRunPath = "/api/ai/video-generator"
        )
        parseVideoPromptPlanEnvelope(
            statusCode = code,
            contentTypeHeader = contentType,
            rawBody = body,
            userPrompt = userPrompt,
            targetDurationSeconds = finalDuration,
            aspectRatio = aspectRatio,
            style = style,
            cameraMotion = cameraMotion,
            engine = engine,
            musicTrack = musicTrack,
            voiceoverVoice = voiceoverVoice,
            brandKit = brandKit
        )
    }

    suspend fun chatWithAiAssistant(userMsg: String, history: List<Pair<String, String>>): String = withContext(Dispatchers.IO) {
        val recentHistory = history.takeLast(6).joinToString("\n") { (role, text) -> "$role: $text" }
        val sysContext = if (recentHistory.isNotBlank()) {
            "You are ContentGen AI Pro Copilot. Recent conversation:\n$recentHistory"
        } else {
            "You are ContentGen AI Pro Copilot, an expert marketing strategist."
        }
        val payload = JSONObject().apply {
            put("prompt", userMsg.trim())
            put("systemContext", sysContext)
        }.toString()
        val (code, contentType, body) = executeAuthenticatedBackendPost(
            functionName = "cgAiAssistantChat",
            payloadJson = payload,
            cloudRunPath = "/api/ai/assistant"
        )
        parseAssistantChatEnvelope(code, contentType, body)
    }
}
