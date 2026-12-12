package dev.cleavetime.time;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** VI. A single personal address, never a copy of the player, their inventory, or a chunk. */
public final class ReturnHour {
    private static final String KEY = "cleavetime:homecoming";
    public static final int OPEN = 14;
    public static final int TRAVEL = 60;
    private final ServerPlayer player;
    private final Vec3 start, foot, facing;
    private final double radius;
    private final long opened;
    private boolean released;

    private ReturnHour(ServerPlayer p) {
        player = p;
        start = p.position();
        opened = p.level().getGameTime();
        facing = Vec3.directionFromRotation(0, p.getYRot()).normalize();
        // Fit the window before a mine wall and below the tunnel ceiling.
        Vec3 eye = start.add(0, 1.35, 0);
        double distance = Math.clamp(clearance(p, eye, facing, 4.65) - .35, .8, 4.3);
        foot = start.add(facing.scale(distance));
        double height = clearance(p, foot.add(0, .08, 0), new Vec3(0, 1, 0), 4.3);
        radius = Math.clamp(Math.min(.51 * distance, .46 * height), .74, 2.06);
    }

    private static double clearance(ServerPlayer p, Vec3 from, Vec3 dir, double max) {
        var clip = new ClipContext(from, from.add(dir.scale(max)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p);
        return from.distanceTo(p.level().clip(clip).getLocation());
    }

    private static boolean hazard(BlockState s) {
        return s.is(BlockTags.FIRE) || s.is(BlockTags.PORTALS) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.CACTUS)
                || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.SWEET_BERRY_BUSH)
                || s.is(Blocks.POINTED_DRIPSTONE) || CampfireBlock.isLitCampfire(s);
    }

    private static boolean safe(ServerPlayer p, Vec3 at) {
        var l = p.serverLevel();
        var floor = BlockPos.containing(at.add(0, -.05, 0));
        var body = p.getDimensions(Pose.STANDING).makeBoundingBox(at);
        if (!l.isInWorldBounds(floor) || body.maxY > l.getMaxBuildHeight()
                || !l.getWorldBorder().isWithinBounds(body)) return false;
        // May be far outside simulation distance. Read the saved landing chunk only on final use.
        var below = l.getBlockState(floor);
        return below.isFaceSturdy(l, floor, Direction.UP) && !hazard(below)
                && l.noCollision(p, body) && !l.containsAnyLiquid(body)
                && l.getBlockStates(body).noneMatch(ReturnHour::hazard);
    }

    static boolean press(ServerPlayer p, Map<UUID, ReturnHour> doors) {
        var l = p.serverLevel();
        if (p.isPassenger() || p.isSleeping()) return false;
        if (doors.containsKey(p.getUUID())) return true;
        var data = p.getPersistentData();
        if (p.isShiftKeyDown() || !data.contains(KEY)) {
            if (!safe(p, p.position())) return false;
            CompoundTag home = new CompoundTag();
            home.putString("dimension", l.dimension().location().toString());
            home.putDouble("x", p.getX());
            home.putDouble("y", p.getY());
            home.putDouble("z", p.getZ());
            home.putFloat("yaw", p.getYRot());
            home.putFloat("pitch", p.getXRot());
            data.put(KEY, home);
            // A mark has one point. The owner's client remembers its own view, never sent over the wire.
            HourTrace.show(l, 6, p.getId(), 46, List.of(p.position()));
            var pos = p.blockPosition();
            p.displayClientMessage(Component.translatable("mind.cleavetime.h6.mark", pos.getX(), pos.getY(), pos.getZ()), true);
            l.playSound(null, pos, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.PLAYERS, .7f, 1.37f);
            return true;
        }
        if (!data.getCompound(KEY).getString("dimension").equals(l.dimension().location().toString())) {
            message(p, "far");
            return true;
        }
        var door = new ReturnHour(p);
        doors.put(p.getUUID(), door);
        // A door uses the foot and the tip of a horizontal radius in the casting direction.
        HourTrace.show(l, 6, p.getId(), TRAVEL + 1, List.of(door.foot, door.foot.add(door.facing.scale(door.radius))));
        l.playSound(null, BlockPos.containing(door.foot), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, .86f, .89f);
        message(p, "open");
        return true;
    }

    private static void message(ServerPlayer p, String key) {
        p.displayClientMessage(Component.translatable("mind.cleavetime.h6." + key), true);
    }

    void release() {
        // Tap opens the door for three seconds. Holding through the opening lets go on release.
        if (player.level().getGameTime() - opened >= OPEN) released = true;
    }

    void close(ServerLevel l) {
        HourTrace.show(l, 6, player.getId(), 0, List.of(foot));
    }

    boolean finished(ServerLevel l) {
        var p = player;
        if (p.isRemoved() || !p.isAlive() || p.level() != l || !p.mayBuild() || p.isSpectator()
                || p.isPassenger() || p.isSleeping() || p.isShiftKeyDown() || p.distanceToSqr(start) > 64) {
            close(l);
            if (p.level() == l && !p.isRemoved()) message(p, "cancel");
            return true;
        }
        long age = l.getGameTime() - opened;
        var offset = p.position().subtract(foot);
        double forward = offset.dot(facing);
        double sideways = offset.x * facing.z - offset.z * facing.x;
        boolean entering = forward >= -.42 && forward <= 1.6 && Math.abs(sideways) <= radius && Math.abs(offset.y) < radius;
        if (age == OPEN || age == 34 || age == 51)
            l.playSound(null, BlockPos.containing(foot), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS,
                    .8f, age == OPEN ? .75f : age == 34 ? 1f : 1.5f);
        if (age < OPEN || (!entering && !released && age < TRAVEL)) return false;
        close(l);
        var data = p.getPersistentData();
        var home = data.getCompound(KEY);
        Vec3 at = new Vec3(home.getDouble("x"),home.getDouble("y"),home.getDouble("z"));
        if (!l.dimension().location().toString().equals(home.getString("dimension")) || !safe(p, at)
                || !p.teleportTo(l, at.x, at.y, at.z, Set.of(), home.getFloat("yaw"), home.getFloat("pitch"))) {
            message(p, "blocked");
            return true;
        }
        data.remove(KEY);
        p.setDeltaMovement(Vec3.ZERO);
        p.hurtMarked = true;
        p.fallDistance = 0;
        l.playSound(null, BlockPos.containing(foot), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, .7f, 1.15f);
        l.playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.15f, .72f);
        HourTrace.show(l, 6, -2-p.getId(), 32, List.of(at));
        message(p, "arrive");
        return true;
    }
}
