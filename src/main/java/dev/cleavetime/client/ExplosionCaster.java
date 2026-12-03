package dev.cleavetime.client;

import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import com.mojang.math.Axis;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.explosion.ExplosionCast;
import dev.cleavetime.explosion.ExplosionScene;
import dev.cleavetime.explosion.ExplosionView;
import dev.cleavetime.net.SpellNet;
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
    private static ExplosionCast framed;
    private static long lookedAway=-1;
    private static ExplosionCast current(LivingEntity actor) {
        return actor==null ? null : ExplosionCast.get(actor.level(),actor.getUUID());
    }
    @SubscribeEvent public static void listen(ClientTickEvent.Post e) {
        var game=Minecraft.getInstance(); var player=game.player;
        var cast=current(player);
        if (cast==null || voiced!=player || framed==null || cast.opened()!=framed.opened()
                || cast.stage()==ExplosionCast.Stage.RELEASE && framed.stage()!=cast.stage()) {
            framed=cast;
            lookedAway=-1;
        }
        if (cast!=null && lookedAway<0 && (framed.forward().dot(player.getLookAngle())<.9945
                || !player.getMainHandItem().is(CleaveTime.STAFF.get())
                || SpellNet.clientState().mode()!=SpellNet.Mode.EXPLOSION)) {
            lookedAway=player.level().getGameTime();
        }
        long start=cast!=null && cast.stage()==ExplosionCast.Stage.CHANT ? cast.opened() : -1;
        if (voiced==player && started==start) return;
        if (arraySound!=null) game.getSoundManager().stop(arraySound);
        voiced=player; started=start; arraySound=null;
        if (start<0 || player.level().getGameTime()-start>10) return;
        arraySound=new EntityBoundSoundInstance(CleaveTime.EXPLOSION_ARRAY.get(),SoundSource.PLAYERS,.85f,1,player,player.getRandom().nextLong());
        game.getSoundManager().play(arraySound);
    }
    private static ExplosionView.Arms pose(LivingEntity actor,float partial) {
        return ExplosionView.arms(current(actor),actor.getEyePosition(partial),actor.level().getGameTime()+partial);
    }
    @SubscribeEvent public static void hand(RenderHandEvent e) {
        var game=Minecraft.getInstance();
        var player=game.player;
        if (e.getHand()!=InteractionHand.MAIN_HAND || player==null || game.getCameraEntity()!=player
                || SpellNet.clientState().mode()!=SpellNet.Mode.EXPLOSION
                || !e.getItemStack().is(CleaveTime.STAFF.get())) return;
        e.setCanceled(true);
        var p=pose(player,e.getPartialTick());
        var arm=player.getMainArm();
        int side=arm==HumanoidArm.RIGHT ? 1 : -1;
        var grip=p.grip(side);
        var mat=e.getPoseStack();
        var buffers=e.getMultiBufferSource();
        int light=SwordRelic.lit(e.getPackedLight(),.78*Math.max(p.lift()+p.drive(),p.brace()));
        mat.pushPose();
        double swing=Math.sin(Math.PI*e.getSwingProgress())*(1-p.lift())*(1-p.drive());
        mat.translate(-side*.18*swing,-.52*e.getEquipProgress()+.12*swing,-.12*swing);
        if (!player.isInvisible()) {
            SwordRelic.arm(mat,buffers,light,player,arm,p.elbow(side),grip);
        }
        mat.translate(grip.x,grip.y,grip.z);
        mat.mulPose(Axis.XP.rotationDegrees((float)(p.tilt()-26*swing)));
        mat.mulPose(Axis.ZP.rotationDegrees((float)(side*p.sweep())));
        if (side<0) mat.mulPose(Axis.YP.rotationDegrees(180));
        mat.scale(.78f,.78f,.78f);
        mat.translate(.27,.27,0);
        game.getItemRenderer().renderStatic(e.getItemStack(), ItemDisplayContext.NONE,light,
                OverlayTexture.NO_OVERLAY,mat,buffers,player.level(),player.getId());
        mat.popPose();
    }
    public static void poseBody(PlayerModel<?> m,LivingEntity actor,float partial) {
        if (!actor.getMainHandItem().is(CleaveTime.STAFF.get())) return;
        var p=pose(actor,partial);
        boolean left=actor.getMainArm()==HumanoidArm.LEFT;
        var hand=left?m.leftArm:m.rightArm; var other=left?m.rightArm:m.leftArm;
        double hold=p.lift()+p.drive();
        if (hold+p.brace()<.001) return;
        hand.xRot+=(float)((-1.95+m.head.xRot-hand.xRot)*hold+.63*p.drive()-.79*p.brace());
        hand.zRot+=(float)((left?1:-1)*(.31*p.lift()+.12*p.drive()-.48*p.brace()));
        other.xRot-=(float)(.74*p.lift()+.42*p.drive());
        m.leftSleeve.copyFrom(m.leftArm); m.rightSleeve.copyFrom(m.rightArm);
    }
    private static ExplosionView lens(Minecraft game,double partial) {
        var player=game.player;
        if (player==null || game.getCameraEntity()!=player || !game.options.getCameraType().isFirstPerson())
            return ExplosionView.STILL;
        var cast=current(player);
        if (cast==null) return ExplosionView.STILL;
        double now=player.level().getGameTime()+partial;
        var view=ExplosionView.sample(cast,player.getEyePosition((float)partial),player.getViewVector((float)partial),now);
        double tracking=lookedAway<0 ? 1 : 1-ExplosionScene.ease((now-lookedAway)/6);
        tracking*=game.options.screenEffectScale().get();
        double shake=game.options.damageTiltStrength().get();
        return new ExplosionView(view.lift()*tracking,1+(view.zoom()-1)*tracking,
                view.pitch()*shake,view.yaw()*shake,view.roll()*shake*(cast.stage()==ExplosionCast.Stage.RELEASE?1:tracking));
    }
    @SubscribeEvent public static void framing(ViewportEvent.ComputeFov e) {
        if (e.usedConfiguredFov()) e.setFOV(e.getFOV()*lens(Minecraft.getInstance(),e.getPartialTick()).zoom());
    }
    @SubscribeEvent public static void recoil(ViewportEvent.ComputeCameraAngles e) {
        var game=Minecraft.getInstance();
        var view=lens(game,e.getPartialTick());
        e.setPitch(e.getPitch()+(float)(view.pitch()-view.lift()));
        e.setYaw(e.getYaw()+(float)view.yaw());
        e.setRoll(e.getRoll()+(float)view.roll());
    }
}
