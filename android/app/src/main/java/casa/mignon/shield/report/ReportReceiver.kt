package casa.mignon.shield.report

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import casa.mignon.shield.State

/**
 * The weekly alarm (Report.arm): fills the day summaries, posts last week's notification, arms the
 * next one, done. The only thing of the report that runs in the background, once a week.
 */
class ReportReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        State.init(app)
        val done = goAsync()
        Thread {
            try {
                runCatching { Report.notifyLastWeek(app) }
                Report.arm(app)
            } finally {
                done.finish()
            }
        }.start()
    }
}
