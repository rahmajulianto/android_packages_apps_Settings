package com.android.settings.stealth;

import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.CrossWindowBlurListeners;
import android.view.SurfaceControl;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewRootImpl;
import android.view.animation.DecelerateInterpolator;
import android.widget.AbsSeekBar;
import android.widget.Button;
import android.widget.LinearLayout;

import androidx.core.graphics.ColorUtils;

import com.android.settings.R;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;

/**
 * Drawables that give the stock widgets the iOS 26 glass look. The themes name them in XML, so
 * every switch, slider and dialog gets them where it is inflated and keeps its own behaviour.
 * The press and rim treatment follows Liquid-Glass-Android, MIT, (c) 2025-2026 pandadog.
 */
public final class GlassControls {
    private GlassControls() {}

    private abstract static class Glass extends Drawable {
        final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF mRect = new RectF();
        float mDensity = 1f;
        int mAlpha = 255;

        @Override
        public void inflate(Resources r, XmlPullParser parser, AttributeSet attrs,
                Resources.Theme theme) throws XmlPullParserException, IOException {
            super.inflate(r, parser, attrs, theme);
            mDensity = r.getDisplayMetrics().density;
            load(r);
        }

        void load(Resources r) {}

        int px(float dp) {
            return Math.round(dp * mDensity);
        }

        View host() {
            Callback c = getCallback();
            while (c instanceof Drawable) c = ((Drawable) c).getCallback();
            return c instanceof View ? (View) c : null;
        }

        /** False while a view is being bound or restored, when a change must not animate. */
        boolean canAnimate() {
            // Not isShown(): RecyclerView rebinds a tapped row while the row has no parent.
            View v = host();
            return v != null && v.isLaidOut() && v.getWindowVisibility() == View.VISIBLE;
        }

        void fill(Canvas canvas, int color, float alpha, float radius) {
            int a = Math.round(Color.alpha(color) * alpha * mAlpha / 255f);
            if (a <= 0) return;
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(ColorUtils.setAlphaComponent(color, a));
            canvas.drawRoundRect(mRect, radius, radius, mPaint);
        }

        @Override public void setAlpha(int alpha) {
            if (alpha == mAlpha) return;
            mAlpha = alpha;
            invalidateSelf();
        }

        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    static boolean has(int[] state, int attr) {
        for (int s : state) {
            if (s == attr) return true;
        }
        return false;
    }

    /** White pill that widens and clears into glass while pressed, then springs back. */
    private abstract static class Thumb extends Glass {
        private final float mHalfW, mHalfH, mGrowW, mGrowH;
        private ValueAnimator mAnimator;
        private boolean mPressed, mChecked, mEnabled = true, mSolid;
        private long mToggledAt;
        private float mPress;

        Thumb(float halfW, float halfH, float growW, float growH) {
            mHalfW = halfW;
            mHalfH = halfH;
            mGrowW = growW;
            mGrowH = growH;
        }

        @Override public boolean isStateful() { return true; }

        @Override protected boolean onStateChange(int[] state) {
            boolean enabled = has(state, android.R.attr.state_enabled);
            boolean checked = has(state, android.R.attr.state_checked);
            boolean pressed = enabled && has(state, android.R.attr.state_pressed);
            boolean toggled = checked != mChecked, released = mPressed && !pressed;
            boolean pushed = pressed && !mPressed, changed = enabled != mEnabled;
            mEnabled = enabled;
            mChecked = checked;
            mPressed = pressed;
            if (!toggled && !released && !pushed) return changed;
            if (!canAnimate()) {
                jumpToCurrentState();
                return true;
            }
            long now = SystemClock.uptimeMillis();
            if (toggled) mToggledAt = now;
            if (pushed) {
                mSolid = Settings.Secure.getInt(host().getContext().getContentResolver(),
                        Settings.Secure.ACCESSIBILITY_HIGH_TEXT_CONTRAST_ENABLED, 0) != 0;
            }
            if (pressed) {
                if (pushed) run(160, mPress, 1f);
            } else if (now - mToggledAt < 300) {
                // A tap is shorter than the slide, so stay glass until the thumb arrives.
                run(480, mPress, 1f, 1f, -0.1f, 0f);
            } else {
                run(360, mPress, -0.1f, 0f);
            }
            return true;
        }

        private void run(long duration, float... values) {
            if (mAnimator != null) mAnimator.cancel();
            mAnimator = ValueAnimator.ofFloat(values);
            mAnimator.setDuration(duration);
            mAnimator.setInterpolator(new DecelerateInterpolator());
            mAnimator.addUpdateListener(a -> {
                mPress = (float) a.getAnimatedValue();
                invalidateSelf();
            });
            mAnimator.start();
        }

