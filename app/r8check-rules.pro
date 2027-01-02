# Only for the r8check build: what the tests (app/src/androidTest) and their runner call by
# themselves, in libraries they share with the app. The release build does not have these rules, so
# never put a rule here for code that the app itself needs: that goes in proguard-rules.pro.
-keep,allowobfuscation class androidx.tracing.Trace { public static *; }
-keep,allowobfuscation class kotlin.LazyKt* { *; }
-keep,allowobfuscation class kotlin.io.ByteStreamsKt { *; }
-keep,allowobfuscation class kotlin.io.CloseableKt { *; }
-keep,allowobfuscation class kotlin.jvm.internal.DefaultConstructorMarker
-keep,allowobfuscation class kotlin.jvm.internal.Lambda { *; }
-keep,allowobfuscation class kotlin.ranges.RangesKt* { *; }
-keep,allowobfuscation class com.yausername.ffmpeg.FFmpeg { *** INSTANCE; public void init(android.content.Context); }
-keep,allowobfuscation class com.yausername.youtubedl_android.YoutubeDLRequest { public <init>(java.lang.String); public *** addOption(...); }
-keep,allowobfuscation class com.yausername.youtubedl_android.YoutubeDLResponse { public java.lang.String getOut(); }
-keep,allowobfuscation class com.yausername.youtubedl_android.YoutubeDL { *** INSTANCE; public *** init(...); public *** execute(...); }
