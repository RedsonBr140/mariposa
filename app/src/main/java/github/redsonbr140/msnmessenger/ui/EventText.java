package github.redsonbr140.msnmessenger.ui;

import android.content.Context;
import android.text.TextUtils;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.core.ContactWatch.Change;
import github.redsonbr140.msnmessenger.core.PlusText;
import github.redsonbr140.msnmessenger.core.Presence;

/** Something a contact did, in words that follow the contact's name. */
public final class EventText {
    private EventText() { }

    /** For notifications. */
    public static String plain(Context context, Change c) { return text(context, c, PlusText.plainName(c.value)).toString(); }

    /** With colours and emoticons. */
    static CharSequence formatted(Context context, Change c) { return text(context, c, Emoticons.formatSmall(context, c.value)); }

    private static CharSequence text(Context context, Change c, CharSequence value) {
        switch (c.kind) {
            case SIGNED_IN:
                Presence p = Presence.valueOf(c.value);
                return p == Presence.ONLINE ? context.getString(R.string.events_signed_in) : fill(context, R.string.events_signed_in_as, context.getString(Status.text(p)));
            case SIGNED_OUT: return context.getString(R.string.events_signed_out);
            case STATUS: return fill(context, R.string.events_status, context.getString(Status.text(Presence.valueOf(c.value))));
            case NAME: return fill(context, R.string.events_name, value);
            default: return c.value.trim().length() == 0 ? context.getString(R.string.events_message_removed) : fill(context, R.string.events_message, value);
        }
    }

    /** Unlike getString, this keeps the formatting of the value. */
    private static CharSequence fill(Context context, int text, CharSequence value) { return TextUtils.expandTemplate(context.getText(text), value); }
}
