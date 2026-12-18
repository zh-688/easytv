package com.fongmi.android.tv.bean;

import android.text.TextUtils;

import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.update.OciArtifact;
import com.fongmi.android.tv.utils.AppVersion;

public class Update {

    public static final String CHANNEL_STABLE = "stable";
    public static final String CHANNEL_BETA = "beta";

    public String channel;
    public String name;
    public String versionName;
    public String desc;
    public String notes;
    public String apk;
    public String apkUrl;
    public String githubUrl;
    public String error;
    public String sha256;
    public String packageName;
    public OciArtifact oci;
    public int code;
    public long size;

    public static Update empty(String channel) {
        Update update = new Update();
        update.channel = channel;
        return update;
    }

    public boolean isBeta() {
        return CHANNEL_BETA.equals(channel);
    }

    /** sha256 必须是完整的 64 位十六进制摘要；缺失/畸形都视为没有校验值。 */
    public boolean hasSha256() {
        if (TextUtils.isEmpty(sha256) || sha256.length() != 64) return false;
        for (int i = 0; i < sha256.length(); i++) {
            char c = sha256.charAt(i);
            boolean hex = c >= '0' && c <= '9' || c >= 'a' && c <= 'f' || c >= 'A' && c <= 'F';
            if (!hex) return false;
        }
        return true;
    }

    private boolean hasManifestFields() {
        return !TextUtils.isEmpty(name)
                && !TextUtils.isEmpty(versionName)
                && code > 0
                && (!TextUtils.isEmpty(githubUrl) || oci != null && oci.isValid());
    }

    /**
     * 清单其余字段齐全、唯独缺 sha256。CI 生成的清单恒带 sha256，
     * 出现这种情况说明清单被改过或来源不可信，拒绝更新并单独提示，
     * 而不是笼统报「已是最新/检测失败」。
     */
    public boolean isMissingSha256() {
        return hasManifestFields() && !hasSha256();
    }

    public boolean hasManifest() {
        // sha256 必填：没有校验值的更新包不提供下载（签名+包名校验仍保留，
        // 见 Updater.validatePackage；sha256 是下载完整性/来源的第一道门）。
        return hasManifestFields() && hasSha256();
    }

    /** 版本是否比当前安装新（不看清单完整性，供缺 sha256 时判断要不要提示）。 */
    public boolean isNewerThanInstalled() {
        if (code > BuildConfig.VERSION_CODE) return true;
        if (code < BuildConfig.VERSION_CODE) return false;
        return AppVersion.isNewer(name);
    }

    /**
     * Only a strictly newer build counts as an update.
     *
     * <p>The previous "anything different" test made an older channel manifest look installable over
     * a newer install. Because the stable and beta manifests of one release line share a
     * {@code versionCode}, a beta install was offered the older stable package and vice versa, so
     * the two channels kept overwriting each other. Those packages also disagree about the database
     * schema, so the loop destroyed the user's data and could leave a database the app refused to
     * open.
     */
    public boolean hasUpdate() {
        return hasManifest() && isNewerThanInstalled();
    }

    public String getText() {
        if (!TextUtils.isEmpty(notes)) return notes;
        if (!TextUtils.isEmpty(desc)) return desc;
        return "";
    }
}
