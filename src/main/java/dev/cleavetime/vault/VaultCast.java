package dev.cleavetime.vault;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.vault.VaultPattern.Frame;
import dev.cleavetime.vault.VaultPattern.Shot;
import dev.cleavetime.vault.VaultSignal.Contacts;
import dev.cleavetime.vault.VaultSignal.Hit;
import dev.cleavetime.vault.VaultSignal.Stage;
import dev.cleavetime.vault.VaultSignal.Surface;
import dev.cleavetime.ward.RhoAias;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** A held treasury and its detached volleys have separate lifetimes. All trajectories are server owned. */
public final class VaultCast {
    private final ServerPlayer player;
    private final ServerLevel level;
    private final long opened;
    private final Stage opening;
    private Vec3 last;
    private int fired;
    private final ItemStack offered;
    private boolean released;

    /** A second tap already released in this tick reserves the next launch timestamp. */
    public VaultCast(ServerPlayer player, long opened, Stage opening, ItemStack offered) {
        this.offered=opening==Stage.AIM_CHAIN ? ItemStack.EMPTY : offered;
        this.opening=opening;
        this.player = player;
        level = player.serverLevel();
        this.opened = opened;
        last = player.position();
        signal(opening);
        sound(level, last, CleaveTime.VAULT_OPEN.get(), .62f, 1);
    }

    private void signal(Stage stage) {
        var preview=offered==player.getOffhandItem() ? VaultTreasure.of(offered) : null;
        new VaultSignal(player.getId(), opened, level.getGameTime(), stage, List.of(),null,null,preview)
                .broadcast(level, last);
    }

    public boolean displaced() { return player.position().distanceToSqr(last) > 16*16; }
    public void cancel(List<Volley> volleys) {
        long now = level.getGameTime();
        volleys.removeIf(v -> v.wave.primedFlank(player.getId(), opened, now));
        signal(opening==Stage.OPEN?Stage.CANCEL:Stage.WITHDRAW);
    }

    public Volley tick() {
        last = player.position();
        long age = level.getGameTime() - opened;
        if (age % 15 == 0 && age > 0) signal(opening);
        if (opening==Stage.AIM_CHAIN) return null;
        if (opening==Stage.AIM_SKY) {
            if (age==10 || age==26 || age==VaultPattern.SKY_READY)
                sound(level,last,CleaveTime.VAULT_OPEN.get(),age==VaultPattern.SKY_READY?.87f:.58f,.76f+age*.008f);
            return null;
        }
        if (age == 17 || age == VaultPattern.FULL)
            sound(level, last, CleaveTime.VAULT_OPEN.get(), .34f, age == 17 ? 1.055f : .92f);
        if (age < VaultPattern.FIRST_SHOT + (long)fired*VaultPattern.INTERVAL) return null;
        return volley(VaultPattern.SIZE + fired++ % 6, 1, true);
    }

    public boolean chains() { return opening==Stage.AIM_CHAIN; }

    public HeavenChain bind(HeavenChain active) {
        signal(Stage.WITHDRAW);
        return HeavenChain.cast(player,active);
    }

    public Volley release() {
        if (released) return null;
        released=true;
        if (opening==Stage.AIM_SKY) {
            if (level.getGameTime()-opened<VaultPattern.SKY_READY) {
                signal(Stage.WITHDRAW);
                return null;
            }
            return volley(VaultPattern.SKY_FIRST,VaultPattern.SKY_COUNT,false);
        }
        return volley(0, VaultPattern.count(level.getGameTime() - opened), false);
    }

    // Use the identical projection for the preview and the authoritative release.
    public static Vec3 aim(Player player, Frame frame) {
        return trace(player, frame.eye(), frame.position(0, 0, VaultPattern.RANGE), .12).point;
    }

