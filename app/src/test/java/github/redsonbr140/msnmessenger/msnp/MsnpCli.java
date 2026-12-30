package github.redsonbr140.msnmessenger.msnp;

import github.redsonbr140.msnmessenger.core.*;

import java.io.FileInputStream;
import java.util.Scanner;

/** Signs in to CrossTalk from the desktop. Credentials come only from MSN_USER and MSN_PASS. Commands: see below. */
public class MsnpCli {
    public static void main(String[] a) throws Exception {
        final MsnClient c = new MsnpClient(new FileInputStream(a[0]));
        c.setListener(new MsnListener() {
            void say(String s) { System.out.println(s); }
            public void onSignInProgress(SignInStep s) { say("progress " + s); }
            public void onSignedIn() { say("signed in: " + c.contacts().size() + " contacts, " + c.groups().size() + " groups"); }
            public void onSignedOut(SignInError e, String d) { say("signed out: " + e + " " + d); System.exit(e == null ? 0 : 1); }
            public void onContactListChanged() { say("list changed: " + c.contacts().size()); }
            public void onContactChanged(Contact x) { say("contact " + x.email + " " + x.presence + " psm=" + x.personalMessage + " picture=" + (x.msnObject != null)); }
            public void onAddRequest(String e, String n) { say("add request " + e); }
            public void onMessage(Message m) { say("message " + m.type + " from " + m.sender + (m.offline ? " (offline)" : "") + ": " + m.text); }
            public void onTyping(String p) { say("typing " + p); }
            public void onSendFailed(Message m) { say("send failed to " + m.peer); }
            public void onDisplayPicture(String e, byte[] b) { say("picture " + e + " " + b.length); }
            public void onTransfer(Transfer t) { say("transfer " + t.fileName + " " + t.state + " " + t.done + "/" + t.size); if (t.state == Transfer.State.OFFERED) c.acceptFile(t, "received.bin"); }
        });
        c.signIn(System.getenv("MSN_USER"), System.getenv("MSN_PASS"), Presence.ONLINE);
        MsnClient.Callback cb = new MsnClient.Callback() { public void onResult(boolean ok, String e) { System.out.println(ok ? "ok" : "error: " + e); } };
        Scanner in = new Scanner(System.in, "UTF-8");
        while (in.hasNextLine()) {
            String[] w = in.nextLine().split(" ", 3);
            if (w[0].equals("msg")) { Message m = new Message(); m.peer = w[1]; m.text = w[2]; c.sendMessage(m); }
            else if (w[0].equals("nudge")) c.sendNudge(w[1]);
            else if (w[0].equals("typing")) c.sendTyping(w[1]);
            else if (w[0].equals("add")) c.addContact(w[1], null, cb);
            else if (w[0].equals("remove")) c.removeContact(w[1], cb);
            else if (w[0].equals("block")) c.setBlocked(w[1], true, cb);
            else if (w[0].equals("unblock")) c.setBlocked(w[1], false, cb);
            else if (w[0].equals("accept")) c.answerAddRequest(w[1], true);
            else if (w[0].equals("group")) c.addGroup(w[1], cb);
            else if (w[0].equals("psm")) c.setPersonalMessage(w[1]);
            else if (w[0].equals("picture")) c.requestDisplayPicture(w[1]);
            else if (w[0].equals("setpicture")) c.setDisplayPicture(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(w[1])));
            else if (w[0].equals("file")) c.sendFile(w[1], w[2]);
            else if (w[0].equals("sleep")) Thread.sleep(Long.parseLong(w[1]) * 1000);
            else if (w[0].equals("out")) c.signOut();
        }
    }
}
