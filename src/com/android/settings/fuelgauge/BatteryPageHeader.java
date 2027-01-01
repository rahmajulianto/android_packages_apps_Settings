package com.android.settings.fuelgauge;

import android.content.Context;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.View;
import android.widget.TextView;

import com.android.settings.R;
import com.android.settings.Utils;
import com.android.settingslib.widget.LayoutPreference;

import java.util.Date;

/** Fills the level card and the daily usage card at the top of the battery page. */
class BatteryPageHeader {
    /** Differences up to this many percent points count as similar. */
    private static final int SIMILAR = 5;

    private BatteryPageHeader() {
    }

    /** The percentage with a smaller percent sign. */
    static CharSequence percentText(int percent, float signSize) {
        final SpannableString text = new SpannableString(Utils.formatPercentage(percent));
        for (int i = 0; i < text.length(); i++) {
            if (!Character.isDigit(text.charAt(i))) {
                text.setSpan(new RelativeSizeSpan(signSize), i, i + 1,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return text;
    }

    static void bindLastCharge(LayoutPreference header, boolean plugged, int level) {
        final TextView view = header.findViewById(R.id.battery_last_charge);
        final Context context = view.getContext();
        final long now = System.currentTimeMillis();
        final long time = plugged ? now : BatteryDailyStore.getLastChargeTime(context);
        if (time <= 0 || time > now) {
            view.setVisibility(View.GONE);
            return;
        }
        final CharSequence when = plugged
                ? context.getString(R.string.battery_last_charge_now)
                : DateUtils.getRelativeDateTimeString(context, time, DateUtils.MINUTE_IN_MILLIS,
                        2 * DateUtils.DAY_IN_MILLIS, DateUtils.FORMAT_ABBREV_ALL);
        final SpannableString grey = new SpannableString(when);
        grey.setSpan(new ForegroundColorSpan(context.getColor(R.color.battery_page_label)),
                0, grey.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        view.setText(TextUtils.expandTemplate(context.getText(R.string.battery_last_charge),
                Utils.formatPercentage(
                        plugged ? level : BatteryDailyStore.getLastChargeLevel(context)), grey));
        view.setVisibility(View.VISIBLE);
    }

    static void bindDailyUsage(LayoutPreference header) {
        final BatteryDailyChart chart = header.findViewById(R.id.battery_daily_chart);
        final Context context = chart.getContext();
        final long now = System.currentTimeMillis();
        final BatteryDailyStore.Summary summary = BatteryDailyStore.getSummary(context, now);
        if (summary == null) {
            return;
        }
        final String time = DateFormat.getTimeFormat(context).format(new Date(now));
        final boolean hasAverage = summary.average >= 0;

        final TextView sentence = header.findViewById(R.id.battery_daily_sentence);
        sentence.setText(getSentence(context, summary, time));
        final TextView today = header.findViewById(R.id.battery_daily_today);
        today.setText(percentText(summary.today, 0.65f));
        header.findViewById(R.id.battery_daily_average_group).setVisibility(
                hasAverage ? View.VISIBLE : View.GONE);
        if (hasAverage) {
            final TextView average = header.findViewById(R.id.battery_daily_average);
            average.setText(percentText(summary.average, 0.65f));
        }

        chart.setSummary(summary);
        chart.setContentDescription(describe(context, summary, time));
        header.findViewById(R.id.battery_daily_legend).setVisibility(
                summary.recordedDays > 0 ? View.VISIBLE : View.GONE);
        final TextView byNow = header.findViewById(R.id.battery_daily_legend_by_now);
        byNow.setText(context.getString(R.string.battery_daily_legend_by_time, time));
    }

    private static String getSentence(Context context, BatteryDailyStore.Summary summary,
            String time) {
        if (summary.average < 0) {
            final String collecting = context.getString(R.string.battery_daily_collecting,
                    summary.recordedDays, BatteryDailyStore.MIN_DAYS);
            return summary.todayComplete ? collecting
                    : collecting + " " + context.getString(R.string.battery_daily_partial);
        }
        if (!summary.todayComplete) {
            return context.getString(R.string.battery_daily_partial);
        }
        final int difference = summary.today - summary.average;
        final int text = difference > SIMILAR ? R.string.battery_daily_more
                : difference < -SIMILAR ? R.string.battery_daily_less
                : R.string.battery_daily_similar;
        return context.getString(text, time);
    }

    private static String describe(Context context, BatteryDailyStore.Summary summary,
            String time) {
        final StringBuilder text = new StringBuilder();
        for (int i = 0; i < BatteryDailyStore.DAYS; i++) {
            final String day = DateUtils.formatDateTime(context, summary.dayStart[i],
                    DateUtils.FORMAT_SHOW_WEEKDAY);
            if (text.length() > 0) {
                text.append(". ");
            }
            if (i == BatteryDailyStore.DAYS - 1) {
                text.append(context.getString(R.string.battery_daily_today)).append(' ')
                        .append(Utils.formatPercentage(summary.today));
            } else if (summary.allDay[i] < 0) {
                text.append(context.getString(R.string.battery_daily_day_missing, day));
            } else {
                text.append(context.getString(R.string.battery_daily_day_recorded, day,
                        Utils.formatPercentage(summary.allDay[i]),
                        Utils.formatPercentage(summary.byNow[i]), time));
            }
        }
        return text.toString();
    }
}
