package dev.jellystructure.auth

/** DEB-11111 (DEB-11072 FR-12) — HMAC-SHA256 (RFC 2104) over [sha256Bytes], as lowercase hex. Signs an own person's photo URL. */
fun hmacSha256Hex(key: String, message: String): String {
    var k = key.encodeToByteArray()
    if (k.size > 64) k = sha256Bytes(k)
    val ipad = ByteArray(64) { ((if (it < k.size) k[it].toInt() else 0) xor 0x36).toByte() }
    val opad = ByteArray(64) { ((if (it < k.size) k[it].toInt() else 0) xor 0x5c).toByte() }
    val inner = sha256Bytes(ipad + message.encodeToByteArray())
    return sha256Bytes(opad + inner).toHex()
}