        @Override public void jumpToCurrentState() {
            if (mAnimator != null) mAnimator.cancel();
            mAnimator = null;
            mPress = mPressed ? 1f : 0f;
            invalidateSelf();
        }

        /** Moves the pill so that it stays inside a view that has no room at its ends. */
        float shift(float centre, float halfWidth) {
            return 0f;
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            float halfW = (mHalfW + mGrowW * mPress) * mDensity;
            float halfH = (mHalfH + mGrowH * mPress) * mDensity;
            float cx = b.exactCenterX(), cy = b.exactCenterY();
            cx += shift(cx, halfW);
            float glass = mSolid ? 0f : Math.max(0f, Math.min(1f, mPress));
            float shown = mEnabled ? 1f : 0.7f;
            mRect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH);
            mRect.offset(0f, mDensity);
            fill(canvas, 0x2E000000, shown * (1f - glass), halfH);
            mRect.offset(0f, -mDensity);
            fill(canvas, Color.WHITE, shown * (1f - 0.72f * glass), halfH);
            stroke(canvas, 0x40000000, 0.25f + 0.75f * glass, 0.8f, 0.4f, halfH);
            stroke(canvas, 0xF2FFFFFF, glass, 1.4f, 1.5f, halfH);
        }

        private void stroke(Canvas canvas, int color, float alpha, float width, float inset,
                float radius) {
            int a = Math.round(Color.alpha(color) * alpha * mAlpha / 255f);
            if (a <= 0) return;
            float in = inset * mDensity;
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(width * mDensity);
            mPaint.setColor(ColorUtils.setAlphaComponent(color, a));
            canvas.drawRoundRect(mRect.left + in, mRect.top + in, mRect.right - in,
                    mRect.bottom - in, radius - in, radius - in, mPaint);
        }
    }

    /**
     * Switch moves the thumb by exactly its intrinsic width, so that width is the travel of the
     * pill and the pill itself is drawn wider, into the padding that SwitchTrack reserves.
     */
    public static final class SwitchThumb extends Thumb {
        public SwitchThumb() { super(19.5f, 12f, 5.5f, 5f); }
        @Override public int getIntrinsicWidth() { return px(21f); }
        @Override public int getIntrinsicHeight() { return px(40f); }
    }

    public static final class SliderThumb extends Thumb {
        public SliderThumb() { super(17f, 11f, 5f, 4f); }
        @Override public int getIntrinsicWidth() { return px(34f); }
        @Override public int getIntrinsicHeight() { return px(30f); }

        @Override float shift(float centre, float halfWidth) {
            View v = host();
            if (!(v instanceof AbsSeekBar) || v.getWidth() <= 2 * halfWidth) return 0f;
            float at = centre + v.getPaddingLeft() - ((AbsSeekBar) v).getThumbOffset();
            float to = Math.max(halfWidth, Math.min(v.getWidth() - halfWidth, at));
            return to - at;
        }
    }

    public static final class SwitchTrack extends Glass {
        private int mOffColor, mOnColor;
        private boolean mChecked, mEnabled = true;
        private ValueAnimator mAnimator;
        private float mOn;

        public SwitchTrack() {}

        @Override void load(Resources r) {
            mOffColor = r.getColor(R.color.glass_track, null);
            mOnColor = r.getColor(R.color.glass_switch_on, null);
        }

        @Override public int getIntrinsicWidth() { return px(76f); }
        @Override public int getIntrinsicHeight() { return px(40f); }

        @Override public boolean getPadding(Rect padding) {
            padding.set(px(17f), 0, px(17f), 0);
            return true;
        }

        @Override public boolean isStateful() { return true; }

        @Override protected boolean onStateChange(int[] state) {
            boolean enabled = has(state, android.R.attr.state_enabled);
            boolean checked = has(state, android.R.attr.state_checked);
            boolean changed = enabled != mEnabled;
            mEnabled = enabled;
            if (checked == mChecked) return changed;
            mChecked = checked;
            if (!canAnimate()) {
                jumpToCurrentState();
                return true;
            }
            if (mAnimator != null) mAnimator.cancel();
            mAnimator = ValueAnimator.ofFloat(mOn, checked ? 1f : 0f);
            mAnimator.setDuration(250);
            mAnimator.addUpdateListener(a -> {
                mOn = (float) a.getAnimatedValue();
                invalidateSelf();
            });
            mAnimator.start();
            return true;
        }

        @Override public void jumpToCurrentState() {
            if (mAnimator != null) mAnimator.cancel();
            mAnimator = null;
            mOn = mChecked ? 1f : 0f;
            invalidateSelf();
        }

