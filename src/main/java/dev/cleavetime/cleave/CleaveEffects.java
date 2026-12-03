package dev.cleavetime.cleave;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.client.MobPieces;
import dev.cleavetime.client.StructureRenderer;
import dev.cleavetime.net.SpellNet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.joml.Vector3f;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@EventBusSubscriber(modid=CleaveTime.ID,bus=EventBusSubscriber.Bus.MOD)
public final class CleaveEffects {
    private static final DustParticleOptions EMBER = new DustParticleOptions(new Vector3f(0.94f,0.42f,0.12f),0.72f);
    private static final int MAX_LIPS = 18;

    record Contact(Vec3 point, @Nullable BlockState material) {}
    record Impact(Stroke stroke, Contact focus) {}
    public record Lip(Vec3 center, Direction tangent) {}
    public record Disc(Vec3 center, Vec3 right, Vec3 inward, double radius, boolean sky) {
        static Disc of(Vec3 eye,Cleave.Segment segment,boolean sky) {
            var stroke=segment.impact.stroke();
            Vec3 normal=segment.normal;
            Vec3 mid=stroke.start().lerp(stroke.end(),0.5);
            mid=mid.subtract(normal.scale(mid.subtract(eye).dot(normal)));
            Vec3 span=stroke.end().subtract(stroke.start());
            span=span.subtract(normal.scale(span.dot(normal)));
            Vec3 right=span.lengthSqr()<0.01 ? segment.swipe : span.normalize();
            Vec3 inward=normal.cross(right).normalize();
            if (inward.dot(segment.forward)<0) inward=inward.reverse();
            return new Disc(mid,right,inward,Math.max(sky?2:0.65,span.length()*0.5),sky);
        }
    }
    public record Blade(Vec3 start,Vec3 end,Vec3 contact,boolean terrain,List<Lip> lips,boolean casterImpact,@Nullable Disc disc) implements CustomPacketPayload {
        static final Type<Blade> TYPE = new Type<>(CleaveTime.id("blade_flash"));
        static final StreamCodec<FriendlyByteBuf,Blade> CODEC = StreamCodec.of(
            (buf,b) -> {
                buf.writeVec3(b.start);
                buf.writeVec3(b.end);
                buf.writeVec3(b.contact);
                buf.writeBoolean(b.terrain);
                buf.writeBoolean(b.casterImpact);
                buf.writeBoolean(b.disc!=null);
                if (b.disc!=null) {
                    buf.writeVec3(b.disc.center); buf.writeVec3(b.disc.right);
                    buf.writeVec3(b.disc.inward); buf.writeDouble(b.disc.radius); buf.writeBoolean(b.disc.sky);
                }
                buf.writeByte(b.lips.size());
                for (Lip lip : b.lips) {
                    buf.writeVec3(lip.center);
                    buf.writeEnum(lip.tangent);
                }
            },
            buf -> {
                Vec3 start = buf.readVec3(), end = buf.readVec3(), contact = buf.readVec3();
                boolean terrain = buf.readBoolean();
                boolean casterImpact = buf.readBoolean();
                Disc disc=buf.readBoolean()?new Disc(buf.readVec3(),buf.readVec3(),buf.readVec3(),buf.readDouble(),buf.readBoolean()):null;
                int count = buf.readUnsignedByte();
                if (count > MAX_LIPS) throw new IllegalArgumentException("Too many cleave edges");
                List<Lip> lips = new ArrayList<>(count);
                for (int i=0; i<count; i++) lips.add(new Lip(buf.readVec3(), buf.readEnum(Direction.class)));
                return new Blade(start, end, contact, terrain, lips, casterImpact,disc);
            });
        @Override public Type<Blade> type() { return TYPE; }
    }

