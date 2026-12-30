package github.redsonbr140.msnmessenger.core;

public class Group {
    public final String id;
    public volatile String name;

    public Group(String id, String name) { this.id = id; this.name = name; }
}
