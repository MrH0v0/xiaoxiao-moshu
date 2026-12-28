package dev.cleavetime.avenger;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.avenger.EmberSignal.*;
import dev.cleavetime.net.SpellNet;
import dev.cleavetime.time.HourField;
import dev.cleavetime.vault.VaultCast;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** One body, three embers. Only accepted server landings ever become afterimages. */
public final class AvengerCast {
    private static final AtomicLong serial=new AtomicLong();
    private long ticket, refill, next, until;
    private int sparks=3, restraints, slot=-1;
    private final List<Line> path=new ArrayList<>(3);
    private EmberStrike pending;
    private EmberRelease release;
    private final List<EmberCue.Print> prints=new ArrayList<>(3);
    private final List<Vec3> contacts=new ArrayList<>(8);
    private float aimYaw,aimPitch;
    private int broken;
    private Move gesture;
    private VaultCast.Station trip;

    public long ticket() { return ticket; }
    private static int bound(ServerPlayer p) {
        return (HourField.stopped(p)?EmberSignal.STOP:0) | (SpellNet.chained(p)?EmberSignal.LOCK:0);
    }
    private void emit(ServerPlayer p, Beat beat, long end, List<Line> lines) {
        new EmberSignal(p.getId(),ticket,p.level().getGameTime(),sparks,refill,end,restraints,beat,
                List.copyOf(lines)).send(p);
        if (beat==Beat.STATE || beat==Beat.CLEAR) return;
        boolean strike=beat==Beat.DRAW || beat==Beat.PUNCH;
        new EmberCue(p.getId(),strike ? pending.impact()-3 : p.level().getGameTime(),end,gesture,beat,
                beat==Beat.BREAK?broken:0,aimYaw,aimPitch,List.copyOf(prints),
                strike?List.copyOf(lines):List.of(),List.copyOf(contacts)).send(p);
    }
    public void sync(ServerPlayer p) { emit(p,Beat.STATE,until,path); }
    private void reset() { path.clear(); prints.clear(); contacts.clear(); pending=null; release=null; until=0; }
    public void cancel(ServerPlayer p) {
        boolean visible=!path.isEmpty() || pending!=null || release!=null;
        reset();
        slot=-1;
        ticket=0;
        if (visible) emit(p,Beat.CLEAR,0,List.of());
    }
    public void inherit(AvengerCast previous) {
        refill=previous.refill;
        sparks=previous.sparks;
        next=previous.next;
    }
    public void tick(ServerPlayer p, boolean selected, VaultCast.Station station) {
        long now=p.level().getGameTime();
        int active=selected && SpellNet.canCast(p) ? p.getInventory().selected : -1;
        if (trip!=station) trip=null;
        int flags=active>=0 ? bound(p) : HourField.stopped(p) ? EmberSignal.STOP : 0;
        boolean dirty=flags!=restraints;
        if ((flags & EmberSignal.STOP)!=0) {
            p.setDeltaMovement(Vec3.ZERO);
            if ((restraints & EmberSignal.STOP)==0) {
                p.stopUsingItem();
                Vec3 hold=p.position();
                p.teleportTo(hold.x,hold.y,hold.z);
            }
        }
        restraints=flags;
        if (active!=slot) {
            cancel(p);
            slot=active;
            dirty=true;
            if (slot>=0) ticket=serial.incrementAndGet();
        }
        while (sparks<3 && now>=refill) {
            refill=++sparks==3 ? 0 : refill+40;
            dirty|=active>=0;
        }
        if (release!=null) {
            long age=now-release.start;
            if (flags!=0 || !release.active(p)) {
                reset();
                emit(p,Beat.CLEAR,0,List.of());
            } else if (age>=EmberRelease.IMPACT) {
                release.aim(p);
                release.land(p,contacts);
                showRelease(p,Beat.PUNCH);
                p.level().playSound(null,p.blockPosition(),SoundEvents.PLAYER_ATTACK_SWEEP,SoundSource.PLAYERS,1.1f,.63f);
                p.level().playSound(null,p.blockPosition(),SoundEvents.FIRECHARGE_USE,SoundSource.PLAYERS,.88f,.54f);
                reset();
            } else if (age==EmberRelease.LOCK_ON) {
                release.aim(p);
                showRelease(p,Beat.DRAW);
                p.level().playSound(null,p.blockPosition(),SoundEvents.PLAYER_ATTACK_SWEEP,SoundSource.PLAYERS,.82f,1.62f);
            }
        } else if (pending!=null && now>=pending.impact()) {
            if (flags==0) {
                emit(p,Beat.PUNCH,now+7,pending.land(p,contacts));
                p.level().playSound(null,p.blockPosition(),SoundEvents.PLAYER_ATTACK_SWEEP,SoundSource.PLAYERS,.76f,.78f);
            } else emit(p,Beat.CLEAR,0,List.of());
            reset();
        } else if (!path.isEmpty() && now>=until) {
            reset();
            emit(p,Beat.CLEAR,0,List.of());
        }
        if (dirty) sync(p);
    }

