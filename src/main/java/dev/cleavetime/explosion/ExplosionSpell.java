package dev.cleavetime.explosion;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.cleave.TerrainCut;
import dev.cleavetime.explosion.ExplosionCast.Stage;
import dev.cleavetime.world.LoadedBlockView;
import dev.cleavetime.world.TerrainDestruction;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

public final class ExplosionSpell {
    public static final int RADIUS = 48;
    public static final int DEPTH = 16;
    public static final int REACH = 64;
    private static final int HEADROOM = 28;
    private static final long DIG_NANOS = 7_000_000;
    private static final List<BlockPos> COLUMNS = columns();
    private static final Map<ServerLevel, List<ExplosionSpell>> committed = new WeakHashMap<>();
    private final ServerLevel level;
    private ExplosionCast cast;
    private boolean sounded, excavationFinished;
    private final Set<UUID> hit=new HashSet<>();
    private int nextColumn;

    public ExplosionSpell(ServerPlayer player, Vec3 target) {
        level = player.serverLevel();
        long now = level.getGameTime();
        long opening = player.getMainHandItem().is(CleaveTime.EXPLOSION_STAFF.get()) ? now : now + ExplosionCast.PROJECTION;
        cast = new ExplosionCast(player.getUUID(), player.position(), player.getLookAngle(), target, opening, Stage.CHANT, now);
        broadcast();
    }
    public boolean formed() { return level.getGameTime() >= cast.opened(); }
    public void holding(ServerPlayer player) {
        if (cast.changed() < cast.opened() && formed() || level.getGameTime() - cast.changed() >= 20)
            change(Stage.CHANT, player.position(), player.getLookAngle());
    }
    public void cancel() { change(Stage.CANCEL, cast.feet(), cast.forward()); }
    public void release(ServerPlayer player) {
        if (level.getGameTime() - cast.opened() < ExplosionCast.CHARGE) { cancel(); return; }
        change(Stage.RELEASE, player.position(), player.getLookAngle());
        committed.computeIfAbsent(level, ignored -> new ArrayList<>()).add(this);
        player.swing(InteractionHand.MAIN_HAND, false);
        level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), CleaveTime.EXPLOSION_CALL.get(),
                SoundSource.PLAYERS, 1, 1);
    }
    private void change(Stage next, Vec3 feet, Vec3 forward) {
        cast = new ExplosionCast(cast.owner(), feet, forward, cast.target(), cast.opened(), next, level.getGameTime());
        broadcast();
    }
    private void broadcast() {
        for (var observer : level.players()) {
            if (observer.connection.hasChannel(ExplosionCast.TYPE) && (observer.getUUID().equals(cast.owner()) ||
                    Math.min(observer.distanceToSqr(cast.feet()), observer.distanceToSqr(cast.target())) < 160*160))
                PacketDistributor.sendToPlayer(observer, cast);
        }
    }
    public static void tick(ServerLevel level) {
        var active = committed.get(level);
        if (active == null) return;
        long budget = DIG_NANOS / active.size();
        active.removeIf(spell -> spell.advance(budget));
        if (active.isEmpty()) committed.remove(level);
    }
    private boolean advance(long budget) {
        long age = level.getGameTime() - cast.changed();
        Vec3 p = cast.target();
        if (!sounded && age >= ExplosionCast.POINT) {
            sounded = true;
            level.playSound(null, p.x, p.y, p.z, CleaveTime.EXPLOSION_IMPACT.get(), SoundSource.PLAYERS, 1.35f, 1);
        }
        if (age < ExplosionCast.IMPACT) return false;
        long fire=age-ExplosionCast.IMPACT;
        if (!level.hasChunkAt(BlockPos.containing(p))) return true;
        double edge=(fire+1)*ExplosionCast.WAVE_SPEED;
        if (edge-ExplosionCast.WAVE_SPEED < REACH) strike(p,edge);
        // Disabling excavation is permanent for this cast, but the wave keeps travelling.
        if (!excavationFinished)
            excavationFinished=!TerrainDestruction.allowed(level) || excavate(p,fire,budget);
        return excavationFinished && edge>=REACH;
    }
    private static List<BlockPos> columns() {
        var offsets = new ArrayList<BlockPos>();
        for (int x=-RADIUS; x<=RADIUS; x++) for (int z=-RADIUS; z<=RADIUS; z++) {
            // The actual hit can be anywhere on the face of the centre block.
            if (x*x+z*z <= (RADIUS+1)*(RADIUS+1)) offsets.add(new BlockPos(x,0,z));
        }
        offsets.sort(Comparator.comparingDouble(p -> p.distSqr(BlockPos.ZERO)));
        return offsets;
    }
    public static double front(double ticks) {
        return Math.clamp((ticks+1)*ExplosionCast.WAVE_SPEED,0.,RADIUS);
    }
    private static double thickness(Vec3 p, int x, int z) {
        double dx=x+.5-p.x, dz=z+.5-p.z;
        return Math.sqrt(1.-(dx*dx+dz*dz)/(RADIUS*RADIUS));
    }
    public static boolean insideCrater(Vec3 p, BlockPos q) {
        double scale=thickness(p,q.getX(),q.getZ()), y=q.getY()+.5-p.y;
        return y>=-DEPTH*scale && y<=HEADROOM*scale;
    }
    /** Open successive columns behind the wave. Read and cut each batch within the same tick. */
    private boolean excavate(Vec3 p, long age, long budget) {
        long started=System.nanoTime();
        var view=new LoadedBlockView(level);
        var base=BlockPos.containing(p);
        var q=new BlockPos.MutableBlockPos();
        var batch=new LinkedHashMap<BlockPos,BlockState>();
        double edge=front(age)+1;
        while (nextColumn<COLUMNS.size()) {
            BlockPos offset=COLUMNS.get(nextColumn);
            if (offset.distSqr(BlockPos.ZERO)>edge*edge) break;
            nextColumn++;
            int x=base.getX()+offset.getX(), z=base.getZ()+offset.getZ();
            double scale=thickness(p,x,z);
            if (!Double.isFinite(scale) || !level.getWorldBorder().isWithinBounds(q.set(x,base.getY(),z))) continue;
            var chunk=view.chunk(q);
            if (chunk==null) continue;
            int low=Math.max(level.getMinBuildHeight(),(int)Math.ceil(p.y-.5-DEPTH*scale));
            int high=Math.min(level.getMaxBuildHeight()-1,(int)Math.floor(p.y-.5+HEADROOM*scale));
            for (int y=low;y<=high;y++) {
                BlockState s=chunk.getBlockState(q.set(x,y,z));
                if (!s.isAir() && !s.hasBlockEntity() && !(s.getBlock() instanceof LiquidBlock)
                        && s.getDestroySpeed(view,q)>=0) batch.put(q.immutable(),s);
            }
            if (batch.size()>=64 || nextColumn%32==0) {
                TerrainCut.apply(level,batch);
                batch.clear();
                if (System.nanoTime()-started>=budget) break;
            }
        }
        if (!batch.isEmpty()) TerrainCut.apply(level,batch);
        return nextColumn==COLUMNS.size();
    }
    private void strike(Vec3 p,double edge) {
        var caster = level.getPlayerByUUID(cast.owner());
        double diameter=2*Math.min(REACH,edge);
        for (var entity : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(p,diameter,diameter,diameter),
                e -> e.isAlive() && !e.isSpectator() && e != caster && !hit.contains(e.getUUID()))) {
            Vec3 d = entity.getBoundingBox().getCenter().subtract(p);
            double distance=d.length();
            if (distance>edge) continue;
            Vec3 previous=d.add(entity.xo-entity.getX(),entity.yo-entity.getY(),entity.zo-entity.getZ());
            if (previous.length()<edge-ExplosionCast.WAVE_SPEED) continue;
            double power = 1 - distance/REACH;
            if (power <= 0) continue;
            hit.add(entity.getUUID());
            entity.hurt(level.damageSources().explosion(null,caster), (float)(5 + 35*power));
            Vec3 kick = d.normalize().scale(1.4*power);
            entity.push(kick.x, Math.max(.15, kick.y) + .5*power, kick.z);
        }
    }
    public static void unload(ServerLevel level) { committed.remove(level); }
}
