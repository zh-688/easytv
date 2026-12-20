package com.fongmi.android.tv.ui.dialog;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SiteDialogLayoutTest {

    @Test
    public void siteDialogUsesCenteredPanelInsteadOfFullScreen() throws Exception {
        String source = readLeanbackJava("SiteDialog.java");

        assertTrue("Site dialog window must be a centered panel, not a full-screen sheet",
                source.contains("params.gravity = Gravity.CENTER"));
        assertTrue("Site dialog window height must wrap its content",
                source.contains("params.height = WindowManager.LayoutParams.WRAP_CONTENT"));
        assertTrue("Site dialog window size must be applied through setLayout on TV devices",
                source.contains("window.setLayout(params.width, params.height);"));
        assertFalse("Site dialog must not fill the screen width",
                source.contains("params.width = WindowManager.LayoutParams.MATCH_PARENT"));
        assertFalse("Site dialog must not fill the screen height",
                source.contains("params.height = WindowManager.LayoutParams.MATCH_PARENT"));
    }

    @Test
    public void siteDialogLeavesSafeMarginsAndCapsItsWidth() throws Exception {
        String source = readLeanbackJava("SiteDialog.java");

        assertTrue("panel width must be a fraction of the screen so it never spans the full width",
                source.contains("screen * PANEL_WIDTH_RATIO"));
        assertTrue("panel must follow the repo's large-dialog 90% convention",
                source.contains("PANEL_WIDTH_RATIO = 0.9f"));
        assertFalse("a dp width cap would shrink the panel on density-1.0 TVs and clip the group row",
                source.contains("PANEL_MAX_WIDTH_DP"));
        assertTrue("panel height must be capped as a fraction of the available height",
                source.contains("PANEL_MAX_HEIGHT_RATIO"));
    }

    @Test
    public void siteGridHeightSnapsToWholeRowsSoTheLastRowIsNotClipped() throws Exception {
        String source = readLeanbackJava("SiteDialog.java");

        assertTrue("grid height must be derived from whole rows",
                source.contains("private int gridHeight(int count)"));
        assertTrue("grid height must be clamped to the panel's height budget",
                source.contains("gridBudgetHeight()"));
        assertFalse("the grid must no longer be stretched to fill the panel",
                source.contains("params.height = ViewGroup.LayoutParams.MATCH_PARENT;\n        binding.recycler.setLayoutParams(params);"));
    }

    /**
     * SiteDialog 已按侧拆名并迁入 main/.../dialog/tv，且类名带 Tv 后缀。
     * 这里保留「读 TV 侧那一份」的语义，只是换了位置。
     */
    private static String readLeanbackJava(String fileName) throws Exception {
        String tv = fileName.endsWith(".java") ? fileName.replace(".java", "Tv.java") : fileName;
        return read(mainSrcDir().resolve(Path.of("com", "fongmi", "android", "tv", "ui", "dialog", "tv", tv)));
    }

    private static Path mainSrcDir() {
        Path moduleRelative = Path.of("src", "main", "java");
        if (Files.exists(moduleRelative)) return moduleRelative;
        return Path.of("src", "main", "java");
    }

    /**
     * 读取源文件并把行尾统一成 LF。
     *
     * <p>仓库开了 core.autocrlf，Windows 工作区里这些文件是 CRLF，而 Java 字符串字面量里的
     * {@code "\n"} 是单个 LF。不归一化的话，任何跨行的 {@code contains()} 断言都永远为假——
     * 断言会变成恒真，锁不住它本该锁的回归。同包的
     * {@code SiteDialogSelectionScrollSourceTest} 用的是同一套写法。
     */
    private static String read(Path path) throws Exception {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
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


    private static Path mainLayoutDir() {
        Path moduleRelative = Path.of("src", "main", "res", "layout");
        if (Files.exists(moduleRelative)) return moduleRelative;
        return Path.of("src", "main", "res", "layout");
    }
}
