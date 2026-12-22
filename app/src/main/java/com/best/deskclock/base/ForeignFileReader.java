// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.base;

import android.os.Handler;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.utils.LogUtils;

import java.util.concurrent.Callable;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Reads files that another app provides (#128). That app may never answer, and reading can't be
 * stopped, so it never happens on {@link AppExecutors#getDiskIO()}, which everything else waits for.
 */
public final class ForeignFileReader {

    /** Long enough for a file that is downloaded first. */
    @VisibleForTesting
    public static final long TIMEOUT_MS = 30_000;

    /** Reads at once, with those that never end; more fail at once. */
    @VisibleForTesting
    static final int MAX_THREADS = 4;

    private static final ThreadPoolExecutor READERS = new ThreadPoolExecutor(0, MAX_THREADS,
        5, TimeUnit.SECONDS, new SynchronousQueue<>(), task -> {
        final Thread thread = new Thread(task, "foreign-file");
        thread.setDaemon(true);
        return thread;
    });

    private static final AtomicInteger sReading = new AtomicInteger();

    private ForeignFileReader() {
    }

    /**
     * @param source reads and checks the file, on its own thread
     * @param done   gets the result on the main thread, or {@code null} if reading failed or took
     *               longer than {@link #TIMEOUT_MS}
     */
    public static <T> void read(@NonNull Callable<T> source, @NonNull Consumer<T> done) {
        final Handler main = AppExecutors.getMainThread();
        // Emptied by whoever answers first; a read that hangs then holds no screen any more.
        final AtomicReference<Consumer<T>> waiting = new AtomicReference<>(done);
        final Runnable timeout = () -> answer(waiting, null);
        main.postDelayed(timeout, TIMEOUT_MS);
        sReading.incrementAndGet();
        try {
            READERS.execute(() -> {
                try {
                    final T result = readOrNull(source);
                    main.removeCallbacks(timeout);
                    main.post(() -> answer(waiting, result));
                } finally {
                    sReading.decrementAndGet();
                }
            });
        } catch (RejectedExecutionException e) {
            sReading.decrementAndGet();
            main.removeCallbacks(timeout);
            main.post(() -> answer(waiting, null));
        }
    }

    @Nullable
    private static <T> T readOrNull(Callable<T> source) {
        try {
            return source.call();
        } catch (Exception | StackOverflowError e) {
            LogUtils.w("ForeignFileReader: could not read the file", e);
            return null;
        }
    }

    private static <T> void answer(AtomicReference<Consumer<T>> waiting, @Nullable T result) {
        final Consumer<T> done = waiting.getAndSet(null);
        if (done != null) {
            done.accept(result);
        }
    }

    /** @return how many reads have not ended yet */
    @VisibleForTesting
    public static int readingForTest() {
        return sReading.get();
    }
}
