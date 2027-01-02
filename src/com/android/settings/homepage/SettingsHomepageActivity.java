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

package com.android.settings.homepage;

import android.animation.LayoutTransition;
import android.app.ActivityManager;
import android.app.settings.SettingsEnums;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.UserHandle;
import android.os.UserManager;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.Toolbar;
import android.widget.TextView;
import com.android.settings.stealth.SettingsUiPolish;

import androidx.annotation.VisibleForTesting;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.android.internal.util.UserIcons;

import com.android.settings.R;
import com.android.settings.accounts.AvatarViewMixin;
import com.android.settings.core.HideNonSystemOverlayMixin;
import com.android.settings.homepage.contextualcards.ContextualCardsFragment;
import com.android.settings.overlay.FeatureFactory;

import com.android.settingslib.drawable.CircleFramedDrawable;

public class SettingsHomepageActivity extends FragmentActivity {

    Context context;
    ImageView avatarView;
    UserManager mUserManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.settings_homepage_container);
        final View root = findViewById(R.id.settings_homepage_container);
        root.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);

        setHomepageContainerPaddingTop();
        SettingsUiPolish.applyHomepage(this);
        bindHeader();
        final View wingsCard = findViewById(R.id.nad_card_wings);
        if (wingsCard != null) {
            wingsCard.setOnClickListener(v -> {
                try {
                    Intent i = new Intent(Intent.ACTION_MAIN);
                    i.setComponent(new ComponentName("com.android.settings",
                            "com.android.settings.Settings$DirtyTweaksActivity"));
                    startActivity(i);
                } catch (Exception ignored) {}
            });
        }
        final View stealthCard = findViewById(R.id.nad_card_stealth);
        if (stealthCard != null) {
            stealthCard.setOnClickListener(v -> {
                try {
                    Intent i = new Intent(Intent.ACTION_MAIN);
                    i.setComponent(new ComponentName("com.android.settings",
                            "com.android.settings.Settings$RomStealthActivity"));
                    startActivity(i);
                } catch (Exception ignored) {}
            });
        }
        final View aboutCard = findViewById(R.id.nad_card_about);
        if (aboutCard != null) {
            aboutCard.setOnClickListener(v -> {
                try {
                    Intent i = new Intent(Intent.ACTION_MAIN);
                    i.setComponent(new ComponentName("com.android.settings",
                            "com.android.settings.Settings$MyDeviceInfoActivity"));
                    startActivity(i);
                } catch (Exception ignored) {}
            });
        }
        final View systemCard = findViewById(R.id.nad_card_system);
        if (systemCard != null) {
            systemCard.setOnClickListener(v -> {
                try {
                    Intent i = new Intent(Intent.ACTION_MAIN);
                    i.setComponent(new ComponentName("com.android.settings",
                            "com.android.settings.Settings$SystemDashboardActivity"));
                    startActivity(i);
                } catch (Exception ignored) {}
            });
        }

        Context context = getApplicationContext();

        mUserManager = context.getSystemService(UserManager.class);
        addConnections();

        final Toolbar toolbar = findViewById(R.id.search_action_bar);
        FeatureFactory.getFactory(this).getSearchFeatureProvider()
                .initSearchToolbar(this /* activity */, toolbar, SettingsEnums.SETTINGS_HOMEPAGE);

        if (toolbar.getNavigationIcon() != null) {
            toolbar.getNavigationIcon().mutate().setTint(getColor(R.color.md3_text_secondary));
        }
        ((TextView) findViewById(R.id.search_action_bar_title)).setText(android.R.string.search_go);
        avatarView = root.findViewById(R.id.account_avatar);
        //final AvatarViewMixin avatarViewMixin = new AvatarViewMixin(this, avatarView);
        avatarView.setImageDrawable(getCircularUserIcon(context));
        avatarView.setColorFilter(getColor(R.color.md3_text_secondary), android.graphics.PorterDuff.Mode.SRC_IN);
        avatarView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(Intent.ACTION_MAIN);
                intent.setComponent(new ComponentName("com.android.settings","com.android.settings.Settings$UserSettingsActivity"));
                startActivity(intent);
            }
        });
        //getLifecycle().addObserver(avatarViewMixin);
        if (!getSystemService(ActivityManager.class).isLowRamDevice()) {
            // Only allow contextual feature on high ram devices.
            // Nusantara 5.8 clean segmented homepage: hide empty contextual card pill
        }
        showFragment(new TopLevelSettings(), R.id.main_content);
        if (savedInstanceState == null) {
            // The nested preferences request focus when their adapter attaches.
            android.view.ViewGroup scroll = findViewById(R.id.main_content_scrollable_container);
            scroll.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            scroll.setFocusableInTouchMode(true);
            scroll.requestFocus();
            scroll.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    scroll.getViewTreeObserver().removeOnPreDrawListener(this);
                    scroll.scrollTo(0, 0);
                    scroll.setDescendantFocusability(android.view.ViewGroup.FOCUS_BEFORE_DESCENDANTS);
                    return true;
                }
            });
        }
        final FrameLayout mainContent = (FrameLayout) findViewById(R.id.main_content);
        if (mainContent != null && mainContent.getLayoutTransition() != null) {
            mainContent.getLayoutTransition().enableTransitionType(LayoutTransition.CHANGING);
        }
    }

    private void showFragment(Fragment fragment, int id) {
        final FragmentManager fragmentManager = getSupportFragmentManager();
        final FragmentTransaction fragmentTransaction = fragmentManager.beginTransaction();
        final Fragment showFragment = fragmentManager.findFragmentById(id);

        if (showFragment == null) {
            fragmentTransaction.add(id, fragment);
        } else {
            fragmentTransaction.show(showFragment);
        }
        fragmentTransaction.commit();
    }

    @VisibleForTesting
    void setHomepageContainerPaddingTop() {
        final View view = this.findViewById(R.id.homepage_container);

        // iOS 26 layout: search pill floats at bottom, so homepage title starts cleanly at top.
        if (view != null) {
            view.setPadding(0 /* left */, 0 /* top */, 0 /* right */, Math.round(84 * getResources().getDisplayMetrics().density) /* bottom */);
        }
    }

    private Drawable getCircularUserIcon(Context context) {
        Bitmap bitmapUserIcon = mUserManager.getUserIcon(UserHandle.myUserId());

        if (bitmapUserIcon == null) {
            // get default user icon.
            final Drawable defaultUserIcon = UserIcons.getDefaultUserIcon(
                    context.getResources(), UserHandle.myUserId(), false);
            bitmapUserIcon = UserIcons.convertToBitmap(defaultUserIcon);
        }
        Drawable drawableUserIcon = new CircleFramedDrawable(bitmapUserIcon,
                (int) context.getResources().getDimension(R.dimen.circle_avatar_size));

        return drawableUserIcon;
    }

    private void bindHeader() {
        String model = android.os.Build.MODEL.trim();
        String[] words = model.split("\\s+");
        StringBuilder initials = new StringBuilder();
        for (int i = 0; i < Math.min(2, words.length); i++) {
            if (!words[i].isEmpty()) initials.appendCodePoint(words[i].codePointAt(0));
        }
        ((TextView) findViewById(R.id.device_monogram)).setText(initials.toString().toUpperCase(java.util.Locale.ROOT));
        ((TextView) findViewById(R.id.device_label)).setText(model);
        ((TextView) findViewById(R.id.device_description)).setText(getString(R.string.about_settings)
                + " · Android " + android.os.Build.VERSION.RELEASE);
        View title = findViewById(R.id.ios_homepage_title);
        View compact = findViewById(R.id.compact_settings_title);
        View scroll = findViewById(R.id.main_content_scrollable_container);
        scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> {
            float p = Math.min(1f, Math.max(0f, 1f + (y - title.getBottom()) /
                    Math.max(1f, compact.getHeight())));
            compact.setAlpha(p);
            title.setAlpha(1f - p);
        });
    }

    private final TextView[] connectionValues = new TextView[7];
    private com.android.settings.AirplaneModeEnabler airplane;
    private android.widget.Switch airplaneSwitch;

    private void addConnections() {
        android.widget.LinearLayout container = findViewById(R.id.homepage_container);
        if (container == null) return;
        boolean id = "in".equals(java.util.Locale.getDefault().getLanguage())
                || "id".equals(java.util.Locale.getDefault().getLanguage());
        String[] labels = {id ? "Mode Pesawat" : "Airplane Mode", "Wi-Fi", "Bluetooth",
                id ? "Seluler" : "Mobile Service", id ? "Hotspot Pribadi" : "Personal Hotspot", getString(R.string.power_usage_summary_title), "VPN"};
        int[] icons = {R.drawable.ios_settings_airplane, R.drawable.ios_settings_wifi,
                R.drawable.ios_settings_bluetooth, R.drawable.ios_settings_cellular,
                R.drawable.ios_settings_hotspot, R.drawable.ios_settings_battery, R.drawable.ic_vpn_key};
        Intent[] intents = {new Intent(android.provider.Settings.ACTION_AIRPLANE_MODE_SETTINGS),
                new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS),
                new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS),
                new Intent().setClassName(this, "com.android.settings.Settings$MobileNetworkListActivity"),
                new Intent().setClassName(this, "com.android.settings.Settings$WifiTetherSettingsActivity"),
                new Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
                new Intent(android.provider.Settings.ACTION_VPN_SETTINGS)};
        android.widget.LinearLayout card = new android.widget.LinearLayout(this);
        card.setOrientation(android.widget.LinearLayout.VERTICAL);
        float d = getResources().getDisplayMetrics().density;
        int pad = Math.round(16 * d);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(pad, Math.round(38 * d), pad, 0);
        container.addView(card, container.indexOfChild(findViewById(R.id.nad_card_system)) + 1, lp);
        for (int i = 0; i < labels.length; i++) {
            Intent intent = intents[i];
            if (intent.resolveActivity(getPackageManager()) == null) continue;
            android.widget.LinearLayout row = new android.widget.LinearLayout(this);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(Math.round(d * 14), 0, pad, 0);
            row.setMinimumHeight(Math.round(d * 57));
            row.setFocusable(true);
            ImageView icon = new ImageView(this);
            icon.setImageResource(icons[i]);
            if (i == 6) {
                android.graphics.drawable.GradientDrawable blue = new android.graphics.drawable.GradientDrawable();
                blue.setColor(0xff007aff);
                blue.setCornerRadius(d * 8);
                icon.setBackground(blue);
                int space = Math.round(d * 5);
                icon.setPadding(space, space, space, space);
                icon.setColorFilter(0xffffffff);
            }
            row.addView(icon, Math.round(d * 32), Math.round(d * 32));
            android.widget.TextView title = new android.widget.TextView(this);
            title.setText(labels[i]);
            title.setTextSize(18);
            title.setTextColor(getColor(R.color.md3_text_primary));
            title.setPadding(Math.round(d * 12), Math.round(d * 8), Math.round(d * 4), Math.round(d * 8));
            row.addView(title, new android.widget.LinearLayout.LayoutParams(0, -2, 1f));
            row.setOnClickListener(v -> startActivity(intent));
            if (i == 0 && !mUserManager.hasUserRestriction(UserManager.DISALLOW_AIRPLANE_MODE)
                    && mUserManager.isAdminUser()) {
                airplaneSwitch = new android.widget.Switch(this);
                airplaneSwitch.setContentDescription(labels[i]);
                airplaneSwitch.setClickable(false);
                airplaneSwitch.setFocusable(false);
                airplaneSwitch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.addView(airplaneSwitch);
                airplane = new com.android.settings.AirplaneModeEnabler(this,
                        FeatureFactory.getFactory(this).getMetricsFeatureProvider(),
                        enabled -> {
                            airplaneSwitch.setChecked(enabled);
                            row.setContentDescription(labels[0] + ", " + (enabled ? (id ? "Nyala" : "On") : (id ? "Mati" : "Off")));
                        });
                row.setOnClickListener(v -> {
                    airplane.setAirplaneMode(!airplane.isAirplaneModeOn());
                    airplaneSwitch.setChecked(airplane.isAirplaneModeOn());
                });
            } else {
                android.widget.TextView value = connectionValues[i] = new android.widget.TextView(this);
                value.setSingleLine();
                value.setMaxWidth(Math.round(d * 135));
                value.setEllipsize(android.text.TextUtils.TruncateAt.END);
                value.setTextSize(17);
                value.setTextColor(getColor(R.color.md3_text_secondary));
                row.addView(value);
                ImageView arrow = new ImageView(this);
                arrow.setImageResource(R.drawable.ic_chevron_right_24dp);
                arrow.setColorFilter(getColor(R.color.md3_text_secondary));
                arrow.setAlpha(0.55f);
                row.addView(arrow, pad, pad);
            }
            card.addView(row, -1, -2);
        }
        SettingsUiPolish.groupRows(card);
    }

    private void updateConnections() {
        boolean id = "in".equals(java.util.Locale.getDefault().getLanguage())
                || "id".equals(java.util.Locale.getDefault().getLanguage());
        String on = id ? "Nyala" : "On";
        String off = id ? "Mati" : "Off";
        android.net.wifi.WifiManager wifi = getApplicationContext().getSystemService(android.net.wifi.WifiManager.class);
        if (wifi != null && connectionValues[1] != null) {
            android.net.wifi.WifiInfo info = wifi.getConnectionInfo();
            String ssid = info == null ? null : info.getSSID();
            connectionValues[1].setText(!wifi.isWifiEnabled() ? off : ssid == null ||
                    "<unknown ssid>".equals(ssid) ? on : ssid.replace("\"", ""));
        }
        android.bluetooth.BluetoothAdapter adapter = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
        if (connectionValues[2] != null) connectionValues[2].setText(
                adapter != null && adapter.isEnabled() ? on : off);
        if (connectionValues[4] != null && wifi != null) {
            connectionValues[4].setText(wifi.isWifiApEnabled() ? on : off);
        }
        android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
        if (cm != null && connectionValues[6] != null) {
            android.net.NetworkCapabilities caps = cm.getNetworkCapabilities(cm.getActiveNetwork());
            boolean vpn = caps != null && caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN);
            connectionValues[6].setText(vpn ? (id ? "Terhubung" : "Connected")
                    : (id ? "Tidak Terhubung" : "Not Connected"));
        }
    }

    @Override protected void onPause() {
        if (airplane != null) airplane.pause();
        super.onPause();
    }


    @Override
    public void onResume() {
        super.onResume();
        if (airplane != null) {
            airplane.resume();
            airplaneSwitch.setChecked(airplane.isAirplaneModeOn());
        }
        try {
            updateConnections();
        } catch (SecurityException restricted) {
            android.util.Log.w("SettingsHome", "Connection state restricted");
        }
        avatarView.setImageDrawable(getCircularUserIcon(getApplicationContext()));

    }
}