    /** While the blade is still emerging, the tip cannot reach through a nearby pane. */
    public static double clearLength(Level level, Shot shot, double exposed) {
        if (exposed<=0) return 0;
        var hit = level.clip(new ClipContext(shot.gate(), shot.point(exposed), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType()==HitResult.Type.MISS ? exposed : shot.gate().distanceTo(hit.getLocation());
    }

    public static Vec3 origin(Player player, Frame frame, Vec3 aim, int slot) {
        Vec3 gate = frame.origin(slot,aim);
        var wall = block(player, frame.eye(), gate);
        if (wall.getType() == HitResult.Type.MISS) return gate;
        if (slot>=VaultPattern.SKY_FIRST || slot != 0 && slot < VaultPattern.SIZE) return null;
        return frame.eye().lerp(wall.getLocation(), .72);
    }

    private Volley volley(int first, int count, boolean flank) {
        long tick = Math.max(opened,level.getGameTime());
        Frame f = Frame.of(player, 1);
        Vec3 aim = aim(player, f);
        var shots=project(player,f,aim,first,count,flank,tick-opened);
        Stage stage=opening==Stage.AIM_SKY ? Stage.RELEASE_SKY : flank ? Stage.FLANK : Stage.SALVO;
        var horizon=stage==Stage.RELEASE_SKY ? new VaultSignal.Horizon(f,aim) : null;
        var featured=flank ? null : commit(player,offered,shots,first,f,aim);
        var wave = new VaultSignal(player.getId(),opened,tick,stage,shots,horizon,null,featured);
        wave.broadcast(level, f.eye());
        return shots.isEmpty() ? null : new Volley(level, wave, f.eye());
    }

    private static List<Shot> project(ServerPlayer player,Frame f,Vec3 aim,int first,int count,boolean flank,long age) {
        var shots = new ArrayList<Shot>(count);
        for (int slot = first; slot < first+count; ++slot) {
            Vec3 gate = origin(player, f, aim, slot);
            if (gate == null) continue;
            if (slot>=VaultPattern.SKY_FIRST) {
                shots.add(f.skyShot(slot,aim));
                continue;
            }
            int delay = flank ? 4 : Math.max((int)Math.max(0, VaultPattern.opens(slot)+5-age),
                    slot/8 + (slot%4 == 3 ? 1 : 0));
            Vec3 axis = f.destination(slot, aim).subtract(gate).normalize();
            if (axis.lengthSqr() < .99) axis = f.forward();
            shots.add(new Shot(slot, gate, axis, delay));
        }
        return List.copyOf(shots);
    }

    private static VaultTreasure commit(ServerPlayer owner,ItemStack offered,List<Shot> shots,int first,Frame f,Vec3 aim) {
        if (shots.isEmpty() || shots.getFirst().slot()!=first || offered!=owner.getOffhandItem()) return null;
        var weapon=VaultTreasure.of(offered);
        // A clipped tap retains its old near-eye fallback, without spending the blocked selection.
        if (weapon==null || !shots.getFirst().gate().equals(f.origin(first,aim))) return null;
        offered.hurtAndBreak(1,owner,EquipmentSlot.OFFHAND);
        return weapon;
    }

    /** A stationary bank owns the placement, not the player's hand or current spell. */
    public static final class Station {
        private final ServerLevel level;
        private final Vec3 feet,eye;
        private final VaultSignal bank;
        private final java.util.Set<Integer> viewers=new java.util.HashSet<>();
        private boolean requested, notified, closed;

        public static Station place(ServerPlayer owner,boolean sky) {
            Frame f=Frame.of(owner,1);
            Vec3 aim=aim(owner,f);
            var shots=project(owner,f,aim,sky?VaultPattern.SKY_FIRST:0,
                    sky?VaultPattern.SKY_COUNT:VaultPattern.SIZE,false,sky?VaultPattern.SKY_READY:VaultPattern.FULL);
            if (shots.isEmpty()) return null;
            long now=owner.serverLevel().getGameTime();
            var bank=new VaultSignal(owner.getId(),now,now,sky?Stage.PARK_SKY:Stage.PARK,shots,
                    sky?new VaultSignal.Horizon(f,aim):null,new VaultSignal.Anchor(owner.position(),false),
                    commit(owner,owner.getOffhandItem(),shots,sky?VaultPattern.SKY_FIRST:0,f,aim));
            return new Station(owner,f.eye(),bank);
        }

        private Station(ServerPlayer owner,Vec3 eye,VaultSignal bank) {
            this.level=owner.serverLevel();
            this.feet=owner.position();
            this.eye=eye;
            this.bank=bank;
            bank.syncStation(level,eye,viewers);
            sound(level,eye,CleaveTime.VAULT_OPEN.get(),.62f,1);
        }

        // Only a fresh distance crossing can qualify for the Avenger advancement.
        public boolean crossing(Vec3 origin, Vec3 before, Vec3 after) {
            int radius=VaultPattern.STATION_RANGE;
            return !requested && origin.distanceToSqr(feet)<=4 && before.distanceToSqr(feet)<=radius*radius
                    && after.distanceToSqr(feet)>radius*radius;
        }

        public void trigger() { requested=true; }

        public void close() {
            if (closed) return;
            closed=true;
            new VaultSignal(bank.actor(),bank.opened(),level.getGameTime(),Stage.UNPARK,List.of())
                    .broadcast(level,eye);
        }

        // Remember an early command, but never bypass the normal opening time.
        public Volley tick(ServerPlayer owner) {
            if (closed) return null;
            long now=level.getGameTime(), age=now-bank.opened();
            if (owner.position().distanceToSqr(feet)>VaultPattern.STATION_RANGE*VaultPattern.STATION_RANGE) trigger();
            boolean sky=bank.canopy();
            int full=sky?VaultPattern.SKY_READY:VaultPattern.FULL;
            if (requested && age>=full) {
                closed=true;
                var wave=new VaultSignal(bank.actor(),bank.opened(),now,sky?Stage.FIRE_SKY:Stage.FIRE,
                        bank.shots(),bank.horizon(),null,bank.featured());
                wave.broadcast(level,eye);
                return new Volley(level,wave,eye);
            }
            if ((age>0 && age%20==0) || (requested && !notified)) {
                // Refresh even a reloaded client with the same entity id every ten seconds.
                if (age%200==0) viewers.clear();
                new VaultSignal(bank.actor(),bank.opened(),now,bank.stage(),bank.shots(),bank.horizon(),
                        new VaultSignal.Anchor(feet,requested),bank.featured()).syncStation(level,eye,viewers);
                notified=requested;
            }
            if (age==full || (sky ? age==10 || age==26 : age==17))
                sound(level,eye,CleaveTime.VAULT_OPEN.get(),age==full?.77f:.45f,.88f);
            return null;
        }
    }

    static void sound(ServerLevel level, Vec3 pos, SoundEvent sound, float gain, float pitch) {
        level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, gain, pitch);
    }

    private static BlockHitResult block(Player player, Vec3 start, Vec3 end) {
        return player.level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
    }

    static boolean target(Player owner, LivingEntity e) {
        return e != owner && e.isAlive() && e.isPickable() && !e.isSpectator() && !(e instanceof ArmorStand)
                && !owner.isAlliedTo(e) && !e.isAlliedTo(owner) && !e.isPassengerOfSameVehicle(owner)
                && !(e instanceof Player p && (p.isCreative() || !owner.canHarmPlayer(p)));
    }

    record Trace(Vec3 point, LivingEntity body, BlockHitResult block) {}

    static Trace trace(Player owner, Vec3 from, Vec3 end, double pad) {
        var wall = block(owner, from, end);
        Vec3 point = wall.getLocation();
        LivingEntity body = null;
        var box = new AABB(from, point).inflate(pad);
        for (var e : owner.level().getEntitiesOfClass(LivingEntity.class, box, e -> target(owner, e))) {
            var bounds = e.getBoundingBox().inflate(pad);
            var hit = bounds.contains(from) ? from : bounds.clip(from, point).orElse(null);
            if (hit != null && hit.distanceToSqr(from) < point.distanceToSqr(from)) {
                body = e;
                point = hit;
            }
        }
        return new Trace(point, body, wall);
    }

    /** Keep kill credit and the original indirect magic type, never the caster's later weapon. */
    public static final class ProjectedHit extends DamageSource {
        public ProjectedHit(ServerPlayer owner) {
            super(owner.damageSources().indirectMagic(owner,owner).typeHolder(),owner,owner);
        }
        @Override public ItemStack getWeaponItem() { return null; }
    }

    public static final class Volley {
        private final ServerLevel level;
        private final VaultSignal wave;
        private final Vec3 eye;
        private final List<Shot> flying;
        private long lastTick = Long.MIN_VALUE;
        private boolean sounded;
        private long nextImpact = Long.MIN_VALUE;

        private Volley(ServerLevel level, VaultSignal wave, Vec3 eye) {
            this.level = level;
            this.eye = eye;
            this.wave = wave;
            flying = new ArrayList<>(wave.shots());
        }

        /** All outstanding waves of this owner cease together on departure, never on a slot change. */
        public void dismissOwner() {
            new VaultSignal(wave.actor(),wave.opened(),level.getGameTime(),Stage.DISMISS,List.of())
                    .broadcast(level,eye);
        }

        public boolean advance(ServerPlayer owner) {
            long tick = level.getGameTime();
            if (tick == lastTick) return false;
            if (owner.serverLevel() != level || !owner.isAlive() || owner.isSpectator() || owner.isRemoved()) return true;
            long previous = lastTick;
            lastTick = tick;
            var hits = new ArrayList<Hit>();
            Hit firstImpact = null;
            int landings = 0;
            var it = flying.iterator();
            while (it.hasNext()) {
                Shot shot = it.next();
                long fire = wave.stamp()+shot.delay();
                if (tick < fire) continue;
                if (!sounded) {
                    // The rain contains the entire stagger. Restarting it per row buries the passing steel.
                    int count = wave.shots().size();
                    boolean mass = count > 6;
                    float gain = wave.canopy() ? .98f : mass ? .62f + .34f*count/VaultPattern.SIZE : shot.flank() ? .55f : .84f;
                    float pitch = (float)(.95 + .10*VaultPattern.noise(shot.slot() + (int)wave.stamp()));
                    if (wave.canopy()) sound(level,eye,CleaveTime.VAULT_SKY.get(),gain,1);
                    else sound(level, mass ? eye : shot.gate(), mass ? CleaveTime.VAULT_RAIN.get() : CleaveTime.VAULT_FLY.get(),
                            gain, pitch);
                    sounded = true;
                }
                double limit = shot.limit(eye);
                double distance = Math.min(limit, shot.distance(tick-fire));
                Vec3 start = previous < fire ? shot.gate() : shot.point(shot.distance(previous-fire));
                Hit hit = step(owner, shot, start, shot.point(distance), distance >= limit);
                if (hit == null) continue;
                it.remove();
                hits.add(hit);
                if (hit.surface() == Surface.END || hit.surface() == Surface.SHIELD) continue;
                if (firstImpact==null) firstImpact=hit;
                landings++;
            }
            if (firstImpact!=null && tick>=nextImpact) impactSound(firstImpact,landings,tick);
            if (!hits.isEmpty()) new Contacts(wave.actor(), wave.stamp(), tick, hits)
                    .broadcast(level, eye);
            return flying.isEmpty();
        }

        // Group simultaneous landings at an actual contact, never at a predicted
        // endpoint. Let adjacent clusters overlap at irregular intervals.
        private void impactSound(Hit hit,int count,long tick) {
            int seed=hit.slot()+(int)tick;
            boolean cluster=count>=3;
            float pitch=(float)(.91+.17*VaultPattern.noise(seed));
            float gain=wave.stage()==Stage.FLANK ? .29f : cluster ? .51f+.20f*Math.min(1,count/22f)
                    : nextImpact==Long.MIN_VALUE ? .62f : .39f;
            sound(level,hit.position(),cluster?CleaveTime.VAULT_CASCADE.get():CleaveTime.VAULT_HIT.get(),gain,pitch);
            nextImpact=tick+(cluster ? 6+Math.round(3*VaultPattern.noise(seed+313)) : 4);
        }

        private Hit step(ServerPlayer owner, Shot shot, Vec3 start, Vec3 end, boolean limit) {
            var hit = trace(owner, start, end, .12);
            float damage = shot.sky() ? 22f : shot.flank() ? 7f : wave.shots().size() == 1 ? 10f : 12f + .20f*wave.shots().size();
            Vec3 shield = RhoAias.interceptProjection(level, start, hit.point, damage);
            if (shield != null) return new Hit(shot.slot(), shield, shot.axis().reverse(), Surface.SHIELD);
            if (hit.body != null) {
                if (hit.body.hurt(new ProjectedHit(owner), damage)) {
                    hit.body.push(shot.axis().x*.30, .082, shot.axis().z*.30);
                    var weapon=wave.feature(shot.slot());
                    if (weapon!=null) VaultTraits.gate(weapon,owner,hit.body,shot.axis());
                }
                return new Hit(shot.slot(), hit.point, shot.axis().reverse(), Surface.BODY);
            }
            if (hit.block.getType() == HitResult.Type.BLOCK)
                return new Hit(shot.slot(), hit.point, Vec3.atLowerCornerOf(hit.block.getDirection().getNormal()), Surface.BLOCK);
            return limit ? new Hit(shot.slot(), end, shot.axis().reverse(), Surface.END) : null;
        }
    }
}
