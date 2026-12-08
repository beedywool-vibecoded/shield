package casa.mignon.shield.core

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** A paired key tag: its UID and the hash of the secret written on it (the secret itself is only on the tag). */
data class KeyTag(val uid: String, val name: String, val hash: String, val added: Long)

data class PinRecord(val salt: String, val hash: String, val iterations: Int)

/**
 * Strict mode: hard to bypass on purpose.
 * - Only a paired key tag turns it off (UID AND secret, compared in constant time), or the
 *   emergency unlock 24 h after it was asked for (cancellable).
 * - While it is on, settings need the PIN and may only get stricter (Policy.loosens), Shield can't
 *   be switched off or paused, and Beacon's "turn off" is refused.
 * - A timer ("strict for 2 h", [until]) or a weekly [schedule] turns it on by itself and off at its
 *   end ([auto]). While one runs it is locked: no key tag ends it, only its end or the emergency
 *   unlock (which also skips the rest of the schedule's window, [skipped]). Both may only get longer
 *   while strict mode is on. No alarm: [settle] compares the time whenever strict mode is read.
 */
data class Strict(
    val on: Boolean = false,
    val since: Long = 0,
    val pin: PinRecord? = null,
    val keys: List<KeyTag> = emptyList(),
    /** When the emergency unlock opens (0: not asked) */
    val emergencyAt: Long = 0,
    /** Wrong PINs in a row, and the wait they started */
    val fails: Int = 0,
    val waitUntil: Long = 0,
    /** The timer's end (0: none): locked on until then */
    val until: Long = 0,
    /** The weekly window it is on in (null: none; `always` is false) */
    val schedule: Schedule? = null,
    /** On because of the timer or the schedule (not a key or the button): goes off when both end */
    val auto: Boolean = false,
    /** The emergency unlock ended the schedule's current window: it stays off until the window ends */
    val skipped: Boolean = false,
) {
    /** In the schedule's window now (and not skipped) */
    fun inWindow(minuteOfWeek: Int): Boolean = !skipped && schedule?.covers(minuteOfWeek) == true

    /** A timer or the schedule's window holds it on: no key tag turns it off */
    fun locked(now: Long, minuteOfWeek: Int): Boolean = on && (until > now || inWindow(minuteOfWeek))

    /** When the lock ends (the later of the timer and the window's end), or 0 when not locked */
    fun lockedUntil(now: Long, minuteOfWeek: Int): Long {
        if (!locked(now, minuteOfWeek)) return 0
        var end = if (until > now) until else 0L
        if (inWindow(minuteOfWeek)) {
            var m = 0
            while (m < 7 * 1440 && schedule!!.covers((minuteOfWeek + m) % (7 * 1440))) m++
            // To the minute: the window ends at the start of the first minute it doesn't cover
            val windowEnd = now - now % 60_000L + m * 60_000L
            end = maxOf(end, windowEnd)
        }
        return end
    }

    /**
     * Strict mode as it is at `now`: the emergency unlock, once due, turns it off (with the timer and
     * the rest of the window); a window that started turns it on; once the timer and the window that
     * turned it on are both over, it goes off.
     */
    fun settle(now: Long, minuteOfWeek: Int): Strict {
        var s = this
        if (s.on && s.emergencyAt in 1..now) {
            s = s.copy(on = false, since = 0, emergencyAt = 0, until = 0, auto = false, skipped = s.schedule?.covers(minuteOfWeek) == true)
        }
        if (s.skipped && s.schedule?.covers(minuteOfWeek) != true) s = s.copy(skipped = false)
        if (s.until in 1..now) s = s.copy(until = 0)
        val window = s.inWindow(minuteOfWeek)
        if (!s.on && window) s = s.copy(on = true, since = now, auto = true, emergencyAt = 0)
        if (s.on && s.auto && s.until == 0L && !window) s = s.copy(on = false, since = 0, auto = false, emergencyAt = 0)
        return s
    }

    /** Strict mode on for `ms` from `now`, or longer: a timer never gets shorter. On by the timer when it was off. */
    fun withTimer(now: Long, ms: Long): Strict {
        val end = maxOf(until, now + ms)
        return if (on) copy(until = end) else copy(on = true, since = now, auto = true, until = end, emergencyAt = 0)
    }

    /** Why this schedule can't replace the current one now, or null. While strict mode is on it may only get longer. */
    fun scheduleChange(next: Schedule?): String? {
        if (!on) return null
        val cur = schedule ?: return null
        if (next == null) return "Strict mode is on: its schedule stays."
        if (!Policy.scheduleWithin(cur, next)) return "Strict mode is on: its schedule can only get longer."
        return null
    }

    fun requestEmergency(now: Long): Strict = if (!on || emergencyAt > 0) this else copy(emergencyAt = now + EMERGENCY_MS)
    fun cancelEmergency(): Strict = copy(emergencyAt = 0)

    fun toJson(): JSONObject = JSONObject()
        .put("on", on)
        .put("since", since)
        .put("pin", pin?.let { JSONObject().put("salt", it.salt).put("hash", it.hash).put("iterations", it.iterations) } ?: JSONObject.NULL)
        .put("keys", JSONArray().also { a -> keys.forEach { k -> a.put(JSONObject().put("uid", k.uid).put("name", k.name).put("hash", k.hash).put("added", k.added)) } })
        .put("emergencyAt", emergencyAt)
        .put("fails", fails)
        .put("waitUntil", waitUntil)
        .put("until", until)
        .put("schedule", schedule?.let { JSONObject().put("from", it.from).put("to", it.to).put("days", JSONArray(it.days.sorted())) } ?: JSONObject.NULL)
        .put("auto", auto)
        .put("skipped", skipped)

    companion object {
        const val EMERGENCY_MS = 24 * 3600_000L
        /** The longest timer: a week */
        const val MAX_TIMER_MS = 7 * 24 * 3600_000L

        /** A weekly window: from and to in minutes of the day (to before from: past midnight), days 1 (Monday) to 7 */
        fun parseSchedule(o: JSONObject): Schedule? {
            val from = o.optInt("from", -1)
            val to = o.optInt("to", -1)
            val a = o.optJSONArray("days") ?: return null
            val days = (0 until a.length()).map { a.optInt(it) }.filter { it in 1..7 }.toSet()
            if (from !in 0 until 1440 || to !in 0 until 1440 || from == to || days.isEmpty()) return null
            return Schedule(always = false, from = from, to = to, days = days)
        }

        fun parse(text: String?): Strict = try {
            val o = JSONObject(text ?: "{}")
            val p = o.optJSONObject("pin")
            val ks = o.optJSONArray("keys") ?: JSONArray()
            Strict(
                on = o.optBoolean("on"),
                since = o.optLong("since"),
                pin = p?.let { PinRecord(it.getString("salt"), it.getString("hash"), it.getInt("iterations")) },
                keys = (0 until ks.length()).map { i ->
                    val k = ks.getJSONObject(i)
                    KeyTag(k.getString("uid"), k.optString("name"), k.getString("hash"), k.optLong("added"))
                },
                emergencyAt = o.optLong("emergencyAt"),
                fails = o.optInt("fails"),
                waitUntil = o.optLong("waitUntil"),
                until = o.optLong("until"),
                schedule = o.optJSONObject("schedule")?.let { parseSchedule(it) },
                auto = o.optBoolean("auto"),
                skipped = o.optBoolean("skipped"),
            )
        } catch (e: Exception) {
            Strict()
        }
    }
}

