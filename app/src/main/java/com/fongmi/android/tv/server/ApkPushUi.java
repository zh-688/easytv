package com.fongmi.android.tv.server;

/**
 * UI ports the server side needs: building the in-app web page intent and
 * starting a sniffing WebView. A network-facing processor should not choose
 * concrete UI types ({@code CustomWebView}, {@code CatWebActivity}); the UI
 * layer registers its implementations here.
 *
 * <p>Named for the APK-push progress dialog it originally hosted; that
 * feature is deleted, the web/sniff ports remain.
 */
public final class ApkPushUi {

    /** Builds the in-app web page intent; the UI layer owns the activity class. */
    public interface WebPageIntent {
        android.content.Intent intent(android.content.Context context, String url);
    }

    private static volatile WebPageIntent webPageIntent;

    public static void installWebPageIntent(WebPageIntent value) {
        webPageIntent = value;
    }

    public static android.content.Intent webPageIntent(android.content.Context context, String url) {
        WebPageIntent value = webPageIntent;
        return value == null ? null : value.intent(context, url);
    }

    /** A sniffing WebView, as seen from the server side. */
    public interface SniffSession {
        void stop();

        void destroy();
    }

    /** Starts a sniffing WebView; the UI layer owns the concrete type. */
    public interface Sniffer {
        SniffSession start(android.content.Context context, java.util.regex.Pattern pattern,
                           String url, com.fongmi.android.tv.impl.ParseCallback callback);
    }

    private static volatile Sniffer sniffer;

    public static void installSniffer(Sniffer value) {
        sniffer = value;
    }

    public static SniffSession sniff(android.content.Context context, java.util.regex.Pattern pattern,
                                     String url, com.fongmi.android.tv.impl.ParseCallback callback) {
        Sniffer value = sniffer;
        return value == null ? null : value.start(context, pattern, url, callback);
    }

    private ApkPushUi() {
    }
}
