# Keep Kotlin coroutines and metadata
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

# Keep OkHttp / Okio safe in R8 release builds
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase

# Keep Mikasa data models and AccessibilityService entry points
-keep class com.example.mikasa.data.** { *; }
-keep public class com.example.mikasa.accessibility.MikasaAccessibilityService extends android.accessibilityservice.AccessibilityService { *; }
-keep public class com.example.mikasa.service.LiveCallForegroundService extends android.app.Service { *; }
-keep public class com.example.mikasa.MainActivity extends androidx.activity.ComponentActivity { *; }
-keep public class com.example.mikasa.MikasaApplication extends android.app.Application { *; }

# Keep org.json usage safe
-keep class org.json.** { *; }

# Keep Android Keystore crypto helpers
-keep class com.example.mikasa.data.KeystoreCrypto { *; }
