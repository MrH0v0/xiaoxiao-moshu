package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleavetime.vault.VaultGesture;
import dev.cleavetime.vault.VaultTreasure;
import dev.cleavetime.vault.VaultSignal;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import static dev.cleavetime.client.VaultMotion.*;

/** Resolve the real slot and the short, server-confirmed interval when a returning blade is no longer in it. */
final class VaultHands {
    record State(VaultTreasure weapon,Action action,double age,int side,double ground,double crouch,boolean spare) {
        Frame frame() { return sample(weapon,action,age,side,ground,crouch,spare); }
    }

    // If the origin was slot 40 the real item is already there while the main-hand
    // mesh returns. Hide just that copy until the hilt has passed behind the rim.
    static boolean returningToOffhand(LivingEntity p) {
        var event=VaultGesture.active(p.getId());
        return event!=null && event.kind()==VaultGesture.Kind.STOW_OFFHAND && p.getMainHandItem().isEmpty()
                && p.level().getGameTime()-event.stamp()<15 && VaultTreasure.of(p.getOffhandItem())==event.weapon()
                && p.isAlive() && !p.isInvisible() && !p.isSpectator() && !p.isVisuallySwimming()
                && MoonPose.body(p,0)==null;
    }

    static boolean replaces(LivingEntity actor,HumanoidArm arm) {
        if (arm!=actor.getMainArm()) return actor instanceof AbstractClientPlayer && returningToOffhand(actor);
        return actor instanceof AbstractClientPlayer && actor.getMainArm()==arm && actor.isAlive()
                && !actor.isSpectator() && !actor.isInvisible() && !actor.isVisuallySwimming()
                && VaultTreasure.of(actor.getMainHandItem())!=null && MoonPose.body(actor,0)==null;
    }

    private static double footing(LivingEntity p,float partial) {
        return !p.onGround() || p.isPassenger()?0:1-ramp(p.walkAnimation.speed(partial),.015,.36);
    }

    // Keep equip and idle native. During an attack correct the plane of the
    // vanilla sword swing or use the pole/head path from the body motion.
    static boolean replacesView(Action action) {
        return action!=Action.CARRY;
    }

    static State state(LivingEntity p,float partial) {
        if (VaultGesture.active(p.getId())==null && p.getAttackAnim(partial)<=0) return null;
        var state=actorState(p,partial);
        return state!=null && replacesView(state.action)?state:null;
    }

    private static State actorState(LivingEntity p,float partial) {
        if (!(p instanceof AbstractClientPlayer) || !p.isAlive() || p.isInvisible() || p.isSpectator()
                || p.isVisuallySwimming() || MoonPose.body(p,partial)!=null) return null;
        var w=VaultTreasure.of(p.getMainHandItem());
        var event=VaultGesture.active(p.getId());
        double age=event==null?99:p.level().getGameTime()+(double)partial-event.stamp();
        Action action=Action.CARRY;
        if (event!=null && age>=0 && age<16) {
            if ((event.kind()==VaultGesture.Kind.STOW || event.kind()==VaultGesture.Kind.STOW_OFFHAND)
                    && p.getMainHandItem().isEmpty()) {
                action=Action.STOW;
                w=event.weapon();
            } else if (event.weapon()==w) {
                if (event.kind()==VaultGesture.Kind.DRAW) action=Action.DRAW;
                if (event.kind()==VaultGesture.Kind.STRIKE && age<12) action=Action.STRIKE;
            }
        }
        if (w==null) return null;
        float swing=p.getAttackAnim(partial);
        if (action==Action.CARRY && swing>0 && p.swingingArm!=net.minecraft.world.InteractionHand.OFF_HAND) { age=swing*12; action=Action.SWING; }
        return new State(w,action,age,p.getMainArm()==HumanoidArm.RIGHT?1:-1,footing(p,partial),
                p.isCrouching()?1:0,p.getOffhandItem().isEmpty() || returningToOffhand(p));
    }

    private static void put(ModelPart part,Joint j,double amount) {
        var pos=j.at();
        part.setPos((float)(part.x+(pos.x-part.x)*amount),(float)(part.y+(pos.y-part.y)*amount),
                (float)(part.z+(pos.z-part.z)*amount));
        part.setRotation((float)(part.xRot+(j.pitch()-part.xRot)*amount),
                (float)(part.yRot+(j.yaw()-part.yRot)*amount),(float)(part.zRot+(j.roll()-part.zRot)*amount));
    }

    static boolean pose(PlayerModel<?> m,LivingEntity p,float partial) {
        var state=actorState(p,partial);
        if (state==null) return false;
        var f=state.frame();
        var rig=new Stance(f.front(),f.rear(),f.chest(),f.head(),f.arm(),f.free(),f.side(),f.ground());
        return apply(m,rig,state.spare,1);
    }

