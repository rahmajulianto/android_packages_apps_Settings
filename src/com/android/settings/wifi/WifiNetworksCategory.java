/*
 * Copyright (C) 2026 The Android Open Source Project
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
import android.util.AttributeSet;
import android.view.View;

import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;

/** Section of the network list. A small spinner behind its title shows a running scan. */
public class WifiNetworksCategory extends PreferenceCategory {

    private boolean mScanning;

    public WifiNetworksCategory(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.wifi_networks_header);
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        holder.findViewById(R.id.scanning_progress)
                .setVisibility(mScanning ? View.VISIBLE : View.INVISIBLE);
    }

    public void setScanning(boolean scanning) {
        if (mScanning != scanning) {
            mScanning = scanning;
            notifyChanged();
        }
    }
}
