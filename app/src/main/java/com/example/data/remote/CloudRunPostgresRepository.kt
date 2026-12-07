package com.example.data.remote

import android.util.Log
import com.example.data.models.AiGeneratedVideo
import com.example.data.models.AiVideoSceneShot
import com.example.util.BuildConfigAccess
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
import java.util.concurrent.TimeUnit

data class PostgresProjectsBundle(
    val contents: List<GeneratedContentPackage> = emptyList(),
    val videoProjects: List<AiGeneratedVideo> = emptyList(),
    val directorProjectCount: Int = 0,
    val affiliateCount: Int = 0,
    val historyCount: Int = 0
)

data class CloudRunUsageSummary(
    val planTier: String = "FREE",
    val aiRequestsUsed: Int = 0,
    val dailyAiLimit: Int = 10,
    val videoRequestsUsed: Int = 0,
    val dailyVideoLimit: Int = 2,
    val availableCredits: Int = 100
)

data class DatasetConfig(
    val datasetId: String = "ai_pro_oo1",
    val fullDatasetReference: String = "praxis-zoo-501206-t0.ai_pro_oo1",
    val gcpProjectId: String = "praxis-zoo-501206-t0",
    val location: String = "europe-west2",
    val databaseName: String = "ai_pro_oo1",
    val cloudSqlConnectionName: String = "praxis-zoo-501206-t0:europe-west2:ai-pro-oo1-db",
    val bigqueryConnectionId: String = "ai-pro-oo1-cloudsql"
)

/**
 * Connects AI Pro oo1 Android app to the Google Cloud Run + Cloud SQL PostgreSQL backend.
 * - Uses HTTPS Cloud Run endpoint configured in BACKEND_BASE_URL (or Cloudflare Worker URL).
 * - Authenticates every request with the user's Firebase ID token.
 * - Never embeds database passwords, SQL strings, or Gemini API keys on the client.
 */
object CloudRunPostgresRepository {
    private const val TAG = "CloudRunPostgresRepo"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    fun isEnabled(): Boolean = GeminiWebhookClient.isConfigured()

    fun getConfiguredDatasetId(): String =
        BuildConfigAccess.readString("BIGQUERY_DATASET_ID").trim().ifBlank { "ai_pro_oo1" }

    fun getDatasetFullReference(): String =
        "praxis-zoo-501206-t0.${getConfiguredDatasetId()}"

    fun getCloudSqlConnectionId(): String =
        BuildConfigAccess.readString("CLOUD_SQL_CONNECTION_ID").trim()
            .ifBlank { "praxis-zoo-501206-t0:europe-west2:ai-pro-oo1-db" }

    private suspend fun getFirebaseIdToken(forceRefresh: Boolean = false): String? {
        val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull() ?: return null
        return try {
            user.getIdToken(forceRefresh).await()?.token
        } catch (e: Exception) {
            Log.w(TAG, "Unable to obtain Firebase ID token: ${e.message}")
            null
        }
    }

    private suspend fun authenticatedRequest(
        method: String,
        path: String,
        bodyJson: JSONObject? = null
    ): JSONObject? = withContext(Dispatchers.IO) {
        val baseUrl = GeminiWebhookClient.getConfiguredBaseUrl()
        if (baseUrl.isEmpty()) return@withContext null
        val token = getFirebaseIdToken(false) ?: return@withContext null

        fun exec(authToken: String): Pair<Int, String> {
            val builder = Request.Builder()
                .url("$baseUrl$path")
                .addHeader("Authorization", "Bearer $authToken")
                .addHeader("Accept", "application/json")
            if (method == "POST" || method == "PUT" || method == "PATCH") {
                val payload = (bodyJson ?: JSONObject()).toString().toRequestBody(JSON_MEDIA_TYPE)
                builder.method(method, payload)
            } else {
                builder.method(method, null)
            }
            client.newCall(builder.build()).execute().use { resp ->
                return resp.code to resp.body?.string().orEmpty()
            }
        }

        try {
            var (code, raw) = exec(token)
            if (code == 401) {
                val refreshed = getFirebaseIdToken(true)
                if (!refreshed.isNullOrBlank() && refreshed != token) {
                    val retry = exec(refreshed)
                    code = retry.first
                    raw = retry.second
                }
            }
            if (code !in 200..299 || raw.isBlank()) return@withContext null
            val json = JSONObject(raw)
            if (json.optBoolean("ok", false)) json.optJSONObject("data") else null
        } catch (e: Exception) {
            Log.w(TAG, "Cloud Run request $method $path failed: ${e.message}")
            null
        }
    }

