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

package com.android.settings.network;

import android.app.settings.SettingsEnums;
import android.content.Context;
import android.os.UserManager;
import android.provider.SearchIndexableResource;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;

import com.android.settings.R;
import com.android.settings.network.telephony.CellularLines;
import com.android.settings.network.telephony.MobileNetworkSettings;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settings.search.Indexable;
import com.android.settingslib.core.AbstractPreferenceController;
import com.android.settingslib.search.SearchIndexable;

import java.util.ArrayList;
import java.util.List;

/**
 * The Cellular page. With one SIM it has the settings of that SIM, with more it has the default
 * lines and a list of SIMs, and without a SIM it says so.
 */
@SearchIndexable(forTarget = SearchIndexable.ALL & ~SearchIndexable.ARC)
public class MobileNetworkListFragment extends MobileNetworkSettings {
    private static final String LOG_TAG = "NetworkListFragment";

    private int mMode = -1;

    private int getMode(Context context) {
        // Stays the same for this fragment, a change of SIMs builds a new one.
        if (mMode < 0) {
            mMode = CellularLines.mode(context);
        }
        return mMode;
    }

    @Override
    protected boolean isV2Page(Context context) {
        return true;
    }

    @Override
    protected int getPageResId() {
        switch (getMode(getContext())) {
            case CellularLines.NONE:
                return R.xml.cellular_hub_none;
            case CellularLines.ONE:
                return R.xml.cellular_hub_one;
            default:
                return R.xml.cellular_hub_multi;
        }
    }

    @Override
    protected int resolveSubId(Context context) {
        if (getMode(context) != CellularLines.ONE) {
            return SubscriptionManager.INVALID_SUBSCRIPTION_ID;
        }
        final List<SubscriptionInfo> lines = CellularLines.active(context);
        return lines.isEmpty() ? SubscriptionManager.INVALID_SUBSCRIPTION_ID
                : lines.get(0).getSubscriptionId();
    }

    @Override
    protected boolean hasUsageHeader() {
        return false;
    }

    @Override
    protected boolean isPageValid(Context context) {
        return true;
    }

    @Override
    protected String getPageState(Context context) {
        return CellularLines.signature(context);
    }

    @Override
    protected String getLogTag() {
        return LOG_TAG;
    }

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.MOBILE_NETWORK_LIST;
    }

    @Override
    protected List<AbstractPreferenceController> createPreferenceControllers(Context context) {
        final List<AbstractPreferenceController> controllers =
                new ArrayList<>(super.createPreferenceControllers(context));
        controllers.add(new PersonalHotspotController(context, getSettingsLifecycle()));
        addUsageController(context, controllers);
        return controllers;
    }

    public static final Indexable.SearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider() {
                @Override
                public List<SearchIndexableResource> getXmlResourcesToIndex(Context context,
                        boolean enabled) {
                    final ArrayList<SearchIndexableResource> result = new ArrayList<>();
                    final SearchIndexableResource sir = new SearchIndexableResource(context);
                    sir.xmlResId = R.xml.cellular_hub_multi;
                    result.add(sir);
                    return result;
                }

                @Override
                protected boolean isPageSearchEnabled(Context context) {
                    return context.getSystemService(UserManager.class).isAdminUser();
                }
            };
}
