package casa.mignon.shield.detect

// One detector per app (docs/detection.md has the rules in words). Each reads the screen only when
// the engine asks, with targeted id queries first; Facebook and TikTok have no stable ids, so they
// walk the tree once per check, with a node budget and a depth cap.

interface Detector {
    /** True when a check walks the tree (the engine throttles those more). */
    val walks: Boolean get() = false
    /** `roots`: the active window first; Snapchat also gets its other windows. */
    fun detect(roots: List<Node>, now: Long): Verdict
    /** A window of the app changed: its class name (Instagram's link activities arm one reel). */
    fun onWindow(now: Long, cls: String?) {}
    /** A full-screen pager scrolled (feeds the one-reel allowance). */
    fun onScroll(now: Long, dy: Int, height: Int, fromIndex: Int) {}
    /** Whether a scroll event's source height is needed (an allowance is active). */
    val wantsScroll: Boolean get() = false
    fun reset() {}
}

class InstagramDetector(private val r: InstagramRules, single: SingleRules) : Detector {
    private val link = SingleAllow(single)
    private val dm = SingleAllow(single)
    private val dmGrace = single.dmGraceMs
    private var composerSeen = 0L

    override val wantsScroll get() = link.active

    override fun onWindow(now: Long, cls: String?) {
        if (cls != null && cls in r.linkActivities) link.arm(now)
    }

    override fun onScroll(now: Long, dy: Int, height: Int, fromIndex: Int) = link.onScroll(dy, height, fromIndex)

    override fun reset() { link.reset(); dm.reset(); composerSeen = 0 }

    override fun detect(roots: List<Node>, now: Long): Verdict {
        val root = roots.firstOrNull() ?: return Verdict.NONE
        val viewer = firstCovering(root, r.viewer)
        // The Reels tab of the bottom bar: Back would close the app, so open the messages tab
        val tab = firstVisible(root, r.reelsTab)
        if (tab != null && tab.selected) {
            val dmTab = firstVisible(root, r.dmTab)?.let { clickTarget(it) }
            return Verdict(Seen.SHORT, if (dmTab != null) Act.Click(dmTab) else Act.Back, "reels tab")
        }
        if (viewer == null) {
            link.onAbsent(now); dm.onAbsent(now)
            return Verdict.NONE
        }
        val author = firstVisible(root, r.author)?.text?.trim()?.ifEmpty { null }
        // A reel opened from a chat has the reply box: allowed while its author stays the same
        val composer = firstVisible(root, r.dmComposer) != null
        if (composer) composerSeen = now
        if (composer || (dm.active && now - composerSeen <= dmGrace)) {
            if (!dm.active) dm.arm(now)
            return if (dm.onPlayer(now, author)) Verdict.allowed("reel from a chat") else Verdict(Seen.SHORT, Act.Back, "swiped after a chat reel")
        }
        dm.reset()
        // A reel opened from a link plays; a swipe blocks
        if (link.onPlayer(now, author)) return Verdict.allowed("reel from a link")
        return Verdict(Seen.SHORT, Act.Back, if (link.spent) "swiped after a link reel" else "reels viewer")
    }
}

class YouTubeDetector(private val r: YouTubeRules) : Detector {
    override fun detect(roots: List<Node>, now: Long): Verdict {
        val root = roots.firstOrNull() ?: return Verdict.NONE
        // Back leaves a Short for the previous screen; on the Shorts tab YouTube goes Home
        return if (firstCovering(root, r.viewer) != null) Verdict(Seen.SHORT, Act.Back, "shorts player") else Verdict.NONE
    }
}

class SnapchatDetector(private val r: SnapchatRules) : Detector {
    override fun detect(roots: List<Node>, now: Long): Verdict {
        // Every window of the app: Spotlight can sit in one that isn't the active one
        for (root in roots) {
            if (firstCovering(root, r.viewer) != null) return Verdict(Seen.SHORT, Act.Back, "spotlight")
            if (firstVisible(root, r.tab)?.selected == true) return Verdict(Seen.SHORT, Act.Back, "spotlight tab")
            val opera = root.findById(r.opera).firstOrNull { covers(root.bounds, it) }
            if (opera != null && hasRail(root.bounds, opera)) return Verdict(Seen.SHORT, Act.Back, "spotlight viewer")
        }
        return Verdict.NONE
    }

