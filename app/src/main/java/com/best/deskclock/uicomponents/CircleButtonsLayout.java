/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.uicomponents;

import static androidx.core.util.TypedValueCompat.dpToPx;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;

import com.best.deskclock.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.CircularProgressIndicator;

/**
 * This class adjusts the location of the reset button.
 */
public class CircleButtonsLayout extends FrameLayout {

    private final float mDiamOffset;

    @SuppressWarnings("unused")
    public CircleButtonsLayout(Context context) {
        this(context, null);
    }

    public CircleButtonsLayout(Context context, AttributeSet attrs) {
        super(context, attrs);

        final float strokeSize = dpToPx(6, getResources().getDisplayMetrics());
        mDiamOffset = strokeSize * 2;
    }

    @Override
    public void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // We must call onMeasure both before and after re-measuring our views because the circle
        // may not always be drawn here yet. The first onMeasure will force the circle to be drawn,
        // and the second will force our re-measurements to take effect.
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        remeasureViews();
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    protected void remeasureViews() {
        CircularProgressIndicator progressIndicator = findViewById(R.id.circular_progress_indicator);
        View resetOrEditButton = findViewById(R.id.reset_or_edit_button);

        final int frameWidth = getMeasuredWidth();
        final int frameHeight = getMeasuredHeight();
        final int minBound = Math.min(frameWidth, frameHeight);

        if (minBound <= 0) {
            return;
        }

        final int circleDiam = (int) (minBound - mDiamOffset);

        if (progressIndicator != null) {
            if (progressIndicator.getIndicatorSize() != circleDiam) {
                progressIndicator.setIndicatorSize(circleDiam);
            }
        }

        final View disk = findViewById(R.id.timer_disk);
        if (resetOrEditButton instanceof MaterialButton button && disk != null
                && disk.getVisibility() == VISIBLE) {
            placeButtonBesideFace(button, minBound, frameWidth - minBound, frameHeight - minBound);
            return;
        }
        if (resetOrEditButton instanceof MaterialButton button && mButtonDefaults != null) {
            restoreButton(button);
        }

        if (resetOrEditButton != null) {
            final MarginLayoutParams params = (MarginLayoutParams) resetOrEditButton.getLayoutParams();
            params.bottomMargin = circleDiam / 8;
            if (minBound == frameWidth) {
                params.bottomMargin += (frameHeight - frameWidth) / 2;
            }

            resetOrEditButton.setLayoutParams(params);
        }

    }

    /** Size, icon size and insets of the button as inflated, to restore them off the disk. */
    private int[] mButtonDefaults;

    /**
     * On the 60-minute face the button sits in the bottom-right corner of the square around the
     * face, outside the face: it never covers the centre hub or the disk (issue #4). It takes
     * 28 % of the face radius and is centred 84 % right and below the centre, which keeps it
     * just outside the face's edge and inside the square.
     *
     * @param extraWidth how much wider than high the frame is; the face is centred in it
     * @param extraHeight how much higher than wide the frame is
     */
    private void placeButtonBesideFace(MaterialButton button, int minBound, int extraWidth, int extraHeight) {
        final float face = minBound / 2f;
        final int size = Math.round(face * 0.28f);
        final LayoutParams params = (LayoutParams) button.getLayoutParams();
        if (mButtonDefaults == null) {
            mButtonDefaults = new int[] {params.width, params.height, button.getIconSize(), button.getInsetTop(),
                button.getInsetBottom(), button.getPaddingLeft(), button.getPaddingTop(),
                button.getPaddingRight(), button.getPaddingBottom(), button.getMinimumWidth(),
                button.getMinimumHeight(), params.gravity, params.getMarginEnd(), button.getIconPadding()};
        }
        final int iconSize = Math.round(size * 0.6f);
        if (button.getIconSize() != iconSize) {
            button.setIconSize(iconSize);
        }
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setIconPadding(0);
        final int pad = Math.max(0, (size - iconSize) / 2);
        button.setPadding(pad, pad, pad, pad);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setMinWidth(0);
        button.setMinHeight(0);
        final int edge = Math.round(face - face * 0.84f - size / 2f);
        params.width = size;
        params.height = size;
        params.gravity = android.view.Gravity.BOTTOM | android.view.Gravity.END;
        params.bottomMargin = Math.max(0, edge) + Math.max(0, extraHeight) / 2;
        params.setMarginEnd(Math.max(0, edge) + Math.max(0, extraWidth) / 2);
        button.setLayoutParams(params);
    }

    private void restoreButton(MaterialButton button) {
        final int[] d = mButtonDefaults;
        mButtonDefaults = null;
        final LayoutParams params = (LayoutParams) button.getLayoutParams();
        params.width = d[0];
        params.height = d[1];
        params.gravity = d[11];
        params.setMarginEnd(d[12]);
        button.setIconPadding(d[13]);
        button.setLayoutParams(params);
        button.setIconSize(d[2]);
        button.setInsetTop(d[3]);
        button.setInsetBottom(d[4]);
        button.setPadding(d[5], d[6], d[7], d[8]);
        button.setMinimumWidth(d[9]);
        button.setMinimumHeight(d[10]);
        button.setMinWidth(d[9]);
        button.setMinHeight(d[10]);
    }
}
