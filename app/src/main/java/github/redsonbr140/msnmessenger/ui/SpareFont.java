package github.redsonbr140.msnmessenger.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.MetricAffectingSpan;
import android.util.SparseBooleanArray;

import github.redsonbr140.msnmessenger.app.App;

import java.util.Arrays;

/**
 * Decorative letters and symbols, popular in names, that the phone's fonts lack: Android 2.3 shows boxes and 4.x often nothing.
 * They are drawn with the bundled DejaVu Sans, and everything the phone knows stays as it is. Main thread only.
 */
public final class SpareFont {
    private static final int SIZE = 24;
    /** Below this every Android has the letters. */
    private static final int FIRST = 0x180;

    /** U+1D80 to U+1D9A are letters with a hook, which few fonts have; these are the same ones without it. */
    private static final String UNHOOKED = "bdfgklmnpr\u0283svxza\u0251de\u025b\u025c\u0259i\u0254\u0283u\u0292";

    private static Typeface font;
    /** By code point: whether the bundled font is needed, and has it. */
    private static final SparseBooleanArray needed = new SparseBooleanArray();

    private SpareFont() { }

    /** The same text and length, without letters that neither the phone nor the bundled font can draw but that have a near twin. */
    static String drawable(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x1d80 && c < 0x1d80 + UNHOOKED.length() && !isNeeded(c) && !draws(Typeface.DEFAULT, c)) text = text.replace(c, UNHOOKED.charAt(c - 0x1d80));
        }
        return text;
    }

    /** For text without formatting codes, such as a sentence with a name in it. */
    public static CharSequence plain(CharSequence text) {
        if (!(text instanceof String)) return text;
        SpannableString s = new SpannableString(drawable((String) text));
        apply(s);
        return s;
    }

    static void apply(Spannable s) {
        String text = null;
        for (int i = 0, end; i < s.length(); i = end) {
            end = i + 1;
            if (s.charAt(i) < FIRST) continue;
            if (text == null) text = s.toString();
            int start = i;
            for (end = i; end < text.length() && isNeeded(text.codePointAt(end)); ) end += Character.charCount(text.codePointAt(end));
            if (end > start) s.setSpan(new Span(font), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            else end = start + Character.charCount(text.codePointAt(start));
        }
    }

    private static boolean isNeeded(int c) {
        if (c < FIRST || Character.isWhitespace(c) || Character.isSpaceChar(c)) return false;
        switch (Character.getType(c)) {
            case Character.CONTROL: case Character.FORMAT: case Character.SURROGATE: case Character.PRIVATE_USE:
            case Character.NON_SPACING_MARK: case Character.ENCLOSING_MARK: case Character.COMBINING_SPACING_MARK: return false;
            default:
        }
        int known = needed.indexOfKey(c);
        if (known >= 0) return needed.valueAt(known);
        if (font == null) {
            try { font = Typeface.createFromAsset(App.get().getAssets(), "DejaVuSans.ttf"); }
            catch (RuntimeException e) { font = Typeface.DEFAULT; }
        }
        boolean result = !draws(Typeface.DEFAULT, c) && draws(font, c);
        needed.put(c, result);
        return result;
    }

    /** False if nothing appears, or the same as for a code that is never a character. */
    private static boolean draws(Typeface face, int c) {
        int[] drawn = pixels(face, new String(Character.toChars(c)));
        for (int p : drawn) if (p != 0) return !Arrays.equals(drawn, pixels(face, "\uffff")) && !Arrays.equals(drawn, pixels(face, "\u0378"));
        return false;
    }

    private static int[] pixels(Typeface face, String text) {
        Paint paint = new Paint();
        paint.setTypeface(face);
        paint.setTextSize(SIZE);
        paint.setColor(Color.BLACK);
        Bitmap b = Bitmap.createBitmap(SIZE * 2, SIZE * 2, Bitmap.Config.ARGB_8888);
        new Canvas(b).drawText(text, SIZE / 2, SIZE * 3 / 2, paint);
        int[] pixels = new int[b.getWidth() * b.getHeight()];
        b.getPixels(pixels, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        b.recycle();
        return pixels;
    }

    private static final class Span extends MetricAffectingSpan {
        private final Typeface face;
        Span(Typeface face) { this.face = face; }

        @Override public void updateMeasureState(TextPaint p) { set(p); }
        @Override public void updateDrawState(TextPaint p) { set(p); }

        /** The bundled font has one weight, so bold and italic are imitated. */
        private void set(TextPaint p) {
            int style = p.getTypeface() == null ? Typeface.NORMAL : p.getTypeface().getStyle();
            if ((style & Typeface.BOLD) != 0) p.setFakeBoldText(true);
            if ((style & Typeface.ITALIC) != 0) p.setTextSkewX(-0.25f);
            p.setTypeface(face);
        }
    }
}
