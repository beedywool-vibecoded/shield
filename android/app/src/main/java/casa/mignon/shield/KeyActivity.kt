package casa.mignon.shield

import android.app.Activity
import android.content.Intent
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import casa.mignon.shield.nfc.KeyRecord
import casa.mignon.shield.nfc.KeyTagOps

/**
 * A key tag tapped with Shield closed: Android starts this (NDEF_DISCOVERED on Shield's record type),
 * it checks the tag (UID and secret) and turns strict mode off, says so and finishes. Transparent,
 * no WebView, nothing left running.
 */
class KeyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handle(intent)
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
        finish()
    }

    @Suppress("DEPRECATION")
    private fun handle(intent: Intent?) {
        intent ?: return
        if (intent.action != NfcAdapter.ACTION_NDEF_DISCOVERED) return
        val tag: Tag = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
        else intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)) ?: return
        val msgs = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES, NdefMessage::class.java)
        else intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES)
        val bytes = (msgs?.firstOrNull() as? NdefMessage)?.toByteArray()
        State.init(this)
        val wasOn = State.strict.on
        val ok = Control.unlockWithKey(this, KeyTagOps.uid(tag), KeyRecord.secretOf(bytes))
        val text = when {
            !ok -> R.string.key_unknown
            wasOn -> R.string.strict_off
            else -> R.string.key_ok
        }
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }
}
