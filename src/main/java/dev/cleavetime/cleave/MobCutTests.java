package dev.cleavetime.cleave;

import dev.cleavetime.time.HistoryFixture;
import dev.cleavetime.time.LocalTime;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class MobCutTests {
    private static Vec3 eye(GameTestHelper h) {
        return Vec3.atCenterOf(h.absolutePos(new BlockPos(12,6,4)));
    }

    private static <T extends Mob> T spawn(GameTestHelper h, EntityType<T> type, Vec3 center) {
        T mob = type.create(h.getLevel());
        mob.setPos(center.add(0,-mob.getBbHeight()/2,0));
        mob.setNoAi(true);
        mob.setNoGravity(true);
        h.assertTrue(h.getLevel().addFreshEntity(mob),"Failed to spawn "+type);
        return mob;
    }

    private static List<MobCut.Target> plan(GameTestHelper h, Vec3 eye, int range, List<Vec3> rays) {
        var segments = new ArrayList<Cleave.Segment>();
        for (int i=1; i<rays.size(); i++)
            segments.add(new Cleave.Segment(h.getLevel(),eye,rays.get(i-1).normalize(),rays.get(i).normalize(),range));
        return MobCut.plan(h.getLevel(),eye,range,segments);
    }

    private static List<MobCut.Hit> hits(List<MobCut.Target> plan, Mob mob) {
        return plan.stream().filter(t -> t.mob() == mob).flatMap(t -> t.hits().stream()).toList();
    }

    @GameTest(template="arena",batch="cleavetime_mobs")
    public static void foldedCutKillsAlongBothLegsAndSparesTheChord(GameTestHelper h) {
        Vec3 eye = eye(h);
        BlockPos cover = new BlockPos(10,6,10);
        h.setBlock(cover,Blocks.STONE);
        var pig = spawn(h,EntityType.PIG,eye.add(-4,0,11));
        var wither = spawn(h,EntityType.WITHER,eye.add(5,6,11));
        wither.setInvulnerableTicks(220);
        var chord = spawn(h,EntityType.PIG,eye.add(0,4.5,11));
        var stand = EntityType.ARMOR_STAND.create(h.getLevel());
        stand.setPos(eye.add(2,-1,11));
        h.assertTrue(h.getLevel().addFreshEntity(stand),"Failed to spawn armor stand");
        var player = h.makeMockServerPlayerInLevel();
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.moveTo(eye.x,eye.y-1,eye.z+11,0,0);
            var result = Cleave.castPath(h.getLevel(),eye,List.of(new Vec3(-5,0,11),new Vec3(5,0,11),new Vec3(5,9,11)),null);
            h.assertBlockPresent(Blocks.AIR,cover);
            h.assertTrue(pig.isDeadOrDying() && wither.isDeadOrDying(),"A stroke leg failed to kill immediately");
            h.assertTrue(chord.isAlive() && stand.isAlive() && player.isAlive(),"A chord, stand or player was cut");
            h.assertTrue(result.getContents() instanceof TranslatableContents msg &&
                    msg.getKey().equals("message.cleavetime.mob_gash") && msg.getArgs()[1].equals(2),
                    "Mixed hit did not report both kills: "+result);
        } finally {
            player.discard();
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_mobs")
    public static void fringeTapersWithoutExtendingStrokeTipsOrReach(GameTestHelper h) {
        Vec3 eye = eye(h);
        var rays = List.of(new Vec3(-1,0,10),new Vec3(1,0,10));
        var near = spawn(h,EntityType.PIG,eye.add(0,2.2,2));
        var far = spawn(h,EntityType.PIG,eye.add(0,2.2,14));
        var behind = spawn(h,EntityType.PIG,eye.add(0,0,-2));
        var beyondTip = spawn(h,EntityType.PIG,eye.add(1.5,0,6));
        var beyondSphere = spawn(h,EntityType.PIG,eye.add(2.02,0,16.4));
        var overlapsTip = spawn(h,EntityType.PIG,eye.add(1.91,0,15.8));
        var forward = plan(h,eye,16,rays);
        var reverse = plan(h,eye,16,rays.reversed());
        for (var miss : List.of(far,behind,beyondTip,beyondSphere))
            h.assertTrue(hits(forward,miss).isEmpty() && hits(reverse,miss).isEmpty(),"Out-of-stroke hit "+miss.position());
        for (var mob : List.of(near,overlapsTip)) {
            var a = hits(forward,mob);
            var b = hits(reverse,mob);
            h.assertTrue(a.size()==1 && b.size()==1,"The stroke missed an overlapping box");
            var cut = a.getFirst();
            h.assertTrue(mob.getBoundingBox().inflate(1e-7).contains(cut.contact()) &&
                    Math.abs(cut.normal().y-1) < 1e-7,"Wrong contact or plane");
            h.assertTrue(cut.point().distanceToSqr(b.getFirst().point()) < 1e-10 &&
                    cut.contact().distanceToSqr(b.getFirst().contact()) < 1e-10,"Reversal changed the cut");
        }
        h.assertTrue(near.getBoundingBox().contains(hits(forward,near).getFirst().point()),
                "Fringe hit left the slice outside the body");
        h.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_mobs")
    public static void dragonUsesItsPartsAndDiesWithoutFlyingBack(GameTestHelper h) {
        Vec3 eye = eye(h);
        var dragon = spawn(h,EntityType.ENDER_DRAGON,eye.add(6,0,11));
        var rays = List.of(new Vec3(-1,0,11),new Vec3(1,0,11));
        for (var part : dragon.getParts()) part.setPos(eye.add(6,0,11));
        h.assertTrue(hits(plan(h,eye,16,rays),dragon).isEmpty(),"Hit empty space inside dragon parent bounds");
        dragon.head.setPos(eye.add(0,-0.5,11));
        Cleave.castPath(h.getLevel(),eye,rays,null);
        h.assertTrue(dragon.isDeadOrDying() && !dragon.isRemoved(),"Head hit failed to start dragon death immediately");
        h.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_mob_rewind")
    public static void crossedPlanesKillOnceAndRewindEquipmentAndLoot(GameTestHelper h) {
        var level = h.getLevel();
        Vec3 eye = eye(h);
        var player = h.makeMockServerPlayerInLevel();
        try {
            player.moveTo(eye.x,eye.y-1.62,eye.z,0,0);
            player.setGameMode(GameType.CREATIVE);
            Zombie mob = spawn(h,EntityType.ZOMBIE,eye.add(0,4.35,11));
            mob.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.NETHERITE_HELMET));
            mob.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.TOTEM_OF_UNDYING));
            mob.setDropChance(EquipmentSlot.HEAD,2f);
            mob.setDropChance(EquipmentSlot.OFFHAND,2f);
            mob.setInvulnerable(true);
            var area = mob.getBoundingBox().inflate(2);
            Vec3 a = new Vec3(-4,4,11), b = new Vec3(4,4,11);
            Vec3 c = new Vec3(-4,0,11), d = new Vec3(4,8,11);
            var rays = List.of(a,b,a,c,d,c);
            var targets = plan(h,eye,32,rays).stream().filter(t -> t.mob() == mob).toList();
            h.assertTrue(targets.size()==1,"Repeated pen crossings must create a single target");
            var hits = targets.getFirst().hits();
            h.assertTrue(hits.size()==2,"Retraced lines must cut along exactly two distinct planes");
            for (var hit : hits) {
                Vec3 axis = hit.normal();
                h.assertTrue(Math.abs(hit.point().subtract(eye).dot(axis)) < 1e-7 &&
                        Math.abs(hit.segment().end.dot(axis)) < 1e-7 &&
                        Math.abs(hit.segment().start.dot(axis)) < 1e-7 &&
                        mob.getBoundingBox().inflate(1e-7).contains(hit.contact()),"Cut plane moved off the real path");
            }
            checkSlicePacket(h,targets.getFirst());
            HistoryFixture.start(level,player.blockPosition());
            HistoryFixture.advance(level,400);
            // Both items are guaranteed drops, so neither adds a random XP bonus.
            int reward = mob.getExperienceReward(level,player);
            h.assertTrue(mob.tickCount==0 && reward>0,"Expected a fresh zombie with an XP reward");
            var cut = Cleave.castPath(level,eye,rays,player);
            h.assertTrue(cut.getContents() instanceof TranslatableContents msg &&
                    msg.getKey().equals("message.cleavetime.mob_cut") && msg.getArgs()[0].equals(1),
                    "Creature-only cast did not report one kill: "+cut);
            h.assertTrue(mob.isDeadOrDying() && !mob.isRemoved(),"Armored target survived or vanished before rendering");
            var repeat = Cleave.castPath(level,eye,rays.reversed(),player);
            h.assertTrue(repeat.getContents() instanceof TranslatableContents msg &&
                    msg.getKey().equals("message.cleavetime.no_cut"),"Dying body was struck twice: "+repeat);
            var loot = level.getEntitiesOfClass(ItemEntity.class,area);
            var orbs = level.getEntitiesOfClass(ExperienceOrb.class,area);
            for (var item : List.of(Items.TOTEM_OF_UNDYING,Items.NETHERITE_HELMET)) {
                int count = loot.stream().map(ItemEntity::getItem).filter(stack -> stack.is(item))
                        .mapToInt(ItemStack::getCount).sum();
                h.assertTrue(count==1,"Expected one dropped "+item+", found "+count);
            }
            int xp = orbs.stream().mapToInt(e -> e.getValue()*e.saveWithoutId(new CompoundTag()).getInt("Count")).sum();
            h.assertTrue(xp==reward,"Expected "+reward+" XP for one player kill, found "+xp);
            for (int i=0; i<21 && !mob.isRemoved(); i++) mob.tick();
            h.assertTrue(mob.isRemoved(),"Vanilla death never completed");
            LocalTime.tickEnd(level);
            var result = LocalTime.restore(player,player.blockPosition());
            h.assertTrue(result == LocalTime.Result.SUCCESS,"Rewind failed: "+result);
            h.assertTrue(level.getEntity(mob.getUUID()) instanceof Zombie restored && restored.isAlive() &&
                    restored.getOffhandItem().is(Items.TOTEM_OF_UNDYING) &&
                    restored.getItemBySlot(EquipmentSlot.HEAD).is(Items.NETHERITE_HELMET),
                    "Rewind failed to restore the equipped zombie");
            h.assertTrue(loot.stream().allMatch(e -> level.getEntity(e.getUUID())==null) &&
                    orbs.stream().allMatch(e -> level.getEntity(e.getUUID())==null),"Rewind duplicated loot");
        } finally {
            LocalTime.unload(level);
            player.discard();
        }
        h.succeed();
    }

    private static void checkSlicePacket(GameTestHelper h, MobCut.Target target) {
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            CleaveEffects.Slices.CODEC.encode(wire,CleaveEffects.Slices.from(target));
            var received = CleaveEffects.Slices.CODEC.decode(wire);
            h.assertTrue(!wire.isReadable() && received.entityId()==target.mob().getId() &&
                    received.uuid().equals(target.mob().getUUID()) && received.origin().equals(target.mob().position()) &&
                    received.swipe().equals(target.hits().getFirst().segment().swipe) &&
                    received.cuts().size()==target.hits().size(),"Wrong slice identity or stroke");
            for (int i=0; i<received.cuts().size(); i++) {
                CutPlane plane = received.cuts().get(i);
                MobCut.Hit hit = target.hits().get(i);
                h.assertTrue(plane.normal().equals(hit.normal()) &&
                        received.origin().add(plane.point()).distanceToSqr(hit.point()) < 1e-12,
                        "Received model cut no longer matches the world-space stroke");
            }
        } finally {
            wire.release();
        }
    }
}
