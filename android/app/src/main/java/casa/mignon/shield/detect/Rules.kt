package casa.mignon.shield.detect

import org.json.JSONArray
import org.json.JSONObject

// rules.json (src/main/assets) as Kotlin values: view ids, words and thresholds per app, so a broken
// rule is fixed in one data file when an app changes. Read once when the service connects.

data class Timing(
    val debounceMs: Long, val tabGapMs: Long, val recheckMs: Long, val maxGapMs: Long,
    val throttleMs: Long, val walkThrottleMs: Long, val openGapMs: Long,
)

data class SingleRules(val armMs: Long, val scrollFrac: Double, val lostMs: Long, val graceMs: Long, val dmGraceMs: Long)

data class InstagramRules(
    val packages: List<String>, val viewer: List<String>, val reelsTab: String, val dmTab: String,
    val author: String, val dmComposer: String, val linkActivities: List<String>,
)

data class YouTubeRules(val packages: List<String>, val viewer: List<String>)

data class SnapchatRules(val packages: List<String>, val viewer: List<String>, val tab: String, val opera: String, val favorite: String)

data class Rail(val minX: Double, val minY: Double, val maxY: Double, val maxW: Double, val maxH: Double, val minActions: Int)

data class TikTokRules(
    val packages: List<String>, val maxNodes: Int, val maxDepth: Int, val band: Double, val tabMaxH: Double,
    val tabSuffix: Regex, val tabs: Map<String, List<String>>, val feedTabs: Set<String>,
    val allowedTopTabs: List<String>, val actions: Regex, val rail: Rail, val dmMarkers: List<String>,
) {
    /** The tab a label names ("for you, tab 1 of 3, selected" → for_you), or null. */
    fun tabOf(label: String): String? {
        val l = label.lowercase().trim().replace(tabSuffix, "").substringBefore(',').trim()
        if (l.isEmpty()) return null
        return tabs.entries.firstOrNull { (_, words) -> l in words }?.key
    }
}

data class FacebookRules(
    val packages: List<String>, val maxNodes: Int, val maxDepth: Int, val fullW: Double, val fullH: Double,
    val list: String, val reelButton: String, val reelDescriptions: List<String>, val audioMarkers: List<String>,
    val tabNames: Set<String>, val tabSuffix: Regex, val reelsTab: Regex, val homeTab: Regex,
    val chatHints: List<String>, val author: List<Regex>,
)

data class GuardRules(
    val packages: List<String>, val installers: List<String>, val maxNodes: Int, val maxDepth: Int,
    val uninstall: List<String>, val admin: List<String>, val appInfo: List<String>, val accessibility: List<String>,
)

