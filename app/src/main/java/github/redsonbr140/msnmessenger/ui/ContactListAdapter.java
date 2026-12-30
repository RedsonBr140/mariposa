package github.redsonbr140.msnmessenger.ui;

import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseExpandableListAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.App;
import github.redsonbr140.msnmessenger.app.Avatars;
import github.redsonbr140.msnmessenger.app.ContactNames;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.PlusText;
import github.redsonbr140.msnmessenger.core.Group;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** The contacts, arranged by group, by status, or as the results of a search. */
final class ContactListAdapter extends BaseExpandableListAdapter {
    enum Mode { BY_GROUP, ONLINE_ONLY, BY_STATUS, SEARCH }

    static final class Section {
        /** Identifies the section between refreshes. */
        final String key;
        /** Null for sections that are not server groups. */
        final Group group;
        final String name;
        final List<Contact> contacts = new ArrayList<Contact>();
        int online;

        Section(String key, Group group, String name) { this.key = key; this.group = group; this.name = name; }

        void add(Contact c) { contacts.add(c); if (c.isOnline()) online++; }
    }

    private static final int NIGHT_DIVIDER = 0xff08080a, DAY_DIVIDER = 0xff85bcd5;

    private static final class Row { ImageView frame, picture, blocked, info; TextView name, message; View box, divider; }

    private final BaseActivity screen;
    private final Collator collator = Collator.getInstance(Locale.CHINA);   // orders Chinese by pinyin and Latin text as usual
    private List<Section> sections = new ArrayList<Section>();
    private Mode mode = Mode.BY_GROUP;

    ContactListAdapter(BaseActivity screen) { this.screen = screen; }

    void update(Mode mode, String search, Collection<Contact> contacts, Collection<Group> groups) {
        this.mode = mode;
        sections = new ArrayList<Section>();
        if (mode == Mode.SEARCH) search(search, contacts);
        else if (mode == Mode.BY_STATUS) byStatus(contacts);
        else byGroup(contacts, groups, mode == Mode.ONLINE_ONLY);
        for (Section s : sections) sort(s.contacts);
        notifyDataSetChanged();
    }

    private void byGroup(Collection<Contact> contacts, Collection<Group> groups, boolean onlineOnly) {
        for (Group g : groups) sections.add(new Section(g.id, g, g.name));
        Section others = new Section("", null, screen.getString(R.string.otherContacts));
        sections.add(others);
        Collections.sort(sections, (a, b) -> collator.compare(a.name, b.name));
        for (Contact c : contacts) {
            if (onlineOnly && !c.isOnline()) continue;
            boolean placed = false;
            for (Section s : sections) if (s.group != null && c.groupIds.contains(s.key)) { s.add(c); placed = true; }
            if (!placed) others.add(c);
        }
    }

    private void byStatus(Collection<Contact> contacts) {
        Section online = new Section("online", null, screen.getString(R.string.state_str_online));
        Section offline = new Section("offline", null, screen.getString(R.string.state_str_hide));
        for (Contact c : contacts) (c.isOnline() ? online : offline).add(c);
        sections.add(online);
        sections.add(offline);
    }

    private void search(String text, Collection<Contact> contacts) {
        Section found = new Section("search", null, "");
        String wanted = text.toUpperCase();
        for (Contact c : contacts)
            if (ContactNames.plain(c).toUpperCase().contains(wanted) || PlusText.plainName(ContactNames.own(c)).toUpperCase().contains(wanted)
                    || c.email.toUpperCase().contains(wanted)) found.add(c);
        sections.add(found);
    }

    private static final class Sortable { Contact contact; int rank; String name; }

    /** Sorts copies of status and name: contacts may change meanwhile, and sorting fails if the order does. */
    private void sort(List<Contact> contacts) {
        List<Sortable> all = new ArrayList<Sortable>();
        for (Contact c : contacts) {
            Sortable s = new Sortable();
            s.contact = c;
            s.rank = Status.rank(c.presence);
            s.name = ContactNames.plain(c);
            all.add(s);
        }
        Collections.sort(all, (a, b) -> a.rank != b.rank ? a.rank - b.rank : collator.compare(a.name, b.name));
        contacts.clear();
        for (Sortable s : all) contacts.add(s.contact);
    }

