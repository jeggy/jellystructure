package dev.jellystructure.config

import dev.jellystructure.auth.JellyfinLibrary
import kotlinx.coroutines.runBlocking
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-9433 (FR-1) — `no_match` survives a save, a re-read of the written TOML and a Jellyfin rename; a file without the key reads as false. */
class NoMatchConfigTest {
    private val dir = Path(SystemTemporaryDirectory, "no-match-config-${kotlin.random.Random.nextLong().toString(16)}")
    init { SystemFileSystem.createDirectories(dir) }
    @AfterTest fun cleanUp() { platform.posix.system("rm -rf '$dir'") }

    private val lib = LibraryMapping("lib-nm", "Library N", "", "/media/n", "/mnt/n", noMatch = true)

    @Test
    fun `no_match is written read back and survives the file`() = runBlocking<Unit> {
        val store = ConfigStore("$dir/config.toml")
        store.update(AppConfig(libraries = listOf(lib, LibraryMapping("lib-m", "Library M", "movies", "/media/m", "/mnt/m"))))
        val reread = ConfigStore("$dir/config.toml").also { it.load() }.current.libraries
        assertTrue(reread.single { it.jellyfinId == "lib-nm" }.noMatch)
        assertFalse(reread.single { it.jellyfinId == "lib-m" }.noMatch)
    }

    @Test
    fun `a config file without the key reads as false`() = runBlocking<Unit> {
        SystemFileSystem.sink(Path("$dir/old.toml")).buffered().use {
            it.writeString("[[libraries]]\njellyfin_id = \"lib-old\"\nname = \"Library O\"\ncollection_type = \"movies\"\nlocal_path = \"/mnt/o\"\nskip = false\n")
        }
        val libs = ConfigStore("$dir/old.toml").also { it.load() }.current.libraries
        assertEquals(1, libs.size)
        assertFalse(libs.single().noMatch)
    }

    @Test
    fun `a Jellyfin rename keeps the switch`() {
        val renamed = LibraryReconciler.reconcile(
            listOf(lib),
            listOf(JellyfinLibrary(id = "lib-nm2", name = "Library N2", collectionType = null, locations = listOf("/media/n"))),
        ).mappings.single()
        assertEquals("lib-nm2", renamed.jellyfinId)
        assertTrue(renamed.noMatch)
    }
}
