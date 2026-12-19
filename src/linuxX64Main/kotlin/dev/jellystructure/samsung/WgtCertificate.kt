package dev.jellystructure.samsung

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2
import platform.zlib.z_stream

/** FR-12: `notAfter` (UTC, `YYYY-MM-DD`) of the distributor and author leaf certificates; null when unreadable. */
class WgtExpiries(val distributor: String?, val author: String?)

/** DEB-4842 FR-4: read only the distributor signature's leaf certificate from a Tizen ZIP package. */
internal object WgtCertificate {
    private const val MAX_PACKAGE = 20 * 1024 * 1024
    private const val MAX_SIGNATURE = 256 * 1024
    private val certificate = Regex("<X509Certificate\\s*>([A-Za-z0-9+/=\\s]+)</X509Certificate>")
    private const val DUID_URI = "URN:tizen:deviceid="
    private val duid = Regex("[A-Z0-9]{8,32}")

    /** Null means the package/signature was invalid; an empty set is a valid certificate with no device ids. */
    fun deviceIds(packageBytes: ByteArray): Set<String>? {
        if (packageBytes.size !in 22..MAX_PACKAGE) return null
        val xml = zipEntry(packageBytes, "signature1.xml")?.decodeToString() ?: return null
        val encoded = certificate.find(xml)?.groupValues?.get(1) ?: return null
        val der = decodeBase64(encoded) ?: return null
        if (der.size < 4 || der[0] != 0x30.toByte()) return null
        // The device URI is an ASN.1 GeneralName (tag 0x86) with its own length. Scanning decoded DER
        // text can swallow a following ASCII tag byte (the first real certificate ends in 0x30), so
        // take exactly the URI's declared bytes, then validate the DUID suffix.
        val ids = mutableSetOf<String>()
        for (at in 0 until der.size - 2) {
            if (der[at] != 0x86.toByte()) continue
            val length = der[at + 1].toInt() and 255
            if (length !in (DUID_URI.length + 8)..(DUID_URI.length + 32) || at + 2 + length > der.size) continue
            val uri = der.copyOfRange(at + 2, at + 2 + length).decodeToString()
            if (uri.startsWith(DUID_URI)) uri.removePrefix(DUID_URI).takeIf { it.matches(duid) }?.let(ids::add)
        }
        return ids
    }

    private val widgetVersion = Regex("<widget\\s[^>]*?\\sversion\\s*=\\s*\"(\\d{1,3}\\.\\d{1,3}\\.\\d{1,5})\"")

    /** DEB-9214 (samsung-tv-install-requests FR-16): the `<widget version>` of `config.xml` (`MAJOR.MINOR.PATCH`); null when missing, unreadable or not that shape. */
    fun packageVersion(packageBytes: ByteArray): String? {
        if (packageBytes.size !in 22..MAX_PACKAGE) return null
        val xml = zipEntry(packageBytes, "config.xml")?.decodeToString() ?: return null
        return widgetVersion.find(xml)?.groupValues?.get(1)
    }

    fun expiries(packageBytes: ByteArray): WgtExpiries {
        if (packageBytes.size !in 22..MAX_PACKAGE) return WgtExpiries(null, null)
        return WgtExpiries(notAfter(packageBytes, "signature1.xml"), notAfter(packageBytes, "author-signature.xml"))
    }

    private fun notAfter(packageBytes: ByteArray, entry: String): String? {
        val xml = zipEntry(packageBytes, entry)?.decodeToString() ?: return null
        val encoded = certificate.find(xml)?.groupValues?.get(1) ?: return null
        val der = decodeBase64(encoded) ?: return null
        return notAfterOf(der)
    }

    private class Tlv(val tag: Int, val start: Int, val end: Int)

    private fun ByteArray.tlv(at: Int): Tlv? {
        if (at < 0 || at + 2 > size) return null
        val tag = this[at].toInt() and 255
        val first = this[at + 1].toInt() and 255
        var pos = at + 2
        var length = first
        if (first >= 0x80) {
            val count = first and 0x7f
            if (count !in 1..3 || pos + count > size) return null
            length = 0
            repeat(count) { length = (length shl 8) or (this[pos++].toInt() and 255) }
        }
        val end = pos.toLong() + length
        if (end > size) return null
        return Tlv(tag, pos, end.toInt())
    }

    /** Certificate SEQUENCE { TBSCertificate SEQUENCE { [0] version?, serial, sigAlg, issuer, validity SEQUENCE { notBefore, notAfter } } }. */
    private fun notAfterOf(der: ByteArray): String? {
        val cert = der.tlv(0)?.takeIf { it.tag == 0x30 } ?: return null
        val tbs = der.tlv(cert.start)?.takeIf { it.tag == 0x30 } ?: return null
        var at = tbs.start
        val head = der.tlv(at) ?: return null
        if (head.tag == 0xA0) at = head.end
        repeat(3) { at = (der.tlv(at) ?: return null).end } // serial, signature algorithm, issuer
        val validity = der.tlv(at)?.takeIf { it.tag == 0x30 } ?: return null
        val before = der.tlv(validity.start) ?: return null
        val after = der.tlv(before.end)?.takeIf { it.end <= validity.end } ?: return null
        val text = der.copyOfRange(after.start, after.end).decodeToString()
        val (year, rest) = when (after.tag) {
            0x17 -> {
                if (!text.matches(Regex("\\d{12}Z"))) return null
                val yy = text.take(2).toInt()
                (if (yy < 50) 2000 + yy else 1900 + yy) to text.substring(2)
            }
            0x18 -> {
                if (!text.matches(Regex("\\d{14}Z"))) return null
                text.take(4).toInt() to text.substring(4)
            }
            else -> return null
        }
        val month = rest.take(2).toInt(); val day = rest.substring(2, 4).toInt()
        if (month !in 1..12 || day !in 1..31) return null
        val date = "${year.toString().padStart(4, '0')}-${rest.take(2)}-${rest.substring(2, 4)}"
        // 02-31 passes the range check; the admin page parses this date, so reject one that is not a calendar day.
        return date.takeIf { runCatching { kotlin.time.Instant.parse("${it}T00:00:00Z") }.isSuccess }
    }

