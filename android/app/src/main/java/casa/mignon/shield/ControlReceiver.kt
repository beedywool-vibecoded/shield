package casa.mignon.shield

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

/**
 * Beacon's tag automation "Shield on / off / pause / mode" (docs/shield-intent.md, the same page as Beacon's
 * docs/shield-intent.md). Only an app holding the signature permission CONTROL (Beacon, signed with
 * the same key) can deliver it: the manifest's android:permission. Quick work, nothing left running.
 */
class ControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_LIST_MODES) {
            // An ordered broadcast: the answer travels back in the result, nothing is shown
            if (isOrderedBroadcast) setResult(Activity.RESULT_OK, Control.modesJson(context), null)
            return
        }
        val message = when (intent.action) {
            ACTION -> if (intent.hasExtra(EXTRA_ENABLED)) Control.setEnabled(context, intent.getBooleanExtra(EXTRA_ENABLED, true)) else null
            ACTION_PAUSE -> if (intent.hasExtra(EXTRA_MINUTES)) Control.pause(context, intent.getIntExtra(EXTRA_MINUTES, 0)) else null
            ACTION_MODE -> Control.mode(context, intent.getStringExtra(EXTRA_MODE), intent.getStringExtra(EXTRA_STATE))
            else -> null
        } ?: return
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val ACTION = "casa.mignon.shield.action.SET_ENABLED"
        const val EXTRA_ENABLED = "casa.mignon.shield.extra.ENABLED"
        const val ACTION_PAUSE = "casa.mignon.shield.action.PAUSE"
        const val EXTRA_MINUTES = "casa.mignon.shield.extra.MINUTES"
        const val EXTRA_SOURCE = "casa.mignon.shield.extra.SOURCE"
        const val ACTION_MODE = "casa.mignon.shield.action.MODE"
        /** The mode's id, or its name (case ignored) */
        const val EXTRA_MODE = "casa.mignon.shield.extra.MODE"
        /** "on", "off" or "toggle" */
        const val EXTRA_STATE = "casa.mignon.shield.extra.STATE"
        const val ACTION_LIST_MODES = "casa.mignon.shield.action.LIST_MODES"
    }
}
