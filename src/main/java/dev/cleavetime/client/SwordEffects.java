package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.net.SpellNet;
import dev.cleavetime.sword.SwordBeam;
import dev.cleavetime.sword.SwordCut;
import dev.cleavetime.sword.SwordForm;
import dev.cleavetime.sword.SwordSignal;
import dev.cleavetime.sword.SwordTremor;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

@EventBusSubscriber(modid="cleavetime",value=Dist.CLIENT)
public final class SwordEffects {
    private static final Vec3 UP=new Vec3(0,1,0),FORWARD=new Vec3(0,0,1);
    private static final List<Playback> flights=new ArrayList<>();
    // Remember an empty-hand start across equipment updates for other players.
    private static final Map<AbstractClientPlayer,Long> projections=new WeakHashMap<>();
    private record Launch(long start,Vec3 eye,Vec3 aim,Vec3 side) {}
    private static final Map<AbstractClientPlayer,Launch> launches=new WeakHashMap<>();
    private static SwordBed bed=new SwordBed();
    private static ClientLevel level;
    private static SwordForm localCharge;
    private static final SwordMotion.Clock localClock=new SwordMotion.Clock();
    private static double localStarted=Double.NEGATIVE_INFINITY, lastHeldTime;
    private static double handFovRatio=1;
    private static Body body;
    private SwordEffects() {}

    private static final class Playback {
        SwordBeam beam;
        final double ageAtReceipt;
        final int renderTickAtReceipt;
        Vec3 tip;
        SwordDischarge discharge;
        double chargedFor = Double.NaN;
        boolean contactShown;
        Playback(SwordBeam beam,long worldTick,int renderTick,float partial) {
            this.beam=beam;
            // The release is already committed. If our world clock lags the
            // server, start at this frame instead of pinning the pose at zero.
            ageAtReceipt=Math.max(-(double)partial,worldTick-beam.releasedAt());
            renderTickAtReceipt=renderTick;
        }
        double age(int renderTick,double partial) {
            // World time packets can repeat a game tick. Keep the server phase at receipt,
            // then advance the blade, discharge and camera on the same pausable client clock.
            return Math.max(0,ageAtReceipt+(renderTick-renderTickAtReceipt)+partial);
        }
    }
    private static double sync(float partial) {
        var game=Minecraft.getInstance();
        if(game.level!=level) {
            launches.clear();
            bed=new SwordBed();
            level=game.level; flights.clear(); projections.clear(); localCharge=null; localClock.stop(); localStarted=Double.NEGATIVE_INFINITY; body=null;
        }
        SwordSignal.bind(level);
        SwordCut.bind(level);
        if(level==null)return 0;
        long worldTick=level.getGameTime();
        int renderTick=game.levelRenderer.getTicks();
        SwordBeam beam;
        while((beam=SwordSignal.poll())!=null) {
            Playback existing=null;
            for(var flight:flights)
                if(flight.beam.casterId()==beam.casterId() && flight.beam.releasedAt()==beam.releasedAt()) existing=flight;
            if(existing==null) flights.add(new Playback(beam,worldTick,renderTick,partial));
            else if(!existing.beam.equals(beam)) {
                existing.beam=beam;
                if(existing.discharge!=null && !existing.discharge.correct(beam))existing.discharge=null;
            }
        }
        flights.removeIf(f -> f.age(renderTick,partial)>f.beam.form().visualLifetime(f.beam.origin().distanceTo(f.beam.end()))+1);
        return worldTick+(double)partial;
    }
    private static Playback latest(int id) {
        for(int i=flights.size()-1;i>=0;i--) if(flights.get(i).beam.casterId()==id)return flights.get(i);
        return null;
    }
    private static double heldAtRelease(SwordBeam beam, boolean local) {
        if (beam.held()<beam.form().fullChargeTicks()) return beam.held();
        double began=local?localStarted:SwordSignal.lastStart(beam.casterId());
        if(began>=0 && began<=beam.releasedAt())return Math.max(beam.held(),beam.releasedAt()-began);
        return beam.held();
    }
    static boolean discharging(SwordForm form) {
        var game=Minecraft.getInstance();
        if(game.level==null || game.level!=level || game.player==null)return false;
        Playback flight=latest(game.player.getId());
        return flight!=null && flight.beam.form()==form && flight.age(game.levelRenderer.getTicks(),0)<form.impactTick+30*SwordForm.ENERGY_STRETCH;
    }

