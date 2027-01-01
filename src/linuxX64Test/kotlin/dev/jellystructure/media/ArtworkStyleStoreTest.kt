package dev.jellystructure.media

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.closeLastDatabaseForTests
import dev.jellystructure.db.createDatabase
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-10843 (DEB-10826 FR-11.2, FR-11.5) — the style table and its migration, and the template check. */
class ArtworkStyleStoreTest {
    private val path = "/tmp/jellystructure-test-10843-style-store-${getpid()}.db"

    @AfterTest fun cleanup() {
        closeLastDatabaseForTests()
        platform.posix.unlink(path)
    }

    /** 115.sqm creates the table: a database one version back, with other tables' rows in it, upgrades and takes styles. */
    @Test fun `a database from before the table upgrades and keeps its styles after`() {
        val before = ArtworkStyleStore(createDatabase(path))
        before.save("Kept", """{"template":"{title}"}""")
        closeLastDatabaseForTests()
        val raw = NativeSqliteDriver(DatabaseConfiguration(
            name = path.substringAfterLast('/'), version = JellystructureDb.Schema.version.toInt(), create = {}, upgrade = { _, _, _ -> },
            extendedConfig = DatabaseConfiguration.Extended(basePath = path.substringBeforeLast('/')),
        ))
        raw.execute(null, "DROP TABLE artwork_style", 0)
        // …and DEB-11791's 116 adds three playback_qoe columns, which the replay from 115 would add twice.
        for (c in listOf("seeks", "seek_to_picture_ms_sum", "seek_to_picture_ms_max")) raw.execute(null, "ALTER TABLE playback_qoe DROP COLUMN $c", 0)
        // …and DEB-11782's 117 adds file_av_sync.shift_tag, which a replay would add twice.
        raw.execute(null, "ALTER TABLE file_av_sync DROP COLUMN shift_tag", 0)
        raw.execute(null, "PRAGMA user_version = $MIGRATION_ARTWORK_STYLE", 0)
        raw.close()

        val store = ArtworkStyleStore(createDatabase(path))
        assertEquals(emptyList(), store.all())
        val saved = store.save("After", """{"template":"{title} {year}"}""")
        closeLastDatabaseForTests()
        assertEquals(listOf(saved), ArtworkStyleStore(createDatabase(path)).all())
    }

    @Test fun `a fresh database has the table with a unique name`() {
        val store = ArtworkStyleStore(createDatabase(path)) { 7L }
        val a = store.save("Same", "{}")
        val b = store.save("Same", """{"x":1}""")
        assertEquals(a.id, b.id)
        assertEquals(1, store.all().size)
        assertEquals("""{"x":1}""", store.all().single().spec)
        assertEquals(7L, store.all().single().createdAt)
    }

    @Test fun `the template check names the first token that is not stored data`() {
        assertNull(ArtworkStyleTemplate.unknownToken("{title} ({year}) S{season} {season_name}"))
        assertNull(ArtworkStyleTemplate.unknownToken("a } stray { brace and {title}"))
        assertNull(ArtworkStyleTemplate.unknownToken(""))
        assertEquals("genre", ArtworkStyleTemplate.unknownToken("{title} {genre} {rating}"))
        assertEquals("", ArtworkStyleTemplate.unknownToken("{}"))
        assertEquals("Title", ArtworkStyleTemplate.unknownToken("{Title}"))
    }
}

/** DEB-10843's migration is 115.sqm: a database at user_version 115 runs it (migration N takes N to N+1). */
private const val MIGRATION_ARTWORK_STYLE = 115
