-dontoptimize
-dontwarn java.lang.invoke.**
-dontwarn org.objectweb.asm.**
-dontwarn org.apache.commons.compress.harmony.pack200.**
-dontwarn org.tukaani.xz.**
-dontwarn org.brotli.dec.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.bouncycastle.**
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keep class com.google.zxing.** { *; }
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class androidx.navigation3.** { *; }
-keep class androidx.navigationevent.** { *; }
-keep class me.newbieeming.module.GitHubRelease { *; }
-keep class me.newbieeming.module.GitHubAsset { *; }
-keep class me.newbieeming.theme.json.** { *; }
