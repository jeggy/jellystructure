package dev.jellystructure.samsung

import dev.jellystructure.io.FileIo
import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WgtCertificateTest {
    @Test fun publicV170PackageCarriesBothApprovedDevices() {
        val bytes = FileIo.readBytes(Path("src/linuxX64Test/resources/samsung/ravilo-tizen-v1.70.wgt"))
        assertEquals(setOf("EXCKEBBVWCGFC", "XTCJYJZXZBZVK"), WgtCertificate.deviceIds(bytes))
    }

    @Test fun malformedPackageCannotMakeARequestReady() {
        assertNull(WgtCertificate.deviceIds("URN:tizen:deviceid=EXCKEBBVWCGFC".encodeToByteArray()))
    }

    @Test fun publicV170PackageReadsBothCertificateEndDates() {
        val bytes = FileIo.readBytes(Path("src/linuxX64Test/resources/samsung/ravilo-tizen-v1.70.wgt"))
        val expiries = WgtCertificate.expiries(bytes)
        assertEquals("2027-11-16", expiries.distributor)
        assertEquals("2027-09-18", expiries.author)
    }

    @Test fun malformedPackageGivesNullDates() {
        val expiries = WgtCertificate.expiries("not a package at all, just text".encodeToByteArray())
        assertNull(expiries.distributor)
        assertNull(expiries.author)
    }
}
