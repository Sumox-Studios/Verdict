package net.sumox.verdict.exemption;

/** A reason not to check a player. */
public enum Exemption {
    /** The player's state is missing or outdated, or the client stopped answering pings. Applies to every check. */
    UNKNOWN_STATE,
    /** The player has the bypass permission. Applies to every check. */
    BYPASS,
    CREATIVE_OR_SPECTATOR,
    FLIGHT_ALLOWED,
    DEAD,
    VEHICLE,
    JOINED,
    /** The server moved the player, or is waiting for the client to confirm it. Also covers respawns. */
    TELEPORTED;

    /** Whether this applies to every check, no matter what the check asks for. */
    boolean always() {
        return this == UNKNOWN_STATE || this == BYPASS;
    }
}