    public void accept(ServerPlayer p, Input in, VaultCast.Station station) {
        if (ticket==0 || ticket!=in.ticket() || in.slot()!=slot || p.getInventory().selected!=slot
                || !SpellNet.canCast(p) || p.isSpectator()) return;
        ticket=serial.incrementAndGet();
        restraints=bound(p);
        long now=p.level().getGameTime();
        if (Math.abs(in.forward())>1 || Math.abs(in.right())>1 || pending!=null || release!=null
                || !Float.isFinite(in.yaw()) || !Float.isFinite(in.pitch()) || Math.abs(in.pitch())>90
                || in.tick()<now-16 || in.tick()>now+16) {
            sync(p);
            return;
        }
        if (now>=until) reset();
        if (in.move()==Move.RELEASE) {
            if (sparks!=3 || now<next && restraints==0) { sync(p); return; }
            reset();
            broken=restraints;
            if (broken!=0) unbind(p,in);
            sparks=0;
            refill=now+40;
            next=now+EmberRelease.IMPACT;
            gesture=Move.RELEASE;
            aimYaw=p.getYRot();
            aimPitch=p.getXRot();
            release=new EmberRelease(p,now,aimYaw);
            until=now+EmberRelease.IMPACT;
            prints.add(new EmberCue.Print(p.position(),p.position(),now,aimYaw,false));
            showRelease(p,Beat.DRAW);
            p.level().playSound(null,p.blockPosition(),broken!=0?SoundEvents.CHAIN_BREAK:SoundEvents.FIRECHARGE_USE,
                    SoundSource.PLAYERS,1.05f,.72f);
            return;
        }
        if (in.move()==Move.GATHER || in.move()==Move.SWEEP) {
            if (!path.isEmpty() && restraints==0) {
                pending=EmberStrike.prepare(p,path,in.move()==Move.SWEEP);
                if (pending!=null) {
                    path.clear();
                    until=0;
                    gesture=in.move();
                    aimYaw=p.getYRot(); aimPitch=p.getXRot();
                    emit(p,Beat.DRAW,pending.impact(),pending.lines());
                    return;
                }
                p.displayClientMessage(Component.translatable("message.cleavetime.avenger_no_aim"),true);
            }
            sync(p);
            return;
        }
        boolean escape=in.move()==Move.ESCAPE;
        if (escape ? restraints==0 || sparks!=3 : restraints!=0 || sparks==0 || now<next) {
            sync(p);
            return;
        }
        if (escape) {
            broken=restraints;
            unbind(p,in);
            reset();
        }
        Vec3 start=p.position();
        Vec3 direction=EmberPath.heading(p.getYRot(),in.forward(),in.right());
        Vec3 end=EmberPath.landing(p,direction,in.move()==Move.STEP?EmberPath.LONG:EmberPath.SHORT);
        if (!escape && start.distanceToSqr(end)<4-1e-6) {
            p.displayClientMessage(Component.translatable("message.cleavetime.avenger_blocked"),true);
            sync(p);
            return;
        }
        if (!start.equals(end)) {
            p.setDeltaMovement(Vec3.ZERO);
            p.teleportTo(end.x,end.y,end.z);
        }
        next=now+6;
        refill=now+40;
        sparks=escape ? 0 : sparks-1;
        Line line=new Line(start,p.position());
        gesture=in.move();
        aimYaw=p.getYRot(); aimPitch=p.getXRot();
        prints.add(new EmberCue.Print(start,p.position(),now,aimYaw,in.move()!=Move.STEP));
        p.level().playSound(null,p.blockPosition(),escape?SoundEvents.CHAIN_BREAK:SoundEvents.FIRECHARGE_USE,
                SoundSource.PLAYERS,escape?.93f:.41f,escape?.76f:1.75f-sparks*.19f);
        if (escape) {
            emit(p,Beat.BREAK,now+12,List.of(line));
        } else {
            path.add(line);
            until=now+32;
            if (station!=null && path.size()==3 && station.crossing(path.getFirst().from(),start,p.position())) {
                trip=station;
                station.trigger();
            }
            emit(p,Beat.DASH,until,path);
        }
    }
    private void unbind(ServerPlayer p,Input in) {
        // A stopped connection ignores ordinary rotation packets. Keep the aimed view.
        p.setYRot(in.yaw());
        p.setXRot(in.pitch());
        SpellNet.breakChains(p);
        HourField.escape(p);
        restraints=bound(p);
    }
    private void showRelease(ServerPlayer p,Beat beat) {
        long end=release.start+(beat==Beat.PUNCH?EmberRelease.END:EmberRelease.IMPACT);
        new EmberSignal(p.getId(),ticket,p.level().getGameTime(),sparks,refill,end,restraints,beat,List.of()).send(p);
        new EmberCue(p.getId(),release.start,end,Move.RELEASE,beat,broken,aimYaw,aimPitch,
                List.copyOf(prints),release.lines(),List.copyOf(contacts)).send(p);
    }
    public void fired(ServerPlayer p, VaultCast.Station station) {
        if (station!=trip) return;
        trip=null;
        var key=CleaveTime.id("wenzhou_to_canada");
        var goal=p.serverLevel().getServer().getAdvancements().get(key);
        if (goal!=null) p.getAdvancements().award(goal,"crossed");
    }
}
