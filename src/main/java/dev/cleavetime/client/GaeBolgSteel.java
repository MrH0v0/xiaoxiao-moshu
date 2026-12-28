package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.gaebolg.GaeBolgSignal;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static dev.cleavetime.client.GaeBolgStance.Frame;
import static dev.cleavetime.client.GaeBolgStance.ramp;

/** A narrow red lance with recurved shoulders and a fluted spine. All dimensions in blocks. */
final class GaeBolgSteel {
    static final double TIP=2.22, BUTT=-1.10;
    private static final int BLACK=0x37091d, WINE=0x870821, RED=0xdb092d, HOT=0xff3949;
    private static final int PALE=0xffe1c0, EDGE=0xff8476;
    private static final Vec3 UP=new Vec3(0,1,0);
    private GaeBolgSteel() {}

    record Axis(Vec3 wrist,Vec3 aim,Vec3 blade,Vec3 normal,double size,double heat,double slip) {
        Vec3 at(double z,double x,double y) {
            return wrist.add(aim.scale((z+slip)*size)).add(blade.scale(x*size)).add(normal.scale(y*size));
        }
        Vec3 tip() { return at(TIP,0,0); }
    }
    static Axis axis(Vec3 wrist,Vec3 aim,Vec3 up,double twist,Frame f,double units) {
        aim=aim.normalize();
        Vec3 side=aim.cross(up).normalize();
        if (side.lengthSqr()<.5) side=aim.cross(new Vec3(1,0,0)).normalize();
        Vec3 edge=side.cross(aim).scale(Math.cos(twist)).add(side.scale(Math.sin(twist)));
        return new Axis(wrist,aim,edge,aim.cross(edge),f.extent()*units,f.flame(),0);
    }

    static Axis held(LivingEntity actor,PlayerModel<?> model,Frame f,float partial) {
        var hand=actor.getMainArm();
        int s=hand==HumanoidArm.RIGHT?1:-1;
        Vec3 wrist=SwordCarry.wrist(model,hand);
        if(f.receiving()) {
            double check=f.brake();
            Vec3 dir=new Vec3(-s*(.104+.063*check),.057-.11*check,-1)
                    .yRot(model.body.yRot).normalize();
            double floor=Math.max(.02,1.501-wrist.y-(actor.isCrouching()?.134:0)-.134)/Math.max(.01,f.extent());
            dir=GaeBolgClearance.steer(model,wrist,dir,f.extent(),floor,s);
            return axis(wrist,dir,new Vec3(0,-1,0),s*(-.84+.68*check),f,1);
        }
        if (f.throwing()) {
            Vec3 origin=null,forward=null;
            if (actor instanceof Player p && f.result()==GaeBolgSignal.Result.HURL && f.ms()>34 && f.ms()<GaeBolgStance.LET_GO) {
                var signal=GaeBolgSignal.of(p);
                if(signal!=null) {
                    float yaw=Mth.rotLerp(partial,actor.yBodyRotO,actor.yBodyRot);
                    Vec3 feet=actor.getPosition(partial).add(0,actor.isCrouching()?-.125*actor.getScale():0,0);
                    origin=EaStance.modelPoint(signal.grip().subtract(feet),yaw,actor.getScale());
                    forward=EaStance.modelPoint(signal.point().subtract(feet),yaw,actor.getScale()).subtract(origin).normalize();
                }
            }
            double floor=3;
            if(actor.onGround() && !actor.isPassenger() && !actor.isSwimming() && !actor.isFallFlying())
                floor=Math.max(.01,1.501-wrist.y-(actor.isCrouching()?.134:0)-.153)/Math.max(.01,f.extent());
            return overhand(model,f,s,wrist,origin,forward,actor.getScale(),floor);
        }
        double d=f.reach(),pivot=f.ribs(),kick=f.recoil();
        double turn=f.flourish(),low=f.compression(),pull=f.extract();
        double pitch=.07-.98*turn+.121*low-.36*d-.018*f.brake()-.40*kick-.39*pull;
        double horizontal=s*(.085-.092*f.load()+.13*d-.09*kick);
        Vec3 aim=new Vec3(horizontal,pitch,-1).normalize().xRot(-model.head.xRot).yRot((float)(model.head.yRot*f.weight()));
        // Lock the blade to the original verdict, not to the victim's current position or the head's recoil.
        // Let the haft slide within the palm wrap, keeping its length and the wrist contact unchanged.
        double lock=GaeBolgStance.ramp(f.ms(),319,424)*(1-GaeBolgStance.ramp(f.ms(),664,811));
        double slip=-.185*f.load()*(1-d)*(1-f.release());
        if (lock>0 && actor instanceof Player p && f.result()==GaeBolgSignal.Result.HIT) {
            var signal=GaeBolgSignal.of(p);
            if (signal!=null) {
                float yaw=Mth.rotLerp(partial,actor.yBodyRotO,actor.yBodyRot);
                var feet=actor.getPosition(partial).add(0,actor.isCrouching()?-actor.getScale()/8.:0,0);
                Vec3 delta=EaStance.modelPoint(signal.point().subtract(feet),yaw,actor.getScale()).subtract(wrist);
                Vec3 dir=delta.normalize();
                lock*=GaeBolgStance.ramp(dir.dot(aim),.43,.83)*GaeBolgStance.ramp(-delta.z,.12,.52);
                aim=aim.lerp(dir,lock).normalize();
                slip+=lock*(Math.clamp(delta.length()/Math.max(.1,f.extent())-TIP,-.34,.32)-slip);
            }
        }
        if(actor.onGround() && !actor.isPassenger() && !actor.isSwimming() && !actor.isFallFlying()) {
            // A low guard follows the gaze only as far as the floor allows. Keep the same wrist,
            // shaft length and compass bearing when either ferrule runs out of room.
            double depth=1.501-wrist.y-(actor.isCrouching()?.134:0);
            double span=Math.max(.01,depth-.185)/Math.max(.01,f.extent());
            double y=Math.clamp(aim.y,span/(BUTT+slip),span/(TIP+slip));
            if(y!=aim.y) {
                double k=Math.sqrt((1-y*y)/Math.max(1e-9,aim.horizontalDistanceSqr()));
                aim=new Vec3(aim.x*k,y,aim.z*k);
            }
        }
        Axis a=axis(wrist,aim,new Vec3(0,-1,0),s*(-.56-.64*turn+.44*low+.23*pivot+.41*kick+.81*pull),f,1);
        return new Axis(wrist,aim,a.blade,a.normal,a.size,a.heat,slip);
    }