    static boolean volleyPose(PlayerModel<?> m,LivingEntity p,float partial,double open,double pressure) {
        if (p.isInvisible() || p.isVisuallySwimming() || open<=0) return false;
        var held=VaultSignal.held(p.getId());
        if (held!=null && held.stage()==VaultSignal.Stage.AIM_CHAIN || held==null && VaultSignal.tether(p.getId())!=null)
            return false;
        var f=volley(p.getMainArm()==HumanoidArm.RIGHT?1:-1,open,pressure,footing(p,partial),
                p.isCrouching()?1:0,m.head.xRot,m.head.yRot);
        return apply(m,f,p.getOffhandItem().isEmpty(),open);
    }

    private static boolean apply(PlayerModel<?> m,Stance f,boolean spare,double amount) {
        boolean right=f.side()==1;
        SwordEffects.preserveStance(m);
        if (f.ground()>0) {
            put(right?m.rightLeg:m.leftLeg,f.front(),f.ground());
            put(right?m.leftLeg:m.rightLeg,f.rear(),f.ground());
        }
        float pitch=m.head.xRot,yaw=m.head.yRot;
        put(m.body,f.chest(),amount);
        put(m.head,f.head(),amount);
        m.head.xRot+=pitch*amount;
        m.head.yRot+=yaw*amount;
        put(right?m.rightArm:m.leftArm,f.arm(),amount);
        var other=right?m.leftArm:m.rightArm;
        if (spare) put(other,f.free(),amount);
        else {
            var pivot=f.free().at();
            other.setPos((float)pivot.x,(float)pivot.y,(float)pivot.z);
        }
        m.hat.copyFrom(m.head);
        m.jacket.copyFrom(m.body);
        m.rightPants.copyFrom(m.rightLeg);
        m.leftPants.copyFrom(m.leftLeg);
        m.leftSleeve.copyFrom(m.leftArm);
        m.rightSleeve.copyFrom(m.rightArm);
        return true;
    }

    static boolean body(LivingEntity p,PoseStack mat,MultiBufferSource out,float partial) {
        var state=actorState(p,partial);
        if (state==null) return false;
        render(mat,out,state,state.frame(),null);
        return true;
    }

    static void hand(AbstractClientPlayer p,PoseStack mat,MultiBufferSource out,int light,State state) {
        var f=state.frame();
        var lens=VaultGrip.view(state.weapon,state.action,state.age,f);
        if (lens.armVisible(state.weapon,f)) {
            var grip=lens.wrist(f);
            var shoulder=lens.elbow(f);
            // Never scale a skin or its sleeve to bridge the distance to the gate.
            SwordArms.drawArm(mat,out,light,p,p.getMainArm(),shoulder,grip,1,1);
        }
        render(mat,out,state,f,lens);
    }

    private record Glint(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color,double alpha) {}

    private static void render(PoseStack mat,MultiBufferSource out,State state,Frame frame,VaultGrip.View lens) {
        var matrix=mat.last().pose();
        var ink=out.getBuffer(RenderType.debugQuads());
        var glints=new java.util.ArrayList<Glint>();
        var paint=new VaultGrip((a,b,c,d,color,alpha,glow)->{
            if (alpha<.005) return;
            if (glow) { glints.add(new Glint(a,b,c,d,color,alpha)); return; }
            int rgba=(int)(Math.clamp(alpha,0,1)*255)<<24 | color;
            for(int i=0;i<4;i++) {
                Vec3 v=switch(i) { case 0->a; case 1->b; case 2->c; default->d; };
                v=lens!=null?lens.point(v):v.scale(1/16.);
                ink.addVertex(matrix,(float)v.x,(float)v.y,(float)v.z).setColor(rgba);
            }
        });
        paint.draw(state.weapon,state.action,state.age,state.side,state.ground,state.crouch,state.spare,frame,lens==null || frame.transferTick()>=0);
        if (glints.isEmpty()) return;
        // Submit additive bevels only after the complete, depth-writing steel and skin.
        var lit=out.getBuffer(RenderType.lightning());
        for (var glow:glints) {
            int rgba=(int)(Math.clamp(glow.alpha,0,1)*255)<<24 | glow.color;
            for (int i=0;i<4;i++) {
                Vec3 v=switch(i) { case 0->glow.a; case 1->glow.b; case 2->glow.c; default->glow.d; };
                v=lens!=null?lens.point(v):v.scale(1/16.);
                lit.addVertex(matrix,(float)v.x,(float)v.y,(float)v.z).setColor(rgba);
            }
        }
    }
}
