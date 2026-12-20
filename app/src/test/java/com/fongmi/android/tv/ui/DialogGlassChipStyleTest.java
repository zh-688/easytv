package com.fongmi.android.tv.ui;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import com.fongmi.android.tv.testutil.SourcePaths;

public class DialogGlassChipStyleTest {

    @Test
    public void theContrastGuardRejectsThePairThatShippedTheDefect() {
        double night = contrast("#E2E2E9", "#E6E6EA");
        assertTrue("the night onSurface/selected-chip pair must be rejected (measured "
                        + String.format(Locale.ROOT, "%.2f:1", night) + ")",
                night < 4.5);
        double day = contrast("#1A1C1E", "#383C73");
        assertTrue("the day onSurface/default-chip pair must be rejected (measured "
                        + String.format(Locale.ROOT, "%.2f:1", day) + ")",
                day < 4.5);
    }

    /**
     * The last {@code <solid>} fill of a chip drawable.
     *
     * <p>Both chip drawables declare their states in order, so the last fill is the one the
     * ordinary (unselected, enabled) chip paints: the raised face of
     * {@code shape_dialog_glass_chip_active} and the default item of
     * {@code selector_dialog_glass_chip}.
     */
    private static String lastSolidColor(String source) {
        String found = null;
        int at = 0;
        while ((at = source.indexOf("<solid android:color=\"", at)) >= 0) {
            int start = at + "<solid android:color=\"".length();
            int end = source.indexOf('"', start);
            if (end < 0) break;
            found = source.substring(start, end);
            at = end;
        }
        return found;
    }

    /** Drops XML comments so a documented colour name cannot satisfy a value assertion. */
    private static String withoutComments(String source) {
        return source.replaceAll("(?s)<!--.*?-->", "");
    }

    /**
     * The {@code android:color} of the last line carrying {@code marker}, or null.
     *
     * <p>The last rather than the first: a selector's final {@code <item>} is its default
     * state, which is the one an unselected chip resolves.
     */
    private static String lastColorForState(String source, String marker) {
        String found = null;
        for (String line : source.split("\n")) {
            if (!line.contains(marker)) continue;
            int at = line.indexOf("android:color=\"");
            if (at < 0) continue;
            int start = at + "android:color=\"".length();
            int end = line.indexOf('"', start);
            if (end > start) found = line.substring(start, end);
        }
        return found;
    }

    /** Resolves a {@code #RRGGBB} literal or a {@code @color/<name>} reference, or null. */
    private static String resolve(String value) throws Exception {
        if (value == null) return null;
        if (value.startsWith("#")) return value.matches("#[0-9A-Fa-f]{6,8}") ? value : null;
        if (!value.startsWith("@color/")) return null;
        String name = value.substring("@color/".length());
        String colors = readMainResource("values", "colors.xml");
        String marker = "<color name=\"" + name + "\">";
        int at = colors.indexOf(marker);
        if (at < 0) return null;
        int start = at + marker.length();
        int end = colors.indexOf('<', start);
        if (end < 0) return null;
        String resolved = colors.substring(start, end).trim();
        return resolved.startsWith("#") ? resolved : null;
    }