    static Axis overhand(PlayerModel<?> model,Frame f,int s,Vec3 wrist,Vec3 origin,Vec3 forward,double scale,double floor) {
        double ready=f.load(),snap=f.snap(),rise=f.hoist();
        // When the reticle is above the head or below the feet, forcing the
        // full-length point onto it here would reverse the shaft through the player.
        double steep=ramp(Math.abs(model.head.xRot),.24,model.head.xRot<0?.85:1.1);
        // Keep the forward end outside the running shoulder. The haft sweeps a shallow
        // arc around the head before being aligned with the authoritative release ray.
        double lag=f.shoulder()*(1-snap);
        double bank=.21-.103*ready+.145*Math.sin(Math.PI*rise)+.103*rise+.095*f.brace()-.11*lag;
        double curl=ramp(-model.head.xRot,.14,.67)*ramp(f.ms(),77,127);
        // Let the point fall out of the face silhouette as the elbow rises. The
        // leading edge is broadside when braced, then rolls back into the throw.
        double dip=.036+.067*ready-.052*f.drawBack()-.29*Math.sin(Math.PI*rise)
                +(.059*rise-.048)*rise+.025*f.brace()+.067*f.strain()-.16*lag;
        Vec3 dir=new Vec3(s*(.34*curl-bank*(1-.85*steep)),dip,-1)
                .xRot(-Math.clamp(model.head.xRot,-.94f,.85f)).yRot((float)(model.head.yRot*f.weight()));
        Vec3 delta=null;
        if(forward!=null && forward.lengthSqr()>.5) {
            double depth=GaeBolgJavelin.distance(GaeBolgSignal.Result.HURL,true,
                    f.ms()-GaeBolgStance.LET_GO,GaeBolgSignal.SPEED);
            delta=origin.add(forward.scale(depth/(.9375*scale))).subtract(wrist);
            // Turn the point in as the shoulder starts forwards. Leaving all
            // lateral travel to the snap makes it recoil in a side view.
            double align=.89*ramp(f.ms(),34,95)+.11*snap;
            dir=dir.lerp(delta.normalize(),align*(1-steep));
        }
        dir=dir.normalize();
        double dy=Math.clamp(dir.y,floor/BUTT,floor/TIP);
        if(dy!=dir.y) {
            double k=Math.sqrt((1-dy*dy)/Math.max(1e-9,dir.horizontalDistanceSqr()));
            dir=new Vec3(dir.x*k,dy,dir.z*k);
        }
        dir=GaeBolgClearance.steer(model,wrist,dir,f.extent(),floor,s);
        Axis a=axis(wrist,dir,new Vec3(0,-1,0),s*(-.77+.48*ready-1.45*rise+1.16*rise*rise+.68*snap),f,1);
        if(delta==null || dir.dot(forward)<.65 || a.size<.01)return a;
        // Let the grip roll along the wrap. Aim and depth are independent:
        // aligning the shaft alone can still put its point past the launch.
        double shift=delta.dot(forward)/(dir.dot(forward)*a.size)-TIP;
        double slip=Math.clamp(shift,-.294,.16)*ramp(f.ms(),85,114)*(1-steep);
        if(dir.y<0)slip=Math.max(slip,floor/dir.y-BUTT);
        if(dir.y>0)slip=Math.min(slip,floor/dir.y-TIP);
        return new Axis(wrist,a.aim,a.blade,a.normal,a.size,a.heat,slip);
    }

