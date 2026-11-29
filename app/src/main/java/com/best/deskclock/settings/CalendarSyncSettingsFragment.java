// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import android.os.Bundle;

import com.best.deskclock.R;

/**
 * Settings screen for how often the app fetches calendar changes made elsewhere.
 */
public class CalendarSyncSettingsFragment extends ScreenFragment {

    @Override
    protected String getFragmentTitle() {
        return getString(R.string.calendar_sync_interval_title);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        addPreferencesFromResource(R.xml.settings_calendar_sync);
    }
}
