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
 * <p>
 * For the round + button (long press on the Calendar tab) the bubbles sit above the button, so
 * they never cover the tab bar, and the button stays undimmed as a circle, not as a square.
 */
public final class ProfileActionBubbles {

    /** How much the screen behind the bubbles is dimmed. */
    private static final int SCRIM = 0x66000000;

    private ProfileActionBubbles() {
    }

    static PopupWindow show(View anchor, Runnable onClone, Runnable onTest) {
        return show(anchor, 0, 0, onClone, 0, 0, onTest);
    }

    /**
     * Two other bubbles in the same design, for example Delete and Restore of a deleted profile.
     *
     * @param leftText  the left bubble's text, or 0 for Clone profile; its icon {@code leftIcon}
     * @param rightText the right bubble's text, or 0 for Test profile; its icon {@code rightIcon}
     */
    public static PopupWindow show(View anchor, int leftText, int leftIcon, Runnable onLeft,
                                   int rightText, int rightIcon, Runnable onRight) {
        final Runnable onClone = onLeft;
        final Runnable onTest = onRight;
        final PopupWindow[] popup = new PopupWindow[1];
        final View content = build(anchor, leftText, leftIcon, rightText, rightIcon, () -> {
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
        return build(anchor, 0, 0, 0, 0, onClone, onTest, onOutside);
    }

    @VisibleForTesting
    static View build(View anchor, int leftText, int leftIcon, int rightText, int rightIcon,
                      Runnable onClone, Runnable onTest, Runnable onOutside) {
        final Layer layer = new Layer(anchor);
        layer.setOnClickListener(v -> onOutside.run());
        final View row = LayoutInflater.from(anchor.getContext())
            .inflate(R.layout.calendar_profile_actions, layer, false);
        final FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        layer.addView(row, params);
        final com.google.android.material.button.MaterialButton left = row.findViewById(R.id.profile_action_clone);
        final com.google.android.material.button.MaterialButton right = row.findViewById(R.id.profile_action_test);
        if (leftText != 0) {
            left.setText(leftText);
            left.setIconResource(leftIcon);
        }
        if (rightText != 0) {
            right.setText(rightText);
            right.setIconResource(rightIcon);
        }
        row.findViewById(R.id.profile_action_clone).setOnClickListener(v -> onClone.run());
        row.findViewById(R.id.profile_action_test).setOnClickListener(v -> onTest.run());
        layer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            layer.updateCard();
            // Right below the pressed profile; above it if there is no room below. Above the
            // round + button, with a gap, so the tab bar below it stays free.
            int top = layer.mCard.bottom;
            if (isRoundButton(anchor)) {
                top = layer.mCard.top - row.getHeight()
                    - Math.round(12 * anchor.getResources().getDisplayMetrics().density);
            } else if (top + row.getHeight() > layer.getHeight()) {
                top = layer.mCard.top - row.getHeight();
            }
            row.setTranslationY(Math.max(0, top));
        });
        return layer;
    }

    /** @return true for the round + button: a floating action button */
    @VisibleForTesting
    static boolean isRoundButton(View anchor) {
        return anchor instanceof com.google.android.material.floatingactionbutton.FloatingActionButton;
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
            final android.graphics.Path hole = new android.graphics.Path();
            final android.graphics.RectF rect = new android.graphics.RectF(mCard);
            float[] radii = null;
            if (mAnchor instanceof androidx.cardview.widget.CardView card) {
                final float r = card.getRadius();
                radii = new float[]{r, r, r, r, r, r, r, r};
            } else if (mAnchor.getBackground() instanceof android.graphics.drawable.GradientDrawable shape
                && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                // A settings row, drawn as a card with rounded corners (rounder at a group's ends).
                radii = shape.getCornerRadii();
                if (radii == null) {
                    final float r = shape.getCornerRadius();
                    radii = new float[]{r, r, r, r, r, r, r, r};
                }
            }
            if (isRoundButton(mAnchor)) {
                // The round + button: a round hole, or a square of its bounds stays undimmed.
                hole.addOval(rect, android.graphics.Path.Direction.CW);
            } else if (radii != null && radii.length == 8) {
                hole.addRoundRect(rect, radii, android.graphics.Path.Direction.CW);
            } else {
                hole.addRect(rect, android.graphics.Path.Direction.CW);
            }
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
