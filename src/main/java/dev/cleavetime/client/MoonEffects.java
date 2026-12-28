package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.cleavetime.moon.MoonPath;
import dev.cleavetime.moon.MoonSignal;
import dev.cleavetime.moon.MoonSignal.Stage;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import static dev.cleavetime.client.MoonPose.ramp;
import static dev.cleavetime.client.MoonWater.Y;

@EventBusSubscriber(modid="cleavetime",value=Dist.CLIENT)
public final class MoonEffects {
    private static final Map<MoonPath,MoonWater.Showers> showers=new WeakHashMap<>();
    private static final Map<MoonPath,MoonWater.Escort> escorts=new WeakHashMap<>();
    private static final Map<MoonPath,Vec3> released=new WeakHashMap<>();
    private static final Map<MoonPath,Vec3> releasedHere=new WeakHashMap<>();

    static Vec3 cupInWorld(MoonPose.Body b,Vec3 feet,float yaw,float scale) {
        if (b.input().crouching()) feet=feet.add(0,-scale/8,0);
        return feet.add(EaStance.feetOffset(b.cup().scale(1./16),yaw,scale));
    }
    private static Vec3 palm(MoonWater water,MoonSignal r,Level level,float partial) {
        if (level.getEntity(r.caster()) instanceof LivingEntity actor) {
            var body=MoonPose.body(actor,partial);
            if (body!=null && water.self) return water.handPoint(MoonPose.viewCup(body));
            if (body!=null) return cupInWorld(body,actor.getPosition(partial),
                    Mth.rotLerp(partial,actor.yBodyRotO,actor.yBodyRot),actor.getScale());
        }
        return r.path().start().add(0,1.12,0);
    }
    private static void cupHalo(MoonWater water,MoonSignal signal,Level level,Vec3 cup) {
        if (level.getEntity(signal.caster()) instanceof LivingEntity person) {
            if (water.self) {
                water.lantern(cup,water.eye,Y,water.handRadius(),signal.phase(),1);
                return;
            }
            double radius=MoonPose.MOON_RADIUS*person.getScale()/EaStance.BODY_SCALE;
            water.halo(cup,radius,ramp(1.37,2.05,cup.distanceTo(water.eye)));
        }
    }
    static void scene(MoonWater water,MoonSignal r,Level level,float partial,MoonWater.Surface surface) {
        var path=r.path();
        water.self=r.caster()==water.viewer;
        water.aboard=water.viewer>=0 && r.stage()==Stage.RIVER && r.rider(water.viewer)!=null;
        double age=Math.max(0,water.time-r.since());
        if (r.stage()==Stage.HOLD) {
            var cup=palm(water,r,level,partial);
            var caster=level.getEntity(r.caster());
            double lift=caster==null?0:MoonTide.tension(caster.getViewVector(partial).y);
            double size=caster instanceof LivingEntity person?person.getScale()/EaStance.BODY_SCALE:1;
            MoonTide.gather(water,r.source(),path.start(),cup,r.phase(),age,lift,size);
            if (age>=8.5) cupHalo(water,r,level,cup);
            if (MoonControls.aim!=null && level.getEntity(r.caster())==Minecraft.getInstance().player)
                water.scout(MoonControls.aim);
        } else if (r.stage()==Stage.RIVER) {
            Vec3 cup=path.start();
            if (age<17) {
                var cache=water.self?releasedHere:released;
                cup=cache.get(path);
                if (cup==null || age<MoonPose.DETACH) {
                    cup=palm(water,r,level,partial);
                    if (age>=MoonPose.DETACH) cache.put(path,cup);
                }
            }
            if (age<MoonPose.DETACH) cupHalo(water,r,level,cup);
            water.heads=0;
            int wakes=0;
            for (var member:r.swimmers()) {
                var track=MoonPose.stroke(member.actor());
                if (track==null || track.river.cast()!=r.cast()) continue;
                var rider=level.getEntity(member.actor());
                if (rider instanceof LivingEntity person) {
                    var b=MoonPose.body(person,partial);
                    if (b!=null) {
                        float yaw=Mth.rotLerp(partial,person.yBodyRotO,person.yBodyRot);
                        water.swimmer(b,person.getPosition(partial),yaw,person.getScale());
                        water.stroke(path,b,track.speed);
                    }
                }
                if (!water.low || wakes<2) water.wake(path,track.distance,track.lateral,track.speed,track.phase);
                if (++wakes>=water.head.length) break;
            }
            var last=level.getEntity(r.guide(level));
            var escort=last!=null && age>3 ? escorts.computeIfAbsent(path,k->new MoonWater.Escort()) : null;
            double rear=escort==null ? -1 : escort.follow(age,path.progress(last.getPosition(partial)));
            water.launch(path,r.source(),r.phase(),age,cup,r.open() && age<MoonPath.JOIN,rear);
            if (escort!=null) water.school(path,rear,age,MoonWater.spread(age)*path.length(),escort);
        } else if (r.stage()==Stage.RAIN) {
            water.heads=0;
            water.rain(path,r.source(),r.phase(),age,showers.computeIfAbsent(path,k->new MoonWater.Showers()),surface);
        }
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc=Minecraft.getInstance();
        var level=mc.level;
        if (level==null || mc.player==null) return;
        var rivers=MoonSignal.on(level);
        var pool=MoonControls.pool;
        if (pool==null && rivers.isEmpty()) return;
        var batch=mc.renderBuffers().bufferSource();
        var type=MoonLayer.FLOW;
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double time=level.getGameTime()+(double)partial;
        var eye=event.getCamera().getPosition();
        var matrix=event.getPoseStack().last().pose();
        var buffer=batch.getBuffer(type);
        var ink=new MoonWater(buffer,matrix,eye,time,false);
        var simple=new MoonWater(buffer,matrix,eye,time,true);
        ink.light=simple.light=MoonMirror.light(level,partial);
        if (mc.getCameraEntity()==mc.player && mc.options.getCameraType().isFirstPerson()) {
            var camera=event.getCamera();
            double vertical=event.getProjectionMatrix().m11();
            ink.camera(mc.player.getId(),camera.rotation(),vertical);
            simple.camera(mc.player.getId(),camera.rotation(),vertical);
        }
        boolean minimal=mc.options.particles().get()==ParticleStatus.MINIMAL;
        if (pool!=null && !rivers.containsKey(mc.player.getId()))
            MoonMirror.pool(minimal?simple:ink,pool.center(),MoonPath.phase(level,pool.cell()),1,0,1);
        for(var r:rivers.values()) {
            double dist=eye.distanceToSqr(r.path().start());
            if (dist>96*96) continue;
            scene(minimal || dist>32*32 || ink.quads>9600 ? simple:ink,r,level,partial,from->MoonWater.ground(level,from));
        }
        MoonLayer.finish(batch,ink,simple);
    }