    public record Slices(int entityId, UUID uuid, Vec3 origin, Vec3 swipe, List<CutPlane> cuts)
            implements CustomPacketPayload {
        static final Type<Slices> TYPE = new Type<>(CleaveTime.id("mob_slices"));
        static final StreamCodec<FriendlyByteBuf,Slices> CODEC = StreamCodec.of(
            (buf, slices) -> {
                buf.writeVarInt(slices.entityId);
                buf.writeUUID(slices.uuid);
                buf.writeVec3(slices.origin);
                buf.writeVec3(slices.swipe);
                buf.writeByte(slices.cuts.size());
                for (CutPlane cut : slices.cuts) {
                    buf.writeVec3(cut.point());
                    buf.writeVec3(cut.normal());
                }
            },
            buf -> {
                int id = buf.readVarInt();
                UUID uuid = buf.readUUID();
                Vec3 origin = buf.readVec3(), swipe = buf.readVec3();
                int count = buf.readUnsignedByte();
                if (count == 0 || count >= SpellNet.MAX_STROKE_POINTS)
                    throw new IllegalArgumentException("Invalid mob cut count");
                List<CutPlane> planes = new ArrayList<>(count);
                for (int i = 0; i < count; i++) planes.add(new CutPlane(buf.readVec3(), buf.readVec3()));
                return new Slices(id, uuid, origin, swipe, List.copyOf(planes));
            });
        @Override public Type<Slices> type() { return TYPE; }

        static Slices from(MobCut.Target target) {
            var mob = target.mob();
            Vec3 origin = mob.position();
            List<CutPlane> cuts = target.hits().stream()
                .map(hit -> new CutPlane(hit.point().subtract(origin), hit.normal())).toList();
            return new Slices(mob.getId(), mob.getUUID(), origin, target.hits().getFirst().segment().swipe, cuts);
        }
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(SkyCut.State.TYPE,SkyCut.State.CODEC,
            (state,context) -> dev.cleavetime.client.SplitSky.receive(state));
        event.registrar("7").playToClient(Blade.TYPE,Blade.CODEC,
            (blade,context) -> StructureRenderer.showBlade(blade));
        event.registrar("1").playToClient(Slices.TYPE,Slices.CODEC,
            (slices,context) -> MobPieces.show(slices));
    }

    @Nullable
    static Impact locate(ServerLevel level,Vec3 eye,Vec3 swipe,Vec3 forward,List<Contact> hits,
                         Map<BlockPos,BlockState> opening) {
        return locateSegment(level,eye,swipe,null,null,0,hits,opening);
    }

    @Nullable
    static Impact locateSegment(ServerLevel level,Vec3 eye,Vec3 swipe,@Nullable Vec3 start,@Nullable Vec3 end,int range,
                                List<Contact> hits,Map<BlockPos,BlockState> opening) {
        if (hits.isEmpty()) return null;
        List<Contact> faces = new ArrayList<>();
        // Probe the exact pen endpoints as well: two projected endpoints can fall
        // on different points of the very same voxel.
        if (start!=null) addVisibleFace(level,eye,eye.add(start.scale(range)),opening,faces);
        for (Contact sample : visibleFront(eye,swipe,hits)) {
            Vec3 ray = sample.point().subtract(eye).normalize();
            addVisibleFace(level,eye,sample.point().add(ray.scale(0.9)),opening,faces);
        }
        if (end!=null) addVisibleFace(level,eye,eye.add(end.scale(range)),opening,faces);
        if (faces.isEmpty()) return null;
        Stroke stroke=span(faces);
        return new Impact(stroke,faces.getLast());
    }

    private static void addVisibleFace(ServerLevel level,Vec3 eye,Vec3 end,
                                       Map<BlockPos,BlockState> opening,List<Contact> faces) {
        BlockHitResult surface = BlockGetter.traverseBlocks(eye,end,level,(world,pos) -> {
            if (!world.hasChunkAt(pos)) return BlockHitResult.miss(end,Direction.UP,pos.immutable());
            var state=world.getBlockState(pos);
            var hit=state.getCollisionShape(world,pos).clip(eye,end,pos);
            if (state.getFluidState().isEmpty()) return hit;
            var fluid=state.getFluidState().getShape(world,pos).clip(eye,end,pos);
            return fluid!=null && (hit==null || eye.distanceToSqr(fluid.getLocation())<eye.distanceToSqr(hit.getLocation()))
                ? fluid : hit;
        },world -> null);
        if (surface==null || surface.getType()!=HitResult.Type.BLOCK) return;
        BlockPos pos=surface.getBlockPos();
        if (opening.containsKey(pos)) {
            Vec3 ray=end.subtract(eye).normalize();
            faces.add(new Contact(surface.getLocation().subtract(ray.scale(0.035)),level.getBlockState(pos)));
        }
    }

    static Impact includeMobs(Vec3 eye, Vec3 swipe, @Nullable Impact rock, List<Vec3> contacts) {
        List<Contact> hits = new ArrayList<>();
        if (rock != null) hits.addAll(rock.stroke().hits());
        for (Vec3 point : contacts) hits.add(new Contact(point, null));
        Stroke path = stroke(eye, swipe, hits);
        // A creature in front of the wall receives the initial impact. The rest
        // of the blade travels on to the end of this segment on the reveal.
        Contact nearest = path.hits().stream()
            .min(Comparator.comparingDouble(h -> h.point.distanceToSqr(eye))).orElseThrow();
        return new Impact(path, rock != null && nearest.material != null ? rock.focus : nearest);
    }

