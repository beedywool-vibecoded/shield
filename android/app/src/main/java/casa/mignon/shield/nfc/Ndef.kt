package casa.mignon.shield.nfc
// Copied from Beacon (casa.mignon.beacon.nfc.Ndef): the key tag is one NDEF external record.

// NDEF messages as bytes, without android.nfc: the same code runs in the JVM unit tests. At the
// edge, TagOps turns the bytes into android.nfc.NdefMessage (which checks them again) and back.

/** Type Name Format of a record (NFC Forum NDEF 1.0, 3.2.6). */
object Tnf {
    const val EMPTY = 0
    const val WELL_KNOWN = 1
    const val MIME = 2
    const val URI = 3
    const val EXTERNAL = 4
    const val UNKNOWN = 5
    const val UNCHANGED = 6
}

class Rec(val tnf: Int, val type: ByteArray, val payload: ByteArray, val id: ByteArray = ByteArray(0)) {
    val typeText: String get() = String(type, Charsets.US_ASCII)
    override fun equals(other: Any?) = other is Rec && tnf == other.tnf && type.contentEquals(other.type) &&
        payload.contentEquals(other.payload) && id.contentEquals(other.id)
    override fun hashCode() = (tnf * 31 + type.contentHashCode()) * 31 + payload.contentHashCode()
    override fun toString() = "Rec(tnf=$tnf, type=$typeText, ${payload.size} bytes)"
}

class NdefFormatException(message: String) : Exception(message)

object Ndef {
    private const val MB = 0x80
    private const val ME = 0x40
    private const val CF = 0x20
    private const val SR = 0x10
    private const val IL = 0x08

    /** The empty message Android writes to "erase" a tag: one record of TNF empty. */
    val EMPTY_MESSAGE: ByteArray = encode(listOf(Rec(Tnf.EMPTY, ByteArray(0), ByteArray(0))))

    fun encode(records: List<Rec>): ByteArray {
        require(records.isNotEmpty()) { "A message has at least one record" }
        val out = java.io.ByteArrayOutputStream()
        records.forEachIndexed { i, r ->
            val short = r.payload.size < 256
            var header = r.tnf and 0x07
            if (i == 0) header = header or MB
            if (i == records.lastIndex) header = header or ME
            if (short) header = header or SR
            if (r.id.isNotEmpty()) header = header or IL
            out.write(header)
            out.write(r.type.size)
            if (short) {
                out.write(r.payload.size)
            } else {
                val n = r.payload.size
                out.write(n ushr 24); out.write(n ushr 16 and 0xFF); out.write(n ushr 8 and 0xFF); out.write(n and 0xFF)
            }
            if (r.id.isNotEmpty()) out.write(r.id.size)
            out.write(r.type)
            out.write(r.id)
            out.write(r.payload)
        }
        return out.toByteArray()
    }

    /** Reads a message; chunked records are joined. Throws NdefFormatException on broken bytes. */
    fun parse(bytes: ByteArray): List<Rec> {
        val recs = mutableListOf<Rec>()
        var i = 0
        fun byte(): Int {
            if (i >= bytes.size) throw NdefFormatException("Message ends too early")
            return bytes[i++].toInt() and 0xFF
        }
        fun take(n: Int): ByteArray {
            if (n < 0 || i + n > bytes.size) throw NdefFormatException("Message ends too early")
            return bytes.copyOfRange(i, i + n).also { i += n }
        }
        var chunk: Triple<Int, ByteArray, java.io.ByteArrayOutputStream>? = null
        var chunkId = ByteArray(0)
        while (i < bytes.size) {
            val h = byte()
            val typeLen = byte()
            val payloadLen = if (h and SR != 0) byte() else {
                val n = (byte().toLong() shl 24) or (byte().toLong() shl 16) or (byte().toLong() shl 8) or byte().toLong()
                if (n > Int.MAX_VALUE) throw NdefFormatException("Record too large")
                n.toInt()
            }
            val idLen = if (h and IL != 0) byte() else 0
            val type = take(typeLen)
            val id = take(idLen)
            val payload = take(payloadLen)
            val tnf = h and 0x07
            when {
                chunk == null && h and CF != 0 -> {
                    chunk = Triple(tnf, type, java.io.ByteArrayOutputStream().apply { write(payload) })
                    chunkId = id
                }
                chunk != null -> {
                    if (tnf != Tnf.UNCHANGED) throw NdefFormatException("Broken chunk")
                    chunk.third.write(payload)
                    if (h and CF == 0) {
                        recs += Rec(chunk.first, chunk.second, chunk.third.toByteArray(), chunkId)
                        chunk = null
                    }
                }
                else -> recs += Rec(tnf, type, payload, id)
            }
            if (h and ME != 0) break
        }
        if (recs.isEmpty()) throw NdefFormatException("No record")
        return recs
    }

