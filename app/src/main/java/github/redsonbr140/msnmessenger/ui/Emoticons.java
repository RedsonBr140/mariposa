package github.redsonbr140.msnmessenger.ui;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.ImageSpan;
import android.util.Patterns;
import android.util.SparseArray;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.core.Outgoing;
import github.redsonbr140.msnmessenger.core.PlusText;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** MSN text codes such as :) and (L), and their images. Codes are matched without regard to case. */
public final class Emoticons {
    /** Codes offered in the emoticon grid; position n matches image n. */
    static final String[] GRID_CODES = {
        ":)", ":D", ";)", ":-o", ":p", "(H)", ":@", ":s", ":$", ":(",
        ":'(", ":|", "(a)", "8o|", "8-|", "+o(", "<o)", "|-)", "*-)", ":-#",
        ":-*", "^o)", "8-)", "(l)", "(u)", "(M)", "(@)", "(&)", "(sn)", "(bah)",
        "(S)", "(*)", "(#)", "(R)", "({)", "(})", "(k)", "(F)", "(W)", "(0)",
    };

    /** 32-pixel images, for messages and the grid. */
    static final int[] LARGE = {
        R.drawable.ee_1, R.drawable.ee_2, R.drawable.ee_3, R.drawable.ee_4, R.drawable.ee_5,
        R.drawable.ee_6, R.drawable.ee_7, R.drawable.ee_8, R.drawable.ee_9, R.drawable.ee_10,
        R.drawable.ee_11, R.drawable.ee_12, R.drawable.ee_13, R.drawable.ee_14, R.drawable.ee_15,
        R.drawable.ee_16, R.drawable.ee_17, R.drawable.ee_18, R.drawable.ee_19, R.drawable.ee_20,
        R.drawable.ee_21, R.drawable.ee_22, R.drawable.ee_23, R.drawable.ee_24, R.drawable.ee_25,
        R.drawable.ee_26, R.drawable.ee_27, R.drawable.ee_28, R.drawable.ee_29, R.drawable.ee_30,
        R.drawable.ee_31, R.drawable.ee_32, R.drawable.ee_33, R.drawable.ee_34, R.drawable.ee_35,
        R.drawable.ee_36, R.drawable.ee_37, R.drawable.ee_38, R.drawable.ee_39, R.drawable.ee_40,
    };

    /** 20-pixel images, for single-line summaries. */
    private static final int[] SMALL = {
        R.drawable.e_1, R.drawable.e_2, R.drawable.e_3, R.drawable.e_4, R.drawable.e_5,
        R.drawable.e_6, R.drawable.e_7, R.drawable.e_8, R.drawable.e_9, R.drawable.e_10,
        R.drawable.e_11, R.drawable.e_12, R.drawable.e_13, R.drawable.e_14, R.drawable.e_15,
        R.drawable.e_16, R.drawable.e_17, R.drawable.e_18, R.drawable.e_19, R.drawable.e_20,
        R.drawable.e_21, R.drawable.e_22, R.drawable.e_23, R.drawable.e_24, R.drawable.e_25,
        R.drawable.e_26, R.drawable.e_27, R.drawable.e_28, R.drawable.e_29, R.drawable.e_30,
        R.drawable.e_31, R.drawable.e_32, R.drawable.e_33, R.drawable.e_34, R.drawable.e_35,
        R.drawable.e_36, R.drawable.e_37, R.drawable.e_38, R.drawable.e_39, R.drawable.e_40,
    };

    /** Alternative spellings: the code, then the grid code it stands for. */
    private static final String[][] ALIASES = {
        { ":-)", ":)" }, { ":-d", ":D" }, { ";-)", ";)" }, { ":o", ":-o" }, { ":-p", ":p" }, { ":-@", ":@" }, { ":-s", ":s" },
        { ":-$", ":$" }, { ":-(", ":(" }, { ":-|", ":|" }, { "(o)", "(0)" },
        { "*red+u", "(M)" }, { "*unicef", "(M)" }, { "*wwf", "(M)" }, { "*oxfam", "(M)" }, { "*one", "(M)" }, { "*care", "(M)" },
        { "*mssoc", "(M)" }, { "*help", "(M)" }, { "*hsus", "(M)" }, { "*bgca", "(M)" }, { "*sierra", "(M)" }, { "*acs", "(M)" },
        { "*mod", "(M)" }, { "*naf", "(M)" },
    };

