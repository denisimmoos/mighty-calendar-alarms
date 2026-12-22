// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static android.text.format.DateUtils.HOUR_IN_MILLIS;
import static android.text.format.DateUtils.MINUTE_IN_MILLIS;
import static android.text.format.DateUtils.SECOND_IN_MILLIS;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.icu.text.MeasureFormat;
import android.icu.util.Measure;
import android.icu.util.MeasureUnit;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.SeekBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.HapticFeedbackConstantsCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;

import com.best.deskclock.R;
import com.best.deskclock.utils.Utils;
import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.List;

/**
 * Visual timer: a 60-minute face with a colored disk that covers the remaining minutes and
 * shrinks back to 12 o'clock as time passes. When more than 60 minutes remain the disk is full.
 *
 * <p>The edge of the disk carries a round handle. Dragging the handle forwards or backwards
 * changes the time to the second (0:01 to 60:00; near a whole minute it lands on it). While dragging, {@link OnTimeDragListener}
 * gets the new value; it is applied when the finger is lifted. With a screen reader the disk
 * works like a slider, in steps of one minute.</p>
 */
public class TimerDiskView extends View {

    /** The face always shows one hour. */
    public static final long FACE_MILLIS = HOUR_IN_MILLIS;

    public interface OnTimeDragListener {
        /** The value shown while dragging, in whole seconds as milliseconds. */
        void onTimeDragging(long millis);

        /** The finger was lifted at {@code millis}. */
        void onTimeDragged(long millis);
    }

    private final Paint mFacePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mDiskPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHubPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHandlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHandleRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mDiskRect = new RectF();

    private final float mDensity;

    /** Remaining time shown by the disk. */
    private long mRemainingMillis;

    private boolean mDragEnabled = true;
    private boolean mDragging;
    private long mDragMillis;
    @Nullable
    private OnTimeDragListener mListener;

    public TimerDiskView(Context context) {
        this(context, null);
    }

