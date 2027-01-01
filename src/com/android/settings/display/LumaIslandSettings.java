package com.android.settings.display;

import android.app.settings.SettingsEnums;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.nfc.NfcAdapter;
import android.os.Bundle;
import android.provider.SearchIndexableResource;
import android.provider.Settings;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.preference.ListPreference;
import androidx.preference.MultiSelectListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceGroup;
import androidx.preference.TwoStatePreference;

import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;
import com.android.settingslib.utils.ThreadUtils;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Options of the Dynamic Island in SystemUI. The widgets write straight to Settings.System, which
 * com.android.systemui.qs.ios.LumaIslandSettings observes, so every change applies at once.
 */
@SearchIndexable
public class LumaIslandSettings extends SettingsPreferenceFragment {
    private static final String NFC = "luma_island_nfc";
    private static final String WELLBEING = "luma_island_wellbeing";
    private static final String WELLBEING_PACKAGES = "luma_island_wellbeing_packages";
    private static final String TEMPERATURE = "luma_island_temperature";
    private static final String PRAYER = "luma_island_prayer";
    private static final String PRAYER_CITY = "luma_island_prayer_city";
    private static final String PRAYER_LATITUDE = "luma_island_prayer_latitude";
    private static final String PRAYER_LONGITUDE = "luma_island_prayer_longitude";
    private static final String PRAYER_ZONE = "luma_island_prayer_zone";
    private static final String CUSTOM_CITY = "custom";
    private static final String DEFAULT_PACKAGES = "com.instagram.android";

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.DISPLAY;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // An older build stored the main switch as "1.0", which the switch would read as off.
        String main = Settings.System.getString(getContentResolver(), "luma_island_enabled");
        if (main != null && main.indexOf('.') >= 0) {
            Settings.System.putInt(getContentResolver(), "luma_island_enabled",
                    Settings.System.getFloat(getContentResolver(), "luma_island_enabled", 1f)
                            >= 0.5f ? 1 : 0);
        }
        addPreferencesFromResource(R.xml.luma_island_settings);
        if (NfcAdapter.getDefaultAdapter(getContext()) == null) removePreference(NFC);

        for (String key : new String[] {WELLBEING, TEMPERATURE, PRAYER}) {
            findPreference(key).setOnPreferenceChangeListener((preference, value) -> {
                showOptions(key, (Boolean) value);
                return true;
            });
            showOptions(key, ((TwoStatePreference) findPreference(key)).isChecked());
        }
        findPreference(PRAYER_CITY).setOnPreferenceChangeListener((preference, value) -> {
            showCoordinates(CUSTOM_CITY.equals(value));
            return true;
        });
        limit(PRAYER_LATITUDE, -11, 6);
        limit(PRAYER_LONGITUDE, 95, 141);
        loadApps();
    }

    /** Shows the options that follow a switch and share its key as prefix only while it is on. */
    private void showOptions(String key, boolean on) {
        PreferenceGroup group = findPreference("luma_island_optional");
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference p = group.getPreference(i);
            if (p.getKey().startsWith(key + "_")) p.setVisible(on);
        }
        if (on && PRAYER.equals(key)) {
            ListPreference city = findPreference(PRAYER_CITY);
            showCoordinates(CUSTOM_CITY.equals(city.getValue()));
        }
    }

    private void showCoordinates(boolean show) {
        for (String key : new String[] {PRAYER_LATITUDE, PRAYER_LONGITUDE, PRAYER_ZONE}) {
            findPreference(key).setVisible(show);
        }
    }

    private void limit(String key, int min, int max) {
        findPreference(key).setOnPreferenceChangeListener((preference, value) -> {
            try {
                double number = Double.parseDouble(value.toString().trim());
                if (number >= min && number <= max) return true;
            } catch (NumberFormatException ignored) {
                // The message below also covers text that is not a number.
            }
            Toast.makeText(getContext(), getString(R.string.luma_island_prayer_range, min, max),
                    Toast.LENGTH_SHORT).show();
            return false;
        });
    }

    private void loadApps() {
        MultiSelectListPreference preference = findPreference(WELLBEING_PACKAGES);
        preference.setEnabled(false);
        String saved = Settings.System.getString(getContentResolver(), WELLBEING_PACKAGES);
        Set<String> chosen = new HashSet<>(Arrays.asList(
                (saved == null ? DEFAULT_PACKAGES : saved).split(",")));
        PackageManager pm = getPackageManager();
        ThreadUtils.postOnBackgroundThread(() -> {
            Map<String, String> apps = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo info : pm.queryIntentActivities(launcher, 0)) {
                String name = info.activityInfo.packageName;
                String label = info.activityInfo.applicationInfo.loadLabel(pm).toString();
                String other = apps.get(label);
                // Two apps may have the same name.
                if (other != null && !other.equals(name)) label += " (" + name + ")";
                apps.put(label, name);
            }
            ThreadUtils.postOnMainThread(() -> {
                if (!isAdded()) return;
                // Apps that are not installed cannot be shown, so they also leave the selection.
                chosen.retainAll(apps.values());
                preference.setEntries(apps.keySet().toArray(new CharSequence[0]));
                preference.setEntryValues(apps.values().toArray(new CharSequence[0]));
                preference.setValues(chosen);
                preference.setSummary(names(apps, chosen));
                preference.setOnPreferenceChangeListener((p, value) -> {
                    @SuppressWarnings("unchecked")
                    Set<String> packages = (Set<String>) value;
                    Settings.System.putString(getContentResolver(), WELLBEING_PACKAGES,
                            TextUtils.join(",", packages));
                    p.setSummary(names(apps, packages));
                    return true;
                });
                preference.setEnabled(true);
            });
        });
    }

    private static String names(Map<String, String> apps, Set<String> chosen) {
        StringBuilder names = new StringBuilder();
        for (Map.Entry<String, String> app : apps.entrySet()) {
            if (!chosen.contains(app.getValue())) continue;
            if (names.length() > 0) names.append(", ");
            names.append(app.getKey());
        }
        return names.toString();
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider() {
                @Override
                public List<SearchIndexableResource> getXmlResourcesToIndex(Context context,
                        boolean enabled) {
                    SearchIndexableResource page = new SearchIndexableResource(context);
                    page.xmlResId = R.xml.luma_island_settings;
                    return Collections.singletonList(page);
                }
            };
}
