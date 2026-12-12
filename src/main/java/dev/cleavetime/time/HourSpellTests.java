package dev.cleavetime.time;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.cleave.FlyingStructure;
import dev.cleavetime.world.TerrainDestruction;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.*;
import net.minecraft.world.item.trading.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class HourSpellTests {
    private static ServerPlayer caster(GameTestHelper t,Vec3 eye,Vec3 target) {
        var p=t.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.CREATIVE);
        p.getInventory().setItem(0,ItemStack.EMPTY);
        p.getInventory().selected=0; aim(p,eye,target); return p;
    }
    private static void aim(ServerPlayer p,Vec3 eye,Vec3 target) {
        Vec3 d=target.subtract(eye);
        p.moveTo(eye.x,eye.y-p.getEyeHeight(),eye.z,
                (float)Math.toDegrees(Math.atan2(-d.x,d.z)),(float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance())));
    }
    private static <T extends Mob> T mob(ServerLevel l,EntityType<T> type,Vec3 p) {
        var e=type.create(l);
        e.setNoAi(true); e.setNoGravity(true); e.setPos(p); l.addFreshEntity(e); return e;
    }
    @GameTest(template="arena",batch="cleavetime_hours_a")
    public static void forecastFollowsRailSwitch(GameTestHelper t) {
        var l=t.getLevel(); var pos=t.absolutePos(new BlockPos(5,36,6));
        for(int x=0;x<=3;x++) rail(l,pos.east(x),x==3?RailShape.SOUTH_WEST:RailShape.EAST_WEST);
        for(int z=1;z<=6;z++) rail(l,pos.east(3).south(z),RailShape.NORTH_SOUTH);
        var cart=new Minecart(l,pos.getX()+.5,pos.getY()+.1,pos.getZ()+.5);
        cart.setDeltaMovement(.24,0,0);
        var curve=HourSpells.predict(cart);
        t.assertTrue(curve.getLast().z>pos.getZ()+3 && curve.getLast().x<pos.getX()+4.1,"ghost must take the real rail bend: "+curve);
        for(int x=3;x<=8;x++) rail(l,pos.east(x),RailShape.EAST_WEST);
        var straight=HourSpells.predict(cart);
        t.assertTrue(straight.getLast().x>pos.getX()+6 && straight.getLast().z<pos.getZ()+1,"switch changed the forecast");
        t.succeed();
    }
    private static void rail(ServerLevel l,BlockPos pos,RailShape shape) {
        l.setBlock(pos.below(),Blocks.STONE.defaultBlockState(),18);
        l.setBlock(pos,Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE,shape),18);
    }
    @GameTest(template="arena",batch="cleavetime_hours_a")
    public static void redstoneUsesTheLocalClock(GameTestHelper t) {
        var l=t.getLevel(); BlockPos inside=t.absolutePos(new BlockPos(4,66,4)),outside=inside.east(9);
        var lit=Blocks.REDSTONE_LAMP.defaultBlockState().setValue(RedstoneLampBlock.LIT,true);
        l.setBlock(inside,lit,18); l.setBlock(outside,lit,18);
        var p=caster(t,Vec3.atCenterOf(inside).add(-4,0,0),Vec3.atCenterOf(inside));
        HourField.cast(p,2,null,Vec3.atCenterOf(inside),100,5);
        l.scheduleTick(inside,Blocks.REDSTONE_LAMP,2); l.scheduleTick(outside,Blocks.REDSTONE_LAMP,2);
        t.runAfterDelay(5,()->t.assertTrue(l.getBlockState(inside).getValue(RedstoneLampBlock.LIT)
                && !l.getBlockState(outside).getValue(RedstoneLampBlock.LIT),"same pulse ends earlier outside the slow circle"));
        t.runAfterDelay(17,()->{ t.assertTrue(!l.getBlockState(inside).getValue(RedstoneLampBlock.LIT),"inside lamp eventually advances"); t.succeed(); });
    }
    @GameTest(template="arena",batch="cleavetime_hours_a")
    public static void slowFieldAndSingleBodyClocks(GameTestHelper t) {
        var l=t.getLevel(); Vec3 base=Vec3.atCenterOf(t.absolutePos(new BlockPos(4,52,4)));
        var inside=mob(l,EntityType.CREEPER,base);
        var outside=mob(l,EntityType.PIG,base.add(0,0,8));
        Vec3 eye=base.add(-6,.7,0);
        var p=caster(t,eye,base.add(0,.7,0));
        HourField.cast(p,2,null,inside.position(),100,5);
        int before=inside.tickCount,normal=outside.tickCount;
        inside.ignite();
        t.runAfterDelay(15,()->{
            int beats=inside.tickCount-before,others=outside.tickCount-normal;
            t.assertTrue(beats>=2 && beats<=4 && others>=13,"local 1/5 clock must advance only inside: "+beats+"/"+others);
            // Exercise zero-pace physics independently of the dial. IV now grows crops.
            HourField.cast(p,4,inside,inside.position(),80,0);
            int stop=inside.tickCount; Vec3 at=inside.position();
            aim(p,base.add(-6,.7,8),outside.position().add(0,.7,0));
            HourSpells.press(p,3); int fast=outside.tickCount;
            t.runAfterDelay(10,()->{
                t.assertTrue(inside.tickCount==stop && inside.position().distanceToSqr(at)<.001 && inside.isAlive(),"creeper fuse and body stopped");
                t.assertTrue(outside.tickCount-fast>=18,"single body runs twice each world tick");
                p.setShiftKeyDown(true); HourSpells.press(p,3); int slow=outside.tickCount;
                t.runAfterDelay(12,()->{
                    t.assertTrue(outside.tickCount-slow>=2 && outside.tickCount-slow<=4,"sneaking reverses the pace");
                    inside.discard(); outside.discard(); t.succeed();
                });
            });
        });
    }
    @GameTest(template="arena",batch="cleavetime_hours_b")
    public static void returnVolleyUsesRecordedPath(GameTestHelper t) {
        var l=t.getLevel(); var origin=t.absolutePos(new BlockPos(4,52,4)); Vec3 base=Vec3.atCenterOf(origin);
        var archer=mob(l,EntityType.PILLAGER,base.add(13,0,0));
        var archer2=mob(l,EntityType.PILLAGER,base.add(13,0,2));
        var p=caster(t,base.add(-1,1,1),base.add(8,1,1));
        l.setBlock(origin.east(9).south().above(),Blocks.STONE.defaultBlockState(),18);
        var arrows=new ArrayList<Arrow>();
        for(var shooter:List.of(archer,archer2)) {
            Vec3 at=shooter.position().add(-.7,1,0);
            var arrow=new Arrow(l,at.x,at.y,at.z,new ItemStack(Items.ARROW),null);
            arrow.setOwner(shooter); arrow.setNoGravity(true); arrow.setDeltaMovement(-1,0,0); l.addFreshEntity(arrow); arrows.add(arrow);
        }
        HistoryFixture.start(l,origin);
        for(int i=0;i<5;i++) { for(var a:arrows)a.tick(); LocalTime.tickEnd(l); }
        p.setShiftKeyDown(true); HourSpells.press(p,5);
        t.assertTrue(arrows.stream().allMatch(a->a.getOwner()==p),"both projectiles must be reflected");
        for(int i=0;i<13;i++) { HourSpells.before(l); for(var a:arrows) if(!a.isRemoved()) a.tick(); }
        t.assertTrue(archer.getHealth()<archer.getMaxHealth() && archer2.getHealth()<archer2.getMaxHealth(),"volley returned to both shooters");
        t.succeed();
    }
    @GameTest(template="arena",batch="cleavetime_hours_b")
    public static void roofTakesItsActualChestAlong(GameTestHelper t) {
        var l=t.getLevel(); BlockPos origin=t.absolutePos(new BlockPos(3,54,3)),dest=origin.south(6);
        for(var at:BlockPos.betweenClosed(origin.offset(-2,-1,-2),origin.offset(10,-1,8)))
            l.setBlock(at,Blocks.STONE.defaultBlockState(),18);
        l.setBlock(origin,Blocks.CHEST.defaultBlockState(),18);
        ((ChestBlockEntity)l.getBlockEntity(origin)).setItem(3,new ItemStack(Items.AMETHYST_SHARD,7));
        HistoryFixture.start(l,origin);
        var flying=FlyingStructure.reclaim(l,origin,Map.of(BlockPos.ZERO,l.getBlockState(origin)));
        t.assertTrue(flying!=null,"existing structure lifted");
        flying.setDeltaMovement(.22,.65,0);
        for(int i=0;i<80 && !flying.isRemoved();i++) { flying.tick(); LocalTime.tickEnd(l); }
        BlockPos landed=null;
        for(int i=0;i<10;i++) if(l.getBlockState(origin.east(i)).is(Blocks.CHEST)) landed=origin.east(i);
        t.assertTrue(landed!=null,"original roof settled"); final BlockPos old=landed;
        var p=caster(t,Vec3.atCenterOf(old).add(0,2,-4),Vec3.atCenterOf(old));
        t.assertTrue(HourStructures.lift(p,old),"returned the actual landed structure to flight");
        var moving=l.getEntitiesOfClass(FlyingStructure.class,new AABB(origin).inflate(15)).getFirst();
        for(int i=0;i<40;i++) moving.tick();
        t.assertTrue(moving.getY()>old.getY()+2 && l.getBlockState(old).isAir(),"roof hovers above its previous landing");
        HourStructures.release(p,dest);
        HourStructures.cancel(p); // Re-equipping after release cannot recall a committed landing.
        for(int i=0;i<100 && !moving.isRemoved();i++) moving.tick();
        t.assertTrue(moving.isRemoved() && l.getBlockState(old).isAir() && l.getBlockEntity(dest) instanceof ChestBlockEntity chest
                && chest.getItem(3).getCount()==7,"only the new landing owns the original chest contents");
        t.succeed();
    }
    @GameTest(template="arena",batch="cleavetime_hours_lift_protection")
    public static void protectionBlocksReclaimButLetsExistingFlightLand(GameTestHelper t) {
        var l=t.getLevel();
        BlockPos origin=t.absolutePos(new BlockPos(3,54,3)), dest=origin.south();
        var state=Blocks.STONE.defaultBlockState();
        var rule=l.getGameRules().getRule(TerrainDestruction.RULE);
        boolean previous=rule.get();
        try {
            l.setBlock(origin,state,18);
            l.setBlock(dest,Blocks.AIR.defaultBlockState(),18);
            var shape=Map.of(BlockPos.ZERO,state);
            rule.set(false,l.getServer());
            t.assertTrue(FlyingStructure.reclaim(l,origin,shape)==null && l.getBlockState(origin)==state
                    && l.getEntitiesOfClass(FlyingStructure.class,new AABB(origin)).isEmpty(),"protected block entered flight");
            rule.set(true,l.getServer());
            var flight=FlyingStructure.reclaim(l,origin,shape);
            t.assertTrue(flight!=null && l.getBlockState(origin).isAir(),"re-enabled reclaim did not take the block");
            rule.set(false,l.getServer());
            t.assertTrue(flight.landAt(l,dest) && flight.isRemoved() && l.getBlockState(dest)==state,
                    "flight already in progress failed to land under protection");
            t.succeed();
        } finally { rule.set(previous,l.getServer()); }
    }
    @GameTest(template="arena",batch="cleavetime_hours_b")
    public static void repriseTheWolfAndReplayTheOldSwing(GameTestHelper t) {
        var l=t.getLevel(); var origin=t.absolutePos(new BlockPos(3,42,3)); Vec3 a=Vec3.atCenterOf(origin);
        var wolf=mob(l,EntityType.WOLF,a); float full=wolf.getMaxHealth();
        HistoryFixture.start(l,origin); HistoryFixture.advance(l,62);
        wolf.setPos(a.add(4,0,0)); wolf.setHealth(2); wolf.igniteForSeconds(6); LocalTime.tickEnd(l);
        var eye=a.add(-2,.5,0); var p=caster(t,eye,wolf.position().add(0,.4,0)); p.setShiftKeyDown(true); HourSpells.press(p,7);
        t.assertTrue(wolf.distanceToSqr(a)<.01 && wolf.getHealth()==full && !wolf.isOnFire(),"body, position and fire returned together");
        wolf.discard();
        HourSpells.remember(p,eye,List.of(new Vec3(1,0,0)),5);
        var late=mob(l,EntityType.HUSK,a); float health=late.getHealth();
        aim(p,a.add(0,1,8),a.add(0,1,9)); HourSpells.press(p,8);
        t.assertTrue(late.getHealth()==health,"the returning silhouette telegraphs contact");
        t.runAfterDelay(10,()->{
            t.assertTrue(late.getHealth()<health,"past swing from old position hit a new arrival");
            t.succeed();
        });
    }
    @GameTest(template="arena",batch="cleavetime_hours_c")
    public static void handPlacedBridgeRepeatsInOrder(GameTestHelper t) {
        checkHandPlacedBridge(t,GameType.CREATIVE);
    }
    @GameTest(template="arena",batch="cleavetime_hours_c")
    public static void survivalHandPlacementsFeedTheNinthHour(GameTestHelper t) {
        checkHandPlacedBridge(t,GameType.SURVIVAL);
    }
    @GameTest(template="arena",batch="cleavetime_hours_build_protection")
    public static void constructionRechecksProtectionForQueuedCells(GameTestHelper t) {
        var l=t.getLevel();
        t.runAfterDelay(2-(l.getGameTime()&1),()->{
            BlockPos source=t.absolutePos(new BlockPos(4,63,4)), dest=source.east();
            var p=caster(t,Vec3.atCenterOf(source).add(-2,1,0),Vec3.atCenterOf(source));
            var rule=l.getGameRules().getRule(TerrainDestruction.RULE);
            boolean previous=rule.get();
            var brick=Blocks.STONE_BRICKS.defaultBlockState();
            var water=Blocks.WATER.defaultBlockState();
            try {
                l.setBlock(source,brick,18);
                HourStructures.record(p,source,brick);
                l.setBlock(dest,water,18);
                rule.set(false,l.getServer());
                t.assertTrue(!HourStructures.build(p,dest),"protected construction accepted water");
                l.setBlock(dest,Blocks.AIR.defaultBlockState(),18);
                t.assertTrue(HourStructures.build(p,dest),"protected construction rejected air");
                HourStructures.tick(l);
                t.assertTrue(l.getBlockState(dest)==brick,"protected construction did not fill air");
                l.setBlock(dest,water,18);
                rule.set(true,l.getServer());
                t.assertTrue(HourStructures.build(p,dest),"enabled construction rejected water");
                rule.set(false,l.getServer());
                HourStructures.tick(l);
                t.assertTrue(l.getBlockState(dest)==water,"queued construction displaced water after protection was enabled");
                rule.set(true,l.getServer());
                t.assertTrue(HourStructures.build(p,dest),"aborted construction did not release its job");
                HourStructures.tick(l);
                t.assertTrue(l.getBlockState(dest)==brick,"re-enabled construction did not replace water");
                t.succeed();
            } finally {
                rule.set(previous,l.getServer());
                p.discard();
            }
        });
    }
    private static void checkHandPlacedBridge(GameTestHelper t,GameType mode) {
        var l=t.getLevel(); BlockPos first=t.absolutePos(new BlockPos(4,63,4));
        var p=caster(t,Vec3.atCenterOf(first).add(-2,1,0),Vec3.atCenterOf(first));
        p.setGameMode(mode);
        for(int i=0;i<3;i++) {
            BlockPos floor=first.east(i).below();
            l.setBlock(floor,Blocks.STONE.defaultBlockState(),18);
            p.getInventory().setItem(0,new ItemStack(i==2?Items.GLOWSTONE:Items.STONE_BRICKS));
            var hit=new BlockHitResult(Vec3.atCenterOf(floor).add(0,.5,0),Direction.UP,floor,false);
            p.gameMode.useItemOn(p,l,p.getMainHandItem(),InteractionHand.MAIN_HAND,hit);
        }
        p.getInventory().setItem(0,ItemStack.EMPTY);
        t.assertTrue(HourStructures.build(p,first.east(6)),mode+" hand placements must enter construction history");
        t.runAfterDelay(3,()->t.assertTrue(l.getBlockState(first.east(3)).is(Blocks.STONE_BRICKS)
                && l.getBlockState(first.east(5)).isAir(),"first stone precedes its lamp"));
        t.runAfterDelay(16,()->{
            t.assertTrue(l.getBlockState(first.east(5)).is(Blocks.GLOWSTONE) && l.getBlockState(first.east(8)).is(Blocks.GLOWSTONE),
                    "both connected bays finish with their lamp");
            t.succeed();
        });
    }
    @GameTest(template="arena",batch="cleavetime_hours_c")
    public static void courtWaitsForThreeIndependentCuts(GameTestHelper t) {
        var l=t.getLevel(); Vec3 pos=Vec3.atCenterOf(t.absolutePos(new BlockPos(4,45,4)));
        var a=mob(l,EntityType.HUSK,pos.add(4,0,0)); var b=mob(l,EntityType.HUSK,pos.add(0,0,4));
        var c=mob(l,EntityType.HUSK,pos.add(-4,0,0)); var p=caster(t,pos.add(0,.8,0),a.position().add(0,.8,0));
        HourSpells.press(p,10); t.assertTrue(l.tickRateManager().isEntityFrozen(a),"courtyard stopped");
        HourSpells.cut(p); aim(p,pos.add(1,.7,1),b.position().add(0,.8,0)); HourSpells.cut(p);
        t.assertTrue(a.getHealth()==a.getMaxHealth() && b.getHealth()==b.getMaxHealth(),"first two cuts remain pending");
        aim(p,pos.add(-1,.7,-1),c.position().add(0,.8,0)); HourSpells.cut(p);
        t.assertTrue(!l.tickRateManager().isEntityFrozen(a) && List.of(a,b,c).stream().allMatch(e->e.getHealth()<e.getMaxHealth()),
                "third cut releases all three at their recorded angles");
        t.succeed();
    }
    @GameTest(template="arena",batch="cleavetime_hours_c")
    public static void recallKeepsTradesAndReclaimsGolemIron(GameTestHelper t) {
        var l=t.getLevel(); var origin=t.absolutePos(new BlockPos(4,48,4)); Vec3 pos=Vec3.atCenterOf(origin);
        var v=mob(l,EntityType.VILLAGER,pos); var g=mob(l,EntityType.IRON_GOLEM,pos.add(3,0,0));
        v.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD,2),new ItemStack(Items.COMPASS),5,3,.05F));
        UUID vid=v.getUUID(),gid=g.getUUID(); var p=caster(t,pos.add(-3,1,-2),pos);
        for(var e:List.of(v,g)) e.hurt(l.damageSources().genericKill(),10000);
        BlockPos changed=origin.above(3); l.setBlock(changed,Blocks.RED_WOOL.defaultBlockState(),18);
        var bounds=new AABB(origin).inflate(32);
        t.assertTrue(l.getEntitiesOfClass(ItemEntity.class,bounds).stream().anyMatch(i->i.getItem().is(Items.IRON_INGOT)),"golem dropped real iron");
        t.runAfterDelay(23,()->{
            t.assertTrue(RecallBell.ring(p,pos),"bell recalled linked deaths");
            t.assertTrue(l.getEntity(vid) instanceof Villager restored && restored.isAlive() && restored.getOffers().stream().anyMatch(
                    offer->offer.getResult().is(Items.COMPASS)) && l.getEntity(gid) instanceof IronGolem golem && golem.isAlive(),
                    "same UUIDs, villager offers and living guardian");
            t.assertTrue(l.getEntitiesOfClass(ItemEntity.class,bounds).stream().noneMatch(i->i.getItem().is(Items.IRON_INGOT))
                    && l.getBlockState(changed).is(Blocks.RED_WOOL),"no duplicated iron and no terrain rewind");
            t.succeed();
        });
    }
    @GameTest(template="arena",batch="cleavetime_hours_d",timeoutTicks=120)
    public static void bellSeparatesGolemIronFromAnotherStack(GameTestHelper t) {
        var l=t.getLevel(); var floor=t.absolutePos(new BlockPos(5,54,5)); Vec3 pos=Vec3.atBottomCenterOf(floor.above());
        for(var at:BlockPos.betweenClosed(floor.offset(-3,0,-3),floor.offset(3,0,3))) l.setBlock(at,Blocks.STONE.defaultBlockState(),18);
        var golem=mob(l,EntityType.IRON_GOLEM,pos); UUID id=golem.getUUID();
        var p=caster(t,pos.add(-4,2,0),pos);
        golem.hurt(l.damageSources().genericKill(),10000);
        var bounds=new AABB(floor).inflate(4);
        var iron=l.getEntitiesOfClass(ItemEntity.class,bounds,i->i.getItem().is(Items.IRON_INGOT)).getFirst();
        iron.setDeltaMovement(Vec3.ZERO); iron.setNoPickUpDelay();
        var extra=new ItemEntity(l,iron.getX(),iron.getY(),iron.getZ(),new ItemStack(Items.IRON_INGOT,20));
        extra.setDeltaMovement(Vec3.ZERO); extra.setNoPickUpDelay(); l.addFreshEntity(extra);
        t.runAfterDelay(50,()->{
            var many=l.getEntitiesOfClass(ItemEntity.class,bounds,i->i.getItem().is(Items.IRON_INGOT));
            t.assertTrue(many.size()==1 && many.getFirst().getItem().getCount()>20,"ordinary item entities must merge first");
            t.assertTrue(RecallBell.ring(p,pos) && l.getEntity(id) instanceof IronGolem restored && restored.isAlive(),"merged loot still recalls its original golem");
            t.assertTrue(many.getFirst().getItem().getCount()==20,"unrelated iron must remain in the merged stack");
            t.succeed();
        });
    }
}
