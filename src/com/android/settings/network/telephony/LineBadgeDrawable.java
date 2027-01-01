/*
 * Copyright (C) 2019 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.settings.network.telephony;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

/** Small grey badge with the letter of a SIM. */
final class LineBadgeDrawable extends Drawable {
    private static final int GREY = 0xFF8E8E93;

    private final Paint mBox = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String mLetter;
    private final float mDensity;

    LineBadgeDrawable(Context context, String letter) {
        mLetter = letter;
        mDensity = context.getResources().getDisplayMetrics().density;
        mBox.setColor(GREY);
        mText.setColor(0xFFFFFFFF);
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
    }

    boolean shows(String letter) {
        return mLetter.equals(letter);
    }

    @Override
    public int getIntrinsicWidth() {
        return Math.round(15 * mDensity);
    }

    @Override
    public int getIntrinsicHeight() {
        return Math.round(14 * mDensity);
    }

    @Override
    public void draw(Canvas canvas) {
        final Rect b = getBounds();
        final float radius = b.height() * 0.23f;
        canvas.drawRoundRect(b.left, b.top, b.right, b.bottom, radius, radius, mBox);
        mText.setTextSize(b.height() * 0.78f);
        final float baseline = b.exactCenterY() - (mText.ascent() + mText.descent()) / 2f;
        canvas.drawText(mLetter, b.exactCenterX(), baseline, mText);
    }

    @Override
    public void setAlpha(int alpha) {
        mBox.setAlpha(alpha);
        mText.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        mBox.setColorFilter(filter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