    static boolean body(LivingEntity actor,PlayerModel<?> model,PoseStack pose,MultiBufferSource out,float partial) {
        var f=GaeBolgEffects.pose(actor,partial);
        if (f==null) return false;
        Axis weapon=held(actor,model,f,partial);
        if(f.receiving() || !f.throwing() && f.ms()>=0 && f.ms()<=280) {
            float yaw=Mth.rotLerp(partial,actor.yBodyRotO,actor.yBodyRot);
            var palm=EaStance.feetOffset(weapon.wrist(),yaw,actor.getScale());
            GaeBolgEffects.chamber(actor,actor.getPosition(partial).add(palm)
                    .add(0,f.receiving() && actor.isCrouching()?-.125*actor.getScale():0,0));
        }
        draw(pose,out,weapon,f);
        if(f.throwing() && weapon.size>.25 && f.wind()>.01) temper(pose,out,weapon,f);
        return true;
    }

    // A blade-local ridge for observers. Its light converges at the point even
    // from the side, where a flat glint on a hand-facing plane can disappear.
    private static void temper(PoseStack pose,MultiBufferSource out,Axis a,Frame f) {
        var ink=out.getBuffer(RenderType.lightning());
        var matrix=pose.last().pose();
        double t=f.age()+Math.max(0,f.ms())/50.;
        double pulse=.5+.5*Math.sin(t*.354);
        double burn=f.wind()*(.43+.39*f.stored()+.24*pulse+.49*f.reach());
        double width=.054+.13*burn;
        Vec3 point=a.tip();
        Vec3 root=a.at(1.12-.37*pulse,0,0);
        Vec3 nose=a.at(TIP+.06+.04*burn,0,0);
        for(int i=0;i<6;i++) {
            double angle=i*Math.PI/3+.22*Math.sin(t*.27);
            double dx=Math.cos(angle),dy=Math.sin(angle);
            Vec3 wing=a.at(2.09,width*dx,width*dy);
            Vec3 edge=a.at(2.161,.033*dx,.033*dy);
            ember(ink,matrix,point,0xff551e,93*burn);
            ember(ink,matrix,nose,HOT,0);
            ember(ink,matrix,wing,RED,0);
            ember(ink,matrix,root,RED,0);
            ember(ink,matrix,point,0xffefbc,152*burn);
            ember(ink,matrix,nose,PALE,0);
            ember(ink,matrix,edge,0xff6826,31*burn);
            ember(ink,matrix,a.at(1.75,.042*dx,.042*dy),RED,0);
        }
    }

    private static void ember(VertexConsumer out,Matrix4f mat,Vec3 p,int color,double strength) {
        out.addVertex(mat,(float)p.x,(float)p.y,(float)p.z).setColor(color|SwordLight.alpha(strength)<<24);
    }

