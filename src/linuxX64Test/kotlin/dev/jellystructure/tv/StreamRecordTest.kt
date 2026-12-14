package dev.jellystructure.tv

import dev.jellystructure.db.createDatabase
import dev.jellystructure.shared.tv.PlaybackQoeReport
import dev.jellystructure.shared.tv.QoeStall
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Phase 309 (FR-309-1/-2/-3/-8) — the per-device stream record: what counts, what it lets a device take. */
class StreamRecordTest {
    private val path = "/tmp/jellystructure-test-309-record-${getpid()}.db"
    private val db = createDatabase(path)

    @AfterTest fun cleanup() { platform.posix.unlink(path) }

    private fun stall(after: Long, ms: Long, variant: Long? = null) =
        QoeStall(afterFirstFrameMs = after, positionMs = after, bufferedMs = 0, durationMs = ms, phase = "mid", variantBps = variant)

    @Test fun `a stall counts at 2 s — or two within a minute`() {
        assertEquals(emptyList(), countingStalls(listOf(stall(10_000, 1_999))))
        assertEquals(1, countingStalls(listOf(stall(10_000, 2_000))).size)
        assertEquals(2, countingStalls(listOf(stall(10_000, 300), stall(65_000, 400))).size)
        assertEquals(emptyList(), countingStalls(listOf(stall(10_000, 300), stall(80_000, 400))))
    }

    @Test fun `a two-minute hold with no stall proves the stream`() {
        val sample = RecordSample(8_000_000, emptyList(), perItem = true)
        val (r1, h1) = foldRecord(StreamRecord(), null, sample, now = 1_000)
        assertNull(r1.provenBps)
        val (r2, h2) = foldRecord(r1, h1, sample, now = 1_000 + PROOF_HOLD_SEC - 1)
        assertNull(r2.provenBps)
        val (r3, _) = foldRecord(r2, h2, sample, now = 1_000 + PROOF_HOLD_SEC)
        assertEquals(8_000_000, r3.provenBps)
        assertEquals(1_000 + PROOF_HOLD_SEC, r3.provenAt)
        // A switch restarts the hold.
        val (_, h4) = foldRecord(r3, h2, RecordSample(12_000_000, emptyList(), true), now = 1_200)
        assertEquals(12_000_000, h4!!.variantBps)
        assertEquals(1_200, h4.sinceSec)
    }

    @Test fun `DEB-5621 FR-25 — a Samsung first-frame report and one 121 s later prove its rung and a stall in the second does not`() {
        // The Samsung sends no bandwidth_estimate_bps and no variant but the rung it plays: only variantBps and the stalls reach the fold.
        val rung = 4_000_000L
        val clean = RecordSample(rung, emptyList(), perItem = true)
        val (r1, h1) = foldRecord(StreamRecord(), null, clean, now = 5_000)
        assertNull(r1.provenBps, "the first-frame report opens the hold and proves nothing")
        val (r2, _) = foldRecord(r1, h1, clean, now = 5_000 + 121)
        assertEquals(rung, r2.provenBps)
        assertEquals(5_000 + 121, r2.provenAt)

        val stalled = RecordSample(rung, listOf(stall(after = 60_000, ms = 1_500, variant = rung)), perItem = true)
        val (s2, hs2) = foldRecord(r1, h1, stalled, now = 5_000 + 121)
        assertNull(s2.provenBps, "a stall between the two reports restarts the hold")
        assertEquals(5_000 + 121, hs2!!.sinceSec)
    }

    @Test fun `DEB-5621 FR-25 — a direct play with no variant of its own proves the file's bitrate`() {
        // PlaybackService reads the file's bitrate (fileStreamBpsOf) when a direct play's report carries no variant_bandwidth_bps.
        val file = 14_000_000L
        val sample = RecordSample(file, emptyList(), perItem = true)
        val (r1, h1) = foldRecord(StreamRecord(), null, sample, now = 9_000)
        val (r2, _) = foldRecord(r1, h1, sample, now = 9_000 + 121)
        assertEquals(file, r2.provenBps)
    }

