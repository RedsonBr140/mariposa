package github.redsonbr140.msnmessenger.ui;

import android.content.Context;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** The domain button next to an account field: CrossTalk's own and the original's five, or "other" for a complete address. */
final class Domains {
    private static final List<String> KNOWN = Arrays.asList("@crosstalk.im", "@hotmail.com", "@msn.com", "@live.com", "@live.cn", "@msn.cn");

    private Domains() { }

    static String other(Context c) { return c.getString(R.string.domain_other); }

    static String selected(TextView button) {
        String text = button.getText().toString();
        return text.length() > 0 ? text : button.getHint().toString();
    }

    static void choose(Context c, TextView button, MsnDialog.Choice done) {
        String[] labels = KNOWN.toArray(new String[KNOWN.size() + 1]);
        labels[KNOWN.size()] = other(c);
        int current = Math.max(0, Arrays.asList(labels).indexOf(selected(button)));
        new MsnDialog(c, R.string.choose_domain, R.drawable.pop_icon_choose).singleChoice(labels, current, which -> {
            button.setText(labels[which]);
            done.onChosen(which);
        }).show();
    }

    static boolean isOther(Context c, TextView button) { return selected(button).equals(other(c)); }

    /** Splits an address over the field and the button; one with an unlisted domain stays whole. */
    static void show(Context c, String email, TextView field, TextView button) {
        int at = email.indexOf('@');
        String domain = at < 0 ? "" : email.substring(at).toLowerCase(Locale.US);
        boolean known = KNOWN.contains(domain);
        button.setText(known ? domain : other(c));
        field.setText(known ? email.substring(0, at) : email);
    }

    /** The complete address, or null if what was typed is not one. */
    static String address(Context c, TextView field, TextView button) {
        String text = field.getText().toString().trim();
        if (text.indexOf('@') < 0 && !isOther(c, button)) text += selected(button);
        return text.matches("[^@\\s]+@[^@\\s]+") ? text.toLowerCase(Locale.US) : null;
    }
}
