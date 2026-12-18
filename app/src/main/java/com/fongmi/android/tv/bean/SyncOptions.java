package com.fongmi.android.tv.bean;

import androidx.annotation.NonNull;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.core.setting.SettingSource;
import com.fongmi.android.tv.setting.SettingKeys;
import com.google.gson.annotations.SerializedName;

public class SyncOptions {

    @SerializedName("config")
    private boolean config = true;
    @SerializedName("spider")
    private boolean spider = true;
    @SerializedName("search")
    private boolean search = true;
    @SerializedName("history")
    private boolean history = true;
    @SerializedName("keep")
    private boolean keep = true;
    @SerializedName("follow")
    private boolean follow;
    @SerializedName("webHome")
    private boolean webHome = true;
    // 默认值的唯一真相在这里：一键同步对话框的勾选框在初始化时按 defaults() 设置，
    // 布局里的 android:checked 只是首帧占位，必须与这里保持一致。
    // settings=true 与对话框原有默认勾选一致；loginState 默认不勾，
    // 登录态含 Cookie/凭据，经局域网明文同步须由用户主动勾选。
    @SerializedName("settings")
    private boolean settings = true;
    @SerializedName("loginState")
    private boolean loginState;
    @SerializedName("mpvConfig")
    private boolean mpvConfig;
    @SerializedName("paths")
    private String paths = SettingSource.current().getString(SettingKeys.SYNC_PATHS, "TV\nTVBox\nTVData");

    public static SyncOptions defaults() {
        return new SyncOptions();
    }

    /**
     * 解析对端/请求带来的同步选项。fail-closed：解析失败或为空时全部关，
     * 绝不回退 defaults()（那是对话框的勾选默认，config/settings 等为 true）——
     * 否则一份坏 JSON 就能让同步在用户没勾选的情况下带走配置与设置。
     * paths 同样清空，不回退本机保存的同步路径。
     */
    public static SyncOptions objectFrom(String json) {
        try {
            SyncOptions options = App.gson().fromJson(json, SyncOptions.class);
            return options == null ? allOff() : options;
        } catch (Exception e) {
            return allOff();
        }
    }

    private static SyncOptions allOff() {
        SyncOptions options = new SyncOptions();
        options.config = false;
        options.spider = false;
        options.search = false;
        options.history = false;
        options.keep = false;
        options.follow = false;
        options.webHome = false;
        options.settings = false;
        options.loginState = false;
        options.mpvConfig = false;
        options.paths = "";
        return options;
    }

    public boolean isConfig() {
        return config;
    }

    public SyncOptions config(boolean config) {
        this.config = config;
        return this;
    }

    public boolean isSpider() {
        return spider;
    }

    public SyncOptions spider(boolean spider) {
        this.spider = spider;
        return this;
    }

    public boolean isSearch() {
        return search;
    }

    public SyncOptions search(boolean search) {
        this.search = search;
        return this;
    }

    public boolean isHistory() {
        return history;
    }

    public SyncOptions history(boolean history) {
        this.history = history;
        return this;
    }

    public boolean isKeep() {
        return keep;
    }

    public SyncOptions keep(boolean keep) {
        this.keep = keep;
        return this;
    }

    public boolean isFollow() {
        return follow;
    }

    public SyncOptions follow(boolean follow) {
        this.follow = follow;
        return this;
    }

    public boolean isWebHome() {
        return webHome;
    }

    public SyncOptions webHome(boolean webHome) {
        this.webHome = webHome;
        return this;
    }

    public boolean isSettings() {
        return settings;
    }

    public SyncOptions settings(boolean settings) {
        this.settings = settings;
        return this;
    }

    public boolean isLoginState() {
        return loginState;
    }

    public SyncOptions loginState(boolean loginState) {
        this.loginState = loginState;
        return this;
    }

    public boolean isMpvConfig() {
        return mpvConfig;
    }

    public SyncOptions mpvConfig(boolean mpvConfig) {
        this.mpvConfig = mpvConfig;
        return this;
    }

    public String getPaths() {
        return paths == null ? SettingSource.current().getString(SettingKeys.SYNC_PATHS, "TV\nTVBox\nTVData") : paths;
    }

    public SyncOptions paths(String paths) {
        this.paths = paths;
        return this;
    }

    @NonNull
    @Override
    public String toString() {
        return App.gson().toJson(this);
    }
}
