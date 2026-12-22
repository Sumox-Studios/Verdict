package net.sumox.verdict.check;

/** What kind of cheating a check looks for. */
public enum CheckCategory {
    MOVEMENT("Movement"),
    COMBAT("Combat"),
    WORLD("World"),
    PACKETS("Packets");

    private final String displayName;

    CheckCategory(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
