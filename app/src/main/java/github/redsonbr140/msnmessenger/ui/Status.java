package github.redsonbr140.msnmessenger.ui;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.core.Presence;

/** How the interface shows a presence. Offline and "appear offline" look the same. */
public final class Status {
    private Status() { }

    public static boolean showsOffline(Presence p) { return p == Presence.OFFLINE || p == Presence.HIDDEN; }

    public static int text(Presence p) {
        switch (p) {
            case ONLINE: return R.string.state_str_free;
            case BUSY: return R.string.state_str_busy;
            case BE_RIGHT_BACK: return R.string.state_str_back;
            case ON_PHONE: return R.string.state_str_onPhone;
            case OFFLINE: case HIDDEN: return R.string.state_offline;
            default: return R.string.state_str_away;
        }
    }

    /** 14 px dot, in contact info. */
    public static int dot(Presence p) { return pick(p, R.drawable.status_online, R.drawable.status_busy, R.drawable.status_away, R.drawable.status_hide); }
    /** Picture frame of a list row (picture 30 dp). */
    public static int rowFrame(Presence p) { return pick(p, R.drawable.contact_status_s_online, R.drawable.contact_status_s_busy, R.drawable.contact_status_s_away, R.drawable.contact_status_s_hide); }
    /** Picture frame at the top of the contact list (picture 40 dp). */
    public static int headerFrame(Presence p) { return pick(p, R.drawable.contact_top_online, R.drawable.contact_top_busy, R.drawable.contact_top_away, R.drawable.contact_top_hide); }
    /** Picture frame of contact info and sign-in (picture 54 dp). */
    public static int largeFrame(Presence p) { return pick(p, R.drawable.icon_online, R.drawable.icon_busy, R.drawable.icon_away, R.drawable.icon_hide); }

    private static int pick(Presence p, int online, int busy, int away, int offline) {
        return showsOffline(p) ? offline : p == Presence.ONLINE ? online : p == Presence.BUSY ? busy : away;
    }

    /** Order in the contact list: online, busy, be right back, away, on the phone, offline. */
    static int rank(Presence p) {
        switch (p) {
            case ONLINE: return 1;
            case BUSY: return 2;
            case BE_RIGHT_BACK: return 3;
            case ON_PHONE: return 5;
            case OFFLINE: case HIDDEN: return 7;
            default: return 4;
        }
    }
}
