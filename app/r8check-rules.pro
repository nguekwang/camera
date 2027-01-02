# Only for the r8check build: what the tests (app/src/androidTest) and their runner call by
# themselves, in libraries they share with the app. The release build does not have these rules, so
# never put a rule here for code that the app itself needs: that goes in proguard-rules.pro.
-keep,allowobfuscation class androidx.tracing.Trace { public static *; }
-keep,allowobfuscation class com.yausername.ffmpeg.FFmpeg { *** INSTANCE; public void init(android.content.Context); }
-keep,allowobfuscation class com.yausername.youtubedl_android.YoutubeDLRequest { public <init>(java.lang.String); public *** addOption(...); }
-keep,allowobfuscation class com.yausername.youtubedl_android.YoutubeDLResponse { public java.lang.String getOut(); }
-keep,allowobfuscation class com.yausername.youtubedl_android.YoutubeDL { *** INSTANCE; public *** init(...); public *** execute(...); }
-keep,allowobfuscation class dev.nguekwang.vnitas.DocumentReader { *** INSTANCE; *** read(...); }
# All of Kotlin's own library, so that a test may use any of it.
-keep,allowobfuscation class kotlin.** { *; }
-keep,allowobfuscation class com.yausername.youtubedl_android.YoutubeDLException { *; }
