package com.android.settings.fuelgauge;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.BatteryStats;
import android.os.BatteryStats.HistoryItem;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.WorkerThread;

import com.android.internal.os.BatteryStatsHelper;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Iterator;
import java.util.List;

/**
 * Keeps the battery drain of the last days. The system history restarts after a full charge, so
 * every level drop seen in it is copied here with its time, plus the spans that were covered.
 */
public class BatteryDailyStore {
    private static final String TAG = "BatteryDailyStore";

    /** Seven earlier days and today. */
    public static final int DAYS = 8;
    public static final int MIN_DAYS = 2;

    private static final String PREFS = "battery_daily_usage";
    private static final String KEY_DROPS = "drops";
    private static final String KEY_SPANS = "spans";
    private static final String KEY_RECORDED_UNTIL = "recorded_until";
    private static final String KEY_PLUGGED = "plugged";
    private static final String KEY_CHARGE_TIME = "charge_time";
    private static final String KEY_CHARGE_LEVEL = "charge_level";
    private static final String KEY_USER_RESET = "user_reset";

    private static final long MINUTE = 60 * 1000L;
    private static final long HOUR = 60 * MINUTE;
    private static final long KEEP = (DAYS + 1) * 24 * HOUR;
    private static final long SHORT_GAP = 5 * MINUTE;
    private static final long LONGEST_CHARGE = 14 * HOUR;
    private static final int CHARGED_LEVEL = 80;
    /** A rise this large between two records without a charger means it was charged while off. */
    private static final int CHARGED_WHILE_OFF = 5;

    /** Figures for the page, oldest day first and today last. -1 means not recorded. */
    public static class Summary {
        public final long[] dayStart = new long[DAYS];
        public final int[] allDay = new int[DAYS];
        public final int[] byNow = new int[DAYS];
        public int recordedDays;
        public int average = -1;
        public int today = -1;
        /** False if the phone has no record for part of today. */
        public boolean todayComplete;
    }

    /** Reads fresh battery stats and records them. */
    @WorkerThread
    public static void recordNow(Context context) {
        try {
            final long now = System.currentTimeMillis();
            final BatteryStatsHelper helper = new BatteryStatsHelper(context, true);
            helper.create((Bundle) null);
            record(context, helper.getStats(), now);
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot read battery stats", e);
        }
    }

    /**
     * @param snapshotTime wall time at which the stats were fetched
     */
    @WorkerThread
    public static synchronized void record(Context context, BatteryStats stats,
            long snapshotTime) {
        if (stats == null) {
            return;
        }
        final SharedPreferences prefs = prefs(context);
        final long until = Math.min(prefs.getLong(KEY_RECORDED_UNTIL, 0), snapshotTime);
        final HistoryReader reader = new HistoryReader(until, snapshotTime);
        BatteryInfo.parse(stats, reader);
        if (reader.mStart <= 0 || reader.mStart >= snapshotTime || reader.mLevel < 0) {
            return;
        }

        final long oldest = snapshotTime - KEEP;
        final List<long[]> drops = read(prefs, KEY_DROPS);
        final Iterator<long[]> it = drops.iterator();
        while (it.hasNext()) {
            final long time = it.next()[0];
            if (time < oldest || time > snapshotTime) {
                it.remove();
            }
        }
        drops.addAll(reader.mDrops);

        final boolean afterUserReset =
                Math.abs(reader.mStart - prefs.getLong(KEY_USER_RESET, 0)) < SHORT_GAP;
        final boolean afterCharge = !reader.mStartPlugged && !afterUserReset
                && reader.mStartLevel >= CHARGED_LEVEL;

        // A phone left on the charger starts a new history when it is unplugged. Nothing was
        // drained in between, so that gap counts as recorded.
        long start = reader.mStart;
        final long gap = start - until;
        if (until > 0 && gap > 0 && (gap <= SHORT_GAP || (afterCharge
                && prefs.getBoolean(KEY_PLUGGED, false) && gap < LONGEST_CHARGE))) {
            start = until;
        }
        final List<long[]> spans = new ArrayList<>();
        for (long[] span : read(prefs, KEY_SPANS)) {
            final long from = Math.max(span[0], oldest);
            final long to = Math.min(span[1], snapshotTime);
            if (from < to) {
                spans.add(new long[] {from, to});
            }
        }
        final long[] last = spans.isEmpty() ? null : spans.get(spans.size() - 1);
        if (last != null && start <= last[1]) {
            last[1] = snapshotTime;
        } else {
            spans.add(new long[] {Math.max(start, oldest), snapshotTime});
        }

        final SharedPreferences.Editor editor = prefs.edit()
                .putString(KEY_DROPS, write(drops))
                .putString(KEY_SPANS, write(spans))
                .putLong(KEY_RECORDED_UNTIL, Math.max(snapshotTime, reader.mLastTime))
                .putBoolean(KEY_PLUGGED, reader.mPlugged);
        if (reader.mChargeTime > 0) {
            editor.putLong(KEY_CHARGE_TIME, reader.mChargeTime)
                    .putInt(KEY_CHARGE_LEVEL, reader.mChargeLevel);
        } else if (afterCharge && reader.mStart > prefs.getLong(KEY_CHARGE_TIME, 0)
                && (until > 0 || reader.mStartLevel >= 99)) {
            editor.putLong(KEY_CHARGE_TIME, reader.mStart)
                    .putInt(KEY_CHARGE_LEVEL, reader.mStartLevel);
        }
        editor.apply();
    }

