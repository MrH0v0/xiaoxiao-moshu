package dev.cleavetime.client;

import dev.cleavetime.gaebolg.GaeBolgCharge;
import dev.cleavetime.gaebolg.GaeBolgMotion;
import dev.cleavetime.gaebolg.GaeBolgSignal;
import dev.cleavetime.gaebolg.GaeBolgSignal.Result;
import dev.cleavetime.net.SpellNet.Mode;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.GaeBolgStance.Frame;
import static dev.cleavetime.client.GaeBolgStance.ramp;

/** After a terminal verdict only, the spent edge folds back into the empty hand.
 * No projectile, collision, extra input or damage. All clocks are relative to that verdict. */
final class GaeBolgRecall {
    static final int START=14, GRASP=22;
    static final int TRAVEL=(GRASP-START)*50, END=809;
    private static final Vec3 UP=new Vec3(0,1,0);
    private GaeBolgRecall() {}

    static boolean terminal(Result r) { return r==Result.BURST || r==Result.PARRY; }

    static boolean available(Player p,GaeBolgSignal s) {
        if(p==null || GaeBolgSignal.of(p)!=s || !p.isAlive() || p.isRemoved() || p.isInvisible()
                || !p.getMainHandItem().isEmpty() || p.isUsingItem() || p.swinging
                || p.distanceToSqr(s.grip())>16*16) return false;
        var game=Minecraft.getInstance();
        return p!=game.player || StaffControls.activeMode(game)==Mode.GAE_BOLG;
    }

    static Vec3 palm(Player p,float partial) {
        Vec3 forward=p.getViewVector(partial);
        Vec3 side=right(forward);
        int sign=p.getMainArm()==HumanoidArm.LEFT?-1:1;
        return p.getEyePosition().add(p.getPosition(partial).subtract(p.position()))
                .add(side.scale(.50*sign)).add(forward.scale(.67)).add(0,-.36,0);
    }

    // First person draws against the hand FOV. Approach its wrist instead of
    // carrying the world-space trail across the reticle or through the camera.
    static Vec3 closePalm(Player p,Vec3 eye,float partial,Frame f,int sign) {
        Vec3 forward=p.getViewVector(partial),side=right(forward),up=side.cross(forward);
        Vec3 w=GaeBolgSteel.view(f,sign,0).wrist();
        return eye.add(side.scale(w.x)).add(up.scale(w.y)).add(forward.scale(-w.z));
    }

    static Frame receive(Result r,double age,double t) {
        if(t<63 || t>=END)return null;
        double offer=ramp(t,63,335),release=ramp(t,578,END);
        double check=ramp(t,TRAVEL-8,TRAVEL+67)*(1-ramp(t,TRAVEL+72,TRAVEL+218));
        return new Frame(r,age,t,GaeBolgMotion.draw(age),offer*(1-release),0,
                0,0,0,0,.15*check,.19*offer,0,check,0,release,true,true);
    }

    private static Vec3 right(Vec3 dir) {
        Vec3 x=dir.cross(UP);
        return x.lengthSqr()>.0001?x.normalize():new Vec3(1,0,0);
    }

    // Both the moving sound and the folded spur sample this same broken path.
    // Deflect across the original ray so the turn stays on the front of the ward.
    static Vec3 at(GaeBolgSignal s,Vec3 palm,double t,int sign) {
        Vec3 dir=palm.subtract(s.point());
        double length=dir.length();
        var z=dir.normalize();
        Vec3 x=right(z),up=x.cross(z);
        // The large ground burst hides a low return in its smoke. Lift the
        // first elbow above the hot column; a stopped spear hugs the ward.
        double hot=s.result()==Result.BURST?GaeBolgCharge.drive(s.power()):0;
        double lift=Math.min(3.82+5.24*hot,length*(.34+.058*hot));
        x=x.scale(sign*lift);
        Vec3 a=s.point().lerp(palm,Math.min(.16,.26/Math.max(.01,length)));
        Vec3 b=a.lerp(palm,.38).add(up.scale(lift)).add(x.scale(.22+.47*hot));
        Vec3 c=a.lerp(palm,.73).add(up.scale(lift*.38)).subtract(x.scale(.52+.19*hot));
        double u=Math.clamp(t/TRAVEL,0,1);
        if(u<.42)return a.lerp(b,u/.42);
        if(u<.65)return b.lerp(c,(u-.42)/.23);
        return c.lerp(palm,(u-.65)/.35);
    }

