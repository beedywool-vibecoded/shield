package casa.mignon.shield.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import casa.mignon.shield.FrictionActivity
import casa.mignon.shield.R
import casa.mignon.shield.State
import casa.mignon.shield.core.Effect
import casa.mignon.shield.core.Engine
import casa.mignon.shield.core.Event
import casa.mignon.shield.core.EventType
import casa.mignon.shield.core.ZoneClock
import casa.mignon.shield.detect.Act
import casa.mignon.shield.detect.Node
import casa.mignon.shield.detect.Platform
import casa.mignon.shield.detect.Rules

/**
 * Shield's only long-lived part: the accessibility service the system keeps bound. Battery first:
 * - It listens only to the apps it needs (setServiceInfo with the config's packages; Settings and the
 *   package installer only while strict mode is on; launchers only while a wait screen is on).
 * - It reacts to events and never polls: [Engine.note] on each event (no tree), a check of the screen
 *   at most every `throttleMs` (one pending Handler callback, never a loop), and one delayed re-check
 *   after an action or when an allowance runs out.
 * - No foreground service, no wakelock, no alarm, no receiver: with the screen off, events stop.
 *   (The screen-time report's one weekly alarm is armed again here: the service is bound again
 *   after a boot, so no boot receiver is needed.)
 */
