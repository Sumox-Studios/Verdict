package net.sumox.verdict.depthmask;

/**
 * What Depth Mask does for one player at one moment.
 *
 * @param state the reason why things are hidden or not
 * @param chunks how many chunks the client has
 * @param maskedSections how many chunk sections are hidden
 * @param hiddenEntities how many entities are hidden
 * @param lastRevealNanos how long it took to show everything the last time, or -1
 * @param lastRevealSections how many sections that were
 */
public record MaskReport(
        State state, int chunks, int maskedSections, int hiddenEntities, long lastRevealNanos, int lastRevealSections) {
    /** Why things are hidden or not. */
    public enum State {
        OFF("off in this world"),
        EXEMPT("sees everything (spectator, bypass or still joining)"),
        MASKED("masked"),
        PREVIEW("masked, previewing"),
        REVEALING("revealing"),
        REVEALED("revealed"),
        FAILED("sees everything after an error, see the console");

        private final String description;

        State(String description) {
            this.description = description;
        }

        public String description() {
            return description;
        }
    }
}
