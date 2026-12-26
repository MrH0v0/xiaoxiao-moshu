package dev.cleavetime.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.cleavetime.fold.FoldField;
import dev.cleavetime.fold.FoldSpell;
import dev.cleavetime.net.SpellNet.Mode;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid="cleavetime",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class FoldControls {
    private static final KeyMapping SWITCH = new KeyMapping("key.cleavetime.fold_mode", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, KeyMapping.CATEGORY_GAMEPLAY);
    private static boolean down;
    private static final int CYAN = 0xff86f4ea, GOLD = 0xffffcc77;

    private FoldControls() {}

    @SubscribeEvent public static void register(RegisterKeyMappingsEvent event) {
        event.register(SWITCH);
    }

    static boolean switchPressed() {
        boolean pressed = false;
        while (SWITCH.consumeClick()) pressed = true;
        boolean edge = pressed && !down;
        down = SWITCH.isDown();
        return edge;
    }

    static Component hint(GuiGraphics gui, Minecraft game, Mode mode, boolean aiming, FoldField field) {
        boolean auto = field != null ? field.automatic() : mode == Mode.FOLD_AUTO;
        String key = auto ? "fold_auto" : "fold";
        if (field != null) key = "fold_active";
        else if (aiming) {
            if (auto) key = "fold_auto_ready";
            else {
                var target = FoldSpell.pick(game.player);
                int x = gui.guiWidth()/2, y = gui.guiHeight()/2;
                int color = target == null ? 0xffacb5c3 : CYAN;
                int radius = target == null ? 13 : 9;
                for (int sign=-1; sign<=1; sign+=2) {
                    int edge = x+sign*radius;
                    gui.fill(edge,y-3,edge+1,y+4,color);
                    gui.fill(edge,y-3,edge-2*sign,y-2,color);
                    gui.fill(edge,y+3,edge-2*sign,y+4,color);
                }
                if (target != null) {
                    String name = game.font.plainSubstrByWidth(target.getDisplayName().getString(),128);
                    gui.drawCenteredString(game.font,name,x,y+14,CYAN);
                }
                key = target == null ? "fold_search" : "fold_ready";
            }
        }
        var status = Component.translatable("hud.cleavetime."+key,RelicText.value(FoldField.DURATION_SECONDS));
        if (!SWITCH.isUnbound()) {
            status.append("  ").append(Component.translatable(auto ? "hud.cleavetime.fold_to_single"
                    : "hud.cleavetime.fold_to_auto",SWITCH.getTranslatedKeyMessage()).withColor(0xc2d6df));
        }
        return status;
    }

    static void timer(GuiGraphics gui, Minecraft game, FoldField field) {
        int ticks = field.remainingTicks(game.level.getGameTime());
        int tenths = (ticks+1)/2;
        int color = ticks <= 20 ? GOLD : CYAN;
        int x = gui.guiWidth()/2, y = gui.guiHeight()/2+15;
        for (int i=0;i<FoldField.DURATION_SECONDS;i++) {
            int left = x-FoldField.DURATION_SECONDS*3+i*6;
            int fill = Math.clamp(Math.ceilDiv(ticks-20*i,4),0,5);
            gui.fill(left,y,left+5,y+3,0xb0192233);
            if (fill>0) gui.fill(left,y+1,left+fill,y+2,color);
        }
        String seconds = tenths/10+"."+tenths%10;
        gui.drawCenteredString(game.font,Component.translatable(field.automatic() ?
                "hud.cleavetime.fold_auto_time" : "hud.cleavetime.fold_time",seconds),x,y+6,color);
    }
}
