/*
 * Copyright (C) 2016 The Android Open Source Project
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

package com.android.settings.deviceinfo.storage;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;

/**
 * StorageSummaryDonutPreference renders the top iOS-style horizontal multi-segment storage card
 * displaying real device capacity, used space, free space, and proportional category segments.
 */
public class StorageSummaryDonutPreference extends Preference {
    private long mUsedBytes;
    private long mTotalBytes;
    private long[] mCategoryBytes = new long[6];
    private boolean mHasCategories;

    public StorageSummaryDonutPreference(Context context) {
        this(context, null);
    }

    public StorageSummaryDonutPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.storage_summary_donut);
        setEnabled(false);
    }

    public void setPercent(long usedBytes, long totalBytes) {
        mUsedBytes = Math.max(0L, usedBytes);
        mTotalBytes = Math.max(0L, totalBytes);
        notifyChanged();
    }

    public void setCategories(long appsBytes, long photosBytes, long gamesBytes,
            long mediaBytes, long filesBytes, long systemBytes) {
        mCategoryBytes[0] = Math.max(0L, appsBytes);
        mCategoryBytes[1] = Math.max(0L, photosBytes);
        mCategoryBytes[2] = Math.max(0L, gamesBytes);
        mCategoryBytes[3] = Math.max(0L, mediaBytes);
        mCategoryBytes[4] = Math.max(0L, filesBytes);
        mCategoryBytes[5] = Math.max(0L, systemBytes);
        mHasCategories = true;
        notifyChanged();
    }

    static int[] categoryColors(Context ctx) {
        final boolean dark = (ctx.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return new int[] {
                dark ? 0xFFFF453A : 0xFFFF3B30, // Apps (Red)
                dark ? 0xFFFF9F0A : 0xFFFF9500, // Photos (Orange)
                dark ? 0xFFFFD60A : 0xFFFFCC00, // Games (Yellow)
                dark ? 0xFF30D158 : 0xFF34C759, // Media (Green)
                dark ? 0xFF0A84FF : 0xFF007AFF, // Files (Blue)
                dark ? 0xFF636366 : 0xFFAEAEB2, // System (Gray)
        };
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder view) {
        super.onBindViewHolder(view);
        view.itemView.setClickable(false);

        final Context ctx = getContext();
        final TextView deviceLabel = (TextView) view.findViewById(R.id.storage_device_label);
        if (deviceLabel != null) {
            final String model = TextUtils.isEmpty(Build.MODEL) ? "Device" : Build.MODEL;
            deviceLabel.setText(model);
        }

        final int[] colors = categoryColors(ctx);
        final IosStorageBarView bar = (IosStorageBarView) view.findViewById(R.id.ios_storage_bar);
        if (bar != null) {
            final long freeBytes = Math.max(0L, mTotalBytes - mUsedBytes);
            final String freeLabel = mTotalBytes > 0L
                    ? Formatter.formatShortFileSize(ctx, freeBytes) : "";
            bar.setStorageData(mTotalBytes, mUsedBytes, freeLabel,
                    mHasCategories ? mCategoryBytes : null,
                    mHasCategories ? colors : null);
        }

        final LinearLayout row1 = (LinearLayout) view.findViewById(R.id.ios_storage_legend_row1);
        final LinearLayout row2 = (LinearLayout) view.findViewById(R.id.ios_storage_legend_row2);
        if (row1 != null && row2 != null) {
            final int[] labels = new int[] {
                    R.string.storage_legend_apps,
                    R.string.storage_legend_photos,
                    R.string.storage_legend_games,
                    R.string.storage_legend_media,
                    R.string.storage_legend_files,
                    R.string.storage_legend_system,
            };
            populateLegendRow(ctx, row1, labels, colors, 0, 3);
            populateLegendRow(ctx, row2, labels, colors, 3, 6);
        }
    }

    private static void populateLegendRow(Context ctx, LinearLayout container, int[] labels,
            int[] colors, int start, int end) {
        container.removeAllViews();
        final float d = ctx.getResources().getDisplayMetrics().density;
        final int dotSize = Math.round(8f * d);
        final int dotGap = Math.round(5f * d);
        final int itemGap = Math.round(14f * d);
        final int textColor = ctx.getColor(R.color.md3_text_primary);

        for (int i = start; i < end; i++) {
            LinearLayout item = new LinearLayout(ctx);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);

            View dot = new View(ctx);
            GradientDrawable gd = new GradientDrawable();
            gd.setShape(GradientDrawable.OVAL);
            gd.setColor(colors[i]);
            dot.setBackground(gd);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dotSize, dotSize);
            dlp.setMarginEnd(dotGap);
            item.addView(dot, dlp);

            TextView tv = new TextView(ctx);
            tv.setText(labels[i]);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            tv.setTextColor(textColor);
            tv.setSingleLine(true);
            item.addView(tv);

            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i + 1 < end) {
                ilp.setMarginEnd(itemGap);
            }
            container.addView(item, ilp);
        }
    }
}
