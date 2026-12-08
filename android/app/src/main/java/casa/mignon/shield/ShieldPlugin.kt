package casa.mignon.shield

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.provider.Settings
import androidx.activity.result.ActivityResult
import androidx.core.content.FileProvider
import casa.mignon.shield.core.Config
import casa.mignon.shield.core.KeyTag
import casa.mignon.shield.core.Keys
import casa.mignon.shield.core.Pin
import casa.mignon.shield.core.Policy
import casa.mignon.shield.core.ZoneClock
import casa.mignon.shield.detect.Platform
import casa.mignon.shield.nfc.KeyRecord
import casa.mignon.shield.nfc.KeyTagOps
import casa.mignon.shield.nfc.ScanError
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.PermissionState
import com.getcapacitor.annotation.ActivityCallback
import com.getcapacitor.annotation.CapacitorPlugin
import com.getcapacitor.annotation.Permission
import com.getcapacitor.annotation.PermissionCallback
import casa.mignon.shield.report.Report
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The web side's bridge (web/src/lib/shield.ts `ShieldPlugin`). It owns the rules of strict mode:
 * while it is on, a change needs the PIN (a 5-minute session, gone when Shield leaves the screen)
 * and may only make Shield stricter (Policy.loosens); only a paired key tag turns it off.
 *
 * Battery: NFC reader mode only while a key scan waits and Shield is in front, like Beacon.
 */
@CapacitorPlugin(
    name = "Shield",
    // The screen-time report's Monday notification (Android 13+ asks; older phones just show it)
    permissions = [Permission(alias = "notifications", strings = [android.Manifest.permission.POST_NOTIFICATIONS])],
)
class ShieldPlugin : Plugin() {
    private var pending: PluginCall? = null
    private var pendingOp: String? = null
    private var pendingName = ""
    private val adapter: NfcAdapter? get() = NfcAdapter.getDefaultAdapter(context)
    private val clock = ZoneClock()

    override fun load() {
        State.init(context)
    }

    // ---- Status ----

    private fun status(): JSObject {
        val s = State.strict
        val now = System.currentTimeMillis()
        val day = clock.day(now)
        val today = JSObject()
        Platform.entries.forEach { p ->
            val c = State.stats.peek(day, p)
            today.put(p.key, JSObject().put("b", c.blocks).put("ms", c.shortMs).put("o", c.opens))
        }
        val keys = JSArray()
        s.keys.forEach { k -> keys.put(JSObject().put("uid", k.uid).put("name", k.name).put("added", k.added)) }
        // The names of the apps modes list (labels only, no icons: cheap)
        val names = JSObject()
        State.config.modes.flatMap { it.apps }.toSet().forEach { pkg -> labelOf(pkg)?.let { names.put(pkg, it) } }
        val modeBlocks = JSObject()
        State.stats.modeBlocks(day).forEach { (id, n) -> modeBlocks.put(id, n) }
        val a = adapter
        return JSObject()
            .put("config", JSObject(State.config.toJson().toString()))
            .put("strict", JSObject()
                .put("on", s.on)
                .put("since", s.since)
                .put("pinSet", s.pin != null)
                .put("keys", keys)
                .put("emergencyAt", s.emergencyAt)
                .put("waitUntil", s.waitUntil)
                .put("unlocked", now < State.pinSessionUntil)
                .put("until", s.until)
                .put("schedule", s.schedule?.let { JSObject().put("from", it.from).put("to", it.to).put("days", JSArray(it.days.sorted())) } ?: JSObject.NULL)
                .put("lockedUntil", s.lockedUntil(now, clock.minuteOfWeek(now))))
            .put("pausedUntil", State.pausedUntil)
            .put("now", now)
            .put("service", Control.serviceEnabled(context))
            .put("admin", adminActive())
            .put("nfc", JSObject().put("supported", a != null).put("enabled", a?.isEnabled == true))
            .put("today", today)
            .put("appNames", names)
            .put("modeBlocks", modeBlocks)
            .put("report", reportStatus())
    }

