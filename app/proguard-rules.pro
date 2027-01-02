# R8 rules for the release build. The libraries bring their own rules (Room, WorkManager,
# kotlinx serialization, Media3, OkHttp, Coil, ML Kit); only what this app itself needs is here.
# Each rule says why. Add a rule only for code found by name at run time, never a blanket -keep.

# Line numbers in crash reports, without the source file names.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# WorkManager stores each queued job under its worker's class name, and MovedWorkers
# (data/work/MovedWorkers.kt) starts it again by that name with Class.forName after an update.
# WorkManager's own rules keep these names today; this keeps them even if those rules change.
-keepnames class dev.nguekwang.vnitas.** extends androidx.work.ListenableWorker
-keepclassmembers class dev.nguekwang.vnitas.** extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# ML Kit (document mode) makes its registrars by name with their empty constructor. Its own rule
# keeps only the classes: under R8 full mode that no longer keeps the constructor, so without this
# every text reading fails.
-keepclassmembers class * implements com.google.firebase.components.ComponentRegistrar {
    public <init>();
}

# yt-dlp (indago) unpacks its Python with commons-compress, which makes the ZIP extra fields it
# knows by class with their empty constructor. Nothing else makes them, so R8 turns them abstract
# and the first unpacking fails ("class ... is not a concrete class").
-keepclassmembers class * implements org.apache.commons.compress.archivers.zip.ZipExtraField {
    public <init>();
}
