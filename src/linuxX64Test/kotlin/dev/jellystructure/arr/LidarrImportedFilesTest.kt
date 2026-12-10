package dev.jellystructure.arr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-8074 (FR-1) — a track file counts only when a `trackFileImported` event names it. */
class LidarrImportedFilesTest {
    private val files = """[{"id":1,"path":"/m/a/01.flac"},{"id":2,"path":"/m/a/02.flac"},{"id":3,"path":"/m/a/03.flac"}]"""

    @Test
    fun a_file_named_by_file_id_or_imported_path_is_imported_and_the_rest_were_found_on_disk() {
        val history = """[{"data":{"FileId":"1"}},{"data":{"ImportedPath":"/m/a/02.flac"}}]"""
        val h = LidarrClient.holdings(files, history)!!
        assertEquals(listOf("/m/a/01.flac", "/m/a/02.flac"), h.imported)
        assertEquals(1, h.foundOnDisk)
    }

    @Test
    fun an_old_imported_path_with_the_right_file_id_still_counts() {
        val h = LidarrClient.holdings(files, """[{"data":{"fileId":"3","importedPath":"/old/name.flac"}}]""")!!
        assertEquals(listOf("/m/a/03.flac"), h.imported)
        assertEquals(2, h.foundOnDisk)
    }

    @Test
    fun a_history_that_is_not_an_array_or_does_not_parse_is_null() {
        assertNull(LidarrClient.holdings(files, """{"records":[]}"""))
        assertNull(LidarrClient.holdings(files, "not json"))
    }
}
