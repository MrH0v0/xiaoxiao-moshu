package dev.cleavetime.net;

import com.mojang.authlib.GameProfile;
import dev.cleavetime.time.*;
import dev.cleavetime.world.TerrainDestruction;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.*;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class ClockSurvivalTests {
    // GameTestHelper's mock hardcodes isCreative=true, including after a game mode change.
    private static ServerPlayer caster(GameTestHelper t,BlockPos at,int hour) {
        var l=t.getLevel();
        var cookie=CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(),"clock"+hour),false);
        var p=new ServerPlayer(l.getServer(),l,cookie.gameProfile(),cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        l.getServer().getPlayerList().placeNewPlayer(connection,p,cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.moveTo(at.getX()+.5,at.getY(),at.getZ()+.5,-90,0);
        p.setNoGravity(true);
        p.getInventory().clearContent();
        MindMenu.input(p,MindMenu.OPEN);
        MindMenu.input(p,hour);
        t.assertTrue(!p.isCreative() && SpellNet.loadedHour(p)==hour,"survival dial did not select "+hour);
        return p;
    }

    private static void tap(ServerPlayer p) {
        SpellNet.handle(p,SpellNet.Action.TIME_PRESS);
        SpellNet.handle(p,SpellNet.Action.TIME_RELEASE);
    }

    private static Arrow arrow(ServerLevel l,Vec3 from,double speed) {
        var a=new Arrow(l,from.x,from.y,from.z,new ItemStack(Items.ARROW),null);
        a.setNoGravity(true); a.setDeltaMovement(speed,0,0); l.addFreshEntity(a); return a;
    }

    @GameTest(template="arena",batch="cleavetime_clock_a")
    public static void pearlWarnsOnLavaUnderTheRealArc(GameTestHelper t) {
        var l=t.getLevel(); var at=t.absolutePos(new BlockPos(3,63,3)); var p=caster(t,at,1);
        for(int i=0;i<12;i++) l.setBlock(at.east(i).below(),Blocks.STONE.defaultBlockState(),18);
        tap(p);
        p.getInventory().setItem(1,new ItemStack(Items.ENDER_PEARL)); p.getInventory().selected=1;
        SpellNet.afterTick(p);
        t.assertTrue(HourField.in(l).stream().anyMatch(f->f.hour()==1 && f.entity()==p.getId()
                && f.end()-f.opened()==400),"pearl swap cancelled I");
        Vec3 look=new Vec3(1,-.24,0).normalize();
        var safe=PearlVision.project(p,p.getEyePosition(),look);
        t.assertTrue(safe.safe() && safe.arc().size()>2,"landing on stone: "+safe);
        for(int i=2;i<12;i++) l.setBlock(at.east(i).below(),Blocks.LAVA.defaultBlockState(),18);
        var hot=PearlVision.project(p,p.getEyePosition(),look);
        t.assertTrue(!hot.safe(),"the same arc must warn above lava: "+hot);
        t.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_clock_a")
    public static void slowGravelAndFreeCaster(GameTestHelper t) {
        var l=t.getLevel(); var at=t.absolutePos(new BlockPos(3,39,3)); var p=caster(t,at,2);
        p.setXRot(80); tap(p);
        var sand=net.minecraft.world.entity.item.FallingBlockEntity.fall(l,at.above(3).east(),Blocks.GRAVEL.defaultBlockState());
        int start=sand.tickCount;
        t.runAfterDelay(31,()->{
            t.assertTrue(sand.tickCount-start>=3 && sand.tickCount-start<=4 && !l.tickRateManager().isEntityFrozen(p),
                    "II must advance gravel one beat per ten ticks: "+sand.tickCount);
            t.succeed();
        });
    }

    @GameTest(template="arena",batch="cleavetime_clock_a",timeoutTicks=95)
    public static void furnaceLineSpendsRealCoal(GameTestHelper t) {
        var l=t.getLevel(); var at=t.absolutePos(new BlockPos(3,78,3)); var p=caster(t,at,3);
        var list=new ArrayList<AbstractFurnaceBlockEntity>();
        for(int i=0;i<3;i++) {
            var site=at.east(4).above().south(i);
            l.setBlock(site,Blocks.FURNACE.defaultBlockState(),18);
            var f=(AbstractFurnaceBlockEntity)l.getBlockEntity(site);
            f.setItem(0,new ItemStack(Items.RAW_IRON,10));
            if(i<2) f.setItem(1,new ItemStack(Items.COAL));
            list.add(f);
        }
        tap(p);
        t.runAfterDelay(72,()->{
            for(int i=0;i<3;i++) {
                var f=list.get(i); int n=i<2?8:0;
                t.assertTrue(f.getItem(2).getCount()==n && (n==0 || f.getItem(2).is(Items.IRON_INGOT))
                        && f.getItem(0).getCount()==10-n && f.getItem(1).isEmpty(),"furnace "+i+" output "+f.getItem(2));
            }
            t.succeed();
        });
    }

    @GameTest(template="arena",batch="cleavetime_clock_a")
    public static void catchAfterPressAndReleaseTogether(GameTestHelper t) {
        var l=t.getLevel(); var at=t.absolutePos(new BlockPos(3,95,3)); var p=caster(t,at,5);
        SpellNet.handle(p,SpellNet.Action.TIME_PRESS);
        var eye=p.getEyePosition();
        var a=arrow(l,eye.add(5,0,0),-1);
        var b=EntityType.SMALL_FIREBALL.create(l); b.setPos(eye.add(4,0,1)); b.setDeltaMovement(-.7,0,0); l.addFreshEntity(b);
        var away=arrow(l,eye.add(3,0,-1),1);
        t.runAfterDelay(7,()->{
            t.assertTrue(l.tickRateManager().isEntityFrozen(a) && l.tickRateManager().isEntityFrozen(b)
                    && !l.tickRateManager().isEntityFrozen(away),"V must catch a late arrow and a fireball, not outgoing shots");
            SpellNet.handle(p,SpellNet.Action.TIME_RELEASE);
            t.assertTrue(!l.tickRateManager().isEntityFrozen(a) && !l.tickRateManager().isEntityFrozen(b)
                    && a.getOwner()==p && b.getOwner()==p && a.getDeltaMovement().x>0 && b.getDeltaMovement().x>0,
                    "release both original entities with reversed velocities");
            t.succeed();
        });
    }

    @GameTest(template="arena",batch="cleavetime_clock_b")
    public static void onlySurvivingDeathStacksReturn(GameTestHelper t) {
        var l=t.getLevel(); var at=t.absolutePos(new BlockPos(3,52,3));
        for(int i=0;i<=12;i++) l.setBlock(at.east(i).below(),Blocks.STONE.defaultBlockState(),18);
        var dead=caster(t,at,7);
        dead.getInventory().setItem(1,new ItemStack(Items.DIAMOND,3));
        dead.getInventory().setItem(2,new ItemStack(Items.EMERALD,2));
        dead.hurt(l.damageSources().genericKill(),10000);
        var drops=l.getEntitiesOfClass(ItemEntity.class,new AABB(at).inflate(2));
        t.assertTrue(drops.size()==2,"two genuine death stacks, got "+drops.size());
        for(var item:drops) if(item.getItem().is(Items.EMERALD)) item.discard();
        var other=new ItemEntity(l,at.getX()+.5,at.getY(),at.getZ()+.5,new ItemStack(Items.DIAMOND,2));
        l.addFreshEntity(other);
        var p=caster(t,at.east(11),7);
        p.restoreFrom(dead,false);
        p.setHealth(20); p.moveTo(at.getX()+11.5,at.getY(),at.getZ()+.5,-90,0);
        tap(p);
        t.runAfterDelay(7,()->{
            t.assertTrue(p.getInventory().countItem(Items.DIAMOND)==3 && p.getInventory().countItem(Items.EMERALD)==0
                    && other.isAlive() && other.getItem().getCount()==2,"VII stole unrelated loot, cloned a lost stack, or failed to recall");
            tap(p);
            t.runAfterDelay(8,()->{
                t.assertTrue(p.getInventory().countItem(Items.DIAMOND)==3 && other.isAlive(),"VII cannot grant twice");
                t.succeed();
            });
        });
    }

    @GameTest(template="arena",batch="cleavetime_clock_b")
    public static void minerPaysForToolsAndStopsAtOre(GameTestHelper t) {
        var l=t.getLevel(); var at=t.absolutePos(new BlockPos(3,80,3)); var p=caster(t,at,8);
        var pick=new ItemStack(Items.IRON_PICKAXE);
        p.getInventory().setItem(4,pick); p.getInventory().setItem(6,new ItemStack(Items.TORCH,3));
        for(int x=2;x<=7;x++) for(int y=-1;y<=2;y++)
            l.setBlock(at.offset(x,y,0),Blocks.STONE.defaultBlockState(),18);
        l.setBlock(at.east(4),Blocks.DIAMOND_ORE.defaultBlockState(),18);
        tap(p);
        t.runAfterDelay(35,()->{
            t.assertTrue(l.getBlockState(at.east(2)).is(Blocks.TORCH) && l.isEmptyBlock(at.east(3))
                    && l.isEmptyBlock(at.east(3).above()) && l.getBlockState(at.east(4)).is(Blocks.DIAMOND_ORE)
                    && l.getBlockState(at.east(4).above()).is(Blocks.STONE),"VIII must stop before opening either half of an ore face");
            t.assertTrue(pick.getDamageValue()==4 && p.getInventory().countItem(Items.TORCH)==2 && p.getMainHandItem().isEmpty(),
                    "VIII must spend four uses and a torch: "+pick.getDamageValue()+", "+p.getInventory().countItem(Items.TORCH));
            t.succeed();
        });
    }

    @GameTest(template="arena",batch="cleavetime_clock_b")
    public static void restoreOnlyPaidBlastHoles(GameTestHelper t) {
        var l=t.getLevel(); var at=t.absolutePos(new BlockPos(3,107,3)); var center=at.east(9).above();
        for(int i=-1;i<=1;i++) for(int y=-1;y<=1;y++) l.setBlock(center.offset(0,y,i),Blocks.OAK_PLANKS.defaultBlockState(),18);
        var p=caster(t,at,9);
        var c=Vec3.atCenterOf(center);
        l.explode(null,c.x,c.y,c.z,4,Level.ExplosionInteraction.TNT);
        var holes=BlockPos.betweenClosedStream(center.offset(0,-1,-1),center.offset(0,1,1))
                .filter(l::isEmptyBlock).map(BlockPos::immutable).toList();
        var ground=l.getEntitiesOfClass(ItemEntity.class,new AABB(center).inflate(4),it->it.getItem().is(Items.OAK_PLANKS));
        t.assertTrue(holes.size()>=4 && !ground.isEmpty(),"blast fixture must drop physical planks");
        ground.forEach(item->{item.setItem(new ItemStack(Items.OAK_PLANKS));item.setNoGravity(true);item.setDeltaMovement(Vec3.ZERO);});
        for(int i=1;i<ground.size();i++) ground.get(i).discard();
        l.setBlock(holes.getFirst(),Blocks.GOLD_BLOCK.defaultBlockState(),18);
        p.getInventory().setItem(2,new ItemStack(Items.OAK_PLANKS));
        tap(p);
        t.runAfterDelay(9,()->{
            t.assertTrue(!ground.getFirst().isAlive() && p.getInventory().countItem(Items.OAK_PLANKS)==1,
                    "IX must consume blast debris before inventory");
        });
        t.runAfterDelay(16,()->{
            long repaired=holes.stream().filter(pos->l.getBlockState(pos).is(Blocks.OAK_PLANKS)).count();
            t.assertTrue(l.getBlockState(holes.getFirst()).is(Blocks.GOLD_BLOCK) && repaired==2
                    && p.getInventory().countItem(Items.OAK_PLANKS)==0 && !ground.getFirst().isAlive(),
                    "IX must use one explosion drop and one inventory plank, leave later work intact. Repaired "+repaired);
            t.succeed();
        });
    }

    @GameTest(template="arena",batch="cleavetime_clock_guard")
    public static void minerRespectsLavaAndLiveRule(GameTestHelper t) {
        var l=t.getLevel(); var at=t.absolutePos(new BlockPos(3,66,3)); var p=caster(t,at,8);
        var pick=new ItemStack(Items.IRON_PICKAXE);
        p.getInventory().setItem(3,pick);
        for(int x=2;x<=5;x++) for(int y=-1;y<=2;y++)
            l.setBlock(at.offset(x,y,0),Blocks.STONE.defaultBlockState(),18);
        var danger=at.east(2).above().south();
        l.setBlock(danger,Blocks.LAVA.defaultBlockState(),18);
        tap(p);
        t.runAfterDelay(9,()->{
            t.assertTrue(pick.getDamageValue()==0 && l.getBlockState(at.east(2)).is(Blocks.STONE),"VIII dug into lava");
            l.setBlock(danger,Blocks.AIR.defaultBlockState(),18);
            tap(p);
            t.runAfterDelay(10,()->{
                var rule=l.getGameRules().getRule(TerrainDestruction.RULE);
                boolean previous=rule.get();
                t.assertTrue(pick.getDamageValue()==2,"first section should have opened");
                rule.set(false,l.getServer());
                t.runAfterDelay(11,()->{
                    rule.set(previous,l.getServer());
                    t.assertTrue(l.getBlockState(at.east(3)).is(Blocks.STONE) && pick.getDamageValue()==2,
                            "turning off destruction must stop the current miner");
                    t.succeed();
                });
            });
        });
    }

    @GameTest(template="arena",batch="cleavetime_clock_b",timeoutTicks=205)
    public static void stoppedArrowsSurviveSlotChangeAndTimeOut(GameTestHelper t) {
        var l=t.getLevel(); var at=t.absolutePos(new BlockPos(3,134,3)); var p=caster(t,at,10);
        p.getInventory().setItem(1,new ItemStack(Items.BOW));
        tap(p); p.getInventory().selected=1; SpellNet.afterTick(p);
        var shots=new ArrayList<Arrow>();
        for(int i=-1;i<=1;i++) shots.add(arrow(l,p.getEyePosition().add(1,0,i),.3));
        t.runAfterDelay(8,()->{
            t.assertTrue(shots.stream().allMatch(a->a.tickCount==0 && l.tickRateManager().isEntityFrozen(a)),
                    "X must hold all arrows after changing slots");
            p.getInventory().selected=0; tap(p);
            t.assertTrue(shots.stream().noneMatch(l.tickRateManager()::isEntityFrozen),"early release");
            t.runAfterDelay(3,()->{
                t.assertTrue(shots.stream().allMatch(a->a.tickCount>0),"released shots tick normally");
                tap(p);
                t.runAfterDelay(152,()->t.assertTrue(l.tickRateManager().isEntityFrozen(shots.getFirst()),"X ended too early"));
                t.runAfterDelay(163,()->{
                    t.assertTrue(!l.tickRateManager().isEntityFrozen(shots.getFirst()),"X expired");
                    t.succeed();
                });
            });
        });
    }

    @GameTest(template="arena",batch="cleavetime_clock_a")
    public static void bellHonorsWolfOwnership(GameTestHelper t) {
        var l=t.getLevel(); var at=t.absolutePos(new BlockPos(3,120,3)); var p=caster(t,at,11);
        var wolf=EntityType.WOLF.create(l);
        wolf.tame(p); wolf.setNoGravity(true); wolf.setNoAi(true); wolf.setPos(p.position().add(4,0,0));
        var id=wolf.getUUID(); l.addFreshEntity(wolf); wolf.hurt(l.damageSources().genericKill(),10000);
        t.runAfterDelay(23,()->{
            var stranger=caster(t,at.south(),11); tap(stranger);
            t.assertTrue(l.getEntity(id)==null,"a stranger must not recall this pet");
            tap(p);
            t.assertTrue(l.getEntity(id) instanceof Wolf pet && pet.isAlive() && pet.isTame() && p.getUUID().equals(pet.getOwnerUUID()),
                    "XI must retain UUID, health and owner after the corpse is gone");
            t.succeed();
        });
    }
}
