// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.provider;

import android.os.Process;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.utils.LogUtils;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Matches the user's regular expressions, and gives up on one that takes too long (#125).
 *
 * <p>Android matches in native code that can't be interrupted, so {@code (a+)+$} on an unlucky
 * title would never end. A check matches thousands of events, though, so a thread for each match
 * would cost too much. Therefore:</p>
 * <ul>
 *     <li>A pattern that can't take long on a text of this length ({@link #directLength}) is
 *     matched right here. That is nearly every pattern.</li>
 *     <li>Any other is matched on a worker thread, which is used again. After {@link #LIMIT_MS}
 *     the worker is left behind and the pattern is remembered as too slow: later matches are
 *     unknown at once, until the pattern is edited or the app starts again.</li>
 * </ul>
 */
final class RegexGuard {

    /** How long a match may take. An alarm waits at most this long for a slow pattern. */
    @VisibleForTesting
    static final int LIMIT_MS = 1000;

    /**
     * The limit is waited for in slices: if Android freezes the app or the phone sleeps meanwhile,
     * only one slice is lost and not the whole limit, so a good pattern isn't blamed for it.
     */
    private static final int SLICES = 20;

    /** Left-behind threads there can be at once; at this number no risky pattern is tried any more. */
    @VisibleForTesting
    static final int MAX_STUCK = 3;

    /** Threads for matches of the calendar check, an alarm about to ring and an open screen. */
    private static final int MAX_WORKING = 5;

    /** The most steps a match without a time limit may need, by the estimate of {@link Cost}. */
    private static final double MAX_DIRECT_STEPS = 5_000_000;

    /** No text is longer when it is matched. */
    private static final int MAX_TEXT_LENGTH = 5000;

    /**
     * Characters the desktop's regex engine may read for one text before the match is given up;
     * it reads them one by one, Android's engine doesn't. For the unit tests.
     */
    private static final int MAX_MATCH_READS = 5_000_000;

    /** Finds a pattern in a text; a test replaces it to act as an engine that never returns. */
    @VisibleForTesting
    interface Engine {
        boolean find(Pattern pattern, String text);
    }

    private static final Engine REGEX = (pattern, text) ->
        pattern.matcher(new BudgetCharSequence(text, new int[]{MAX_MATCH_READS})).find();

    private static volatile Engine sEngine = REGEX;

    /** A pattern's text and flags: {@link Pattern} itself has no equals. */
    private record Key(String regex, int flags) {
    }

    private static final Object LOCK = new Object();
    /** The patterns that took too long. */
    private static final Set<Key> SLOW = new HashSet<>();
    /** The longest text each compiled pattern is matched on directly. */
    private static final Map<Pattern, Integer> DIRECT_LENGTHS = new WeakHashMap<>();
    /** Matches left behind that still run. */
    private static int sStuck;

    /** No thread while there is nothing risky to match. */
    @VisibleForTesting
    static final ThreadPoolExecutor WORKERS = new ThreadPoolExecutor(0, MAX_STUCK + MAX_WORKING,
        5, TimeUnit.SECONDS, new SynchronousQueue<>(), task -> {
        final Thread thread = new Thread(task, "regex");
        thread.setDaemon(true);
        return thread;
    });

    private RegexGuard() {
    }

    /** @return whether the pattern finds a match, or {@code null} if that is unknown: it gave up */
    @Nullable
    static Boolean find(@NonNull Pattern pattern, @NonNull String text) {
        if (text.length() <= directLengthOf(pattern)) {
            try {
                return sEngine.find(pattern, text);
            } catch (RuntimeException | StackOverflowError e) {
                return null;
            }
        }
        final Match match = new Match(pattern, text);
        synchronized (LOCK) {
            if (sStuck >= MAX_STUCK || SLOW.contains(match.mKey)) {
                return null;
            }
        }
        try {
            WORKERS.execute(match);
        } catch (RejectedExecutionException | OutOfMemoryError e) {
            // Too many at once, or no memory for a thread.
            return null;
        }
        return match.await();
    }

    private static int directLengthOf(Pattern pattern) {
        synchronized (DIRECT_LENGTHS) {
            Integer length = DIRECT_LENGTHS.get(pattern);
            if (length == null) {
                length = directLength(pattern);
                DIRECT_LENGTHS.put(pattern, length);
            }
            return length;
        }
    }

    /** @return the longest text this pattern surely handles fast, -1 if it can take long on any */
    @VisibleForTesting
    static int directLength(Pattern pattern) {
        if ((pattern.flags() & (Pattern.COMMENTS | Pattern.LITERAL)) != 0) {
            return -1;
        }
        final String regex = pattern.pattern();
        int fits = -1;
        int tooLong = MAX_TEXT_LENGTH + 1;
        if (Cost.of(regex, MAX_TEXT_LENGTH) <= MAX_DIRECT_STEPS) {
            return MAX_TEXT_LENGTH;
        }
        while (tooLong - fits > 1) {
            final int middle = (fits + tooLong) / 2;
            if (Cost.of(regex, middle) <= MAX_DIRECT_STEPS) {
                fits = middle;
            } else {
                tooLong = middle;
            }
        }
        return fits;
    }

    /** One match on a worker thread. */
    private static final class Match implements Runnable {
        private final Pattern mPattern;
        private final String mText;
        private final Key mKey;

        // Guarded by this.
        private boolean mDone;
        private boolean mLeftBehind;
        private int mThreadId;
        @Nullable
        private Boolean mResult;

        Match(Pattern pattern, String text) {
            mPattern = pattern;
            mText = text;
            mKey = new Key(pattern.pattern(), pattern.flags());
        }

        @Override
        public void run() {
            synchronized (this) {
                mThreadId = Process.myTid();
            }
            final long cpuStart = SystemClock.currentThreadTimeMillis();
            Boolean result = null;
            try {
                result = sEngine.find(mPattern, mText);
            } catch (Throwable e) {
                // Unknown. Nothing here may end the app.
            }
            final long cpuUsed = SystemClock.currentThreadTimeMillis() - cpuStart;
            synchronized (this) {
                mDone = true;
                mResult = result;
                if (!mLeftBehind) {
                    notifyAll();
                    return;
                }
            }
            synchronized (LOCK) {
                sStuck--;
                if (cpuUsed < LIMIT_MS / 2) {
                    // The phone was too busy to run it, the pattern itself is fine.
                    SLOW.remove(mKey);
                }
            }
            setPriority(Process.THREAD_PRIORITY_DEFAULT);
        }

        @Nullable
        synchronized Boolean await() {
            boolean interrupted = false;
            for (int i = 0; i < SLICES && !mDone && !interrupted; i++) {
                try {
                    wait(LIMIT_MS / SLICES);
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
            if (mDone) {
                return mResult;
            }
            mLeftBehind = true;
            synchronized (LOCK) {
                sStuck++;
                if (!interrupted) {
                    SLOW.add(mKey);
                }
            }
            // It can't be stopped, but everything else goes first.
            setPriority(Process.THREAD_PRIORITY_LOWEST);
            if (!interrupted) {
                LogUtils.w("RegexGuard: a pattern of " + mKey.regex().length() + " characters took longer than "
                    + LIMIT_MS + " ms and is not tried again until it is edited or the app starts again");
            }
            return null;
        }

        private void setPriority(int priority) {
            try {
                if (mThreadId > 0) {
                    Process.setThreadPriority(mThreadId, priority);
                }
            } catch (RuntimeException e) {
                // Only a courtesy to the rest of the phone.
            }
        }
    }

    /** Replaces the engine ({@code null}: the real one) and forgets what was too slow. */
    @VisibleForTesting
    static void setEngineForTest(@Nullable Engine engine) {
        sEngine = engine == null ? REGEX : engine;
        synchronized (LOCK) {
            SLOW.clear();
        }
    }

    @VisibleForTesting
    static int stuckForTest() {
        synchronized (LOCK) {
            return sStuck;
        }
    }

    /**
     * A cautious estimate of how many ways a regex engine may have to try on a text. Branches add
     * up, parts after each other multiply, and each {@code *} or {@code +} is worth the text's
     * length. Whatever can explode (a repeat inside a repeat, choices inside a repeat, a back
     * reference) and whatever isn't understood here counts as endless.
     */
    private static final class Cost {

        private static final double ENDLESS = Double.POSITIVE_INFINITY;
        private static final int MAX_DEPTH = 50;
        private static final int MAX_REPEAT = 1000;

        private final String mRegex;
        private final double mTextLength;
        private int mPos;
        private int mDepth;

        private Cost(String regex, int textLength) {
            mRegex = regex;
            mTextLength = Math.max(1, textLength);
        }

        static double of(String regex, int textLength) {
            final Cost cost = new Cost(regex, textLength);
            final double ways = cost.alternatives();
            // The search starts at every character. A ')' left over means it was read wrongly.
            return cost.mPos < regex.length() ? ENDLESS : ways * cost.mTextLength;
        }

        /** Up to the end or the closing bracket of the group, which is not consumed. */
        private double alternatives() {
            double sum = 0;
            double branch = 1;
            while (mPos < mRegex.length() && mRegex.charAt(mPos) != ')') {
                if (mRegex.charAt(mPos) == '|') {
                    mPos++;
                    sum += branch;
                    branch = 1;
                } else {
                    branch *= repeated();
                }
                if (branch == ENDLESS || sum == ENDLESS) {
                    return ENDLESS;
                }
            }
            return sum + branch;
        }

        /** One character, class, escape or group, with its repeat. */
        private double repeated() {
            final boolean group = mRegex.charAt(mPos) == '(';
            final double once = group ? group() : single();
            if (once == ENDLESS || mPos >= mRegex.length()) {
                return once;
            }
            int min = 0;
            int max = Integer.MAX_VALUE;
            switch (mRegex.charAt(mPos)) {
                case '*' -> mPos++;
                case '+' -> {
                    mPos++;
                    min = 1;
                }
                case '?' -> {
                    mPos++;
                    max = 1;
                }
                case '{' -> {
                    final int end = mRegex.indexOf('}', mPos);
                    if (end < 0) {
                        return ENDLESS;
                    }
                    final String[] range = mRegex.substring(mPos + 1, end).split(",", -1);
                    mPos = end + 1;
                    try {
                        min = Integer.parseInt(range[0].trim());
                        max = range.length == 1 ? min
                            : range[1].trim().isEmpty() ? Integer.MAX_VALUE : Integer.parseInt(range[1].trim());
                    } catch (NumberFormatException e) {
                        return ENDLESS;
                    }
                    if (min > MAX_REPEAT || (max > MAX_REPEAT && max != Integer.MAX_VALUE)) {
                        return ENDLESS;
                    }
                }
                default -> {
                    return once;
                }
            }
            // Lazy or possessive: not more ways. A second repeat isn't understood.
            if (mPos < mRegex.length() && (mRegex.charAt(mPos) == '?' || mRegex.charAt(mPos) == '+')) {
                mPos++;
            }
            if (mPos < mRegex.length() && "*+?{".indexOf(mRegex.charAt(mPos)) >= 0) {
                return ENDLESS;
            }
            final double counts = Math.min(mTextLength, (double) max - min) + 1;
            if (!group) {
                return counts;
            }
            if (max == Integer.MAX_VALUE) {
                return once > 1 ? ENDLESS : counts * Math.max(1, min);
            }
            return Math.pow(once, max) * counts * Math.max(1, max);
        }

        private double group() {
            mPos++;
            if (++mDepth > MAX_DEPTH) {
                return ENDLESS;
            }
            if (mPos < mRegex.length() && mRegex.charAt(mPos) == '?') {
                mPos++;
                if (!groupStart()) {
                    return ENDLESS;
                }
            }
            final double ways = alternatives();
            mDepth--;
            if (mPos >= mRegex.length()) {
                return ENDLESS;
            }
            mPos++;
            return ways;
        }

        /** After {@code (?}: skips the kind of the group; {@code false} if it isn't understood. */
        private boolean groupStart() {
            if (mRegex.startsWith("<", mPos)) {
                // A named group; looking behind tries every length.
                final int end = mRegex.indexOf('>', mPos);
                if (end < 0 || mRegex.startsWith("<=", mPos) || mRegex.startsWith("<!", mPos)) {
                    return false;
                }
                mPos = end + 1;
                return true;
            }
            if (mPos < mRegex.length() && "=!>:".indexOf(mRegex.charAt(mPos)) >= 0) {
                mPos++;
                return true;
            }
            // Flags: (?i) or (?i:…). With x, spaces and # mean something else.
            while (mPos < mRegex.length() && "imsuUdw-".indexOf(mRegex.charAt(mPos)) >= 0) {
                mPos++;
            }
            if (mPos < mRegex.length() && mRegex.charAt(mPos) == ':') {
                mPos++;
                return true;
            }
            return mPos < mRegex.length() && mRegex.charAt(mPos) == ')';
        }

        /** A character, a class or an escape: one way. */
        private double single() {
            final char c = mRegex.charAt(mPos++);
            if (c == '[') {
                return characterClass();
            }
            if (c != '\\') {
                return 1;
            }
            if (mPos >= mRegex.length()) {
                return ENDLESS;
            }
            final char escaped = mRegex.charAt(mPos++);
            if (escaped == 'k' || (escaped >= '1' && escaped <= '9')) {
                return ENDLESS;
            }
            if (escaped == 'Q') {
                final int end = mRegex.indexOf("\\E", mPos);
                mPos = end < 0 ? mRegex.length() : end + 2;
            } else if (escaped == 'c') {
                mPos = Math.min(mRegex.length(), mPos + 1);
            } else if ("pPxN".indexOf(escaped) >= 0 && mRegex.startsWith("{", mPos)) {
                final int end = mRegex.indexOf('}', mPos);
                if (end < 0) {
                    return ENDLESS;
                }
                mPos = end + 1;
            }
            return 1;
        }

        private double characterClass() {
            if (mRegex.startsWith("^", mPos)) {
                mPos++;
            }
            if (mRegex.startsWith("]", mPos)) {
                return ENDLESS;
            }
            int depth = 1;
            while (mPos < mRegex.length()) {
                final char c = mRegex.charAt(mPos++);
                if (c == '\\') {
                    if (mRegex.startsWith("Q", mPos)) {
                        return ENDLESS;
                    }
                    mPos++;
                } else if (c == '[') {
                    depth++;
                } else if (c == ']' && --depth == 0) {
                    return 1;
                }
            }
            return ENDLESS;
        }
    }

    private static final class MatchTimeoutException extends RuntimeException {
    }

    /**
     * Gives up once the regex engine has read too many characters. The desktop's engine reads
     * characters all the time, so this stops even a runaway match. The budget is shared with
     * sub-sequences. Android copies the text once instead: there the time limit above counts.
     */
    private static final class BudgetCharSequence implements CharSequence {
        private final CharSequence mText;
        private final int[] mReadsLeft;

        BudgetCharSequence(CharSequence text, int[] readsLeft) {
            mText = text;
            mReadsLeft = readsLeft;
        }

        @Override
        public char charAt(int index) {
            if (--mReadsLeft[0] < 0) {
                throw new MatchTimeoutException();
            }
            return mText.charAt(index);
        }

        @Override
        public int length() {
            return mText.length();
        }

        @NonNull
        @Override
        public CharSequence subSequence(int start, int end) {
            return new BudgetCharSequence(mText.subSequence(start, end), mReadsLeft);
        }

        @NonNull
        @Override
        public String toString() {
            return mText.toString();
        }
    }
}