    // The heel starts the surge. The fist is last, then the point bends below the sightline at arrest.
    static Axis view(Frame f,int sign,double squeeze) {
        double r=f.load(),b=f.ribs(),d=f.drive(),k=f.recoil(),w=f.weight();
        if(f.receiving()) {
            double check=f.brake(), dip=1-w;
            Vec3 wrist=new Vec3(sign*(.476+.044*check),-.221-.102*check-.53*dip,-.92+.143*check+.179*dip);
            return axis(wrist,new Vec3(-.088*sign,-.055+.113*check-.31*dip,-1),UP,
                    sign*(-.62+.86*check),f,.87);
        }
        if(f.throwing()) {
            double rise=f.hoist(),roll=Math.sin(Math.PI*rise),late=f.brace();
            double drop=ramp(f.ms(),GaeBolgStance.LET_GO,288)*(1-ramp(f.ms(),355,609));
            double low=f.lowered(),breath=f.strain(),swing=f.drawBack();
            double wind=r*(1-f.release());
            // An actual transfer from below the elbow to above the shoulder. The glint remains
            // outside the reticle until release. In the follow-through the fist passes under it.
            double lag=f.shoulder()*(1-f.snap());
            Vec3 palm=new Vec3(sign*(.424+.055*wind+.044*roll+.05*swing+.027*late-.102*d-.078*drop+.013*breath),
                    -.427+.122*wind+.08*swing+.46*rise*wind+.086*roll+.032*late-.166*d-.55*drop-.36*f.release()+.03*breath+.069*lag,
                    -.91+.032*wind+.076*swing+.051*late+.07*lag-.228*d+.17*drop+.04*roll+squeeze);
            // The point turns in after the fist. Reserve the centre of the
            // hand pass for the reticle even at the very end of the snap.
            return axis(palm,new Vec3(-sign*(.074-.045*low-.043*roll+.009*f.snap()),
                            .067-.118*low+.069*swing-.14*rise+.14*roll+.023*late-.038*breath+.067*lag-.022*f.snap(),-1),UP,
                    sign*(-.34-1.32*rise+1.44*f.snap()),f,.92);
        }
        // In the hand pass the shoulder pivot is outside the view. Fold its last travel into
        // the forearm before the world blade reaches its stop. Do not accelerate a feint.
        double commit=f.result()==GaeBolgSignal.Result.HIT
                ?GaeBolgStance.ramp(f.ms(),381,403)*(1-GaeBolgStance.ramp(f.ms(),440,540)):0;
        d+=.976*(1-d)*commit;
        double x=.385+.115*r-.079*b-.054*d+.06*k-.093*f.flourish();
        double y=-.39+.115*w-.101*r+.065*b+.040*d-.014*f.brake()+.111*k+.124*f.flourish();
        double z=-.78+.193*r-.205*b-.30*d-.035*f.brake()+.088*k-.19*f.extract();
        double coil=r*(1-GaeBolgStance.ramp(f.ms(),305,427))*(1-k)*(1-f.release())*(1-commit);
        // Keep the hand on the lower outer edge while the rear shoulder is loaded.
        // The point stays low and close for the entire reverse stroke, not merely off-axis.
        var wrist=new Vec3(sign*(x+.104*coil),y+.054*coil+.58*squeeze-.28*f.release(),z-.032*coil+squeeze);
        // The point stays outside the sightline until the shoulder commits. Leave room
        // between the rising spines and the iron even through a narrow hand FOV.
        double outside=(1-d)*(1-k)*(1-f.release());
        var aim=new Vec3(sign*(-.155-.038*r+.004*d+.17*k+(.161+.126*f.flourish())*outside),
                .16-.234*r+.167*b+.050*d+.006*f.brake()+.32*k-.24*f.release()+.36*f.flourish()
                        +.23*f.extract()-.105*outside*r,-1);
        // Hold the complete cutting edge below the target. Pointing straight down
        // here hid everything but a short red handle at the normal hand FOV.
        aim=aim.normalize().lerp(new Vec3(-.075*sign,-.208,-.976).normalize(),coil);
        return axis(wrist,aim,UP,sign*(-.53+.58*b+.21*d+.45*k),f,.87);
    }

