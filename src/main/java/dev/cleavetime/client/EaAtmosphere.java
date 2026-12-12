package dev.cleavetime.client;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.ea.EaCast;
import dev.cleavetime.ea.EaFault;
import dev.cleavetime.ea.EaImpact;
import dev.cleavetime.ea.EaHit;
import dev.cleavetime.ea.EaRift;
import dev.cleavetime.ea.EaSignal;
import dev.cleavetime.sword.SwordForm;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = CleaveTime.ID, value = Dist.CLIENT)
public final class EaAtmosphere {
    private EaAtmosphere() {}
    private static final Map<Integer, Whirl> voices = new HashMap<>();
    private static final Set<EaImpact> heard = new HashSet<>();
    private static final Set<EaHit> heardHits = new HashSet<>();
    private static final Map<EaSignal, WindHead> travelling = new HashMap<>();
    private static BedrockRumble rumble;
    private static ClientLevel level;
    private static EaSignal leftHover;
    private static long lastBite = Long.MIN_VALUE, lastRupture = Long.MIN_VALUE;
    private static long nextBiteMs, nextCrackMs, nextRumbleMs;

    @SubscribeEvent public static void guide(PlayerTickEvent.Pre event) {
        if (!(event.getEntity() instanceof LocalPlayer player)) return;
        var hold = EaSignal.held(player.level(), player.getId());
        if (hold != null && hold.lift() != null && EaCast.canRise(player)
                && (player.getMainHandItem().isEmpty() || player.getMainHandItem().is(CleaveTime.EA.get())))
            EaCast.guide(player, hold.lift().baseY(), player.level().getGameTime() - hold.lift().started());
        else {
            var wave = EaSignal.latestRelease(player.level(), player.getId());
            if (wave == null || wave.lift() == null) { leftHover = null; return; }
            long age = player.level().getGameTime() - wave.started();
            if (wave != leftHover && age >= 0 && age < EaCast.IGNITION_TICKS + EaRift.FEED_TICKS
                    && !EaCast.supportDischarge(player, wave.lift().baseY())) leftHover = wave;
        }
    }

    /** One-shot bound to the cast so interrupting the draw also interrupts its resonance. */
    private static final class TreasurySound extends AbstractTickableSoundInstance {
        private final Player actor;
        private final long started;
        private final boolean inHand;

        TreasurySound(Player actor, EaSignal hold, SoundEvent sound, boolean inHand, float loudness) {
            super(sound, SoundSource.PLAYERS, actor.getRandom());
            this.actor = actor;
            started = hold.started();
            this.inHand = inHand;
            volume = loudness;
            followActor();
        }
        @Override public void tick() {
            if (actor.isRemoved() || actor.level() != Minecraft.getInstance().level) { stop(); return; }
            var hold = EaSignal.held(actor.level(), actor.getId());
            if (hold == null || hold.started() != started) {
                volume *= .40f;
                if (volume < .03f) stop();
                return;
            }
            followActor();
        }
        private void followActor() {
            var hold=EaSignal.held(actor.level(),actor.getId());
            double age=actor.level().getGameTime()-started;
            Vec3 at=inHand || hold==null ? actor.getEyePosition() : EaTreasury.lip(hold,actor,age);
            x = at.x; y = at.y; z = at.z;
        }
    }

