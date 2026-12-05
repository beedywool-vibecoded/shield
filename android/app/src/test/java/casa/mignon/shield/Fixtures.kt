package casa.mignon.shield

import casa.mignon.shield.detect.Box
import casa.mignon.shield.detect.Node
import casa.mignon.shield.detect.Rules
import java.io.File

// Fixture screens: small trees shaped like what each app shows (ids, descriptions, geometry from
// docs/detection.md), on a 1080 × 2400 phone.

const val W = 1080
const val H = 2400

class F(
    override val id: String? = null,
    override val cls: String? = null,
    override val text: String? = null,
    override val desc: String? = null,
    override val hint: String? = null,
    override val bounds: Box = Box(0, 0, W, H),
    override val visible: Boolean = true,
    override val selected: Boolean = false,
    override val checked: Boolean = false,
    override val clickable: Boolean = false,
    override val editable: Boolean = false,
    kids: List<F> = emptyList(),
) : Node {
    private val children: List<F> = kids
    override var parent: Node? = null
        private set

    init {
        kids.forEach { it.parent = this }
    }

    override val childCount get() = children.size
    override fun child(i: Int): Node? = children.getOrNull(i)
}

fun box(l: Int, t: Int, r: Int, b: Int) = Box(l, t, r, b)
val FULL = Box(0, 0, W, H)

object Fx {
    val rules: Rules by lazy { Rules.parse(File("src/main/assets/rules.json").readText()) }

    // ---------------- Instagram ----------------
    private const val IG = "com.instagram.android:id/"

    private fun igTabs(reelsSelected: Boolean) = F(
        id = IG + "tab_bar", bounds = box(0, 2250, W, 2400),
        kids = listOf(
            F(id = IG + "feed_tab", desc = "Home", bounds = box(0, 2250, 216, 2400), clickable = true),
            F(id = IG + "search_tab", desc = "Search and explore", bounds = box(216, 2250, 432, 2400), clickable = true),
            F(id = IG + "clips_tab", desc = "Reels", bounds = box(432, 2250, 648, 2400), clickable = true, selected = reelsSelected),
            F(id = IG + "direct_tab", desc = "Messages", bounds = box(648, 2250, 864, 2400), clickable = true),
            F(id = IG + "profile_tab", desc = "Profile", bounds = box(864, 2250, W, 2400), clickable = true),
        ),
    )

    /** The Reels viewer opened from a reel in the feed (the Reels tab not selected). */
    fun igReelsViewer(author: String = "alice") = F(
        kids = listOf(
            F(id = IG + "clips_viewer_view_pager", bounds = box(0, 0, W, 2250), kids = listOf(
                F(id = IG + "clips_viewer_video_layout", bounds = box(0, 0, W, 2250)),
                F(id = IG + "clips_author_username", text = author, bounds = box(40, 1900, 400, 1950)),
            )),
        ),
    )

    fun igReelsTab() = F(
        kids = listOf(
            F(id = IG + "clips_viewer_view_pager", bounds = box(0, 0, W, 2250)),
            igTabs(reelsSelected = true),
        ),
    )

    /** The home feed with a reel playing small inside a post. */
    fun igFeed() = F(
        kids = listOf(
            F(id = IG + "main_feed_action_bar", bounds = box(0, 0, W, 150)),
            F(id = "android:id/list", bounds = box(0, 150, W, 2250), kids = listOf(
                F(id = IG + "row_feed_profile_header", bounds = box(0, 150, W, 300)),
                F(id = IG + "clips_viewer_video_layout", bounds = box(0, 300, W, 1100)),
            )),
            igTabs(reelsSelected = false),
        ),
    )

    /** A reel opened from a chat: the reply box is there. */
    fun igDmReel(author: String = "bob") = F(
        kids = listOf(
            F(id = IG + "clips_viewer_container", bounds = box(0, 0, W, H), kids = listOf(
                F(id = IG + "clips_author_username", text = author, bounds = box(40, 1900, 400, 1950)),
                F(id = IG + "reel_viewer_message_composer", bounds = box(0, 2250, W, 2400), editable = true),
            )),
        ),
    )

    // From the owner's phone (Instagram 457, Spanish), stripped to the nodes the detector reads:
    // scratch dumps ig_search_reel.xml, ig_home.xml, ig_p2.xml (a 1080 × 2364 screen).

