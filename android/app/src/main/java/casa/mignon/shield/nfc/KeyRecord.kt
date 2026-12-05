package casa.mignon.shield.nfc

import casa.mignon.shield.core.Keys

/**
 * The key tag's content: one NDEF external record `casa.mignon.shield:k` whose payload is the
 * secret in hex (32 characters). Pure Kotlin (JVM tests); KeyTagOps puts it on a real tag.
 */
object KeyRecord {
    fun message(secret: ByteArray): ByteArray =
        Ndef.encode(listOf(Ndef.external(Keys.RECORD_TYPE, Keys.hex(secret).toByteArray(Charsets.US_ASCII))))

    /** The secret a tag's NDEF message carries, or null when it isn't a Shield key. */
    fun secretOf(message: ByteArray?): ByteArray? {
        if (message == null || message.isEmpty()) return null
        val recs = try { Ndef.parse(message) } catch (e: NdefFormatException) { return null }
        val rec = recs.firstOrNull { it.tnf == Tnf.EXTERNAL && it.typeText.equals(Keys.RECORD_TYPE, ignoreCase = true) } ?: return null
        val hex = String(rec.payload, Charsets.US_ASCII)
        if (hex.length != Keys.SECRET_BYTES * 2 || !hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return Hex.parse(hex)
    }
}
