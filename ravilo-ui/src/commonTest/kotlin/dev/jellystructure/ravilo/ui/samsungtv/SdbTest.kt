package dev.jellystructure.ravilo.ui.samsungtv

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-4843 (FR-5, FR-9) — framing, one command per connection, push, install sequencing, the lenient id read. */
class SdbTest {
    private val log = mutableListOf<String>()
    private fun client(tv: FakeSdbTv) = SdbClient(tv, { log += it }, pause = {})

    @Test fun packetsRoundTripWithChecksumAndMagic() {
        val p = SdbPacket(SdbWire.WRTE, 1, 2, "abc".encodeToByteArray())
        val b = SdbWire.encode(p)
        assertEquals(SdbWire.HEADER + 3, b.size)
        assertEquals(SdbWire.WRTE, SdbWire.readLe32(b, 0))
        assertEquals(294, SdbWire.readLe32(b, 16))   // 97 + 98 + 99
        assertEquals(SdbWire.WRTE.inv(), SdbWire.readLe32(b, 20))
    }

    @Test fun aShellAnswerIsReadAndLogged() = runTest {
        val tv = FakeSdbTv(mapOf("0 getduid" to "EXCKEBBVWCGFC\n"))
        assertEquals("EXCKEBBVWCGFC\n", client(tv).shell("10.0.0.5", "0 getduid"))
        assertTrue(log.any { it.contains("EXCKEBBVWCGFC") })
    }

    @Test fun everyCommandUsesAFreshConnection() = runTest {
        val tv = FakeSdbTv(mapOf("0 getduid" to "EXCKEBBVWCGFC"))
        val c = client(tv)
        c.shell("10.0.0.5", "0 getduid"); c.shell("10.0.0.5", "0 getduid")
        assertEquals(2, tv.connections)
        assertFalse(tv.wedged)
    }

    @Test fun duidReadIsLenient() = runTest {
        for (answer in listOf("EXCKEBBVWCGFC", "  EXCKEBBVWCGFC \r\n", "sh-3.2# EXCKEBBVWCGFC\n", "duid: EXCKEBBVWCGFC")) {
            assertEquals("EXCKEBBVWCGFC", client(FakeSdbTv(mapOf("0 getduid" to answer))).readDuid("10.0.0.5"), answer)
        }
        assertFailsWith<SdbException> { client(FakeSdbTv(mapOf("0 getduid" to "error: closed"))).readDuid("10.0.0.5") }
        assertNull(DuidParse.first("short\n"))
    }

    @Test fun installPushesThenInstallsThenLaunchesOnSeparateConnections() = runTest {
        val tv = FakeSdbTv(mapOf(
            "0 vd_appinstall RaviloScrn /home/owner/share/tmp/sdk_tools/RaviloScrn.wgt" to "install completed",
            "0 was_execute RaviloScrn.RaviloScrn" to "launched",
        ))
        val wgt = ByteArray(150_000) { it.toByte() }
        val stages = mutableListOf<SdbClient.Stage>()
        client(tv).install("10.0.0.5", wgt, "RaviloScrn", "RaviloScrn.RaviloScrn") { s, _ -> if (stages.lastOrNull() != s) stages += s }
        assertEquals(3, tv.connections)
        assertFalse(tv.wedged)
        assertTrue(wgt.contentEquals(tv.pushed.getValue("/home/owner/share/tmp/sdk_tools/RaviloScrn.wgt")))
        assertEquals(listOf(SdbClient.Stage.SENDING, SdbClient.Stage.INSTALLING), stages)
    }

    @Test fun anInstallThatDoesNotSayCompletedFails() = runTest {
        val tv = FakeSdbTv(mapOf("0 vd_appinstall RaviloScrn /home/owner/share/tmp/sdk_tools/RaviloScrn.wgt" to "Failed[118, -12]"))
        assertFailsWith<SdbException> { client(tv).install("10.0.0.5", ByteArray(10), "RaviloScrn", "RaviloScrn.RaviloScrn") }
        assertEquals(2, tv.connections)   // never reached the launch
    }

    @Test fun aRefusedPushFails() = runTest {
        val tv = FakeSdbTv(emptyMap()).also { it.refusePush = true }
        assertFailsWith<SdbException> { client(tv).push("10.0.0.5", "/x", ByteArray(5)) }
    }

