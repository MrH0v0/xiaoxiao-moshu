package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.ea.EaCast;
import dev.cleavetime.ea.EaRift;
import dev.cleavetime.ea.EaSignal;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The axial discharge and its fractured warm leading edge. */
final class EaSkyRend {
    private static final double TAU = 2 * Math.PI;

    static void rotorLights(VertexConsumer out, ClientLevel world, Camera camera, double now, float partial) {
        Vec3 eye=camera.getPosition(), screenRight=new Vec3(camera.getLeftVector()), screenUp=new Vec3(camera.getUpVector());
        for(var actor:world.players()) {
            if(actor.isInvisible() || actor.isSpectator() || !actor.isAlive()) continue;
            Vec3 center=actor.getEyePosition(partial);
            double distance=center.distanceTo(eye);
            if(distance>185) continue;
            var hold=EaSignal.held(world,actor.getId());
            var release=EaSignal.latestRelease(world,actor.getId());
            boolean ownView=camera.getEntity()==actor && !camera.isDetached();
            double energy=0, point=0, stored=0;
            if(hold!=null) {
                double chargeAge=now-hold.started();
                double begin=hold.summoning() ? EaCast.DRAW_TICKS : 0;
                energy=smooth((chargeAge-begin)/(hold.readyTicks()-begin));
                stored=EaCast.overdrive(hold.powerAt(chargeAge));
            } else if(release!=null) {
                double age=now-release.started();
                if (age>6 && age<EaCast.IGNITION_TICKS+8) {
                    Vec3 mouth=EaColumn.mouth(release,world,partial);
                    if(ownView) mouth=EaRelicHands.muzzleForWorld(release,camera,mouth);
                    corona(out,mouth.subtract(eye),release.direction(),age,release.actor());
                }
                if(age>=0 && age<EaCast.IGNITION_TICKS+3) {
                    point=EaRelicHands.releaseStroke(age);
                    stored=EaCast.overdrive(release.power())*(1.-point);
                    energy=1-smooth((age-EaCast.IGNITION_TICKS)/3.);
                }
            }
            if(ownView || energy<.01) continue;
            Vec3 forward=actor.getViewVector(partial);
            int side=actor.getMainArm()==HumanoidArm.RIGHT ? 1 : -1;
            Vec3 tip=EaRelicHands.renderedPoint(actor,hold!=null ? hold : release,partial);
            if(tip==null) {
                tip=center.add(EaRift.side(forward).scale(.52*side)).add(forward.scale(.36))
                        .add(0,EaRelic.TIP*actor.getScale(),0);
                if(point>0) tip=tip.lerp(EaColumn.mouth(release,world,partial),point);
            }
            var block=world.clip(new ClipContext(eye,tip,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,camera.getEntity()));
            if(block.getType()!=HitResult.Type.MISS && eye.distanceTo(block.getLocation())<eye.distanceTo(tip)-.3) continue;
            Vec3 p=tip.subtract(eye);
            double far=smooth((distance-4)/26.);
            double w=(.42+.91*stored+far*(1.42+.047*Math.min(distance,140)))*energy;
            double alpha=energy*(.81+.19*far);
            if(hold!=null && stored>.015) {
                intake(out,p,now-hold.started(),actor.getId(),stored,side);
            }
            for(int k=0;k<4;k++) {
                int x=k==1 || k==2 ? 1 : -1, y=k<2 ? -1 : 1;
                point(out,p.add(screenRight.scale(x*w*(2.7+3.9*point))).add(screenUp.scale(y*w*(.88+1.05*point))),x,61+y,0xffffff,alpha);
            }
        }
    }

    // Individual currents wind in from different heights. The last bright
    // segment lands at the moving tip, so the silhouette remains readable.
    private static void intake(VertexConsumer out, Vec3 tip, double time, int actor, double stored, int hand) {
        for(int lane=0;lane<5;lane++) {
            double phase=time/(17.+2*lane)+.38197*lane;
            double front=phase-Math.floor(phase);
            double seed=actor*1.67+lane*2.4+Math.floor(phase)*.91;
            double size=(1.6+8.*stored)*(.77+.23*Math.cos(seed));
            Vec3 last=tip;
            for(int i=1;i<=27;i++) {
                double t=i/27., r=size*t*t;
                double a=seed+hand*(3.4*t-.046*time+.12*Math.cos(10*t-seed));
                Vec3 p=tip.add(r*Math.cos(a),r*(.21+.38*Math.sin(seed))+.38*Math.sin(5*t),r*Math.sin(a));
                double pulse=Math.exp(-11.*Math.abs(t+front-1.));
                double power=stored*(1.-smooth((t-.52)/.48))*(.23+.76*pulse)
                        *smooth(front/.09)*smooth((1.-front)/.065);
                arc(out,last,p,(.030+.086*pulse+.092*t)*(.46+.54*stored),power);
                last=p;
            }
        }
    }

