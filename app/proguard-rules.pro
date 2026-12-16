# R8 rules for the release build (minifyEnabled, see app/build.gradle).

# Readable stack traces: keep line numbers, hide the source file names. The mapping.txt is never
# uploaded; build the release at its tag locally to get it and retrace a stack trace.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# WorkManager creates its Room database and the app's workers by reflection. Without these
# rules the release app closed right at launch (2026-11-28). The libraries now ship the same
# rules; these stay as a safety net.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
