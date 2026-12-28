package dev.cleavetime.avenger;

import dev.cleavetime.avenger.EmberSignal.Line;
import dev.cleavetime.ward.RhoAias;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static dev.cleavetime.avenger.EmberStrike.*;

/** One fixed centre, eight projected departure points, one shared impact tick.
 * Projection points are not entities or teleport destinations. Distances are in blocks. */
public final class EmberRelease {
    // At 20 TPS the flanks have 1.6 s to settle. Cover and movement are checked again
    // eight ticks later. The last two seconds belong to the fire, not to a second hit.
    public static final int COUNT=8, LOCK_ON=32, IMPACT=40, END=80, RANGE=12;
    public static final int SHOWN=16, MAX_LINES=COUNT+SHOWN*2;
    private record Mark(UUID target,Vec3 aim,List<Line> rays) {}
    private final ArrayList<Mark> marks=new ArrayList<>();
    private final ArrayList<Line> paths=new ArrayList<>(MAX_LINES);
    final long start;
    final Vec3 center;
    private boolean aimed;

    // Opposite pairs peel away from the same point. Alternate height and radius so
    // they do not project to a single belt of fire at normal player eye height.
    public static Vec3 station(Vec3 from,float yaw,int i) {
        double angle=Math.toRadians(yaw)+Math.PI*(.09+(i/2)*.25+(i%2));
        double range=6.35+((i*5)%7)*.45;
        return from.add(-Math.sin(angle)*range,i%3==1?2.02:i%3==2?.16:1.14,Math.cos(angle)*range);
    }
    EmberRelease(ServerPlayer p,long now,float yaw) {
        start=now;
        center=p.position().add(0,.94,0);
        for(int i=0;i<COUNT;i++) {
            Vec3 desired=station(center,yaw,i);
            Vec3 actual=clip(p,center,desired);
            if(actual!=desired) {
                double len=actual.distanceTo(center);
                actual=len<1?center:actual.lerp(center,.57/len);
            }
            paths.add(new Line(center,actual));
        }
    }

    List<Line> lines() { return List.copyOf(paths); }
    boolean active(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && p.position().add(0,.94,0).distanceToSqr(center)<=RANGE*RANGE;
    }
    private boolean eligible(ServerPlayer p,LivingEntity e,Vec3 at) {
        return hostile(p,e) && e.position().distanceToSqr(center.add(0,-.94,0))<=RANGE*RANGE
                && clip(p,center,at)==at;
    }
    // Start with opposite flanks. Use otherwise idle flanks for sparse encounters.
    private Line choose(ServerPlayer p,int first,Vec3 aim,List<Line> used) {
        for(int j=0;j<COUNT;j++) {
            Vec3 a=paths.get((first+2*j+j/(COUNT/2))%COUNT).to();
            if(a.distanceToSqr(center)<.49 || a.distanceToSqr(aim)<1 || used(a,used))continue;
            if(clip(p,center,a)==a && clip(p,a,aim)==aim)return new Line(a,aim);
        }
        return used.isEmpty()?new Line(center,aim):null;
    }
    private static boolean used(Vec3 a,List<Line> shots) {
        for(Line ray:shots)if(a.distanceToSqr(ray.from())<1)return true;
        return false;
    }
    void aim(ServerPlayer p) {
        if(aimed)return;
        aimed=true;
        var area=new AABB(center,center).inflate(RANGE+1);
        var targets=p.serverLevel().getEntitiesOfClass(LivingEntity.class,area,
                e->eligible(p,e,e.getBoundingBox().getCenter()));
        int index=0;
        for(var e:targets) {
            Vec3 aim=e.getBoundingBox().getCenter();
            int n=Math.max(2,COUNT/targets.size()+(marks.size()<COUNT%targets.size()?1:0));
            var shots=new ArrayList<Line>(n);
            for(int i=0;i<n;i++) {
                Line ray=choose(p,index++%COUNT,aim,shots);
                if(ray==null)break;
                shots.add(ray);
            }
            marks.add(new Mark(e.getUUID(),aim,shots));
            if(marks.size()<=SHOWN)paths.addAll(shots);
        }
    }
    private boolean open(ServerPlayer p,Line line) {
        if(line==null)return false;
        Vec3 a=line.from(),b=line.to();
        return (a==center || clip(p,center,a)==a) && clip(p,a,b)==b
                && (a==center || RhoAias.interceptProjection(p.serverLevel(),a,b,8)==null);
    }
    void land(ServerPlayer p,List<Vec3> contacts) {
        var level=p.serverLevel();
        for(var mark:marks) {
            if(!(level.getEntity(mark.target) instanceof LivingEntity e))continue;
            Vec3 point=e.getBoundingBox().getCenter();
            if(!eligible(p,e,point) || !e.getBoundingBox().inflate(1.25).contains(mark.aim)
                    || clip(p,center,mark.aim)!=mark.aim)continue;
            if(RhoAias.interceptProjection(level,center,mark.aim,16)!=null)continue;
            // A successful path is enough. The other images never multiply the damage.
            for(Line ray:mark.rays) if(open(p,ray)) {
                hit(p,e,16,contacts,SHOWN);
                break;
            }
        }
    }
}
