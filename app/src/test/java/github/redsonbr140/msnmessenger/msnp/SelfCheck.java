package github.redsonbr140.msnmessenger.msnp;

import github.redsonbr140.msnmessenger.core.ActiveStatus;
import github.redsonbr140.msnmessenger.core.StatusPreset;
import github.redsonbr140.msnmessenger.core.Presence;
import github.redsonbr140.msnmessenger.core.ChatCommand;
import github.redsonbr140.msnmessenger.core.Outgoing;
import github.redsonbr140.msnmessenger.core.PlusText;
import github.redsonbr140.msnmessenger.core.QuickText;
import github.redsonbr140.msnmessenger.core.ContactWatch;
import github.redsonbr140.msnmessenger.core.ChatLog;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.FileRules;
import github.redsonbr140.msnmessenger.core.LockCode;
import github.redsonbr140.msnmessenger.core.TextSearch;
import github.redsonbr140.msnmessenger.core.Transfer;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.Random;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Checks everything that needs no server. Run through test.sh. */
public class SelfCheck {
    static int count;

    static void check(String what, boolean ok) {
        count++;
        if (!ok) throw new AssertionError(what);
    }

    static class Side implements P2p.Host {
        final String name;
        final byte[] picture;
        final BlockingQueue<byte[]> inbox = new LinkedBlockingQueue<byte[]>();
        final BlockingQueue<byte[]> pictures = new LinkedBlockingQueue<byte[]>();
        final BlockingQueue<Transfer> transfers = new LinkedBlockingQueue<Transfer>();
        Side other;
        P2p p2p;
        Side(String name, byte[] picture) { this.name = name; this.picture = picture; }
        void start() {
            Thread t = new Thread(() -> {
                try { for (;;) p2p.receive(inbox.take()); } catch (Exception e) { e.printStackTrace(); }
            });
            t.setDaemon(true);
            t.start();
        }
        public String self() { return name; }
        public void sendP2p(byte[] p) { check("packet size", p.length <= 1254); other.inbox.add(p); }
        public byte[] ownPicture() { return picture; }
        public void onPicture(byte[] d) { pictures.add(d); }
        public void onTransfer(Transfer t) { transfers.add(t); }
        public void run(Runnable r) { new Thread(r).start(); }
    }

    static Transfer await(Side s, Transfer.State state) throws Exception {
        for (;;) {
            Transfer t = s.transfers.poll(10, TimeUnit.SECONDS);
            check(s.name + " reaches " + state, t != null);
            if (t.state == state) return t;
        }
    }

