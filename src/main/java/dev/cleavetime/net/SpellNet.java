package dev.cleavetime.net;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.cleave.Cleave;
import dev.cleavetime.ea.EaCast;
import dev.cleavetime.ea.EaSignal;
import dev.cleavetime.explosion.ExplosionCast;
import dev.cleavetime.explosion.ExplosionSpell;
import dev.cleavetime.fold.FoldField;
import dev.cleavetime.fold.FoldGait;
import dev.cleavetime.fold.FoldSpell;
import dev.cleavetime.gaebolg.GaeBolg;
import dev.cleavetime.gaebolg.GaeBolgSignal;
import dev.cleavetime.rhongo.RhongoSignal;
import dev.cleavetime.rhongo.Rhongomyniad;
import dev.cleavetime.sword.SwordBeam;
import dev.cleavetime.sword.SwordCut;
import dev.cleavetime.sword.Swordplay;
import dev.cleavetime.sword.SwordForm;
import dev.cleavetime.sword.SwordSignal;
import dev.cleavetime.time.LocalTime;
import dev.cleavetime.time.RewindMemory;
import dev.cleavetime.time.HourSpells;
import dev.cleavetime.time.HourField;
import dev.cleavetime.time.HourTrace;
import dev.cleavetime.vault.HeavenChain;
import dev.cleavetime.vault.VaultCast;
import dev.cleavetime.vault.VaultSignal;
import dev.cleavetime.avenger.AvengerCast;
import dev.cleavetime.avenger.EmberSignal;
import dev.cleavetime.ward.RhoAias;
import dev.cleavetime.ward.WardFrame;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class SpellNet {
    public enum Action { SELECT_CLEAVE, SELECT_TIME, AIM, CANCEL, TIME_PRESS, TIME_RELEASE,
                         SELECT_EXCALIBUR, SELECT_MORGAN, SWORD_PRESS, SWORD_RELEASE,
                         SELECT_FOLD, SELECT_FOLD_AUTO, FOLD_PRESS, FOLD_RELEASE,
                         SELECT_RHO_AIAS, WARD_PRESS, WARD_RELEASE,
                         SELECT_EXPLOSION, EXPLOSION_PRESS, EXPLOSION_RELEASE, HOUR_CUT, SELECT_UNBOUND, SELECT_SKY,
                         SELECT_EA, EA_PRESS, EA_RELEASE, EA_RISE, SELECT_VAULT, VAULT_PRESS, VAULT_RELEASE,
                         SELECT_CHAIN, SELECT_VAULT_SKY, VAULT_PARK, VAULT_FIRE, VAULT_RECALL, SELECT_AVENGER,
                         SELECT_GAE_BOLG, GAE_BOLG_PRESS, SELECT_FLOWER, SELECT_MOON, MOON_PRESS, MOON_RELEASE,
                         SWORD_ATTACK, SWORD_BACK, EA_HOVER,
                         SELECT_RHONGOMYNIAD, RHONGO_PRESS, RHONGO_RELEASE,
                         RHONGO_STRIKE, RHONGO_LEFT, RHONGO_RIGHT, RHONGO_FORWARD, RHONGO_FORWARD_LEFT, RHONGO_FORWARD_RIGHT }
    public enum Mode {
        CLEAVE(Action.SELECT_CLEAVE, null), TIME(Action.SELECT_TIME, null),
        EXCALIBUR(Action.SELECT_EXCALIBUR, SwordForm.EXCALIBUR), MORGAN(Action.SELECT_MORGAN, SwordForm.MORGAN),
        FOLD(Action.SELECT_FOLD, null), FOLD_AUTO(Action.SELECT_FOLD_AUTO, null), RHO_AIAS(Action.SELECT_RHO_AIAS, null),
        EXPLOSION(Action.SELECT_EXPLOSION, null), UNBOUND(Action.SELECT_UNBOUND, null), SKY(Action.SELECT_SKY,null),
        EA(Action.SELECT_EA, null), VAULT(Action.SELECT_VAULT, null),
        CHAIN(Action.SELECT_CHAIN, null), VAULT_SKY(Action.SELECT_VAULT_SKY, null),
        AVENGER(Action.SELECT_AVENGER, null),
        GAE_BOLG(Action.SELECT_GAE_BOLG, null),
        FLOWER(Action.SELECT_FLOWER, null),
        MOON(Action.SELECT_MOON, null),
        RHONGOMYNIAD(Action.SELECT_RHONGOMYNIAD, null);
        public boolean treasury() { return this==VAULT || this==CHAIN || this==VAULT_SKY; }

        public boolean cleave() { return this == CLEAVE || this == UNBOUND || this == SKY; }

        public final Action select;
        public final SwordForm sword;
        Mode(Action select, SwordForm sword) { this.select = select; this.sword = sword; }
        public boolean fold() { return this == FOLD || this == FOLD_AUTO; }
    }
    public enum Phase { IDLE, CHARGING, READY, RELEASED, CANCELLED }
    public static final int CAST_TICKS = 160;
    public static final int MAX_STROKE_POINTS = 13;
    public static final int END_EFFECT_TICKS = 16;
    public static final int RELEASE_EFFECT_TICKS = 26;
    public static final int REWIND_IMPACT_TICK = 60;
    public static final int REWIND_RECOVERY_TICK = REWIND_IMPACT_TICK + 3;

    public record State(Mode mode, boolean aiming, Phase phase, int ticks, Vec3 anchor, Vec3 facing, int castId,
                        List<BlockPos> rewoundBlocks, BlockPos targetBlock, int swordTicks, long releasedAt, int introTicks)
            implements CustomPacketPayload {
        public State {
            if (rewoundBlocks.size() > LocalTime.MAX_REWOUND_BLOCKS || phase != Phase.RELEASED && !rewoundBlocks.isEmpty())
                throw new IllegalArgumentException("Rewind samples must belong to a bounded successful release");
            rewoundBlocks = List.copyOf(rewoundBlocks);
            if (targetBlock != null) targetBlock = targetBlock.immutable();
        }
        public State(Mode mode, boolean aiming, Phase phase, int ticks, Vec3 anchor, Vec3 facing, int castId,
                     List<BlockPos> rewoundBlocks, BlockPos targetBlock, int swordTicks, long releasedAt) {
            this(mode, aiming, phase, ticks, anchor, facing, castId, rewoundBlocks, targetBlock, swordTicks, releasedAt, -1);
        }
        public State(Mode mode, boolean aiming, Phase phase, int ticks, Vec3 anchor, Vec3 facing, int castId,
                     List<BlockPos> rewoundBlocks, BlockPos targetBlock, int swordTicks) {
            this(mode, aiming, phase, ticks, anchor, facing, castId, rewoundBlocks, targetBlock, swordTicks, -1);
        }
        public State(boolean timeMode, boolean aiming, Phase phase, int ticks, Vec3 anchor, Vec3 facing, int castId) {
            this(timeMode, aiming, phase, ticks, anchor, facing, castId, List.of(), null);
        }
        public State(boolean timeMode, boolean aiming, Phase phase, int ticks, Vec3 anchor, Vec3 facing, int castId,
                     List<BlockPos> rewoundBlocks) {
            this(timeMode, aiming, phase, ticks, anchor, facing, castId, rewoundBlocks, null);
        }
        public State(boolean timeMode, boolean aiming, Phase phase, int ticks, Vec3 anchor, Vec3 facing, int castId,
                     List<BlockPos> rewoundBlocks, BlockPos targetBlock) {
            this(timeMode ? Mode.TIME : Mode.CLEAVE, aiming, phase, ticks, anchor, facing, castId,
                    rewoundBlocks, targetBlock, -1);
        }
        public boolean timeMode() { return mode == Mode.TIME; }
        private State withSamples(List<BlockPos> samples) {
            return new State(mode, aiming, phase, ticks, anchor, facing, castId, samples, targetBlock, swordTicks, releasedAt, introTicks);
        }
        static final Type<State> TYPE = new Type<>(CleaveTime.id("state"));
        static final StreamCodec<FriendlyByteBuf, State> CODEC = StreamCodec.of((buf, state) -> {
            buf.writeEnum(state.mode);
            buf.writeByte(state.swordTicks);
            buf.writeByte(state.introTicks);
            buf.writeBoolean(state.aiming);
            buf.writeEnum(state.phase);
            buf.writeVarInt(state.ticks);
            buf.writeNullable(state.anchor, FriendlyByteBuf::writeVec3);
            buf.writeNullable(state.targetBlock, (b, pos) -> b.writeBlockPos(pos));
            buf.writeVec3(state.facing);
            buf.writeVarInt(state.castId);
            if (state.phase == Phase.RELEASED) {
                buf.writeVarLong(state.releasedAt);
                buf.writeByte(state.rewoundBlocks.size());
                for (BlockPos pos : state.rewoundBlocks) buf.writeBlockPos(pos);
            }
        }, buf -> {
            Mode mode = buf.readEnum(Mode.class);
            int swordTicks = buf.readUnsignedByte();
            int introTicks = buf.readByte();
            if (swordTicks == 255) swordTicks = -1;
            boolean aiming = buf.readBoolean();
            Phase phase = buf.readEnum(Phase.class);
            int ticks = buf.readVarInt();
            Vec3 anchor = buf.readNullable(FriendlyByteBuf::readVec3);
            BlockPos targetBlock = buf.readNullable(b -> b.readBlockPos());
            Vec3 facing = buf.readVec3();
            int castId = buf.readVarInt();
            long releasedAt = phase == Phase.RELEASED ? buf.readVarLong() : -1;
            int count = phase == Phase.RELEASED ? buf.readUnsignedByte() : 0;
            if (count > LocalTime.MAX_REWOUND_BLOCKS) throw new DecoderException("Invalid rewind sample count " + count);
            List<BlockPos> blocks = new ArrayList<>(count);
            for (int i = 0; i < count; i++) blocks.add(buf.readBlockPos());
            return new State(mode, aiming, phase, ticks, anchor, facing, castId, blocks, targetBlock, swordTicks, releasedAt, introTicks);
        });
        @Override public Type<State> type() { return TYPE; }
    }

    private record Input(Action action) implements CustomPacketPayload {
        static final Type<Input> TYPE = new Type<>(CleaveTime.id("action"));
        static final StreamCodec<FriendlyByteBuf, Input> CODEC = StreamCodec.of(
            (buf, input) -> buf.writeEnum(input.action), buf -> new Input(buf.readEnum(Action.class)));
        @Override public Type<Input> type() { return TYPE; }
    }

    record Stroke(Vec3 eye, List<Vec3> rays) implements CustomPacketPayload {
        static final Type<Stroke> TYPE = new Type<>(CleaveTime.id("stroke"));
        static final StreamCodec<FriendlyByteBuf, Stroke> CODEC = StreamCodec.of((buf, stroke) -> {
            buf.writeVec3(stroke.eye);
            buf.writeByte(stroke.rays.size());
            for (Vec3 ray : stroke.rays) buf.writeVec3(ray);
        }, buf -> {
            Vec3 eye = buf.readVec3();
            int count = buf.readUnsignedByte();
            if (count < 2 || count > MAX_STROKE_POINTS) throw new DecoderException("Invalid cleave point count " + count);
            List<Vec3> rays = new ArrayList<>(count);
            for (int i = 0; i < count; i++) rays.add(buf.readVec3());
            return new Stroke(eye, rays);
        });
        @Override public Type<Stroke> type() { return TYPE; }
    }

    /** A world commit may arrive while the player is already charging another cast. */
    record Recovery(State state) implements CustomPacketPayload {
        static final Type<Recovery> TYPE = new Type<>(CleaveTime.id("rewind_recovery"));
        static final StreamCodec<FriendlyByteBuf, Recovery> CODEC = State.CODEC.map(Recovery::new, Recovery::state);
        @Override public Type<Recovery> type() { return TYPE; }
    }
    private record PendingRewind(State release, LocalTime.RewindPoint point) {}

    private static final Vec3 NORTH = new Vec3(0, 0, -1);
    private static final State IDLE = new State(false, false, Phase.IDLE, 0, null, NORTH, 0);
    private static volatile State client = IDLE;
    private static State pendingRelease;
    private static int lastReleaseCast;
    private static State pendingRecovery;
    private static int lastRecoveryCast;
    private static State pendingCancel;
    private static int lastCancelCast;
    private static final Map<ServerPlayer, Controls> controls = new WeakHashMap<>();

    private static final class Controls {
        final ServerLevel level;
        Mode mode = Mode.CLEAVE; // Empty-hand wheel selection, independent of the held relic.
        Mode focus;
        Mode activeMode() { return focus == null ? mode : focus; }
        int hour = 12;
        boolean lowerHeld;
        int swordTicks = -1, introTicks = -1;
        SwordBeam.Charge pressure;
        final Swordplay melee = new Swordplay();
        long swordStarted, lastVisibleStart = -1;
        SwordForm lastVisibleForm;
        final List<SwordBeam.Flight> strokes = new ArrayList<>();
        int slot = -1;
        GaeBolg gaeBolg;
        long nextThrust;
        Vec3 aimForward;
        boolean foldHeld;
        RhoAias ward;
        ExplosionSpell explosion;
        EaCast ea;
        EaCast.Descent eaDescent;
        final Rhongomyniad lance = new Rhongomyniad();
        VaultCast vault;
        VaultCast.Station station;
        HeavenChain chain;
        final AvengerCast avenger=new AvengerCast();
        long nextVault;
        boolean queuedVault;
        ItemStack vaultOffer=ItemStack.EMPTY;
        final List<VaultCast.Volley> volleys = new ArrayList<>();
        BlockPos center;
        Vec3 sealOrigin;
        Vec3 facing = NORTH;
        Phase phase = Phase.IDLE;
        int ticks, castId, remainingEffect, lastHurt;
        long releasedAt;
        int ticksUntilRecovery;
        PendingRewind pending;
        RewindMemory preview;
        int previewTicks;
        State last;
        List<BlockPos> rewoundBlocks = List.of();

        Controls(ServerLevel level) { this.level = level; }
        boolean casting() { return phase == Phase.CHARGING || phase == Phase.READY; }
        State state() {
            return new State(activeMode(), aimForward != null || foldHeld, phase, ticks, sealOrigin, facing, castId,
                    phase == Phase.RELEASED ? rewoundBlocks : List.of(), center, swordTicks, phase == Phase.RELEASED ? releasedAt : -1, introTicks);
        }
        void end(Phase result) {
            preview = null;
            previewTicks = 0;
            phase = result;
            remainingEffect = result == Phase.RELEASED ? REWIND_RECOVERY_TICK + RELEASE_EFFECT_TICKS : END_EFFECT_TICKS;
            slot = -1;
        }
        VaultCast openVault(ServerPlayer player,long now) {
            var offered=vaultOffer;
            vaultOffer=ItemStack.EMPTY;
            return new VaultCast(player,now,switch(mode) {
                case CHAIN -> VaultSignal.Stage.AIM_CHAIN;
                case VAULT_SKY -> VaultSignal.Stage.AIM_SKY;
                default -> VaultSignal.Stage.OPEN;
            },offered);
        }

        void startVault(ServerPlayer player) {
            // A quick tap and the next hold can be delivered together. Keep the new press,
            // but never start two volleys with the same tick and actor.
            if (!queuedVault) vaultOffer=player.getOffhandItem();
            queuedVault = level.getGameTime() < nextVault;
            if (queuedVault) return;
            vault = openVault(player,level.getGameTime());
            nextVault = level.getGameTime() + 1;
        }
        void releaseVault(ServerPlayer player) {
            long now=level.getGameTime();
            if (queuedVault) {
                queuedVault=false;
                slot=-1;
                // Capture the release bearing now. Reserve at most one extra tick, even on a burst.
                if (nextVault>now+1) { vaultOffer=ItemStack.EMPTY; return; }
                now=Math.max(now,nextVault);
                vault=openVault(player,now);
            }
            if (vault==null) return;
            if (vault.chains()) chain=vault.bind(chain);
            else {
                var wave=vault.release();
                if (wave!=null) volleys.add(wave);
            }
            nextVault=now+1;
            vault=null;
            slot=-1;
        }
        void stopVolleys() {
            if (station!=null) {
                station.close();
                station=null;
            }
            if (chain!=null) {
                chain.end();
                chain=null;
            }
            if (!volleys.isEmpty()) {
                volleys.getFirst().dismissOwner();
                volleys.clear();
            }
        }
        void finishEa(boolean release) {
            var descent = ea.finish(release);
            if (descent != null) eaDescent = descent;
            ea = null;
        }
        void interrupt() {
            if (gaeBolg != null) { gaeBolg.cancel(); gaeBolg = null; }
            melee.clear();
            lance.interrupt();
            focus = null;
            lowerHeld=false;
            queuedVault = false;
            vaultOffer=ItemStack.EMPTY;
            if (vault != null) { vault.cancel(volleys); vault = null; }
            if (ea != null) finishEa(false);
            if (explosion != null) { explosion.cancel(); explosion = null; }
            if (ward != null) { ward.close(); ward = null; }
            aimForward = null;
            foldHeld = false;
            swordTicks = introTicks = -1;
            pressure = null;
            if (casting()) end(Phase.CANCELLED);
            slot = -1;
        }
    }

    private SpellNet() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("hand-7");
        VaultSignal.register(registrar.versioned("vault-6"));
        VaultDraw.register(registrar.versioned("vault-draw-1"));
        dev.cleavetime.vault.VaultGesture.register(registrar.versioned("vault-stage-1").optional());
        EmberSignal.register(registrar.versioned("avenger-1"));
        RhongoSignal.register(registrar.versioned("rhongomyniad-5"));
        EaSignal.register(registrar.versioned("ea-7"));
        MindMenu.register(registrar.versioned("mind-1"));
        dev.cleavetime.flower.FlowerSignal.register(registrar.versioned("flower-1"));
        HourField.register(registrar.versioned("hour-1"));
        dev.cleavetime.moon.MoonSignal.register(registrar.versioned("moon-1"));
        HourTrace.register(registrar.versioned("hour-1"));
        RewindMemory.register(registrar.versioned("rewind-memory-1").optional());
        registrar.playToServer(Input.TYPE, Input.CODEC, (input, context) -> handle((ServerPlayer) context.player(), input.action));
        registrar.playToServer(Stroke.TYPE, Stroke.CODEC, (stroke, context) -> finishCut((ServerPlayer) context.player(), stroke));
        registrar.playToClient(State.TYPE, State.CODEC, (state, context) -> receiveState(state));
        registrar.playToClient(Recovery.TYPE, Recovery.CODEC, (recovery, context) -> receiveRecovery(recovery.state));
        var swords = registrar.versioned("sword-radiance-5");
        swords.playToClient(SwordCut.TYPE, SwordCut.CODEC, (cut, context) -> cut.receive(context.player().level()));
        swords.optional().playToClient(SwordCut.Impact.TYPE, SwordCut.Impact.CODEC,
                (impact, context) -> impact.receive(context.player().level()));
        swords.playToClient(SwordBeam.TYPE, SwordBeam.CODEC, (beam, context) -> SwordSignal.receive(context.player().level(),beam));
        swords.playToClient(SwordSignal.TYPE, SwordSignal.CODEC, (status, context) -> status.receive(context.player().level()));
        var spear = registrar.versioned("gae-bolg-1");
        spear.playToServer(GaeBolgSignal.Confirm.TYPE, GaeBolgSignal.Confirm.CODEC,
                (press, context) -> confirmThrust((ServerPlayer) context.player(), press));
        spear.playToClient(GaeBolgSignal.TYPE, GaeBolgSignal.CODEC,
                (result, context) -> result.receive(context.player().level()));
        var fold = registrar.versioned("fold-2");
        fold.playToClient(FoldField.TYPE, FoldField.CODEC, (field, context) -> field.apply(context.player().level()));
        fold.playToServer(FoldGait.Input.TYPE, FoldGait.Input.CODEC, (input, context) -> input.accept((ServerPlayer)context.player()));
        registrar.playToClient(WardFrame.TYPE, WardFrame.CODEC, (frame, context) -> frame.receive(context.player().level()));
        registrar.playToClient(ExplosionCast.TYPE, ExplosionCast.CODEC, (cast, context) -> cast.receive(context.player()));
    }

    public static State clientState() { return client; }
    static void receiveState(State state) {
        if (state.phase == Phase.RELEASED && client.phase == Phase.RELEASED && state.castId == client.castId
                && state.rewoundBlocks.isEmpty() && !client.rewoundBlocks.isEmpty()) {
            state = state.withSamples(client.rewoundBlocks);
        }
        client = state;
        if (state.phase == Phase.RELEASED && state.castId != lastReleaseCast) {
            pendingRelease = state;
            lastReleaseCast = state.castId;
        } else if (state.phase == Phase.CANCELLED && state.castId != lastCancelCast) {
            pendingCancel = state;
            lastCancelCast = state.castId;
        }
    }
    /** Read once from a drawable client frame, even if the caster has already started another cast. */
    public static State consumeRelease() {
        State release = pendingRelease;
        pendingRelease = null;
        return release;
    }
    static void receiveRecovery(State restored) {
        if (restored.castId <= lastRecoveryCast) return;
        lastRecoveryCast = restored.castId;
        pendingRecovery = restored;
        if (client.phase == Phase.RELEASED && client.castId == restored.castId)
            client = client.withSamples(restored.rewoundBlocks);
    }
    public static State consumeRecovery() {
        State restored = pendingRecovery;
        pendingRecovery = null;
        return restored;
    }
    public static State consumeCancellation() {
        State cancelled = pendingCancel;
        pendingCancel = null;
        return cancelled;
    }
    public static void clearClientState() {
        dev.cleavetime.flower.FlowerSignal.clear();
        MindMenu.resetClient();
        HourTrace.clearClient();
        RewindMemory.clearClient();
        client = IDLE;
        pendingRelease = null;
        lastReleaseCast = 0;
        pendingRecovery = null;
        lastRecoveryCast = 0;
        pendingCancel = null;
        SwordSignal.bind(null);
        SwordCut.bind(null);
        EaSignal.bind(null);
        VaultSignal.bind(null);
        EmberSignal.bind(null);
        RhongoSignal.clear();
        lastCancelCast = 0;
    }
    public static void thrust(long id) { PacketDistributor.sendToServer(new GaeBolgSignal.Confirm(id)); }
    public static void send(Action action) { PacketDistributor.sendToServer(new Input(action)); }
    public static void cut(Vec3 eye, List<Vec3> rays) { PacketDistributor.sendToServer(new Stroke(eye, rays)); }

    public static Mode relic(ItemStack stack) {
        if (stack.isEmpty()) return null;
        if (stack.is(CleaveTime.EXCALIBUR.get())) return Mode.EXCALIBUR;
        if (stack.is(CleaveTime.MORGAN.get())) return Mode.MORGAN;
        if (stack.is(CleaveTime.EA.get())) return Mode.EA;
        if (stack.is(CleaveTime.RHONGOMYNIAD.get())) return Mode.RHONGOMYNIAD;
        if (stack.is(CleaveTime.EXPLOSION_STAFF.get())) return Mode.EXPLOSION;
        return null;
    }

    public static boolean canChannel(Player player) {
        return player.isAlive() && player.mayBuild() && player.containerMenu == player.inventoryMenu
                && (player.getMainHandItem().isEmpty() || relic(player.getMainHandItem()) != null);
    }

    public static boolean canCast(Player player) {
        return player.getMainHandItem().isEmpty() && canChannel(player);
    }

    // Commit once, to the same empty slot that began the projection. Ending the cast
    // clears only its controls. From here the stack belongs to the vanilla inventory.
    private static void materialize(ServerPlayer player, Controls control) {
        if (control.focus != null || interrupted(player, control)) return;
        var item = switch (control.mode) {
            case EXCALIBUR -> CleaveTime.EXCALIBUR;
            case MORGAN -> CleaveTime.MORGAN;
            case EA -> CleaveTime.EA;
            case RHONGOMYNIAD -> CleaveTime.RHONGOMYNIAD;
            case EXPLOSION -> CleaveTime.EXPLOSION_STAFF;
            default -> throw new IllegalStateException("No projected item for " + control.mode);
        };
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item.get()));
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        control.focus = control.mode;
    }

    private static Controls controlsFor(ServerPlayer player) {
        Controls previous = controls.get(player);
        if (previous != null && previous.level == player.serverLevel()) return previous;
        Controls next = new Controls(player.serverLevel());
        if (previous != null) {
            if (previous.gaeBolg != null || previous.ward != null || previous.explosion != null || previous.ea != null || previous.vault != null) previous.interrupt();
            previous.stopVolleys();
            next.avenger.inherit(previous.avenger);
            HourField.forget(player);
            next.lance.inherit(previous.lance);
            next.mode = previous.mode;
            next.hour = previous.hour;
            next.castId = previous.castId;
            next.nextThrust = previous.nextThrust;
        }
        controls.put(player, next);
        return next;
    }

    public static boolean chained(ServerPlayer p) {
        for (var c:controls.values()) if (c.chain!=null && c.chain.restrains(p)) return true;
        return false;
    }
    public static void breakChains(ServerPlayer p) {
        for (var c:controls.values()) if (c.chain!=null && c.chain.restrains(p)) {
            c.chain.end();
            c.chain=null;
        }
    }
    static long avengerTicket(ServerPlayer p) { return controlsFor(p).avenger.ticket(); }
    public static void avenger(ServerPlayer p, EmberSignal.Input input) {
        var c=controlsFor(p);
        if (c.mode==Mode.AVENGER && c.slot<0 && MoonRiver.riding(p)==null) c.avenger.accept(p,input,c.station);
    }

    static State state(ServerPlayer player) { return controlsFor(player).state(); }
    public static boolean flowerSelected(ServerPlayer player) {
        var control = controlsFor(player);
        return control.mode == Mode.FLOWER && control.slot < 0 && canCast(player)
                && !HourField.stopped(player) && MoonRiver.riding(player)==null;
    }
    public static Swordplay melee(ServerPlayer player) {
        var c=controls.get(player);
        return c!=null && c.level==player.serverLevel() ? c.melee : null;
    }
    static RhongoSignal lance(ServerPlayer player) { return controlsFor(player).lance.snapshot(player); }
    static int loadedHour(ServerPlayer player) { return controlsFor(player).hour; }
    static void syncSelection(ServerPlayer player) {
        var c=controlsFor(player);
        MindMenu.sync(player,c.hour);
        HourField.syncTo(player);
        c.avenger.sync(player);
        c.last=null;
        publish(player,c);
    }
    static void loadHour(ServerPlayer player, int hour) {
        if (HourField.stopped(player) || !canCast(player) || !MindMenu.validHour(hour)) return;
        Controls c=controlsFor(player);
        if (c.mode==Mode.TIME && c.hour!=12) HourSpells.cancel(player);
        c.interrupt();
        c.avenger.cancel(player);
        c.mode=Mode.TIME;
        c.hour=hour;
        MindMenu.notifyLoaded(player,hour,true);
        publish(player,c);
    }
    static WardFrame ward(ServerPlayer player) {
        RhoAias field = controlsFor(player).ward;
        return field == null ? null : field.snapshot();
    }

    private static boolean interrupted(ServerPlayer player, Controls control) {
        return !canChannel(player) || relic(player.getMainHandItem()) != control.focus
                || control.slot != player.getInventory().selected
                || player.hurtTime > control.lastHurt || control.lance.wounded(player)
                || control.ea != null && control.ea.displaced()
                || control.vault != null && control.vault.displaced();
    }

    static long thrustId(ServerPlayer player) {
        var cast = controlsFor(player).gaeBolg;
        return cast == null ? 0 : cast.id();
    }

    static void confirmThrust(ServerPlayer player, GaeBolgSignal.Confirm press) {
        Controls c = controlsFor(player);
        if (c.gaeBolg == null || c.gaeBolg.id() != press.id()) return;
        if (c.mode != Mode.GAE_BOLG || HourField.stopped(player) || interrupted(player, c)) { c.interrupt(); return; }
        var cast = c.gaeBolg;
        c.gaeBolg = null;
        c.slot = -1;
        cast.thrust();
    }

    static boolean freeToSwim(ServerPlayer player) {
        Controls c=controls.get(player);
        return c==null || (c.slot<0 && c.pending==null && c.ea==null);
    }

    static void handle(ServerPlayer player, Action action) {
        if (HourField.stopped(player)) return;
        if (MoonRiver.riding(player)!=null) return;
        if (action!=Action.MOON_PRESS && action!=Action.MOON_RELEASE) MoonRiver.cancel(player);
        Controls control = controlsFor(player);
        Mode item = relic(player.getMainHandItem());
        if (action == Action.CANCEL || control.slot >= 0 && interrupted(player, control)) {
            control.avenger.cancel(player);
            if (control.mode==Mode.TIME && control.hour!=12) HourSpells.cancel(player);
            control.interrupt();
        } else if (action == Action.SWORD_ATTACK || action == Action.SWORD_BACK) {
            if (item!=null && item.sword!=null && canChannel(player) && control.slot<0
                    && (control.strokes.isEmpty() || !control.strokes.getLast().travelling())) {
                control.melee.start(player,item.sword,action==Action.SWORD_BACK);
            }
            return;
        } else if (action == Action.TIME_RELEASE) {
            if (control.lowerHeld) {
                control.lowerHeld=false; control.slot=-1;
                HourSpells.release(player,control.hour);
            } else if (control.casting()) release(player, control);
        } else if (!canChannel(player)) {
            player.displayClientMessage(Component.translatable("message.cleavetime.casting_unavailable"), true);
        } else if (item == Mode.RHONGOMYNIAD || item == null && control.mode == Mode.RHONGOMYNIAD
                && (action == Action.RHONGO_PRESS || action == Action.RHONGO_RELEASE)) {
            switch (action) {
                case RHONGO_PRESS -> {
                    if (control.slot < 0 && control.lance.press(player, item == null)) {
                        control.slot = player.getInventory().selected;
                        control.focus = item;
                        control.lastHurt = player.hurtTime;
                    }
                }
                case RHONGO_RELEASE -> {
                    if (control.lance.channeling()) {
                        control.lance.release(player);
                        // Once planted, the seal can finish opening with the button up.
                        // Keep checking the original slot and damage through the reveal.
                        if (!control.lance.channeling()) {
                            control.slot = -1;
                            control.focus = null;
                        }
                    }
                }
                case RHONGO_STRIKE, RHONGO_LEFT, RHONGO_RIGHT, RHONGO_FORWARD, RHONGO_FORWARD_LEFT, RHONGO_FORWARD_RIGHT -> {
                    if (control.slot < 0 && control.lance.attack(player,
                            action == Action.RHONGO_LEFT || action == Action.RHONGO_FORWARD_LEFT ? 1 :
                            action == Action.RHONGO_RIGHT || action == Action.RHONGO_FORWARD_RIGHT ? -1 : 0,
                            action == Action.RHONGO_FORWARD || action == Action.RHONGO_FORWARD_LEFT || action == Action.RHONGO_FORWARD_RIGHT)) {
                        control.slot = player.getInventory().selected;
                        control.focus = item;
                        control.lastHurt = player.hurtTime;
                    }
                }
                default -> { }
            }
        } else if (item == null || action == Action.SWORD_PRESS || action == Action.SWORD_RELEASE
                || action == Action.EA_PRESS || action == Action.EA_RELEASE || action == Action.EA_RISE || action == Action.EA_HOVER
                || action == Action.EXPLOSION_PRESS || action == Action.EXPLOSION_RELEASE) {
            Mode selected = item == null ? control.mode : item;
            switch (action) {
                case SELECT_SKY, SELECT_UNBOUND, SELECT_CLEAVE, SELECT_TIME, SELECT_EXCALIBUR, SELECT_MORGAN, SELECT_FOLD, SELECT_FOLD_AUTO, SELECT_RHO_AIAS, SELECT_EXPLOSION, SELECT_EA, SELECT_VAULT, SELECT_CHAIN, SELECT_VAULT_SKY, SELECT_AVENGER, SELECT_GAE_BOLG, SELECT_FLOWER, SELECT_MOON, SELECT_RHONGOMYNIAD -> {
                    if(control.mode==Mode.TIME && control.hour!=12) HourSpells.cancel(player);
                    if (action == Action.SELECT_TIME && control.hour != 12) {
                        control.interrupt();
                        control.hour=12;
                        MindMenu.sync(player,12);
                    }
                    for (Mode mode : Mode.values()) {
                        if (mode.select == action && mode != control.mode) {
                            if (mode.fold() && !FoldSpell.switchMode(player,mode == Mode.FOLD_AUTO)) {
                                player.displayClientMessage(Component.translatable("message.cleavetime.fold_target", FoldField.RANGE),true);
                                control.last = null; // Correct the client's optimistic key switch.
                                break;
                            }
                            if (!(control.foldHeld && mode.fold())) control.interrupt();
                            control.mode = mode;
                            control.avenger.tick(player,mode==Mode.AVENGER,control.station);
                            break;
                        }
                    }
                }
                case MOON_PRESS -> {
                    if (selected==Mode.MOON && freeToSwim(player)) MoonRiver.press(player);
                }
                case MOON_RELEASE -> {
                    if (selected==Mode.MOON) MoonRiver.release(player);
                }
                case AIM -> {
                    if (control.mode.cleave() && control.aimForward == null) {
                        control.aimForward = player.getLookAngle();
                        control.slot = player.getInventory().selected;
                        control.lastHurt = player.hurtTime;
                    }
                }
                case VAULT_RECALL -> {
                    if ((selected==Mode.VAULT || selected==Mode.VAULT_SKY) && control.station!=null) {
                        control.station.close();
                        control.station=null;
                        player.displayClientMessage(Component.translatable("hud.cleavetime.vault_recalled"),true);
                    }
                }
                case VAULT_PARK, VAULT_FIRE, VAULT_PRESS -> {
                    if (!selected.treasury() || control.slot >= 0) break;
                    if (selected!=Mode.CHAIN && control.station!=null) {
                        control.station.trigger();
                        break;
                    }
                    // A stale fire request just after a distance trigger must not start a second cast.
                    if (action==Action.VAULT_FIRE) break;
                    if (action==Action.VAULT_PARK) {
                        if (selected==Mode.CHAIN) break;
                        control.station=VaultCast.Station.place(player,selected==Mode.VAULT_SKY);
                        if (control.station==null)
                            player.displayClientMessage(Component.translatable("hud.cleavetime.sky_blocked"),true);
                        break;
                    }
                    control.slot = player.getInventory().selected;
                    control.lastHurt = player.hurtTime;
                    control.startVault(player);
                }
                case VAULT_RELEASE -> control.releaseVault(player);
                case EA_PRESS -> {
                    if (selected != Mode.EA || control.slot >= 0 || !EaCast.canRise(player)) break;
                    control.focus = item;
                    control.slot = player.getInventory().selected;
                    control.lastHurt = player.hurtTime;
                    control.ea = new EaCast(player);
                }
                case EA_RISE, EA_HOVER -> {
                    if (selected == Mode.EA && control.ea != null) control.ea.setRising(action == Action.EA_RISE);
                }
                case EA_RELEASE -> {
                    if (control.ea == null) break;
                    if (control.focus == null && control.ea.age() >= EaCast.DRAW_TICKS) materialize(player, control);
                    control.finishEa(true);
                    control.focus = null;
                    control.slot = -1;
                }
                case GAE_BOLG_PRESS -> {
                    if (selected != Mode.GAE_BOLG || control.slot >= 0) break;
                    long now = player.level().getGameTime();
                    if (now < control.nextThrust) break;
                    control.gaeBolg = GaeBolg.begin(player);
                    if (control.gaeBolg == null) {
                        player.displayClientMessage(Component.translatable("message.cleavetime.gae_bolg_aim"), true);
                        break;
                    }
                    control.nextThrust = now + GaeBolg.COOLDOWN;
                    control.slot = player.getInventory().selected;
                    control.lastHurt = player.hurtTime;
                }
                case WARD_PRESS -> {
                    if (control.mode != Mode.RHO_AIAS || control.ward != null) break;
                    control.ward = new RhoAias(player);
                    control.slot = player.getInventory().selected;
                    control.lastHurt = player.hurtTime;
                }
                case WARD_RELEASE -> { if (control.ward != null) control.interrupt(); }
                case EXPLOSION_PRESS -> {
                    if (selected != Mode.EXPLOSION || control.explosion != null) break;
                    var target = RewindTarget.pick(player).orElse(null);
                    if (target == null) {
                        player.displayClientMessage(Component.translatable("message.cleavetime.explosion_aim", RewindTarget.RANGE), true);
                        break;
                    }
                    control.focus = item;
                    control.explosion = new ExplosionSpell(player, target.surface());
                    control.slot = player.getInventory().selected;
                    control.lastHurt = player.hurtTime;
                }
                case EXPLOSION_RELEASE -> {
                    if (control.explosion == null) break;
                    if (control.explosion.formed()) materialize(player, control);
                    control.explosion.release(player);
                    control.explosion = null;
                    control.focus = null;
                    control.slot = -1;
                }
                case FOLD_PRESS -> {
                    if (!control.mode.fold() || control.foldHeld || FoldSpell.dispel(player)) break;
                    control.foldHeld = true;
                    control.slot = player.getInventory().selected;
                    control.lastHurt = player.hurtTime;
                }
                case FOLD_RELEASE -> {
                    if (!control.mode.fold() || !control.foldHeld) break;
                    var aim = FoldSpell.aim(player, control.mode == Mode.FOLD_AUTO);
                    control.interrupt();
                    if (aim != null && FoldSpell.open(player, aim)) player.swing(InteractionHand.MAIN_HAND, false);
                    else player.displayClientMessage(Component.translatable("message.cleavetime.fold_target", FoldField.RANGE), true);
                }
                case TIME_PRESS -> {
                    if (control.mode==Mode.TIME && control.hour!=12) {
                        if (!control.lowerHeld) {
                            control.lowerHeld=true; control.slot=player.getInventory().selected; control.lastHurt=player.hurtTime;
                            HourSpells.press(player,control.hour);
                        }
                        break;
                    }
                    if (control.mode == Mode.TIME && !control.casting()) {
                        var target = RewindTarget.pick(player).orElse(null);
                        if (target == null) {
                            player.displayClientMessage(Component.translatable("message.cleavetime.time_aim", RewindTarget.RANGE), true);
                            break;
                        }
                        control.slot = player.getInventory().selected;
                        control.center = target.block();
                        control.sealOrigin = target.surface();
                        control.facing = Vec3.directionFromRotation(0, player.getYRot());
                        control.phase = Phase.CHARGING;
                        control.rewoundBlocks = List.of();
                        control.ticks = 0;
                        control.lastHurt = player.hurtTime;
                        control.castId++;
                    }
                }
                case SWORD_PRESS -> {
                    if (selected.sword != null && control.swordTicks < 0 && control.introTicks < 0
                            && (control.strokes.isEmpty() || !control.strokes.getLast().travelling())) {
                        control.melee.clear();
                        control.focus = item;
                        control.introTicks = item == null ? 0 : selected.sword.projectionTicks();
                        control.swordStarted = player.serverLevel().getGameTime() + selected.sword.introTicks() - control.introTicks;
                        control.slot = player.getInventory().selected;
                        control.lastHurt = player.hurtTime;
                    }
                }
                case HOUR_CUT -> { if(control.mode==Mode.TIME && control.hour==10) HourSpells.cut(player); }
                case SWORD_RELEASE -> {
                    SwordForm sword = control.activeMode().sword;
                    if (control.introTicks >= 0) { control.interrupt(); break; }
                    if (sword == null || control.swordTicks < 0) break;
                    int held = control.swordTicks;
                    var pressure = control.pressure;
                    control.interrupt();
                    if (held >= sword.chargeTicks) {
                        SwordBeam beam = SwordBeam.prepare(player, sword, held);
                        var flight = new SwordBeam.Flight(beam,pressure);
                        control.strokes.add(flight);
                        SwordSignal.broadcast(player,flight.predict(player,0),true);
                        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                                sword == SwordForm.MORGAN ? CleaveTime.MORGAN_RELEASE.get() : CleaveTime.EXCALIBUR_RELEASE.get(),
                                SoundSource.PLAYERS, 1.2f, 1f);
                    }
                }
                default -> { }
            }
        }
        publish(player, control);
    }

    private static void release(ServerPlayer player, Controls control) {
        if (control.phase != Phase.READY) {
            control.end(Phase.CANCELLED);
            return;
        }
        LocalTime.RewindPoint point = LocalTime.mark(control.level);
        LocalTime.Result result = LocalTime.check(player, control.center, point);
        if (result != LocalTime.Result.SUCCESS) {
            control.end(Phase.CANCELLED);
            reportRewindFailure(player, result);
            return;
        }
        control.releasedAt = control.level.getGameTime();
        control.end(Phase.RELEASED);
        control.pending = new PendingRewind(control.state(), point);
        control.ticksUntilRecovery = REWIND_RECOVERY_TICK;
    }

    private static void recover(ServerPlayer player, Controls control) {
        PendingRewind pending = control.pending;
        control.pending = null;
        State release = pending.release;
        LocalTime.Result result = LocalTime.restoreWithLanding(player, release.targetBlock, pending.point, (samples, landing) -> {
            if (control.castId == release.castId) control.rewoundBlocks = samples;
            if (landing != null && RewindMemory.supported(player))
                new RewindMemory(release.castId,release.targetBlock,true,
                        Map.of(landing,control.level.getBlockState(landing))).send(player);
            if (player.connection.hasChannel(Recovery.TYPE))
                PacketDistributor.sendToPlayer(player, new Recovery(release.withSamples(samples)));
        });
        if (result != LocalTime.Result.SUCCESS) {
            if (control.castId == release.castId) control.end(Phase.CANCELLED);
            reportRewindFailure(player, result);
        }
    }

    private static void reportRewindFailure(ServerPlayer player, LocalTime.Result result) {
        String key = switch (result) {
            case HISTORY_UNAVAILABLE -> "history_unavailable";
            case BOUNDARY -> "time_boundary";
            case CONFLICT -> "time_conflict";
            case TERRAIN_PROTECTED -> "terrain_protected";
            case SUCCESS -> throw new IllegalStateException();
        };
        player.displayClientMessage(Component.translatable("message.cleavetime." + key), true);
    }

    static void finishCut(ServerPlayer player, Stroke stroke) {
        if (HourField.stopped(player)) return;
        Controls control = controls.get(player);
        if (control == null || control.level != player.serverLevel() || control.aimForward == null) return;
        Vec3 forward = control.aimForward;
        boolean valid = !interrupted(player, control) && stroke.eye.distanceToSqr(player.getEyePosition()) <= 1.25 * 1.25
                && stroke.rays.size() >= 2 && stroke.rays.size() <= MAX_STROKE_POINTS;
        control.interrupt();
        if (valid && stroke.rays.stream().allMatch(ray -> validRay(ray, forward))) {
            boolean sky = control.mode == Mode.SKY;
            boolean unbound = sky || control.mode == Mode.UNBOUND;
            Component result = Cleave.castPath(player.serverLevel(), stroke.eye, stroke.rays, player, unbound, sky);
            HourSpells.remember(player,stroke.eye,stroke.rays,Math.min(48,Cleave.range(unbound)));
            player.swing(InteractionHand.MAIN_HAND, false);
            player.displayClientMessage(result, true);
        }
        publish(player, control);
    }

    private static boolean validRay(Vec3 ray, Vec3 forward) {
        double length = ray.lengthSqr();
        return length >= 0.96 && length <= 1.04 && ray.dot(forward) > 0.025;
    }

    public static void afterTick(ServerPlayer player) {
        MindMenu.tick(player);
        boolean stopped=HourField.stopped(player);
        if (!controls.containsKey(player) && !canCast(player) && !stopped && !player.getMainHandItem().is(CleaveTime.RHONGOMYNIAD.get())) return;
        Controls control = controlsFor(player);
        boolean swimming=MoonRiver.riding(player)!=null;
        if (stopped || swimming) control.melee.clear();
        else control.melee.tick(player);
        control.avenger.tick(player,!swimming && control.mode==Mode.AVENGER,control.station);
        if (control.slot >= 0 && (stopped || interrupted(player, control))) {
            if (control.lowerHeld) HourSpells.cancel(player);
            control.interrupt();
        }
        else if (control.phase == Phase.CHARGING && ++control.ticks >= CAST_TICKS) control.phase = Phase.READY;
        else if ((control.phase == Phase.RELEASED || control.phase == Phase.CANCELLED) && --control.remainingEffect <= 0) {
            control.phase = Phase.IDLE;
            control.center = null;
            control.sealOrigin = null;
            control.rewoundBlocks = List.of();
            control.ticks = 0;
        }
        boolean drawing = control.lance.channeling();
        if (drawing) control.lastHurt = player.hurtTime;
        if (control.lance.needsItem()) materialize(player, control);
        control.lance.tick(player, player.getMainHandItem().is(CleaveTime.RHONGOMYNIAD.get()) && canChannel(player));
        if (drawing && !control.lance.channeling()) { control.focus = null; control.slot = -1; }
        if (control.pending != null && --control.ticksUntilRecovery == 0) recover(player, control);
        if (control.casting() && ++control.previewTicks >= 16) {
            control.previewTicks = 0;
            if (RewindMemory.supported(player)) {
                var cells = LocalTime.preview(control.level,control.center,CAST_TICKS-control.ticks);
                if (control.preview == null ? !cells.isEmpty() : !control.preview.cells().equals(cells)) {
                    control.preview = new RewindMemory(control.castId,control.center,false,cells);
                    control.preview.send(player);
                }
            }
        }
        if (control.introTicks >= 0) {
            SwordForm form = control.activeMode().sword;
            if (++control.introTicks == form.projectionTicks()) materialize(player, control);
            if (control.introTicks == form.introTicks()) {
                control.introTicks = -1;
                control.swordTicks = 0;
                control.swordStarted = player.serverLevel().getGameTime();
                control.pressure = new SwordBeam.Charge(form);
            }
        } else if (control.swordTicks >= 0 && control.swordTicks < control.activeMode().sword.fullChargeTicks()) {
            ++control.swordTicks;
        }
        if (control.swordTicks > 0 && control.pressure != null) control.pressure.advance(player,player.position(),true);
        control.strokes.removeIf(stroke -> stroke.advance(player));
        control.lastHurt = player.hurtTime;
        if (control.gaeBolg != null && !control.gaeBolg.ongoing()) control.interrupt();
        if (control.ward != null) control.ward.tick(player);
        if (control.chain!=null && control.chain.advance(player)) control.chain=null;
        if (control.station!=null) {
            if (!player.isAlive() || player.isRemoved() || player.isSpectator() || !player.mayBuild()) {
                control.station.close();
                control.station=null;
            } else {
                var shot=control.station.tick(player);
                if (shot!=null) {
                    control.avenger.fired(player,control.station);
                    control.volleys.add(shot);
                    control.station=null;
                    control.nextVault=player.serverLevel().getGameTime()+1;
                }
            }
        }
        if (control.eaDescent != null && !control.eaDescent.tick(player)) control.eaDescent = null;
        if (control.queuedVault) control.startVault(player);
        if (control.vault != null) {
            var shot = control.vault.tick();
            if (shot != null) control.volleys.add(shot);
        }
        if (!control.volleys.isEmpty()) {
            if (!player.isAlive() || player.isRemoved() || player.isSpectator()) control.stopVolleys();
            else control.volleys.removeIf(wave -> wave.advance(player));
        }
        if (control.ea != null) {
            if (control.focus == null && control.ea.age() >= EaCast.DRAW_TICKS) materialize(player, control);
            control.ea.tick();
        }
        if (control.explosion != null) {
            if (control.focus == null && control.explosion.formed()) materialize(player, control);
            control.explosion.holding(player);
        }
        publish(player, control);
    }

    private static void publish(ServerPlayer player, Controls control) {
        State state = control.state();
        Mode item = relic(player.getMainHandItem());
        SwordForm visible = canChannel(player) ? (item == null ? state.mode : item).sword : null;
        long started = state.swordTicks >= 0 || state.introTicks >= 0 ? control.swordStarted : -1;
        boolean refresh = started >= 0 && (player.tickCount + player.getId()) % 40 == 0;
        if (visible != control.lastVisibleForm || started != control.lastVisibleStart || refresh) {
            SwordSignal.broadcast(player,new SwordSignal(player.getId(),visible,started,player.position(),player.getYRot()),false);
            control.lastVisibleForm = visible;
            control.lastVisibleStart = started;
        }
        if (!state.equals(control.last)) {
            if (player.connection.hasChannel(State.TYPE)) {
                // Mode and aim can change during the release tail. Send the position list only on entry.
                boolean sameRelease = state.phase == Phase.RELEASED && control.last != null
                        && control.last.phase == Phase.RELEASED && control.last.castId == state.castId;
                State payload = sameRelease ? state.withSamples(List.of()) : state;
                PacketDistributor.sendToPlayer(player, payload);
            }
            control.last = state;
        }
    }

    public static void leave(ServerPlayer player) {
        HourField.forget(player);
        for (var c : controls.values()) if (c.gaeBolg != null && c.gaeBolg.targets(player)) c.interrupt();
        dev.cleavetime.flower.FlowerSpell.leave(player);
        MoonRiver.leave(player);
        MindMenu.close(player);
        HourSpells.cancel(player);
        Controls control = controls.get(player);
        if (control != null) {
            control.melee.clear();
            if (control.gaeBolg != null || control.ward != null || control.explosion != null || control.ea != null || control.vault != null || control.queuedVault) control.interrupt();
            control.avenger.cancel(player);
            control.lance.leave(player);
            control.stopVolleys();
        }
    }
    public static void unload(ServerLevel level) {
        dev.cleavetime.flower.FlowerSpell.unload(level);
        MoonRiver.unload(level);
        MindMenu.unload(level);
        for (Controls c : controls.values()) if (c.level == level && (c.gaeBolg != null || c.ea != null || c.vault != null)) c.interrupt();
        controls.values().removeIf(control -> control.level == level);
        RhoAias.unload(level);
    }
}
