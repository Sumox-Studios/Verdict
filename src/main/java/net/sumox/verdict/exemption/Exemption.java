package net.sumox.verdict.exemption;

/** A reason not to check a player. */
public enum Exemption {
    /** The player's state is missing or outdated, or the client stopped answering pings. Applies to every check. */
    UNKNOWN_STATE("state unknown"),
    /** The player has the bypass permission. Applies to every check. */
    BYPASS("bypass permission"),
    CREATIVE_OR_SPECTATOR("creative or spectator mode"),
    FLIGHT_ALLOWED("flight allowed"),
    DEAD("dead"),
    VEHICLE("in a vehicle"),
    JOINED("just joined"),
    /** The server moved the player, or is waiting for the client to confirm it. Also covers respawns. */
    TELEPORTED("teleported"),
    /** Verdict moved the player back. */
    SETBACK("moved back");

    private final String description;

    Exemption(String description) {
        this.description = description;
    }

    /** Whether this applies to every check, no matter what the check asks for. */
    boolean always() {
        return this == UNKNOWN_STATE || this == BYPASS;
    }

    /** The reason for staff. */
    public String description() {
        return description;
    }
}
