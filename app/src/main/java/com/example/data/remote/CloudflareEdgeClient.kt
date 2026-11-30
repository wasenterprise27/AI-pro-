package com.example.data.remote

import android.content.Context
import android.content.SharedPreferences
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

data class CloudflareEdgeTrace(
    val edgeReachable: Boolean = false,
    val colo: String = "",
    val country: String = "",
    val tlsVersion: String = "",
    val httpProtocol: String = "",
    val latencyMs: Long = 0L,
    val workerUrl: String = "",
    val workerReachable: Boolean = false,
    val workerRayId: String? = null,
    val backendZoneConfigured: Boolean = false,
    val backendTurnstileConfigured: Boolean = false,
    val checkedAtMs: Long = 0L
)

sealed class CloudflareClientResult<out T> {
    data class Success<T>(val data: T, val message: String) : CloudflareClientResult<T>()
    data class Unconfigured(val message: String) : CloudflareClientResult<Nothing>()
    data class Error(val message: String) : CloudflareClientResult<Nothing>()
}

/**
 * Cloudflare Edge, CDN & Worker Gateway client for AI Pro oo1.
 * - Never stores private Cloudflare API Tokens or Turnstile secrets on-device.
 * - Routes public edge diagnostics via https://cloudflare.com/cdn-cgi/trace and
 *   optional Worker proxy traffic via HTTPS.
 */
object CloudflareEdgeClient {
    private const val TAG = "CloudflareEdgeClient"
    private const val PREFS_NAME = "cloudflare_edge_prefs"
    private const val KEY_WORKER_URL = "cloudflare_worker_url"
    private const val TRACE_ENDPOINT = "https://cloudflare.com/cdn-cgi/trace"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private var prefs: SharedPreferences? = null

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    fun getConfiguredWorkerUrl(): String {
        val savedOverride = prefs?.getString(KEY_WORKER_URL, null).orEmpty()
        val normalizedSaved = normalizeWorkerUrl(savedOverride)
        if (normalizedSaved.isNotEmpty()) return normalizedSaved

        val buildConfigUrl = BuildConfigAccess.readString("CLOUDFLARE_WORKER_URL")
        return normalizeWorkerUrl(buildConfigUrl)
    }

