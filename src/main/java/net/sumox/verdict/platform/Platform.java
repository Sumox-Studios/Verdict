package net.sumox.verdict.platform;

import java.util.function.Predicate;
import net.kyori.adventure.key.Key;

/** The server software Verdict is running on. */
public enum Platform {
    PAPER("Paper"),
    FOLIA("Folia");

    private static final Key FOLIA_BRAND = Key.key("papermc", "folia");

    private final String displayName;

    Platform(String displayName) {
        this.displayName = displayName;
    }

    /**
     * Detects the platform. Folia is also compatible with the Paper brand, so only the Folia brand is checked.
     *
     * @param isBrandCompatible whether the server is compatible with a given brand
     * @return the detected platform
     */
    public static Platform detect(Predicate<Key> isBrandCompatible) {
        return isBrandCompatible.test(FOLIA_BRAND) ? FOLIA : PAPER;
    }

    public String displayName() {
        return displayName;
    }
}
