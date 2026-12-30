package github.redsonbr140.msnmessenger.ui;

import android.view.View;
import android.widget.CheckBox;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.ContactAlerts;
import github.redsonbr140.msnmessenger.app.ContactNames;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.ContactWatch.Kind;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

/** Chooses what to be told about one contact, and how. */
final class AlertsDialog {
    private static final int[][] OPTIONS = {
            { R.id.alerts_signed_in, ContactAlerts.bit(Kind.SIGNED_IN) }, { R.id.alerts_signed_out, ContactAlerts.bit(Kind.SIGNED_OUT) },
            { R.id.alerts_status, ContactAlerts.bit(Kind.STATUS) }, { R.id.alerts_name, ContactAlerts.bit(Kind.NAME) },
            { R.id.alerts_message, ContactAlerts.bit(Kind.MESSAGE) },
            { R.id.alerts_notify, ContactAlerts.NOTIFY }, { R.id.alerts_sound, ContactAlerts.SOUND },
    };
    private static final int MEANS = ContactAlerts.NOTIFY | ContactAlerts.SOUND;

    private AlertsDialog() { }

    static void show(BaseActivity screen, Contact contact) {
        int current = ContactAlerts.get(contact), initial = current == 0 ? MEANS : current;
        View form = screen.getLayoutInflater().inflate(R.layout.alerts_dialog, null);
        for (int[] o : OPTIONS) ((CheckBox) form.findViewById(o[0])).setChecked((initial & o[1]) != 0);
        new MsnDialog(screen, screen.getString(R.string.alerts_title, ContactNames.plain(contact)), R.drawable.pop_icon_choose).view(form)
                .positive(R.string.dialog_str_ensure, () -> {
                    int chosen = 0;
                    for (int[] o : OPTIONS) if (((CheckBox) form.findViewById(o[0])).isChecked()) chosen |= o[1];
                    // Without an event, or without a way to tell, there is no alert.
                    ContactAlerts.set(contact, (chosen & MEANS) == 0 || (chosen & ~MEANS) == 0 ? 0 : chosen);
                }).negative(R.string.cancel, null).show();
    }
}
