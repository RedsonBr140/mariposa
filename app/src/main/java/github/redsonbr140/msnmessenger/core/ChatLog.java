package github.redsonbr140.msnmessenger.core;

import java.io.IOException;

/** Writes a chat as plain text or as an HTML page, entry by entry. */
public final class ChatLog {
    private final Appendable out;
    private final boolean html;

    public ChatLog(Appendable out, boolean html) { this.out = out; this.html = html; }

    public void begin(String title) throws IOException {
        if (html) out.append("<!DOCTYPE html>\n<html>\n<head>\n<meta charset=\"utf-8\">\n<title>").append(escape(title)).append("</title>\n<style>\n")
                .append("body{font-family:sans-serif;font-size:14px}\np{margin:6px 0}\n.in{color:#06c}\n.out{color:#444}\n.time{color:#888;font-size:12px}\n")
                .append("</style>\n</head>\n<body>\n<h3>").append(escape(title)).append("</h3>\n");
        else out.append(clean(title)).append("\n\n");
    }

    public void entry(String time, String name, boolean incoming, String text) throws IOException {
        if (html) out.append("<p><span class=\"time\">").append(escape(time)).append("</span> <b class=\"").append(incoming ? "in" : "out").append("\">")
                .append(escape(oneLine(name))).append(":</b> ").append(escape(text).replace("\n", "<br>")).append("</p>\n");
        // Further lines are indented, so that no message can pass for several.
        else out.append('[').append(time).append("] ").append(clean(oneLine(name))).append(": ").append(clean(text).replace("\n", "\n    ")).append('\n');
    }

    public void end() throws IOException { if (html) out.append("</body>\n</html>\n"); }

    private static String oneLine(String s) { return s.replaceAll("\\s+", " "); }

    /** One kind of line break, and no other control characters. */
    static String clean(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.replace("\r\n", "\n").replace('\r', '\n').replace('\u2028', '\n').replace('\u2029', '\n').toCharArray())
            if (c == '\n' || c == '\t' || Character.getType(c) != Character.CONTROL) b.append(c);
        return b.toString();
    }

    public static String escape(String s) {
        return clean(s).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