    private fun reportStatus(): JSObject {
        val r = State.report
        return JSObject()
            .put("on", r.on)
            .put("minute", r.minute)
            .put("access", Report.hasAccess(context))
            .put("notify", Report.notificationsOn(context))
            .put("unseen", Report.unseenWeek(context) ?: "")
    }

    private fun labelOf(pkg: String): String? = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull()

    @PluginMethod
    fun status(call: PluginCall) = call.resolve(status())

    /** Where a key tag sent Shield, once: `{ tab, missing }` or `{}` (read at start and on every resume) */
    @PluginMethod
    fun takeLaunch(call: PluginCall) {
        val l = launch
        launch = null
        val out = JSObject()
        if (l != null && l.startsWith("/")) {
            // The Monday notification: the report on last week
            out.put("path", l)
        } else if (l != null) {
            out.put("tab", l.substringBefore(':'))
            out.put("missing", l.substringAfter(':', ""))
        }
        call.resolve(out)
    }

    @PluginMethod
    fun stats(call: PluginCall) {
        call.resolve(JSObject().put("days", JSObject(State.stats.toJson().toString())).put("today", clock.day(System.currentTimeMillis())))
    }

    // ---- Settings ----

    /** In strict mode: the PIN session must be open. Rejects and returns false otherwise. */
    private fun unlocked(call: PluginCall): Boolean {
        if (!State.strict.on) return true
        if (System.currentTimeMillis() < State.pinSessionUntil) return true
        call.reject("Enter your PIN.", "pin")
        return false
    }

    @PluginMethod
    fun setConfig(call: PluginCall) {
        val next = try { Config.parse(JSONObject(call.getObject("config")?.toString() ?: "{}")) } catch (e: Exception) { return call.reject("Bad request.", "io") }
        if (!unlocked(call)) return
        if (State.strict.on) Policy.loosens(State.config, next)?.let { return call.reject(it, "strict") }
        State.setConfig(next)
        call.resolve(status())
    }

    @PluginMethod
    fun pause(call: PluginCall) {
        if (State.strict.on) return call.reject(context.getString(R.string.strict_no_pause), "strict")
        val minutes = (call.getInt("minutes") ?: 5).coerceIn(1, 15)
        State.setPaused(System.currentTimeMillis() + minutes * 60_000L)
        call.resolve(status())
    }

    @PluginMethod
    fun resume(call: PluginCall) {
        State.setPaused(0)
        call.resolve(status())
    }

    // ---- The screen-time report (report/Report.kt) ----

    /** `{ on?, minute? }`: turning it on arms the weekly alarm, off cancels it. */
    @PluginMethod
    fun setReport(call: PluginCall) {
        val cur = State.report
        val on = call.getBoolean("on") ?: cur.on
        val minute = (call.getInt("minute") ?: cur.minute).coerceIn(0, 1439)
        // Turned on mid-week: last week counts as told, the first notification is next Monday's
        val told = if (on && !cur.on) Report.lastWeek() else cur.notifiedWeek
        State.setReport(cur.copy(on = on, minute = minute, notifiedWeek = told))
        Report.arm(context)
        if (on && !cur.on) Report.fillSoon(context)
        call.resolve(status())
    }