    // A spent sliver with a short kinked wake. It shrinks into the grip at
    // the same instant the full forged model locks into the actor's hand.
    static void trace(RitualMesh mesh,GaeBolgSignal s,Vec3 eye,Vec3 palm,double t,int sign,boolean low) {
        if(t<0 || t>TRAVEL+9 || eye.distanceToSqr(palm)>96*96)return;
        double w=ramp(t,0,54)*(1-ramp(t,TRAVEL-35,TRAVEL+9));
        // A short pressure mark at contact, even while the edge is smaller
        // than the hand. This follows the palm, not the incoming tip.
        if(t>TRAVEL-17) {
            double contact=ramp(t,TRAVEL-17,TRAVEL-3)*(1-ramp(t,TRAVEL+1,TRAVEL+9));
            Vec3 home=palm.subtract(eye);
            if(home.lengthSqr()>.22) {
                Vec3 z=home.normalize(),side=right(z).scale(sign),up=side.cross(z).scale(sign);
                Vec3 seam=home.subtract(z.scale(.117)).add(up.scale(.126)).subtract(side.scale(.071));
                mesh.spark(seam,.158*contact,0xff7345,(int)(212*contact));
                mesh.spark(seam,.064*contact,0xfff4cc,(int)(250*contact));
                Vec3 cut=side.scale(.164).add(up.scale(.076)).scale(contact);
                mesh.shaft(seam.subtract(cut),seam,.001,.014,0xff9564,0,(int)(232*contact));
                mesh.shaft(seam,seam.add(cut.scale(1.46)),.014,.001,0xffd397,(int)(241*contact),0);
            }
        }
        if(w<.005)return;
        double after=138;
        Vec3 head=at(s,palm,t,sign).subtract(eye);
        Vec3 last=head;
        double far=ramp(head.length(),3.6,16.);
        double flare=1-ramp(Math.min(Math.abs(t-.42*TRAVEL),Math.abs(t-.65*TRAVEL)),4,57);
        double widthScale=1+.99*far+.27*flare;
        int n=low?4:9;
        for(int j=1;j<=n;j++) {
            double v=(double)j/n;
            Vec3 a=at(s,palm,t-after*v,sign).subtract(eye);
            double width=(.023+.034*(1-v))*widthScale;
            if(last.lengthSqr()>.22 && a.lengthSqr()>.22)
                GaeBolgScar.spine(mesh,last,a,last.normalize(),width*w*(1-v+1./n),width*w*(1-v),w*(1-.83*v),low);
            last=a;
        }
        Vec3 back=at(s,palm,t-49,sign).subtract(eye).subtract(head);
        if(head.lengthSqr()<.23 || back.lengthSqr()<.0001)return;
        Vec3 axis=back.normalize(),side=right(axis),up=side.cross(axis);
        double feather=w*Math.min(1,back.length()*1.93)*(1+.83*far);
        Vec3 root=head.add(axis.scale(.57*feather));
        GaeBolgScar.spine(mesh,root,head,side,.117*feather,0,w,low);
        if(!low) {
            mesh.shaft(root,head,.105*feather,.012,0xffbb69,(int)(221*w),(int)(244*w));
            mesh.spark(head,(.163+.142*flare)*feather,0xffd8ad,(int)(221*w));
            if(flare>.05) {
                Vec3 tail=head.add(up.scale(.53*feather)).add(side.scale(.19*feather));
                GaeBolgScar.spine(mesh,head,tail,side,.036*feather,0,flare*w,true);
                mesh.shaft(tail,head,.009,.091*feather,0xff8540,0,(int)(248*flare*w));
            }
        }
        for(int i=-1;i<=1;i+=2) {
            Vec3 spur=root.add(axis.scale((i<0?.51:.29)*feather)).add(up.scale(i*.16*feather));
            GaeBolgScar.spine(mesh,root,spur,side,.052*feather,0,w,true);
        }
    }
}
