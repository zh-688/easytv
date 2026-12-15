package com.fongmi.android.tv.ui.dialog;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertTrue;
import com.fongmi.android.tv.testutil.SourcePaths;

public class RecommendationFeedbackManagementLayoutTest {

    @Test
    public void managementDialogSupportsRemoteRestoreClearAndClose() throws Exception {
        String dialog = read(resolveSideTv(findLeanbackJavaPath(), Path.of("com", "fongmi", "android", "tv", "ui", "dialog", "RecommendationFeedbackDialog.java")));
        String adapter = read(resolveSideTv(findLeanbackJavaPath(), Path.of("com", "fongmi", "android", "tv", "ui", "adapter", "RecommendationFeedbackAdapter.java")));
        String layout = read(findLeanbackResPath().resolve(Path.of("layout", "dialog_recommendation_feedback_tv.xml")));
        String item = read(findLeanbackResPath().resolve(Path.of("layout", "adapter_recommendation_feedback_tv.xml")));

        assertTrue(layout.contains("@+id/recycler")
                && layout.contains("@+id/empty")
                && layout.contains("@+id/clearAll")
                && layout.contains("@+id/close"));
        assertTrue(layout.contains("android:nextFocusRight=\"@id/close\"")
                && layout.contains("android:nextFocusLeft=\"@id/clearAll\""));
        assertTrue(item.contains("android:focusable=\"true\"")
                && item.contains("@drawable/selector_light_dialog_item"));
        assertTrue(adapter.contains("setNextFocusDownId(") && adapter.contains("R.id.clearAll")
                && dialog.contains("adapter.focusFirst(binding.recycler)")
                && dialog.contains("RecommendationFeedbackStore.remove(item)")
                && dialog.contains("RecommendationFeedbackStore.clear()"));
    }

    /** 读文件；路径不存在时交给 SourcePaths 补 Tv/Phone 后缀（见 sourcePath 的注释）。 */
    private static String read(Path path) throws Exception {
        if (!Files.exists(path)) path = SourcePaths.resolve(path.toString());
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static Path findMobileJavaPath() {
        // 4.6-c6：flavour 源集已合并进 main，两侧实现改名为 XxxTv / XxxPhone。
        // 这里返回 main 根，真正的按侧选择由 resolveSidePhone 完成。
        Path moduleRelative = Path.of("src", "main", "java");
        return Files.exists(moduleRelative) ? moduleRelative : Path.of("src", "main", "java");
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
}
