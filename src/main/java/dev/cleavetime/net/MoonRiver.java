package dev.cleavetime.net;

import dev.cleavetime.moon.MoonPath;
import dev.cleavetime.moon.MoonSignal;
import dev.cleavetime.moon.MoonSignal.Stage;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;

/** The water belongs to the level. Leaving the game only relinquishes one swimmer. */
public final class MoonRiver {
    static final String KEY="cleavetime:moon_shore";
    private static final Map<ServerLevel,Map<Integer,MoonRiver>> levels=new HashMap<>();
    private final ServerLevel level;
    private final int caster, slot, phase;
    private final long cast;
    private final MoonPath.Pool pool;
    private final Map<UUID,Swimmer> team=new LinkedHashMap<>();
    private final Set<UUID> boarded=new HashSet<>();
    private MoonPath path;
    private Stage stage=Stage.HOLD;
    private long since;
    private int hurt;
    private boolean sealed, arrived;

    private MoonRiver(ServerPlayer p, MoonPath.Pool pool) {
        this.pool=pool;
        level=p.serverLevel();
        caster=p.getId();
        phase=MoonPath.phase(level,pool.cell());
        slot=p.getInventory().selected;
        hurt=p.hurtTime;
        since=cast=level.getGameTime();
        // A closed path only carries the launch point during the scoop.
        path=MoonPath.between(p.position(),p.position().add(0,0,4));
    }
    private static boolean able(ServerPlayer p) {
        return p.isAlive() && !p.isRemoved() && !p.isSpectator() && p.mayBuild() && !p.isSleeping()
                && !p.isPassenger() && !p.isFallFlying() && !p.getAbilities().flying
                && p.containerMenu==p.inventoryMenu;
    }
    private static void hint(ServerPlayer p,String id) {
        p.displayClientMessage(Component.translatable("hud.cleavetime.moon_"+id),true);
    }
    private static MoonRiver own(ServerPlayer p) {
        return levels.getOrDefault(p.serverLevel(),Map.of()).get(p.getId());
    }
    static MoonRiver riding(ServerPlayer p) {
        var rivers=levels.get(p.serverLevel());
        if (rivers!=null) for (var river:rivers.values()) if (river.team.containsKey(p.getUUID())) return river;
        return null;
    }
    /** Only the short, server-driven swim inside this particular ribbon supports hovering. */
    public static boolean supported(ServerPlayer p) {
        MoonRiver r=riding(p);
        if (r==null) return false;
        Swimmer s=r.team.get(p.getUUID());
        return s.player==p && able(p) && p.distanceToSqr(s.at)<4 && r.level.getGameTime()-s.joined<MoonPath.SWIM;
    }
    static void press(ServerPlayer p) {
        if (own(p)!=null || riding(p)!=null || !able(p)) return;
        if (!p.onGround() || !MoonPath.safe(p,p.position())) { hint(p,"bank"); return; }
        MoonPath.Pool pool=MoonPath.pool(p);
        if (pool==null) { hint(p,"water"); return; }
        var river=new MoonRiver(p,pool);
        levels.computeIfAbsent(p.serverLevel(),key->new HashMap<>()).put(p.getId(),river);
        river.show();
        river.level.playSound(null,pool.cell(),SoundEvents.PLAYER_SPLASH,SoundSource.PLAYERS,.37f,1.6f);
    }
    private boolean holding(ServerPlayer p) {
        return able(p) && !dev.cleavetime.time.HourField.stopped(p) && SpellNet.canCast(p) && SpellNet.state(p).mode()==SpellNet.Mode.MOON
                && p.getInventory().selected==slot && p.hurtTime<=hurt && p.distanceToSqr(path.start())<.16
                && level.getGameTime()-cast<200 && MoonPath.poolAt(level,pool.cell());
    }
    static void release(ServerPlayer p) {
        MoonRiver r=own(p);
        if (r==null || r.stage!=Stage.HOLD) return;
        if (!r.holding(p) || r.level.getGameTime()-r.cast<MoonPath.SCOOP || !MoonPath.safe(p,p.position())) {
            cancel(p); return;
        }
        var aim=MoonPath.aim(p,p.position());
        if (aim==null || !aim.open()) { hint(p,aim==null?"aim":"blocked"); cancel(p); return; }
        r.path=aim.path();
        r.since=r.level.getGameTime();
        r.stage=Stage.RIVER;
        r.board(p);
        r.level.playSound(null,p.blockPosition(),SoundEvents.PLAYER_SPLASH,SoundSource.PLAYERS,.55f,.86f);
    }
    static void cancel(ServerPlayer p) {
        var r=own(p);
        if (r==null || r.stage!=Stage.HOLD) return;
        r.stage=Stage.END;
        r.show();
        levels.get(r.level).remove(r.caster);
    }
    private boolean open() { return stage==Stage.RIVER && !sealed && level.getGameTime()-since<MoonPath.JOIN; }
    private void board(ServerPlayer p) {
        var s=new Swimmer(p,level.getGameTime());
        team.put(p.getUUID(),s);
        boarded.add(p.getUUID());
        CompoundTag home=new CompoundTag();
        home.putString("dimension",level.dimension().location().toString());
        home.putLong("cast",cast);
        home.putInt("caster",caster);
        store(home,"start",s.start);
        store(home,"water",pool.center());
        p.getPersistentData().put(KEY,home);
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance=0;
        show();
    }
    public static void input(ServerPlayer p,MoonSignal.Input input) {
        if (dev.cleavetime.time.HourField.stopped(p)) return;
        var r=levels.getOrDefault(p.serverLevel(),Map.of()).get(input.caster());
        if (r==null || r.stage!=Stage.RIVER || input.cast()!=r.cast) return;
        if (input.command()==MoonSignal.Command.JOIN) {
            if (!r.open() || r.boarded.contains(p.getUUID()) || !able(p) || !SpellNet.freeToSwim(p)
                    || own(p)!=null || riding(p)!=null || !r.path.entrance(p)) return;
            r.board(p);
            r.level.playSound(null,p.blockPosition(),SoundEvents.PLAYER_SPLASH,SoundSource.PLAYERS,.38f,1.25f);
            return;
        }
        var s=r.team.get(p.getUUID());
        if (s==null || s.player!=p) return;
        if (input.command()==MoonSignal.Command.EXIT) {
            s.exit=true;
        } else if (input.forward()>=-1 && input.forward()<=1 && input.left()>=-1 && input.left()<=1) {
            s.forward=input.forward();
            s.left=input.left();
            s.inputAt=r.level.getGameTime();
        }
    }
    MoonSignal snapshot() {
        List<MoonSignal.Rider> people=team.values().stream().map(s->new MoonSignal.Rider(s.player.getId(),s.joined)).toList();
        return new MoonSignal(caster,cast,stage,since,pool.center(),phase,path,open(),people);
    }
    private void show() { snapshot().show(level); }
    public static void tick(ServerLevel level) {
        var rivers=levels.get(level);
        if (rivers==null) return;
        rivers.values().removeIf(MoonRiver::advance);
        if (rivers.isEmpty()) levels.remove(level);
    }
    private boolean advance() {
        long now=level.getGameTime(), age=now-since;
        if (stage==Stage.HOLD) {
            if (!(level.getEntity(caster) instanceof ServerPlayer p) || !holding(p)) {
                stage=Stage.END; show(); return true;
            }
            hurt=p.hurtTime;
            if (age==MoonPath.SCOOP)
                level.playSound(null,pool.cell(),SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,.8f,1.65f);
        } else if (stage==Stage.RIVER) {
            int before=team.size();
            boolean closed=sealed;
            team.values().removeIf(s->s.advance(now));
            if (team.isEmpty()) {
                stage=arrived?Stage.RAIN:Stage.END;
                since=now;
                show();
                if (arrived) level.playSound(null,BlockPos.containing(path.end()),SoundEvents.PLAYER_SPLASH,SoundSource.PLAYERS,.8f,1.3f);
                return true;
            }
            if (team.size()!=before || closed!=sealed || age==MoonPath.JOIN) { show(); return false; }
        }
        if (age%20==0) show();
        return false;
    }
    static void leave(ServerPlayer p) {
        cancel(p);
        var r=riding(p);
        if (r!=null) {
            r.team.remove(p.getUUID());
            if (r.team.isEmpty()) r.sealed=true;
            p.setDeltaMovement(Vec3.ZERO);
            p.fallDistance=0;
            // Do not remove the return point. The save may precede or follow logout.
            r.show();
        }
    }
    static void unload(ServerLevel level) {
        var rivers=levels.remove(level);
        if (rivers!=null) for (var r:rivers.values()) {
            for (var s:r.team.values()) {
                s.player.setDeltaMovement(Vec3.ZERO);
                s.player.fallDistance=0;
            }
        }
    }

