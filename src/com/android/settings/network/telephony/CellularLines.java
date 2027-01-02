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
import android.graphics.drawable.Drawable;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.text.BidiFormatter;
import android.text.TextDirectionHeuristics;
import android.text.TextUtils;

import androidx.preference.Preference;

import com.android.settings.R;
import com.android.settings.network.SubscriptionUtil;
import com.android.settingslib.DeviceInfoUtils;

import java.util.ArrayList;
import java.util.List;

/** What the Cellular pages need to know about the SIMs in the phone. */
public final class CellularLines {
    public static final int NONE = 0;
    public static final int ONE = 1;
    public static final int MULTI = 2;

    private CellularLines() {}

    /** SIMs in the phone, switched off ones included. */
    public static List<SubscriptionInfo> available(Context context) {
        final SubscriptionManager manager = context.getSystemService(SubscriptionManager.class);
        final List<SubscriptionInfo> lines = new ArrayList<>(
                SubscriptionUtil.getAvailableSubscriptions(context));
        if (manager != null) {
            for (SubscriptionInfo info : SubscriptionUtil.getActiveSubscriptions(manager)) {
                if (find(lines, info.getSubscriptionId()) == null) lines.add(info);
            }
        }
        return lines;
    }

    public static List<SubscriptionInfo> active(Context context) {
        final SubscriptionManager manager = context.getSystemService(SubscriptionManager.class);
        final List<SubscriptionInfo> enabled = new ArrayList<>();
        if (manager == null) return enabled;
        for (SubscriptionInfo info : SubscriptionUtil.getActiveSubscriptions(manager)) {
            if (manager.isSubscriptionEnabled(info.getSubscriptionId())) {
                enabled.add(info);
            }
        }
        return enabled;
    }

    /** Active SIMs a user can pick as the default for something. */
    static List<SubscriptionInfo> selectable(Context context) {
        final List<SubscriptionInfo> lines = new ArrayList<>(active(context));
        lines.removeIf(SubscriptionInfo::isOpportunistic);
        return lines;
    }

    static SubscriptionInfo find(List<SubscriptionInfo> lines, int subId) {
        for (SubscriptionInfo info : lines) {
            if (info.getSubscriptionId() == subId) return info;
        }
        return null;
    }

    static boolean isActive(Context context, int subId) {
        return find(active(context), subId) != null;
    }

    /** A single SIM that is switched off needs the list, where it can be switched on again. */
    public static int mode(Context context) {
        return mode(available(context), active(context));
    }

    private static int mode(List<SubscriptionInfo> lines, List<SubscriptionInfo> active) {
        if (lines.isEmpty()) return NONE;
        return lines.size() == 1 && find(active, lines.get(0).getSubscriptionId()) != null
                ? ONE : MULTI;
    }

    /** Changes when a SIM is inserted, removed, switched on or switched off. */
    public static String signature(Context context) {
        final StringBuilder out = new StringBuilder();
        final List<SubscriptionInfo> lines = available(context), active = active(context);
        out.append(mode(lines, active));
        for (SubscriptionInfo info : lines) {
            out.append(';').append(info.getSubscriptionId())
                    .append(find(active, info.getSubscriptionId()) != null ? '+' : '-');
        }
        return out.toString();
    }

    static CharSequence name(Context context, SubscriptionInfo info) {
        final CharSequence name = info.getDisplayName();
        return TextUtils.isEmpty(name) ? context.getString(R.string.cellular_sim_number,
                info.getSimSlotIndex() + 1) : name;
    }

    /** The number stored on the SIM, or null when the SIM does not know it. */
    static CharSequence number(Context context, SubscriptionInfo info) {
        final String number = DeviceInfoUtils.getFormattedPhoneNumber(context, info);
        return TextUtils.isEmpty(number) ? null : BidiFormatter.getInstance().unicodeWrap(
                number, TextDirectionHeuristics.LTR);
    }

    /** First letter of the name, or the slot number when two names start the same. */
    static void showBadge(Preference row, SubscriptionInfo info, List<SubscriptionInfo> lines) {
        final String text = badgeText(row.getContext(), info, lines);
        final Drawable old = row.getIcon();
        if (!(old instanceof LineBadgeDrawable) || !((LineBadgeDrawable) old).shows(text)) {
            row.setIcon(new LineBadgeDrawable(row.getContext(), text));
        }
    }

    private static String badgeText(Context context, SubscriptionInfo info,
            List<SubscriptionInfo> lines) {
        final String own = letter(context, info);
        for (SubscriptionInfo other : lines) {
            if (other.getSubscriptionId() != info.getSubscriptionId()
                    && own.equals(letter(context, other))) {
                return info.getSimSlotIndex() >= 0
                        ? String.valueOf(info.getSimSlotIndex() + 1) : own;
            }
        }
        return own;
    }

    private static String letter(Context context, SubscriptionInfo info) {
        final String name = name(context, info).toString().trim();
        if (name.isEmpty()) return "";
        return name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase();
    }

    static TelephonyManager telephony(Context context, int subId) {
        return TelephonyManager.from(context).createForSubscriptionId(subId);
    }

    /** The SIM that mobile data runs on now, or null when data is off. */
    static SubscriptionInfo dataLine(Context context) {
        final int subId = SubscriptionManager.getDefaultDataSubscriptionId();
        final SubscriptionInfo info = find(active(context), subId);
        return info != null && telephony(context, subId).isDataEnabled() ? info : null;
    }
}
