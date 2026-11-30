package com.example.data.remote

import android.util.Log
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

data class GeminiAsyncTask(
    val taskId: String,
    val userId: String,
    val taskType: String,
    val model: String,
    val promptSummary: String,
    val status: String,
    val externalResourceName: String? = null,
    val outputUri: String? = null,
    val resultSummary: String? = null,
    val errorMessage: String? = null,
    val lastWebhookId: String? = null,
    val lastEventType: String? = null,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
)

data class BackendHealthStatus(
    val status: String,
    val persistenceMode: String,
    val webhookVerificationMode: String,
    val geminiConfigured: Boolean,
    val webhookSecretConfigured: Boolean
)

sealed class WebhookClientResult<out T> {
    data class Success<T>(val data: T) : WebhookClientResult<T>()
    data class Unconfigured(val message: String) : WebhookClientResult<Nothing>()
    data class AuthRequired(val message: String) : WebhookClientResult<Nothing>()
    data class Error(val message: String, val code: Int? = null) : WebhookClientResult<Nothing>()
}

/**
 * Secure client for communicating with AI Pro 001's Cloud Run Gemini Webhook Backend.
 * - Never embeds Gemini API keys or webhook signing secrets in Android code.
 * - Authenticates requests using the signed-in user's Firebase ID Token (Bearer).
 * - Enforces HTTPS for production URLs (allowing localhost/10.0.2.2 only for local emulator testing).
 */
object GeminiWebhookClient {
    private const val TAG = "GeminiWebhookClient"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    fun getConfiguredBaseUrl(): String {
        val cloudflareWorkerUrl = CloudflareEdgeClient.getConfiguredWorkerUrl()
        if (cloudflareWorkerUrl.isNotEmpty()) {
            return cloudflareWorkerUrl
        }
        val raw = BuildConfigAccess.readString("BACKEND_BASE_URL")
        return normalizeBaseUrl(raw)
    }

