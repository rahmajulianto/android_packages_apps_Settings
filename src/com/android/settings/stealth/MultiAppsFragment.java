package com.android.settings.stealth;

import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.settings.SettingsEnums;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.IPackageDeleteObserver;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.UserInfo;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.UserHandle;
import android.os.UserManager;
import android.widget.Toast;

import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;

import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Per-app isolated MultiApps manager backed by lightweight managed profiles.
 * Clones only user-selected third-party apps and excludes GMS/system bloat.
 */
public class MultiAppsFragment extends SettingsPreferenceFragment {
    private static final String PROFILE_PREFIX = "MultiApp";
    private static final String KEY_LIST = "multi_apps_list";

    private static final Set<String> EXCLUDED_USER_PKGS = new HashSet<>(Arrays.asList(
            "me.yuki.fina",
            "com.android.stealthprofiles",
            "com.nusantara.stealthlocation"
    ));

    private static final Set<String> ESSENTIAL_SYSTEM_PKGS = new HashSet<>(Arrays.asList(
            "android",
            "com.android.systemui",
            "com.android.providers.settings",
            "com.android.providers.media",
            "com.android.providers.downloads",
            "com.android.externalstorage",
            "com.android.documentsui",
            "com.android.packageinstaller",
            "com.android.permissioncontroller",
            "com.android.keychain",
            "com.android.certinstaller",
            "com.android.webview",
            "com.google.android.webview",
            "com.android.inputmethod.latin",
            "com.google.android.inputmethod.latin"
    ));

    private PreferenceCategory mListCategory;

    private static final class AppEntry {
        final String packageName;
        final CharSequence label;
        final ApplicationInfo appInfo;
        final List<Integer> cloneUserIds = new ArrayList<>();

