package dev.cleavetime.client;

import dev.cleavetime.net.SpellNet;
import dev.cleavetime.time.RewindMemory;
import dev.cleavetime.time.RewindScene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@EventBusSubscriber(modid = "cleavetime", value = Dist.CLIENT)
public final class TemporalEffects {
    static final double SURFACE_OFFSET = .055;
    private static ClientLevel level;
    private static SpellNet.Phase phase;
    private static int cast;
    private static double phaseStart, endSample;
    private static RitualAtmosphere.Footprints footprints;

    // A new cast can already be charging while the previous seal is collapsing or recovering.
    private record Release(SpellNet.State state, double start, double held, RitualAtmosphere.Footprints surface) {}
    private static Release release;
    private record Recovery(SpellNet.State state, double start) {}
    private static Recovery recovery;
    private static RewindScene.Coda coda;
    private static boolean snapPlayed, recoverySoundPlayed;

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        Minecraft game = Minecraft.getInstance();
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            if (recovery != null && level == game.level && level != null && game.player != null && game.screen == null) {
                double age = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false) - recovery.start;
                if (age >= 0 && age < SpellNet.RELEASE_EFFECT_TICKS) RewindExposure.apply(event, recovery.state, age);
            }
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (level != game.level) {
            RewindReflection.reset();
            coda = null;
            phase = null;
            release = null;
            recovery = null;
            footprints = null;
            level = game.level;
        }
        if (level == null || game.player == null) return;
        SpellNet.State state = SpellNet.clientState();
        double partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = level.getGameTime() + partial;
        // Consume on a world draw, before the equipped hand, world post effect and HUD.
        SpellNet.State released = game.isPaused() ? null : SpellNet.consumeRelease();
        SpellNet.State restored = game.isPaused() ? null : SpellNet.consumeRecovery();
        TemporalAudio.update(game,state,released);
        if (released != null && released.anchor() != null) {
            double start = released.releasedAt() < 0 ? now : Math.min(now,released.releasedAt());
            double held = released.castId() == cast && phase == SpellNet.Phase.READY
                    ? SpellNet.CAST_TICKS + Math.max(0, now-phaseStart) : SpellNet.CAST_TICKS;
            release = new Release(released,start,held,RitualAtmosphere.terrain(level,released.anchor(),released.facing()));
            snapPlayed = false;
        }
        if (restored != null && restored.anchor() != null) {
            // A late drawable frame can join an ongoing recovery, but cannot replay one
            // that has already finished. The server receipt is required even at the scheduled tick.
            double start = restored.releasedAt() < 0 ? now : restored.releasedAt() + SpellNet.REWIND_RECOVERY_TICK;
            recovery = new Recovery(restored,start);
            coda = null;
            recoverySoundPlayed = false;
        }
        if (recovery != null && now-recovery.start >= RewindScene.END_TICK) {
            recovery = null;
            coda = null;
        }
        if (release != null && now-release.start >= SpellNet.REWIND_RECOVERY_TICK + SpellNet.RELEASE_EFFECT_TICKS) release = null;
        if (phase != state.phase() || cast != state.castId()) {
            if (cast != state.castId() || state.phase() == SpellNet.Phase.IDLE) footprints = null;
            endSample = state.ticks();
            if (cast == state.castId() && phase == SpellNet.Phase.READY)
                endSample = SpellNet.CAST_TICKS + Math.max(0,now-phaseStart);
            phase = state.phase();
            cast = state.castId();
            phaseStart = now;
        }
        double memoryOpacity = switch (phase) {
            case CHARGING, READY -> RitualFrame.smooth((state.ticks()-16+partial)/31);
            case RELEASED -> release == null || release.state.castId() != cast ? 0 :
                    1-RitualFrame.smooth((now-release.start)/11);
            case CANCELLED -> (1-RitualFrame.smooth((now-phaseStart)/11))*RitualFrame.smooth((state.ticks()-16)/31.0);
            default -> 0;
        };
        var memory = RewindMemory.forCast(level,cast,state.targetBlock(),false);
        boolean visible = RewindReflection.show(event,game,memory,now,memoryOpacity);
        if (!visible && memoryOpacity > 0 && state.anchor() != null &&
                (phase == SpellNet.Phase.CHARGING || phase == SpellNet.Phase.READY)) {
            var mesh = mesh(event,game,state,1);
            RewindReflection.trace(mesh,now,memoryOpacity);
            mesh.finish();
        }
        if (release != null && now-release.start < RewindFinale.DURATION) {
            double age = Math.max(0,now-release.start);
            double end = Math.min(1,age / SpellNet.RELEASE_EFFECT_TICKS);
            if (!snapPlayed && age >= RewindFinale.RUSH_TICK && !game.isPaused()) {
                snapPlayed = true;
                TemporalAudio.snap(game,release.state,age);
            }
            var frame = new RitualFrame(SpellNet.Phase.RELEASED,1,release.held+age,end,release.held);
            draw(event,game,release.state,frame,release.surface,cast == release.state.castId());
        }
        if (recovery != null && now >= recovery.start && now-recovery.start < SpellNet.RELEASE_EFFECT_TICKS) {
            double age = now-recovery.start;
            if (!recoverySoundPlayed && !game.isPaused()) {
                recoverySoundPlayed = true;
                TemporalAudio.recover(game,recovery.state,age);
            }
            if (!recovery.state.rewoundBlocks().isEmpty()) {
                var mesh = mesh(event,game,recovery.state,1);
                RewindVerdict.drawRestored(mesh,recovery.state,age/SpellNet.RELEASE_EFFECT_TICKS);
                mesh.finish();
            }
        } else if (recovery != null && now-recovery.start >= SpellNet.RELEASE_EFFECT_TICKS) {
            var committed = recovery.state;
            var eye = event.getCamera().getPosition();
            if (coda == null) {
                var landing = RewindMemory.forCast(level,committed.castId(),committed.targetBlock(),true);
                coda = RewindScene.coda(level,eye,committed.anchor(),landing,committed.rewoundBlocks());
            }
            var mesh = mesh(event,game,committed,1);
            RewindCoda.draw(mesh,coda,eye,now-recovery.start);
            mesh.finish();
        }
        if (phase == SpellNet.Phase.IDLE || phase == SpellNet.Phase.RELEASED || state.anchor() == null) return;
        if (phase == SpellNet.Phase.CANCELLED && release != null && release.state.castId() == cast) return;
        if (footprints == null) footprints = RitualAtmosphere.terrain(level,state.anchor(),state.facing());
        double age = Math.max(0,now-phaseStart);
        double end = phase == SpellNet.Phase.CANCELLED ? Math.min(1,age / SpellNet.END_EFFECT_TICKS) : 0;
        if (end >= 1) return;
        double elapsed = switch (phase) {
            case CHARGING -> Math.min(SpellNet.CAST_TICKS-.001,state.ticks()+partial);
            case READY -> SpellNet.CAST_TICKS+age;
            default -> endSample;
        };
        if (state.ticks() >= 120 && game.options.screenEffectScale().get() > 0) RewindExposure.prepare(game);
        var frame = new RitualFrame(phase,Math.clamp(elapsed/SpellNet.CAST_TICKS,0,1),
                elapsed+(phase == SpellNet.Phase.CANCELLED ? age : 0),end,elapsed);
        draw(event,game,state,frame,footprints,true);
    }

    private static RitualMesh mesh(RenderLevelStageEvent event,Minecraft game,SpellNet.State state,double opacity) {
        Vec3 facing = new Vec3(state.facing().x,0,state.facing().z).normalize();
        Vec3 origin = state.anchor().subtract(event.getCamera().getPosition()).add(0,SURFACE_OFFSET,0);
        return new RitualMesh(game.renderBuffers().bufferSource(),event.getPoseStack().last().pose(),origin,facing,opacity);
    }

    private static void draw(RenderLevelStageEvent event,Minecraft game,SpellNet.State state,RitualFrame frame,
                             RitualAtmosphere.Footprints surface,boolean fullFormation) {
        if (state.facing().horizontalDistanceSqr() < 1.0e-8) return;
        var mesh = mesh(event,game,state,frame.opacity());
        double age = frame.releaseTicks();
        if (fullFormation && age < RewindFinale.IMPACT_TICK) {
            if (frame.released()) RewindFinale.place(mesh,frame,RewindFinale.Body.FLOOR);
            RitualGround.draw(mesh,frame);
            RitualPavement.draw(mesh,frame,surface.pavement());
            if (frame.released()) RewindFinale.place(mesh,frame,RewindFinale.Body.VAULT);
            RitualArcade.draw(mesh,frame);
            RitualLockCanopy.draw(mesh,frame,game.options.particles().get());
            if (frame.released()) RewindFinale.place(mesh,frame,RewindFinale.Body.CROWN);
            RitualSky.draw(mesh,frame);
            if (frame.released()) RewindFinale.place(mesh,frame,RewindFinale.Body.SKY);
            RitualClockDials.skyClock(mesh,frame);
            if (frame.released()) RewindFinale.place(mesh,frame,RewindFinale.Body.GLASS);
            RitualHourglass.draw(mesh,frame);
            mesh.placeInWorld();
            RitualAtmosphere.draw(mesh,frame,game.options.particles().get(),surface);
        }
        RitualTimepieces.draw(mesh,frame,game.options.particles().get(),event.getFrustum(),
                event.getCamera().getPosition(),fullFormation);
        if (frame.released()) {
            if (fullFormation && age < SpellNet.RELEASE_EFFECT_TICKS) RewindVerdict.drawRelease(mesh,frame);
            RewindFinale.draw(mesh,age,game.options.particles().get());
        }
        mesh.finish();
    }

    static double releaseAge() {
        Minecraft game = Minecraft.getInstance();
        if (release == null || level == null || level != game.level || game.player == null || game.screen != null) return -1;
        double age = level.getGameTime() + game.getTimer().getGameTimeDeltaPartialTick(false) - release.start;
        return age >= 0 && age < RewindFinale.DURATION ? age : -1;
    }

    private TemporalEffects() {}
}
