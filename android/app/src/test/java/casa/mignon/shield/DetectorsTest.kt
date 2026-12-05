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

    @Test fun instagramReelOpenedFromAFeedPostPlays() {
        val v = InstagramDetector(r.instagram, r.single).detect(listOf(Fx.igReelsViewer()), 1000)
        assertEquals(Seen.ALLOWED, v.seen)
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

    @Test fun instagramReelFromSearchPlaysThenASwipeOfThePagerBlocks() {
        val d = InstagramDetector(r.instagram, r.single)
        assertEquals(Seen.ALLOWED, d.detect(listOf(Fx.igSearchReel()), 1000).seen)
        assertTrue(d.wantsScroll)
        // The comments list scrolling is not a swipe
        d.onScroll(1200, 900, 1500, 0, "androidx.recyclerview.widget.RecyclerView")
        assertEquals(Seen.ALLOWED, d.detect(listOf(Fx.igSearchReel()), 1300).seen)
        // The reels pager moves 400 px of 1995 (20 %): the next reel, even by the same author
        d.onScroll(2500, 400, 1995, 0, "androidx.viewpager.widget.ViewPager")
        val v = d.detect(listOf(Fx.igSearchReel()), 2600)
        assertEquals(Seen.SHORT, v.seen)
        assertEquals(Act.Back, v.act)
    }

    @Test fun instagramReelFromSearchBlocksWhenThePagerIndexChanges() {
        val d = InstagramDetector(r.instagram, r.single)
        assertEquals(Seen.ALLOWED, d.detect(listOf(Fx.igSearchReel()), 1000).seen)
        d.onScroll(1100, 0, 1995, 3, "androidx.viewpager.widget.ViewPager")
        d.onScroll(2000, 0, 1995, 4, "androidx.viewpager.widget.ViewPager")
        assertEquals(Seen.SHORT, d.detect(listOf(Fx.igSearchReel()), 2100).seen)
    }

    @Test fun instagramReelFromSearchBlocksWhenTheAuthorChanges() {
        val d = InstagramDetector(r.instagram, r.single)
        assertEquals(Seen.ALLOWED, d.detect(listOf(Fx.igSearchReel("forrtnite")), 1000).seen)
        assertEquals(Seen.SHORT, d.detect(listOf(Fx.igSearchReel("someone_else")), 4000).seen)
    }

    @Test fun instagramAfterABlockTheNextReelOpenedPlays() {
        val d = InstagramDetector(r.instagram, r.single)
        d.detect(listOf(Fx.igSearchReel("a")), 1000)
        assertEquals(Seen.SHORT, d.detect(listOf(Fx.igSearchReel("b")), 4000).seen)
        // Back on the Search grid, then another reel tapped at once
        assertEquals(Seen.NONE, d.detect(listOf(Fx.igHomeEs()), 4900).seen)
        assertEquals(Seen.ALLOWED, d.detect(listOf(Fx.igSearchReel("c")), 5200).seen)
    }

    @Test fun instagramReelsTabFromThePhoneIsBlocked() {
        val d = InstagramDetector(r.instagram, r.single)
        val v = d.detect(listOf(Fx.igReelsTabEs()), 1000)
        assertEquals(Seen.SHORT, v.seen)
        assertEquals("com.instagram.android:id/direct_tab", (v.act as Act.Click).node.id)
        assertEquals(Seen.NONE, d.detect(listOf(Fx.igHomeEs()), 2000).seen)
        assertEquals(Seen.NONE, d.detect(listOf(Fx.igProfileEs()), 3000).seen)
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
        d.onScroll(1200, 0, 2400, 0, null)
        d.onScroll(1300, 0, 2400, 1, null) // the pager moved to the next item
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