    static void first(AbstractClientPlayer p,PoseStack pose,MultiBufferSource out,int light,Frame f,int s,double squeeze) {
        var steel=view(f,s,squeeze);
        HumanoidArm hand=p.getMainArm();
        int packed=SwordRelic.lit(light,.42+.47*steel.heat);
        var shoulder=f.throwing()?new Vec3(s*(.61+.14*f.hoist()),-.79-.16*f.hips()+.19*f.hoist(),-.114)
                :new Vec3(s*(.54-.105*f.ribs()),-.66-.19*f.hips(),-.06-.11*f.ribs());
        if(f.receiving())shoulder=new Vec3(.56*s,-.68,-.084);
        if (p.getOffhandItem().isEmpty()) {
            var free=new Vec3(-s*(.46+.19*f.ribs()-.15*f.load()),-.75+f.weight()*(.45-.36*f.ribs()),-.47-.48*f.weight()+.56*f.ribs());
            if(f.throwing()) {
                double open=f.weight()*(1-f.ribs());
                free=new Vec3(-s*(.43-.19*open+.11*f.hoist()+.29*f.ribs()),-.73+(.42+.051*f.hoist()-.077*f.brace())*open-.15*f.ribs(),
                        -.56-(.45-.16*f.hoist())*open+.18*f.ribs());
            }
            if(f.receiving()) free=new Vec3(-s*(.41+.083*f.brake()),-.62+.15*f.weight(),-.62+.19*f.brake());
            var other=new Vec3(-s*.56,-.72,-.04);
            SwordArms.drawArm(pose,out,packed,p,hand.getOpposite(),other,free,.87f,(float)Math.clamp(other.distanceTo(free)/.55,.8,1.64));
        }
        SwordArms.drawArm(pose,out,packed,p,hand,shoulder,steel.wrist,f.throwing()?.92f:1,(float)Math.clamp(shoulder.distanceTo(steel.wrist)/.55,1,2.1));
        draw(pose,out,steel,f);
    }

    static void draw(PoseStack pose,MultiBufferSource out,Axis a,Frame f) {
        if(a.size<.01) return;
        var type=RenderType.entityCutoutNoCull(CleaveTime.id("textures/effect/projection_cell.png"));
        var metal=new Forge(a,pose.last().pose(),out.getBuffer(type),null);
        carve(a,metal);
        if(!f.throwing() && f.ms()<123) {
            double w=ramp(f.age(),3,9)*(1-ramp(f.ms(),1,121));
            if(w>.02)metal.fan(f.age()+Math.max(0,f.ms())/50.,w);
        }
        if (a.heat<.02) return;
        var light=new HandLight(pose,out);
        for (int s:new int[]{-1,1}) {
            light.stroke(a.at(1.66,0,.033*s),a.at(2.16,0,.006*s),.010,.001,0xff1037,.75*a.heat);
            light.stroke(a.at(1.39,.101*s,0),a.at(1.66,.085*s,0),.006,.014,0xff1637,.59*a.heat);
            light.stroke(a.at(.41,.030*s,0),a.at(1.28,.031*s,0),.006,.002,0xff1036,.47*a.heat);
        }
        light.star(a.tip(),.029+.035*a.heat,PALE,.86*a.heat);
        if (!f.throwing() || f.receiving()) {
            ignite(pose,out,light,a,f);
            return;
        }
        double time=f.age()+Math.max(0,f.ms())/50.;
        double wind=f.wind(),surge=f.reach();
        // An oblique, travelling specular edge. The broad wind is emitted by the world pass.
        for (int i=0;i<3;i++) {
            double cycle=time*(.046+.007*i)+i*.31;
            double u=cycle-Math.floor(cycle),z=.19+1.81*u;
            double fade=wind*4*u*(1-u),angle=4.75*i+.8*u;
            double dx=Math.cos(angle),dy=Math.sin(angle);
            double r=.051+.06*wind+.04*Math.sin(time*.5+i);
            var center=a.at(z,dx*r,dy*r);
            light.stroke(a.at(z-.48,r*dx*1.34,r*dy*1.34),center,.001,.008*wind,0xff2141,.65*fade);
            light.stroke(center,a.at(z+.14,0,0),.008*wind,0,0xff841a,.76*fade);
        }
        // Let one pale cutting reflection travel past each dark raised barb. The
        // shaft stays readable even halfway through a sustained full-power draw.
        double stored=f.stored();
        double flood=wind*(.46+.54*stored)+.27*f.drawBack();
        for(int i=0;i<2;i++) {
            double t=time*.082+i*.454;
            double u=t-Math.floor(t);
            double z=-.91+2.92*u;
            double angle=.89+3.05*i+u*3.4;
            double x=Math.cos(angle),y=Math.sin(angle);
            double r=.041+.012*Math.sin(time*.44+i);
            var bright=a.at(z,x*r,y*r);
            double spec=flood*4*u*(1-u);
            light.stroke(a.at(z-.22,x*.034,y*.034),bright,.001,.009,0xff2642,.81*spec);
            light.stroke(bright,a.at(z+.091,x*r,y*r),.009,.001,0xff9357,.72*spec);
        }
        double flash=wind*(.58+.24*Math.sin(.31*time)+.84*surge)+.37*f.drawBack();
        var flute=a.at(1.66,.05,.03);
        light.stroke(a.at(.24,.021,.023),flute,.0004,.014,0xe40019,.47*flash);
        light.stroke(flute,a.at(2.16,.008,.008),.016,.001,0xff431c,.48*flash);
        light.star(a.tip(),(.19*wind+.21*flash)*(a.size<.94?.36:1),0xff0c24,.75*flash);
        light.star(flute,.089*wind+.11*flash,0xff4527,.61*wind);
        light.star(a.at(.285,.021,.037),.116*flood+.042*flash,0xff1109,.54*flood);
    }

