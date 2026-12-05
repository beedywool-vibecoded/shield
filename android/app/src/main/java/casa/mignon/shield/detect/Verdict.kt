package casa.mignon.shield.detect

/** The five apps Shield watches. `key` is the name in the config, the stats and rules.json. */
/** `opens`: a video opened on purpose may play there (the choice "Only the feed" applies, AppRule.all). */
enum class Platform(val key: String, val label: String, val blockedTitle: String, val opens: Boolean) {
    INSTAGRAM("instagram", "Instagram", "Reels blocked", true),
    YOUTUBE("youtube", "YouTube", "Shorts blocked", false),
    TIKTOK("tiktok", "TikTok", "TikTok blocked", true),
    FACEBOOK("facebook", "Facebook", "Reels blocked", true),
    SNAPCHAT("snapchat", "Snapchat", "Spotlight blocked", false);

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
    /**
     * A short video opened on purpose (a chat, a link, a search, a profile), allowed until a swipe;
     * the verdict's act is how to leave it when the app blocks everything (AppRule.all)
     */
    ALLOWED,
    /** The short-video feed: counted in the daily allowance, left when blocking is on */
    SHORT,
}

data class Verdict(val seen: Seen, val act: Act? = null, val why: String = "") {
    companion object {
        val NONE = Verdict(Seen.NONE)
        fun allowed(why: String, orElse: Act? = null) = Verdict(Seen.ALLOWED, orElse, why)
    }
}
