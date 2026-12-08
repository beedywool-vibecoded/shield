package casa.mignon.shield.core

import casa.mignon.shield.detect.Act
import casa.mignon.shield.detect.Detector
import casa.mignon.shield.detect.FacebookDetector
import casa.mignon.shield.detect.Guard
import casa.mignon.shield.detect.InstagramDetector
import casa.mignon.shield.detect.Node
import casa.mignon.shield.detect.Platform
import casa.mignon.shield.detect.Rules
import casa.mignon.shield.detect.Seen
import casa.mignon.shield.detect.SnapchatDetector
import casa.mignon.shield.detect.TikTokDetector
import casa.mignon.shield.detect.YouTubeDetector
import java.time.Instant
import java.time.ZoneId

/** Accessibility event types the engine cares about (the same values as AccessibilityEvent's). */
object EventType {
    const val WINDOW_STATE = 0x20
    const val CONTENT = 0x800
    const val SCROLLED = 0x1000
}

/** One accessibility event, reduced to what the engine reads (no tree: the tree is fetched only on demand). */
data class Event(
    val type: Int,
    val pkg: String,
    val cls: String? = null,
    val scrollDy: Int = 0,
    val fromIndex: Int = -1,
    val sourceHeight: Int = 0,
)

/** What the service must do. */
sealed class Effect {
    /** Leave the short-video screen; `platform` null: a strict-mode guard (no overlay, no count) */
    data class Leave(val act: Act, val platform: Platform?, val why: String) : Effect()
    /** Show the wait screen before this app opens */
    data class Friction(val pkg: String, val platform: Platform) : Effect()
    /** A mode blocks this whole app: the block screen with the mode's name, then Home */
    data class BlockApp(val pkg: String, val mode: Mode) : Effect()
    /** Check the screen once more after this delay (one pending check at a time) */
    data class Check(val delayMs: Long) : Effect()
}

/** Wall-clock time and the local calendar, injected so tests choose the hour. */
interface Clock {
    fun now(): Long
    fun day(t: Long): String
    /** 0 = Monday 00:00 */
    fun minuteOfWeek(t: Long): Int
}

class ZoneClock(private val zone: () -> ZoneId = { ZoneId.systemDefault() }) : Clock {
    override fun now() = System.currentTimeMillis()
    override fun day(t: Long): String = Instant.ofEpochMilli(t).atZone(zone()).toLocalDate().toString()
    override fun minuteOfWeek(t: Long): Int {
        val z = Instant.ofEpochMilli(t).atZone(zone())
        return (z.dayOfWeek.value - 1) * 1440 + z.hour * 60 + z.minute
    }
}

/**
 * The decisions, event by event, with no Android in sight (JVM tests drive it with fixture trees).
 *
 * Battery: [note] runs on every event and touches no tree: it tracks app opens, the wait screen and
 * scroll deltas, and says whether a check is worth it. [evaluate] reads the screen (targeted id
 * queries, bounded walks for Facebook and TikTok) and is throttled by the service. Minutes are counted
 * from event times: a gap between two sightings counts up to `maxGapMs`, never a timer.
 */