    /** WCAG 2.x relative-luminance contrast; alpha is dropped. */
    private static double contrast(String first, String second) {
        double a = luminance(first);
        double b = luminance(second);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private static double luminance(String hex) {
        String digits = hex.startsWith("#") ? hex.substring(1) : hex;
        if (digits.length() == 8) digits = digits.substring(2);
        double[] channels = new double[3];
        for (int i = 0; i < 3; i++) {
            double value = Integer.parseInt(digits.substring(i * 2, i * 2 + 2), 16) / 255.0;
            channels[i] = value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2];
    }

    @Test
    public void trackAdapterUsesActivatedStateForPersistentSelection() throws Exception {
        String adapter = read(findAppPath().resolve(Path.of("src", "main", "java", "com", "fongmi", "android", "tv", "ui", "adapter", "TrackAdapter.java")));

        assertTrue("track selection must use activated state so focus cannot erase the selected text color",
                adapter.contains("holder.text.setActivated(item.isSelected());"));
        assertTrue("selected state is reserved for transient focus and must not represent the playing track",
                !adapter.contains("holder.text.setSelected(item.isSelected());"));
    }

    @Test
    public void mobileTrackStyleSupportsPersistentActivatedState() throws Exception {
        String text = readMobileResource("color", "selector_control_sheet_text.xml");
        String background = readMobileResource("drawable", "selector_player_child_sheet_button.xml");

        assertTrue("mobile selected track text must react to the adapter activated state",
                text.contains("android:state_activated=\"true\""));
        assertTrue("mobile selected track background must react to the adapter activated state",
                background.contains("android:state_activated=\"true\""));
    }

    @Test
    public void mobileCategoryAndFilterDialogsShareTheCenterCardStyle() throws Exception {
        String category = readMobileResource("layout", "adapter_type_dialog.xml");
        String filter = readMobileResource("layout", "adapter_value.xml");

        assertTrue("category chips must use the light center-card selectors",
                usesChipLightSelectors(category));
        assertTrue("filter chips must use the same light center-card selectors",
                usesChipLightSelectors(filter));
        assertTrue("filter chips must preserve a stable 42dp touch target",
                filter.contains("android:layout_height=\"42dp\""));

        // 圆角卡只能有一层：Material 窗口背景已经是圆角面板，根布局再加
        // shape_center_card 会因内容内边距在四角露出第二层错位卡片。
        for (String layout : new String[]{"dialog_type.xml", "dialog_filter.xml"}) {
            String root = readMobileResource("layout", layout);
            assertFalse(layout + " root must not draw a second card over the dialog window",
                    root.contains("shape_center_card"));
        }
    }

    private static boolean usesChipLightSelectors(String layout) {
        return layout.contains("android:background=\"@drawable/selector_chip_light\"")
                && layout.contains("android:textColor=\"@color/selector_chip_light_text\"");
    }

    /** The {@code android:color} of the first {@code <stroke .../>} in a drawable, or null. */
    private static String strokeColor(String drawable) {
        int at = drawable.indexOf("<stroke");
        if (at < 0) return null;
        int end = drawable.indexOf("/>", at);
        if (end < 0) end = drawable.indexOf('>', at);
        if (end < 0) return null;
        int start = drawable.indexOf("android:color=\"", at);
        if (start < 0 || start > end) return null;
        start += "android:color=\"".length();
        return drawable.substring(start, drawable.indexOf('"', start));
    }

    /** The {@code android:color} on the line carrying {@code marker}, or null. */
    private static String colorOf(String source, String marker) {
        for (String line : source.split("\n")) {
            if (!line.contains(marker)) continue;
            int at = line.indexOf("android:color=\"");
            if (at < 0) continue;
            int start = at + "android:color=\"".length();
            int end = line.indexOf('"', start);
            if (end > start) return line.substring(start, end);
        }
        return null;
    }

    /** Alpha-composites a {@code #AARRGGBB}/{@code #RRGGBB} colour over an opaque one. */
    private static String compositeOver(String colour, String backdrop) {
        String digits = colour.startsWith("#") ? colour.substring(1) : colour;
        String back = backdrop.startsWith("#") ? backdrop.substring(1) : backdrop;
        if (back.length() == 8) back = back.substring(2);
        if (digits.length() <= 6) return "#" + digits;
        double alpha = Integer.parseInt(digits.substring(0, 2), 16) / 255.0;
        String rgb = digits.substring(2);
        StringBuilder out = new StringBuilder("#");
        for (int channel = 0; channel < 3; channel++) {
            int front = Integer.parseInt(rgb.substring(channel * 2, channel * 2 + 2), 16);
            int behind = Integer.parseInt(back.substring(channel * 2, channel * 2 + 2), 16);
            int value = (int) Math.round(alpha * front + (1 - alpha) * behind);
            out.append(String.format("%02X", Math.min(255, Math.max(0, value))));
        }
        return out.toString();
    }

    private static boolean usesControlSheetSelectors(String layout) {
        return layout.contains("android:background=\"@drawable/selector_control_sheet_button\"")
                && layout.contains("android:textColor=\"@color/selector_control_sheet_text\"");
    }

    private static int occurrences(String source, String value) {
        int count = 0;
        int index = 0;
        while ((index = source.indexOf(value, index)) >= 0) {
            count++;
            index += value.length();
        }
        return count;
    }

    private static String readMainResource(String type, String file) throws Exception {
        return read(findAppPath().resolve(Path.of("src", "main", "res", type, file)));
    }

    private static String readLeanbackResource(String type, String file) throws Exception {
        return read(findAppPath().resolve(Path.of("src", "main", "res", type, file)));
    }

    private static String readMobileResource(String type, String file) throws Exception {
        return read(findAppPath().resolve(Path.of("src", "main", "res", type, file)));
    }

    private static Path findAppPath() {
        return Files.exists(Path.of("src", "main")) ? Path.of(".") : Path.of("app");
    }

    /** 读文件；路径不存在时交给 SourcePaths 补 Tv/Phone 后缀（见 sourcePath 的注释）。 */
    private static String read(Path path) throws Exception {
        if (!Files.exists(path)) path = SourcePaths.resolve(path.toString());
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