object Keys {
    /** The external record type written on a key tag (NFC Forum external type: domain:type). */
    const val RECORD_TYPE = "casa.mignon.shield:k"
    const val SECRET_BYTES = 16

    private val random = SecureRandom()

    fun newSecret(): ByteArray = ByteArray(SECRET_BYTES).also { random.nextBytes(it) }

    /** "04:a2:3b" and "04A23B" are the same tag. */
    fun normUid(uid: String): String = uid.filter { it.isLetterOrDigit() }.uppercase()

    fun hash(uid: String, secret: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update("shield-key:${normUid(uid)}:".toByteArray())
        md.update(secret)
        return hex(md.digest())
    }

    /**
     * The paired key this tag is, or null. Every key is compared (no early exit), each in constant
     * time (MessageDigest.isEqual), so the answer's timing doesn't tell what matched.
     */
    fun match(keys: List<KeyTag>, uid: String, secret: ByteArray?): KeyTag? {
        if (secret == null || secret.size != SECRET_BYTES) return null
        val want = hash(uid, secret).toByteArray()
        val u = normUid(uid)
        var found: KeyTag? = null
        for (k in keys) {
            val sameUid = MessageDigest.isEqual(normUid(k.uid).toByteArray(), u.toByteArray())
            val sameSecret = MessageDigest.isEqual(k.hash.toByteArray(), want)
            if (sameUid and sameSecret) found = k
        }
        return found
    }

    fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}

object Pin {
    const val ITERATIONS = 120_000
    const val FAILS_PER_WAIT = 5
    const val FIRST_WAIT = 30_000L

    fun valid(pin: String) = Regex("^\\d{4,8}$").matches(pin)

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    fun make(pin: String, iterations: Int = ITERATIONS): PinRecord {
        require(valid(pin)) { "The PIN must be 4 to 8 digits." }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return PinRecord(Keys.hex(salt), Keys.hex(derive(pin, salt, iterations)), iterations)
    }

    fun verify(pin: String, rec: PinRecord): Boolean {
        if (!valid(pin)) return false
        val salt = rec.salt.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return MessageDigest.isEqual(Keys.hex(derive(pin, salt, rec.iterations)).toByteArray(), rec.hash.toByteArray())
    }

    /** Every 5th wrong PIN in a row starts a wait: 30 s, then 60 s, 120 s… */
    fun afterFailure(s: Strict, now: Long): Strict {
        val fails = s.fails + 1
        if (fails % FAILS_PER_WAIT != 0) return s.copy(fails = fails)
        val round = fails / FAILS_PER_WAIT
        return s.copy(fails = fails, waitUntil = now + FIRST_WAIT * (1L shl (round - 1).coerceAtMost(10)))
    }
}