        AppEntry(String pkg, CharSequence lbl, ApplicationInfo info) {
            packageName = pkg;
            label = lbl;
            appInfo = info;
        }
    }

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.APPLICATIONS_ADVANCED;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.multi_apps);
        mListCategory = findPreference(KEY_LIST);
    }

    @Override
    public void onResume() {
        super.onResume();
        reloadApps();
    }

    private void reloadApps() {
        final Context ctx = getContext();
        if (ctx == null || mListCategory == null) return;
        final PackageManager pm = ctx.getPackageManager();
        final UserManager um = ctx.getSystemService(UserManager.class);
        if (pm == null || um == null) return;

        final List<UserInfo> multiProfiles = getMultiAppProfiles(um);
        final List<ApplicationInfo> installed = pm.getInstalledApplications(0);
        final List<AppEntry> entries = new ArrayList<>();

        for (ApplicationInfo ai : installed) {
            if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) continue;
            if ((ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) continue;
            if (EXCLUDED_USER_PKGS.contains(ai.packageName)) continue;

            final AppEntry e = new AppEntry(ai.packageName, ai.loadLabel(pm), ai);
            for (UserInfo ui : multiProfiles) {
                if (isInstalledInUser(pm, ai.packageName, ui.id)) {
                    e.cloneUserIds.add(ui.id);
                }
            }
            entries.add(e);
        }

        Collections.sort(entries, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                final int cmpCount = Integer.compare(b.cloneUserIds.size(), a.cloneUserIds.size());
                if (cmpCount != 0) return cmpCount;
                return String.CASE_INSENSITIVE_ORDER.compare(
                        String.valueOf(a.label), String.valueOf(b.label));
            }
        });

        mListCategory.removeAll();
        if (entries.isEmpty()) {
            Preference empty = new Preference(ctx);
            empty.setTitle(R.string.multi_apps_empty);
            empty.setSelectable(false);
            mListCategory.addPreference(empty);
            return;
        }

        for (final AppEntry entry : entries) {
            Preference pref = new Preference(ctx);
            pref.setKey("ma_" + entry.packageName);
            pref.setTitle(entry.label);
            pref.setIcon(entry.appInfo.loadIcon(pm));
            final int count = entry.cloneUserIds.size();
            if (count == 0) {
                pref.setSummary(R.string.multi_apps_not_cloned);
            } else if (count == 1) {
                pref.setSummary(R.string.multi_apps_one_clone);
            } else {
                pref.setSummary(getString(R.string.multi_apps_n_clones, count));
            }
            pref.setOnPreferenceClickListener(p -> {
                showAppActionsDialog(entry);
                return true;
            });
            mListCategory.addPreference(pref);
        }
    }

    private void showAppActionsDialog(final AppEntry entry) {
        final Context ctx = getContext();
        if (ctx == null) return;
        final List<String> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();

        labels.add(getString(R.string.multi_apps_add_clone));
        actions.add(() -> runCloneAdd(entry.packageName));

        if (!entry.cloneUserIds.isEmpty()) {
            final int lastUserId = entry.cloneUserIds.get(entry.cloneUserIds.size() - 1);
            labels.add(getString(R.string.multi_apps_launch_clone, entry.cloneUserIds.size()));
            actions.add(() -> launchClone(entry.packageName, lastUserId));

            labels.add(getString(R.string.multi_apps_remove_clone));
            actions.add(() -> runCloneRemove(entry.packageName, lastUserId));
        }

        new AlertDialog.Builder(ctx)
                .setTitle(entry.label)
                .setItems(labels.toArray(new String[0]), (d, which) -> actions.get(which).run())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void launchClone(String pkg, int userId) {
        final Context ctx = getContext();
        if (ctx == null) return;
        final LauncherApps la = ctx.getSystemService(LauncherApps.class);
        if (la == null) return;
        final UserHandle uh = UserHandle.of(userId);
        final List<LauncherActivityInfo> list = la.getActivityList(pkg, uh);
        if (list != null && !list.isEmpty()) {
            la.startMainActivity(list.get(0).getComponentName(), uh, null, null);
        }
    }

    private void runCloneAdd(final String pkg) {
        final Context ctx = getContext();
        if (ctx == null) return;
        Toast.makeText(ctx, R.string.multi_apps_working, Toast.LENGTH_SHORT).show();
        AsyncTask.execute(() -> {
            String err = null;
            int cloneIdx = 0;
            try {
                final PackageManager pm = ctx.getPackageManager();
                final UserManager um = ctx.getSystemService(UserManager.class);
                final List<UserInfo> profiles = getMultiAppProfiles(um);

                UserInfo targetProfile = null;
                for (UserInfo ui : profiles) {
                    if (!isInstalledInUser(pm, pkg, ui.id)) {
                        targetProfile = ui;
                        break;
                    }
                }
                if (targetProfile == null) {
                    final String[] disallowed = buildDisallowedSystemAndGms(pm);
                    final String name = PROFILE_PREFIX + " " + (profiles.size() + 1);
                    targetProfile = um.createProfileForUserEvenWhenDisallowed(
                            name, UserInfo.FLAG_MANAGED_PROFILE, UserHandle.myUserId(), disallowed);
                    if (targetProfile == null) {
                        err = getString(R.string.multi_apps_limit_reached);
                    }
                }
                if (targetProfile != null) {
                    ActivityManager.getService().startUserInBackground(targetProfile.id);
                    final int res = pm.installExistingPackageAsUser(pkg, targetProfile.id);
                    if (res != PackageManager.INSTALL_SUCCEEDED) {
                        err = "installExisting rc=" + res;
                    } else {
                        cloneIdx = countClones(pm, um, pkg);
                    }
                }
            } catch (Throwable t) {
                err = t.getMessage();
            }
            final String finalErr = err;
            final int finalIdx = cloneIdx;
            if (getActivity() != null) {
                getActivity().runOnUiThread(() -> {
                    if (!isAdded()) return;
                    if (finalErr != null) {
                        Toast.makeText(ctx, getString(R.string.multi_apps_failed, finalErr),
                                Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(ctx, getString(R.string.multi_apps_added, finalIdx),
                                Toast.LENGTH_SHORT).show();
                    }
                    reloadApps();
                });
            }
        });
    }

    private void runCloneRemove(final String pkg, final int userId) {
        final Context ctx = getContext();
        if (ctx == null) return;
        Toast.makeText(ctx, R.string.multi_apps_working, Toast.LENGTH_SHORT).show();
        AsyncTask.execute(() -> {
            String err = null;
            try {
                final PackageManager pm = ctx.getPackageManager();
                final UserManager um = ctx.getSystemService(UserManager.class);
                final CountDownLatch latch = new CountDownLatch(1);
                pm.deletePackageAsUser(pkg, new IPackageDeleteObserver.Stub() {
                    @Override
                    public void packageDeleted(String packageName, int returnCode) {
                        latch.countDown();
                    }
                }, 0, userId);
                latch.await(10, TimeUnit.SECONDS);

                // Remove the profile if no user apps remain in it
                if (!hasAnyUserApp(pm, userId)) {
                    um.removeUser(userId);
                }
            } catch (Throwable t) {
                err = t.getMessage();
            }
            final String finalErr = err;
            if (getActivity() != null) {
                getActivity().runOnUiThread(() -> {
                    if (!isAdded()) return;
                    if (finalErr != null) {
                        Toast.makeText(ctx, getString(R.string.multi_apps_failed, finalErr),
                                Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(ctx, R.string.multi_apps_removed, Toast.LENGTH_SHORT).show();
                    }
                    reloadApps();
                });
            }
        });
    }

    private static List<UserInfo> getMultiAppProfiles(UserManager um) {
        final List<UserInfo> out = new ArrayList<>();
        for (UserInfo ui : um.getProfiles(UserHandle.myUserId())) {
            if (ui.isManagedProfile() && ui.name != null && ui.name.startsWith(PROFILE_PREFIX)) {
                out.add(ui);
            }
        }
        Collections.sort(out, Comparator.comparingInt(u -> u.id));
        return out;
    }

    private static boolean isInstalledInUser(PackageManager pm, String pkg, int userId) {
        try {
            PackageInfo pi = pm.getPackageInfoAsUser(pkg, 0, userId);
            return pi != null && pi.applicationInfo != null
                    && (pi.applicationInfo.flags & ApplicationInfo.FLAG_INSTALLED) != 0;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static int countClones(PackageManager pm, UserManager um, String pkg) {
        int c = 0;
        for (UserInfo ui : getMultiAppProfiles(um)) {
            if (isInstalledInUser(pm, pkg, ui.id)) c++;
        }
        return c;
    }

    private static boolean hasAnyUserApp(PackageManager pm, int userId) {
        for (ApplicationInfo ai : pm.getInstalledApplicationsAsUser(0, userId)) {
            if (ESSENTIAL_SYSTEM_PKGS.contains(ai.packageName)) continue;
            if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) == 0
                    && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0) {
                return true;
            }
        }
        return false;
    }

    private static String[] buildDisallowedSystemAndGms(PackageManager pm) {
        final Set<String> disallowed = new HashSet<>();
        for (ApplicationInfo ai : pm.getInstalledApplications(PackageManager.MATCH_UNINSTALLED_PACKAGES)) {
            if (!ESSENTIAL_SYSTEM_PKGS.contains(ai.packageName)) {
                disallowed.add(ai.packageName);
            }
        }
        disallowed.add("com.google.android.gms");
        disallowed.add("com.google.android.gsf");
        disallowed.add("com.google.android.gsf.login");
        disallowed.add("com.android.vending");
        return disallowed.toArray(new String[0]);
    }
}