    @Test fun `a hold older than the stall neither proves nor clears it`() {
        // The previous play of this file held 53 Mbps for hours; the new play's hand-over has just written the stall.
        val stalled = StreamRecord(stalledBps = 53_000_000, stalledAt = 10_000)
        val old = HoldState(53_000_000, 1_000, 0)
        val (kept, h) = foldRecord(stalled, old, RecordSample(53_000_000, emptyList(), true), now = 10_000)
        assertEquals(53_000_000, kept.stalledBps)
        assertNull(kept.provenBps)
        assertEquals(10_000, h!!.sinceSec)
        // A hold begun after the stall ends it only once it has run PROOF_HOLD_SEC.
        val (early, h2) = foldRecord(kept, h, RecordSample(53_000_000, emptyList(), true), now = 10_000 + PROOF_HOLD_SEC - 1)
        assertEquals(53_000_000, early.stalledBps)
        val (cleared, _) = foldRecord(early, h2, RecordSample(53_000_000, emptyList(), true), now = 10_000 + PROOF_HOLD_SEC)
        assertNull(cleared.stalledBps)
        assertEquals(53_000_000, cleared.provenBps)
    }

    @Test fun `a counting stall lowers the record for 1 h and restarts the hold`() {
        val rec = StreamRecord(provenBps = 20_000_000, provenAt = 900)
        val hold = HoldState(24_000_000, 500, 0)
        val (after, h) = foldRecord(rec, hold, RecordSample(24_000_000, listOf(stall(60_000, 3_000, 24_000_000)), true), now = 1_000)
        assertEquals(24_000_000, after.stalledBps)
        assertEquals(1_000, after.stalledAt)
        assertEquals(1, h!!.stallsSeen)
        assertEquals(1_000, h.sinceSec)
        assertEquals(19_200_000, canTake(after, 1_000))            // min(proven 20, stalled 24 × 0.8)
        assertEquals(20_000_000, canTake(after, 1_000 + STALL_HOLD_SEC + 1))   // the stall is forgotten after 1 h
        // The same stall posted again is not new.
        val (again, _) = foldRecord(after, h, RecordSample(24_000_000, listOf(stall(60_000, 3_000, 24_000_000)), true), now = 1_050)
        assertEquals(after, again)
        // A short stall restarts the hold but lowers nothing.
        val (short, h2) = foldRecord(StreamRecord(), HoldState(8_000_000, 0, 0), RecordSample(8_000_000, listOf(stall(10_000, 500)), true), now = 300)
        assertNull(short.stalledBps)
        assertEquals(300, h2!!.sinceSec)
    }

    @Test fun `a legacy row is never read`() {
        val rec = StreamRecord()
        val (after, hold) = foldRecord(rec, null, RecordSample(8_000_000, listOf(stall(10_000, 9_000)), perItem = false), now = 10)
        assertEquals(rec, after)
        assertNull(hold)
    }

    @Test fun `what a device can take`() {
        assertNull(canTake(null, 1_000))
        assertNull(canTake(StreamRecord(), 1_000))
        // A measurement × 0.7, a proof as is, the higher of the two.
        assertEquals(14_000_000, canTake(StreamRecord(measuredBps = 20_000_000, measuredAt = 900), 1_000))
        assertEquals(16_000_000, canTake(StreamRecord(provenBps = 16_000_000, provenAt = 900, measuredBps = 20_000_000, measuredAt = 900), 1_000))
        assertEquals(17_500_000, canTake(StreamRecord(provenBps = 4_500_000, provenAt = 900, measuredBps = 25_000_000, measuredAt = 900), 1_000))
        // Older than 30 days is none.
        assertNull(canTake(StreamRecord(provenBps = 16_000_000, provenAt = 0), RECORD_MAX_AGE_SEC + 1))
        // The newer of the probe and the QoE rows' measurement wins.
        assertEquals(7_000_000, canTake(StreamRecord(measuredBps = 20_000_000, measuredAt = 100), 1_000, qoeMeasuredBps = 10_000_000, qoeMeasuredAt = 900))
        assertEquals(14_000_000, canTake(StreamRecord(measuredBps = 20_000_000, measuredAt = 950), 1_000, qoeMeasuredBps = 10_000_000, qoeMeasuredAt = 900))
    }

