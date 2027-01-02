package com.android.settings.deviceinfo.storage;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;

import com.android.settings.R;

/**
 * Horizontal multi-segment storage capsule bar modeled after iOS Storage.
 * Renders real category byte proportions separated by subtle hairline dividers,
 * with the remaining free capacity centered inside the unfilled track.
 */
public class IosStorageBarView extends View {
    private final Paint mTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mSegPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGapPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFreeTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mBounds = new RectF();
    private final Path mClipPath = new Path();

    private long mTotalBytes;
    private long mUsedBytes;
    private long[] mSegments = new long[0];
    private int[] mColors = new int[0];
    private String mFreeLabel = "";
    private float mDensity;
    private float mRadius;
    private float mGapWidth;
    private float mMinSegWidth;

    public IosStorageBarView(Context context) {
        this(context, null);
    }

    public IosStorageBarView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public IosStorageBarView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        mDensity = context.getResources().getDisplayMetrics().density;
        mRadius = 6f * mDensity;
        mGapWidth = 1.5f * mDensity;
        mMinSegWidth = 3f * mDensity;

        final boolean dark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        mTrackPaint.setColor(dark ? 0xFF2C2C2E : 0xFFF2F2F7);
        mGapPaint.setColor(context.getColor(R.color.md3_card_bg));

        mFreeTextPaint.setColor(context.getColor(R.color.md3_text_primary));
        mFreeTextPaint.setTextSize(12f * context.getResources().getDisplayMetrics().scaledDensity);
        mFreeTextPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mFreeTextPaint.setTextAlign(Paint.Align.CENTER);
    }

    public void setStorageData(long totalBytes, long usedBytes, String freeLabel,
            long[] segmentBytes, int[] segmentColors) {
        mTotalBytes = Math.max(0L, totalBytes);
        mUsedBytes = Math.max(0L, usedBytes);
        mFreeLabel = freeLabel != null ? freeLabel : "";
        if (segmentBytes != null && segmentColors != null
                && segmentBytes.length == segmentColors.length) {
            mSegments = segmentBytes.clone();
            mColors = segmentColors.clone();
        } else {
            mSegments = new long[0];
            mColors = new int[0];
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        final float w = getWidth();
        final float h = getHeight();
        if (w <= 0f || h <= 0f) return;

        mBounds.set(0f, 0f, w, h);
        mClipPath.rewind();
        mClipPath.addRoundRect(mBounds, mRadius, mRadius, Path.Direction.CW);

        final int save = canvas.save();
        canvas.clipPath(mClipPath);
        canvas.drawRect(mBounds, mTrackPaint);

        float x = 0f;
        if (mTotalBytes > 0L) {
            long sumSeg = 0L;
            int nonZero = 0;
            for (long b : mSegments) {
                if (b > 0L) {
                    sumSeg += b;
                    nonZero++;
                }
            }
            if (nonZero > 0) {
                final float totalUsedFrac = Math.min(1f,
                        Math.max((float) mUsedBytes / (float) mTotalBytes,
                                (float) sumSeg / (float) mTotalBytes));
                final float targetUsedW = totalUsedFrac * w;
                final float totalGaps = (nonZero - 1) * mGapWidth;
                final float availSegW = Math.max(0f, targetUsedW - totalGaps);

                float[] widths = new float[mSegments.length];
                float rawSum = 0f;
                for (int i = 0; i < mSegments.length; i++) {
                    if (mSegments[i] > 0L) {
                        float sw = (float) mSegments[i] / (float) sumSeg * availSegW;
                        widths[i] = Math.max(mMinSegWidth, sw);
                        rawSum += widths[i];
                    }
                }
                final float scale = (rawSum > availSegW && rawSum > 0f)
                        ? (availSegW / rawSum) : 1f;

                boolean drewAny = false;
                for (int i = 0; i < mSegments.length; i++) {
                    if (widths[i] <= 0f) continue;
                    if (drewAny) {
                        canvas.drawRect(x, 0f, x + mGapWidth, h, mGapPaint);
                        x += mGapWidth;
                    }
                    final float segW = widths[i] * scale;
                    mSegPaint.setColor(mColors[i]);
                    canvas.drawRect(x, 0f, x + segW, h, mSegPaint);
                    x += segW;
                    drewAny = true;
                }
            } else if (mUsedBytes > 0L) {
                final float usedW = Math.min(w, (float) mUsedBytes / (float) mTotalBytes * w);
                final boolean dark = (getContext().getResources().getConfiguration().uiMode
                        & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
                mSegPaint.setColor(dark ? 0xFF636366 : 0xFFAEAEB2);
                canvas.drawRect(0f, 0f, usedW, h, mSegPaint);
                x = usedW;
            }
        }

        if (!TextUtils.isEmpty(mFreeLabel)) {
            final float freeW = w - x;
            final float textW = mFreeTextPaint.measureText(mFreeLabel);
            if (freeW >= textW + 12f * mDensity) {
                final Paint.FontMetrics fm = mFreeTextPaint.getFontMetrics();
                final float baseline = (h - fm.ascent - fm.descent) * 0.5f;
                canvas.drawText(mFreeLabel, x + freeW * 0.5f, baseline, mFreeTextPaint);
            }
        }

        canvas.restoreToCount(save);
    }
}