data class Rules(
    val version: Int,
    val timing: Timing,
    val single: SingleRules,
    val instagram: InstagramRules,
    val youtube: YouTubeRules,
    val snapchat: SnapchatRules,
    val tiktok: TikTokRules,
    val facebook: FacebookRules,
    val guard: GuardRules,
) {
    private val byPackage: Map<String, Platform> = buildMap {
        instagram.packages.forEach { put(it, Platform.INSTAGRAM) }
        youtube.packages.forEach { put(it, Platform.YOUTUBE) }
        snapchat.packages.forEach { put(it, Platform.SNAPCHAT) }
        tiktok.packages.forEach { put(it, Platform.TIKTOK) }
        facebook.packages.forEach { put(it, Platform.FACEBOOK) }
    }

    fun platformOf(pkg: String?): Platform? = pkg?.let { byPackage[it] }

    fun packagesOf(p: Platform): List<String> = when (p) {
        Platform.INSTAGRAM -> instagram.packages
        Platform.YOUTUBE -> youtube.packages
        Platform.SNAPCHAT -> snapchat.packages
        Platform.TIKTOK -> tiktok.packages
        Platform.FACEBOOK -> facebook.packages
    }

    companion object {
        private fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }
        private fun JSONObject.list(k: String) = getJSONArray(k).strings()

        fun parse(text: String): Rules {
            val o = JSONObject(text)
            val t = o.getJSONObject("timing")
            val s = o.getJSONObject("single")
            val ig = o.getJSONObject("instagram")
            val yt = o.getJSONObject("youtube")
            val sc = o.getJSONObject("snapchat")
            val tt = o.getJSONObject("tiktok")
            val fb = o.getJSONObject("facebook")
            val g = o.getJSONObject("guard")
            val tabs = tt.getJSONObject("tabs")
            val rail = tt.getJSONObject("rail")
            val actions = tt.list("actions").joinToString("|")
            return Rules(
                version = o.getInt("version"),
                timing = Timing(
                    t.getLong("debounceMs"), t.getLong("tabGapMs"), t.getLong("recheckMs"), t.getLong("maxGapMs"),
                    t.getLong("throttleMs"), t.getLong("walkThrottleMs"), t.getLong("openGapMs"),
                ),
                single = SingleRules(s.getLong("armMs"), s.getDouble("scrollFrac"), s.getLong("lostMs"), s.getLong("graceMs"), s.getLong("dmGraceMs")),
                instagram = InstagramRules(
                    ig.list("packages"), ig.list("viewer"), ig.getString("reelsTab"), ig.getString("dmTab"),
                    ig.getString("author"), ig.getString("dmComposer"), ig.list("linkActivities"),
                ),
                youtube = YouTubeRules(yt.list("packages"), yt.list("viewer")),
                snapchat = SnapchatRules(sc.list("packages"), sc.list("viewer"), sc.getString("tab"), sc.getString("opera"), sc.getString("favorite")),
                tiktok = TikTokRules(
                    packages = tt.list("packages"),
                    maxNodes = tt.getInt("maxNodes"),
                    maxDepth = tt.getInt("maxDepth"),
                    band = tt.getDouble("band"),
                    tabMaxH = tt.getDouble("tabMaxH"),
                    tabSuffix = Regex(tt.getString("tabSuffix")),
                    tabs = tabs.keys().asSequence().associateWith { tabs.getJSONArray(it).strings() },
                    feedTabs = tt.list("feedTabs").toSet(),
                    allowedTopTabs = tt.list("allowedTopTabs"),
                    actions = Regex("^(?:$actions)(?:s|d)?(?:\\b|,)"),
                    rail = Rail(
                        rail.getDouble("minX"), rail.getDouble("minY"), rail.getDouble("maxY"),
                        rail.getDouble("maxW"), rail.getDouble("maxH"), rail.getInt("minActions"),
                    ),
                    dmMarkers = tt.list("dmMarkers"),
                ),
                facebook = FacebookRules(
                    packages = fb.list("packages"),
                    maxNodes = fb.getInt("maxNodes"),
                    maxDepth = fb.getInt("maxDepth"),
                    fullW = fb.getJSONObject("full").getDouble("w"),
                    fullH = fb.getJSONObject("full").getDouble("h"),
                    list = fb.getString("list"),
                    reelButton = fb.getString("reelButton"),
                    reelDescriptions = fb.list("reelDescriptions"),
                    audioMarkers = fb.list("audioMarkers"),
                    tabNames = fb.list("tabNames").toSet(),
                    tabSuffix = Regex(fb.getString("tabSuffix")),
                    reelsTab = Regex(fb.getString("reelsTab")),
                    homeTab = Regex(fb.getString("homeTab")),
                    chatHints = fb.list("chatHints"),
                    author = fb.list("author").map { Regex(it, RegexOption.IGNORE_CASE) },
                ),
                guard = GuardRules(
                    g.list("packages"), g.list("installers"), g.getInt("maxNodes"), g.getInt("maxDepth"),
                    g.list("uninstall"), g.list("admin"), g.list("appInfo"), g.list("accessibility"),
                ),
            )
        }
    }
}
