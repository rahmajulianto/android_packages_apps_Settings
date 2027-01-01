package com.android.settings.stealth;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Dialog;
import android.app.settings.SettingsEnums;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.IPackageDeleteObserver;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.UserInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.UserHandle;
import android.os.UserManager;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;

import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Isolated MultiApps manager backed by lightweight GMS-free profiles and ROM Stealth
 * per-clone identity (device spoof, isolated SSAID, dated notes, cache/residue cleanup,
 * and per-clone or bulk .tar.gz backup/restore).
 */
public class MultiAppsFragment extends SettingsPreferenceFragment {
    private static final String PROFILE_PREFIX = "MultiApp";
    private static final String KEY_LIST = "multi_apps_list";
    private static final String KEY_BULK_BACKUP = "multi_apps_bulk_backup";
    private static final String KEY_BULK_RESTORE = "multi_apps_bulk_restore";
    private static final String KEY_BULK_CLEAN = "multi_apps_bulk_clean";
    private static final String DEVICES_DB = "/system/etc/stealth_devices.db";
    private static final Object IPC_LOCK = new Object();

    private static final String[] BRAND_FILTERS = new String[]{
            "All", "Samsung", "Xiaomi", "Google", "OPPO", "vivo", "realme", "OnePlus"
    };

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

    private static final class CloneMeta {
        int userId;
        String preset = "random";
        String model = "Loading...";
        String brand = "";
        String ssaid = "";
        String createdAt = "";
        String updatedAt = "";
        String lastBackupAt = "";
        String notes = "";
    }

    private static final class DeviceOption {
        final String presetKey;
        final String brand;
        final String marketing;
        final String model;
        final String androidVer;
        final String searchBlob;

        DeviceOption(String key, String br, String mkt, String mdl, String ver) {
            presetKey = key;
            brand = br;
            marketing = mkt;
            model = mdl;
            androidVer = ver;
            searchBlob = (br + " " + mkt + " " + mdl + " " + ver).toLowerCase(Locale.US);
        }

        String displayTitle() {
            if ("stock".equals(presetKey)) return "Stock (Device Default)";
            if ("random".equals(presetKey)) return "Random Device (Auto DB)";
            if (!TextUtils.isEmpty(marketing) && !marketing.equalsIgnoreCase(model)) {
                return brand + " " + marketing + " (" + model + ")";
            }
            return brand + " " + model;
        }
    }

    private interface DevicePickedCallback {
        void onPicked(DeviceOption option);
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

        Preference bulkBk = findPreference(KEY_BULK_BACKUP);
        if (bulkBk != null) {
            bulkBk.setOnPreferenceClickListener(p -> {
                showBulkBackupDialog();
                return true;
            });
        }
        Preference bulkRst = findPreference(KEY_BULK_RESTORE);
        if (bulkRst != null) {
            bulkRst.setOnPreferenceClickListener(p -> {
                showBulkRestoreDialog();
                return true;
            });
        }
        Preference bulkCln = findPreference(KEY_BULK_CLEAN);
        if (bulkCln != null) {
            bulkCln.setOnPreferenceClickListener(p -> {
                runCleanAllClones();
                return true;
            });
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        reloadApps();
    }

