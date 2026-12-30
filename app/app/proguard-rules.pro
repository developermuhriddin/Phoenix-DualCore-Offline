-keep class com.phoenix.dualcore.LlamaBridge { *; }
-keepclassmembers class com.phoenix.dualcore.MainActivity$Bridge {
    @android.webkit.JavascriptInterface <methods>;
}
