package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.explosion.ExplosionCast;
import dev.cleavetime.explosion.ExplosionScene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.EntityBoundSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

@EventBusSubscriber(modid=CleaveTime.ID,value=Dist.CLIENT)
public final class ExplosionCaster {
    private static LocalPlayer voiced;
    private static long started=-1;
    private static EntityBoundSoundInstance arraySound;
    private static ExplosionCast current(LivingEntity actor) {
        return actor==null ? null : ExplosionCast.get(actor.level(),actor.getUUID());
    }
    @SubscribeEvent public static void listen(ClientTickEvent.Post e) {
        var game=Minecraft.getInstance(); var player=game.player;
        var cast=current(player);
        long start=cast!=null && cast.stage()==ExplosionCast.Stage.CHANT && game.level.getGameTime()>=cast.opened() ? cast.opened() : -1;
        if (voiced==player && started==start) return;
        if (arraySound!=null) game.getSoundManager().stop(arraySound);
        voiced=player; started=start; arraySound=null;
        if (start<0 || player.level().getGameTime()-start>10) return;
        arraySound=new EntityBoundSoundInstance(CleaveTime.EXPLOSION_ARRAY.get(),SoundSource.PLAYERS,.85f,1,player,player.getRandom().nextLong());
        game.getSoundManager().play(arraySound);
    }
    private record Pose(double lift,double drive) {}
    private static Pose pose(LivingEntity actor,float partial) {
        var c=current(actor);
        if (c==null) return null;
        double now=actor.level().getGameTime()+partial, t=now-c.changed();
        if (c.stage()==ExplosionCast.Stage.RELEASE) {
            if (t>=21) return null;
            return new Pose(1-ExplosionScene.ease(t/4), (1-ExplosionScene.ease((t-5)/16))*ExplosionScene.ease(t/2.3));
        }
        double lift=ExplosionScene.ease((now-c.opened())/58);
        return new Pose(lift*(c.stage()==ExplosionCast.Stage.CANCEL?1-ExplosionScene.ease(t/8):1),0);
    }
    static void grip(PoseStack stack, LocalPlayer player, HumanoidArm arm, float partial) {
        var p=pose(player,partial);
        if (p==null || arm!=player.getMainArm()) return;
        int side=arm==HumanoidArm.RIGHT?1:-1;
        stack.translate(side*(-.18*p.lift-.28*p.drive),.13*p.lift-.16*p.drive,-.16*p.drive);
        stack.mulPose(Axis.XP.rotationDegrees((float)(-15*p.lift+26*p.drive)));
        stack.mulPose(Axis.ZP.rotationDegrees((float)(side*(-12*p.lift+16*p.drive))));
    }
    public static void poseBody(PlayerModel<?> m,LivingEntity actor,float partial) {
        var p=pose(actor,partial);
        if (p==null) return;
        boolean left=actor.getMainArm()==HumanoidArm.LEFT;
        var hand=left?m.leftArm:m.rightArm; var other=left?m.rightArm:m.leftArm;
        double hold=Math.max(p.lift,p.drive);
        hand.xRot+=(float)((-1.95+m.head.xRot-hand.xRot)*hold+.63*p.drive);
        hand.zRot+=(float)((left?1:-1)*(.31*p.lift+.12*p.drive));
        other.xRot-=(float)(.74*p.lift+.42*p.drive);
        m.leftSleeve.copyFrom(m.leftArm); m.rightSleeve.copyFrom(m.rightArm);
    }
    @SubscribeEvent public static void recoil(ViewportEvent.ComputeCameraAngles e) {
        var game=Minecraft.getInstance();
        if (game.getCameraEntity()!=game.player || !game.options.getCameraType().isFirstPerson()) return;
        if (game.player==null) return;
        for (var c:ExplosionCast.visible(game.level)) {
            if (c.stage()!=ExplosionCast.Stage.RELEASE || !c.owner().equals(game.player.getUUID())) continue;
            double t=game.level.getGameTime()+e.getPartialTick()-c.changed()-ExplosionCast.IMPACT;
            if (t<0 || t>18) continue;
            double strength=(1-ExplosionScene.ease(t/18))*game.options.damageTiltStrength().get();
            e.setPitch(e.getPitch()+(float)(Math.cos(t*1.16)*2.15*strength));
            e.setRoll(e.getRoll()+(float)(Math.sin(t*.94)*1.25*strength));
        }
    }
}