    private static final Map<String, Integer> INDEX = new HashMap<String, Integer>();
    private static final Pattern CODES;
    /** By image resource. Main thread only. */
    private static final SparseArray<Drawable> CACHE = new SparseArray<Drawable>();

    static {
        for (int i = 0; i < GRID_CODES.length; i++) INDEX.put(GRID_CODES[i].toLowerCase(Locale.US), i);
        for (String[] a : ALIASES) INDEX.put(a[0], INDEX.get(a[1].toLowerCase(Locale.US)));
        List<String> codes = new ArrayList<String>(INDEX.keySet());
        Collections.sort(codes, (a, b) -> b.length() - a.length()); // longest first, so the longest code wins
        StringBuilder regex = new StringBuilder();
        for (String c : codes) regex.append(regex.length() == 0 ? "" : "|").append(Pattern.quote(c));
        CODES = Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE);
    }

    private Emoticons() { }

    /** Message text with large images, each followed by a space as in the original. Null becomes "". */
    public static CharSequence format(Context context, String text) { return text == null ? "" : format(context, PlusFormat.spans(PlusText.message(text)), LARGE, true); }

    /** A name or personal message with small images. Null becomes "". */
    public static CharSequence formatSmall(Context context, String text) { return text == null ? "" : format(context, PlusFormat.spans(PlusText.name(text)), SMALL, false); }

    /** Message text with small images, for the chat list. Null becomes "". */
    public static CharSequence formatSummary(Context context, String text) { return text == null ? "" : format(context, PlusFormat.spans(PlusText.message(text)), SMALL, false); }

    /** Draws the codes, then takes out what /noicon and /text put into codes that must stay text. */
    private static CharSequence format(Context context, CharSequence text, int[] images, boolean spaced) {
        CharSequence drawn = draw(context, text, images, spaced);
        SpannableStringBuilder out = null;
        for (int i = drawn.length() - 1; i > 0; i--) {
            if (!Outgoing.isMark(drawn, i)) continue;
            if (out == null) out = new SpannableStringBuilder(drawn);
            out.delete(i, i + 1);
        }
        return out == null ? drawn : out;
    }

    private static CharSequence draw(Context context, CharSequence text, int[] images, boolean spaced) {
        Matcher m = CODES.matcher(text);
        if (!m.find()) return text;
        boolean[] link = links(text);
        SpannableStringBuilder out = new SpannableStringBuilder(text);
        int added = 0;
        do {
            if (link[m.start()]) continue;
            int image = images[INDEX.get(m.group().toLowerCase(Locale.US))];
            int end = m.end() + added;
            out.setSpan(new ImageSpan(drawable(context, image)), m.start() + added, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (spaced) { out.insert(end, " "); added++; }
        } while (m.find());
        return out;
    }

    /** Marks the characters that are part of a web address, where a code must stay text. */
    private static boolean[] links(CharSequence text) {
        boolean[] link = new boolean[text.length()];
        Matcher m = Patterns.WEB_URL.matcher(text);
        while (m.find()) if (m.group().contains("/")) Arrays.fill(link, m.start(), m.end(), true);
        return link;
    }

    private static Drawable drawable(Context context, int id) {
        Drawable d = CACHE.get(id);
        if (d == null) {
            d = context.getApplicationContext().getResources().getDrawable(id);
            d.setBounds(0, 0, d.getIntrinsicWidth(), d.getIntrinsicHeight());
            CACHE.put(id, d);
        }
        return d;
    }
}
