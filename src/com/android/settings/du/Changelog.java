package com.android.settings.du;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemProperties;
import android.system.Os;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.Gravity;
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
 * Displays a structured Build Information card at the top followed by release notes
 * parsed from /system/etc/Changelog.txt with Light/Dark surface parity.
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
        root.setPadding(padH, dp(ctx, 14), padH, dp(ctx, 32));

        addBuildInfoSection(ctx, root, cardColor, inkColor, subColor, lineColor);

        TextView notesHeader = makeSectionLabel(ctx, ctx.getString(R.string.maintainer_links_header), subColor);
        LinearLayout.LayoutParams nhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nhLp.topMargin = dp(ctx, 8);
        root.addView(notesHeader, nhLp);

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
                View sep = new View(ctx);
                sep.setBackgroundColor(lineColor);
                LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 0.9f)));
                sepLp.topMargin = dp(ctx, 10);
                sepLp.bottomMargin = dp(ctx, 10);
                if (currentCard.getChildCount() > 0) {
                    currentCard.addView(sep, sepLp);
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

    private static void addBuildInfoSection(Context ctx, LinearLayout root, int cardColor,
            int inkColor, int subColor, int lineColor) {
        root.addView(makeSectionLabel(ctx, ctx.getString(R.string.maintainer_build_header), subColor));

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(cardColor);
        bg.setCornerRadius(dp(ctx, 24));
        card.setBackground(bg);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = dp(ctx, 14);
        card.setLayoutParams(cardLp);

        String buildType = SystemProperties.get("ro.nad.build.type", "UNOFFICIAL");
        if (TextUtils.isEmpty(buildType)) {
            buildType = "UNOFFICIAL";
        }
        String[][] specs = new String[][] {
                {ctx.getString(R.string.maintainer_edition),
                        ctx.getString(R.string.maintainer_edition_value)},
                {ctx.getString(R.string.maintainer_build_status), buildType + " \u00B7 EOL"},
                {ctx.getString(R.string.maintainer_device),
                        ctx.getString(R.string.maintainer_device_value)},
                {ctx.getString(R.string.maintainer_release),
                        ctx.getString(R.string.maintainer_release_value)},
                {ctx.getString(R.string.maintainer_security_patch), Build.VERSION.SECURITY_PATCH},
                {ctx.getString(R.string.maintainer_kernel), Os.uname().release},
                {ctx.getString(R.string.maintainer_signature), Build.TYPE + " / release-keys"},
        };

        final int sepH = Math.max(1, dp(ctx, 0.9f));
        final int padH = dp(ctx, 16);
        final int padV = dp(ctx, 13);
        int added = 0;
        for (String[] pair : specs) {
            if (TextUtils.isEmpty(pair[1])) continue;
            if (added > 0) {
                View sep = new View(ctx);
                sep.setBackgroundColor(lineColor);
                LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, sepH);
                sepLp.setMarginStart(padH);
                sepLp.setMarginEnd(padH);
                card.addView(sep, sepLp);
            }
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(ctx, 48));
            row.setPadding(padH, padV, padH, padV);

            TextView label = new TextView(ctx);
            label.setText(pair[0]);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
            label.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            label.setTextColor(inkColor);
            label.setSingleLine(true);
            row.addView(label, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView value = new TextView(ctx);
            value.setText(pair[1]);
            value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
            value.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            value.setTextColor(subColor);
            value.setGravity(Gravity.END);
            value.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_END);
            value.setSingleLine(true);
            value.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams valLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            valLp.setMarginStart(dp(ctx, 12));
            row.addView(value, valLp);

            card.addView(row);
            added++;
        }
        root.addView(card);
    }

    private static TextView makeSectionLabel(Context ctx, String text, int subColor) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setTextColor(subColor);
        tv.setPaddingRelative(dp(ctx, 16), dp(ctx, 2), dp(ctx, 16), dp(ctx, 8));
        tv.setAccessibilityHeading(true);
        return tv;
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
