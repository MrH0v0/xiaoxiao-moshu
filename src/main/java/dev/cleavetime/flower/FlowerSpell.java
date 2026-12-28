package dev.cleavetime.flower;

import dev.cleavetime.flower.FlowerField.Bloom;
import dev.cleavetime.flower.FlowerField.Plan;
import dev.cleavetime.flower.FlowerSignal.Gesture;
import dev.cleavetime.flower.FlowerSignal.Input;
import dev.cleavetime.flower.FlowerSignal.Stage;
import dev.cleavetime.net.SpellNet;
import dev.cleavetime.time.LocalTime;
import dev.cleavetime.world.TerrainDestruction;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

/** One outstanding gesture and one bounded field per player. No scheduled blocks or flower entities. */
public final class FlowerSpell {
    public static final int TAP = 6, READY = 24, TIMEOUT = 200;
    private static final Map<ServerPlayer,FlowerSpell> sessions = new WeakHashMap<>();
    private final ServerLevel level;
    private final Set<UUID> wreaths = new HashSet<>();
    private final Deque<Bloom> pending = new ArrayDeque<>();
    private int serial, slot, hurt;
    private long pressed, nextPress, advanced = -1;
    private boolean holding, keep, creative;
    private ItemStack sample = ItemStack.EMPTY;
    private Plan plan;
    private FlowerSignal wave;

    private FlowerSpell(ServerLevel level) { this.level=level; }

    public static void leave(ServerPlayer p) { sessions.remove(p); }
    public static void unload(ServerLevel level) { sessions.values().removeIf(s -> s.level==level); }

    public static FlowerSignal active(ServerPlayer p) {
        var state = sessions.get(p);
        return state==null ? null : state.wave;
    }

    public static Plan preview(ServerPlayer p) {
        var state = sessions.get(p);
        return state==null ? null : state.plan;
    }

    public static int crowns(ServerPlayer owner) {
        var state=sessions.get(owner);
        return state==null ? 0 : state.wreaths.size();
    }

    public static int meal(Player p) {
        if (p.isCreative()) return FlowerField.MAX_PLANTS;
        int count=0;
        for (int i=0;i<9;i++) {
            var stack=p.getInventory().getItem(i);
            if (stack.is(Items.BONE_MEAL)) count+=stack.getCount();
        }
        return Math.min(count,FlowerField.MAX_PLANTS);
    }

    private static ItemStack payment(ServerPlayer p) {
        for (int i=0;i<9;i++) {
            var stack=p.getInventory().getItem(i);
            if (stack.is(Items.BONE_MEAL)) return stack;
        }
        return ItemStack.EMPTY;
    }

    private static void note(ServerPlayer p,String id) {
        p.displayClientMessage(Component.translatable("flower.cleavetime."+id),true);
    }

    private boolean valid(ServerPlayer p) {
        return p.level()==level && !p.isRemoved() && SpellNet.flowerSelected(p)
                && p.getInventory().selected==slot && p.hurtTime<=hurt && creative==p.isCreative()
                && ItemStack.matches(sample,p.getOffhandItem());
    }

    public static void input(ServerPlayer p, Input in) {
        if (!SpellNet.flowerSelected(p)) return;
        var state=sessions.computeIfAbsent(p,unused -> new FlowerSpell(p.serverLevel()));
        if (state.level!=p.level()) {
            state=new FlowerSpell(p.serverLevel());
            sessions.put(p,state);
        }
        if (in.gesture()==Gesture.PRESS || in.gesture()==Gesture.PLANT) state.press(p,in);
        else if (state.holding && in.serial()==state.serial) state.release(p,in.gesture());
    }

