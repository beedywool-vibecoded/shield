package casa.mignon.shield.detect

import kotlin.math.abs

/**
 * "Let one video play, block the swipe": a short video opened on purpose (sent in a chat, opened
 * from a link or a profile) plays, and the first swipe to another one blocks.
 *
 * - [arm] opens a window of `armMs`; the player showing inside it makes the allowance active.
 *   [autoArm] makes the first sight active at once (TikTok outside the feed).
 * - It is spent when the pager scrolled `scrollFrac` of its height, the item index changed, or the
 *   author changed (one change tolerated in the first `graceMs`: the author line loads late).
 * - It resets once the player has been gone for `lostMs` (counted from the first check that missed it,
 *   so a video watched for a while without any event is not mistaken for a new one).
 */
class SingleAllow(private val r: SingleRules, private val graceMs: Long = r.graceMs) {
    private var armedUntil = Long.MIN_VALUE
    var active = false
        private set
    private var openedAt = 0L
    private var goneSince = 0L
    private var author: String? = null
    private var graceUsed = false
    private var dy = 0
    private var index = -1
    var spent = false
        private set

    fun arm(now: Long) {
        reset()
        armedUntil = now + r.armMs
    }

    fun reset() {
        armedUntil = Long.MIN_VALUE; active = false; openedAt = 0; goneSince = 0; author = null
        graceUsed = false; dy = 0; index = -1; spent = false
    }

    private fun start(now: Long, who: String?) {
        active = true; openedAt = now; goneSince = 0; author = who; armedUntil = Long.MIN_VALUE
    }

    /** The player is on screen now; true while this video is allowed. */
    fun onPlayer(now: Long, who: String?, autoArm: Boolean = false): Boolean {
        if (active && goneSince > 0 && now - goneSince > r.lostMs) reset()
        if (!active) {
            if (now <= armedUntil || autoArm) { start(now, who); return true }
            return false
        }
        goneSince = 0
        if (who != null) {
            val was = author
            if (was == null) author = who
            else if (who != was) {
                if (!graceUsed && now - openedAt < graceMs) { author = who; graceUsed = true } else spent = true
            }
        }
        return !spent
    }

    /** A scroll of the full-screen pager (VIEW_SCROLLED). */
    fun onScroll(deltaY: Int, height: Int, fromIndex: Int) {
        if (!active) return
        dy += abs(deltaY)
        if (height > 0 && dy >= height * r.scrollFrac) spent = true
        if (fromIndex >= 0) {
            if (index >= 0 && fromIndex != index) spent = true
            index = fromIndex
        }
    }

    /** The player isn't on screen: forget it once it has been gone `lostMs`. */
    fun onAbsent(now: Long) {
        if (!active) return
        if (goneSince == 0L) goneSince = now
        if (now - goneSince > r.lostMs) reset()
    }
}
