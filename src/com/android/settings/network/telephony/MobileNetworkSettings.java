/*
 * Copyright (C) 2018 The Android Open Source Project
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

import android.app.Activity;
import android.app.settings.SettingsEnums;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.provider.SearchIndexableResource;
import android.provider.Settings;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.text.TextUtils;
import android.util.Log;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;

import androidx.annotation.VisibleForTesting;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.android.internal.telephony.TelephonyIntents;
import com.android.settings.R;
import com.android.settings.core.FeatureFlags;
import com.android.settings.dashboard.RestrictedDashboardFragment;
import com.android.settings.datausage.BillingCyclePreferenceController;
import com.android.settings.datausage.DataUsageSummaryPreferenceController;
import com.android.settings.development.featureflags.FeatureFlagPersistent;
import com.android.settings.network.telephony.cdma.CdmaSubscriptionPreferenceController;
import com.android.settings.network.telephony.cdma.CdmaSystemSelectPreferenceController;
import com.android.settings.network.telephony.gsm.AutoSelectPreferenceController;
import com.android.settings.network.telephony.gsm.OpenNetworkSelectPagePreferenceController;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settings.search.Indexable;
import com.android.settings.security.SimLockPreferenceController;
import com.android.settings.widget.PreferenceCategoryController;
import com.android.settingslib.core.AbstractPreferenceController;
import com.android.settingslib.search.SearchIndexable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

@SearchIndexable(forTarget = SearchIndexable.ALL & ~SearchIndexable.ARC)
public class MobileNetworkSettings extends RestrictedDashboardFragment implements
        CellularRowsController.Host {

    private static final String LOG_TAG = "NetworkSettings";
    public static final int REQUEST_CODE_EXIT_ECM = 17;
    public static final int REQUEST_CODE_DELETE_SUBSCRIPTION = 18;
    @VisibleForTesting
    static final String KEY_CLICKED_PREF = "key_clicked_pref";

    //String keys for preference lookup
    private static final String BUTTON_CDMA_SYSTEM_SELECT_KEY = "cdma_system_select_key";
    private static final String BUTTON_CDMA_SUBSCRIPTION_KEY = "cdma_subscription_key";

    private TelephonyManager mTelephonyManager;
    private int mSubId = SubscriptionManager.INVALID_SUBSCRIPTION_ID;

    private CdmaSystemSelectPreferenceController mCdmaSystemSelectPreferenceController;
    private CdmaSubscriptionPreferenceController mCdmaSubscriptionPreferenceController;

    private UserManager mUserManager;
    private String mClickedPrefKey;

    private List<AbstractPreferenceController> mHiddenControllerList;

    private static final long LEAVE_DELAY_MILLIS = 1500;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mLeave = this::leave;
    private String mPageState;
    private boolean mReloading;

    public MobileNetworkSettings() {
        super(UserManager.DISALLOW_CONFIG_MOBILE_NETWORKS);
    }

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.MOBILE_NETWORK;
    }

    /**
     * Invoked on each preference click in this hierarchy, overrides
     * PreferenceActivity's implementation.  Used to make sure we track the
     * preference click events.
     */
    @Override
    public boolean onPreferenceTreeClick(Preference preference) {
        if (super.onPreferenceTreeClick(preference)) {
            return true;
        }
        final String key = preference.getKey();

        if (TextUtils.equals(key, BUTTON_CDMA_SYSTEM_SELECT_KEY)
                || TextUtils.equals(key, BUTTON_CDMA_SUBSCRIPTION_KEY)) {
            if (mTelephonyManager.getEmergencyCallbackMode()) {
                startActivityForResult(
                        new Intent(TelephonyIntents.ACTION_SHOW_NOTICE_ECM_BLOCK_OTHERS, null),
                        REQUEST_CODE_EXIT_ECM);
                mClickedPrefKey = key;
            }
            return true;
        }

        return false;
    }

    /** The SIM this page is about. */
    protected int resolveSubId(Context context) {
        final int fallback = MobileNetworkUtils.getSearchableSubscriptionId(context);
        final Bundle args = getArguments();
        return args == null ? fallback : args.getInt(Settings.EXTRA_SUB_ID, fallback);
    }

    protected boolean isV2Page(Context context) {
        return FeatureFlagPersistent.isEnabled(context, FeatureFlags.NETWORK_INTERNET_V2);
    }

    protected int getSubId() {
        return mSubId;
    }

    /** The page for the v2 network settings. */
    protected int getPageResId() {
        return R.xml.mobile_network_settings_v2;
    }

    /** Whether the page has the legacy usage chart card at the bottom. */
    protected boolean hasUsageHeader() {
        return false;
    }

    /** False when the SIM of the page is gone. */
    protected boolean isPageValid(Context context) {
        return CellularLines.find(CellularLines.available(context), mSubId) != null;
    }

    /** The page is built again when this changes. */
    protected String getPageState(Context context) {
        return String.valueOf(CellularLines.isActive(context, mSubId));
    }

    @Override
    protected List<AbstractPreferenceController> createPreferenceControllers(Context context) {
        mSubId = resolveSubId(context);
        Log.i(LOG_TAG, "display subId: " + mSubId);

        final List<AbstractPreferenceController> controllers = new ArrayList<>();
        final boolean isValid = SubscriptionManager.isValidSubscriptionId(mSubId);
        if (isV2Page(context)) {
            mPageState = getPageState(context);
            if (isValid && hasUsageHeader()) {
                controllers.add(new DataUsageSummaryPreferenceController(getActivity(),
                        getSettingsLifecycle(), this, mSubId));
            }
            controllers.add(new SimLockPreferenceController(context));
            controllers.add(new CellularRowsController(context, getSettingsLifecycle(),
                    getFragmentManager(), mSubId, this));
        }
        return controllers;
    }

    /** For the page that lists the apps that used most mobile data (single or dual SIM). */
    protected void addUsageController(Context context,
            List<AbstractPreferenceController> controllers) {
        controllers.add(new CellularUsageController(context, getSettingsLifecycle(), mSubId));
    }

    private <T extends AbstractPreferenceController> void setUp(Class<T> type,
            Consumer<T> action) {
        final T controller = use(type);
        if (controller != null) {
            action.accept(controller);
        }
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);

        // Every page has only some of these.
        setUp(CallsDefaultSubscriptionController.class, c -> c.init(getLifecycle()));
        setUp(SmsDefaultSubscriptionController.class, c -> c.init(getLifecycle()));
        setUp(MobileNetworkSwitchController.class, c -> c.init(getLifecycle(), mSubId));
        setUp(CarrierSettingsVersionPreferenceController.class, c -> c.init(mSubId));
        setUp(BillingCyclePreferenceController.class, c -> c.init(mSubId));
        setUp(MmsMessagePreferenceController.class, c -> c.init(mSubId));
        setUp(DataDuringCallsPreferenceController.class, c -> c.init(getLifecycle(), mSubId));
        setUp(DisabledSubscriptionController.class, c -> c.init(getLifecycle(), mSubId));
        setUp(DeleteSimProfilePreferenceController.class, c -> c.init(mSubId, this,
                REQUEST_CODE_DELETE_SUBSCRIPTION));
        setUp(MobileDataPreferenceController.class, c -> c.init(getFragmentManager(), mSubId));
        setUp(RoamingPreferenceController.class, c -> c.init(getFragmentManager(), mSubId));
        setUp(ApnPreferenceController.class, c -> c.init(mSubId));
        setUp(CarrierPreferenceController.class, c -> c.init(mSubId));
        setUp(DataUsagePreferenceController.class, c -> c.init(mSubId));
        setUp(PreferredNetworkModePreferenceController.class, c -> c.init(mSubId));
        setUp(EnabledNetworkModePreferenceController.class, c -> c.init(getLifecycle(), mSubId));
        setUp(DataServiceSetupPreferenceController.class, c -> c.init(mSubId));
        setUp(EuiccPreferenceController.class, c -> c.init(mSubId));
        setUp(WifiCallingPreferenceController.class, c -> c.init(mSubId));

        setUp(AutoSelectPreferenceController.class, autoSelect -> {
            autoSelect.init(mSubId);
            setUp(OpenNetworkSelectPagePreferenceController.class, openNetworkSelect ->
                    autoSelect.addListener(openNetworkSelect.init(mSubId)));
            setUp(PreferenceCategoryController.class, c -> c.setChildren(
                    Arrays.asList(autoSelect)));
        });

        mCdmaSystemSelectPreferenceController = use(CdmaSystemSelectPreferenceController.class);
        if (mCdmaSystemSelectPreferenceController != null) {
            mCdmaSystemSelectPreferenceController.init(getPreferenceManager(), mSubId);
        }
        mCdmaSubscriptionPreferenceController = use(CdmaSubscriptionPreferenceController.class);
        if (mCdmaSubscriptionPreferenceController != null) {
            mCdmaSubscriptionPreferenceController.init(getPreferenceManager(), mSubId);
        }

        setUp(Enhanced4gLtePreferenceController.class, volte -> {
            volte.init(mSubId);
            setUp(VideoCallingPreferenceController.class, videoCalling ->
                    volte.addListener(videoCalling.init(mSubId)));
        });
    }

    @Override
    public void onLinesChanged() {
        final Context context = getContext();
        if (context == null || mReloading) {
            return;
        }
        mHandler.removeCallbacks(mLeave);
        if (!isPageValid(context)) {
            // The SIM can be missing for a moment while it is switched on or off.
            mHandler.postDelayed(mLeave, LEAVE_DELAY_MILLIS);
            return;
        }
        if (!TextUtils.equals(mPageState, getPageState(context))) {
            reload();
        }
        updateTitle(context);
    }

    @Override
    public void onLineConfigChanged() {
        reload();
    }

    /** The line page is named after its SIM. */
    protected void updateTitle(Context context) {
        if (getPageResId() != R.xml.mobile_network_settings_v2) {
            return;
        }
        final SubscriptionInfo line = CellularLines.find(CellularLines.available(context), mSubId);
        if (line != null && getActivity() != null) {
            getActivity().setTitle(CellularLines.name(context, line));
        }
    }

    /** Builds the page again, because the controllers read the SIM only once. */
    private void reload() {
        final FragmentManager manager = getFragmentManager();
        if (manager == null || mReloading || !isAdded()) {
            return;
        }
        mReloading = true;
        for (Fragment dialog : manager.getFragments()) {
            // Dialogs of preferences belong to this fragment and cannot outlive it.
            if (dialog instanceof DialogFragment && dialog.getTargetFragment() == this) {
                ((DialogFragment) dialog).dismissAllowingStateLoss();
            }
        }
        final Fragment page = Fragment.instantiate(getContext(), getClass().getName(),
                getArguments());
        manager.beginTransaction().replace(getId(), page, getTag()).commitAllowingStateLoss();
    }

    private void leave() {
        final Activity activity = getActivity();
        if (activity == null || isStateSaved() || isPageValid(activity)) {
            return;
        }
        if (activity instanceof MobileNetworkActivity) {
            ((MobileNetworkActivity) activity).onPageInvalid();
        } else {
            activity.finish();
        }
    }

    @Override
    public void onPause() {
        mHandler.removeCallbacks(mLeave);
        super.onPause();
    }

    @Override
    public void onCreate(Bundle icicle) {
        Log.i(LOG_TAG, "onCreate:+");
        super.onCreate(icicle);
        final Context context = getContext();

        mUserManager = (UserManager) context.getSystemService(Context.USER_SERVICE);
        mTelephonyManager = TelephonyManager.from(context).createForSubscriptionId(mSubId);

        onRestoreInstance(icicle);
    }

    @Override
    public void onExpandButtonClick() {
        final PreferenceScreen screen = getPreferenceScreen();
        mHiddenControllerList.stream()
                .filter(controller -> controller.isAvailable())
                .forEach(controller -> {
                    final String key = controller.getPreferenceKey();
                    final Preference preference = screen.findPreference(key);
                    controller.updateState(preference);
                });
        super.onExpandButtonClick();
    }

    /*
     * Replace design within {@link DashboardFragment#updatePreferenceStates()}
     */
    @Override
    protected void updatePreferenceStates() {
        mHiddenControllerList = new ArrayList<AbstractPreferenceController>();

        final PreferenceScreen screen = getPreferenceScreen();
        final Collection<List<AbstractPreferenceController>> controllerLists =
                getPreferenceControllers();
        controllerLists.stream().flatMap(Collection::stream)
                .forEach(controller -> {
                    final String key = controller.getPreferenceKey();
                    if (TextUtils.isEmpty(key)) {
                        return;
                    }
                    final Preference preference = screen.findPreference(key);
                    if (preference == null) {
                        return;
                    }
                    if (!isPreferenceExpanded(preference)) {
                        mHiddenControllerList.add(controller);
                        return;
                    }
                    if (!controller.isAvailable()) {
                        return;
                    }
                    controller.updateState(preference);
                });
    }

    @VisibleForTesting
    void onRestoreInstance(Bundle icicle) {
        if (icicle != null) {
            mClickedPrefKey = icicle.getString(KEY_CLICKED_PREF);
        }
    }

    @Override
    protected int getPreferenceScreenResId() {
        if (isV2Page(getContext())) {
            return getPageResId();
        } else {
            return R.xml.mobile_network_settings;
        }
    }

    @Override
    protected String getLogTag() {
        return LOG_TAG;
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(KEY_CLICKED_PREF, mClickedPrefKey);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        switch (requestCode) {
            case REQUEST_CODE_EXIT_ECM:
                if (resultCode != Activity.RESULT_CANCELED) {
                    // If the phone exits from ECM mode, show the CDMA
                    final Preference preference = getPreferenceScreen()
                            .findPreference(mClickedPrefKey);
                    if (preference != null) {
                        preference.performClick();
                    }
                }
                break;

            case REQUEST_CODE_DELETE_SUBSCRIPTION:
                final Activity activity = getActivity();
                if (activity != null && !activity.isFinishing()) {
                    activity.finish();
                }
                break;

            default:
                break;
        }
    }

    @Override
    public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
        // The v2 page has a row for it.
        if (SubscriptionManager.isValidSubscriptionId(mSubId)
                && !isV2Page(getContext())) {
            final MenuItem item = menu.add(Menu.NONE, R.id.edit_sim_name, Menu.NONE,
                    R.string.mobile_network_sim_name);
            item.setIcon(com.android.internal.R.drawable.ic_mode_edit);
            item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        }
        super.onCreateOptionsMenu(menu, inflater);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem menuItem) {
        if (SubscriptionManager.isValidSubscriptionId(mSubId)) {
            if (menuItem.getItemId() == R.id.edit_sim_name) {
                RenameMobileNetworkDialogFragment.newInstance(mSubId).show(
                        getFragmentManager(), RenameMobileNetworkDialogFragment.TAG);
                return true;
            }
        }
        return super.onOptionsItemSelected(menuItem);
    }

    public static final Indexable.SearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider() {
                @Override
                public List<SearchIndexableResource> getXmlResourcesToIndex(Context context,
                        boolean enabled) {
                    final ArrayList<SearchIndexableResource> result = new ArrayList<>();

                    final SearchIndexableResource sir = new SearchIndexableResource(context);
                    sir.xmlResId = FeatureFlagPersistent.isEnabled(context,
                            FeatureFlags.NETWORK_INTERNET_V2) ? R.xml.mobile_network_settings_v2
                            : R.xml.mobile_network_settings;
                    result.add(sir);
                    return result;
                }

                /** suppress full page if user is not admin */
                @Override
                protected boolean isPageSearchEnabled(Context context) {
                    return context.getSystemService(UserManager.class).isAdminUser();
                }
            };
}
