package com.android.settings.network.telephony;

import android.app.settings.SettingsEnums;
import android.content.Context;
import android.net.NetworkPolicyManager;
import android.os.Bundle;

import androidx.preference.CheckBoxPreference;

import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;

/** iOS-style Data Mode selector backed by Android Data Saver (NetworkPolicyManager). */
public class CellularDataModeFragment extends SettingsPreferenceFragment {
    private static final String KEY_STANDARD = "data_mode_standard";
    private static final String KEY_LOW = "data_mode_low";

    private CheckBoxPreference mStandard;
    private CheckBoxPreference mLow;

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.MOBILE_NETWORK;
    }

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        addPreferencesFromResource(R.xml.cellular_data_mode);
        mStandard = findPreference(KEY_STANDARD);
        mLow = findPreference(KEY_LOW);
        if (mStandard != null) {
            mStandard.setOnPreferenceChangeListener((pref, val) -> {
                applyMode(false);
                return false;
            });
        }
        if (mLow != null) {
            mLow.setOnPreferenceChangeListener((pref, val) -> {
                applyMode(true);
                return false;
            });
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    private void applyMode(boolean lowData) {
        final Context ctx = getContext();
        if (ctx == null) return;
        NetworkPolicyManager.from(ctx).setRestrictBackground(lowData);
        refresh();
    }

    private void refresh() {
        final Context ctx = getContext();
        if (ctx == null) return;
        final boolean lowData = NetworkPolicyManager.from(ctx).getRestrictBackground();
        if (mStandard != null) mStandard.setChecked(!lowData);
        if (mLow != null) mLow.setChecked(lowData);
    }
}
