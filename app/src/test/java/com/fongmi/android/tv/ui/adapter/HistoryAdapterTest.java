package com.fongmi.android.tv.ui.adapter;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.xml.parsers.DocumentBuilderFactory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import com.fongmi.android.tv.testutil.SourcePaths;

public class HistoryAdapterTest {

    private static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";
    private static final String APP_NS = "http://schemas.android.com/apk/res-auto";

    @Test
    public void historyCardsShowPlaybackProgressAndTime() throws Exception {
        String layout = read(findLeanbackResPath().resolve(Path.of("layout", "adapter_vod.xml")));
        String mobileLayout = read(findMobileResPath().resolve(Path.of("layout", "adapter_vod.xml")));
        String adapter = read(findMainJavaPath().resolve(Path.of("com", "fongmi", "android", "tv", "ui", "adapter", "HistoryAdapterTv.java")));
        String mobileAdapter = read(findMainJavaPath().resolve(Path.of("com", "fongmi", "android", "tv", "ui", "adapter", "HistoryAdapterPhone.java")));
        String presenter = read(resolveSideTv(findLeanbackJavaPath(), Path.of("com", "fongmi", "android", "tv", "ui", "presenter", "HistoryPresenter.java")));
        String keepAdapter = read(findMainJavaPath().resolve(Path.of("com", "fongmi", "android", "tv", "ui", "adapter", "KeepAdapterTv.java")));
        String mobileKeepAdapter = read(findMainJavaPath().resolve(Path.of("com", "fongmi", "android", "tv", "ui", "adapter", "KeepAdapterPhone.java")));
        String mobileHistoryActivity = read(findMainJavaPath().resolve(Path.of("com", "fongmi", "android", "tv", "ui", "activity", "HistoryActivity.java")));
        String mobileKeepActivity = read(findMainJavaPath().resolve(Path.of("com", "fongmi", "android", "tv", "ui", "activity", "KeepActivity.java")));
        // T9-2：findMarqueeRange 的两个逐字副本已提到 BaseActivity，滚动区间的实现
        // 现在只在一个地方存在，断言必须跟着搬到它的宿主，否则「两个 activity 都含有
        // findViewById(R.id.history_info)」这条断言会永久红。
        String marqueeHost = read(findMainJavaPath().resolve(Path.of("com", "fongmi", "android", "tv", "ui", "base", "BaseActivity.java")));
        String historyBean = read(findMainJavaPath().resolve(Path.of("com", "fongmi", "android", "tv", "bean", "History.java")));
        String tmdbDetailActivity = read(findMainJavaPath().resolve(Path.of("com", "fongmi", "android", "tv", "ui", "activity", "TmdbDetailActivity.java")));

        assertHistoryCardLayout("TV", layout);
        assertHistoryCardLayout("mobile", mobileLayout);
        assertMobileEpisodeLineUsesTheWallpaperForegroundRole(mobileLayout);
        assertMobileDeleteOverlayIsCentered(mobileLayout, mobileAdapter);
        assertBindsPlaybackProgress("TV history page", adapter);
        assertBindsPlaybackProgress("mobile history page", mobileAdapter);
        assertMobileHistoryDoesNotRenderBelowPosterTime(mobileLayout, mobileAdapter);
        assertBindsPlaybackProgress("TV home recent row", presenter);
        assertHidesHistoryOnlyViews("TV keep page", keepAdapter);
        assertHidesHistoryOnlyViews("mobile keep page", mobileKeepAdapter);
        assertFocusMarquee("TV history page", adapter);
        assertFocusMarquee("TV home recent row", presenter);
        assertFocusMarquee("TV keep page", keepAdapter);
        assertVisibleMobileMarquee("mobile history page", mobileAdapter, mobileHistoryActivity, marqueeHost);
        assertVisibleMobileMarquee("mobile keep page", mobileKeepAdapter, mobileKeepActivity, marqueeHost);
        assertPersistsTmdbScrapedHistoryLabels("TMDB detail playback", tmdbDetailActivity);
        assertTrue("History model must format playback time from current position and duration",
                historyBean.contains("public boolean hasPlaybackTime()")
                        && historyBean.contains("return Util.timeMs(position) + \" / \" + Util.timeMs(duration);"));
    }

