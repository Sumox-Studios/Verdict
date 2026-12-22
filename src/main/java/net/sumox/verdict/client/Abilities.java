package net.sumox.verdict.client;

/**
 * What the server allows the client to do.
 *
 * @param flying whether the player is flying
 * @param flightAllowed whether the player can start flying
 * @param flySpeed how fast the player flies
 */
public record Abilities(boolean flying, boolean flightAllowed, float flySpeed) {
    static final Abilities DEFAULT = new Abilities(false, false, 0.05f);

    Abilities withFlying(boolean flying) {
        return new Abilities(flying, flightAllowed, flySpeed);
    }
}
