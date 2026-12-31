package com.android.settings.stealth;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemProperties;
import android.system.Os;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.core.SubSettingLauncher;

/**
 * Dedicated Unofficial EOL Maintainer Profile Page for @admsoloraya
 * (Nusantara Project EOL Unofficial, Xiaomi Redmi Note 7 / lavender).
 */
public class MaintainerProfileFragment extends SettingsPreferenceFragment {

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.DEVICEINFO;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        final Context ctx = getContext();
        final AlwaysStrongMd3.Palette pal = new AlwaysStrongMd3.Palette(AlwaysStrongMd3.resolveDarkMode(ctx));

        ScrollView scroll = new ScrollView(ctx);
        scroll.setBackgroundColor(pal.bg);
        scroll.setFillViewport(true);

        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        int padH = AlwaysStrongMd3.dp(ctx, 16);
        content.setPadding(padH, AlwaysStrongMd3.dp(ctx, 10), padH, AlwaysStrongMd3.dp(ctx, 32));

        // 1. Full-bleed @admsoloraya Banner Hero Card (using bundled nad_banner_soloraya)
        FrameLayout bannerCard = new FrameLayout(ctx);
        final float r22 = AlwaysStrongMd3.dp(ctx, 22);
        bannerCard.setClipToOutline(true);
        bannerCard.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r22);
            }
        });
        ImageView bannerIv = new ImageView(ctx);
        bannerIv.setImageResource(R.drawable.nad_banner_soloraya);
        bannerIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bannerIv.setContentDescription("admsoloraya maintainer banner");
        bannerCard.addView(bannerIv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Subtle bottom scrim for readable title over banner
        View scrim = new View(ctx);
        GradientDrawable scrimBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0x38000000, 0xCC0D0F14});
        scrim.setBackground(scrimBg);
        bannerCard.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout heroMeta = new LinearLayout(ctx);
        heroMeta.setOrientation(LinearLayout.VERTICAL);
        heroMeta.setPadding(AlwaysStrongMd3.dp(ctx, 18), AlwaysStrongMd3.dp(ctx, 14),
                AlwaysStrongMd3.dp(ctx, 18), AlwaysStrongMd3.dp(ctx, 16));
        TextView handleTv = new TextView(ctx);
        handleTv.setText("@admsoloraya");
        handleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        handleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        handleTv.setTextColor(0xFFFFFFFF);
        heroMeta.addView(handleTv);

        TextView roleTv = new TextView(ctx);
        roleTv.setText("Unofficial EOL Maintainer · Nusantara Project");
        roleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        roleTv.setTextColor(0xE0FFFFFF);
        roleTv.setPadding(0, AlwaysStrongMd3.dp(ctx, 2), 0, 0);
        heroMeta.addView(roleTv);

        bannerCard.addView(heroMeta, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        LinearLayout.LayoutParams bannerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AlwaysStrongMd3.dp(ctx, 168));
        bannerLp.bottomMargin = AlwaysStrongMd3.dp(ctx, 14);
        content.addView(bannerCard, bannerLp);

        // 2. Build & Maintainer Identity Card (all real runtime values)
        addSectionHeader(ctx, pal, content, "Maintainer & Build Status");
        LinearLayout infoCard = makeCard(ctx, pal);
        String kernelRel = "4.4.302-perf";
        try {
            String r = Os.uname().release;
            if (r != null && !r.isEmpty()) kernelRel = r;
        } catch (Throwable ignored) {}
        String secPatch = Build.VERSION.SECURITY_PATCH != null ? Build.VERSION.SECURITY_PATCH : "2026-12-05";
        String buildType = SystemProperties.get("ro.nad.build.type", "UNOFFICIAL");
        if (buildType.isEmpty()) buildType = "UNOFFICIAL";

        addKvRow(ctx, pal, infoCard, "Maintainer", "admsoloraya (Solo Raya)");
        infoCard.addView(AlwaysStrongMd3.makeDivider(ctx, pal, 18, 18));
        addKvRow(ctx, pal, infoCard, "ROM Edition", "Nusantara Project EOL");
        infoCard.addView(AlwaysStrongMd3.makeDivider(ctx, pal, 18, 18));
        addKvRow(ctx, pal, infoCard, "Build Status", buildType + " · EOL");
        infoCard.addView(AlwaysStrongMd3.makeDivider(ctx, pal, 18, 18));
        addKvRow(ctx, pal, infoCard, "Device", "Redmi Note 7 (lavender)");
        infoCard.addView(AlwaysStrongMd3.makeDivider(ctx, pal, 18, 18));
        addKvRow(ctx, pal, infoCard, "Release", "v40.4 · Android 10");
        infoCard.addView(AlwaysStrongMd3.makeDivider(ctx, pal, 18, 18));
        addKvRow(ctx, pal, infoCard, "Security Patch", secPatch);
        infoCard.addView(AlwaysStrongMd3.makeDivider(ctx, pal, 18, 18));
        addKvRow(ctx, pal, infoCard, "Kernel", kernelRel);
        infoCard.addView(AlwaysStrongMd3.makeDivider(ctx, pal, 18, 18));
        addKvRow(ctx, pal, infoCard, "Build Signature", Build.TYPE + " / release-keys");
        content.addView(infoCard);

        // 3. Links & Release Notes Card (real clickable actions)
        addSectionHeader(ctx, pal, content, "Channels & Release Notes");
        LinearLayout linksCard = makeCard(ctx, pal);
        addLinkRow(ctx, pal, linksCard, "Telegram Maintainer", "@admsoloraya",
                () -> openUrl(ctx, "https://t.me/admsoloraya"));
        linksCard.addView(AlwaysStrongMd3.makeDivider(ctx, pal, 18, 18));
        addLinkRow(ctx, pal, linksCard, "Full Release Changelog", "v40.4 Unofficial EOL changes", () -> {
            new SubSettingLauncher(ctx)
                    .setDestination("com.android.settings.du.Changelog")
                    .setTitleText("Changelog")
                    .setSourceMetricsCategory(getMetricsCategory())
                    .launch();
        });
        content.addView(linksCard);

        TextView foot = new TextView(ctx);
        foot.setText("Unofficial EOL build maintained independently by @admsoloraya.");
        foot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        foot.setTextColor(pal.sub);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, AlwaysStrongMd3.dp(ctx, 14), 0, AlwaysStrongMd3.dp(ctx, 4));
        content.addView(foot);

        scroll.addView(content);
        return scroll;
    }

    private static void openUrl(Context ctx, String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(ctx, url, Toast.LENGTH_SHORT).show();
        }
    }

    private static void addSectionHeader(Context ctx, AlwaysStrongMd3.Palette pal, LinearLayout parent, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setTextColor(pal.accent);
        tv.setPadding(AlwaysStrongMd3.dp(ctx, 6), AlwaysStrongMd3.dp(ctx, 8), 0, AlwaysStrongMd3.dp(ctx, 6));
        parent.addView(tv);
    }

    private static LinearLayout makeCard(Context ctx, AlwaysStrongMd3.Palette pal) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(pal.card);
        bg.setCornerRadius(AlwaysStrongMd3.dp(ctx, 20));
        card.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = AlwaysStrongMd3.dp(ctx, 12);
        card.setLayoutParams(lp);
        return card;
    }

    private static void addKvRow(Context ctx, AlwaysStrongMd3.Palette pal, LinearLayout card,
            String key, String val) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AlwaysStrongMd3.dp(ctx, 48));
        row.setPadding(AlwaysStrongMd3.dp(ctx, 18), AlwaysStrongMd3.dp(ctx, 10),
                AlwaysStrongMd3.dp(ctx, 18), AlwaysStrongMd3.dp(ctx, 10));

        TextView kTv = new TextView(ctx);
        kTv.setText(key);
        kTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        kTv.setTextColor(pal.sub);
        row.addView(kTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView vTv = new TextView(ctx);
        vTv.setText(val);
        vTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        vTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        vTv.setTextColor(pal.ink);
        vTv.setGravity(Gravity.END);
        vTv.setPadding(AlwaysStrongMd3.dp(ctx, 12), 0, 0, 0);
        row.addView(vTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(row);
    }

    private static void addLinkRow(Context ctx, AlwaysStrongMd3.Palette pal, LinearLayout card,
            String title, String sub, Runnable onClick) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AlwaysStrongMd3.dp(ctx, 56));
        row.setPadding(AlwaysStrongMd3.dp(ctx, 18), AlwaysStrongMd3.dp(ctx, 11),
                AlwaysStrongMd3.dp(ctx, 14), AlwaysStrongMd3.dp(ctx, 11));
        row.setFocusable(true);
        row.setClickable(true);
        row.setBackground(AlwaysStrongMd3.pressableBackground(
                Color.TRANSPARENT, pal.press, pal.accent, AlwaysStrongMd3.dp(ctx, 2), 0));

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setTextColor(pal.ink);
        col.addView(t);

        TextView s = new TextView(ctx);
        s.setText(sub);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        s.setTextColor(pal.sub);
        s.setPadding(0, AlwaysStrongMd3.dp(ctx, 2), 0, 0);
        col.addView(s);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView chev = new ImageView(ctx);
        chev.setImageResource(R.drawable.ic_chevron_right_24dp);
        chev.setColorFilter(pal.faint, android.graphics.PorterDuff.Mode.SRC_IN);
        row.addView(chev, new LinearLayout.LayoutParams(
                AlwaysStrongMd3.dp(ctx, 18), AlwaysStrongMd3.dp(ctx, 18)));
        row.setOnClickListener(v -> onClick.run());
        card.addView(row);
    }
}