    // An inward gust uncovers a narrow bright ridge. The flame grows back along
    // the steel, never towards the enemy. It collapses before the reverse scar.
    private static void ignite(PoseStack pose,MultiBufferSource out,HandLight light,Axis a,Frame f) {
        double time=f.age()+Math.max(0,f.ms())/50.;
        double pulse=1-ramp(Math.abs(time-12.04),.24,1.61);
        double strength=ramp(time,1.36,4.18)*(.66+.22*f.load()+.34*pulse)*(1-ramp(f.ms(),0,104));
        if(f.receiving())strength=.84*ramp(f.ms(),331,393)*(1-ramp(f.ms(),432,623));
        else if(f.result()==GaeBolgSignal.Result.HIT)strength+=.69*ramp(f.ms(),273,351)*(1-ramp(f.ms(),438,584));
        if(strength<.01 || a.size<.18)return;
        var ink=out.getBuffer(RenderType.lightning());
        var mat=pose.last().pose();
        double wave=.84+.12*Math.sin(1.297*time)+.08*Math.sin(2.14*time);
        var point=a.at(TIP-.035,0,0);
        for(int i=0;i<5;i++) {
            double angle=1.257*i+.31*time+.16*Math.sin(3*i+time*.69);
            double z=1.74-.205*Math.sin(.89*time+2.45*i);
            double r=strength*(.146+.052*Math.sin(3.11*i+1.29*time));
            var lip=a.at(z,Math.cos(angle)*r,Math.sin(angle)*r);
            var heart=a.at(z-.065,.041*Math.cos(angle),.041*Math.sin(angle));
            var high=a.at(z-.27,r*1.44*Math.cos(angle+.68),r*1.44*Math.sin(angle+.68));
            var end=a.at(z-.65-.23*Math.cos(i+time*1.21),r*.64*Math.cos(angle+.94),r*.64*Math.sin(angle+.94));
            // The facets have distinct inner and outer falloff. They rotate
            // with the blade in both passes, including a left-handed draw.
            ember(ink,mat,point,0xff8d68,155*strength);
            ember(ink,mat,lip,0xff0723,135*strength);
            ember(ink,mat,high,RED,0);
            ember(ink,mat,end,RED,0);
            ember(ink,mat,point,0xff8581,99*strength);
            ember(ink,mat,heart,HOT,160*strength);
            ember(ink,mat,end,0xb10527,12*strength);
            ember(ink,mat,lip,0xff082f,91*strength);
            light.stroke(heart,lip,.009*strength,.001,HOT,.72*strength);
            light.stroke(lip,high,.007*strength,0,RED,.54*strength);
        }
        double u=ramp(time,2.85,4.41);
        for(int side=-1;side<=1;side+=2) {
            double hot=wave*strength;
            var root=a.at(.26,.024*side,.018*side);
            var neck=a.at(1.343,.043*side,.016*side);
            var ridge=a.at(1.614,.027*side,.045*side);
            light.stroke(root,neck,.009*hot,.017*hot,RED,.63*hot);
            light.stroke(neck,ridge,.013*hot,.022*hot,0xff163d,.78*hot);
            light.stroke(ridge,ridge.lerp(point,u),.021*hot,.005,HOT,.78*hot);
        }
        light.star(point,.202*strength*wave,0xff1d2a,.72*strength);
        light.star(a.at(.38,.03,.02),.075*strength,pulse>.73?PALE:RED,.63*strength);
    }

    // The very same geometry leaves the fist. World effects already own a solid batch.
    static void flying(RitualMesh mesh,Axis a) { carve(a,new Forge(a,null,null,mesh)); }

