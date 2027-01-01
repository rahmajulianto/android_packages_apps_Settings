/*
 * Copyright (C) 2019 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.settings.network;

import android.app.settings.SettingsEnums;
import android.content.Context;
import android.text.TextUtils;

import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.android.settings.R;
import com.android.settings.TetherSettings;
import com.android.settings.core.SubSettingLauncher;
import com.android.settingslib.core.lifecycle.Lifecycle;

/** Personal Hotspot row of the Cellular page, which shows On or Off. */
public class PersonalHotspotController extends TetherPreferenceController {
    private Preference mRow;

    public PersonalHotspotController(Context context, Lifecycle lifecycle) {
        super(context, lifecycle);
    }

    @Override
    public void displayPreference(PreferenceScreen screen) {
        super.displayPreference(screen);
        mRow = screen.findPreference(getPreferenceKey());
        if (mRow == null) return;
        mRow.setLayoutResource(R.layout.ios_row_value);
        mRow.setTitle(R.string.cellular_hotspot);
    }

    @Override
    void updateSummary() {
        super.updateSummary();
        if (mRow == null) return;
        final boolean off = TextUtils.equals(mRow.getSummary(),
                mContext.getString(R.string.switch_off_text));
        mRow.setSummary(off ? R.string.cellular_off : R.string.cellular_on);
    }

    @Override
    void updateSummaryToOff() {
        if (mRow != null) mRow.setSummary(R.string.cellular_off);
    }

    @Override
    public boolean handlePreferenceTreeClick(Preference preference) {
        if (!TextUtils.equals(preference.getKey(), getPreferenceKey())) return false;
        new SubSettingLauncher(mContext)
                .setDestination(TetherSettings.class.getName())
                .setTitleRes(R.string.tether_settings_title_all)
                .setSourceMetricsCategory(SettingsEnums.MOBILE_NETWORK)
                .launch();
        return true;
    }
}