    private final class Swimmer {
        final ServerPlayer player;
        final long joined;
        final int selected;
        final Vec3 start;
        Vec3 at;
        int forward, left, injury;
        long inputAt;
        boolean exit, entering=true;
        double distance, lateral;
        Swimmer(ServerPlayer p,long now) {
            player=p;
            start=at=p.position();
            joined=inputAt=now;
            selected=p.getInventory().selected;
            injury=p.hurtTime;
        }
        boolean advance(long now) {
            var p=player;
            if (p.isRemoved()) return true;
            if (!p.isAlive() || p.level()!=level || p.distanceToSqr(at)>16) {
                p.getPersistentData().remove(KEY);
                return true;
            }
            if (exit || !able(p) || p.isShiftKeyDown() || p.hurtTime>injury || selected!=p.getInventory().selected
                    || now-joined>=MoonPath.SWIM) return back();
            injury=p.hurtTime;
            if (dev.cleavetime.time.HourField.stopped(p)) { forward=left=0; return false; }
            if (now-inputAt>12) forward=left=0;
            Vec3 next;
            if (entering && at.distanceToSqr(path.start())>.0001) {
                Vec3 delta=path.start().subtract(at);
                next=at.add(delta.scale(Math.min(1,MoonPath.SPEED/delta.length())));
            } else {
                entering=false;
                distance=Math.clamp(distance+forward*MoonPath.SPEED,0,path.length());
                lateral=Math.clamp(lateral+.09*left,-MoonPath.WIDTH,MoonPath.WIDTH);
                next=path.point(distance,lateral);
                if (!MoonPath.clear(p,at,next)) {
                    lateral=0;
                    next=path.point(distance,0);
                }
            }
            if (!MoonPath.clear(p,at,next) || !MoonPath.clear(p,p.position(),next)) {
                sealed=true;
                return back();
            }
            if (distance>=path.length()) {
                Vec3 landing=near(p,path.end(),1,true);
                if (landing==null) return back();
                land(p,landing);
                arrived=true;
                return true;
            }
            at=next;
            p.setDeltaMovement(Vec3.ZERO);
            p.fallDistance=0;
            p.move(MoverType.SELF,next.subtract(p.position()));
            p.fallDistance=0;
            new MoonSignal.Step(caster,cast,next).send(p);
            return false;
        }
        private boolean back() {
            returnHome(player);
            return true;
        }
    }

