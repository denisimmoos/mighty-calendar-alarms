/*
 * Copyright (C) 2016 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.utils;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import androidx.annotation.VisibleForTesting;

import com.best.deskclock.BuildConfig;
import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.SettingsDAO;

import org.json.JSONException;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.IllegalFormatException;
import java.util.Locale;
import java.util.Objects;

public class LogUtils {

    /** At this size the older half of the log file is dropped. */
    @VisibleForTesting
    static final long MAX_LOG_FILE_BYTES = 1024 * 1024;

    /** A debug build always logs; a test can switch it off to log like the release version. */
    @VisibleForTesting
    static boolean sDebugBuild = BuildConfig.DEBUG;

    /**
     * Default logger used for generic logging, i.eTAG. when a specific log tag isn't specified.
     */
    private final static Logger DEFAULT_LOGGER = new Logger("Clock");

    public static void v(String message, Object... args) {
        DEFAULT_LOGGER.v(message, args);
    }

    public static void d(String message, Object... args) {
        DEFAULT_LOGGER.d(message, args);
    }

    public static void i(String message, Object... args) {
        DEFAULT_LOGGER.i(message, args);
    }

    public static void w(String message, Object... args) {
        DEFAULT_LOGGER.w(message, args);
    }

    public static void e(String message, Object... args) {
        DEFAULT_LOGGER.e(message, args);
    }

    public static void e(String message, Throwable e) {
        DEFAULT_LOGGER.e(message, e);
    }

    public static void wtf(String message, Object... args) {
        DEFAULT_LOGGER.wtf(message, args);
    }

    public static void wtf(Throwable e) {
        DEFAULT_LOGGER.wtf(e);
    }

    /**
     * Retrieve locally saved custom logs via LogUtils.
     * These logs are usually stored in an internal file of the application.
     */
    public static String getSavedLocalLogs(Context context) {
        File localLogFile = getLocalLogFile(context);
        if (!localLogFile.exists()) {
            return "";
        }

        StringBuilder builder = new StringBuilder();

        try (BufferedReader reader = new BufferedReader(new FileReader(localLogFile))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line).append("\n");
            }
        } catch (IOException e) {
            Log.e("LogUtils", "Error reading local log file", e);
        }

        return builder.toString();
    }

    /**
     * Delete the local file where custom logs are saved.
     */
    public static void clearSavedLocalLogs(Context context) {
        File localLogFile = getLocalLogFile(context);
        if (localLogFile.exists()) {
            boolean deleted = localLogFile.delete();
            if (!deleted) {
                Log.e("LogUtils", "Failed to delete local log file");
            }
        }
    }

    /**
     * Deletes the log file of an older version, which wrote it even with logging off (#139).
     */
    public static void deleteLogFileIfOff(Context context) {
        AppExecutors.getDiskIO().execute(() -> {
            if (!isLoggingEnabled(context)) {
                clearSavedLocalLogs(context);
            }
        });
    }

    /** @return {@code true} in a debug build or while logging is switched on in the settings */
    private static boolean isLoggingEnabled(Context context) {
        return sDebugBuild
            || SettingsDAO.isDebugSettingsDisplayed(DeskClockApplication.getDefaultSharedPreferences(context));
    }

    /**
     * Return the local file where custom logs are saved.
     * The file is located in the application's private directory (accessible via getFilesDir()).
     */
    private static File getLocalLogFile(Context context) {
        Context storageContext = Utils.getSafeStorageContext(context);
        return new File(storageContext.getFilesDir(), "log_utils_logs.txt");
    }

    /**
     * Add a line of text to the end of the custom log file.
     */
    private static void appendToFile(Context context, String logLine) {
        final File file = getLocalLogFile(context);
        final byte[] line = (logLine + "\n").getBytes(StandardCharsets.UTF_8);
        try {
            if (file.length() + line.length > MAX_LOG_FILE_BYTES) {
                keepNewestHalf(file);
            }
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                out.write(line);
            }
        } catch (IOException e) {
            Log.e("LogUtils", "Error writing to local log file", e);
        }
    }

    /** Drops the oldest lines of the log file, so that at most half the size limit is left. */
    private static void keepNewestHalf(File file) throws IOException {
        final byte[] newest;
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            in.seek(Math.max(0, in.length() - MAX_LOG_FILE_BYTES / 2));
            // The rest of a line that is cut in the middle.
            in.readLine();
            newest = new byte[(int) (in.length() - in.getFilePointer())];
            in.readFully(newest);
        }
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(newest);
        }
    }

    /**
     * The message of a {@link JSONException} quotes the text that could not be read (task lists,
     * networks, a backup), so only its type and place go into the log (#139).
     */
    private static String stackTraceOf(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof JSONException) {
                final StringBuilder trace = new StringBuilder(t.getClass().getName());
                for (StackTraceElement element : t.getStackTrace()) {
                    trace.append("\n\tat ").append(element);
                }
                return trace.toString();
            }
        }
        return Log.getStackTraceString(e);
    }

    /**
     * Generates a header containing basic device and application information.
     * <p>
     * The header includes:
     * <ul>
     *   <li>Device manufacturer</li>
     *   <li>Device model</li>
     *   <li>Device code name</li>
     *   <li>Android version and SDK level</li>
     *   <li>Application version name and code</li>
     * </ul>
     * An empty line is added at the end to visually separate the header from the logs.
     *
     * @return A formatted string containing the log file header.
     */
    public static String generateLocalLogFileHeader() {
        return "Device Manufacturer: " + Build.MANUFACTURER + "\n" +
            "Device Model: " + Build.MODEL + "\n" +
            "Device Code Name: " + Build.DEVICE + "\n" +
            "Android Version: " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")" + "\n" +
            "App Version: " + BuildConfig.VERSION_NAME + " (Code " + BuildConfig.VERSION_CODE + ")" + "\n" +
            // Empty line to separate header and logs
            "\n";
    }

    public record Logger(String logTag) {

        private static final ThreadLocal<SimpleDateFormat> DATE_FORMAT = new ThreadLocal<>() {
            @Override
            protected SimpleDateFormat initialValue() {
                return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            }
        };

        private boolean isLoggingEnabled() {
            Context context = DeskClockApplication.getAppContext();
            return context != null && LogUtils.isLoggingEnabled(context);
        }

        /**
         * Fills the arguments into the message. A message without arguments is taken as it is, and
         * one that doesn't fit its arguments is logged as it is: a log line must never crash the
         * code that writes it.
         */
        private String format(String level, String message, Object... args) {
            if (args == null || args.length == 0) {
                return line(level, message);
            }
            try {
                return line(level, String.format(message, args));
            } catch (IllegalFormatException e) {
                return line(level, message + " " + Arrays.toString(args));
            }
        }

        /** A finished text with time, level and tag; the text is never used as a format. */
        private String line(String level, String text) {
            String timestamp = Objects.requireNonNull(DATE_FORMAT.get()).format(new Date());
            return timestamp + " [" + level + "] " + logTag + ": " + text;
        }

        public void v(String message, Object... args) {
            if (isVerboseLoggable()) {
                String log = format("VERBOSE", message, args);
                Log.v(logTag, log);
                appendToFileCompat(log);
            }
        }

        public void d(String message, Object... args) {
            if (isDebugLoggable()) {
                String log = format("DEBUG", message, args);
                Log.d(logTag, log);
                appendToFileCompat(log);
            }
        }

        public void i(String message, Object... args) {
            if (isInfoLoggable()) {
                String log = format("INFO", message, args);
                Log.i(logTag, log);
                appendToFileCompat(log);
            }
        }

        public void w(String message, Object... args) {
            if (isWarnLoggable()) {
                String log = format("WARN", message, args);
                Log.w(logTag, log);
                appendToFileCompat(log);
            }
        }

        public void e(String message, Object... args) {
            if (isErrorLoggable()) {
                String log = format("ERROR", message, args);
                Log.e(logTag, log);
                appendToFileCompat(log);
            }
        }

        public void e(String message, Throwable e) {
            if (isErrorLoggable()) {
                String log = line("ERROR", message) + " — " + stackTraceOf(e);
                Log.e(logTag, log);
                appendToFileCompat(log);
            }
        }

        public void wtf(String message, Object... args) {
            if (isWtfLoggable()) {
                String log = format("WTF", message, args);
                Log.wtf(logTag, log);
                appendToFileCompat(log);
            }
        }

        public void wtf(Throwable e) {
            if (isWtfLoggable()) {
                String log = line("WTF", "Exception") + " — " + stackTraceOf(e);
                Log.wtf(logTag, log);
                appendToFileCompat(log);
            }
        }

        /** Errors go to logcat even with logging off, but into the file only while it is on. */
        private void appendToFileCompat(String log) {
            if (!isLoggingEnabled()) {
                return;
            }
            AppExecutors.getDiskIO().execute(() -> {
                Context context = DeskClockApplication.getAppContext();
                if (context != null) {
                    appendToFile(context, log);
                }
            });
        }

        public boolean isVerboseLoggable() {
            return isLoggingEnabled() || Log.isLoggable(logTag, Log.VERBOSE);
        }

        public boolean isDebugLoggable() {
            return isLoggingEnabled() || Log.isLoggable(logTag, Log.DEBUG);
        }

        public boolean isInfoLoggable() {
            return isLoggingEnabled() || Log.isLoggable(logTag, Log.INFO);
        }

        public boolean isWarnLoggable() {
            return isLoggingEnabled() || Log.isLoggable(logTag, Log.WARN);
        }

        public boolean isErrorLoggable() {
            return isLoggingEnabled() || Log.isLoggable(logTag, Log.ERROR);
        }

        public boolean isWtfLoggable() {
            return isLoggingEnabled() || Log.isLoggable(logTag, Log.ASSERT);
        }
    }
}
