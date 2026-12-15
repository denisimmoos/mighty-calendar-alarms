// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import com.best.deskclock.R;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.databinding.ExpiredTimersActivityBinding;
import com.best.deskclock.utils.BackgroundImages;
import com.best.deskclock.utils.RingtoneLine;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.ThemeUtils;

/**
 * How the expired timer screen and its preview look: the background, the ringtone line and the
 * settings of the timer rows. Only drawing; what the buttons do stays in each screen.
 */
public final class ExpiredTimerLook {

    private final boolean mAreTimerButtonPositionsInverted;
    private final boolean mIsIndicatorStateDisplayed;
    private final String mTimerStyle;
    private final int mColorPaused;
    private final int mColorRunning;
    private final int mColorExpired;
    private final int mColorMissed;
    private final Typeface mRegularTypeface;
    private final Typeface mBoldTypeface;
    private final Typeface mTimerTimeTypeface;

    /** Reads the row settings once, when the screen opens. */
    public ExpiredTimerLook(@NonNull SharedPreferences prefs) {
        mAreTimerButtonPositionsInverted = SettingsDAO.areTimerButtonPositionsInverted(prefs);
        mIsIndicatorStateDisplayed = SettingsDAO.isTimerStateIndicatorDisplayed(prefs);
        mTimerStyle = SettingsDAO.getTimerStyle(prefs);
        mColorPaused = SettingsDAO.getPausedTimerIndicatorColor(prefs);
        mColorRunning = SettingsDAO.getRunningTimerIndicatorColor(prefs);
        mColorExpired = SettingsDAO.getExpiredTimerIndicatorColor(prefs);
        mColorMissed = SettingsDAO.getMissedTimerIndicatorColor(prefs);
        final String generalFontPath = SettingsDAO.getGeneralFont(prefs);
        mRegularTypeface = ThemeUtils.loadFont(generalFontPath);
        mBoldTypeface = ThemeUtils.boldTypeface(generalFontPath);
        mTimerTimeTypeface = ThemeUtils.loadFont(SettingsDAO.getTimerDurationFont(prefs));
    }

    /**
     * Inflates the compact row (portrait, compact timers on, not single timer mode) or the normal
     * row, with these settings applied; the screen binds the timer.
     */
    @NonNull
    public BaseTimerItem inflateRow(@NonNull LayoutInflater inflater, @NonNull ViewGroup parent,
                                    @NonNull SharedPreferences prefs) {
        final boolean isCompact = SettingsDAO.isCompactTimersDisplayed(prefs) && !SettingsDAO.isSingleTimerModeEnabled(prefs);
        final boolean useCompactLayout = ThemeUtils.isPortrait() && isCompact;
        final BaseTimerItem row = (BaseTimerItem) inflater.inflate(
            useCompactLayout ? R.layout.timer_item_compact : R.layout.timer_item, parent, false);
        applyTo(row);
        return row;
    }

    /** Applies the button order, fonts, state dot and, for the normal row, the timer style. */
    public void applyTo(@NonNull BaseTimerItem row) {
        row.setButtonPosition(mAreTimerButtonPositionsInverted);
        row.setGeneralFonts(mRegularTypeface, mBoldTypeface);
        row.setTimerTimeFont(mTimerTimeTypeface);
        row.setIndicatorStateDisplay(mIsIndicatorStateDisplayed);
        if (row instanceof TimerItem normalRow) {
            normalRow.setTimerStyle(mTimerStyle);
        }
        row.setIndicatorColors(mColorPaused, mColorRunning, mColorExpired, mColorMissed);
    }

    /**
     * Colours the window with the night background, shows the ringtone line if it is on, and
     * applies the transparent background or the background image.
     */
    public static void showBackground(@NonNull Activity activity, @NonNull SharedPreferences prefs,
                                      @NonNull ExpiredTimersActivityBinding binding) {
        final String activeAccentColor = ThemeUtils.isNight(activity.getResources())
            && !SettingsDAO.isAutoNightAccentColorEnabled(prefs)
            ? SettingsDAO.getNightAccentColor(prefs)
            : SettingsDAO.getAccentColor(prefs);
        activity.getWindow().setBackgroundDrawable(
            new ColorDrawable(ThemeUtils.getNightBackgroundColor(activity, activeAccentColor)));

        if (SettingsDAO.isTimerRingtoneTitleDisplayed(prefs)) {
            RingtoneLine.show(activity, binding.ringtoneIcon, binding.ringtoneTitle,
                RingtoneUtils.RINGTONE_SILENT.equals(DataModel.getDataModel().getTimerRingtoneUri()),
                DataModel.getDataModel().getTimerRingtoneTitle(),
                SettingsDAO.getTimerRingtoneTitleColor(prefs), ThemeUtils.boldTypeface(SettingsDAO.getGeneralFont(prefs)),
                SettingsDAO.isTimerTextShadowDisplayed(prefs), SettingsDAO.getTimerShadowOffset(prefs),
                SettingsDAO.getTimerShadowColor(prefs));
            binding.ringtoneLayout.setVisibility(VISIBLE);
        }

        if (SettingsDAO.isTimerBackgroundTransparent(prefs)) {
            binding.timerBackgroundImage.setVisibility(GONE);
            activity.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        } else if (!BackgroundImages.show(binding.timerBackgroundImage, SettingsDAO.getTimerBackgroundImage(prefs),
            null, SettingsDAO.isTimerBlurEffectEnabled(prefs), SettingsDAO.getTimerBlurIntensity(prefs))) {
            // No image, or it could not be read.
            binding.timerBackgroundImage.setVisibility(GONE);
        }
    }
}