        @Override public void draw(Canvas canvas) {
            mRect.set(getBounds());
            mRect.inset(6f * mDensity, 6f * mDensity);
            fill(canvas, ColorUtils.blendARGB(mOffColor, mOnColor, mOn), mEnabled ? 1f : 0.45f,
                    mRect.height() / 2f);
        }
    }

    /** Window background of a dialog: a card over a blurred backdrop, or solid without blur. */
    public static final class DialogCard extends Glass {
        private final Paint mRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect mCard = new Rect();
        private int mGlassColor, mSolidColor, mRimLit, mRimWeak;

        public DialogCard() {}

        @Override void load(Resources r) {
            mGlassColor = r.getColor(R.color.glass_dialog, null);
            mSolidColor = r.getColor(R.color.glass_dialog_solid, null);
            mRimLit = r.getColor(R.color.glass_rim_lit, null);
            mRimWeak = r.getColor(R.color.glass_rim_weak, null);
            mRim.setStyle(Paint.Style.STROKE);
            mRim.setStrokeWidth(Math.max(1f, 0.8f * mDensity));
            // Start hidden, so that the view reports the first time the window is shown.
            super.setVisible(false, false);
        }

        @Override public boolean getPadding(Rect padding) {
            int inset = px(16f);
            padding.set(inset, inset, inset, inset);
            return true;
        }

        @Override public void getOutline(Outline outline) {
            outline.setRoundRect(mCard, px(28f));
            outline.setAlpha(0f);
        }

        @Override protected void onBoundsChange(Rect b) {
            mCard.set(b);
            mCard.inset(px(16f), px(16f));
            mRim.setShader(new LinearGradient(mCard.left, mCard.top, mCard.right, mCard.bottom,
                    new int[] {mRimLit, mRimWeak, mRimWeak, mRimLit},
                    new float[] {0f, 0.3f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        }

        @Override public boolean setVisible(boolean visible, boolean restart) {
            boolean changed = super.setVisible(visible, restart);
            if (changed && visible) fillButtonRow(host());
            return changed;
        }

        @Override public void draw(Canvas canvas) {
            // Activities that only host a dialog have an empty window of their own.
            if (mCard.width() < px(56f) || mCard.height() < px(56f)) return;
            boolean glass = canvas.isHardwareAccelerated() && blurBehind();
            mRect.set(mCard);
            float radius = px(28f);
            fill(canvas, glass ? mGlassColor : mSolidColor, 1f, radius);
            mRect.inset(mRim.getStrokeWidth() / 2f, mRim.getStrokeWidth() / 2f);
            canvas.drawRoundRect(mRect, radius, radius, mRim);
        }

        private boolean blurBehind() {
            try {
                View v = host();
                ViewRootImpl root = v == null ? null : v.getViewRootImpl();
                SurfaceControl sc = root == null ? null : root.getSurfaceControl();
                if (sc == null || !sc.isValid()
                        || !CrossWindowBlurListeners.CROSS_WINDOW_BLUR_SUPPORTED
                        || !ActivityManager.isHighEndGfx()
                        || !CrossWindowBlurListeners.getInstance().isCrossWindowBlurEnabled()
                        || Settings.Secure.getInt(v.getContext().getContentResolver(),
                        Settings.Secure.ACCESSIBILITY_HIGH_TEXT_CONTRAST_ENABLED, 0) != 0) {
                    return false;
                }
                // Sent on every draw, because a stopped window comes back with a new surface.
                // The surface is larger than the window by the room for its shadow.
                Rect in = root.mWindowAttributes.surfaceInsets;
                float r = px(28f);
                SurfaceControl.Transaction t = new SurfaceControl.Transaction();
                t.setBlurRegions(sc, new float[][] {{px(18f), 1f,
                        mCard.left + in.left, mCard.top + in.top,
                        mCard.right + in.left, mCard.bottom + in.top, r, r, r, r}});
                t.apply();
                t.close();
                return true;
            } catch (RuntimeException | LinkageError unsupported) {
                return false;
            }
        }

        /** Lets the buttons share the row. They still stack when their labels do not fit. */
        private static void fillButtonRow(View decor) {
            View button = decor == null ? null : decor.findViewById(android.R.id.button1);
            ViewParent parent = button == null ? null : button.getParent();
            if (!(parent instanceof com.android.internal.widget.ButtonBarLayout)
                    && !(parent instanceof androidx.appcompat.widget.ButtonBarLayout)) {
                return;
            }
            ViewGroup row = (ViewGroup) parent;
            for (int i = 0; i < row.getChildCount(); i++) {
                View child = row.getChildAt(i);
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) child.getLayoutParams();
                lp.weight = child instanceof Button ? 1f : 0f;
                child.setLayoutParams(lp);
            }
        }
    }
}