    /** A right-side rail (left ≥ 2/3, narrower than 1/3, taller than 1/3) with ≥ 3 clickables, one of them `favorite`. */
    private fun hasRail(screen: Box, opera: Node): Boolean {
        for (fav in opera.findById(r.favorite)) {
            if (!fav.visible) continue
            var p = fav.parent
            var i = 0
            while (p != null && i < 4) {
                val b = p.bounds
                if (b.l >= screen.w * 2 / 3 && b.w < screen.w / 3 && b.h > screen.h / 3) {
                    var clickable = 0
                    for (k in 0 until p.childCount) if (p.child(k)?.clickable == true) clickable++
                    if (clickable >= 3) return true
                }
                p = p.parent
                i++
            }
        }
        return false
    }
}

class TikTokDetector(private val r: TikTokRules, single: SingleRules) : Detector {
    override val walks get() = true
    private val dm = SingleAllow(single)
    private val other = SingleAllow(single, graceMs = 0)
    override val wantsScroll get() = other.active

    override fun onScroll(now: Long, dy: Int, height: Int, fromIndex: Int) = other.onScroll(dy, height, fromIndex)
    override fun reset() { dm.reset(); other.reset() }

    private class Tab(val name: String, val node: Node, val top: Boolean, val selected: Boolean)

    override fun detect(roots: List<Node>, now: Long): Verdict {
        val root = roots.firstOrNull() ?: return Verdict.NONE
        val screen = root.bounds
        val tabs = mutableListOf<Tab>()
        val actions = mutableSetOf<String>()
        var dmMarker = false
        var handle: String? = null
        walk(root, r.maxNodes, r.maxDepth) { n, _ ->
            if (!n.visible) return@walk true
            val b = n.bounds
            val desc = n.desc
            val text = n.text
            val label = desc ?: text
            if (label != null) {
                val lower = label.lowercase()
                if (desc != null && r.dmMarkers.any { lower.contains(it) }) dmMarker = true
                // Tabs: a known label in the top or bottom band, not too tall
                val inBand = b.cy <= screen.t + screen.h * r.band || b.cy >= screen.b - screen.h * r.band
                if (inBand && b.h <= screen.h * r.tabMaxH) {
                    r.tabOf(label)?.let { name ->
                        tabs += Tab(name, n, b.cy <= screen.t + screen.h * r.band, isSelected(n))
                    }
                }
                // The action rail on the right: like, comment, share, save…
                if (b.cx > screen.l + screen.w * r.rail.minX && b.cy > screen.t + screen.h * r.rail.minY &&
                    b.cy < screen.t + screen.h * r.rail.maxY && b.w < screen.w * r.rail.maxW && b.h < screen.h * r.rail.maxH
                ) {
                    r.actions.find(lower)?.let { m -> actions += m.value.trimEnd(',').removeSuffix("s").removeSuffix("d") }
                }
            }
            if (handle == null && text != null && text.startsWith("@") && text.length in 2..32 && ' ' !in text) handle = text
            true
        }
        val player = actions.size >= r.rail.minActions
        if (!player) {
            dm.onAbsent(now); other.onAbsent(now)
            return Verdict.NONE
        }
        val leave = redirect(tabs)
        // A video sent in a chat: allowed until the author changes (a swipe)
        if (dmMarker) {
            if (!dm.active) dm.arm(now)
            return if (dm.onPlayer(now, handle)) Verdict.allowed("video from a chat") else Verdict(Seen.SHORT, leave, "swiped after a chat video")
        }
        dm.reset()
        val top = tabs.firstOrNull { it.top && it.selected }?.name
        val bottom = tabs.firstOrNull { !it.top && it.selected }?.name
        val inFeed = (top != null && top in r.feedTabs && top !in r.allowedTopTabs) ||
            bottom == "home" || (bottom != null && bottom in r.feedTabs)
        if (inFeed) {
            other.reset()
            return Verdict(Seen.SHORT, leave, "feed ${top ?: bottom}")
        }
        if (top != null && top in r.allowedTopTabs) return Verdict.allowed("allowed tab $top")
        // A video opened from a profile or a search: it plays, a swipe leaves it
        return if (other.onPlayer(now, handle, autoArm = true)) Verdict.allowed("single video")
        else Verdict(Seen.SHORT, Act.Back, "swiped a single video")
    }

