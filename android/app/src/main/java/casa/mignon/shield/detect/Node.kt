package casa.mignon.shield.detect

// The screen as the detection engine sees it: an abstract node, so every rule runs on the JVM over
// fixture trees (src/test) and on the phone over AccessibilityNodeInfo (service/AndroidNode.kt).
// Nothing here knows about Android.

/** A rectangle in screen pixels (left, top, right, bottom). */
data class Box(val l: Int, val t: Int, val r: Int, val b: Int) {
    val w: Int get() = r - l
    val h: Int get() = b - t
    val cx: Int get() = (l + r) / 2
    val cy: Int get() = (t + b) / 2
    fun intersects(o: Box) = l < o.r && o.l < r && t < o.b && o.t < b
}

interface Node {
    /** "com.instagram.android:id/clips_tab", or null */
    val id: String?
    /** "android.widget.Button", or null */
    val cls: String?
    val text: String?
    val desc: String?
    val hint: String?
    val bounds: Box
    val visible: Boolean
    val selected: Boolean
    val checked: Boolean
    val clickable: Boolean
    val editable: Boolean
    val childCount: Int
    fun child(i: Int): Node?
    val parent: Node?

    /**
     * The nodes with this view id under this one. On the phone it is one targeted query
     * (findAccessibilityNodeInfosByViewId), never a walk of the tree.
     */
    fun findById(id: String): List<Node> {
        val out = mutableListOf<Node>()
        walk(this, 400, 40) { n, _ -> if (n.id == id) out += n; true }
        return out
    }
}

/**
 * Depth-first walk with a node budget and a depth cap: `visit` returns false to stop at once. The
 * budget keeps a strange screen from costing more than a bounded amount of work.
 * Returns the number of nodes visited.
 */
fun walk(root: Node, maxNodes: Int, maxDepth: Int, visit: (Node, Int) -> Boolean): Int {
    var seen = 0
    var stop = false
    fun go(n: Node, depth: Int) {
        if (stop || seen >= maxNodes) return
        seen++
        if (!visit(n, depth)) { stop = true; return }
        if (depth >= maxDepth) return
        for (i in 0 until n.childCount) {
            if (stop || seen >= maxNodes) return
            val c = n.child(i) ?: continue
            go(c, depth + 1)
        }
    }
    go(root, 0)
    return seen
}

/** Visible and covering more than `frac` of the root's width AND height: the full-screen player, not a thumbnail. */
fun covers(root: Box, n: Node, frac: Double = 0.5): Boolean {
    if (!n.visible) return false
    val b = n.bounds
    return b.intersects(root) && b.w > root.w * frac && b.h > root.h * frac
}

/** Like `covers`, with separate width and height shares (Facebook's 75 % × 65 %). */
fun coversWH(root: Box, n: Node, fw: Double, fh: Double): Boolean {
    if (!n.visible) return false
    val b = n.bounds
    return b.intersects(root) && b.w >= root.w * fw && b.h >= root.h * fh
}

/** The first node of any of these ids that covers the root (one query per id, cheapest first). */
fun firstCovering(root: Node, ids: List<String>, frac: Double = 0.5): Node? {
    for (id in ids) root.findById(id).firstOrNull { covers(root.bounds, it, frac) }?.let { return it }
    return null
}

/** The first visible node of this id, or null. */
fun firstVisible(root: Node, id: String): Node? = root.findById(id).firstOrNull { it.visible }

/** The node itself when clickable, else a clickable parent within `levels` no more than `grow` times its size. */
fun clickTarget(n: Node, levels: Int = 3, grow: Double = 2.0): Node? {
    if (n.clickable) return n
    var p = n.parent
    var i = 0
    while (p != null && i < levels) {
        if (p.clickable && p.bounds.w <= n.bounds.w * grow + 1 && p.bounds.h <= n.bounds.h * grow + 1) return p
        p = p.parent
        i++
    }
    return null
}

/** Text and description, lowercased, for the text rules. */
fun Node.words(): String = listOfNotNull(text, desc).joinToString(" ").lowercase()