    suspend fun syncAuthenticatedUser(
        displayName: String,
        authProvider: String,
        appVersion: String,
        isEmailVerified: Boolean,
        isGuest: Boolean
    ): CloudRunUsageSummary? {
        if (!isEnabled()) return null
        val body = JSONObject().apply {
            put("displayName", displayName)
            put("authProvider", authProvider)
            put("appVersion", appVersion)
            put("isEmailVerified", isEmailVerified)
            put("isGuest", isGuest)
        }
        val data = authenticatedRequest("POST", "/api/users/sync", body) ?: return null
        val usage = data.optJSONObject("dailyUsage") ?: return null
        return parseUsage(usage)
    }

    suspend fun fetchUsageSummary(): CloudRunUsageSummary? {
        if (!isEnabled()) return null
        val data = authenticatedRequest("GET", "/api/usage/summary") ?: return null
        val usage = data.optJSONObject("dailyUsage") ?: return null
        return parseUsage(usage)
    }

    suspend fun fetchAllSavedProjects(): PostgresProjectsBundle? {
        if (!isEnabled()) return null
        val data = authenticatedRequest("GET", "/api/projects") ?: return null
        return parseProjectsBundle(data)
    }

    suspend fun verifyPurchaseWithPostgres(
        orderId: String?,
        purchaseToken: String,
        productId: String,
        productType: String,
        billingCycle: String,
        amountUsd: Double,
        currencyCode: String
    ): Boolean {
        if (!isEnabled()) return false
        val body = JSONObject().apply {
            if (!orderId.isNullOrBlank()) put("orderId", orderId)
            put("purchaseToken", purchaseToken)
            put("productId", productId)
            put("productType", productType)
            put("billingCycle", billingCycle)
            put("amountUsd", amountUsd)
            put("currencyCode", currencyCode)
        }
        return authenticatedRequest("POST", "/api/subscriptions/verify-purchase", body) != null
    }

    suspend fun fetchDatasetInfo(): DatasetConfig {
        if (!isEnabled()) {
            return DatasetConfig(
                datasetId = getConfiguredDatasetId(),
                fullDatasetReference = getDatasetFullReference(),
                cloudSqlConnectionName = getCloudSqlConnectionId()
            )
        }
        val data = authenticatedRequest("GET", "/api/dataset/info")
            ?: return DatasetConfig(
                datasetId = getConfiguredDatasetId(),
                fullDatasetReference = getDatasetFullReference(),
                cloudSqlConnectionName = getCloudSqlConnectionId()
            )
        return parseDatasetInfo(data)
    }

    internal fun parseDatasetInfo(data: JSONObject): DatasetConfig {
        val datasetId = data.optString("datasetId", getConfiguredDatasetId()).ifBlank { "ai_pro_oo1" }
        val gcpProjectId = data.optString("gcpProjectId", "praxis-zoo-501206-t0").ifBlank { "praxis-zoo-501206-t0" }
        return DatasetConfig(
            datasetId = datasetId,
            fullDatasetReference = data.optString("fullDatasetReference", "$gcpProjectId.$datasetId"),
            gcpProjectId = gcpProjectId,
            location = data.optString("location", "europe-west2"),
            databaseName = data.optString("databaseName", "ai_pro_oo1"),
            cloudSqlConnectionName = data.optString("cloudSqlConnectionName", getCloudSqlConnectionId()),
            bigqueryConnectionId = data.optString("bigqueryConnectionId", "ai-pro-oo1-cloudsql")
        )
    }

