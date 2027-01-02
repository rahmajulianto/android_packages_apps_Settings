package com.android.settings.du;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Card-based Release Changelog viewer for Nusantara Project EOL (Unofficial).
 * Supports both Markdown (# / ## / ### / inline `code` / **bold**) and legacy
 * bracketed ([Nusantara ...] / [Section]) release notes with Light/Dark surface parity.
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
        final int bgColor = ctx.getColor(R.color.md3_surface_bg);
        final int cardColor = ctx.getColor(R.color.md3_card_bg);
        final int inkColor = ctx.getColor(R.color.md3_text_primary);
        final int subColor = ctx.getColor(R.color.md3_text_secondary);
        final int accentColor = dark ? 0xFF0A84FF : 0xFF007AFF;
        final int lineColor = ctx.getColor(R.color.md3_card_stroke);
        final int codeBgColor = dark ? 0xFF2C2C2E : 0xFFF2F2F7;
        final int codeFgColor = dark ? 0xFF64D2FF : 0xFF0055B3;

        ScrollView scroll = new ScrollView(ctx);
        scroll.setBackgroundColor(bgColor);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        int padH = dp(ctx, 16);
        root.setPadding(padH, dp(ctx, 12), padH, dp(ctx, 32));

        List<String> lines = readLines();
        if (lines.isEmpty()) {
            LinearLayout errCard = makeCard(ctx, cardColor);
            TextView t = new TextView(ctx);
            t.setText("Changelog Unavailable");
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            t.setTextColor(inkColor);
            errCard.addView(t);

            TextView s = new TextView(ctx);
            s.setText("Could not read /system/etc/Changelog.txt on this build.");
            s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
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

            if (line.startsWith("# ") || (line.startsWith("[Nusantara ") && line.endsWith("]"))) {
                String titleText = line.startsWith("# ")
                        ? line.substring(2).trim()
                        : line.substring(1, line.length() - 1).trim();
                currentCard = makeCard(ctx, cardColor);
                TextView verTitle = new TextView(ctx);
                verTitle.setText(formatInline(titleText, codeBgColor, codeFgColor));
                verTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
                verTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                verTitle.setTextColor(inkColor);
                verTitle.setPadding(0, 0, 0, dp(ctx, 4));
                currentCard.addView(verTitle);
                root.addView(currentCard);
            } else if (line.startsWith("## ") || line.startsWith("### ")
                    || (line.startsWith("[") && line.endsWith("]"))) {
                if (currentCard == null) {
                    currentCard = makeCard(ctx, cardColor);
                    root.addView(currentCard);
                }
                String secText;
                if (line.startsWith("### ")) {
                    secText = line.substring(4).trim();
                } else if (line.startsWith("## ")) {
                    secText = line.substring(3).trim();
                } else {
                    secText = line.substring(1, line.length() - 1).trim();
                }
                if (currentCard.getChildCount() > 0) {
                    View div = new View(ctx);
                    div.setBackgroundColor(lineColor);
                    LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 0.8f)));
                    dlp.topMargin = dp(ctx, 12);
                    dlp.bottomMargin = dp(ctx, 10);
                    div.setLayoutParams(dlp);
                    currentCard.addView(div);
                }

                TextView sec = new TextView(ctx);
                sec.setText(formatInline(secText, codeBgColor, codeFgColor));
                sec.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                sec.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                sec.setTextColor(accentColor);
                sec.setPadding(0, 0, 0, dp(ctx, 6));
                currentCard.addView(sec);
            } else if (line.startsWith("- ") || line.startsWith("* ")) {
                if (currentCard == null) {
                    currentCard = makeCard(ctx, cardColor);
                    root.addView(currentCard);
                }
                String body = line.substring(2).trim();
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(0, dp(ctx, 3), 0, dp(ctx, 5));

                TextView dot = new TextView(ctx);
                dot.setText("\u2022");
                dot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                dot.setTextColor(accentColor);
                dot.setPadding(0, 0, dp(ctx, 8), 0);
                row.addView(dot);

                TextView tv = new TextView(ctx);
                tv.setText(formatInline(body, codeBgColor, codeFgColor));
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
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
                meta.setText(formatInline(line, codeBgColor, codeFgColor));
                meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                meta.setLineSpacing(dp(ctx, 2), 1.0f);
                meta.setTextColor(subColor);
                meta.setPadding(0, dp(ctx, 2), 0, dp(ctx, 4));
                currentCard.addView(meta);
            }
        }

        scroll.addView(root);
        return scroll;
    }

    private static CharSequence formatInline(String text, int codeBg, int codeFg) {
        if (text.indexOf('`') < 0 && !text.contains("**")) {
            return text;
        }
        SpannableStringBuilder out = new SpannableStringBuilder();
        final int len = text.length();
        int i = 0;
        while (i < len) {
            char c = text.charAt(i);
            if (c == '`') {
                int end = text.indexOf('`', i + 1);
                if (end > i + 1) {
                    int start = out.length();
                    out.append(text, i + 1, end);
                    int stop = out.length();
                    out.setSpan(new TypefaceSpan("monospace"), start, stop, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new BackgroundColorSpan(codeBg), start, stop, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new ForegroundColorSpan(codeFg), start, stop, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 1;
                    continue;
                }
            } else if (c == '*' && i + 1 < len && text.charAt(i + 1) == '*') {
                int end = text.indexOf("**", i + 2);
                if (end > i + 2) {
                    int start = out.length();
                    out.append(text, i + 2, end);
                    out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 2;
                    continue;
                }
            }
            out.append(c);
            i++;
        }
        return out;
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
        bg.setCornerRadius(dp(ctx, 24));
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
