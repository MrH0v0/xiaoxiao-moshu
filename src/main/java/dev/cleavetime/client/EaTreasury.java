package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.ea.EaSignal;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;

/** The caster reaches for the suspended key. Its inscription rises above the caster and folds into the gate. */
final class EaTreasury {
    static final int RUNE_START = 0, KEY_SEATED = 18, TURN_START = 25, RUNE_FULL = 60, KEY_RETREATS = 78;
    static final int HILT_APPEARS = 99, HILT_FREE = 115, REACH = 106, GRASP = 132, LIFT = 142;
    static final int TIP_FREE = 179, GATE_END = 187;
    static final double HILT_TOP = .11;
    private static final Vec3 UP = new Vec3(0,1,0);
    private record Rail(Vec3 a, Vec3 b, double begins, double ends, int band, boolean detail, boolean nib) {}
    private record Roof(WeakReference<ClientLevel> level, BlockPos head, long tick, int y) {}
    private static final WeakHashMap<Player, Roof> ROOFS = new WeakHashMap<>();
    private static final List<Rail> RAILS = engrave();
    private static final RenderType GOLD = RenderType.entityTranslucentEmissive(CleaveTime.id("textures/effect/ea_surface.png"), false);

    private EaTreasury() {}

    private static List<Rail> engrave() {
        var rails = new ArrayList<Rail>();
        // Each radial motif has four identical quarter turns. Even a partially written
        // or collapsing layer balances over the caster in both horizontal dimensions.
        path(rails,0,false,0,new Vec3(.075,0,0),new Vec3(.075,.72,0),new Vec3(.16,.86,.04),
                new Vec3(.16,2.2,.04),new Vec3(.28,2.42,.09),new Vec3(.28,10.3,.09),
                new Vec3(.43,10.6,.13),new Vec3(.43,22,.13),new Vec3(1.3,24,.48),new Vec3(1.3,43,.48),
                new Vec3(3.2,46,1.2),new Vec3(3.2,66,1.2),new Vec3(4.2,68,1.1),new Vec3(4.2,101,1.1));
        for(int i=0;i<23;i++) {
            double angle=i*2.39996323;
            Vec3 outward=new Vec3(Math.cos(angle),0,Math.sin(angle));
            Vec3 tangent=new Vec3(-outward.z,0,outward.x);
            double radius=.68+3.24*Math.sqrt((i+.4)/23);
            double low=.18+radius*(.77+.26*noise(i,1))+.47*noise(i,2);
            double shoulder=low+1.7+2.6*noise(i,3);
            double high=shoulder+10.3+7.9*noise(i,4)+radius*.62;
            double reach=.10+.25*noise(i,5);
            Vec3 foot=outward.scale(radius*.57).add(0,low,0);
            Vec3 knee=foot.add(0,shoulder-low,0);
            Vec3 turn=knee.add(outward.scale(reach)).add(tangent.scale(.13));
            Vec3 upper=turn.add(0,2.2+4.0*noise(i,6),0);
            Vec3 side=outward.scale(radius).add(tangent.scale(.15)).add(0,upper.y+.16,0);
            Vec3 tip=side.add(0,high-side.y,0);
            Vec3 lintel=side.lerp(tip,.32+.34*noise(i,10));
            Vec3 inset=outward.scale(-.22-.38*noise(i,11)).add(tangent.scale(i%2==0 ? .33 : -.33));
            Vec3 bevel=lintel.add(inset).add(0,.38+.49*noise(i,12),0);
            Vec3 post=bevel.add(0,.80+1.80*noise(i,13),0);
            Vec3 crown=post.subtract(inset).add(0,.34,0);
            double ignite=.007+.004*radius+.013*noise(i,7);
            int band=i<2 ? 1 : i%6==0 ? 2 : 3+i%3;
            boolean filigree=i>2 && i%3==2;
            double written=path(rails,band,filigree,ignite,foot.add(tangent.scale(-reach)).add(0,.38+.55*noise(i,8),0),
                    foot.add(tangent.scale(-reach)),foot,knee,turn,upper,side,lintel,bevel,post,crown,tip);
            // Tracery continues from the real end of the lower inscription. The upper
            // galleries step apart at different heights and end in staggered pinnacles.
            Vec3 node=tip;
            double radiusLimit=9+radius*4.8;
            for(int tier=0;tier<3;tier++) {
                double y=Math.max(node.y+1.5,22+tier*18+15*noise(i,15+tier));
                double r=radius+(radiusLimit-radius)*(tier+1)/3.0;
                double offset=(noise(i,18+tier)-.5)*(2.8+tier*1.2);
                Vec3 column=outward.scale(r).add(tangent.scale(offset));
                double flare=i%4==0 ? 0 : .18+.35*noise(i,31+tier);
                Vec3 sill=new Vec3(node.x+(column.x-node.x)*flare,y,node.z+(column.z-node.z)*flare);
                Vec3 arch=column.add(0,y+2.5+3.1*noise(i,21+tier),0);
                Vec3 notch=arch.add(0,2.2+3.7*noise(i,25+tier),0);
                Vec3 returnEdge=notch.add(tangent.scale((i%2==0 ? 1 : -1)*(1.1+tier*.57))).add(0,.63,0);
                written=path(rails,band,filigree,written,node,sill,arch,notch,returnEdge);
                node=returnEdge;
            }
            double apex=Math.max(node.y+3.5,i%7==0 ? 101+3*noise(i,30) : 78+22*noise(i,30));
            Vec3 nib=new Vec3(node.x,Math.max(node.y+.12,apex-4.5),node.z);
            written=path(rails,band,filigree,written,node,nib);
            segment(rails,band,filigree,written,nib,new Vec3(node.x,apex,node.z),true);
            if (i%2==0) {
                Vec3 flute=tangent.scale(.09+.08*noise(i,9));
                path(rails,band+1,true,ignite+.018,foot.add(flute).add(0,.57,0),knee.add(flute),
                        turn.add(flute),upper.add(flute),side.add(flute),tip.add(flute).add(0,-.9,0));
            }
        }
        return List.copyOf(rails);
    }