    internal fun parseUsage(usage: JSONObject): CloudRunUsageSummary {
        return CloudRunUsageSummary(
            planTier = usage.optString("planTier", "FREE"),
            aiRequestsUsed = usage.optInt("aiRequestsUsed", 0),
            dailyAiLimit = usage.optInt("dailyAiLimit", 10),
            videoRequestsUsed = usage.optInt("videoRequestsUsed", 0),
            dailyVideoLimit = usage.optInt("dailyVideoLimit", 2),
            availableCredits = usage.optInt("availableCredits", 100)
        )
    }

    internal fun parseProjectsBundle(data: JSONObject): PostgresProjectsBundle {
        val contentsArr = data.optJSONArray("contents") ?: JSONArray()
        val contents = buildList {
            for (i in 0 until contentsArr.length()) {
                val obj = contentsArr.optJSONObject(i) ?: continue
                add(
                    GeneratedContentPackage(
                        title = obj.optString("title", "Saved Content"),
                        contentType = obj.optString("contentType", "CAPTION"),
                        platform = obj.optString("platform", "TikTok"),
                        hooks = readStringArray(obj.optJSONArray("hooks")),
                        captionsAndBody = obj.optString("captionsAndBody", ""),
                        cta = obj.optString("cta", ""),
                        hashtags = readStringArray(obj.optJSONArray("hashtags")),
                        seoKeywords = readStringArray(obj.optJSONArray("seoKeywords")),
                        viralScore = obj.optInt("viralScore", 88),
                        benefits = readStringArray(obj.optJSONArray("benefits")),
                        introduction = obj.optString("introduction", ""),
                        conclusion = obj.optString("conclusion", "")
                    )
                )
            }
        }

        val videosArr = data.optJSONArray("videoProjects") ?: JSONArray()
        val videos = buildList {
            for (i in 0 until videosArr.length()) {
                val obj = videosArr.optJSONObject(i) ?: continue
                val scenesArr = obj.optJSONArray("scenes") ?: JSONArray()
                val scenes = buildList {
                    for (j in 0 until scenesArr.length()) {
                        val sc = scenesArr.optJSONObject(j) ?: continue
                        val startSec = sc.optInt("startSec", j * 5)
                        val endSec = sc.optInt("endSec", startSec + 5)
                        add(
                            AiVideoSceneShot(
                                sceneNumber = sc.optInt("sceneNumber", j + 1),
                                startSecond = startSec,
                                endSecond = endSec,
                                durationSeconds = (endSec - startSec).coerceAtLeast(3),
                                cameraAngle = sc.optString("cameraMove", obj.optString("cameraMotion", "Dynamic")),
                                visualPrompt = sc.optString("visualDescription", obj.optString("prompt")),
                                onScreenSubtitle = sc.optString("captionOverlay", "SCENE ${j + 1}"),
                                voiceoverScript = sc.optString("captionOverlay", obj.optString("prompt")),
                                primaryHex = "#6366F1",
                                secondaryHex = "#06B6D4"
                            )
                        )
                    }
                }
                add(
                    AiGeneratedVideo(
                        id = obj.optString("id"),
                        prompt = obj.optString("prompt"),
                        title = obj.optString("title", "AI Video Project"),
                        durationSeconds = obj.optInt("durationSeconds", 30),
                        aspectRatio = obj.optString("aspectRatio", "9:16"),
                        resolution = obj.optString("resolution", "1080p Full HD"),
                        engine = obj.optString("engine", "Veo 2"),
                        style = obj.optString("style", "Cinematic 4K"),
                        cameraMotion = obj.optString("cameraMotion", "Dynamic Pan"),
                        musicTrack = obj.optString("musicTrack", "Electronic"),
                        voiceoverVoice = obj.optString("voiceoverVoice", "Kore"),
                        scenes = scenes,
                        viralScore = obj.optInt("viralScore", 90),
                        tags = readStringArray(obj.optJSONArray("tags"))
                    )
                )
            }
        }

        return PostgresProjectsBundle(
            contents = contents,
            videoProjects = videos,
            directorProjectCount = data.optJSONArray("directorProjects")?.length() ?: 0,
            affiliateCount = data.optJSONArray("affiliateContents")?.length() ?: 0,
            historyCount = data.optJSONArray("history")?.length() ?: 0
        )
    }

    private fun readStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return List(arr.length()) { idx -> arr.optString(idx).trim() }.filter { it.isNotEmpty() }
    }
}
