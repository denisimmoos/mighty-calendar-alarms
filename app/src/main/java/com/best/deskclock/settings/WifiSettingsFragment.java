// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import android.os.Bundle;

import com.best.deskclock.R;

/**
 * Settings > Wi-Fi: how long a network counts as in range for the Wi-Fi options of the calendar
 * profiles, with what that means.
 */
public class WifiSettingsFragment extends ScreenFragment {

    @Override
    protected String getFragmentTitle() {
        return getString(R.string.wifi_settings_title);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.settings_wifi);
    }
}