    private static double noise(int lane,int stream) {
        double n=Math.sin(127.1*lane+311.7*stream)*43758.5453;
        return n-Math.floor(n);
    }

    private static double path(List<Rail> rails, int band, boolean detail, double time, Vec3... points) {
        for(int i=1;i<points.length;i++) time=segment(rails,band,detail,time,points[i-1],points[i],false);
        return time;
    }

    private static double segment(List<Rail> rails,int band,boolean detail,double time,Vec3 a,Vec3 b,boolean nib) {
        time=Math.max(time, Math.max(0,a.y-1)/122);
        double end=time+Math.abs(b.y-a.y)/122+Math.hypot(b.x-a.x,b.z-a.z)/380+.0003;
        for(int quarter=0;quarter<4;quarter++) {
            rails.add(new Rail(a,b,time,end,band,detail,nib));
            a=new Vec3(-a.z,a.y,a.x);
            b=new Vec3(-b.z,b.y,b.x);
        }
        return end;
    }

    static void draw(PoseStack poses, MultiBufferSource buffers, EaSignal signal, Player actor,
                     Vec3 eye, double age, float focalLength) {
        if (!signal.summoning() || age < RUNE_START || age >= GATE_END) return;
        double optics=Math.clamp(1.43/Math.max(.1,focalLength),.78,1.25);
        float partial=(float)(age-Math.floor(age));
        Vec3 center=aperture(signal,actor,age).subtract(eye);
        int side=actor.getMainArm()==HumanoidArm.RIGHT ? 1 : -1;
        var key=keyObject(signal,actor,age);
        Vec3 inward=key.right().scale(-side);
        Vec3 root=vaultRoot(actor,partial);
        Vec3 gate=lip(signal,actor,age);
        double recall=Math.clamp((age-KEY_RETREATS)/(HILT_APPEARS-KEY_RETREATS),0,1);
        double close=smooth(recall);
        Vec3 overhead=root.lerp(gate,smooth((recall-.38)/.62)).subtract(eye);
        double height=skyHeight(root.y,cloudHeight(actor));
        double clearance=roofY(actor,partial)-eye.y-overhead.y;
        // The façades pinch into an upright spine before the last stroke runs back into the lip.
        double breadth=1-.985*smooth(recall/.82);
        double upright=1-.23*smooth(recall/.87);
        double rising=smooth((age-RUNE_START)/(RUNE_FULL-RUNE_START));
        double write=.008+.090*smooth(age/13)+.902*rising;
        double alpha=smooth(age/3)*(1-smooth((recall-.92)/.08));
        if (alpha > .001) {
            // The short wires leave the real key. Only the inscription has a body-centred frame.
            double pen=1-EaKey.retreat(age);
            if(pen>.004) approach(poses.last(),buffers.getBuffer(GOLD),
                    EaKey.writingTip(key,side<0,age).subtract(eye),overhead,inward,actor.getScale(),write,alpha*pen);
            double distance=overhead.length();
            double detailFade=1-smooth((distance-45)/27);
            boolean distant=distance>=72;
            double[] layers=new double[5];
            for (int i=0;i<layers.length;i++) layers[i]=inkRemaining(write,recall,i/4.);
            for (int pass = 0; pass < 2; pass++) {
                VertexConsumer out = buffers.getBuffer(pass == 0 ? GOLD : EaPressure.RADIANCE);
                if (pass==1) shaftLight(out,poses.last(),overhead,height,clearance,
                        inkRemaining(write,recall,.44),breadth,upright,alpha);
                for (Rail rail : RAILS) {
                    if (distant && rail.detail) continue;
                    double ink=layers[Math.min(4,rail.band)];
                    double luminosity=alpha*(rail.band<=2 ? 1 : rail.band==3 ? .77 : .53)
                            *(rail.detail ? .70*detailFade : 1);
                    if(luminosity<.004) continue;
                    double reach = Math.clamp((ink-rail.begins)/(rail.ends-rail.begins),0,1);
                    if (reach<=0) continue;
                    Vec3 a=project(rail.a,overhead,breadth,upright,height);
                    Vec3 b=project(rail.a.lerp(rail.b,reach),overhead,breadth,upright,height);
                    double roof=overhead.y+clearance-.05;
                    if(a.y>=roof && b.y>=roof) continue;
                    if(a.y>=roof) a=b.lerp(a,(roof-b.y)/(a.y-b.y));
                    if(b.y>=roof) b=a.lerp(b,(roof-a.y)/(b.y-a.y));
                    double ascent=Math.clamp(rail.a.y/96,0,1);
                    double width=(rail.band==0 ? .011+.012*Math.clamp(rail.a.y/6,0,1)
                            : rail.band<=2 ? .043 : .030)*(1+ascent*(rail.band<=2 ? 12 : 9))*(.39+.61*Math.sqrt(breadth))*optics;
                    // Clamp the angular stroke at both endpoints. A bright near-camera ribbon
                    // otherwise balloons into a solid fan across the engraved hand and socket.
                    double near=Math.min(a.length(),b.length());
                    width=Math.min(width,near*(rail.band==0 ? .0035 : .0048));
                    Vec3 span=b.subtract(a).cross(a.lerp(b,.5)).normalize().scale(width);
                    double taper=rail.nib ? 1-.96*reach : 1;
                    int metal=rail.band==0 ? 0xffda84 : rail.band==1 ? 0xff9850 : rail.band==2 ? 0xf54a42 : rail.band==4 ? 0x831435 : 0xbd2045;
                    if(pass==0) {
                        Vec3 tipWidth=span.scale(taper);
                        panel(out,poses.last(),a.subtract(span),b.subtract(tipWidth),b.add(tipWidth),a.add(span),metal,luminosity*.91);
                    } else {
                        if ((rail.band==0 && rail.a.y<12) || near<1.1) continue;
                        int bright=rail.band<=1 ? 0xffca73 : rail.band==2 ? 0xff8353 : rail.band==4 ? 0xef3869 : 0xff365b;
                        if(!distant || rail.band<=2)
                            radiance(out,poses.last(),a,b,span.scale(1.9),taper,bright,luminosity*.095);
                        radiance(out,poses.last(),a,b,span.scale(.54),taper,bright,luminosity*(rail.band<=1?.64:.78));
                        // The same pulse clock follows the writing order through every joint.
                        double pulse=recall>0 ? ink-.00001 : ((age-RUNE_START)*.061+rail.band*.157)%1;
                        if(rail.band<=3 && pulse>=rail.begins && pulse<rail.begins+(rail.ends-rail.begins)*reach) {
                            double t=(pulse-rail.begins)/(rail.ends-rail.begins);
                            Vec3 mote=a.lerp(b,t/reach), glint=span.scale(3.3);
                            radiance(out,poses.last(),mote.subtract(glint),mote.add(glint),
                                    b.subtract(a).normalize().scale(width*2.8),1,0xffe7b5,luminosity*.91);
                        }
                    }
                }
            }
        }
        double seal = seal(age);
        boolean left = actor.getMainArm() == HumanoidArm.LEFT;
        double retreat=EaKey.retreat(age);
        if(age<HILT_APPEARS) {
            var at=new EaRelic.Placement(key.grip().subtract(eye),key.axis(),key.right(),key.scale());
            double turn=EaKey.turn(age);
            EaKey.draw(poses,buffers,at,left,
                    turn,smooth(age/KEY_SEATED),smooth(age/3)*(1-retreat),retreat,.16+.70*turn+.14*close);
        }
        if (age>KEY_SEATED && age<HILT_APPEARS) {
            Vec3 tip=EaKey.writingTip(key,side<0,age).subtract(eye);
            var glow=new HandLight(poses,buffers.getBuffer(EaPressure.RADIANCE));
            double light=smooth((age-KEY_SEATED)/14)*(1-smooth((recall-.65)/.35));
            glow.star(tip.lerp(gate.subtract(eye),close),(.056+.056*close)*actor.getScale(),0xff702b,light);
            if (recall>.04) {
                double pulse=Math.sin(Math.PI*recall);
                Vec3 point=overhead.lerp(gate.subtract(eye),smooth(recall/.92));
                glow.stroke(point,gate.subtract(eye),.004,.012,0xff6524,.85*pulse);
                glow.star(point,.14*actor.getScale(),0xffb852,pulse);
            }
        }
        if (age >= HILT_APPEARS && age < GRASP) {
            var at = hanging(signal, actor, age);
            double clip=hiltClip(age);
            EaRelic.drawUnsealing(poses,buffers,LevelRenderer.getLightColor(actor.level(),BlockPos.containing(at.grip())),
                    new EaRelic.Placement(at.grip().subtract(eye),at.axis(),at.right(),at.scale()),
                    clip,EaRelic.POMMEL,0,0,0,0,left);
        }
        EaRelicHands.vaultHand(poses,buffers,actor,signal,eye,age);
        if (seal > .005) {
            Vec3 forward=openingForward(signal,actor,partial);
            Vec3 cap=center.add(forward.scale(.063*actor.getScale())).add(0,.012*actor.getScale(),0);
            socket(poses.last(),buffers.getBuffer(GOLD),cap,forward,.082*actor.getScale(),seal);
        }
        EaVaultGate.draw(poses,buffers,gate.subtract(eye),EaVaultGate.radius(age)*actor.getScale(),age);
    }