    // ─── DEB-6206 (FR-18) — each step's failure is told apart and carries what the TV said ───

    private val installCommand = "0 vd_appinstall RaviloScrn /home/owner/share/tmp/sdk_tools/RaviloScrn.wgt"
    private val launchCommand = "0 was_execute RaviloScrn.RaviloScrn"
    private suspend fun failure(tv: FakeSdbTv) =
        assertFailsWith<SdbException> { client(tv).install("10.0.0.5", ByteArray(10), "RaviloScrn", "RaviloScrn.RaviloScrn") }

    @Test fun aRefusedPushIsTheSendStepWithTheTvsMessage() = runTest {
        val tv = FakeSdbTv(emptyMap()).also { it.refusePush = true; it.pushFailMessage = "no space left on device" }
        val e = failure(tv)
        assertEquals(SdbStep.SEND, e.step); assertEquals("no space left on device", e.answer)
        assertEquals(1, tv.connections)   // never reached the install
    }

    @Test fun aRefusedPushWithNoMessageCarriesTheTag() = runTest {
        val e = failure(FakeSdbTv(emptyMap()).also { it.refusePush = true })
        assertEquals(SdbStep.SEND, e.step); assertEquals("FAIL", e.answer)
    }

    @Test fun anInstallWithoutCompletedIsTheInstallStepWithTheAnswer() = runTest {
        val e = failure(FakeSdbTv(mapOf(installCommand to "installing\nFailed[118, -12]\n")))
        assertEquals(SdbStep.INSTALL, e.step); assertEquals("installing\nFailed[118, -12]\n", e.answer)
    }

    /** A real Tizen 3.0 answer (the lab's 3.0 emulator, certificate that does not name the TV): no reason text, only the code. */
    @Test fun aTizen30InstallFailureKeepsTheFailedCodeAndTheCmdRetLine() = runTest {
        val answer = "was_install_app return WAS_TRUE\napp_id[RaviloScrn] install start\napp_id[RaviloScrn] installing[8]\napp_id[RaviloScrn] installing[22]\napp_id[RaviloScrn] install failed[118]\ncmd_ret:0\n"
        val e = failure(FakeSdbTv(mapOf(installCommand to answer)))
        assertEquals(SdbStep.INSTALL, e.step); assertEquals(answer, e.answer)
    }

    @Test fun aLaunchWithoutLaunchedIsTheLaunchStepAfterTheInstall() = runTest {
        val tv = FakeSdbTv(mapOf(installCommand to "install completed", launchCommand to "app not found"))
        val e = failure(tv)
        assertEquals(SdbStep.LAUNCH, e.step); assertEquals("app not found", e.answer)
        assertEquals(3, tv.connections)
    }

    @Test fun anInstallThatNeverAnswersTimesOutAsTheInstallStepWithNoAnswer() = runTest {
        val tv = FakeSdbTv(mapOf(installCommand to "install completed")).also { it.silent += installCommand }
        val e = failure(tv)   // the exception, not a cancellation that would strand the screen
        assertEquals(SdbStep.INSTALL, e.step); assertNull(e.answer)
    }

    @Test fun aPushThatNeverAnswersTimesOutAsTheSendStep() = runTest {
        val client = SdbClient(object : SdbDialer {
            override suspend fun dial(host: String, port: Int) = object : SdbTransport {
                override suspend fun write(bytes: ByteArray) {}
                override suspend fun readFully(n: Int): ByteArray = kotlinx.coroutines.awaitCancellation()
                override fun close() {}
            }
        }, pause = {})
        val e = assertFailsWith<SdbException> { client.install("10.0.0.5", ByteArray(10), "RaviloScrn", "RaviloScrn.RaviloScrn") }
        assertEquals(SdbStep.SEND, e.step); assertNull(e.answer)
    }

    @Test fun theTailKeepsTheLastNonEmptyLinesAndCutsAt300() {
        assertEquals("a\nb\nc", tvAnswerTail("a\n\nb  \r\n\nc\n"))
        assertEquals("", tvAnswerTail(null)); assertEquals("", tvAnswerTail("  \n\n"))
        val long = tvAnswerTail("x".repeat(250) + "\n" + "y".repeat(250))
        assertEquals(300, long.length); assertTrue(long.endsWith("y".repeat(250)))
    }
}
