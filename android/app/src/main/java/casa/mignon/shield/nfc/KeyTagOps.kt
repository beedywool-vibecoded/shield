package casa.mignon.shield.nfc

import android.nfc.FormatException
import android.nfc.NdefMessage
import android.nfc.Tag
import android.nfc.tech.NdefFormatable
import java.io.IOException
import android.nfc.tech.Ndef as NdefTech

/** Why a tag operation failed: `code` for the web side (web/src/lib/shield.ts ScanErrorCode), a message for people. */
class ScanError(val code: String, message: String) : Exception(message)

/**
 * Writing and reading a key tag on the NFC reader thread (adapted from Beacon's TagOps: connect one
 * technology at a time, close it after).
 */
object KeyTagOps {
    private val LOST = ScanError("lost", "The tag moved away. Hold it still and try again.")

    fun uid(tag: Tag): String = Hex.of(tag.id ?: ByteArray(0), ":")

    /** The tag's NDEF message bytes, or null when it has none. */
    fun read(tag: Tag): ByteArray? {
        val ndef = NdefTech.get(tag) ?: return null
        return try {
            ndef.connect()
            ndef.ndefMessage?.toByteArray()
        } catch (e: IOException) {
            ndef.cachedNdefMessage?.toByteArray()
        } catch (e: FormatException) {
            null
        } finally {
            runCatching { ndef.close() }
        }
    }

    /** Replaces what the tag holds with `msg`. */
    fun write(tag: Tag, msg: ByteArray) {
        val message = try { NdefMessage(msg) } catch (e: FormatException) { throw ScanError("io", "Can't write this.") }
        val ndef = NdefTech.get(tag)
        if (ndef != null) {
            try {
                ndef.connect()
                if (!ndef.isWritable) throw ScanError("read_only", "This tag is read-only.")
                if (msg.size > ndef.maxSize) throw ScanError("too_big", "This tag is too small.")
                ndef.writeNdefMessage(message)
            } catch (e: IOException) {
                throw LOST
            } catch (e: FormatException) {
                throw ScanError("io", "The tag refused it.")
            } finally {
                runCatching { ndef.close() }
            }
            return
        }
        val f = NdefFormatable.get(tag) ?: throw ScanError("unsupported", "This tag can't hold a key.")
        try {
            f.connect()
            f.format(message)
        } catch (e: IOException) {
            throw ScanError("unsupported", "This tag couldn't be formatted.")
        } catch (e: FormatException) {
            throw ScanError("unsupported", "This tag couldn't be formatted.")
        } finally {
            runCatching { f.close() }
        }
    }
}
