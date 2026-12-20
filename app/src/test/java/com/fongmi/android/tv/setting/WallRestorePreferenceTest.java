package com.fongmi.android.tv.setting;

import com.fongmi.android.tv.core.setting.SettingSource;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class WallRestorePreferenceTest {
    @Test
    public void appBackupRestoreDoesNotOverwriteSelectedBuiltinWall() throws Exception {
        Path root = Path.of("src/main/java/com/fongmi/android/tv");
        String config = read(root, "api/config", "WallConfig.java");
        assertTrue(config.contains("initPreservingSelection()"));
        assertTrue(config.contains("preserveSelection"));
        assertTrue(config.contains("if (!preserveSelection) {"));
        // 这两次写入在 T4-43 改为经 SettingSource（键名与值逐字不变），
        // 断言跟着换形态，判据不变：恢复备份时必须把已选壁纸重置为内置第 0 张。
        assertTrue(config.contains("SettingSource.current().put(SettingKeys.WALL, 0);"));
        assertTrue(config.contains("SettingSource.current().put(SettingKeys.WALL_TYPE, type);"));

        // ADR-0055：三套配置的重载已从 AppBackup 移到 :core/ConfigHooks 的实现处
        // （App.java 的 ConfigHooks.Impl.reloadConfigsAfterRestore）——那里才看得到
        // VodConfig/WallConfig。**不变量没变**（恢复备份时按保留选择重载壁纸），
        // 断言跟着实现搬到它的宿主。
        String backup = read(root, "utils/AppBackup.java");
        assertTrue("AppBackup 必须经 ConfigHooks 触发配置重载",
                backup.contains("ConfigHooks.reloadConfigsAfterRestore()"));
        String app = read(root, "App.java");
        assertTrue("重载实现里必须按保留选择重载壁纸",
                app.contains("WallConfig.get().initPreservingSelection().load();"));

        String selective = read(root, "bean/Backup.java");
        assertTrue(selective.contains("WallConfig.get().initPreservingSelection().load();"));
    }

    private static String read(Path root, String... segments) throws Exception {
        return new String(Files.readAllBytes(root.resolve(String.join("/", segments))),
                StandardCharsets.UTF_8);
    }
}