    @Test fun `the probe runs when nothing was measured within 24 h`() {
        assertTrue(probeNeeded(null, 1_000_000, null))
        assertFalse(probeNeeded(StreamRecord(measuredBps = 20_000_000, measuredAt = 1_000_000 - 3_600), 1_000_000, null))
        assertTrue(probeNeeded(StreamRecord(measuredBps = 20_000_000, measuredAt = 1_000_000 - MEASUREMENT_FRESH_SEC - 1), 1_000_000, null))
        assertFalse(probeNeeded(null, 1_000_000, qoeAt = 1_000_000 - 60))
    }

    @Test fun `the negotiation's cap`() {
        assertEquals(NO_RECORD_DIRECT_PLAY_BPS, negotiationCap(adaptive = true, take = null))
        assertNull(negotiationCap(adaptive = false, take = null))   // a player that can't climb is never pinned low
        assertEquals(30_000_000, negotiationCap(adaptive = true, take = 30_000_000))
        assertEquals(30_000_000, negotiationCap(adaptive = false, take = 30_000_000))
    }

    @Test fun `a direct play proves the file's whole bitrate`() {
        // Found live 2026-10-09: a 2 h 4 min remux, 51.6 Mbps of picture + TrueHD, 52.9 GB on disk. Proving the picture
        // plus a little audio (54.5 Mbps) capped the same film's next start below Jellyfin's 56.7 Mbps: a transcode.
        val proof = directPlayStreamBps(52_921_788_821, 7_469_280, 51_625_050)!!
        assertTrue(proof in 57_000_000..58_500_000, "$proof")
        assertTrue(proof >= 52_921_788_821L * 8_000 / 7_469_280, "never below what Jellyfin compares")
        assertEquals((51_625_050 * 1.05).toLong() + 256_000L, directPlayStreamBps(null, 7_469_280, 51_625_050), "no size: the old estimate")
        assertEquals((51_625_050 * 1.05).toLong() + 256_000L, directPlayStreamBps(52_921_788_821, 0, 51_625_050))
        assertNull(directPlayStreamBps(null, null, null))
    }

    @Test fun `a freeze recovery negotiates under the rung that froze and never direct plays the source`() {
        // DEB-2513 (FR-5.2/5.3): the frozen 2160p rung's BANDWIDTH was 30384k; the take had grown to 70 Mbps by the restream,
        // so a 65 Mbps source came back as a direct play, above the rung that froze.
        val source = 64_976_000L
        val cap = recoveryNegotiationCap(negotiationCap(adaptive = true, take = 70_000_000, tvApp = true), belowBandwidthBps = 30_384_000)
        assertEquals(30_383_999, cap)
        assertTrue(source > cap!!, "Jellyfin refuses the direct play")
        assertEquals(30_383_999, recoveryNegotiationCap(null, 30_384_000), "a TV app with no record is bounded too")
        assertEquals(8_000_000, recoveryNegotiationCap(8_000_000, 30_384_000), "a lower take still wins")
        assertEquals(70_000_000, recoveryNegotiationCap(70_000_000, null), "a restream that is not a recovery is untouched")
        assertNull(recoveryNegotiationCap(null, null))
    }

    @Test fun `a TV app with no record plays what its decoder takes and not a guess`() {
        // Found live 2026-10-09: a Cast Connect start on the BRAVIA with no record was capped at 8 Mbps (a 1080p
        // transcode of a 4K film it plays directly). The decode ceiling (max_video_bitrate) decides instead.
        assertNull(negotiationCap(adaptive = true, take = null, tvApp = true))
        assertEquals(20_000_000, negotiationCap(adaptive = true, take = 20_000_000, tvApp = true), "a record still caps it")
        assertEquals(NO_RECORD_DIRECT_PLAY_BPS, negotiationCap(adaptive = true, take = null, tvApp = false), "a phone keeps the 8 Mbps start")
        fun dev(platform: String?, kind: String) = dev.jellystructure.auth.DeviceData("d", "t", "u", "anna", "jt", isAdmin = false, platform = platform, kind = kind)
        assertTrue(dev("tv", "tv").isTvApp)
        assertFalse(dev("tv", "cast").isTvApp, "the Cast web receiver is not the TV app")
        assertFalse(dev("cast", "cast").isTvApp)
        assertFalse(dev("phone", "phone").isTvApp)
        assertFalse(dev("mac", "tv").isTvApp)
        assertFalse(dev(null, "tv").isTvApp, "a device that never said what it is gets no exemption")
    }

