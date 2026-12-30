package github.redsonbr140.msnmessenger.ui;

import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.App;
import github.redsonbr140.msnmessenger.app.AutoAccept;
import github.redsonbr140.msnmessenger.app.ContactNames;
import github.redsonbr140.msnmessenger.app.Nicknames;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.Group;
import github.redsonbr140.msnmessenger.core.PlusText;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.util.ArrayList;
import java.util.List;

/** Changes to contacts and groups, each with its confirmation, for the contact list and contact info. */
final class ContactActions {
    private interface NameTyped { void on(String name); }

    private final BaseActivity screen;
    private final App app = App.get();

    ContactActions(BaseActivity screen) { this.screen = screen; }

    private MsnDialog prompt() { return new MsnDialog(screen, R.string.dialog_title_prompt, R.drawable.pop_icon_about); }

    /** deleted runs when the user has confirmed, before the server answers. */
    void delete(Contact contact, Runnable deleted) {
        String name = ContactNames.plain(contact);
        View view = screen.getLayoutInflater().inflate(R.layout.dialog_del_contact, null);
        CheckBox block = (CheckBox) view.findViewById(R.id.dialog_del_ck_block);
        block.setText(R.string.shell_also_block);
        prompt().message(screen.getString(R.string.shell_delete_contact, name)).view(view)
                .positive(R.string.dialog_str_ensure, () -> {
                    if (block.isChecked()) app.msn.setBlocked(contact.email, true, (ok, error) -> { });
                    app.close(contact.email);
                    AutoAccept.set(contact, false);
                    // The result may come after contact info has closed, so it goes to whichever screen is in front.
                    app.msn.removeContact(contact.email, (ok, error) -> app.prompt(front -> {
                        if (ok) front.info(front.getString(R.string.shell_contact_deleted, name, contact.email));
                        else front.notice(front.getString(R.string.delete_user_fail));
                    }));
                    deleted.run();
                }).negative(R.string.cancel, null).show();
    }

    void toggleBlock(Contact contact) {
        boolean block = !contact.blocked;
        String name = ContactNames.plain(contact);
        prompt().message(screen.getString(block ? R.string.shell_block_contact : R.string.shell_unblock_contact, name))
                .positive(R.string.dialog_str_ensure, () -> app.msn.setBlocked(contact.email, block, screen.main((ok, error) -> {
                    if (!ok) screen.notice(screen.getString(block ? R.string.block_user_fail : R.string.shell_unblock_failed));
                })))
                .negative(R.string.alert_dialog_cancel, null).show();
    }

    /** An empty nickname brings the contact's own name back. */
    void nickname(Contact contact) {
        String current = Nicknames.get(contact);
        LinearLayout form = (LinearLayout) screen.getLayoutInflater().inflate(R.layout.modify_profile, null);
        ((TextView) form.getChildAt(0)).setText(screen.getString(R.string.nickname_label, PlusText.plainName(ContactNames.own(contact))));
        ((TextView) form.findViewById(R.id.modify_tv_num)).setText(R.string.nickname_hint);
        form.findViewById(R.id.modify_et_profile).setVisibility(View.GONE);
        EditText field = (EditText) form.findViewById(R.id.modify_et_nickname);
        field.setText(current == null ? "" : current);
        new PlusEditor(screen, form);
        new MsnDialog(screen, R.string.nickname_set, R.drawable.pop_icon_modify).view(form)
                .positive(R.string.dialog_str_ensure, () -> Nicknames.set(contact, field.getText().toString())).negative(R.string.cancel, null).show();
    }

    /** from: the group the contact was picked from, or null for "other contacts". */
    void move(Contact contact, String from) {
        List<Group> targets = new ArrayList<Group>();
        for (Group g : app.msn.groups()) if (!contact.groupIds.contains(g.id)) targets.add(g);
        List<String> labels = new ArrayList<String>();
        for (Group g : targets) labels.add(g.name);
        if (from != null) labels.add(screen.getString(R.string.otherContacts));
        if (labels.isEmpty()) { addGroup(); return; }
        new MsnDialog(screen, R.string.shell_move_to_group, R.drawable.pop_icon_choose).items(labels.toArray(new String[labels.size()]), which ->
                app.msn.moveContact(contact.email, from, which < targets.size() ? targets.get(which).id : null, groupResult())).show();
    }

    void addGroup() { askName(R.string.shell_add_group, "", name -> app.msn.addGroup(name, groupResult())); }

    void renameGroup(Group group) {
        askName(R.string.shell_rename_group, group.name, name -> { if (!name.equals(group.name)) app.msn.renameGroup(group.id, name, groupResult()); });
    }

    void deleteGroup(Group group) {
        prompt().message(screen.getString(R.string.shell_delete_group_question, group.name))
                .positive(R.string.dialog_str_ensure, () -> app.msn.removeGroup(group.id, groupResult())).negative(R.string.cancel, null).show();
    }

    private github.redsonbr140.msnmessenger.core.MsnClient.Callback groupResult() {
        return screen.main((ok, error) -> { if (!ok) screen.notice(screen.getString(R.string.shell_group_failed)); });
    }

    private void askName(int title, String current, NameTyped done) {
        LinearLayout form = (LinearLayout) screen.getLayoutInflater().inflate(R.layout.modify_profile, null);
        ((TextView) form.getChildAt(0)).setText(R.string.shell_group_name);
        form.findViewById(R.id.modify_tv_num).setVisibility(View.GONE);
        form.findViewById(R.id.modify_et_profile).setVisibility(View.GONE);
        form.findViewById(R.id.plus_bar).setVisibility(View.GONE);
        form.findViewById(R.id.plus_preview).setVisibility(View.GONE);
        EditText field = (EditText) form.findViewById(R.id.modify_et_nickname);
        field.setText(current);
        new MsnDialog(screen, title, R.drawable.pop_icon_modify).view(form).positive(R.string.dialog_str_ensure, () -> {
            String name = field.getText().toString().trim();
            if (name.length() > 0) done.on(name);
        }).negative(R.string.cancel, null).show();
    }
}
