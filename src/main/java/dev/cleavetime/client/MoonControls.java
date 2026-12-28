package dev.cleavetime.client;

import dev.cleavetime.moon.MoonPath;
import dev.cleavetime.moon.MoonSignal;
import dev.cleavetime.moon.MoonSignal.Command;
import dev.cleavetime.net.SpellNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

public final class MoonControls {
    private static boolean jumpDown, paddled;
    private static int previousForward, previousLeft, correction;
    static MoonPath.Pool pool;
    static MoonPath.Aim aim;
    private static int counter, lastCaster=-1;
    private static long lastCast;

    static void reset() {
        MoonSignal.on(null);
        MoonPose.observe(null);
        jumpDown=false;
        correction=0;
        paddled=false;
        lastCaster=-1;
        pool=null;
        aim=null;
    }
    static MoonSignal riding(LivingEntity p) {
        if (p==null) return null;
        for (var river:MoonSignal.on(p.level()).values()) if (river.rider(p.getId())!=null) return river;
        return null;
    }
    static MoonSignal held(LivingEntity p) {
        var signal=MoonSignal.on(p.level()).get(p.getId());
        return signal!=null && signal.stage()==MoonSignal.Stage.HOLD?signal:null;
    }
    private static MoonSignal entrance(Minecraft game) {
        var p=game.player;
        if (p==null || !p.isAlive() || p.isSpectator() || !p.mayBuild() || p.getAbilities().flying || p.isPassenger()
                || p.isFallFlying() || game.screen!=null || StaffControls.channeling() || riding(p)!=null) return null;
        MoonSignal best=null;
        for (var river:MoonSignal.on(p.level()).values()) {
            if (!river.open() || river.caster()==lastCaster && river.cast()==lastCast
                    || p.level().getGameTime()-river.since()>=MoonPath.JOIN
                    || river.caster()==p.getId() || !river.path().entrance(p)) continue;
            if (best==null || p.distanceToSqr(river.path().start())<p.distanceToSqr(best.path().start())) best=river;
        }
        return best;
    }
    // Intercept only a fresh, physical press over a visible entrance, before vanilla leaves the bank.
    public static boolean jump(LivingEntity actor) {
        Minecraft game=Minecraft.getInstance();
        if (actor!=game.player) return false;
        if (riding(actor)!=null) return true;
        if (jumpDown || !game.options.keyJump.isDown()) return false;
        MoonSignal s=entrance(game);
        if (s==null) return false;
        jumpDown=true;
        StaffControls.sendCurrentRotation(game);
        PacketDistributor.sendToServer(new MoonSignal.Input(s.caster(),s.cast(),Command.JOIN,0,0));
        return true;
    }
    public static boolean travel(LivingEntity p) {
        if (p!=Minecraft.getInstance().player) return false;
        MoonSignal s=riding(p);
        if (s==null || !p.isAlive() || p.isPassenger() || p.isFallFlying()) return false;
        Vec3 target=MoonSignal.step(s);
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance=0;
        if (target!=null) {
            Vec3 delta=target.subtract(p.position());
            if (delta.lengthSqr()<16) p.move(MoverType.SELF,delta.scale(Math.min(1,.48/Math.max(.001,delta.length()))));
        }
        return true;
    }
    static void tick(Minecraft game) {
        MoonSignal.expire(game.level);
        MoonPose.observe(game.level);
        var p=game.player;
        if (p==null) return;
        jumpDown=game.options.keyJump.isDown();
        pool=null;
        aim=null;
        MoonSignal s=riding(p);
        if (s==null) {
            counter=0;
            paddled=false;
            if (game.screen==null && StaffControls.holding(game) && StaffControls.activeMode(game)==SpellNet.Mode.MOON) {
                var held=held(p);
                if (held==null) {
                    pool=MoonPath.pool(p);
                    // Give feedback on a missed cast, never for just looking around after landing.
                    correction=pool!=null?0:StaffControls.channeling()?20:Math.max(0,correction-1);
                } else {
                    correction=0;
                    if (p.level().getGameTime()-held.since()>=MoonPath.SCOOP) aim=MoonPath.aim(p,p.position());
                }
            } else correction=0;
            return;
        }
        correction=0;
        lastCaster=s.caster();
        lastCast=s.cast();
        var keys=game.options;
        boolean stop=keys.keyShift.isDown() || game.screen!=null || !game.isWindowActive();
        int forward=(keys.keyUp.isDown()?1:0)-(keys.keyDown.isDown()?1:0);
        int left=(keys.keyRight.isDown()?1:0)-(keys.keyLeft.isDown()?1:0);
        if (forward!=0 || left!=0) paddled=true;
        if (counter++%5==0 || forward!=previousForward || left!=previousLeft || stop)
            PacketDistributor.sendToServer(new MoonSignal.Input(s.caster(),s.cast(),stop?Command.EXIT:Command.PADDLE,forward,left));
        previousForward=forward;
        previousLeft=left;
    }
    static boolean hint(GuiGraphics gui,Minecraft game) {
        var p=game.player;
        var s=riding(p);
        Component message;
        if (s!=null) {
            if (paddled || p.level().getGameTime()-s.rider(p.getId()).joined()>=40) return true;
            message=Component.translatable("hud.cleavetime.moon_swim",game.options.keyUp.getTranslatedKeyMessage(),
                    game.options.keyShift.getTranslatedKeyMessage());
        } else if (entrance(game)!=null) {
            message=Component.translatable("hud.cleavetime.moon_join",game.options.keyJump.getTranslatedKeyMessage());
        } else if (StaffControls.holding(game) && StaffControls.activeMode(game)==SpellNet.Mode.MOON) {
            var held=held(p);
            if (held==null && ((pool==null && correction==0) || MoonSignal.on(p.level()).containsKey(p.getId()))) return true;
            String key=held==null ? !p.onGround() || !MoonPath.safe(p,p.position()) ? "bank" : pool==null?"water":"scoop"
                    : p.level().getGameTime()-held.since()<MoonPath.SCOOP?"scoop"
                    : aim==null?"aim":aim.open()?"throw":"blocked";
            message=Component.translatable("hud.cleavetime.moon_"+key);
        } else return false;
        RelicText.hint(gui,game.font,message.getVisualOrderText(),gui.guiWidth()/2,gui.guiHeight()-55,0x89edff);
        return true;
    }
}
