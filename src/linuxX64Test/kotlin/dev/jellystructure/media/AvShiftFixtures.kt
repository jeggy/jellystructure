package dev.jellystructure.media

/**
 * DEB-11781 — synthetic files for the shift's tests: a title with one picture and three audio tracks whose packets are
 * named by their stream and place, so a test can move, drop or alter one and see the proof say so.
 */
object AvShiftFixtures {
    fun stream(index: Int, type: String, codec: String, language: String? = null, title: String? = null, default: Boolean = false) =
        AvStream(index, type, codec, language, title, default, false)

    /** video 0, audio 1 2 3 (the measured one, one in step with it, one that is not), subtitle 4. */
    val streams: List<AvStream> = listOf(
        stream(0, "video", "h264"),
        stream(1, "audio", "eac3", "fao", default = true),
        stream(2, "audio", "aac", "dan"),
        stream(3, "audio", "ac3", "eng", "Commentary"),
        stream(4, "subtitle", "subrip", "dan"),
    )

    /** Fixed 40 ms spacing; the picture is 150 packets (6 s), each audio track 188 (32 ms), the subtitle 4 lines. */
    fun packets(stream: Int): List<Pair<Long, Long>> = when (stream) {
        0 -> (0 until 150).map { it * 40L to hash(stream, it) }
        1, 2, 3 -> (0 until 188).map { it * 32L to hash(stream, it) }
        else -> listOf(500L, 2000L, 3500L, 5000L).mapIndexed { i, t -> t to hash(stream, i) }
    }

    fun hash(stream: Int, i: Int): Long = (stream.toLong() shl 40) + i + 0x1234_0000_0000L

    /** The original as the proof reads it, its tag [tag]. */
    fun original(tag: Long? = null): AvProbed = build(streams, tag) { s, p -> p }

    /**
     * The original with [moved] streams later by [shift] ms — what a correct remux gives. [dropBelowZero] drops the leading
     * packets whose new time is below zero (what mkvmerge does; ffmpeg keeps them). [jitter] adds up to that many ms to
     * each packet of every stream, as mkvmerge's rounding does. [edit] may change any packet to make the copy wrong.
     */
    fun shifted(
        moved: Set<Int>, shift: Long, tag: Long? = shift, dropBelowZero: Boolean = true, jitter: Long = 0,
        edit: (stream: Int, index: Int, time: Long, hash: Long) -> Pair<Long, Long>? = { _, _, t, h -> t to h },
        streams: List<AvStream> = AvShiftFixtures.streams,
    ): AvProbed {
        val tagOut = tag
        return build(streams, tagOut) { s, packets ->
            val by = if (s in moved) shift else 0L
            var index = -1
            packets.mapNotNull { (t, h) ->
                index++
                val nt = t + by + (if (index % 2 == 0) -jitter else 0L)
                if (dropBelowZero && by < 0 && t + by < 0) return@mapNotNull null
                edit(s, index, nt, h)
            }
        }
    }

    private fun build(streams: List<AvStream>, tag: Long?, f: (Int, List<Pair<Long, Long>>) -> List<Pair<Long, Long>>): AvProbed {
        val lists = HashMap<Int, AvPacketList>()
        for (s in streams) {
            val list = AvPacketList()
            f(s.index, packets(s.index)).forEach { (t, h) -> list.add(t, h) }
            lists[s.index] = list
        }
        return AvProbed(streams, lists, tag)
    }

    // ── a fake file system's text: what ffprobe would print for one of these ──────────────────────────────────────

    fun probeJson(streams: List<AvStream>, tag: Long?): String {
        val s = streams.joinToString(",") { st ->
            val tags = listOfNotNull(st.language?.let { "\"language\":\"$it\"" }, st.title?.let { "\"title\":\"$it\"" }).joinToString(",")
            """{"index":${st.index},"codec_name":"${st.codec}","codec_type":"${st.type}","disposition":{"default":${if (st.isDefault) 1 else 0},"forced":0},"tags":{$tags}}"""
        }
        val format = if (tag != null) """"format":{"tags":{"JELLYSTRUCTURE_AV_SHIFT":"$tag"}}""" else """"format":{"tags":{}}"""
        return """{"streams":[$s],$format}"""
    }

    /** One `ffprobe -show_packets` CSV line per packet, in file order (streams interleaved by time). */
    fun packetLines(p: AvProbed): List<String> {
        val rows = ArrayList<Triple<Long, Int, String>>()
        for ((s, list) in p.packets) for (i in 0 until list.size) {
            val t = list.times[i]
            val sign = if (t < 0) "-" else ""
            val abs = if (t < 0) -t else t
            val time = "$sign${abs / 1000}.${(abs % 1000).toString().padStart(3, '0')}000"
            val hex = list.hashes[i].toULong().toString(16).padStart(16, '0')
            rows += Triple(t, s, "$s,$time,$time,SHA256:$hex${"0".repeat(48)}")
        }
        return rows.sortedWith(compareBy({ it.first }, { it.second })).map { it.third }
    }
}