    private static double seal(double age) {
        return smooth((age-KEY_RETREATS)/(HILT_APPEARS-KEY_RETREATS))*(1-smooth((age-HILT_APPEARS)/12));
    }

    // Stop at a real engraved joint on each circuit. Outer circuits empty first.
    private static double inkRemaining(double written,double recall,double layer) {
        double start=.35-.27*layer, end=1-.27*layer;
        return written*(1-smooth((recall-start)/(end-start)));
    }

    // The gallery scatters more light along its gold spine than at its engraved outer walls.
    // Every layer uses the same rising pen, overhead root and roof limit as the strokes.
    private static void shaftLight(VertexConsumer out, PoseStack.Pose pose, Vec3 origin, double height,
                                   double clearance, double write, double breadth, double upright, double alpha) {
        double top = Math.min(103.,122.*write);
        if (top < .02) return;
        for (int lane=0;lane<9;lane++) {
            double azimuth = lane*2.399963;
            Vec3 dir = new Vec3(Math.cos(azimuth),0,Math.sin(azimuth));
            boolean core = lane<2;
            double max = top*(core ? .97 : .68+.30*noise(lane,42));
            for (int row=0;row<22;row++) {
                double y0=max*row/22., y1=max*(row+1)/22.;
                double fan=core ? .026 : .12+.117*noise(lane,43);
                Vec3 a=project(dir.scale(fan*y0).add(0,y0,0),origin,breadth,upright,height);
                Vec3 b=project(dir.scale(fan*y1).add(0,y1,0),origin,breadth,upright,height);
                double limit=origin.y+clearance-.07;
                if(a.y>=limit || b.y-a.y<.0001) break;
                if(b.y>limit) b=a.lerp(b,(limit-a.y)/(b.y-a.y));
                double near=Math.min(a.length(),b.length());
                Vec3 across=b.subtract(a).cross(a).normalize();
                double w0=(.18+y0*(core?.082:.066))*breadth, w1=(.18+y1*(core?.082:.066))*breadth;
                double visibility=smooth((near-.75)/4.)*(1-smooth((y0/max-.76)/.24));
                int rgb=core ? (y0<14?0xffae48:0xff5260) : (lane%3==0?0xfa3f70:0xd72b70);
                radiance(out,pose,a,b,across.scale(w0),w1/w0,rgb,alpha*visibility*(core?.14:.095));
            }
        }
    }

