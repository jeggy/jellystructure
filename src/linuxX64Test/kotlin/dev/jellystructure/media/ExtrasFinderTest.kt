package dev.jellystructure.media

import dev.jellystructure.io.FileIo
import dev.jellystructure.model.MediaKind
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11529 (a-title-shows-its-extras, FR-11, acceptance 7) — the finder on a fixture tree of real files: what it finds with each file's
 * signals, what it never finds, and that a dismissal holds until the file's size changes.
 */
class ExtrasFinderTest {
    private val dir = "/tmp/jellystructure-test-11529-finder-${getpid()}"
    private val films = "$dir/films"
    private val concerts = "$dir/concerts"
    private val homes = "$dir/homes"

    @BeforeTest fun setUp() { platform.posix.system("rm -rf '$dir'"); SystemFileSystem.createDirectories(Path(dir)) }
    @AfterTest fun tearDown() { platform.posix.system("rm -rf '$dir'") }

    private fun file(path: String, bytes: Int = 10) {
        SystemFileSystem.createDirectories(Path(path.substringBeforeLast('/')))
        FileIo.writeBytes(Path(path), ByteArray(bytes))
    }

    private fun min(n: Int) = n * 60_000L

    /** Runtimes by file name, as the probe would answer. */
    private val runtimes = mapOf("title_t00.mkv" to min(97), "title_t01.mkv" to min(80), "title_t02.mkv" to min(11))

    private fun buildTree() {
        // acceptance 7: a disc-rip folder with no row at all
        for (n in listOf("title_t00", "title_t01", "title_t02")) file("$films/Disc Film (2020)/$n.mkv")
        // a film with its Making of beside it (Jellyfin made a row of each)
        file("$films/Making Film (2021)/Making Film (2021).mkv"); file("$films/Making Film (2021)/Making of.mkv")
        // a Bonus/ folder Jellyfin does not read
        file("$films/Bonus Film (2019)/Bonus Film (2019).mkv"); file("$films/Bonus Film (2019)/Bonus/Clip One.mkv")
        // never: a correct extras/ folder, a version, a stacked pair
        file("$films/Good Film (2018)/Good Film (2018).mkv"); file("$films/Good Film (2018)/extras/Real Extra.mkv")
        file("$films/Version Film (2017)/Version Film (2017).mkv"); file("$films/Version Film (2017)/Version Film (2017) - 4K.mkv")
        file("$films/Parts Film (2016)/Parts Film (2016)-part1.mkv"); file("$films/Parts Film (2016)/Parts Film (2016)-part2.mkv")
        // an artist folder with two concerts loose, one with its soundcheck, and one soundcheck that names no concert
        for (n in listOf("Concert A", "Concert B", "Concert A - Soundcheck", "Soundcheck")) file("$concerts/Some Artist/$n.mkv")
        // never: a home-video folder of ten short clips with real names
        for (i in 1..10) file("$homes/Holiday (2015)/Clip $i.mkv")
    }

    private fun title(id: String, path: String, name: String, year: Int? = null) = FinderTitle(id, "jf-$id", name, year, path)

    private val known get() = FinderKnown(
        titles = listOf(
            title("making", "$films/Making Film (2021)/Making Film (2021).mkv", "Making Film", 2021),
            title("making-of", "$films/Making Film (2021)/Making of.mkv", "Making of"),
            title("bonus", "$films/Bonus Film (2019)/Bonus Film (2019).mkv", "Bonus Film", 2019),
            title("good", "$films/Good Film (2018)/Good Film (2018).mkv", "Good Film", 2018),
            title("a", "$concerts/Some Artist/Concert A.mkv", "Concert A"),
            title("b", "$concerts/Some Artist/Concert B.mkv", "Concert B"),
        ),
        extraPaths = setOf("$films/Good Film (2018)/extras/Real Extra.mkv"),
    )

    private val libraries get() = listOf(
        FinderLibrary(films, MediaKind.MOVIE, "Films"),
        FinderLibrary(concerts, MediaKind.MUSIC_VIDEO, "Concerts"),
        FinderLibrary(homes, MediaKind.HOME_VIDEO, "Home"),
    )

    private fun finder(dismissed: (String, Long) -> Boolean = { _, _ -> false }) =
        ExtrasFinder(runtimeOf = { p -> runtimes[p.substringAfterLast('/')] ?: min(90) }, dismissed = dismissed)

    private fun find(dismissed: (String, Long) -> Boolean = { _, _ -> false }) = runBlocking { finder(dismissed).find(libraries, known) }

    private fun List<ExtrasFinding>.of(folder: String) = firstOrNull { it.folder == folder }

    @Test fun `a disc-rip folder lists all three files with the 97-minute one proposed as the main title`() {
        buildTree()
        val f = assertNotNull(find().of("Disc Film (2020)"))
        assertEquals(listOf("title_t00.mkv", "title_t01.mkv", "title_t02.mkv"), f.candidates.map { it.rel.substringAfterLast('/') })
        assertTrue(f.proposed)
        assertEquals("$films/Disc Film (2020)/title_t00.mkv", f.mainPath)
        assertEquals(listOf(true, false, false), f.candidates.map { it.proposedMain })
        assertEquals(listOf("disc_rip"), f.candidates[0].signals)
        assertEquals(listOf("disc_rip"), f.candidates[1].signals, "80 of 97 minutes is not much shorter")
        assertEquals(listOf("disc_rip", "short"), f.candidates[2].signals, "11 minutes is under half of 97")
        assertTrue(f.candidates.all { it.nameRequired && it.defaultName.isEmpty() })
        assertEquals("Disc Film", f.title); assertEquals(2020, f.year)
        assertEquals(2, f.counted, "the proposed main title is listed, not counted")
        assertNull(f.ownFolder, "nothing else shares the folder")
    }

