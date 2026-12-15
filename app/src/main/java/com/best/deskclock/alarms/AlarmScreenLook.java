// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import static com.best.deskclock.settings.PreferencesDefaultValues.AMOLED_DARK_MODE;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.util.TypedValue;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.uicomponents.AnalogClock;
import com.best.deskclock.uicomponents.AutoSizingTextClock;
import com.best.deskclock.utils.BackgroundImages;
import com.best.deskclock.utils.ClockUtils;
import com.best.deskclock.utils.RingtoneLine;
import com.best.deskclock.utils.ThemeUtils;

import java.util.function.Supplier;

/**
 * How the ringing alarm screen and its preview look: background, clock and title. Only drawing;
 * what the buttons do stays in each screen.
 */
public final class AlarmScreenLook {

    private AlarmScreenLook() {
    }

    /** Applies a background image and a blur effect, or the plain background colour. */
    public static void showBackground(@NonNull Activity activity, @NonNull SharedPreferences prefs,
                                      @NonNull ImageView backgroundImage) {
        final String darkMode = SettingsDAO.getDarkMode(prefs);
        final boolean isAmoledMode = ThemeUtils.isNight(activity.getResources()) && darkMode.equals(AMOLED_DARK_MODE);
        int alarmBackgroundColor = isAmoledMode
            ? SettingsDAO.getAlarmBackgroundAmoledColor(prefs)
            : SettingsDAO.getAlarmBackgroundColor(prefs);
        final String imagePath = SettingsDAO.getAlarmBackgroundImage(prefs);
        if (!BackgroundImages.show(backgroundImage, imagePath, alarmBackgroundColor,
            SettingsDAO.isAlarmBlurEffectEnabled(prefs), SettingsDAO.getAlarmBlurIntensity(prefs))) {
            activity.getWindow().setBackgroundDrawable(new ColorDrawable(alarmBackgroundColor));
        }
    }

    /** Shows the digital or the analog clock in the chosen font, size and colour. */
    public static void showClock(@NonNull SharedPreferences prefs, @NonNull AutoSizingTextClock digitalClock,
                                 @NonNull AnalogClock analogClock, boolean shadow, float shadowRadius,
                                 int shadowOffset, int shadowColor) {
        final DataModel.ClockStyle alarmClockStyle = SettingsDAO.getAlarmClockStyle(prefs);
        final boolean isAlarmSecondHandDisplayed = SettingsDAO.isAlarmSecondHandDisplayed(prefs);
        final int alarmClockColor = SettingsDAO.getAlarmClockColor(prefs);
        final float alarmDigitalClockFontSize = SettingsDAO.getAlarmDigitalClockFontSize(prefs);

        ClockUtils.setClockStyle(alarmClockStyle, digitalClock, analogClock);

        if (alarmClockStyle == DataModel.ClockStyle.DIGITAL) {
            ClockUtils.setDigitalClockFont(digitalClock, SettingsDAO.getAlarmFont(prefs));
            ClockUtils.setDigitalClockTimeFormat(digitalClock, 0.4f, false, true, false, false);
            digitalClock.applyUserPreferredTextSizeSp(alarmDigitalClockFontSize);
            digitalClock.setTextColor(alarmClockColor);
            // Display a shadow if enabled in the settings
            if (shadow) {
                digitalClock.setShadowLayer(shadowRadius, shadowOffset, shadowOffset, shadowColor);
            }
        } else {
            ClockUtils.adjustAnalogClockSize(analogClock, SettingsDAO.getAlarmAnalogClockSize(prefs));
            ClockUtils.setAnalogClockSecondsEnabled(alarmClockStyle, analogClock, isAlarmSecondHandDisplayed);
        }
    }

    /**
     * Shows the ringtone line if it is on in the settings, else hides it. The name is read only
     * when the line is shown.
     */
    public static void showRingtoneLine(@NonNull Activity activity, @NonNull SharedPreferences prefs,
                                        @NonNull View layout, @NonNull ImageView icon, @NonNull TextView name,
                                        boolean silent, @NonNull Supplier<CharSequence> ringtoneName,
                                        Typeface boldTypeface, boolean shadow, int shadowOffset, int shadowColor) {
        final boolean shown = SettingsDAO.isRingtoneTitleDisplayed(prefs);
        layout.setVisibility(shown ? View.VISIBLE : View.GONE);
        if (shown) {
            RingtoneLine.show(activity, icon, name, silent, ringtoneName.get(), SettingsDAO.getRingtoneTitleColor(prefs),
                boldTypeface, shadow, shadowOffset, shadowColor);
        }
    }

    /** Styles the title; the screen sets its text. */
    public static void styleTitle(@NonNull TextView title, Typeface boldTypeface, float sizeSp, int color,
                                  boolean shadow, float shadowRadius, int shadowOffset, int shadowColor) {
        title.setTypeface(boldTypeface);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        title.setTextColor(color);
        // Allow text scrolling (all other attributes are indicated in the "alarm_activity.xml" file)
        title.setSelected(true);
        // Display a shadow if enabled in the settings
        if (shadow) {
            title.setShadowLayer(shadowRadius, shadowOffset, shadowOffset, shadowColor);
        }
    }
}