    private static final class Whirl extends AbstractTickableSoundInstance {
        final Player actor;
        final long start;
        private long previousAge = -1;
        private long lastCueAge = -1;
        Whirl(Player actor, long start) {
            super(CleaveTime.EA_TURN.get(), SoundSource.PLAYERS, actor.getRandom());
            this.actor = actor;
            this.start = start;
            looping = true;
            volume = .06f;
            tick();
        }
        @Override public void tick() {
            if (actor.isRemoved() || actor.level() != Minecraft.getInstance().level) { stop(); return; }
            x = actor.getX(); y = actor.getEyeY(); z = actor.getZ();
            var hold = EaSignal.held(actor.level(), actor.getId());
            if (hold == null || hold.started() != start || !actor.isAlive()) {
                volume *= .48f;
                if (volume < .035f) stop();
                return;
            }
            long age = actor.level().getGameTime() - start;
            int spin = hold.summoning() ? EaTreasury.LIFT : 0;
            int ready = hold.readyTicks();
            float charge = Math.clamp((float)(age - spin) / (ready - spin), 0, 1);
            float stored = (float)EaCast.overdrive(hold.powerAt(age));
            pitch = .68f + .44f * charge + .42f * stored * stored;
            int full = ready + SwordForm.OVERCHARGE_TICKS;
            float lock = (float) Math.exp(-Math.pow((age - ready + 1.4) / 1.3, 2));
            float intake = (float) Math.exp(-Math.pow((age - full + 1.6) / 2.4,2));
            float unmaskDraw = hold.summoning() ? (float)EaCasterClouds.smooth((age-EaTreasury.TIP_FREE-3)/19.) : 1;
            volume = age < spin ? .001f : (.10f + .37f * charge + .20f * stored)
                    * (.57f+.43f*unmaskDraw) * (1 - .71f * lock) * (1 - .79f * intake);
            if (previousAge >= 0 && previousAge < ready && age >= ready) {
                actor.level().playLocalSound(x, y, z, CleaveTime.EA_READY.get(), SoundSource.PLAYERS, .83f, 1, false);
            }
            if (previousAge >= 0 && previousAge < full && age >= full && age < full + 4) {
                actor.level().playLocalSound(x, y, z, CleaveTime.EA_FULL.get(), SoundSource.PLAYERS, .94f, 1, false);
            }
            previousAge = age;
        }

        void treasury(EaSignal hold, long age) {
            if (!hold.summoning()) return;
            cue(hold, age, 0, CleaveTime.EA_DRAW.get(), true, .92f);
            cue(hold, age, EaTreasury.KEY_RETREATS, CleaveTime.EA_VAULT.get(), false, .92f);
            cue(hold, age, EaTreasury.GRASP, CleaveTime.EA_GRASP.get(), true, .90f);
            lastCueAge = age;
        }

        private void cue(EaSignal hold, long age, int at, SoundEvent sound, boolean inHand, float volume) {
            // A listener entering midway hears upcoming events without replaying the old lock clicks.
            // The first tick after the hold packet can already be H+4 on a local server.
            // Only forgive the opening jitter. A listener joining later must not replay the key.
            int grace = at == 0 ? 10 : 4;
            if (lastCueAge < at && age >= at && age < at + grace)
                Minecraft.getInstance().getSoundManager().play(new TreasurySound(actor, hold, sound, inHand, volume));
        }
    }

    private static final class WindHead extends AbstractTickableSoundInstance {
        private final ClientLevel world;
        private final EaSignal wave;
        private boolean pressureReleased;
        WindHead(ClientLevel world, EaSignal wave) {
            super(CleaveTime.EA_PASS.get(), SoundSource.PLAYERS, RandomSource.create(wave.started()));
            this.world = world;
            this.wave = wave;
            looping = true;
            tick();
        }
        @Override public void tick() {
            Minecraft game = Minecraft.getInstance();
            long age = world.getGameTime() - wave.started() - EaCast.IGNITION_TICKS;
            if (game.level != world || age < 0 || age >= EaRift.BEAM_END) { stop(); return; }
            Vec3 source = wave.source(world, 1);
            Vec3 path = wave.target().subtract(source);
            Vec3 ear = game.gameRenderer.getMainCamera().getPosition();
            double front = Math.min(1., EaRift.front(age,wave.power()) / wave.reach());
            double nearest = Math.clamp(ear.subtract(source).dot(path) / Math.max(.01,path.lengthSqr()), 0, front);
            // Sound comes from the nearest fed stretch. A distant front must not take
            // the entire pressure bed away from a listener standing beside the hilt.
            double position = Math.min(front, nearest + 3.4 / Math.max(1., path.length()));
            Vec3 at = source.add(path.scale(position));
            x = at.x; y = at.y; z = at.z;
            pitch = (float)(.88 + .12 * (1-front) + .016 * Math.sin(age*.19));
            double power = EaCast.overdrive(wave.power());
            double onset = EaCasterClouds.smooth(age / 4.);
            // Unmask the first fracture. At the end the pressure folds back
            // towards the source; trigger from the live feed, not a fixed WAV delay.
            double impact=1-.44*Math.exp(-Math.pow((age-10)/4.5,2));
            double unload=1-.54*EaCasterClouds.smooth((age-EaRift.FEED_TICKS+9.)/10.);
            volume = (float)((.001 + (.65+.29*power)*onset*impact*unload) * EaRift.feed(age,position));
            if (!pressureReleased && age>=EaRift.FEED_TICKS-4) {
                pressureReleased=true;
                world.playLocalSound(x,y,z,CleaveTime.EA_RECOIL.get(),SoundSource.PLAYERS,
                        (float)(.60+.47*power),1f,false);
            }
        }
    }