    internal fun normalizeBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty() || trimmed.equals("YOUR_CLOUD_RUN_BACKEND_URL", ignoreCase = true)) return ""
        val isHttps = trimmed.startsWith("https://", ignoreCase = true)
        val isLocalEmulator = trimmed.startsWith("http://10.0.2.2", ignoreCase = true) ||
            trimmed.startsWith("http://127.0.0.1", ignoreCase = true) ||
            trimmed.startsWith("http://localhost", ignoreCase = true)
        return if (isHttps || isLocalDevCheck(isLocalEmulator)) trimmed else ""
    }

    private fun isLocalDevCheck(isLocalEmulator: Boolean): Boolean = isLocalEmulator

    fun isConfigured(): Boolean = getConfiguredBaseUrl().isNotEmpty()

    private suspend fun getFirebaseIdToken(): String? {
        return try {
            val user = FirebaseAuth.getInstance().currentUser ?: return null
            user.getIdToken(false).await()?.token
        } catch (e: Exception) {
            Log.w(TAG, "Unable to retrieve Firebase ID token", e)
            null
        }
    }

    suspend fun checkHealth(): WebhookClientResult<BackendHealthStatus> = withContext(Dispatchers.IO) {
        val baseUrl = getConfiguredBaseUrl()
        if (baseUrl.isEmpty()) {
            return@withContext WebhookClientResult.Unconfigured(
                "BACKEND_BASE_URL is not set yet. Deploy the Cloud Run backend and configure BACKEND_BASE_URL in .env or AI Studio Secrets."
            )
        }

        try {
            val request = Request.Builder()
                .url("$baseUrl/health")
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext WebhookClientResult.Error(
                        "Backend health check returned HTTP ${response.code}",
                        response.code
                    )
                }
                val json = JSONObject(bodyStr)
                WebhookClientResult.Success(
                    BackendHealthStatus(
                        status = json.optString("status", "unknown"),
                        persistenceMode = json.optString("persistenceMode", "unknown"),
                        webhookVerificationMode = json.optString("webhookVerificationMode", "auto"),
                        geminiConfigured = json.optBoolean("geminiConfigured", false),
                        webhookSecretConfigured = json.optBoolean("webhookSecretConfigured", false)
                    )
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Backend health check failed", e)
            WebhookClientResult.Error("Network error: ${e.localizedMessage ?: "Connection failed"}")
        }
    }

    suspend fun submitBatchTask(
        prompt: String,
        model: String = "gemini-2.5-flash",
        systemInstruction: String? = null,
        displayName: String? = null
    ): WebhookClientResult<GeminiAsyncTask> {
        val payload = JSONObject().apply {
            put("prompt", prompt)
            put("model", model)
            if (!systemInstruction.isNullOrBlank()) put("systemInstruction", systemInstruction)
            if (!displayName.isNullOrBlank()) put("displayName", displayName)
        }
        return submitAsyncTask("/api/gemini/tasks/batch", payload)
    }

    suspend fun submitVideoTask(
        prompt: String,
        model: String = "veo-2.0-generate-001",
        aspectRatio: String = "9:16",
        durationSeconds: Int = 8
    ): WebhookClientResult<GeminiAsyncTask> {
        val payload = JSONObject().apply {
            put("prompt", prompt)
            put("model", model)
            put("aspectRatio", aspectRatio)
            put("durationSeconds", durationSeconds)
        }
        return submitAsyncTask("/api/gemini/tasks/video", payload)
    }

    suspend fun submitInteractionTask(
        input: String,
        model: String = "gemini-2.5-flash",
        systemInstruction: String? = null
    ): WebhookClientResult<GeminiAsyncTask> {
        val payload = JSONObject().apply {
            put("input", input)
            put("model", model)
            if (!systemInstruction.isNullOrBlank()) put("systemInstruction", systemInstruction)
        }
        return submitAsyncTask("/api/gemini/tasks/interaction", payload)
    }

    suspend fun listTasks(): WebhookClientResult<List<GeminiAsyncTask>> = withContext(Dispatchers.IO) {
        val baseUrl = getConfiguredBaseUrl()
        if (baseUrl.isEmpty()) {
            return@withContext WebhookClientResult.Unconfigured("BACKEND_BASE_URL is not configured.")
        }
        val idToken = getFirebaseIdToken()
            ?: return@withContext WebhookClientResult.AuthRequired(
                "Sign in with Google/Firebase to sync async webhook tasks from Cloud Run."
            )

        try {
            val request = Request.Builder()
                .url("$baseUrl/api/gemini/tasks")
                .header("Authorization", "Bearer $idToken")
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext WebhookClientResult.Error(
                        parseErrorMessage(bodyStr, response.code),
                        response.code
                    )
                }
                val root = JSONObject(bodyStr)
                val tasksArray = root.optJSONArray("tasks") ?: JSONArray()
                val tasks = buildList {
                    for (i in 0 until tasksArray.length()) {
                        add(parseTaskJson(tasksArray.getJSONObject(i)))
                    }
                }
                WebhookClientResult.Success(tasks)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to list async Gemini tasks", e)
            WebhookClientResult.Error("Network error: ${e.localizedMessage ?: "Failed to load tasks"}")
        }
    }

    suspend fun getTask(taskId: String): WebhookClientResult<GeminiAsyncTask> = withContext(Dispatchers.IO) {
        val baseUrl = getConfiguredBaseUrl()
        if (baseUrl.isEmpty()) {
            return@withContext WebhookClientResult.Unconfigured("BACKEND_BASE_URL is not configured.")
        }
        val idToken = getFirebaseIdToken()
            ?: return@withContext WebhookClientResult.AuthRequired(
                "Sign in with Google/Firebase to view async webhook task details."
            )

        try {
            val request = Request.Builder()
                .url("$baseUrl/api/gemini/tasks/${taskId.trim()}")
                .header("Authorization", "Bearer $idToken")
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext WebhookClientResult.Error(
                        parseErrorMessage(bodyStr, response.code),
                        response.code
                    )
                }
                val root = JSONObject(bodyStr)
                WebhookClientResult.Success(parseTaskJson(root.getJSONObject("task")))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch task $taskId", e)
            WebhookClientResult.Error("Network error: ${e.localizedMessage ?: "Failed to load task"}")
        }
    }

    private suspend fun submitAsyncTask(
        path: String,
        bodyJson: JSONObject
    ): WebhookClientResult<GeminiAsyncTask> = withContext(Dispatchers.IO) {
        val baseUrl = getConfiguredBaseUrl()
        if (baseUrl.isEmpty()) {
            return@withContext WebhookClientResult.Unconfigured(
                "BACKEND_BASE_URL is not configured. Deploy the Cloud Run backend first."
            )
        }
        val idToken = getFirebaseIdToken()
            ?: return@withContext WebhookClientResult.AuthRequired(
                "Sign in with Google/Firebase to submit authenticated async Gemini jobs."
            )

        try {
            val request = Request.Builder()
                .url("$baseUrl$path")
                .header("Authorization", "Bearer $idToken")
                .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext WebhookClientResult.Error(
                        parseErrorMessage(bodyStr, response.code),
                        response.code
                    )
                }
                val root = JSONObject(bodyStr)
                WebhookClientResult.Success(parseTaskJson(root.getJSONObject("task")))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to submit async Gemini task to $path", e)
            WebhookClientResult.Error("Network error: ${e.localizedMessage ?: "Submission failed"}")
        }
    }

    internal fun parseTaskJson(json: JSONObject): GeminiAsyncTask {
        return GeminiAsyncTask(
            taskId = json.optString("taskId"),
            userId = json.optString("userId"),
            taskType = json.optString("taskType", "BATCH"),
            model = json.optString("model", "gemini-2.5-flash"),
            promptSummary = json.optString("promptSummary"),
            status = json.optString("status", "PENDING"),
            externalResourceName = json.optString("externalResourceName").takeIf { it.isNotBlank() },
            outputUri = json.optString("outputUri").takeIf { it.isNotBlank() },
            resultSummary = json.optString("resultSummary").takeIf { it.isNotBlank() },
            errorMessage = json.optString("errorMessage").takeIf { it.isNotBlank() },
            lastWebhookId = json.optString("lastWebhookId").takeIf { it.isNotBlank() },
            lastEventType = json.optString("lastEventType").takeIf { it.isNotBlank() },
            createdAtMs = json.optLong("createdAtMs", 0L),
            updatedAtMs = json.optLong("updatedAtMs", 0L)
        )
    }

    private fun parseErrorMessage(bodyStr: String, statusCode: Int): String {
        return try {
            val json = JSONObject(bodyStr)
            json.optString("message").takeIf { it.isNotBlank() } ?: "HTTP $statusCode"
        } catch (_: Exception) {
            "HTTP $statusCode"
        }
    }
}