class ShieldService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private var engine: Engine? = null
    private var overlay: BlockOverlay? = null

    private var pendingPkg: String? = null
    private var evalPosted = false
    private var lastEval = 0L
    private var lastFlush = 0L
    private val evalRun = Runnable { evalPosted = false; runEval() }
    private val checkRun = Runnable { runEval() }
    private val onChange: () -> Unit = { apply() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        State.init(this)
        val rules = Rules.parse(assets.open("rules.json").bufferedReader().use { it.readText() })
        engine = Engine(rules, ZoneClock(), getString(R.string.app_name), State.stats)
        overlay = BlockOverlay(this)
        instance = this
        State.listen(onChange)
        apply()
        // The screen-time report, when on: its weekly alarm, and the day summaries brought up to date once
        casa.mignon.shield.report.Report.arm(this)
        casa.mignon.shield.report.Report.fillSoon(this)
    }

    /** The config, strict mode or the pause changed: tell the engine and listen to what is needed now. */
    private fun apply() {
        val e = engine ?: return
        e.config = State.config
        val st = State.strict
        e.strictOn = st.on
        e.strictSoon = st.schedule != null || st.until > 0
        e.pausedUntil = State.pausedUntil
        e.launchers = launchers()
        e.excluded = setOfNotNull(packageName, defaultDialer())
        val info = serviceInfo ?: return
        // An empty list would mean every app: a name no app has keeps the service idle instead
        info.packageNames = e.packages().ifEmpty { listOf("$packageName.none") }.toTypedArray()
        serviceInfo = info
    }

    private fun defaultDialer(): String? =
        runCatching { getSystemService(android.telecom.TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()

    private val labels = mutableMapOf<String, String>()

    /** The app's name as the launcher shows it (kept: asked once per app while the service runs) */
    private fun labelOf(pkg: String): String = labels.getOrPut(pkg) {
        runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrNull() ?: ""
    }

    private fun launchers(): Set<String> {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return packageManager.queryIntentActivities(home, 0).map { it.activityInfo.packageName }
            .filter { it != packageName && it != "com.android.settings" }.toSet()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Never let a strange screen crash the service: a crash would leave the apps unblocked
        try {
            handleEvent(event ?: return)
        } catch (t: Throwable) {
            // swallowed on purpose
        }
    }

    private fun handleEvent(event: AccessibilityEvent) {
        val e = engine ?: return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return
        // A strict timer or schedule may have started or ended since: read it again (no alarm) when a
        // guarded screen (Settings, the installer) shows; a change also reaches apply() through State
        if (e.strictSoon && e.isGuarded(pkg) && event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) e.strictOn = State.strict.on
        val type = event.eventType
        val scrolled = type == AccessibilityEvent.TYPE_VIEW_SCROLLED
        val height = if (scrolled && e.wantsScroll(pkg)) sourceHeight(event) else 0
        val dy = if (scrolled && Build.VERSION.SDK_INT >= 28) event.scrollDeltaY else 0
        val ev = Event(type, pkg, event.className?.toString(), dy, if (scrolled) event.fromIndex else -1, height)
        val noted = e.note(ev)
        perform(noted.effects)
        if (noted.evaluate) schedule(pkg, immediate = type == EventType.WINDOW_STATE)
    }

    private fun sourceHeight(event: AccessibilityEvent): Int {
        val src = event.source ?: return 0
        val r = android.graphics.Rect()
        src.getBoundsInScreen(r)
        @Suppress("DEPRECATION") if (Build.VERSION.SDK_INT < 33) src.recycle()
        return r.height()
    }

    /** Coalesces bursts: a check now if the last was long enough ago, else one trailing check. */
    private fun schedule(pkg: String, immediate: Boolean) {
        val e = engine ?: return
        pendingPkg = pkg
        val since = SystemClock.uptimeMillis() - lastEval
        val throttle = e.throttleFor(pkg)
        if (immediate || since >= throttle) {
            main.removeCallbacks(evalRun)
            evalPosted = false
            runEval()
        } else if (!evalPosted) {
            evalPosted = true
            main.postDelayed(evalRun, throttle - since)
        }
    }

    private fun runEval() {
        val e = engine ?: return
        val pkg = pendingPkg ?: return
        lastEval = SystemClock.uptimeMillis()
        val scope = NodeScope()
        try {
            val effects = e.evaluate(pkg, { roots(pkg, scope) })
            perform(effects)
        } catch (t: Throwable) {
            // swallowed: the next event checks again
        } finally {
            scope.release()
        }
        flushNowAndThen()
    }

    /** The app's window roots: the active one when it is this app's, and for Snapchat every window of it. */
    private fun roots(pkg: String, scope: NodeScope): List<Node> {
        val out = mutableListOf<Node>()
        val active = rootInActiveWindow
        if (active != null && active.packageName?.toString() == pkg) {
            scope.wrap(active)?.let { out += it }
        } else if (active != null) {
            scope.wrap(active) // released with the rest
        }
        val all = pkg == "com.snapchat.android"
        if (out.isEmpty() || all) {
            for (w in runCatching { windows }.getOrNull().orEmpty()) {
                if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                val r = w.root ?: continue
                val node = scope.wrap(r) ?: continue
                if (r.packageName?.toString() == pkg && out.none { (it as AndroidNode).info == r }) out += node
            }
        }
        return out
    }

    private fun perform(effects: List<Effect>) {
        for (fx in effects) when (fx) {
            is Effect.Leave -> {
                when (val a = fx.act) {
                    Act.Back -> performGlobalAction(GLOBAL_ACTION_BACK)
                    Act.Home -> performGlobalAction(GLOBAL_ACTION_HOME)
                    is Act.Click -> {
                        val ok = (a.node as? AndroidNode)?.info?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                        if (!ok) performGlobalAction(GLOBAL_ACTION_BACK)
                    }
                    is Act.Tap -> tap(a.x, a.y)
                }
                fx.platform?.let { p -> overlay?.show(p.blockedTitle, p.label) }
            }
            is Effect.BlockApp -> {
                performGlobalAction(GLOBAL_ACTION_HOME)
                overlay?.show(blockedTitle(labelOf(fx.pkg)), fx.mode.name)
            }
            is Effect.Friction -> startFriction(fx.pkg, fx.platform)
            is Effect.Check -> {
                // One pending re-check at most, and never a far-away one (that is what events are for)
                main.removeCallbacks(checkRun)
                if (fx.delayMs in 1..6 * 3600_000L) main.postDelayed(checkRun, fx.delayMs)
            }
        }
    }

    private fun tap(x: Int, y: Int) {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 60)).build()
        if (!dispatchGesture(g, null, null)) performGlobalAction(GLOBAL_ACTION_BACK)
    }

    private fun startFriction(pkg: String, p: Platform) {
        val i = Intent(this, FrictionActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            .putExtra(FrictionActivity.EXTRA_PACKAGE, pkg)
            .putExtra(FrictionActivity.EXTRA_PLATFORM, p.key)
        startActivity(i)
    }

    /** Counters go to disk at most every 15 s while the person is in a watched app. */
    private fun flushNowAndThen() {
        val now = SystemClock.uptimeMillis()
        if (now - lastFlush < 15_000) return
        lastFlush = now
        State.flushStats()
    }

    override fun onInterrupt() {
        engine?.interrupt()
        State.flushStats()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        shutdown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    private fun shutdown() {
        main.removeCallbacksAndMessages(null)
        engine?.interrupt()
        State.flushStats()
        State.unlisten(onChange)
        overlay?.remove()
        if (instance === this) instance = null
    }

    /** The block screen for Shield's preview, from the service's own overlay window */
    fun previewBlock(p: Platform): Boolean {
        val o = overlay ?: return false
        o.show(p.blockedTitle, p.label)
        return true
    }

    /**
     * A key tag's screen (strict mode on or off) from the service's overlay: an accessibility overlay
     * covers the status bar, where an activity's application window left a black band above it.
     * Already showing: it plays to its end, never restarts.
     */
    fun say(title: String, line: String, look: BlockOverlay.Look): Boolean {
        val o = overlay ?: return false
        if (!o.showing) o.show(title, line, look)
        return true
    }

    companion object {
        /** "YouTube is blocked"; a long or missing name: "App blocked" (the title stays one or two lines) */
        fun blockedTitle(label: String): String =
            if (label.isBlank() || label.length > 22) "App blocked" else "$label is blocked"

        /** The running service, for the wait screen's pass and the block screen's preview (same process) */
        @Volatile var instance: ShieldService? = null

        fun grantPass(pkg: String) {
            instance?.engine?.grantPass(pkg)
        }
    }
}