    // URI identifier codes (NFC Forum URI RTD, table 3)
    private val PREFIXES = arrayOf(
        "", "http://www.", "https://www.", "http://", "https://", "tel:", "mailto:", "ftp://anonymous:anonymous@",
        "ftp://ftp.", "ftps://", "sftp://", "smb://", "nfs://", "ftp://", "dav://", "news:", "telnet://", "imap:",
        "rtsp://", "urn:", "pop:", "sip:", "sips:", "tftp:", "btspp://", "btl2cap://", "btgoep://", "tcpobex://",
        "irdaobex://", "file://", "urn:epc:id:", "urn:epc:tag:", "urn:epc:pat:", "urn:epc:raw:", "urn:epc:",
        "urn:nfc:",
    )

    fun uriRecord(uri: String): Rec {
        // The longest prefix that fits saves the most bytes
        var code = 0
        for (c in 1 until PREFIXES.size) if (uri.startsWith(PREFIXES[c]) && PREFIXES[c].length > PREFIXES[code].length) code = c
        val rest = uri.substring(PREFIXES[code].length).toByteArray(Charsets.UTF_8)
        return Rec(Tnf.WELL_KNOWN, byteArrayOf('U'.code.toByte()), byteArrayOf(code.toByte()) + rest)
    }

    fun uriOf(rec: Rec): String? {
        if (rec.tnf == Tnf.URI) return String(rec.type, Charsets.UTF_8)
        if (rec.tnf != Tnf.WELL_KNOWN || rec.typeText != "U" || rec.payload.isEmpty()) return null
        val code = rec.payload[0].toInt() and 0xFF
        val prefix = PREFIXES.getOrElse(code) { "" }
        return prefix + String(rec.payload, 1, rec.payload.size - 1, Charsets.UTF_8)
    }

    fun textRecord(text: String, lang: String = "en"): Rec {
        val l = lang.toByteArray(Charsets.US_ASCII)
        return Rec(Tnf.WELL_KNOWN, byteArrayOf('T'.code.toByte()), byteArrayOf(l.size.toByte()) + l + text.toByteArray(Charsets.UTF_8))
    }

    /** The text and its language of a Text record, or null. */
    fun textOf(rec: Rec): Pair<String, String>? {
        if (rec.tnf != Tnf.WELL_KNOWN || rec.typeText != "T" || rec.payload.isEmpty()) return null
        val status = rec.payload[0].toInt() and 0xFF
        val langLen = status and 0x3F
        if (1 + langLen > rec.payload.size) return null
        val utf16 = status and 0x80 != 0
        val lang = String(rec.payload, 1, langLen, Charsets.US_ASCII)
        val text = String(rec.payload, 1 + langLen, rec.payload.size - 1 - langLen, if (utf16) Charsets.UTF_16 else Charsets.UTF_8)
        return text to lang
    }

    fun mime(type: String, payload: ByteArray) = Rec(Tnf.MIME, type.toByteArray(Charsets.US_ASCII), payload)
    fun external(type: String, payload: ByteArray) = Rec(Tnf.EXTERNAL, type.toByteArray(Charsets.US_ASCII), payload)
}

object Hex {
    fun of(bytes: ByteArray, sep: String = ""): String = bytes.joinToString(sep) { "%02X".format(it.toInt() and 0xFF) }
    fun parse(hex: String): ByteArray {
        val s = hex.filter { !it.isWhitespace() && it != ':' }
        require(s.length % 2 == 0) { "Odd hex" }
        return ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }
}
