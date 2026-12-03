package dev.cleavetime.mixin;

import dev.cleavetime.client.RhoAiasEffects;
import dev.cleavetime.ward.WardGeometry;
import dev.cleavetime.ward.WardPose;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class WardCameraMixin {
    @Shadow public abstract Vec3 getPosition();
    @Shadow public abstract float getYRot();
    @Shadow public abstract float getXRot();
    @Shadow public abstract float getRoll();
    @Shadow protected abstract void setPosition(Vec3 pos);
    @Shadow protected abstract void setRotation(float yaw,float pitch,float roll);
    @Inject(method="setup",at=@At("TAIL"))
    private void cleavetime$wardFraming(BlockGetter world, Entity actor, boolean detached, boolean reversed,
                                        float partial,CallbackInfo ci) {
        var game=Minecraft.getInstance();
        if(!detached || reversed || game.player==null || actor!=game.player) return;
        var stance=RhoAiasEffects.stance(game.player,partial);
        if(stance==null) return;
        Vec3 eye=actor.getEyePosition(partial), aim=actor.getViewVector(partial);
        double mix=stance.cast()*game.options.screenEffectScale().get()*(1-WardGeometry.ease(Math.abs(aim.y),.70,.95));
        if(mix<.001) return;
        int hand=game.player.getMainArm()==HumanoidArm.RIGHT ? 1 : -1;
        var shot=WardPose.rear(eye,aim,hand,4.05+.13*stance.pressure());
        Vec3 step=getPosition().lerp(shot.eye(),mix).subtract(eye);
        double length=step.length(),clip=1;
        if(length>.001) for(int i=0;i<8;i++) {
            Vec3 from=eye.add((i%2-.5)*.19,((i/2)%2-.5)*.19,((i/4)%2-.5)*.19);
            var hit=world.clip(new ClipContext(from,from.add(step),ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,actor));
            if(hit.getType()!=HitResult.Type.MISS) clip=Math.min(clip,Math.max(0,(hit.getLocation().distanceTo(from)-.055)/length));
        }
        setPosition(eye.add(step.scale(clip)));
        double tilt=stance.pressure()*game.options.damageTiltStrength().get();
        float pitch=(float)Math.toDegrees(-Math.asin(shot.look().y)),yaw=(float)Math.toDegrees(Math.atan2(-shot.look().x,shot.look().z));
        setRotation(Mth.rotLerp((float)mix,getYRot(),yaw),Mth.lerp((float)mix,getXRot(),pitch)-(float)tilt,
                getRoll()+(float)(tilt*.72*hand));
    }
}
