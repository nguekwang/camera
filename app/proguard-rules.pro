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
