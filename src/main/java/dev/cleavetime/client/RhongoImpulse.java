package dev.cleavetime.client;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.rhongo.RhongoSignal;
import dev.cleavetime.rhongo.RhongoSignal.Phase;
import dev.cleavetime.rhongo.Rhongomyniad;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

import static dev.cleavetime.client.RhongoStance.ease;
import static dev.cleavetime.client.RhongoStance.pulse;

/** A render-only pressure response. Player rotation and the aimed ray are never changed. */
@EventBusSubscriber(modid=CleaveTime.ID, value=Dist.CLIENT)
public final class RhongoImpulse {
    private RhongoImpulse() {}
    record Push(double pitch,double yaw,double roll,double zoom) {
        static final Push NONE=new Push(0,0,0,0);
        double weight() { return Math.abs(pitch)+Math.abs(yaw)+Math.abs(roll)+Math.abs(zoom)*16; }
    }

    static Push sample(RhongoSignal s,double age,Vec3 camera,boolean first,float pitch) {
        if(s.phase()==Phase.MANIFEST && first) {
            double stamp=pulse(age,14.56,1,.42,2.4);
            double draw=pulse(age,9.7,5.1,.76,2.9);
            double light=pulse(age,35.14,1.37,.78,5.1);
            double bow=pulse(age,15.55,10.43,13.9,13.35);
            // The tip sits 62 degrees below level at the socket. Centre the blade
            // above the hotbar until the hand is clear, then follow the travelling flare.
            // Look input still owns the aim and steep manual looks bypass the arc.
            double follow=1-ease((Math.abs(pitch-8)-21)/24);
            double dip=follow*((36.2-pitch)*bow-10.1*pulse(age,45.8,8.16,3.15,13.7));
            return new Push(dip+2.69*stamp-2.35*draw-3.8*light,.19*stamp,.83*draw-1.57*stamp+.61*light,
                    .142*bow+.076*light-.038*draw);
        }
        if(s.base()==null || s.phase()!=Phase.FALL && s.phase()!=Phase.FLASH) return Push.NONE;
        Vec3 p=Vec3.atBottomCenterOf(s.base().above());
        boolean hit=s.phase()==Phase.FLASH;
        if(!s.noble()) {
            if(s.launchOffset()==null) return Push.NONE;
            double t=(hit?s.flight()+age:age)-Rhongomyniad.FIRE;
            if(first && t<-6.55 && !s.hasFollowup()) {
                double rise=pulse(t,-14.34,5.66,1.29,6.4)*(1-ease((Math.abs(pitch)-14)/28));
                return new Push(-9.74*rise,0,-1.18*rise,.119*rise);
            }
            if (t < -7 || t>30) return Push.NONE;
            double power=1-ease((p.add(s.launchOffset()).distanceTo(camera)-1.5)/36.);
            double shoulder=pulse(t,-2.4,4.5,.2,2.21)*power;
            double shot=pulse(t,1.34,1.58,.31,4.46)*power;
            double tail=pulse(t,6.4,3.44,1.1,4.62)*power;
            double burst=hit?pulse(age,1.72,1.72,.94,7.2)*(1-ease(camera.distanceTo(p)/51)):0;
            return new Push(1.08*shoulder-4.89*shot+1.62*tail-1.98*burst,.45*shot,
                    .64*shoulder-1.67*shot+.57*tail+.59*burst,-.037*shoulder+.107*shot+.068*burst);
        }
        double dt=hit?age:age-s.flight();
        if(dt< -26 || dt>74) return Push.NONE;
        double distance=camera.distanceTo(p),r=Rhongomyniad.radius(13,s.height());
        double size=Math.min(1,r/54.);
        double force=(1-ease((distance/r-.61)/2.1))*(.46+.54*size);
        if(force<.001) return Push.NONE;
        double pressure=pulse(dt,-3.6,17.8,1.1,2.1);
        double plunge=pulse(dt,1.53,1.53,1.22,5.8);
        double back=pulse(dt,6.26,3.31,1.49,5.8);
        double arrival=RhongoSignal.shockTime(Math.hypot(camera.x-p.x,camera.z-p.z),r);
        double local=Double.isFinite(arrival)?dt-arrival:-100;
        double surface=1-ease((Math.abs(camera.y-p.y)/r-.14)/.53);
        double impact=surface*pulse(local,1.6,1.6,.88,6.35);
        double rumble=surface*ease(local/1.5)*(1-ease((local-4)/23));
        double tremor=(Math.sin(.87*local)+.41*Math.cos(1.561*local))*rumble;
        return new Push(force*(.67*pressure-3.91*plunge+1.63*back-3.82*impact+.83*tremor),
                force*(.84*impact+.36*tremor-.33*plunge),
                force*(.76*plunge-.57*back+1.43*impact+.49*rumble*Math.cos(.72*local)),
                force*(-.047*pressure+.119*plunge+.093*impact+.023*tremor));
    }

