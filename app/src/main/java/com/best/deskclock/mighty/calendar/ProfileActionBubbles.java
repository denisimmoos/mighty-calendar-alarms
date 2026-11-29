// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.PopupWindow;

import androidx.annotation.VisibleForTesting;

import com.best.deskclock.R;

/**
 * The bubbles shown when a profile is long-pressed: Clone profile on the left, Test profile on
 * the right, right below the pressed profile. The rest of the screen dims.
 * They go away when one is tapped, when tapping elsewhere, or with Back.
 */
final class ProfileActionBubbles {

    /** How much the screen behind the bubbles is dimmed. */
    private static final int SCRIM = 0x66000000;

    private ProfileActionBubbles() {
    }

    static PopupWindow show(View anchor, Runnable onClone, Runnable onTest) {
        final PopupWindow[] popup = new PopupWindow[1];
        final View content = build(anchor, () -> {
            popup[0].dismiss();
            onClone.run();
        }, () -> {
            popup[0].dismiss();
            onTest.run();
        }, () -> popup[0].dismiss());
        popup[0] = new PopupWindow(content,
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, true);
        popup[0].setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup[0].setAnimationStyle(android.R.style.Animation_Dialog);
        popup[0].setClippingEnabled(false);
        popup[0].showAtLocation(anchor, Gravity.NO_GRAVITY, 0, 0);
        return popup[0];
    }

    /** @return the full-screen layer: the dimmed background with the two bubbles below the profile */
    @VisibleForTesting
    static View build(View anchor, Runnable onClone, Runnable onTest, Runnable onOutside) {
        final Layer layer = new Layer(anchor);
        layer.setOnClickListener(v -> onOutside.run());
        final View row = LayoutInflater.from(anchor.getContext())
            .inflate(R.layout.calendar_profile_actions, layer, false);
        final FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        layer.addView(row, params);
        row.findViewById(R.id.profile_action_clone).setOnClickListener(v -> onClone.run());
        row.findViewById(R.id.profile_action_test).setOnClickListener(v -> onTest.run());
        layer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            layer.updateCard();
            // Right below the pressed profile; above it if there is no room below.
            int top = layer.mCard.bottom;
            if (top + row.getHeight() > layer.getHeight()) {
                top = layer.mCard.top - row.getHeight();
            }
            row.setTranslationY(Math.max(0, top));
        });
        return layer;
    }

    /** Dims the screen except the pressed profile, so it is clear which profile the bubbles are for. */
    private static final class Layer extends FrameLayout {

        private final View mAnchor;
        final android.graphics.Rect mCard = new android.graphics.Rect();

        Layer(View anchor) {
            super(anchor.getContext());
            mAnchor = anchor;
            setWillNotDraw(false);
        }

        void updateCard() {
            final int[] card = new int[2];
            final int[] own = new int[2];
            mAnchor.getLocationOnScreen(card);
            getLocationOnScreen(own);
            mCard.set(card[0] - own[0], card[1] - own[1],
                card[0] - own[0] + mAnchor.getWidth(), card[1] - own[1] + mAnchor.getHeight());
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            final float radius = mAnchor instanceof androidx.cardview.widget.CardView
                ? ((androidx.cardview.widget.CardView) mAnchor).getRadius() : 0;
            final android.graphics.Path hole = new android.graphics.Path();
            hole.addRoundRect(new android.graphics.RectF(mCard), radius, radius, android.graphics.Path.Direction.CW);
            canvas.save();
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                canvas.clipOutPath(hole);
            } else {
                canvas.clipPath(hole, android.graphics.Region.Op.DIFFERENCE);
            }
            canvas.drawColor(SCRIM);
            canvas.restore();
        }
    }
}
