package dev.cleavetime.time;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Fireball;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/** V. Keep the original projectiles and their velocities until the player releases the shield. */
final class VolleyHour {
    private final ServerPlayer p;
    private final ServerLevel level;
    private final HourField shield;
    private final Map<Projectile,HourField> caught=new LinkedHashMap<>();

    VolleyHour(ServerPlayer player) {
        p=player;
        level=p.serverLevel();
        shield=HourField.cast(p,5,p,p.position(),160,1);
        level.playSound(null,p.blockPosition(),SoundEvents.SHIELD_BLOCK,SoundSource.PLAYERS,.85f,1.4f);
        catchIncoming();
    }

    private void catchIncoming() {
        var face=p.getLookAngle();
        var eye=p.getEyePosition().add(0,-.34,0);
        for(var shot:level.getEntitiesOfClass(Projectile.class,p.getBoundingBox().inflate(6),
                e->(e instanceof AbstractArrow arrow && !arrow.isNoPhysics() || e instanceof Fireball)
                        && e.getOwner()!=p && e.isAlive() && !e.noPhysics)) {
            if(caught.size()>=32) break;
            var v=shot.getDeltaMovement();
            var d=shot.position().subtract(eye);
            if (caught.containsKey(shot) || v.lengthSqr()<.001 || d.dot(face)<0 || v.dot(face)>=0
                    || d.dot(v)>=0 || d.dot(face)>2.3+v.length()
                    || d.cross(face).lengthSqr()>6.25 || HourField.in(level).stream().anyMatch(f->
                    f.hour()==5 && f.entity()==shot.getId() && f.period()==0 && f.end()>level.getGameTime())) continue;
            caught.put(shot,HourField.cast(p,5,shot,shot.position(),(int)(shield.end()-level.getGameTime()),0));
            level.playSound(null,shot.blockPosition(),SoundEvents.AMETHYST_BLOCK_HIT,SoundSource.PLAYERS,.72f,1+.025f*caught.size());
        }
    }

    boolean tick() {
        if(p.isRemoved() || p.level()!=level || !p.isAlive() || level.getGameTime()>=shield.end()) {
            finish(p.isAlive() && !p.isRemoved() && p.level()==level);
            return true;
        }
        catchIncoming();
        return false;
    }

    void finish(boolean reflect) {
        shield.stop(level);
        caught.forEach((shot,hold)->{
            hold.stop(level);
            if(!reflect || shot.isRemoved() || shot.level()!=level) return;
            Vec3 reverse=shot.getDeltaMovement().reverse();
            shot.setOwner(p);
            shot.setDeltaMovement(reverse);
            shot.setYRot(shot.getYRot()+180);
            shot.setXRot(-shot.getXRot());
            shot.hurtMarked=true;
            HourTrace.show(level,5,shot.getId(),12,List.of(shot.position(),shot.position().add(reverse.normalize().scale(2))));
        });
        if(reflect && !caught.isEmpty()) level.playSound(null,p.blockPosition(),SoundEvents.TRIDENT_RETURN,
                SoundSource.PLAYERS,.85f,.79f);
        caught.clear();
    }
}