    @PluginMethod
    fun openUsageAccess(call: PluginCall) {
        // Straight to Shield's own switch where the phone allows it (Android 10+), else the list
        val own = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}"))
        try {
            startOutside(own)
        } catch (e: Exception) {
            startOutside(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        call.resolve()
    }

    /** Asks for the notification permission (Android 13+), or opens Shield's notification settings once refused. */
    @PluginMethod
    fun allowNotifications(call: PluginCall) {
        if (Report.notificationsOn(context)) return call.resolve(JSObject().put("granted", true))
        if (Build.VERSION.SDK_INT >= 33 && getPermissionState("notifications") != PermissionState.DENIED) {
            return requestPermissionForAlias("notifications", call, "onNotifications")
        }
        startOutside(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        call.resolve(JSObject().put("granted", false))
    }

    @PermissionCallback
    private fun onNotifications(call: PluginCall) {
        call.resolve(JSObject().put("granted", Report.notificationsOn(context)))
    }

    /**
     * The kept day summaries and today's, with the apps' names: `{ days, today, since, labels, access }`.
     * Fills the missing days first, on a worker thread.
     */
    @PluginMethod
    fun report(call: PluginCall) {
        Thread {
            try {
                val (store, today) = Report.fill(context)
                val days = JSObject()
                store.days.forEach { (k, v) -> days.put(k, JSONObject(v.toJson().toString())) }
                today?.let { days.put(it.day, JSONObject(it.toJson().toString())) }
                val labels = JSObject()
                (store.days.values + listOfNotNull(today)).flatMap { it.apps.keys }.toSet().forEach { pkg ->
                    labels.put(pkg, labelOf(pkg) ?: pkg.substringAfterLast('.'))
                }
                call.resolve(
                    JSObject()
                        .put("days", days)
                        .put("today", java.time.LocalDate.now().toString())
                        .put("since", store.since ?: "")
                        .put("labels", labels)
                        .put("access", Report.hasAccess(context)),
                )
            } catch (e: Exception) {
                call.reject("The screen time could not be read.", "io")
            }
        }.start()
    }

    /** The icons of the apps the report shows (96 px PNG data URLs), read when it opens; nothing kept. */
    @PluginMethod
    fun reportIcons(call: PluginCall) {
        val pkgs = call.getArray("pkgs")?.toList<String>().orEmpty().take(40)
        Thread {
            val pm = context.packageManager
            val icons = JSObject()
            pkgs.forEach { pkg -> runCatching { icons.put(pkg, iconUrl(pm.getApplicationIcon(pkg))) } }
            call.resolve(JSObject().put("icons", icons))
        }.start()
    }

    /** A week's report was opened: Home's "Last week" card goes, and so does its notification. */
    @PluginMethod
    fun reportSeen(call: PluginCall) {
        val week = call.getString("week").orEmpty()
        val r = State.report
        if (Regex("""\d{4}-W\d{2}""").matches(week) && week > (r.seenWeek ?: "")) {
            State.setReport(r.copy(seenWeek = week))
            Report.cancelNotification(context)
            Report.arm(context)
        }
        call.resolve(status())
    }

    /** The report's image (a PNG, base64): `action` "copy" puts it on the clipboard, "share" opens the share sheet. */
    @PluginMethod
    fun shareImage(call: PluginCall) {
        val data = call.getString("data")?.substringAfter("base64,") ?: return call.reject("No image.", "io")
        val action = call.getString("action") ?: "share"
        try {
            val dir = File(context.cacheDir, "report").apply { mkdirs() }
            val file = File(dir, "shield-week.png")
            file.writeBytes(android.util.Base64.decode(data, android.util.Base64.DEFAULT))
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val label = context.getString(R.string.report_image)
            if (action == "copy") {
                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                cm.setPrimaryClip(android.content.ClipData.newUri(context.contentResolver, label, uri))
            } else {
                val send = Intent(Intent.ACTION_SEND)
                    .setType("image/png")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                send.clipData = android.content.ClipData.newRawUri(label, uri)
                activity.startActivity(Intent.createChooser(send, null))
            }
            call.resolve()
        } catch (e: Exception) {
            call.reject("The image could not be shared.", "io")
        }
    }

    // ---- The apps a mode may block (only while the picker is open) ----

    /**
     * The phone's launchable apps, without those Shield never blocks: `{ apps: [{ pkg, label, icon }] }`,
     * the icon a 96 px PNG data URL. On a worker thread; nothing kept afterwards.
     */
    @PluginMethod
    fun apps(call: PluginCall) {
        Thread {
            try {
                val pm = context.packageManager
                val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                val never = pm.queryIntentActivities(home, 0).map { it.activityInfo.packageName }.toMutableSet()
                runCatching { context.getSystemService(android.telecom.TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()?.let { never += it }
                val seen = mutableSetOf<String>()
                val out = mutableListOf<Pair<String, JSObject>>()
                for (ri in pm.queryIntentActivities(launcher, 0)) {
                    val pkg = ri.activityInfo.packageName
                    if (!seen.add(pkg) || casa.mignon.shield.core.Modes.neverBlocked(pkg, never)) continue
                    val label = ri.loadLabel(pm).toString().ifBlank { pkg }
                    out += label to JSObject().put("pkg", pkg).put("label", label).put("icon", iconUrl(ri.loadIcon(pm)))
                }
                val list = JSArray()
                out.sortedBy { it.first.lowercase() }.forEach { list.put(it.second) }
                call.resolve(JSObject().put("apps", list))
            } catch (e: Exception) {
                call.reject("The apps could not be read.", "io")
            }
        }.start()
    }

    private fun iconUrl(d: android.graphics.drawable.Drawable?): String {
        d ?: return ""
        val size = 96
        val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        d.setBounds(0, 0, size, size)
        d.draw(canvas)
        val bytes = java.io.ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        bmp.recycle()
        return "data:image/png;base64," + android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
    }

    // ---- PIN and strict mode ----

    @PluginMethod
    fun unlockPin(call: PluginCall) {
        val pin = call.getString("pin").orEmpty()
        val s = State.strict
        val rec = s.pin ?: return call.reject("No PIN yet.", "io")
        val now = System.currentTimeMillis()
        if (now < s.waitUntil) return call.reject("Too many tries. Wait a moment.", "wait")
        if (!Pin.verify(pin, rec)) {
            State.setStrict(Pin.afterFailure(s, now))
            return call.reject("Wrong PIN.", "wrong")
        }
        if (s.fails != 0) State.setStrict(s.copy(fails = 0, waitUntil = 0))
        State.pinSessionUntil = now + SESSION_MS
        call.resolve(status())
    }

    @PluginMethod
    fun setPin(call: PluginCall) {
        val pin = call.getString("pin").orEmpty()
        if (!Pin.valid(pin)) return call.reject("The PIN must be 4 to 8 digits.", "io")
        if (!unlocked(call)) return
        State.setStrict(State.strict.copy(pin = Pin.make(pin), fails = 0, waitUntil = 0))
        call.resolve(status())
    }

    @PluginMethod
    fun strictOn(call: PluginCall) {
        val s = State.strict
        if (s.on) return call.resolve(status())
        when {
            s.pin == null -> return call.reject("Set a PIN first.", "not_ready")
            s.keys.isEmpty() -> return call.reject("Pair a key tag first.", "not_ready")
            !Control.serviceEnabled(context) -> return call.reject("Turn on Shield in Accessibility first.", "not_ready")
        }
        if (!State.config.enabled) State.setConfig(State.config.copy(enabled = true))
        if (State.pausedUntil > 0) State.setPaused(0)
        State.setStrict(s.copy(on = true, since = System.currentTimeMillis(), emergencyAt = 0))
        State.pinSessionUntil = 0
        call.resolve(status())
    }

    /** What strict mode needs before a timer or a schedule may turn it on, or null */
    private fun strictMissing(s: casa.mignon.shield.core.Strict): String? = when {
        s.pin == null -> "Set a PIN first."
        !Control.serviceEnabled(context) -> "Turn on Shield in Accessibility first."
        else -> null
    }

    /**
     * Strict mode for `minutes` (1 to a week), locked until the end; while a timer runs, only longer.
     * Turning on also turns blocking on and ends a pause, like the button.
     */
    @PluginMethod
    fun strictTimer(call: PluginCall) {
        val minutes = call.getInt("minutes") ?: 0
        val ms = minutes * 60_000L
        if (minutes < 1 || ms > casa.mignon.shield.core.Strict.MAX_TIMER_MS) return call.reject("Pick a time up to a week.", "bad_input")
        val s = State.strict
        strictMissing(s)?.let { return call.reject(it, "not_ready") }
        val now = System.currentTimeMillis()
        if (!s.on) {
            if (!State.config.enabled) State.setConfig(State.config.copy(enabled = true))
            if (State.pausedUntil > 0) State.setPaused(0)
            State.pinSessionUntil = 0
        }
        State.setStrict(s.withTimer(now, ms))
        call.resolve(status())
    }

    /** The weekly window strict mode is on in (`schedule` null: none). While strict mode is on, only longer (and the PIN). */
    @PluginMethod
    fun strictSchedule(call: PluginCall) {
        val o = call.getObject("schedule")
        val next = if (o == null) null else (casa.mignon.shield.core.Strict.parseSchedule(JSONObject(o.toString()))
            ?: return call.reject("Pick the days and two different times.", "bad_input"))
        val s = State.strict
        if (next != null) strictMissing(s)?.let { return call.reject(it, "not_ready") }
        if (!unlocked(call)) return
        s.scheduleChange(next)?.let { return call.reject(it, "strict") }
        State.setStrict(s.copy(schedule = next, skipped = false))
        // Read again: a window that is on now turns strict mode on at once
        State.strict
        call.resolve(status())
    }

    @PluginMethod
    fun emergency(call: PluginCall) {
        val s = State.strict
        val request = call.getBoolean("request", true) == true
        State.setStrict(if (request) s.requestEmergency(System.currentTimeMillis()) else s.cancelEmergency())
        call.resolve(status())
    }

    @PluginMethod
    fun removeKey(call: PluginCall) {
        val s = State.strict
        if (s.on) return call.reject(context.getString(R.string.strict_keys_locked), "strict")
        val uid = call.getString("uid").orEmpty()
        State.setStrict(s.copy(keys = s.keys.filter { it.uid != uid }))
        call.resolve(status())
    }

    // ---- Key tags (NFC reader mode while a scan waits) ----

    /** `op`: "pair" writes a new key on the tag; "unlock" checks a paired key and turns strict mode off. */
    @PluginMethod
    fun scan(call: PluginCall) {
        val a = adapter ?: return call.reject("This phone has no NFC.", "no_nfc")
        if (!a.isEnabled) return call.reject("NFC is off.", "nfc_off")
        val op = call.getString("op")
        if (op != "pair" && op != "unlock") return call.reject("Bad request.", "io")
        if (op == "pair" && State.strict.on) return call.reject(context.getString(R.string.strict_keys_locked), "strict")
        pending?.reject("Cancelled.", "cancelled")
        pending = call
        pendingOp = op
        pendingName = call.getString("name").orEmpty().trim().take(40)
        activity.runOnUiThread { enableReader() }
    }

    @PluginMethod
    fun cancel(call: PluginCall) {
        stopReader()
        pending?.reject("Cancelled.", "cancelled")
        pending = null
        pendingOp = null
        call.resolve()
    }

    private fun enableReader() {
        val a = adapter ?: return
        if (pending == null) return
        val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V
        a.enableReaderMode(activity, { tag -> onTag(tag) }, flags, null)
    }

    private fun stopReader() {
        activity?.runOnUiThread { runCatching { adapter?.disableReaderMode(activity) } }
    }

    // On the reader's binder thread
    private fun onTag(tag: Tag) {
        val call = pending ?: return
        val op = pendingOp ?: return
        try {
            val uid = KeyTagOps.uid(tag)
            val result = JSObject()
            if (op == "pair") {
                val s = State.strict
                if (s.keys.any { Keys.normUid(it.uid) == Keys.normUid(uid) }) throw ScanError("wrong_tag", "This tag is already a key.")
                val secret = Keys.newSecret()
                KeyTagOps.write(tag, KeyRecord.message(secret))
                // Read it back: a key that doesn't read is no key
                if (!KeyRecord.secretOf(KeyTagOps.read(tag)).contentEquals(secret)) throw ScanError("lost", "The tag moved away. Hold it still and try again.")
                val n = pendingName.ifEmpty { "Key ${s.keys.size + 1}" }
                val key = KeyTag(uid, n, Keys.hash(uid, secret), System.currentTimeMillis())
                State.setStrict(State.strict.let { it.copy(keys = it.keys + key) })
                result.put("key", JSObject().put("uid", key.uid).put("name", key.name).put("added", key.added))
            } else {
                when (Control.unlockWithKey(context, uid, KeyRecord.secretOf(KeyTagOps.read(tag)))) {
                    Control.Unlock.NOT_A_KEY -> throw ScanError("wrong_tag", "This tag isn't one of your keys.")
                    Control.Unlock.LOCKED -> throw ScanError("locked", Control.lockedLine() + ".")
                    Control.Unlock.DONE -> {}
                }
            }
            pending = null
            pendingOp = null
            stopReader()
            result.put("status", status())
            call.resolve(result)
        } catch (e: ScanError) {
            // A wrong tag or one pulled away early: keep waiting and say why
            if (e.code == "wrong_tag" || e.code == "lost") {
                notifyListeners("scanNote", JSObject().put("message", e.message))
                return
            }
            pending = null
            pendingOp = null
            stopReader()
            call.reject(e.message, e.code)
        } catch (e: Exception) {
            notifyListeners("scanNote", JSObject().put("message", "The tag moved away. Hold it still and try again."))
        }
    }

    override fun handleOnResume() {
        super.handleOnResume()
        if (pending != null) enableReader()
    }

    override fun handleOnPause() {
        super.handleOnPause()
        runCatching { adapter?.disableReaderMode(activity) }
        // The PIN's session ends when Shield leaves the screen
        State.pinSessionUntil = 0
    }

    // ---- Phone access ----

    private fun adminComponent() = ComponentName(context, AdminReceiver::class.java)
    private fun adminActive() = context.getSystemService(DevicePolicyManager::class.java).isAdminActive(adminComponent())

    @PluginMethod
    fun openAccessibility(call: PluginCall) {
        startOutside(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        call.resolve()
    }

    @PluginMethod
    fun requestAdmin(call: PluginCall) {
        val i = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent())
            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, context.getString(R.string.admin_explanation))
        activity.startActivity(i)
        call.resolve()
    }

    @PluginMethod
    fun openNfcSettings(call: PluginCall) {
        startOutside(Intent(Settings.ACTION_NFC_SETTINGS))
        call.resolve()
    }

    /**
     * The kit's color roles of the current seed, light and dark (web/src/lib/themeSync.ts), and the
     * person's mode, for the native block screen and wait screen (Theme.kt), drawn in whatever mode the
     * phone is in at the time.
     */
    @PluginMethod
    fun setTheme(call: PluginCall) {
        val saved = State.theme ?: JSONObject()
        saved.put("mode", call.getString("mode") ?: "system")
        for (k in listOf("light", "dark")) call.getObject(k)?.let { saved.put(k, JSONObject(it.toString())) }
        State.theme = saved
        call.resolve()
    }

    // ---- The block screen's preview ----

    private var previewOverlay: casa.mignon.shield.service.BlockOverlay? = null

    /**
     * Shows the block screen over Shield (Settings → Block screen), the real one: from the service's
     * overlay when accessibility is on, else from an application window of Shield's own activity.
     */
    @PluginMethod
    fun showBlockScreen(call: PluginCall) {
        val p = Platform.of(call.getString("app") ?: "") ?: Platform.YOUTUBE
        val act = activity ?: return call.reject("Shield isn't open.", "not_ready")
        act.runOnUiThread {
            if (casa.mignon.shield.service.ShieldService.instance?.previewBlock(p) != true) {
                val o = previewOverlay ?: casa.mignon.shield.service.BlockOverlay(act, android.view.WindowManager.LayoutParams.TYPE_APPLICATION)
                    .also { previewOverlay = it }
                o.show(p.blockedTitle, p.label)
            }
            call.resolve()
        }
    }

    /** A mode switched on or off in Shield: its full screen ([ModeScreen]), over Shield's own window without the service */
    @PluginMethod
    fun modeScreen(call: PluginCall) {
        val name = call.getString("name") ?: return call.reject("No mode.", "bad_input")
        val on = call.getBoolean("on") ?: false
        val icon = call.getString("icon")
        val apps = call.getInt("apps") ?: 0
        val act = activity ?: return call.reject("Shield isn't open.", "not_ready")
        act.runOnUiThread {
            if (!ModeScreen.show(name, on, icon, apps)) {
                val o = previewOverlay ?: casa.mignon.shield.service.BlockOverlay(act, android.view.WindowManager.LayoutParams.TYPE_APPLICATION)
                    .also { previewOverlay = it }
                o.show(ModeScreen.title(name, on), ModeScreen.line(on, apps), ModeScreen.look(on, icon))
            }
            call.resolve()
        }
    }

    override fun handleOnDestroy() {
        previewOverlay?.remove()
        previewOverlay = null
        super.handleOnDestroy()
    }

    // ---- Files, links, updates (as Beacon) ----

    @PluginMethod
    fun saveFile(call: PluginCall) {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json")
            .putExtra(Intent.EXTRA_TITLE, call.getString("name") ?: "shield.json")
        startActivityForResult(call, intent, "onSaved")
    }

    @ActivityCallback
    private fun onSaved(call: PluginCall?, result: ActivityResult) {
        call ?: return
        val uri = result.data?.data ?: return call.resolve(JSObject().put("saved", false))
        try {
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write((call.getString("text") ?: "").toByteArray()) }
            call.resolve(JSObject().put("saved", true))
        } catch (e: Exception) {
            call.reject("The backup was not saved.", "io")
        }
    }

    @PluginMethod
    fun openFile(call: PluginCall) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain", "application/octet-stream"))
        startActivityForResult(call, intent, "onOpened")
    }

    @ActivityCallback
    private fun onOpened(call: PluginCall?, result: ActivityResult) {
        call ?: return
        val uri = result.data?.data ?: return call.resolve(JSObject().put("text", JSONObject.NULL))
        try {
            val text = context.contentResolver.openInputStream(uri)?.use { s ->
                val bytes = s.readNBytesCompat(1024 * 1024 + 1)
                if (bytes.size > 1024 * 1024) throw IllegalStateException("too big")
                String(bytes)
            }
            call.resolve(JSObject().put("text", text ?: JSONObject.NULL))
        } catch (e: Exception) {
            call.reject("This file could not be read.", "io")
        }
    }

    @PluginMethod
    fun openUrl(call: PluginCall) {
        val url = call.getString("url") ?: return call.reject("No link.", "io")
        if (!url.startsWith("https://")) return call.reject("Only https links open here.", "io")
        startOutside(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        call.resolve()
    }

    /** Downloads the release's APK into the cache and opens Android's installer. Only https from GitHub. */
    @PluginMethod
    fun installApk(call: PluginCall) {
        val url = call.getString("url") ?: return call.reject("No file.", "io")
        val host = runCatching { URL(url).host }.getOrNull().orEmpty()
        if (!url.startsWith("https://") || !(host == "github.com" || host.endsWith(".githubusercontent.com"))) {
            return call.reject("Updates only come from GitHub.", "io")
        }
        // No canRequestPackageInstalls() check first: Android's installer handles that itself (it asks
        // once, or every time with the newer "Ask always" choice, which reports false here). Sending
        // people to the unknown-sources settings instead left them on a page with nothing to do.
        Thread {
            try {
                val dir = File(context.cacheDir, "updates").apply { mkdirs() }
                val file = File(dir, "shield.apk")
                fun open(u: String) = (URL(u).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 30_000
                }
                var conn = open(url)
                // GitHub sends release files through a redirect to its file host: each hop is checked
                var hops = 0
                while (conn.responseCode in 300..399 && hops < 5) {
                    val next = conn.getHeaderField("Location") ?: break
                    val nextHost = runCatching { URL(next).host }.getOrNull().orEmpty()
                    if (!next.startsWith("https://") || !(nextHost == "github.com" || nextHost.endsWith(".githubusercontent.com"))) {
                        throw IllegalStateException("redirect")
                    }
                    conn.disconnect()
                    conn = open(next)
                    hops++
                }
                if (conn.responseCode != 200) throw IllegalStateException("HTTP ${conn.responseCode}")
                conn.inputStream.use { input -> file.outputStream().use { input.copyTo(it) } }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val install = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                activity.runOnUiThread { context.startActivity(install) }
                call.resolve()
            } catch (e: Exception) {
                call.reject("The update could not be downloaded.", "io")
            }
        }.start()
    }

    private fun startOutside(intent: Intent) {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    companion object {
        const val SESSION_MS = 5 * 60_000L
        /** Where KeyActivity sent Shield ("strict:pin": the Strict tab, a PIN missing), taken once by the web side */
        @Volatile var launch: String? = null
    }
}

private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (out.size() < limit) {
        val n = read(buf, 0, minOf(buf.size, limit - out.size()))
        if (n < 0) break
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}
