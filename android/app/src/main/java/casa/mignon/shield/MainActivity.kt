package casa.mignon.shield

import android.os.Bundle
import com.getcapacitor.BridgeActivity

// Shield's UI: Capacitor's WebView around web/dist, with Shield's native plugin registered first.
// Nothing of it runs in the background: the blocking is the accessibility service's.
class MainActivity : BridgeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        registerPlugin(ShieldPlugin::class.java)
        super.onCreate(savedInstanceState)
    }
}