    internal fun normalizeWorkerUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty() || trimmed.equals("YOUR_CLOUDFLARE_WORKER_URL", ignoreCase = true)) {
            return ""
        }
        val isHttps = trimmed.startsWith("https://", ignoreCase = true)
        val isLocalDev = trimmed.startsWith("http://127.0.0.1", ignoreCase = true) ||
            trimmed.startsWith("http://10.0.2.2", ignoreCase = true) ||
            trimmed.startsWith("http://localhost", ignoreCase = true)
        return if (isHttps || isLocalDev) trimmed else ""
    }

    fun saveWorkerUrl(context: Context, rawUrl: String): Boolean {
        init(context)
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            prefs?.edit()?.remove(KEY_WORKER_URL)?.apply()
            return true
        }
        val normalized = normalizeWorkerUrl(trimmed)
        if (normalized.isEmpty()) return false
        prefs?.edit()?.putString(KEY_WORKER_URL, normalized)?.apply()
        return true
    }

    internal fun parseTracePayload(body: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        body.lineSequence().forEach { line ->
            val idx = line.indexOf('=')
            if (idx > 0 && idx < line.length - 1) {
                val key = line.substring(0, idx).trim()
                val value = line.substring(idx + 1).trim()
                if (key.isNotEmpty()) {
                    map[key] = value
                }
            }
        }
        return map
    }

    suspend fun runEdgeDiagnostic(context: Context): CloudflareClientResult<CloudflareEdgeTrace> =
        withContext(Dispatchers.IO) {
            init(context)
            val workerUrl = getConfiguredWorkerUrl()

            try {
                val startNs = System.nanoTime()
                val traceRequest = Request.Builder()
                    .url(TRACE_ENDPOINT)
                    .get()
                    .build()

                var colo = ""
                var loc = ""
                var tls = ""
                var http = ""
                var edgeReachable = false
                var latencyMs = 0L

                okHttpClient.newCall(traceRequest).execute().use { response ->
                    latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    if (response.isSuccessful) {
                        val parsed = parseTracePayload(response.body?.string().orEmpty())
                        colo = parsed["colo"].orEmpty()
                        loc = parsed["loc"].orEmpty()
                        tls = parsed["tls"].orEmpty()
                        http = parsed["http"].orEmpty()
                        edgeReachable = colo.isNotBlank() || parsed.isNotEmpty()
                    }
                }

                var workerReachable = false
                var workerRayId: String? = null
                if (workerUrl.isNotEmpty()) {
                    runCatching {
                        val workerReq = Request.Builder()
                            .url("$workerUrl/cdn-edge/info")
                            .get()
                            .build()
                        okHttpClient.newCall(workerReq).execute().use { resp ->
                            workerRayId = resp.header("X-Cloudflare-Ray") ?: resp.header("cf-ray")
                            if (resp.isSuccessful) {
                                workerReachable = true
                                val json = JSONObject(resp.body?.string().orEmpty())
                                if (colo.isBlank()) colo = json.optString("colo", "")
                                if (loc.isBlank()) loc = json.optString("country", "")
                            }
                        }
                    }.onFailure {
                        Log.w(TAG, "Worker edge info ping failed: ${it.message}")
                    }
                }

                var zoneConfigured = false
                var turnstileConfigured = false
                val backendBase = GeminiWebhookClient.getConfiguredBaseUrl()
                val idToken = runCatching {
                    FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
                }.getOrNull()

                if (backendBase.isNotEmpty() && !idToken.isNullOrBlank()) {
                    runCatching {
                        val statusReq = Request.Builder()
                            .url("$backendBase/api/cloudflare/status")
                            .addHeader("Authorization", "Bearer $idToken")
                            .get()
                            .build()
                        okHttpClient.newCall(statusReq).execute().use { resp ->
                            if (resp.isSuccessful) {
                                val json = JSONObject(resp.body?.string().orEmpty())
                                zoneConfigured = json.optBoolean("zonePurgeConfigured", false)
                                turnstileConfigured = json.optBoolean("turnstileConfigured", false)
                                if (workerRayId.isNullOrBlank()) {
                                    workerRayId = json.optString("cfRay").takeIf { it.isNotBlank() }
                                }
                            }
                        }
                    }.onFailure {
                        Log.w(TAG, "Backend Cloudflare status check skipped: ${it.message}")
                    }
                }

                val trace = CloudflareEdgeTrace(
                    edgeReachable = edgeReachable,
                    colo = colo,
                    country = loc,
                    tlsVersion = tls,
                    httpProtocol = http,
                    latencyMs = latencyMs,
                    workerUrl = workerUrl,
                    workerReachable = workerReachable,
                    workerRayId = workerRayId,
                    backendZoneConfigured = zoneConfigured,
                    backendTurnstileConfigured = turnstileConfigured,
                    checkedAtMs = System.currentTimeMillis()
                )

                val summary = buildString {
                    if (edgeReachable) {
                        append("Cloudflare POP: ${colo.ifBlank { "Edge" }}")
                        if (latencyMs > 0) append(" (${latencyMs}ms)")
                        if (tls.isNotBlank()) append(" • $tls")
                    } else {
                        append("Cloudflare trace unreachable")
                    }
                    if (workerUrl.isNotEmpty()) {
                        append(if (workerReachable) " • Worker Online" else " • Worker Offline")
                    }
                }

                CloudflareClientResult.Success(trace, summary)
            } catch (e: Exception) {
                Log.e(TAG, "Cloudflare diagnostic error", e)
                CloudflareClientResult.Error("Edge check failed: ${e.localizedMessage ?: "Network unavailable"}")
            }
        }

    suspend fun purgeEdgeCache(files: List<String>? = null): CloudflareClientResult<String> =
        withContext(Dispatchers.IO) {
            val backendBase = GeminiWebhookClient.getConfiguredBaseUrl()
            if (backendBase.isEmpty()) {
                return@withContext CloudflareClientResult.Unconfigured(
                    "Set CLOUDFLARE_WORKER_URL or BACKEND_BASE_URL to purge Cloudflare CDN cache."
                )
            }

            val idToken = runCatching {
                FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
            }.getOrNull()
            if (idToken.isNullOrBlank()) {
                return@withContext CloudflareClientResult.Error("Sign in with Google first to purge cache.")
            }

            try {
                val payload = JSONObject().apply {
                    if (!files.isNullOrEmpty()) {
                        put("files", JSONArray(files))
                    }
                }
                val request = Request.Builder()
                    .url("$backendBase/api/cloudflare/purge-cache")
                    .addHeader("Authorization", "Bearer $idToken")
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    val json = runCatching { JSONObject(bodyStr) }.getOrNull()
                    val message = json?.optString("message").orEmpty()
                    if (response.isSuccessful && json?.optBoolean("success") == true) {
                        CloudflareClientResult.Success(
                            data = message.ifBlank { "Cloudflare cache purged." },
                            message = message.ifBlank { "Cloudflare cache purged." }
                        )
                    } else {
                        CloudflareClientResult.Error(
                            message.ifBlank { "Cache purge returned HTTP ${response.code}" }
                        )
                    }
                }
            } catch (e: Exception) {
                CloudflareClientResult.Error("Cache purge error: ${e.localizedMessage ?: "Unknown error"}")
            }
        }
}