    private int dp(int v) {
        final Context ctx = getContext();
        if (ctx == null) return v * 3;
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics()));
    }

    private int col(int resId) {
        final Context ctx = getContext();
        return ctx != null ? ctx.getColor(resId) : Color.WHITE;
    }

    private GradientDrawable cardBg(int color, int strokeColor, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(color);
        gd.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) {
            gd.setStroke(Math.max(1, dp(1)), strokeColor);
        }
        return gd;
    }

    private Dialog createGlassDialog(View content) {
        final Activity act = getActivity();
        final Dialog dlg = new Dialog(act);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setContentView(content);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dlg.getWindow().setDimAmount(0.65f);
            int width = Math.round(act.getResources().getDisplayMetrics().widthPixels * 0.92f);
            dlg.getWindow().setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return dlg;
    }

    private LinearLayout createModalRoot() {
        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(cardBg(Color.parseColor("#FF161618"), Color.parseColor("#33FFFFFF"), 24));
        root.setPadding(dp(20), dp(20), dp(20), dp(20));
        return root;
    }

    private Button makeGlassButton(String text, boolean primary) {
        Button btn = new Button(getContext(), null, 0);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setGravity(Gravity.CENTER);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btn.setBackground(cardBg(
                primary ? Color.parseColor("#FF0A84FF") : Color.parseColor("#FF2C2C2E"),
                primary ? 0 : Color.parseColor("#22FFFFFF"),
                14));
        btn.setTextColor(Color.WHITE);
        btn.setMinHeight(dp(44));
        btn.setMinimumHeight(dp(44));
        btn.setPadding(dp(16), dp(8), dp(16), dp(8));
        return btn;
    }

    private LinearLayout makeActionRow(String title, String subtitle, boolean destructive, Runnable onClick) {
        final Context ctx = getContext();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(12), dp(4), dp(12));
        row.setClickable(true);
        row.setFocusable(true);
        TypedValue outVal = new TypedValue();
        ctx.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outVal, true);
        row.setBackgroundResource(outVal.resourceId);

        LinearLayout colBox = new LinearLayout(ctx);
        colBox.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = new TextView(ctx);
        t1.setText(title);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t1.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t1.setTextColor(destructive ? Color.parseColor("#FFFF453A") : col(R.color.md3_text_primary));
        colBox.addView(t1);
        if (!TextUtils.isEmpty(subtitle)) {
            TextView t2 = new TextView(ctx);
            t2.setText(subtitle);
            t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            t2.setTextColor(col(R.color.md3_text_secondary));
            colBox.addView(t2);
        }
        row.addView(colBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (!destructive) {
            TextView chev = new TextView(ctx);
            chev.setText(">");
            chev.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            chev.setTextColor(col(R.color.md3_text_secondary));
            chev.setPadding(dp(8), 0, dp(4), 0);
            row.addView(chev);
        }
        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    private View makeHairline() {
        View v = new View(getContext());
        v.setBackgroundColor(Color.parseColor("#1FFFFFFF"));
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        return v;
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
                showAppManagerModal(entry);
                return true;
            });
            mListCategory.addPreference(pref);
        }
    }

    private void showAppManagerModal(final AppEntry entry) {
        final Context ctx = getContext();
        final Activity act = getActivity();
        if (ctx == null || act == null) return;

        final LinearLayout root = createModalRoot();
        final Dialog dlg = createGlassDialog(root);

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        ImageView iconView = new ImageView(ctx);
        iconView.setImageDrawable(entry.appInfo.loadIcon(ctx.getPackageManager()));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(44), dp(44));
        ilp.rightMargin = dp(12);
        header.addView(iconView, ilp);

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(entry.label);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvTitle.setTextColor(col(R.color.md3_text_primary));
        titleCol.addView(tvTitle);

        TextView tvPkg = new TextView(ctx);
        tvPkg.setText(entry.packageName);
        tvPkg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvPkg.setTextColor(col(R.color.md3_text_secondary));
        titleCol.addView(tvPkg);
        header.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button btnClose = makeGlassButton("Tutup", false);
        btnClose.setMinimumHeight(dp(36));
        btnClose.setMinHeight(dp(36));
        btnClose.setOnClickListener(v -> dlg.dismiss());
        header.addView(btnClose);
        root.addView(header);

        View div = new View(ctx);
        div.setBackgroundColor(col(R.color.md3_card_stroke));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        dlp.topMargin = dp(12);
        dlp.bottomMargin = dp(10);
        root.addView(div, dlp);

        ScrollView scroll = new ScrollView(ctx);
        int maxScrollH = Math.round(act.getResources().getDisplayMetrics().heightPixels * 0.64f);
        final LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                entry.cloneUserIds.isEmpty() ? ViewGroup.LayoutParams.WRAP_CONTENT : maxScrollH);
        scroll.setVerticalScrollBarEnabled(false);

        final LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        root.addView(scroll, slp);

        final Runnable refreshModalBody = new Runnable() {
            @Override
            public void run() {
                body.removeAllViews();
                populateCloneCards(body, entry, dlg, this);
            }
        };

        dlg.show();
        refreshModalBody.run();
    }

    private void populateCloneCards(
            final LinearLayout body,
            final AppEntry entry,
            final Dialog parentDlg,
            final Runnable refreshSelf) {
        final Context ctx = getContext();
        final Activity act = getActivity();
        if (ctx == null || act == null) return;

        final UserManager um = ctx.getSystemService(UserManager.class);
        final PackageManager pm = ctx.getPackageManager();
        final List<Integer> currentClones = new ArrayList<>();
        if (um != null && pm != null) {
            for (UserInfo ui : getMultiAppProfiles(um)) {
                if (isInstalledInUser(pm, entry.packageName, ui.id)) {
                    currentClones.add(ui.id);
                }
            }
        }

        if (!currentClones.isEmpty()) {
            final LinearLayout cardsHolder = new LinearLayout(ctx);
            cardsHolder.setOrientation(LinearLayout.VERTICAL);
            body.addView(cardsHolder);

            for (int i = 0; i < currentClones.size(); i++) {
                final int idx = i + 1;
                final int userId = currentClones.get(i);
                final LinearLayout card = new LinearLayout(ctx);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackground(cardBg(col(R.color.md3_card_bg), col(R.color.md3_card_stroke), 18));
                card.setPadding(dp(16), dp(14), dp(16), dp(14));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.bottomMargin = dp(14);
                cardsHolder.addView(card, clp);

                LinearLayout topRow = new LinearLayout(ctx);
                topRow.setOrientation(LinearLayout.HORIZONTAL);
                topRow.setGravity(Gravity.CENTER_VERTICAL);

                TextView tvClone = new TextView(ctx);
                tvClone.setText("Klon #" + idx + " · User " + userId);
                tvClone.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                tvClone.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                tvClone.setTextColor(col(R.color.md3_text_primary));
                topRow.addView(tvClone, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                Button bOpen = makeGlassButton("Buka", true);
                bOpen.setMinHeight(dp(34));
                bOpen.setMinimumHeight(dp(34));
                bOpen.setPadding(dp(16), dp(4), dp(16), dp(4));
                bOpen.setOnClickListener(v -> {
                    parentDlg.dismiss();
                    launchClone(entry.packageName, userId);
                });
                topRow.addView(bOpen);
                card.addView(topRow);

                final TextView tvDetails = new TextView(ctx);
                tvDetails.setText("Memuat identitas device & SSAID...");
                tvDetails.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                tvDetails.setLineSpacing(dp(3), 1f);
                tvDetails.setTextColor(col(R.color.md3_text_secondary));
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tlp.topMargin = dp(8);
                tlp.bottomMargin = dp(8);
                card.addView(tvDetails, tlp);

                AsyncTask.execute(() -> {
                    final CloneMeta meta = fetchCloneMeta(ctx, entry.packageName, userId);
                    act.runOnUiThread(() -> {
                        if (!isAdded()) return;
                        StringBuilder info = new StringBuilder();
                        String devLabel = TextUtils.isEmpty(meta.brand) ? meta.model : (meta.brand + " " + meta.model);
                        if (TextUtils.isEmpty(devLabel)) devLabel = TextUtils.isEmpty(meta.preset) ? "Auto" : meta.preset;
                        info.append("Device: ").append(devLabel);
                        info.append("\nSSAID: ").append(TextUtils.isEmpty(meta.ssaid) ? "-" : meta.ssaid);
                        if (!TextUtils.isEmpty(meta.createdAt)) {
                            info.append("\nDibuat: ").append(meta.createdAt);
                        }
                        if (!TextUtils.isEmpty(meta.updatedAt)) {
                            info.append(" · Update: ").append(meta.updatedAt);
                        }
                        if (!TextUtils.isEmpty(meta.lastBackupAt)) {
                            info.append("\nBackup terakhir: ").append(meta.lastBackupAt);
                        }
                        if (!TextUtils.isEmpty(meta.notes)) {
                            info.append("\nCatatan: ").append(meta.notes);
                        }
                        tvDetails.setText(info.toString());
                    });
                });

                card.addView(makeHairline());
                card.addView(makeActionRow("Ganti Identitas Device", "Pilih preset dari stealth_devices.db", false, () ->
                        showDevicePickerModal(opt -> {
                            Toast.makeText(ctx, "Mengubah device " + opt.displayTitle() + "...", Toast.LENGTH_SHORT).show();
                            AsyncTask.execute(() -> {
                                final String res = execCtl(ctx, "clone-set-device " + entry.packageName + " " + userId + " " + opt.presetKey);
                                act.runOnUiThread(() -> {
                                    Toast.makeText(ctx, res.startsWith("OK:") ? "Device klon #" + idx + " diperbarui" : res, Toast.LENGTH_SHORT).show();
                                    refreshSelf.run();
                                });
                            });
                        })));
                card.addView(makeHairline());
                card.addView(makeActionRow("Regenerasi SSAID Terisolasi", "Buat Android ID baru khusus klon ini", false, () ->
                        AsyncTask.execute(() -> {
                            final String res = execCtl(ctx, "clone-regen-ssaid " + entry.packageName + " " + userId);
                            act.runOnUiThread(() -> {
                                Toast.makeText(ctx, res, Toast.LENGTH_SHORT).show();
                                refreshSelf.run();
                            });
                        })));
                card.addView(makeHairline());
                card.addView(makeActionRow("Edit Catatan Klon", "Beri label/catatan tanggal untuk klon ini", false, () ->
                        showEditNoteModal(entry.packageName, userId, refreshSelf)));
                card.addView(makeHairline());
                card.addView(makeActionRow("Bersihkan Cache & Residu", "Hapus cache & folder tracking sisa app", false, () ->
                        AsyncTask.execute(() -> {
                            final String res = execCtl(ctx, "clone-clean " + entry.packageName + " " + userId);
                            act.runOnUiThread(() -> Toast.makeText(ctx, "Cache & residu dibersihkan (" + res + ")", Toast.LENGTH_SHORT).show());
                        })));
                card.addView(makeHairline());

                LinearLayout rowBk = new LinearLayout(ctx);
                rowBk.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rblp.topMargin = dp(10);
                rblp.bottomMargin = dp(6);
                LinearLayout.LayoutParams half1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                half1.rightMargin = dp(8);
                LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                Button bBk = makeGlassButton("Backup", false);
                Button bRst = makeGlassButton("Restore", false);
                bBk.setOnClickListener(v -> showCloneBackupModal(entry.packageName, userId, refreshSelf));
                bRst.setOnClickListener(v -> showCloneRestoreModal(entry.packageName, userId, refreshSelf));
                rowBk.addView(bBk, half1);
                rowBk.addView(bRst, half2);
                card.addView(rowBk, rblp);

                card.addView(makeHairline());
                card.addView(makeActionRow("Hapus Klon", null, true, () -> {
                    parentDlg.dismiss();
                    runCloneRemove(entry.packageName, userId);
                }));
            }
        }

        LinearLayout addCard = new LinearLayout(ctx);
        addCard.setOrientation(LinearLayout.VERTICAL);
        addCard.setBackground(cardBg(col(R.color.md3_card_bg), col(R.color.md3_card_stroke), 18));
        addCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        body.addView(addCard);

        TextView tvNew = new TextView(ctx);
        tvNew.setText("Tambah Klon Baru");
        tvNew.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvNew.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvNew.setTextColor(col(R.color.md3_text_primary));
        addCard.addView(tvNew);

        final DeviceOption[] chosenDevice = new DeviceOption[]{
                new DeviceOption("random", "Auto", "Random Device (Sesuai DB)", "Auto", "")
        };
        final Button btnPickPreset = makeGlassButton("Device: " + chosenDevice[0].displayTitle(), false);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(12);
        btnPickPreset.setOnClickListener(v -> showDevicePickerModal(opt -> {
            chosenDevice[0] = opt;
            btnPickPreset.setText("Device: " + opt.displayTitle());
        }));
        addCard.addView(btnPickPreset, plp);

        final EditText etNote = new EditText(ctx);
        etNote.setHint("Catatan klon (opsional, mis. Akun Garap 1)...");
        etNote.setHintTextColor(col(R.color.md3_text_secondary));
        etNote.setTextColor(col(R.color.md3_text_primary));
        etNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        etNote.setSingleLine(true);
        etNote.setPadding(dp(14), dp(12), dp(14), dp(12));
        etNote.setBackground(cardBg(col(R.color.md3_surface_bg), col(R.color.md3_card_stroke), 14));
        addCard.addView(etNote, plp);

        Button btnCreate = makeGlassButton(getString(R.string.multi_apps_add_clone), true);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(14);
        btnCreate.setOnClickListener(v -> {
            parentDlg.dismiss();
            String noteText = etNote.getText() != null ? etNote.getText().toString().trim() : "";
            runCloneAdd(entry.packageName, chosenDevice[0].presetKey, encodeB64(noteText));
        });
        addCard.addView(btnCreate, clp);
    }

    private void showDevicePickerModal(final DevicePickedCallback cb) {
        final Context ctx = getContext();
        final Activity act = getActivity();
        if (ctx == null || act == null) return;

        final LinearLayout root = createModalRoot();
        final Dialog dlg = createGlassDialog(root);

        TextView tvH = new TextView(ctx);
        tvH.setText("Pilih Identitas Device (ROM Stealth)");
        tvH.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        tvH.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvH.setTextColor(col(R.color.md3_text_primary));
        root.addView(tvH);

        final EditText etSearch = new EditText(ctx);
        etSearch.setHint("Cari model / brand (Samsung, Xiaomi, Pixel)...");
        etSearch.setHintTextColor(col(R.color.md3_text_secondary));
        etSearch.setTextColor(col(R.color.md3_text_primary));
        etSearch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        etSearch.setSingleLine(true);
        etSearch.setPadding(dp(12), dp(10), dp(12), dp(10));
        etSearch.setBackground(cardBg(col(R.color.md3_card_bg), col(R.color.md3_card_stroke), 12));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(12);
        root.addView(etSearch, slp);

        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout chipRow = new LinearLayout(ctx);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        hsv.addView(chipRow);
        root.addView(hsv, slp);

        final List<DeviceOption> all = loadDeviceOptions();
        final List<DeviceOption> filtered = new ArrayList<>(all);
        final String[] activeBrand = new String[]{"All"};
        final List<TextView> chips = new ArrayList<>();

        final ListView lv = new ListView(ctx);
        lv.setDivider(new ColorDrawable(col(R.color.md3_card_stroke)));
        lv.setDividerHeight(dp(1));
        final BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return filtered.size(); }
            @Override public Object getItem(int pos) { return filtered.get(pos); }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View convertView, ViewGroup parent) {
                LinearLayout row = (LinearLayout) convertView;
                if (row == null) {
                    row = new LinearLayout(ctx);
                    row.setOrientation(LinearLayout.VERTICAL);
                    row.setPadding(dp(8), dp(10), dp(8), dp(10));
                    TextView t1 = new TextView(ctx);
                    t1.setId(android.R.id.text1);
                    t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                    t1.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                    t1.setTextColor(col(R.color.md3_text_primary));
                    TextView t2 = new TextView(ctx);
                    t2.setId(android.R.id.text2);
                    t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    t2.setTextColor(col(R.color.md3_text_secondary));
                    row.addView(t1);
                    row.addView(t2);
                }
                DeviceOption o = filtered.get(pos);
                ((TextView) row.findViewById(android.R.id.text1)).setText(o.displayTitle());
                ((TextView) row.findViewById(android.R.id.text2)).setText(
                        TextUtils.isEmpty(o.androidVer) ? o.presetKey : ("Android " + o.androidVer + " · " + o.presetKey));
                return row;
            }
        };
        lv.setAdapter(adapter);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.round(act.getResources().getDisplayMetrics().heightPixels * 0.40f));
        llp.topMargin = dp(12);
        llp.bottomMargin = dp(8);
        root.addView(lv, llp);

        final Runnable applyFilter = () -> {
            String q = etSearch.getText() != null ? etSearch.getText().toString().trim().toLowerCase(Locale.US) : "";
            filtered.clear();
            for (DeviceOption o : all) {
                boolean brandOk = "All".equals(activeBrand[0]) || "random".equals(o.presetKey) || "stock".equals(o.presetKey)
                        || o.brand.equalsIgnoreCase(activeBrand[0]);
                boolean qOk = q.isEmpty() || o.searchBlob.contains(q);
                if (brandOk && qOk) filtered.add(o);
            }
            adapter.notifyDataSetChanged();
        };

        for (final String br : BRAND_FILTERS) {
            final TextView chip = new TextView(ctx);
            chip.setText(br);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            chip.setPadding(dp(12), dp(6), dp(12), dp(6));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.rightMargin = dp(6);
            chip.setOnClickListener(v -> {
                activeBrand[0] = br;
                for (TextView c : chips) {
                    boolean sel = c == chip;
                    c.setBackground(cardBg(sel ? col(R.color.md3_accent) : col(R.color.md3_card_bg), col(R.color.md3_card_stroke), 14));
                    c.setTextColor(sel ? Color.WHITE : col(R.color.md3_text_primary));
                }
                applyFilter.run();
            });
            boolean sel = "All".equals(br);
            chip.setBackground(cardBg(sel ? col(R.color.md3_accent) : col(R.color.md3_card_bg), col(R.color.md3_card_stroke), 14));
            chip.setTextColor(sel ? Color.WHITE : col(R.color.md3_text_primary));
            chips.add(chip);
            chipRow.addView(chip, cp);
        }

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { applyFilter.run(); }
        });

        lv.setOnItemClickListener((parent, view, position, id) -> {
            DeviceOption picked = filtered.get(position);
            dlg.dismiss();
            cb.onPicked(picked);
        });

        Button btnCancel = makeGlassButton("Batal", false);
        btnCancel.setOnClickListener(v -> dlg.dismiss());
        root.addView(btnCancel, slp);
        dlg.show();
    }

    private void showEditNoteModal(final String pkg, final int userId, final Runnable onSaved) {
        final Context ctx = getContext();
        final Activity act = getActivity();
        if (ctx == null || act == null) return;

        LinearLayout root = createModalRoot();
        final Dialog dlg = createGlassDialog(root);

        TextView tv = new TextView(ctx);
        tv.setText("Catatan Klon (User " + userId + ")");
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setTextColor(col(R.color.md3_text_primary));
        root.addView(tv);

        final EditText et = new EditText(ctx);
        et.setHint("Tulis catatan (tanggal update otomatis tersimpan)...");
        et.setHintTextColor(col(R.color.md3_text_secondary));
        et.setTextColor(col(R.color.md3_text_primary));
        et.setBackground(cardBg(col(R.color.md3_card_bg), col(R.color.md3_card_stroke), 14));
        et.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.topMargin = dp(10);
        root.addView(et, elp);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button bCancel = makeGlassButton("Batal", false);
        Button bSave = makeGlassButton("Simpan", true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = dp(8);
        bCancel.setOnClickListener(v -> dlg.dismiss());
        bSave.setOnClickListener(v -> {
            String txt = et.getText() != null ? et.getText().toString().trim() : "";
            dlg.dismiss();
            AsyncTask.execute(() -> {
                execCtl(ctx, "clone-set-note " + pkg + " " + userId + " " + encodeB64(txt));
                act.runOnUiThread(() -> {
                    Toast.makeText(ctx, "Catatan disimpan", Toast.LENGTH_SHORT).show();
                    onSaved.run();
                });
            });
        });
        row.addView(bCancel, lp);
        row.addView(bSave, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(row, elp);
        dlg.show();
    }

    private void showCloneBackupModal(final String pkg, final int userId, final Runnable onDone) {
        final Context ctx = getContext();
        final Activity act = getActivity();
        if (ctx == null || act == null) return;

        LinearLayout root = createModalRoot();
        final Dialog dlg = createGlassDialog(root);

        TextView tv = new TextView(ctx);
        tv.setText("Backup Klon (.tar.gz)");
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setTextColor(col(R.color.md3_text_primary));
        root.addView(tv);

        TextView sub = new TextView(ctx);
        sub.setText("Lokasi: /sdcard/StealthBackups/clones/u" + userId + "/" + pkg + "/");
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sub.setTextColor(col(R.color.md3_text_secondary));
        sub.setPadding(0, dp(4), 0, dp(8));
        root.addView(sub);

        final EditText et = new EditText(ctx);
        et.setHint("Catatan backup (opsional)...");
        et.setHintTextColor(col(R.color.md3_text_secondary));
        et.setTextColor(col(R.color.md3_text_primary));
        et.setBackground(cardBg(col(R.color.md3_card_bg), col(R.color.md3_card_stroke), 14));
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        root.addView(et);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(12);
        Button bCancel = makeGlassButton("Batal", false);
        Button bGo = makeGlassButton("Backup", true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = dp(8);
        bCancel.setOnClickListener(v -> dlg.dismiss());
        bGo.setOnClickListener(v -> {
            String note = et.getText() != null ? et.getText().toString().trim() : "";
            dlg.dismiss();
            Toast.makeText(ctx, "Membuat arsip backup klon...", Toast.LENGTH_SHORT).show();
            AsyncTask.execute(() -> {
                final String res = execCtl(ctx, "clone-backup " + pkg + " " + userId + " " + encodeB64(note));
                act.runOnUiThread(() -> {
                    Toast.makeText(ctx, res, Toast.LENGTH_LONG).show();
                    onDone.run();
                });
            });
        });
        row.addView(bCancel, lp);
        row.addView(bGo, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(row, rlp);
        dlg.show();
    }

    private void showCloneRestoreModal(final String pkg, final int userId, final Runnable onDone) {
        final Context ctx = getContext();
        final Activity act = getActivity();
        if (ctx == null || act == null) return;

        Toast.makeText(ctx, "Memindai arsip backup klon...", Toast.LENGTH_SHORT).show();
        AsyncTask.execute(() -> {
            final String raw = execCtl(ctx, "clone-list-backups " + pkg + " " + userId);
            act.runOnUiThread(() -> {
                if (!isAdded()) return;
                final List<String[]> items = new ArrayList<>();
                for (String line : raw.split("\n")) {
                    String[] p = line.split("\\|", -1);
                    if (p.length >= 3 && !TextUtils.isEmpty(p[0])) {
                        items.add(p);
                    }
                }
                if (items.isEmpty()) {
                    Toast.makeText(ctx, "Belum ada backup di /sdcard/StealthBackups/clones/u" + userId + "/" + pkg, Toast.LENGTH_LONG).show();
                    return;
                }
                LinearLayout root = createModalRoot();
                final Dialog dlg = createGlassDialog(root);
                TextView tv = new TextView(ctx);
                tv.setText("Pilih Backup untuk Restore");
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                tv.setTextColor(col(R.color.md3_text_primary));
                root.addView(tv);

                ScrollView sv = new ScrollView(ctx);
                LinearLayout list = new LinearLayout(ctx);
                list.setOrientation(LinearLayout.VERTICAL);
                for (final String[] it : items) {
                    LinearLayout card = new LinearLayout(ctx);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setBackground(cardBg(col(R.color.md3_card_bg), col(R.color.md3_card_stroke), 14));
                    card.setPadding(dp(12), dp(10), dp(12), dp(10));
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    clp.topMargin = dp(8);
                    TextView t1 = new TextView(ctx);
                    t1.setText(it[1] + " · " + it[2]);
                    t1.setTextColor(col(R.color.md3_text_primary));
                    t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                    card.addView(t1);
                    String note = it.length > 3 ? decodeB64(it[3]) : "";
                    if (!TextUtils.isEmpty(note)) {
                        TextView t2 = new TextView(ctx);
                        t2.setText("Catatan: " + note);
                        t2.setTextColor(col(R.color.md3_text_secondary));
                        t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                        card.addView(t2);
                    }
                    card.setOnClickListener(v -> {
                        dlg.dismiss();
                        Toast.makeText(ctx, "Merestore data & SSAID klon...", Toast.LENGTH_SHORT).show();
                        AsyncTask.execute(() -> {
                            final String res = execCtl(ctx, "clone-restore " + pkg + " " + userId + " " + it[0]);
                            act.runOnUiThread(() -> {
                                Toast.makeText(ctx, res, Toast.LENGTH_LONG).show();
                                onDone.run();
                            });
                        });
                    });
                    list.addView(card, clp);
                }
                sv.addView(list);
                LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                svlp.topMargin = dp(6);
                root.addView(sv, svlp);

                Button bClose = makeGlassButton("Tutup", false);
                bClose.setOnClickListener(v -> dlg.dismiss());
                root.addView(bClose, svlp);
                dlg.show();
            });
        });
    }

    private void showBulkBackupDialog() {
        final Context ctx = getContext();
        final Activity act = getActivity();
        if (ctx == null || act == null) return;

        LinearLayout root = createModalRoot();
        final Dialog dlg = createGlassDialog(root);
        TextView tv = new TextView(ctx);
        tv.setText(R.string.multi_apps_bulk_backup);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setTextColor(col(R.color.md3_text_primary));
        root.addView(tv);

        final EditText et = new EditText(ctx);
        et.setHint("Catatan backup massal (opsional)...");
        et.setHintTextColor(col(R.color.md3_text_secondary));
        et.setTextColor(col(R.color.md3_text_primary));
        et.setBackground(cardBg(col(R.color.md3_card_bg), col(R.color.md3_card_stroke), 14));
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        root.addView(et, lp);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button bCancel = makeGlassButton("Batal", false);
        Button bGo = makeGlassButton("Backup Semua", true);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blp.rightMargin = dp(8);
        bCancel.setOnClickListener(v -> dlg.dismiss());
        bGo.setOnClickListener(v -> {
            String note = et.getText() != null ? et.getText().toString().trim() : "";
            dlg.dismiss();
            Toast.makeText(ctx, "Membuat backup massal...", Toast.LENGTH_SHORT).show();
            AsyncTask.execute(() -> {
                final String res = execCtl(ctx, "clone-backup-all " + encodeB64(note));
                act.runOnUiThread(() -> Toast.makeText(ctx, res, Toast.LENGTH_LONG).show());
            });
        });
        row.addView(bCancel, blp);
        row.addView(bGo, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(row, lp);
        dlg.show();
    }

    private void showBulkRestoreDialog() {
        final Context ctx = getContext();
        final Activity act = getActivity();
        if (ctx == null || act == null) return;

        Toast.makeText(ctx, "Memindai arsip backup massal...", Toast.LENGTH_SHORT).show();
        AsyncTask.execute(() -> {
            final String raw = execCtl(ctx, "clone-list-bulk");
            act.runOnUiThread(() -> {
                if (!isAdded()) return;
                final List<String[]> items = new ArrayList<>();
                for (String line : raw.split("\n")) {
                    String[] p = line.split("\\|", -1);
                    if (p.length >= 3 && !TextUtils.isEmpty(p[0])) items.add(p);
                }
                if (items.isEmpty()) {
                    Toast.makeText(ctx, "Belum ada arsip di /sdcard/StealthBackups/bulk", Toast.LENGTH_LONG).show();
                    return;
                }
                LinearLayout root = createModalRoot();
                final Dialog dlg = createGlassDialog(root);
                TextView tv = new TextView(ctx);
                tv.setText(R.string.multi_apps_bulk_restore);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                tv.setTextColor(col(R.color.md3_text_primary));
                root.addView(tv);

                for (final String[] it : items) {
                    LinearLayout card = new LinearLayout(ctx);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setBackground(cardBg(col(R.color.md3_card_bg), col(R.color.md3_card_stroke), 14));
                    card.setPadding(dp(12), dp(10), dp(12), dp(10));
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    clp.topMargin = dp(8);
                    TextView t1 = new TextView(ctx);
                    t1.setText(it[1] + " (" + it[2] + " klon)");
                    t1.setTextColor(col(R.color.md3_text_primary));
                    card.addView(t1);
                    String note = it.length > 3 ? decodeB64(it[3]) : "";
                    if (!TextUtils.isEmpty(note)) {
                        TextView t2 = new TextView(ctx);
                        t2.setText("Catatan: " + note);
                        t2.setTextColor(col(R.color.md3_text_secondary));
                        t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                        card.addView(t2);
                    }
                    card.setOnClickListener(v -> {
                        dlg.dismiss();
                        Toast.makeText(ctx, "Merestore semua klon...", Toast.LENGTH_SHORT).show();
                        AsyncTask.execute(() -> {
                            final String res = execCtl(ctx, "clone-restore-all " + it[0]);
                            act.runOnUiThread(() -> {
                                Toast.makeText(ctx, res, Toast.LENGTH_LONG).show();
                                reloadApps();
                            });
                        });
                    });
                    root.addView(card, clp);
                }
                Button bClose = makeGlassButton("Tutup", false);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.topMargin = dp(10);
                bClose.setOnClickListener(v -> dlg.dismiss());
                root.addView(bClose, blp);
                dlg.show();
            });
        });
    }

    private void runCleanAllClones() {
        final Context ctx = getContext();
        final Activity act = getActivity();
        if (ctx == null || act == null) return;
        Toast.makeText(ctx, "Membersihkan cache & folder residu...", Toast.LENGTH_SHORT).show();
        AsyncTask.execute(() -> {
            final String res = execCtl(ctx, "clone-clean-all");
            act.runOnUiThread(() -> Toast.makeText(ctx, "Cleanup selesai (" + res + ")", Toast.LENGTH_SHORT).show());
        });
    }

    private void launchClone(String pkg, int userId) {
        final Context ctx = getContext();
        final Activity act = getActivity();
        if (ctx == null || act == null) return;
        AsyncTask.execute(() -> {
            try {
                ActivityManager.getService().startUserInBackground(userId);
            } catch (Throwable ignored) {
            }
            act.runOnUiThread(() -> {
                final LauncherApps la = ctx.getSystemService(LauncherApps.class);
                if (la == null) return;
                final UserHandle uh = UserHandle.of(userId);
                final List<LauncherActivityInfo> list = la.getActivityList(pkg, uh);
                if (list != null && !list.isEmpty()) {
                    la.startMainActivity(list.get(0).getComponentName(), uh, null, null);
                }
            });
        });
    }

    private void runCloneAdd(final String pkg, final String presetKey, final String noteB64) {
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
                        execCtl(ctx, "clone-sync " + pkg + " " + targetProfile.id + " " + presetKey + " " + noteB64);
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
                execCtl(ctx, "clone-remove " + pkg + " " + userId);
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

    private static CloneMeta fetchCloneMeta(Context ctx, String pkg, int userId) {
        CloneMeta m = new CloneMeta();
        m.userId = userId;
        String out = execCtl(ctx, "clone-info " + pkg + " " + userId);
        for (String line : out.split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String k = line.substring(0, eq).trim();
            String v = line.substring(eq + 1).trim();
            switch (k) {
                case "PRESET": m.preset = v; break;
                case "MODEL": m.model = v; break;
                case "BRAND": m.brand = v; break;
                case "SSAID": m.ssaid = v; break;
                case "CREATED_AT": m.createdAt = v; break;
                case "UPDATED_AT": m.updatedAt = v; break;
                case "LAST_BACKUP_AT": m.lastBackupAt = v; break;
                case "NOTES_B64": m.notes = decodeB64(v); break;
            }
        }
        return m;
    }

    private static List<DeviceOption> loadDeviceOptions() {
        List<DeviceOption> out = new ArrayList<>();
        out.add(new DeviceOption("random", "Auto", "Random Device (Auto DB)", "Auto", ""));
        out.add(new DeviceOption("stock", "Stock", "Stock (Device Default)", "Default", ""));
        File f = new File(DEVICES_DB);
        if (!f.exists()) return out;
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String line;
            int lineNum = 0;
            while ((line = br.readLine()) != null) {
                lineNum++;
                String[] parts = line.split("\\|", -1);
                if (parts.length < 6) continue;
                if ("Stock".equalsIgnoreCase(parts[0])) continue;
                String ver = "";
                int colon = parts[5].indexOf(':');
                if (colon > 0) {
                    int slash = parts[5].indexOf('/', colon);
                    if (slash > colon) ver = parts[5].substring(colon + 1, slash);
                }
                out.add(new DeviceOption("db:" + lineNum, parts[0], parts[1], parts[2], ver));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static String encodeB64(String text) {
        if (TextUtils.isEmpty(text)) return "";
        return Base64.encodeToString(text.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP | Base64.URL_SAFE);
    }

    private static String decodeB64(String b64) {
        if (TextUtils.isEmpty(b64)) return "";
        try {
            return new String(Base64.decode(b64, Base64.URL_SAFE), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }

    private static String execCtl(Context ctx, String cmd) {
        synchronized (IPC_LOCK) {
            try {
                File ipcDir = new File("/data/misc/user/0/stealth_ipc");
                if (!ipcDir.exists() && !ipcDir.mkdirs()) ipcDir = new File(ctx.getFilesDir(), "ipc");
                if (!ipcDir.exists() && !ipcDir.mkdirs()) return "ERR:IPC mkdir failed";
                File reqTmp = new File(ipcDir, ".req.tmp");
                File req = new File(ipcDir, ".req");
                File res = new File(ipcDir, ".res");
                if (res.exists()) res.delete();
                if (reqTmp.exists()) reqTmp.delete();

                String reqId = "REQ_" + System.nanoTime();
                try (FileOutputStream fos = new FileOutputStream(reqTmp)) {
                    fos.write((reqId + " " + cmd + "\n").getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                }
                if (!reqTmp.renameTo(req)) return "ERR:IPC rename failed";

                for (int i = 0; i < 600; i++) {
                    Thread.sleep(50);
                    if (res.exists() && res.length() > 0) {
                        StringBuilder sb = new StringBuilder();
                        try (BufferedReader br = new BufferedReader(new FileReader(res))) {
                            String line;
                            while ((line = br.readLine()) != null) {
                                sb.append(line).append('\n');
                            }
                        }
                        String raw = sb.toString();
                        String prefix = "REQ_ID=" + reqId + "\n";
                        if (raw.startsWith(prefix)) {
                            res.delete();
                            return raw.substring(prefix.length()).trim();
                        }
                    }
                }
                return "ERR:Timeout waiting for sys_cfg_sync";
            } catch (Throwable t) {
                return "ERR:" + t.getMessage();
            }
        }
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
