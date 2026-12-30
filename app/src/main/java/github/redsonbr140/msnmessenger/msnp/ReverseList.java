package github.redsonbr140.msnmessenger.msnp;

import org.w3c.dom.Element;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The people who have the user in their contact list: the "Reverse" role in the memberships. */
final class ReverseList {
    private final Set<String> present = new HashSet<String>(), unsure = new HashSet<String>();
    private boolean complete = true;

    static ReverseList read(Element memberships) {
        ReverseList out = new ReverseList();
        for (Element m : Xml.all(memberships, "Membership")) {
            String role = Xml.text(m, "MemberRole");
            boolean reverse = "Reverse".equals(role);
            if (!reverse && !"Pending".equals(role)) continue;
            for (Element e : Xml.all(m, "Member")) {
                String email = Xml.text(e, "PassportName");
                if (email == null || email.trim().length() == 0) { if (reverse) out.complete = false; continue; }
                if (!"true".equals(Xml.text(e, "Deleted"))) (reverse ? out.present : out.unsure).add(Session.address(email));
            }
        }
        return out;
    }

    /**
     * Null when the answer does not follow from what the server sent. People get deleted because of a "no", so a list that is
     * missing, empty or not fully readable says nothing about those who are not in it, and neither does a pending request.
     */
    Boolean has(String email) {
        if (present.contains(email)) return Boolean.TRUE;
        return present.isEmpty() || !complete || unsure.contains(email) ? null : Boolean.FALSE;
    }

    /** Addresses on the reverse list in an ADL or RML the server sent by itself. */
    static List<String> notified(String xml) throws IOException {
        List<String> out = new ArrayList<String>();
        for (Element d : Xml.all(Xml.parse(xml), "d")) for (Element c : Xml.all(d, "c")) {
            try {
                if ((Integer.parseInt(c.getAttribute("l")) & 8) != 0) out.add(Session.address(c.getAttribute("n") + "@" + d.getAttribute("n")));
            } catch (NumberFormatException ignored) { }
        }
        return out;
    }
}