    private static void corona(VertexConsumer out,Vec3 mouth,Vec3 axis,double age,int actor) {
        // A return stroke grows out of the rotating mouth. Its fork stays attached to the
        // same bend for the whole stroke, including the brief afterglow in the opened air.
        Vec3 side=EaRift.side(axis), up=EaRift.up(axis);
        double draw=smooth((age-6)/1.7), fold=smooth((age-8.05)/3.95);
        if(draw>0 && fold<1) {
            // Curved vanes contract toward the real mouth before the first discharge.
            for (int vane=0;vane<5;vane++) {
                double seed=actor*.75+TAU*vane/5.-age*.32;
                Vec3 last=mouth, edge=Vec3.ZERO;
                for(int i=1;i<=24;i++) {
                    double t=i/24., span=(1-fold)*(.82+.18*Math.sin(seed+age*.32));
                    double phi=seed+2.68*t-.62*t*t+.13*Math.sin(13*t+seed*.45)*t;
                    Vec3 radial=side.scale(Math.cos(phi)).add(up.scale(Math.sin(phi)));
                    double r=span*t*(2.31+1.77*t);
                    Vec3 p=mouth.add(radial.scale(r)).add(axis.scale(span*(.24+1.38*t*t)));
                    Vec3 band=p.subtract(last).cross(last).normalize()
                            .scale(span*(.032+.46*Math.pow(Math.sin(Math.PI*t),1.6)));
                    double glow=draw*(1-.96*t*t);
                    point(out,last.subtract(edge),0,95,0xffffff,glow);
                    point(out,p.subtract(band),1,95,0xffffff,glow);
                    point(out,p.add(band),1,97,0xffffff,glow);
                    point(out,last.add(edge),0,97,0xffffff,glow);
                    last=p; edge=band;
                }
            }
        }
        for(int stroke=0;stroke<2;stroke++) {
            double elapsed=age-(stroke==0 ? EaCast.IGNITION_TICKS-2.5 : EaCast.IGNITION_TICKS+1.45);
            if(elapsed<=0 || elapsed>=3.85) continue;
            double length=smooth(elapsed/.92), light=1-smooth((elapsed-.82)/3.03);
            double sign=stroke==0?1:-1, seed=actor*.75+stroke*2.18;
            // Charge crawls around the bore before ignition. A wider fork sheds off the
            // departing front afterward. Both strokes taper to a point.
            double span=stroke==0 ? 2.3 : 5.8;
            Vec3 prev=mouth, fork=mouth, peel=side;
            for(int i=1;i<=17;i++) {
                double t=length*i/17.;
                double angle=seed+sign*(4.25*t+.14*Math.sin(19*t+seed));
                double teeth=.12*Math.sin(37*t+seed)*Math.sin(Math.PI*t);
                double radius=span*t*(1+.31*Math.sin(7.5*t)+teeth);
                Vec3 radial=side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
                Vec3 p=mouth.add(axis.scale((stroke==0 ? 2.6 : 6.0)*t)).add(radial.scale(radius));
                arc(out,prev,p,(.046+.12*(1-t))*length,light*(1-.75*t*t));
                if(i==10) {
                    fork=p;
                    peel=up.scale(sign*Math.cos(angle)).add(side.scale(-sign*Math.sin(angle)));
                }
                prev=p;
            }
            prev=fork;
            for(int i=1;i<=4;i++) {
                double t=length*i/4.;
                Vec3 p=fork.add(peel.scale(.70*span*t)).add(axis.scale((1.3+.25*Math.sin(9*t))*t))
                        .add(up.scale(.29*t*Math.sin(13*t+seed)));
                arc(out,prev,p,(.025+.067*(1-t))*length,light*.68*(1-.72*t));
                prev=p;
            }
        }
    }

    private static void arc(VertexConsumer out,Vec3 a,Vec3 b,double width,double power) {
        Vec3 edge=b.subtract(a).cross(a.lerp(b,.5)).normalize().scale(width);
        point(out,a.subtract(edge),0,95,0xffffff,power);
        point(out,b.subtract(edge),1,95,0xffffff,power);
        point(out,b.add(edge),1,97,0xffffff,power);
        point(out,a.add(edge),0,97,0xffffff,power);
    }
    static AABB bounds(Vec3 origin, Vec3 axis, double front, double power) {
        double r = Math.max(15, shellRadius(front, power) * 2.65);
        Vec3 end = origin.add(axis.scale(front));
        return new AABB(origin, end).inflate(r * Math.sqrt(Math.max(0, 1-axis.x*axis.x)) + .5,
                r * Math.sqrt(Math.max(0, 1-axis.y*axis.y)) + .5,
                r * Math.sqrt(Math.max(0, 1-axis.z*axis.z)) + .5);
    }

