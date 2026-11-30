package com.example

import com.example.data.remote.CloudflareEdgeClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudflareEdgeClientTest {

    @Test
    fun normalizeWorkerUrl_rejectsPlaceholdersAndInsecureHttp() {
        assertEquals("", CloudflareEdgeClient.normalizeWorkerUrl(""))
        assertEquals("", CloudflareEdgeClient.normalizeWorkerUrl("   "))
        assertEquals("", CloudflareEdgeClient.normalizeWorkerUrl("YOUR_CLOUDFLARE_WORKER_URL"))
        assertEquals("", CloudflareEdgeClient.normalizeWorkerUrl("http://example.workers.dev"))
        assertEquals("", CloudflareEdgeClient.normalizeWorkerUrl("ftp://example.workers.dev"))
    }

    @Test
    fun normalizeWorkerUrl_acceptsHttpsAndLocalDevAndTrimsTrailingSlash() {
        assertEquals(
            "https://ai-pro-001-edge.example.workers.dev",
            CloudflareEdgeClient.normalizeWorkerUrl("  https://ai-pro-001-edge.example.workers.dev/  ")
        )
        assertEquals(
            "http://10.0.2.2:8787",
            CloudflareEdgeClient.normalizeWorkerUrl("http://10.0.2.2:8787/")
        )
    }

    @Test
    fun parseTracePayload_extractsCloudflarePopCountryTlsAndHttp() {
        val sampleTrace = """
            fl=21f45
            h=cloudflare.com
            ip=203.0.113.10
            ts=1732944000.123
            visit_scheme=https
            uag=okhttp/4.12.0
            colo=LHR
            sliver=none
            http=http/2
            loc=GB
            tls=TLSv1.3
            sni=plaintext
            warp=off
            gateway=off
        """.trimIndent()

        val parsed = CloudflareEdgeClient.parseTracePayload(sampleTrace)
        assertEquals("LHR", parsed["colo"])
        assertEquals("GB", parsed["loc"])
        assertEquals("TLSv1.3", parsed["tls"])
        assertEquals("http/2", parsed["http"])
        assertTrue(parsed.containsKey("fl"))
    }
}
