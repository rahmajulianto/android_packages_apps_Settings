package com.android.settings.fuelgauge;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import com.android.settings.R;

/** Bars for the last days with the average as a line. Days without a record have no bar. */
public class BatteryDailyChart extends View {
    private static final int DAYS = BatteryDailyStore.DAYS;
    private static final int MIN_PEAK = 10;

    private final Paint mAllDayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLinePaint = new Paint();
    private final Paint mLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mAveragePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint[] mBarPaints = new Paint[DAYS];
    private final float[] mAllDayTop = new float[DAYS];
    private final float[] mByNowTop = new float[DAYS];
    private final String[] mLabels = new String[DAYS];
    private final String mAverageLabel;
    private final int mLabelColor;
    private final int mTodayColor;
    private final float mDensity;
    private final float mPlotHeight;
    private final float mPlotTop;
    private float mAverageY;
    private BatteryDailyStore.Summary mSummary;

    public BatteryDailyChart(Context context, AttributeSet attrs) {
        super(context, attrs);
        final Resources res = getResources();
        mDensity = res.getDisplayMetrics().density;
        mPlotHeight = 102 * mDensity;
        mLabelColor = context.getColor(R.color.battery_page_label);
        mTodayColor = context.getColor(R.color.battery_page_today);
        mAverageLabel = context.getString(R.string.battery_daily_average);
        mAllDayPaint.setColor(context.getColor(R.color.battery_page_all_day));
        mLinePaint.setColor(context.getColor(R.color.battery_page_average_line));
        final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        mLabelPaint.setTypeface(medium);
        mLabelPaint.setTextAlign(Paint.Align.CENTER);
        mLabelPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11,
                res.getDisplayMetrics()));
        mAveragePaint.setTypeface(medium);
        mAveragePaint.setColor(mLabelColor);
        mAveragePaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14,
                res.getDisplayMetrics()));
        // Room for the average label when the line is at the very top.
        mPlotTop = mAveragePaint.getTextSize() * 0.75f + 7 * mDensity;
        for (int i = 0; i < DAYS; i++) {
            mBarPaints[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
        }
    }

    public void setSummary(BatteryDailyStore.Summary summary) {
        mSummary = summary;
        int peak = Math.max(MIN_PEAK, summary.average);
        for (int i = 0; i < DAYS; i++) {
            peak = Math.max(peak, summary.allDay[i]);
        }
        final float bottom = mPlotTop + mPlotHeight;
        final float smallest = 2 * mDensity;
        for (int i = 0; i < DAYS; i++) {
            mLabels[i] = DateFormat.format("EEEEE", summary.dayStart[i]).toString();
            if (summary.allDay[i] < 0) {
                continue;
            }
            mAllDayTop[i] = bottom - Math.max(smallest, mPlotHeight * summary.allDay[i] / peak);
            mByNowTop[i] = bottom - Math.max(smallest, mPlotHeight * summary.byNow[i] / peak);
            final boolean today = i == DAYS - 1;
            mBarPaints[i].setShader(new LinearGradient(0, mByNowTop[i], 0, bottom,
                    getContext().getColor(today ? R.color.battery_page_today_bar_top
                            : R.color.battery_page_by_now_top),
                    getContext().getColor(today ? R.color.battery_page_today_bar_bottom
                            : R.color.battery_page_by_now_bottom), Shader.TileMode.CLAMP));
        }
        mAverageY = bottom - mPlotHeight * Math.max(0, summary.average) / peak;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int height = (int) Math.ceil(mPlotTop + mPlotHeight + 7 * mDensity
                + mLabelPaint.getTextSize() * 1.1f);
        setMeasuredDimension(getDefaultSize(0, widthMeasureSpec),
                resolveSize(height, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (mSummary == null) {
            return;
        }
        final boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        final float width = getWidth();
        final float inset = 4 * mDensity;
        final float room = width - inset - 8 * mDensity - mAveragePaint.measureText(mAverageLabel);
        final float pitch = Math.min(width * 0.0865f, room / DAYS);
        final float half = Math.min(pitch * 0.29f, 14 * mDensity);
        final float radius = 4 * mDensity;
        final float bottom = mPlotTop + mPlotHeight;
        final float labelY = bottom + 7 * mDensity + mLabelPaint.getTextSize() * 0.72f;

        for (int i = 0; i < DAYS; i++) {
            final boolean today = i == DAYS - 1;
            final float fromStart = inset + pitch * (i + 0.5f);
            final float x = rtl ? width - fromStart : fromStart;
            mLabelPaint.setColor(today ? mTodayColor : mLabelColor);
            canvas.drawText(mLabels[i], x, labelY, mLabelPaint);
            if (today) {
                // The average line runs behind today's bar.
                drawAverage(canvas, rtl, width);
            }
            if (mSummary.allDay[i] < 0) {
                continue;
            }
            if (!today) {
                canvas.drawRoundRect(x - half, mAllDayTop[i], x + half, bottom, radius, radius,
                        mAllDayPaint);
            }
            canvas.drawRoundRect(x - half, mByNowTop[i], x + half, bottom, radius, radius,
                    mBarPaints[i]);
        }
    }

    private void drawAverage(Canvas canvas, boolean rtl, float width) {
        if (mSummary.average < 0) {
            return;
        }
        final float half = 1.4f * mDensity;
        canvas.drawRect(0, mAverageY - half, width, mAverageY + half, mLinePaint);
        mAveragePaint.setTextAlign(rtl ? Paint.Align.LEFT : Paint.Align.RIGHT);
        canvas.drawText(mAverageLabel, rtl ? 0 : width, mAverageY - 7 * mDensity, mAveragePaint);
    }
}
