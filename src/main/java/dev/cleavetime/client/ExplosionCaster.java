package dev.cleavetime.client;

import net.minecraft.world.phys.Vec3;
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
    record Pose(double lift,double drive,double material) {}
    static Pose pose(LivingEntity actor,float partial) {
        var c=current(actor);
        if (c==null || !actor.isAlive() || !actor.getMainHandItem().isEmpty()
                || actor==Minecraft.getInstance().player && dev.cleavetime.net.SpellNet.clientState().mode()!=dev.cleavetime.net.SpellNet.Mode.EXPLOSION)return null;
        double now=actor.level().getGameTime()+partial, t=now-c.changed();
        if (c.stage()==ExplosionCast.Stage.RELEASE) {
            if (t>=21) return null;
            return new Pose(1-ExplosionScene.ease(t/21), (1-ExplosionScene.ease((t-5)/16))*ExplosionScene.ease(t/2.3),
                    1-ExplosionScene.ease((t-11)/10));
        }
        boolean cancel=c.stage()==ExplosionCast.Stage.CANCEL;
        double material=Math.clamp(1+((cancel?c.changed():now)-c.opened())/ExplosionCast.PROJECTION,0,1);
        double fade=cancel?1-ExplosionScene.ease(t/ExplosionCast.CANCEL_TAIL):1;
        return new Pose(ExplosionScene.ease(material*1.68)*fade,0,material*fade);
    }
    static SwordRelic.Pose inHand(Pose p,int sign){
        Vec3 axis=new Vec3(.52*sign,.83-.35*p.drive,-.18-.47*p.drive).normalize();
        Vec3 edge=axis.cross(new Vec3(.78*sign,-.36,-.60)).scale(sign);
        return new SwordRelic.Pose(new Vec3((.45-.20*p.lift-.15*p.drive)*sign,-.46+.06*p.lift,-.86-.20*p.drive),axis,edge);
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
