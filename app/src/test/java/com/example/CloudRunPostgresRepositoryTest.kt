package com.example

import com.example.data.remote.CloudRunPostgresRepository
import com.example.data.remote.GeminiRepository
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudRunPostgresRepositoryTest {

    @Test
    fun parseUsage_readsPostgreSqlUsageMetrics() {
        val json = JSONObject(
            """
            {
              "planTier": "PRO",
              "aiRequestsUsed": 12,
              "dailyAiLimit": 250,
              "videoRequestsUsed": 3,
              "dailyVideoLimit": 30,
              "availableCredits": 2950
            }
            """.trimIndent()
        )
        val parsed = CloudRunPostgresRepository.parseUsage(json)
        assertEquals("PRO", parsed.planTier)
        assertEquals(12, parsed.aiRequestsUsed)
        assertEquals(250, parsed.dailyAiLimit)
        assertEquals(3, parsed.videoRequestsUsed)
        assertEquals(30, parsed.dailyVideoLimit)
        assertEquals(2950, parsed.availableCredits)
    }

    @Test
    fun parseProjectsBundle_parsesSavedContentAndVideoProjects() {
        val json = JSONObject(
            """
            {
              "contents": [
                {
                  "id": "11111111-1111-1111-1111-111111111111",
                  "title": "TikTok Launch Hook",
                  "contentType": "CAPTION",
                  "platform": "TikTok",
                  "hooks": ["Stop scrolling!"],
                  "captionsAndBody": "Try AI Pro oo1 today.",
                  "cta": "Link in bio",
                  "hashtags": ["#AIPro001"],
                  "seoKeywords": ["ai content"],
                  "viralScore": 92
                }
              ],
              "videoProjects": [
                {
                  "id": "22222222-2222-2222-2222-222222222222",
                  "title": "Veo Product Reveal",
                  "prompt": "Matte black studio headphones",
                  "durationSeconds": 30,
                  "aspectRatio": "9:16",
                  "engine": "Veo 2",
                  "style": "Cinematic 4K",
                  "cameraMotion": "Dolly push",
                  "musicTrack": "Lo-Fi",
                  "voiceoverVoice": "Kore",
                  "scenes": [
                    {
                      "sceneNumber": 1,
                      "startSec": 0,
                      "endSec": 5,
                      "visualDescription": "Close-up pan",
                      "captionOverlay": "STUDIO SOUND",
                      "cameraMove": "Dolly push"
                    }
                  ],
                  "tags": ["#Veo2"]
                }
              ],
              "directorProjects": [{}],
              "affiliateContents": [{}],
              "history": [{}, {}]
            }
            """.trimIndent()
        )
        val bundle = CloudRunPostgresRepository.parseProjectsBundle(json)
        assertEquals(1, bundle.contents.size)
        assertEquals("TikTok Launch Hook", bundle.contents[0].title)
        assertEquals(1, bundle.videoProjects.size)
        assertEquals("Veo Product Reveal", bundle.videoProjects[0].title)
        assertEquals(1, bundle.videoProjects[0].scenes.size)
        assertEquals(1, bundle.directorProjectCount)
        assertEquals(1, bundle.affiliateCount)
        assertEquals(2, bundle.historyCount)
    }

    @Test
    fun resolveAiEndpoint_usesConfiguredUrlOrFallsBackCleanly() {
        val url = GeminiRepository.resolveAiEndpoint("/api/ai/content-package", "cgGenerateContentPackage")
        assertTrue(
            url.endsWith("/api/ai/content-package") || url.endsWith("/cgGenerateContentPackage")
        )
    }

    @Test
    fun datasetConfig_exposesIntegratedDatasetIdAndParsesBackendMetadata() {
        assertEquals("ai_pro_oo1", CloudRunPostgresRepository.getConfiguredDatasetId())
        assertEquals("praxis-zoo-501206-t0.ai_pro_oo1", CloudRunPostgresRepository.getDatasetFullReference())
        assertEquals(
            "praxis-zoo-501206-t0:europe-west2:ai-pro-oo1-db",
            CloudRunPostgresRepository.getCloudSqlConnectionId()
        )

        val parsed = CloudRunPostgresRepository.parseDatasetInfo(
            JSONObject(
                """
                {
                  "datasetId": "ai_pro_oo1",
                  "fullDatasetReference": "praxis-zoo-501206-t0.ai_pro_oo1",
                  "gcpProjectId": "praxis-zoo-501206-t0",
                  "location": "europe-west2",
                  "databaseName": "ai_pro_oo1",
                  "cloudSqlConnectionName": "praxis-zoo-501206-t0:europe-west2:ai-pro-oo1-db",
                  "bigqueryConnectionId": "ai-pro-oo1-cloudsql"
                }
                """.trimIndent()
            )
        )
        assertEquals("ai_pro_oo1", parsed.datasetId)
        assertEquals("europe-west2", parsed.location)
        assertEquals("ai-pro-oo1-cloudsql", parsed.bigqueryConnectionId)
    }
}