    static Vec3 approach(Vec3 eye,Vec3 sweepStartRay,Vec3 firstSurface,Vec3 contact) {
        // The blade's heel is still in the air in front of the caster when its toe meets the rock.
        // A straight ribbon joining two points on a convex hillside would be buried in the hill.
        Vec3 direction=firstSurface.subtract(eye).normalize().lerp(sweepStartRay,0.5).normalize();
        double depth=Math.min(eye.distanceTo(firstSurface),eye.distanceTo(contact));
        return eye.add(direction.scale(Math.min(18.0,0.48*depth)));
    }

    static void strike(ServerLevel level,Vec3 eye,Vec3 sweepStartRay,Vec3 swipe,@Nullable Impact impact,Map<BlockPos,BlockState> opening,
                       @Nullable ServerPlayer caster,boolean firstImpact,@Nullable Disc disc) {
        if (impact==null) return;
        boolean terrain = !opening.isEmpty();
        Stroke stroke=impact.stroke();
        Contact primary=impact.focus();
        Vec3 contact=primary.point();
        List<Contact> hits=stroke.hits();
        Vec3 first=stroke.start(),last=stroke.end();
        Vec3 mid = first.lerp(last,0.5);
        List<Lip> lips = terrain ? exposedLips(level, eye, mid, swipe, opening) : List.of();
        Vec3 heel=approach(eye,sweepStartRay,first,contact);
        if (primary.material()==null && heel.subtract(eye).normalize()
                .distanceToSqr(contact.subtract(eye).normalize())<0.001) {
            heel=heel.subtract(swipe.scale(Math.max(0.14,heel.distanceTo(eye)*0.09)));
        }
        Blade flash = new Blade(heel,last,contact,terrain,lips,false,disc);
        for (var player : level.players()) {
            if (!player.connection.hasChannel(Blade.TYPE)) continue;
            if (player == caster && firstImpact) {
                PacketDistributor.sendToPlayer(player,new Blade(heel,last,contact,terrain,lips,true,disc));
            } else if (player == caster || player.distanceToSqr(mid) <= 64*64) {
                PacketDistributor.sendToPlayer(player,flash);
            }
        }
        if (firstImpact && disc!=null && disc.sky) {
            // One sharp crack per stroke. The caster hears it even at maximum reach.
            level.playSound(caster,mid.x,mid.y,mid.z,SoundEvents.WARDEN_SONIC_BOOM,SoundSource.PLAYERS,2.4f,1.68f);
            if(caster!=null) caster.playNotifySound(SoundEvents.WARDEN_SONIC_BOOM,SoundSource.PLAYERS,0.95f,1.68f);
        } else if (firstImpact) {
            float sweepVolume=1.2f;
            level.playSound(null,mid.x,mid.y,mid.z,SoundEvents.PLAYER_ATTACK_SWEEP,SoundSource.PLAYERS,sweepVolume,0.78f);
            double audible=SoundEvents.PLAYER_ATTACK_SWEEP.getRange(sweepVolume);
            // Vanilla broadcasts only for distance strictly below the sound's range.
            if (caster!=null && caster.distanceToSqr(mid)>=audible*audible)
                caster.playNotifySound(SoundEvents.PLAYER_ATTACK_SWEEP,SoundSource.PLAYERS,0.58f,0.88f);
            if (terrain) level.playSound(null,mid.x,mid.y,mid.z,SoundEvents.MACE_SMASH_GROUND,SoundSource.BLOCKS,0.74f,0.69f);
        }
        if (primary.material()!=null)
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,primary.material()),
                    contact.x,contact.y,contact.z,10,0.2,0.15,0.17,0.13);
        int count = Math.min(5,hits.size());
        for (int i=0;i<count;i++) {
            Contact hit = hits.get(i*(hits.size()-1)/Math.max(1,count-1));
            if (hit.material()==null) continue;
            Vec3 p = hit.point();
            if (terrain && (i==0 || i==count-1))
                level.sendParticles(EMBER,p.x,p.y,p.z,2,0.1,0.08,0.1,0);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,hit.material()),
                p.x,p.y,p.z,3,0.18,0.12,0.18,0.09);
        }
    }

    private static List<Lip> exposedLips(ServerLevel level, Vec3 eye, Vec3 mid, Vec3 swipe,
                                         Map<BlockPos, BlockState> opening) {
        Vec3 normal = swipe.cross(mid.subtract(eye));
        if (normal.y < 0) normal = normal.scale(-1);
        Direction roof = Direction.getNearest(normal.x, normal.y, normal.z);
        Vec3 up = Vec3.atLowerCornerOf(roof.getNormal());
        List<Lip> edges = new ArrayList<>();
        for (BlockPos cell : opening.keySet()) {
            BlockPos ceiling = cell.relative(roof);
            if (!level.getBlockState(ceiling).isCollisionShapeFullBlock(level, ceiling)) continue;
            Vec3 center = Vec3.atCenterOf(cell);
            Vec3 view = eye.subtract(center);
            Vec3 across = view.subtract(up.scale(view.dot(up)));
            if (across.lengthSqr() < 1e-8) continue;
            Direction front = Direction.getNearest(across.x, across.y, across.z);
            BlockPos outside = cell.relative(front);
            if (opening.containsKey(outside) || level.getBlockState(outside).canOcclude()) continue;
            Vec3 out = Vec3.atLowerCornerOf(front.getNormal());
            Vec3 tangent = up.cross(out);
            Vec3 lip = center.add(up.scale(0.485)).add(out.scale(0.515));
            edges.add(new Lip(lip, Direction.getNearest(tangent.x, tangent.y, tangent.z)));
        }
        if (edges.size() <= MAX_LIPS) return edges;
        edges.sort(Comparator.comparingDouble(edge -> edge.center.subtract(eye).normalize().dot(swipe)));
        List<Lip> sampled = new ArrayList<>(MAX_LIPS);
        for (int i=0; i<MAX_LIPS; i++) sampled.add(edges.get(i*(edges.size()-1)/(MAX_LIPS-1)));
        return sampled;
    }

    record Stroke(Vec3 start,Vec3 end,List<Contact> hits) {}

    static Stroke stroke(Vec3 eye,Vec3 swipe,List<Contact> raw) {
        // Angular bins already run from the player's stroke start to its end. Sorting
        // contacts by lateral world distance here would flip near/far targets on screen.
        return span(visibleFront(eye,swipe,raw));
    }

    private static Stroke span(List<Contact> ordered) {
        return new Stroke(ordered.getFirst().point(),ordered.getLast().point(),ordered);
    }

    private static List<Contact> visibleFront(Vec3 eye,Vec3 swipe,List<Contact> hits) {
        // Choose the nearest real cut contact in each angular strip. This anchors the ribbon
        // and material burst to the entrance instead of the back wall of a deep slot.
        Contact[] nearest = new Contact[24];
        double min=1,max=-1;
        for (Contact hit:hits) {
            double angle=swipe.dot(hit.point().subtract(eye).normalize());
            min=Math.min(min,angle); max=Math.max(max,angle);
        }
        for (Contact hit:hits) {
            double angle=swipe.dot(hit.point().subtract(eye).normalize());
            int bin=(int)Math.clamp((angle-min)/Math.max(max-min,1e-7)*23,0,23);
            if (nearest[bin]==null || hit.point().distanceToSqr(eye)<nearest[bin].point().distanceToSqr(eye))
                nearest[bin]=hit;
        }
        List<Contact> front=new ArrayList<>();
        for (Contact hit:nearest) if (hit!=null) front.add(hit);
        return front;
    }

    static void land(ServerLevel level,BlockPos origin,Map<BlockPos,BlockState> blocks) {
        List<BlockPos> contact = new ArrayList<>();
        for (BlockPos offset : blocks.keySet()) {
            if (!blocks.containsKey(offset.below()) && !level.getBlockState(origin.offset(offset).below()).isAir())
                contact.add(offset);
        }
        if (contact.isEmpty()) return;
        BlockPos center = origin.offset(contact.get(contact.size()/2));
        level.playSound(null,center,SoundEvents.MACE_SMASH_GROUND,SoundSource.BLOCKS,0.78f,0.84f);
        int n = Math.min(5,contact.size());
        for (int i=0;i<n;i++) {
            BlockPos offset = contact.get(i*(contact.size()-1)/Math.max(n-1,1));
            Vec3 p = Vec3.atBottomCenterOf(origin.offset(offset)).add(0,0.1,0);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,blocks.get(offset)),
                p.x,p.y,p.z,7,0.54,0.14,0.54,0.08);
        }
    }
}