    public TimerDiskView(Context context, AttributeSet attrs) {
        super(context, attrs);

        mDensity = context.getResources().getDisplayMetrics().density;

        final int primary = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLUE);
        final int onSurface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY);
        final int surface = hubColor(context);
        final int background = MaterialColors.getColor(context, android.R.attr.colorBackground, Color.WHITE);

        mFacePaint.setColor(ColorUtils.setAlphaComponent(primary, 0x2E));
        mDiskPaint.setColor(primary);
        mTickPaint.setColor(onSurface);
        mTickPaint.setStrokeCap(Paint.Cap.ROUND);
        mHubPaint.setColor(surface);
        mHandlePaint.setColor(background);
        mHandleRingPaint.setColor(primary);
        mHandleRingPaint.setStyle(Paint.Style.STROKE);
        mHandleRingPaint.setStrokeWidth(3 * mDensity);

        setContentDescription(context.getString(R.string.timer_disk_time));
        ViewCompat.setScreenReaderFocusable(this, true);
    }

    public void setOnTimeDragListener(@Nullable OnTimeDragListener listener) {
        mListener = listener;
    }

    /** The settings preview turns dragging off. */
    public void setDragEnabled(boolean enabled) {
        mDragEnabled = enabled;
        ViewCompat.setScreenReaderFocusable(this, enabled);
    }

    public boolean isDragging() {
        return mDragging;
    }

    public void setRemainingTime(long remainingMillis) {
        if (mDragging || mRemainingMillis == remainingMillis) {
            return;
        }
        mRemainingMillis = remainingMillis;
        invalidate();
    }

    /** The colour of the centre hub; also the background of the reset button inside the face. */
    public static int hubColor(Context context) {
        return MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainerHighest, Color.WHITE);
    }

    /** Diameter of the center hub, so the time text can be fitted into it. */
    public float getHubDiameter() {
        return 2 * hubRadius(faceRadius());
    }

    /** Fraction of the face covered by the disk, from 0 to 1. */
    static float fraction(long remainingMillis) {
        if (remainingMillis <= 0) {
            return 0f;
        }
        return Math.min(1f, remainingMillis / (float) FACE_MILLIS);
    }

    /** One second on the face, in degrees: the hour is 360 degrees. */
    static final double DEGREES_PER_SECOND = 0.1;

    /** A drag this close to a whole minute (in seconds) lands on it, so minutes stay easy to hit. */
    static final int MINUTE_MAGNET_SECONDS = 2;

    /**
     * Seconds (1 to 3600) for a touch angle in degrees, clockwise from 12 o'clock. The disk opens
     * counter-clockwise, so 15:00 is at 9 o'clock. Within {@link #MINUTE_MAGNET_SECONDS} of a whole
     * minute the value is that minute. {@code previous} stops the value from jumping across
     * 12 o'clock: it stays at 60:00 or 0:01 instead.
     */
    static int secondsForAngle(double clockwiseDegrees, int previous) {
        final double ccw = (360 - clockwiseDegrees) % 360;
        int seconds = (int) Math.round(ccw / DEGREES_PER_SECOND);
        final int minute = (int) Math.round(seconds / 60.0) * 60;
        if (Math.abs(seconds - minute) <= MINUTE_MAGNET_SECONDS) {
            seconds = minute;
        }
        final int hour = (int) (FACE_MILLIS / SECOND_IN_MILLIS);
        if (seconds <= 0 || seconds >= hour) {
            seconds = previous >= hour / 2 ? hour : 1;
        }
        if (previous >= hour * 3 / 4 && seconds <= hour / 4) {
            seconds = hour;
        } else if (previous <= hour / 4 && seconds >= hour * 3 / 4) {
            seconds = 1;
        }
        return Math.max(1, Math.min(hour, seconds));
    }

    private float faceRadius() {
        return Math.min(getWidth(), getHeight()) / 2f;
    }

    private float diskRadius(float face) {
        return face * 0.84f;
    }

    private float hubRadius(float face) {
        return face * 0.40f;
    }

    private long shownMillis() {
        return mDragging ? mDragMillis : mRemainingMillis;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        final float cx = getWidth() / 2f;
        final float cy = getHeight() / 2f;
        final float face = faceRadius();
        if (face <= 0) {
            return;
        }
        final float disk = diskRadius(face);

        // Face
        canvas.drawCircle(cx, cy, disk, mFacePaint);

        // Minute ticks around the disk; longer and thicker every 5 minutes.
        for (int i = 0; i < 60; i++) {
            final boolean major = i % 5 == 0;
            final double a = Math.toRadians(i * 6);
            final float inner = major ? face * 0.88f : face * 0.91f;
            final float outer = face * 0.98f;
            mTickPaint.setStrokeWidth((major ? 2.5f : 1.2f) * mDensity);
            final float sin = (float) Math.sin(a);
            final float cos = (float) Math.cos(a);
            canvas.drawLine(cx + sin * inner, cy - cos * inner, cx + sin * outer, cy - cos * outer, mTickPaint);
        }

        // Disk, opening counter-clockwise from 12 o'clock.
        final float f = fraction(shownMillis());
        mDiskRect.set(cx - disk, cy - disk, cx + disk, cy + disk);
        if (f >= 1f) {
            canvas.drawCircle(cx, cy, disk, mDiskPaint);
        } else if (f > 0f) {
            canvas.drawArc(mDiskRect, -90f, -360f * f, true, mDiskPaint);
        }

        // Center hub for the time text.
        canvas.drawCircle(cx, cy, hubRadius(face), mHubPaint);

        // Handle on the edge of the disk.
        if (mDragEnabled) {
            final double a = Math.toRadians(-360f * f);
            final float hr = handleRadius(face);
            final float hx = cx + (float) Math.sin(a) * disk;
            final float hy = cy - (float) Math.cos(a) * disk;
            canvas.drawCircle(hx, hy, hr, mHandlePaint);
            canvas.drawCircle(hx, hy, hr, mHandleRingPaint);
        }
    }

    private float handleRadius(float face) {
        return Math.max(9 * mDensity, face * 0.09f);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!mDragEnabled || !isEnabled()) {
            return false;
        }

        final float cx = getWidth() / 2f;
        final float cy = getHeight() / 2f;
        final float dx = event.getX() - cx;
        final float dy = event.getY() - cy;
        final double clockwise = (Math.toDegrees(Math.atan2(dx, -dy)) + 360) % 360;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                final float face = faceRadius();
                final float disk = diskRadius(face);
                final double a = Math.toRadians(-360f * fraction(mRemainingMillis));
                final float hx = (float) Math.sin(a) * disk;
                final float hy = -(float) Math.cos(a) * disk;
                // Generous grab area: the handle plus a finger's width.
                final float grab = handleRadius(face) + 16 * mDensity;
                if (Math.hypot(dx - hx, dy - hy) > grab) {
                    return false;
                }
                mDragging = true;
                mDragMillis = startSeconds() * SECOND_IN_MILLIS;
                disallowIntercept(true);
                return true;
            }

            case MotionEvent.ACTION_MOVE -> {
                if (!mDragging) {
                    return false;
                }
                final int previous = (int) (mDragMillis / SECOND_IN_MILLIS);
                final int seconds = secondsForAngle(clockwise, previous);
                if (seconds != previous) {
                    mDragMillis = seconds * SECOND_IN_MILLIS;
                    // A tick for each minute passed, not for every second.
                    if ((seconds - 1) / 60 != (previous - 1) / 60) {
                        Utils.performHapticFeedback(this, HapticFeedbackConstantsCompat.CLOCK_TICK);
                    }
                    invalidate();
                    if (mListener != null) {
                        mListener.onTimeDragging(mDragMillis);
                    }
                }
                return true;
            }

            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!mDragging) {
                    return false;
                }
                mDragging = false;
                disallowIntercept(false);
                mRemainingMillis = mDragMillis;
                invalidate();
                if (mListener != null) {
                    mListener.onTimeDragged(mDragMillis);
                }
                return true;
            }
        }
        return mDragging;
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return SeekBar.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        final AccessibilityNodeInfoCompat node = AccessibilityNodeInfoCompat.wrap(info);
        node.setStateDescription(spokenTime(getContext(), mRemainingMillis));
        if (!mDragEnabled || !isEnabled()) {
            return;
        }
        if (canStep(1)) {
            node.addAction(AccessibilityActionCompat.ACTION_SCROLL_FORWARD);
        }
        if (canStep(-1)) {
            node.addAction(AccessibilityActionCompat.ACTION_SCROLL_BACKWARD);
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, @Nullable Bundle arguments) {
        final int step = action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 1
            : action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD ? -1 : 0;
        if (step == 0) {
            return super.performAccessibilityAction(action, arguments);
        }
        if (!mDragEnabled || !isEnabled() || mDragging || !canStep(step)) {
            return false;
        }
        final long millis = Math.max(SECOND_IN_MILLIS,
            Math.min(FACE_MILLIS, wholeSeconds(mRemainingMillis) * SECOND_IN_MILLIS + step * MINUTE_IN_MILLIS));
        mRemainingMillis = millis;
        invalidate();
        if (mListener != null) {
            mListener.onTimeDragged(millis);
        }
        announceForAccessibility(spokenTime(getContext(), millis));
        return true;
    }

    /** One minute more or less stays on the face, as with the handle: 0:01 to 60:00. */
    private boolean canStep(int step) {
        return step > 0 ? mRemainingMillis < FACE_MILLIS : mRemainingMillis > SECOND_IN_MILLIS;
    }

    /** The time rounded up to seconds, as the time text shows it. */
    private static long wholeSeconds(long millis) {
        return (Math.max(0, millis) + SECOND_IN_MILLIS - 1) / SECOND_IN_MILLIS;
    }

    /** @return the time in words, such as "12 minutes, 30 seconds" */
    static String spokenTime(Context context, long millis) {
        final long seconds = wholeSeconds(millis);
        final List<Measure> parts = new ArrayList<>();
        if (seconds >= 3600) {
            parts.add(new Measure(seconds / 3600, MeasureUnit.HOUR));
        }
        if (seconds / 60 % 60 > 0) {
            parts.add(new Measure(seconds / 60 % 60, MeasureUnit.MINUTE));
        }
        if (seconds % 60 > 0 || parts.isEmpty()) {
            parts.add(new Measure(seconds % 60, MeasureUnit.SECOND));
        }
        return MeasureFormat.getInstance(context.getResources().getConfiguration().getLocales().get(0),
            MeasureFormat.FormatWidth.WIDE).formatMeasures(parts.toArray(new Measure[0]));
    }

    /** Seconds where a drag starts: the remaining time rounded up, 0:01 to 60:00. */
    private int startSeconds() {
        final long remaining = Math.max(0, Math.min(FACE_MILLIS, mRemainingMillis));
        final int seconds = (int) ((remaining + SECOND_IN_MILLIS - 1) / SECOND_IN_MILLIS);
        return Math.max(1, Math.min((int) (FACE_MILLIS / SECOND_IN_MILLIS), seconds));
    }

    private void disallowIntercept(boolean disallow) {
        final ViewParent parent = getParent();
        if (parent != null) {
            parent.requestDisallowInterceptTouchEvent(disallow);
        }
    }
}
