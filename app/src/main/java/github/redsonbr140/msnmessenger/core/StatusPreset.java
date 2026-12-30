package github.redsonbr140.msnmessenger.core;

import java.util.ArrayList;
import java.util.List;

/** A personalized status the user has set up. Texts are never null; an empty one is not used. Immutable. */
public final class StatusPreset {
    public final String id, name;
    public final Presence presence;
    /** Added to the end of the display name. */
    public final String tag;
    /** Replaces the personal message. */
    public final String message;
    public final String reply;
    /** Ends by itself after this time; 0 for never. */
    public final int minutes;

    public StatusPreset(String id, String name, Presence presence, String tag, String message, String reply, int minutes) {
        this.id = id; this.name = name.trim(); this.presence = presence; this.tag = tag.trim(); this.message = message.trim();
        this.reply = reply.trim(); this.minutes = Math.max(0, minutes);
    }

    public String write() { return join(id, name, presence.code, tag, message, reply, String.valueOf(minutes)); }

    /** Null if it is damaged. */
    public static StatusPreset read(String line) {
        List<String> f = split(line);
        if (f.size() < 7 || !f.get(6).matches("[0-9]{1,8}")) return null;
        return new StatusPreset(f.get(0), f.get(1), Presence.fromCode(f.get(2)), f.get(3), f.get(4), f.get(5), Integer.parseInt(f.get(6)));
    }

    /** One line, whatever the fields contain; split gives them back. */
    static String join(String... fields) {
        StringBuilder out = new StringBuilder();
        for (String f : fields) {
            if (out.length() > 0) out.append('\t');
            out.append(':').append(f.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n"));
        }
        return out.toString();
    }

    static List<String> split(String line) {
        List<String> fields = new ArrayList<String>();
        if (line.length() == 0) return fields;
        for (String part : line.split("\t", -1)) {
            StringBuilder f = new StringBuilder();
            for (int i = 1; i < part.length(); i++) {
                char c = part.charAt(i);
                if (c == '\\' && ++i < part.length()) c = part.charAt(i) == 't' ? '\t' : part.charAt(i) == 'n' ? '\n' : part.charAt(i);
                f.append(c);
            }
            fields.add(f.toString());
        }
        return fields;
    }
}
