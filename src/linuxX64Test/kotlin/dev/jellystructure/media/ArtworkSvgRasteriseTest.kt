package dev.jellystructure.media

import dev.jellystructure.io.FileIo
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-8103 (FR-192-3) — an SVG logo saved as `clearlogo.png` becomes a real PNG, and no temp file is left behind. */
class ArtworkSvgRasteriseTest {

    private val svg = """<svg xmlns="http://www.w3.org/2000/svg" width="400" height="200" viewBox="0 0 400 200">
        <rect x="20" y="20" width="100" height="100" fill="#ff0000"/></svg>""".encodeToByteArray()

    @Test
    fun `an svg saved as clearlogo png is a real png and leaves no temp files`() = runBlocking {
        val dir = "/tmp/deb8103-${kotlin.random.Random.nextLong().toULong()}"
        SystemFileSystem.createDirectories(Path(dir))
        try {
            val dest = "$dir/clearlogo.png"
            assertTrue(rasteriseSvgTo(svg, dest))
            val out = FileIo.readBytes(Path(dest))
            assertEquals(SniffedImage.PNG, sniffImageSignature(out))
            val names = SystemFileSystem.list(Path(dir)).map { it.name }
            assertEquals(listOf("clearlogo.png"), names)
        } finally {
            SystemFileSystem.list(Path(dir)).forEach { SystemFileSystem.delete(it) }
            SystemFileSystem.delete(Path(dir))
        }
    }

    @Test
    fun `a failed rasterise writes nothing`() = runBlocking {
        val dir = "/tmp/deb8103-${kotlin.random.Random.nextLong().toULong()}"
        SystemFileSystem.createDirectories(Path(dir))
        try {
            val dest = "$dir/clearlogo.png"
            assertFalse(rasteriseSvgTo("not an svg".encodeToByteArray(), dest))
            assertTrue(SystemFileSystem.list(Path(dir)).isEmpty())
        } finally {
            SystemFileSystem.list(Path(dir)).forEach { SystemFileSystem.delete(it) }
            SystemFileSystem.delete(Path(dir))
        }
    }
}