    @Test fun `the store keeps one row per device`() {
        val store = StreamRecordStore(db)
        assertNull(store.get("tv"))
        store.put("tv", StreamRecord(provenBps = 8_000_000, provenAt = 10), now = 10)
        store.put("tv", StreamRecord(provenBps = 8_000_000, provenAt = 10, stalledBps = 24_000_000, stalledAt = 20), now = 20)
        assertEquals(StreamRecord(provenBps = 8_000_000, provenAt = 10, stalledBps = 24_000_000, stalledAt = 20), store.get("tv"))
        assertEquals(setOf("tv"), store.all().keys)
    }

    @Test fun `the QoE row keeps the start rung and the encoder`() {
        val qoe = PlaybackQoeStore(db)
        qoe.record("tv", "ps-1", PlaybackQoeReport(itemId = "film", directPlay = false, perItem = true, startVariantBps = 4_400_000), encoder = "ours")
        val row = qoe.recentForDevice("tv").single()
        assertEquals(4_400_000, row.startVariantBps)
        assertEquals("ours", row.encoder)
    }

    // DEB-8550 (DEB-4541 FR-8) — a failed start holds the device to the floor.
    private val home = StreamRecord(provenBps = 6_190_000, provenAt = 900, measuredBps = 82_800_000, measuredAt = 950)

    @Test fun `FR-8 — a start that failed with -1 on a copy at 24 Mb s writes the stall hold`() {
        val after = foldStartFailure(home, status = -1, streamBps = 24_000_000, serverFaultAt = 0, now = 1_000)
        assertEquals(24_000_000, after.stalledBps)
        assertEquals(1_000, after.stalledAt)
        assertEquals(1_000, after.startFailedAt)
        assertTrue(stallCapOf(after, 1_001) != null, "a live stall hold")
        assertEquals(19_200_000, stallCapOf(after, 1_001), "0.8 × the failed stream")
    }

    @Test fun `FR-8 — a 404 and a 503 and an unknown stream and a status-less report write nothing`() {
        for (status in listOf(404, 503, 401, 500, null))
            assertEquals(home, foldStartFailure(home, status, 24_000_000, 0, 1_000), "status $status")
        assertEquals(home, foldStartFailure(home, -1, null, 0, 1_000))
        assertEquals(home, foldStartFailure(home, -1, 0, 0, 1_000))
    }

    @Test fun `FR-8 — a -1 inside the server-fault window writes nothing and one just outside writes`() {
        assertEquals(home, foldStartFailure(home, -1, 24_000_000, serverFaultAt = 1_000 - SERVER_FAULT_WINDOW_SEC, now = 1_000))
        assertEquals(home, foldStartFailure(home, -1, 24_000_000, serverFaultAt = 990, now = 1_000))
        assertEquals(24_000_000, foldStartFailure(home, -1, 24_000_000, serverFaultAt = 1_000 - SERVER_FAULT_WINDOW_SEC - 1, now = 1_000).stalledBps)
    }

    @Test fun `FR-8 — a proof at or above the failed stream still clears the hold and one under it does not`() {
        val failed = foldStartFailure(home, -1, 24_000_000, 0, now = 1_000)
        val sample = { bps: Long -> RecordSample(bps, emptyList(), perItem = true) }
        // The hold began after the failure: a 2 min hold at 30 Mb/s proves it and clears the stall (and the failed-start mark with it).
        val (r1, h1) = foldRecord(failed, null, sample(30_000_000), now = 1_010)
        val (r2, _) = foldRecord(r1, h1, sample(30_000_000), now = 1_010 + PROOF_HOLD_SEC)
        assertEquals(30_000_000, r2.provenBps)
        assertNull(r2.stalledBps); assertNull(r2.stalledAt); assertNull(r2.startFailedAt)
        val (u1, uh1) = foldRecord(failed, null, sample(2_000_000), now = 1_010)
        val (u2, _) = foldRecord(u1, uh1, sample(2_000_000), now = 1_010 + PROOF_HOLD_SEC)
        assertEquals(24_000_000, u2.stalledBps, "a proof under the failed stream leaves the hold")
        assertEquals(1_000, u2.startFailedAt)
    }

