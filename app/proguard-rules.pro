# Keep WebView JavaScript bridge methods if ever added
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep Firebase Messaging Service
-keep class com.rghs.rampurhat.MyFirebaseMessagingService { *; }
-keep class * extends com.google.firebase.messaging.FirebaseMessagingService { *; }

# Suppress warnings from optional annotations
-dontwarn java.lang.instrument.**
