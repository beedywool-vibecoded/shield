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
) {
    /** Strict mode as it is at `now`: the emergency unlock, once due, turns it off. */
    fun settle(now: Long): Strict = if (on && emergencyAt in 1..now) copy(on = false, since = 0, emergencyAt = 0) else this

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

    companion object {
        const val EMERGENCY_MS = 24 * 3600_000L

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
