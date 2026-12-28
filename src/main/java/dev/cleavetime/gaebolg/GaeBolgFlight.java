package dev.cleavetime.gaebolg;

import dev.cleavetime.ward.RhoAias;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.gaebolg.GaeBolgSignal.*;

/** A server-only, unsaved flight. Vanilla ticks the marker; no client entity, pickup or chunk ticket. */
final class GaeBolgFlight extends Marker {
    private final ServerLevel world;
    private final ServerPlayer caster;
    private final long attempt,opened,released;
    private final Vec3 axis,origin,end;
    private final double power,drive,radius;
    private final int chargeTag;
    private int membranes;
    private boolean pressing;

    GaeBolgFlight(ServerLevel level,ServerPlayer owner,long id,long draw) {
        super(EntityType.MARKER,level);
        world=level; caster=owner; attempt=id; opened=draw;
        released=level.getGameTime();
        origin=owner.getEyePosition();
        axis=owner.getLookAngle().normalize();
        chargeTag=GaeBolgSignal.throwTag(released-opened);
        power=GaeBolgCharge.power(released-opened);
        drive=GaeBolgCharge.drive(power);
        radius=GaeBolgCharge.radius(power);
        end=origin.add(axis.scale(GaeBolgCharge.range(power)));
        setPos(origin);
    }

    @Override public boolean shouldBeSaved() { return false; }

    void launch() {
        send(Result.HURL,origin,end);
    }

    private void send(Result kind,Vec3 start,Vec3 point) {
        new GaeBolgSignal(attempt,caster.getId(),chargeTag,opened,world.getGameTime(),kind,start,point).broadcast(world);
    }

    private HitResult wall(Vec3 a,Vec3 b) {
        return world.clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,caster));
    }

    @Override public void tick() {
        long age=world.getGameTime()-released;
        if (isRemoved()) return;
        if (age>WINDUP+7+Math.ceil(GaeBolgCharge.range(power)/SPEED)+2 || caster.level()!=world || caster.isRemoved() || !caster.isAlive() || caster.isSpectator()) {
            finish(Result.FADE,position());
            return;
        }
        if (age<WINDUP) return;
        Vec3 start=position();
        double remaining=end.subtract(start).dot(axis);
        Vec3 to=remaining<=SPEED?end:start.add(axis.scale(SPEED));
        if (!world.hasChunkAt(BlockPos.containing(to))) { finish(Result.FADE,start); return; }
        // Restrict the membrane query to the unobstructed part of THIS tick, including late
        // cover and friendly bodies. Never predict a hit or ask the client who was hit.
        var block=wall(start,to);
        boolean solid=block.getType()!=HitResult.Type.MISS;
        Vec3 point=solid?block.getLocation():to;
        double best=start.distanceToSqr(point);
        LivingEntity body=null;
        boolean tied=false;
        for (var e:world.getEntitiesOfClass(LivingEntity.class,new AABB(start,point).inflate(.11),
                e -> e!=caster && e.isAlive() && !e.isSpectator() && e.isPickable())) {
            var box=e.getBoundingBox().inflate(.085);
            Vec3 entry=box.contains(start)?start:box.clip(start,point).orElse(null);
            if (entry==null) continue;
            double d=start.distanceToSqr(entry);
            if (d<best) { best=d; body=e; tied=false; }
            else if (d==best && body!=null) tied=true;
        }
        if (body!=null) point=start.add(axis.scale(Math.sqrt(best)));
        Vec3 ward=RhoAias.interceptProjection(world,start,point,70+30*drive);
        if (ward!=null) {
            // A complete set of seven stops even the peak throw. At full power the last
            // layer breaks too. An incomplete ward can be breached if it runs out first.
            if (++membranes>=7 || RhoAias.thrustContact(world,start,ward.add(axis.scale(.001)))!=null) {
                finish(Result.PARRY,ward);
            } else {
                pressing=true;
                setPos(ward);
                send(Result.REND,origin,ward);
            }
            return;
        }
        if (tied || body!=null && !GaeBolg.enemy(caster,body)) { finish(Result.FADE,point); return; }
        if (body!=null || solid) {
            // Mark spent before invoking damage hooks. Direct and splash sets are disjoint.
            var center=point.subtract(axis.scale(.075));
            setPos(center); // Vanilla shields must face the actual blast, not the preceding flight tick.
            finish(Result.BURST,point);
            if (body!=null) GaeBolg.impact(world,caster,this,body,(float)(36*power),axis,1.55+1.06*drive,true);
            for (var e:world.getEntitiesOfClass(LivingEntity.class,new AABB(center,center).inflate(radius),
                    e -> e!=caster && e.isAlive() && e.isPickable() && !e.isSpectator())) {
                if (e==body || !GaeBolg.enemy(caster,e)) continue;
                var at=GaeBolg.heart(e);
                double distance=center.distanceTo(at);
                if (distance>=radius || wall(center,at).getType()!=HitResult.Type.MISS
                        || RhoAias.thrustContact(world,center,at)!=null) continue;
                // Dense inner ranks take the brunt. The edge still pushes outwards but cannot
                // punch through cover, allies' protection, a normal shield block or an invulnerable hit.
                double pressure=1-distance*distance/(radius*radius);
                GaeBolg.impact(world,caster,this,e,(float)((6+24*pressure)*power),at.subtract(center),
                        .22+(1.14+.95*drive)*pressure,false);
            }
            return;
        }
        if (remaining<=SPEED) { finish(Result.FADE,end); return; }
        if (pressing) { send(Result.HURL,start,end); pressing=false; }
        setPos(to);
    }

    private void finish(Result kind,Vec3 p) {
        discard();
        send(kind,origin,p);
    }
}
