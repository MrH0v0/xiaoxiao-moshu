package dev.cleavetime.client;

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
import net.minecraft.client.player.LocalPlayer;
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
        if (solid) return p.solid();
        return p.material()>0 ? p : null;
    }
    // Put the fist on the lower part of the white binding in both cameras.
    static SwordRelic.Pose heldAt(Vec3 hand,Vec3 axis,Vec3 edge) {
        double units=1.075;
        return new SwordRelic.Pose(hand.add(axis.normalize().scale(.135*units)),axis,edge,units);
    }
    static SwordRelic.Pose inHand(ExplosionView.Arms p,int sign) {
        double tilt=p.resonance().tilt();
        Vec3 axis=new Vec3(sign*(.085-.17*p.lift()-.153*p.drive()+.073*p.brace()+.35*tilt),
                .96,-.22-.097*p.drive()-.10*p.brace()+tilt);
        // Local +X opens towards the ruby. Tilt that direction with the shaft, keeping it
        // in the forward plane of the camera for either hand and the player layer.
        return heldAt(p.grip(sign),axis,new Vec3(0,axis.z,-axis.y));
    }
    public static void poseBody(PlayerModel<?> m,LivingEntity actor,float partial) {
        var p=pose(actor,partial);
        if (p==null) return;
        boolean left=actor.getMainArm()==HumanoidArm.LEFT;
        var hand=left?m.leftArm:m.rightArm;
        double hold=Math.max(p.lift(),p.drive());
        if (hold+p.brace()<.001) return;
        hand.xRot+=(float)((-1.53+m.head.xRot-hand.xRot)*hold-.10*p.drive()-.79*p.brace());
        hand.zRot+=(float)((left?1:-1)*(.22*p.lift()-.10*p.drive()-.32*p.brace()));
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