    /** The first allowed top tab, else the inbox, else Home: TikTok's feed has no Back. */
    private fun redirect(tabs: List<Tab>): Act {
        for (name in r.allowedTopTabs) tabs.firstOrNull { it.top && it.name == name }?.let { t -> clickTarget(t.node, 2, 1.1)?.let { return Act.Click(it) } }
        tabs.firstOrNull { !it.top && it.name == "inbox" }?.let { t -> clickTarget(t.node, 2, 1.1)?.let { return Act.Click(it) } }
        return Act.Home
    }

    /** Selected or checked, on the node or a clickable parent about its size (≤ 8 % wider, 2.5 % taller). */
    private fun isSelected(n: Node): Boolean {
        if (n.selected || n.checked) return true
        var p = n.parent
        var i = 0
        while (p != null && i < 2) {
            if (p.clickable && p.bounds.w <= n.bounds.w * 1.08 + 1 && p.bounds.h <= n.bounds.h * 1.025 + 1) {
                if (p.selected || p.checked) return true
            }
            p = p.parent
            i++
        }
        return false
    }
}

class FacebookDetector(private val r: FacebookRules, single: SingleRules) : Detector {
    override val walks get() = true
    private val sent = SingleAllow(single)
    override val wantsScroll get() = sent.active
    override fun onScroll(now: Long, dy: Int, height: Int, fromIndex: Int) = sent.onScroll(dy, height, fromIndex)
    override fun reset() = sent.reset()

    private class Tab(val label: String, val node: Node, val selected: Boolean)

    override fun detect(roots: List<Node>, now: Long): Verdict {
        val root = roots.firstOrNull() ?: return Verdict.NONE
        val screen = root.bounds
        val tabs = mutableListOf<Tab>()
        var reelButton = false
        var reelDesc = false
        var listVisible = false
        var fullSurface = false
        var audio = false
        var chat = false
        var author: String? = null

        // One walk; `inList` says the node sits in a feed list (a reel card there is not the player)
        var seen = 0
        fun go(n: Node, depth: Int, inList: Boolean) {
            if (seen >= r.maxNodes) return
            seen++
            if (!n.visible) return
            val b = n.bounds
            val isList = n.id == r.list
            if (isList) listVisible = true
            val under = inList || isList
            val desc = n.desc
            val lower = n.words()
            val full = coversWH(screen, n, r.fullW, r.fullH)
            if (n.cls == "android.view.SurfaceView" && full) fullSurface = true
            if (!under && full && desc != null) {
                if (n.cls == "android.widget.Button" && desc.startsWith(r.reelButton) && hasFullSurface(screen, n)) reelButton = true
                val d = desc.lowercase()
                if (r.reelDescriptions.any { d.contains(it) }) reelDesc = true
            }
            if (lower.isNotEmpty() && r.audioMarkers.any { lower.contains(it) }) audio = true
            if (author == null) for (re in r.author) {
                val m = re.find(listOfNotNull(n.text, desc).firstOrNull() ?: "") ?: continue
                author = m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }
                break
            }
            if (n.editable) {
                val h = listOfNotNull(n.hint, desc, n.text).joinToString(" ").lowercase()
                if (r.chatHints.any { h == it || h.startsWith(it) }) chat = true
            }
            // Tabs: "Reels, tab 2 of 6"
            if (desc != null && r.tabSuffix.containsMatchIn(desc)) {
                val label = desc.substringBefore(',').substringBefore('،').trim().lowercase()
                val inBand = b.cy <= screen.t + screen.h * 0.35 || b.cy >= screen.b - screen.h * 0.30
                if (label in r.tabNames && inBand && b.w <= screen.w / 3 && b.h <= screen.h / 5 && b.h >= screen.h * 0.02) {
                    tabs += Tab(desc.lowercase(), n, n.selected || n.parent?.let { it.selected && it.bounds.w <= b.w * 1.2 + 1 } == true)
                }
            }
            if (depth >= r.maxDepth) return
            for (i in 0 until n.childCount) {
                if (seen >= r.maxNodes) return
                n.child(i)?.let { go(it, depth + 1, under) }
            }
        }
        go(root, 0, false)

