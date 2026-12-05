package casa.mignon.shield

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

/**
 * Beacon's tag automation "Shield on / off" (docs/shield-intent.md, the same page as Beacon's
 * docs/shield-intent.md). Only an app holding the signature permission CONTROL (Beacon, signed with
 * the same key) can deliver it: the manifest's android:permission. Quick work, nothing left running.
 */
class ControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION || !intent.hasExtra(EXTRA_ENABLED)) return
        val message = Control.setEnabled(context, intent.getBooleanExtra(EXTRA_ENABLED, true))
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val ACTION = "casa.mignon.shield.action.SET_ENABLED"
        const val EXTRA_ENABLED = "casa.mignon.shield.extra.ENABLED"
        const val EXTRA_SOURCE = "casa.mignon.shield.extra.SOURCE"
    }
}
