package casa.mignon.shield

import android.app.Activity
import android.content.Intent
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import casa.mignon.shield.core.KeyToggle
import casa.mignon.shield.service.BlockOverlay
import casa.mignon.shield.ui.KitShape
import casa.mignon.shield.nfc.KeyRecord
import casa.mignon.shield.nfc.KeyTagOps

/**
 * A key tag tapped with Shield closed: Android starts this (NDEF_DISCOVERED on Shield's record type;
 * only the system's NFC dispatch may, DISPATCH_NFC_MESSAGE). A paired key toggles strict mode
 * ([Control.toggleWithKey]) and says so on a short screen in the block screen's look (shape, words,
 * light or dark, tap to dismiss), then finishes. When strict mode can't turn on yet, Shield opens on
 * its Strict tab with what's missing. Transparent, no WebView, nothing left running.
 */
class KeyActivity : Activity() {
    private var screen: BlockOverlay? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge to edge, so the fallback screen (accessibility off) can reach under the status bar
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onDestroy() {
        screen?.remove()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun handle(intent: Intent?) {
        if (intent?.action != NfcAdapter.ACTION_NDEF_DISCOVERED) return done()
        val tag: Tag = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
        else intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)) ?: return done()
        val msgs = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES, NdefMessage::class.java)
        else intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES)
        val bytes = (msgs?.firstOrNull() as? NdefMessage)?.toByteArray()
        when (val r = Control.toggleWithKey(this, KeyTagOps.uid(tag), KeyRecord.secretOf(bytes))) {
            is KeyToggle.Result.TurnedOn -> say(getString(R.string.strict_on_title), r.key.name, ON)
            is KeyToggle.Result.TurnedOff -> say(getString(R.string.strict_off_title), r.key.name, OFF)
            // The same tap seen again: nothing changed, nothing to say (a screen already showing stays)
            KeyToggle.Result.Repeat -> if (screen?.showing != true) done()
            KeyToggle.Result.Unknown -> say(getString(R.string.key_unknown), getString(R.string.app_name), UNKNOWN)
            // A timer or the schedule holds it: still on, until when
            is KeyToggle.Result.Locked -> say(getString(R.string.strict_on_title), Control.lockedLine(), ON)
            is KeyToggle.Result.NotReady -> {
                // Shield's Strict tab, with one line saying what's missing (ShieldPlugin.takeLaunch)
                ShieldPlugin.launch = "strict:" + r.missing.name.lowercase()
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                done()
            }
        }
    }

    /** The screen in this activity's own window (drawn over whatever is in front), then finish */
    private fun say(title: String, line: String, look: BlockOverlay.Look) {
        // Already on screen: it plays to its end, never restarts
        if (screen?.showing == true) return
        // Accessibility on (always, once Shield is set up): the service's overlay, over the status bar
        // too; this activity has nothing left to do
        if (casa.mignon.shield.service.ShieldService.instance?.say(title, line, look) == true) return done()
        val s = screen ?: BlockOverlay(this, WindowManager.LayoutParams.TYPE_APPLICATION).also { screen = it }
        // After the window is attached: an application window needs the activity's token
        window.decorView.post { s.show(title, line, look) { done() } }
    }

    private fun done() {
        if (!isFinishing) finish()
    }

    companion object {
        /** Locked: the cookie settles into the gem (five lobes, compact) around the lock */
        val ON = BlockOverlay.Look(KitShape.COOKIE, KitShape.GEM, R.drawable.ic_lock_glyph, FADE_OUT_AT, STILL_MS)
        /** Open: into the flower (six lobes, looser) around the open lock */
        val OFF = BlockOverlay.Look(KitShape.COOKIE, KitShape.FLOWER, R.drawable.ic_lock_open_glyph, FADE_OUT_AT, STILL_MS)
        /** Not a key: the clover around a key, nothing changed */
        val UNKNOWN = BlockOverlay.Look(KitShape.COOKIE, KitShape.CLOVER, R.drawable.ic_key_glyph, FADE_OUT_AT, STILL_MS)
        /** About 1.5 s on screen: in by about 0.9 s, going at 1.3 s, gone at 1.65 s */
        const val FADE_OUT_AT = 1300L
        const val STILL_MS = 1600L
    }
}