    @Override public Section getGroup(int group) { return sections.get(group); }
    @Override public Contact getChild(int group, int child) { return sections.get(group).contacts.get(child); }
    @Override public int getGroupCount() { return sections.size(); }
    @Override public int getChildrenCount(int group) { return sections.get(group).contacts.size(); }
    @Override public long getGroupId(int group) { return group; }
    @Override public long getChildId(int group, int child) { return child; }
    @Override public boolean hasStableIds() { return false; }
    @Override public boolean isChildSelectable(int group, int child) { return true; }

    @Override public View getChildView(int group, int child, boolean last, View view, ViewGroup parent) {
        if (view == null) {
            view = LayoutInflater.from(screen).inflate(R.layout.contact_list_childitem, null);
            Row row = new Row();
            row.box = view.findViewById(R.id.linearlayout_icon);
            row.divider = view.findViewById(R.id.contact_childview_divider);
            row.frame = (ImageView) view.findViewById(R.id.constact_child_icon);
            row.picture = (ImageView) view.findViewById(R.id.constact_child_image);
            row.blocked = (ImageView) view.findViewById(R.id.block);
            row.info = (ImageView) view.findViewById(R.id.friend_info);
            row.name = (TextView) view.findViewById(R.id.tv_constact_child_name);
            row.message = (TextView) view.findViewById(R.id.tv_constact_child_autograph);
            view.setTag(row);
        }
        Row row = (Row) view.getTag();
        Contact c = getChild(group, child);
        view.setSelected(false);
        row.info.setOnClickListener(v -> ContactInfoActivity.start(screen, c.email));
        row.name.setText(Emoticons.formatSmall(screen, ContactNames.name(c)));
        row.message.setText(Emoticons.formatSmall(screen, ContactNames.message(c)));
        row.frame.setImageResource(Status.rowFrame(c.presence));
        Avatars.load(row.picture, c.email);
        row.blocked.setVisibility(c.blocked ? View.VISIBLE : View.GONE);
        boolean night = App.get().prefs.night();
        row.box.setBackgroundColor(night ? Color.BLACK : Color.WHITE);
        row.divider.setBackgroundColor(night ? NIGHT_DIVIDER : DAY_DIVIDER);
        row.name.setTextColor(night ? Color.WHITE : Color.BLACK);
        row.message.setTextColor(night ? Color.WHITE : Color.BLACK);
        return view;
    }

    @Override public View getGroupView(int group, boolean expanded, View view, ViewGroup parent) {
        if (view == null) view = LayoutInflater.from(screen).inflate(R.layout.contact_list_groupitem, null);
        boolean night = App.get().prefs.night();
        Section s = getGroup(group);
        View bar = view.findViewById(R.id.contactId);
        if (screen.getResources().getDisplayMetrics().density == 1.5f) bar.setBackgroundResource(night ? R.drawable.grouping_bar2_select_night : R.drawable.group_bar2_style);
        else bar.setBackgroundResource(night ? R.drawable.grouping_bar_select_night : R.drawable.group_bar_style);
        ImageView arrow = (ImageView) view.findViewById(R.id.contact_group_icon);
        arrow.setImageResource(expanded ? night ? R.drawable.down_unfold_select_night : R.drawable.down_unfold_select
                : night ? R.drawable.down_unfold_normal_night : R.drawable.down_unfold_normal);
        if (expanded) arrow.setPadding(7, 5, 4, 5); else arrow.setPadding(15, 5, 5, 5);
        TextView name = (TextView) view.findViewById(R.id.tv_contact_group_name), online = (TextView) view.findViewById(R.id.tv_contact_group_online),
                slash = (TextView) view.findViewById(R.id.oblique_line), total = (TextView) view.findViewById(R.id.tv_contact_group_sum);
        name.setText(SpareFont.plain(s.name));
        online.setText(String.valueOf(s.online));
        total.setText(String.valueOf(s.contacts.size()));
        for (TextView t : new TextView[] { name, online, slash, total }) t.setTextColor(night ? Color.WHITE : Color.BLACK);
        // "online / all" makes sense by group only; search results have no header at all.
        int counts = mode == Mode.BY_GROUP ? View.VISIBLE : View.GONE, header = mode == Mode.SEARCH ? View.GONE : View.VISIBLE;
        online.setVisibility(counts);
        slash.setVisibility(counts);
        arrow.setVisibility(header);
        name.setVisibility(header);
        total.setVisibility(header);
        bar.setVisibility(header);
        return view;
    }
}
