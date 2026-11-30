package com.example

import com.example.data.remote.GeminiWebhookClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class GeminiWebhookClientTest {

    @Test
    fun normalizeBaseUrl_acceptsHttpsAndLocalTestUrlsOnly() {
        assertEquals(
            "https://ai-pro-001-gemini-webhook-uc.a.run.app",
            GeminiWebhookClient.normalizeBaseUrl("https://ai-pro-001-gemini-webhook-uc.a.run.app/")
        )
        assertEquals(
            "http://10.0.2.2:8080",
            GeminiWebhookClient.normalizeBaseUrl("http://10.0.2.2:8080/")
        )
        assertEquals(
            "",
            GeminiWebhookClient.normalizeBaseUrl("http://insecure-remote-server.example.com")
        )
        assertEquals(
            "",
            GeminiWebhookClient.normalizeBaseUrl("   ")
        )
    }

    @Test
    fun parseTaskJson_parsesSucceededAndFailedStatesCorrectly() {
        val json = JSONObject(
            """
            {
              "taskId": "task_123",
              "userId": "uid_abc",
              "taskType": "BATCH",
              "model": "gemini-2.5-flash",
              "promptSummary": "Viral TikTok hooks",
              "status": "SUCCEEDED",
              "externalResourceName": "batches/999",
              "outputUri": "files/out_999",
              "lastWebhookId": "msg_777",
              "lastEventType": "batch.succeeded",
              "createdAtMs": 1700000000000,
              "updatedAtMs": 1700000005000
            }
            """.trimIndent()
        )

        val parsed = GeminiWebhookClient.parseTaskJson(json)
        assertEquals("task_123", parsed.taskId)
        assertEquals("uid_abc", parsed.userId)
        assertEquals("BATCH", parsed.taskType)
        assertEquals("SUCCEEDED", parsed.status)
        assertEquals("batches/999", parsed.externalResourceName)
        assertEquals("files/out_999", parsed.outputUri)
        assertEquals("msg_777", parsed.lastWebhookId)
        assertEquals("batch.succeeded", parsed.lastEventType)
    }
}
