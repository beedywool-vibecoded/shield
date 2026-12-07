package casa.mignon.shield.report

import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.util.AtomicFile
import casa.mignon.shield.MainActivity
import casa.mignon.shield.R
import casa.mignon.shield.State
import casa.mignon.shield.core.UEvent
import casa.mignon.shield.core.UType
import casa.mignon.shield.core.Usage
import casa.mignon.shield.core.UsageStore
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The screen-time report's Android side: usage access, the day summaries Shield keeps (Android keeps
 * its usage events about a week), the one weekly alarm and the Monday notification.
 *
 * Battery: nothing runs in the background but [ReportReceiver], once a week (an inexact RTC alarm,
 * armed only while the report is on). Summaries are filled lazily, off the main thread: when the
 * report opens, when the weekly alarm rings, once when the accessibility service connects. Only days
 * not kept yet are read from Android (a finished day never changes); today is read each time.
 */
object Report {
    private const val FILE = "usage-days.json"
    private const val CHANNEL = "weekly_report"
    private const val NOTIFICATION_ID = 49
    const val EXTRA_WEEK = "casa.mignon.shield.extra.REPORT_WEEK"
    /** Read before the first day: the night before it, for the awake span */
    private const val LEAD_MS = 12 * 3_600_000L
    /** How far back Android is asked the first time (it keeps about a week) */
    private const val FIRST_DAYS = 10L

    private val zone: ZoneId get() = ZoneId.systemDefault()
    private var store: UsageStore? = null

    fun hasAccess(c: Context): Boolean {
        val ops = c.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        } else {
            @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun notificationsOn(c: Context): Boolean =
        c.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true

    // ---- The day summaries ----

    private fun file(c: Context) = AtomicFile(File(c.filesDir, FILE))

    private fun load(c: Context): UsageStore = store ?: UsageStore.parse(
        runCatching { String(file(c).readFully()) }.getOrNull(),
    ).also { store = it }

    private fun save(c: Context, s: UsageStore) {
        val f = file(c)
        val out = f.startWrite()
        try {
            out.write(s.toJson().toString().toByteArray())
            f.finishWrite(out)
        } catch (e: Exception) {
            f.failWrite(out)
        }
    }

    /**
     * Brings the kept days up to yesterday and returns them with today's. Blocking (a worker thread):
     * the first time it reads about 10 days of events, then usually a day and a half.
     */
    @Synchronized
    fun fill(c: Context): Pair<UsageStore, casa.mignon.shield.core.DaySummary?> {
        val s = load(c)
        if (!hasAccess(c)) return s to null
        val now = System.currentTimeMillis()
        val z = zone
        val today = LocalDate.now(z)
        val excluded = excluded(c)
        val first = s.since?.let { LocalDate.parse(it) } ?: today.minusDays(FIRST_DAYS)
        val oldest = maxOf(first, today.minusDays(UsageStore.KEEP_DAYS.toLong()))
        val missing = generateSequence(oldest) { it.plusDays(1) }.takeWhile { it < today }
            .filter { it.toString() !in s.days }.toList()
        val start = (missing.firstOrNull() ?: today)
        val from = start.atStartOfDay(z).toInstant().toEpochMilli() - LEAD_MS
        val events = read(c, from, now)
        val firstT = events.firstOrNull()?.t ?: now
        val firstDay = Instant.ofEpochMilli(firstT).atZone(z).toLocalDate()
        if (s.since == null) {
            // The first day Android still has whole: earlier days are unknown, not empty
            s.since = firstDay.plusDays(1).toString()
        } else if (firstT > from + LEAD_MS && firstDay.toString() > s.since!!) {
            // Nothing before the first event: Android no longer has those days (Shield wasn't run for
            // a while). They stay unknown and aren't asked for again.
            s.since = firstDay.toString()
        }
        val known = LocalDate.parse(s.since)
        val toDo = missing.filter { !it.isBefore(known) }
        val all = Usage.summarize(events, from, now, toDo + today, z, excluded)
        all.dropLast(1).forEach { s.days[it.day] = it }
        s.prune(today)
        save(c, s)
        return s to all.last()
    }

    /** Fills in the background once (the service's start): the report then opens on fresh days. */
    fun fillSoon(c: Context) {
        if (!State.report.on) return
        val app = c.applicationContext
        Thread { runCatching { fill(app) } }.start()
    }

    /** The launchers and System UI: Digital Wellbeing doesn't count them either */
    private fun excluded(c: Context): Set<String> {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return c.packageManager.queryIntentActivities(home, 0).map { it.activityInfo.packageName }.toSet() +
            "com.android.systemui"
    }

    private fun read(c: Context, from: Long, to: Long): List<UEvent> {
        val usm = c.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val q = usm.queryEvents(from, to) ?: return emptyList()
        val out = ArrayList<UEvent>(4096)
        val e = UsageEvents.Event()
        while (q.hasNextEvent()) {
            q.getNextEvent(e)
            val type = when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> UType.RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED -> UType.PAUSED
                STOPPED -> UType.STOPPED
                SCREEN_ON -> UType.SCREEN_ON
                SCREEN_OFF -> UType.SCREEN_OFF
                SHUTDOWN -> UType.SHUTDOWN
                else -> null
            } ?: continue
            out += UEvent(e.timeStamp, type, e.packageName ?: "", e.className ?: "")
        }
        return out
    }

