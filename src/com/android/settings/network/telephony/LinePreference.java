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
import android.telephony.SubscriptionInfo;
import android.text.TextUtils;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;

import java.util.List;

/** Row of the SIMs card: badge, name, number, and whether the SIM is on. */
class LinePreference extends Preference {
    private CharSequence mState;

    LinePreference(Context context) {
        super(context);
        setLayoutResource(R.layout.cellular_sim_row);
        setPersistent(false);
    }

    void show(SubscriptionInfo info, List<SubscriptionInfo> lines, boolean on) {
        final Context context = getContext();
        CellularLines.showBadge(this, info, lines);
        setTitle(CellularLines.name(context, info));
        setSummary(CellularLines.number(context, info));
        final CharSequence state = context.getString(
                on ? R.string.cellular_on : R.string.cellular_off);
        if (!TextUtils.equals(state, mState)) {
            mState = state;
            notifyChanged();
        }
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        ((TextView) holder.findViewById(R.id.widget_summary)).setText(mState);
    }
}
