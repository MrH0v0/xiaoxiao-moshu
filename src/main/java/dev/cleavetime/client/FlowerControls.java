package dev.cleavetime.client;

import dev.cleavetime.flower.FlowerSignal;
import dev.cleavetime.flower.FlowerSignal.Gesture;
import dev.cleavetime.flower.FlowerSignal.Input;
import dev.cleavetime.flower.FlowerSignal.Stage;
import dev.cleavetime.flower.FlowerSpell;
import dev.cleavetime.flower.Wildflower;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** A wheel choice arms one planting gesture. A long release needs the matching server preview. */
final class FlowerControls {
    private static boolean keep, acknowledged;
    private static int serial, slot;
    private static long pressed = -1;
    private static ItemStack sample = ItemStack.EMPTY;

    static void select(boolean plant) {
        keep=plant;
        slot=Minecraft.getInstance().player.getInventory().selected;
    }

    static void clear() {
        keep=acknowledged=false;
        pressed=-1;
        sample=ItemStack.EMPTY;
    }

    static void begin(Minecraft game) {
        pressed=game.level.getGameTime();
        acknowledged=false;
        sample=game.player.getOffhandItem().copy();
        new Input(keep?Gesture.PLANT:Gesture.PRESS,++serial).send();
    }

    private static FlowerSignal preview(Minecraft game) {
        for (var s:FlowerSignal.on(game.level)) {
            if (s.stage()==Stage.PREVIEW && s.actor()==game.player.getId() && s.serial()==serial) return s;
        }
        return null;
    }

    static void end(Minecraft game, boolean release) {
        if (pressed<0) return;
        Gesture gesture=Gesture.CANCEL;
        if (release && game.level!=null && game.player!=null && ItemStack.matches(sample,game.player.getOffhandItem())) {
            long age=game.level.getGameTime()-pressed;
            if (age>=0 && age<=FlowerSpell.TAP) gesture=Gesture.TAP;
            else if (preview(game)!=null) gesture=Gesture.RELEASE;
        }
        new Input(gesture,serial).send();
        clear();
    }

    static void tick(Minecraft game) {
        FlowerSignal.expire(game.level);
        if (game.player==null) return;
        if (pressed>=0) {
            boolean visible=false;
            for (var signal:FlowerSignal.on(game.level)) {
                if (signal.hand() && signal.actor()==game.player.getId() && signal.serial()==serial) visible=true;
            }
            if (acknowledged && !visible || !ItemStack.matches(sample,game.player.getOffhandItem())
                    || game.level.getGameTime()-pressed>=FlowerSpell.TIMEOUT) {
                PalmCasting.end(false);
                end(game,false);
            } else acknowledged=visible;
        }
        if (keep && slot!=game.player.getInventory().selected) keep=false;
    }

    static Component hint(Minecraft game) {
        var item=game.player.getOffhandItem();
        if (!item.isEmpty() && Wildflower.sample(item)==null) return null;
        if (pressed>=0) {
            var plan=preview(game);
            if (plan!=null) {
                int n=plan.blooms().size();
                if (n==0) return text(keep?"view":"ready");
                return text(game.player.isCreative()?"free":"cost",n);
            }
            long age=game.level.getGameTime()-pressed;
            return age>FlowerSpell.TAP?text("hold"):null;
        }
        if (keep) {
            int n=Math.min(3,FlowerSpell.meal(game.player));
            return n==0?text("empty"):text("tap",n);
        }
        if (!item.isEmpty() || !game.player.getMainHandItem().isEmpty()
                || !(game.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
                || game.player.getEyePosition().distanceToSqr(hit.getLocation())>16) return null;
        var signals=FlowerSignal.on(game.level);
        for (var s:signals)
            if (s.actor()==game.player.getId() && (s.hand() || s.stage()==Stage.CROWN)) return null;
        for (var s:signals)
            if (FlowerSpell.crownBloom(s,game.level,hit.getBlockPos())!=null) return text("weave");
        return null;
    }

    private static Component text(String key,Object... args) {
        return Component.translatable("flower.cleavetime."+key,args);
    }
}
