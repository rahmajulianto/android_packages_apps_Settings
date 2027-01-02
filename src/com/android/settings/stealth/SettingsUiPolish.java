package com.android.settings.stealth;

import android.app.Activity;
import java.util.Locale;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toolbar;

import androidx.fragment.app.Fragment;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;
import androidx.recyclerview.widget.RecyclerView;

import com.android.settingslib.widget.LayoutPreference;

/**
 * Full iOS 26 Settings Visual Engine:
 * - Day/night surfaces from SettingsLib
 * - Circular frosted glass '<' back button + centered bold title
 * - Grouped cards of the sub pages, see IosListStyle
 * - Authentic iOS 26 colorful squircle icons on Homepage
 * - Title and value rows on About phone
 */
public final class SettingsUiPolish {
    private static final int DARK_INK = 0xFFFFFFFF;
    private static final int DARK_RIPPLE = 0x20FFFFFF;

    private static final int LIGHT_INK = 0xFF000000;
    private static final int LIGHT_RIPPLE = 0x14000000;

    private static final int TAG_LIST_STYLED = 0x52534953;
    private static final int TAG_HOME_STYLED = 0x5253484D;
    private static final int TAG_HEADER_SCROLLED = 0x52534853;

    private static final int[] HOME_SQUIRCLE_COLORS = {
        0xff007aff, 0xff007aff, 0xff5856d6, 0xff8e8e93, 0xffff3b30, 0xffff2d55,
        0xff007aff, 0xff007aff, 0xff34c759, 0xff5856d6, 0xff007aff, 0xff007aff, 0xff636366
    };

    private SettingsUiPolish() {}