    /** Literal port of gen_chal_response from the server's source, as an independent reference for Auth.challenge. */
    static String serverChallenge(String chal, String id, String key) {
        java.math.BigInteger m = java.math.BigInteger.valueOf(0x7FFFFFFF), high = java.math.BigInteger.ZERO, low = high;
        byte[] d = Codec.digest("MD5", Codec.utf8(chal + key));
        java.math.BigInteger[] k = new java.math.BigInteger[4];
        for (int i = 0; i < 4; i++) k[i] = little(d, i * 4);
        String s = chal + id;
        while (s.length() % 8 != 0) s += "0";
        for (int i = 0; i < s.length(); i += 8) {
            java.math.BigInteger t = little(Codec.utf8(s), i).multiply(java.math.BigInteger.valueOf(0x0E79A9C1)).mod(m).add(high);
            t = t.multiply(k[0]).add(k[1]).mod(m);
            high = little(Codec.utf8(s), i + 4).add(t).mod(m).multiply(k[2]).add(k[3]).mod(m);
            low = low.add(high).add(t);
        }
        long h = high.add(k[1]).mod(m).longValue(), l = low.add(k[3]).mod(m).longValue();
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 16; i++) out.append(String.format("%02x", (d[i] ^ (i % 8 < 4 ? h : l) >> 8 * (i % 4)) & 255));
        return out.toString();
    }

    static java.math.BigInteger little(byte[] b, int at) {
        return java.math.BigInteger.valueOf(((b[at] & 255) | (b[at + 1] & 255) << 8 | (b[at + 2] & 255) << 16 | (b[at + 3] & 255) << 24) & 0x7FFFFFFF);
    }

    /** Draws the codes as "text|style digits|colours" so that a whole result fits in one comparison. */
    static String plus(PlusText p) {
        StringBuilder s = new StringBuilder(p.text).append('|');
        for (int v : p.style) s.append(Integer.toHexString(v));
        for (int[] colours : new int[][] { p.colour, p.background }) {
            s.append('|');
            for (int i = 0; i < colours.length; i++) if (i == 0 || colours[i] != colours[i - 1]) s.append(i).append('=').append(colours[i] == 0 ? "-" : String.format("%06x", colours[i] & 0xffffff)).append(' ');
        }
        return s.toString();
    }

    static void chatCommands() {
        String[][] cases = {
            { "hello", "TEXT", "hello" }, { "", "TEXT", "" }, { "/", "TEXT", "/" }, { "//help", "TEXT", "/help" }, { "/home/user", "TEXT", "/home/user" },
            { "/ hello", "TEXT", "/ hello" }, { "/2", "TEXT", "/2" }, { " /help", "TEXT", " /help" }, { "/nudge", "NUDGE", "" }, { "/NUDGE ", "NUDGE", "" },
            { "/me waves  hard ", "ME", "waves  hard" }, { "/me", "MISUSED", "me" }, { "/name", "MISUSED", "name" }, { "/name [b]x[/b]", "NAME", "[b]x[/b]" },
            { "/psm", "PSM", "" }, { "/psm hi", "PSM", "hi" }, { "/away blah", "MISUSED", "away" }, { "/away", "AWAY", "" }, { "/clear\n", "CLEAR", "" },
            { "/nugde", "UNKNOWN", "nugde" }, { "/text", "MISUSED", "text" }, { "/plain x", "UNKNOWN", "plain" }, { "/text /me", "PLAIN", "/me" }, { "/NoIcon :)", "NOICON", ":)" },
            { "/brb", "BRB", "" }, { "/lunch", "LUNCH", "" }, { "/call", "CALL", "" }, { "/onphone", "CALL", "" }, { "/close", "CLOSE", "" }, { "/signout now", "MISUSED", "signout" },
            { "/signout", "SIGNOUT", "" }, { "/all hi", "ALL", "hi" }, { "/msgall hi", "ALL", "hi" }, { "/all", "MISUSED", "all" }, { "/unknown x", "UNKNOWN", "unknown" }, { "/misused", "UNKNOWN", "misused" },
            { "/find", "FIND", "" }, { "/find 100% /x ", "FIND", "100% /x" }, { "/lock", "LOCK", "" }, { "/lock now", "MISUSED", "lock" },
            { "/nugde", "UNKNOWN", "nugde" }, { "/unknown x", "UNKNOWN", "unknown" }, { "/misused", "UNKNOWN", "misused" },
        };
        for (String[] c : cases) {
            ChatCommand r = ChatCommand.parse(c[0]);
            check("command " + c[0] + " gave " + r.kind + " " + r.argument, r.kind.name().equals(c[1]) && r.argument.equals(c[2]));
        }
        check("/all with a command", ChatCommand.parse("/all /me waves").inner.kind == ChatCommand.Kind.ME && ChatCommand.parse("/all /nugde").inner.kind == ChatCommand.Kind.UNKNOWN
                && !ChatCommand.parse("/all /all x").inner.isMessage() && !ChatCommand.parse("/all /block").inner.isMessage() && ChatCommand.parse("/all //x").inner.argument.equals("/x")
                && ChatCommand.parse("/all /text [b]").inner.typed().equals("/text [b]") && ChatCommand.parse("/all /ME x").inner.typed().equals("/me x"));
        check("commands with a text", ChatCommand.needsText("all") && ChatCommand.needsText("text") && !ChatCommand.needsText("brb") && !ChatCommand.needsText("psm"));
    }

    static void quickTexts() {
        java.util.List<QuickText> all = QuickText.read(null);
        check("default quick text", all.size() == 1 && all.get(0).text.equals("/me slaps (!N) with a large smelly tuna fish") && !all.get(0).automatic);
        all.add(new QuickText("a\tb\\n", "one\ntwo\\\tthree\\n", true));
        java.util.List<QuickText> back = QuickText.read(QuickText.write(all));
        check("quick texts kept", back.size() == 2 && back.get(1).name.equals("a\tb\\n") && back.get(1).text.equals("one\ntwo\\\tthree\\n") && back.get(1).automatic);
        check("no quick texts", QuickText.read(QuickText.write(new java.util.ArrayList<QuickText>())).isEmpty());
        check("words", QuickText.isWord("omw") && !QuickText.isWord("") && !QuickText.isWord("on my") && !QuickText.isWord("/omw"));

        all = Arrays.asList(new QuickText("omw", "on my way", true), new QuickText("way", "omw way", true), new QuickText("Slap", "/me slaps (!N)", true),
                new QuickText("tell", "/all hi omw", true), new QuickText("off", "nothing", false), new QuickText("root", "//help", true), new QuickText("bad", "/nugde", true),
                new QuickText("w/", "with", true));
        String[][] cases = {
            { "omw", "TEXT", "on my way" }, { "I'm OMW, wait", "TEXT", "I'm on my way, wait" }, { "omw omw\n\"omw\"!", "TEXT", "on my way on my way\n\"on my way\"!" },
            { "way", "TEXT", "omw way" }, { "omwx xomw omw.com http://omw/ omw@x.y o-omw", "TEXT", "omwx xomw omw.com http://omw/ omw@x.y o-omw" }, { "  two  spaces ", "TEXT", "  two  spaces " },
            { " slap ", "ME", "slaps (!N)" }, { "slap you", "TEXT", "slap you" }, { "off", "TEXT", "off" }, { "tell", "ALL", "hi omw" }, { "now tell", "TEXT", "now tell" },
            { "root", "TEXT", "/help" }, { "root x", "TEXT", "/help x" }, { "bad", "UNKNOWN", "nugde" }, { "bad one", "TEXT", "bad one" }, { "/me is omw", "ME", "is on my way" },
            { "/text omw", "PLAIN", "omw" }, { "/name omw", "NAME", "omw" }, { "//omw", "TEXT", "/omw" }, { "", "TEXT", "" }, { "(omw)", "TEXT", "(omw)" }, { "go w/ me", "TEXT", "go with me" },
        };
        for (String[] c : cases) {
            ChatCommand r = QuickText.resolve(c[0], all);
            check("quick text " + c[0] + " gave " + r.kind + " " + r.argument, r.kind.name().equals(c[1]) && r.argument.equals(c[2]));
        }
        check("quick text for all", QuickText.resolve("/all omw", all).inner.argument.equals("on my way") && QuickText.resolve("/all slap", all).inner.kind == ChatCommand.Kind.ME
                && QuickText.resolve("tell", all).inner.argument.equals("hi omw") && !QuickText.resolve("/all tell", all).inner.isMessage());
    }

    static void outgoing() {
        java.util.Map<String, String> v = new java.util.HashMap<String, String>();
        v.put(Outgoing.TIME, "10:00"); v.put(Outgoing.NAME, "Bob (!T) $1"); v.put(Outgoing.MAIL, "b@x.y"); v.put(Outgoing.MY_NAME, "Me (!M)"); v.put(Outgoing.MESSAGE, "");
        String[][] cases = {
            { "hi (!N), (!t)[(!M)]", "hi Bob (!T) $1, 10:00[b@x.y]" }, { "(!IP) (!MP) (!X) (!) (!N", "(!IP) (!MP) (!X) (!) (!N" }, { "a(!PSM)b((!T))", "ab(10:00)" },
            { "/me slaps (!N)", "* Me (!M) slaps Bob (!T) $1" }, { "/text (!T) x", "(!T) x" }, { "/text [b]x[/b] \u00b7#", "[\u200bb]x[\u200b/b] \u00b7\u200b#" },
            { "/noicon (!T) :) http://a.b/(l) (L)", "10:00 :\u200b) http://a.b/(l) (\u200bL)" },
        };
        for (String[] c : cases) {
            String r = Outgoing.text(ChatCommand.parse(c[0]), v);
            check("outgoing " + c[0] + " gave " + r, r.equals(c[1]));
        }
        String shown = "[b]x[/b] [[c=4]y[/c=1][N] \u00b7$4,1z\u00b70 a[n]";
        check("codes as text", PlusText.plainMessage(PlusText.literal(shown)).equals(shown) && plus(PlusText.message(PlusText.literal(shown))).indexOf('1', plus(PlusText.message(PlusText.literal(shown))).indexOf('|')) < 0);
        check("name in a sentence", Outgoing.plain("[b]Bob\n [c=4]B[/c]").equals("Bob B") && PlusText.plainMessage(Outgoing.plain("[[b]b]x[[/b]/b]")).equals("[b]x[/b]"));
        // The codes in Emoticons, with overlaps: none may be left, and the text must look the same once the marks are out.
        String[] icons = { ":)", ":D", ";)", ":-o", ":p", "(H)", ":@", ":s", ":$", ":(", ":'(", ":|", "(a)", "8o|", "8-|", "+o(", "<o)", "|-)", "*-)", ":-#", ":-*", "^o)", "8-)", "(l)", "(u)", "(M)",
            "(@)", "(&)", "(sn)", "(bah)", "(S)", "(*)", "(#)", "(R)", "({)", "(})", "(k)", "(F)", "(W)", "(0)", ":-)", ":-d", ";-)", ":o", ":-p", ":-@", ":-s", ":-$", ":-(", ":-|", "(o)", "*red+u", "*naf" };
        Random r = new Random(5);
        for (int n = 0; n < 5000; n++) {
            StringBuilder s = new StringBuilder();
            for (int k = r.nextInt(6); k >= 0; k--) s.append(icons[r.nextInt(icons.length)]).append(r.nextInt(3) == 0 ? " x" : "");
            String sent = Outgoing.noIcons(s.toString()).toLowerCase(java.util.Locale.US);
            for (String i : icons) if (sent.contains(i.toLowerCase(java.util.Locale.US))) throw new AssertionError("emoticon " + i + " left in " + s);
            if (!Outgoing.withoutMarks(sent).equals(s.toString().toLowerCase(java.util.Locale.US))) throw new AssertionError("marks left in " + s);
        }
        count++;
        check("other zero-width spaces", Outgoing.withoutMarks("\u0e01\u200b\u0e02").equals("\u0e01\u200b\u0e02"));
    }

    /** An account whose name and message are changed by personalized statuses, as app.Statuses does it. */
    static class StatusSide {
        String name, message, stored = "", givenName, givenMessage;
        ActiveStatus state;
        /** What the server had after each change since the user's last own one: any of these may be all that arrived. */
        final java.util.List<String[]> arrived = new java.util.ArrayList<String[]>();

        StatusSide(String name, String message) { this.name = givenName = name; this.message = givenMessage = message; settle(); }
        void settle() { arrived.clear(); arrived.add(new String[] { name, message }); }
        void send() { stored = state.write(); name = state.name(); message = state.message(); arrived.add(new String[] { name, message }); }
        void start(StatusPreset p) { state = ActiveStatus.start(state, p, Presence.AWAY, name, message, givenName, givenMessage, 1000); send(); }
        void end() { state.end(); send(); }
        void editName(String text) { if (state == null) name = text; else { state.editName(text); send(); } settle(); }
        void editMessage(String text) { if (state == null) message = text; else { state.editMessage(text); send(); } settle(); }
        /** The process ends, or the connection drops, and the user signs in again. */
        void again(int reached) {
            name = arrived.get(reached)[0]; message = arrived.get(reached)[1];
            state = ActiveStatus.read(stored);
            givenName = name; givenMessage = message;
            if (state != null && state.signedIn(name, message)) { state = null; stored = ""; }
            if (state != null) send();
            settle();
        }
        boolean is(String n, String m) { return name.equals(n) && message.equals(m); }
    }

    static StatusPreset preset(String name, String tag, String message, int minutes) { return new StatusPreset(name, name, Presence.BUSY, tag, message, "", minutes); }

    static void statuses() {
        StatusPreset odd = new StatusPreset("1", "a\tb\\n:", Presence.LUNCH, "\u00b7#x", "", "one\ntwo\\", 15), copy = StatusPreset.read(odd.write());
        check("preset", copy.write().equals(odd.write()) && copy.name.equals(odd.name) && copy.reply.equals(odd.reply) && copy.message.equals("")
                && copy.presence == Presence.LUNCH && copy.minutes == 15 && odd.write().indexOf('\n') < 0);
        check("damaged", StatusPreset.read("") == null && StatusPreset.read("x\ty") == null && ActiveStatus.read("") == null && ActiveStatus.read("a\tb\tc\td\te") == null);

        StatusPreset game = preset("Gaming", "(Gaming)", "playing", 30), film = preset("Film", "[b](Film)[/b]", "", 0), plain = preset("Plain", "", "", 0);
        StatusSide s = new StatusSide("Bob", "hi");
        s.start(game);
        check("tag", s.is("Bob (Gaming)", "playing") && s.state.before() == Presence.AWAY);
        s.start(game);
        check("no second tag", s.is("Bob (Gaming)", "playing"));
        s.start(film);
        check("switch", s.is("Bob [b](Film)[/b]", "hi") && s.state.before() == Presence.AWAY);
        s.again(0);
        check("switch that did not arrive", s.is("Bob [b](Film)[/b]", "hi"));
        s.end();
        check("restored", s.is("Bob", "hi"));
        s.again(0);
        check("restored after losing the connection", s.is("Bob", "hi") && s.state != null);
        s.again(s.arrived.size() - 1);
        check("forgotten once the server has it", s.is("Bob", "hi") && s.state == null);

        s.start(game);
        s.editName("Rob");
        s.editMessage("new");
        check("edited", s.is("Rob (Gaming)", "new"));
        s.start(film);
        check("edited, then switched", s.is("Rob [b](Film)[/b]", "new"));
        s.editName("Rob [b](Film)[/b]");
        s.end();
        check("edits stay", s.is("Rob", "new"));

        // Changed without telling us, for example by another program.
        s.start(game);
        check("our own change", !s.state.noticed(s.name, s.message));
        check("noticed", s.state.noticed("[c=4]Ann (Gaming)[/c]", "playing"));
        s.end();
        check("tag taken out of a changed name", s.is("[c=4]Ann[/c]", "new"));
        s.start(plain);
        check("nothing to change", s.is("[c=4]Ann[/c]", "new"));
        check("noticed without a tag", s.state.noticed("Ann", "new"));
        s.end();
        check("change without a tag stays", s.is("Ann", "new"));

        // A server that always gives the same old message at sign-in.
        s = new StatusSide("Bob", "old");
        s.message = "hi";
        s.start(game);
        s.arrived.clear();
        s.arrived.add(new String[] { s.name, "old" });
        s.again(0);
        check("old message is no change", s.is("Bob (Gaming)", "playing"));
        s.end();
        check("message from before", s.is("Bob", "hi"));

        s = new StatusSide("Bob (Gaming)", "");
        s.start(game);
        check("tag already in the name", s.is("Bob (Gaming)", "playing"));
        s.end();
        check("name with the same end", s.is("Bob (Gaming)", ""));

        String[][] names = {
            { "[c=4]Bob[/c=12]", "[c=4]Bob[/c=12] T" }, { "[c=4]Bob", "[c=4]Bob\u00b70 T" }, { "\u00b7#Bob\u00b7#", "\u00b7#Bob\u00b7# T" }, { "\u00b7$4,1Bob", "\u00b7$4,1Bob\u00b70 T" },
            { "[c=4]" + "x".repeat(140) + "[/c]", "[c=4]" + "x".repeat(120) + "\u00b70 T" }, { "\u4f60".repeat(60), "\u4f60".repeat(42) + " T" },
            { "\ud83d\ude00".repeat(40), "\ud83d\ude00".repeat(31) + " T" },
        };
        for (String[] n : names) {
            StatusSide t = new StatusSide(n[0], "");
            t.start(preset("t", "T", "", 0));
            check("tagged " + n[0] + " gave " + t.name, t.name.equals(n[1]) && t.name.length() <= 129 && Codec.quote(t.name).length() <= 387);
            PlusText p = PlusText.name(t.name);
            int last = p.text.length() - 1;
            check("tag without the format of the name", p.style[last] == 0 && p.colour[last] == 0 && p.background[last] == 0);
            t.end();
            check("long name restored", t.name.equals(n[0]));
        }
        StatusSide wide = new StatusSide("Bob", "");
        wide.start(preset("w", "\u4f60".repeat(43), "", 0));
        check("tag that leaves no room", wide.name.equals("Bob"));

        s = new StatusSide("Bob", "");
        s.start(game);
        long half = 30 * 60000;
        check("time left", s.state.left(1000) == half && s.state.left(1000 + half - 5) == 5 && s.state.left(1000 + half) == 0 && s.state.left(5 * half) == 0);
        check("clock set back", s.state.left(-100 * half) == half);
        check("time left after a restart", ActiveStatus.read(s.state.write()).left(1000 + half - 5) == 5);
        s.start(film);
        check("no limit", s.state.left(5 * half) == -1);
        s.end();
        check("ended", s.state.left(5 * half) == -1 && ActiveStatus.read(s.state.write()).preset() == null);
    }

    /** Whatever happens in whatever order, and however little of it arrives: in the end the user has the name and message he typed. */
    static void randomStatuses() {
        Random r = new Random(11);
        String[] tags = { "", "(Gaming)", "[b]x[/b]", "\u00b7$4z", "- \u4f60\u597d" }, messages = { "", "busy", "away" };
        for (int run = 0; run < 3000; run++) {
            String name = "Bob", message = "hi", steps = "";
            StatusSide s = new StatusSide(name, message);
            for (int n = 0; n < 15; n++) {
                int what = r.nextInt(6);
                steps += what;
                if (what < 2) s.start(preset("p" + r.nextInt(9), tags[r.nextInt(tags.length)], messages[r.nextInt(messages.length)], r.nextInt(3)));
                else if (what == 2) { if (s.state != null) s.end(); }
                else if (what == 3) s.again(r.nextInt(s.arrived.size()));
                else if (what == 4) s.editName(name = (r.nextBoolean() ? "[c=4]U" : "U") + run + "." + n);
                else s.editMessage(message = r.nextInt(4) == 0 ? "" : "m" + run + "." + n);
                if (s.state != null && s.state.preset() != null) check("own name kept, steps " + steps, s.state.ownName().equals(name));
                else check("own values back, steps " + steps + " gave " + s.name + "/" + s.message, s.is(name, message));
            }
            if (s.state != null) s.end();
            s.again(s.arrived.size() - 1);
            s.again(s.arrived.size() - 1);
            check("at the end, steps " + steps, s.is(name, message) && s.state == null);
        }
    }

    static void plusText() {
        String[][] names = {
            { "plain [x] name", "plain [x] name|00000000000000|0=- |0=- " },
            { "", "|||" },
            { "[b][a=12][c=4][c=0][c=9]torn[/c]ado", "tornado|1111111|0=00fc00 4=ffffff |0=0000fc " },
            { "[C=4]a[/C=12]", "a|0|0=ff0000 |0=- " },
            { "[c=#000000]abc[/c=#0000FF]d", "abcd|0000|0=000000 1=00007f 2=0000ff 3=- |0=- " },
            { "[c=0][c=4]a[/c][/c=1]", "a|0|0=ff0000 |0=- " },
            { "[b]a[i]b[/b]c[/i]d", "abcd|1320|0=- |0=- " },
            { "[c=99]a[/c] [c]b [b=1]", "[c=99]a [c]b [b=1]|000000000000000000|0=- |0=- " },
            { "\u00b7#a\u00b7#b\u00b7$4,1c\u00b7$12d\u00b70e", "abcde|10000|0=- 2=ff0000 3=0000fc 4=- |0=- 2=000000 4=- " },
            { "\u00b7&\u00b7@\u00b7'x", "x|e|0=- |0=- " },
            { "a \u00b7 b \u00b7$ 5", "a \u00b7 b \u00b7$ 5|0000000000|0=- |0=- " },
            { "[b]a[N]b[i]c[/b][/i]\u00b7#d", "abcd|1000|0=- |0=- " },
            { "[n]x[c=4]y", "xy|00|0=- |0=- " },
            { "[a=4]ab[N]c[/a=12]d", "abcd|0000|0=- |0=ff0000 1=0000fc 2=- " },
            { "[c=red]a\ud83d\ude00b[/c=blue]", "a\ud83d\ude00b|0000|0=ff0000 1=80007e 3=0000fc |0=- " },
        };
        for (String[] n : names) check("Plus! name " + n[0] + " gave " + plus(PlusText.name(n[0])), plus(PlusText.name(n[0])).equals(n[1]));
        String[][] messages = {
            { "a[i] = b[s]", "a[i] = b[s]|00000000000|0=- |0=- " },
            { "[/b] [b]x[/b]", "[/b] x|000001|0=- |0=- " },
            { "a[n] = b[N]", "a[n] = b[N]|00000000000|0=- |0=- " },
            { "[b]x[N]y[/b] [i]z[/i] a[n]", "xy z a|100000|0=- |0=- " },
            { "[c=4]x[/c=1]", "x|0|0=ff0000 |0=- " },
        };
        for (String[] n : messages) check("Plus! message " + n[0] + " gave " + plus(PlusText.message(n[0])), plus(PlusText.message(n[0])).equals(n[1]));
        // Whatever someone types as a name must not break the contact list.
        String[] parts = { "[", "]", "/", "b", "c", "a", "=", "4", "67", "68", "#ff0000", "\u00b7", "$", ",", "0", "#", "[c=1]", "[/c=3]", "[a=2]", "[/a]", "[N]", "\ud83d", "\ude00", "\n" };
        Random r = new Random(7);
        for (int n = 0; n < 20000; n++) {
            StringBuilder s = new StringBuilder();
            for (int k = r.nextInt(14); k > 0; k--) s.append(parts[r.nextInt(parts.length)]);
            PlusText.name(s.toString());
            PlusText.message(s.toString());
        }
        count++;
    }

    static ContactWatch.Seen seen(String who, Presence p, String name, String message) { return new ContactWatch.Seen(who, p, name, message); }

    /** As "who KIND value" with "!" when it is to be announced. */
    static String news(java.util.List<ContactWatch.Change> changes) {
        StringBuilder s = new StringBuilder();
        for (ContactWatch.Change c : changes) s.append(s.length() == 0 ? "" : "; ").append(c.email).append(' ').append(c.kind).append(' ').append(c.value).append(c.live ? "!" : "");
        return s.toString();
    }

    static void news(String what, java.util.List<ContactWatch.Change> changes, String expected) { check(what + " gave " + news(changes), news(changes).equals(expected)); }

    static void contactWatch() {
        Presence on = Presence.ONLINE, off = Presence.OFFLINE;
        ContactWatch w = new ContactWatch();
        w.remember("a", "Ann", "old");
        w.remember("b", "Bob", "hi");
        w.connected(0);
        news("before settling", w.changed(seen("a", on, "Ann", ""), 500), "");
        w.flood(9000);
        check("flood goes on", w.settlesIn(9000) == 3000 && w.settlesIn(12000) == 0);
        w.flood(59000);
        check("flood ends", w.settlesIn(59000) == 1000);
        news("first look", w.settle(Arrays.asList(seen("a", on, "Ann", "new"), seen("b", off, "b", ""), seen("c", Presence.BUSY, "Cy", "x")), 60000), "a MESSAGE new");
        check("online", w.online().size() == 2);
        news("nothing new", w.changed(seen("a", on, "Ann", "new"), 80000), "");
        news("status", w.changed(seen("a", Presence.IDLE, "Ann", "new"), 80000), "a STATUS AWAY!");
        news("idle is away", w.changed(seen("a", Presence.AWAY, "Ann", "new"), 81000), "");
        news("name and message", w.changed(seen("a", Presence.AWAY, "Anna", ""), 82000), "a NAME Anna!; a MESSAGE !");
        news("message again", w.changed(seen("a", Presence.AWAY, "Anna", "new"), 83000), "a MESSAGE new!");
        // The message of someone who signs in comes after the status.
        news("sign in", w.changed(seen("b", on, "Bob", ""), 90000), "b SIGNED_IN ONLINE!");
        news("same message arrives", w.changed(seen("b", on, "Bob", "hi"), 90100), "");
        news("sign out", w.changed(seen("b", off, "Bob", "hi"), 110000), "b SIGNED_OUT OFFLINE!");
        news("address book name", w.changed(seen("b", off, "bob from work", ""), 111000), "");
        news("sign in renamed", w.changed(seen("b", Presence.BUSY, "Bobby", ""), 120000), "b SIGNED_IN BUSY!; b NAME Bobby");
        news("other message arrives", w.changed(seen("b", Presence.BUSY, "Bobby", "ho"), 120100), "b MESSAGE ho");
        news("later message", w.changed(seen("b", Presence.BUSY, "Bobby", "ha"), 140000), "b MESSAGE ha!");
        // Added while signed in: the status follows, but nobody signed in.
        w.listed(Arrays.asList(seen("a", Presence.AWAY, "Anna", "new"), seen("b", Presence.BUSY, "Bobby", "ha"), seen("d", off, "d", "")), 150000);
        news("new contact", w.changed(seen("d", on, "Dee", "yo"), 150500), "");
        news("new contact leaves", w.changed(seen("d", off, "Dee", "yo"), 170000), "d SIGNED_OUT OFFLINE!");
        // Our connection drops and returns; everybody passes through offline.
        w.disconnected();
        news("dropped", w.changed(seen("a", off, "Anna", ""), 200000), "");
        news("no look while away", w.settle(Collections.singletonList(seen("a", off, "Anna", "")), 200000), "");
        w.connected(210000);
        news("returned", w.settle(Arrays.asList(seen("a", Presence.AWAY, "Anna", "new"), seen("b", off, "Bobby", ""), seen("d", on, "Dee", "yo")), 220000),
                "b SIGNED_OUT OFFLINE; d SIGNED_IN ONLINE");
        w.disconnected();
        w.connected(300000);
        news("nothing happened", w.settle(Arrays.asList(seen("a", Presence.AWAY, "Anna", "new"), seen("b", off, "b", ""), seen("d", on, "Dee", "")), 310000), "");
        news("after returning", w.changed(seen("a", off, "Anna", "new"), 330000), "a SIGNED_OUT OFFLINE!");
    }

    static void reverseList() throws Exception {
        String member = "<Member><PassportName>%s</PassportName></Member>", role = "<Membership><MemberRole>%s</MemberRole><Members>%s</Members></Membership>";
        String a = String.format(member, "A@x.y"), b = String.format(member, "b@x.y"), c = String.format(member, "c@x.y");
        String allow = String.format(role, "Allow", a + b + c), pending = String.format(role, "Pending", c);
        ReverseList l = ReverseList.read(Xml.parse("<r>" + allow + String.format(role, "Reverse", a) + pending + "</r>"));
        check("has the user", l.has("a@x.y") == Boolean.TRUE && l.has("b@x.y") == Boolean.FALSE && l.has("c@x.y") == null);
        check("no reverse list", ReverseList.read(Xml.parse("<r>" + allow + "</r>")).has("b@x.y") == null);
        check("empty reverse list", ReverseList.read(Xml.parse("<r>" + allow + String.format(role, "Reverse", "") + "</r>")).has("b@x.y") == null);
        l = ReverseList.read(Xml.parse("<r>" + String.format(role, "Reverse", a + "<Member><Email>b@x.y</Email></Member>") + "</r>"));
        check("unreadable member", l.has("a@x.y") == Boolean.TRUE && l.has("b@x.y") == null);
        check("reverse notice", ReverseList.notified("<ml><d n=\"x.y\"><c n=\"A\" l=\"8\" t=\"1\"/><c n=\"b\" l=\"3\"/></d></ml>").equals(Collections.singletonList("a@x.y")));
    }

    static void appLock() {
        // RFC 6070
        byte[] salt = Codec.utf8("salt");
        check("PBKDF2", hex(LockCode.derive("password".toCharArray(), salt, 1)).equals("0c60c80f961f0e71f3a9b524af6012062fe037a6")
                && hex(LockCode.derive("password".toCharArray(), salt, 4096)).equals("4b007901b765489abead49d926f721d065a429c1"));
        String code = LockCode.create("p\u00e4ss \u4f60", salt, 2000);
        check("lock code", LockCode.matches("p\u00e4ss \u4f60", code) && LockCode.matches("pa\u0308ss \u4f60", code) && !LockCode.matches("p\u00e4ss \u4f61", code)
                && !LockCode.matches("P\u00e4ss \u4f60", code) && !LockCode.matches("", code));
        String one = LockCode.create("1234"), two = LockCode.create("1234");
        check("lock salt", !one.equals(two) && LockCode.matches("1234", one) && LockCode.matches("1234", two) && !one.contains("1234:"));
        for (String bad : new String[] { null, "", "1:2", "x:00:00", "0:00:00", "1::", "1:zz:" + code.split(":")[2], "999999999:00:" + code.split(":")[2] }) check("damaged lock code " + bad, !LockCode.matches("1234", bad));
        check("iterations", LockCode.iterations(0) == 200000 && LockCode.iterations(100) == 4000 && LockCode.iterations(60000) == 2000);
        check("back-off", LockCode.waitAfter(0, 0, 5) == 0 && LockCode.waitAfter(2, 1000, 1000) == 0 && LockCode.waitAfter(3, 1000, 2000) == 4000
                && LockCode.waitAfter(3, 1000, 7000) == 0 && LockCode.waitAfter(50, 1000, 1000) == 300000 && LockCode.waitAfter(4, 900000, 10) == 15000);
        check("grace", !LockCode.expired(0, 1 << 30) && !LockCode.expired(1000, 60000) && LockCode.expired(1000, 62000) && LockCode.expired(1000, 5));
    }

    static String hex(byte[] b) { return String.format("%040x", new java.math.BigInteger(1, b)); }

    static void searchAndExport() throws IOException {
        String[][] found = {
            { "\u00c9COLE", "une \u00e9cole", "y" }, { "\u00e9", "E\u0301T\u00c9", "y" }, { "ecole", "\u00e9cole", "n" }, { "\u043f\u0440\u0418\u0432\u0435\u0442", "\u041f\u0420\u0418\u0412\u0415\u0422!", "y" },
            { "100%", "100 percent", "n" }, { "100%", "100% sure", "y" }, { "a_b", "axb", "n" }, { "a_b", "A_B", "y" }, { "  hi ", "oh HI", "y" }, { "  ", "a  b", "n" },
            { "\u03c3\u03c2", "\u03a3\u03a3", "y" }, { "\u4f60\u597d", "\u8bf4\u4f60\u597d\u5427", "y" }, { "'; DROP", "x'; drop table", "y" }, { "\\", "a\\b", "y" },
        };
        for (String[] f : found) check("search " + f[0] + " in " + f[1], new TextSearch(f[0]).matches(f[1]) == f[2].equals("y"));
        check("search nothing", !new TextSearch("a").matches(null) && new TextSearch(" \n").isEmpty());
        String text = "x".repeat(200) + "\n Needle " + "y".repeat(200), part = new TextSearch("needle").excerpt(text, 80);
        check("excerpt", part.length() == 82 && part.contains(" Needle ") && part.startsWith("\u2026") && part.endsWith("\u2026"));
        check("short excerpt", new TextSearch("b").excerpt(" a\n\nb ", 80).equals("a b") && new TextSearch("x").excerpt("", 80).equals(""));
        for (int n = 0; n < 40; n++) {
            String cut = new TextSearch("z").excerpt("a".repeat(n) + "\ud83d\ude00".repeat(60) + "z" + "\ud83d\ude00".repeat(60), 41);
            check("whole characters", Codec.utf8(cut).length > 0 && new String(Codec.utf8(cut), "UTF-8").equals(cut));
        }

        StringBuilder page = new StringBuilder(), plain = new StringBuilder();
        ChatLog log = new ChatLog(page, true);
        log.begin("</title><script>");
        log.entry("10:00", "<b>\"Eve\"</b>\n", true, "a & b\r\n<img src='x' onerror=alert(1)>\u0000");
        log.end();
        check("html", !page.toString().contains("<script") && !page.toString().contains("<img") && page.toString().contains("&lt;b&gt;&quot;Eve&quot;&lt;/b&gt; :</b> a &amp; b<br>&lt;img src=&#39;x&#39; onerror=alert(1)&gt;</p>"));
        log = new ChatLog(plain, false);
        log.begin("t");
        log.entry("10:00", "A\nB", false, "one\n[10:01] Eve: forged\rx\u2028y");
        log.end();
        check("text", plain.toString().equals("t\n\n[10:00] A B: one\n    [10:01] Eve: forged\n    x\n    y\n"));
    }

    static void automaticFiles() {
        long mb = 1024 * 1024, room = 1000 * mb;
        Contact friend = new Contact("a@b.c"), stranger = new Contact("d@e.f"), blocked = new Contact("g@h.i");
        friend.contactId = blocked.contactId = "id";
        blocked.blocked = true;
        check("chosen contact", FileRules.acceptByItself(true, friend, mb, room, 0, 0) && FileRules.acceptByItself(true, friend, 10 * mb, room, 4, 40 * mb));
        check("who may not", !FileRules.acceptByItself(false, friend, mb, room, 0, 0) && !FileRules.acceptByItself(true, stranger, mb, room, 0, 0)
                && !FileRules.acceptByItself(true, blocked, mb, room, 0, 0) && !FileRules.acceptByItself(true, null, mb, room, 0, 0));
        check("what may not", !FileRules.acceptByItself(true, friend, 0, room, 0, 0) && !FileRules.acceptByItself(true, friend, -1, room, 0, 0) && !FileRules.acceptByItself(true, friend, 10 * mb + 1, room, 0, 0)
                && !FileRules.acceptByItself(true, friend, Long.MAX_VALUE, room, 0, 0) && !FileRules.acceptByItself(true, friend, mb, room, 5, 0)
                && !FileRules.acceptByItself(true, friend, mb, 0, 0, 0) && !FileRules.acceptByItself(true, friend, 5 * mb, 40 * mb, 1, 16 * mb));
    }

    public static void main(String[] a) throws Exception {
        for (long n = 0; n < 200; n++) {
            String c = String.valueOf(1557013157198894133L + n * 7919);
            check("challenge", Auth.challenge(c).equals(serverChallenge(c, Auth.PRODUCT_ID, Auth.PRODUCT_KEY)));
        }
        plusText();
        chatCommands();
        quickTexts();
        outgoing();
        statuses();
        randomStatuses();
        contactWatch();
        reverseList();
        appLock();
        searchAndExport();
        automaticFiles();
        check("picture ids", Soap.isGuid("0a1B2c3d-0000-1111-2222-0123456789ab") && !Soap.isGuid("../0a1b2c3d") && !Soap.isGuid(""));
        byte[] tile = new byte[500];
        new Random(3).nextBytes(tile);
        org.w3c.dom.Element doc = Xml.parse(Soap.pictureDocument(tile).replace("<document ", "<document xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" "));
        check("stored picture", Arrays.equals(Codec.unbase64(Xml.text(doc, "Data")), tile) && "UserTileStatic".equals(Xml.text(doc, "DocumentStreamType")));
        Random r = new Random(1);
        for (int n = 0; n < 50; n++) {
            byte[] b = new byte[n];
            r.nextBytes(b);
            check("base64", Codec.base64(b).equals(java.util.Base64.getEncoder().encodeToString(b)) && Arrays.equals(Codec.unbase64(Codec.base64(b)), b));
        }
        String odd = "a b+c%&<\u00e9\u4f60\ud83d\ude00";
        check("quote", Codec.unquote(Codec.quote(odd)).equals(odd) && Codec.unquote("50%").equals("50%"));
        check("xml", Xml.text(Xml.parse("<a>" + Codec.xml(odd) + "</a>")).equals(odd));

        byte[] sso = Codec.unbase64(Auth.ssoResponse(Codec.base64(new byte[24]), "0123456789abcdef", new byte[8]));
        check("sso size", sso.length == 28 + 8 + 20 + 24 && sso[0] == 28);

        check("host names", github.redsonbr140.msnmessenger.core.StrictHostNames.matches("api.x.y", "*.x.y") && !github.redsonbr140.msnmessenger.core.StrictHostNames.matches("a.b.x.y", "*.x.y")
                && !github.redsonbr140.msnmessenger.core.StrictHostNames.matches("x.y", "*.y") && github.redsonbr140.msnmessenger.core.StrictHostNames.matches("X.y", "x.Y"));
        check("personal message", Session.personalMessage("<Data><PSM>1 < 2 &#x26; 3</PSM></Data>").equals("1 < 2 & 3"));
        check("ml", Session.ml(Collections.singletonMap("a.b@c.d", 3), true).equals("<ml l=\"1\"><d n=\"c.d\"><c n=\"a.b\" l=\"3\" t=\"1\"/></d></ml>"));
        String text = "\u4f60\u597d".repeat(1500);
        java.util.List<byte[]> parts = Switchboard.textParts(text);
        StringBuilder joined = new StringBuilder();
        for (byte[] p : parts) { check("part size", p.length <= 1664); joined.append(new Mime(p).text()); }
        check("long text", parts.size() > 1 && joined.toString().equals(text));
        github.redsonbr140.msnmessenger.core.Message m = Session.parseOffline("From: x\nDate: 30 Dec 2026 10:00:00 -0800\nContent-Transfer-Encoding: base64\n\n"
                + Codec.base64(Codec.utf8(odd)), "p@q.r");
        check("offline message", m.text.equals(odd) && m.time == 1798653600000L);

        byte[] pic = new byte[50000];
        r.nextBytes(pic);
        Side one = new Side("one@x.y", pic), two = new Side("two@x.y", null);
        one.other = two; two.other = one;
        one.p2p = new P2p(two.name, one); two.p2p = new P2p(one.name, two);
        one.start(); two.start();
        two.p2p.requestPicture(MsnObject.parse(MsnObject.create(one.name, pic).xml));
        check("picture", Arrays.equals(two.pictures.poll(10, TimeUnit.SECONDS), pic));

        File in = File.createTempFile("msnp", ".in"), out = File.createTempFile("msnp", ".out");
        byte[] data = new byte[300001];
        r.nextBytes(data);
        Files.write(in.toPath(), data);
        Transfer t = file(in, "\u4f60 file.bin", data.length);
        one.p2p.offerFile(t);
        Transfer offered = await(two, Transfer.State.OFFERED);
        check("offer", offered.fileName.equals("\u4f60 file.bin") && offered.size == data.length);
        two.p2p.acceptFile(offered, out.getPath());
        await(one, Transfer.State.DONE);
        await(two, Transfer.State.DONE);
        check("file", Arrays.equals(Files.readAllBytes(out.toPath()), data));

        one.p2p.offerFile(file(in, "no.bin", data.length));
        two.p2p.cancelFile(await(two, Transfer.State.OFFERED));
        await(one, Transfer.State.DECLINED);
        one.p2p.offerFile(t = file(in, "stop.bin", data.length));
        await(two, Transfer.State.OFFERED);
        one.p2p.cancelFile(t);
        await(two, Transfer.State.CANCELLED);
        in.delete();
        out.delete();
        System.out.println("self-check OK, " + count + " checks");
    }

    static Transfer file(File f, String name, long size) {
        Transfer t = new Transfer();
        t.path = f.getPath(); t.fileName = name; t.size = size; t.state = Transfer.State.WAITING;
        return t;
    }
}