    private static void carve(Axis a,Forge g) {
        // The color runs uninterrupted from the counterpoint through the wrap to the cutting edge.
        g.tube(BUTT,-.918,.001,.040,BLACK,RED);
        g.tube(-.918,-.868,.040,.030,WINE,HOT);
        g.tube(-.868,1.42,.029,.034,0x750a23,0xf51135);
        g.tube(-.316,.303,.033,.033,0x600c20,RED);
        for (int i=-5;i<=5;i++) g.wrap(i*.055,.034,0x580b23,0xbc0e29);
        for(double z:new double[]{-.899,-.34,.306,1.256}) {
            g.tube(z,z+.013,.034,.040,BLACK,RED);
            g.tube(z+.013,z+.024,.040,.034,WINE,EDGE);
        }
        for (int i=0;i<3;i++) {
            double angle=i*Math.PI*2/3;
            g.inlay(angle,.346,1.276,.033,.035,WINE,HOT);
            g.inlay(angle,-.846,-.359,.031,.033,WINE,RED);
        }
        for (int i=0;i<6;i++) g.briar(.33+.157*i,.17+2.43*i,.239);
        for (int i=0;i<3;i++) g.briar(-.875+.157*i,1.77+2.43*i,.229);
        g.tube(1.276,1.413,.035,.054,BLACK,RED);
        g.leaf(1.365,1.643,1.918,TIP,.043,.093,.055,.001);
        // The neck is relieved on both sides. Its swept cuts sit inside the silhouette of
        // a single point. Separate fullers catch the light even with the bloom disabled.
        for(int s:new int[]{-1,1}) {
            g.tine(1.795,.056,1.607,.103,1.317,.113,.022,s);
            g.tine(1.522,.042,1.417,.067,1.232,.063,.012,s);
            g.tine(-.933,.017,-.899,.044,-.778,.036,.008,s);
            for (int face:new int[]{-1,1}) {
                var collar=a.at(1.309,s*.017,face*.034);
                var ridge=a.at(1.53,s*.038,face*.041);
                var seam=a.at(1.58,s*.016,face*.045);
                var point=a.at(1.812,s*.012,face*.035);
                g.q(collar,ridge,point,seam,BLACK);
                g.q(collar,ridge,point,ridge.lerp(seam,.41),s==face?HOT:RED);
                g.cut(1.662,.094,s,face);
                g.cut(1.766,.062,s,face);
            }
        }
    }

