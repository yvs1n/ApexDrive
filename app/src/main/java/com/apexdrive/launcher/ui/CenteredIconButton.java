package com.apexdrive.launcher.ui;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;

import androidx.appcompat.widget.AppCompatButton;

/**
 * Button whose start icon sits next to the text, with the pair centred, as the
 * design-system buttons are drawn. A plain Button pins drawableStart to the edge.
 */
public class CenteredIconButton extends AppCompatButton {

    private final float normalSize;

    public CenteredIconButton(Context context) {
        this(context, null);
    }

    public CenteredIconButton(Context context, AttributeSet attrs) {
        this(context, attrs, androidx.appcompat.R.attr.buttonStyle);
    }

    public CenteredIconButton(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        normalSize = getTextSize();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        Drawable start = getCompoundDrawablesRelative()[0];
        if (start == null) return;
        CharSequence text = getText();
        float textWidth = text == null ? 0 : getPaint().measureText(text.toString());
        int space = getMeasuredWidth() - start.getIntrinsicWidth() - getCompoundDrawablePadding();
        float normalWidth = textWidth * normalSize / getTextSize();
        float size = Math.max(Math.min(normalSize, 13 * getResources().getDisplayMetrics().density),
                normalSize * Math.min(1, (space - 4) / Math.max(1f, normalWidth)));
        boolean changed = Math.abs(getTextSize() - size) > .5f;
        if (changed) setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
        int side = Math.max(0, (space - (int) Math.ceil(normalWidth * size / normalSize)) / 2);
        if (changed || side != getPaddingLeft() || side != getPaddingRight()) {
            setPadding(side, getPaddingTop(), side, getPaddingBottom());
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }
}