    @Test fun `FR-8 — a later stall takes the hold over from the failed start`() {
        val failed = foldStartFailure(home, -1, 24_000_000, 0, now = 1_000)
        val stalled = RecordSample(2_000_000, listOf(stall(after = 20_000, ms = 3_000, variant = 2_000_000)), perItem = true)
        val (r, _) = foldRecord(failed, null, stalled, now = 1_100)
        assertEquals(2_000_000, r.stalledBps)
        assertNull(r.startFailedAt)
        assertNull(failedStartBudget(r, 1_101), "the hold is a stall's now: the start rung is the ordinary one")
    }

    @Test fun `FR-8 — the start budget is the floor with no measurement since the failure and 0 7 × a newer one`() {
        val failed = foldStartFailure(home, -1, 24_000_000, 0, now = 1_000)
        // The 82.8 Mb/s measurement is older than the failure, the proof is 6.19: neither chooses.
        assertEquals(FAILED_START_FLOOR_BPS, failedStartBudget(failed, 1_300))
        assertEquals(FAILED_START_FLOOR_BPS, failedStartBudget(failed, 1_300, qoeMeasuredBps = 82_800_000, qoeMeasuredAt = 999))
        assertEquals(FAILED_START_FLOOR_BPS, failedStartBudget(failed, 1_300, qoeMeasuredBps = 82_800_000, qoeMeasuredAt = 1_000), "the failure's own second is not after it")
        assertEquals(35_000_000, failedStartBudget(failed, 1_300, qoeMeasuredBps = 50_000_000, qoeMeasuredAt = 1_200))
        // A measurement from the probe counts as well, and the lower of two is not chosen over the newest.
        val probed = failed.copy(measuredBps = 3_000_000, measuredAt = 1_250)
        assertEquals(2_100_000, failedStartBudget(probed, 1_300, qoeMeasuredBps = 50_000_000, qoeMeasuredAt = 1_200))
    }

    @Test fun `FR-8 — no failed-start hold is no budget and the hold runs out after an hour`() {
        assertNull(failedStartBudget(null, 1_000))
        assertNull(failedStartBudget(home, 1_000))
        assertNull(failedStartBudget(home.copy(stalledBps = 24_000_000, stalledAt = 900), 1_000), "a plain stall hold is not a failed start's")
        val failed = foldStartFailure(home, -1, 24_000_000, 0, now = 1_000)
        assertEquals(FAILED_START_FLOOR_BPS, failedStartBudget(failed, 1_000 + STALL_HOLD_SEC))
        assertNull(failedStartBudget(failed, 1_000 + STALL_HOLD_SEC + 1))
    }

    @Test fun `FR-8 — the record keeps start_failed_at across a store round trip`() {
        val store = StreamRecordStore(db)
        store.put("tv", foldStartFailure(home, -1, 24_000_000, 0, now = 1_000), now = 1_000)
        assertEquals(1_000, store.get("tv")!!.startFailedAt)
        assertEquals(24_000_000, store.get("tv")!!.stalledBps)
    }
}

/** 313d (FR-313-6) — the picked image subtitle's place among the file's own subtitle streams (what `0:s:N` names). */
class EmbeddedSubtitleOrderTest {
    private fun s(type: String, index: Int, external: Boolean = false) =
        dev.jellystructure.auth.JellyfinMediaStream(type = type, index = index, isExternal = external)

    @Test fun `sidecars and other streams are not counted`() {
        val streams = listOf(s("Video", 0), s("Audio", 1), s("Subtitle", 2), s("Subtitle", 3, external = true), s("Subtitle", 4), s("Audio", 5))
        assertEquals(0, embeddedSubtitleOrder(streams, 2))
        assertEquals(1, embeddedSubtitleOrder(streams, 4))
        assertNull(embeddedSubtitleOrder(streams, 3))   // a sidecar is not in the file
        assertNull(embeddedSubtitleOrder(streams, 9))
    }

