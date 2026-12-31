# R8 rules for the release build. The libraries bring their own rules (Room, WorkManager,
# kotlinx serialization, Media3, OkHttp, Coil, ML Kit); only what this app itself needs is here.
# Each rule says why. Add a rule only for code found by name at run time, never a blanket -keep.

# Line numbers in crash reports, without the source file names.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