    private static Push strongest(Minecraft game,float partial) {
        if(game.level==null || game.player==null || game.getCameraEntity()==null) return Push.NONE;
        var camera=game.getCameraEntity();
        boolean eyes=camera==game.player && game.options.getCameraType().isFirstPerson();
        Vec3 eye=camera.getEyePosition(partial);
        Push best=Push.NONE;
        for(var s:RhongoSignal.active(game.level)) {
            if(s.phase()!=Phase.MANIFEST && s.phase()!=Phase.FALL && s.phase()!=Phase.FLASH) continue;
            double age=s.effectAge((game.level.getGameTime()-s.started())+(double)partial);
            var push=sample(s,age,eye,eyes && game.player.getId()==s.actor(),camera.getViewXRot(partial));
            if(push.weight()>best.weight()) best=push;
        }
        return best;
    }

    // A still caster watching the locked ground can see the break in the clouds.
    // This is entirely in the camera event, after release. Turning the head, taking
    // a step, switching items, or attacking relinquishes the shot for good.
    private record Follow(long start,int actor,Vec3 eye,Vec3 gaze) {}
    private static Follow follow;
    private static double letGo;
    static boolean following(RhongoSignal s) {
        return follow!=null && follow.actor==s.actor() && follow.start==s.started()
                && !Double.isFinite(letGo) && s.noble() && s.phase()==Phase.FALL;
    }
    private static double follow(Minecraft game,float partial,double scale) {
        var p=game.player;
        var s=p==null||game.level==null?null:RhongoSignal.get(game.level,p.getId());
        if(s==null || !s.noble() || s.phase()!=Phase.FALL || s.base()==null || !s.openSky()) {
            follow=null;
            return 0;
        }
        double t=s.effectAge(game.level.getGameTime()-s.started()+(double)partial);
        Vec3 target=Vec3.atBottomCenterOf(s.base().above());
        Vec3 eye=p.getEyePosition(partial);
        Vec3 gaze=p.getViewVector(partial);
        Vec3 delta=target.subtract(eye);
        boolean looking=game.getCameraEntity()==p && game.options.getCameraType().isFirstPerson();
        if(follow==null || follow.start!=s.started() || follow.actor!=s.actor()) {
            follow=new Follow(s.started(),s.actor(),eye,gaze);
            // Joining a fight late, looking away during LOCK, or a point-blank
            // shot should never pull the camera away from the player's business.
            boolean start=looking && t<9 && delta.horizontalDistanceSqr()>24*24
                    && gaze.dot(delta.normalize())>.982 && scale>.001;
            letGo=start?Double.POSITIVE_INFINITY:-20;
        }
        if(!looking || s.hasFollowup() || gaze.dot(follow.gaze)<.99946
                || eye.distanceToSqr(follow.eye)>.14 || !p.getMainHandItem().is(CleaveTime.RHONGOMYNIAD.get())
                || game.options.keyAttack.isDown() || game.options.keyUse.isDown())
            letGo=Math.min(letGo,t);
        if(!looking || t>=letGo+7) return 0;
        double u=Math.clamp(t/Rhongomyniad.DESCENT,0,1);
        double h=RhongoSignal.cloudBase(s.skyLimit())*(1-RhongoSignal.descent(u));
        // Tilt along the actual leaning shaft. The yaw remains the player's, even
        // for a near-overhead pass. Ease back to the crosshair just before impact.
        double lift=12.8*(1-ease((u-.68)/.30));
        double distance=Math.max(8.,Math.hypot(delta.x,delta.z+RhongoSignal.LEAN*h));
        double pitch=-Math.toDegrees(Math.atan2(delta.y+h+lift,distance));
        double weight=ease((t-3.4)/27.)*(1-ease((t-letGo)/7.))*(1-ease((u-.934)/.066));
        return Math.clamp(pitch-p.getViewXRot(partial),-81.,0.)*weight*scale;
    }

    @SubscribeEvent public static void shake(ViewportEvent.ComputeCameraAngles event) {
        var game=Minecraft.getInstance();
        double scale=game.options.damageTiltStrength().get();
        float partial=(float)event.getPartialTick();
        double lift=follow(game,partial,scale*game.options.screenEffectScale().get());
        if(scale<=.001) return;
        var p=strongest(game,partial);
        if(p==Push.NONE && lift==0) return;
        event.setPitch(event.getPitch()+(float)(Math.clamp(p.pitch(),-11,40)*scale+lift));
        event.setYaw(event.getYaw()+(float)(p.yaw()*scale));
        event.setRoll(event.getRoll()+(float)(p.roll()*scale));
    }
    @SubscribeEvent public static void lens(ViewportEvent.ComputeFov event) {
        if(!event.usedConfiguredFov()) return;
        var game=Minecraft.getInstance();
        double scale=game.options.fovEffectScale().get();
        if(scale<=.001) return;
        var p=strongest(game,(float)event.getPartialTick());
        if(p==Push.NONE) return;
        event.setFOV(event.getFOV()*(1+Math.clamp(p.zoom(),-.053,.161)*scale));
    }
}