    /** A long spatial source travels along the opening bed instead of restarting at every packet. */
    private static final class BedrockRumble extends AbstractTickableSoundInstance {
        private final ClientLevel world;
        private long fed;
        private float levelGoal;
        private float pitchGoal;

        BedrockRumble(ClientLevel world, Vec3 source) {
            super(CleaveTime.EA_STRATA.get(), SoundSource.BLOCKS, RandomSource.create(world.getGameTime()));
            this.world = world;
            x = source.x; y = source.y; z = source.z;
            looping = true;
            volume = .025f;
            pitch = .94f;
        }

        void feed(Vec3 source, float energy, float depth) {
            Vec3 p = new Vec3(x, y, z);
            Vec3 to = p.distanceToSqr(source) > 36*36 ? source : p.lerp(source,.38);
            x = to.x; y = to.y; z = to.z;
            fed = world.getGameTime();
            levelGoal = .125f + .92f * energy;
            pitchGoal = 1.11f - .27f * Math.min(1, depth / 18);
        }

        @Override public void tick() {
            if (Minecraft.getInstance().level != world) { stop(); return; }
            if (world.getGameTime() - fed > 2) levelGoal = 0;
            volume += (levelGoal - volume) * (levelGoal > volume ? .31f : .11f);
            pitch += (pitchGoal - pitch) * .15f;
            if (levelGoal == 0 && volume < .02f) stop();
        }
    }

