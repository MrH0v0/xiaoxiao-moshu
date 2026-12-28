package dev.cleavetime.client;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.explosion.ExplosionCast;
import dev.cleavetime.net.MindDial.Seal;
import dev.cleavetime.net.SpellNet;
import dev.cleavetime.net.SpellNet.Mode;
import dev.cleavetime.vault.VaultTreasure;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** Client-only engraving. Never writes a name, lore, or other component onto a saved stack. */
@EventBusSubscriber(modid = CleaveTime.ID, value = Dist.CLIENT)
public final class RelicText {
    private static final ResourceLocation LETTERS = CleaveTime.id("inscription");
    private record Ink(int title, int accent, int shadow) {}
    private static final Ink HOLY = new Ink(Seal.HOLY.color, 0x9adfff, 0x274b93);
    private static final Ink MORGAN = new Ink(0xff92ac, 0xd5acff, 0x781d51);
    private static final Ink LANCE = new Ink(0x91fff3, 0xffdb82, 0x30758b);
    private static final Ink EA = new Ink(0xffd574, 0xff8469, 0x962827);
    private static final Ink BLAST = new Ink(0xff9363, 0xffda6c, 0x992e1a);
    private static final Ink VAULT = new Ink(Seal.VAULT.color, 0xf5c26a, 0x714125);

    private RelicText() {}

    private static Ink ink(Mode mode) {
        return switch (mode) {
            case EXCALIBUR -> HOLY;
            case MORGAN -> MORGAN;
            case RHONGOMYNIAD -> LANCE;
            case EA -> EA;
            case EXPLOSION -> BLAST;
            case VAULT, VAULT_SKY, CHAIN -> VAULT;
            default -> throw new IllegalArgumentException("No item for " + mode);
        };
    }

    static int color(Mode mode) {
        return switch (mode) {
            case CLEAVE, UNBOUND -> Seal.CLEAVE.color;
            case SKY -> 0xffce76;
            case MOON -> Seal.MOON.color;
            case FOLD -> Seal.FOLD.color;
            case FOLD_AUTO -> Seal.AUTO.color;
            case RHO_AIAS -> Seal.WARD.color;
            case GAE_BOLG -> Seal.GAE_BOLG.color;
            case TIME -> Seal.TIME.color;
            case AVENGER -> Seal.AVENGER.color;
            case FLOWER -> Seal.FLOWER.color;
            default -> ink(mode).title;
        };
    }

    static MutableComponent inscription(String id, Object... args) {
        return Component.translatable("inscription.cleavetime." + id, args)
                .withStyle(style -> style.withFont(LETTERS).withItalic(id.equals("explosion_staff")));
    }

    static Component value(Object value) {
        return Component.literal(value.toString()).withColor(0xfff4df);
    }

    // A narrow backing keeps the text readable even inside the gold beam or the blast circle.
    static void hint(GuiGraphics gui, Font font, FormattedCharSequence line, int x, int y, int color) {
        int width = font.width(line);
        int left = x - width / 2 - 5, right = left + width + 10;
        gui.fill(left, y - 1, right, y + font.lineHeight + 1, 0xab0c0b18);
        gui.fill(left, y + 2, left + 1, y + 6, 0xd0000000 | color);
        gui.fill(right - 1, y + 2, right, y + 6, 0xd0000000 | color);
        gui.drawCenteredString(font, line, x, y, color);
    }

    private static VaultTreasure treasure(ItemStack stack) {
        return VaultTreasure.of(stack);
    }

    @SubscribeEvent
    public static void describe(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        var lines = event.getToolTip();
        if (lines.isEmpty()) return;
        var treasure = treasure(stack);
        var mode = SpellNet.relic(stack);
        if (treasure == null && mode == null) return;

        Ink ink = treasure == null ? ink(mode) : VAULT;
        if (!stack.has(DataComponents.CUSTOM_NAME) && !stack.has(DataComponents.ITEM_NAME)) {
            int title = treasure == null ? ink.title : VaultMetal.titleColor(treasure);
            lines.set(0, lines.getFirst().copy().withColor(title));
        }
        if (stack.has(DataComponents.HIDE_ADDITIONAL_TOOLTIP)) return;

        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        var line = treasure == null ? inscription(id)
                : inscription("vault", String.format(java.util.Locale.ROOT, "%02d", treasure.ordinal() + 1));
        lines.add(1, line.withColor(ink.accent));
        lines.add(2, Component.translatable("tooltip.cleavetime." + id).withColor(0xe4dee9));
        if (treasure != null) {
            lines.add(3, Component.translatable(treasure.traitKey()).withColor(0xffd88d));
            lines.add(4, Component.translatable("tooltip.cleavetime.vault_use").withColor(0xb9bfd4));
            return;
        }

        var use = switch (mode) {
            case RHONGOMYNIAD -> Component.translatable("tooltip.cleavetime.rhongomyniad_use");
            case EA -> Component.translatable("tooltip.cleavetime.ea_use");
            case EXPLOSION -> Component.translatable("tooltip.cleavetime.staff_use", value(ExplosionCast.CHARGE / 20));
            default -> Component.translatable("tooltip.cleavetime.sword_use", value(mode.sword.chargeTicks / 20));
        };
        lines.add(3, use.withColor(0xb9bfd4));
        if(mode.sword!=null) {
            lines.add(4,Component.translatable("tooltip.cleavetime.sword_combo").withColor(0xe4dee9));
            lines.add(5,Component.translatable("tooltip.cleavetime."+id+"_moves").withColor(ink.accent));
        }
    }

    @SubscribeEvent
    public static void frame(RenderTooltipEvent.Color event) {
        var stack = event.getItemStack();
        var mode = SpellNet.relic(stack);
        if (mode == null && treasure(stack) == null) return;
        Ink ink = mode == null ? VAULT : ink(mode);
        event.setBackgroundStart(0xf3100e1b);
        event.setBackgroundEnd(0xf5090811);
        event.setBorderStart(0xe0000000 | ink.title);
        event.setBorderEnd(0xd0000000 | ink.shadow);
    }
}
