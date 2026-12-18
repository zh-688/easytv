package com.fongmi.android.tv.server;

import androidx.fragment.app.FragmentActivity;

/**
 * The progress dialog an APK push shows, as seen from the server side.
 *
 * <p><b>Why this exists.</b> {@code server -> ui} had four edges, all of the same kind: a server
 * processor constructing a concrete UI type ({@code ApkPushProgressDialog}, {@code CustomWebView},
 * {@code CatWebActivity}). A network-facing processor should not choose
 * a dialog class; it should report progress and let the UI layer decide what to show. Two of the
 * four are single-call, so they get this port and the UI registers its implementation.
 *
 * <p>The port returns an opaque {@link Handle} rather than the dialog type, because the only things
 * the server does with it are set progress and dismiss.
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

    public static void onRelaySetupSaved(String serverUrl) {
        RelaySaved value = relaySaved;
        if (value != null) value.onRelaySetupSaved(serverUrl);
    }

    /** A live progress surface. */
    public interface Handle {
        void setProgress(int progress, long bytes, long total, long speed, long elapsed);

        void dismiss();
    }

    /** Opens the progress surface; returns null when the activity cannot host one. */
    public interface Opener {
        Handle open(FragmentActivity activity, Runnable onCancel);

        void dismiss(FragmentActivity activity);
    }

    private static volatile Opener opener;

    private ApkPushUi() {
    }

    public static void install(Opener value) {
        opener = value;
    }

    public static Handle open(FragmentActivity activity, Runnable onCancel) {
        Opener value = opener;
        return value == null ? null : value.open(activity, onCancel);
    }

    public static void dismiss(FragmentActivity activity) {
        Opener value = opener;
        if (value != null) value.dismiss(activity);
    }
}