    /** The history that starts now does not follow a charge. */
    public static void noteUserReset(Context context) {
        prefs(context).edit().putLong(KEY_USER_RESET, System.currentTimeMillis()).apply();
    }

    /** Time at which the phone last left the charger, or 0 if it is not known. */
    public static long getLastChargeTime(Context context) {
        return prefs(context).getLong(KEY_CHARGE_TIME, 0);
    }

    public static int getLastChargeLevel(Context context) {
        return prefs(context).getInt(KEY_CHARGE_LEVEL, 0);
    }

    /** Returns null if nothing was recorded in the last minutes. */
    public static synchronized Summary getSummary(Context context, long now) {
        final SharedPreferences prefs = prefs(context);
        final long until = prefs.getLong(KEY_RECORDED_UNTIL, 0);
        if (Math.abs(now - until) > SHORT_GAP) {
            return null;
        }
        final List<long[]> drops = read(prefs, KEY_DROPS);
        final List<long[]> spans = read(prefs, KEY_SPANS);
        final Summary summary = new Summary();

        final Calendar clock = Calendar.getInstance();
        clock.setTimeInMillis(now);
        final int hour = clock.get(Calendar.HOUR_OF_DAY);
        final int minute = clock.get(Calendar.MINUTE);
        final Calendar day = (Calendar) clock.clone();
        day.set(Calendar.HOUR_OF_DAY, 0);
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
        day.add(Calendar.DATE, 1 - DAYS);

        int total = 0;
        for (int i = 0; i < DAYS - 1; i++) {
            final long start = day.getTimeInMillis();
            final Calendar sameTime = (Calendar) day.clone();
            sameTime.set(Calendar.HOUR_OF_DAY, hour);
            sameTime.set(Calendar.MINUTE, minute);
            final long then = sameTime.getTimeInMillis();
            day.add(Calendar.DATE, 1);
            final long end = day.getTimeInMillis();

            summary.dayStart[i] = start;
            if (isCovered(spans, start, end) && isCovered(spans, start, then)) {
                summary.allDay[i] = sum(drops, start, end);
                summary.byNow[i] = sum(drops, start, then);
                total += summary.byNow[i];
                summary.recordedDays++;
            } else {
                summary.allDay[i] = summary.byNow[i] = -1;
            }
        }
        if (summary.recordedDays >= MIN_DAYS) {
            summary.average = Math.round((float) total / summary.recordedDays);
        }

        final long today = day.getTimeInMillis();
        summary.dayStart[DAYS - 1] = today;
        summary.today = sum(drops, today, Long.MAX_VALUE);
        summary.allDay[DAYS - 1] = summary.byNow[DAYS - 1] = summary.today;
        summary.todayComplete = isCovered(spans, today, Math.min(now, until));
        return summary;
    }