    static boolean pose(PlayerModel<?> m,LivingEntity actor,float partial) {
        var body=MoonPose.body(actor,partial);
        if (body==null) return false;
        SwordEffects.preserveStance(m);
        MoonPose.apply(m,body);
        return true;
    }
    static boolean palm(LivingEntity p,PlayerModel<?> model,PoseStack mat,MultiBufferSource out,float partial) {
        var b=MoonPose.body(p,partial);
        if (b==null) return false;
        // Projected relics still need their own item layer on the swimming wrist.
        if (!b.carrying()) return dev.cleavetime.net.SpellNet.relic(p.getMainHandItem())==null;
        var r=MoonSignal.on(p.level()).get(p.getId());
        if (r==null) return true;
        var ink=new MoonWater(out.getBuffer(RenderType.debugQuads()),mat.last().pose(),Vec3.ZERO,b.input().time(),false);
        var view=new Matrix4f(mat.last().pose()).invert().transformPosition(new org.joml.Vector3f());
        heldMoon(ink,model,p,b,r.phase(),new Vec3(view));
        return true;
    }
    static void heldMoon(MoonWater ink,PlayerModel<?> model,LivingEntity p,MoonPose.Body b,int phase,Vec3 view) {
        Vec3 grip=SwordCarry.wrist(model,p.getMainArm());
        if (!b.input().other()) grip=grip.lerp(SwordCarry.wrist(model,p.getMainArm().getOpposite()),.5);
        if (b.rise()<1) return;
        Vec3 center=grip.add(MoonPose.PALM_OFFSET.scale(1./16));
        ink.disk(center,view,Y.reverse(),MoonPose.MOON_RADIUS,phase,1);
    }

    static boolean hand(PoseStack mat,MultiBufferSource out,AbstractClientPlayer p,int light,float partial,
                        InteractionHand hand,ItemStack stack) {
        var b=MoonPose.body(p,partial);
        if (b==null) return false;
        boolean main=hand==InteractionHand.MAIN_HAND;
        if (!main && stack.isEmpty()) return true;
        HumanoidArm which=main?p.getMainArm():p.getMainArm().getOpposite();
        int sign=which==HumanoidArm.RIGHT?1:-1;
        int glow=SwordRelic.lit(light,.37+.28*b.rise());
        if (main && p.getOffhandItem().isEmpty()) viewArm(mat,out,p,glow,which.getOpposite(),b,-sign,ItemStack.EMPTY);
        viewArm(mat,out,p,glow,which,b,sign,stack);
        return true;
    }
    private static void viewArm(PoseStack mat,MultiBufferSource out,AbstractClientPlayer p,int light,
                                HumanoidArm arm,MoonPose.Body body,int sign,ItemStack tool) {
        var v=MoonPose.view(body,sign);
        Vec3 wrist=v.wrist();
        mat.pushPose();
        mat.translate(wrist.x,wrist.y,wrist.z);
        mat.mulPose(Axis.ZP.rotation((float)v.roll()));
        mat.translate(-wrist.x,-wrist.y,-wrist.z);
        SwordArms.drawArm(mat,out,light,p,arm,v.shoulder(),wrist,1,(float)(1+.11*body.reach()*(1-body.swim())));
        if (!tool.isEmpty()) {
            // The actual item is drawn once at this fist. Keep its handle outside the sightline.
            mat.translate(wrist.x,wrist.y+.058,wrist.z-.015);
            mat.mulPose(Axis.YP.rotationDegrees(180+sign*16));
            mat.mulPose(Axis.XP.rotationDegrees(-12));
            mat.scale(.85f,.85f,.85f);
            var mc=Minecraft.getInstance();
            var display=sign>0?ItemDisplayContext.THIRD_PERSON_RIGHT_HAND:ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
            mc.getItemRenderer().renderStatic(p,tool,display,sign<0,mat,out,p.level(),light,OverlayTexture.NO_OVERLAY,p.getId());
        }
        mat.popPose();
    }
}
