package dev.cleavetime.sword;

import dev.cleavetime.CleaveTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The server selects a stroke. Both perspectives run the same short clock from receipt. */
public record SwordCut(int actor, SwordForm form, Move move) implements CustomPacketPayload {
    public enum Move {
        // Recovery gates clicks. Keep the follow-through available across the next input.
        OPEN(2,22,13), RETURN(2,22,13), FINISH(4,16,16), RUSH(3,12,14),
        BACK(2,10,16), HEAVY(5,15,22), RIPOSTE(2,11,14);

        public final int impact, length, recovery;
        Move(int impact, int length, int recovery) {
            this.impact=impact; this.length=length; this.recovery=recovery;
        }
    }

    public static final Type<SwordCut> TYPE=new Type<>(CleaveTime.id("sword_cut"));
    public static final StreamCodec<FriendlyByteBuf,SwordCut> CODEC=StreamCodec.of((b,cut)->{
        b.writeVarInt(cut.actor); b.writeEnum(cut.form); b.writeEnum(cut.move);
    }, b->new SwordCut(b.readVarInt(),b.readEnum(SwordForm.class),b.readEnum(Move.class)));
    @Override public Type<SwordCut> type() { return TYPE; }

    /** One bounded, server-confirmed burst per attack. Hits stay where they landed, even after knockback. */
    public record Impact(int actor,SwordForm form,Move move,Vec3 forward,List<Vec3> points) implements CustomPacketPayload {
        public static final int LIMIT=12;
        public static final Type<Impact> TYPE=new Type<>(CleaveTime.id("sword_impact"));
        public static final StreamCodec<FriendlyByteBuf,Impact> CODEC=StreamCodec.of((b,hit)->{
            b.writeVarInt(hit.actor); b.writeEnum(hit.form); b.writeEnum(hit.move); b.writeVec3(hit.forward);
            b.writeVarInt(hit.points.size());
            hit.points.forEach(b::writeVec3);
        },b->{
            int actor=b.readVarInt();
            var form=b.readEnum(SwordForm.class);
            var move=b.readEnum(Move.class);
            var dir=b.readVec3();
            int count=b.readVarInt();
            if(count<1 || count>LIMIT)throw new IllegalArgumentException("Invalid sword impact count");
            var points=new ArrayList<Vec3>(count);
            for(int i=0;i<count;i++)points.add(b.readVec3());
            return new Impact(actor,form,move,dir,List.copyOf(points));
        });
        @Override public Type<Impact> type() { return TYPE; }
        public void receive(Level level) {
            bind(level);
            if(bursts.size()>=32)bursts.removeFirst();
            bursts.add(new Burst(this,level.getGameTime()));
        }
    }
    public record Burst(Impact hit,long start) {}
    private static final List<Burst> bursts=new ArrayList<>();
    public static List<Burst> bursts(double now) {
        bursts.removeIf(b->now-b.start>=10);
        return bursts;
    }

    private record Playing(SwordCut cut, long start, Stroke previous) {}
    private static final Map<Integer,Playing> playing=new HashMap<>();
    private static Level scene;

    public static void bind(Level level) {
        if(scene!=level) { playing.clear(); bursts.clear(); scene=level; }
    }
    public void receive(Level level) {
        bind(level);
        long now=level.getGameTime();
        var prior=sample(actor,form,now);
        // Snapshot only one predecessor. A long combo must not retain the entire fight.
        playing.put(actor,new Playing(this,now,prior==null?null:new Stroke(prior.move,prior.age)));
    }
    public static boolean playing(double now) {
        if(playing.isEmpty())return false;
        playing.values().removeIf(p->now-p.start>=Math.max(p.cut.move.recovery,p.cut.move.length));
        return !playing.isEmpty();
    }
    public static boolean ready(int actor,long now) {
        var p=playing.get(actor);
        return p==null || now-p.start>=p.cut.move.recovery;
    }
    public static void stop(int actor) { playing.remove(actor); }
    public record Stroke(Move move, double age, Stroke previous) {
        public Stroke(Move move,double age) { this(move,age,null); }
        public Stroke at(double time) { return new Stroke(move,time,previous); }
    }
    public static Stroke sample(int actor,SwordForm form,double now) {
        var p=playing.get(actor);
        if(p==null)return null;
        double age=now-p.start;
        if(p.cut.form!=form || age<0 || age>=p.cut.move.length)return null;
        return new Stroke(p.cut.move,age,p.previous);
    }
}