    static boolean isDark(Context ctx) {
        if (ctx == null) return true;
        int mode = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    private static int surfaceBg(Context ctx) {
        return ctx.getColor(com.android.settings.R.color.md3_surface_bg);
    }

    private static int dp(Context ctx, int d) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, d, ctx.getResources().getDisplayMetrics()));
    }

    private static float dpf(Context ctx, float d) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, d, ctx.getResources().getDisplayMetrics());
    }

    private static View findByName(Activity act, String idName) {
        if (act == null) return null;
        int id = act.getResources().getIdentifier(idName, "id", act.getPackageName());
        return id != 0 ? act.findViewById(id) : null;
    }

    private static void applyWindowSurface(Activity act) {
        if (act == null) return;
        final boolean dark = isDark(act);
        final int bg = surfaceBg(act);
        try {
            Window w = act.getWindow();
            if (w != null) {
                w.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
                w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                w.setBackgroundDrawable(new ColorDrawable(bg));
                w.setStatusBarColor(bg);
                w.setNavigationBarColor(bg);
                View decor = w.getDecorView();
                if (decor != null) {
                    int vis = decor.getSystemUiVisibility();
                    if (!dark) {
                        vis |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    } else {
                        vis &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
                    }
                    decor.setSystemUiVisibility(vis);
                }
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Exact iOS 26 Circular Frosted Glass '<' back button: a chevron in a 44dp circle.
     */
    public static Drawable makeCircularGlassBackDrawable(Context ctx) {
        final boolean dark = isDark(ctx);
        final float d = ctx.getResources().getDisplayMetrics().density;
        final int size = Math.round(44f * d);
        return new Drawable() {
            private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint rimP = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint chevP = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path chev = new Path();

            @Override
            public int getIntrinsicWidth() { return size; }

            @Override
            public int getIntrinsicHeight() { return size; }

            @Override
            public void draw(Canvas canvas) {
                Rect b = getBounds();
                float cx = b.exactCenterX();
                float cy = b.exactCenterY();
                float r = Math.min(b.width(), b.height()) * 0.47f;

                fillP.setColor(dark ? 0x1FFFFFFF : 0xB3FFFFFF);
                canvas.drawCircle(cx, cy, r, fillP);
                rimP.setStyle(Paint.Style.STROKE);
                rimP.setStrokeWidth(Math.max(1f, 0.8f * d));
                int weak = dark ? 0x1FFFFFFF : 0x14000000, lit = dark ? 0x99FFFFFF : 0xFFFFFFFF;
                rimP.setShader(new android.graphics.SweepGradient(cx, cy,
                        new int[] {weak, lit, weak, weak, lit, weak, weak},
                        new float[] {0f, 0.083f, 0.21f, 0.46f, 0.583f, 0.71f, 1f}));
                canvas.drawCircle(cx, cy, r, rimP);

                chevP.setStyle(Paint.Style.STROKE);
                chevP.setStrokeWidth(2.0f * d);
                chevP.setStrokeCap(Paint.Cap.ROUND);
                chevP.setStrokeJoin(Paint.Join.ROUND);
                chevP.setColor(dark ? DARK_INK : LIGHT_INK);

                float arm = 8.0f * d;
                chev.reset();
                chev.moveTo(cx + 3.0f * d, cy - arm);
                chev.lineTo(cx - 5.0f * d, cy);
                chev.lineTo(cx + 3.0f * d, cy + arm);
                canvas.drawPath(chev, chevP);
            }

            @Override public void setAlpha(int alpha) {}
            @Override public void setColorFilter(ColorFilter cf) {}
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    /**
     * Glass over the content of the same window, which the compositor cannot blur. It follows
     * the classic pipeline of Liquid-Glass-Android (Copyright (c) 2025-2026 pandadog, MIT): a
     * small copy of the backdrop, blurred, bent at the rim and lit from the top left.
     */
    private static final class LensDrawable extends Drawable {
        private static final int SHRINK = 6, COLS = 28, ROWS = 8;
        private final View mSource, mHost;
        private final boolean mDark;
        private final float mDensity;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint mRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mShape = new Path();
        private final float[] mMesh = new float[(COLS + 1) * (ROWS + 1) * 2];
        private final int[] mAt = new int[2], mFrom = new int[2];
        private android.graphics.Bitmap mCopy;
        private int[] mPixels, mTemp;
        private int mSeenScroll = Integer.MIN_VALUE;
        private long mSeenAt;
        private boolean mCapturing, mFailed;

        LensDrawable(View source, View host, boolean dark) {
            mSource = source;
            mHost = host;
            mDark = dark;
            mDensity = host.getResources().getDisplayMetrics().density;
            mRim.setStyle(Paint.Style.STROKE);
            mRim.setStrokeWidth(Math.max(1f, 0.8f * mDensity));
            source.getViewTreeObserver().addOnScrollChangedListener(mHost::invalidate);
        }

        @Override protected void onBoundsChange(Rect b) {
            if (b.isEmpty()) return;
            float r = b.height() / 2f;
            mShape.reset();
            mShape.addRoundRect(b.left, b.top, b.right, b.bottom, r, r, Path.Direction.CW);
            mCopy = android.graphics.Bitmap.createBitmap(Math.max(8, b.width() / SHRINK),
                    Math.max(8, b.height() / SHRINK), android.graphics.Bitmap.Config.ARGB_8888);
            mPixels = new int[mCopy.getWidth() * mCopy.getHeight()];
            mTemp = new int[mPixels.length];
            mSeenScroll = Integer.MIN_VALUE;
            float bevel = b.height() * 0.42f, refraction = b.height() * 0.26f;
            for (int y = 0, i = 0; y <= ROWS; y++) {
                for (int x = 0; x <= COLS; x++) {
                    mMesh[i++] = b.left + bend(x / (float) COLS, b.width(), bevel, refraction);
                    mMesh[i++] = b.top + bend(y / (float) ROWS, b.height(), bevel, refraction);
                }
            }
            int strong = mDark ? 0x8CFFFFFF : 0xF2FFFFFF, weak = mDark ? 0x24FFFFFF : 0x1A000000;
            mRim.setShader(new android.graphics.LinearGradient(b.left, b.top, b.right, b.bottom,
                    new int[] {strong, weak, weak, strong}, new float[] {0f, 0.3f, 0.7f, 1f},
                    android.graphics.Shader.TileMode.CLAMP));
        }

        /** Where a point of the copy appears: the rim shows what lies further inside. */
        private static float bend(float at, float length, float bevel, float refraction) {
            float p = at * length, edge = Math.min(p, length - p);
            if (edge >= bevel) return p;
            float out = Math.max(0f, (edge - refraction) / (bevel - refraction)) * bevel;
            return p < length / 2f ? out : length - out;
        }

        private void capture(Rect b) {
            int scroll = mSource.getScrollY();
            long now = android.os.SystemClock.uptimeMillis();
            // Rows change without scrolling too, for example while they load.
            if (scroll == mSeenScroll && now - mSeenAt < 1000) return;
            mSeenScroll = scroll;
            mSeenAt = now;
            mHost.getLocationInWindow(mAt);
            mSource.getLocationInWindow(mFrom);
            Canvas c = new Canvas(mCopy);
            c.drawColor(surfaceBg(mHost.getContext()));
            c.scale(mCopy.getWidth() / (float) b.width(), mCopy.getHeight() / (float) b.height());
            c.translate(mFrom[0] - mAt[0] - mSource.getScrollX(), mFrom[1] - mAt[1] - scroll);
            mCapturing = true;
            try {
                mSource.draw(c);
            } catch (RuntimeException hardwareBitmap) {
                mFailed = true;
            } finally {
                mCapturing = false;
            }
            int w = mCopy.getWidth(), h = mCopy.getHeight();
            mCopy.getPixels(mPixels, 0, w, 0, 0, w, h);
            for (int pass = 0; pass < 2; pass++) {
                box(mPixels, mTemp, w, h);
                box(mTemp, mPixels, h, w);
            }
            mCopy.setPixels(mPixels, 0, w, 0, 0, w, h);
        }

        /** Box blur along the rows that also transposes, so two calls cover both directions. */
        private static void box(int[] in, int[] out, int w, int h) {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int r = 0, g = 0, bl = 0;
                    for (int k = -1; k <= 1; k++) {
                        int c = in[y * w + Math.max(0, Math.min(w - 1, x + k))];
                        r += (c >> 16) & 255;
                        g += (c >> 8) & 255;
                        bl += c & 255;
                    }
                    out[x * h + y] = 0xff000000 | r / 3 << 16 | g / 3 << 8 | bl / 3;
                }
            }
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (mCopy == null || mCapturing) return;
            if (!mFailed) capture(b);
            int save = canvas.save();
            canvas.clipPath(mShape);
            if (!mFailed) {
                canvas.drawBitmap(mCopy, null, b, mPaint);
                canvas.drawBitmapMesh(mCopy, COLS, ROWS, mMesh, 0, null, 0, mPaint);
            }
            canvas.drawColor(mFailed ? (mDark ? 0xee202022 : 0xeef8f8fa)
                    : (mDark ? 0x80202024 : 0x8CFFFFFF));
            canvas.restoreToCount(save);
            canvas.drawPath(mShape, mRim);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static GradientDrawable makeSquircle(Context ctx, int color, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(color);
        gd.setCornerRadius(dpf(ctx, radiusDp));
        return gd;
    }

    private static GradientDrawable makeIosBadgeSquircle(Context ctx, int color, boolean dark) {
        GradientDrawable sq = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{androidx.core.graphics.ColorUtils.blendARGB(color, Color.WHITE, 0.16f), color});
        sq.setCornerRadius(dpf(ctx, 8.5f));
        sq.setStroke(Math.max(1, dp(ctx, 1)), dark ? 0x38FFFFFF : 0x55FFFFFF);
        return sq;
    }

    public static void applyHomepage(Activity act) {
        if (act == null) return;
        applyWindowSurface(act);
        final int bg = surfaceBg(act);
        try {
            View root = findByName(act, "settings_homepage_container");
            if (root != null) root.setBackgroundColor(bg);

            final boolean dark = isDark(act);
            final int wellBg = dark ? 0xFF292C32 : 0xFFEBEEF2;
            final int accentWell = dark ? 0xFF1D2C44 : 0xFFE8F0FE;
            final int accentFg = dark ? 0xFF8AB4F8 : 0xFF1A73E8;
            View eolBadge = findByName(act, "nad_eol_badge");
            GradientDrawable badge = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0xff9ab3db, 0xff7689ba});
            badge.setShape(GradientDrawable.OVAL);
            eolBadge.setBackground(badge);
            groupRows((ViewGroup) findByName(act, "nad121_top_bento"));
            findByName(act, "nad_card_system").setBackground(
                    makeGroupedRowBackground(act, dark, true, true, false));
            GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{bg, bg, (bg & 0xffffff) | 0xeb000000, bg & 0xffffff});
            findByName(act, "compact_settings_title").setBackground(shade);
            View botScrim = findByName(act, "ios_search_bottom_scrim");
            if (botScrim != null) {
                botScrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{bg & 0xffffff, (bg & 0xffffff) | 0xCC000000, bg}));
            }
            com.google.android.material.card.MaterialCardView search = act.findViewById(
                    com.android.settings.R.id.search_bar);
            View rows = findByName(act, "homepage_container");
            boolean glassLens = android.os.SystemProperties.getInt("persist.sys.glass.enabled", 0) != 0;
            if (glassLens && rows != null && rows.getParent() instanceof View && search.getChildCount() > 0) {
                search.setCardBackgroundColor(Color.TRANSPARENT);
                search.setStrokeWidth(0);
                search.setCardElevation(0f);
                search.getChildAt(0).setBackground(
                        new LensDrawable((View) rows.getParent(), search.getChildAt(0), dark));
            } else {
                search.setCardBackgroundColor(dark ? 0xee202022 : 0xeef8f8fa);
                search.setStrokeColor(dark ? 0x42ffffff : 0x24000000);
            }
            View wingsBadge = findByName(act, "nad_wings_badge");
            if (wingsBadge != null) wingsBadge.setBackground(makeIosBadgeSquircle(act, 0xff007aff, dark));
            View sysBadge = findByName(act, "nad_system_badge");
            if (sysBadge != null) sysBadge.setBackground(null);
            View stealthWrap = findByName(act, "nad_stealth_icon_wrap");
            if (stealthWrap != null) stealthWrap.setBackground(makeIosBadgeSquircle(act, 0xff5856d6, dark));
            View stealthImg = findByName(act, "nad_stealth_icon_img");
            if (stealthImg instanceof ImageView) {
                ((ImageView) stealthImg).setColorFilter(0xFFFFFFFF, android.graphics.PorterDuff.Mode.SRC_IN);
            }
        } catch (Throwable ignored) {}
    }

    public static void applySubpage(Activity act) {
        if (act == null) return;
        applyWindowSurface(act);
        final int bg = surfaceBg(act);
        try {
            View cp = findByName(act, "content_parent");
            if (cp != null) cp.setBackgroundColor(bg);

            View hdr = findByName(act, "nad58_header_wrap");
            if (hdr != null) hdr.setBackgroundColor(bg);

            View tb = findByName(act, "action_bar");
            if (tb instanceof Toolbar) {
                Toolbar toolbar = (Toolbar) tb;
                toolbar.setBackgroundColor(Color.TRANSPARENT);
                toolbar.setTitle("");
                toolbar.setTitleTextColor(Color.TRANSPARENT);
                toolbar.setNavigationIcon(makeCircularGlassBackDrawable(act));
                toolbar.setNavigationOnClickListener(v -> {
                    try {
                        if (!act.onNavigateUp()) act.finish();
                    } catch (Throwable ignored) {
                        act.finish();
                    }
                });
            }

            if (tb instanceof Toolbar) {
                try { ((Toolbar) tb).getMenu().clear(); } catch (Throwable ignored) {}
            }

            View titleView = findByName(act, "nad58_page_title");
            if (titleView instanceof TextView) {
                TextView tv = (TextView) titleView;
                tv.setTextColor(isDark(act) ? DARK_INK : LIGHT_INK);
            }

            View cf = findByName(act, "content_frame");
            if (cf != null) {
                cf.setBackgroundColor(bg);
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Unified entrypoint called from SettingsPreferenceFragment for both Homepage & Subpages.
     */
    public static void applyPreferenceFragment(Fragment fragment, RecyclerView rv) {
        if (fragment == null || rv == null) return;
        String cls = fragment.getClass().getSimpleName();
        if ("TopLevelSettings".equals(cls)) {
            applyHomepageList(rv);
            return;
        }
        boolean isAbout = "MyDeviceInfoFragment".equals(cls)
                || "FirmwareVersionSettings".equals(cls) || "HardwareInfoFragment".equals(cls);
        if (isAbout && fragment instanceof PreferenceFragmentCompat) {
            useValueRows(((PreferenceFragmentCompat) fragment).getPreferenceScreen());
        }
        applySubpageList(rv, isAbout, fragment.getActivity());
    }

    private static void useValueRows(PreferenceGroup group) {
        if (group == null) return;
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            final Preference pref = group.getPreference(i);
            if (pref instanceof PreferenceCategory) {
                useValueRows((PreferenceGroup) pref);
            } else if (!(pref instanceof LayoutPreference)) {
                pref.setLayoutResource(com.android.settings.R.layout.ios_row_value);
            }
        }
    }

    public static void applyHomepageList(final RecyclerView rv) {
        if (rv == null) return;
        final Context ctx = rv.getContext();
        if (ctx == null) return;
        try {
            rv.setBackgroundColor(Color.TRANSPARENT);
            while (rv.getItemDecorationCount() > 0) {
                rv.removeItemDecorationAt(0);
            }
            Runnable styleAll = () -> {
                for (int i = 0; i < rv.getChildCount(); i++) {
                    View child = rv.getChildAt(i);
                    int pos = rv.getChildAdapterPosition(child);
                    if (pos < 0) pos = i;
                    styleHomepageRow(child, pos);
                }
            };
            rv.post(styleAll);
            if (!Boolean.TRUE.equals(rv.getTag(TAG_HOME_STYLED))) {
                rv.setTag(TAG_HOME_STYLED, Boolean.TRUE);
                rv.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
                    @Override
                    public void onChildViewAttachedToWindow(View view) {
                        int pos = rv.getChildAdapterPosition(view);
                        if (pos < 0) pos = 0;
                        styleHomepageRow(view, pos);
                    }
                    @Override public void onChildViewDetachedFromWindow(View view) {}
                });
            }
        } catch (Throwable ignored) {}
    }

    private static void styleHomepageRow(View child, int pos) {
        if (child == null) return;
        Context ctx = child.getContext();
        if (ctx == null) return;
        try {
            boolean dark = isDark(ctx);
            TextView tvTitle = child.findViewById(android.R.id.title);
            String titleStr = tvTitle != null && tvTitle.getText() != null ? tvTitle.getText().toString() : "";
            boolean isExternalGoogle = "Google".equalsIgnoreCase(titleStr.trim());

            int iconFrameId = ctx.getResources().getIdentifier("icon_frame", "id", ctx.getPackageName());
            View frame = iconFrameId != 0 ? child.findViewById(iconFrameId) : null;
            if (frame == null) frame = child.findViewById(android.R.id.icon_frame);

            View icon = child.findViewById(android.R.id.icon);
            String tLow = titleStr.trim().toLowerCase(Locale.ROOT);
            boolean isFullIosGlassIcon = tLow.startsWith("network") || tLow.startsWith("jaringan")
                    || tLow.startsWith("connected") || tLow.startsWith("perangkat")
                    || tLow.startsWith("battery") || tLow.startsWith("baterai")
                    || tLow.startsWith("accessibility") || tLow.startsWith("aksesibilitas")
                    || tLow.startsWith("system") || tLow.startsWith("sistem");
            if (frame != null) {
                ViewGroup.LayoutParams flp = frame.getLayoutParams();
                int sz = dp(ctx, 32);
                if (flp != null && (flp.width != sz || flp.height != sz)) {
                    flp.width = sz;
                    flp.height = sz;
                    if (flp instanceof ViewGroup.MarginLayoutParams) {
                        ((ViewGroup.MarginLayoutParams) flp).setMarginEnd(dp(ctx, 14));
                    }
                    frame.setLayoutParams(flp);
                }
                if (isExternalGoogle && frame.getParent() instanceof View) {
                    ((View) frame.getParent()).setBackgroundResource(
                            com.android.settings.R.drawable.nad121_tile_card_bg);
                }
                if (isFullIosGlassIcon) {
                    frame.setBackground(null);
                } else {
                    int color = HOME_SQUIRCLE_COLORS[Math.min(Math.max(0, pos), HOME_SQUIRCLE_COLORS.length - 1)];
                    GradientDrawable glassSq = new GradientDrawable(
                            GradientDrawable.Orientation.TOP_BOTTOM,
                            new int[]{androidx.core.graphics.ColorUtils.blendARGB(color, Color.WHITE, 0.16f), color});
                    glassSq.setCornerRadius(dpf(ctx, 8.5f));
                    glassSq.setStroke(Math.max(1, dp(ctx, 1)), dark ? 0x38FFFFFF : 0x55FFFFFF);
                    frame.setBackground(glassSq);
                }
            }
            if (icon instanceof ImageView) {
                ImageView iv = (ImageView) icon;
                if (isFullIosGlassIcon) {
                    iv.setImageTintList(null);
                    iv.clearColorFilter();
                    ViewGroup.LayoutParams ilp = iv.getLayoutParams();
                    if (ilp != null) {
                        ilp.width = dp(ctx, 34);
                        ilp.height = dp(ctx, 34);
                        iv.setLayoutParams(ilp);
                    }
                } else if (isExternalGoogle) {
                    iv.setImageTintList(null);
                    iv.clearColorFilter();
                    ViewGroup.LayoutParams ilp = iv.getLayoutParams();
                    if (ilp != null) {
                        ilp.width = dp(ctx, 20);
                        ilp.height = dp(ctx, 20);
                        iv.setLayoutParams(ilp);
                    }
                } else {
                    iv.setColorFilter(0xFFFFFFFF, android.graphics.PorterDuff.Mode.SRC_IN);
                    ViewGroup.LayoutParams ilp = iv.getLayoutParams();
                    if (ilp != null) {
                        ilp.width = dp(ctx, 20);
                        ilp.height = dp(ctx, 20);
                        iv.setLayoutParams(ilp);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    public static void groupRows(ViewGroup container) {
        Context ctx = container.getContext();
        boolean dark = isDark(ctx);
        int last = container.getChildCount() - 1;
        for (int i = 0; i <= last; ++i) {
            container.getChildAt(i).setBackground(
                    makeGroupedRowBackground(ctx, dark, i == 0, i == last, i < last));
        }
    }

    private static Drawable makeGroupedRowBackground(Context ctx, boolean dark,
            boolean roundTop, boolean roundBottom, boolean drawDivider) {
        float r = dpf(ctx, 28f);
        float[] radii = new float[]{
                roundTop ? r : 0f, roundTop ? r : 0f,
                roundTop ? r : 0f, roundTop ? r : 0f,
                roundBottom ? r : 0f, roundBottom ? r : 0f,
                roundBottom ? r : 0f, roundBottom ? r : 0f
        };

        GradientDrawable fill = new GradientDrawable();
        fill.setShape(GradientDrawable.RECTANGLE);
        fill.setColor(ctx.getColor(com.android.settings.R.color.md3_card_bg));
        fill.setCornerRadii(radii);

        Drawable content = fill;
        if (drawDivider) {
            GradientDrawable div = new GradientDrawable();
            div.setShape(GradientDrawable.RECTANGLE);
            div.setColor(ctx.getColor(com.android.settings.R.color.md3_card_stroke));
            LayerDrawable ld = new LayerDrawable(new Drawable[]{fill, div});
            int insetH = dp(ctx, 16);
            ld.setLayerGravity(1, Gravity.BOTTOM | Gravity.FILL_HORIZONTAL);
            ld.setLayerHeight(1, Math.max(1, Math.round(dpf(ctx, 0.7f))));
            ld.setLayerInsetRelative(1, dp(ctx, 58), 0, insetH, 0);
            content = ld;
        }

        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.RECTANGLE);
        mask.setColor(Color.WHITE);
        mask.setCornerRadii(radii);
        return new RippleDrawable(ColorStateList.valueOf(dark ? DARK_RIPPLE : LIGHT_RIPPLE), content, mask);
    }

    public static void applySubpageList(RecyclerView rv, boolean isAboutPage) {
        applySubpageList(rv, isAboutPage, null);
    }

    private static void applySubpageList(RecyclerView rv, boolean isAboutPage, Activity act) {
        if (rv == null || Boolean.TRUE.equals(rv.getTag(TAG_LIST_STYLED))) return;
        final Context ctx = rv.getContext();
        rv.setTag(TAG_LIST_STYLED, Boolean.TRUE);
        rv.setBackgroundColor(surfaceBg(ctx));
        rv.setClipToPadding(false);
        rv.setPadding(0, 0, 0, dp(ctx, 32));
        while (rv.getItemDecorationCount() > 0) {
            rv.removeItemDecorationAt(0);
        }
        rv.addItemDecoration(new IosListStyle(ctx, isAboutPage));
        if (act == null) return;
        setHeaderScrolled(act, false);
        rv.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView list, int dx, int dy) {
                setHeaderScrolled(act, list.computeVerticalScrollOffset() > dp(ctx, 8));
            }
        });
    }

    /** The header gets its own shade and a thin line while content is below it. */
    private static void setHeaderScrolled(Activity act, boolean scrolled) {
        final View header = act.findViewById(com.android.settings.R.id.nad58_header_wrap);
        if (header == null || header.getVisibility() != View.VISIBLE
                || Boolean.valueOf(scrolled).equals(header.getTag(TAG_HEADER_SCROLLED))) {
            return;
        }
        header.setTag(TAG_HEADER_SCROLLED, scrolled);
        final int color = act.getColor(scrolled ? com.android.settings.R.color.ios_header_scrolled
                : com.android.settings.R.color.md3_surface_bg);
        if (scrolled) {
            final LayerDrawable shade = new LayerDrawable(new Drawable[] {
                    new ColorDrawable(act.getColor(com.android.settings.R.color.ios_header_line)),
                    new ColorDrawable(color)});
            shade.setLayerInset(1, 0, 0, 0, act.getResources().getDimensionPixelSize(
                    com.android.settings.R.dimen.ios_separator));
            header.setBackground(shade);
        } else {
            header.setBackgroundColor(color);
        }
        act.getWindow().setStatusBarColor(color);
    }
}