    private void press(ServerPlayer p, Input in) {
        long now=level.getGameTime();
        if (in.serial()<=serial || holding || now<nextPress) return;
        if (!pending.isEmpty()) { note(p,"active"); return; }
        serial=in.serial();
        nextPress=now+3;
        sample=p.getOffhandItem().copy();
        var flower=Wildflower.sample(sample);
        if (!sample.isEmpty() && flower==null) { note(p,"sample"); return; }
        if (flower!=null) Wildflower.remember(p,flower);
        // A short recognition flourish can yield immediately to the first full field.
        if (wave!=null && wave.brief()) wave=null;
        keep=in.gesture()==Gesture.PLANT && TerrainDestruction.allowed(level);
        if (!keep && in.gesture()==Gesture.PLANT) note(p,"protected");
        creative=p.isCreative();
        slot=p.getInventory().selected;
        hurt=p.hurtTime;
        pressed=now;
        holding=true;
        plan=null;
        signal(p,Stage.HAND,List.of()).show(p);
    }

    private FlowerSignal signal(ServerPlayer p,Stage stage,List<Bloom> blooms) {
        var kind=Wildflower.memory(p).last();
        if (kind==null && stage==Stage.HAND) stage=Stage.WIND;
        return new FlowerSignal(stage,p.getId(),serial,level.getGameTime(),
                kind==null?Wildflower.DAISY:kind,blooms);
    }

    private void cancel(ServerPlayer p) {
        if (holding) signal(p,Stage.STOP,List.of()).show(p);
        holding=false;
        plan=null;
    }

    private void release(ServerPlayer p, Gesture gesture) {
        long age=level.getGameTime()-pressed;
        if (!valid(p) || age<0 || age>=TIMEOUT || gesture==Gesture.CANCEL) { cancel(p); return; }
        boolean tap=gesture==Gesture.TAP;
        boolean study=false;
        if (tap ? age>TAP : age<READY || plan==null) { cancel(p); return; }
        if (tap) {
            BlockPos hit=FlowerField.aim(p);
            if (hit==null) { note(p,"aim"); cancel(p); return; }
            var target=level.getBlockState(hit);
            var real=Wildflower.growing(target);
            if (sample.isEmpty() && real!=null) {
                study=true;
                Wildflower.remember(p,real);
                keep=false;
            } else if (sample.isEmpty() && !keep && crown(p,hit)) {
                cancel(p);
                return;
            }
            if (wave!=null) { if (real==null) note(p,"active"); cancel(p); return; }
            var kind=Wildflower.memory(p).last();
            if (kind==null) { note(p,"first"); cancel(p); return; }
            var ground=FlowerField.soil(target)?hit:hit.below();
            plan=FlowerField.tap(p,ground,kind,keep?meal(p):0);
            if (keep && plan.blooms().isEmpty()) plan=FlowerField.tap(p,ground,kind,0);
        }
        if (plan.blooms().isEmpty()) { note(p,"aim"); cancel(p); return; }
        holding=false;
        wave=signal(p,study?Stage.STUDY:tap?Stage.SHORT:Stage.FIELD,plan.blooms());
        wreaths.clear();
        if (keep && TerrainDestruction.allowed(level)) {
            plan.blooms().stream().filter(Bloom::plant).sorted(Comparator.comparingInt(Bloom::delay)).forEach(pending::add);
            if (pending.isEmpty()) note(p,meal(p)==0?"empty":"blocked");
        }
        plan=null;
        wave.show(p);
        level.playSound(null,p.blockPosition(),SoundEvents.GRASS_STEP,SoundSource.PLAYERS,.68f,1.15f);
    }

    /** The crosshair hint and the server use the same cell and bloom window. */
    public static Bloom crownBloom(FlowerSignal field, Level level, BlockPos hit) {
        if (field.stage()!=Stage.FIELD) return null;
        var at=FlowerField.soil(level.getBlockState(hit))?hit.above():hit;
        if (!FlowerField.visible(level.getBlockState(at))) return null;
        long age=level.getGameTime()-field.start();
        for (var b:field.blooms())
            if (at.equals(b.at()) && age>=b.delay()+6 && age<b.delay()+164) return b;
        return null;
    }

