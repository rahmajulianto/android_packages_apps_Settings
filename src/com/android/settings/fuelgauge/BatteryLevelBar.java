package com.android.settings.fuelgauge;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import com.android.settings.R;

/** Thin rounded bar that shows the battery level. */
public class BatteryLevelBar extends View {
    private static final int LOW_LEVEL = 20;

    private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mShape = new Path();
    private int mLevel;
    private boolean mPowerSave;

    public BatteryLevelBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        mTrack.setColor(context.getColor(R.color.battery_page_track));
    }

    public void setLevel(int level, boolean powerSave) {
        if (level == mLevel && powerSave == mPowerSave) {
            return;
        }
        mLevel = level;
        mPowerSave = powerSave;
        updateFill();
        invalidate();
    }

    private void updateFill() {
        int start = R.color.battery_page_level_start;
        int end = R.color.battery_page_level_end;
        if (mPowerSave) {
            start = end = R.color.battery_page_level_saver;
        } else if (mLevel <= LOW_LEVEL) {
            start = end = R.color.battery_page_level_low;
        }
        final boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        final int width = Math.max(1, getWidth());
        mFill.setShader(new LinearGradient(rtl ? width : 0, 0, rtl ? 0 : width, 0,
                getContext().getColor(start), getContext().getColor(end), Shader.TileMode.CLAMP));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        mShape.reset();
        mShape.addRoundRect(0, 0, w, h, h / 2f, h / 2f, Path.Direction.CW);
        updateFill();
    }

    @Override
    public void onRtlPropertiesChanged(int layoutDirection) {
        super.onRtlPropertiesChanged(layoutDirection);
        // The View constructor calls this before the fields above exist.
        if (mFill != null) updateFill();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final int width = getWidth();
        final int height = getHeight();
        canvas.drawPath(mShape, mTrack);
        if (mLevel <= 0) {
            return;
        }
        final float length = Math.max(height, width * mLevel / 100f);
        final float left = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? width - length : 0;
        canvas.drawRoundRect(left, 0, left + length, height, height / 2f, height / 2f, mFill);
    }
}
