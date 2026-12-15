
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**
-dontwarn javax.script.**
-dontwarn java.beans.**
-dontwarn org.ietf.jgss.**
-dontwarn javax.annotation.**


-dontwarn jdk.dynalink.**



-allowaccessmodification
-repackageclasses
-optimizationpasses 5






-keep class org.schabi.newpipe.extractor.** { *; }
-keep class com.grack.nanojson.** { *; }
-keep class org.jsoup.** { *; }
-dontwarn org.jsoup.**

-dontwarn androidx.media3.**

# Release logs are not user-visible; dropping the calls also drops every format string.
-assumenosideeffects class android.util.Log {
    public static *** v(...);
    public static *** d(...);
    public static *** i(...);
}

# Room instantiates generated database impls reflectively via the no-arg
# constructor. Shrinking removed WorkDatabase_Impl.<init>, which crashed
# WorkManager init at startup (0.1.8-test1..test5 force close, stack trace
# from device 16 Dec 2026). Keep the constructors.
-keep class androidx.work.impl.WorkDatabase_Impl { <init>(); }
-keep class * extends androidx.room.RoomDatabase { <init>(); }
