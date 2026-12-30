package github.redsonbr140.msnmessenger.core;

/** Presence values and their MSNP codes. The UI shows IDLE as AWAY and LUNCH as AWAY. */
public enum Presence {
    ONLINE("NLN"), BUSY("BSY"), BE_RIGHT_BACK("BRB"), AWAY("AWY"), IDLE("IDL"), ON_PHONE("PHN"), LUNCH("LUN"),
    /** Our own "appear offline". */
    HIDDEN("HDN"),
    OFFLINE("FLN");

    public final String code;

    Presence(String code) { this.code = code; }

    public static Presence fromCode(String code) {
        for (Presence p : values()) if (p.code.equals(code)) return p;
        return ONLINE;
    }
}
