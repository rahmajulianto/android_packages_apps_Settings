package com.android.settings.stealth;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.SparseBooleanArray;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import androidx.preference.DialogPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceGroupAdapter;
import androidx.preference.PreferenceScreen;
import androidx.preference.SeekBarPreference;
import androidx.preference.TwoStatePreference;
import androidx.recyclerview.widget.RecyclerView;
import androidx.slice.Slice;
import androidx.slice.widget.SliceView;

import com.android.settings.R;
import com.android.settingslib.widget.FooterPreference;
import com.android.settingslib.widget.LayoutPreference;

/**
 * Draws the cards, separators and chevrons of a preference list. Everything depends on the
 * position in the adapter, never on which rows are attached, so scrolling changes nothing.
 * RecyclerView asks for the offsets after each bind and before the row is measured, which is
 * where the row gets its sizes.
 */
final class IosListStyle extends RecyclerView.ItemDecoration {
    private static final int NONE = 0, ROW = 1, BLOCK = 2, HEADER = 3, GAP = 4, FOOTER = 5,
            HERO = 6, CUSTOM = 7;
    private static final int TAG_ROW = 0x5253524f;
    private static final int[] CUSTOM_IDS = {R.id.entity_header, R.id.switch_bar,
            R.id.maintainer_banner};

    private static final int ICON_PROBE_SIZE = 12;
    private static final java.util.WeakHashMap<Drawable.ConstantState, Boolean> sBlankIconCache =
            new java.util.WeakHashMap<>();
    private static Bitmap sProbeBitmap;
    private static Canvas sProbeCanvas;
    private static int[] sProbePixels;

    private static final class Row {
        boolean card, top, bottom, chevron, faint;
        int shape = -1;
        int titleStart = -1;
        int titleStartWidth = -1;
    }

    private final boolean mAboutPage;
    private final float mDensity, mRadius;
    private final int mLine, mRipple;
    private final ColorStateList mTitleColor, mValueColor;
    private final Typeface mTitleTypeface, mHeaderTypeface;
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLinePaint = new Paint();
    private final Paint mChevron = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mChevronPath = new Path();
    private final SparseBooleanArray mFinished = new SparseBooleanArray();
    private final SparseBooleanArray mHiddenLayouts = new SparseBooleanArray();
    private RecyclerView.Adapter<?> mObserved;
    private RecyclerView mList;

    private final RecyclerView.AdapterDataObserver mObserver =
            new RecyclerView.AdapterDataObserver() {
                @Override public void onItemRangeInserted(int start, int count) { refresh(); }
                @Override public void onItemRangeRemoved(int start, int count) { refresh(); }
                @Override public void onItemRangeMoved(int from, int to, int count) { refresh(); }
            };

    IosListStyle(Context ctx, boolean aboutPage) {
        mAboutPage = aboutPage;
        mDensity = ctx.getResources().getDisplayMetrics().density;
        mRadius = ctx.getResources().getDimension(R.dimen.ios_card_radius);
        mLine = ctx.getResources().getDimensionPixelSize(R.dimen.ios_separator);
        mRipple = ctx.getColor(R.color.md3_card_ripple);
        mTitleColor = ctx.getColorStateList(R.color.ios_row_title);
        mValueColor = ctx.getColorStateList(R.color.ios_row_value);
        mTitleTypeface = Typeface.create("sans-serif", Typeface.NORMAL);
        mHeaderTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        mFill.setColor(ctx.getColor(R.color.md3_card_bg));
        mLinePaint.setColor(ctx.getColor(R.color.md3_card_stroke));
        mChevron.setColor(ctx.getColor(R.color.ios_chevron));
        mChevron.setStyle(Paint.Style.STROKE);
        mChevron.setStrokeWidth(2f * mDensity);
        mChevron.setStrokeCap(Paint.Cap.ROUND);
        mChevron.setStrokeJoin(Paint.Join.ROUND);
    }

    private int dp(float v) {
        return Math.round(v * mDensity);
    }

