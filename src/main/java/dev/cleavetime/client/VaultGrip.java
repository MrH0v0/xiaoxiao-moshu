package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleavetime.vault.VaultTreasure;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import static dev.cleavetime.client.VaultMotion.*;

/** One grip transform for the physical blade, aperture clipping and swept bevel. */
final class VaultGrip {
    private record Face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int material,int band) {}
    private static final EnumMap<VaultTreasure,List<Face>> CACHE=new EnumMap<>(VaultTreasure.class);
    private static final int[] FINISH={0xa3c5da,0xe8ac45,0x433657,0x38aa96,0xbc3541,0x402123,0xf1daca,0x305693};
    private final VaultGold.Faces ink;
    private final VaultGold gold;
    VaultGrip(VaultGold.Faces ink) {
        this.ink=ink;
        gold=new VaultGold(ink);
    }

    // At this point the full sleeve, including the wide skin's last corner,
    // has gone below the native item pass.
    private static final double LOW_GRIP=.42;

    record View(Vec3 palm,Vec3 grip,Vec3 x,Vec3 y,Vec3 z,Vec3 pool,Vec3 normal) {
        Vec3 point(Vec3 p) {
            Vec3 d=p.subtract(palm);
            return grip.add(x.scale(d.x)).add(y.scale(d.y)).add(z.scale(d.z));
        }

        // The hand leaves below the screen on the follow-through. Only the
        // equipped item rises back to its normal resting place.
        boolean armVisible(VaultTreasure w,Frame f) {
            return f.transferTick()>=0?f.settle()<LOW_GRIP:family(w)!=Family.EDGE;
        }
        private Vec3 rear(Frame f) {
            return point(f.grip()).subtract(point(f.tip())).normalize();
        }

        // Curl the fingers around the end of the grip on entry. At either end
        // of a stroke the wrist is below the native item pass, never cut off.
        Vec3 wrist(Frame f) {
            if (f.transferTick()>=0) {
                if (f.clasp()>=1) return grip;
                var start=new Vec3(.58*f.side(),-.78,-.52);
                var catchPoint=pool.subtract(normal.scale(1.55/16));
                return start.lerp(catchPoint,ramp(f.transferTick(),.12,4.83));
            }
            double slide=1-ramp(f.load()+f.drive()+f.wrist(),0,.34);
            return grip.add(rear(f).scale(.184*slide));
        }

        // The submerged hilt belongs to the aperture until the fist closes.
        View atLip(Frame f,Vec3 wet) {
            Vec3 seat=mouth(f).lerp(pool,ramp(f.transferTick(),2.8,5.05));
            return new View(palm,grip.add(seat.subtract(point(wet))),x,y,z,pool,normal);
        }

        // The fist enters the near quadrant, leaving the far lip visible.
        // Both points lie on the same surface as the metal's clipping plane.
        Vec3 mouth(Frame f) {
            var ray=new Vec3(.382*f.side(),.158,-1);
            return ray.scale(pool.dot(normal)/ray.dot(normal));
        }

        Vec3 elbow(Frame f) {
            // Keep the butt outside the cuff. Reaching straight down the shaft
            // would put the counterweight inside the forearm on withdrawal.
            Vec3 at=wrist(f),shaft=rear(f);
            Vec3 side=new Vec3(-.30*f.side(),-1,.75);
            if (f.transferTick()>=0) {
                double lower=ramp(f.transferTick(),5.65,8.35);
                side=new Vec3((.355+.48*lower)*f.side(),-.704-.21*lower,.602-.24*lower);
            }
            Vec3 bend=side.subtract(shaft.scale(side.dot(shaft))).normalize().add(shaft.scale(.4)).normalize();
            return at.add(bend.scale(.675));
        }
    }

    // Match the grip anchors of the baked first-person displays. The longer
    // weapons lay farther downrange. None of them shrink to fit the aperture.
    private record Rest(Vec3 grip,Vec3 axis) {
        static Rest of(VaultTreasure w,int side) {
            Vec3 grip=switch (family(w)) {
                case EDGE -> new Vec3(0.657*side,-0.705,-0.736);
                case SHAFT -> new Vec3(0.807*side,-0.701,-0.766);
                case HEAD -> new Vec3(0.706*side,-0.621,-0.789);
            };
            Vec3 ray=switch (family(w)) {
                case EDGE -> new Vec3(-0.0951355*side,0.9237972,-0.3708745);
                case SHAFT -> new Vec3(-0.0651562*side,0.8686628,-0.4911004);
                case HEAD -> new Vec3(-0.2584053*side,0.9577689,-0.1261166);
            };
            return new Rest(grip,ray.normalize());
        }
    }

    // Intersect a sight ray with the rigid weapon's reach sphere. Moving the
    // butt downrange changes the perspective, never the length or grip point.
    private static Vec3 reach(Vec3 grip,Vec3 bearing,double length) {
        var ray=bearing.normalize();
        double along=grip.dot(ray);
        return ray.scale(along+Math.sqrt(Math.max(0,length*length-grip.lengthSqr()+along*along)));
    }

    private static View cut(VaultTreasure w,Action action,double age,Frame f,Rest rest) {
        // Keep Minecraft's hand arc. A full-length sword needs a flatter cut:
        // with the short item pitch its pommel crosses the target first.
        int side=f.side();
        float swing=(float)Math.clamp(age/(action==Action.STRIKE?4*contact(w):12),0,1);
        var pose=new PoseStack();
        SwordCarry.moveHand(pose,side>0?HumanoidArm.RIGHT:HumanoidArm.LEFT,swing,0);
        var base=pose.last().pose();
        double arc=Math.sin(Math.PI*Math.sqrt(swing));
        var delta=rest.grip.subtract(.56*side,-.52,-.72);
        var hand=new Vec3(base.transformPosition(new Vector3f((float)delta.x,(float)delta.y,(float)delta.z)))
                .add(.191*side*arc,-.027*arc,0);
        var axis=new Vector3f((float)rest.axis.x,(float)rest.axis.y,(float)rest.axis.z);
        float pitch=(float)Math.toRadians(62*arc*arc);
        float yaw=(float)Math.toRadians(25*side*arc*arc);
        base.transformDirection(axis).rotateX(pitch).rotateY(yaw);
        return align(w,f,hand,new Vec3(axis).normalize(),Vec3.ZERO,Vec3.ZERO);
    }

    static View view(VaultTreasure w,Action action,double age,Frame f) {
        if (f.transferTick()>=0) return view(w,f);
        int side=f.side();
        var rest=Rest.of(w,side);
        if (family(w)==Family.EDGE) return cut(w,action,age,f,rest);
        boolean jab=family(w)==Family.SHAFT;
        boolean hit=action==Action.STRIKE;
        double contactAt=hit?contact(w):swingContact(w);
        double press=ramp(age,(jab?.18:.28)*contactAt,contactAt)
                *(1-ramp(age,contactAt+(jab?1.58:.81),jab?10.55:11.34));
        double follow=f.wrist()*ramp(age,contactAt,contactAt+(jab?1.14:1.58));
        double push=press*(hit?1:.62),load=f.load();
        double length=f.tip().distanceTo(f.grip())/16;
        var tip=rest.grip.add(rest.axis.scale(length));
        var bearing=tip.scale(-1/tip.z);
        Vec3 hand,aim;
        if (jab) {
            // Brace low, align the fork, then keep feeding the shaft through
            // the sightline while the rear shoulder finishes extending.
            hand=rest.grip.add(side*(.043*load-.123*push),-.021*load+.147*push-.026*follow,
                    .082*load-.34*push-.154*f.drive());
            aim=bearing.add(.084*side*load,-.19*load,0)
                    .lerp(new Vec3(0,0,-1),press).add(0,-.037*follow,0);
        } else {
            // Carry the head around the outside, strike down through the target
            // and let the weight overtake the hand before it comes back up.
            hand=rest.grip.add(side*(.043*load-.116*push-.14*follow),.127*load+.089*push-.134*follow,
                    .075*load-.215*push-.116*f.drive());
            aim=bearing.add(.204*side*load,.073*load,0)
                    .lerp(new Vec3(0,0,-1),press).add(-side*.153*follow,-.263*follow,0);
        }
        var axis=reach(hand,aim,length).subtract(hand).normalize();
        return align(w,f,hand,axis,Vec3.ZERO,Vec3.ZERO);
    }

    static View view(VaultTreasure w,Frame f) {
        int side=f.side();
        var rest=Rest.of(w,side);
        double t=f.transferTick(),clear=f.settle();
        // Keep the fist visible until the point clears the water. The regular
        // low grip can sit below the frame without shortening the exposed blade.
        Vec3 handle=new Vec3(.548*side,-.428,-.752);
        var restingRay=new Vec3(.408*side,.110633,-1);
        var exit=reach(handle,restingRay,length(w)*gripFraction(w)/16);
        double depth=f.palm().subtract(f.gate()).dot(f.outward());
        double along=depth/Math.max(.1,-f.axis().dot(f.outward()));
        double reach=f.tip().distanceTo(f.grip());
        double draw=t>=10.6?reach:t<5.05?-1.55:Math.clamp(along,-1.55,reach);
        // Keep the water on the same sightline as it recedes along the blade.
        // Start with the hilt across the fist so the pommel clears the wrist.
        double drawn=Math.max(0,draw)/16;
        double turn=1-Math.pow(1-Math.max(0,draw)/reach,3);
        Vec3 bearing=new Vec3(.482*side,.014,-1).lerp(restingRay,turn);
        Vec3 pull=new Vec3(.728*side,.489,-.48).normalize().lerp(exit.subtract(handle).normalize(),turn).normalize();
        Vec3 axis=pull.lerp(rest.axis,clear).normalize();
        double distance=-handle.z+.113*(1-turn);
        Vec3 pool=bearing.scale(distance-drawn*pull.z);
        Vec3 palm=pool.subtract(pull.scale(draw/16));
        double dip=.321*ramp(clear,0,LOW_GRIP)*(1-ramp(clear,LOW_GRIP,1));
        Vec3 at=palm.lerp(rest.grip,clear).add(0,-dip,0);
        var lens=align(w,f,at,axis,pool,pull.reverse());
        if (f.clasp()>=1) return lens;
        double toLip=f.grip().subtract(f.gate()).dot(f.outward())/Math.max(.1,-f.axis().dot(f.outward()));
        return lens.atLip(f,f.grip().add(f.axis().scale(toLip)));
    }

    private static View align(VaultTreasure w,Frame f,Vec3 at,Vec3 axis,Vec3 pool,Vec3 normal) {
        // -X leads with the cutting edge. Keep the tines spread across the
        // sight ray instead of looking down one prong and hiding the others.
        Vec3 back=bladed(w)?new Vec3(0,0,1):at.cross(axis);
        Vec3 edge=back.subtract(axis.scale(axis.dot(back))).normalize();
        if (!bladed(w) && family(w)==Family.HEAD) {
            double roll=-.43*f.side();
            edge=edge.scale(Math.cos(roll)).add(axis.cross(edge).scale(Math.sin(roll)));
        }
        var local=f.axis().cross(f.edge());
        var ridge=axis.cross(edge);
        double scale=1./16;
        return new View(f.palm(),at,
                orient(f.axis().x,f.edge().x,local.x,axis,edge,ridge,scale),
                orient(f.axis().y,f.edge().y,local.y,axis,edge,ridge,scale),
                orient(f.axis().z,f.edge().z,local.z,axis,edge,ridge,scale),pool,normal);
    }

    private static Vec3 orient(double a,double b,double c,Vec3 ray,Vec3 edge,Vec3 ridge,double scale) {
        return ray.scale(a).add(edge.scale(b)).add(ridge.scale(c)).scale(scale);
    }

    void draw(VaultTreasure w,Action action,double age,int side,double ground,double crouch,
              boolean spare,Frame f,boolean details) {
        boolean transfer=action==Action.DRAW || action==Action.STOW;
        double t=f.transferTick();
        Vec3 axis=f.axis();
        if (details && transfer && t>5.25 && t<12.9) threads(f,t,w);
        // The blade flips outside the head as it clears the gate. Connecting the tip
        // across that half-turn draws a chord through the face. Keep only wet strands.
        if (details && !transfer && f.speed()>.015) {
            Vec3 prev=visibleEnd(f),base=f.grip().lerp(prev,.42);
            for(int i=1;i<=10;i++) {
                var q=sample(w,action,Math.max(0,age-i*(action==Action.STRIKE?.102:.172)),side,ground,crouch,spare);
                var end=visibleEnd(q);
                var start=q.grip().lerp(end,.42);
                double alpha=f.speed()*(1-i/11.)*ramp(prev.distanceTo(end),0,.28);
                int tint=VaultGold.stone(w);
                ink.quad(base,prev,end,start,tint,alpha*.34,true);
                ink.quad(prev,prev.lerp(base,.11),end.lerp(start,.11),end,0xffefbd,alpha*.93,true);
                ink.quad(prev.lerp(base,.26),prev.lerp(base,.31),end.lerp(start,.31),end.lerp(start,.26),
                        tint,alpha*.62,true);
                prev=end; base=start;
            }
        }
        if (details && action==Action.STRIKE) {
            double stop=VaultGold.contactTick(w)+(family(w)==Family.SHAFT?.96:1.32);
            double after=age-stop;
            if (after>=0 && after<4.3) {
                var brake=sample(w,action,stop,side,ground,crouch,spare);
                var entry=sample(w,action,stop-.72,side,ground,crouch,spare);
                Vec3 tangent=brake.tip().subtract(entry.tip()).normalize();
                for (int i=0;i<8;i++) {
                    double offset=i*.106;
                    double dt=after-offset;
                    if (dt<=0) continue;
                    Vec3 edge=brake.edge().scale(i%2==0?1:-1);
                    Vec3 vel=tangent.scale(1.4+.22*i).add(edge.scale(.24+.12*i));
                    Vec3 p=brake.tip().lerp(brake.grip(),.36*offset).add(vel.scale(dt/(1+.31*dt))).add(0,.23*dt*dt,0);
                    gold.cut(p,p.add(vel.scale(.95)),brake.axis().scale(.17),.12,
                            i%3==0?VaultGold.stone(w):0xffefa7,.83*(1-ramp(dt,.56,3.36)),true);
                }
            }
        }
        if (!transfer || t>.72) weapon(w,f.tip(),axis,f.edge(),length(w),
                transfer && t<12.72?f.gate():null,f.outward(),f.speed());
        if (details && transfer && f.clasp()>.02 && t<11) {
            // Finger guards fold across the hilt enclosed by the real skin.
            var back=f.edge().cross(axis).scale(side);
            for(int i=-1;i<=1;i++) {
                var knuckle=f.palm().add(axis.scale(.58*i)).add(back.scale(1.72));
                var finger=knuckle.add(f.edge().scale(.6+f.clasp())).subtract(back.scale(1.23*f.clasp()));
                gold.cut(knuckle.subtract(f.edge().scale(1.15)),knuckle,axis.scale(.24),.17,0xc18038,
                        f.clasp()*(1-ramp(t,9.3,11)),false);
                gold.cut(knuckle,finger,axis.scale(.23),.18,0xffdf84,f.clasp()*(1-ramp(t,9.3,11)),false);
            }
        }
    }

    // Catenaries pinned to the wet bevel and to the lip. The last drop falls
    // from the receding surface. Sampling backwards reclaims it on return.
    private void threads(Frame f,double t,VaultTreasure w) {
        Vec3 dir=f.axis(), water=visibleEnd(f);
        double stretch=water.distanceTo(f.grip());
        if (stretch<.6) return;
        Vec3 ridge=dir.cross(f.edge());
        Vec3 lip=f.gate().lerp(water,.38);
        for (int i=0;i<7;i++) {
            double seed=i*2.4;
            double u=ramp(t,5.58+i*.25,9.85+i*.36);
            double hot=Math.sin(u*Math.PI);
            if (hot<.005) continue;
            Vec3 radial=f.edge().scale(Math.cos(seed)).add(ridge.scale(Math.sin(seed)));
            Vec3 start=lip.add(radial.scale(1.62+2.64*u));
            Vec3 end=water.subtract(dir.scale(stretch*(.20+.10*i))).add(radial.scale(.52+.39*hot));
            Vec3 a=start,b=start;
            for (int j=1;j<=12;j++) {
                double q=j/12., bend=Math.sin(q*Math.PI);
                Vec3 p=start.lerp(end,q).add(radial.scale(2.34*bend*hot)).add(0,3.19*bend*u,0);
                Vec3 half=radial.scale((.112+.18*(1-bend))*hot);
                Vec3 c=p.add(half),d=p.subtract(half);
                ink.quad(a,b,c,d,i%3==0?0xff8416:0xffdf72,.98*hot,true);
                a=d; b=c;
            }
            var bead=start.lerp(end,.37).add(radial.scale(hot)).add(0,5.8*u*u,0);
            gold.cut(bead.add(dir.scale(.92)),bead,radial.scale(.15),.11,0xffed99,hot,true);
        }
    }

    static Vec3 visibleEnd(Frame f) {
        if (f.opening()<=0) return f.tip();
        double depth=f.grip().subtract(f.gate()).dot(f.outward());
        double normal=f.grip().subtract(f.tip()).dot(f.outward());
        return f.grip().lerp(f.tip(),Math.clamp(depth/Math.max(.001,normal),0,1));
    }

    private record Blade(Vec3 tip,Vec3 axis,Vec3 edge,Vec3 ridge,double scale) {
        Vec3 at(Vec3 p) {
            return tip.add(edge.scale(scale*(p.x-.5))).add(ridge.scale(scale*(.5-p.z)))
                    .add(axis.scale(scale*(p.y-1.12)));
        }
    }

    void weapon(VaultTreasure w,Vec3 tip,Vec3 axis,Vec3 edge,double length,Vec3 plane,Vec3 normal,double speed) {
        var blade=new Blade(tip,axis,edge,axis.cross(edge),length/1.24);
        var model=CACHE.computeIfAbsent(w,k->{
            var faces=new ArrayList<Face>();
            new VaultMetal(k,(a,b,c,d,m,n)->faces.add(new Face(a,b,c,d,m,n))).draw();
            return faces;
        });
        for (var face:model) {
            Vec3 a=blade.at(face.a),b=blade.at(face.b),c=blade.at(face.c),d=blade.at(face.d);
            Vec3 n=b.subtract(a).cross(d.subtract(a)).normalize();
            double key=.48*n.x-.65*n.y-.45*n.z;
            int color=VaultGold.mix(FINISH[face.material],key>0?0xfff3d3:0x1d1429,Math.abs(key)*.78);
            if (face.band==3) color=VaultGold.mix(color,0xfff5d5,.61+.30*speed);
            if (face.band==1) color=VaultGold.mix(color,0x482113,.56);
            if (plane!=null) {
                // Only the strip of polished steel crossing the molten meniscus is hot.
                double depth=a.add(b).add(c).add(d).scale(.25).subtract(plane).dot(normal);
                double heat=Math.exp(-.14*(depth-1.8)*(depth-1.8));
                if (face.a.y<.15) heat*=.24;
                color=VaultGold.mix(color,face.band==1?0xff9d32:0xfff3ad,heat*.92);
            }
            if (plane==null) ink.quad(a,b,c,d,color,1,false);
            else clip(a,b,c,d,plane,normal,color);
        }
    }

    private final Vec3[] poly=new Vec3[6];
    private void clip(Vec3 a,Vec3 b,Vec3 c,Vec3 d,Vec3 origin,Vec3 normal,int color) {
        Vec3 prev=d;
        double last=d.subtract(origin).dot(normal);
        int n=0;
        for(int i=0;i<4;i++) {
            Vec3 v=switch(i) { case 0->a; case 1->b; case 2->c; default->d; };
            double h=v.subtract(origin).dot(normal);
            if ((last>=0)!=(h>=0)) poly[n++]=prev.lerp(v,last/(last-h));
            if (h>=0) poly[n++]=v;
            prev=v; last=h;
        }
        if (n>=3) ink.quad(poly[0],poly[1],poly[2],n>3?poly[3]:poly[2],color,1,false);
        for(int i=4;i<n;i++) ink.quad(poly[0],poly[i-1],poly[i],poly[i],color,1,false);
    }
}
