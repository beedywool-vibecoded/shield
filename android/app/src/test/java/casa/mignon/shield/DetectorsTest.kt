package casa.mignon.shield

import casa.mignon.shield.detect.Act
import casa.mignon.shield.detect.FacebookDetector
import casa.mignon.shield.detect.Guard
import casa.mignon.shield.detect.InstagramDetector
import casa.mignon.shield.detect.Seen
import casa.mignon.shield.detect.SnapchatDetector
import casa.mignon.shield.detect.TikTokDetector
import casa.mignon.shield.detect.YouTubeDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectorsTest {
    private val r = Fx.rules

    @Test fun rulesFileReads() {
        assertTrue(r.version >= 1)
        assertEquals(casa.mignon.shield.detect.Platform.TIKTOK, r.platformOf("com.ss.android.ugc.trill"))
    }

    // ---------------- Instagram ----------------

    @Test fun instagramReelsViewerGoesBack() {
        val v = InstagramDetector(r.instagram, r.single).detect(listOf(Fx.igReelsViewer()), 1000)
        assertEquals(Seen.SHORT, v.seen)
        assertEquals(Act.Back, v.act)
    }

    @Test fun instagramReelsTabOpensMessages() {
        val v = InstagramDetector(r.instagram, r.single).detect(listOf(Fx.igReelsTab()), 1000)
        assertEquals(Seen.SHORT, v.seen)
        val click = v.act as Act.Click
        assertEquals("com.instagram.android:id/direct_tab", click.node.id)
    }

    @Test fun instagramFeedWithASmallReelIsLeftAlone() {
        assertEquals(Seen.NONE, InstagramDetector(r.instagram, r.single).detect(listOf(Fx.igFeed()), 1000).seen)
        assertEquals(Seen.NONE, InstagramDetector(r.instagram, r.single).detect(listOf(Fx.igChat()), 1000).seen)
    }

    @Test fun instagramReelFromAChatPlaysUntilTheAuthorChanges() {
        val d = InstagramDetector(r.instagram, r.single)
        assertEquals(Seen.ALLOWED, d.detect(listOf(Fx.igDmReel("bob")), 1000).seen)
        assertEquals(Seen.ALLOWED, d.detect(listOf(Fx.igDmReel("bob")), 1500).seen)
        // The author line loads late once: tolerated in the first 1.5 s
        assertEquals(Seen.ALLOWED, d.detect(listOf(Fx.igDmReel("bob_real")), 1800).seen)
        // A swipe to someone else's reel
        val v = d.detect(listOf(Fx.igDmReel("carol")), 4000)
        assertEquals(Seen.SHORT, v.seen)
        assertEquals(Act.Back, v.act)
    }

    @Test fun instagramReelFromALinkPlaysOnceThenASwipeBlocks() {
        val d = InstagramDetector(r.instagram, r.single)
        d.onWindow(1000, "com.instagram.urlhandlers.clips.ClipsUrlHandlerActivity")
        assertEquals(Seen.ALLOWED, d.detect(listOf(Fx.igReelsViewer("dave")), 2000).seen)
        assertTrue(d.wantsScroll)
        d.onScroll(2500, 400, 2250, 0) // 400 px of 2250 = 17 % of the pager
        assertEquals(Seen.SHORT, d.detect(listOf(Fx.igReelsViewer("dave")), 2600).seen)
    }

    @Test fun instagramLinkArmingExpires() {
        val d = InstagramDetector(r.instagram, r.single)
        d.onWindow(1000, "com.instagram.urlhandlers.media.MediaUrlHandlerActivity")
        assertEquals(Seen.SHORT, d.detect(listOf(Fx.igReelsViewer()), 7000).seen)
    }

    // ---------------- YouTube ----------------

    @Test fun youtubeShortsGoBackNormalVideosStay() {
        val d = YouTubeDetector(r.youtube)
        assertEquals(Act.Back, d.detect(listOf(Fx.ytShorts()), 0).act)
        assertEquals(Seen.NONE, d.detect(listOf(Fx.ytWatch()), 0).seen)
        assertEquals(Seen.NONE, d.detect(listOf(Fx.ytHomeShelf()), 0).seen)
    }

    // ---------------- TikTok ----------------

    @Test fun tiktokForYouGoesToTheInbox() {
        val v = TikTokDetector(r.tiktok, r.single).detect(listOf(Fx.ttForYou()), 1000)
        assertEquals(Seen.SHORT, v.seen)
        assertEquals("Inbox", (v.act as Act.Click).node.desc)
    }

    @Test fun tiktokInboxIsAllowed() {
        assertEquals(Seen.NONE, TikTokDetector(r.tiktok, r.single).detect(listOf(Fx.ttInbox()), 1000).seen)
    }

    @Test fun tiktokTabLabelsAreNormalised() {
        assertEquals("for_you", r.tiktok.tabOf("For You, tab 2 of 2, selected"))
        assertEquals("inbox", r.tiktok.tabOf("Inbox, not selected"))
        assertEquals("following", r.tiktok.tabOf("Abonnements"))
        assertEquals(null, r.tiktok.tabOf("Like video"))
    }

    @Test fun tiktokVideoFromAChatPlaysUntilTheAuthorChanges() {
        val d = TikTokDetector(r.tiktok, r.single)
        assertEquals(Seen.ALLOWED, d.detect(listOf(Fx.ttDmVideo("@friend_a")), 1000).seen)
        assertEquals(Seen.ALLOWED, d.detect(listOf(Fx.ttDmVideo("@friend_a")), 1400).seen)
        val v = d.detect(listOf(Fx.ttDmVideo("@stranger")), 4000)
        assertEquals(Seen.SHORT, v.seen)
        // No tab bar on that screen: nothing allowed to click, so Home
        assertEquals(Act.Home, v.act)
    }

    @Test fun tiktokVideoFromAProfilePlaysThenASwipeGoesBack() {
        val d = TikTokDetector(r.tiktok, r.single)
        assertEquals(Seen.ALLOWED, d.detect(listOf(Fx.ttProfileVideo()), 1000).seen)
        d.onScroll(1200, 0, 2400, 0)
        d.onScroll(1300, 0, 2400, 1) // the pager moved to the next item
        val v = d.detect(listOf(Fx.ttProfileVideo()), 1400)
        assertEquals(Seen.SHORT, v.seen)
        assertEquals(Act.Back, v.act)
    }

    // ---------------- Facebook ----------------

    @Test fun facebookReelPlayerGoesBack() {
        val v = FacebookDetector(r.facebook, r.single).detect(listOf(Fx.fbReel()), 1000)
        assertEquals(Seen.SHORT, v.seen)
        assertEquals(Act.Back, v.act)
    }

    @Test fun facebookReelCardInTheFeedIsLeftAlone() {
        assertEquals(Seen.NONE, FacebookDetector(r.facebook, r.single).detect(listOf(Fx.fbFeed()), 1000).seen)
    }

    @Test fun facebookReelsTabTapsHome() {
        val v = FacebookDetector(r.facebook, r.single).detect(listOf(Fx.fbReelsTab()), 1000)
        assertEquals(Seen.SHORT, v.seen)
        val tap = v.act as Act.Tap
        assertEquals(90, tap.x)
        assertEquals(225, tap.y)
    }

    // ---------------- Snapchat ----------------

    @Test fun snapchatSpotlightGoesBack() {
        val d = SnapchatDetector(r.snapchat)
        assertEquals(Act.Back, d.detect(listOf(Fx.snapSpotlight()), 0).act)
        assertEquals(Act.Back, d.detect(listOf(Fx.snapSpotlightTab()), 0).act)
        assertEquals(Act.Back, d.detect(listOf(Fx.snapOpera()), 0).act)
    }

    @Test fun snapchatChatsAndStoriesStay() {
        val d = SnapchatDetector(r.snapchat)
        assertEquals(Seen.NONE, d.detect(listOf(Fx.snapChat()), 0).seen)
        assertEquals(Seen.NONE, d.detect(listOf(Fx.snapStory()), 0).seen)
    }

    @Test fun snapchatChecksEveryWindow() {
        assertEquals(Seen.SHORT, SnapchatDetector(r.snapchat).detect(listOf(Fx.snapChat(), Fx.snapSpotlight()), 0).seen)
    }

    // ---------------- Strict mode's guard ----------------

    @Test fun guardLeavesShieldsOwnPagesOnly() {
        val g = Guard(r.guard, "Shield")
        assertEquals(Act.Back, g.check("com.android.settings", Fx.settingsAppInfo("Shield")).act)
        assertEquals(Act.Back, g.check("com.android.settings", Fx.settingsDeviceAdmin()).act)
        assertEquals(Act.Back, g.check("com.android.settings", Fx.settingsAccessibilityPage()).act)
        assertEquals(Act.Back, g.check("com.google.android.packageinstaller", Fx.uninstallDialog("Shield")).act)
        // Other apps and other pages stay usable
        assertEquals(Seen.NONE, g.check("com.android.settings", Fx.settingsAppInfo("Chrome")).seen)
        assertEquals(Seen.NONE, g.check("com.android.settings", Fx.settingsWifi()).seen)
        assertEquals(Seen.NONE, g.check("com.google.android.packageinstaller", Fx.uninstallDialog("Chrome")).seen)
    }
}