    private static void assertHistoryCardLayout(String owner, String layout) throws Exception {
        Element root = parseLayout(layout);
        Element progress = findById(root, "@+id/progress");
        Element info = findById(root, "@+id/history_info");
        Element site = findById(root, "@+id/site");
        Element playback = findById(root, "@+id/playback");
        Element name = findById(root, "@+id/name");
        Element remark = findById(root, "@+id/remark");

        assertTrue(owner + " shared vod card must expose a playback progress bar",
                "@+id/image".equals(androidAttribute(progress, "layout_below"))
                        && "2dp".equals(progress.getAttributeNS(APP_NS, "trackThickness")));
        assertTrue(owner + " shared vod card must place title and episode in a two-line info area below the poster",
                "@+id/progress".equals(androidAttribute(info, "layout_below"))
                        && "vertical".equals(androidAttribute(info, "orientation"))
                        && "@drawable/shape_vod_name".equals(androidAttribute(info, "background"))
                        && name.getParentNode() == info
                        && remark.getParentNode() == info
                        && childElementIndex(info, name) < childElementIndex(info, remark));
        assertTrue(owner + " episode text must be plain secondary text rather than a tag",
                androidAttribute(remark, "background").isEmpty()
                        && "center".equals(androidAttribute(remark, "gravity")));
        assertTrue(owner + " playback time must remain a single tag on the poster",
                "@+id/image".equals(androidAttribute(playback, "layout_alignStart"))
                        && "@+id/image".equals(androidAttribute(playback, "layout_alignBottom"))
                        && "@drawable/shape_vod_remark".equals(androidAttribute(playback, "background")));
        assertStaticEllipsis(owner + " source tag", site);
        assertStaticEllipsis(owner + " playback tag", playback);
        assertStaticEllipsis(owner + " title", name);
        assertStaticEllipsis(owner + " episode", remark);
    }

    private static void assertMobileDeleteOverlayIsCentered(String layout, String adapter) throws Exception {
        Element root = parseLayout(layout);
        Element image = findById(root, "@+id/image");
        Element site = findById(root, "@+id/site");
        Element delete = findById(root, "@+id/delete");
        assertTrue("mobile delete overlay must span the card instead of becoming a clipped fixed-size dot",
                delete.getParentNode() == root
                        && "wrap_content".equals(androidAttribute(delete, "layout_width"))
                        && "wrap_content".equals(androidAttribute(delete, "layout_height"))
                        && "@+id/image".equals(androidAttribute(delete, "layout_alignStart"))
                        && "@+id/image".equals(androidAttribute(delete, "layout_alignTop"))
                        && "@+id/image".equals(androidAttribute(delete, "layout_alignEnd"))
                        && "@+id/history_info".equals(androidAttribute(delete, "layout_alignBottom")));
        assertTrue("mobile delete overlay must dim the card and center the full white trash icon",
                "@color/webhtv_color_player_scrim".equals(androidAttribute(delete, "background"))
                        && "center".equals(androidAttribute(delete, "scaleType"))
                        && "@drawable/ic_vod_delete".equals(androidAttribute(delete, "src"))
                        && "@style/Vod.Grid.Large".equals(delete.getAttributeNS(APP_NS, "shapeAppearanceOverlay")));
        assertTrue("mobile delete overlay must render above the poster and below the source label",
                childElementIndex(root, image) < childElementIndex(root, delete)
                        && childElementIndex(root, delete) < childElementIndex(root, site));
        assertTrue("mobile delete mode must keep a distinct episode name visible",
                adapter.contains("binding.remark.setVisibility(same ? View.INVISIBLE : View.VISIBLE);"));
    }

    private static void assertHidesHistoryOnlyViews(String owner, String source) {
        assertTrue(owner + " reuses the card layout and must hide the history-only progress bar and time label",
                source.contains("holder.binding.progress.setVisibility(View.GONE);")
                        && source.contains("holder.binding.playback.setVisibility(View.GONE);"));
    }