    private record Casting(SwordForm form,double held,double release,double visible,SwordBeam beam,boolean projected,
                           SwordCut.Stroke stroke) {
        Casting(SwordForm form,double held,double release,double visible,SwordBeam beam,boolean projected) {
            this(form,held,release,visible,beam,projected,null);
        }
        Casting(SwordForm form,double held,double release,double visible,SwordBeam beam) {
            this(form,held,release,visible,beam,false);
        }
        boolean dark() { return form==SwordForm.MORGAN; }
        boolean active() { return held>=0 || release>=0; }
        double charge() {
            return stroke!=null ? SwordplayMotion.glow(dark(),stroke) : Math.clamp(held/form.chargeTicks,0,1)*visible;
        }
        // Negative held time is the introduction. No charge effects run on that clock.
        SwordMotion.Grip grip() { return SwordMotion.grip(form); }
        double sweepTime() { return Math.clamp((held+form.introTicks())/form.projectionTicks(),0,1); }
        boolean usesSupport() { return projected || joined()>.001; }
        double weight() { return stroke!=null || release>=0 ? joined() : grip().travel(held)*visible; }
        double joined() {
            if(stroke!=null)return SwordplayMotion.weight(stroke);
            if(release>=0)return 1-RitualFrame.smooth((release-(dark()?29:22))/9);
            return grip().support(held)*visible;
        }
        double material() {
            if(release>=0 || held>=-form.gripTicks())return 1;
            return SwordProjection.material(sweepTime())*visible;
        }
        void render(PoseStack mat, MultiBufferSource out, int light, SwordRelic.Pose sword) {
            double progress=material();
            if(progress<1) ProjectedRelic.draw(mat,out,light,form,sword,progress);
            else if(stroke!=null)SwordRelic.draw(mat,out,SwordRelic.lit(light,charge()),form,sword,bladeGlow(),
                    stroke.age(),!dark() && stroke.move()==SwordCut.Move.OPEN
                            ? weight()*RitualFrame.smooth((6-stroke.age())/3) : 0);
            else SwordRelic.draw(mat,out,SwordRelic.lit(light,charge()),form,sword,bladeGlow(),held+Math.max(0,release));
        }
        double bladeGlow() { return charge()*(release<0?1:1-RitualFrame.smooth((release-form.impactTick)/4)); }
        SwordMotion.Frame frame() {
            return SwordMotion.sample(form,grip().liftKey(held),release);
        }
    }
    private static Casting casting(AbstractClientPlayer actor,float partial) {
        var game=Minecraft.getInstance();
        double time=sync(partial);
        var item=SpellNet.relic(actor.getMainHandItem());
        SwordForm carried=item==null?null:item.sword;
        if(carried==null || !actor.isAlive())SwordCut.stop(actor.getId());
        if(!actor.isAlive() || !actor.getMainHandItem().isEmpty() && carried==null) {
            if(actor==game.player)localCharge=null;
            return null;
        }
        SwordForm form;
        if(actor==game.player) {
            var state=SpellNet.clientState();
            form=carried!=null?carried:state.mode().sword;
            if(form==null || carried==null && !StaffControls.holding(game)){localCharge=null;return null;}
            boolean current=state.mode().sword==form && SpellNet.canChannel(actor);
            int tick=current && carried!=null?state.swordTicks():-1;
            boolean preparing=current && state.introTicks()>=0
                    && (carried!=null || state.introTicks()<form.projectionTicks());
            if(preparing || tick>=0){
                SwordCut.stop(actor.getId());
                if(localCharge!=form)localClock.stop();
                localCharge=form;
                int report=preparing?state.introTicks()-form.introTicks():tick;
                double held=localClock.at(game.levelRenderer.getTicks()+(double)partial,report,
                        form.gripTicks(),carried!=null);
                localStarted=time-held;
                lastHeldTime=time;
                return new Casting(form,held,-1,1,null,localClock.fromProjection());
            }
            localClock.stop();
        } else {
            var signal=SwordSignal.of(actor.getId());
            form=carried!=null?carried:signal==null?null:signal.form();
            if(form==null)return null;
            if(signal!=null && signal.form()==form && signal.started()>=0) {
                SwordCut.stop(actor.getId());
                double age=time-signal.started();
                if(carried!=null || age<-form.gripTicks()) {
                    boolean projected=projections.getOrDefault(actor,Long.MIN_VALUE)==signal.started();
                    if(carried==null && !projected)projections.put(actor,signal.started());
                    return new Casting(form,carried==null?age:Math.max(age,-form.gripTicks()),-1,1,null,
                            carried==null || projected);
                }
            }
        }
        if(carried!=null) {
            var cut=SwordCut.sample(actor.getId(),carried,time);
            if(cut!=null) {
                if(actor==game.player)localCharge=null;
                return new Casting(carried,-carried.gripTicks(),-1,1,null,false,cut);
            }
        }
        var last=latest(actor.getId());
        double mostRecentStart=actor==game.player?localStarted:SwordSignal.lastStart(actor.getId());
        if(carried!=null && last!=null && last.beam.form()==form && mostRecentStart<=last.beam.releasedAt()) {
            double age=last.age(game.levelRenderer.getTicks(),partial);
            if(age<=(form==SwordForm.MORGAN?38:31)) {
                if(actor==game.player)localCharge=null;
                return new Casting(form,heldAtRelease(last.beam,actor==game.player),age,1,last.beam);
            }
        }
        if(actor==game.player && localCharge==form) {
            double fade=1-RitualFrame.smooth((time-lastHeldTime)/6);
            double stopped=lastHeldTime-localStarted;
            if(fade>.001 && (carried!=null || stopped<-form.gripTicks()))
                return new Casting(form,carried==null?stopped:Math.max(stopped,-form.gripTicks()),-1,fade,null,localClock.fromProjection());
            localCharge=null;
        }
        // A materialized relic rests in the original one-handed pose, even after a reload.
        return carried==null?null:new Casting(carried,-carried.gripTicks(),-1,1,null);
    }
    private static Vec3 aim(AbstractClientPlayer actor,Casting s,float partial) {
        if(s.beam!=null)return s.beam.end();
        var game=Minecraft.getInstance();
        if(actor==game.player && game.hitResult!=null && game.hitResult.getType()!=HitResult.Type.MISS)
            return game.hitResult.getLocation();
        return actor.getEyePosition(partial).add(actor.getViewVector(partial).scale(s.form.range(s.held)));
    }
    private static Vec3 inBasis(Vec3 p,Vec3 side,Vec3 forward) {
        return side.scale(p.x).add(0,p.y,0).add(forward.scale(p.z));
    }
    private static SwordplayMotion.Basis meleeBasis(AbstractClientPlayer actor,float partial,boolean eyes) {
        int hand=actor.getMainArm()==HumanoidArm.RIGHT?1:-1;
        if(eyes) {
            var cam=Minecraft.getInstance().gameRenderer.getMainCamera();
            return new SwordplayMotion.Basis(cam.getPosition(),new Vec3(cam.getLeftVector()).scale(-hand),
                    new Vec3(cam.getUpVector()),new Vec3(cam.getLookVector()),actor.getScale(),true);
        }
        var dir=Vec3.directionFromRotation(actor.getViewXRot(partial)*.63f,actor.getViewYRot(partial));
        var right=Vec3.directionFromRotation(0,actor.getViewYRot(partial)).cross(UP);
        var up=right.cross(dir);
        var feet=actor.getPosition(partial).add(0,actor.isCrouching()?-.12*actor.getScale():0,0);
        // Rotate around the chest so looking downhill doesn't swing the grip behind the player.
        return new SwordplayMotion.Basis(feet.add(UP.subtract(up).scale(1.18*actor.getScale())),
                right.scale(hand),up,dir,actor.getScale(),false);
    }
    private static SwordRelic.Pose authored(AbstractClientPlayer actor,Casting s,float partial,boolean eyes) {
        if(s.stroke!=null)return meleeBasis(actor,partial,eyes).pose(s.dark(),s.stroke);
        Vec3 feet=actor.getPosition(partial).add(0,actor.isCrouching()?-.12*actor.getScale():0,0);
        Vec3 forward=Vec3.directionFromRotation(0,actor.getViewYRot(partial));
        Vec3 side=forward.cross(UP).scale(actor.getMainArm()==HumanoidArm.RIGHT?1:-1);
        double units=actor.getScale();
        Vec3 target=aim(actor,s,partial).subtract(feet).scale(1/units);
        target=new Vec3(target.dot(side),target.y,target.dot(forward));
        var frame=s.frame();
        Vec3 localGrip=SwordStance.bodyGrip(frame);
        if(eyes) {
            var camera=Minecraft.getInstance().gameRenderer.getMainCamera();
            Vec3 view=SwordStance.viewGrip(localGrip,s.form,s.release).scale(units);
            double handed=actor.getMainArm()==HumanoidArm.RIGHT?1:-1;
            Vec3 offset=camera.getPosition().subtract(feet)
                    .add(new Vec3(camera.getLeftVector()).scale(-view.x*handed))
                    .add(new Vec3(camera.getUpVector()).scale(view.y))
                    .add(new Vec3(camera.getLookVector()).scale(view.z)).scale(1/units);
            localGrip=new Vec3(offset.dot(side),offset.y,offset.dot(forward));
        }
        var pose=SwordStance.pose(frame,localGrip,target,s.release>=0);
        var world=new SwordRelic.Pose(feet.add(inBasis(pose.grip(),side,forward).scale(units)),
                inBasis(pose.axis(),side,forward),inBasis(pose.cross(),side,forward),units);
        if(eyes && s.projected() && s.held<s.grip().raisedKey()) {
            var cam=Minecraft.getInstance().gameRenderer.getMainCamera();
            Vec3 right=new Vec3(cam.getLeftVector()).scale(actor.getMainArm()==HumanoidArm.RIGHT?-1:1);
            return SwordStance.receive(world,cam.getPosition(),right,new Vec3(cam.getUpVector()),
                    new Vec3(cam.getLookVector()),s.held/s.grip().raisedKey(),handFovRatio);
        }
        return world;
    }
    private static Vec3 modelDirection(Vec3 v,float yaw) {
        Vec3 r=v.yRot(yaw*Mth.DEG_TO_RAD);
        return new Vec3(r.x,-r.y,-r.z);
    }
    private static SwordRelic.Pose intoModel(SwordRelic.Pose p,AbstractClientPlayer actor,float partial) {
        float yaw=Mth.rotLerp(partial,actor.yBodyRotO,actor.yBodyRot);
        Vec3 feet=actor.getPosition(partial).add(0,actor.isCrouching()?-.12*actor.getScale():0,0);
        double units=.9375*actor.getScale();
        return new SwordRelic.Pose(modelDirection(p.grip().subtract(feet),yaw).scale(1/units).add(0,1.501,0),
                modelDirection(p.axis(),yaw),modelDirection(p.cross(),yaw),p.units()/units);
    }
    private static Vec3 viewVector(Vec3 delta,Camera cam) {
        return new Vec3(-delta.dot(new Vec3(cam.getLeftVector())),delta.dot(new Vec3(cam.getUpVector())),
                -delta.dot(new Vec3(cam.getLookVector())));
    }

