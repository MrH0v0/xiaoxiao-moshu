package dev.cleavetime.client;

import dev.cleavetime.sword.SwordCut.Move;
import dev.cleavetime.sword.SwordCut.Stroke;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static dev.cleavetime.client.RitualFrame.smooth;

/** Model pixels. Positive travel is forward, the lead foot is opposite the sword hand. */
final class SwordFootwork {
    private SwordFootwork() {}

    record Step(double lead,double rear,double lift,double hip,double drop,double lean,double bank,double twist) {
        Step to(Step b,double t) {
            double u=1-t;
            return new Step(u*lead+t*b.lead,u*rear+t*b.rear,u*lift+t*b.lift,u*hip+t*b.hip,
                    u*drop+t*b.drop,u*lean+t*b.lean,u*bank+t*b.bank,u*twist+t*b.twist);
        }
    }

    // The boot lands first. The hips carry through the hands' brief stop at contact.
    static Step sample(boolean dark,Stroke s) {
        double time=s.age(),t=time-s.move().impact;
        boolean guard=dark && s.move()==Move.BACK;
        boolean slam=dark && (s.move()==Move.FINISH || s.move()==Move.HEAVY);
        double foot=smooth(time/(s.move().impact-.55));
        double push=smooth((t+(slam?2.35:1.75))/(slam?2.7:2.1));
        double catchWeight=smooth((t+.2)/1.85);
        double load=1-push;
        double lead,rear,hip,lean,drop,bank;
        double lift=4*foot*(1-foot);
        switch(s.move()) {
            case OPEN -> {
                lead=5.4*foot; rear=-2.8; hip=-1.1+2.5*push;
                lean=dark?18-10*push:4+10*push; drop=dark?.95*load:.4;
                bank=dark?-7+12*push:5-10*push;
            }
            case RETURN -> {
                lead=4.2+1.3*foot; rear=-2.6-1.1*foot; hip=.15+1.05*push;
                lean=dark?6+12*push:12-6*push; drop=dark?.95*push:.48;
                bank=-5+10*push; lift*=.45;
            }
            case FINISH -> {
                lead=4+(dark?4.25:4.8)*foot; rear=-3.1;
                hip=-1.6+(dark?3.55:4.2)*push;
                lean=dark?-8+26*push+10*catchWeight:1+18*push;
                drop=dark?.12+1.15*catchWeight:.42; bank=dark?6-11*push:3-6*push;
                lift*=dark?2.25:1.35;
            }
            case HEAVY -> {
                lead=1.8+5.35*foot; rear=-4.45; hip=-1.45+2.75*push;
                lean=dark?19+6*push:5+18*push; drop=1.1+.55*catchWeight;
                bank=dark?10-20*push:4-8*push; lift*=1.5;
            }
            case RUSH -> {
                lead=1.7+6.2*foot; rear=-4.3; hip=.1+1.55*push;
                lean=23-7*catchWeight; drop=.65; bank=7-12*push;
            }
            case BACK -> {
                lead=guard?4.6:2.7; rear=guard?-4.6:-6.1*foot;
                hip=guard?-.7:-2*push; lean=guard?13:6-11*push;
                drop=guard?1.08:.45; bank=guard?5:3-9*push; lift*=guard?.3:-1;
            }
            case RIPOSTE -> {
                lead=4.6+2.45*foot; rear=-4.6; hip=-1.6+3.05*push;
                lean=5+16*push; drop=.8; bank=-6+13*push;
            }
            default -> throw new IllegalStateException();
        }
        var step=new Step(lead,rear,lift,hip,drop,Math.toRadians(lean),Math.toRadians(bank),
                SwordplayMotion.turn(dark,s));
        if(!guard) {
            double release=smooth((t-(slam?3.5:2.65))/(slam?4.55:4.15));
            step=step.to(new Step(4.2,-2.6,0,.25,.26,.115,0,step.twist),release);
        }
        double u=SwordplayMotion.blend(s);
        return u>=1?step:sample(dark,s.previous()).to(step,u);
    }

    record Shoulders(Quaternionf rotation,Vector3f neck) {
        void place(ModelPart arm) {
            var at=rotation.transform(new Vector3f(arm.x,2,0)).add(neck);
            arm.setPos(at.x,at.y,at.z);
        }
    }

    static Shoulders pose(PlayerModel<?> model,boolean dark,Stroke s,int hand,boolean crouch,float ground) {
        Step step=sample(dark,s);
        float w=(float)SwordplayMotion.weight(s),plant=w*ground;
        float angle=(float)step.twist*hand*w;
        float lean=Mth.lerp(w,model.body.xRot,(float)step.lean);
        float tilt=(float)step.bank*hand*w;
        var rotation=new Quaternionf().rotationZ(tilt).rotateX(lean).rotateY(angle);
        // Keep the waist at the leg pivots. Rotate the rib cage about the belt,
        // not the neck. In Minecraft, torso and head are siblings of the legs.
        float knee=(float)((step.lead-step.rear)*.5);
        float sink=(float)(12-Math.sqrt(144-knee*knee)+step.drop);
        float floor=crouch?24-2/.9375f:24;
        float hipY=Mth.lerp(plant,model.leftLeg.y,floor-12+sink);
        float hipZ=Mth.lerp(w,model.leftLeg.z,(float)-step.hip*(.35f+.65f*ground));
        float hipX=-hand*(float)(step.hip*.24)*plant;
        var neck=rotation.transform(new Vector3f(0,-12,0)).add(hipX,hipY,hipZ);
        // The vanilla sneak pivot differs from the upright one. Fade out its offset.
        if(crouch)neck.add(0,1.53f*(1-w),1.75f*(1-w));
        var angles=rotation.getEulerAnglesZYX(new Vector3f());
        model.body.setRotation(angles.x,angles.y,angles.z);
        model.body.setPos(neck.x,neck.y,neck.z);
        model.head.setPos(neck.x,neck.y+(crouch?1-w:0),neck.z);
        model.head.xRot+=.22f*lean*w;
        model.head.zRot+=.32f*tilt;
        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        if(plant>0) {
            for(int side:new int[]{-1,1}) {
                boolean front=side==hand;
                ModelPart leg=side<0?model.rightLeg:model.leftLeg;
                float x=side*1.9f+hipX;
                float z=hipZ-side*1.9f*Mth.sin(angle*.38f);
                float toe=(float)(front?step.lead:step.rear);
                float lift=(float)Math.max(0,front?step.lift:-step.lift);
                float dx=side*2.7f-x,dy=floor-hipY-lift,dz=-toe-z;
                // The toe or heel touches first on a tilted four-pixel boot.
                dy-=2*(Math.abs(dz)+Math.abs(dx))/Mth.sqrt(dx*dx+dy*dy+dz*dz);
                float length=Mth.sqrt(dx*dx+dy*dy+dz*dz);
                float pitch=(float)Math.asin(dz/length);
                leg.setPos(Mth.lerp(plant,leg.x,x),hipY,Mth.lerp(plant,leg.z,z));
                leg.xRot=Mth.lerp(plant,leg.xRot,pitch);
                leg.zRot=Mth.lerp(plant,leg.zRot,(float)Math.atan2(-dx,dy));
                leg.yRot*=1-plant;
                leg.yScale=Mth.lerp(plant,leg.yScale,Mth.clamp(length/12,.87f,1.08f));
            }
            model.leftPants.copyFrom(model.leftLeg);
            model.rightPants.copyFrom(model.rightLeg);
        }
        return new Shoulders(rotation,neck);
    }
}