    // UsageEvents.Event constants newer than minSdk 26 (the values never change)
    private const val STOPPED = 23
    private const val SCREEN_ON = 15
    private const val SCREEN_OFF = 16
    private const val SHUTDOWN = 26

    /** Last week's key while its report wasn't opened (Home's "Last week" card), or null */
    fun unseenWeek(c: Context): String? {
        val r = State.report
        if (!r.on || !hasAccess(c)) return null
        val monday = Usage.monday(LocalDate.now(zone)).minusDays(7)
        val week = Usage.weekKey(monday)
        if (r.seenWeek == week) return null
        // Shield knew none of last week (the report turned on this week, and Android had dropped it)
        val since = synchronized(this) { load(c).since }
        return if (since == null || since <= monday.plusDays(6).toString()) week else null
    }

    /** Last week's key now (turning the report on counts it as told: the first notification is next Monday's) */
    fun lastWeek(): String = Usage.weekKey(Usage.monday(LocalDate.now(zone)).minusDays(7))

    fun cancelNotification(c: Context) {
        c.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }

    // ---- The weekly alarm ----

    private fun alarmIntent(c: Context): PendingIntent = PendingIntent.getBroadcast(
        c, 0, Intent(c, ReportReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * Arms the one weekly alarm (or cancels it when the report is off). Inexact, RTC (not a wakeup:
     * it rings when the phone is next awake), no exact-alarm permission. Called when Shield opens, when
     * the service connects (after a boot: no boot receiver), on every settings change and by the receiver.
     */
    fun arm(c: Context) {
        State.init(c)
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val r = State.report
        val pi = alarmIntent(c)
        if (!r.on) return am.cancel(pi)
        val at = Usage.nextAlarm(ZonedDateTime.now(zone), r.minute, r.notifiedWeek, r.seenWeek)
        am.setAndAllowWhileIdle(AlarmManager.RTC, at, pi)
    }

    /** The receiver's work: last week's line in a notification, once. Blocking (a worker thread). */
    fun notifyLastWeek(c: Context) {
        val r = State.report
        if (!r.on) return
        val monday = Usage.monday(LocalDate.now(zone)).minusDays(7)
        val week = Usage.weekKey(monday)
        if (r.notifiedWeek == week || r.seenWeek == week) return
        val (store, _) = fill(c)
        // Marked told even with nothing to say: the alarm doesn't keep catching up on it
        State.setReport(State.report.copy(notifiedWeek = week))
        val line = Usage.weekLine(store.days, monday) ?: return
        if (!notificationsOn(c)) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, c.getString(R.string.report_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val open = Intent(c, MainActivity::class.java)
            .putExtra(EXTRA_WEEK, week)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(c, 1, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = android.app.Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_shield_glyph)
            .setContentTitle(c.getString(R.string.report_title))
            .setContentText(line)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIFICATION_ID, n) }
    }
}