    /** The neighbours of a new or removed row keep their old offsets otherwise. */
    private void refresh() {
        final RecyclerView list = mList;
        if (list == null) return;
        if (list.isComputingLayout()) {
            list.post(list::invalidateItemDecorations);
        } else {
            list.invalidateItemDecorations();
        }
    }

    private void observe(RecyclerView list, RecyclerView.Adapter<?> adapter) {
        if (adapter == mObserved) return;
        if (mObserved != null) mObserved.unregisterAdapterDataObserver(mObserver);
        mList = list;
        mObserved = adapter;
        adapter.registerAdapterDataObserver(mObserver);
    }

    private boolean isAnimationLayout(Preference pref, int layout) {
        if (layout == 0) return false;
        final int known = mHiddenLayouts.indexOfKey(layout);
        if (known >= 0) return mHiddenLayouts.valueAt(known);
        boolean hidden = false;
        try {
            final String name = pref.getContext().getResources().getResourceEntryName(layout);
            hidden = name != null && name.endsWith("_animation");
        } catch (Throwable ignored) {}
        mHiddenLayouts.put(layout, hidden);
        return hidden;
    }

    private int kindOf(PreferenceGroupAdapter adapter, int position) {
        if (position < 0 || position >= adapter.getItemCount()) return NONE;
        final Preference pref = adapter.getItem(position);
        if (pref == null) return NONE;
        final int layout = pref.getLayoutResource();
        if (layout == R.layout.ios_hero_card
                || layout == R.layout.settings_bar_chart
                || "StorageSummaryDonutPreference".equals(pref.getClass().getSimpleName())) {
            return HERO;
        }
        if (layout == R.layout.ios_footer_text || pref instanceof FooterPreference) return FOOTER;
        if (layout == R.layout.preference_category_no_label
                || layout == R.layout.space_preference
                || isAnimationLayout(pref, layout)) {
            return GAP;
        }
        if (pref instanceof PreferenceCategory) {
            return TextUtils.isEmpty(pref.getTitle()) ? GAP : HEADER;
        }
        if (pref instanceof LayoutPreference) {
            final LayoutPreference lp = (LayoutPreference) pref;
            for (int id : CUSTOM_IDS) {
                if (lp.findViewById(id) != null) return CUSTOM;
            }
            final View slice = lp.findViewById(R.id.slice_view);
            if (slice != null) {
                if (slice instanceof SliceView) {
                    final Slice s = ((SliceView) slice).getSlice();
                    if (s == null || s.getItems().isEmpty()) {
                        return GAP;
                    }
                } else if (!(slice instanceof ViewGroup)
                        || ((ViewGroup) slice).getChildCount() == 0) {
                    return GAP;
                }
            }
            return BLOCK;
        }
        return ROW;
    }

    private static boolean inCard(int kind) {
        return kind == ROW || kind == BLOCK;
    }

    @Override
    public void getItemOffsets(Rect out, View view, RecyclerView parent,
            RecyclerView.State state) {
        out.setEmpty();
        final RecyclerView.Adapter<?> adapter = parent.getAdapter();
        if (!(adapter instanceof PreferenceGroupAdapter)) return;
        observe(parent, adapter);
        final PreferenceGroupAdapter rows = (PreferenceGroupAdapter) adapter;
        final int position = parent.getChildAdapterPosition(view);
        if (position == RecyclerView.NO_POSITION) {
            // On its way out, keep the look.
            if (view.getTag(TAG_ROW) != null) out.left = out.right = dp(16);
            return;
        }
        final int kind = kindOf(rows, position);
        if (kind == NONE) return;

        int above = position - 1;
        while (kindOf(rows, above) == GAP) above--;
        final int before = kindOf(rows, above);
        final Preference pref = rows.getItem(position);
        final Row row = rowOf(view);
        row.card = inCard(kind) || kind == HERO;
        row.top = !inCard(kind) || !inCard(kindOf(rows, position - 1));
        row.bottom = !inCard(kind) || !inCard(kindOf(rows, position + 1));
        row.chevron = false;
        row.titleStart = -1;
        clearMargins(view);

        if (kind != CUSTOM && kind != GAP) {
            out.left = out.right = dp(16);
            out.top = gapAbove(kind, before, row.top);
        }
        switch (kind) {
            case GAP:
                styleGap(view);
                break;
            case HEADER:
                styleHeader(view);
                break;
            case ROW:
                if (isFinished(view, pref.getLayoutResource())) {
                    row.chevron = pref.isSelectable() && view.getPaddingEnd() >= dp(30);
                    row.faint = !pref.isEnabled();
                } else {
                    styleRow(view, pref, row);
                }
                break;
            case BLOCK:
                styleBlock(view);
                break;
        }
        if (row.card) {
            setRipple(view, row);
        } else if (kind != CUSTOM) {
            view.setBackground(null);
            row.shape = -1;
        }
    }

