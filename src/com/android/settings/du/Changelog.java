package com.android.settings.du;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.SettingsPreferenceFragment;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Structured, card-based Release Changelog viewer for Nusantara Project EOL (Unofficial).
 * Replaces legacy raw-TextView dump with clean version cards, category headers,
 * properly indented bullet lists, and full Dark/Light WCAG AA contrast.
 */
public class Changelog extends SettingsPreferenceFragment {

    private static final String CHANGELOG_PATH = "/system/etc/Changelog.txt";

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        final Context ctx = getContext();
        final boolean dark = (ctx.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        final int bgColor = dark ? 0xFF101113 : 0xFFEFF1F4;
        final int cardColor = dark ? 0xFF1E2024 : 0xFFFFFFFF;
        final int inkColor = dark ? 0xFFF2F4F7 : 0xFF16181D;
        final int subColor = dark ? 0xFFA2A8B3 : 0xFF5B616C;
        final int accentColor = dark ? 0xFF8AB4F8 : 0xFF1A73E8;
        final int lineColor = dark ? 0xFF2C3038 : 0xFFE4E7EC;

        ScrollView scroll = new ScrollView(ctx);
        scroll.setBackgroundColor(bgColor);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        int padH = dp(ctx, 16);
        root.setPadding(padH, dp(ctx, 10), padH, dp(ctx, 32));

        List<String> lines = readLines();
        if (lines.isEmpty()) {
            LinearLayout errCard = makeCard(ctx, cardColor);
            TextView t = new TextView(ctx);
            t.setText("Changelog Unavailable");
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            t.setTextColor(inkColor);
            errCard.addView(t);

            TextView s = new TextView(ctx);
            s.setText("Could not read /system/etc/Changelog.txt on this build.");
            s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            s.setTextColor(subColor);
            s.setPadding(0, dp(ctx, 6), 0, 0);
            errCard.addView(s);
            root.addView(errCard);
            scroll.addView(root);
            return scroll;
        }

        LinearLayout currentCard = null;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) continue;

            if (line.startsWith("[Nusantara ") && line.endsWith("]")) {
                String titleText = line.substring(1, line.length() - 1).trim();
                currentCard = makeCard(ctx, cardColor);
                TextView verTitle = new TextView(ctx);
                verTitle.setText(titleText);
                verTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
                verTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                verTitle.setTextColor(inkColor);
                verTitle.setPadding(0, 0, 0, dp(ctx, 6));
                currentCard.addView(verTitle);
                root.addView(currentCard);
            } else if (line.startsWith("[") && line.endsWith("]")) {
                if (currentCard == null) {
                    currentCard = makeCard(ctx, cardColor);
                    root.addView(currentCard);
                }
                String secText = line.substring(1, line.length() - 1).trim();
                View div = new View(ctx);
                div.setBackgroundColor(lineColor);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 0.8f)));
                dlp.topMargin = dp(ctx, 10);
                dlp.bottomMargin = dp(ctx, 10);
                div.setLayoutParams(dlp);
                currentCard.addView(div);

                TextView sec = new TextView(ctx);
                sec.setText(secText);
                sec.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                sec.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                sec.setTextColor(accentColor);
                sec.setPadding(0, 0, 0, dp(ctx, 6));
                currentCard.addView(sec);
            } else if (line.startsWith("- ")) {
                if (currentCard == null) {
                    currentCard = makeCard(ctx, cardColor);
                    root.addView(currentCard);
                }
                String body = line.substring(2).trim();
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(0, dp(ctx, 3), 0, dp(ctx, 4));

                TextView dot = new TextView(ctx);
                dot.setText("\u2022");
                dot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                dot.setTextColor(accentColor);
                dot.setPadding(0, 0, dp(ctx, 8), 0);
                row.addView(dot);

                TextView tv = new TextView(ctx);
                tv.setText(body);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                tv.setLineSpacing(dp(ctx, 3), 1.0f);
                tv.setTextColor(inkColor);
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                currentCard.addView(row);
            } else {
                if (currentCard == null) {
                    currentCard = makeCard(ctx, cardColor);
                    root.addView(currentCard);
                }
                TextView meta = new TextView(ctx);
                meta.setText(line);
                meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                meta.setTextColor(subColor);
                meta.setPadding(0, dp(ctx, 2), 0, dp(ctx, 4));
                currentCard.addView(meta);
            }
        }

        scroll.addView(root);
        return scroll;
    }

    private static List<String> readLines() {
        List<String> out = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader(CHANGELOG_PATH))) {
            String l;
            while ((l = br.readLine()) != null) out.add(l);
        } catch (IOException ignored) {}
        return out;
    }

    private static LinearLayout makeCard(Context ctx, int cardColor) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(cardColor);
        bg.setCornerRadius(dp(ctx, 20));
        card.setBackground(bg);
        int p = dp(ctx, 18);
        card.setPadding(p, dp(ctx, 16), p, dp(ctx, 16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 14);
        card.setLayoutParams(lp);
        return card;
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.DIRTYTWEAKS;
    }
}