    // ── DEB-3104 (FR-7) — the best picture the path can carry, soon ──

    @Test fun `a stall holds a device for 1 h and not a second longer`() {
        val rec = StreamRecord(provenBps = 40_000_000, provenAt = 900, stalledBps = 30_000_000, stalledAt = 1_000)
        assertEquals(24_000_000, canTake(rec, 1_000 + 3_600))        // 30 × 0.8 under the proof
        assertEquals(40_000_000, canTake(rec, 1_000 + 3_601))        // gone
        assertEquals(3_600L, STALL_HOLD_SEC)
    }

    @Test fun `a measurement newer than the stall lifts the cap to what its 0_7 allows`() {
        val rec = StreamRecord(provenBps = 12_000_000, provenAt = 100, measuredBps = 173_000_000, measuredAt = 2_000, stalledBps = 30_000_000, stalledAt = 1_000)
        // measured 173 × 0.7 = 121.1 Mb/s, newer than the stall: the cap (24) is lifted to it, bounded by the base (the same 121.1).
        assertEquals(121_100_000, canTake(rec, 2_100))
        assertEquals(false, heldByStallCap(rec, 2_100))
        // A measurement older than the stall changes nothing: the cap holds under what that measurement allowed.
        val older = rec.copy(measuredAt = 900)
        assertEquals(24_000_000, canTake(older, 1_100))
        assertTrue(heldByStallCap(older, 1_100))
        // A newer measurement that does not clear the cap leaves the cap where it is.
        val low = rec.copy(measuredBps = 20_000_000)
        assertEquals(24_000_000, canTake(low.copy(provenBps = 40_000_000), 2_100))
        // The play's own QoE measurement counts the same way (a newer one lifts the cap).
        assertEquals(70_000_000, canTake(StreamRecord(provenBps = 12_000_000, provenAt = 100, stalledBps = 30_000_000, stalledAt = 1_000), 2_100, 100_000_000, 2_000))
    }

    // ── DEB-5364 (DEB-4541 FR-1) — a stall of a later play of the same item is a stall ──

    private fun bufferEmpty(afterMs: Long, durationMs: Long, variant: Long?) =
        QoeStall(afterMs, afterMs, 0, durationMs, "mid", variantBps = variant, cause = "buffer_empty")

    @Test fun `the first stalls of a later play of the item write a stall after a play with a full list and a stale proof does not lift it`() {
        // The play before: 20 stalls (a report's newest 20), the last at t = 1 000, on the 984k rung; held there since.
        val before = (1..20).map { bufferEmpty(it * 2_000L, 2_100, 250_000) }
        val oldHold = HoldState(984_000, 1_000, before.size, before.last())
        val rec = StreamRecord(stalledBps = 252_000, stalledAt = 1_000)
        // This play posts its first stalls: two, one with no rung of its own. More than 2 min after the old hold began.
        val now = 1_000 + PROOF_HOLD_SEC + 60
        val mine = listOf(bufferEmpty(42_874, 1_553, 234_977), bufferEmpty(44_932, 4_356, null))
        val (after, hold) = foldRecord(rec, oldHold, RecordSample(984_000, mine, true), now)
        assertEquals(984_000L, after.stalledBps, "the 4.4 s stall (no rung of its own) is the play's rung's stall")
        assertEquals(now, after.stalledAt)
        assertNull(after.provenBps, "the old play's clock proved nothing")
        assertEquals(2, hold!!.stallsSeen)
        // And the next report with no new stall is not a proof of the old play either: the hold starts at the stall.
        val (later, _) = foldRecord(after, hold, RecordSample(984_000, mine, true), now + 10)
        assertEquals(984_000L, later.stalledBps)
        assertNull(later.provenBps)
    }

