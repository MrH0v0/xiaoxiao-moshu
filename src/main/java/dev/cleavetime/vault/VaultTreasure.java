package dev.cleavetime.vault;

import dev.cleavetime.CleaveTime;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Append-only item catalogue. Only the original 24 silhouettes participate in the default ranks. */
public enum VaultTreasure {
    SILVERWING, TIDEFORK, ECLIPSE, SHELLCRESCENT, SUNSPIRE, BLUE_LOTUS,
    FIREWING, STAR_RING, IVORY_FORK, SUN_LOTUS, NIGHTFIN, SKYNEEDLE,
    JADE_RING, CRIMSON_FORK, RIPPLE, DAWNWING, DUSKSPIRE, GOLDEN_CRESCENT,
    JADE_LOTUS, FROSTSPIRE, MOON_RING, AZUREWING, SUNFORK, BLOODFIN,
    MERODACH, DAINSLEIF, DURANDAL, HARPE, VAJRA, CALADBOLG;

    private final ResourceLocation id = ResourceLocation.fromNamespaceAndPath(CleaveTime.ID,
            "vault_" + name().toLowerCase(Locale.ROOT));
    private static final VaultTreasure[] CATALOG = values();
    private static final Map<ResourceLocation, VaultTreasure> BY_ID = new HashMap<>();
    static {
        for (var weapon : CATALOG) BY_ID.put(weapon.id(), weapon);
    }

    public ResourceLocation id() { return id; }
    public static VaultTreasure byId(ResourceLocation id) { return BY_ID.get(id); }
    public static VaultTreasure of(ItemStack stack) {
        return stack.isEmpty() ? null : byId(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    /** The original three staggered ranks use a fixed period, independent of catalogue size. */
    public static VaultTreasure forSlot(int slot) {
        int i = slot >= VaultPattern.SKY_FIRST ? slot - VaultPattern.SKY_FIRST : slot;
        return CATALOG[(i + 7 * (i / 24)) % 24];
    }

    public enum Trait { SPEED, PUSH, LIGHT, WEAKEN, SLOW, PIERCE, SUNDER, REVENGE, BRACE, SEVER, SPARK, FALL }

    public Trait trait() {
        return switch (this) {
            case SILVERWING, FIREWING, DAWNWING, AZUREWING -> Trait.SPEED;
            case TIDEFORK, IVORY_FORK, CRIMSON_FORK, SUNFORK -> Trait.PUSH;
            case ECLIPSE, STAR_RING, JADE_RING, MOON_RING -> Trait.LIGHT;
            case SHELLCRESCENT, NIGHTFIN, GOLDEN_CRESCENT, BLOODFIN -> Trait.WEAKEN;
            case BLUE_LOTUS, SUN_LOTUS, RIPPLE, JADE_LOTUS, FROSTSPIRE -> Trait.SLOW;
            case SUNSPIRE, SKYNEEDLE, DUSKSPIRE -> Trait.PIERCE;
            case MERODACH -> Trait.SUNDER;
            case DAINSLEIF -> Trait.REVENGE;
            case DURANDAL -> Trait.BRACE;
            case HARPE -> Trait.SEVER;
            case VAJRA -> Trait.SPARK;
            case CALADBOLG -> Trait.FALL;
        };
    }

    public String traitKey() { return "trait.cleavetime.vault." + trait().name().toLowerCase(Locale.ROOT); }
    public String itemId() { return id.getPath(); }
}
