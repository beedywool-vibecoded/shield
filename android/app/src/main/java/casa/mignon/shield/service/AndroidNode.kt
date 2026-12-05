package casa.mignon.shield.service

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import casa.mignon.shield.detect.Box
import casa.mignon.shield.detect.Node

/**
 * Every node obtained during one check, so they are all released together when it ends (recycle()
 * before Android 13; a no-op after). The engine never has to think about it.
 */
class NodeScope {
    private val held = ArrayList<AccessibilityNodeInfo>(64)

    fun wrap(info: AccessibilityNodeInfo?): AndroidNode? {
        info ?: return null
        held += info
        return AndroidNode(info, this)
    }

    fun release() {
        if (Build.VERSION.SDK_INT < 33) {
            @Suppress("DEPRECATION")
            held.forEach { runCatching { it.recycle() } }
        }
        held.clear()
    }
}

/** An AccessibilityNodeInfo seen as the engine's Node. Fields are read lazily, once. */
class AndroidNode(val info: AccessibilityNodeInfo, private val scope: NodeScope) : Node {
    override val id: String? get() = info.viewIdResourceName
    override val cls: String? get() = info.className?.toString()
    override val text: String? get() = info.text?.toString()
    override val desc: String? get() = info.contentDescription?.toString()
    override val hint: String? get() = info.hintText?.toString()
    override val bounds: Box by lazy { Rect().also { info.getBoundsInScreen(it) }.let { Box(it.left, it.top, it.right, it.bottom) } }
    override val visible: Boolean get() = info.isVisibleToUser
    override val selected: Boolean get() = info.isSelected
    override val checked: Boolean get() = info.isChecked
    override val clickable: Boolean get() = info.isClickable
    override val editable: Boolean get() = info.isEditable
    override val childCount: Int get() = info.childCount
    override fun child(i: Int): Node? = scope.wrap(runCatching { info.getChild(i) }.getOrNull())
    override val parent: Node? get() = scope.wrap(runCatching { info.parent }.getOrNull())

    /** One targeted query to the app's process: no walk. */
    override fun findById(id: String): List<Node> =
        runCatching { info.findAccessibilityNodeInfosByViewId(id) }.getOrNull().orEmpty().mapNotNull { scope.wrap(it) }
}
