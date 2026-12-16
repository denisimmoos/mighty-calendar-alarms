# R8 rules for the release build (minifyEnabled, see app/build.gradle).

# Readable stack traces: keep line numbers, hide the source file names. Each full release (not
# betas) attaches its mapping.txt, which turns the shortened names back into the real ones.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# WorkManager creates its Room database and the app's workers by reflection. Without these
# rules the release app closed right at launch (2026-11-28). The libraries now ship the same
# rules; these stay as a safety net.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