    @Test fun `a full list of 20 still shows a new stall by its newest entry`() {
        val twenty = (1..20).map { bufferEmpty(it * 3_000L, 2_500, 800_000) }
        val (r1, h1) = foldRecord(StreamRecord(), null, RecordSample(984_000, twenty, true), 1_000)
        assertEquals(800_000L, r1.stalledBps)
        // The next report drops the oldest and adds one: still 20 entries, a new newest one.
        val rolled = twenty.drop(1) + bufferEmpty(21 * 3_000L, 2_500, 700_000)
        val (r2, _) = foldRecord(r1, h1, RecordSample(984_000, rolled, true), 1_010)
        assertEquals(700_000L, r2.stalledBps)
        assertEquals(1_010L, r2.stalledAt)
        // The same report again changes nothing.
        val (r3, h3) = foldRecord(r2, HoldState(984_000, 1_010, 20, rolled.last()), RecordSample(984_000, rolled, true), 1_020)
        assertEquals(1_010L, r3.stalledAt)
        assertEquals(20, h3!!.stallsSeen)
    }

    @Test fun `a stall right after the server restarted a stream or answered 503 writes nothing`() {
        val hold = HoldState(24_000_000, 500, 0)
        val sample = { fault: Long? -> RecordSample(24_000_000, listOf(QoeStall(60_000, 60_000, 0, 3_000, "mid", variantBps = 24_000_000)), true, fault) }
        val (caused, h) = foldRecord(StreamRecord(), hold, sample(950), now = 1_000)
        assertNull(caused.stalledBps); assertNull(caused.stalledAt)
        assertEquals(1, h!!.stallsSeen)   // the hold still restarts: nothing proves a stream across it
        assertEquals(24_000_000, foldRecord(StreamRecord(), hold, sample(null), now = 1_000).first.stalledBps)
        // A fault long before the stall is not its cause.
        assertEquals(24_000_000, foldRecord(StreamRecord(), hold, sample(1_000 - SERVER_FAULT_WINDOW_SEC - 1), now = 1_000).first.stalledBps)
    }

    // DEB-3187 (FR-7) — the report arrives 140 s after the fault (outside the 120 s window); only the previous report's time decides.
    private fun lateSample(fault: Long?, previousReportAt: Long?) =
        RecordSample(24_000_000, listOf(QoeStall(60_000, 60_000, 0, 3_000, "mid", variantBps = 24_000_000)), true, fault, previousReportAt)

    @Test fun `a stall reported 140 s after a fault whose previous report came before it writes nothing`() {
        val (rec, h) = foldRecord(StreamRecord(), HoldState(24_000_000, 500, 0), lateSample(fault = 860, previousReportAt = 800), now = 1_000)
        assertNull(rec.stalledBps); assertNull(rec.stalledAt)
        assertEquals(1, h!!.stallsSeen)
    }

    @Test fun `a stall reported 140 s after a fault whose previous report came after it writes stalled_bps`() {
        val (rec, _) = foldRecord(StreamRecord(), HoldState(24_000_000, 500, 0), lateSample(fault = 860, previousReportAt = 900), now = 1_000)
        assertEquals(24_000_000, rec.stalledBps)
    }

    @Test fun `a first report with no previous row outside the 120 s writes stalled_bps`() {
        val (rec, _) = foldRecord(StreamRecord(), HoldState(24_000_000, 500, 0), lateSample(fault = 860, previousReportAt = null), now = 1_000)
        assertEquals(24_000_000, rec.stalledBps)
    }

    @Test fun `a fault inside the 120 s excuses the stall whatever the previous report`() {
        val hold = HoldState(24_000_000, 500, 0)
        assertNull(foldRecord(StreamRecord(), hold, lateSample(fault = 950, previousReportAt = null), now = 1_000).first.stalledBps)
        assertNull(foldRecord(StreamRecord(), hold, lateSample(fault = 950, previousReportAt = 990), now = 1_000).first.stalledBps)
    }

    @Test fun `server faults are kept per device and a start counts for all`() {
        val faults = ServerFaults(bootSec = 500)
        assertEquals(500, faults.lastFor("tv"))
        faults.note("tv", 900)
        assertEquals(900, faults.lastFor("tv"))
        assertEquals(500, faults.lastFor("phone"))
    }

}