    private static double shellRadius(double d, double power) {
        return (.08 + .49 * d / (1 + .0045 * d)) * (1 + .42 * EaCast.overdrive(power));
    }

    private static double tail(double age) { return Math.max(2.65, (age - 5.7) / .40); }

    static void draw(VertexConsumer out, EaRiftEffects.Rift wave) {
        double age = wave.age(), tail = tail(age), head = wave.front();
        if (age <= 0 || head <= 0) return;
        double facing = -wave.along(.5 * (head + tail)).normalize().dot(wave.axis());
        double frontView = smooth((facing - .05) / .90);
        double strength = smooth((head-tail) / 6.) * (1 - smooth((age - EaRift.TRAVEL_TICKS) / 13.));
        // Looking into the discharge foreshortens its gold sidewalls. The hot axial
        // fissures carry the advancing tip.
        if (head > tail + .1 && strength > .004) {
            dischargeFront(out, wave, tail, (.32 + .68 * frontView) * strength);
            // Use flight age from launch. One fracture runs across the oncoming lip.
            double pulse = smooth((age - 12.55) / .30) * (1 - smooth((age - 13.20) / .80));
            if (pulse > .004) surfaceFracture(out, wave, tail, pulse * strength);
        }
    }

    private static void dischargeFront(VertexConsumer out, EaRiftEffects.Rift wave, double tail, double strength) {
        double len = wave.front()-tail;
        double shoulder = shellRadius(wave.front()-.25*len,wave.power())*1.20;
        double phase = .22*wave.age()+.16*wave.phase();
        double nearest = Math.min(Math.abs(wave.age()-8.6),
                Math.min(Math.abs(wave.age()-16.6), Math.abs(wave.age()-24.5)));
        double fork = 1 - smooth(nearest / 1.36);
        int parameters = ((int)(127.5+127.5*Math.cos(phase))<<16) | ((int)(127.5+127.5*Math.sin(phase))<<8)
                | (int)(255*fork);
        // Curved coordinates for the radiant cracks only. Their junction is at the
        // reached position. Their arms run back around the nose into the travelled air.
        int slices = wave.along(wave.front()).lengthSqr() > 120 * 120 ? 20 : 28;
        for (int slice=0;slice<slices;slice++) {
            for (int ring=0;ring<8;ring++) {
                for(int k=0;k<4;k++) {
                    double r=(ring+(k>=2?1:0))*.125, a=(slice+(k==1 || k==2?1:0))*TAU/slices;
                    double x=r*Math.cos(a), y=r*Math.sin(a);
                    Vec3 p=facePosition(wave,len,shoulder,phase,x,y,r,a);
                    point(out,p,x,12+y,parameters,strength);
                }
            }
        }
    }

    private static void surfaceFracture(VertexConsumer out, EaRiftEffects.Rift wave, double tail, double pulse) {
        double len = wave.front() - tail;
        double shoulder = shellRadius(wave.front() - .25 * len, wave.power()) * 1.20;
        double phase = .22 * wave.age() + .16 * wave.phase();
        // Sample only the part of the pressure face carrying the fork. Its outer end
        // recedes downrange with exactly the same curvature as the unlit surface.
        for (int j = 0; j < 4; j++) {
            for (int i = 0; i < 9; i++) {
                for (int k = 0; k < 4; k++) {
                    double x = -.70 + (i + (k == 1 || k == 2 ? 1 : 0)) * .15;
                    double y = -.40 + (j + (k >= 2 ? 1 : 0)) * .32;
                    double r = Math.hypot(x, y), a = Math.atan2(y, x);
                    Vec3 p = facePosition(wave, len, shoulder, phase, x, y, r, a);
                    point(out, p, x, 25+y, 0xffffff, pulse);
                }
            }
        }
    }

    private static Vec3 facePosition(EaRiftEffects.Rift wave, double len, double shoulder, double phase,
                                     double x, double y, double r, double angle) {
        double fold = 1 + r * (.09 * Math.sin(3*angle + phase) + .05 * Math.cos(7*angle - .7*phase));
        return wave.along(wave.front() - .40 * len * r*r)
                .add(wave.side().scale(x*shoulder*fold)).add(wave.up().scale(y*shoulder*.42*fold));
    }

    private static void point(VertexConsumer out, Vec3 p, double u, double v, int rgb, double alpha) {
        out.addVertex((float) p.x, (float) p.y, (float) p.z).setUv((float) u, (float) v)
                .setColor(rgb | (int) (255 * Math.clamp(alpha, 0, 1)) << 24);
    }

    private static double smooth(double x) {
        double t = Math.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
