package com.example

import com.example.music.ArtistStatus
import com.example.music.AudioFormat
import com.example.music.MusicJsonParser
import com.example.music.MusicPricingLogic
import com.example.music.MusicQueuePlanner
import com.example.music.MusicRole
import com.example.music.MusicTrack
import com.example.music.PlaybackRepeatMode
import com.example.music.RoyaltySettings
import com.example.music.TrackAccessRule
import com.example.music.TrackModerationStatus
import com.example.music.TrackProcessingStatus
import com.example.music.WithdrawalStatus
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicUnitTest {

    @Test
    fun computePaidPurchaseSplit_appliesConfiguredFeesAnd80_20Split() {
        val defaultSettings = RoyaltySettings(
            paidDownloadArtistPct = 80.0,
            paidDownloadPlatformPct = 20.0,
            estimatedStoreFeePct = 15.0,
            estimatedTaxReservePct = 0.0
        )
        val res = MusicPricingLogic.computePaidPurchaseSplit(10.0, defaultSettings)
        assertEquals(10.0, res.grossAmountUsd, 0.001)
        assertEquals(1.5, res.platformFeeUsd, 0.001)
        assertEquals(0.0, res.taxWithheldUsd, 0.001)
        assertEquals(8.5, res.netDistributableUsd, 0.001)
        assertEquals(6.8, res.artistNetUsd, 0.001)
        assertEquals(1.7, res.platformNetUsd, 0.001)

        val taxedSettings = RoyaltySettings(
            paidDownloadArtistPct = 80.0,
            paidDownloadPlatformPct = 20.0,
            estimatedStoreFeePct = 15.0,
            estimatedTaxReservePct = 5.0
        )
        val resTax = MusicPricingLogic.computePaidPurchaseSplit(20.0, taxedSettings)
        assertEquals(3.0, resTax.platformFeeUsd, 0.001)
        assertEquals(1.0, resTax.taxWithheldUsd, 0.001)
        assertEquals(16.0, resTax.netDistributableUsd, 0.001)
        assertEquals(12.8, resTax.artistNetUsd, 0.001)
        assertEquals(3.2, resTax.platformNetUsd, 0.001)
    }

    @Test
    fun detectAudioFormat_supportsOnlyValidAudioFormats() {
        assertEquals(AudioFormat.MP3, MusicPricingLogic.detectAudioFormat("song.mp3", "audio/mpeg"))
        assertEquals(AudioFormat.WAV, MusicPricingLogic.detectAudioFormat("master.WAV", "audio/wav"))
        assertEquals(AudioFormat.FLAC, MusicPricingLogic.detectAudioFormat("lossless.flac", "audio/flac"))
        assertEquals(AudioFormat.AAC, MusicPricingLogic.detectAudioFormat("voice.m4a", "audio/mp4"))
        assertEquals(AudioFormat.AAC, MusicPricingLogic.detectAudioFormat("clip.aac", "audio/aac"))
        assertNull(MusicPricingLogic.detectAudioFormat("script.pdf", "application/pdf"))
        assertNull(MusicPricingLogic.detectAudioFormat("payload.exe", "application/octet-stream"))
    }

    @Test
    fun sha256Hex_computesDeterministicStandardDigest() {
        val hash = MusicPricingLogic.sha256Hex("abc".toByteArray(Charsets.UTF_8))
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            hash
        )
    }

    @Test
    fun queuePlanner_handlesRepeatShufflePreviousAndMoveTrack() {
        // Next without repeat stops at end
        assertEquals(1, MusicQueuePlanner.nextIndex(0, 3, PlaybackRepeatMode.OFF, false))
        assertNull(MusicQueuePlanner.nextIndex(2, 3, PlaybackRepeatMode.OFF, false))

        // Repeat ALL wraps to 0
        assertEquals(0, MusicQueuePlanner.nextIndex(2, 3, PlaybackRepeatMode.ALL, false))

        // Repeat ONE stays on current track
        assertEquals(1, MusicQueuePlanner.nextIndex(1, 3, PlaybackRepeatMode.ONE, true))

        // Shuffle avoids staying on same index when queue > 1
        val shuffled = MusicQueuePlanner.nextIndex(1, 3, PlaybackRepeatMode.OFF, true, randomSeed = 2)
        assertNotNull(shuffled)
        assertTrue(shuffled != 1)

        // Previous restarts current track when > 4000ms elapsed
        assertEquals(2, MusicQueuePlanner.previousIndex(2, 3, positionMs = 5500L, PlaybackRepeatMode.OFF))
        assertEquals(1, MusicQueuePlanner.previousIndex(2, 3, positionMs = 1500L, PlaybackRepeatMode.OFF))
        assertEquals(2, MusicQueuePlanner.previousIndex(0, 3, positionMs = 1000L, PlaybackRepeatMode.ALL))

        // Reorder queue cleanly
        val tracks = listOf(
            MusicTrack(trackId = "t1", title = "One"),
            MusicTrack(trackId = "t2", title = "Two"),
            MusicTrack(trackId = "t3", title = "Three")
        )
        val reordered = MusicQueuePlanner.moveTrack(tracks, fromIndex = 0, toIndex = 2)
        assertEquals(listOf("t2", "t3", "t1"), reordered.map { it.trackId })
    }

    @Test
    fun musicJsonParser_parsesHomeDashboardAdminPoolAndWithdrawal() {
        val homeJson = JSONObject().apply {
            put("role", "ARTIST")
            put("artistStatus", "APPROVED")
            put("isAdmin", true)
            put("royaltySettings", JSONObject().apply {
                put("adRevenueArtistPoolPct", 70.0)
                put("adRevenuePlatformPct", 30.0)
                put("paidDownloadArtistPct", 80.0)
                put("paidDownloadPlatformPct", 20.0)
                put("minimumWithdrawalUsd", 25.0)
                put("minValidStreamSeconds", 30)
            })
            put("genres", JSONArray().apply {
                put(JSONObject().apply {
                    put("genreId", "afrobeats")
                    put("name", "Afrobeats")
                    put("slug", "afrobeats")
                    put("active", true)
                    put("trackCount", 4)
                })
            })
            put("trendingTracks", JSONArray().apply {
                put(JSONObject().apply {
                    put("trackId", "trk_1")
                    put("artistId", "art_1")
                    put("artistName", "Studio Vega")
                    put("title", "Midnight Horizon")
                    put("genre", "Afrobeats")
                    put("audioFormat", "FLAC")
                    put("accessRule", "PAID")
                    put("priceUsd", 2.99)
                    put("playProductId", "music_track_midnight")
                    put("processingStatus", "READY")
                    put("moderationStatus", "APPROVED")
                    put("validStreamsCount", 120)
                })
            })
            put("entitledTrackIds", JSONArray(listOf("trk_1")))
        }

        val home = MusicJsonParser.parseHomeState(homeJson)
        assertEquals(MusicRole.ARTIST, home.role)
        assertEquals(ArtistStatus.APPROVED, home.artistStatus)
        assertTrue(home.isAdmin)
        assertEquals(70.0, home.royaltySettings.adRevenueArtistPoolPct, 0.001)
        assertEquals(80.0, home.royaltySettings.paidDownloadArtistPct, 0.001)
        assertEquals(25.0, home.royaltySettings.minimumWithdrawalUsd, 0.001)
        assertEquals(1, home.genres.size)
        assertEquals(1, home.trendingTracks.size)
        val t = home.trendingTracks.first()
        assertEquals(AudioFormat.FLAC, t.audioFormat)
        assertEquals(TrackAccessRule.PAID, t.accessRule)
        assertEquals(TrackProcessingStatus.READY, t.processingStatus)
        assertEquals(TrackModerationStatus.APPROVED, t.moderationStatus)
        assertTrue(home.entitledTrackIds.contains("trk_1"))

        val dashJson = JSONObject().apply {
            put("artistStatus", "APPROVED")
            put("wallet", JSONObject().apply {
                put("artistId", "art_1")
                put("availableBalanceUsd", 48.20)
                put("pendingEarningsUsd", 5.0)
                put("paidEarningsUsd", 120.0)
                put("totalAdRevenueUsd", 18.20)
                put("totalPaidDownloadUsd", 30.0)
            })
            put("followers", JSONArray().apply {
                put(JSONObject().apply { put("followerUid", "uid_listener_99") })
            })
            put("monthlyPerformance", JSONArray().apply {
                put(JSONObject().apply {
                    put("monthKey", "2026-12")
                    put("earningsUsd", 48.20)
                    put("streams", 240)
                    put("downloads", 16)
                })
            })
        }
        val dash = MusicJsonParser.parseArtistDashboard(dashJson)
        assertEquals(48.20, dash.wallet?.availableBalanceUsd ?: 0.0, 0.001)
        assertEquals(listOf("uid_listener_99"), dash.followerUids)
        assertEquals("2026-12", dash.monthlyPerformance.first().monthKey)

        val pool = MusicJsonParser.parsePool(JSONObject().apply {
            put("poolId", "pool_1")
            put("periodKey", "2026-12")
            put("verifiedAdMobRevenueUsd", 100.0)
            put("artistPoolSharePct", 70.0)
            put("platformSharePct", 30.0)
            put("artistPoolTotalUsd", 70.0)
            put("totalEligibleDownloads", 140)
        })
        assertEquals(70.0, pool.artistPoolTotalUsd, 0.001)
        assertEquals(140, pool.totalEligibleDownloads)

        val withdrawal = MusicJsonParser.parseWithdrawal(JSONObject().apply {
            put("withdrawalId", "wdr_1")
            put("artistId", "art_1")
            put("amountUsd", 30.0)
            put("status", "PAID")
            put("providerPayoutRef", "tr_stripe_12345")
            put("providerConfirmed", true)
        })
        assertEquals(WithdrawalStatus.PAID, withdrawal.status)
        assertTrue(withdrawal.providerConfirmed)
        assertFalse(MusicJsonParser.parseWithdrawal(JSONObject().apply {
            put("status", "PENDING")
        }).providerConfirmed)
    }

    @Test
    fun musicJsonParser_parsesLivestreamsInHomeAndDashboard() {
        val streamObj = JSONObject().apply {
            put("streamId", "str_live_001")
            put("artistId", "art_1")
            put("artistName", "DJ Nova")
            put("title", "Studio Beat Session")
            put("genre", "Afrobeats")
            put("streamUrl", "https://stream.example.com/live.m3u8")
            put("status", "LIVE")
            put("viewerCount", 42)
            put("peakViewers", 58)
        }
        val parsed = MusicJsonParser.parseLivestream(streamObj)
        assertEquals("str_live_001", parsed.streamId)
        assertEquals("DJ Nova", parsed.artistName)
        assertEquals("LIVE", parsed.status)
        assertEquals(42, parsed.viewerCount)
        assertEquals(58, parsed.peakViewers)

        val homeWithStreams = MusicJsonParser.parseHomeState(
            JSONObject().apply {
                put("livestreams", JSONArray().apply { put(streamObj) })
            }
        )
        assertEquals(1, homeWithStreams.livestreams.size)
        assertEquals("Studio Beat Session", homeWithStreams.livestreams.first().title)

        val dashWithStreams = MusicJsonParser.parseArtistDashboard(
            JSONObject().apply {
                put("artistStatus", "APPROVED")
                put("livestreams", JSONArray().apply { put(streamObj) })
            }
        )
        assertEquals(1, dashWithStreams.livestreams.size)
    }
}
