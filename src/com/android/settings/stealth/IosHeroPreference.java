package com.android.settings.stealth;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;

/** Card at the top of a page: coloured icon, bold title, grey description, and optional blue link. */
public class IosHeroPreference extends Preference {
    private static final ViewOutlineProvider ICON_SHAPE = new ViewOutlineProvider() {
        @Override
        public void getOutline(View view, Outline outline) {
            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                    view.getWidth() * 0.225f);
        }
    };

    private boolean mCentered;
    private CharSequence mLearnMoreLabel;
    private Runnable mLearnMoreAction;

    public IosHeroPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.ios_hero_card);
        setIconSpaceReserved(false);
        setSelectable(false);
    }

    public IosHeroPreference(Context context) {
        this(context, null);
    }

    public void setCentered(boolean centered) {
        if (mCentered == centered) return;
        mCentered = centered;
        notifyChanged();
    }

    public void setLearnMore(CharSequence label, Runnable onClick) {
        mLearnMoreLabel = label;
        mLearnMoreAction = onClick;
        notifyChanged();
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        final View icon = holder.findViewById(android.R.id.icon);
        if (icon != null) {
            icon.setOutlineProvider(ICON_SHAPE);
            icon.setClipToOutline(true);
            final LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) icon.getLayoutParams();
            lp.gravity = mCentered ? Gravity.CENTER_HORIZONTAL : Gravity.START;
            icon.setLayoutParams(lp);
        }
        final int alignment = mCentered ? View.TEXT_ALIGNMENT_CENTER
                : View.TEXT_ALIGNMENT_VIEW_START;
        final TextView title = (TextView) holder.findViewById(android.R.id.title);
        final TextView summary = (TextView) holder.findViewById(android.R.id.summary);
        if (title != null) {
            title.setSingleLine(false);
            title.setTextAlignment(alignment);
            // Preference dims non-selectable titles; restore crisp primary ink.
            title.setTextColor(getContext().getColor(R.color.md3_text_primary));
        }
        if (summary != null) {
            summary.setTextAlignment(alignment);
            summary.setTextColor(getContext().getColor(R.color.md3_text_secondary));
            final CharSequence base = getSummary();
            if (!TextUtils.isEmpty(base) && !TextUtils.isEmpty(mLearnMoreLabel)
                    && mLearnMoreAction != null) {
                final SpannableStringBuilder sb = new SpannableStringBuilder(base);
                sb.append(' ');
                final int start = sb.length();
                sb.append(mLearnMoreLabel);
                final int accent = getContext().getColor(R.color.md3_accent);
                final Runnable action = mLearnMoreAction;
                sb.setSpan(new ClickableSpan() {
                    @Override
                    public void onClick(View widget) {
                        action.run();
                    }

                    @Override
                    public void updateDrawState(TextPaint ds) {
                        ds.setColor(accent);
                        ds.setUnderlineText(false);
                    }
                }, start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                summary.setText(sb);
                summary.setMovementMethod(LinkMovementMethod.getInstance());
                summary.setHighlightColor(Color.TRANSPARENT);
            }
        }
    }
}