    static double hiltClip(double age) {
        return EaRelic.POMMEL+(HILT_TOP-EaRelic.POMMEL)*smooth((age-HILT_APPEARS)/(HILT_FREE-HILT_APPEARS));
    }

    // Stroke through the lip, then settle the whole free blade into the carry pose.
    static double drawn(double age) {
        return smooth((age-LIFT)/(TIP_FREE-LIFT));
    }

    static double exposed(double age) {
        return hiltClip(age)+(EaRelic.TIP+.003-HILT_TOP)*drawn(age);
    }

    static EaRelic.Placement keyInPalm(Player actor, double age) {
        float partial=(float)(age-Math.floor(age));
        Vec3 look=actor.getViewVector(partial);
        Vec3 right=Vec3.directionFromRotation(0,actor.getViewYRot(partial)+90);
        Vec3 up=right.cross(look).normalize();
        double side=actor.getMainArm()==HumanoidArm.LEFT ? -1 : 1;
        double present=smooth(age/KEY_SEATED) * (1-.36*EaKey.retreat(age));
        double scale=actor.getScale();
        Vec3 grip=actor.getEyePosition(partial).add(look.scale((.33+.29*present)*scale))
                .add(right.scale(side*(.34-.045*present)*scale)).add(up.scale((-.54+.345*present)*scale));
        Vec3 axis=UP.scale(.98).add(right.scale(-side*.095)).add(look.scale(.11)).normalize();
        return new EaRelic.Placement(grip,axis,right,.67*scale);
    }

