package dev.cleavetime.net;

import com.mojang.authlib.GameProfile;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.avenger.EmberPath;
import dev.cleavetime.avenger.EmberRelease;
import dev.cleavetime.avenger.EmberSignal.*;
import dev.cleavetime.net.SpellNet.Action;
import dev.cleavetime.time.HourField;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class AvengerGameTests {
    // The elevated lanes extend past the arena template. Each test owns only the cells it writes.
    private static final Map<GameTestHelper,LinkedHashMap<BlockPos,BlockState>> originals=new IdentityHashMap<>();
    private static final Map<ServerPlayer,GameTestHelper> owners=new IdentityHashMap<>();

    private static void restore(GameTestHelper t) {
        var saved=originals.remove(t);
        if (saved==null) return;
        owners.values().removeIf(owner->owner==t);
        var level=t.getLevel();
        // Remove the walls before their supports, including cells changed more than once.
        saved.reversed().forEach((pos,state)->level.setBlock(pos,state,18));
        long matched=saved.entrySet().stream().filter(e->level.getBlockState(e.getKey())==e.getValue()).count();
        System.out.println("Avenger terrain restored "+matched+"/"+saved.size()+" from "+saved.firstEntry().getKey());
    }

    // A failed delayed assertion or a timeout can skip the last callback and its finally.
    // NeoForge exposes testInfo, vanilla/Fabric keeps it private. Its mapped name varies by loader.
    private static GameTestInfo runningTest(GameTestHelper t) {
        for (var field:GameTestHelper.class.getDeclaredFields()) {
            if (field.getType()!=GameTestInfo.class) continue;
            try {
                if (!field.canAccess(t)) field.setAccessible(true);
                return (GameTestInfo)field.get(t);
            } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
        }
        throw new IllegalStateException("Missing GameTestInfo for Avenger terrain cleanup");
    }

    private static void place(GameTestHelper t,BlockPos pos,Block block) {
        var saved=originals.computeIfAbsent(t,helper->{
            runningTest(helper).addListener(new GameTestListener() {
                public void testStructureLoaded(GameTestInfo info) {}
                public void testPassed(GameTestInfo info,GameTestRunner runner) { restore(helper); }
                public void testFailed(GameTestInfo info,GameTestRunner runner) { restore(helper); }
                public void testAddedForRerun(GameTestInfo old,GameTestInfo next,GameTestRunner runner) { restore(helper); }
            });
            return new LinkedHashMap<>();
        });
        var level=t.getLevel();
        saved.putIfAbsent(pos.immutable(),level.getBlockState(pos));
        level.setBlock(pos,block.defaultBlockState(),18);
    }

    private static ServerPlayer actor(GameTestHelper t,BlockPos at) {
        var l=t.getLevel();
        var cookie=CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(),"av"+at.getY()+"_"+at.getZ()%1000+"_"+at.getX()%100),false);
        var p=new ServerPlayer(l.getServer(),l,cookie.gameProfile(),cookie.clientInformation());
        owners.put(p,t);
        var connection=new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        l.getServer().getPlayerList().placeNewPlayer(connection,p,cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.moveTo(at.getX()+.5,at.getY(),at.getZ()+.5,0,0);
        p.setNoGravity(true);
        p.setOnGround(true);
        p.getInventory().clearContent();
        var seal=MindDial.hit(290,134);
        t.assertTrue(!p.isCreative() && seal==MindDial.Seal.AVENGER,"dial did not reach Avenger");
        SpellNet.handle(p,seal.mode.select);
        t.assertTrue(SpellNet.avengerTicket(p)!=0,"empty survival slot not armed");
        return p;
    }
    private static void finish(ServerPlayer... players) {
        for (var p:players) {
            try {
                SpellNet.leave(p);
                p.serverLevel().getServer().getPlayerList().remove(p);
            } finally {
                var t=owners.remove(p);
                if (t!=null && !owners.containsValue(t)) restore(t);
            }
        }
    }
    private static BlockPos bridge(GameTestHelper t,int y,int width,int length) {
        var at=t.absolutePos(new BlockPos(3,y,3));
        for(int z=-1;z<=length;z++) for(int x=-width;x<=width;x++)
            place(t,at.offset(x,-1,z),Blocks.STONE);
        return at;
    }
    private static Input cast(ServerPlayer p,Move move,int f,int r) {
        var input=new Input(SpellNet.avengerTicket(p),p.getInventory().selected,move,f,r,
                p.level().getGameTime(),p.getYRot(),p.getXRot());
        SpellNet.avenger(p,input);
        return input;
    }
    private static IronGolem dummy(ServerPlayer p,double x,double z) {
        var e=EntityType.IRON_GOLEM.create(p.serverLevel());
        e.setNoAi(true);
        e.setNoGravity(true);
        e.setPos(p.position().add(x,0,z));
        p.serverLevel().addFreshEntity(e);
        return e;
    }
    private static void tenth(ServerPlayer p) {
        MindMenu.input(p,MindMenu.OPEN);
        MindMenu.input(p,10);
        SpellNet.handle(p,Action.TIME_PRESS);
        SpellNet.handle(p,Action.TIME_RELEASE);
    }
    private static void bind(ServerPlayer caster) {
        SpellNet.handle(caster,Action.SELECT_CHAIN);
        SpellNet.handle(caster,Action.VAULT_PRESS);
        SpellNet.handle(caster,Action.VAULT_RELEASE);
    }
    @GameTest(template="arena",batch="cleavetime_avenger")
    public static void wireTicketRejectsLateOrMalformedDirection(GameTestHelper t) {
        var at=bridge(t,240,1,12);
        var p=actor(t,at);
        Vec3 start=p.position();
        var buf=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            long now=p.level().getGameTime();
            var late=new Input(SpellNet.avengerTicket(p),p.getInventory().selected,Move.STEP,1,0,now-19,0,0);
            Input.CODEC.encode(buf,late);
            var decoded=Input.CODEC.decode(buf);
            t.assertTrue(late.equals(decoded) && buf.readableBytes()==0,"input codec");
            SpellNet.avenger(p,decoded);
            cast(p,Move.SHORT,2,-1);
            t.assertTrue(p.position().equals(start),"invalid input moved body");
            cast(p,Move.SHORT,1,0);
            t.assertTrue(p.position().distanceTo(start.add(0,0,4))<.01,"valid step rejected after malformed input");
            var frame=new dev.cleavetime.avenger.EmberSignal(p.getId(),SpellNet.avengerTicket(p),now,2,now+40,
                    now+32,0,Beat.DASH,java.util.List.of(new Line(start,p.position())));
            dev.cleavetime.avenger.EmberSignal.CODEC.encode(buf,frame);
            t.assertTrue(frame.equals(dev.cleavetime.avenger.EmberSignal.CODEC.decode(buf))
                    && buf.readableBytes()==0,"effect codec");
            t.succeed();
        } finally { buf.release(); finish(p); }
    }
    @GameTest(template="arena",batch="cleavetime_avenger",timeoutTicks=192)
    public static void walkPastOneFrozenArrow(GameTestHelper t) {
        var l=t.getLevel();
        var at=bridge(t,48,4,14);
        var caster=actor(t,at);
        var p=actor(t,at.south(5));
        var other=actor(t,at.east(3).south(5));
        var server=l.getServer();
        boolean before=server.isPvpAllowed();
        server.setPvpAllowed(true);
        var arrowAt=p.position().add(1,1,2);
        var arrow=new Arrow(l,arrowAt.x,arrowAt.y,arrowAt.z,new ItemStack(Items.ARROW),null);
        arrow.setNoGravity(true); arrow.setDeltaMovement(0,0,.24); l.addFreshEntity(arrow);
        var start=p.position();
        var witness=other.position();
        bind(caster);
        t.runAfterDelay(11,()->{
            t.assertTrue(SpellNet.chained(p),"chain never closed");
            cast(p,Move.STEP,1,0);
            t.assertTrue(SpellNet.chained(p) && p.position().equals(start),"ordinary step escaped");
            arrow.setPos(arrowAt);
            tenth(caster);
            t.assertTrue(!HourField.stopped(caster) && HourField.stopped(p) && HourField.stopped(other),
                    "both survival opponents must freeze");
            server.setPvpAllowed(false);
            t.assertTrue(!HourField.stopped(other),"PvP off");
            server.setPvpAllowed(true);
            other.setGameMode(GameType.CREATIVE);
            t.assertTrue(!HourField.stopped(other),"creative held");
            other.setGameMode(GameType.SPECTATOR);
            t.assertTrue(!HourField.stopped(other),"spectator held");
            other.setGameMode(GameType.SURVIVAL);
            var board=l.getScoreboard();
            var team=board.addPlayerTeam("ember_friend");
            board.addPlayerToTeam(caster.getScoreboardName(),team);
            board.addPlayerToTeam(other.getScoreboardName(),team);
            t.assertTrue(!HourField.stopped(other),"ally held");
            board.removePlayerTeam(team);
            t.assertTrue(HourField.stopped(other),"enemy not held after leaving team");
        });
        t.runAfterDelay(16,()->{
            Vec3 step=new Vec3(.5,0,0);
            p.move(MoverType.SELF,step);
            other.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(witness.x+.9,witness.y,witness.z,true));
            other.move(MoverType.SELF,step);
            t.assertTrue(p.position().equals(start) && other.position().equals(witness) && arrow.position().equals(arrowAt),
                    "pre-escape motion: "+p.position()+" "+other.position()+" "+arrow.position());
            SpellNet.handle(p,Action.SELECT_VAULT);
            t.assertTrue(SpellNet.state(p).mode()==SpellNet.Mode.AVENGER,"changed spell under stop");
            var token=cast(p,Move.ESCAPE,1,0);
            SpellNet.avenger(p,token);
            t.assertTrue(!HourField.stopped(p) && !SpellNet.chained(p),"double escape failed");
            t.assertTrue(p.position().distanceTo(start.add(0,0,4))<.001,"expected one short escape "+p.position());
            p.move(MoverType.SELF,step);
            cast(p,Move.STEP,1,0);
            t.assertTrue(p.position().distanceTo(start.add(.5,0,4))<.001,"still frozen or charged twice");
        });
        t.runAfterDelay(27,()->{
            other.move(MoverType.SELF,new Vec3(.5,0,0));
            t.assertTrue(!SpellNet.chained(p) && !HourField.stopped(p) && p.position().distanceTo(start)>4
                    && other.position().equals(witness) && HourField.stopped(other) && arrow.position().equals(arrowAt),
                    "escape pulled back or thawed another body");
            System.out.println("Avenger double escape: both held before, one walked, bystander and arrow still held");
        });
        t.runAfterDelay(175,()->{
            try {
                t.assertTrue(!HourField.stopped(other) && arrow.position().distanceTo(arrowAt)>.1,"court did not expire");
                tenth(caster);
                t.assertTrue(HourField.stopped(p) && HourField.stopped(other),"next court inherited immunity");
                t.succeed();
            } finally { arrow.discard(); finish(p,other,caster); server.setPvpAllowed(before); }
        });
    }
    @GameTest(template="arena",batch="cleavetime_avenger_chain")
    public static void breakAClosedChainAtAWall(GameTestHelper t) {
        var server=t.getLevel().getServer();
        boolean before=server.isPvpAllowed();
        server.setPvpAllowed(true);
        var at=bridge(t,79,1,9);
        var caster=actor(t,at);
        var p=actor(t,at.south(7));
        var start=p.position();
        place(t,at.south(8),Blocks.GLASS);
        bind(caster);
        t.runAfterDelay(11,()->{
            t.assertTrue(SpellNet.chained(p),"missing closed chain");
            cast(p,Move.ESCAPE,1,0);
            t.assertTrue(p.position().equals(start) && !SpellNet.chained(p),"wall escape failed");
            p.move(MoverType.SELF,new Vec3(.4,0,0));
        });
        t.runAfterDelay(20,()->{
            try {
                t.assertTrue(p.getX()-start.x>.35 && !SpellNet.chained(p),"retethered");
                t.succeed();
            } finally { finish(p,caster); server.setPvpAllowed(before); }
        });
    }
    @GameTest(template="arena",batch="cleavetime_avenger")
    public static void wallGapSlotAndReplayedStep(GameTestHelper t) {
        var at=bridge(t,97,2,17);
        var p=actor(t,at);
        var here=p.position();
        for (var seal:MindDial.Seal.values()) t.assertTrue(MindDial.hit(seal.x,seal.y)==seal,"seal "+seal);
        t.assertTrue(Math.abs(EmberPath.heading(0,1,1).length()-1)<1e-6,"diagonal speed");
        place(t,at.south().above(),Blocks.GLASS_PANE);
        cast(p,Move.SHORT,1,0);
        t.assertTrue(here.equals(p.position()),"clipped low ceiling");
        place(t,at.south().above(),Blocks.AIR);
        place(t,at.south(6).below(),Blocks.AIR);
        var replay=cast(p,Move.STEP,0,0);
        Vec3 end=p.position();
        t.assertTrue(end.z-here.z>=5 && end.z-here.z<6,"crossed gap "+end);
        t.runAfterDelay(8,()->{
            try {
                SpellNet.avenger(p,replay);
                t.assertTrue(p.position().equals(end),"replay moved twice");
                p.getInventory().selected=1;
                SpellNet.afterTick(p);
                cast(p,Move.SWEEP,0,0);
                t.assertTrue(p.position().equals(end),"wrong slot");
                t.succeed();
            } finally { finish(p); }
        });
    }
    @GameTest(template="arena",batch="cleavetime_avenger",timeoutTicks=110)
    public static void threeFistsOneTarget(GameTestHelper t) {
        var at=bridge(t,119,6,7);
        var p=actor(t,at);
        var target=dummy(p,-2,2);
        var origin=p.position();
        cast(p,Move.SHORT,1,0);
        t.runAfterDelay(7,()->cast(p,Move.SHORT,0,1));
        t.runAfterDelay(14,()->{
            cast(p,Move.SHORT,-1,0);
            t.assertTrue(p.position().distanceTo(origin.add(-4,0,0))<.01,"failed corner steps "+p.position());
            p.setYRot(-45);
            cast(p,Move.GATHER,0,0);
        });
        t.runAfterDelay(16,()->t.assertTrue(target.getHealth()==100,"no windup"));
        t.runAfterDelay(20,()->{
            t.assertTrue(target.getHealth()==84 && target.hasEffect(MobEffects.WITHER)
                    && target.getAttribute(Attributes.ARMOR).getModifier(CleaveTime.id("ember_fracture"))!=null,
                    "expected one 16 hit and both marks, got "+target.getHealth());
            System.out.println("Avenger gather: 3 lines, 1 target, 16 direct damage");
        });
        t.runAfterDelay(82,()->{
            try {
                t.assertTrue(!target.hasEffect(MobEffects.WITHER) && target.getAttribute(Attributes.ARMOR)
                        .getModifier(CleaveTime.id("ember_fracture"))==null,"marks leaked");
                t.succeed();
            } finally { target.discard(); finish(p); }
        });
    }
    @GameTest(template="arena",batch="cleavetime_avenger")
    public static void sweepDeduplicatesAndChecksCoverAgain(GameTestHelper t) {
        var at=bridge(t,141,1,14);
        var p=actor(t,at);
        var first=dummy(p,0,3);
        var second=dummy(p,0,6);
        var behind=dummy(p,0,10);
        var villager=EntityType.VILLAGER.create(t.getLevel());
        villager.setNoAi(true); villager.setNoGravity(true);
        villager.setPos(p.position().add(0,0,7.5));
        t.getLevel().addFreshEntity(villager);
        var hp=villager.getHealth();
        cast(p,Move.STEP,1,0);
        t.runAfterDelay(7,()->{
            cast(p,Move.STEP,-1,0);
            cast(p,Move.SWEEP,0,0);
            place(t,at.south(9),Blocks.STONE);
            place(t,at.south(11),Blocks.STONE);
        });
        t.runAfterDelay(13,()->{
            try {
                t.assertTrue(first.getHealth()==92 && second.getHealth()==92 && behind.getHealth()==100
                        && villager.getHealth()==hp && !villager.hasEffect(MobEffects.WITHER),
                        "sweep "+first.getHealth()+"/"+second.getHealth()+"/"+behind.getHealth()+"/"+villager.getHealth());
                t.succeed();
            } finally { first.discard(); second.discard(); behind.discard(); villager.discard(); finish(p); }
        });
    }
    @GameTest(template="arena",batch="cleavetime_avenger",timeoutTicks=115)
    public static void wenzhouOnlyAfterThirdStepAndActualVolley(GameTestHelper t) {
        var at=bridge(t,164,1,38);
        var p=actor(t,at);
        var start=p.position();
        var target=dummy(p,0,15);
        var key=CleaveTime.id("wenzhou_to_canada");
        var goal=t.getLevel().getServer().getAdvancements().get(key);
        t.assertTrue(goal!=null,"missing hidden advancement");
        SpellNet.handle(p,Action.SELECT_VAULT);
        SpellNet.handle(p,Action.VAULT_PARK);
        SpellNet.handle(p,Action.VAULT_RELEASE);
        SpellNet.handle(p,Action.SELECT_AVENGER);
        cast(p,Move.STEP,1,0);
        t.runAfterDelay(7,()->cast(p,Move.STEP,1,0));
        t.runAfterDelay(14,()->{
            cast(p,Move.STEP,1,0);
            t.assertTrue(p.position().distanceTo(start.add(0,0,36))<.001 && !p.getAdvancements()
                    .getOrStartProgress(goal).isDone(),"third step or premature award "+p.position().distanceTo(start));
        });
        t.runAfterDelay(23,()->{
            cast(p,Move.STEP,-1,0);
            t.assertTrue(p.position().distanceTo(start)>35,"fourth step before recharge");
        });
        t.runAfterDelay(95,()->{
            try {
                t.assertTrue(target.getHealth()<100 && p.getAdvancements().getOrStartProgress(goal).isDone(),
                        "no real volley / no award "+target.getHealth());
                System.out.println("Avenger Wenzhou: 36 blocks, delayed volley and advancement");
                t.succeed();
            } finally { target.discard(); finish(p); }
        });
    }
    @GameTest(template="arena",batch="cleavetime_avenger",timeoutTicks=118)
    public static void exactlyThirtyTwoDoesNotRequestTheStation(GameTestHelper t) {
        var at=bridge(t,191,1,35);
        var p=actor(t,at);
        var start=p.position();
        var target=dummy(p,0,15);
        var goal=t.getLevel().getServer().getAdvancements().get(CleaveTime.id("wenzhou_to_canada"));
        place(t,at.south(33),Blocks.GLASS);
        SpellNet.handle(p,Action.SELECT_VAULT);
        SpellNet.handle(p,Action.VAULT_PARK);
        SpellNet.handle(p,Action.VAULT_RELEASE);
        SpellNet.handle(p,Action.SELECT_AVENGER);
        cast(p,Move.STEP,1,0);
        t.runAfterDelay(7,()->cast(p,Move.STEP,1,0));
        t.runAfterDelay(14,()->cast(p,Move.STEP,1,0));
        t.runAfterDelay(61,()->{
            t.assertTrue(Math.abs(p.position().distanceTo(start)-32)<.001 && target.getHealth()==100
                    && !p.getAdvancements().getOrStartProgress(goal).isDone(),"fired at exactly 32 or bad wall clip");
            place(t,at.south(33),Blocks.AIR);
            p.teleportTo(start.x,start.y,start.z+32.2);
        });
        t.runAfterDelay(106,()->{
            try {
                t.assertTrue(target.getHealth()<100 && !p.getAdvancements().getOrStartProgress(goal).isDone(),
                        "external crossing must fire without award");
                System.out.println("Avenger station: 32 held, external 32.2 fired with no advancement");
                t.succeed();
            } finally { target.discard(); finish(p); }
        });
    }
    @GameTest(template="arena",batch="cleavetime_avenger")
    public static void gatherAllowsARealDodge(GameTestHelper t) {
        var at=bridge(t,207,1,13);
        var p=actor(t,at);
        var target=dummy(p,0,8);
        cast(p,Move.SHORT,1,0);
        cast(p,Move.GATHER,0,0);
        t.runAfterDelay(2,()->target.setPos(target.position().add(2,0,0)));
        t.runAfterDelay(6,()->{
            try {
                t.assertTrue(target.getHealth()==100 && !target.hasEffect(MobEffects.WITHER),"tracked a dodging target");
                t.succeed();
            } finally { target.discard(); finish(p); }
        });
    }
    @GameTest(template="arena",batch="cleavetime_avenger",timeoutTicks=79)
    public static void switchClearsStrikeButDoesNotRefund(GameTestHelper t) {
        var at=bridge(t,224,1,37);
        var p=actor(t,at);
        var origin=p.position();
        var target=dummy(p,0,4);
        cast(p,Move.STEP,1,0);
        cast(p,Move.SWEEP,0,0);
        p.getInventory().selected=1;
        SpellNet.afterTick(p);
        p.getInventory().selected=0;
        SpellNet.afterTick(p);
        t.runAfterDelay(8,()->{
            t.assertTrue(target.getHealth()==100,"windup outlived slot change");
            cast(p,Move.STEP,1,0);
        });
        t.runAfterDelay(15,()->cast(p,Move.STEP,1,0));
        t.runAfterDelay(22,()->{
            SpellNet.handle(p,Action.SELECT_CHAIN);
            SpellNet.handle(p,Action.SELECT_AVENGER);
            cast(p,Move.STEP,-1,0);
            t.assertTrue(p.position().distanceTo(origin)>35,"swapping refunded a charge");
        });
        t.runAfterDelay(57,()->{
            try {
                cast(p,Move.STEP,-1,0);
                t.assertTrue(Math.abs(p.position().distanceTo(origin)-24)<.001,"first ember did not return");
                t.succeed();
            } finally { target.discard(); finish(p); }
        });
    }
    @GameTest(template="arena",batch="cleavetime_avenger_release")
    public static void infernoFansBehindAndRechecksCover(GameTestHelper t) {
        var at=bridge(t,61,1,15).south(6);
        var p=actor(t,at);
        var here=p.position();
        var front=dummy(p,0,6);
        var rear=dummy(p,0,-5);
        var left=dummy(p,-7,0);
        var right=dummy(p,6,0);
        var far=dummy(p,-13,0);
        var villager=EntityType.VILLAGER.create(t.getLevel());
        villager.setNoAi(true);
        villager.setNoGravity(true);
        villager.setPos(here.add(2,0,3));
        t.getLevel().addFreshEntity(villager);
        var replay=cast(p,Move.RELEASE,0,0);
        t.runAfterDelay(21,()->{
            t.assertTrue(rear.getHealth()==100 && left.getHealth()==100,"release still hit during deployment");
            cast(p,Move.SHORT,1,0);
            t.assertTrue(p.position().equals(here),"step interrupted the release");
        });
        t.runAfterDelay(EmberRelease.LOCK_ON+2,()->{
            t.assertTrue(rear.getHealth()==100 && left.getHealth()==100 && p.position().equals(here),"premature release");
            SpellNet.avenger(p,replay);
            place(t,at.south(3).above(),Blocks.GLASS);
            right.setPos(here.add(6,0,4));
        });
        t.runAfterDelay(EmberRelease.IMPACT-2,()->{
            t.assertTrue(rear.getHealth()==100 && left.getHealth()==100,"release landed before two seconds");
        });
        t.runAfterDelay(EmberRelease.IMPACT+4,()->{
            try {
                t.assertTrue(rear.getHealth()==84 && left.getHealth()==84 && rear.hasEffect(MobEffects.WITHER)
                        && left.getAttribute(Attributes.ARMOR).getModifier(CleaveTime.id("ember_fracture"))!=null,
                        "opposite sides did not receive one simultaneous curse");
                t.assertTrue(front.getHealth()==100 && right.getHealth()==100 && far.getHealth()==100
                        && !villager.hasEffect(MobEffects.WITHER) && villager.getHealth()==villager.getMaxHealth(),
                        "cover, dodge, outer range or civilian protection");
                t.assertTrue(p.position().equals(here),"release moved its owner");
                // The first ember refills on the contact tick. The visual tail must not lock a step.
                cast(p,Move.SHORT,-1,0);
                t.assertTrue(p.position().distanceTo(here)>2.5,"visual tail blocked the next step");
                t.succeed();
            } finally {
                front.discard(); rear.discard(); left.discard(); right.discard(); far.discard();
                villager.discard(); finish(p);
            }
        });
    }
    @GameTest(template="arena",batch="cleavetime_avenger_release")
    public static void infernoDoesNotRefundOrFireAfterSwitch(GameTestHelper t) {
        var p=actor(t,bridge(t,110,1,9));
        var here=p.position();
        var target=dummy(p,0,8);
        cast(p,Move.RELEASE,0,0);
        t.runAfterDelay(EmberRelease.LOCK_ON+1,()->{
            SpellNet.handle(p,Action.SELECT_CHAIN);
            SpellNet.handle(p,Action.SELECT_AVENGER);
            cast(p,Move.RELEASE,0,0);
        });
        t.runAfterDelay(EmberRelease.IMPACT-3,()->{
            cast(p,Move.SHORT,1,0);
            t.assertTrue(p.position().equals(here),"release did not spend all embers");
        });
        t.runAfterDelay(EmberRelease.IMPACT+4,()->{
            t.assertTrue(target.getHealth()==100 && p.position().equals(here),"retained release or refunded fuel");
            cast(p,Move.SHORT,1,0);
            var first=p.position();
            t.assertTrue(first.distanceTo(here)>3,"first ember not available after two seconds");
            t.runAfterDelay(8,()->{
                try {
                    cast(p,Move.SHORT,1,0);
                    t.assertTrue(target.getHealth()==100 && p.position().equals(first),"cancellation refunded a second ember");
                    t.succeed();
                } finally { target.discard(); finish(p); }
            });
        });
    }
    @GameTest(template="arena",batch="cleavetime_avenger_release_bound",timeoutTicks=72)
    public static void infernoOpensBothPrisonsForOnePlayer(GameTestHelper t) {
        var at=bridge(t,132,3,9);
        var caster=actor(t,at);
        var p=actor(t,at.south(5));
        var other=actor(t,at.south(5).east(3));
        var server=t.getLevel().getServer();
        boolean before=server.isPvpAllowed();
        server.setPvpAllowed(true);
        var origin=p.position();
        var target=dummy(p,-3,0);
        bind(caster);
        t.runAfterDelay(11,()->{
            t.assertTrue(SpellNet.chained(p),"chain failed before release");
            tenth(caster);
        });
        t.runAfterDelay(15,()->{
            t.assertTrue(HourField.stopped(p) && HourField.stopped(other),"court failed before release");
            var replay=cast(p,Move.RELEASE,0,0);
            SpellNet.avenger(p,replay);
            t.assertTrue(!HourField.stopped(p) && !SpellNet.chained(p) && HourField.stopped(other),
                    "release disabled the court or left the owner trapped");
            p.move(MoverType.SELF,new Vec3(.42,0,0));
        });
        t.runAfterDelay(36,()->{
            t.assertTrue(!HourField.stopped(p) && !SpellNet.chained(p) && HourField.stopped(other)
                    && target.getHealth()==100,"breakout must be immediate and the attack must wait");
        });
        t.runAfterDelay(15+EmberRelease.IMPACT+4,()->{
            try {
                t.assertTrue(!HourField.stopped(p) && !SpellNet.chained(p) && HourField.stopped(other)
                        && p.position().distanceTo(origin)>.25 && target.getHealth()==84 && target.hasEffect(MobEffects.WITHER),
                        "released attack aborted, rebound, or another player thawed");
                t.succeed();
            } finally { target.discard(); finish(p,other,caster); server.setPvpAllowed(before); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_sm10_duel",timeoutTicks=80)
    public static void frozenThrustInConfirmationTick(GameTestHelper t) {
        var at=bridge(t,48,4,10);
        var caster=actor(t,at);
        var attacker=actor(t,at.south(5));
        var target=dummy(attacker,0,3);
        var server=t.getLevel().getServer();
        boolean before=server.isPvpAllowed();
        SpellNet.handle(attacker,MindDial.hit(222,83).mode.select);
        SpellNet.handle(attacker,Action.GAE_BOLG_PRESS);
        var token=SpellNet.thrustId(attacker);
        t.assertTrue(token>0,"gaebolg not armed");
        t.runAfterDelay(12,()->{
            try {
                server.setPvpAllowed(true);
                t.assertTrue(SpellNet.thrustId(attacker)==token && target.getHealth()==100,"not armed before freeze");
                tenth(caster);
                t.assertTrue(HourField.stopped(attacker) && !HourField.stopped(caster),"missing tenth hour");
                SpellNet.confirmThrust(attacker,new dev.cleavetime.gaebolg.GaeBolgSignal.Confirm(token));
                t.assertTrue(target.getHealth()==100,"Frozen attacker confirmed Gae Bolg on the same tick, target HP="+target.getHealth());
                t.assertTrue(SpellNet.thrustId(attacker)==0,"frozen token still active");
                HourField.endCourt(caster);
                SpellNet.confirmThrust(attacker,new dev.cleavetime.gaebolg.GaeBolgSignal.Confirm(token));
                t.assertTrue(target.getHealth()==100,"interrupted spear replayed");
            } finally {
                target.discard();
                finish(attacker,caster);
                server.setPvpAllowed(before);
            }
            t.succeed();
        });
    }

    @GameTest(template="arena",batch="cleavetime_sm10_route")
    public static void phaseOneSlotsReachSurvivalControls(GameTestHelper t) {
        var p=actor(t,bridge(t,49,2,5));
        try {
            t.assertTrue(!p.isCreative() && !p.isSpectator() && p.mayBuild(),"wheel needs a survival connection");
            var seals=MindDial.Seal.values();
            t.assertTrue(seals.length==15,"expected ten original plus five new seals");
            t.assertTrue(MindDial.Seal.RHONGOMYNIAD.mode.select==SpellNet.Action.SELECT_RHONGOMYNIAD,
                    "the lance must have its own wheel action");
            var choices=new java.util.HashSet<SpellNet.Action>();
            for (var s:seals) {
                t.assertTrue(choices.add(s.mode.select),"duplicate action for "+s);
                for (int x=-6;x<=6;x++) for(int y=-6;y<=6;y++) {
                    var inside=MindDial.hit(s.x+x,s.y+y);
                    t.assertTrue(inside==s,"core of "+s+" stolen by "+inside);
                }
                if (s==MindDial.Seal.FOLD || s==MindDial.Seal.AUTO) continue;
                MindMenu.input(p,MindMenu.OPEN);
                SpellNet.handle(p,MindDial.hit(s.x,s.y).mode.select);
                MindMenu.input(p,MindMenu.CLOSE);
                t.assertTrue(SpellNet.state(p).mode()==s.mode,"wrong mode after selecting "+s);
                t.assertTrue(p.getMainHandItem().isEmpty(),"merely selecting "+s+" materialized an item");
            }
            for (var mode:new SpellNet.Mode[]{SpellNet.Mode.VAULT,SpellNet.Mode.CHAIN,SpellNet.Mode.VAULT_SKY}) {
                SpellNet.handle(p,mode.select);
                t.assertTrue(SpellNet.state(p).mode()==mode,"lost vault choice "+mode);
            }
            t.assertTrue(MindDial.hit(MindDial.X,MindDial.Y)==null,"lost wheel cancel");
        } finally {
            MindMenu.close(p);
            finish(p);
        }
        t.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_sm10_inputs")
    public static void frozenVaultStowAndFlowerControls(GameTestHelper t) {
        var at=bridge(t,49,4,10);
        var owner=actor(t,at);
        var gardener=actor(t,at.south(4));
        var collector=actor(t,at.south(3).east(2));
        var server=t.getLevel().getServer();
        boolean before=server.isPvpAllowed();
        try {
            server.setPvpAllowed(true);
            SpellNet.handle(gardener,Action.SELECT_FLOWER);
            t.assertTrue(SpellNet.flowerSelected(gardener),"garden not selected");
            var weapon=dev.cleavetime.vault.VaultTreasure.values()[29];
            var stack=new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(weapon.id()).orElseThrow());
            collector.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,stack);
            collector.setShiftKeyDown(true);
            var stow=new VaultDraw(VaultDraw.STOW,weapon.id());
            tenth(owner);
            t.assertTrue(HourField.stopped(collector) && HourField.stopped(gardener),"two frozen survival actors required");
            stow.handle(collector);
            t.assertTrue(collector.getMainHandItem()==stack && !SpellNet.flowerSelected(gardener),"bypassed freeze with a second input channel");
            HourField.endCourt(owner);
            t.assertTrue(SpellNet.flowerSelected(gardener),"garden must return on thaw");
            stow.handle(collector);
            t.assertTrue(collector.getMainHandItem().isEmpty() && collector.getInventory().countItem(stack.getItem())==1,"expected normal stow after thaw");
        } finally { finish(owner,gardener,collector); server.setPvpAllowed(before); }
        t.succeed();
    }
}
