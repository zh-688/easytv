package com.fongmi.android.tv.api;

import android.text.TextUtils;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * 把「猫源」（CatPawOpen 一类的 CatVod T4 服务端）返回的配置整形成标准 TVBox 配置。
 *
 * <p>两处差异：配置顶层是裸站点数组而不是带 {@code sites} 字段的对象；站点 {@code api}
 * 是服务端上的相对路径（如 {@code /video/douban}）而不是绝对地址。凭据不用管——
 * {@code AuthInterceptor} 已经会把 URL 里的 userinfo 转成认证头并按 host 记住。
 *
 */
public class CatSource {

    /** 服务端按媒体类型分组时，点播站点在这个键下面。 */
    private static final String VIDEO = "video";

    /**
     * @throws IllegalArgumentException 配置既不是站点数组也不是对象时——服务端返回空响应、
     *                                  HTML 错误页或纯文本都会走到这里，明确报错比抛 NPE 好定位。
     */
    public static JsonObject normalize(String url, JsonElement root) {
        if (root == null || root.isJsonNull()) throw new IllegalArgumentException("配置为空");
        if (!root.isJsonArray() && !root.isJsonObject()) throw new IllegalArgumentException("配置格式不是 JSON 对象或数组");
        if (root.isJsonObject()) reject(root.getAsJsonObject());
        JsonObject object = root.isJsonArray() ? wrap(root.getAsJsonArray()) : lift(root.getAsJsonObject());
        rebase(object, base(url));
        return object;
    }

    /**
     * 服务端的错误信封（如 {@code {errorCode:401, errorMessage:"Unauthorized"}}）照常是合法
     * JSON 对象，往下走会解析出空 sites，用户只看到「订阅无效」而没有任何原因。这里如实报错。
     *
     * <p>判定刻意收窄到「有 errorMessage 且没有任何配置内容」——{@code normalize} 对所有点播
     * 配置都跑，不能把恰好带这个字段的正常配置和仓库配置（{@code urls}）误判掉。
     */
    private static void reject(JsonObject object) {
        if (object.has("sites") || object.has(VIDEO) || object.has("urls")) return;
        String message = string(object, "errorMessage");
        if (TextUtils.isEmpty(message)) return;
        JsonElement code = object.get("errorCode");
        throw new IllegalArgumentException(code == null ? message : message + "（" + code + "）");
    }

    private static JsonObject wrap(JsonArray sites) {
        JsonObject object = new JsonObject();
        object.add("sites", sites);
        return object;
    }

    /**
     * 猫源有两种 config 形态：远端服务给的是扁平站点数组；分组形态是
     * {@code {video:{sites:[...]}, read:{...}, comic:{...}, ...}}。后者把 video.sites 提上来，
     * 其余分组（小说/漫画/网盘）当前不接入点播列表。
     */
    private static JsonObject lift(JsonObject object) {
        if (object.has("sites") || !object.has(VIDEO)) return object;
        JsonElement video = object.get(VIDEO);
        if (!video.isJsonObject()) return object;
        JsonElement sites = video.getAsJsonObject().get("sites");
        if (sites == null || !sites.isJsonArray()) return object;
        JsonObject out = new JsonObject();
        out.add("sites", sites);
        return out;
    }

    /** 相对 api 单独存在没有意义，所以对任何配置都补基址，不只猫源。 */
    private static void rebase(JsonObject object, String base) {
        if (TextUtils.isEmpty(base) || !object.has("sites")) return;
        JsonElement sites = object.get("sites");
        if (!sites.isJsonArray()) return;
        for (JsonElement element : sites.getAsJsonArray()) {
            if (!element.isJsonObject()) continue;
            JsonObject site = element.getAsJsonObject();
            String api = string(site, "api");
            if (api.startsWith("/")) site.addProperty("api", base + api);
        }
    }

    private static String string(JsonObject object, String key) {
        JsonElement element = object.get(key);
        if (element == null || !element.isJsonPrimitive()) return "";
        return element.getAsString();
    }

    /**
     * {@code scheme://userinfo@host:port}——保留 userinfo，免得每次请求都先吃一个 401。
     *
     * <p>刻意不用 {@code Uri.parse}：这一段只需要截到 authority 结束，纯字符串处理就够，
     * 且能让 {@code normalize} 在普通单元测试里跑（{@code android.net.Uri} 的桩会波及全局）。
     */
    private static String base(String url) {
        if (TextUtils.isEmpty(url)) return "";
        int mark = url.indexOf("://");
        if (mark <= 0) return "";
        int start = mark + 3;
        int end = url.length();
        for (int i = start; i < url.length(); i++) {
            char c = url.charAt(i);
            if (c == '/' || c == '?' || c == '#') {
                end = i;
                break;
            }
        }
        return end == start ? "" : url.substring(0, end);
    }
}