    private static void movingRupture(Minecraft game, Vec3 listener, long now) {
        EaFault loudest = null;
        double best = 0;
        for (EaFault fault : EaSignal.faults(level)) {
            double distance = listener.distanceTo(fault.end());
            double heardAge = now - fault.started() - distance / 16. - 5;
            if (distance > 178 || heardAge < 0 || heardAge >= 27) continue;
            double size = Math.min(1., (fault.leftWidth() + fault.rightWidth() + fault.depth()) / 40);
            double score = size * (1 - heardAge / 27) * (1 - .70 * distance / 178);
            if (score > best) { best = score; loudest = fault; }
        }
        if (loudest == null) return;
        Vec3 source = loudest.start().lerp(loudest.end(), .65).add(0, -.33 * loudest.depth(), 0);
        if (rumble == null || rumble.isStopped()) {
            rumble = new BedrockRumble(level, source);
            rumble.feed(source, (float)best, loudest.depth());
            game.getSoundManager().play(rumble);
        } else rumble.feed(source, (float)best, loudest.depth());
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var game = Minecraft.getInstance();
        if (level != game.level) {
            if (rumble != null) game.getSoundManager().stop(rumble);
            rumble = null;
            voices.values().forEach(game.getSoundManager()::stop);
            travelling.values().forEach(game.getSoundManager()::stop);
            travelling.clear();
            voices.clear();
            lastBite=lastRupture=Long.MIN_VALUE;
            nextBiteMs=nextCrackMs=nextRumbleMs=0;
            heard.clear();
            heardHits.clear();
            level = game.level;
        }
        EaSignal.expire(level);
        if (level == null || game.player == null || game.isPaused()) return;
        var listener = game.gameRenderer.getMainCamera().getPosition();
        long now = level.getGameTime();
        // After a slow frame several game ticks can run in the same audio
        // buffer. Keep the world propagation delay AND a wall-clock floor.
        long audible=net.minecraft.Util.getMillis();
        if (audible>=nextRumbleMs && (lastRupture==Long.MIN_VALUE || now-lastRupture>=4))
            movingRupture(game, listener, now);
        voices.entrySet().removeIf(e -> {
            var hold = EaSignal.held(level, e.getKey());
            return hold == null || hold.started() != e.getValue().start || e.getValue().actor.isRemoved();
        });
        for (var actor : level.players()) {
            var hold = EaSignal.held(level, actor.getId());
            if (hold == null || actor.distanceToSqr(listener) > 168 * 168) continue;
            long age = now - hold.started();
            int spin = hold.summoning() ? EaTreasury.LIFT : 0;
            if (age > spin && age % 3 == 0 && !actor.isInvisible())
                liftDust(actor, age, Math.clamp((double)(age - spin) / (hold.readyTicks() - spin), 0, 1));
            Whirl voice = voices.get(actor.getId());
            if (voice == null) {
                voice = new Whirl(actor, hold.started());
                voices.put(actor.getId(), voice);
                game.getSoundManager().play(voice);
            }
            voice.treasury(hold, age);
        }
        var releases = EaSignal.releases(level);
        travelling.keySet().retainAll(releases);
        for (var wave : releases) {
            long age = now - wave.started() - EaCast.IGNITION_TICKS;
            if (age < 0 || age >= EaRift.TRAVEL_TICKS || travelling.containsKey(wave)) continue;
            var wind = new WindHead(level, wave);
            travelling.put(wave, wind);
            game.getSoundManager().play(wind);
        }
        var hits = EaSignal.hits(level);
        heardHits.retainAll(hits);
        // Closely spaced targets share the loudest attack transient in this tick. Each keeps its own visible contact.
        EaHit nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (var hit : hits) {
            double distance = hit.point().distanceTo(listener);
            if (heardHits.contains(hit) || now - hit.started() < distance / 16.) continue;
            heardHits.add(hit);
            if (distance < nearestDistance) { nearest = hit; nearestDistance = distance; }
        }
        // One close transient per group. Leave the next beat for the bank
        // tearing open, even if several hit packets were delivered together.
        if (nearest != null && audible>=nextBiteMs && (lastBite==Long.MIN_VALUE || now-lastBite>=4)) {
            lastBite=now;
            nextBiteMs=audible+165;
            nextCrackMs=audible+118;
            nextRumbleMs=Math.max(nextRumbleMs,audible+290);
            Vec3 p = nearest.point();
            level.playLocalSound(p.x, p.y, p.z, CleaveTime.EA_HIT.get(), SoundSource.PLAYERS,
                    nearest.central() ? 1.40f : .98f, nearest.central() ? .93f : 1.15f, false);
        }
        var impacts = EaSignal.impacts(level);
        heard.retainAll(impacts);
        for (var impact : impacts) {
            if (!impact.firstContact() || impact.airBurst() || heard.contains(impact)) continue;
            Vec3 source = Vec3.atCenterOf(impact.source());
            if (now-impact.started()<source.distanceTo(listener)/16.+3) continue;
            if (audible<nextCrackMs || lastBite!=Long.MIN_VALUE && now-lastBite<3 && now-impact.started()<10) continue;
            heard.add(impact);
            lastRupture=now;
            nextRumbleMs=audible+174;
            level.playLocalSound(source.x, source.y, source.z, CleaveTime.EA_FAULT.get(), SoundSource.PLAYERS, 1.85f, 1, false);
            if (!impact.material().isAir()) {
                var surface = impact.material().getSoundType();
                level.playLocalSound(source.x, source.y, source.z, surface.getBreakSound(), SoundSource.BLOCKS,
                        .48f, .67f, false);
            }
        }
    }

    private static void liftDust(Player actor, long age, double charge) {
        for (int i = 0; i < 3; i++) {
            double angle = age * .095 + i * 2.4 + actor.getId();
            double radius = 3.5 + (3.2 + i * 3.15) * charge;
            double x = actor.getX() + radius * Math.cos(angle), z = actor.getZ() + radius * Math.sin(angle);
            BlockPos column = BlockPos.containing(x, actor.getY(), z);
            if (!level.hasChunkAt(column)) continue;
            var top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below();
            if (top.getY() < actor.getY() - 24 || top.getY() > actor.getY() + 1) continue;
            var material = level.getBlockState(top);
            if (material.isAir() || !material.getFluidState().isEmpty()) continue;
            var particle = new BlockParticleOption(ParticleTypes.BLOCK, material);
            level.addParticle(particle, x, top.getY() + 1.04, z, -.16 * Math.cos(angle) - .10 * Math.sin(angle),
                    .19 + .26 * charge, -.16 * Math.sin(angle) + .10 * Math.cos(angle));
        }
    }
}
