/*
 * Copyright (C) 2017 The Android Open Source Project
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
import android.os.storage.VolumeInfo;
import android.text.TextUtils;
import android.text.format.Formatter;

import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.android.settings.R;
import com.android.settings.core.PreferenceControllerMixin;
import com.android.settingslib.core.AbstractPreferenceController;
import com.android.settingslib.deviceinfo.StorageVolumeProvider;

/**
 * Updates the horizontal iOS-style storage summary card with live total, used, and category sizes.
 */
public class StorageSummaryDonutPreferenceController extends AbstractPreferenceController implements
        PreferenceControllerMixin {
    private long mUsedBytes;
    private long mTotalBytes;
    private long mAppsBytes;
    private long mPhotosBytes;
    private long mGamesBytes;
    private long mMediaBytes;
    private long mFilesBytes;
    private long mSystemBytes;
    private boolean mHasCategories;
    private StorageSummaryDonutPreference mSummary;

    public StorageSummaryDonutPreferenceController(Context context) {
        super(context);
    }

    public static CharSequence convertUsedBytesToFormattedText(Context context, long usedBytes) {
        final Formatter.BytesResult result = Formatter.formatBytes(context.getResources(),
                usedBytes, 0);
        return TextUtils.expandTemplate(context.getText(R.string.storage_size_large_alternate),
                result.value, result.units);
    }

    @Override
    public void displayPreference(PreferenceScreen screen) {
        mSummary = screen.findPreference("pref_summary");
        if (mSummary != null) {
            mSummary.setEnabled(true);
        }
    }

    @Override
    public void updateState(Preference preference) {
        super.updateState(preference);
        StorageSummaryDonutPreference summary = (StorageSummaryDonutPreference) preference;
        final String usedText = Formatter.formatFileSize(mContext, mUsedBytes);
        final String totalText = Formatter.formatShortFileSize(mContext, mTotalBytes);
        summary.setTitle(mContext.getString(R.string.storage_used_of_total, usedText, totalText));
        summary.setSummary(null);
        summary.setPercent(mUsedBytes, mTotalBytes);
        if (mHasCategories) {
            summary.setCategories(mAppsBytes, mPhotosBytes, mGamesBytes,
                    mMediaBytes, mFilesBytes, mSystemBytes);
        }
        summary.setEnabled(true);
    }

    public void invalidateData() {
        if (mSummary != null) {
            updateState(mSummary);
        }
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public String getPreferenceKey() {
        return "pref_summary";
    }

    public void updateBytes(long used, long total) {
        mUsedBytes = used;
        mTotalBytes = total;
        invalidateData();
    }

    public void updateCategories(long apps, long photos, long games,
            long media, long files, long system) {
        mAppsBytes = apps;
        mPhotosBytes = photos;
        mGamesBytes = games;
        mMediaBytes = media;
        mFilesBytes = files;
        mSystemBytes = system;
        mHasCategories = true;
        invalidateData();
    }

    public void updateSizes(StorageVolumeProvider svp, VolumeInfo volume) {
        final long sharedDataSize = volume.getPath().getTotalSpace();
        long totalSize = svp.getPrimaryStorageSize();

        if (totalSize <= 0) {
            totalSize = sharedDataSize;
        }

        final long usedBytes = totalSize - volume.getPath().getFreeSpace();
        updateBytes(usedBytes, totalSize);
    }
}