    @Test fun `a disc-rip file alone in its own named subfolder is a title of its own and never an extra of a sibling concert`() {
        buildTree()
        file("$concerts/Some Artist/Own Concert (2010)/A1_t00.mkv")
        val all = find()
        assertTrue(all.flatMap { it.candidates }.none { it.rel.contains("Own Concert") })
    }

    @Test fun `a disc-rip file in a Bonus subfolder is still a candidate`() {
        buildTree()
        file("$concerts/Some Artist/Own Concert (2010)/Bonus/A1_t00.mkv")
        val all = find()
        val c = all.flatMap { it.candidates }.single { it.rel.contains("Own Concert") }
        assertEquals(listOf("disc_rip", "extras_folder:bonus"), c.signals)
    }

    @Test fun `a Making of beside a film is found under that film with its signal and kind`() {
        buildTree()
        val f = assertNotNull(find().of("Making Film (2021)"))
        assertEquals("making", f.mediaId)
        assertEquals(false, f.proposed)
        val c = f.candidates.single()
        assertEquals("Making of.mkv", c.rel.substringAfterLast('/'))
        assertEquals(listOf("extras_word:making of"), c.signals)
        assertEquals("behind_the_scenes", c.defaultKind)
        assertEquals("Making of", c.defaultName)
        assertEquals(false, c.nameRequired)
    }

    @Test fun `a Bonus folder is found and a correct extras folder is not`() {
        buildTree()
        val all = find()
        val b = assertNotNull(all.of("Bonus Film (2019)"))
        assertEquals(listOf("Bonus/Clip One.mkv"), b.candidates.map { it.rel.substringAfter("Bonus Film (2019)/") })
        assertEquals(listOf("extras_folder:bonus"), b.candidates.single().signals)
        assertNull(all.of("Good Film (2018)"), "extras/ beside the title is what Jellyfin reads")
    }

    @Test fun `an artist folder gives the concert with its soundcheck a folder of its own and leaves the nameless soundcheck for the operator`() {
        buildTree()
        val all = find()
        val a = assertNotNull(all.firstOrNull { it.mainPath == "$concerts/Some Artist/Concert A.mkv" })
        assertEquals(listOf("Concert A - Soundcheck.mkv"), a.candidates.map { it.rel.substringAfterLast('/') })
        assertEquals("Concert A", a.ownFolder)
        assertEquals(listOf("Some Artist/Concert B.mkv"), a.others, "the other concert is named, and the nameless soundcheck (a candidate) is not another title (DEB-11750, FR-12)")
        val loose = assertNotNull(all.firstOrNull { it.key.startsWith("unassigned:") })
        assertNull(loose.mainPath)
        assertEquals(listOf("Soundcheck.mkv"), loose.candidates.map { it.rel.substringAfterLast('/') })
        assertEquals(setOf("Concert A", "Concert B"), loose.choices.map { it.title }.toSet(), "the operator picks which concert")
        assertNull(all.firstOrNull { it.mainPath == "$concerts/Some Artist/Concert B.mkv" })
    }

    @Test fun `a version and a stacked pair and a folder of short clips with real names are never found`() {
        buildTree()
        val all = find()
        assertNull(all.of("Version Film (2017)"))
        assertNull(all.of("Parts Film (2016)"))
        assertNull(all.of("Holiday (2015)"))
        assertEquals(setOf("Disc Film (2020)", "Making Film (2021)", "Bonus Film (2019)", "Some Artist"), all.map { it.folder }.toSet())
    }

    @Test fun `a dismissed file is not found until its size changes`() {
        buildTree()
        val made = "$films/Making Film (2021)/Making of.mkv"
        val size = SystemFileSystem.metadataOrNull(Path(made))!!.size
        assertNull(find { p, s -> p == made && s == size }.of("Making Film (2021)"))
        FileIo.writeBytes(Path(made), ByteArray(25))
        assertNotNull(find { p, s -> p == made && s == size }.of("Making Film (2021)"), "the file changed, so it returns")
    }

    @Test fun `the count is the candidate files less the proposed main titles and the titles that have one`() {
        buildTree()
        val r = ExtrasFindingResult(0L, findings = find())
        // Disc Film 2 + Making of 1 + Bonus 1 + Concert A's soundcheck 1 + the nameless soundcheck 1
        assertEquals(6, r.candidateCount)
        assertEquals(5, r.titleCount)
    }

    @Test fun `the vocabulary and the disc-rip names`() {
        assertEquals("featurette", extrasWordIn("Some Featurettes")?.second)
        assertEquals("trailer", extrasWordIn("Teaser")?.second)
        assertNull(extrasWordIn("Extraordinary"), "a word inside another word is not an extras word")
        assertTrue(isDiscRipName("title_t00") && isDiscRipName("A1_t00") && isDiscRipName("B3_t00") && isDiscRipName("VTS_01_1"))
        assertEquals(false, isDiscRipName("Film Name"))
        assertEquals("", defaultExtraName("B1_t02"))
        assertEquals("Making of", defaultExtraName("Making of - B1_t02"))
        assertTrue(isStackedPartName("Film-part1") && isStackedPartName("Film - cd2") && !isStackedPartName("Department"))
    }
}
