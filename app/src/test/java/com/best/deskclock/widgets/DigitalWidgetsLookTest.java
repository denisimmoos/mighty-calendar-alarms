// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RemoteViews;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.settings.PreferencesKeys;
import com.best.deskclock.utils.SdkUtils;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Pins what the digital, next-alarm and vertical widgets show: the next alarm and its title in the
 * default or a custom colour, the background colour, the date and next alarm of the off-screen
 * sizer, the measured text sizes, and the world-city colours of the digital widget. Written before
 * the three providers share this code (#95).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class DigitalWidgetsLookTest {

    private static final String TIME = "Wed 7:00";
    private static final String TITLE = "Dentist";

    private final Context mContext = ApplicationProvider.getApplicationContext();
    private final SharedPreferences mPrefs = DeskClockApplication.getDefaultSharedPreferences(mContext);

    private enum Kind {
        DIGITAL(PreferencesKeys.KEY_DIGITAL_WIDGET_DEFAULT_NEXT_ALARM_COLOR,
            PreferencesKeys.KEY_DIGITAL_WIDGET_CUSTOM_NEXT_ALARM_COLOR,
            PreferencesKeys.KEY_DIGITAL_WIDGET_DEFAULT_BACKGROUND_COLOR,
            PreferencesKeys.KEY_DIGITAL_WIDGET_CUSTOM_BACKGROUND_COLOR,
            PreferencesKeys.KEY_DIGITAL_WIDGET_DISPLAY_BACKGROUND),
        NEXT_ALARM(PreferencesKeys.KEY_NEXT_ALARM_WIDGET_DEFAULT_ALARM_COLOR,
            PreferencesKeys.KEY_NEXT_ALARM_WIDGET_CUSTOM_ALARM_COLOR,
            PreferencesKeys.KEY_NEXT_ALARM_WIDGET_DEFAULT_BACKGROUND_COLOR,
            PreferencesKeys.KEY_NEXT_ALARM_WIDGET_CUSTOM_BACKGROUND_COLOR,
            PreferencesKeys.KEY_NEXT_ALARM_WIDGET_DISPLAY_BACKGROUND),
        VERTICAL(PreferencesKeys.KEY_VERTICAL_WIDGET_DEFAULT_NEXT_ALARM_COLOR,
            PreferencesKeys.KEY_VERTICAL_WIDGET_CUSTOM_NEXT_ALARM_COLOR,
            PreferencesKeys.KEY_VERTICAL_WIDGET_DEFAULT_BACKGROUND_COLOR,
            PreferencesKeys.KEY_VERTICAL_WIDGET_CUSTOM_BACKGROUND_COLOR,
            PreferencesKeys.KEY_VERTICAL_WIDGET_DISPLAY_BACKGROUND);

        final String defaultAlarmColor;
        final String customAlarmColor;
        final String defaultBackground;
        final String customBackground;
        final String showBackground;

        Kind(String defaultAlarmColor, String customAlarmColor, String defaultBackground, String customBackground,
             String showBackground) {
            this.defaultAlarmColor = defaultAlarmColor;
            this.customAlarmColor = customAlarmColor;
            this.defaultBackground = defaultBackground;
            this.customBackground = customBackground;
            this.showBackground = showBackground;
        }

        BaseDigitalAppWidgetProvider provider() {
            switch (this) {
                case DIGITAL:
                    return new DigitalAppWidgetProvider();
                case NEXT_ALARM:
                    return new NextAlarmAppWidgetProvider();
                default:
                    return new VerticalAppWidgetProvider();
            }
        }
    }

    private void basePrefs() {
        mPrefs.edit()
            .putBoolean(PreferencesKeys.KEY_DIGITAL_WIDGET_DISPLAY_NEXT_ALARM, true)
            .putBoolean(PreferencesKeys.KEY_VERTICAL_WIDGET_DISPLAY_NEXT_ALARM, true)
            .putBoolean(PreferencesKeys.KEY_DIGITAL_WIDGET_DISPLAY_NEXT_ALARM_TITLE, true)
            .commit();
    }

    private View apply(RemoteViews rv) {
        final ViewGroup parent = new FrameLayout(mContext);
        return rv.apply(mContext, parent);
    }

    // ---- next alarm ----

    @Test
    public void nextAlarmInDefaultAndCustomColor() {
        basePrefs();
        for (Kind kind : Kind.values()) {
            for (boolean defaultColor : new boolean[]{true, false}) {
                mPrefs.edit().putBoolean(kind.defaultAlarmColor, defaultColor)
                    .putInt(kind.customAlarmColor, Color.RED).commit();
                final BaseDigitalAppWidgetProvider p = kind.provider();
                final RemoteViews rv = new RemoteViews(mContext.getPackageName(), p.getLayoutWithoutShadowId());
                p.configureNextAlarm(rv, mContext, mPrefs, TIME);
                final View v = apply(rv);
                final String what = kind + " default=" + defaultColor;
                final TextView shown = v.findViewById(defaultColor ? p.getNextAlarmViewId() : p.getNextAlarmCustomViewId());
                final TextView hidden = v.findViewById(defaultColor ? p.getNextAlarmCustomViewId() : p.getNextAlarmViewId());
                assertEquals(what, View.VISIBLE, shown.getVisibility());
                assertEquals(what, View.VISIBLE,
                    v.findViewById(defaultColor ? p.getNextAlarmIconId() : p.getNextAlarmIconCustomId()).getVisibility());
                assertEquals(what, View.GONE, hidden.getVisibility());
                assertEquals(what, View.GONE,
                    v.findViewById(defaultColor ? p.getNextAlarmIconCustomId() : p.getNextAlarmIconId()).getVisibility());
                assertTrue(what, TIME.equalsIgnoreCase(shown.getText().toString()));
                if (!defaultColor) {
                    assertEquals(what, Color.RED, shown.getCurrentTextColor());
                }
            }
        }
    }

    @Test
    public void nextAlarmTitleInDefaultAndCustomColor() {
        basePrefs();
        checkTitle(Kind.DIGITAL, PreferencesKeys.KEY_DIGITAL_WIDGET_DEFAULT_NEXT_ALARM_TITLE_COLOR,
            PreferencesKeys.KEY_DIGITAL_WIDGET_CUSTOM_NEXT_ALARM_TITLE_COLOR);
        checkTitle(Kind.NEXT_ALARM, PreferencesKeys.KEY_NEXT_ALARM_WIDGET_DEFAULT_ALARM_TITLE_COLOR,
            PreferencesKeys.KEY_NEXT_ALARM_WIDGET_CUSTOM_ALARM_TITLE_COLOR);
    }

    private void checkTitle(Kind kind, String defaultKey, String customKey) {
        for (boolean defaultColor : new boolean[]{true, false}) {
            mPrefs.edit().putBoolean(defaultKey, defaultColor).putInt(customKey, Color.GREEN).commit();
            final BaseDigitalAppWidgetProvider p = kind.provider();
            final RemoteViews rv = new RemoteViews(mContext.getPackageName(), p.getLayoutWithoutShadowId());
            p.configureNextAlarm(rv, mContext, mPrefs, TIME);
            p.configureNextAlarmTitle(rv, mContext, mPrefs, TIME, TITLE);
            final View v = apply(rv);
            final String what = kind + " title default=" + defaultColor;
            final TextView shown = v.findViewById(defaultColor ? p.getNextAlarmTitleViewId() : p.getNextAlarmTitleCustomViewId());
            assertEquals(what, View.VISIBLE, shown.getVisibility());
            assertEquals(what, View.VISIBLE,
                v.findViewById(defaultColor ? p.getLabelIconViewId() : p.getLabelIconCustomViewId()).getVisibility());
            assertEquals(what, View.GONE,
                v.findViewById(defaultColor ? p.getNextAlarmTitleCustomViewId() : p.getNextAlarmTitleViewId()).getVisibility());
            assertEquals(what, View.GONE,
                v.findViewById(defaultColor ? p.getLabelIconCustomViewId() : p.getLabelIconViewId()).getVisibility());
            assertTrue(what, TITLE.equalsIgnoreCase(shown.getText().toString()));
            if (!defaultColor) {
                assertEquals(what, Color.GREEN, shown.getCurrentTextColor());
            }
        }
    }

    // ---- background ----

    @Test
    public void backgroundOnAndroid12AndLater() {
        checkBackgrounds();
    }

    @Test
    @Config(sdk = 30)
    public void backgroundBeforeAndroid12() {
        checkBackgrounds();
    }

    private void checkBackgrounds() {
        for (Kind kind : Kind.values()) {
            for (boolean defaultColor : new boolean[]{true, false}) {
                mPrefs.edit().putBoolean(kind.showBackground, true).putBoolean(kind.defaultBackground, defaultColor)
                    .putInt(kind.customBackground, Color.BLUE).commit();
                final BaseDigitalAppWidgetProvider p = kind.provider();
                final RemoteViews rv = new RemoteViews(mContext.getPackageName(), p.getLayoutWithoutShadowId());
                p.configureBackground(rv, mContext, mPrefs, 200, 100);
                final ImageView image = apply(rv).findViewById(R.id.digitalWidgetBackground);
                final String what = kind + " background default=" + defaultColor;
                final Drawable d = image.getDrawable();
                assertNotNull(what, d);
                // A custom colour, and the default colour on Android 12+, is a rounded bitmap of the
                // widget's size; before Android 12 the default colour is the background drawable.
                final boolean roundedBitmap = !defaultColor || SdkUtils.isAtLeastAndroid12();
                final boolean isSizedBitmap = d instanceof BitmapDrawable
                    && ((BitmapDrawable) d).getBitmap().getWidth() == 200
                    && ((BitmapDrawable) d).getBitmap().getHeight() == 100;
                assertEquals(what, roundedBitmap, isSizedBitmap);
            }
        }
    }

    // ---- sizer ----

    @Test
    public void sizerNextAlarm() {
        basePrefs();
        for (Kind kind : Kind.values()) {
            for (boolean defaultColor : new boolean[]{true, false}) {
                mPrefs.edit().putBoolean(kind.defaultAlarmColor, defaultColor)
                    .putInt(kind.customAlarmColor, Color.RED).commit();
                final BaseDigitalAppWidgetProvider p = kind.provider();
                final View sizer = LayoutInflater.from(mContext).inflate(p.getSizerLayoutWithoutShadowId(), null);
                p.configureSizerNextAlarm(sizer, mContext, mPrefs, TIME);
                final String what = kind + " sizer default=" + defaultColor;
                final TextView shown = sizer.findViewById(defaultColor ? p.getNextAlarmViewId() : p.getNextAlarmCustomViewId());
                assertEquals(what, View.VISIBLE, shown.getVisibility());
                assertEquals(what, View.GONE,
                    sizer.findViewById(defaultColor ? p.getNextAlarmCustomViewId() : p.getNextAlarmViewId()).getVisibility());
                assertTrue(what, TIME.equalsIgnoreCase(shown.getText().toString()));
            }
        }
    }

    @Test
    public void sizerDate() {
        // Vertical: date in the default or a custom colour.
        for (boolean defaultColor : new boolean[]{true, false}) {
            mPrefs.edit().putBoolean(PreferencesKeys.KEY_VERTICAL_WIDGET_DISPLAY_DATE, true)
                .putBoolean(PreferencesKeys.KEY_VERTICAL_WIDGET_DEFAULT_DATE_COLOR, defaultColor).commit();
            final BaseDigitalAppWidgetProvider p = Kind.VERTICAL.provider();
            final View sizer = LayoutInflater.from(mContext).inflate(p.getSizerLayoutWithoutShadowId(), null);
            p.configureSizerDate(sizer, mContext, mPrefs);
            final TextView shown = sizer.findViewById(defaultColor ? p.getDateViewId() : p.getDateCustomViewId());
            assertEquals(View.VISIBLE, shown.getVisibility());
            assertEquals(View.GONE,
                sizer.findViewById(defaultColor ? p.getDateCustomViewId() : p.getDateViewId()).getVisibility());
            assertTrue(shown.getText().length() > 0);
        }
        // Digital: the date at the top or below the clock, each in both colours.
        for (boolean top : new boolean[]{true, false}) {
            for (boolean defaultColor : new boolean[]{true, false}) {
                mPrefs.edit().putBoolean(PreferencesKeys.KEY_DIGITAL_WIDGET_DISPLAY_DATE, true)
                    .putBoolean(PreferencesKeys.KEY_DIGITAL_WIDGET_DISPLAY_TOP_DATE, top)
                    .putBoolean(PreferencesKeys.KEY_DIGITAL_WIDGET_DEFAULT_DATE_COLOR, defaultColor).commit();
                final BaseDigitalAppWidgetProvider p = Kind.DIGITAL.provider();
                final View sizer = LayoutInflater.from(mContext).inflate(p.getSizerLayoutWithoutShadowId(), null);
                p.configureSizerDate(sizer, mContext, mPrefs);
                final int defaultId = top ? p.getTopDateViewId() : p.getDateViewId();
                final int customId = top ? p.getTopDateCustomViewId() : p.getDateCustomViewId();
                final String what = "digital top=" + top + " default=" + defaultColor;
                final TextView shown = sizer.findViewById(defaultColor ? defaultId : customId);
                assertEquals(what, View.VISIBLE, shown.getVisibility());
                assertEquals(what, View.GONE, sizer.findViewById(defaultColor ? customId : defaultId).getVisibility());
                assertTrue(what, shown.getText().length() > 0);
            }
        }
    }

    @Test
    public void measuredSizesGoToTheShownViews() {
        for (Kind kind : Kind.values()) {
            for (boolean defaultColor : new boolean[]{true, false}) {
                mPrefs.edit().putBoolean(kind.defaultAlarmColor, defaultColor)
                    .putBoolean(PreferencesKeys.KEY_DIGITAL_WIDGET_DEFAULT_NEXT_ALARM_TITLE_COLOR, defaultColor)
                    .putBoolean(PreferencesKeys.KEY_NEXT_ALARM_WIDGET_DEFAULT_ALARM_TITLE_COLOR, defaultColor)
                    .commit();
                final BaseDigitalAppWidgetProvider p = kind.provider();
                final View sizer = LayoutInflater.from(mContext).inflate(p.getSizerLayoutWithoutShadowId(), null);
                final DigitalWidgetSizes sizes = new DigitalWidgetSizes(400, 200, 80);
                sizes.mFontSizePx = 41;
                sizes.mIconFontSizePx = 33;
                sizes.mIconPaddingPx = 7;
                p.configureNextAlarmForMeasurement(sizer, sizes, mPrefs);
                final String what = kind + " measure default=" + defaultColor;
                final TextView alarm = sizer.findViewById(defaultColor ? p.getNextAlarmViewId() : p.getNextAlarmCustomViewId());
                final TextView icon = sizer.findViewById(defaultColor ? p.getNextAlarmIconId() : p.getNextAlarmIconCustomId());
                assertEquals(what, 41f, alarm.getTextSize(), 0.01f);
                assertEquals(what, 33f, icon.getTextSize(), 0.01f);
                assertEquals(what, 7, icon.getPaddingLeft());
                if (kind != Kind.VERTICAL) {
                    final TextView title = sizer.findViewById(
                        defaultColor ? p.getNextAlarmTitleViewId() : p.getNextAlarmTitleCustomViewId());
                    final TextView label = sizer.findViewById(
                        defaultColor ? p.getLabelIconViewId() : p.getLabelIconCustomViewId());
                    assertEquals(what, 41f, title.getTextSize(), 0.01f);
                    assertEquals(what, 33f, label.getTextSize(), 0.01f);
                    assertEquals(what, 7, label.getPaddingLeft());
                }
            }
        }
    }

    // ---- world cities ----

    @Test
    public void digitalWidgetCityColors() {
        mPrefs.edit()
            .putBoolean(PreferencesKeys.KEY_DIGITAL_WIDGET_DEFAULT_CITY_CLOCK_COLOR, false)
            .putInt(PreferencesKeys.KEY_DIGITAL_WIDGET_CUSTOM_CITY_CLOCK_COLOR, Color.RED)
            .putBoolean(PreferencesKeys.KEY_DIGITAL_WIDGET_DEFAULT_CITY_NAME_COLOR, true)
            .putInt(PreferencesKeys.KEY_DIGITAL_WIDGET_CUSTOM_CITY_NAME_COLOR, Color.GREEN)
            .putBoolean(PreferencesKeys.KEY_DIGITAL_WIDGET_DEFAULT_CITY_NOTE_COLOR, false)
            .putInt(PreferencesKeys.KEY_DIGITAL_WIDGET_CUSTOM_CITY_NOTE_COLOR, Color.BLUE)
            .commit();
        final DigitalAppWidgetProvider provider = new DigitalAppWidgetProvider();
        final DigitalAppWidgetCityViewsFactory factory = new DigitalAppWidgetCityViewsFactory(mContext,
            new android.content.Intent());
        for (Object o : new Object[]{provider, factory}) {
            final boolean[] defaults;
            final int[] colors;
            if (o instanceof DigitalAppWidgetProvider p) {
                defaults = new boolean[]{p.isDefaultCityClockColor(mPrefs), p.isDefaultCityNameColor(mPrefs),
                    p.isDefaultCityNoteColor(mPrefs)};
                colors = new int[]{p.getCityClockColor(mPrefs), p.getCityNameColor(mPrefs), p.getCityNoteColor(mPrefs)};
            } else {
                final DigitalAppWidgetCityViewsFactory f = (DigitalAppWidgetCityViewsFactory) o;
                defaults = new boolean[]{f.isDefaultCityClockColor(mPrefs), f.isDefaultCityNameColor(mPrefs),
                    f.isDefaultCityNoteColor(mPrefs)};
                colors = new int[]{f.getCityClockColor(mPrefs), f.getCityNameColor(mPrefs), f.getCityNoteColor(mPrefs)};
            }
            final String what = o.getClass().getSimpleName();
            assertEquals(what, false, defaults[0]);
            assertEquals(what, true, defaults[1]);
            assertEquals(what, false, defaults[2]);
            assertEquals(what, Color.RED, colors[0]);
            assertEquals(what, Color.GREEN, colors[1]);
            assertEquals(what, Color.BLUE, colors[2]);
        }
        // The other digital widgets keep the default city colours.
        final BaseDigitalAppWidgetProvider vertical = new VerticalAppWidgetProvider();
        assertTrue(vertical.isDefaultCityClockColor(mPrefs));
        assertEquals(0, vertical.getCityClockColor(mPrefs));
    }
}