    /** A reel opened from the Search grid: a back bar titled "Explorar", no tab bar. */
    fun igSearchReel(author: String = "forrtnite") = F(
        bounds = box(0, 0, W, 2364),
        kids = listOf(
            F(id = IG + "clips_viewer_container", bounds = box(0, 159, W, 2154), kids = listOf(
                F(id = IG + "clips_viewer_view_pager", cls = "androidx.viewpager.widget.ViewPager", bounds = box(0, 159, W, 2154), kids = listOf(
                    F(id = IG + "clips_media_component", desc = "Reel de $author. Toca dos veces para reproducirlo o pausarlo.", bounds = box(0, 159, W, 2154)),
                    F(id = IG + "clips_viewer_video_layout", bounds = box(0, 317, W, 1714)),
                    F(id = IG + "clips_author_username", cls = "android.widget.Button", text = author, desc = author, bounds = box(150, 1910, 330, 1955), clickable = true),
                )),
            )),
            F(id = IG + "clips_viewer_action_bar", bounds = box(0, 159, W, 299), kids = listOf(
                F(id = IG + "clips_viewer_action_bar_title", cls = "android.widget.Button", text = "Explorar", bounds = box(160, 159, 1060, 299), clickable = true),
            )),
            F(id = IG + "comment_composer_text_view", cls = "android.widget.Button", text = "Agrega un comentario…", bounds = box(40, 2174, 1040, 2294), clickable = true),
        ),
    )

    private fun igTabsEs(selected: String) = F(
        id = IG + "tab_bar", bounds = box(0, 2184, W, 2304),
        kids = listOf(
            F(id = IG + "feed_tab", desc = "Inicio", bounds = box(0, 2184, 216, 2304), clickable = true, selected = selected == "feed"),
            F(id = IG + "clips_tab", desc = "Reels", bounds = box(216, 2184, 432, 2304), clickable = true, selected = selected == "clips"),
            F(id = IG + "direct_tab", desc = "Mensaje", bounds = box(432, 2184, 648, 2304), clickable = true, selected = selected == "direct"),
            F(id = IG + "search_tab", desc = "Buscar y explorar", bounds = box(648, 2184, 864, 2304), clickable = true, selected = selected == "search"),
            F(id = IG + "profile_tab", desc = "Perfil", bounds = box(864, 2184, W, 2304), clickable = true, selected = selected == "profile"),
        ),
    )

    /** The home feed, Inicio selected. */
    fun igHomeEs() = F(
        bounds = box(0, 0, W, 2364),
        kids = listOf(
            F(id = IG + "swipeable_tab_view_pager", cls = "androidx.viewpager.widget.ViewPager", bounds = box(0, 159, W, 2184), kids = listOf(
                F(id = IG + "main_feed_action_bar", bounds = box(0, 159, W, 299)),
            )),
            igTabsEs("feed"),
        ),
    )

    /** A profile (ig_p2), Perfil selected. */
    fun igProfileEs() = F(
        bounds = box(0, 0, W, 2364),
        kids = listOf(
            F(id = IG + "profile_action_bar", bounds = box(0, 159, W, 299), kids = listOf(
                F(id = IG + "action_bar_title", text = "  beedywool", bounds = box(357, 159, 697, 299)),
            )),
            igTabsEs("profile"),
        ),
    )

    /** The Reels tab: the viewer with the tab bar, Reels selected (no back bar title). */
    fun igReelsTabEs(author: String = "someone") = F(
        bounds = box(0, 0, W, 2364),
        kids = listOf(
            F(id = IG + "clips_viewer_container", bounds = box(0, 159, W, 2184), kids = listOf(
                F(id = IG + "clips_viewer_view_pager", cls = "androidx.viewpager.widget.ViewPager", bounds = box(0, 159, W, 2184), kids = listOf(
                    F(id = IG + "clips_author_username", text = author, bounds = box(150, 1910, 330, 1955), clickable = true),
                )),
            )),
            igTabsEs("clips"),
        ),
    )

    fun igChat() = F(
        kids = listOf(
            F(id = IG + "direct_inbox_action_bar", bounds = box(0, 0, W, 150)),
            F(id = IG + "row_thread_composer_edittext", bounds = box(0, 2250, W, 2400), editable = true),
        ),
    )

    // ---------------- YouTube ----------------
    private const val YT = "com.google.android.youtube:id/"

    fun ytShorts() = F(kids = listOf(F(id = YT + "reel_recycler", bounds = box(0, 0, W, 2250), kids = listOf(
        F(id = YT + "reel_player_page_container", bounds = box(0, 0, W, 2250)),
    ))))

