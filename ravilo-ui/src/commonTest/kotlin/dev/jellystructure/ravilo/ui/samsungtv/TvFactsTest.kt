package dev.jellystructure.ravilo.ui.samsungtv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-4843 (FR-2, FR-9) — the TV's own answer, and the phone's own subnet. */
class TvFactsTest {
    private fun body(model: String, dev: String = "1", ip: String = "192.168.1.52") =
        """{"device":{"modelName":"$model","name":"[TV] Living","developerMode":"$dev","developerIP":"$ip","OS":"Tizen"},"version":"2.4.0"}"""

    @Test fun parsesDevModeAndAddress() {
        val tv = SamsungTv.parse("192.168.1.9", body("UE55RU7445"))!!
        assertEquals("UE55RU7445", tv.model); assertEquals("[TV] Living", tv.name)
        assertTrue(tv.developerMode); assertEquals("192.168.1.52", tv.developerIp)
        assertEquals(2019, tv.year); assertEquals("5.0", tv.tizenVersion); assertFalse(tv.appSettingsMenu)
    }

    @Test fun developerModeOffAndNoAddress() {
        val tv = SamsungTv.parse("192.168.1.9", body("QE65QN90DAT", dev = "0", ip = "0.0.0.0"))!!
        assertFalse(tv.developerMode); assertNull(tv.developerIp)
        assertEquals(2024, tv.year); assertTrue(tv.appSettingsMenu)
    }

    @Test fun anythingElseIsNotATv() {
        assertNull(SamsungTv.parse("1.2.3.4", "<html>router</html>"))
        assertNull(SamsungTv.parse("1.2.3.4", """{"device":{"name":"x"}}"""))
        assertNull(SamsungTv.parse("1.2.3.4", """{"hello":1}"""))
    }

    // DEB-6188 (FR-16, DEB-4843 FR-4) — the 2016 and 2017 ranges were missing, so a 2017 set was sent as `unknown`.
    @Test fun the2016And2017RangesHaveAYearAndATizenVersion() {
        assertEquals(2017, SamsungTv.modelYear("UE40MU6192")); assertEquals("3.0", SamsungTv.parse("1.2.3.4", body("UE40MU6192"))!!.tizenVersion)
        assertEquals(2016, SamsungTv.modelYear("UE48KU6000")); assertEquals("2.4", SamsungTv.parse("1.2.3.4", body("UE48KU6000"))!!.tizenVersion)
        assertFalse(SamsungTv.parse("1.2.3.4", body("UE40MU6192"))!!.appSettingsMenu)
    }

    // The TV's own answer is HTML-escaped; a card draws it decoded and the match keeps comparing raw with raw.
    @Test fun aTvNameIsDrawnWithItsHtmlEntitiesDecodedAndMatchedRaw() {
        val tv = SamsungTv.parse("1.2.3.4", """{"device":{"modelName":"UE55RU7445","name":"[TV] Jogvan&apos;s TV &amp; co &#39;x&#x27; &quot;y&quot; &lt;3 &amp;lt; &bogus; &#0; &#xD800;"}}""")!!
        assertEquals("[TV] Jogvan&apos;s TV &amp; co &#39;x&#x27; &quot;y&quot; &lt;3 &amp;lt; &bogus; &#0; &#xD800;", tv.name)
        assertEquals("[TV] Jogvan's TV & co 'x' \"y\" <3 &lt; &bogus; &#0; &#xD800;", tv.displayName)
        assertEquals("a😀", decodeHtmlEntities("a&#128512;"))
        assertEquals("plain", decodeHtmlEntities("plain"))
        val raw = dev.jellystructure.shared.tv.SamsungTvRequest(1, "D", "UE55RU7445", "5.0", "[TV] Jogvan&apos;s TV", "READY", 1)
        val card = TvCard(SamsungTv("1.2.3.4", "UE55RU7445", "[TV] Jogvan&apos;s TV", "5.0", true, null), raw)
        assertTrue(card.tv!!.matches(raw)); assertEquals("[TV] Jogvan's TV", card.displayName); assertEquals("[TV] Jogvan&apos;s TV", card.name)
    }

    @Test fun unknownModelGetsTheShortPath() {
        val tv = SamsungTv.parse("1.2.3.4", body("Tizen-Emulator"))!!
        assertNull(tv.year); assertEquals("unknown", tv.tizenVersion); assertFalse(tv.appSettingsMenu)
    }

    @Test fun subnetIsOnlyThePhonesOwnSlash24() {
        val hosts = Subnet.hosts("192.168.1.52")
        assertEquals(253, hosts.size)
        assertTrue(hosts.all { it.startsWith("192.168.1.") }); assertFalse("192.168.1.52" in hosts)
        assertTrue(Subnet.hosts("not an ip").isEmpty()); assertTrue(Subnet.hosts("1.2.3").isEmpty()); assertTrue(Subnet.hosts("1.2.3.999").isEmpty())
    }

    @Test fun addressIsSpacedForReading() = assertEquals("192 . 168 . 1 . 52", Subnet.spaced("192.168.1.52"))
}