    private static boolean crown(ServerPlayer p, BlockPos hit) {
        for (var owner:sessions.values()) {
            var field=owner.wave;
            if (owner.level!=p.level() || field==null) continue;
            var b=crownBloom(field,owner.level,hit);
            if (b==null) continue;
            if (owner.wreaths.add(p.getUUID())) {
                new FlowerSignal(Stage.CROWN,p.getId(),field.serial(),p.level().getGameTime(),b.kind(),List.of()).show(p);
                owner.level.playSound(null,b.at(),SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,.65f,1.3f);
            }
            return true;
        }
        return false;
    }

    public static void tick(ServerLevel level) {
        for (var e:sessions.entrySet()) {
            var p=e.getKey();
            var state=e.getValue();
            if (state.level==level && p!=null) state.advance(p);
        }
    }

    private void advance(ServerPlayer p) {
        long now=level.getGameTime();
        if (advanced==now) return;
        advanced=now;
        if (p.isRemoved() || !p.isAlive() || p.level()!=level) {
            holding=false; plan=null; wave=null; pending.clear();
            return;
        }
        if (wave!=null && now-wave.start()>=wave.lifetime()) { wave=null; pending.clear(); wreaths.clear(); }
        if (holding || !pending.isEmpty()) {
            if (!valid(p)) { cancel(p); pending.clear(); return; }
            if (!TerrainDestruction.allowed(level)) {
                if (keep) note(p,"protected");
                if (keep && plan!=null) signal(p,Stage.PREVIEW,List.of()).show(p);
                keep=false;
                pending.clear();
            }
        }
        if (holding && now-pressed>=TIMEOUT) cancel(p);
        if (holding && now-pressed>=READY && plan==null) {
            var palette=Wildflower.memory(p);
            if (wave!=null || palette.last()==null) {
                note(p,wave!=null?"active":"first"); cancel(p); return;
            }
            if (!sample.isEmpty()) palette=new Wildflower.Memory(1<<palette.last().ordinal(),palette.last());
            plan=FlowerField.longCast(p,palette,keep?meal(p):0);
            if (plan.blooms().isEmpty()) { note(p,"aim"); cancel(p); return; }
            signal(p,Stage.PREVIEW,plan.blooms().stream().filter(Bloom::plant).toList()).show(p);
            level.playSound(null,p.blockPosition(),SoundEvents.GRASS_HIT,SoundSource.PLAYERS,.6f,1.45f);
        }
        if (wave==null) return;
        long age=now-wave.start();
        if (age<=60) {
            for (var b:wave.blooms()) if (b.from()!=null && b.delay()==age) {
                level.playSound(null,b.at(),SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,.35f,1.45f);
                break;
            }
        }
        for (int i=0; i<4 && !pending.isEmpty() && pending.peek().delay()<=age; i++) {
            if (!TerrainDestruction.allowed(level) || !valid(p)) { pending.clear(); break; }
            var b=pending.remove();
            plant(p,b);
        }
    }

    private static void plant(ServerPlayer caster, Bloom bloom) {
        var l=caster.serverLevel();
        var at=bloom.at();
        var material=payment(caster);
        if (!FlowerField.plantable(caster,at,bloom.kind()) || !caster.isCreative() && material.isEmpty()) return;
        var state=bloom.kind().block.defaultBlockState();
        var snapshot=BlockSnapshot.create(l.dimension(),l,at);
        if (!l.setBlock(at,state,Block.UPDATE_CLIENTS)) return;
        if (EventHooks.onBlockPlace(caster,snapshot,Direction.UP)) { snapshot.restore(); return; }
        if (!l.getBlockState(at).is(bloom.kind().block)) return;
        if (!caster.isCreative()) material.shrink(1);
        LocalTime.transaction(l,new AABB(at).minmax(caster.getBoundingBox()));
        l.updateNeighborsAt(at,state.getBlock());
    }
}