    /** A normal video: the watch page, a different set of ids. */
    fun ytWatch() = F(kids = listOf(
        F(id = YT + "player_fragment_container", bounds = box(0, 0, W, 700)),
        F(id = YT + "watch_list", bounds = box(0, 700, W, 2400)),
    ))

    /** Home with a Shorts shelf: Shorts thumbnails, small. */
    fun ytHomeShelf() = F(kids = listOf(
        F(id = YT + "results", bounds = box(0, 150, W, 2250), kids = listOf(
            F(id = YT + "reel_player_page_container", bounds = box(20, 900, 520, 1700)),
        )),
    ))

    // ---------------- TikTok ----------------
    private fun ttRail() = listOf(
        F(desc = "Like video. 12.3K likes", bounds = box(950, 1300, 1060, 1420), clickable = true),
        F(desc = "Comment. 220 comments", bounds = box(950, 1460, 1060, 1580), clickable = true),
        F(desc = "Favorites. 1.2K", bounds = box(950, 1620, 1060, 1740), clickable = true),
        F(desc = "Share video. 400 shares", bounds = box(950, 1780, 1060, 1900), clickable = true),
    )

    private fun ttBottom(selected: String) = F(bounds = box(0, 2260, W, 2400), kids = listOf(
        F(desc = "Home", bounds = box(0, 2260, 216, 2400), clickable = true, selected = selected == "home"),
        F(desc = "Friends", bounds = box(216, 2260, 432, 2400), clickable = true, selected = selected == "friends"),
        F(desc = "Create", bounds = box(432, 2260, 648, 2400), clickable = true),
        F(desc = "Inbox", bounds = box(648, 2260, 864, 2400), clickable = true, selected = selected == "inbox"),
        F(desc = "Profile", bounds = box(864, 2260, W, 2400), clickable = true, selected = selected == "profile"),
    ))

    fun ttForYou() = F(kids = listOf(
        F(cls = "androidx.viewpager.widget.ViewPager", bounds = box(0, 0, W, 2260), kids = ttRail() + listOf(
            F(text = "@dancer_42", bounds = box(40, 1950, 400, 2000)),
        )),
        F(bounds = box(0, 80, W, 200), kids = listOf(
            F(desc = "Following", bounds = box(300, 100, 520, 180), clickable = true),
            F(desc = "For You", bounds = box(560, 100, 780, 180), clickable = true, selected = true),
        )),
        ttBottom("home"),
    ))

    fun ttInbox() = F(kids = listOf(
        F(text = "Activity", bounds = box(0, 80, W, 200)),
        F(cls = "androidx.recyclerview.widget.RecyclerView", bounds = box(0, 200, W, 2260), kids = listOf(
            F(text = "New followers", bounds = box(40, 220, 600, 300)),
        )),
        ttBottom("inbox"),
    ))

    /** A video sent in a chat: "Back to chat", no tab bar. */
    fun ttDmVideo(handle: String = "@friend_a") = F(kids = listOf(
        F(desc = "Back to chat", bounds = box(20, 90, 140, 200), clickable = true),
        F(bounds = box(0, 0, W, H), kids = ttRail() + listOf(F(text = handle, bounds = box(40, 1950, 400, 2000)))),
    ))

    /** A video opened from a profile grid: full screen, no tabs. */
    fun ttProfileVideo(handle: String = "@someone") = F(kids = listOf(
        F(desc = "Back", bounds = box(20, 90, 140, 200), clickable = true),
        F(bounds = box(0, 0, W, H), kids = ttRail() + listOf(F(text = handle, bounds = box(40, 1950, 400, 2000)))),
    ))

    // ---------------- Facebook ----------------
    private fun fbTabs(selected: String) = F(bounds = box(0, 150, W, 300), kids = listOf(
        F(desc = "Home, tab 1 of 6", bounds = box(0, 160, 180, 290), clickable = true, selected = selected == "home"),
        F(desc = "Reels, tab 2 of 6", bounds = box(180, 160, 360, 290), clickable = true, selected = selected == "reels"),
        F(desc = "Friends, tab 3 of 6", bounds = box(360, 160, 540, 290), clickable = true, selected = selected == "friends"),
        F(desc = "Marketplace, tab 4 of 6", bounds = box(540, 160, 720, 290), clickable = true),
        F(desc = "Notifications, tab 5 of 6", bounds = box(720, 160, 900, 290), clickable = true),
        F(desc = "Menu, tab 6 of 6", bounds = box(900, 160, W, 290), clickable = true),
    ))

