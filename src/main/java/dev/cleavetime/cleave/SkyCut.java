package dev.cleavetime.cleave;

import dev.cleavetime.CleaveTime;
import java.util.List;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid=CleaveTime.ID)
public final class SkyCut extends SavedData {
    // In vanilla quad coordinates [-1,1], a line is nx*x + ny*y = offset.
    // Zero denotes an intact body. Each body retains its first cut.
    public record State(Vec3 sun,Vec3 moon,boolean animate) implements CustomPacketPayload {
        static final Type<State> TYPE=new Type<>(CleaveTime.id("split_sky"));
        static final StreamCodec<FriendlyByteBuf,State> CODEC=StreamCodec.of(
            (b,s)->{ b.writeVec3(s.sun); b.writeVec3(s.moon); b.writeBoolean(s.animate); },
            b->new State(b.readVec3(),b.readVec3(),b.readBoolean()));
        @Override public Type<State> type(){return TYPE;}
    }
    private Vec3 sun=Vec3.ZERO,moon=Vec3.ZERO;
    private static SkyCut data(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
            new SavedData.Factory<>(SkyCut::new,SkyCut::load),"cleavetime_sky");
    }
    static SkyCut load(CompoundTag tag,HolderLookup.Provider provider) {
        SkyCut d=new SkyCut();
        d.sun=read(tag,"sun"); d.moon=read(tag,"moon");
        return d;
    }
    private static Vec3 read(CompoundTag tag,String name) {
        return new Vec3(tag.getDouble(name+"X"),tag.getDouble(name+"Y"),tag.getDouble(name+"D"));
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider provider) {
        Map.of("sun",sun,"moon",moon).forEach((k,v)->{
            tag.putDouble(k+"X",v.x); tag.putDouble(k+"Y",v.y); tag.putDouble(k+"D",v.z);
        });
        return tag;
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if(event.getEntity() instanceof ServerPlayer p && p.connection.hasChannel(State.TYPE)) {
            var d=data(p.serverLevel());
            PacketDistributor.sendToPlayer(p,new State(d.sun,d.moon,false));
        }
    }

    record Hit(Vec3 line,Vec3 ray) {}
    // Inverse of vanilla Y(-90) X(day angle). Moon reverses both depth and quad V.
    static Hit intersect(Vec3 start,Vec3 end,double angle,boolean moon) {
        double sign=moon?-1:1, size=moon?.20:.30;
        Vec3 center=new Vec3(-Math.sin(angle),Math.cos(angle),0).scale(sign);
        Vec3 vertical=new Vec3(-Math.cos(angle),-Math.sin(angle),0).scale(sign);
        Vec3 a=new Vec3(start.z,start.dot(vertical),size*start.dot(center));
        Vec3 b=new Vec3(end.z,end.dot(vertical),size*end.dot(center));
        // Clip the finite stroke in homogeneous coordinates to the bright 8x8 core.
        double lo=0,hi=1;
        for(int i=0;i<4;i++) {
            int side=(i&1)==0?1:-1;
            double u=.25*a.z+side*(i<2?a.x:a.y), v=.25*b.z+side*(i<2?b.x:b.y);
            if(u<=0 && v<=0)return null;
            if(u<0)lo=Math.max(lo,u/(u-v));
            if(v<0)hi=Math.min(hi,u/(u-v));
        }
        if(hi-lo<1e-8)return null;
        Vec3 ray=start.lerp(end,(lo+hi)*.5).normalize();
        if(ray.y<=0)return null;
        Vec3 cross=a.cross(b);
        double len=Math.hypot(cross.x,cross.y);
        if(len<1e-10)return null;
        return new Hit(new Vec3(cross.x/len,cross.y/len,-cross.z/len),ray);
    }

    static Component tryCut(ServerLevel level,Vec3 eye,List<Cleave.Segment> segments,ServerPlayer caster) {
        if(level.dimension()!=Level.OVERWORLD || level.getRainLevel(1)>=.99f)return null;
        SkyCut d=data(level);
        for(var s:segments) for(int i=0;i<2;i++) {
            boolean lunar=i==1;
            if((lunar?d.moon:d.sun).lengthSqr()>0)continue;
            Hit h=intersect(s.start,s.end,level.getTimeOfDay(1)*Math.PI*2,lunar);
            if(h==null)continue;
            Vec3 far=eye.add(h.ray.scale(256));
            boolean blocked=BlockGetter.traverseBlocks(eye,far,level,(world,p)->{
                if(world.isOutsideBuildHeight(p)||!world.hasChunkAt(p))return false;
                var state=world.getBlockState(p);
                return state.getCollisionShape(world,p).clip(eye,far,p)!=null
                    || state.getFluidState().getShape(world,p).clip(eye,far,p)!=null ? Boolean.TRUE:null;
            },world->false);
            if(blocked)continue;
            if(lunar)d.moon=h.line; else d.sun=h.line;
            d.setDirty();
            for(var player:level.getServer().getPlayerList().getPlayers())
                if(player.connection.hasChannel(State.TYPE))
                    PacketDistributor.sendToPlayer(player,new State(d.sun,d.moon,true));
            Vec3 mid=eye.add(h.ray.scale(36));
            Vec3 tangent=s.normal.cross(h.ray).normalize();
            if(tangent.dot(s.swipe)<0)tangent=tangent.reverse();
            Vec3 a=mid.subtract(tangent.scale(17)),b=mid.add(tangent.scale(17));
            var hit=new CleaveEffects.Contact(mid,null);
            var impact=new CleaveEffects.Impact(new CleaveEffects.Stroke(a,b,List.of(hit)),hit);
            CleaveEffects.strike(level,eye,a.subtract(eye).normalize(),tangent,impact,Map.of(),caster,true,
                new CleaveEffects.Disc(mid,tangent,h.ray,17,true));
            return Component.translatable(lunar?"message.cleavetime.moon":"message.cleavetime.sun");
        }
        return null;
    }
}