    private static void assertBindsPlaybackProgress(String owner, String source) {
        assertTrue(owner + " must render the stored history title and episode text",
                source.contains("binding.name.setText(item.getVodName());")
                        && source.contains("binding.remark.setText"));
        assertTrue(owner + " must calculate duration from history",
                source.contains("Math.max(0, item.getDuration())"));
        assertTrue(owner + " must calculate position from history",
                source.contains("Math.max(0, item.getPosition())"));
        assertTrue(owner + " must set the progress max from duration",
                source.contains("binding.progress.setMax(duration > 0 ? duration : 1);"));
        assertTrue(owner + " must clamp progress to the duration",
                source.contains("binding.progress.setProgress(duration > 0 ? Math.min(progress, duration) : 0"));
        assertTrue(owner + " must bind the playback time label",
                source.contains("binding.playback.setText(item.getPlaybackTimeText());")
                        && source.contains("binding.playback.setVisibility(")
                        && source.contains("item.hasPlaybackTime()")
                        && source.contains("!delete && item.hasPlaybackTime()"));
        assertTrue(owner + " must keep the second metadata line aligned when no distinct episode exists",
                source.contains("binding.remark.setVisibility(delete || same ? View.INVISIBLE : View.VISIBLE);")
                        || source.contains("binding.remark.setVisibility(same ? View.INVISIBLE : View.VISIBLE);"));
    }

    private static void assertMobileHistoryDoesNotRenderBelowPosterTime(String layout, String adapter) throws Exception {
        Element root = parseLayout(layout);
        assertTrue("mobile history card must not declare a below-poster watched-time line",
                !layout.contains("historyProgress")
                        && !adapter.contains("historyProgress")
                        && !adapter.contains("HistoryProgressFormatter")
                        && !adapter.contains("R.string.history_watched_time"));
        Element info = findById(root, "@+id/history_info");
        Element playback = findById(root, "@+id/playback");
        assertTrue("mobile history card info area must keep exactly the title and episode lines",
                elementChildCount(info) == 2
                        && "@+id/name".equals(androidAttribute((Element) info.getChildNodes().item(firstElementIndex(info)), "id"))
                        && "@+id/remark".equals(androidAttribute((Element) info.getChildNodes().item(lastElementIndex(info)), "id")));
        assertTrue("mobile history card must keep the poster playback tag as the only watched-time display",
                "@+id/image".equals(androidAttribute(playback, "layout_alignBottom"))
                        && playback.getParentNode() == root
                        && childElementIndex(root, playback) < childElementIndex(root, info));
    }

    /**
     * The mobile episode line sits on the shared info fill ({@code shape_vod_name},
     * #33000000 over the app wallpaper), whose darkness does not depend on the palette, so
     * it needs the palette-independent light role that the title line already uses.
     *
     * <p>Commit f63b0a81bc moved it from {@code @color/white_70} onto
     * {@code ?attr/colorOnSurfaceVariant}, which resolves to #44474F in the day table: the
     * reported "episode number is unreadable on the history page" measured 1.4:1 against
     * the wallpaper card fill. The sibling list row ({@code adapter_vod_list.xml}) already
     * paints both of its lines with this role.
     */
    private static void assertMobileEpisodeLineUsesTheWallpaperForegroundRole(String layout) throws Exception {
        Element remark = findById(parseLayout(layout), "@+id/remark");
        assertEquals("mobile history episode line must use the palette-independent wallpaper foreground",
                "?attr/webhtvColorOnWallpaper", androidAttribute(remark, "textColor"));
        assertEquals("mobile history title line must stay on the same palette-independent role",
                "?attr/webhtvColorOnWallpaper", androidAttribute(findById(parseLayout(layout), "@+id/name"), "textColor"));
    }