    private static boolean isCovered(List<long[]> spans, long from, long to) {
        long missing = to - from;
        final long allowed = Math.max(missing / 10, 15 * MINUTE);
        for (long[] span : spans) {
            missing -= Math.max(0, Math.min(span[1], to) - Math.max(span[0], from));
        }
        return missing <= allowed;
    }

    private static int sum(List<long[]> drops, long from, long to) {
        int sum = 0;
        for (long[] drop : drops) {
            if (drop[0] >= from && drop[0] < to) {
                sum += drop[1];
            }
        }
        return sum;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String write(List<long[]> pairs) {
        final StringBuilder out = new StringBuilder();
        for (long[] pair : pairs) {
            out.append(pair[0]).append(':').append(pair[1]).append(',');
        }
        return out.toString();
    }

    private static List<long[]> read(SharedPreferences prefs, String key) {
        final List<long[]> pairs = new ArrayList<>();
        for (String pair : TextUtils.split(prefs.getString(key, ""), ",")) {
            final int colon = pair.indexOf(':');
            if (colon > 0) {
                try {
                    pairs.add(new long[] {Long.parseLong(pair.substring(0, colon)),
                            Long.parseLong(pair.substring(colon + 1))});
                } catch (NumberFormatException e) {
                    Log.w(TAG, "Skipping bad entry in " + key);
                }
            }
        }
        return pairs;
    }

    private static class HistoryReader implements BatteryInfo.BatteryDataParser {
        private final long mAfter;
        private final long mBefore;
        final List<long[]> mDrops = new ArrayList<>();
        long mStart;
        long mLastTime;
        int mStartLevel;
        boolean mStartPlugged;
        int mLevel = -1;
        boolean mPlugged;
        long mChargeTime;
        int mChargeLevel;
        private int mPlugInLevel = -1;
        private int mTopLevel;

        HistoryReader(long after, long before) {
            mAfter = after;
            // Allow for changes made while the stats were being fetched.
            mBefore = before + MINUTE;
        }

        @Override
        public void onParsingStarted(long startTime, long endTime) {
            mStart = startTime;
        }

        @Override
        public void onDataPoint(long offset, HistoryItem record) {
            final int level = record.batteryLevel;
            final long time = mStart + offset;
            if (level <= 0 || time > mBefore) {
                return;
            }
            final boolean plugged = (record.states & HistoryItem.STATE_BATTERY_PLUGGED_FLAG) != 0;
            if (mLevel < 0) {
                mStartLevel = level;
                mStartPlugged = plugged;
                mTopLevel = level;
            } else {
                if (level < mLevel && !(plugged && mPlugged) && time > mAfter) {
                    mDrops.add(new long[] {time, mLevel - level});
                }
                if (plugged && !mPlugged) {
                    mPlugInLevel = level;
                    mTopLevel = level;
                } else if (!plugged && mPlugged) {
                    mTopLevel = Math.max(mTopLevel, level);
                    if (mPlugInLevel < 0 || mTopLevel > mPlugInLevel || mTopLevel == 100) {
                        mChargeTime = time;
                        mChargeLevel = mTopLevel;
                    }
                } else if (!plugged && level >= mLevel + CHARGED_WHILE_OFF) {
                    mChargeTime = time;
                    mChargeLevel = level;
                }
            }
            if (plugged) {
                mTopLevel = Math.max(mTopLevel, level);
            }
            mLevel = level;
            mPlugged = plugged;
            mLastTime = time;
        }

        @Override
        public void onDataGap() {
        }

        @Override
        public void onParsingDone() {
        }
    }
}
