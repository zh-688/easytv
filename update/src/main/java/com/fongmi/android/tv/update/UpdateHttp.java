package com.fongmi.android.tv.update;

import java.io.IOException;
import java.security.cert.CertificateException;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLPeerUnverifiedException;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * 更新流量专用 client。本类不设 trust-all/hostnameVerifier，用的就是 OkHttp 默认的
 * 系统信任链 + 主机名校验，且只允许 https（见 {@link UpdateUrl}）——manifest 与 APK
 * 下载本来就是严格校验，这里只补证书类失败的识别，让上层能给出区别文案。
 */
public final class UpdateHttp {

    /** 下载失败消息的证书类标记前缀；app 侧据此换成证书文案，不直接展示给用户。 */
    public static final String CERTIFICATE_ERROR_PREFIX = "certificate-error:";

    private static final int MAX_TEXT_BYTES = 2 * 1024 * 1024;
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .build();
    private static final OkHttpClient OCI_CLIENT = CLIENT.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build();

    private UpdateHttp() {
    }

    public static OkHttpClient client() {
        return CLIENT;
    }

    public static OkHttpClient ociClient() {
        return OCI_CLIENT;
    }

    public static boolean isCertificateError(Throwable error) {
        for (Throwable e = error; e != null; e = e.getCause()) {
            if (e instanceof SSLHandshakeException) return true;
            if (e instanceof SSLPeerUnverifiedException) return true;
            if (e instanceof CertificateException) return true;
        }
        return false;
    }

    /** 把下载异常翻成回调消息，证书类失败加标记前缀供上层识别。 */
    public static String errorMessage(Exception e) {
        String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        return isCertificateError(e) ? CERTIFICATE_ERROR_PREFIX + message : message;
    }

    public static String string(String url, Map<String, String> headers, long timeoutMs) throws IOException {
        Request.Builder builder = new Request.Builder().url(UpdateUrl.requireHttpsUrl(url)).header("Accept-Encoding", "identity");
        if (headers != null) headers.forEach(builder::header);
        OkHttpClient client = CLIENT.newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build();
        try (Response response = client.newCall(builder.build()).execute()) {
            if (!response.isSuccessful()) throw new IOException("HTTP " + response.code());
            ResponseBody body = response.body();
            if (body == null) throw new IOException("Empty response");
            long length = body.contentLength();
            if (length > MAX_TEXT_BYTES) throw new IOException("Response is too large");
            byte[] bytes = body.bytes();
            if (bytes.length > MAX_TEXT_BYTES) throw new IOException("Response is too large");
            return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
        }
    }
}
