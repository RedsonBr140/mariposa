package github.redsonbr140.msnmessenger.ui;

import android.text.InputFilter;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.App;
import github.redsonbr140.msnmessenger.app.Statuses;
import github.redsonbr140.msnmessenger.core.Presence;
import github.redsonbr140.msnmessenger.core.StatusPreset;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The dialogs of the personalized statuses: choosing one together with the usual statuses, the list, and the form. */
final class StatusPresets {
    private static final Presence[] PRESENCES = { Presence.ONLINE, Presence.BUSY, Presence.BE_RIGHT_BACK, Presence.AWAY, Presence.ON_PHONE, Presence.LUNCH };
    private static final int[] MINUTES = { 0, 5, 15, 30, 45, 60, 90, 120, 180, 240, 480, 720, 1440 };
    private static final int MAX_NAME = 30, MAX_TAG = 40, MAX_REPLY = 300;

    private final BaseActivity screen;
    private final Statuses statuses = App.get().statuses;

    StatusPresets(BaseActivity screen) { this.screen = screen; }

    /** usual: the labels of the standard statuses, whose choice goes to picked. */
    void choose(String[] usual, int selected, MsnDialog.Choice picked) {
        List<StatusPreset> presets = statuses.presets();
        List<CharSequence> labels = new ArrayList<CharSequence>(Arrays.<CharSequence>asList(usual));
        StatusPreset active = statuses.active();
        if (active != null) selected = -1;
        for (StatusPreset p : presets) {
            if (active != null && active.id.equals(p.id)) selected = labels.size();
            labels.add(label(p));
        }
        MsnDialog dialog = new MsnDialog(screen, R.string.update_online_status, R.drawable.pop_icon_choose)
                .singleChoice(labels.toArray(new CharSequence[labels.size()]), selected, which -> {
                    if (which < usual.length) picked.onChosen(which);
                    else if (!statuses.activate(presets.get(which - usual.length))) screen.notice(screen.getString(R.string.statuses_not_connected));
                }).positive(R.string.statuses_manage, () -> manage());
        if (active != null) dialog.negative(R.string.statuses_turn_off, () -> statuses.turnOff());
        dialog.show();
    }

    private CharSequence label(StatusPreset p) { return SpareFont.plain(p.name + " (" + text(p.presence) + ")"); }

    private String text(Presence p) { return screen.getString(p == Presence.LUNCH ? R.string.statuses_lunch : Status.text(p)); }

    private String duration(int minutes) {
        return minutes == 0 ? screen.getString(R.string.statuses_no_limit) : minutes < 60 || minutes % 60 != 0 ? screen.getString(R.string.statuses_minutes, minutes)
                : screen.getString(R.string.statuses_hours, minutes / 60);
    }

    private void manage() {
        List<StatusPreset> presets = statuses.presets();
        CharSequence[] labels = new CharSequence[presets.size() + 1];
        for (int i = 0; i < presets.size(); i++) labels[i] = label(presets.get(i));
        labels[presets.size()] = screen.getString(R.string.statuses_new);
        new MsnDialog(screen, R.string.statuses_manage, R.drawable.pop_icon_choose).items(labels, which -> {
            if (which < presets.size()) edit(presets.get(which), false);
            else edit(new StatusPreset(String.valueOf(System.currentTimeMillis()), "", Presence.BUSY, "", "", "", 0), true);
        }).show();
    }

    private void edit(StatusPreset p, boolean fresh) {
        View form = screen.getLayoutInflater().inflate(R.layout.status_preset, null);
        // The profile form, with its formatting buttons, for the tag and the message.
        ((TextView) ((ViewGroup) form.findViewById(R.id.status_texts)).getChildAt(0)).setText(R.string.statuses_tag);
        ((TextView) form.findViewById(R.id.modify_tv_num)).setText(R.string.statuses_message);
        EditText name = field(form, R.id.status_name, p.name, MAX_NAME), tag = field(form, R.id.modify_et_nickname, p.tag, MAX_TAG),
                message = field(form, R.id.modify_et_profile, p.message, 0), reply = field(form, R.id.status_reply, p.reply, MAX_REPLY);
        new PlusEditor(screen, form);
        int[] chosen = { Math.max(0, Arrays.asList(PRESENCES).indexOf(p.presence)), Math.max(0, Arrays.binarySearch(MINUTES, p.minutes)) };
        String[] presences = new String[PRESENCES.length], durations = new String[MINUTES.length];
        for (int i = 0; i < presences.length; i++) presences[i] = text(PRESENCES[i]);
        for (int i = 0; i < durations.length; i++) durations[i] = duration(MINUTES[i]);
        picker(form, R.id.status_presence, R.string.statuses_shows_as, presences, chosen, 0);
        picker(form, R.id.status_duration, R.string.statuses_duration, durations, chosen, 1);
        MsnDialog dialog = new MsnDialog(screen, fresh ? R.string.statuses_new : R.string.statuses_edit, R.drawable.pop_icon_modify).view(form)
                .positive(R.string.dialog_str_ensure, () -> {
                    StatusPreset changed = new StatusPreset(p.id, name.getText().toString(), PRESENCES[chosen[0]], tag.getText().toString(),
                            message.getText().toString(), reply.getText().toString(), MINUTES[chosen[1]]);
                    if (changed.name.length() > 0) { statuses.save(changed); return; }
                    edit(changed, fresh);   // the button has closed the form
                    Toast.makeText(screen, R.string.statuses_needs_name, Toast.LENGTH_LONG).show();
                }).negative(R.string.cancel, null);
        if (!fresh) dialog.neutral(R.string.statuses_delete, () -> delete(p));
        dialog.show();
    }

    private void delete(StatusPreset p) {
        new MsnDialog(screen, R.string.statuses_delete, R.drawable.dialog_title_is).message(screen.getString(R.string.statuses_delete_question, p.name))
                .positive(R.string.dialog_str_ensure, () -> statuses.delete(p)).negative(R.string.cancel, null).show();
    }

    private static EditText field(View form, int id, String text, int max) {
        EditText field = (EditText) form.findViewById(id);
        if (max > 0) field.setFilters(new InputFilter[] { new InputFilter.LengthFilter(max) });
        field.setText(text);
        return field;
    }

    private void picker(View form, int id, int title, String[] labels, int[] chosen, int slot) {
        Button button = (Button) form.findViewById(id);
        button.setText(labels[chosen[slot]]);
        button.setOnClickListener(v -> new MsnDialog(screen, title, R.drawable.pop_icon_choose).singleChoice(labels, chosen[slot], which -> {
            chosen[slot] = which;
            button.setText(labels[which]);
        }).show());
    }
}
