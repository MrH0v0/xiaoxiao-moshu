package dev.cleavetime.ea;

import dev.cleavetime.world.TerrainDestruction;
import io.netty.buffer.Unpooled;
import java.util.LinkedHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class EaRiftTests {
    @GameTest(template = "arena", batch = "cleavetime_ea_ignition")
    public static void pressureReachesTheFirstSliceAfterThePointingBeat(GameTestHelper test) {
        var level = test.getLevel();
        var rule = level.getGameRules().getRule(TerrainDestruction.RULE);
        boolean previous = rule.get();
        BlockPos base = fixtureBase(test);
        BlockPos ground = base.east(2);
        BlockState original = level.getBlockState(ground);
        var caster = test.makeMockServerPlayerInLevel();
        Vec3 source = Vec3.atCenterOf(base).add(0, .95, 0);
        caster.setPos(source);
        var enemy = target(test, EntityType.SKELETON, source.add(2.5, -.3, .2));
        try {
            rule.set(true, level.getServer());
            level.setBlockAndUpdate(ground, Blocks.STONE.defaultBlockState());
            EaRift.launch(caster, source, new Vec3(1, 0, 0), EaCast.IGNITION_TICKS);
            for (int i = 0; i < EaCast.IGNITION_TICKS; i++) {
                EaRift.tick(level);
                test.assertTrue(enemy.getHealth() == 100 && level.getBlockState(ground).is(Blocks.STONE),
                        "The initial sword movement damaged the target or terrain before the wind departed");
            }
            EaRift.tick(level);
            test.assertTrue(enemy.getHealth() == 52 && level.getBlockState(ground).isAir(),
                    "First contact should damage the target and open the same terrain slice");
        } finally {
            EaRift.unload(level);
            level.setBlockAndUpdate(ground, original);
            rule.set(previous, level.getServer());
            caster.discard();
            enemy.discard();
        }
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_air_shear")
    public static void uncutSurfaceAndOpenSkyEachSignalOneShear(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos base = fixtureBase(test);
        BlockPos wall = base.east(2);
        var old = level.getBlockState(wall);
        try {
            level.setBlockAndUpdate(wall, Blocks.BEDROCK.defaultBlockState());
            var ray = new EaScar(Vec3.atCenterOf(base), new Vec3(1, 0, 0));
            EaImpact contact = ray.unbrokenContact(level, 0, 4);
            test.assertTrue(contact != null && contact.source().equals(wall) && contact.firstContact() && !contact.airBurst()
                    && contact.material().isAir() && level.getBlockState(wall).is(Blocks.BEDROCK),
                    "The intact wall should supply a single visual shear without dislodging material");
            test.assertTrue(ray.unbrokenContact(level, 4, 8) == null, "The first crossing was signalled twice");
            Vec3 start = Vec3.atCenterOf(base.above(3));
            var sky = new EaScar(start, new Vec3(0, 1, 0));
            test.assertTrue(sky.unbrokenContact(level, 0, 4) == null, "A clear sky shear preceded the front");
            EaImpact end = sky.unbrokenContact(level, EaRift.RANGE - 4, EaRift.RANGE);
            test.assertTrue(end != null && end.airBurst() && end.source().equals(BlockPos.containing(start.add(0, EaRift.RANGE, 0)))
                    && end.material().isAir() && sky.unbrokenContact(level, EaRift.RANGE - 4, EaRift.RANGE) == null,
                    "An air cast should finish with one shear and no rock fragments");
        } finally {
            level.setBlockAndUpdate(wall, old);
        }
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_debris")
    public static void surfaceFragmentsKeepMaterialAndExpire(GameTestHelper test) {
        var world = test.getLevel();
        long now = world.getGameTime();
        var source = test.absolutePos(new BlockPos(2, 3, 1));
        var fresh = new EaImpact(source, Blocks.RED_SANDSTONE.defaultBlockState(), now, -.82f, .4f, true);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            EaImpact.CODEC.encode(buf, fresh);
            EaSignal.accept(world, EaImpact.CODEC.decode(buf));
            EaSignal.accept(world, new EaImpact(source, Blocks.SANDSTONE.defaultBlockState(), now - EaImpact.LIFETIME, .6f, .4f, false));
            EaSignal.expire(world);
            test.assertTrue(EaSignal.impacts(world).equals(java.util.List.of(fresh)),
                    "Expired rock should clear, while the fresh rock retains its origin, original block state and outward direction");
            EaSignal.bind(null);
            test.assertTrue(EaSignal.impacts(world).isEmpty(), "Debris from the last level survived a world change");
        } finally {
            buf.release();
            EaSignal.bind(null);
        }
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_rift_combat")
    public static void advancingFrontHitsTheVolumeOnce(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Vec3 origin = Vec3.atCenterOf(fixtureBase(test)).add(0, 3, 0);
        var caster = test.makeMockServerPlayerInLevel();
        caster.setGameMode(GameType.SURVIVAL);
        caster.setPos(origin.add(1, -0.3, 0.5));
        float health = caster.getHealth();
        var edge = target(test, EntityType.SILVERFISH, origin.add(2.05, -0.1, 1.6));
        var crossing = target(test, EntityType.SKELETON, origin.add(3.98, -0.5, 0));
        var far = target(test, EntityType.SKELETON, origin.add(9.2, -0.5, 0));
        var outside = target(test, EntityType.SKELETON, origin.add(2.6, -0.5, -2.6));
        var friend = target(test, EntityType.SKELETON, origin.add(2.4, -0.5, 0.4));
        var scoreboard = level.getScoreboard();
        var team = scoreboard.addPlayerTeam("ea_rift_allies");
        scoreboard.addPlayerToTeam(caster.getScoreboardName(), team);
        scoreboard.addPlayerToTeam(friend.getScoreboardName(), team);
        try {
            EaRift.launch(caster, origin, new Vec3(1, 0, 0));
            caster.setYRot(180);
            test.assertTrue(crossing.getHealth() == 100, "Release damaged a mob before travel began");
            EaRift.tick(level);
            test.assertTrue(edge.getHealth() < 100, "A small hitbox intersecting the segment was missed");
            test.assertTrue(crossing.getHealth() == 52, "The first slice did not strike the crossing mob");
            test.assertTrue(crossing.getDeltaMovement().y > 0, "Direct hit did not lift the target");
            test.assertTrue(crossing.getDeltaMovement().x > 1 && Math.abs(crossing.getDeltaMovement().z) < .03,
                    "A centre hit should carry the body down the attack axis");
            test.assertTrue(edge.getDeltaMovement().x > .45 && edge.getDeltaMovement().z > .4,
                    "A grazing hit should shed the target out of the pressure bank");
            test.assertTrue(far.getHealth() == 100, "The far mob was damaged before the wave arrived");
            test.assertTrue(caster.getHealth() == health && outside.getHealth() == 100 && friend.getHealth() == 100,
                    "The advancing wave damaged the caster, an ally, or a mob outside its radius");

            crossing.invulnerableTime = 0;
            EaRift.tick(level);
            test.assertTrue(crossing.getHealth() == 52, "The next slice struck the same entity again");
            test.assertTrue(far.getHealth() == 100, "The second slice reached past its front");
            EaRift.tick(level);
            test.assertTrue(far.getHealth() == 52, "The third slice missed the far mob");
        } finally {
            EaRift.unload(level);
            scoreboard.removePlayerTeam(team);
            caster.discard();
            edge.discard();
            crossing.discard();
            far.discard();
            outside.discard();
            friend.discard();
        }
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_contact_signals")
    public static void contactKeepsTheDamagedSurfaceAndDistinguishesEmptySky(GameTestHelper test) {
        var world = test.getLevel();
        long now = world.getGameTime();
        Vec3 point = Vec3.atCenterOf(fixtureBase(test)).add(.23, 1.05, -.44);
        var hit = new EaHit(7, 19, now, point, new Vec3(.6, 0, .8), 1.22f, true);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            EaHit.CODEC.encode(buf, hit);
            EaSignal.accept(world, EaHit.CODEC.decode(buf));
            EaSignal.accept(world, hit);
            EaSignal.accept(world, new EaHit(7, 20, now - EaHit.LIFETIME, point, hit.direction(), .8f, false));
            EaSignal.expire(world);
            test.assertTrue(EaSignal.hits(world).equals(java.util.List.of(hit)),
                    "Hit confirmation duplicated, lost its surface point or kept an expired victim");
            buf.clear();
            var section = new EaFault(point, point.add(5, 2, -3), now, 9.5f, 14, 18, Blocks.DEEPSLATE.defaultBlockState());
            EaFault.CODEC.encode(buf, section);
            EaSignal.accept(world, EaFault.CODEC.decode(buf));
            EaSignal.accept(world, section);
            EaSignal.accept(world, new EaFault(point, point.add(1, 0, 5), now - EaFault.LIFETIME, 4, 5, 6, section.material()));
            EaSignal.expire(world);
            test.assertTrue(EaSignal.faults(world).equals(java.util.List.of(section)),
                    "A measured bank, depth or stratum was lost, duplicated or kept after expiry");
            buf.clear();
            var empty = new EaImpact(BlockPos.containing(point), Blocks.AIR.defaultBlockState(), now, 0, 0, true, true);
            EaImpact.CODEC.encode(buf, empty);
            test.assertTrue(empty.equals(EaImpact.CODEC.decode(buf)), "Air expiry lost its sound/particle distinction on the wire");
            EaSignal.bind(null);
            test.assertTrue(EaSignal.hits(world).isEmpty() && EaSignal.faults(world).isEmpty(), "Damage or terrain from another level should have ended");
        } finally {
            EaSignal.bind(null);
            buf.release();
        }
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_rift_terrain")
    public static void obliqueRiftExposesLayersAndHonorsTerrainRule(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        var rule = level.getGameRules().getRule(TerrainDestruction.RULE);
        boolean savedRule = rule.get();
        var caster = test.makeMockServerPlayerInLevel();
        BlockPos base = fixtureBase(test);
        Vec3 origin = Vec3.atCenterOf(base).add(0, 0.95, 0);
        caster.setPos(origin);
        var original = new LinkedHashMap<BlockPos, BlockState>();
        var skippedTarget = target(test, EntityType.SKELETON, origin.add(6.1, -0.3, 0));
        BlockPos bedrock = base.east(3);
        BlockPos chest = base.east(2).south();
        BlockPos water = base.east(3).south();
        try {
            for (BlockPos pos : BlockPos.betweenClosed(base.offset(0, -2, -4), base.offset(11, 2, 4))) {
                original.put(pos.immutable(), level.getBlockState(pos));
                BlockState state = pos.getY() < base.getY() ? Blocks.DEEPSLATE.defaultBlockState()
                        : pos.getY() == base.getY() ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
                level.setBlockAndUpdate(pos, state);
            }
            level.setBlockAndUpdate(bedrock, Blocks.BEDROCK.defaultBlockState());
            level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            level.setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());

            rule.set(true, level.getServer());
            EaRift.launch(caster, origin, new Vec3(1, -0.15, 0));
            EaRift.tick(level);
            test.assertTrue(level.getBlockState(base.east(2)).isAir(), "The seam did not open in the first slice");
            test.assertTrue(level.getBlockState(base.east().south(2)).isAir()
                            && level.getBlockState(base.east().north(2)).is(Blocks.STONE),
                    "The banks on both sides kept the same elevation");
            test.assertTrue(level.getBlockState(base.east(2).below()).isAir()
                            && level.getBlockState(base.east(2).north(2).below()).is(Blocks.DEEPSLATE),
                    "The cut did not expose the original lower layer");
            test.assertTrue(level.getBlockState(base.east().north(2).above()).is(Blocks.STONE)
                            && level.getBlockState(base.east().north()).isAir(),
                    "The exposed bank did not gain a block moved from the cut");
            test.assertTrue(level.getBlockState(bedrock).is(Blocks.BEDROCK)
                            && level.getBlockEntity(chest) != null && level.getBlockState(water).is(Blocks.WATER),
                    "Terrain excavation touched an indestructible block, block entity or fluid");
            test.assertTrue(level.getBlockState(base.east(6)).is(Blocks.STONE)
                            && level.getBlockState(base.east(9)).is(Blocks.STONE),
                    "Terrain opened ahead of the advancing front");

            rule.set(false, level.getServer());
            EaRift.tick(level);
            test.assertTrue(level.getBlockState(base.east(6)).is(Blocks.STONE) && skippedTarget.getHealth() == 52,
                    "Turning terrain changes off failed to protect the ground or also disabled damage");

            rule.set(true, level.getServer());
            EaRift.tick(level);
            test.assertTrue(level.getBlockState(base.east(6)).is(Blocks.STONE)
                            && level.getBlockState(base.east(9)).isAir(),
                    "Re-enabling terrain changes failed to resume at the current front without replaying past cuts");
        } finally {
            EaRift.unload(level);
            rule.set(savedRule, level.getServer());
            original.forEach(level::setBlockAndUpdate);
            caster.discard();
            skippedTarget.discard();
        }
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_rift_sky")
    public static void verticalRiftKeepsGroundAndHitsAboveTheCaster(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        var caster = test.makeMockServerPlayerInLevel();
        BlockPos base = fixtureBase(test);
        BlockState original = level.getBlockState(base);
        Vec3 origin = Vec3.atCenterOf(base).add(0, 2, 0);
        Vec3 direction = new Vec3(0, 1, 0);
        caster.setPos(origin);
        var above = target(test, EntityType.SKELETON, origin.add(0, 6, 0));
        try {
            level.setBlockAndUpdate(base, Blocks.STONE.defaultBlockState());
            test.assertTrue(EaRift.side(direction).lengthSqr() > 0.99 && EaRift.up(direction).lengthSqr() > 0.99,
                    "A vertical cast produced a degenerate cross-section");
            EaRift.launch(caster, origin, direction);
            EaRift.tick(level);
            test.assertTrue(above.getHealth() == 100, "Vertical front hit too early");
            EaRift.tick(level);
            test.assertTrue(above.getHealth() == 52, "Vertical front did not hit the target above the caster");
            test.assertTrue(level.getBlockState(base).is(Blocks.STONE), "Vertical cast struck terrain beneath the caster");
        } finally {
            EaRift.unload(level);
            level.setBlockAndUpdate(base, original);
            caster.discard();
            above.discard();
        }
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_ground_fault")
    public static void shallowStrikeOpensTheExposedStratumAsItsFrontArrives(GameTestHelper test) {
        var level = test.getLevel();
        var caster = test.makeMockServerPlayerInLevel();
        var base = fixtureBase(test);
        var origin = Vec3.atCenterOf(base).add(0, 1.5, 0);
        var before = new LinkedHashMap<BlockPos, BlockState>();
        var rule = level.getGameRules().getRule(TerrainDestruction.RULE);
        boolean saved = rule.get();
        try {
            for (var pos : BlockPos.betweenClosed(base.offset(0, -3, -4), base.offset(25, 0, 4))) {
                before.put(pos.immutable(), level.getBlockState(pos));
                level.setBlock(pos, Blocks.STONE.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            }
            for (var pos : BlockPos.betweenClosed(base.offset(17, 8, -4), base.offset(22, 8, 4))) {
                before.put(pos.immutable(), level.getBlockState(pos));
                level.setBlock(pos, Blocks.STONE.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            }
            caster.setPos(origin);
            rule.set(true, level.getServer());
            EaRift.launch(caster, origin, new Vec3(1, -.40, 0));
            for (int i = 0; i < 4; i++) EaRift.tick(level);
            test.assertTrue(level.getBlockState(base.east(20)).is(Blocks.STONE), "The fault opened ahead of the pressure front");
            for (int i = 4; i < 7; i++) EaRift.tick(level);
            int openedColumns = 0;
            for (int z = -3; z <= 3; z++) {
                var column = base.offset(20, 0, z);
                if (level.getBlockState(column).isAir() && level.getBlockState(column.below(2)).isAir()) openedColumns++;
                test.assertTrue(level.getBlockState(column.above(8)).is(Blocks.STONE),
                        "The ground fault jumped to a disconnected bridge");
            }
            test.assertTrue(openedColumns >= 2, "The ray travelled below the hill without splitting its upper strata");
        } finally {
            EaRift.unload(level);
            rule.set(saved, level.getServer());
            before.forEach(level::setBlockAndUpdate);
            caster.discard();
        }
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_fault_ridge")
    public static void lateVerticalContactSeversARidgeBeyondTheRay(GameTestHelper test) {
        var level = test.getLevel();
        var caster = test.makeMockServerPlayerInLevel();
        var rule = level.getGameRules().getRule(TerrainDestruction.RULE);
        boolean saved = rule.get();
        var base = fixtureBase(test);
        var original = new LinkedHashMap<BlockPos, BlockState>();
        try {
            // A connected uphill surface with a deep cross-section and two separate terraces above it.
            // Thin portions of the fixture end in air so the fault cannot borrow depth from elsewhere.
            for (int x = -4; x <= 91; x++) for (int z = -39; z <= 39; z++) {
                var top = base.offset(x, Math.max(0, x / 5), z);
                int layers = x == 45 ? 32 : 2;
                for (int dy = 0; dy < layers; dy++) {
                    var p = top.below(dy);
                    original.put(p, level.getBlockState(p));
                    level.setBlock(p, dy < 3 ? Blocks.STONE.defaultBlockState() : Blocks.DEEPSLATE.defaultBlockState(), 2);
                }
            }
            var center = base.offset(45, 9, 0);
            var bridge = center.above(8);
            original.put(bridge, level.getBlockState(bridge));
            level.setBlock(bridge, Blocks.SANDSTONE.defaultBlockState(), 2);
            var felled = base.offset(42, 8, 2).above();
            var standing = base.offset(42, 8, 38).above();
            var beam = base.offset(48, 9, -4).above();
            var grass = base.offset(50, 10, 2).above();
            for (var root : java.util.List.of(felled, standing)) {
                for (int h = 0; h < 4; h++) fixtureBlock(level, original, root.above(h), Blocks.OAK_LOG.defaultBlockState());
                var crown = Blocks.OAK_LEAVES.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
                fixtureBlock(level, original, root.above(4), crown);
                for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL)
                    fixtureBlock(level, original, root.above(3).relative(side), crown);
            }
            fixtureBlock(level, original, beam, Blocks.OAK_LOG.defaultBlockState().setValue(
                    net.minecraft.world.level.block.RotatedPillarBlock.AXIS, net.minecraft.core.Direction.Axis.X));
            fixtureBlock(level, original, grass.below(), Blocks.GRASS_BLOCK.defaultBlockState());
            fixtureBlock(level, original, grass, Blocks.SHORT_GRASS.defaultBlockState());
            var protectedBlock = center.south(3).below(3);
            level.setBlock(protectedBlock, Blocks.CHEST.defaultBlockState(), 2);
            var source = Vec3.atCenterOf(base).add(0, 108, 0);
            caster.setPos(source);
            caster.setYRot(-90); // exactly vertical, orient the horizontal tear by the locked cast yaw
            rule.set(true, level.getServer());
            EaRift.launch(caster, source, new Vec3(0, -1, 0));
            for (int i = 0; i < 25; i++) EaRift.tick(level);
            test.assertTrue(level.getBlockState(base).is(Blocks.STONE) && level.getBlockState(center).is(Blocks.STONE),
                    "The earth moved before the descending wind touched it");
            for (int i = 25; i < EaRift.TRAVEL_TICKS; i++) EaRift.tick(level);
            test.assertTrue(level.getBlockState(base).isAir() && level.getBlockState(center).is(Blocks.STONE),
                    "The first puncture and a distant ridge opened in the same tick, or neither opened");
            for (int i = 0; i < 50; i++) EaRift.tick(level);
            int longest = 0, width = 0, deepest = 0, groups = 0;
            for (int z = -39; z <= 39; z++) {
                var top = center.south(z);
                if (level.getBlockState(top).isAir()) {
                    if (width++ == 0) groups++;
                    longest = Math.max(longest, width);
                    int depth = 1;
                    while (depth < 32 && level.getBlockState(top.below(depth)).isAir()) depth++;
                    deepest = Math.max(deepest, depth);
                } else width = 0;
            }
            test.assertTrue(longest >= 32 && longest <= 36 && deepest >= 24 && deepest <= 25 && groups >= 2,
                    "Expected two severed banks and a separate fork, measured width=" + longest + ", depth=" + deepest + ", groups=" + groups);
            test.assertTrue(level.getBlockState(bridge).is(Blocks.SANDSTONE) && level.getBlockEntity(protectedBlock) != null
                            && level.getBlockState(protectedBlock.below()).is(Blocks.DEEPSLATE),
                    "The tear jumped to a bridge, crossed a block entity or opened beneath it");
            test.assertTrue(level.getBlockState(felled).isAir() && level.getBlockState(felled.above(3)).isAir()
                            && level.getBlockState(felled.above(4)).isAir() && level.getBlockState(grass).isAir()
                            && level.getBlockState(standing).is(Blocks.OAK_LOG) && level.getBlockState(standing.above(4)).is(Blocks.OAK_LEAVES)
                            && level.getBlockState(beam).is(Blocks.OAK_LOG),
                    "An unsupported tree or grass hung above the gap, or a rooted tree or horizontal timber was cut");
            boolean late = false;
            for (int z = -5; z <= 5; z++)
                late |= level.getBlockState(base.offset(84, 16, z)).isAir();
            test.assertTrue(late, "The tear expired with the 112-block wind path or failed to climb the ridge");
        } finally {
            EaRift.unload(level);
            rule.set(saved, level.getServer());
            original.forEach((pos, state) -> level.setBlock(pos, state, 2));
            caster.discard();
        }
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_feed")
    public static void sustainedColumnHitsALateEntrantOnceThenEnds(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        var caster = test.makeMockServerPlayerInLevel();
        Vec3 origin = Vec3.atCenterOf(fixtureBase(test).above(7));
        caster.setPos(origin);
        var crossing = target(test, EntityType.SKELETON, origin.add(12, -.5, 12));
        var late = target(test, EntityType.SKELETON, origin.add(14, -.5, 12));
        try {
            EaRift.launch(caster, origin, new Vec3(1, 0, 0), 0, 1, 24);
            for (int tick = 0; tick < 50; tick++) EaRift.tick(level);
            test.assertTrue(crossing.getHealth() == 100, "A target outside the column took damage");
            crossing.setPos(origin.add(12, -.5, 0));
            EaRift.tick(level);
            test.assertTrue(crossing.getHealth() == 52, "A late entrant passed through the sustained core");
            crossing.invulnerableTime = 0;
            for (int tick = 51; tick < EaRift.BEAM_END; tick++) EaRift.tick(level);
            late.setPos(origin.add(14, -.5, 0));
            EaRift.tick(level);
            test.assertTrue(crossing.getHealth() == 52 && late.getHealth() == 100,
                    "One cast struck twice, or struck after the light had gone");
        } finally {
            EaRift.unload(level);
            crossing.discard(); late.discard(); caster.discard();
        }
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_retry")
    public static void rejectedContactCanLandOnceWhileTheBeamStillOverlaps(GameTestHelper test) {
        var level = test.getLevel();
        var rule = level.getGameRules().getRule(TerrainDestruction.RULE);
        boolean previous = rule.get();
        var caster = test.makeMockServerPlayerInLevel();
        var origin = Vec3.atCenterOf(fixtureBase(test));
        caster.setGameMode(GameType.SURVIVAL);
        caster.setPos(origin.add(-.08, -1.62, 0));
        var waking = target(test, EntityType.SKELETON, origin.add(.6, -.5, 0));
        var escaped = target(test, EntityType.SKELETON, origin.add(2, -.5, 0));
        var immune = target(test, EntityType.SKELETON, origin.add(3, -.5, 0));
        try {
            rule.set(false, level.getServer());
            waking.setInvulnerable(true);
            escaped.setInvulnerable(true);
            immune.setInvulnerable(true);
            EaRift.launch(caster, origin, new Vec3(1, 0, 0));
            EaRift.tick(level);
            test.assertTrue(waking.getHealth() == 100 && escaped.getHealth() == 100 && immune.getHealth() == 100,
                    "A rejected contact hurt an invulnerable target");
            waking.setInvulnerable(false);
            escaped.setInvulnerable(false);
            escaped.setPos(origin.add(2, -.5, 6));
            EaRift.tick(level);
            test.assertTrue(waking.getHealth() == 100, "A rejected hit was spammed on the next tick");
            for (int i = 2; i < EaRift.BEAM_END; i++) {
                waking.invulnerableTime = 0; // Repeated hits must not be hidden by vanilla cooldown.
                EaRift.tick(level);
                if (i == 15) test.assertTrue(waking.getHealth() == 52, "The live beam lost a newly vulnerable target");
            }
            test.assertTrue(waking.getHealth() == 52 && escaped.getHealth() == 100 && immune.getHealth() == 100,
                    "Repeated hit, stale contact, or immunity bypass");
        } finally {
            EaRift.unload(level);
            rule.set(previous, level.getServer());
            waking.discard(); escaped.discard(); immune.discard(); caster.discard();
        }
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_plate_volume")
    public static void fullPlateHasMorgansExcavatedVolumeOnFlatSolidGround(GameTestHelper test) {
        // Compare flat, homogeneous, fully loaded ground, landfall at a block
        // centre. The in-world flood additionally respects materials and borders.
        var form = dev.cleavetime.sword.SwordForm.MORGAN;
        int power = dev.cleavetime.sword.SwordForm.MAX_POWER;
        int radius = form.blastRadius * power;
        double depth = form.blastDepth * Math.sqrt(power);
        Vec3 heading = new Vec3(1,0,0), down = new Vec3(0,-1,0);
        BlockPos seed = BlockPos.ZERO;
        Vec3 start = Vec3.atCenterOf(seed).add(0,48,0);
        var full = new EaPlateRupture(seed,heading,start,down,power);
        var fault = new EaFaultTerrain(seed,heading,power,start,down);
        var half = new EaPlateRupture(seed,heading,start,down,power/2.);
        var partial = new EaFaultTerrain(seed,heading,power/2.,start,down);
        long total=0, reference=0, lesser=0;
        for (int x=-radius; x<=radius*3/2; x++) {
            for (int z=-radius; z<=radius; z++) {
                double remaining = 1.-(double)(x*x+z*z)/(radius*radius);
                if (remaining>0) reference+=1+(int)Math.floor(depth*Math.sqrt(remaining));
                total+=full.layersAt(fault,x,z);
                lesser+=half.layersAt(partial,x,z);
            }
        }
        test.assertTrue(total>=reference && total>lesser && lesser>0,
                "Excavation layers at partial / full / Morgan = "+lesser+" / "+total+" / "+reference);
        test.assertTrue(full.layersAt(fault,radius+10,0)>0 && full.layersAt(fault,-radius,0)==0,
                "Full excavation must run farther along the strike than behind it");
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_fault_profile")
    public static void overdriveSplitsTheBankBeforeTheShoulderCollapses(GameTestHelper test) {
        var seed = BlockPos.ZERO;
        var heading = new Vec3(1,0,0);
        var down = new Vec3(.94,-.342,0).normalize();
        var eye = Vec3.atCenterOf(seed).add(-36,13,0);
        var front = new EaPlateRupture(seed,heading,eye,down,15);
        var fault = new EaFaultTerrain(seed,heading,15,eye,down);
        int forkRows=0;
        for (int x=35;x<120;x++) {
            int groups=0;
            boolean open=false;
            for(int z=-130;z<=130;z++) {
                boolean cut=front.tear(x,z)>0;
                if (!open && cut) groups++;
                open=cut;
            }
            if (groups>=3) forkRows++;
        }
        test.assertTrue(forkRows>12,"The leading tear never separated into three sustained channels: "+forkRows);
        test.assertTrue(front.layersAt(fault,-40,0)==0 && front.layersAt(fault,40,0)>65
                && front.layersAt(fault,200,0)>0,"A grazing shot must open deep forwards without cutting behind the caster");
        test.succeed();
    }

    @GameTest(template = "arena", batch = "cleavetime_ea_full_pressure")
    public static void fullChargeReachesMorgansDistantCore(GameTestHelper test) {
        var level=test.getLevel();
        var caster=test.makeMockServerPlayerInLevel();
        var rule=level.getGameRules().getRule(TerrainDestruction.RULE);
        boolean saved=rule.get();
        var mark=fixtureBase(test).above(36);
        // Keep the observed mob in the arena's entity-ticking chunk. A full chunk
        // obtained with getChunkAt alone does not put distant mobs in the entity index.
        Vec3 start=Vec3.atCenterOf(mark.west(208).north(18));
        var victim=target(test,EntityType.COW,Vec3.atBottomCenterOf(mark));
        var form=dev.cleavetime.sword.SwordForm.MORGAN;
        try {
            rule.set(false,level.getServer());
            caster.setPos(start);
            test.assertTrue(level.getEntitiesOfClass(Mob.class,victim.getBoundingBox()).contains(victim),
                    "The distant control target must be visible to the server entity query");
            test.assertTrue(EaRift.damage(15)==form.damage*15 && Math.abs(EaRift.range(15)-form.range(form.fullChargeTicks()))<1.e-5,
                    "EA and Morgan peak pressure diverged");
            EaRift.launch(caster,start,new Vec3(1,0,0),0,1);
            for (int i=0;i<EaRift.TRAVEL_TICKS;i++) EaRift.tick(level);
            test.assertTrue(victim.getHealth()==100,"Ready power gained maximum reach");
            EaRift.launch(caster,start,new Vec3(1,0,0),0,15);
            for (int i=0;i<EaRift.TRAVEL_TICKS;i++) EaRift.tick(level);
            test.assertTrue(victim.getHealth()==0,"A distant flanking target survived the full beam");
        } finally {
            EaRift.unload(level); rule.set(saved,level.getServer()); victim.discard(); caster.discard();
        }
        test.succeed();
    }

    private static void fixtureBlock(ServerLevel level, java.util.Map<BlockPos, BlockState> original, BlockPos p, BlockState state) {
        original.putIfAbsent(p, level.getBlockState(p));
        level.setBlock(p, state, 2);
    }

    private static BlockPos fixtureBase(GameTestHelper test) {
        BlockPos anchor = test.absolutePos(new BlockPos(4, 114, 4));
        return test.getLevel().getChunkAt(anchor).getPos().getBlockAt(3, anchor.getY(), 7);
    }

    private static Mob target(GameTestHelper test, EntityType<? extends Mob> type, Vec3 position) {
        Mob mob = type.create(test.getLevel());
        mob.setPos(position);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        mob.setHealth(100);
        test.assertTrue(test.getLevel().addFreshEntity(mob), "Rift target spawned");
        return mob;
    }
}