    private record Saved(ModelPart part,PartPose pose,float xScale,float yScale,float zScale,boolean visible) {
        Saved(ModelPart p) { this(p,p.storePose(),p.xScale,p.yScale,p.zScale,p.visible); }
        void restore() {
            part.loadPose(pose);part.xScale=xScale;part.yScale=yScale;part.zScale=zScale;part.visible=visible;
        }
    }
    // Older releases reuse the skin model without resetting all pivots and scales.
    // Capture only once, after vanilla setup and immediately before a spell changes it.
    private static PlayerModel<?> stanceModel;
    private static List<Saved> stanceParts=List.of();
    private static List<Saved> saveParts(PlayerModel<?> model) {
        return List.of(model.body,model.jacket,model.head,model.hat,model.rightArm,model.leftArm,model.rightSleeve,
                model.leftSleeve,model.rightLeg,model.leftLeg,model.rightPants,model.leftPants).stream().map(Saved::new).toList();
    }
    static void preserveStance(PlayerModel<?> model) {
        if (model==stanceModel && body==null && stanceParts.isEmpty()) stanceParts=saveParts(model);
    }
    private static void releaseStance() {
        if (!stanceParts.isEmpty()) {
            stanceParts.forEach(Saved::restore);
            stanceParts=List.of();
        }
        stanceModel=null;
    }
    private static final class Body {
        final PlayerModel<?> model;
        final AbstractClientPlayer actor;
        final Casting state;
        final float partial;
        final List<Saved> parts;
        SwordRelic.Pose sword;
        Body(PlayerModel<?> model,AbstractClientPlayer actor,Casting state,float partial) {
            this.model=model;this.actor=actor;this.state=state;this.partial=partial;
            parts=saveParts(model);
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void beforePlayer(RenderPlayerEvent.Pre e) {
        if(!(e.getEntity() instanceof AbstractClientPlayer actor))return;
        if(body!=null){body.parts.forEach(Saved::restore);body=null;}
        releaseStance();
        stanceModel=e.getRenderer().getModel();
        Casting s=casting(actor,e.getPartialTick());
        if(s!=null)body=new Body(e.getRenderer().getModel(),actor,s,e.getPartialTick());
    }
    @SubscribeEvent public static void afterPlayer(RenderPlayerEvent.Post e) {
        releaseStance();
        if(body!=null && body.actor==e.getEntity()){body.parts.forEach(Saved::restore);body=null;}
    }
    private static Vec3 dominant(AbstractClientPlayer actor) { return new Vec3(actor.getMainArm()==HumanoidArm.RIGHT?-1:1,0,0); }

    public static void poseArms(HumanoidModel<?> model,LivingEntity entity) {
        if(body==null || body.actor!=entity || body.model!=model)return;
        var actor=body.actor;
        float partial=body.partial;
        Casting s=body.state;
        var carry=SwordCarry.body(body.model,actor.getMainArm());
        var cast=intoModel(authored(actor,s,partial,false),actor,partial);
        double weight=s.weight();
        double t=s.sweepTime();
        double sweep=s.projected() && weight<1 ? SwordProjection.enter(t)*s.visible : 0;
        var horizontal=sweep>0 ? SwordProjection.body(dominant(actor).x,t) : carry;
        if(sweep>0)carry=horizontal.fromCarry(carry,sweep);
        body.sword=cast.fromCarry(carry,weight);
        if(weight<.001 && sweep<.001)return;
        float shift=0, turn=0, lift=0, settle=0;
        SwordFootwork.Shoulders sockets=null;
        if(s.stroke!=null && !actor.isPassenger() && !actor.isVisuallySwimming() && !actor.isFallFlying()) {
            float ground=actor.onGround()?1-Mth.clamp(actor.walkAnimation.speed(partial)*1.35f,0,.78f):0;
            sockets=SwordFootwork.pose(body.model,s.dark(),s.stroke,actor.getMainArm()==HumanoidArm.RIGHT?1:-1,
                    actor.isCrouching(),ground);
        } else if(s.stroke==null && !actor.isCrouching() && !actor.isPassenger() && !actor.isVisuallySwimming()) {
            model.body.resetPose();
            var key=s.frame();
            lift=(float)(1.4*RitualFrame.smooth((key.gripY()-1.60)/.31)*weight);
            if(s.release>=0) {
                // Transfer weight over a planted lead foot without bending a joint or
                // moving the player's collision box. Leave the walking cycle intact.
                float still=1-Mth.clamp(actor.walkAnimation.speed(partial)*2,0,1);
                boolean right=actor.getMainArm()==HumanoidArm.RIGHT;
                shift=(float)(-16/.9375*key.hipZ()*weight);
                turn=(float)Math.toRadians(key.chestYaw()*(right?1:-1)*weight);
                float plant=(float)(RitualFrame.smooth(s.release/3.8)
                        *(1-RitualFrame.smooth((s.release-(s.dark()?21:18))/11))*still);
                settle=(float)(plant*(.28+.62*RitualFrame.smooth((s.release-s.form.impactTick+1.8)/2.8)));
                model.body.z+=shift;
                model.body.y+=settle;
                model.body.yRot=turn;
                model.head.z+=shift;
                model.head.y+=settle;
                model.hat.copyFrom(model.head);
                braceLeg(right?model.leftLeg:model.rightLeg,shift,still,-(s.dark()?4.4f:3.8f)*plant);
                braceLeg(right?model.rightLeg:model.leftLeg,shift,still,1.8f*plant);
                model.leftLeg.y+=settle;
                model.rightLeg.y+=settle;
                body.model.leftPants.copyFrom(model.leftLeg);
                body.model.rightPants.copyFrom(model.rightLeg);
            }
            body.model.jacket.copyFrom(model.body);
        }
        for(HumanoidArm arm:HumanoidArm.values()){
            boolean upper=arm==actor.getMainArm(),right=arm==HumanoidArm.RIGHT;
            if(!upper && !s.usesSupport())continue;
            ModelPart part=right?model.rightArm:model.leftArm;
            Vec3 target=body.sword.hand(upper,dominant(actor));
            if(sweep>0) {
                // Keep the main fist on the rotating hilt. The other fist leaves the
                // tip in the horizontal pose so it never follows the sword upwards.
                var start=upper?SwordProjection.mainWrist(weight>0?body.sword:horizontal)
                        :SwordProjection.supportWrist(horizontal,t);
                var wrist=SwordCarry.wrist(body.model,arm).lerp(start,sweep);
                target=wrist.lerp(target,upper?weight:s.joined());
            } else if(!upper)target=SwordCarry.wrist(body.model,arm).lerp(target,s.joined());
            part.resetPose();
            if(sockets!=null)sockets.place(part);
            else {
                part.z+=shift-part.x*Mth.sin(turn);
                part.x*=Mth.cos(turn);
                part.y+=settle-lift;
            }
            SwordArms.aim(part,target);
            (right?body.model.rightSleeve:body.model.leftSleeve).copyFrom(part);
        }
    }

    private static void braceLeg(ModelPart leg,float shift,float still,float foot) {
        leg.z+=shift;
        leg.xRot+=(float)Math.asin((foot-shift*still)/12);
    }

    public static boolean replacesHandItem(LivingEntity actor,HumanoidArm arm) {
        if(VaultHands.replaces(actor,arm))return true;
        if(arm==actor.getMainArm())return actor instanceof AbstractClientPlayer && SpellNet.relic(actor.getMainHandItem())!=null;
        return body!=null && body.actor==actor && body.state.usesSupport();
    }
    public static void projectionLayer(LivingEntity actor,PlayerModel<?> model,PoseStack poses,
                                       MultiBufferSource buffers,int light,float partial) {
        if(body!=null && body.actor==actor && body.sword!=null)body.state.render(poses,buffers,light,body.sword);
        else PalmCasting.body(actor,model,poses,buffers,light,partial);
    }
    @SubscribeEvent public static void hand(RenderHandEvent e) {
        var game=Minecraft.getInstance();
        if(game.player==null)return;
        var actor=game.player;
        Casting s=casting(actor,e.getPartialTick());
        if(s==null)return;
        if(e.getHand()!=InteractionHand.MAIN_HAND){if(s.usesSupport())e.setCanceled(true);return;}
        if(!e.getItemStack().isEmpty() && SpellNet.relic(e.getItemStack())==null)return;
        e.setCanceled(true);
        double weight=s.weight();
        // A new sword starts at the outstretched fist. Reusing an item starts at
        // the resting sword pose. Keep the origin through the slot update.
        double projected=s.projected() ? s.visible : 0;
        float idle=(float)((1-weight)*(1-projected));
        var camera=game.gameRenderer.getMainCamera();
        var world=authored(actor,s,e.getPartialTick(),true);
        var cast=new SwordRelic.Pose(viewVector(world.grip().subtract(camera.getPosition()),camera),
                viewVector(world.axis(),camera),viewVector(world.cross(),camera),world.units());
        var sword=cast;
        if(weight<1){
            var from=SwordCarry.eyes(actor.getMainArm(),idle*e.getSwingProgress(),idle*e.getEquipProgress(),projected,s.sweepTime());
            var pivot=cast.fromCarry(from,weight);
            double lift=s.grip().arc(s.held)*s.visible*(1-.8*projected);
            sword=new SwordRelic.Pose(pivot.grip().add(0,lift,0),pivot.axis(),pivot.cross(),pivot.units());
        }
        var mat=e.getPoseStack();int light=e.getPackedLight();
        mat.pushPose();
        float projection=(float)Mth.lerp(weight,1,1/handFovRatio);
        mat.scale(projection,projection,1);
        if((weight>0 || projected>0) && !actor.isInvisible())for(HumanoidArm arm:HumanoidArm.values()) {
            boolean upper=arm==actor.getMainArm();
            if(!upper && !s.usesSupport())continue;
            int side=arm==HumanoidArm.RIGHT?1:-1;
            Vec3 palm=sword.hand(upper,new Vec3(actor.getMainArm()==HumanoidArm.RIGHT?1:-1,0,0));
            if(upper) {
                // Leave the near guard wing clear of the first fist as the grip materializes.
                var center=sword.grip().add(sword.axis().scale(.038*sword.units()));
                if(projected>0 && weight<1)
                    center=center.lerp(SwordProjection.mainWrist(sword).add(0,-.068,-.018),projected);
                palm=SwordArms.centered(center,arm).lerp(palm,weight);
            } else {
                var rest=new Vec3(.47*side,-.69,-.55);
                if(projected>0 && weight<1)
                    rest=rest.lerp(SwordProjection.trace(sword,rest,s.sweepTime(),side),projected);
                palm=SwordArms.centered(rest,arm).lerp(palm,s.joined());
            }
            int handLight=s.charge()>.01?SwordRelic.lit(light,s.charge()*.82):light;
            SwordArms.drawViewArm(mat,e.getMultiBufferSource(),handLight,actor,arm,palm);
        }
        s.render(mat,e.getMultiBufferSource(),light,sword);
        mat.popPose();
    }

    @SubscribeEvent public static void terrain(net.neoforged.neoforge.event.level.ChunkEvent.Load event) {
        if(event.getLevel()!=level
                || !(event.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk chunk))return;
        int tick=Minecraft.getInstance().levelRenderer.getTicks();
        bed.invalidate(chunk.getPos());
        for(var f:flights) {
            double elapsed=f.age(tick,1)-f.beam.form().impactTick;
            if(elapsed>=0)bed.accept(chunk,f.beam,tick,elapsed);
        }
    }

    @SubscribeEvent public static void world(RenderLevelStageEvent e) {
        // Clouds are drawn after particles. Draw the transparent wake after the clouds,
        // still against world depth, so distant squares cannot punch holes in a nearby arc.
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_WEATHER)return;
        var game=Minecraft.getInstance();
        float partial=e.getPartialTick().getGameTimeDeltaPartialTick(false);
        double time=sync(partial);
        SwordAtmosphere.begin(level);
        if(level==null || game.player==null)return;
        Vec3 camera=e.getCamera().getPosition();
        boolean first=game.getCameraEntity()==game.player && game.options.getCameraType().isFirstPerson();
        handFovRatio=game.gameRenderer.getProjectionMatrix(70).m11()/e.getProjectionMatrix().m11();
        RhongoEffects.world(game,e.getPoseStack().last().pose(),camera,partial);
        List<SwordSignal> remote=new ArrayList<>();
        for(var signal:SwordSignal.observers(level.getGameTime()))if(signal.started()>=0 && time>=signal.started())remote.add(signal);
        Casting local=casting(game.player,partial);
        boolean localActive=local!=null && local.active() && local.visible>=1 && local.release<0;
        // Large blasts can finish before the last ring of underground geometry uploads.
        bed.draw(game,e.getPoseStack().last().pose(),camera,game.levelRenderer.getTicks(),e.getFrustum());
        boolean melee=SwordCut.playing(time);
        var hits=SwordCut.bursts(time);
        if(!localActive && !melee && hits.isEmpty() && remote.isEmpty() && flights.isEmpty())return;
        var mesh=new RitualMesh(game.renderBuffers().bufferSource(),e.getPoseStack().last().pose(),Vec3.ZERO,FORWARD,1);
        var detail=game.options.particles().get();
        for(var burst:hits)SwordImpacts.draw(mesh,burst,time-burst.start(),camera,detail,
                first && burst.hit().actor()==game.player.getId());
        if(melee)for(var actor:level.players()) {
            if(actor.isInvisibleTo(game.player) || actor.position().distanceToSqr(camera)>96*96)continue;
            Casting swing=actor==game.player?local:casting(actor,partial);
            if(swing==null || swing.stroke==null)continue;
            var basis=meleeBasis(actor,partial,first && actor==game.player);
            var stroke=swing.stroke;
            long start=Math.round(time-stroke.age());
            // The sword continues with the arms. A released wave must not turn or
            // slide sideways with the wielder afterwards.
            var launch=launches.get(actor);
            if(launch==null || launch.start!=start) {
                var aim=actor.getViewVector(partial);
                var side=basis.side().subtract(aim.scale(aim.dot(basis.side()))).normalize();
                launch=new Launch(start,actor.getEyePosition(partial),aim,side);
                if(stroke.age()>=stroke.move().impact)launches.put(actor,launch);
            }
            SwordplayTrails.draw(mesh,basis,swing.dark(),stroke,camera,launch.eye,launch.aim,launch.side,detail);
        }
        if(melee)SwordWake.finish();
        if(localActive) field(mesh,game.player,local,first,partial,time,camera,local.form.range(local.held));
        for(var signal:remote) {
            double held=time-signal.started();
            Casting s=new Casting(signal.form(),held,-1,1,null);
            if(level.getEntity(signal.actor()) instanceof AbstractClientPlayer actor)
                field(mesh,actor,s,false,partial,time,camera,s.form.range(s.held));
            else {
                Vec3 forward=Vec3.directionFromRotation(0,signal.yaw());
                Vec3 guard=signal.feet().add(forward.scale(.2)).add(0,2.06,0).subtract(camera);
                SwordLight.held(mesh,s.form,signal.feet().subtract(camera),guard,UP,forward,held,-1,time,s.form.range(s.held),1,1);
            }
        }
        for(Playback flight:flights) {
            SwordBeam beam=flight.beam;
            var source=level.getEntity(beam.casterId());
            AbstractClientPlayer actor=source instanceof AbstractClientPlayer p?p:null;
            boolean view=first && actor==game.player;
            // A release can arrive before this client's partial tick reaches the server stamp.
            // Keep the charged blade on screen during that interval.
            double r=flight.age(game.levelRenderer.getTicks(),partial),age=SwordForm.energyBeat(r-beam.form().impactTick);
            double strokeTime=beam.releasedAt()+r;
            if(r==0 && localActive && actor==game.player)continue;
            double reach=beam.origin().distanceTo(beam.end());
            if(Double.isNaN(flight.chargedFor))flight.chargedFor=heldAtRelease(beam,actor==game.player);
            Casting cut=new Casting(beam.form(),flight.chargedFor,r,1,beam);
            double strike=r-beam.form().impactTick;
            if(strike>=-.55 && strike<15)
                SwordPressure.downstroke(mesh,beam.origin().add(0,-1.62,0).subtract(camera),
                        beam.end().subtract(beam.origin()),strike,cut.dark());
            if(strike>=-2.8 && strike<9) {
                Vec3 tip=flight.tip;
                if(tip==null){
                    var impact=new Casting(beam.form(),flight.chargedFor,beam.form().impactTick,1,beam);
                    tip=actor==null?beam.origin():authored(actor,impact,partial,view).tip();
                    if(strike>=0)flight.tip=tip;
                }
                Vec3 aim=beam.end().subtract(beam.origin()).normalize();
                Vec3 contact=tip.add(aim.scale(view?2.8:.26));
                if(contact.subtract(beam.end()).dot(aim)>0)contact=beam.end();
                // A low frame rate can step over the first white exposure. Present it once while the strike is fresh.
                double exposure=!flight.contactShown && strike>=0 && strike<2.5?Math.min(.32,strike):strike;
                Vec3 upCut=UP;
                if(actor!=null) {
                    var raised=new Casting(beam.form(),flight.chargedFor,beam.form().impactTick-(cut.dark()?1.05:1.2),1,beam);
                    var lifted=authored(actor,raised,partial,view);
                    upCut=lifted.grip().add(lifted.axis().scale(5.)).subtract(contact).normalize();
                }
                Vec3 caster=!view && actor!=null && game.getCameraEntity()==actor
                        ?actor.getPosition(partial).add(0,1.14*actor.getScale(),0).subtract(camera):null;
                SwordAtmosphere.stroke(contact.subtract(camera),upCut,caster,exposure,cut.dark(),view);
                if(strike>=0)flight.contactShown=true;
            }
            if(age<1.65) {
                if(actor!=null)field(mesh,actor,cut,view,partial,strokeTime,camera,reach);
                else {
                    Vec3 dir=beam.end().subtract(beam.origin()).normalize();
                    Vec3 f=new Vec3(dir.x,0,dir.z).normalize();
                    if(f.lengthSqr()<.001)f=FORWARD;
                    var pose=SwordStance.pose(cut.frame(),SwordStance.bodyGrip(cut.frame()),new Vec3(0,dir.y*reach+1.62,Math.hypot(dir.x,dir.z)*reach),true);
                    Vec3 axis=inBasis(pose.axis(),f.cross(UP),f),edge=inBasis(pose.cross(),f.cross(UP),f);
                    Vec3 feet=beam.origin().add(0,-1.62,0).subtract(camera);
                    SwordLight.held(mesh,cut.form,feet,feet.add(inBasis(pose.grip(),f.cross(UP),f)).add(axis.scale(.20)),
                            axis,edge,cut.held,cut.release,strokeTime,reach,1,1);
                }
            }
            if(beam.form()==SwordForm.MORGAN)SwordLight.distant(mesh,beam.origin().subtract(camera),age);
            if(age<0)continue;
            if(flight.discharge==null) {
                if(flight.tip==null) {
                    var impact=new Casting(beam.form(),beam.form().chargeTicks,beam.form().impactTick,1,beam);
                    flight.tip=actor==null?beam.origin():authored(actor,impact,partial,view).tip();
                }
                flight.discharge=new SwordDischarge(level,actor!=null?actor:game.player,beam,flight.tip);
            }
            Vec3 liveTip=actor!=null && age<3 ? authored(actor,cut,partial,view).tip() : null;
            flight.discharge.draw(mesh,camera,age,liveTip);
            if(age>=1.65 && r-beam.form().impactTick<18)
                SwordPressure.charge(mesh,beam.origin().subtract(camera).add(0,-1.62,0),beam.form(),
                        flight.chargedFor,r,1);
        }
        mesh.finish();
        SwordWake.finish();
    }
    private static Playback eyeStroke() {
        var game=Minecraft.getInstance();
        if(game.level!=level || game.player==null || game.getCameraEntity()!=game.player
                || !game.options.getCameraType().isFirstPerson())return null;
        return latest(game.player.getId());
    }
    @SubscribeEvent public static void landingTremor(ViewportEvent.ComputeCameraAngles event) {
        var game=Minecraft.getInstance();
        float partial=(float)event.getPartialTick();
        sync(partial);
        if(level==null || event.getCamera().getEntity()==null)return;
        double preference=game.options.damageTiltStrength().get();
        if(preference<=0)return;
        Vec3 eye=event.getCamera().getEntity().getEyePosition(partial);
        Vec3 motion=Vec3.ZERO;
        if(game.player!=null && game.getCameraEntity()==game.player && game.options.getCameraType().isFirstPerson()) {
            double now=level.getGameTime()+(double)partial;
            for(var burst:SwordCut.bursts(now))if(burst.hit().actor()==game.player.getId())
                motion=motion.add(SwordImpacts.kick(burst.hit(),now-burst.start(),
                        game.player.getMainArm()==HumanoidArm.RIGHT?1:-1));
        }
        for(var f:flights) {
            Vec3 a=SwordTremor.angles(f.beam,f.age(game.levelRenderer.getTicks(),partial),eye,event.getYaw());
            if(a!=Vec3.ZERO)motion=motion.add(a);
        }
        if(motion==Vec3.ZERO)return;
        motion=SwordTremor.limit(motion,preference);
        event.setPitch(event.getPitch()+(float)motion.x);
        event.setYaw(event.getYaw()+(float)motion.y);
        event.setRoll(event.getRoll()+(float)motion.z);
    }
    @SubscribeEvent public static void recoil(ViewportEvent.ComputeCameraAngles event) {
        var flight=eyeStroke();
        if(flight==null)return;
        var game=Minecraft.getInstance();
        var beam=flight.beam;
        double t=flight.age(game.levelRenderer.getTicks(),event.getPartialTick())-beam.form().impactTick;
        if(t< -5 || t>9)return;
        double scale=game.options.damageTiltStrength().get()*(beam.form()==SwordForm.MORGAN?1.19:1.);
        double brace=RitualFrame.smooth((t+5)/3.)*(1-RitualFrame.smooth((t+2.0)/2.));
        double fall=RitualFrame.smooth((t+1.65)/2.45)*(1-RitualFrame.smooth((t-.85)/2.55));
        double spring=RitualFrame.smooth((t-1.65)/2.0)*(1-RitualFrame.smooth((t-3.65)/5.35));
        float handed=game.player.getMainArm()==HumanoidArm.RIGHT?1f:-1f;
        event.setPitch(event.getPitch()+(float)((-2.5*brace+6.7*fall-1.8*spring)*scale));
        event.setRoll(event.getRoll()+handed*(float)((1.14*brace-2.0*fall+.55*spring)*scale));
    }
    @SubscribeEvent public static void lens(ViewportEvent.ComputeFov event) {
        if(!event.usedConfiguredFov())return;
        var flight=eyeStroke();
        if(flight==null)return;
        var game=Minecraft.getInstance();
        double t=flight.age(game.levelRenderer.getTicks(),event.getPartialTick())-flight.beam.form().impactTick;
        if(t< -5 || t>8)return;
        double brace=RitualFrame.smooth((t+5)/3.)*(1-RitualFrame.smooth((t+1.6)/1.8));
        double kick=RitualFrame.smooth((t+.85)/1.65)*(1-RitualFrame.smooth((t-.82)/7.1));
        double scale=game.options.fovEffectScale().get()*(flight.beam.form()==SwordForm.MORGAN?1.16:1.);
        event.setFOV(event.getFOV()*(1+(-.046*brace+.105*kick)*scale));
    }
    private static void field(RitualMesh m,AbstractClientPlayer actor,Casting s,boolean eyes,float partial,
                              double time,Vec3 camera,double reach) {
        if(eyes && s.release<s.form.impactTick-2)SwordAtmosphere.aim(s.form,s.held,s.release,partial,camera);
        var pose=authored(actor,s,partial,eyes);
        Vec3 guard=pose.grip().add(pose.axis().scale(.20*pose.units())).subtract(camera);
        if(s.beam!=null)reach=guard.distanceTo(s.beam.end().subtract(camera));
        SwordLight.held(m,s.form,actor.getPosition(partial).subtract(camera),guard,pose.axis(),pose.cross(),
                s.held,s.release,time,reach,s.visible,pose.units());
        if(s.release>0 && s.release<s.form.impactTick+4)
            sweep(m,actor,s,eyes,partial,camera,reach);
        if(!s.dark() && s.beam!=null) {
            double contact=s.release-s.form.impactTick;
            double heat=RitualFrame.smooth((contact+2.2)/1.8)*(1-RitualFrame.smooth((contact-.4)/3.1));
            if(heat>.005) {
                Vec3 tip=pose.tip().subtract(camera);
                m.shaft(guard,tip,.045,.105,0xffffd0,(int)(203*heat),(int)(249*heat));
                Vec3 direction=s.beam.end().subtract(pose.tip());
                Vec3 front=tip.add(direction.normalize().scale(Math.min(direction.length(),.15+2.4*heat)));
                Vec3 lip=tip.lerp(front,.62).add(0,.36*heat,0);
                m.shaft(tip,lip,.07,.22,0xffd155,(int)(248*heat),(int)(239*heat));
                m.shaft(lip,front,.21,.026,0xffffcf,(int)(250*heat),0);
                m.spark(lip,eyes?.29:.53,0xffd267,(int)(187*heat));
            }
        }
    }

