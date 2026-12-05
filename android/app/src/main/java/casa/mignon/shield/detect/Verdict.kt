package casa.mignon.shield.detect

/** The five apps Shield watches. `key` is the name in the config, the stats and rules.json. */
enum class Platform(val key: String, val label: String, val blockedTitle: String) {
    INSTAGRAM("instagram", "Instagram", "Reels blocked"),
    YOUTUBE("youtube", "YouTube", "Shorts blocked"),
    TIKTOK("tiktok", "TikTok", "TikTok blocked"),
    FACEBOOK("facebook", "Facebook", "Reels blocked"),
    SNAPCHAT("snapchat", "Snapchat", "Spotlight blocked");

    companion object {
        fun of(key: String): Platform? = entries.firstOrNull { it.key == key }
    }
}

/** How to leave a short-video screen. */
sealed class Act {
    /** GLOBAL_ACTION_BACK */
    data object Back : Act()
    /** GLOBAL_ACTION_HOME: nothing allowed is left in the app */
    data object Home : Act()
    /** Click this node (a tab) where Back would close the app */
    data class Click(val node: Node) : Act()
    /** A short tap gesture at this point (Facebook's tab bar ignores clicks) */
    data class Tap(val x: Int, val y: Int) : Act()
}

enum class Seen {
    /** No short-video surface */
    NONE,
    /** A short video that is allowed on its own: sent in a chat, opened from a link (until a swipe) */
    ALLOWED,
    /** The short-video feed: counted in the daily allowance, left when blocking is on */
    SHORT,
}

data class Verdict(val seen: Seen, val act: Act? = null, val why: String = "") {
    companion object {
        val NONE = Verdict(Seen.NONE)
        fun allowed(why: String) = Verdict(Seen.ALLOWED, null, why)
    }
}
