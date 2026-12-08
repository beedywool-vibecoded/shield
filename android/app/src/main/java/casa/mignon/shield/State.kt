package casa.mignon.shield

import android.content.Context
import android.content.SharedPreferences
import casa.mignon.shield.core.Config
import casa.mignon.shield.core.ReportSettings
import casa.mignon.shield.core.Stats
import casa.mignon.shield.core.Strict
import org.json.JSONObject

/**
 * What Shield keeps, in its own SharedPreferences file "shield" (not Capacitor's storage): the web
 * side never writes it directly, so strict mode's rules (PIN, stricter only, key tag) are enforced
 * here, in ShieldPlugin, the receiver and the key activity. One copy per process, shared by the
 * accessibility service and the UI; listeners hear every change (the service updates what it listens to).
 */
object State {
    private const val FILE = "shield"
    private const val CONFIG = "config"
    private const val STRICT = "strict"
    private const val PAUSED = "pausedUntil"
    private const val KEY_TOGGLE = "lastKeyToggle"
    private const val STATS = "stats"
    private const val THEME = "theme"
    private const val REPORT = "report"

    private var prefs: SharedPreferences? = null
    private val listeners = mutableListOf<() -> Unit>()

    lateinit var config: Config
        private set
    private lateinit var strictRaw: Strict
    var pausedUntil = 0L
        private set
    lateinit var stats: Stats
        private set
    /** The screen-time report's settings (report/Report.kt) */
    var report = ReportSettings()
        private set

    /** Until when the PIN typed in the UI lets settings change (memory only: gone when Shield closes) */
    @Volatile var pinSessionUntil = 0L

    @Synchronized
    fun init(c: Context) {
        if (prefs != null) return
        val p = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs = p
        config = Config.parse(p.getString(CONFIG, null))
        strictRaw = Strict.parse(p.getString(STRICT, null))
        pausedUntil = p.getLong(PAUSED, 0)
        stats = Stats.parse(p.getString(STATS, null))
        report = ReportSettings.parse(p.getString(REPORT, null))
    }

    /**
     * Strict mode now ([Strict.settle]): a due emergency unlock, a timer that ran out or a schedule's
     * window that started or ended changes it (and is saved) the first time it is read. Turned on by
     * the schedule: blocking turns on and a pause ends, like the Strict tab's button.
     */
    val strict: Strict
        @Synchronized get() {
            val now = System.currentTimeMillis()
            val s = strictRaw.settle(now, clock.minuteOfWeek(now))
            if (s != strictRaw) {
                if (s.on && !strictRaw.on) {
                    if (!config.enabled) { config = config.copy(enabled = true); save(CONFIG, config.toJson().toString()) }
                    if (pausedUntil > 0) { pausedUntil = 0; prefs?.edit()?.putLong(PAUSED, 0)?.apply() }
                }
                strictRaw = s; save(STRICT, s.toJson().toString()); notifyLater()
            }
            return s
        }

    private val clock = casa.mignon.shield.core.ZoneClock()

    private var notifying = false
    private fun notifyLater() {
        // Called from inside a getter: tell the listeners after it returned
        if (notifying) return
        notifying = true
        android.os.Handler(android.os.Looper.getMainLooper()).post { notifying = false; tell() }
    }

    @Synchronized
    fun setConfig(c: Config) {
        config = c
        save(CONFIG, c.toJson().toString())
        tell()
    }

    @Synchronized
    fun setStrict(s: Strict) {
        strictRaw = s
        save(STRICT, s.toJson().toString())
        tell()
    }

    @Synchronized
    fun setReport(r: ReportSettings) {
        if (r == report) return
        report = r
        save(REPORT, r.toJson().toString())
        tell()
    }

    /** When a key tag last toggled strict mode, in elapsedRealtime ms (KeyToggle's debounce); 0: never */
    var lastKeyToggle: Long
        get() = prefs?.getLong(KEY_TOGGLE, 0) ?: 0
        set(v) { prefs?.edit()?.putLong(KEY_TOGGLE, v)?.apply() }

    @Synchronized
    fun setPaused(until: Long) {
        pausedUntil = until
        prefs?.edit()?.putLong(PAUSED, until)?.apply()
        tell()
    }

    /** Writes the counters if they changed (the service calls it now and then, never per event). */
    fun flushStats() {
        val s = stats
        if (!s.dirty) return
        s.prune()
        save(STATS, s.toJson().toString())
        s.clean()
    }

    var theme: JSONObject?
        get() = prefs?.getString(THEME, null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        set(v) { save(THEME, v?.toString()) }

    private fun save(key: String, value: String?) {
        prefs?.edit()?.putString(key, value)?.apply()
    }

    fun listen(fn: () -> Unit) { synchronized(listeners) { listeners += fn } }
    fun unlisten(fn: () -> Unit) { synchronized(listeners) { listeners -= fn } }
    private fun tell() {
        val copy = synchronized(listeners) { listeners.toList() }
        val main = android.os.Looper.getMainLooper()
        if (android.os.Looper.myLooper() == main) copy.forEach { it() }
        else android.os.Handler(main).post { copy.forEach { it() } }
    }
}
