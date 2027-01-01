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

package com.android.settings.network.telephony;

import android.app.settings.SettingsEnums;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.net.NetworkPolicyManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.telephony.CarrierConfigManager;
import android.telephony.ServiceState;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.text.TextUtils;

import androidx.fragment.app.FragmentManager;
import androidx.preference.Preference;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceScreen;

import com.android.internal.telephony.TelephonyIntents;
import com.android.settings.R;
import com.android.settings.core.SubSettingLauncher;
import com.android.settings.datausage.DataSaverSummary;
import com.android.settings.network.SubscriptionsChangeListener;
import com.android.settings.stealth.IosHeroPreference;
import com.android.settingslib.core.AbstractPreferenceController;
import com.android.settingslib.core.lifecycle.Lifecycle;
import com.android.settingslib.core.lifecycle.LifecycleObserver;
import com.android.settingslib.core.lifecycle.events.OnPause;
import com.android.settingslib.core.lifecycle.events.OnResume;

import java.util.List;
import java.util.Objects;

/**
 * The rows of the Cellular pages that only show a value or open another page. Every page uses
 * the part of them that is in its xml. It also tells the page when the SIMs change.
 */
class CellularRowsController extends AbstractPreferenceController implements
        LifecycleObserver, OnResume, OnPause,
        SubscriptionsChangeListener.SubscriptionsChangeListenerClient {

    interface Host {
        /** The state behind the rows changed. */
        void onLinesChanged();

        /** The carrier config or radio of this page's SIM changed. */
        void onLineConfigChanged();
    }

    private static final String KEY_HERO = "cellular_hero";
    private static final String KEY_OPTIONS = "cellular_options";
    private static final String KEY_DATA_LINE = "cellular_data_line";
    private static final String KEY_CALLS = "calls_preference";
    private static final String KEY_SMS = "sms_preference";
    private static final String KEY_SECTION = "line_section";
    private static final String KEY_CALLS_GROUP = "line_calls_group";
    private static final String KEY_NUMBER = "line_number";
    private static final String KEY_LABEL = "line_label";
    private static final String KEY_NETWORK = "network_selection";
    private static final String KEY_SAVER = "cellular_data_saver";
    private static final String KEY_DATA_MODE = "cellular_data_mode";
    private static final String KEY_SIMS = "sims";
    private static final String KEY_ADD = "add_more";
    private static final String KEY_APN = "telephony_apn_key";

    private final int mSubId;
    private final Host mHost;
    private final FragmentManager mFragmentManager;
    private final SubscriptionsChangeListener mLineListener;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mUpdate = this::update;
    private final ContentObserver mSettings = new ContentObserver(mHandler) {
        @Override
        public void onChange(boolean selfChange) {
            changed();
        }
    };
    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (isInitialStickyBroadcast()) return;
            final String action = intent.getAction();
            if (TelephonyIntents.ACTION_RADIO_TECHNOLOGY_CHANGED.equals(action)
                    || CarrierConfigManager.ACTION_CARRIER_CONFIG_CHANGED.equals(action)
                    && SubscriptionManager.isValidSubscriptionId(mSubId)
                    && intent.getIntExtra(CarrierConfigManager.EXTRA_SUBSCRIPTION_INDEX,
                            SubscriptionManager.INVALID_SUBSCRIPTION_ID) == mSubId) {
                mHost.onLineConfigChanged();
            } else {
                changed();
            }
        }
    };
    private PreferenceScreen mScreen;
    private boolean mNumberShown;

    CellularRowsController(Context context, Lifecycle lifecycle, FragmentManager fragmentManager,
            int subId, Host host) {
        super(context);
        mSubId = subId;
        mHost = host;
        mFragmentManager = fragmentManager;
        mLineListener = new SubscriptionsChangeListener(context, this);
        if (lifecycle != null) lifecycle.addObserver(this);
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public String getPreferenceKey() {
        return "cellular_rows";
    }

    @Override
    public void displayPreference(PreferenceScreen screen) {
        mScreen = screen;
        final Preference hero = screen.findPreference(KEY_HERO);
        if (hero instanceof IosHeroPreference) {
            final IosHeroPreference iosHero = (IosHeroPreference) hero;
            iosHero.setCentered(CellularLines.mode(mContext) == CellularLines.MULTI);
            if (MobileNetworkUtils.showEuiccSettings(mContext)) {
                iosHero.setSummary(R.string.cellular_hero_text_esim);
            }
            iosHero.setLearnMore(mContext.getString(R.string.cellular_learn_more),
                    this::showLearnMoreDialog);
        }
        final Preference add = screen.findPreference(KEY_ADD);
        if (add != null) add.setVisible(MobileNetworkUtils.showEuiccSettings(mContext));
        // TwoTargetPreference replaces a layout that is set in xml.
        for (String key : new String[] {KEY_ADD, KEY_APN}) {
            final Preference pref = screen.findPreference(key);
            if (pref != null) pref.setLayoutResource(R.layout.ios_row_value);
        }
        refresh();
    }

    @Override
    public void onResume() {
        mLineListener.start();
        final IntentFilter filter = new IntentFilter();
        filter.addAction(TelephonyIntents.ACTION_RADIO_TECHNOLOGY_CHANGED);
        filter.addAction(CarrierConfigManager.ACTION_CARRIER_CONFIG_CHANGED);
        filter.addAction(TelephonyIntents.ACTION_DEFAULT_DATA_SUBSCRIPTION_CHANGED);
        filter.addAction(TelephonyIntents.ACTION_DEFAULT_VOICE_SUBSCRIPTION_CHANGED);
        filter.addAction(SubscriptionManager.ACTION_DEFAULT_SMS_SUBSCRIPTION_CHANGED);
        mContext.registerReceiver(mReceiver, filter);
        observeSettings();
        update();
    }

    @Override
    public void onPause() {
        mLineListener.stop();
        mContext.unregisterReceiver(mReceiver);
        mContext.getContentResolver().unregisterContentObserver(mSettings);
        mHandler.removeCallbacks(mUpdate);
    }

    private void observeSettings() {
        observe(Settings.Global.MOBILE_DATA);
        observe(Settings.Global.DATA_ROAMING);
        for (SubscriptionInfo info : CellularLines.active(mContext)) {
            observe(Settings.Global.MOBILE_DATA + info.getSubscriptionId());
            observe(Settings.Global.DATA_ROAMING + info.getSubscriptionId());
        }
    }

    private void observe(String setting) {
        mContext.getContentResolver().registerContentObserver(
                Settings.Global.getUriFor(setting), false, mSettings);
    }

    @Override
    public void onAirplaneModeChanged(boolean airplaneModeEnabled) {
        changed();
    }

    @Override
    public void onSubscriptionsChanged() {
        changed();
    }

    /** Several listeners report the same change. */
    private void changed() {
        mHandler.removeCallbacks(mUpdate);
        mHandler.post(mUpdate);
    }

    private void update() {
        refresh();
        mHost.onLinesChanged();
    }

    private void refresh() {
        if (mScreen == null) return;
        final SubscriptionInfo line = CellularLines.find(CellularLines.active(mContext), mSubId);
        final Preference section = mScreen.findPreference(KEY_SECTION);
        if (section != null && line != null) section.setTitle(CellularLines.name(mContext, line));
        final Preference callsGroup = mScreen.findPreference(KEY_CALLS_GROUP);
        if (callsGroup != null && line != null) {
            callsGroup.setTitle(CellularLines.name(mContext, line));
        }

        final Preference options = mScreen.findPreference(KEY_OPTIONS);
        if (options != null) {
            options.setEnabled(line != null);
            options.setSummary(line == null ? null : mContext.getString(
                    CellularLines.telephony(mContext, mSubId).isDataRoamingEnabled()
                            ? R.string.cellular_roaming_on : R.string.cellular_roaming_off));
        }
        final Preference dataLine = mScreen.findPreference(KEY_DATA_LINE);
        if (dataLine != null) {
            final SubscriptionInfo used = CellularLines.dataLine(mContext);
            dataLine.setSummary(used == null ? mContext.getString(R.string.cellular_off)
                    : CellularLines.name(mContext, used));
        }
        final Preference label = mScreen.findPreference(KEY_LABEL);
        if (label != null) {
            label.setVisible(line != null);
            if (line != null) label.setSummary(CellularLines.name(mContext, line));
        }
        final Preference number = mScreen.findPreference(KEY_NUMBER);
        if (number != null) {
            number.setVisible(line != null);
            if (line != null) refreshNumber(number, line);
        }
        final Preference network = mScreen.findPreference(KEY_NETWORK);
        if (network != null) {
            final boolean shown = line != null
                    && MobileNetworkUtils.shouldDisplayNetworkSelectOptions(mContext, mSubId);
            network.setVisible(shown);
            if (shown) network.setSummary(networkName());
        }
        final boolean lowData = NetworkPolicyManager.from(mContext).getRestrictBackground();
        final Preference saver = mScreen.findPreference(KEY_SAVER);
        if (saver != null) {
            saver.setSummary(lowData ? R.string.cellular_on : R.string.cellular_off);
        }
        final Preference dataMode = mScreen.findPreference(KEY_DATA_MODE);
        if (dataMode != null) {
            dataMode.setSummary(lowData ? R.string.cellular_data_mode_low
                    : R.string.cellular_data_mode_standard);
        }
        final PreferenceGroup sims = mScreen.findPreference(KEY_SIMS);
        if (sims != null) refreshSims(sims);
    }

    private void refreshNumber(Preference pref, SubscriptionInfo line) {
        if (!mNumberShown && !mContext.getResources().getBoolean(
                R.bool.configShowDeviceSensitiveInfo)) {
            pref.setSummary(R.string.device_info_protected_single_press);
            return;
        }
        final CharSequence number = CellularLines.number(mContext, line);
        pref.setSummary(number == null ? mContext.getString(R.string.device_info_default)
                : number);
        pref.setSelectable(false);
    }

    private CharSequence networkName() {
        final ServiceState state = CellularLines.telephony(mContext, mSubId).getServiceState();
        return state != null && state.getState() == ServiceState.STATE_IN_SERVICE
                ? MobileNetworkUtils.getCurrentCarrierNameForDisplay(mContext, mSubId)
                : mContext.getString(R.string.network_disconnected);
    }

    private void refreshSims(PreferenceGroup group) {
        final List<SubscriptionInfo> lines = CellularLines.available(mContext);
        final List<SubscriptionInfo> active = CellularLines.active(mContext);
        for (int i = group.getPreferenceCount() - 1; i >= 0; i--) {
            final String key = group.getPreference(i).getKey();
            if (lines.stream().noneMatch(line -> Objects.equals(key, keyOf(line)))) {
                group.removePreference(group.getPreference(i));
            }
        }
        for (int i = 0; i < lines.size(); i++) {
            final SubscriptionInfo line = lines.get(i);
            final boolean on = CellularLines.find(active, line.getSubscriptionId()) != null;
            LinePreference row = group.findPreference(keyOf(line));
            if (row == null) {
                row = new LinePreference(group.getContext());
                row.setKey(keyOf(line));
                row.setOrder(i);
                final Bundle args = new Bundle();
                args.putInt(Settings.EXTRA_SUB_ID, line.getSubscriptionId());
                row.setIntent(launcher(MobileNetworkSettings.class.getName(), args)
                        .setTitleText(CellularLines.name(mContext, line)).toIntent());
                row.show(line, lines, on);
                group.addPreference(row);
            } else {
                row.show(line, lines, on);
            }
        }
    }

    private static String keyOf(SubscriptionInfo line) {
        return "line_" + line.getSubscriptionId();
    }

    private SubSettingLauncher launcher(String page, Bundle args) {
        return new SubSettingLauncher(mContext)
                .setDestination(page)
                .setArguments(args)
                .setSourceMetricsCategory(SettingsEnums.MOBILE_NETWORK);
    }

    private boolean open(String page, int title, int choice) {
        final Bundle args = new Bundle();
        args.putInt(Settings.EXTRA_SUB_ID, mSubId);
        args.putInt(LineChoiceFragment.EXTRA_CHOICE, choice);
        launcher(page, args).setTitleRes(title).launch();
        return true;
    }

    @Override
    public boolean handlePreferenceTreeClick(Preference preference) {
        final String key = preference.getKey();
        if (TextUtils.isEmpty(key)) return false;
        final String choicePage = LineChoiceFragment.class.getName();
        switch (key) {
            case KEY_OPTIONS:
                return open(CellularOptionsFragment.class.getName(), R.string.cellular_options, 0);
            case KEY_DATA_LINE:
                return open(choicePage, R.string.cellular_data, LineChoiceFragment.DATA);
            case KEY_CALLS:
                return open(choicePage, R.string.cellular_voice_line, LineChoiceFragment.CALLS);
            case KEY_SMS:
                return open(choicePage, R.string.cellular_sms_line, LineChoiceFragment.SMS);
            case KEY_NETWORK:
                return open(NetworkSelectionFragment.class.getName(),
                        R.string.cellular_network_selection, 0);
            case KEY_SAVER:
                return open(DataSaverSummary.class.getName(), R.string.data_saver_title, 0);
            case KEY_DATA_MODE:
                return open(CellularDataModeFragment.class.getName(), R.string.cellular_data_mode, 0);
            case KEY_NUMBER:
                mNumberShown = true;
                refresh();
                return true;
            case KEY_LABEL:
                RenameMobileNetworkDialogFragment.newInstance(mSubId).show(
                        mFragmentManager, RenameMobileNetworkDialogFragment.TAG);
                return true;
            default:
                return false;
        }
    }

    private void showLearnMoreDialog() {
        new android.app.AlertDialog.Builder(mContext)
                .setTitle(R.string.cellular_title)
                .setMessage(R.string.cellular_learn_more_body)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }
}