    private static void store(CompoundTag data,String name,Vec3 v) {
        data.putDouble(name+"X",v.x); data.putDouble(name+"Y",v.y); data.putDouble(name+"Z",v.z);
    }
    private static Vec3 read(CompoundTag data,String name) {
        return new Vec3(data.getDouble(name+"X"),data.getDouble(name+"Y"),data.getDouble(name+"Z"));
    }
    private static Vec3 near(ServerPlayer p,Vec3 center,int radius,boolean exit) {
        for (int r=0;r<=radius;r++) for (int y : new int[]{0,-1,1,-2,2})
            for (int x=-r;x<=r;x++) for (int z=-r;z<=r;z++) {
                if (Math.max(Math.abs(x),Math.abs(z))!=r) continue;
                Vec3 pt=center.add(x,y,z);
                if (exit && (y!=0 || !MoonPath.clear(p,center,pt))) continue;
                if (MoonPath.safe(p,pt) && (!exit || p.serverLevel().players().stream()
                        .noneMatch(other->other!=p && other.distanceToSqr(pt)<.64))) return pt;
            }
        return exit && MoonPath.safe(p,center)?center:null;
    }
    private static void land(ServerPlayer p,Vec3 pt) {
        p.teleportTo(pt.x,pt.y,pt.z);
        p.setDeltaMovement(Vec3.ZERO);
        p.hurtMarked=true;
        p.fallDistance=0;
        p.getPersistentData().remove(KEY);
    }
    /** Before the first simulation step after loading the player, even without a live stream. */
    public static void recover(ServerLevel level) {
        // A world-spawn rescue can change dimensions. Iterate backwards so removal is safe.
        var players=level.players();
        for (int i=players.size()-1;i>=0;i--) {
            var p=players.get(i);
            if (p.getPersistentData().contains(KEY) && riding(p)==null) returnHome(p);
        }
    }
    private static void returnHome(ServerPlayer p) {
        var data=p.getPersistentData();
        var home=data.getCompound(KEY);
        var level=p.serverLevel();
        if (!p.isAlive() || !home.getString("dimension").equals(level.dimension().location().toString())) {
            data.remove(KEY); return;
        }
        Vec3 start=read(home,"start"), water=read(home,"water");
        Vec3 pt=near(p,start,3,false);
        if (pt==null && MoonPath.poolAt(level,BlockPos.containing(water))) {
            var surface=Vec3.atBottomCenterOf(BlockPos.containing(water).above());
            if (MoonPath.clear(p,surface,surface)) pt=surface;
        }
        if (pt==null) pt=near(p,start,8,false);
        if (pt==null) {
            // Both banks and the pool may have been demolished while the player was offline.
            var spawn=level.getServer().overworld();
            var pos=spawn.getSharedSpawnPos();
            var target=spawn.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,pos);
            p.teleportTo(spawn,target.getX()+.5,target.getY(),target.getZ()+.5,p.getYRot(),p.getXRot());
            pt=p.position();
        }
        land(p,pt);
    }
}
