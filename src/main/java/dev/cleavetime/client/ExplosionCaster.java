package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.world.phys.Vec3;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.explosion.ExplosionCast;
import dev.cleavetime.explosion.ExplosionScene;
import dev.cleavetime.explosion.ExplosionView;
import dev.cleavetime.net.SpellNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.sounds.EntityBoundSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

@EventBusSubscriber(modid=CleaveTime.ID,value=Dist.CLIENT)
public final class ExplosionCaster {
    private static final SoundEvent FRONT=SoundEvent.createFixedRangeEvent(
            ResourceLocation.fromNamespaceAndPath(CleaveTime.ID,"explosion_front"),160);
    private static final Set<ExplosionCast> heard=new HashSet<>();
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
        // Each listener hears the boom at their own distance, even during a subsequent chant.
        if (player==null || player!=voiced) heard.clear();
        if (player!=null) {
            var visible=ExplosionCast.visible(player.level());
            heard.retainAll(visible);
            Vec3 eye=game.gameRenderer.getMainCamera().getPosition();
            for (var flight:visible) {
                if (flight.stage()!=ExplosionCast.Stage.RELEASE || heard.contains(flight)) continue;
                double age=flight.waveAge(eye,player.level().getGameTime());
                if (age<-.5) continue;
                heard.add(flight);
                if (age>6) continue;
                var at=flight.target();
                player.level().playLocalSound(at.x,at.y,at.z,FRONT,SoundSource.PLAYERS,1.35f,1,false);
            }
        }
        var cast=current(player);
        if (cast==null || voiced!=player || framed==null || cast.opened()!=framed.opened()
                || cast.stage()==ExplosionCast.Stage.RELEASE && framed.stage()!=cast.stage()) {
            framed=cast;
            lookedAway=-1;
        }
        if (cast!=null && lookedAway<0 && (framed.forward().dot(player.getLookAngle())<.9945
                || !StaffControls.holding(game)
                || StaffControls.activeMode(game)!=SpellNet.Mode.EXPLOSION)) {
            lookedAway=player.level().getGameTime();
        }
        long start=ExplosionCast.chantStart(player);
        if (voiced==player && started==start) return;
        if (arraySound!=null) game.getSoundManager().stop(arraySound);
        voiced=player; started=start; arraySound=null;
        if (start<0) return;
        arraySound=new EntityBoundSoundInstance(CleaveTime.EXPLOSION_ARRAY.get(),SoundSource.PLAYERS,.85f,1,player,player.getRandom().nextLong());
        game.getSoundManager().play(arraySound);
    }
    static ExplosionView.Arms pose(LivingEntity actor,float partial) {
        var game=Minecraft.getInstance();
        if (!actor.isAlive()) return null;
        boolean solid=actor.getMainHandItem().is(CleaveTime.EXPLOSION_STAFF.get());
        if (!solid && (!actor.getMainHandItem().isEmpty() || actor==game.player
                && (!StaffControls.holding(game) || StaffControls.activeMode(game)!=SpellNet.Mode.EXPLOSION))) return null;
        var cast=current(actor);
        if (!solid && (cast==null || cast.stage()==ExplosionCast.Stage.RELEASE
                || cast.stage()==ExplosionCast.Stage.CANCEL && cast.changed()>=cast.opened())) return null;
        var p=ExplosionView.arms(cast,actor.getEyePosition(partial),actor.level().getGameTime()+partial);
        if (solid) return new ExplosionView.Arms(p.lift(),p.drive(),p.brace(),1);
        return p.material()>0 ? p : null;
    }
    static SwordRelic.Pose inHand(ExplosionView.Arms p,int sign) {
        return new SwordRelic.Pose(p.grip(sign),p.axis(sign),new Vec3(-sign,-.09,-.29));
    }
    static boolean slim(LivingEntity actor) {
        return actor instanceof AbstractClientPlayer player && player.getSkin().model()==PlayerSkin.Model.SLIM;
    }
    // The last four texels are the fist. Use its centre in both the hand pass and the player layer.
    private static float palmX(int sign,boolean slim) {
        return -sign*(slim?.5f:1f)/16;
    }
    static void positionArm(PoseStack mat,Vec3 grip,int sign,boolean slim) {
        // Enter from the lower outer edge, so the white binding below the fist remains visible.
        Vec3 shoulder=new Vec3(1.23*sign,-.31,-.09);
        Vec3 d=grip.subtract(shoulder).normalize();
        mat.translate(grip.x,grip.y,grip.z);
        mat.mulPose(new Quaternionf().rotationTo(0,1,0,(float)d.x,(float)d.y,(float)d.z));
        mat.translate(-palmX(sign,slim),-.50,0);
    }
    static SwordRelic.Pose inWorld(ExplosionView.Arms p,PlayerModel<?> model,int sign,boolean slim) {
        PoseStack mat=new PoseStack();
        (sign>0?model.rightArm:model.leftArm).translateAndRotate(mat);
        var palm=new Vector3f(palmX(sign,slim),.50f,0);
        Vec3 grip=new Vec3(mat.last().pose().transformPosition(palm));
        // Pitch the staff with the gaze only while aiming. At rest the heel stays beside the boot.
        float pitch=(float)(-model.head.xRot*p.lift()),yaw=(float)(model.head.yRot*p.lift());
        Vec3 axis=p.bodyAxis(sign).multiply(-1,-1,1).xRot(pitch).yRot(yaw);
        Vec3 edge=new Vec3(sign,.08+.89*p.drive(),-.21).xRot(pitch).yRot(yaw);
        // Vanilla PlayerRenderer shrinks the layer to 15/16 after setting up the player.
        return new SwordRelic.Pose(grip,axis,edge,16./15);
    }
    public static void poseBody(PlayerModel<?> m,LivingEntity actor,float partial) {
        var p=pose(actor,partial);
        if (p!=null) poseArm(m,p,actor.getMainArm()==HumanoidArm.RIGHT?1:-1);
    }
    static void poseArm(PlayerModel<?> m,ExplosionView.Arms p,int sign) {
        var hand=sign>0?m.rightArm:m.leftArm;
        double hold=Math.max(p.lift(),p.drive());
        // Relaxed carry still needs a bent-forward arm so the staff never runs along the sleeve.
        hand.xRot=(float)(-.49+(m.head.xRot-.96)*hold-.12*p.drive()-.48*p.brace());
        hand.yRot=(float)(.31*sign+m.head.yRot*hold);
        hand.zRot=(float)(sign*(.22-.09*hold-.12*p.brace()));
        (sign>0?m.rightSleeve:m.leftSleeve).copyFrom(hand);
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
