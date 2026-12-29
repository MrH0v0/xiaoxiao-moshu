package dev.cleavetime.sword;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.combat.BeamHits;
import dev.cleavetime.combat.SpellDamage;
import dev.cleavetime.world.LoadedBlockView;
import dev.cleavetime.world.TerrainDestruction;
import java.util.HashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** One committed sword stroke. Rendering uses the same endpoints as the server hit test. */
public record SwordBeam(int casterId, SwordForm form, Vec3 origin, Vec3 end, @Nullable Direction hitFace,
                        @Nullable Vec3 landfall, long releasedAt, int held)
        implements CustomPacketPayload {
    public static final Type<SwordBeam> TYPE = new Type<>(CleaveTime.id("sword_beam"));
    /** Preserve vanilla indirect magic and attribution, identifying only our hits for the 21.0 fix. */
    public static final class SwordMagic extends SpellDamage {
        private SwordMagic(ServerPlayer caster) {
            super(caster.damageSources().indirectMagic(caster,caster));
        }
    }
    public static final StreamCodec<FriendlyByteBuf, SwordBeam> CODEC = StreamCodec.of((buf, beam) -> {
        buf.writeVarInt(beam.casterId);
        buf.writeEnum(beam.form);
        buf.writeVec3(beam.origin);
        buf.writeVec3(beam.end);
        buf.writeNullable(beam.hitFace, (b, face) -> b.writeEnum(face));
        buf.writeNullable(beam.landfall,(b,p) -> b.writeVec3(p));
        buf.writeVarLong(beam.releasedAt);
        buf.writeVarInt(beam.held);
    }, buf -> new SwordBeam(buf.readVarInt(),buf.readEnum(SwordForm.class), buf.readVec3(), buf.readVec3(),
            buf.readNullable(b -> b.readEnum(Direction.class)),buf.readNullable(FriendlyByteBuf::readVec3),
            buf.readVarLong(),buf.readVarInt()));
    @Override public Type<SwordBeam> type() { return TYPE; }

    /** Original collision in the trench until splash has resolved. A solid cube costs one bit. */
    static final class Cover {
        private final Long2ObjectOpenHashMap<long[]> cubes = new Long2ObjectOpenHashMap<>();
        private final Long2ObjectOpenHashMap<VoxelShape> partial = new Long2ObjectOpenHashMap<>();

        void cube(int x, int y, int z) {
            long key = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
            long[] bits = cubes.get(key);
            if (bits == null) cubes.put(key, bits = new long[64]);
            int i = index(x, y, z);
            bits[i >> 6] |= 1L << (i & 63);
        }

        void record(BlockPos pos, VoxelShape shape) {
            if (shape == Shapes.block()) cube(pos.getX(),pos.getY(),pos.getZ());
            else if (!shape.isEmpty()) partial.putIfAbsent(pos.asLong(), shape);
        }

        VoxelShape get(BlockPos pos) {
            int x = pos.getX(), y = pos.getY(), z = pos.getZ();
            long[] bits = cubes.get(SectionPos.asLong(x >> 4, y >> 4, z >> 4));
            int i = index(x, y, z);
            return bits != null && (bits[i >> 6] & (1L << (i & 63))) != 0
                    ? Shapes.block() : partial.get(pos.asLong());
        }

        private static int index(int x, int y, int z) { return (x & 15) | ((z & 15) << 4) | ((y & 15) << 8); }
    }

    private record Stop(Vec3 point, @Nullable Direction face) {}

    // Leave room for the two-handed stroke. Aimed dives still detonate at point blank.
    static final double LAUNCH_CLEARANCE = 2.6;
    boolean levelStroke() {
        return Math.abs(end.y-origin.y) <= .26*origin.distanceTo(end);
    }

    public double power() { return form.power(held); }
    public double heightScale() { return Math.sqrt(power()); }
    public double blastRadius() { return form.blastRadius * power(); }
    double blastHeight(double y) { return form.blastHeight(y) * heightScale(); }
    float damage() { return (float)(form.damage * power()); }

    public static SwordBeam cast(ServerPlayer caster, SwordForm form) {
        SwordBeam beam = prepare(caster, form);
        var target = beam.firstTarget(caster,0,beam.end,null);
        var impact = target == null ? beam : beam.atTarget(caster,target,null);
        var direct = new BeamHits();
        if (target != null) {
            direct.strike(caster.serverLevel(),target.entity,new SwordMagic(caster),beam.damage(),0);
        }
        beam.sweep(caster,0,beam.origin.distanceTo(impact.end),new HashSet<>(),direct,0,null);
        return impact;
    }

    public static SwordBeam prepare(ServerPlayer caster, SwordForm form) {
        return prepare(caster,form,form.chargeTicks);
    }

    public static SwordBeam prepare(ServerPlayer caster, SwordForm form, int held) {
        Vec3 eye = caster.getEyePosition();
        Vec3 direction = caster.getLookAngle().normalize();
        var view = new LoadedBlockView(caster.serverLevel());
        Stop stop = clip(view, CollisionContext.of(caster), eye, eye.add(direction.scale(form.range(held))));
        return new SwordBeam(caster.getId(),form,eye,stop.point,stop.face,landfall(view,caster,stop),
                caster.serverLevel().getGameTime(),Math.clamp(held,form.chargeTicks,form.fullChargeTicks()));
    }

    private static Vec3 landfall(LoadedBlockView view,ServerPlayer caster,Stop stop) {
        if(stop.face!=null && stop.face.getAxis()==Direction.Axis.Y)return stop.point;
        // A wall can intercept the ray above the bank. The arriving ray ends on the wall;
        // its vertical eruption starts at the bank immediately in front of that face.
        Vec3 foot=stop.face==null?stop.point:stop.point.add(Vec3.atLowerCornerOf(stop.face.getNormal()).scale(.035));
        var pos=net.minecraft.core.BlockPos.containing(stop.point);
        if(view.chunk(pos)==null || !view.level().getWorldBorder().isWithinBounds(pos))return null;
        var hit=view.clip(new net.minecraft.world.level.ClipContext(foot,foot.add(0,-4.5,0),
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.ANY,caster));
        return hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK?hit.getLocation():stop.face==null?null:stop.point;
    }

    static boolean enemy(Player caster,LivingEntity e) {
        return e!=caster && e.isAlive() && !e.isSpectator() && !e.isAlliedTo(caster)
                && !(e instanceof Player p && (p.isCreative() || !caster.canHarmPlayer(p)))
                && !(e instanceof net.minecraft.world.entity.decoration.ArmorStand);
    }

    /** The capped power byte is not a clock: fronts continue while the key is held. */
    public static final class Charge {
        private record Pulse(int n, Set<Integer> hit) {}
        private final java.util.ArrayList<Pulse> waves=new java.util.ArrayList<>();
        private final SwordForm form;
        private int age, next;
        public Charge(SwordForm form) { this.form=form; }

        public void advance(ServerPlayer caster,Vec3 feet,boolean held) {
            ++age;
            if (held && form.pulseBirth(next)<=age)waves.add(new Pulse(next++,new HashSet<>()));
            var it=waves.iterator();
            while(it.hasNext()) {
                var wave=it.next();
                double elapsed=age-form.pulseBirth(wave.n);
                if(elapsed<=0)continue;
                double phase=Math.min(1,elapsed/SwordForm.CHARGE_WAVE_LIFE);
                double inner=elapsed<=1?0:form.pulseRadius((elapsed-1)/SwordForm.CHARGE_WAVE_LIFE,wave.n);
                double outer=form.pulseRadius(phase,wave.n);
                if (phase>=1)it.remove();
                var level=caster.serverLevel();
                var view=new LoadedBlockView(level);
                // Follow the lip of the low wave, including the height gained at its crest.
                double top=.48+1.14*Math.sin(Math.PI*phase);
                AABB band=new AABB(feet.add(-outer,-.65,-outer),feet.add(outer,top,outer));
                for(var e:level.getEntitiesOfClass(LivingEntity.class,band,
                        v->enemy(caster,v) && !wave.hit.contains(v.getId()))) {
                    var box=e.getBoundingBox();
                    Vec3 delta=box.getCenter().subtract(feet);
                    if(nearest(box,feet).subtract(feet).horizontalDistanceSqr()>outer*outer ||
                            Math.hypot(Math.abs(delta.x)+box.getXsize()/2,Math.abs(delta.z)+box.getZsize()/2)<inner)continue;
                    Vec3 src=feet.add(0,.63,0),dst=nearest(box,src);
                    if(clip(view,CollisionContext.of(caster),src,dst).point.distanceToSqr(dst)>1e-8)continue;
                    wave.hit.add(e.getId());
                    double gain=form.pulseStrength(wave.n)*(1-.90*phase*phase);
                    float amount=(float)((form==SwordForm.MORGAN?3.4:2.2)*gain*
                            (1+.18*(Math.sqrt(form.power(form.pulseBirth(wave.n)))-1)));
                    Vec3 velocity=e.getDeltaMovement();
                    if(SpellDamage.hit(level,e,new SwordMagic(caster),amount)){
                        // Replace vanilla's full melee recoil with a single, small outward impulse.
                        double push=gain*(1+.28*form.overdrive(form.pulseBirth(wave.n)))*(1-e.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE));
                        Vec3 away=new Vec3(delta.x,0,delta.z).normalize();
                        e.setDeltaMovement(velocity.add(away.scale((form==SwordForm.MORGAN?.26:.20)*push)).add(0,.045*push,0));
                        e.hurtMarked=true;
                    }
                }
            }
        }
    }

    /** Separate the passing fringe from the single direct or terminal hit. */
    public static final class Flight {
        private final SwordBeam beam;
        private final BeamHits touched = new BeamHits();
        // A preceding slice of this very cast may already have torn away a sheltering wall.
        private Cover tornCover = new Cover();
        private int age;
        private SwordBeam prediction;
        private SwordBeam landing;
        private int burstTick;
        private SwordTerrain.Crater crater;

        private final Set<Integer> grazed=new HashSet<>();
        private Charge pressure;
        public Flight(SwordBeam beam) { this(beam,null); }
        public Flight(SwordBeam beam,Charge pressure) { this.beam=beam; this.pressure=pressure; }
        public boolean travelling() { return landing == null; }

        /** Predict the visible stroke, but keep the full terrain ray in case the target dodges. */
        public SwordBeam predict(ServerPlayer caster, double from) {
            var target = beam.firstTarget(caster,from,beam.end,tornCover);
            prediction = target == null ? beam : beam.atTarget(caster,target,tornCover);
            return prediction;
        }

        /** Returns true once the wave and its ground eruption have finished. */
        public boolean advance(ServerPlayer caster) {
            int elapsed = ++age - beam.form.impactTick;
            if (pressure!=null && caster.isAlive()) {
                pressure.advance(caster,beam.origin.add(0,-1.62,0),false);
                if(pressure.waves.isEmpty())pressure=null;
            }
            if (landing != null) return advanceBlast(caster);
            if (!caster.isAlive()) return true;
            if (age == beam.form.impactTick) {
                caster.swing(InteractionHand.MAIN_HAND, false);
                SwordBeam before = prediction;
                if (before != null && !before.equals(predict(caster,0)))
                    SwordSignal.broadcast(caster,prediction,true);
            }
            if (elapsed <= 0) return false;
            double previous = beam.form.waveDistance(elapsed - 1);
            double distance = beam.origin.distanceTo(beam.end);
            double front = Math.min(distance, beam.form.waveDistance(elapsed));
            Vec3 direction = beam.end.subtract(beam.origin).normalize();
            Vec3 next = beam.origin.add(direction.scale(front));
            Stop stop = clip(new LoadedBlockView(caster.serverLevel()), CollisionContext.of(caster),
                    beam.origin.add(direction.scale(previous)),next);
            boolean shortened = stop.point.distanceToSqr(next) > 1e-8;
            var target = beam.firstTarget(caster,previous,stop.point,tornCover);
            if (target != null) {
                landing = beam.atTarget(caster,target,tornCover);
                touched.strike(caster.serverLevel(),target.entity,new SwordMagic(caster),beam.damage(),age);
            } else if (shortened || front >= distance - 1e-6) {
                landing = beam;
                if (shortened) {
                    var foot = landfall(new LoadedBlockView(caster.serverLevel()),caster,stop);
                    landing = new SwordBeam(beam.casterId,beam.form,beam.origin,stop.point,stop.face,foot,beam.releasedAt,beam.held);
                }
            } else if (prediction != null && front >= beam.origin.distanceTo(prediction.end)) {
                SwordSignal.broadcast(caster,predict(caster,front),true);
            }
            double until = landing == null ? front : beam.origin.distanceTo(landing.end);
            beam.sweep(caster,previous,until,grazed,touched,age,tornCover);
            SwordTerrain.open(caster,beam,previous,until,tornCover);
            if (landing == null) return false;
            if (!landing.equals(prediction == null ? beam : prediction)) SwordSignal.broadcast(caster,landing,true);
            Vec3 impact = landing.landfall;
            if (impact == null) return pressure==null;
            var sound=beam.form==SwordForm.MORGAN?CleaveTime.MORGAN_AFTERMATH:CleaveTime.EXCALIBUR_AFTERMATH;
            caster.serverLevel().playSound(null,impact.x,impact.y,impact.z,sound.get(),
                    net.minecraft.sounds.SoundSource.PLAYERS,(float)landing.heightScale(),1f);
            burstTick = age + landing.form.burstDelay();
            return advanceBlast(caster);
        }

        private boolean advanceBlast(ServerPlayer caster) {
            if (landing.landfall == null) return pressure==null || !caster.isAlive();
            if (age < burstTick) return false;
            if (age == burstTick) {
                landing.strikeBlast(caster,touched,age,tornCover);
                landing.column(caster,touched,age,0,tornCover);
                tornCover = null;
                if (TerrainDestruction.allowed(caster.serverLevel())) crater = new SwordTerrain.Crater(caster,landing);
            }
            int elapsed=age-burstTick;
            int life=beam.form==SwordForm.MORGAN ? 65 : 80;
            if(elapsed>0 && elapsed<=life && elapsed%3==0)landing.column(caster,touched,age,elapsed,null);
            if(crater!=null && crater.advance(caster))crater=null;
            return elapsed>=life && crater==null;
        }
    }

    /** The widened beam can hit at full power without pulling the endpoint off aim. */
    private void sweep(ServerPlayer caster,double from,double to,Set<Integer> grazed,BeamHits direct,int age,@Nullable Cover cover) {
        if(to<=from)return;
        var level=caster.serverLevel();
        var view=new LoadedBlockView(level);
        Vec3 axis=end.subtract(origin).normalize(), a=origin.add(axis.scale(from)), b=origin.add(axis.scale(to));
        double width=form.pathWidth(held);
        double core=form.radius*power();
        double envelope=width*(.58+.42*Math.min(1,to/12));
        for(var e:level.getEntitiesOfClass(LivingEntity.class,sliceBounds(a,b,axis,envelope),
                v->enemy(caster,v) && direct.ready(v,age) && !grazed.contains(v.getId()))) {
            Vec3 edge=contact(a,axis,to-from,width,e.getBoundingBox());
            if(edge==null)continue;
            double d=edge.subtract(origin).dot(axis);
            Vec3 point=origin.add(axis.scale(d));
            double bank=width*(.58+.42*Math.min(1,d/12));
            double offset=edge.distanceTo(point);
            double fringe=Math.clamp((offset-core)/Math.max(.01,bank-core),0.,1.);
            if(fringe>=1 || clip(view,CollisionContext.of(caster),point,edge,cover).point.distanceToSqr(edge)>1e-8
                    || clip(view,CollisionContext.of(caster),origin,edge,cover).point.distanceToSqr(edge)>1e-8)continue;
            if(offset<=core) {
                direct.strike(level,e,new SwordMagic(caster),damage(),age);
            } else {
                grazed.add(e.getId());
                SpellDamage.hit(level,e,new SwordMagic(caster),(float)(damage()*(.08+.42*(1-fringe)*(1-fringe))));
            }
        }
    }

    private Vec3 blastSource() {
        Vec3 pos=landfall.add(0,hitFace==Direction.DOWN?-.05:.05,0);
        return hitFace!=null && hitFace.getAxis().isHorizontal() ?
                pos.add(Vec3.atLowerCornerOf(hitFace.getNormal()).scale(.05)) : pos;
    }

    /** Snapshot cover before excavation, then catch airborne targets and late entrants as the jet rises. */
    private void column(ServerPlayer caster,BeamHits touched,int age,int elapsed,@Nullable Cover cover) {
        boolean dark=form==SwordForm.MORGAN;
        double scale=heightScale(), t=SwordForm.energyBeat(elapsed+form.burstDelay());
        double head=Math.clamp(dark?(t-10.18)/.046 : (t-.25)*8.4,0.,110.);
        Vec3 source=blastSource();
        var level=caster.serverLevel();
        var view=new LoadedBlockView(level);
        var box=new AABB(landfall.add(-8*scale,-form.blastDepth*scale,-8*scale),
                landfall.add(8*scale,(cover==null?head:110)*scale,8*scale));
        // Check shelter even during a retry delay, before the crater can remove it.
        for (var e:level.getEntitiesOfClass(LivingEntity.class,box,v->enemy(caster,v) && (cover!=null || touched.ready(v,age)))) {
            Vec3 p=nearest(e.getBoundingBox(),landfall).subtract(landfall).scale(1/scale);
            double h=Math.max(0,p.y), local=t-h*(dark?.046:.105);
            double width=dark?4.95+.026*h:2.55+.019*h+.68*Math.min(1,h/57);
            double r=p.horizontalDistance()/width;
            if(r>=1)continue;
            Vec3 dest=e.getBoundingBox().getCenter();
            if(clip(view,CollisionContext.of(caster),source,dest,cover).point.distanceToSqr(dest)>1e-8){
                // Do not retroactively expose an enemy when the crater removes its shelter.
                if(cover!=null)touched.shelter(e);
                continue;
            }
            if(h>head || local<(dark?10.18:.04))continue;
            double live=Math.clamp(((dark?38:32)-local)/12,0.,1.);
            float amount=(float)(damage()*(1-.84*r*r)*(1-.34*h/110)*live);
            if(amount<=0)continue;
            touched.strike(level,e,new SwordMagic(caster),amount,age);
        }
    }

    private void strikeBlast(ServerPlayer caster, BeamHits touched,int age,@Nullable Cover tornCover) {
        var level = caster.serverLevel();
        var view = new LoadedBlockView(level);
        var context = CollisionContext.of(caster);
        // Start the visibility ray just outside the collider, before any blast ring clears cover.
        Vec3 source = blastSource();
        double radius = blastRadius();
        var search = new AABB(landfall,landfall).inflate(radius);
        for (var entity : level.getEntitiesOfClass(LivingEntity.class,search,
                e -> enemy(caster,e) && touched.ready(e,age))) {
            var box = entity.getBoundingBox();
            Vec3 delta = nearest(box,landfall).subtract(landfall);
            double y = delta.y / blastHeight(delta.y);
            double falloff = 1 - delta.horizontalDistanceSqr() / (radius*radius) - y*y;
            if (falloff <= 0) continue;
            Vec3 centre = box.getCenter();
            if (clip(view,context,source,centre,tornCover).point.distanceToSqr(centre) > 1e-8) continue;
            if (touched.strike(level,entity,level.damageSources().explosion(null,caster),(float)(damage() * falloff),age)) {
                Vec3 kick = centre.subtract(landfall).normalize().scale(falloff * form.blastRadius * heightScale() / 7.);
                entity.push(kick.x,Math.max(.45*falloff*heightScale(),kick.y),kick.z);
            }
        }
    }

    private record Target(LivingEntity entity, Vec3 contact, double along) {}

    private SwordBeam atTarget(ServerPlayer caster, Target target, @Nullable Cover tornCover) {
        Vec3 axisPoint = origin.add(end.subtract(origin).normalize().scale(target.along));
        var view = new LoadedBlockView(caster.serverLevel());
        Vec3 foot = landfall(view,caster,new Stop(target.contact,null));
        // A previous slice can remove the block under the near edge of a wide hitbox.
        // Keep the eruption on the original surface even if that column is now a trench.
        if (tornCover != null) {
            Stop floor = clip(view,CollisionContext.of(caster),target.contact,target.contact.add(0,-4.5,0),tornCover);
            if (floor.face == Direction.UP && (foot == null || floor.point.y > foot.y)) foot = floor.point;
        }
        return new SwordBeam(casterId,form,origin,axisPoint,null,foot == null ? target.contact : foot,releasedAt,held);
    }

    /** For the wielder's reflected blade light. The actual front still re-tests moving targets.
     * An empty sightline needs no block trace, even with hundreds of blocks of reach. */
    @Nullable
    public static LivingEntity sight(Player caster, SwordForm form, int held) {
        if (held < form.chargeTicks) return null;
        Vec3 origin = caster.getEyePosition(), axis = caster.getLookAngle().normalize();
        Vec3 end = origin.add(axis.scale(form.range(held)));
        var ray = new SwordBeam(caster.getId(),form,origin,end,null,null,0,held);
        var level = caster.level();
        BlockGetter blocks = caster instanceof ServerPlayer p ? new LoadedBlockView(p.serverLevel()) : level;
        var context = CollisionContext.of(caster);
        var target = ray.intercept(caster,0,end,point ->
                clip(level,blocks,context,origin,point,null).point.distanceToSqr(point) <= 1e-8);
        if (target == null || target.entity.isInvisibleTo(caster)) return null;
        // The visible edge of a mob can protrude around a wall that stops the centre ray first.
        Vec3 centre = origin.add(axis.scale(target.along));
        Stop stop = clip(level,blocks,context,origin,centre,null);
        return stop.face == null && stop.point.distanceToSqr(centre) <= 1e-8 ? target.entity : null;
    }

    private Target firstTarget(ServerPlayer caster, double previous, Vec3 stop, @Nullable Cover tornCover) {
        var view = new LoadedBlockView(caster.serverLevel());
        var context = CollisionContext.of(caster);
        return intercept(caster,previous,stop,point ->
                clip(view,context,origin,point,tornCover).point.distanceToSqr(point) <= 1e-8);
    }

    private Target intercept(Player caster, double previous, Vec3 stop, java.util.function.Predicate<Vec3> clear) {
        var level = caster.level();
        Vec3 direction = end.subtract(origin).normalize();
        double limit = origin.distanceTo(stop);
        // Shared by preview and each moving slice. Only the original, aimed
        // core stops a cast. Block collisions deliberately have no dead zone.
        if (levelStroke()) previous = Math.max(previous, LAUNCH_CLEARANCE);
        if (limit <= previous + 1e-6) return null;
        Vec3 start = origin.add(direction.scale(previous));
        double radius = form.radius;
        var search = sliceBounds(start,stop,direction,radius);
        Target closest = null;
        for (var entity : level.getEntitiesOfClass(LivingEntity.class, search,
                e -> enemy(caster,e))) {
            AABB box = entity.getBoundingBox();
            double lo = Math.max(previous,box.getCenter().subtract(origin).dot(direction)
                    - .5*(Math.abs(direction.x)*box.getXsize()+Math.abs(direction.y)*box.getYsize()+Math.abs(direction.z)*box.getZsize()));
            if (lo >= limit || closest != null && lo > closest.along) continue;
            Vec3 point = nearest(box,origin.add(direction.scale(lo)));
            if (Math.abs(point.subtract(origin).dot(direction)-lo)>1e-6
                    || point.distanceToSqr(origin.add(direction.scale(lo)))>radius*radius) {
                point = contact(start,direction,limit-previous,radius,box);
                if (point == null) continue;
                // For an oblique graze, find the first intersecting plane, not the box centre.
                double hi = point.subtract(origin).dot(direction);
                while (hi-lo > .001) {
                    double mid = (hi+lo)*.5;
                    Vec3 earlier = contact(start,direction,mid-previous,radius,box);
                    if (earlier == null) lo = mid;
                    else { hi = mid; point = earlier; }
                }
                lo = Math.max(previous,hi);
            }
            if (closest != null && (lo > closest.along || lo == closest.along && entity.getId() >= closest.entity.getId())) continue;
            if (!clear.test(point)) continue;
            closest = new Target(entity,point,lo);
        }
        return closest;
    }

    private static Stop clip(LoadedBlockView view, CollisionContext context, Vec3 from, Vec3 to) {
        return clip(view,context,from,to,null);
    }
    private static Stop clip(LoadedBlockView view,CollisionContext context,Vec3 from,Vec3 to,@Nullable Cover tornCover) {
        return clip(view.level(),view,context,from,to,tornCover);
    }
    private static Stop clip(net.minecraft.world.level.Level level, BlockGetter view,
                             CollisionContext context,Vec3 from,Vec3 to,@Nullable Cover tornCover) {
        Vec3 extended = to.add(to.subtract(from).normalize().scale(1e-6));
        return BlockGetter.traverseBlocks(from, extended, view, (blocks, pos) -> {
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null || !level.getWorldBorder().isWithinBounds(pos)) {
                Vec3 entry = new AABB(pos).clip(from,extended).orElse(from);
                return new Stop(entry.lerp(from,Math.min(1,.02/Math.max(.001,entry.distanceTo(from)))),null);
            }
            var state = chunk.getBlockState(pos);
            var previous=tornCover == null ? null : tornCover.get(pos);
            if(state.isAir() && previous==null)return null;
            var hit=state.getCollisionShape(blocks,pos,context).clip(from,extended,pos);
            if(previous!=null){
                var oldHit=previous.clip(from,extended,pos);
                if(oldHit!=null && (hit==null || oldHit.getLocation().distanceToSqr(from)<hit.getLocation().distanceToSqr(from)))hit=oldHit;
            }
            if (hit == null || from.distanceToSqr(hit.getLocation()) > from.distanceToSqr(to) + 1e-8) return null;
            return new Stop(hit.getLocation(), hit.getDirection());
        }, blocks -> new Stop(to, null));
    }

    // Bound the flat-ended cylinder by projecting its cross section onto each
    // world axis. A cardinal shot need only query mobs in the advancing slab.
    private static AABB sliceBounds(Vec3 start,Vec3 end,Vec3 axis,double r) {
        return new AABB(start,end).inflate(r*Math.hypot(axis.y,axis.z)+1e-6,
                r*Math.hypot(axis.x,axis.z)+1e-6, r*Math.hypot(axis.x,axis.y)+1e-6);
    }

    /** Intersect the real hitbox with the beam's circular section and flat end planes. */
    private static Vec3 contact(Vec3 origin, Vec3 axis, double length, double radius, AABB box) {
        Vec3 center = box.getCenter();
        double depth = (Math.abs(axis.x) * box.getXsize() + Math.abs(axis.y) * box.getYsize()
                + Math.abs(axis.z) * box.getZsize()) * .5;
        double along = center.subtract(origin).dot(axis);
        if (length < 1e-6 || along + depth <= 0 || along - depth >= length) return null;
        // Distance to an AABB is convex along a line. The derivative has the sign of
        // (axis point - nearest box point) dot axis. Starting at the centre projection
        // also selects the middle of a mob when the beam runs straight through it.
        double low = Math.max(0, along - depth), high = Math.min(length, along + depth);
        double t = Mth.clamp(along, low, high);
        Vec3 point = center;
        for (int i = 0; i < 24; i++) {
            Vec3 axisPoint = origin.add(axis.scale(t));
            point = nearest(box, axisPoint);
            double slope = axisPoint.subtract(point).dot(axis);
            if (Math.abs(slope) < 1e-8) break;
            if (slope < 0) low = t;
            else high = t;
            t = (low + high) * .5;
        }
        // On a slanted end plane, the closest point in the clipped box is the
        // box projection of cap + axis * offset for some offset (box-constrained projection).
        double projected = point.subtract(origin).dot(axis);
        if (projected < 0 || projected > length) {
            Vec3 inward = projected < 0 ? axis : axis.reverse();
            projected = projected < 0 ? 0 : length;
            Vec3 cap = origin.add(axis.scale(projected));
            low = 0;
            high = 1;
            while (nearest(box, cap.add(inward.scale(high))).subtract(cap).dot(inward) < -1e-8) high *= 2;
            for (int i=0; i<32; i++) {
                double mid = (low+high)*.5;
                point = nearest(box, cap.add(inward.scale(mid)));
                if (point.subtract(cap).dot(inward) < 0) low = mid;
                else high = mid;
            }
        }
        return point.distanceToSqr(origin.add(axis.scale(projected))) <= radius * radius + 1e-8 ? point : null;
    }

    private static Vec3 nearest(AABB box, Vec3 p) {
        return new Vec3(Mth.clamp(p.x, box.minX, box.maxX), Mth.clamp(p.y, box.minY, box.maxY),
                Mth.clamp(p.z, box.minZ, box.maxZ));
    }
}
