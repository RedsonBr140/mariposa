package github.redsonbr140.msnmessenger.ui;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.TrafficStats;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Process;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.ExpandableListView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.Avatars;
import github.redsonbr140.msnmessenger.app.ContactNames;
import github.redsonbr140.msnmessenger.app.Events;
import github.redsonbr140.msnmessenger.app.OwnPicture;
import github.redsonbr140.msnmessenger.app.Prefs;
import github.redsonbr140.msnmessenger.app.Session;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.Presence;
import github.redsonbr140.msnmessenger.core.SignInError;
import github.redsonbr140.msnmessenger.online.AdBanner;
import github.redsonbr140.msnmessenger.online.UpdateChecker;
import github.redsonbr140.msnmessenger.ui.ContactListAdapter.Mode;
import github.redsonbr140.msnmessenger.ui.ContactListAdapter.Section;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The user's own status, search, and the contacts. First tab while signed in. */
public class ContactListActivity extends BaseActivity {
    private static final int ADD = 1, STATUS = 2, SORT = 3, SETTINGS = 4, EXIT = 5, HELP = 6, ABOUT = 7, SIGN_OUT = 8, FEEDBACK = 9,
            PICTURE = 10, TRAFFIC = 11, UPDATE = 14, EVENTS = 20, CLEAN_UP = 21, LOCK = 40;
    private static final int PICK_PHOTO = 2, TAKE_PHOTO = 9;
    private static final List<Presence> CHOICES = Arrays.asList(Presence.ONLINE, Presence.BUSY, Presence.AWAY, Presence.HIDDEN);
    /** Status changes arrive in bursts after signing in. */
    private static final long REFRESH_DELAY = 200;