        val row = tabRow(tabs)
        val selected = row.firstOrNull { it.selected }
        if (selected != null && r.reelsTab.containsMatchIn(selected.label)) {
            val home = row.firstOrNull { r.homeTab.containsMatchIn(it.label) }
            return Verdict(Seen.SHORT, if (home != null) Act.Tap(home.node.bounds.cx, home.node.bounds.cy) else Act.Back, "reels tab")
        }
        val reel = reelButton || reelDesc || (!listVisible && fullSurface && audio)
        if (!reel) {
            // A chat: a reel opened from it next plays once
            if (chat) sent.arm(now) else sent.onAbsent(now)
            return Verdict.NONE
        }
        if (sent.onPlayer(now, author)) return Verdict.allowed("reel from a chat")
        return Verdict(Seen.SHORT, Act.Back, if (sent.spent) "swiped after a chat reel" else "reel player")
    }

    /** At least 3 tabs on one row (same height band): the real tab bar, not a stray label. */
    private fun tabRow(tabs: List<Tab>): List<Tab> {
        for (t in tabs) {
            val row = tabs.filter { kotlin.math.abs(it.node.bounds.cy - t.node.bounds.cy) <= t.node.bounds.h }
            if (row.size >= 3) return row
        }
        return emptyList()
    }

    private fun hasFullSurface(screen: Box, n: Node): Boolean {
        var found = false
        walk(n, 200, 20) { c, _ ->
            if (c.cls == "android.view.SurfaceView" && coversWH(screen, c, r.fullW, r.fullH)) { found = true; false } else true
        }
        return found
    }
}

/**
 * Strict mode's guard over Settings and the package installer: Shield's App info, its device admin
 * page, its accessibility page and its uninstall dialog are left with Back. The rest of Settings
 * stays usable: a page must show Shield's name AND one of the words of that page.
 */
class Guard(private val r: GuardRules, private val label: String) {
    fun check(pkg: String, root: Node): Verdict {
        val name = label.lowercase()
        var titled = false
        val words = StringBuilder()
        walk(root, r.maxNodes, r.maxDepth) { n, _ ->
            if (!n.visible) return@walk true
            val t = n.text?.trim()?.lowercase()
            val d = n.desc?.trim()?.lowercase()
            if (t == name || d == name) titled = true
            n.words().takeIf { it.isNotEmpty() }?.let { words.append(it).append('\n') }
            true
        }
        val all = words.toString()
        if (pkg in r.installers) {
            return if (all.contains(name) && r.uninstall.any { all.contains(it) }) Verdict(Seen.SHORT, Act.Back, "uninstall dialog") else Verdict.NONE
        }
        if (!titled && !all.contains(name)) return Verdict.NONE
        val accessibility = r.accessibility.map { it.replace("%s", name) }
        return when {
            accessibility.any { all.contains(it) } -> Verdict(Seen.SHORT, Act.Back, "accessibility page")
            titled && r.admin.any { all.contains(it) } -> Verdict(Seen.SHORT, Act.Back, "device admin page")
            titled && r.appInfo.any { all.contains(it) } -> Verdict(Seen.SHORT, Act.Back, "app info")
            else -> Verdict.NONE
        }
    }
}
