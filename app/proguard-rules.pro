-dontwarn io.github.libxposed.annotation.**
-dontwarn androidx.window.extensions.**
-dontwarn androidx.window.sidecar.**
-adaptresourcefilecontents META-INF/xposed/java_init.list
-keep,allowoptimization,allowobfuscation public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}

# The widget icon id is handed to ColorOS as a string ("@<id>") and resolved from our APK
# by the host, so make sure the drawable survives resource shrinking.
-keepclassmembers class **.R$drawable {
    public static <fields>;
}