    private record Forge(Axis a,Matrix4f mat,VertexConsumer out,RitualMesh mesh) {
        void v(Vec3 p,int rgb) {
            out.addVertex(mat,(float)p.x,(float)p.y,(float)p.z).setColor(0xff000000|rgb)
                    .setUv(.25f,.25f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(0,1,0);
        }
        void q(Vec3 p,Vec3 b,Vec3 c,Vec3 d,int rgb) {
            if (mesh!=null) mesh.quad(p,b,c,d,rgb,255);
            else { v(p,rgb);v(b,rgb);v(c,rgb);v(d,rgb); }
        }
        Vec3 polar(double z,double radius,double angle) {
            return a.at(z,radius*Math.cos(angle),radius*Math.sin(angle));
        }
        void tube(double start,double end,double r0,double r1,int dark,int hot) {
            for(int i=0;i<8;i++) {
                double l=i*Math.PI/4,r=l+Math.PI/4;
                double f=.44+.4*Math.cos(l+.5)+.15*Math.sin(3*l);
                q(polar(start,r0,l),polar(start,r0,r),polar(end,r1,r),polar(end,r1,l),ProjectedRelic.blend(dark,hot,f));
            }
        }
        // Two detached slivers curl inwards from the hot edge. Dark undersides
        // hold the silhouette on sunlit stone, where additive flame washes out.
        void fan(double t,double weight) {
            for(int i=0;i<3;i++) {
                double roll=2.094*i+.23*t;
                double peak=.66+.28*Math.sin(1.09*t+4*i)+.17*Math.sin(.73*t+2*i);
                double radius=weight*(.134+.12*peak);
                Vec3 start=polar(2.07,.022,roll);
                Vec3 ridge=polar(1.77,radius*.75,roll+.49);
                Vec3 crest=polar(1.49-.18*peak,radius,roll+.22);
                Vec3 tail=polar(1.16-.36*peak,radius*.78,roll+.94);
                Vec3 rib=polar(1.71,radius*.46,roll+.39);
                Vec3 slip=polar(1.49-.18*peak,radius*.84,roll+.16);
                if(weight<.21)continue;
                q(start,ridge,crest,rib,WINE);
                q(rib,crest,tail,slip,RED);
                q(start,ridge,ridge.lerp(rib,.49),start,HOT);
                q(crest,tail,tail,slip,EDGE);
            }
        }
        void wrap(double z,double radius,int dark,int hot) {
            for(int i=0;i<8;i++) {
                double l=i*Math.PI/4,r=l+Math.PI/4,j=z+i*.006875,k=j+.006875;
                q(polar(j,radius,l),polar(k,radius,r),polar(k+.029,radius,r),polar(j+.029,radius,l),
                        ProjectedRelic.blend(dark,hot,.55+.39*Math.cos(l)));
            }
        }
        // Alternating swept barbs are forged into the shaft. Each root spirals to a
        // raised crest and splits into a cut lip and a recessed, almost black underside.
        void briar(double z,double angle,double length) {
            var heel=polar(z,.034,angle);
            var foot=polar(z+.035,.033,angle-.62);
            var ridge=polar(z+length*.48,.053,angle+.91);
            var edge=polar(z+length*.48,.033,angle+.18);
            var lip=polar(z+length*.62,.039,angle+1.81);
            var point=polar(z+length,.042,angle+1.35);
            q(heel,foot,edge,ridge,BLACK);
            q(edge,ridge,point,point,WINE);
            q(ridge,lip,point,point,RED);
            q(heel,lip,ridge,heel,WINE);
            var cut=ridge.lerp(edge,.41);
            var bead=ridge.lerp(lip,.34);
            q(heel.lerp(foot,.77),cut,point,edge,BLACK);
            q(heel,ridge,point,bead,HOT);
            q(heel,ridge,point,ridge.lerp(edge,.12),EDGE);
        }
        void inlay(double l,double z0,double z1,double a,double b,int dark,int hot) {
            double middle=z0+(z1-z0)*.68;
            q(polar(z0,a,l),polar(middle,b,l+.26),polar(z1,b,l),polar(middle,b,l-.26),dark);
            q(polar(middle,b+.001,l),polar(middle+.04,b+.001,l+.14),polar(z1,b+.001,l),polar(middle+.04,b+.001,l-.14),hot);
        }
        void leaf(double z0,double z1,double z2,double z3,double x0,double x1,double x2,double x3) {
            for(int s:new int[]{1,-1}) for(int t:new int[]{1,-1}) {
                // Each half has a depressed fuller, a red facet and a honed lip.
                panel(z0,z1,x0,x1,.035,.048,s,t);
                panel(z1,z2,x1,x2,.048,.032,s,t);
                panel(z2,z3,x2,x3,.032,.001,s,t);
            }
        }
        void panel(double z,double end,double r,double e,double h,double k,int s,int t) {
            Vec3 p=a.at(z,0,h*t*.46),b=a.at(z,r*s*.29,h*t),c=a.at(z,r*s*.81,h*t*.34),d=a.at(z,r*s,0);
            Vec3 u=a.at(end,0,k*t*.46),v=a.at(end,e*s*.29,k*t),w=a.at(end,e*s*.81,k*t*.34),x=a.at(end,e*s,0);
            q(p,b,v,u,s*t>0?BLACK:WINE); q(b,c,w,v,s>0?RED:WINE); q(c,d,x,w,s>0?EDGE:HOT);
        }
        // Two small hooked incisions on the sloping blade facets. Stay just
        // above the larger fuller and below the polished edge.
        void cut(double z,double span,int sign,int face) {
            Vec3 prev=null,edge=null;
            for(int k=0;k<=5;k++) {
                double u=k*.2,along=z+span*u,turn=4*u*(1-u);
                double w=(along-1.643)/.275;
                double r=.093-.038*w,h=.048-.016*w;
                double q=.075+.776*turn;
                Vec3 p=a.at(along,sign*r*(.29+.52*q),face*(h*(1-.66*q)+.0013));
                Vec3 b=a.at(along+.005,sign*r*(.348+.52*q),face*(h*(.925-.66*q)+.0018));
                if(k>0)q(prev,edge,b,p,BLACK);
                prev=p;edge=b;
            }
        }
        void tine(double z0,double x0,double z1,double x1,double z2,double x2,double width,int s) {
            var root=a.at(z0,x0*s,0);
            var inner=a.at(z1,(x1-width)*s,0); var out=a.at(z1,(x1+width)*s,0);
            var tip=a.at(z2,x2*s,-.004*s);
            for(int face:new int[]{1,-1}) {
                var ridge=a.at(z1,x1*s,.91*width*face);
                q(root,inner,ridge,root,face==s?WINE:BLACK);
                q(ridge,inner,tip,tip,face==s?RED:WINE);
                q(root,ridge,out,root,face==s?HOT:RED);
                q(out,ridge,tip,tip,face==s?EDGE:HOT);
            }
        }
    }
}
