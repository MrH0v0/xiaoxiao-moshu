package dev.cleavetime.vault;

import java.util.Locale;

/** The first rank of VaultMetal, in firing order. Saved items use names, never slot numbers. */
public enum VaultTreasure {
    SILVERWING, TIDEFORK, ECLIPSE, SHELLCRESCENT, SUNSPIRE, BLUE_LOTUS,
    FIREWING, STAR_RING, IVORY_FORK, SUN_LOTUS, NIGHTFIN, SKYNEEDLE,
    JADE_RING, CRIMSON_FORK, RIPPLE, DAWNWING, DUSKSPIRE, GOLDEN_CRESCENT,
    JADE_LOTUS, FROSTSPIRE, MOON_RING, AZUREWING, SUNFORK, BLOODFIN;

    public String itemId() {
        return "vault_" + name().toLowerCase(Locale.ROOT);
    }
}
