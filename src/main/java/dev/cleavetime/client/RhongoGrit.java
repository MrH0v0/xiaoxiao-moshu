package dev.cleavetime.client;

import dev.cleavetime.rhongo.LanceDebris;
import dev.cleavetime.rhongo.LanceMove;
import dev.cleavetime.rhongo.RhongoSignal;
import dev.cleavetime.rhongo.RhongoSignal.Phase;
import dev.cleavetime.rhongo.Rhongomyniad;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** The fragments that have to hit the steps or the wall use vanilla collision.
 * Long emissive trails are drawn separately and don't depend on particle density. */
final class RhongoGrit {
    private static final int LIMIT=44;
    private static long lastTick=Long.MIN_VALUE;
    private static ClientLevel world;
    private RhongoGrit() {}

    static void clear() { world=null; lastTick=Long.MIN_VALUE; }

    static void tick(Minecraft game) {
        var level=game.level;
        if(level==null || game.player==null || game.isPaused()) return;
        long now=level.getGameTime();
        if (world==level && lastTick==now) return;
        world=level;
        lastTick=now;
        Vec3 eye=game.gameRenderer.getMainCamera().getPosition();
        LanceDebris.Sink emit=(mat,x,y,z,dx,dy,dz,dust)->level.addParticle(
                new BlockParticleOption(ParticleTypes.BLOCK,mat),x,y,z,
                dust?dx*.39:dx,dust?dy*.57:dy,dust?dz*.39:dz);
        int left=LIMIT;
        for (var s:RhongoSignal.active(level)) {
            if (s.phase()==Phase.IDLE) {
                var stroke=RhongoSignal.motion(level,s.actor());
                if (stroke==null || !(level.getEntity(s.actor()) instanceof LivingEntity player)) continue;
                var move=stroke.move();
                long age=now-stroke.strikeAt();
                if ((age==move.tick(0) || move==LanceMove.EXTRA && age==move.last()
                        && (s.contact()==null || !s.contact().blocked())) && player.distanceToSqr(eye)<24*24) {
                    Vec3 foot=RhongoStance.pushOff(player,1);
                    Vec3 back=stroke.facing().multiply(-1,0,-1).normalize();
                    if (foot!=null) left-=LanceDebris.spray(level,eye,foot,0,.5*player.getScale(),
                            move==LanceMove.HEAVY || move==LanceMove.EXTRA?.59:.36,false,back,left,emit);
                }
                if (left<=0) break;
                continue;
            }
            double t=now-s.started();
            if (t<0) continue;
            if (s.base()!=null && s.phase()==Phase.FLASH && t<31) {
                var at=Vec3.atBottomCenterOf(s.base().above());
                double radius=Rhongomyniad.radius(s.spent(),s.height());
                if (s.noble()) {
                    // Sample just the passing arc. No global spray and no offscreen chunk requests.
                    var direction=eye.subtract(at).multiply(1,0,1);
                    double wave=RhongoSignal.shockRadius(t,radius);
                    if(Math.abs(direction.length()-wave)<23 && Math.abs(at.y-eye.y)<27) {
                        var foot=at.add(direction.normalize().scale(wave));
                        left-=LanceDebris.spray(level,eye,foot,7+t,Math.min(radius*.51,11),
                                1.96,false,direction.normalize(),left,emit);
                    }
                } else if(t<10) left-=LanceDebris.spray(level,eye,at,t,radius,1.28,false,null,left,emit);
            } else if ((s.phase()==Phase.MANIFEST || s.phase()==Phase.AIM)
                    && level.getEntity(s.actor()) instanceof LivingEntity caster) {
                Vec3 at=s.planted()?s.socket():RhongoExposure.seat(caster,1);
                if(at.distanceToSqr(eye)>31*31) continue;
                boolean birth=s.phase()==Phase.MANIFEST;
                double scale=caster.getScale();
                boolean plant=birth || s.manifested();
                double contact=t-(plant?Rhongomyniad.STAMP:8);
                if(contact>=0 && contact<5)
                    left-=LanceDebris.spray(level,eye,at,contact,1.88*scale,.49,false,null,left,emit);
                double draw=t-(birth?20:plant?19:14);
                if(draw>=0 && draw<(birth?12:plant?10:14))
                    left-=LanceDebris.spray(level,eye,at,draw,2.45*scale,.62,true,null,left,emit);
                double wake=t-(birth?Rhongomyniad.REVEAL:plant?30:29);
                if (wake>=0 && wake<9)
                    left-=LanceDebris.spray(level,eye,at,wake,(birth?6.2:3.1)*scale,birth?1.06:.68,false,null,left,emit);
            }
            if (left<=0) break;
        }
    }
}