    /** Uses the central directory: signed WGTs may have a data descriptor after each local file header. */
    private fun zipEntry(zip: ByteArray, wanted: String): ByteArray? {
        val end = (zip.size - 22 downTo maxOf(0, zip.size - 65557)).firstOrNull { zip.u32(it) == 0x06054b50L } ?: return null
        val entries = zip.u16(end + 10) ?: return null
        val directory = zip.u32(end + 16)?.toInt() ?: return null
        if (entries > 10000 || directory < 0 || directory >= end) return null
        var pos = directory
        repeat(entries) {
            if (zip.u32(pos) != 0x02014b50L) return null
            val method = zip.u16(pos + 10) ?: return null
            val compressed = zip.u32(pos + 20)?.toInt() ?: return null
            val expanded = zip.u32(pos + 24)?.toInt() ?: return null
            val nameLen = zip.u16(pos + 28) ?: return null
            val extraLen = zip.u16(pos + 30) ?: return null
            val commentLen = zip.u16(pos + 32) ?: return null
            val local = zip.u32(pos + 42)?.toInt() ?: return null
            val next = pos.toLong() + 46 + nameLen + extraLen + commentLen
            if (next > end || next <= pos) return null
            val name = zip.copyOfRange(pos + 46, pos + 46 + nameLen).decodeToString()
            if (name == wanted) {
                if (compressed < 0 || expanded !in 1..MAX_SIGNATURE || compressed > MAX_SIGNATURE || local < 0 || zip.u32(local) != 0x04034b50L) return null
                val localName = zip.u16(local + 26) ?: return null
                val localExtra = zip.u16(local + 28) ?: return null
                val start = local.toLong() + 30 + localName + localExtra
                if (start < 0 || start + compressed > zip.size) return null
                val payload = zip.copyOfRange(start.toInt(), start.toInt() + compressed)
                return when (method) {
                    0 -> payload.takeIf { it.size == expanded }
                    8 -> inflateRaw(payload, expanded)
                    else -> null
                }
            }
            pos = next.toInt()
        }
        return null
    }

    private fun ByteArray.u16(at: Int): Int? =
        if (at < 0 || at.toLong() + 2 > size) null else (this[at].toInt() and 255) or ((this[at + 1].toInt() and 255) shl 8)

    private fun ByteArray.u32(at: Int): Long? {
        val low = u16(at) ?: return null
        val high = u16(at + 2) ?: return null
        return low.toLong() or (high.toLong() shl 16)
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun inflateRaw(input: ByteArray, expected: Int): ByteArray? = memScoped {
        if (input.isEmpty()) return@memScoped null
        val stream = alloc<z_stream>()
        stream.zalloc = null; stream.zfree = null; stream.opaque = null
        if (inflateInit2(stream.ptr, -15) != Z_OK) return@memScoped null
        try {
            val output = ByteArray(expected)
            var valid = false
            input.usePinned { source ->
                output.usePinned { target ->
                    stream.next_in = source.addressOf(0).reinterpret()
                    stream.avail_in = input.size.convert()
                    stream.next_out = target.addressOf(0).reinterpret()
                    stream.avail_out = expected.convert()
                    valid = inflate(stream.ptr, 0) == Z_STREAM_END && stream.avail_out.toInt() == 0
                }
            }
            if (valid) output else null
        } finally {
            inflateEnd(stream.ptr)
        }
    }

    private fun decodeBase64(value: String): ByteArray? {
        val s = value.filterNot(Char::isWhitespace)
        if (s.length < 8 || s.length % 4 != 0 || s.length > MAX_SIGNATURE * 2) return null
        val out = ArrayList<Byte>(s.length * 3 / 4)
        for (i in s.indices step 4) {
            val a = digit(s[i]); val b = digit(s[i + 1]); val c = if (s[i + 2] == '=') 0 else digit(s[i + 2]); val d = if (s[i + 3] == '=') 0 else digit(s[i + 3])
            if (a < 0 || b < 0 || c < 0 || d < 0 || (s[i + 2] == '=' && s[i + 3] != '=') || (i + 4 != s.length && (s[i + 2] == '=' || s[i + 3] == '='))) return null
            val bits = (a shl 18) or (b shl 12) or (c shl 6) or d
            out.add((bits shr 16).toByte())
            if (s[i + 2] != '=') out.add((bits shr 8).toByte())
            if (s[i + 3] != '=') out.add(bits.toByte())
        }
        return out.toByteArray()
    }

    private fun digit(ch: Char): Int = when (ch) {
        in 'A'..'Z' -> ch - 'A'
        in 'a'..'z' -> ch - 'a' + 26
        in '0'..'9' -> ch - '0' + 52
        '+' -> 62
        '/' -> 63
        else -> -1
    }
}
