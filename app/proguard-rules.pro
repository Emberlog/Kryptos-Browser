# =====================================================
# Kryptos Browser — R8/ProGuard rules (V6, F-08b)
# =====================================================

# ---- Kotlin / AndroidX attributes ----
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod, SourceFile, LineNumberTable, RuntimeVisibleAnnotations

# =====================================================
# Tor (tor-android JNI library)
# =====================================================
-keep class org.torproject.jni.** { *; }
-keepclassmembers class org.torproject.jni.** { *; }
-keep class net.freehaven.tor.control.** { *; }
-dontwarn org.torproject.**
-dontwarn net.freehaven.**

# =====================================================
# BuildConfig (DISCORD_WEBHOOK_URL, DEBUG, etc.)
# =====================================================
-keep class com.kryptos.browser.BuildConfig { *; }
-keepclassmembers class com.kryptos.browser.BuildConfig { *; }

# =====================================================
# EncryptionHelper (Android Keystore AES/GCM)
# =====================================================
-keep class com.kryptos.browser.EncryptionHelper { *; }

# =====================================================
# SQLite database helpers
# =====================================================
-keep class * extends android.database.sqlite.SQLiteOpenHelper { *; }

# =====================================================
# Home screen widgets
# =====================================================
-keep class * extends android.appwidget.AppWidgetProvider { *; }

# =====================================================
# WebView @JavascriptInterface (future-proof; currently none)
# =====================================================
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# =====================================================
# Standard Android entry points
# =====================================================
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Application
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider
-keep public class * extends android.app.Fragment
-keep public class * extends androidx.fragment.app.Fragment
-keep public class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# Enum reflection by framework
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Parcelable CREATOR
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

# =====================================================
# Warnings suppression
# =====================================================
-dontwarn kotlinx.coroutines.**
-dontwarn javax.annotation.**
-dontwarn org.jetbrains.annotations.**