    /** Wi-Fi and cellular rows bring their own sizes. Free room at the end asks for a chevron. */
    private boolean isFinished(View view, int layout) {
        final int known = mFinished.indexOfKey(layout);
        if (known >= 0) return mFinished.valueAt(known);
        final String name = layout == 0 ? ""
                : view.getResources().getResourceEntryName(layout);
        final boolean finished = name.endsWith("_row")
                && (name.startsWith("wifi_") || name.startsWith("cellular_"));
        mFinished.put(layout, finished);
        return finished;
    }

    private int gapAbove(int kind, int before, boolean top) {
        switch (kind) {
            case HEADER:
                return dp(before == NONE ? 14 : before == FOOTER ? 20
                        : inCard(before) || before == HERO ? 28 : 14);
            case FOOTER:
                return dp(8);
            default:
                if (!top || before == HEADER) return 0;
                return dp(before == NONE ? 22 : before == FOOTER ? 24
                        : before == CUSTOM ? 20 : 35);
        }
    }

    private static Row rowOf(View view) {
        Row row = (Row) view.getTag(TAG_ROW);
        if (row == null) {
            row = new Row();
            view.setTag(TAG_ROW, row);
        }
        return row;
    }

    private static void clearMargins(View view) {
        final ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (!(lp instanceof ViewGroup.MarginLayoutParams)) return;
        final ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) lp;
        if ((margins.leftMargin | margins.topMargin | margins.rightMargin
                | margins.bottomMargin) != 0) {
            margins.setMargins(0, 0, 0, 0);
        }
    }

    private void setRipple(View view, Row row) {
        // The search highlight owns the background until it has faded out.
        if (Boolean.TRUE.equals(view.getTag(R.id.preference_highlighted))) {
            row.shape = -1;
            return;
        }
        final int shape = (row.top ? 1 : 0) | (row.bottom ? 2 : 0);
        if (row.shape == shape && view.getBackground() instanceof RippleDrawable) return;
        row.shape = shape;
        final float t = row.top ? mRadius : 0f, b = row.bottom ? mRadius : 0f;
        final GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadii(new float[] {t, t, t, t, b, b, b, b});
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(mRipple), null, mask));
    }

    /** A category without a title only separates two cards. */
    private static void styleGap(View view) {
        view.setPadding(0, 0, 0, 0);
        view.setMinimumHeight(0);
        final ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp != null && lp.height > 0) {
            lp.height = 0;
            view.setLayoutParams(lp);
        }
        setChildren(view, View.GONE);
    }

    private static void setChildren(View view, int visibility) {
        if (!(view instanceof ViewGroup)) return;
        final ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            group.getChildAt(i).setVisibility(visibility);
        }
    }

    private void styleHeader(View view) {
        final TextView title = view.findViewById(android.R.id.title);
        if (title == null) return;
        // Undo styleGap, because both share one view type.
        for (View v = title; v != view && v != null; v = parentOf(v)) {
            v.setVisibility(View.VISIBLE);
        }
        flatten(title, view);
        hideEmptyIcon(view);
        view.setMinimumHeight(0);
        if (view instanceof ViewGroup) {
            ((ViewGroup) view).setClipChildren(false);
            ((ViewGroup) view).setClipToPadding(false);
        }
        view.setPaddingRelative(dp(16), dp(2), dp(16), dp(8));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        title.setAllCaps(false);
        title.setLetterSpacing(0f);
        title.setTypeface(mHeaderTypeface);
        title.setTextColor(mValueColor.getDefaultColor());
        title.setAccessibilityHeading(true);
    }

    private void styleBlock(View view) {
        if (view.findViewById(R.id.slice_view) != null) {
            setChildren(view, View.VISIBLE);
        }
        view.setPaddingRelative(dp(16), dp(7), dp(16), dp(7));
        if (!(view instanceof ViewGroup)) return;
        final ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            final View inner = group.getChildAt(i);
            if (inner instanceof LinearLayout) {
                inner.setPaddingRelative(0, inner.getPaddingTop(), 0, inner.getPaddingBottom());
            }
        }
    }

    private void styleRow(View view, Preference pref, Row row) {
        final TextView title = view.findViewById(android.R.id.title);
        if (title == null) {
            styleBlock(view);
            return;
        }
        final int layout = pref.getLayoutResource();
        final boolean check = layout == R.layout.ios_row_check;
        final boolean own = check || layout == R.layout.ios_row_value
                || layout == R.layout.storage_item;
        final TextView summary = view.findViewById(android.R.id.summary);
        final View widget = view.findViewById(android.R.id.widget_frame);
        final boolean hasWidget = hasContent(widget);
        final CompoundButton toggle = hasWidget ? findSwitch((ViewGroup) widget) : null;
        final View divider = view.findViewById(R.id.two_target_divider);
        final boolean twoTarget = divider != null && divider.getVisibility() == View.VISIBLE;
        if (twoTarget && toggle != null) {
            divider.setVisibility(View.GONE);
        }

        if (!own) {
            flatten(title, view);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
            title.setTypeface(mTitleTypeface);
            title.setTextColor(mTitleColor);
            if (summary != null) {
                summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
                summary.setTextColor(mValueColor);
                summary.setPadding(0, dp(2), 0, 0);
            }
            final TextView value = view.findViewById(R.id.widget_summary);
            if (value != null) {
                value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
                value.setTextColor(mValueColor);
            }
        } else if (pref.isEnabled()) {
            // Non-selectable info rows (Current Period, Battery facts, About MAC/IP) keep crisp primary title.
            title.setTextColor(mTitleColor);
        }
        if (check) {
            final View badge = view.findViewById(android.R.id.icon);
            if (badge != null && badge.getVisibility() == View.INVISIBLE) {
                badge.setVisibility(View.GONE);
            }
        } else {
            styleIcon(view);
        }
        if (twoTarget) styleDivider(divider);
        if (toggle != null && !toggle.isClickable()) {
            toggle.setPadding(0, 0, 0, 0);
            widget.setMinimumWidth(0);
        }

        row.chevron = !hasWidget && !check && opens(pref, layout);
        row.faint = !pref.isEnabled();
        // The switch has 6dp of its own around the track, for the thumb while it is pressed.
        final int end = toggle != null ? 8 : twoTarget ? 4 : row.chevron ? 34 : 16;
        final int vertical = dp(check ? 6 : 11);
        view.setPaddingRelative(dp(16), vertical, dp(end), vertical);
        final boolean twoLines = !own && summary != null
                && summary.getVisibility() == View.VISIBLE;
        view.setMinimumHeight(dp(twoLines ? 72 : 52));
    }

    private boolean opens(Preference pref, int layout) {
        if (!pref.isSelectable() || pref instanceof SeekBarPreference) {
            return false;
        }
        if (pref instanceof TwoStatePreference && pref.getFragment() == null) {
            return false;
        }
        if ("ExpandButton".equals(pref.getClass().getSimpleName())) return false;
        if (pref.getFragment() != null || pref.getIntent() != null
                || pref instanceof DialogPreference || pref instanceof PreferenceScreen || "StorageItemPreference".equals(pref.getClass().getSimpleName())) {
            return true;
        }
        final String key = pref.getKey();
        if (mAboutPage) {
            // The other rows are values, even when a tap does something, like the build number.
            return key != null && (key.startsWith("sim_status") || key.startsWith("imei_info")
                    || key.equals("branded_account") || key.equals("emergency_info")
                    || key.equals("security_key"));
        }
        if (pref.getOnPreferenceClickListener() != null) return true;
        return layout == R.layout.ios_row_value
                || key != null && (key.startsWith("dashboard_tile_pref_")
                        || key.startsWith("security_status_")
                        || key.equals("wallpaper")
                        || key.equals("unlock_set_or_change")
                        || key.equals("unlock_set_or_change_profile")
                        || key.equals("fingerprint_settings")
                        || key.equals("fingerprint_settings_profile")
                        || key.equals("face_settings")
                        || key.equals("face_settings_profile")
                        || key.equals("app_lock_settings")
                        || key.equals("usb_details_fragment")
                        || key.equals("usb_pref")
                        || key.equals("pref_free_up_space"));
    }

    /** Removes the paddings and card backgrounds between the row and its title. */
    private static void flatten(View title, View row) {
        for (View v = parentOf(title); v != null && v != row; v = parentOf(v)) {
            if (v.isClickable()) continue;
            v.setPadding(0, 0, 0, 0);
            v.setMinimumHeight(0);
            if (v.getBackground() != null) v.setBackground(null);
        }
    }

    private static View parentOf(View v) {
        final ViewParent parent = v.getParent();
        return parent instanceof View ? (View) parent : null;
    }

    private static boolean hasContent(View frame) {
        if (!(frame instanceof ViewGroup) || frame.getVisibility() != View.VISIBLE) return false;
        final ViewGroup group = (ViewGroup) frame;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (group.getChildAt(i).getVisibility() == View.VISIBLE) return true;
        }
        return false;
    }

    private static CompoundButton findSwitch(ViewGroup frame) {
        for (int i = 0; i < frame.getChildCount(); i++) {
            final View child = frame.getChildAt(i);
            if (child instanceof Switch) return (CompoundButton) child;
        }
        return null;
    }

    private static View iconFrame(View view) {
        final View frame = view.findViewById(R.id.icon_frame);
        return frame != null ? frame : view.findViewById(android.R.id.icon_frame);
    }

    /** Detects blank or transparent placeholder icons injected by external Settings tiles. */
    private static boolean isBlankDrawable(Drawable d) {
        if (d == null) return true;
        if (d instanceof ColorDrawable) {
            return ((((ColorDrawable) d).getColor() >>> 24) < 8);
        }
        final Drawable.ConstantState cs = d.getConstantState();
        if (cs != null) {
            final Boolean cached = sBlankIconCache.get(cs);
            if (cached != null) return cached.booleanValue();
        }
        boolean blank = false;
        try {
            if (sProbeBitmap == null) {
                sProbeBitmap = Bitmap.createBitmap(
                        ICON_PROBE_SIZE, ICON_PROBE_SIZE, Bitmap.Config.ARGB_8888);
                sProbeCanvas = new Canvas(sProbeBitmap);
                sProbePixels = new int[ICON_PROBE_SIZE * ICON_PROBE_SIZE];
            }
            sProbeCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
            final Rect savedBounds = d.copyBounds();
            d.setBounds(0, 0, ICON_PROBE_SIZE, ICON_PROBE_SIZE);
            d.draw(sProbeCanvas);
            d.setBounds(savedBounds);
            sProbeBitmap.getPixels(
                    sProbePixels, 0, ICON_PROBE_SIZE, 0, 0, ICON_PROBE_SIZE, ICON_PROBE_SIZE);
            blank = true;
            for (int px : sProbePixels) {
                if ((px >>> 24) >= 8) {
                    blank = false;
                    break;
                }
            }
        } catch (Throwable ignored) {
            blank = false;
        }
        if (cs != null) {
            sBlankIconCache.put(cs, Boolean.valueOf(blank));
        }
        return blank;
    }

    private static boolean hideEmptyIcon(View view) {
        final View icon = view.findViewById(android.R.id.icon);
        final boolean shown = icon instanceof ImageView && icon.getVisibility() == View.VISIBLE
                && !isBlankDrawable(((ImageView) icon).getDrawable());
        final View frame = iconFrame(view);
        if (frame != null) frame.setVisibility(shown ? View.VISIBLE : View.GONE);
        if (!shown && icon instanceof ImageView) icon.setVisibility(View.GONE);
        return shown;
    }

    /** Icons are 29dp wide and the text after them starts 56dp from the edge of the card. */
    private void styleIcon(View view) {
        if (!hideEmptyIcon(view)) return;
        final View frame = iconFrame(view);
        final ImageView icon = view.findViewById(android.R.id.icon);
        if (frame == null || icon.getParent() != frame) return;
        frame.setMinimumWidth(dp(40));
        frame.setPaddingRelative(0, 0, dp(11), 0);
        final ViewGroup.LayoutParams lp = icon.getLayoutParams();
        final int size = dp(29);
        if (lp.width != size || lp.height != size) {
            lp.width = size;
            lp.height = size;
            icon.setLayoutParams(lp);
        }
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    }

    private void styleDivider(View divider) {
        divider.setPaddingRelative(dp(8), 0, dp(6), 0);
        if (!(divider instanceof ViewGroup) || ((ViewGroup) divider).getChildCount() == 0) return;
        final View line = ((ViewGroup) divider).getChildAt(0);
        line.setBackgroundColor(mLinePaint.getColor());
        final ViewGroup.LayoutParams lp = line.getLayoutParams();
        if (lp.width != mLine || lp.height != dp(28)) {
            lp.width = mLine;
            lp.height = dp(28);
            line.setLayoutParams(lp);
        }
    }

    @Override
    public void onDraw(Canvas canvas, RecyclerView parent, RecyclerView.State state) {
        final boolean rtl = parent.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < parent.getChildCount(); i++) {
            final View child = parent.getChildAt(i);
            final Row row = (Row) child.getTag(TAG_ROW);
            if (row == null || !row.card || child.getHeight() == 0) continue;
            final float left = child.getLeft() + child.getTranslationX();
            final float right = left + child.getWidth();
            final float top = child.getTop() + child.getTranslationY();
            final float bottom = top + child.getHeight();
            final float alpha = child.getAlpha();

            mFill.setAlpha(Math.round(255 * alpha));
            final int save = canvas.save();
            canvas.clipRect(left, top, right, bottom);
            canvas.drawRoundRect(left, row.top ? top : top - 2 * mRadius, right,
                    row.bottom ? bottom : bottom + 2 * mRadius, mRadius, mRadius, mFill);
            canvas.restoreToCount(save);

            if (!row.bottom) {
                mLinePaint.setAlpha(Math.round(255 * alpha));
                final int w = child.getWidth();
                int start = row.titleStart;
                if (start < 0 || row.titleStartWidth != w) {
                    start = titleStart(child, rtl);
                    row.titleStart = start;
                    row.titleStartWidth = w;
                }
                final int end = dp(16);
                canvas.drawRect(left + (rtl ? end : start), bottom - mLine,
                        right - (rtl ? start : end), bottom, mLinePaint);
            }
            if (row.chevron) {
                mChevron.setAlpha(Math.round(255 * alpha * (row.faint ? 0.4f : 1f)));
                final float tip = rtl ? left + 17 * mDensity : right - 17 * mDensity;
                final float back = tip + (rtl ? 5 : -5) * mDensity;
                final float middle = (top + bottom) / 2f;
                mChevronPath.rewind();
                mChevronPath.moveTo(back, middle - 5 * mDensity);
                mChevronPath.lineTo(tip, middle);
                mChevronPath.lineTo(back, middle + 5 * mDensity);
                canvas.drawPath(mChevronPath, mChevron);
            }
        }
    }

    /** Distance from the edge of the card to the text, which is where a separator starts. */
    private int titleStart(View row, boolean rtl) {
        View v = row.findViewById(R.id.ios_check_text);
        if (v == null) v = row.findViewById(android.R.id.title);
        if (v == null || v.getVisibility() != View.VISIBLE) return dp(16);
        int start = v.getPaddingStart();
        while (v != null && v != row) {
            final View parent = parentOf(v);
            if (parent == null) return dp(16);
            start += rtl ? parent.getWidth() - v.getRight() : v.getLeft();
            v = parent;
        }
        return start;
    }
}