    static Vec3 vaultRoot(Player actor,float partial) {
        return vaultRoot(actor.getPosition(partial),actor.getBbHeight(),actor.getScale());
    }

    static EaRelic.Placement keyObject(EaSignal signal,Player actor,double age) {
        var palm=keyInPalm(actor,age);
        if(age>=TURN_START+7) return palm;
        Vec3 bearing=openingForward(signal,actor,(float)(age-Math.floor(age)));
        double scale=actor.getScale(), side=actor.getMainArm()==HumanoidArm.RIGHT?1:-1;
        Vec3 at=lip(signal,actor,age).add(0,-.12*scale,0).subtract(bearing.scale(.12*scale));
        double pull=smooth((age-KEY_SEATED)/(TURN_START+7-KEY_SEATED));
        return new EaRelic.Placement(at.lerp(palm.grip(),pull),
                UP.add(bearing.cross(UP).scale(-.09*side)).lerp(palm.axis(),pull),palm.right(),palm.scale());
    }

    static Vec3 vaultRoot(Vec3 feet,double bodyHeight,double scale) {
        return feet.add(0,bodyHeight+.62*scale,0);
    }

    static Vec3 aperture(EaSignal signal, Player actor) {
        return aperture(signal,actor,actor.level().getGameTime()-signal.started());
    }