    private final Handler handler = new Handler();
    private final Runnable refresh = this::refreshContacts;
    private final Set<String> expanded = new HashSet<String>();
    private ContactActions actions;
    private ContactListAdapter adapter;
    private ExpandableListView list;
    private EditText search;
    private View adStrip;
    private ImageView adFooter;
    private String searching = "";
    private long trafficAtSignIn;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.contact_list);
        actions = new ContactActions(this);
        trafficAtSignIn = traffic();

        int[] statusViews = { R.id.icon, R.id.icon_image };
        for (int id : statusViews) findViewById(id).setOnClickListener(v -> chooseStatus());
        findViewById(R.id.nickname).setOnClickListener(v -> editProfile(R.id.modify_et_nickname));
        findViewById(R.id.profile).setOnClickListener(v -> editProfile(R.id.modify_et_profile));
        findViewById(R.id.profile).setSelected(true);   // keeps the marquee moving
        findViewById(R.id.add).setOnClickListener(v -> add());

        search = (EditText) findViewById(R.id.serach);
        search.setFocusableInTouchMode(false);
        search.setOnTouchListener((v, event) -> { search.setFocusableInTouchMode(true); search.requestFocus(); return false; });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable text) {
                searching = text.toString().trim();
                expanded.clear();
                refreshContacts();
            }
        });

        list = (ExpandableListView) findViewById(R.id.main_contact_explist);
        LinearLayout footer = (LinearLayout) getLayoutInflater().inflate(R.layout.addnew_layout, null);
        adFooter = (ImageView) footer.findViewById(R.id.adImage_2);
        adFooter.setVisibility(View.GONE);
        adStrip = findViewById(R.id.adView);
        adFooter.setOnClickListener(v -> adStrip.performClick());
        list.addFooterView(footer, null, false);
        adapter = new ContactListAdapter(this);
        list.setAdapter(adapter);
        list.setOnGroupClickListener((parent, view, group, id) -> { groupClicked(group); return true; });
        list.setOnChildClickListener((parent, view, group, child, id) -> { contactClicked(adapter.getChild(group, child)); return true; });
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            long packed = list.getExpandableListPosition(position);
            int kind = ExpandableListView.getPackedPositionType(packed);
            if (kind == ExpandableListView.PACKED_POSITION_TYPE_NULL) return false;
            Section section = adapter.getGroup(ExpandableListView.getPackedPositionGroup(packed));
            if (kind == ExpandableListView.PACKED_POSITION_TYPE_CHILD)
                contactMenu(section, section.contacts.get(ExpandableListView.getPackedPositionChild(packed)));
            else groupMenu(section);
            return true;
        });
        adStrip.getViewTreeObserver().addOnGlobalLayoutListener(this::placeAd);
        AdBanner.attach(this, adStrip, (ImageView) findViewById(R.id.adImage));

        listen(new Events.Adapter() {
            @Override public void onSignInProgress(SignInStep step) { showProgress(); }
            @Override public void onSignedIn() { trafficAtSignIn = traffic(); refreshAll(); }
            @Override public void onSignedOut(SignInError error, String detail) {
                refreshAll();
                if (error == SignInError.NETWORK && app.session.failures() == 1) notice(getString(R.string.connerror));
            }
            @Override public void onContactListChanged() { later(); }
            @Override public void onContactChanged(Contact c) { if (c.email.equals(app.account())) showSelf(); else later(); }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        refreshAll();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(refresh);
        super.onDestroy();
    }

    private void later() {
        handler.removeCallbacks(refresh);
        handler.postDelayed(refresh, REFRESH_DELAY);
    }

    private void refreshAll() {
        showSelf();
        showProgress();
        refreshContacts();
    }

    // Header

    private void showSelf() {
        Contact self = app.msn.self();
        Presence presence = app.session.presence();
        boolean connected = app.session.state() == Session.State.SIGNED_IN;
        text(R.id.nickname).setText(self == null ? app.account() : Emoticons.formatSmall(this, ContactNames.name(self)));
        String message = self == null ? "" : ContactNames.message(self);
        // Blank, so that there is something to tap.
        text(R.id.profile).setText(message.trim().length() == 0 ? "              " : Emoticons.formatSmall(this, message));
        String status = getString(Status.text(presence));
        if (connected && app.statuses.active() != null) status = app.statuses.active().name;
        text(R.id.online_status).setText(SpareFont.plain(connected ? "(" + status + ")" : status));
        ((ImageView) findViewById(R.id.icon)).setImageResource(Status.headerFrame(presence));
        Avatars.load((ImageView) findViewById(R.id.icon_image), app.account());
    }

    private void showProgress() {
        Events.Adapter.SignInStep step = app.session.step();
        View strip = findViewById(R.id.updateView);
        strip.setVisibility(step == null ? View.INVISIBLE : View.VISIBLE);
        if (step == null) return;
        strip.getBackground().mutate().setAlpha(100);
        int label = step == Events.Adapter.SignInStep.SYNCING ? R.string.onSync
                : step == Events.Adapter.SignInStep.LOADING_CONTACTS ? R.string.onPullingContactList : R.string.onLogin;
        text(R.id.progresstext).setText(label);
    }

    private TextView text(int id) { return (TextView) findViewById(id); }

    private void chooseStatus() {
        hideSearchKeyboard();
        String[] labels = { getString(R.string.state_str_free), getString(R.string.state_str_busy), getString(R.string.state_str_away), getString(R.string.state_str_dispaly_offline) };
        new StatusPresets(this).choose(labels, Math.max(0, CHOICES.indexOf(app.session.chosenPresence())), which -> {
            app.session.setPresence(CHOICES.get(which));
            showSelf();
        });
    }

    private void editProfile(int focus) {
        Contact self = app.msn.self();
        if (self == null || !app.msn.isSignedIn()) { notice(getString(R.string.state_offline)); return; }
        hideSearchKeyboard();
        LinearLayout form = (LinearLayout) getLayoutInflater().inflate(R.layout.modify_profile, null);
        ((TextView) form.getChildAt(0)).setText(R.string.shell_edit_name);
        ((TextView) form.findViewById(R.id.modify_tv_num)).setText(R.string.shell_edit_message);
        EditText name = (EditText) form.findViewById(R.id.modify_et_nickname), message = (EditText) form.findViewById(R.id.modify_et_profile);
        String oldName = app.statuses.ownName(self), oldMessage = self.personalMessage == null ? "" : self.personalMessage;
        name.setText(oldName);
        message.setText(oldMessage);
        form.findViewById(focus).requestFocus();
        new PlusEditor(this, form);
        findViewById(R.id.nickname).setClickable(false);
        findViewById(R.id.profile).setClickable(false);
        AlertDialog dialog = new MsnDialog(this, R.string.contact_profile, R.drawable.pop_icon_modify).view(form)
                .positive(R.string.dialog_str_ensure, () -> {
                    String newName = name.getText().toString().trim(), newMessage = message.getText().toString().trim();
                    if (newName.length() > 0 && !newName.equals(oldName)) app.session.setDisplayName(newName);
                    if (!newMessage.equals(oldMessage)) app.session.setPersonalMessage(newMessage);
                    showSelf();
                })
                .negative(R.string.cancel, null)
                .onDismiss(() -> {
                    findViewById(R.id.nickname).setClickable(true);
                    findViewById(R.id.profile).setClickable(true);
                }).show();
        own(dialog);
    }

    // Contacts

    private Mode mode() {
        return searching.length() > 0 ? Mode.SEARCH : app.prefs.is(Prefs.ONLY_ONLINE, false) ? Mode.ONLINE_ONLY
                : app.prefs.is(Prefs.SORT_BY_STATE, false) ? Mode.BY_STATUS : Mode.BY_GROUP;
    }

    private void refreshContacts() {
        handler.removeCallbacks(refresh);
        adapter.update(mode(), searching, app.msn.contacts(), app.msn.groups());
        for (int i = 0; i < adapter.getGroupCount(); i++) {
            if (searching.length() > 0 || expanded.contains(adapter.getGroup(i).key)) list.expandGroup(i); else list.collapseGroup(i);
        }
        placeAd();
    }

    private void groupClicked(int group) {
        hideSearchKeyboard();
        String key = adapter.getGroup(group).key;
        if (list.isGroupExpanded(group)) {
            list.collapseGroup(group);
            expanded.remove(key);
        } else {
            list.expandGroup(group);
            expanded.add(key);
            list.setSelectionFromTop(list.getFlatListPosition(ExpandableListView.getPackedPositionForGroup(group)), 0);
        }
        placeAd();
    }

    private void contactClicked(Contact c) {
        if (c.email.equals(app.account())) ContactInfoActivity.start(this, c.email);
        else if (c.blocked) Toast.makeText(this, R.string.blockcontact, Toast.LENGTH_SHORT).show();
        else ConversationActivity.start(this, c.email);
    }

    private void contactMenu(Section section, Contact c) {
        String[] labels = { getString(R.string.shell_start_chat), getString(R.string.shell_view_profile), getString(R.string.shell_view_history),
                getString(c.blocked ? R.string.remove_block : R.string.block), getString(R.string.shell_move_to_group), getString(R.string.nickname_set), getString(R.string.shell_delete),
                getString(R.string.alerts_menu), getString(R.string.events_title) };
        new MsnDialog(this, ContactNames.plain(c), R.drawable.pop_icon_choose).items(labels, which -> {
            switch (which) {
                case 0: contactClicked(c); break;
                case 1: ContactInfoActivity.start(this, c.email); break;
                case 2: HistoryActivity.start(this, c.email); break;
                case 3: actions.toggleBlock(c); break;
                case 4: actions.move(c, section.group != null ? section.group.id : c.groupIds.isEmpty() ? null : c.groupIds.get(0)); break;
                case 5: if (c.email.equals(app.account())) editProfile(R.id.modify_et_nickname); else actions.nickname(c); break;
                case 7: AlertsDialog.show(this, c); break;
                case 8: EventHistoryActivity.start(this, c.email); break;
                default: actions.delete(c, () -> { });
            }
        }).show();
    }

    private void groupMenu(Section section) {
        String[] labels = section.group == null ? new String[] { getString(R.string.shell_add_group) }
                : new String[] { getString(R.string.shell_add_group), getString(R.string.shell_rename_group), getString(R.string.shell_delete_group) };
        new MsnDialog(this, section.name, R.drawable.pop_icon_choose).items(labels, which -> {
            if (which == 0) actions.addGroup();
            else if (which == 1) actions.renameGroup(section.group);
            else actions.deleteGroup(section.group);
        }).show();
    }

    private void add() {
        hideSearchKeyboard();
        startActivity(new Intent(this, AddRosterActivity.class));
    }

    private void hideSearchKeyboard() {
        search.clearFocus();
        hideKeyboard(search);
    }

    /** The banner stays at the bottom while the list is short, and follows the last contact when it is not. */
    private void placeAd() {
        if (adStrip.getVisibility() == View.GONE) { if (adFooter.getVisibility() != View.GONE) adFooter.setVisibility(View.GONE); return; }
        Drawable banner = ((ImageView) findViewById(R.id.adImage)).getDrawable();
        int available = findViewById(R.id.blankBack).getHeight() - adStrip.getHeight();
        if (banner == null || available <= 0) return;
        boolean fits = contentHeight(available) <= available;
        if (fits == (adStrip.getVisibility() == View.VISIBLE)) return;
        adStrip.setVisibility(fits ? View.VISIBLE : View.INVISIBLE);
        // A drawable cannot be shared by two views, since each sets its bounds.
        adFooter.setImageDrawable(fits ? null : banner.getConstantState() == null ? banner : banner.getConstantState().newDrawable(getResources()));
        adFooter.setVisibility(fits ? View.GONE : View.VISIBLE);
    }

    private int contentHeight(int enough) {
        int header = 0, row = 0, total = 0;
        for (int i = 0; i < adapter.getGroupCount() && total <= enough; i++) {
            if (header == 0) header = measured(adapter.getGroupView(i, false, null, list));
            total += searching.length() > 0 ? 0 : header;
            if (!list.isGroupExpanded(i) || adapter.getChildrenCount(i) == 0) continue;
            if (row == 0) row = measured(getLayoutInflater().inflate(R.layout.contact_list_childitem, null));
            total += row * adapter.getChildrenCount(i);
        }
        return total;
    }

    private static int measured(View view) {
        view.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        return view.getMeasuredHeight();
    }

    // Own picture

    private void changePicture() {
        new MsnDialog(this, R.string.modify_icon, R.drawable.pop_icon_choose)
                .items(new String[] { getString(R.string.open_file), getString(R.string.photo) }, which -> { if (which == 0) pickPhoto(); else takePhoto(); }).show();
    }

    private void pickPhoto() {
        try { startActivityForResult(Intent.createChooser(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), getString(R.string.modify_icon)), PICK_PHOTO); }
        catch (ActivityNotFoundException e) { notice(getString(R.string.shell_no_app)); }
    }

    private void takePhoto() {
        if (Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState()))
            startActivityForResult(new Intent(this, ConversationCameraActivity.class), TAKE_PHOTO);
        else Toast.makeText(this, R.string.check_sd, Toast.LENGTH_LONG).show();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PICK_PHOTO) {
            if (data != null && data.getData() != null) usePhoto(data.getData());
            else Toast.makeText(this, R.string.changeiconnotchoosefile, Toast.LENGTH_LONG).show();
        } else if (request == TAKE_PHOTO && data != null && data.getStringExtra("path") != null) usePhoto(Uri.fromFile(new File(data.getStringExtra("path"))));
    }

    private void usePhoto(Uri photo) {
        OwnPicture.set(this, photo, ok -> { if (!ok) Toast.makeText(getApplicationContext(), R.string.changeiconfiletypeerror, Toast.LENGTH_LONG).show(); });
    }

    // Menu

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, ADD, 0, R.string.add_roster).setIcon(R.drawable.menu_contact);
        menu.add(0, STATUS, 0, R.string.contact_state).setIcon(R.drawable.menu_state);
        menu.add(0, PICTURE, 0, R.string.changeicon).setIcon(R.drawable.menu_change);
        menu.add(0, SETTINGS, 0, R.string.settings).setIcon(R.drawable.menu_contact_settings);
        menu.add(0, EXIT, 0, R.string.exit).setIcon(R.drawable.login_menu_exit);
        menu.add(0, LOCK, 0, R.string.lock_now);
        menu.add(0, SORT, 0, R.string.contact_sort);
        menu.add(0, EVENTS, 0, R.string.events_title);
        menu.add(0, CLEAN_UP, 0, R.string.cleanup_title);
        menu.add(0, UPDATE, 0, R.string.contact_checkUpdate);
        menu.add(0, FEEDBACK, 0, R.string.feedback);
        menu.add(0, TRAFFIC, 0, R.string.showbytes);
        menu.add(0, SIGN_OUT, 0, R.string.contact_logout);
        menu.add(0, HELP, 0, R.string.help);
        menu.add(0, ABOUT, 0, R.string.about);
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        hideSearchKeyboard();
        switch (item.getItemId()) {
            case ADD: add(); return true;
            case STATUS: chooseStatus(); return true;
            case PICTURE: changePicture(); return true;
            case SETTINGS: startActivity(new Intent(this, SettingsActivity.class)); return true;
            case EXIT: ((MainActivity) getParent()).askToQuit(); return true;
            case LOCK: lockNow(); return true;
            case SORT: chooseSorting(); return true;
            case EVENTS: EventHistoryActivity.start(this, null); return true;
            case CLEAN_UP: startActivity(new Intent(this, CleanUpActivity.class)); return true;
            case UPDATE: UpdateChecker.check(this, true); return true;
            case FEEDBACK: CommonMenu.feedback(this); return true;
            case TRAFFIC: showTraffic(); return true;
            case SIGN_OUT:
                new MsnDialog(this, R.string.contact_logout, R.drawable.dialog_title_is).message(R.string.are_you_sure_logout)
                        .positive(R.string.dialog_str_ensure, () -> ((MainActivity) getParent()).signOut()).negative(R.string.cancel, null).show();
                return true;
            case HELP: CommonMenu.help(this); return true;
            case ABOUT: CommonMenu.about(this); return true;
            default: return super.onOptionsItemSelected(item);
        }
    }

    private void chooseSorting() {
        new MsnDialog(this, R.string.contact_sort, R.drawable.pop_icon_choose)
                .items(new String[] { getString(R.string.sort_group), getString(R.string.sort_state) }, which -> {
                    app.prefs.set(Prefs.SORT_BY_STATE, which == 1);
                    app.prefs.set(Prefs.ONLY_ONLINE, false);
                    expanded.clear();
                    refreshContacts();
                }).show();
    }

    private void showTraffic() {
        long now = traffic();
        String message = now < 0 ? getString(R.string.shell_no_traffic) : getString(R.string.shell_traffic, Math.max(0, now - Math.max(0, trafficAtSignIn)) / 1024);
        new MsnDialog(this, R.string.currentbytes, R.drawable.pop_icon_about).message(message).positive(R.string.dialog_str_ensure, null).show();
    }

    /** Bytes this app has sent and received since the phone started, or negative where Android does not count them. */
    private static long traffic() {
        long received = TrafficStats.getUidRxBytes(Process.myUid()), sent = TrafficStats.getUidTxBytes(Process.myUid());
        return received < 0 || sent < 0 ? -1 : received + sent;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() != MotionEvent.ACTION_DOWN) return super.onTouchEvent(event);
        hideKeyboard(search);
        return true;
    }

    @Override protected void applyNightMode(boolean night) {
        int color = night ? Color.WHITE : Color.BLACK;
        if (night) findViewById(R.id.Liner1).setBackgroundColor(Color.BLACK); else background(R.drawable.login_title_56, R.id.Liner1);
        background(night ? R.drawable.sreachedittext_style_night : R.drawable.sreachedittext_style, R.id.serach);
        background(night ? R.drawable.add_linkman_style_night : R.drawable.add_linkman_style, R.id.add);
        background(night ? R.drawable.serach_bg_night : R.drawable.serach_bg, R.id.serach_L);
        findViewById(R.id.blankBack).setBackgroundColor(night ? Color.BLACK : Color.TRANSPARENT);
        textColor(color, R.id.serach, R.id.online_status, R.id.profile, R.id.nickname);
        list.setCacheColorHint(night ? Color.BLACK : Color.WHITE);
        list.setDivider(new ColorDrawable(night ? Color.BLACK : Color.TRANSPARENT));
        list.setDividerHeight(night ? 1 : 0);
    }
}
