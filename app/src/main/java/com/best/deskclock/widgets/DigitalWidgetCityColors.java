// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import android.content.SharedPreferences;

import com.best.deskclock.data.WidgetDAO;

/**
 * The world-city colours of the digital widget, read by the widget and by its city list, so both
 * always show the same colours.
 */
final class DigitalWidgetCityColors {

    private DigitalWidgetCityColors() {
    }

    static boolean isDefaultClockColor(SharedPreferences prefs) {
        return WidgetDAO.isDigitalWidgetDefaultCityClockColor(prefs);
    }

    static int clockColor(SharedPreferences prefs) {
        return WidgetDAO.getDigitalWidgetCustomCityClockColor(prefs);
    }

    static boolean isDefaultNameColor(SharedPreferences prefs) {
        return WidgetDAO.isDigitalWidgetDefaultCityNameColor(prefs);
    }

    static int nameColor(SharedPreferences prefs) {
        return WidgetDAO.getDigitalWidgetCustomCityNameColor(prefs);
    }

    static boolean isDefaultNoteColor(SharedPreferences prefs) {
        return WidgetDAO.isDigitalWidgetDefaultCityNoteColor(prefs);
    }

    static int noteColor(SharedPreferences prefs) {
        return WidgetDAO.getDigitalWidgetCustomCityNoteColor(prefs);
    }
}