    static Vec3 aperture(Player actor,double age) {
        return aperture(EaSignal.held(actor.level(),actor.getId()),actor,age);
    }

    private static Vec3 aperture(EaSignal signal,Player actor,double age) {
        var key=keyObject(signal,actor,age);
        // The fork first writes from a tooth. Its lower joint then migrates to the
        // lip as the bit retracts and leaves the entire physical grip below it.
        Vec3 nib=EaKey.writingTip(key,actor.getMainArm()==HumanoidArm.LEFT,age);
        return nib.lerp(lip(signal,actor,age),EaKey.retreat(age));
    }

    private static Vec3 openingForward(EaSignal signal,Player player,float partial) {
        Vec3 sight=signal==null ? player.getViewVector(partial) : signal.direction();
        Vec3 horizontal=new Vec3(sight.x,0,sight.z);
        Vec3 initial=horizontal.lengthSqr()>.0001 ? horizontal.normalize()
                : Vec3.directionFromRotation(0,player.getViewYRot(partial));
        if(signal==null) return initial;
        double age=player.level().getGameTime()+partial-signal.started();
        if(age<=KEY_RETREATS) return initial;
        // Body yaw can stay turned after strafing, including in first person.
        float yaw=player.getViewYRot(partial);
        return EaStance.reachBearing(initial,yaw,player.getMainArm()==HumanoidArm.RIGHT?1:-1,
                smooth((age-KEY_RETREATS)/(HILT_APPEARS-KEY_RETREATS)));
    }

    private static Vec3 seat(EaSignal signal,Player player,double age) {
        float partial=(float)(age-Math.floor(age));
        Vec3 forward=openingForward(signal,player,partial);
        Vec3 right=forward.cross(UP);
        double side=player.getMainArm()==HumanoidArm.RIGHT ? 1 : -1;
        double scale=player.getScale();
        Vec3 feet=player.getPosition(partial);
        Vec3 anchor=signal==null ? feet : signal.origin();
        Vec3 drift=feet.subtract(anchor);
        // Small movements and head turns leave the gate hanging in space. Beyond arm's
        // reach let it travel with the caster, including the optional ascent.
        // As the hand closes, take up the slack left by walking past the hanging gate.
        // The keyed seal remains suspended until the reach begins.
        double slack=(.22-.19*smooth((age-REACH)/(GRASP-REACH)))*scale;
        if(drift.length()>slack) anchor=feet.subtract(drift.normalize().scale(slack));
        return anchor.add(0,player.getEyeHeight()+.035*scale,0).add(forward.scale(.69*scale))
                .add(right.scale(side*.29*scale));
    }

    static EaRelic.Placement hanging(EaSignal signal, Player player, double age) {
        double scale=player.getScale();
        Vec3 right=openingForward(signal,player,(float)(age-Math.floor(age))).cross(UP);
        double side=player.getMainArm()==HumanoidArm.RIGHT?1:-1;
        Vec3 axis=UP.add(right.scale(-side*.09)).normalize();
        double descend=smooth((age-HILT_APPEARS)/(HILT_FREE-HILT_APPEARS));
        double pull=drawn(age);
        Vec3 grip=seat(signal,player,age).add(axis.scale((.10-.271*descend-.128*pull)*scale))
                .add(right.scale(side*.083*scale*pull));
        return new EaRelic.Placement(grip,axis,right,scale);
    }

