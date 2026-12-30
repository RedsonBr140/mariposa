package github.redsonbr140.msnmessenger.ui;

import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;

import github.redsonbr140.msnmessenger.core.PlusText;

/** Turns Messenger Plus! formatting into text that a TextView draws with its colours and styles. */
final class PlusFormat {
    private interface Maker { Object span(int value); }

    private PlusFormat() { }

    static CharSequence spans(PlusText p) {
        SpannableString s = new SpannableString(SpareFont.drawable(p.text));
        apply(s, p.style, PlusText.BOLD | PlusText.ITALIC, v -> new StyleSpan(v == PlusText.BOLD ? Typeface.BOLD
                : v == PlusText.ITALIC ? Typeface.ITALIC : Typeface.BOLD_ITALIC));
        apply(s, p.style, PlusText.UNDERLINE, v -> new UnderlineSpan());
        apply(s, p.style, PlusText.STRIKE, v -> new StrikethroughSpan());
        apply(s, p.colour, -1, v -> new ForegroundColorSpan(v));
        apply(s, p.background, -1, v -> new BackgroundColorSpan(v));
        SpareFont.apply(s);
        return s;
    }

    /** One span for each stretch of equal, non-zero values. */
    private static void apply(SpannableString s, int[] values, int mask, Maker maker) {
        for (int i = 0, end; i < values.length; i = end) {
            int value = values[i] & mask;
            for (end = i + 1; end < values.length && (values[end] & mask) == value; ) end++;
            if (value != 0) s.setSpan(maker.span(value), i, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }
}
