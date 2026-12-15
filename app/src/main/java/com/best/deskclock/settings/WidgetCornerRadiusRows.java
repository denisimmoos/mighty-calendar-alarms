// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import androidx.preference.Preference;

import com.best.deskclock.utils.SdkUtils;

/**
 * Shows or hides the "customize corner radius" switch and the radius slider of a widget settings
 * screen. Android 12+ rounds every widget background; before that only a custom background color
 * can be rounded.
 */
final class WidgetCornerRadiusRows {

    private WidgetCornerRadiusRows() {
    }

    static void show(Preference customizeSwitch, Preference radiusSlider,
                     boolean backgroundVisible, boolean customColor, boolean radiusCustomizable) {
        final boolean rounded = backgroundVisible && (SdkUtils.isAtLeastAndroid12() || customColor);
        customizeSwitch.setVisible(rounded);
        radiusSlider.setVisible(rounded && radiusCustomizable);
    }
}
