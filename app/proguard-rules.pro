-keep class com.fongmi.quickjs.method.** { *; }

# MPV JNI bridge
-keep class is.xyz.mpv.MPVLib { *; }
-keep class is.xyz.mpv.MPVLib$* { *; }

# libplayer.so resolves this class and these methods by their literal JNI names.
-keep class com.fongmi.android.tv.player.iso.IsoSessionManager {
    public static long length(long);
    public static int readAt(long, long, java.nio.ByteBuffer, int);
    public static void close(long);
    public static void prepareTrackMetadata(long, int);
}

# MPV owns one process-wide native context. Keep its lifecycle code intact so
# release inlining does not amplify timing-sensitive create/destroy transitions.
-keep,allowobfuscation class androidx.media3.mpvplayer.MpvPlayer { *; }
-keep,allowobfuscation class androidx.media3.mpvplayer.MpvPlayer$* { *; }
-keep,allowobfuscation class com.fongmi.android.tv.player.engine.MpvPlayerEngine { *; }

# Gson
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.google.gson.** { *; }

# App code: keep everything, no obfuscation.
# R8 fullMode strips generic Signature from obfuscated classes, so any persisted
# class holding an object/numeric generic collection field (Map<String,Integer>,
# List<Entry>, ...) without an explicit TypeToken would have its generics erased,
# making Gson deserialize numbers as Double and objects as LinkedTreeMap -> later
# casts crash with ClassCastException. Obfuscation also renames fields lacking
# @SerializedName, silently breaking persisted JSON key lookups. Keeping the whole
# app package eliminates both classes of failure globally instead of patching each
# offending class one by one. The dex size cost is a few MB; total APK size is
# dominated by native .so libraries, so this is negligible.
-keep class com.fongmi.android.tv.** { *; }

# SimpleXML
-keep interface org.simpleframework.xml.core.Label { public *; }
-keep class * implements org.simpleframework.xml.core.Label { public *; }
-keep interface org.simpleframework.xml.core.Parameter { public *; }
-keep class * implements org.simpleframework.xml.core.Parameter { public *; }
-keep interface org.simpleframework.xml.core.Extractor { public *; }
-keep class * implements org.simpleframework.xml.core.Extractor { public *; }
-keepclassmembers,allowobfuscation class * { @org.simpleframework.xml.Path <fields>; }
-keepclassmembers,allowobfuscation class * { @org.simpleframework.xml.Root <fields>; }
-keepclassmembers,allowobfuscation class * { @org.simpleframework.xml.Text <fields>; }
-keepclassmembers,allowobfuscation class * { @org.simpleframework.xml.Element <fields>; }
-keepclassmembers,allowobfuscation class * { @org.simpleframework.xml.Attribute <fields>; }
-keepclassmembers,allowobfuscation class * { @org.simpleframework.xml.ElementList <fields>; }

# OkHttp
-dontwarn okhttp3.**
-keep class okio.** { *; }
-keep class okhttp3.** { *; }

# Kotlin
-keeppackagenames kotlin.**
-keep class kotlin.** { *; }

# CatVod
-keep class com.github.catvod.Proxy { *; }
-keep class com.github.catvod.crawler.** { *; }
-keep class * extends com.github.catvod.crawler.Spider
# Chaquopy bridge loaded by name from CatVod jar spiders (for example the
# csp_PyProxy sites in external configs). spring.jar resolves
# com.fongmi.chaquo.Loader and com.fongmi.chaquo.Spider by their literal class
# names via reflection, so R8 must not shrink or rename them in release builds.
-keep class com.fongmi.chaquo.** { *; }

# New-style spider host: python/js spiders reach these by literal class
# and method names (dynamic_proxy interfaces, jclass lookups, reflective
# HostJs eval), so R8 must not shrink or rename them.
-keep class com.github.catvod.Runtime { *; }
-keep class com.github.catvod.net.Net { *; }
-keep class com.github.catvod.net.Net$* { *; }
-keep class com.github.catvod.net.NetOptions { *; }
-keep class com.github.catvod.net.NetSocket { *; }
-keep class com.github.catvod.net.NetSocket$* { *; }
-keep class com.github.catvod.utils.Local { *; }
-keep class com.github.catvod.utils.Js { *; }
-keep class com.github.catvod.utils.Dialog { *; }
-keep class com.github.catvod.utils.Dialog$* { *; }
-keep class com.fongmi.quickjs.method.HostJs { *; }

-keep class javax.xml.** { *; }

# Inline quick search is reflected into each flavor's own dialog. Must be -keepclassmembers, not -keepclassmembernames:
# the latter implies allowshrinking, so R8 may delete methods only reached by
# reflection. Losing them makes the in-page search silently fall back to the
# global search page in release builds only.
-keepclassmembers class com.fongmi.android.tv.ui.dialog.QuickSearchDialog {
    public static com.fongmi.android.tv.ui.dialog.QuickSearchDialog create();
    public void show(androidx.fragment.app.FragmentActivity);
    public void addAll(java.util.List);
    public void clear();
    public *** listener(***);
    public *** items(java.util.List);
    public *** title(java.lang.String);
    public *** keyword(java.lang.String);
    public *** setProgress(int, int, boolean);
    public *** searchListener(***);
    public *** dismissListener(***);
}
-keep interface com.fongmi.android.tv.ui.dialog.QuickSearchDialog$* { *; }
-keep interface com.fongmi.android.tv.ui.adapter.QuickAdapter$OnClickListener { *; }
# Inherited from DialogFragment, so the rule above cannot match it.
-keepclassmembers class * extends androidx.fragment.app.DialogFragment {
    public void dismissAllowingStateLoss();
}


# Nano
-keep class fi.iki.elonen.** { *; }

# PLUGIN-05: Sardine/WebDAV removed with the catvod dependency.

# Zxing
-keep class com.google.zxing.** { *; }


# --- Formal package (R8) conservative keeps, audited 2026-12-19 ---
# Danmaku engine (reflection/JNI-adjacent, parser factories by name)
-keep class master.flame.danmaku.** { *; }
# MPV native bridge beyond MPVLib (event/property callbacks from native)
-keep class is.xyz.mpv.** { *; }
-keep class androidx.media3.mpvplayer.** { *; }
# NextLib media3 extension (ffmpeg decoder factories)
-keep class io.github.anilbeesetti.** { *; }
# QuickJS JNI + JS spider host (literal class/method names from JS)
-keep class com.fongmi.quickjs.** { *; }
# CatVod host reached by py/js spiders and external jar spiders by name
-keep class com.github.catvod.** { *; }
# Chaquopy Python runtime (JNI + reflective class loading)
-keep class com.chaquo.python.** { *; }
-dontwarn com.chaquo.python.**
# Room generated implementations are instantiated reflectively
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class **_Impl { *; }
# EventBus subscriber index / reflective delivery
-keepattributes *Annotation*
-keepclassmembers class ** {
    @org.greenrobot.eventbus.Subscribe <methods>;
}
-keep enum org.greenrobot.eventbus.ThreadMode { *; }
# Glide generated module + model loaders
-keep public class * extends com.bumptech.glide.module.AppGlideModule
-keep class com.bumptech.glide.** { *; }
-dontwarn com.bumptech.glide.**
# JNI native methods everywhere
-keepclasseswithmembernames class * {
    native <methods>;
}
# Parcelable creators
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
# Enum values/valueOf reflective access
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