    private static int elementChildCount(Element parent) {
        int count = 0;
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            if (nodes.item(i).getNodeType() == Node.ELEMENT_NODE) count++;
        }
        return count;
    }

    private static int firstElementIndex(Element parent) {
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            if (nodes.item(i).getNodeType() == Node.ELEMENT_NODE) return i;
        }
        return -1;
    }

    private static int lastElementIndex(Element parent) {
        NodeList nodes = parent.getChildNodes();
        int last = -1;
        for (int i = 0; i < nodes.getLength(); i++) {
            if (nodes.item(i).getNodeType() == Node.ELEMENT_NODE) last = i;
        }
        return last;
    }

    @Test
    public void mobileHistoryCardDoesNotRepeatWatchedTimeBelowThePoster() throws Exception {
        assertMobileHistoryDoesNotRenderBelowPosterTime(
                read(findMobileResPath().resolve(Path.of("layout", "adapter_vod.xml"))),
                read(findMainJavaPath().resolve(Path.of("com", "fongmi", "android", "tv", "ui", "adapter", "HistoryAdapterPhone.java"))));
    }

    @Test
    public void removedBelowPosterTimeHasNoLeftoverProductionReferences() throws Exception {
        Path mainJava = findMainJavaPath().resolve(Path.of("com", "fongmi", "android", "tv", "utils", "HistoryProgressFormatter.java"));
        assertFalse("mobile-only below-poster time formatter must be gone once its last caller is removed",
                Files.exists(mainJava));
        String source = read(findMainJavaPath().resolve(Path.of("com", "fongmi", "android", "tv", "ui", "adapter", "HistoryAdapterPhone.java")))
                + read(findMainJavaPath().resolve(Path.of("com", "fongmi", "android", "tv", "ui", "adapter", "HistoryAdapterTv.java")))
                + read(resolveSideTv(findLeanbackJavaPath(), Path.of("com", "fongmi", "android", "tv", "ui", "presenter", "HistoryPresenter.java")));
        assertFalse("no history view may keep the removed below-poster time label",
                source.contains("historyProgress") || source.contains("history_watched_time"));
        String strings = read(findMainResPath().resolve(Path.of("values", "strings.xml")))
                + read(findMainResPath().resolve(Path.of("values-zh-rCN", "strings.xml")))
                + read(findMainResPath().resolve(Path.of("values-zh-rTW", "strings.xml")));
        assertFalse("removed below-poster time must not leave an unused localized string",
                strings.contains("history_watched_time"));
    }

    private static Element parseLayout(String layout) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder()
                .parse(new ByteArrayInputStream(layout.getBytes(StandardCharsets.UTF_8)))
                .getDocumentElement();
    }

    private static Element findById(Element root, String id) {
        if (id.equals(androidAttribute(root, "id"))) return root;
        NodeList nodes = root.getElementsByTagName("*");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            if (id.equals(androidAttribute(element, "id"))) return element;
        }
        throw new AssertionError("Missing layout view " + id);
    }

    private static String androidAttribute(Element element, String name) {
        return element.getAttributeNS(ANDROID_NS, name);
    }

    private static int childElementIndex(Element parent, Element child) {
        NodeList nodes = parent.getChildNodes();
        int index = 0;
        for (int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            if (node.getNodeType() != Node.ELEMENT_NODE) continue;
            if (node == child) return index;
            index++;
        }
        return -1;
    }


    private static void assertStaticEllipsis(String owner, Element element) {
        assertTrue(owner + " must stay static and truncate at the end",
                "end".equals(androidAttribute(element, "ellipsize"))
                        && "true".equals(androidAttribute(element, "singleLine")));
        assertTrue(owner + " must not run an independent marquee animation",
                androidAttribute(element, "marqueeRepeatLimit").isEmpty()
                        && androidAttribute(element, "scrollHorizontally").isEmpty());
    }

    private static void assertFocusMarquee(String owner, String source) {
        assertTrue(owner + " must run title and episode marquee only while its card has focus",
                source.contains("setMarquee(hasFocus);")
                        && source.contains("binding.name.setSelected(active);")
                        && source.contains("binding.remark.setSelected(active);"));
        assertFalse(owner + " must not animate source and playback labels",
                source.contains("binding.site.setSelected(true);")
                        || source.contains("binding.playback.setSelected(true);"));
    }

    private static void assertVisibleMobileMarquee(String owner, String adapter, String activity, String marqueeHost) {
        // 手机历史/收藏标题已改静态省略号：不再有可见区间跑马灯接线。
        assertTrue(owner + " adapter must not run a visible-range marquee",
                !adapter.contains("setMarqueeRange") && !adapter.contains("setSelected(active)"));
        assertTrue(owner + " activity must not wire scroll-state marquee ranges",
                !activity.contains("setMarqueeRange") && !activity.contains("findMarqueeRange("));
        assertTrue(owner + " host must not keep the marquee range helper",
                !marqueeHost.contains("findMarqueeRange"));
    }

    private static void assertPersistsTmdbScrapedHistoryLabels(String owner, String source) {
        assertTrue(owner + " must save scraped TMDB title and episode label into history",
                source.contains("history.setVodName(playbackHistoryName());")
                        && source.contains("history.setVodRemarks(historyEpisodeTitle(item));"));
        assertTrue(owner + " must refresh existing history entries with scraped TMDB labels",
                source.contains("saved.setVodName(playbackHistoryName());")
                        && source.contains("saved.setVodRemarks(title);"));
    }

    /** 读文件；路径不存在时交给 SourcePaths 补 Tv/Phone 后缀（见 sourcePath 的注释）。 */
    private static String read(Path path) throws Exception {
        if (!Files.exists(path)) path = SourcePaths.resolve(path.toString());
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static Path findLeanbackJavaPath() {
        // 4.6-c6：flavour 源集已合并进 main，两侧实现改名为 XxxTv / XxxPhone。
        // 这里返回 main 根，真正的按侧选择由 resolveSideTv 完成。
        Path moduleRelative = Path.of("src", "main", "java");
        return Files.exists(moduleRelative) ? moduleRelative : Path.of("src", "main", "java");
    }

    /**
     * 先按原名找，找不到再试加 Tv 后缀的版本（c6 拆名的产物）。
     * 只用于测试读取源码，两个候选都基于 app/src/main/java。
     */
    private static Path resolveSideTv(Path dir, Path relative) {
        // c6 之后裸名可能是只做分派的转发壳，后缀版才是实现；先试后缀。
        Path direct = dir.resolve(relative);
        String name = relative.getFileName().toString();
        if (name.endsWith(".java")) {
            String stem = name.substring(0, name.length() - 5);
            Path alt = direct.resolveSibling(stem + "Tv.java");
            if (Files.exists(alt)) return alt;
        }
        return direct;
    }


    private static Path findLeanbackResPath() {
        Path moduleRelative = Path.of("src", "main", "res");
        if (Files.exists(moduleRelative)) return moduleRelative;
        return Path.of("src", "leanback", "res");
    }

    /**
     * 先按原名找，找不到再试加 Phone 后缀的版本（c6 拆名的产物）。
     * 只用于测试读取源码，两个候选都基于 app/src/main/java。
     */
    private static Path resolveSidePhone(Path dir, Path relative) {
        // c6 之后裸名可能是只做分派的转发壳，后缀版才是实现；先试后缀。
        Path direct = dir.resolve(relative);
        String name = relative.getFileName().toString();
        if (name.endsWith(".java")) {
            String stem = name.substring(0, name.length() - 5);
            Path alt = direct.resolveSibling(stem + "Phone.java");
            if (Files.exists(alt)) return alt;
        }
        return direct;
    }


    private static Path findMobileResPath() {
        Path moduleRelative = Path.of("src", "main", "res");
        if (Files.exists(moduleRelative)) return moduleRelative;
        return Path.of("src", "mobile", "res");
    }

    private static Path findMainResPath() {
        Path moduleRelative = Path.of("src", "main", "res");
        if (Files.exists(moduleRelative)) return moduleRelative;
        return Path.of("src", "main", "res");
    }

    private static Path findMainJavaPath() {
        Path moduleRelative = Path.of("src", "main", "java");
        if (Files.exists(moduleRelative)) return moduleRelative;
        return Path.of("src", "main", "java");
    }
}