    // The wake is made from the actual orientations the blade has already crossed.
    // Texture time is measured from the moving edge, so the airborne paint dies behind it.
    private static void sweep(RitualMesh mesh, AbstractClientPlayer actor, Casting cast, boolean eyes,
                              float partial, Vec3 camera, double reach) {
        double now = cast.release;
        double load = RitualFrame.smooth((now-cast.form.impactTick+4.8)/3.8);
        double persistence = (cast.dark() ? .87 : 1.05) + .40*load;
        double first = Math.max(cast.dark()?3.6:4, now - persistence);
        double last = Math.min(now, cast.form.impactTick);
        if (last <= first) return;

        Vec3[] previous = null;
        double previousLag = 0;
        int poses = 7, bands = 6;
        for (int j = 0; j <= poses; j++) {
            double sample = first + (last - first) * j / poses;
            double lag = (now - sample) / persistence;
            var history = new Casting(cast.form, cast.held, sample, cast.visible, cast.beam);
            var blade = authored(actor, history, partial, eyes);
            Vec3 guard = blade.grip().subtract(camera).add(blade.axis().scale(.20 * blade.units()));
            double metal = (SwordRelic.Pose.bladeLengthAt(12) - .20) * blade.units();
            double length = SwordLight.litLength(cast.form, cast.held, sample, metal, reach);
            double tip = Math.min(length, metal);
            Vec3[] row = new Vec3[bands + 1];
            for (int k = 0; k <= bands; k++) {
                double u = k / (double) bands;
                double radial = tip + (length - tip) * (u * (.58 + .42 * u));
                row[k] = guard.add(blade.axis().scale(radial));
                if (previous != null && k > 0) {
                    double winding = RitualFrame.smooth((sample - .35) / 2.1) * cast.visible;
                    boolean painted = SwordWake.slash(mesh.transform(), previous[k-1], previous[k],
                            row[k], row[k-1], (k-1) / (double) bands, u, previousLag, lag,
                            now / cast.form.impactTick, cast.dark(), SwordLight.alpha(249 * winding));
                    if (!painted && k == bands && lag < .45)
                        mesh.shaft(previous[k], row[k], .08, .14, cast.dark() ? 0xffb9e8 : 0xffefac,
                                SwordLight.alpha(130 * winding), SwordLight.alpha(172 * winding));
                }
            }
            previous = row;
            previousLag = lag;
        }
    }
}
