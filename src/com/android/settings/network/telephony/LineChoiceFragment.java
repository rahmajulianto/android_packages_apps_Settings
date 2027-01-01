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

import android.content.Context;
import android.os.Bundle;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;

import androidx.preference.CheckBoxPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceGroup;

import com.android.settings.R;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Single choice page for the SIM used for data, calls or SMS. */
public class LineChoiceFragment extends MobileNetworkSettings {
    public static final String EXTRA_CHOICE = "line_choice";
    public static final int DATA = 1;
    public static final int CALLS = 2;
    public static final int SMS = 3;

    private static final String KEY_LINES = "lines";
    private static final String KEY_SWITCHING_FOOTER = "switching_footer";
    /** Off on the data page, and ask every time on the others. */
    private static final int NO_LINE = SubscriptionManager.INVALID_SUBSCRIPTION_ID;

    private int getChoice() {
        final Bundle args = getArguments();
        return args == null ? DATA : args.getInt(EXTRA_CHOICE, DATA);
    }

    @Override
    protected boolean isV2Page(Context context) {
        return true;
    }

    @Override
    protected int getPageResId() {
        return getChoice() == DATA ? R.xml.cellular_data_line : R.xml.cellular_line_choice;
    }

    @Override
    protected boolean hasUsageHeader() {
        return false;
    }

    /** Data during calls is a setting of the SIM that is not used for data. */
    @Override
    protected int resolveSubId(Context context) {
        final int dataSubId = SubscriptionManager.getDefaultDataSubscriptionId();
        final List<SubscriptionInfo> lines = CellularLines.selectable(context);
        if (getChoice() == DATA && CellularLines.find(lines, dataSubId) != null) {
            for (SubscriptionInfo line : lines) {
                if (line.getSubscriptionId() != dataSubId) return line.getSubscriptionId();
            }
        }
        return NO_LINE;
    }

    @Override
    protected boolean isPageValid(Context context) {
        return !CellularLines.selectable(context).isEmpty();
    }

    @Override
    protected String getPageState(Context context) {
        return String.valueOf(resolveSubId(context));
    }

    @Override
    public void onLinesChanged() {
        super.onLinesChanged();
        showLines();
    }

    private void showLines() {
        final Context context = getContext();
        if (context == null || getPreferenceScreen() == null) return;
        final PreferenceGroup group = findPreference(KEY_LINES);
        if (group == null) return;
        final List<SubscriptionInfo> lines = CellularLines.selectable(context);
        final int selected = getSelected(context);
        final boolean data = getChoice() == DATA;
        final Set<String> keys = new HashSet<>();
        if (data) {
            showRow(group, keys, NO_LINE, 0, selected).setTitle(R.string.cellular_off);
        }
        for (int i = 0; i < lines.size(); i++) {
            final SubscriptionInfo line = lines.get(i);
            final Preference row = showRow(group, keys, line.getSubscriptionId(), i + 1, selected);
            CellularLines.showBadge(row, line, lines);
            row.setTitle(CellularLines.name(context, line));
            row.setSummary(CellularLines.number(context, line));
        }
        if (!data) {
            showRow(group, keys, NO_LINE, lines.size() + 1, selected)
                    .setTitle(R.string.calls_and_sms_ask_every_time);
        }
        for (int i = group.getPreferenceCount() - 1; i >= 0; i--) {
            if (!keys.contains(group.getPreference(i).getKey())) {
                group.removePreference(group.getPreference(i));
            }
        }
        showSwitchingFooter(context, lines);
    }

    private Preference showRow(PreferenceGroup group, Set<String> keys, int subId, int order,
            int selected) {
        final String key = "line_" + subId;
        keys.add(key);
        CheckBoxPreference row = group.findPreference(key);
        if (row == null) {
            row = new CheckBoxPreference(group.getContext());
            row.setKey(key);
            row.setPersistent(false);
            row.setLayoutResource(R.layout.ios_row_check);
            // The check mark follows the setting and not the tap.
            row.setOnPreferenceChangeListener((pref, value) -> {
                choose(subId);
                return false;
            });
            row.setOrder(order);
            group.addPreference(row);
        }
        row.setOrder(order);
        row.setChecked(subId == selected);
        return row;
    }

    private void showSwitchingFooter(Context context, List<SubscriptionInfo> lines) {
        final Preference footer = findPreference(KEY_SWITCHING_FOOTER);
        if (footer == null) return;
        final SubscriptionInfo line = CellularLines.find(lines, getSubId());
        footer.setVisible(line != null);
        if (line != null) {
            footer.setTitle(getString(R.string.cellular_switching_footer,
                    CellularLines.name(context, line)));
        }
    }

    private int getSelected(Context context) {
        final int subId;
        switch (getChoice()) {
            case CALLS:
                subId = new CallsDefaultSubscriptionController(context, KEY_LINES)
                        .getDefaultSubscriptionId();
                break;
            case SMS:
                subId = new SmsDefaultSubscriptionController(context, KEY_LINES)
                        .getDefaultSubscriptionId();
                break;
            default:
                final SubscriptionInfo line = CellularLines.dataLine(context);
                return line == null ? NO_LINE : line.getSubscriptionId();
        }
        return CellularLines.isActive(context, subId) ? subId : NO_LINE;
    }

    private void choose(int subId) {
        final Context context = getContext();
        if (context == null || subId == getSelected(context)) return;
        switch (getChoice()) {
            case CALLS:
                new CallsDefaultSubscriptionController(context, KEY_LINES)
                        .setDefaultSubscription(subId);
                break;
            case SMS:
                new SmsDefaultSubscriptionController(context, KEY_LINES)
                        .setDefaultSubscription(subId);
                break;
            default:
                chooseData(context, subId);
                break;
        }
        showLines();
    }

    private void chooseData(Context context, int subId) {
        final int current = SubscriptionManager.getDefaultDataSubscriptionId();
        final boolean hasCurrent = CellularLines.isActive(context, current);
        if (subId == NO_LINE) {
            if (hasCurrent) {
                MobileNetworkUtils.setMobileDataEnabled(context, current, false /* enabled */,
                        true /* disableOtherSubscriptions */);
            }
        } else if (subId == current) {
            MobileNetworkUtils.setMobileDataEnabled(context, subId, true /* enabled */,
                    false /* disableOtherSubscriptions */);
        } else if (hasCurrent) {
            MobileDataDialogFragment.newInstance(MobileDataDialogFragment.TYPE_MULTI_SIM_DIALOG,
                    subId).show(getFragmentManager(), "MobileDataDialog");
        } else {
            context.getSystemService(SubscriptionManager.class).setDefaultDataSubId(subId);
            MobileNetworkUtils.setMobileDataEnabled(context, subId, true /* enabled */,
                    true /* disableOtherSubscriptions */);
        }
    }
}
