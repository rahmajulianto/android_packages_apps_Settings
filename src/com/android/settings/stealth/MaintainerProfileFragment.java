package com.android.settings.stealth;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemProperties;
import android.system.Os;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.preference.Preference;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.core.SubSettingLauncher;
import com.android.settingslib.widget.LayoutPreference;

/** Maintainer page: banner, build facts, Telegram and the changelog. */
public class MaintainerProfileFragment extends SettingsPreferenceFragment {
    private static final String KEY_TELEGRAM = "maintainer_telegram";
    private static final String KEY_CHANGELOG = "maintainer_changelog";
    private static final String URL_TELEGRAM = "https://t.me/admsoloraya";

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.DEVICEINFO;
    }

    @Override
    protected int getPreferenceScreenResId() {
        return R.xml.maintainer_profile;
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        super.onCreatePreferences(savedInstanceState, rootKey);
        final LayoutPreference banner = findPreference("maintainer_banner");
        banner.findViewById(R.id.maintainer_banner_card).setClipToOutline(true);

        String type = SystemProperties.get("ro.nad.build.type", "UNOFFICIAL");
        if (type.isEmpty()) type = "UNOFFICIAL";
        setFact("maintainer_build_status", type + " · EOL");
        setFact("maintainer_security_patch", Build.VERSION.SECURITY_PATCH);
        setFact("maintainer_kernel", Os.uname().release);
        setFact("maintainer_signature", Build.TYPE + " / release-keys");
    }

    private void setFact(String key, String value) {
        final Preference row = findPreference(key);
        row.setSummary(value);
        row.setVisible(!TextUtils.isEmpty(value));
    }

    @Override
    public boolean onPreferenceTreeClick(Preference preference) {
        if (KEY_TELEGRAM.equals(preference.getKey())) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(URL_TELEGRAM))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(getContext(), URL_TELEGRAM, Toast.LENGTH_SHORT).show();
            }
            return true;
        }
        if (KEY_CHANGELOG.equals(preference.getKey())) {
            new SubSettingLauncher(getContext())
                    .setDestination("com.android.settings.du.Changelog")
                    .setTitleRes(R.string.maintainer_changelog_title)
                    .setSourceMetricsCategory(getMetricsCategory())
                    .launch();
            return true;
        }
        return super.onPreferenceTreeClick(preference);
    }
}
