package casa.mignon.shield

import android.content.Intent
import android.os.Bundle
import casa.mignon.shield.report.Report
import com.getcapacitor.BridgeActivity

// Shield's UI: Capacitor's WebView around web/dist, with Shield's native plugin registered first.
// Nothing of it runs in the background: the blocking is the accessibility service's.
class MainActivity : BridgeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        registerPlugin(ShieldPlugin::class.java)
        super.onCreate(savedInstanceState)
        reportFrom(intent)
        // The weekly report's alarm, armed again whenever Shield opens (no boot receiver)
        Report.arm(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        reportFrom(intent)
    }

    /** The Monday notification opens the report on last week (taken by the web side's takeLaunch) */
    private fun reportFrom(i: Intent?) {
        val week = i?.getStringExtra(Report.EXTRA_WEEK) ?: return
        if (Regex("""\d{4}-W\d{2}""").matches(week)) ShieldPlugin.launch = "/report?week=$week"
    }
}