class Engine(
    val rules: Rules,
    private val clock: Clock,
    /** Shield's own name as Settings shows it (the strict-mode guard looks for it) */
    label: String,
    val stats: Stats = Stats(),
) {
    var config = Config()
    var strictOn = false
    /** A strict timer or schedule exists: strict mode may turn on by itself, so Settings stays listened
     *  (the service reads strict mode again when one of its screens shows) */
    var strictSoon = false
    var pausedUntil = 0L
    /** Launcher packages: listened only while a wait screen is on, so going Home counts as leaving */
    var launchers: Set<String> = emptySet()
    /** Apps no mode may block on this phone besides [Modes.NEVER]: the default dialer (launchers are added) */
    var excluded: Set<String> = emptySet()

    private val detectors: Map<Platform, Detector> = mapOf(
        Platform.INSTAGRAM to InstagramDetector(rules.instagram, rules.single),
        Platform.YOUTUBE to YouTubeDetector(rules.youtube),
        Platform.SNAPCHAT to SnapchatDetector(rules.snapchat),
        Platform.TIKTOK to TikTokDetector(rules.tiktok, rules.single),
        Platform.FACEBOOK to FacebookDetector(rules.facebook, rules.single),
    )
    private val guard = Guard(rules.guard, label)
    private val t = rules.timing

    private var lastPkg: String? = null
    private val lastSeen = mutableMapOf<String, Long>()
    private val frictionAt = mutableMapOf<String, Long>()
    private val passUntil = mutableMapOf<String, Long>()
    private var lastAction = Long.MIN_VALUE / 2
    private var lastTab = Long.MIN_VALUE / 2
    private var usageApp: Platform? = null
    private var usageLast = 0L
    private val modeBlockedAt = mutableMapOf<String, Long>()

    private fun neverBlocked() = excluded + launchers

    /** The mode blocking this app now, or null (decided on the package and the time alone). */
    fun modeFor(pkg: String, now: Long = clock.now()): Mode? {
        val c = config
        // Cheap first: most events come from apps no mode lists
        if (c.modes.none { pkg in it.apps } || pkg in excluded || pkg in launchers) return null
        return Modes.blocking(c, pkg, now, clock.minuteOfWeek(now), pausedUntil)
    }

    /** The packages the service should listen to, given the config (setServiceInfo). */
    fun packages(): List<String> {
        val out = linkedSetOf<String>()
        val c = config
        for (p in Platform.entries) {
            val wanted = c.enabled && (c.rule(p).on || p.key in c.friction.apps)
            if (wanted || strictOn) out += rules.packagesOf(p)
        }
        if (c.enabled && c.friction.apps.isNotEmpty()) out += launchers
        if (strictOn || strictSoon) out += rules.guard.packages
        out += Modes.watched(c, neverBlocked())
        return out.toList()
    }

    fun isGuarded(pkg: String) = pkg in rules.guard.packages

    /** The wait screen was passed: this app opens without it for a moment. */
    fun grantPass(pkg: String, now: Long = clock.now()) {
        passUntil[pkg] = now + 15_000
    }

    /** Whether the service should read a scroll event's source size (an allowance is counting swipes). */
    fun wantsScroll(pkg: String): Boolean = rules.platformOf(pkg)?.let { detectors[it]?.wantsScroll } == true

    fun throttleFor(pkg: String): Long = if (rules.platformOf(pkg)?.let { detectors[it]?.walks } == true) t.walkThrottleMs else t.throttleMs

    class Noted(val effects: List<Effect>, val evaluate: Boolean)

    /** Every event: cheap bookkeeping, no tree. */
    fun note(e: Event, now: Long = clock.now()): Noted {
        // A mode blocks the whole app: every window it brings to the front goes Home, no pass. Its
        // other events do nothing (the window that follows is caught again).
        val mode = modeFor(e.pkg, now)
        if (mode != null) {
            if (e.type != EventType.WINDOW_STATE) return Noted(emptyList(), false)
            lastPkg = e.pkg
            closeUsage(now)
            // One block counted per opening, not per window of it
            if (now - (modeBlockedAt[e.pkg] ?: Long.MIN_VALUE / 2) > 3000) stats.blockMode(clock.day(now), mode.id)
            modeBlockedAt[e.pkg] = now
            return Noted(listOf(Effect.BlockApp(e.pkg, mode)), false)
        }
        val p = rules.platformOf(e.pkg)
        val effects = mutableListOf<Effect>()
        val prev = lastPkg
        val prevSeen = lastSeen[e.pkg] ?: 0L
        // Only a window coming to the front (or the home screen showing) says which app is in front:
        // an app left a moment ago keeps sending content and scroll events, and counting those kept it
        // "open", so its next opening (within openGapMs) skipped the wait screen
        if (e.type == EventType.WINDOW_STATE || e.pkg in launchers) lastPkg = e.pkg
        if (lastPkg == e.pkg) lastSeen[e.pkg] = now
        if (p == null) {
            // Another listened package (launcher, Settings): the short-video time stops here
            closeUsage(now)
            return Noted(effects, strictOn && isGuarded(e.pkg) && e.type != EventType.SCROLLED)
        }
        if (usageApp != null && usageApp != p) closeUsage(now)
        val det = detectors.getValue(p)
        if (e.type == EventType.WINDOW_STATE) {
            det.onWindow(now, e.cls)
            val opened = prev != e.pkg || now - prevSeen > t.openGapMs
            if (opened) {
                stats.open(clock.day(now), p)
                if (needsFriction(p, e.pkg, now)) {
                    // Coming back from the wait screen through Recents counts as opening again
                    lastPkg = null
                    frictionAt[e.pkg] = now
                    effects += Effect.Friction(e.pkg, p)
                    return Noted(effects, false)
                }
            }
        }
        if (e.type == EventType.SCROLLED) det.onScroll(now, e.scrollDy, e.sourceHeight, e.fromIndex, e.cls)
        val c = config
        val counting = c.enabled && c.rule(p).on
        return Noted(effects, counting && (e.type != EventType.SCROLLED || det.wantsScroll))
    }

    private fun needsFriction(p: Platform, pkg: String, now: Long): Boolean {
        val c = config
        if (!c.enabled || p.key !in c.friction.apps) return false
        if (now < pausedUntil) return false
        // The app's own window settling behind the wait screen just started: one wait screen, not two
        if (now - (frictionAt[pkg] ?: Long.MIN_VALUE / 2) < 1500) return false
        return now >= (passUntil[pkg] ?: 0L)
    }

    /** Reads the screen and decides. `roots` is called only when needed. */
    fun evaluate(pkg: String, roots: () -> List<Node>, now: Long = clock.now()): List<Effect> {
        if (now - lastAction < t.debounceMs) return listOf(Effect.Check(t.debounceMs - (now - lastAction)))
        if (isGuarded(pkg)) {
            if (!strictOn) return emptyList()
            val root = roots().firstOrNull() ?: return emptyList()
            val v = guard.check(pkg, root)
            if (v.seen != Seen.SHORT || v.act == null) return emptyList()
            lastAction = now
            return listOf(Effect.Leave(v.act, null, v.why), Effect.Check(t.recheckMs))
        }
        val p = rules.platformOf(pkg) ?: return emptyList()
        if (modeFor(pkg, now) != null) return emptyList()
        val c = config
        if (!c.enabled || !c.rule(p).on) { closeUsage(now); return emptyList() }
        val det = detectors.getValue(p)
        val seen = det.detect(roots(), now)
        // "Block everything": a video opened on purpose is left like the feed
        val v = if (seen.seen == Seen.ALLOWED && seen.act != null && p.opens && c.rule(p).all) seen.copy(seen = Seen.SHORT, why = "${seen.why}, everything blocked") else seen
        if (v.seen == Seen.SHORT) countUsage(p, now) else closeUsage(now)
        val day = clock.day(now)
        val b = Policy.blocking(c, p, now, clock.minuteOfWeek(now), pausedUntil, stats.peek(day, p).shortMs)
        if (v.seen != Seen.SHORT) return emptyList()
        return when (b) {
            is Blocking.Off -> emptyList()
            // Still allowed today: one check when the allowance runs out, in case nothing moves
            is Blocking.Allowance -> listOf(Effect.Check(b.leftMs + 50))
            is Blocking.On -> {
                val act = v.act ?: return emptyList()
                val isTab = act is Act.Click || act is Act.Tap
                if (isTab && now - lastTab < t.tabGapMs) return listOf(Effect.Check(t.tabGapMs - (now - lastTab)))
                lastAction = now
                if (isTab) lastTab = now
                closeUsage(now)
                stats.block(day, p)
                listOf(Effect.Leave(act, p, v.why), Effect.Check(t.recheckMs))
            }
        }
    }

    private fun countUsage(p: Platform, now: Long) {
        if (usageApp == p) {
            stats.addShort(clock.day(now), p, (now - usageLast).coerceIn(0, t.maxGapMs))
        } else {
            closeUsage(now)
            usageApp = p
        }
        usageLast = now
    }

    /** The short-video screen is gone (or the app left): the time since the last sighting counts, capped. */
    fun closeUsage(now: Long = clock.now()) {
        val p = usageApp ?: return
        stats.addShort(clock.day(now), p, (now - usageLast).coerceIn(0, t.maxGapMs))
        usageApp = null
    }

    /** The screen went off or the service was interrupted: forget the per-screen state. */
    fun interrupt(now: Long = clock.now()) {
        closeUsage(now)
        detectors.values.forEach { it.reset() }
        lastPkg = null
    }
}
