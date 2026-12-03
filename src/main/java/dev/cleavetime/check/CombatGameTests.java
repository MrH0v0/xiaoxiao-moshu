package dev.cleavetime.check;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.time.LocalTime;
import dev.cleavetime.time.HistoryFixture;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class CombatGameTests {
    @GameTest(template = "arena", batch = "cleavetime_combat")
    public static void rewindArrowKillAndLootPickup(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        try {
            Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
            player.moveTo(origin.x, origin.y, origin.z, 0, 0);
            player.setGameMode(GameType.CREATIVE);
            player.getInventory().setItem(1, new ItemStack(CleaveTime.STAFF.get()));
            player.giveExperiencePoints(3);
            int originalXp = player.totalExperience;
            int originalDiamonds = player.getInventory().countItem(Items.DIAMOND);

            Skeleton target = EntityType.SKELETON.create(level);
            target.setPos(origin.add(3, 0, 0));
            target.setNoAi(true);
            target.setNoGravity(true);
            target.setHealth(2);
            target.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND));
            target.setDropChance(EquipmentSlot.MAINHAND, 2.0f);
            helper.assertTrue(level.addFreshEntity(target), "skeleton spawned");

            Arrow arrow = EntityType.ARROW.create(level);
            Vec3 launch = origin.add(1, 1, 0);
            Vec3 velocity = new Vec3(3, 0, 0);
            arrow.setOwner(player);
            arrow.setPos(launch);
            arrow.setDeltaMovement(velocity);
            helper.assertTrue(level.addFreshEntity(arrow), "arrow spawned");
            HistoryFixture.start(level,player.blockPosition());
            HistoryFixture.advance(level,400);

            arrow.tick();
            helper.assertTrue(target.isDeadOrDying() && arrow.isRemoved(), "arrow hit and killed skeleton");
            for (int i = 0; i < 21 && !target.isRemoved(); i++) target.tick();
            helper.assertTrue(target.isRemoved(), "skeleton death animation completed");
            AABB area = new AABB(origin, origin.add(3, 0, 0)).inflate(3);
            var drops = level.getEntitiesOfClass(ItemEntity.class, area);
            ItemEntity diamond = drops.stream().filter(e -> e.getItem().is(Items.DIAMOND)).findFirst().orElse(null);
            var orbs = level.getEntitiesOfClass(ExperienceOrb.class, area);
            helper.assertTrue(diamond != null && !orbs.isEmpty(), "vanilla death produced equipment and experience");
            var spawnIds = java.util.stream.Stream.concat(drops.stream(), orbs.stream()).map(Entity::getUUID).toList();
            LocalTime.tickEnd(level);

            diamond.setNoPickUpDelay();
            diamond.playerTouch(player);
            ExperienceOrb orb = orbs.getFirst();
            orb.playerTouch(player);
            helper.assertTrue(diamond.isRemoved() && player.getInventory().countItem(Items.DIAMOND) == originalDiamonds + 1,
                    "item pickup transferred the diamond");
            helper.assertTrue(player.totalExperience > originalXp, "orb pickup awarded experience");
            helper.assertTrue(LocalTime.restore(player,player.blockPosition())==LocalTime.Result.SUCCESS,"combat restore failed");
            helper.assertTrue(player.getInventory().countItem(Items.DIAMOND) == originalDiamonds
                    && player.totalExperience == originalXp, "pickup rewind restored inventory and XP");
            helper.assertTrue(level.getEntity(target.getUUID()) instanceof Skeleton revived
                    && revived.isAlive() && revived.getHealth() == 2 && revived.getMainHandItem().is(Items.DIAMOND),
                    "kill rewind revived the same equipped skeleton");
            helper.assertTrue(level.getEntity(arrow.getUUID()) instanceof Arrow restored
                    && restored.position().distanceToSqr(launch) < 1e-8
                    && restored.getDeltaMovement().distanceToSqr(velocity) < 1e-8
                    && restored.getOwner() == player, "kill rewind restored arrow, owner and trajectory");
            helper.assertTrue(spawnIds.stream().allMatch(id -> level.getEntity(id) == null),
                    "kill rewind removed every death drop and XP orb");
            helper.succeed();
        } finally {
            LocalTime.unload(level);
            player.discard();
        }
    }

    @GameTest(template = "arena", batch = "cleavetime_explosion")
    public static void rewindVanillaExplosion(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        try {
            BlockPos center = helper.absolutePos(new BlockPos(8, 3, 8));
            player.moveTo(center.getX() + 5.5, center.getY(), center.getZ() + 0.5, 0, 0);
            player.setGameMode(GameType.CREATIVE);
            player.getInventory().setItem(1, new ItemStack(CleaveTime.STAFF.get()));
            var positions = BlockPos.betweenClosedStream(center.offset(-2, -1, -2), center.offset(2, 0, 2))
                    .map(BlockPos::immutable).toList();
            for (BlockPos pos : positions) level.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState());
            HistoryFixture.start(level,player.blockPosition());
            HistoryFixture.advance(level,400);

            Vec3 epicenter = Vec3.atCenterOf(center);
            level.explode(null, epicenter.x, epicenter.y, epicenter.z, 3, Level.ExplosionInteraction.BLOCK);
            helper.assertTrue(level.getBlockState(center).isAir(), "vanilla explosion excavated the center");
            var debris = level.getEntitiesOfClass(ItemEntity.class, new AABB(center).inflate(8))
                    .stream().map(Entity::getUUID).toList();
            helper.assertTrue(LocalTime.restore(player,player.blockPosition())==LocalTime.Result.SUCCESS,"explosion restore failed");
            helper.assertTrue(positions.stream().allMatch(pos -> level.getBlockState(pos).is(Blocks.DIRT)),
                    "rewind restored the entire crater");
            helper.assertTrue(debris.stream().allMatch(id -> level.getEntity(id) == null),
                    "rewind removed the explosion drops");
            helper.succeed();
        } finally {
            LocalTime.unload(level);
            player.discard();
        }
    }
}