    static Vec3 lip(EaSignal signal,Player player,double age) {
        if(age<=LIFT) return seat(signal,player,age);
        var sword=hanging(signal,player,age);
        // The seal travels up the physical spindle. At every intermediate frame the
        // exposed end lies just inside its lower hemisphere, in both render passes.
        return sword.along(.171-.022*drawn(age)+(EaRelic.TIP+.003-HILT_TOP)*drawn(age));
    }

    private static void approach(PoseStack.Pose pose,VertexConsumer out,Vec3 nib,Vec3 overhead,
                                 Vec3 inward,double scale,double write,double alpha) {
        Vec3 across=inward.scale(scale);
        Vec3 up=UP.scale(scale);
        Vec3 heel=nib.add(up.scale(.027)).add(across.scale(.017));
        Vec3 stem=heel.add(up.scale(.064));
        Vec3 notch=stem.add(across.scale(.028)).add(up.scale(.031));
        Vec3 neck=notch.add(up.scale(.070));
        Vec3 high=new Vec3(neck.x,Math.max(neck.y+.09*scale,overhead.y-.08*scale),neck.z);
        Vec3[] spine={nib,heel,stem,notch,neck,high,overhead};
        writeStroke(pose,out,spine,write*12,scale*.00245,0xffd48c,alpha*.88);
        // Each tooth feeds its own branch. These are short leads on the actual key,
        // not a second copy of the overhead gallery in the camera's view.
        for (int i=0;i<6;i++) {
            double sign=(i&1)==0 ? -1 : 1;
            int tier=i/2;
            double spread=(.026+.032*tier)*sign*Math.sqrt(alpha);
            Vec3 tap=nib.add(up.scale(.014+.016*tier));
            Vec3 joint=tap.add(across.scale(spread));
            Vec3 elbow=joint.add(up.scale(.058+.071*tier+.037*(i&1)));
            Vec3 post=elbow.add(across.scale(-spread*.34));
            Vec3 end=post.add(up.scale(.21+.07*tier));
            Vec3[] lead={nib,tap,joint,elbow,post,end,high};
            double etched=write*(16-2*tier)-.25*i;
            writeStroke(pose,out,lead,etched,.0022*scale,tier==0?0xff8a48:0xf12854,alpha);
            if (etched>4) {
                double f=(write*4+i*.618)%1;
                Vec3 glint=post.lerp(end,f);
                writeStroke(pose,out,new Vec3[]{glint,glint.add(up.scale(.029))},1,.003*scale,0xffefb7,alpha);
            }
        }
        // A small open barb catches the second colour; its tip dies in the sky.
        Vec3 spur=stem.add(up.scale(.031)).add(across.scale(-.014));
        Vec3[] barb={stem,spur,spur.add(up.scale(.046))};
        writeStroke(pose,out,barb,write*12-2.2,scale*.00140,0xef8165,alpha*.84);
    }

    private static void writeStroke(PoseStack.Pose pose,VertexConsumer out,Vec3[] points,double reach,
                                    double width,int color,double alpha) {
        for(int i=1;i<points.length && reach>i-1;i++) {
            Vec3 a=points[i-1], b=a.lerp(points[i],Math.min(1,reach-i+1));
            double w=Math.min(width,.0034*Math.min(a.length(),b.length()));
            Vec3 span=b.subtract(a).cross(a.lerp(b,.5)).normalize().scale(w);
            double end=i==points.length-1 ? .10 : Math.min(1,(reach-i+1)*1.8);
            Vec3 tail=span.scale(i==1 ? .43 : 1);
            Vec3 tip=span.scale(end);
            panel(out,pose,a.subtract(tail),b.subtract(tip),b.add(tip),a.add(tail),color,alpha);
        }
    }

