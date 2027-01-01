package com.android.settings.network.telephony;

import static android.net.NetworkPolicyManager.POLICY_REJECT_ON_DATA;
import static android.net.TrafficStats.UID_REMOVED;
import static android.net.TrafficStats.UID_TETHERING;

import android.app.ActivityManager;
import android.app.settings.SettingsEnums;
import android.app.usage.NetworkStats;
import android.app.usage.NetworkStats.Bucket;
import android.app.usage.NetworkStatsManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Outline;
import android.net.NetworkPolicyManager;
import android.net.NetworkTemplate;
import android.os.Bundle;
import android.os.Process;
import android.os.RemoteException;
import android.os.UserHandle;
import android.os.UserManager;
import android.provider.Settings;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.util.Log;
import android.util.SparseArray;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.Switch;

import androidx.preference.Preference;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceScreen;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;
import com.android.settings.core.SubSettingLauncher;
import com.android.settings.datausage.AppDataUsage;
import com.android.settings.datausage.DataUsageUtils;
import com.android.settingslib.AppItem;
import com.android.settingslib.core.AbstractPreferenceController;
import com.android.settingslib.core.lifecycle.Lifecycle;
import com.android.settingslib.core.lifecycle.LifecycleObserver;
import com.android.settingslib.core.lifecycle.events.OnPause;
import com.android.settingslib.core.lifecycle.events.OnResume;
import com.android.settingslib.net.DataUsageController;
import com.android.settingslib.net.UidDetail;
import com.android.settingslib.net.UidDetailProvider;
import com.android.settingslib.utils.ThreadUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Mobile data used in the current period, System Services total, and top user apps with real toggles. */
class CellularUsageController extends AbstractPreferenceController implements
        LifecycleObserver, OnResume, OnPause {
    private static final String TAG = "CellularUsage";
    private static final String KEY_SECTION = "usage_section";
    private static final String KEY_PERIOD = "usage_period";
    private static final String KEY_ROAMING = "usage_roaming";
    private static final String KEY_SYSTEM = "usage_system_services";
    private static final String KEY_ALL = "usage_all";
    private static final String KEY_FOOTER = "usage_footer";
    private static final String APP_PREFIX = "usage_app_";
    private static final String ARG_APP_ITEM = "app_item";
    private static final String ARG_NETWORK_TEMPLATE = "network_template";
    private static final int FIRST_APP_ORDER = 10;
    private static final int MAX_APPS = 6;

    private static final ViewOutlineProvider APP_ICON_SHAPE = new ViewOutlineProvider() {
        @Override
        public void getOutline(View view, Outline outline) {
            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                    view.getWidth() * 0.225f);
        }
    };

    private static final class Usage {
        int subId;
        String period;
        long total, roaming, systemTotal;
        boolean detailed;
        AppItem systemItem;
        final List<AppItem> apps = new ArrayList<>();
        final List<UidDetail> details = new ArrayList<>();
    }

    /** Row with app icon, title + formatted bytes, and a real background cellular data Switch. */
    private static final class AppUsageSwitchPreference extends Preference {
        private final NetworkPolicyManager mPolicyMgr;
        private int mUid;

        AppUsageSwitchPreference(Context context, NetworkPolicyManager policyMgr) {
            super(context);
            mPolicyMgr = policyMgr;
            setLayoutResource(R.layout.cellular_app_usage_row);
            setPersistent(false);
        }

        void setUid(int uid) {
            mUid = uid;
        }

        @Override
        public void onBindViewHolder(PreferenceViewHolder holder) {
            super.onBindViewHolder(holder);
            final View icon = holder.findViewById(android.R.id.icon);
            if (icon != null) {
                icon.setOutlineProvider(APP_ICON_SHAPE);
                icon.setClipToOutline(true);
            }
            final Switch sw = (Switch) holder.findViewById(R.id.app_data_switch);
            if (sw != null) {
                sw.setOnCheckedChangeListener(null);
                final boolean allowed = isBackgroundAllowed(mUid);
                sw.setChecked(allowed);
                sw.setOnCheckedChangeListener((btn, isChecked) -> setBackgroundAllowed(mUid, isChecked));
            }
        }

        private boolean isBackgroundAllowed(int uid) {
            if (!UserHandle.isApp(uid)) return true;
            try {
                return (mPolicyMgr.getUidPolicy(uid) & POLICY_REJECT_ON_DATA) == 0;
            } catch (Throwable ignored) {
                return true;
            }
        }

        private void setBackgroundAllowed(int uid, boolean allowed) {
            if (!UserHandle.isApp(uid)) return;
            try {
                final int cur = mPolicyMgr.getUidPolicy(uid);
                final int next = allowed
                        ? (cur & ~POLICY_REJECT_ON_DATA)
                        : (cur | POLICY_REJECT_ON_DATA);
                if (next != cur) {
                    mPolicyMgr.setUidPolicy(uid, next);
                }
            } catch (Throwable t) {
                Log.w(TAG, "Failed updating background data policy for uid=" + uid, t);
            }
        }
    }

    private final int mSubId;
    private final NetworkPolicyManager mPolicyManager;
    private PreferenceScreen mScreen;
    private NetworkTemplate mTemplate;
    private int mEffectiveSubId = SubscriptionManager.INVALID_SUBSCRIPTION_ID;
    private AppItem mSystemItem;
    private int mRequest;

    CellularUsageController(Context context, Lifecycle lifecycle, int subId) {
        super(context);
        mSubId = subId;
        mPolicyManager = NetworkPolicyManager.from(context);
        if (lifecycle != null) lifecycle.addObserver(this);
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public String getPreferenceKey() {
        return KEY_SECTION;
    }

    @Override
    public void displayPreference(PreferenceScreen screen) {
        super.displayPreference(screen);
        mScreen = screen;
    }

    private int resolveEffectiveSubId() {
        if (SubscriptionManager.isValidSubscriptionId(mSubId)) {
            return mSubId;
        }
        final SubscriptionInfo dataLine = CellularLines.dataLine(mContext);
        if (dataLine != null) return dataLine.getSubscriptionId();
        final List<SubscriptionInfo> active = CellularLines.active(mContext);
        if (!active.isEmpty()) return active.get(0).getSubscriptionId();
        return SubscriptionManager.INVALID_SUBSCRIPTION_ID;
    }

    @Override
    public void onResume() {
        final int request = ++mRequest;
        ThreadUtils.postOnBackgroundThread(() -> {
            final int subId = resolveEffectiveSubId();
            if (!SubscriptionManager.isValidSubscriptionId(subId)) {
                ThreadUtils.postOnMainThread(() -> {
                    if (request == mRequest) show(null, null);
                });
                return;
            }
            final NetworkTemplate template = DataUsageUtils.getMobileTemplate(mContext, subId);
            final Usage usage = load(subId, template);
            ThreadUtils.postOnMainThread(() -> {
                if (request == mRequest) show(template, usage);
            });
        });
    }

    @Override
    public void onPause() {
        mRequest++;
    }

    private Usage load(int subId, NetworkTemplate template) {
        try {
            final DataUsageController controller = new DataUsageController(mContext);
            controller.setSubscriptionId(subId);
            final DataUsageController.DataUsageInfo info = controller.getDataUsageInfo(template);
            if (info == null) return null;
            final Usage usage = new Usage();
            usage.subId = subId;
            usage.period = info.period;
            usage.total = info.usageLevel;
            loadApps(template, info, usage);
            return usage;
        } catch (RuntimeException e) {
            Log.w(TAG, "No data usage", e);
            return null;
        }
    }

    private void loadApps(NetworkTemplate template, DataUsageController.DataUsageInfo info,
            Usage usage) {
        final SparseArray<AppItem> userItems = new SparseArray<>();
        final AppItem sysItem = new AppItem(Process.SYSTEM_UID);
        sysItem.category = AppItem.CATEGORY_APP;
        NetworkStats stats = null;
        try {
            stats = mContext.getSystemService(NetworkStatsManager.class).querySummary(
                    template, info.cycleStart, info.cycleEnd);
            if (stats == null) return;
            final List<UserHandle> profiles = UserManager.get(mContext).getUserProfiles();
            final Bucket bucket = new Bucket();
            while (stats.hasNextBucket() && stats.getNextBucket(bucket)) {
                final long bytes = bucket.getRxBytes() + bucket.getTxBytes();
                if (bytes <= 0) continue;
                if (bucket.getRoaming() == Bucket.ROAMING_YES) usage.roaming += bytes;
                final int uid = bucket.getUid();
                if (!UserHandle.isApp(uid) || uid == UID_REMOVED || uid == UID_TETHERING
                        || uid == Process.OTA_UPDATE_UID) {
                    sysItem.addUid(uid);
                    sysItem.total += bytes;
                    usage.systemTotal += bytes;
                    continue;
                }
                final int key = keyFor(uid, profiles);
                AppItem item = userItems.get(key);
                if (item == null) {
                    item = new AppItem(key);
                    item.category = UidDetailProvider.isKeyForUser(key)
                            ? AppItem.CATEGORY_USER : AppItem.CATEGORY_APP;
                    userItems.put(key, item);
                }
                item.addUid(uid);
                item.total += bytes;
            }
            usage.detailed = true;
            if (sysItem.total > 0) {
                usage.systemItem = sysItem;
            }
        } catch (RemoteException | SecurityException e) {
            Log.w(TAG, "No data usage of apps", e);
            return;
        } finally {
            if (stats != null) stats.close();
        }
        final List<AppItem> sorted = new ArrayList<>();
        for (int i = 0; i < userItems.size(); i++) {
            if (userItems.valueAt(i).total > 0) sorted.add(userItems.valueAt(i));
        }
        Collections.sort(sorted);
        final UidDetailProvider details = new UidDetailProvider(mContext);
        for (AppItem item : sorted.subList(0, Math.min(MAX_APPS, sorted.size()))) {
            usage.apps.add(item);
            usage.details.add(details.getUidDetail(item.key, true /* blocking */));
        }
    }

    private static int keyFor(int uid, List<UserHandle> profiles) {
        final int userId = UserHandle.getUserId(uid);
        if (userId == ActivityManager.getCurrentUser()
                || profiles.contains(new UserHandle(userId))) {
            return uid;
        }
        return UidDetailProvider.buildKeyForUser(userId);
    }

    private void show(NetworkTemplate template, Usage usage) {
        final PreferenceGroup section = mScreen == null ? null
                : mScreen.findPreference(KEY_SECTION);
        if (section == null) return;
        mTemplate = template;
        mEffectiveSubId = usage != null ? usage.subId : resolveEffectiveSubId();
        mSystemItem = usage != null ? usage.systemItem : null;
        final String unknown = mContext.getString(R.string.cellular_usage_unavailable);
        final Preference periodPref = section.findPreference(KEY_PERIOD);
        if (periodPref != null) {
            periodPref.setSummary(usage == null ? unknown
                    : DataUsageUtils.formatDataUsage(mContext, usage.total));
        }
        final Preference roamingPref = section.findPreference(KEY_ROAMING);
        if (roamingPref != null) {
            roamingPref.setSummary(usage == null || !usage.detailed ? unknown
                    : DataUsageUtils.formatDataUsage(mContext, usage.roaming));
        }
        final Preference sysPref = section.findPreference(KEY_SYSTEM);
        if (sysPref != null) {
            sysPref.setSummary(usage == null || !usage.detailed ? unknown
                    : DataUsageUtils.formatDataUsage(mContext, usage.systemTotal));
        }
        final Preference footer = mScreen.findPreference(KEY_FOOTER);
        if (footer != null) {
            footer.setVisible(usage != null);
            if (usage != null) {
                footer.setTitle(mContext.getString(R.string.cellular_usage_footer, usage.period));
            }
        }
        showApps(section, usage);
    }

    private void showApps(PreferenceGroup section, Usage usage) {
        final int count = usage == null ? 0 : usage.apps.size();
        for (int i = 0; i < MAX_APPS; i++) {
            Preference existing = section.findPreference(APP_PREFIX + i);
            if (i >= count) {
                if (existing != null) section.removePreference(existing);
                continue;
            }
            final AppItem item = usage.apps.get(i);
            final UidDetail detail = usage.details.get(i);
            AppUsageSwitchPreference row;
            final boolean added = !(existing instanceof AppUsageSwitchPreference);
            if (added) {
                if (existing != null) section.removePreference(existing);
                row = new AppUsageSwitchPreference(section.getContext(), mPolicyManager);
                row.setKey(APP_PREFIX + i);
                row.setOrder(FIRST_APP_ORDER + i);
            } else {
                row = (AppUsageSwitchPreference) existing;
            }
            row.setUid(item.key);
            row.setIcon(detail.icon);
            row.setTitle(detail.label);
            row.setSummary(DataUsageUtils.formatDataUsage(mContext, item.total));
            row.setOnPreferenceClickListener(pref -> {
                openApp(item);
                return true;
            });
            if (added) section.addPreference(row);
        }
    }

    private void openApp(AppItem item) {
        if (mTemplate == null) return;
        final Bundle args = new Bundle();
        args.putParcelable(ARG_APP_ITEM, item);
        args.putParcelable(ARG_NETWORK_TEMPLATE, mTemplate);
        new SubSettingLauncher(mContext)
                .setDestination(AppDataUsage.class.getName())
                .setTitleRes(R.string.data_usage_app_summary_title)
                .setArguments(args)
                .setSourceMetricsCategory(SettingsEnums.MOBILE_NETWORK)
                .launch();
    }

    private void openAllUsage() {
        final int subId = SubscriptionManager.isValidSubscriptionId(mEffectiveSubId)
                ? mEffectiveSubId : resolveEffectiveSubId();
        if (!SubscriptionManager.isValidSubscriptionId(subId)) return;
        final Intent intent = new Intent(Settings.ACTION_MOBILE_DATA_USAGE);
        intent.putExtra(Settings.EXTRA_NETWORK_TEMPLATE,
                DataUsageUtils.getMobileTemplate(mContext, subId));
        intent.putExtra(Settings.EXTRA_SUB_ID, subId);
        mContext.startActivity(intent);
    }

    @Override
    public boolean handlePreferenceTreeClick(Preference preference) {
        final String key = preference.getKey();
        if (KEY_ALL.equals(key)) {
            openAllUsage();
            return true;
        }
        if (KEY_SYSTEM.equals(key)) {
            if (mSystemItem != null && mTemplate != null) {
                openApp(mSystemItem);
            } else {
                openAllUsage();
            }
            return true;
        }
        return false;
    }
}
