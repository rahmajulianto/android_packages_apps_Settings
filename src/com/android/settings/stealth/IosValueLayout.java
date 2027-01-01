package com.android.settings.stealth;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** Title at the start and value at the end, or the value below when both do not fit. */
public class IosValueLayout extends ViewGroup {
    private final int mGap, mStackGap;
    private TextView mTitle, mValue;
    private boolean mStacked;

    public IosValueLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        final float density = getResources().getDisplayMetrics().density;
        mGap = Math.round(12 * density);
        mStackGap = Math.round(4 * density);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        mTitle = findViewById(android.R.id.title);
        mValue = findViewById(android.R.id.summary);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        final boolean bounded = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED;
        final int padding = getPaddingLeft() + getPaddingRight();
        final int room = bounded ? Math.max(0, MeasureSpec.getSize(widthSpec) - padding)
                : Integer.MAX_VALUE;
        final int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        final boolean hasTitle = mTitle.getVisibility() != GONE;
        final boolean hasValue = mValue.getVisibility() != GONE;
        int titleWidth = 0, valueWidth = 0;
        if (hasTitle) {
            mTitle.measure(free, free);
            titleWidth = mTitle.getMeasuredWidth();
        }
        if (hasValue) {
            mValue.measure(free, free);
            valueWidth = mValue.getMeasuredWidth();
        }
        final int gap = hasTitle && hasValue ? mGap : 0;
        mStacked = hasTitle && hasValue && (mValue.getLineCount() > 1
                || (long) titleWidth + gap + valueWidth > room);
        titleWidth = Math.min(titleWidth, room);
        valueWidth = Math.min(valueWidth, room);
        if (hasTitle) {
            mTitle.measure(MeasureSpec.makeMeasureSpec(titleWidth, MeasureSpec.EXACTLY), free);
        }
        if (hasValue) {
            mValue.measure(MeasureSpec.makeMeasureSpec(valueWidth, MeasureSpec.EXACTLY), free);
        }
        final int titleHeight = hasTitle ? mTitle.getMeasuredHeight() : 0;
        final int valueHeight = hasValue ? mValue.getMeasuredHeight() : 0;
        final int width = padding + (mStacked ? Math.max(titleWidth, valueWidth)
                : titleWidth + gap + valueWidth);
        final int height = getPaddingTop() + getPaddingBottom() + (mStacked
                ? titleHeight + mStackGap + valueHeight : Math.max(titleHeight, valueHeight));
        setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(height, heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        final int top = getPaddingTop();
        final int room = b - t - top - getPaddingBottom();
        if (mStacked) {
            place(mTitle, true, top);
            place(mValue, true, top + mTitle.getMeasuredHeight() + mStackGap);
            return;
        }
        if (mTitle.getVisibility() != GONE) {
            place(mTitle, true, top + (room - mTitle.getMeasuredHeight()) / 2);
        }
        if (mValue.getVisibility() != GONE) {
            place(mValue, false, top + (room - mValue.getMeasuredHeight()) / 2);
        }
    }

    private void place(View child, boolean start, int top) {
        final boolean left = start != (getLayoutDirection() == LAYOUT_DIRECTION_RTL);
        final int x = left ? getPaddingLeft()
                : getWidth() - getPaddingRight() - child.getMeasuredWidth();
        child.layout(x, top, x + child.getMeasuredWidth(), top + child.getMeasuredHeight());
    }

    @Override
    public boolean shouldDelayChildPressedState() {
        return false;
    }
}
