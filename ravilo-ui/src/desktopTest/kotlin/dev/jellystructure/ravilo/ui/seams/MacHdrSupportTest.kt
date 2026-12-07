package dev.jellystructure.ravilo.ui.seams

import kotlin.test.Test
import kotlin.test.assertEquals

/** FR-R329-14 "If it fails" (DEB-7955) — the AVPlayer path claims HDR only when `-Dravilo.hdr=true` opts in. */
class MacHdrSupportTest {
    @Test fun `opted in on a Main 10 HDR-eligible screen claims HDR10 and HLG`() {
        assertEquals(HdrSupport(hdr10 = true, hlg = true), macHdrSupport(mpv = false, hevc = true, main10 = true, eligible = true, optIn = true))
    }

    @Test fun `by default an eligible Main 10 Mac claims nothing so the server tone-maps`() {
        assertEquals(HdrSupport.NONE, macHdrSupport(mpv = false, hevc = true, main10 = true, eligible = true, optIn = false))
    }

    @Test fun `no Main 10 or no HEVC claims nothing even when opted in`() {
        assertEquals(HdrSupport.NONE, macHdrSupport(mpv = false, hevc = true, main10 = false, eligible = true, optIn = true))
        assertEquals(HdrSupport.NONE, macHdrSupport(mpv = false, hevc = false, main10 = true, eligible = true, optIn = true))
    }

    /** Found live 2026-10-09 (evening): on an SDR monitor AVPlayer drops every HDR variant, so an HDR-only master fails. */
    @Test fun `a screen AVPlayer will not play HDR on claims nothing even when opted in`() {
        assertEquals(HdrSupport.NONE, macHdrSupport(mpv = false, hevc = true, main10 = true, eligible = false, optIn = true))
    }

    @Test fun `mpv on Linux keeps tone-mapping to the window itself`() {
        assertEquals(HdrSupport(hdr10 = true, hlg = true), macHdrSupport(mpv = true, hevc = false, main10 = false, eligible = false, optIn = false))
    }
}