    /** A reel opened from the feed: the full-screen "Reel by" button over a SurfaceView. */
    fun fbReel(author: String = "Alice") = F(kids = listOf(
        F(cls = "android.widget.Button", desc = "Reel by $author", bounds = FULL, clickable = true, kids = listOf(
            F(cls = "android.view.SurfaceView", bounds = FULL),
            F(text = "$author · Original audio", bounds = box(40, 2000, 700, 2060)),
        )),
    ))

    /** The feed with a reel card inside the list (not the player). */
    fun fbFeed() = F(kids = listOf(
        fbTabs("home"),
        F(id = "android:id/list", bounds = box(0, 300, W, H), kids = listOf(
            F(cls = "android.widget.Button", desc = "Reel by Bob", bounds = box(0, 300, W, 2350), kids = listOf(
                F(cls = "android.view.SurfaceView", bounds = box(0, 300, W, 2350)),
            )),
        )),
    ))

    fun fbReelsTab() = F(kids = listOf(
        fbTabs("reels"),
        F(cls = "android.view.SurfaceView", bounds = box(0, 300, W, H)),
    ))

    // ---------------- Snapchat ----------------
    private const val SC = "com.snapchat.android:id/"

    fun snapSpotlight() = F(kids = listOf(F(id = SC + "spotlight_container", bounds = FULL)))

    fun snapSpotlightTab() = F(kids = listOf(
        F(id = SC + "ngs_navigation_bar", bounds = box(0, 2250, W, 2400), kids = listOf(
            F(id = SC + "ngs_chat_icon_container", bounds = box(0, 2250, 216, 2400)),
            F(id = SC + "ngs_spotlight_icon_container", bounds = box(864, 2250, W, 2400), selected = true),
        )),
    ))

    /** The fallback: opera viewer with the right rail (favorite + 2 more buttons). */
    fun snapOpera() = F(kids = listOf(
        F(id = SC + "opera_viewer", bounds = FULL, kids = listOf(
            F(bounds = box(900, 900, 1060, 1900), kids = listOf(
                F(id = SC + "favorite", bounds = box(920, 950, 1040, 1070), clickable = true),
                F(id = SC + "comment", bounds = box(920, 1200, 1040, 1320), clickable = true),
                F(id = SC + "share", bounds = box(920, 1450, 1040, 1570), clickable = true),
            )),
        )),
    ))

    /** A friend's story: the opera viewer without the Spotlight rail. */
    fun snapStory() = F(kids = listOf(F(id = SC + "opera_viewer", bounds = FULL)))

    fun snapChat() = F(kids = listOf(
        F(id = SC + "chat_message_list", bounds = box(0, 200, W, 2200)),
        F(id = SC + "chat_input_text_field", bounds = box(0, 2200, W, 2400), editable = true),
    ))

    // ---------------- Settings (strict mode's guard) ----------------
    fun settingsAppInfo(app: String) = F(kids = listOf(
        F(text = "App info", bounds = box(0, 100, W, 200)),
        F(text = app, bounds = box(0, 400, W, 480)),
        F(text = "Open", bounds = box(0, 600, 360, 700), clickable = true),
        F(text = "Uninstall", bounds = box(360, 600, 720, 700), clickable = true),
        F(text = "Force stop", bounds = box(720, 600, W, 700), clickable = true),
    ))

    fun settingsDeviceAdmin() = F(kids = listOf(
        F(text = "Shield", bounds = box(0, 300, W, 380)),
        F(text = "Activate this admin app will allow Shield to perform the following operations:", bounds = box(0, 400, W, 600)),
        F(text = "Deactivate this device admin app", bounds = box(0, 2200, W, 2300), clickable = true),
    ))

    fun settingsAccessibilityPage() = F(kids = listOf(
        F(text = "Shield", bounds = box(0, 100, W, 200)),
        F(text = "Use Shield", bounds = box(0, 400, 900, 480)),
        F(cls = "android.widget.Switch", bounds = box(900, 400, W, 480), checked = true, clickable = true),
    ))

    fun settingsWifi() = F(kids = listOf(
        F(text = "Internet", bounds = box(0, 100, W, 200)),
        F(text = "Wi-Fi", bounds = box(0, 300, W, 380)),
    ))

    fun uninstallDialog(app: String) = F(kids = listOf(
        F(text = app, bounds = box(100, 900, 980, 980)),
        F(text = "Do you want to uninstall this app?", bounds = box(100, 1000, 980, 1100)),
        F(text = "Cancel", bounds = box(500, 1200, 700, 1300), clickable = true),
        F(text = "OK", bounds = box(750, 1200, 950, 1300), clickable = true),
    ))
}
