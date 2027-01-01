/*
 * Copyright (C) 2015 The Android Open Source Project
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
package com.android.settings.wifi;

import android.content.Context;
import android.net.NetworkInfo;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;
import com.android.settingslib.Utils;
import com.android.settingslib.wifi.AccessPoint;
import com.android.settingslib.wifi.AccessPointPreference;

public class LongPressAccessPointPreference extends AccessPointPreference {

    private final Fragment mFragment;
    private View.OnClickListener mInfoClickListener;

    public LongPressAccessPointPreference(AccessPoint accessPoint, Context context,
            UserBadgeCache cache, boolean forSavedNetworks, int iconResId, Fragment fragment) {
        super(accessPoint, context, cache, iconResId, forSavedNetworks);
        mFragment = fragment;
        setLayoutResource(R.layout.wifi_network_row);
    }

    @Override
    protected int getWidgetLayoutResourceId() {
        // The row layout already contains its icons and the button of the network page.
        return 0;
    }

    /** Shows the button at the end of the row that opens the page of the network. */
    public void setOnInfoClickListener(View.OnClickListener listener) {
        mInfoClickListener = listener;
        notifyChanged();
    }

    @Override
    public void onBindViewHolder(final PreferenceViewHolder view) {
        super.onBindViewHolder(view);
        if (mFragment != null) {
            view.itemView.setOnCreateContextMenuListener(mFragment);
            view.itemView.setTag(this);
            view.itemView.setLongClickable(true);
        }

        final AccessPoint accessPoint = getAccessPoint();
        final boolean active = accessPoint.isActive();
        final NetworkInfo networkInfo = accessPoint.getNetworkInfo();
        final boolean connected = active && networkInfo != null
                && networkInfo.getState() == NetworkInfo.State.CONNECTED;
        view.findViewById(R.id.wifi_check).setVisibility(connected ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.wifi_connecting)
                .setVisibility(active && !connected ? View.VISIBLE : View.GONE);

        final boolean secured = accessPoint.getSecurity() != AccessPoint.SECURITY_NONE
                && accessPoint.getSecurity() != AccessPoint.SECURITY_OWE;
        view.findViewById(R.id.wifi_lock).setVisibility(secured ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.friction_icon).setVisibility(
                !secured && accessPoint.isMetered() ? View.VISIBLE : View.GONE);

        final ImageView signal = (ImageView) view.findViewById(R.id.wifi_signal);
        final int level = accessPoint.getLevel();
        signal.setVisibility(level >= 0 ? View.VISIBLE : View.INVISIBLE);
        if (level >= 0) {
            signal.setImageResource(Utils.getWifiIconResource(level));
        }

        // The check mark already says "Connected"; TalkBack still reads the full summary.
        final TextView summary = (TextView) view.findViewById(android.R.id.summary);
        if (TextUtils.isEmpty(getSummary()) || isPlainState(getSummary())) {
            summary.setVisibility(View.GONE);
        }

        final View info = view.findViewById(R.id.settings_button);
        info.setContentDescription(
                getContext().getString(R.string.wifi_network_info, accessPoint.getTitle()));
        info.setOnClickListener(mInfoClickListener);
        info.setVisibility(mInfoClickListener != null ? View.VISIBLE : View.GONE);
    }

    private boolean isPlainState(CharSequence summary) {
        final String[] states = getContext().getResources().getStringArray(
                com.android.settingslib.R.array.wifi_status);
        return TextUtils.equals(summary, states[NetworkInfo.DetailedState.CONNECTED.ordinal()])
                || TextUtils.equals(summary, getContext().getString(
                        com.android.settingslib.R.string.wifi_remembered));
    }
}