    private static void socket(PoseStack.Pose pose,VertexConsumer out,Vec3 center,Vec3 forward,
                               double radius,double strength) {
        Vec3 across=forward.cross(UP);
        Vec3 depth=forward.scale(.91).add(0,.36,0);
        for(int arc=0;arc<2;arc++) {
            for(int i=0;i<9;i++) {
                double start=arc*Math.PI+.18+i*.248, end=start+.248;
                Vec3 a=across.scale(Math.cos(start)).add(depth.scale(Math.sin(start)));
                Vec3 b=across.scale(Math.cos(end)).add(depth.scale(Math.sin(end)));
                double r=radius*(.65+.35*strength);
                panel(out,pose,center.add(a.scale(r*.84)),center.add(a.scale(r)),
                        center.add(b.scale(r)),center.add(b.scale(r*.84)),arc==0 ? 0xe8ab58 : 0xa25b36,strength*.92);
            }
        }
    }

    private static void radiance(VertexConsumer out, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 width, double taper, int color, double alpha) {
        for (int sign = -1; sign <= 1; sign += 2) {
            light(out,pose,a,color,alpha); light(out,pose,b,color,alpha);
            light(out,pose,b.add(width.scale(sign*taper)),color,0); light(out,pose,a.add(width.scale(sign)),color,0);
        }
    }

    private static void light(VertexConsumer out, PoseStack.Pose pose, Vec3 p, int color, double alpha) {
        out.addVertex(pose.pose(),(float)p.x,(float)p.y,(float)p.z).setColor(color | (int)(255 * Math.clamp(alpha,0,1)) << 24);
    }

    private static void panel(VertexConsumer out, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, double alpha) {
        int rgba = color | (int)(Math.clamp(alpha,0,1) * 255) << 24;
        vertex(out, pose, a, rgba); vertex(out, pose, b, rgba);
        vertex(out, pose, c, rgba); vertex(out, pose, d, rgba);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 p, int rgba) {
        out.addVertex(pose.pose(), (float)p.x, (float)p.y, (float)p.z).setColor(rgba).setUv(.5f,.5f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
    }

    private static double cloudHeight(Player actor) {
        return actor.level() instanceof ClientLevel level ? level.effects().getCloudHeight() : Double.NaN;
    }

    // A cloudless dimension or a caster already above the clouds still has an entire vault.
    static double skyHeight(double rootY,double cloudY) {
        return Double.isFinite(cloudY) ? Math.clamp(cloudY+92-rootY,152,350) : 152;
    }

    static AABB bounds(Player actor,float partial) {
        Vec3 root=vaultRoot(actor,partial);
        // The outermost gallery is within 31 blocks; allow for emissive stroke width.
        return new AABB(root.x-34,actor.getPosition(partial).y-1,root.z-34,
                root.x+34,root.y+skyHeight(root.y,cloudHeight(actor))+2,root.z+34);
    }

    private static int roofY(Player actor,float partial) {
        if (!(actor.level() instanceof ClientLevel level)) return Integer.MAX_VALUE;
        Vec3 feet=actor.getPosition(partial);
        BlockPos head=BlockPos.containing(feet.x,feet.y+actor.getBbHeight(),feet.z);
        long tick=level.getGameTime();
        Roof last=ROOFS.get(actor);
        if(last!=null && last.level.get()==level && last.head.equals(head) && tick>=last.tick && tick-last.tick<5) return last.y;
        int roof=Integer.MAX_VALUE;
        if (level.hasChunkAt(head) && !level.canSeeSky(head)) {
            BlockPos.MutableBlockPos pos=head.mutable();
            int top=Math.min(head.getY()+352,level.getMaxBuildHeight());
            for(int y=Math.max(head.getY(),level.getMinBuildHeight());y<top;y++) {
                pos.setY(y);
                if(level.getBlockState(pos).isSolidRender(level,pos)) { roof=y; break; }
            }
        }
        ROOFS.put(actor,new Roof(new WeakReference<>(level),head,tick,roof));
        return roof;
    }

    private static Vec3 project(Vec3 p,Vec3 overhead,double breadth,double upright,double height) {
        double upper=Math.max(0,(p.y-8)/96);
        double y=p.y+(height-104)*upper*(.42+.58*upper);
        return overhead.add(p.x*breadth,y*upright,p.z*breadth);
    }

    private static double smooth(double t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
