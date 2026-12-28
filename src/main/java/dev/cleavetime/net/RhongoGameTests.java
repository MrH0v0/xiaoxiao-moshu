package dev.cleavetime.net;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.net.SpellNet.Action;
import dev.cleavetime.rhongo.LanceDebris;
import dev.cleavetime.rhongo.LanceMove;
import dev.cleavetime.rhongo.RhongoSignal;
import dev.cleavetime.rhongo.RhongoSignal.Phase;
import dev.cleavetime.rhongo.Rhongomyniad;
import dev.cleavetime.sword.SwordForm;
import dev.cleavetime.world.TerrainDestruction;
import dev.cleavetime.ward.WardGeometry;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class RhongoGameTests {
    private static final class Arena implements AutoCloseable {
        final ServerPlayer p;
        final BlockPos floor;
        final Vec3 feet;
        final List<Entity> cleanup = new ArrayList<>();
        final List<BlockPos> blocks = new ArrayList<>();
        Arena(GameTestHelper t) { this(t,80); }
        Arena(GameTestHelper t,int altitude) {
            p = MindMenuTests.equip(t);
            p.setGameMode(GameType.SURVIVAL);
            p.setNoGravity(true);
            floor = t.absolutePos(new BlockPos(3, altitude, 3));
            feet = Vec3.atBottomCenterOf(floor.above());
            p.moveTo(feet.x,feet.y,feet.z,0,0);
            send(Action.SELECT_RHONGOMYNIAD);
        }
        void send(Action a) { SpellNet.handle(p,a); }
        void ticks(int n) { for (int i=0;i<n;i++) SpellNet.afterTick(p); }
        RhongoSignal s() { return SpellNet.lance(p); }
        void draw() {
            send(Action.RHONGO_PRESS);
            ticks(Rhongomyniad.DRAW);
            send(Action.RHONGO_RELEASE);
        }
        LivingEntity dummy(double x,double z) {
            var level=p.serverLevel();
            var e=EntityType.IRON_GOLEM.create(level);
            e.setNoGravity(true);
            e.setNoAi(true);
            e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
            e.setHealth(500);
            e.setPos(feet.add(x,0,z));
            level.addFreshEntity(e);
            cleanup.add(e);
            return e;
        }
        void set(BlockPos pos, Block b) {
            p.serverLevel().setBlockAndUpdate(pos,b.defaultBlockState());
            blocks.add(pos);
        }
        void manifest() {
            if (!s().unsealed() || s().manifested()) return;
            set(floor,Blocks.STONE);
            send(Action.RHONGO_PRESS);
            ticks(Rhongomyniad.STAMP);
            send(Action.RHONGO_RELEASE);
            ticks(Rhongomyniad.MANIFEST-Rhongomyniad.STAMP);
        }
        void aim() {
            manifest();
            set(floor,Blocks.STONE);
            p.setXRot(90);
            send(Action.RHONGO_PRESS);
            ticks(Rhongomyniad.AIM);
        }
        // Synchronous fixtures advance spell ticks only. Refresh the dummy between independent swings.
        void hit(LivingEntity e,Action a) {
            e.invulnerableTime = 0;
            send(a);
            if (s().phase()==Phase.TAKE) ticks(Rhongomyniad.RETRIEVE);
            ticks(s().move().last()+10);
        }
        @Override public void close() {
            SpellNet.leave(p);
            p.discard();
            cleanup.forEach(Entity::discard);
            for (var pos : blocks) p.serverLevel().setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
        }
    }

    @GameTest(template="arena", batch="rhongo_select")
    public static void dialProjectionSlotAndRecovery(GameTestHelper t) {
        var seal=MindDial.Seal.RHONGOMYNIAD;
        t.assertTrue(MindDial.hit(218,26)==seal && MindDial.hit(205,13)==seal && MindDial.hit(203,26)!=seal
                && seal.mode.select==Action.SELECT_RHONGOMYNIAD,"lance dial region");
        for (var other:MindDial.Seal.values()) t.assertTrue(MindDial.hit(other.x,other.y)==other,"lost "+other);
        try (var a=new Arena(t)) {
            var p=a.p;
            a.send(Action.RHONGO_STRIKE);
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.DRAW-1);
            t.assertTrue(a.s().phase()==Phase.PROJECT && a.s().sequence()==0 && Rhongomyniad.DRAW==18
                    && p.getInventory().countItem(CleaveTime.RHONGOMYNIAD.get())==0,"projection must finish before the item appears");
            p.getInventory().selected=1;
            a.ticks(1);
            t.assertTrue(p.getInventory().countItem(CleaveTime.RHONGOMYNIAD.get())==0,"created item in another slot");
            a.draw();
            t.assertTrue(SpellNet.relic(p.getMainHandItem())==SpellNet.Mode.RHONGOMYNIAD && !SpellNet.canCast(p),"no projection");
            a.send(Action.RHONGO_PRESS);
            a.ticks(3);
            p.getInventory().selected=0;
            a.ticks(1);
            t.assertTrue(a.s().phase()==Phase.IDLE && p.getInventory().countItem(CleaveTime.RHONGOMYNIAD.get())==1,"slot lost the lance");
            p.getInventory().setItem(0,new ItemStack(CleaveTime.EXCALIBUR.get()));
            a.send(Action.RHONGO_STRIKE);
            a.send(Action.RHONGO_PRESS);
            t.assertTrue(a.s().sequence()==0 && a.s().phase()==Phase.IDLE,"sword accepted lance controls");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_feedback")
    public static void contactFollowsBodyAndWallButNotAir(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var target=a.dummy(0,3);
            a.hit(target,Action.RHONGO_STRIKE);
            var signal=a.s();
            var hit=signal.contact();
            t.assertTrue(hit!=null && !hit.blocked() && hit.beat()==0 && hit.tick()==signal.stamp()
                    && Math.abs(hit.at().z-a.feet.z-2.18)<.02,"impact was not at the target's near face");
            var buf=new FriendlyByteBuf(Unpooled.buffer());
            try {
                RhongoSignal.CODEC.encode(buf,signal);
                t.assertTrue(RhongoSignal.CODEC.decode(buf).equals(signal) && !buf.isReadable(),"contact lost in transit");
            } finally { buf.release(); }
            target.setPos(a.feet.add(5,0,3));
            a.hit(target,Action.RHONGO_STRIKE);
            t.assertTrue(a.s().contact()==null && a.s().rings()==1,"air inherited a hit spark");
            a.set(a.floor.offset(0,2,1),Blocks.STONE);
            a.hit(target,Action.RHONGO_STRIKE);
            var wall=a.s().contact();
            t.assertTrue(wall!=null && wall.blocked() && Math.abs(wall.at().z-a.feet.z-.5)<.001
                    && a.s().rings()==1,"blocked stroke flashed behind cover");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_rhythm")
    public static void reachThresholdsAndBeatCounts(GameTestHelper t) {
        t.assertTrue(LanceMove.choose(3,1,1,false,false)==LanceMove.HEAVY
                && LanceMove.choose(4,1,1,false,false)==LanceMove.LEFT
                && LanceMove.choose(6,2,0,true,false)==LanceMove.HEAVY
                && LanceMove.choose(7,2,0,true,false)==LanceMove.CHASE
                && LanceMove.choose(7,1,-1,true,false)==LanceMove.RIGHT
                && LanceMove.choose(13,3,1,true,false)==LanceMove.EXTRA,"direction priority or stage gates");
        t.assertTrue(LanceMove.HEAVY.count()==1 && LanceMove.LEFT.count()==2 && LanceMove.CHASE.count()==3
                && LanceMove.EXTRA.count()==5 && LanceMove.EXTRA.last()==31 && LanceMove.EXTRA.reach(4)==7,"beat table");
        try (var a=new Arena(t)) {
            a.draw();
            var front=a.dummy(0,3);
            for(int i=0;i<4;i++) a.hit(front,Action.RHONGO_STRIKE);
            var flank=a.dummy(1.55,.6);
            float before=front.getHealth();
            a.hit(front,Action.RHONGO_LEFT);
            t.assertTrue(a.s().rings()==5 && front.getHealth()<before && flank.getHealth()<500,"two contacts must grant one ring");
            a.hit(front,Action.RHONGO_STRIKE);
            a.hit(front,Action.RHONGO_STRIKE);
            front.setPos(a.feet.add(0,0,6.3));
            front.invulnerableTime=0;
            before=front.getHealth();
            a.send(Action.RHONGO_FORWARD);
            a.ticks(5);
            t.assertTrue(front.getHealth()==before && a.s().move()==LanceMove.CHASE,"short beats reached a distant body");
            a.ticks(1);
            t.assertTrue(a.s().rings()==8 && front.getHealth()<before,"six-block beat missed");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_continuous", timeoutTicks=300)
    public static void thirteenRealHitsOneEnemyAndManualExtra(GameTestHelper t) {
        var a=new Arena(t);
        a.draw();
        var enemy=a.dummy(0,2.5);
        for(int i=0;i<13;i++) {
            int n=i;
            // Let the tenth attack's follow-up window expire naturally before the final three.
            int at = 2 + i*18 + (i>=10 ? 14 : 0);
            t.runAfterDelay(at,()->{
                a.send(n==11 ? Action.RHONGO_RIGHT : n==12 ? Action.RHONGO_FORWARD : Action.RHONGO_STRIKE);
                a.send(Action.RHONGO_STRIKE);
                t.assertTrue(a.s().sequence()==n+1,"duplicate press at "+n);
            });
            t.runAfterDelay(at+8,()->t.assertTrue(a.s().rings()==n+1,"actual hit "+(n+1)+" got "+a.s().rings()));
        }
        t.runAfterDelay(250,()->{
            t.assertTrue(a.s().combo()==3 && a.s().phase()==Phase.IDLE && a.s().rings()==13,"automatic release or failed combo");
            enemy.setPos(a.feet.add(0,0,6.75));
            a.send(Action.RHONGO_LEFT);
            t.assertTrue(a.s().move()==LanceMove.EXTRA,"manual fourth attack missing");
        });
        t.runAfterDelay(278,()->t.assertTrue(a.s().move()==LanceMove.EXTRA && a.s().unsealed(),"extra ended before the fifth beat"));
        t.runAfterDelay(286,()->{
            try {
                t.assertTrue(a.s().move()==LanceMove.REST && a.s().combo()==0 && a.s().rings()==13
                        && enemy.getHealth()==500-5*9-6*12-8-8-14,"incorrect per-swing damage or extra spent seals: "+enemy.getHealth());
                t.succeed();
            } finally { a.close(); }
        });
    }

    @GameTest(template="arena", batch="rhongo_separate")
    public static void projectionCannotRollIntoManifestOrFire(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.set(a.floor,Blocks.STONE);
            a.p.setXRot(90);
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.DRAW+Rhongomyniad.AIM);
            t.assertTrue(a.s().phase()==Phase.IDLE && !a.s().manifested() && a.s().base()==null
                    && a.p.getInventory().countItem(CleaveTime.RHONGOMYNIAD.get())==1,"long draw chained into lock");
            a.send(Action.RHONGO_RELEASE);
            a.p.setXRot(0);
            var e=a.dummy(0,2);
            for(int i=0;i<13;i++) a.hit(e,Action.RHONGO_STRIKE);
            t.assertTrue(a.s().unsealed() && !a.s().manifested() && !a.s().noble(),"13th hit skipped the planting");
            a.p.getInventory().selected=1;
            a.ticks(1);
            a.send(Action.RHONGO_PRESS);
            t.assertTrue(a.s().phase()==Phase.PROJECT && !a.s().manifested(),"empty slot invoked the true lance");
            a.ticks(Rhongomyniad.DRAW+Rhongomyniad.MANIFEST);
            a.send(Action.RHONGO_RELEASE);
            t.assertTrue(a.s().phase()==Phase.IDLE && a.s().unsealed() && !a.s().manifested()
                    && a.s().readyAt()==a.s().stamp(),"projection consumed or transformed the passive");
            a.p.setXRot(90);
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.MANIFEST+Rhongomyniad.AIM);
            a.send(Action.RHONGO_RELEASE);
            t.assertTrue(a.s().phase()==Phase.IDLE && a.s().manifested() && !a.s().noble()
                    && a.s().base()==null && a.s().rings()==13,"holding through the reveal auto-fired");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_interrupt")
    public static void plantingCanBeInterruptedWithoutLosingTheThirteen(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var e=a.dummy(0,2);
            for(int i=0;i<13;i++) a.hit(e,Action.RHONGO_STRIKE);
            a.send(Action.RHONGO_PRESS);
            t.assertTrue(a.s().phase()==Phase.IDLE && a.s().unsealed(),"planted in midair");
            a.set(a.floor,Blocks.STONE);
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.STAMP-1);
            a.send(Action.RHONGO_RELEASE);
            t.assertTrue(a.s().phase()==Phase.IDLE && !a.s().manifested(),"early release kept planting");
            for(int reason=0;reason<4;reason++) {
                a.send(Action.RHONGO_PRESS);
                a.ticks(Rhongomyniad.STAMP);
                a.send(Action.RHONGO_RELEASE);
                t.assertTrue(a.s().phase()==Phase.MANIFEST && !a.s().manifested() && a.s().base()==null,"premature commit");
                int seq=a.s().sequence();
                a.send(Action.RHONGO_STRIKE);
                a.send(Action.RHONGO_PRESS);
                a.ticks(Rhongomyniad.REVEAL-Rhongomyniad.STAMP-1);
                t.assertTrue(a.s().sequence()==seq && a.s().phase()==Phase.MANIFEST,"attack displaced planted grip");
                if (reason==0) a.p.setHealth(a.p.getHealth()-1);
                if (reason==1) a.p.getInventory().selected=1;
                if (reason==2) a.set(a.floor,Blocks.AIR);
                if (reason==3) a.p.setPos(a.feet.add(1,0,0));
                a.ticks(Rhongomyniad.MANIFEST);
                a.p.getInventory().selected=0;
                a.p.setPos(a.feet);
                a.set(a.floor,Blocks.STONE);
                a.ticks(1);
                t.assertTrue(a.s().phase()==Phase.IDLE && a.s().rings()==13 && !a.s().manifested()
                        && a.s().spent()==0 && a.s().readyAt()==a.s().stamp(),"interruption leaked "+reason);
            }
            a.manifest();
            t.assertTrue(a.s().manifested(),"could not retry after interruption");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_manifest")
    public static void manifestIsAStoredWeaponNotAnImpact(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var e=a.dummy(0,2);
            for(int i=0;i<13;i++) a.hit(e,Action.RHONGO_STRIKE);
            var staff=a.p.getMainHandItem();
            a.set(a.floor,Blocks.STONE);
            a.p.setXRot(-75);
            float hp=e.getHealth();
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.STAMP);
            a.send(Action.RHONGO_RELEASE);
            a.ticks(Rhongomyniad.MANIFEST-Rhongomyniad.STAMP-1);
            t.assertTrue(a.s().phase()==Phase.MANIFEST && a.s().unsealed() && !a.s().manifested()
                    && a.s().base()==null && e.getHealth()==hp,"manifest required a target or fired early");
            a.ticks(1);
            t.assertTrue(a.s().manifested() && a.s().phase()==Phase.IDLE && a.p.getMainHandItem()==staff
                    && a.p.getInventory().countItem(CleaveTime.RHONGOMYNIAD.get())==1,"not the same lance");
            var buffer=new FriendlyByteBuf(Unpooled.buffer());
            try {
                RhongoSignal.CODEC.encode(buffer,a.s());
                var seen=RhongoSignal.CODEC.decode(buffer);
                t.assertTrue(seen.equals(a.s()) && seen.manifested() && buffer.readableBytes()==0,"observer lost true form");
            } finally { buffer.release(); }
            a.p.setXRot(0);
            for(int n=0;n<3;n++) a.hit(e,Action.RHONGO_STRIKE);
            a.send(Action.RHONGO_RIGHT);
            t.assertTrue(a.s().move()==LanceMove.EXTRA && a.s().manifested(),"extra no longer manual");
            a.ticks(LanceMove.EXTRA.last()+LanceMove.EXTRA.recovery());
            a.p.getInventory().selected=1;
            a.ticks(80);
            a.p.getInventory().selected=0;
            a.ticks(1);
            t.assertTrue(a.s().manifested() && a.s().rings()==13 && a.s().phase()==Phase.IDLE,
                    "five cuts or slot change spent true form");
            a.send(Action.RHONGO_PRESS);
            t.assertTrue(a.s().phase()==Phase.REPLANT,"the held form must be set down before aiming");
            a.ticks(Rhongomyniad.REPLANT+Rhongomyniad.AIM);
            t.assertTrue(a.s().phase()==Phase.IDLE && a.s().manifested() && a.s().planted(),"bad lock removed true form");
            a.aim();
            t.assertTrue(a.s().phase()==Phase.LOCK && a.s().manifested(),"did not go directly into aim");
            a.send(Action.RHONGO_RELEASE);
            t.assertTrue(a.s().noble() && !a.s().manifested() && a.s().spent()==13 && a.s().rings()==0,
                    "release alone must spend the true form");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_socket")
    public static void plantedLanceKeepsOneWorldSocketAcrossViewAndRelease(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var e=a.dummy(0,2);
            for(int i=0;i<13;i++) a.hit(e,Action.RHONGO_STRIKE);
            a.set(a.floor,Blocks.STONE);
            a.set(a.floor.south(),Blocks.STONE);
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.STAMP);
            var socket=a.s().socket();
            t.assertTrue(socket!=null && socket.z>a.feet.z+.75 && socket.y==a.feet.y,"wrong initial socket");
            a.send(Action.RHONGO_RELEASE);
            a.p.setYRot(154); a.p.setXRot(-66);
            a.ticks(Rhongomyniad.MANIFEST-Rhongomyniad.STAMP);
            a.p.setPos(a.feet.add(4,0,-4));
            a.ticks(29);
            t.assertTrue(a.s().planted() && socket.equals(a.s().socket()),"carried the lance after planting");
            a.set(a.floor.south(),Blocks.AIR);
            a.ticks(1);
            t.assertTrue(!a.s().planted() && !a.s().manifested() && a.s().unsealed(),"unsupported lance or lost seals");
            a.p.setPos(a.feet); a.p.setYRot(0);
            a.set(a.floor.south(),Blocks.STONE);
            a.manifest(); a.aim();
            t.assertTrue(a.s().phase()==Phase.LOCK && socket.equals(a.s().socket()),"aim drove a second spike");
            a.send(Action.RHONGO_RELEASE);
            a.p.setPos(a.feet.add(-2,0,3)); a.p.setYRot(-94); a.p.setXRot(28);
            a.ticks(Rhongomyniad.DESCENT-1);
            var s=a.s();
            t.assertTrue(s.noble() && s.planted() && socket.equals(s.socket()) && s.openSky(),"fall lost its origin");
            var packet=new FriendlyByteBuf(Unpooled.buffer());
            try {
                RhongoSignal.CODEC.encode(packet,s);
                var other=RhongoSignal.CODEC.decode(packet);
                t.assertTrue(s.equals(other) && other.planted() && other.skyLimit()>=400
                        && packet.readableBytes()==0,"late observer sees a different position");
            } finally { packet.release(); }
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_retrieve")
    public static void oneLanceFromSocketThroughStrikeAndBack(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var enemy=a.dummy(0,2.54);
            for(int n=0;n<13;n++) a.hit(enemy,Action.RHONGO_STRIKE);
            a.set(a.floor.south(),Blocks.STONE);
            a.manifest();
            var original=a.s();
            var grip=original.socket();
            var relic=a.p.getMainHandItem();
            float hp=enemy.getHealth();
            enemy.invulnerableTime=0;
            a.p.setPos(a.feet.add(-2,0,0));
            a.send(Action.RHONGO_STRIKE);
            a.ticks(4);
            t.assertTrue(a.s().planted() && a.s().phase()==Phase.IDLE && a.s().sequence()==original.sequence(),"remote pickup");
            a.p.setPos(a.feet);
            a.p.setYRot(180);
            a.send(Action.RHONGO_STRIKE);
            t.assertTrue(a.s().phase()==Phase.IDLE,"picked it up behind the back");
            a.p.setYRot(0);
            a.send(Action.RHONGO_STRIKE);
            var start=a.s();
            t.assertTrue(start.phase()==Phase.TAKE && start.onGround(start.started()+Rhongomyniad.CATCH-.01)
                    && !start.onGround(start.started()+Rhongomyniad.CATCH),"remote handover threshold");
            for (int n=0;n<Rhongomyniad.RETRIEVE;n++) {
                var s=a.s();
                t.assertTrue(s.phase()==Phase.TAKE && s.sequence()==original.sequence() && s.move()==LanceMove.REST
                        && s.planted()==(n<Rhongomyniad.CATCH) && s.manifested() && s.socket().equals(grip)
                        && enemy.getHealth()==hp,"strike or duplicate before pickup "+n);
                if (n==3) a.send(Action.RHONGO_LEFT);
                a.ticks(1);
            }
            var gripOnly=a.s();
            t.assertTrue(gripOnly.socket()==null && !gripOnly.planted() && gripOnly.move()==LanceMove.THRUST
                    && gripOnly.sequence()==original.sequence()+1 && a.p.getMainHandItem()==relic,"lost first queued attack");
            a.ticks(2);
            t.assertTrue(enemy.getHealth()==hp,"hit before spear is extended");
            a.ticks(1);
            t.assertTrue(enemy.getHealth()==hp-9 && a.s().unsealed() && a.s().manifested(),"missing single recovered hit");
            a.ticks(12);
            a.p.setXRot(90);
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.STAMP-1);
            t.assertTrue(a.s().phase()==Phase.REPLANT && !a.s().planted() && a.s().base()==null,"aimed before new contact");
            a.ticks(1);
            t.assertTrue(a.s().planted() && grip.equals(a.s().socket()),"new grip did not plant");
            a.ticks(Rhongomyniad.REPLANT-Rhongomyniad.STAMP+Rhongomyniad.AIM);
            t.assertTrue(a.s().phase()==Phase.LOCK && a.s().manifested() && a.s().planted(),"one hold must replant and aim");
            a.send(Action.RHONGO_RELEASE);
            t.assertTrue(a.s().noble() && a.s().planted() && a.s().spent()==13 && a.s().rings()==0,"release removed the socket too soon");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_grip_cancel")
    public static void interruptionRespectsTheGripTransfer(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var dummy=a.dummy(0,2);
            for (int i=0;i<13;i++) a.hit(dummy,Action.RHONGO_STRIKE);
            a.set(a.floor.south(),Blocks.STONE);
            a.manifest();
            int seq=a.s().sequence();
            for (int stop:new int[]{Rhongomyniad.CATCH-1,Rhongomyniad.CATCH+1}) {
                a.send(Action.RHONGO_STRIKE);
                a.ticks(stop);
                a.p.hurtTime=10;
                a.ticks(1);
                a.p.hurtTime=0;
                a.ticks(26);
                t.assertTrue(a.s().manifested() && a.s().unsealed() && a.s().sequence()==seq
                        && a.s().phase()==Phase.IDLE && a.s().planted()==(stop<Rhongomyniad.CATCH),"cancel at "+stop);
            }
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.STAMP-1);
            a.send(Action.RHONGO_RELEASE);
            t.assertTrue(!a.s().planted() && a.s().manifested() && a.s().unsealed(),"cancelled replant lost the weapon");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_commit")
    public static void hurtPreservesFullLockReleaseSpendsOnce(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var front=a.dummy(0,2);
            for(int i=0;i<13;i++) a.hit(front,Action.RHONGO_STRIKE);
            a.aim();
            t.assertTrue(a.s().rings()==13 && a.s().phase()==Phase.LOCK,"full lock");
            a.p.hurtTime=10;
            a.ticks(1);
            t.assertTrue(a.s().rings()==13 && a.s().phase()==Phase.IDLE && a.s().base()==null,"hurt spent the cast");
            a.p.hurtTime=0;
            a.ticks(10);
            a.aim();
            a.ticks(20);
            var left=a.dummy(2,0);
            var right=a.dummy(-2,0);
            front.invulnerableTime=0;
            float hp=front.getHealth();
            a.send(Action.RHONGO_RELEASE);
            a.send(Action.RHONGO_RELEASE);
            var wave=a.s();
            t.assertTrue(wave.rings()==0 && wave.spent()==13 && wave.readyAt()-wave.stamp()==Rhongomyniad.DESCENT+24
                    && wave.phase()==Phase.FALL && wave.flight()==220,"true name needs the full 11 second fall");
            var b=new FriendlyByteBuf(Unpooled.buffer());
            try {
                RhongoSignal.CODEC.encode(b,wave);
                t.assertTrue(RhongoSignal.CODEC.decode(b).equals(wave) && !b.isReadable(),"late observer lost tower state");
            } finally { b.release(); }
            a.ticks(Rhongomyniad.DESCENT-1);
            t.assertTrue(front.getHealth()==hp,"impact before warning expired");
            a.ticks(1);
            t.assertTrue(!front.isAlive() && !left.isAlive() && !right.isAlive()
                    && a.s().phase()==Phase.FLASH && a.s().rings()==0,"group damage or ring refund");
            var late=a.dummy(0,2);
            a.ticks(23);
            a.send(Action.RHONGO_PRESS);
            t.assertTrue(a.s().readyAt()-a.s().stamp()==1 && a.s().phase()==Phase.FLASH,
                    "cooldown bypass before the last tick");
            a.ticks(Rhongomyniad.AFTERGLOW-24);
            t.assertTrue(a.s().noble() && a.s().phase()==Phase.FLASH && late.getHealth()==500,"lost afterglow or repeated damage");
            a.ticks(1);
            t.assertTrue(a.s().phase()==Phase.IDLE && late.getHealth()==500,"afterglow replayed damage");
            a.p.setXRot(0);
            a.hit(late,Action.RHONGO_STRIKE);
            t.assertTrue(a.s().rings()==1,"first hit of next cycle");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_noble")
    public static void unsealedThroughFiveCutsUntilTrueName(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var e=a.dummy(0,2.5);
            for(int n=0;n<10;n++) a.hit(e,Action.RHONGO_STRIKE);
            a.ticks(15);
            for(int n=0;n<3;n++) a.hit(e,Action.RHONGO_STRIKE);
            t.assertTrue(a.s().unsealed() && a.s().combo()==3 && !a.s().noble(),"ordinary attack did not open seal thirteen");
            e.setPos(a.feet.add(0,0,6.65));
            e.invulnerableTime=0;
            float hp=e.getHealth();
            a.send(Action.RHONGO_FORWARD);
            int time=0;
            for(int beat:new int[]{4,10,15,21,31}) {
                a.ticks(beat-time-1);
                t.assertTrue(a.s().move()==LanceMove.EXTRA && a.s().unsealed() && e.getHealth()==hp,"early reach "+beat);
                a.ticks(1);
                time=beat;
            }
            a.ticks(LanceMove.EXTRA.recovery()+70);
            t.assertTrue(a.s().unsealed() && a.s().combo()==0 && e.getHealth()==hp-14,"five cuts consumed gold form");
            a.p.getInventory().selected=1;
            a.ticks(2);
            a.p.getInventory().selected=0;
            a.ticks(1);
            a.aim();
            t.assertTrue(a.s().unsealed() && a.s().phase()==Phase.LOCK,"re-equip lost full form");
            a.p.hurtTime=10;
            a.ticks(1);
            a.p.hurtTime=0;
            a.ticks(10);
            t.assertTrue(a.s().unsealed() && a.s().phase()==Phase.IDLE,"cancel reverted gold form");
            a.aim();
            a.send(Action.RHONGO_RELEASE);
            var target=a.dummy(1.1,0);
            a.ticks(Rhongomyniad.DESCENT-1);
            t.assertTrue(a.s().noble() && !a.s().unsealed() && target.getHealth()==500,"invalid true name windup");
            a.ticks(1);
            t.assertTrue(a.s().noble() && a.s().phase()==Phase.FLASH && !target.isAlive(),"missing true name impact");
            a.ticks(Rhongomyniad.AFTERGLOW);
            t.assertTrue(!a.s().noble() && !a.s().unsealed() && !target.isAlive(),"release failed to settle");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_five")
    public static void crossingCutsOncePerTargetStopAtFirstWall(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var e=a.dummy(0,2.5);
            for(int n=0;n<10;n++) a.hit(e,Action.RHONGO_STRIKE);
            a.ticks(15);
            for(int n=0;n<3;n++) a.hit(e,Action.RHONGO_STRIKE);
            var left=a.dummy(1.91,2.30);
            var right=a.dummy(-1.91,2.30);
            float hp=e.getHealth();
            e.invulnerableTime=0;
            a.send(Action.RHONGO_STRIKE);
            a.ticks(4);
            t.assertTrue(left.getHealth()==486 && right.getHealth()==500 && e.getHealth()==hp,"first edge");
            a.ticks(6);
            t.assertTrue(right.getHealth()==486 && e.getHealth()==hp,"second edge");
            a.ticks(5);
            t.assertTrue(e.getHealth()==hp-14,"inside cut missed");
            e.invulnerableTime=0;
            a.ticks(16+LanceMove.EXTRA.recovery());
            t.assertTrue(a.s().unsealed() && e.getHealth()==hp-14 && left.getHealth()==486
                    && right.getHealth()==486,"one target damaged twice by five cuts");
            for(int n=0;n<3;n++) a.hit(e,Action.RHONGO_STRIKE);
            a.set(a.floor.offset(1,2,1),Blocks.STONE);
            a.send(Action.RHONGO_STRIKE);
            t.assertTrue(a.s().move()==LanceMove.EXTRA,"second input did not open five cuts");
            right.invulnerableTime=0;
            a.ticks(4);
            t.assertTrue(a.s().contact()!=null && a.s().contact().blocked() && a.s().move()==LanceMove.REST,
                    "first wall failed to end the extra");
            a.ticks(27);
            t.assertTrue(right.getHealth()==486 && a.s().unsealed(),"post-block cut or lost gold form");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_terrain")
    public static void lanceDebrisFindsActualStoneAndStopsAtWater(GameTestHelper t) {
        try (var a=new Arena(t)) {
            var world=a.p.serverLevel();
            a.set(a.floor,Blocks.STONE);
            var here=a.feet;
            int[] seen=new int[2];
            LanceDebris.Sink outward=(mat,x,y,z,dx,dy,dz,dust)->{
                t.assertTrue(mat.is(Blocks.STONE) && y>here.y && y<here.y+.1,"wrong surface or chip");
                t.assertTrue((x-here.x)*dx+(z-here.z)*dz>0 && dy>0,"wake travels out and up");
                seen[dust?1:0]++;
            };
            int n=LanceDebris.spray(world,here,here,2,.29,1,false,null,7,outward);
            t.assertTrue(n==7 && seen[0]+seen[1]==7 && seen[1]>0,"failed to share the budget with dust");
            LanceDebris.Sink fail=(mat,x,y,z,dx,dy,dz,dust)->t.fail("wet, distant or exhausted spray");
            LanceDebris.spray(world,here.add(33,0,0),here,2,.29,1,false,null,7,fail);
            LanceDebris.spray(world,here,here,2,.29,1,false,null,0,fail);
            a.set(a.floor.above(),Blocks.WATER);
            LanceDebris.spray(world,here,here,2,.29,1,false,null,7,fail);
            a.set(a.floor.above(),Blocks.AIR);
            a.set(a.floor,Blocks.STONE_SLAB);
            n=LanceDebris.spray(world,here,here,4,.29,1,true,null,16,(mat,x,y,z,dx,dy,dz,dust)->{
                t.assertTrue(mat.is(Blocks.STONE_SLAB) && Math.abs(y-here.y+.417)<.001,"floating above a slab");
                t.assertTrue(!dust && (x-here.x)*dx+(z-here.z)*dz<0,"draw-in went outwards");
            });
            t.assertTrue(n==5,"missing inward chips");
            a.set(a.floor,Blocks.STONE_STAIRS);
            n=LanceDebris.spray(world,here,here,2,.29,.57,false,new Vec3(0,0,-1),8,(mat,x,y,z,dx,dy,dz,dust)->{
                double top=here.y-(z<here.z?0:.5);
                t.assertTrue(y>top && y<top+.1 && dz<0,"wrong stair tread or wrong rear foot direction");
            });
            t.assertTrue(n==8 && world.getBlockState(a.floor).is(Blocks.STONE_STAIRS),"a step changed terrain");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_terrain")
    public static void caveCoverRetargetAndEvade(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            a.set(a.floor.above(4),Blocks.STONE);
            a.aim();
            t.assertTrue(a.s().phase()==Phase.IDLE && a.s().base()==null,"three-block cavity accepted");
            a.set(a.floor.above(4),Blocks.AIR);
            a.set(a.floor.above(5),Blocks.STONE);
            a.aim();
            t.assertTrue(a.s().height()==4 && a.floor.equals(a.s().base()),"tower crossed cave ceiling");
            a.p.setXRot(0);
            a.p.setYRot(90);
            a.send(Action.RHONGO_RELEASE);
            t.assertTrue(a.s().readyAt()-a.s().stamp()==140 && a.floor.equals(a.s().base()),"retargeted after lock");
            var open=a.dummy(0,2);
            var roof=a.dummy(2,0);
            var walled=a.dummy(-2,0);
            var evade=a.dummy(0,-2);
            a.set(a.floor.offset(2,4,0),Blocks.STONE);
            a.set(a.floor.offset(-1,3,0),Blocks.STONE);
            a.set(a.floor.offset(-1,2,0),Blocks.STONE);
            evade.setPos(a.feet.add(0,0,-3.2));
            a.ticks(Rhongomyniad.BEAM);
            t.assertTrue(!open.isAlive() && roof.getHealth()==500 && walled.getHealth()==500
                    && evade.getHealth()==500 && a.p.serverLevel().getBlockState(a.floor.above(5)).is(Blocks.STONE),
                    "incorrect cover or moved centre: "+open.getHealth()+" "+roof.getHealth()+" "+walled.getHealth());
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_mount")
    public static void mountedTravelAndFirstContactOnly(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var level=a.p.serverLevel();
            var horse=EntityType.HORSE.create(level);
            horse.setNoAi(true);
            horse.setPos(a.feet);
            level.addFreshEntity(horse);
            a.cleanup.add(horse);
            a.p.startRiding(horse);
            float hp=horse.getHealth();
            var first=a.dummy(0,8);
            var behind=a.dummy(0,9);
            for (int i=0;i<=6;i++) {
                if (i==4) {
                    t.assertTrue(a.s().couched(),"three blocks of actual mounted travel");
                    a.send(Action.RHONGO_STRIKE);
                    t.assertTrue(a.s().move()==LanceMove.CHARGE,"missing mounted thrust");
                }
                horse.setPos(a.feet.add(0,0,i));
                a.p.setPos(a.feet.add(0,1.35,i));
                a.ticks(1);
            }
            t.assertTrue(a.s().rings()==1 && first.getHealth()==486 && behind.getHealth()==500
                    && horse.getHealth()==hp,"repeated or self hit during charge");
            a.p.stopRiding();
            a.ticks(1);
            t.assertTrue(a.s().combo()==0 && a.s().rings()==1,"dismount state");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_safety")
    public static void whiffWallTimeoutAndLostSupport(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var front=a.dummy(0,3);
            a.hit(front,Action.RHONGO_STRIKE);
            a.set(a.floor.offset(0,2,1),Blocks.STONE);
            a.hit(front,Action.RHONGO_STRIKE);
            t.assertTrue(a.s().combo()==0 && a.s().rings()==1 && front.getHealth()==491,"wall penetration");
            a.aim();
            a.ticks(41);
            t.assertTrue(a.s().phase()==Phase.IDLE && a.s().rings()==1,"auto-fired on timeout");
            a.ticks(10);
            a.aim();
            a.send(Action.RHONGO_RELEASE);
            a.set(a.floor,Blocks.AIR);
            a.ticks(Rhongomyniad.BEAM);
            t.assertTrue(a.s().phase()==Phase.IDLE && a.s().rings()==0 && front.getHealth()==491,"impact after support disappeared");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_boundary")
    public static void buildCeilingAndUnloadedEdge(GameTestHelper t) {
        try (var a = new Arena(t)) {
            a.draw();
            var level=a.p.serverLevel();
            int max=level.getMaxBuildHeight();
            var pos=new BlockPos(1_100_008,max-5,1_100_008);
            // Load only the isolated fixture chunk. The westward ray must not ticket a second one.
            level.getChunk(pos);
            a.set(pos,Blocks.STONE);
            a.p.setPos(Vec3.atBottomCenterOf(pos.above()));
            a.p.setXRot(90);
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.AIM);
            t.assertTrue(a.s().phase()==Phase.LOCK && a.s().height()==4 && a.s().base().equals(pos),"build ceiling not respected");
            a.send(Action.CANCEL);
            a.ticks(10);
            a.set(pos.above(),Blocks.STONE);
            a.p.setPos(Vec3.atBottomCenterOf(pos.above(2)));
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.AIM);
            t.assertTrue(a.s().phase()==Phase.IDLE && a.s().base()==null,"tower accepted only three blocks below ceiling");
            int x=(pos.getX()>>4)-2,z=pos.getZ()>>4;
            t.assertTrue(level.getChunkSource().getChunkNow(x,z)==null,"fixture includes remote chunk");
            a.p.setXRot(0);
            a.p.setYRot(90);
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.AIM);
            t.assertTrue(a.s().phase()==Phase.IDLE && a.s().base()==null
                    && level.getChunkSource().getChunkNow(x,z)==null,"ray loaded a chunk or reused stale point");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_interrupt")
    public static void secondLanceBreaksPhraseAndNewInjuryCancels(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var dummy=a.dummy(0,2);
            a.hit(dummy,Action.RHONGO_STRIKE);
            a.p.getInventory().setItem(1,new ItemStack(CleaveTime.RHONGOMYNIAD.get()));
            a.p.getInventory().selected=1;
            a.ticks(1);
            t.assertTrue(a.s().rings()==1 && a.s().combo()==0,"stack transfer carried a combo or lost a seal");
            a.p.setYRot(180);
            a.send(Action.RHONGO_STRIKE);
            a.ticks(13);
            t.assertTrue(a.s().rings()==1 && a.s().combo()==0,"miss charged a seal");
            a.p.hurtTime=10;
            a.aim();
            a.p.setHealth(a.p.getHealth()-1);
            a.send(Action.RHONGO_RELEASE);
            t.assertTrue(a.s().base()==null && a.s().phase()==Phase.IDLE && a.s().rings()==1
                    && a.s().readyAt()==a.s().stamp(),"second injury during old hurt animation spent the shot");
            a.ticks(10);
            a.aim();
            a.send(Action.RHONGO_RELEASE);
            SpellNet.leave(a.p);
            a.ticks(Rhongomyniad.BEAM+1);
            t.assertTrue(a.s().phase()==Phase.IDLE && dummy.getHealth()==491,"disconnected owner dealt delayed damage");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_voice")
    public static void ownerHearsAnchorOnlyAfterStableContact(GameTestHelper t) {
        try (var a=new Arena(t)) {
            var original=a.p.connection;
            var wire=new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
            var channel=new io.netty.channel.embedded.EmbeddedChannel(wire);
            var calls=new ArrayList<net.minecraft.network.protocol.game.ClientboundSoundEntityPacket>();
            var plantingGains=new ArrayList<Float>();
            var foley=new ArrayList<net.minecraft.sounds.SoundEvent>();
            try {
                var cookie=net.minecraft.server.network.CommonListenerCookie.createInitial(a.p.getGameProfile(),false);
                // Inspect actual outbound packets. Replaying snapshots or ticking each cut must stay silent.
                a.p.connection=new net.minecraft.server.network.ServerGamePacketListenerImpl(
                        a.p.serverLevel().getServer(),wire,a.p,cookie) {
                    @Override public void send(net.minecraft.network.protocol.Packet<?> packet) {
                        if (packet instanceof net.minecraft.network.protocol.game.ClientboundSoundEntityPacket sound
                                && sound.getSound().value()==CleaveTime.RHONGO_FULL.get()) calls.add(sound);
                        if (packet instanceof net.minecraft.network.protocol.game.ClientboundSoundPacket sound) {
                            var event=sound.getSound().value();
                            t.assertTrue(event!=CleaveTime.RHONGO_FULL.get(),"voice left behind by a moving rider");
                            if (event==CleaveTime.RHONGO_SET.get()) plantingGains.add(sound.getVolume());
                            if (net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.getKey(event)
                                    .getPath().startsWith("rhongo_")) foley.add(event);
                        }
                    }
                };
                a.draw();
                t.assertTrue(foley.equals(List.of(CleaveTime.RHONGO_DRAW.get(),CleaveTime.RHONGO_WEAVE.get())),
                        "projection borrowed the reveal or doubled an event "+foley);
                var enemy=a.dummy(0,2.5);
                for(int round=0;round<2;round++) {
                    for(int n=0;n<10;n++) a.hit(enemy,Action.RHONGO_STRIKE);
                    a.ticks(16);
                    a.hit(enemy,Action.RHONGO_STRIKE);
                    a.hit(enemy,Action.RHONGO_STRIKE);
                    t.assertTrue(calls.size()==round && a.s().rings()==12,"early last-seal cue");
                    a.hit(enemy,Action.RHONGO_STRIKE);
                    t.assertTrue(a.s().unsealed() && calls.size()==round && !a.s().planted(),"voice before contact");
                    a.hit(enemy,Action.RHONGO_FORWARD);
                    a.ticks(40);
                    a.p.getInventory().selected=1;
                    a.ticks(3);
                    a.p.getInventory().selected=0;
                    a.ticks(2);
                    a.set(a.floor,Blocks.STONE);
                    a.send(Action.RHONGO_PRESS);
                    a.ticks(Rhongomyniad.STAMP-1);
                    t.assertTrue(!a.s().planted() && calls.size()==round,"hand was still in the air");
                    a.ticks(1);
                    a.send(Action.RHONGO_RELEASE);
                    a.ticks(3);
                    t.assertTrue(a.s().planted() && calls.size()==round,"no pause following impact");
                    a.ticks(1);
                    t.assertTrue(calls.size()==round+1 && calls.get(round).getPitch()==1f
                            && calls.get(round).getVolume()==1f && calls.get(round).getId()==a.p.getId()
                            && calls.get(round).getSource()==net.minecraft.sounds.SoundSource.PLAYERS,"missing full cue");
                    a.ticks(Rhongomyniad.MANIFEST-Rhongomyniad.CALL);
                    a.aim();
                    a.p.setHealth(a.p.getHealth()-1);
                    a.send(Action.RHONGO_RELEASE);
                    a.ticks(11);
                    t.assertTrue(a.s().unsealed() && calls.size()==round+1,"cue replayed on EXTRA, equip or interruption");
                    t.assertTrue(foley.containsAll(List.of(CleaveTime.RHONGO_THRUST.get(),CleaveTime.RHONGO_STRIKE.get(),
                            CleaveTime.RHONGO_SWEEP.get(),CleaveTime.RHONGO_CRUSH.get()))
                            && !foley.contains(CleaveTime.RHONGO_CLOUD.get()) && !foley.contains(CleaveTime.RHONGO_LATCH.get()),
                            "missing contact, audible per-hit seal or late impact");
                    // World time is stationary in this synchronous fixture, so the second
                    // round is under the first line's ducking window. The initial strike is not.
                    t.assertTrue(plantingGains.size()==round+1
                            && Math.abs(plantingGains.get(round)-.85f*(round==0?1:.29f))<.001,
                            "wrong planting volume or duplicate strike");
                    int turn=foley.indexOf(CleaveTime.RHONGO_TURN.get());
                    t.assertTrue(turn>=0 && foley.subList(turn,foley.size()).equals(List.of(CleaveTime.RHONGO_TURN.get(),
                            CleaveTime.RHONGO_SET.get(),CleaveTime.RHONGO_INTAKE.get(),CleaveTime.RHONGO_ADVENT.get(),
                            CleaveTime.RHONGO_CALL.get(),CleaveTime.RHONGO_ANCHOR.get(),
                            CleaveTime.RHONGO_SURGE.get(),CleaveTime.RHONGO_LOCK.get())),"wrong planting or aim cues "+foley);
                    foley.clear();
                    a.aim();
                    a.send(Action.RHONGO_RELEASE);
                    t.assertTrue(a.s().noble() && a.s().launchOffset()==null && !a.s().hasFollowup(),"wrong full branch");
                    a.ticks(Rhongomyniad.DESCENT-1);
                    t.assertTrue(foley.equals(List.of(CleaveTime.RHONGO_CALL.get(),CleaveTime.RHONGO_ANCHOR.get(),
                            CleaveTime.RHONGO_SURGE.get(),CleaveTime.RHONGO_LOCK.get(),CleaveTime.RHONGO_RELEASE_ANCHOR.get(),
                            CleaveTime.RHONGO_CLOUD.get(),CleaveTime.RHONGO_GYRE.get(),CleaveTime.RHONGO_GYRE.get(),
                            CleaveTime.RHONGO_GYRE.get(),CleaveTime.RHONGO_PLUNGE.get())),"wrong lead-in or premature impact "+foley);
                    a.ticks(1);
                    t.assertTrue(foley.size()==11 && foley.get(10)==CleaveTime.RHONGO_IMPACT.get(),"impact at 220");
                    a.ticks(Rhongomyniad.AFTERGLOW);
                    t.assertTrue(foley.size()==12 && foley.get(11)==CleaveTime.RHONGO_ECHO.get(),"repeated impact");
                    foley.clear();
                    a.p.setXRot(0);
                    enemy.discard();
                    enemy=a.dummy(0,2.5);
                    t.assertTrue(a.s().rings()==0 && calls.size()==round+1,"release replayed voice");
                }
                enemy.discard();
                a.aim();
                a.send(Action.RHONGO_RELEASE);
                a.ticks(19);
                t.assertTrue(foley.equals(List.of(CleaveTime.RHONGO_COIL.get(),CleaveTime.RHONGO_SURGE.get(),
                        CleaveTime.RHONGO_COIL.get(),CleaveTime.RHONGO_LOCK.get(),CleaveTime.RHONGO_PIVOT.get())),
                        "missing spiral or premature discharge "+foley);
                a.ticks(1);
                t.assertTrue(foley.size()==6 && foley.get(5)==CleaveTime.RHONGO_STREAM.get(),"fire at 20");
                a.ticks(14);
                t.assertTrue(foley.size()==7 && foley.get(6)==CleaveTime.RHONGO_SPLINTER.get(),"arrival at 34");
            } finally {
                a.p.connection=original;
                channel.finishAndReleaseAll();
            }
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_lane")
    public static void forwardBeamFreezesItsOriginAndStopsAtCover(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var at=a.floor.south(7);
            a.set(at,Blocks.STONE);
            var enemy=a.dummy(0,7);
            a.p.setXRot((float)Math.toDegrees(Math.atan2(a.p.getEyeHeight(),7)));
            for (int pass=0;pass<3;pass++) {
                a.send(Action.RHONGO_PRESS);
                a.ticks(41);
                t.assertTrue(a.s().phase()==Phase.AIM && a.s().base()==null,"lock before the helix finished rising");
                a.ticks(1);
                t.assertTrue(a.s().phase()==Phase.LOCK && at.equals(a.s().base()),"forward lock missed");
                var wall=a.floor.offset(0,1,4);
                if (pass==0) a.set(wall,Blocks.STONE);
                a.send(Action.RHONGO_RELEASE);
                if(pass==0) {
                    t.assertTrue(a.s().phase()==Phase.IDLE && a.s().readyAt()==a.s().stamp(),"blocked release spent cooldown");
                    a.set(wall,Blocks.AIR);
                    a.ticks(12);
                    continue;
                }
                var shot=a.s();
                var start=a.p.getEyePosition().add(0,-.18,0).subtract(Vec3.atBottomCenterOf(at.above()));
                t.assertTrue(shot.phase()==Phase.FALL && !shot.noble() && start.equals(shot.launchOffset()),"beam not from player");
                var b=new FriendlyByteBuf(Unpooled.buffer());
                try {
                    RhongoSignal.CODEC.encode(b,shot);
                    t.assertTrue(shot.equals(RhongoSignal.CODEC.decode(b)) && !b.isReadable(),"launch lost on wire");
                } finally { b.release(); }
                a.p.setPos(a.feet.add(2,0,0));
                a.ticks(8);
                t.assertTrue(start.equals(a.s().launchOffset()) && enemy.getHealth()==500,"dragged beam or early hit");
                if(pass==1) a.set(wall,Blocks.STONE);
                a.ticks(5);
                t.assertTrue(enemy.getHealth()==500 && Rhongomyniad.PIVOT==13
                        && a.s().phase()==(pass==1 ? Phase.IDLE : Phase.FALL),"cover during pivot");
                a.ticks(7);
                t.assertTrue(enemy.getHealth()==500 && Rhongomyniad.FIRE==20 && shot.flight()==34,
                        "beam must travel from the locked muzzle before damaging the target");
                a.ticks(13);
                t.assertTrue(enemy.getHealth()==500,"direct lance struck before reaching the target");
                a.ticks(1);
                t.assertTrue(enemy.getHealth()==(pass==1?500:0) && a.s().rings()==0,"wrong beam hit behind wall");
                a.set(wall,Blocks.AIR);
                a.p.setPos(a.feet);
                a.ticks(130);
            }
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_followup")
    public static void committedReleaseDoesNotStealTheNextThrust(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var close=a.dummy(0,2.5);
            var spot=a.floor.south(8);
            a.set(spot.above(5),Blocks.STONE);
            for (int count:new int[]{12,13}) {
                var far=a.dummy(0,8);
                a.set(spot,Blocks.STONE);
                close.setHealth(500);
                a.p.setXRot(0);
                for (int n=a.s().rings();n<count;n++) a.hit(close,Action.RHONGO_STRIKE);
                a.ticks(25);
                if (count==13) a.manifest();
                a.p.setXRot((float)Math.toDegrees(Math.atan2(a.p.getEyeHeight(),8)));
                a.send(Action.RHONGO_PRESS);
                a.ticks(Rhongomyniad.AIM);
                t.assertTrue(a.s().phase()==Phase.LOCK && spot.equals(a.s().base()) && a.s().height()==4,
                        "failed to lock under four-block ceiling");
                a.send(Action.RHONGO_RELEASE);
                var frozen=a.s();
                t.assertTrue(frozen.spent()==count && (frozen.launchOffset()==null)==(count==13),"wrong cast");
                float hp=far.getHealth();
                far.invulnerableTime=close.invulnerableTime=0;
                a.p.setXRot(0);
                a.ticks(6);
                a.send(Action.RHONGO_STRIKE);
                t.assertTrue(a.s().move()==LanceMove.THRUST && a.s().phase()==Phase.FALL
                        && !a.s().planted() && a.s().socket()==null,"new input resurrected the planted weapon");
                a.ticks(3);
                t.assertTrue(a.s().rings()==1 && a.s().hasFollowup() && a.s().spent()==count && spot.equals(a.s().base())
                        && java.util.Objects.equals(frozen.launchOffset(),a.s().launchOffset()),"mutated committed strike");
                a.ticks(Rhongomyniad.flight(count)-10);
                t.assertTrue(far.getHealth()==hp && a.s().phase()==Phase.FALL,"impact one tick early");
                a.ticks(1);
                t.assertTrue(far.getHealth()==Math.max(0,hp-Rhongomyniad.damage(count)) && a.s().phase()==Phase.FLASH
                        && a.s().rings()==1 && a.s().noble()==(count==13),"reread live seals at impact");
                a.ticks(146);
                t.assertTrue(a.s().rings()==1 && a.s().phase()==Phase.IDLE && far.getHealth()==Math.max(0,hp-Rhongomyniad.damage(count)),
                        "afterglow consumed a new seal or dealt damage twice");
            }
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_plain")
    public static void dustWallAndRumbleArriveTogether(GameTestHelper t) {
        int last=0;
        for (int distance=0;distance<=516;distance++) {
            double radius=Rhongomyniad.SIEGE_RADIUS;
            int tick=RhongoSignal.echoTick(distance,radius);
            t.assertTrue(tick>=last && tick>=3 && tick<=36, "reversed pressure at "+distance);
            if (tick>3 && tick<36) {
                double a=RhongoSignal.shockRadius(tick-.51,radius);
                double b=RhongoSignal.shockRadius(tick+.51,radius);
                t.assertTrue(a<=distance && b>=distance,"moving wall and sound disagree at "+distance);
            }
            last=tick;
        }
        t.assertTrue(RhongoSignal.echoTick(23,234)==3 && RhongoSignal.echoTick(181,234)==12
                && RhongoSignal.echoTick(234,234)==16 && RhongoSignal.echoTick(460,234)==36, "pressure intervals");
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_cloud")
    public static void cloudfallReachesTheFarRimAndRespectsCover(GameTestHelper t) {
        // Give FULL chunks one server turn to publish their entity sections before
        // adding distant dummies. Only the isolated fixture requests these chunks.
        var world=t.getLevel();
        var floor=t.absolutePos(new BlockPos(3,80,3));
        for(int x=-32;x<=256;x+=16) world.getChunk(floor.offset(x,0,80));
        for(int z=0;z<=96;z+=16) world.getChunk(floor.offset(0,0,z));
        // Include side cells where a diagonal crosses a chunk corner.
        for(int d=0;d<=166;d++) {
            var corner=floor.offset(d,0,80+d);
            world.getChunk(corner);
            if((corner.getX()&15)==0) world.getChunk(corner.west());
            if((corner.getZ()&15)==0) world.getChunk(corner.north());
        }
        t.runAfterDelay(1,()->checkSiege(t));
    }

    private static void checkSiege(GameTestHelper t) {
        try(var a=new Arena(t)) {
            var world=a.p.serverLevel();
            a.draw();
            var front=a.dummy(0,2);
            var spot=a.floor.south(80);
            a.set(spot,Blocks.STONE);
            float pitch=(float)Math.toDegrees(Math.atan2(a.p.getEyeHeight(),80));
            a.p.setXRot(pitch);
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.AIM);
            t.assertTrue(a.s().phase()==Phase.LOCK && spot.equals(a.s().base()) && !a.s().openSky()
                    && Rhongomyniad.radius(a.s().rings(),a.s().height())==90,"army shot should reach 80 but never call the sky");
            a.send(Action.CANCEL);
            a.ticks(10);
            a.p.setXRot(0);
            for(int i=0;i<13;i++) a.hit(front,Action.RHONGO_STRIKE);
            a.manifest();
            a.p.setXRot(pitch);
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.AIM);
            var locked=a.s();
            t.assertTrue(locked.phase()==Phase.LOCK && spot.equals(locked.base())
                    && locked.openSky() && RhongoSignal.cloudBase(locked.skyLimit())==400 && locked.height()<400
                    && Rhongomyniad.radius(locked.rings(),locked.height())==234,"wrong open-sky footprint");
            var middle=a.dummy(31.9,80);
            var edge=a.dummy(233.9,80);
            var outside=a.dummy(234.15,80);
            var innerDiagonal=a.dummy(165.33,245.33);
            var diagonal=a.dummy(166,246);
            var air=a.dummy(0,92);
            air.setPos(a.feet.add(0,16,92));
            var covered=a.dummy(-20,80);
            var sheltered=a.dummy(0,57);
            for(var test:List.of(middle,edge,outside,innerDiagonal,diagonal,air,covered,sheltered))
                t.assertTrue(world.getEntity(test.getId())==test,"unavailable test entity "+test.position().subtract(a.feet));
            a.set(spot.offset(-10,3,0),Blocks.STONE);
            a.set(spot.offset(0,6,-23),Blocks.STONE);
            a.send(Action.RHONGO_RELEASE);
            a.ticks(Rhongomyniad.DESCENT-1);
            t.assertTrue(edge.getHealth()==500 && air.getHealth()==500,"giant spear hit during descent");
            a.ticks(1);
            t.assertTrue(!middle.isAlive(),"missed clear middle target");
            t.assertTrue(!edge.isAlive(),"missed exposed target 0.1 inside the rim");
            t.assertTrue(!innerDiagonal.isAlive(),"missed diagonal inside the rim "+innerDiagonal.position());
            t.assertTrue(!air.isAlive(),"missed airborne target");
            t.assertTrue(outside.getHealth()==500 && diagonal.getHealth()==500,"square area or oversized rim");
            t.assertTrue(covered.getHealth()==500 && sheltered.getHealth()==500,"wall or roof failed");
            a.ticks(Rhongomyniad.AFTERGLOW);
            t.assertTrue(!edge.isAlive() && a.s().rings()==0 && world.getBlockState(spot).isAir(),
                    "ring refund or missing impact crater");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_plain")
    public static void inventoryNeverReplacesThePlayersRelease(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            for (String name:new String[]{"Stella","Stella!","Stella！"}) {
                var bow=new ItemStack(net.minecraft.world.item.Items.BOW);
                bow.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                        net.minecraft.network.chat.Component.literal(name));
                a.p.getInventory().setItem(8,bow);
                a.p.setXRot(0);
                var target=a.dummy(0,2);
                for(int i=0;i<13;i++) a.hit(target,Action.RHONGO_STRIKE);
                a.aim();
                t.assertTrue(a.s().phase()==Phase.LOCK && a.s().manifested(),"inventory denied lock "+name);
                a.send(Action.RHONGO_RELEASE);
                target.invulnerableTime=0;
                float before=target.getHealth();
                t.assertTrue(a.s().phase()==Phase.FALL && a.s().noble() && a.s().flight()==220,
                        "inventory changed flight "+name);
                a.ticks(30);
                if (name.endsWith("!")) a.p.getInventory().setItem(8,ItemStack.EMPTY);
                a.ticks(Rhongomyniad.DESCENT-31);
                t.assertTrue(target.getHealth()==before && a.s().phase()==Phase.FALL,"cancelled or hit early");
                a.ticks(1);
                t.assertTrue(!target.isAlive() && a.s().phase()==Phase.FLASH && a.s().rings()==0,
                        "player cast was replaced "+name);
                a.ticks(95);
                target.discard();
            }
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_distant")
    public static void shallowSightHitsTheAimedColumnAtCityRange(GameTestHelper t) {
        try(var a=new Arena(t)) {
            a.draw();
            var trainer=a.dummy(0,2);
            for(int n=0;n<13;n++) a.hit(trainer,Action.RHONGO_STRIKE);
            a.manifest();
            for(int d=0;d<=192;d+=16) a.p.serverLevel().getChunk(a.floor.south(d));
            for(int d=178;d<=184;d++) a.set(a.floor.south(d),Blocks.STONE);
            a.p.setXRot((float)Math.toDegrees(Math.atan2(a.p.getEyeHeight(),181)));
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.AIM);
            t.assertTrue(a.s().phase()==Phase.LOCK && a.floor.south(181).equals(a.s().base()),
                    "grazing aim missed the selected column "+a.s().base());
            a.send(Action.RHONGO_RELEASE);
            a.ticks(4);
            t.assertTrue(a.s().noble() && a.s().openSky() && a.floor.south(181).equals(a.s().base()),
                    "lock moved on release");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_power")
    public static void cloudHeightTimingAndExcaliburRatio(GameTestHelper t) {
        var sword=SwordForm.EXCALIBUR;
        double power=sword.power(sword.fullChargeTicks());
        t.assertTrue(power==15 && Rhongomyniad.damage(13)==3120 && Rhongomyniad.damage(13)==1.3*sword.damage*power,
                "true name no longer follows the fully overcharged sword");
        t.assertTrue(RhongoSignal.cloudBase(256)<256 && RhongoSignal.cloudBase(480)==400
                && RhongoSignal.cloudBase(4)<4 && RhongoSignal.cloudBase(96)<96,"cloud crossed roof or drifted");
        double previous=400;
        for (int i=0;i<=220*3;i++) {
            double h=400*(1-RhongoSignal.descent(i/660.));
            t.assertTrue(h>=-.00001 && h<=previous+.00001 && (i==660 || h>0),"reversal or early impact "+i);
            if (i==99) t.assertTrue(h>396,"no time to see cloud opening");
            if (i==396) t.assertTrue(h>170 && h<210,"wrong mid-flight silhouette");
            if (i==597) t.assertTrue(h>50 && h<80,"no final drive");
            previous=h;
        }
        t.assertTrue(Math.abs(previous)<.00001,"point never arrived");
        try (var a=new Arena(t)) {
            a.draw();
            var target=a.dummy(0,2);
            for (int n=0;n<13;n++) a.hit(target,Action.RHONGO_STRIKE);
            a.aim();
            // Resistance IV leaves exactly one fifth. Surviving the cast distinguishes
            // 3120 from an arbitrary lethal number despite vanilla's max-health ceiling.
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            target.setHealth(1000);
            target.invulnerableTime=0;
            target.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE,400,3));
            a.send(Action.RHONGO_RELEASE);
            t.assertTrue(a.s().effectAge(-.44)==0 && a.s().effectAge(219.75)==219.75
                    && a.s().effectAge(220.28)==220,"dropped the spire while waiting for contact");
            a.ticks(Rhongomyniad.DESCENT+Rhongomyniad.AFTERGLOW);
            t.assertTrue(Math.abs(target.getHealth()-376)<.01,"measured damage after resistance "+target.getHealth());
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_cut")
    public static void verticalBoreHonoursTerrainRuleAndProtectedBlocks(GameTestHelper t) {
        var level=t.getLevel();
        var rule=level.getGameRules().getRule(TerrainDestruction.RULE);
        boolean prior=rule.get();
        try (var a=new Arena(t,164)) {
            a.draw();
            for (boolean allow:new boolean[]{false,true}) {
                rule.set(allow,level.getServer());
                a.p.setXRot(0);
                var victim=a.dummy(0,2);
                for (int i=0;i<13;i++) a.hit(victim,Action.RHONGO_STRIKE);
                var at=a.floor;
                for (int y=1;y<=119;y++) a.set(at.below(y),Blocks.STONE);
                a.set(at.east().below(),Blocks.BEDROCK);
                a.set(at.west().below(),Blocks.BARREL);
                var barrel=level.getBlockEntity(at.west().below());
                a.set(at.south(22).below(2),Blocks.STONE);
                a.set(at.south(22).below(106),Blocks.STONE);
                a.aim();
                a.send(Action.RHONGO_RELEASE);
                victim.invulnerableTime=0;
                a.ticks(Rhongomyniad.DESCENT-1);
                t.assertTrue(level.getBlockState(at).is(Blocks.STONE),"preview carved terrain");
                a.ticks(1);
                t.assertTrue(!victim.isAlive() && level.getBlockState(at).isAir()==allow,"terrain toggle affected damage");
                a.ticks(Rhongomyniad.AFTERGLOW);
                t.assertTrue(level.getBlockState(at.below(117)).isAir()==allow
                        && level.getBlockState(at.below(118)).is(Blocks.STONE)
                        && level.getBlockState(at.south(22).below(2)).isAir()==allow
                        && level.getBlockState(at.south(22).below(106)).is(Blocks.STONE),"wrong crater section "+allow);
                t.assertTrue(level.getBlockState(at.east().below()).is(Blocks.BEDROCK)
                        && barrel!=null && level.getBlockEntity(at.west().below())==barrel,"protected material changed");
                victim.discard();
            }
        } finally { rule.set(prior,level.getServer()); }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_road")
    public static void pressureReachesTheSocketOnceAndNeverPreCuts(GameTestHelper t) {
        var level=t.getLevel();
        var rule=level.getGameRules().getRule(TerrainDestruction.RULE);
        boolean prior=rule.get();
        try (var a=new Arena(t,164)) {
            rule.set(true,level.getServer());
            double radius=Rhongomyniad.radius(13,level.getMaxBuildHeight()-a.floor.getY()-1);
            int range=(int)Math.min(181,radius*.64);
            t.assertTrue(range>=48,"arena too low for a return front");
            a.draw();
            var dummy=a.dummy(0,2);
            for (int n=0;n<13;n++) a.hit(dummy,Action.RHONGO_STRIKE);
            a.manifest();
            var at=a.floor.south(range);
            var halfway=a.floor.south(range/2);
            for (int z=0;z<=range+2;z++) a.set(a.floor.south(z),Blocks.STONE);
            a.set(halfway.east(),Blocks.BEDROCK);
            a.set(a.floor.west(),Blocks.BARREL);
            var chest=level.getBlockEntity(a.floor.west());
            a.p.setXRot((float)Math.toDegrees(Math.atan2(a.p.getEyeHeight(),range)));
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.AIM);
            t.assertTrue(a.s().phase()==Phase.LOCK && at.equals(a.s().base()),"road target was not locked");
            a.send(Action.RHONGO_RELEASE);
            a.ticks(Rhongomyniad.DESCENT-1);
            for(int i=0;i<=range;i++) t.assertTrue(level.getBlockState(a.floor.south(i)).is(Blocks.STONE),
                    "survey modified a block before impact at "+i);
            a.ticks(1);
            t.assertTrue(level.isEmptyBlock(at),"first cut missed the contact tick");
            int arrived=-1;
            for (int tick=0;tick<=20;tick++) {
                if (level.isEmptyBlock(a.floor)) { arrived=tick; break; }
                a.ticks(1);
            }
            t.assertTrue(arrived>=0 && level.isEmptyBlock(halfway),"road lagged behind the front, arrival "+arrived);
            // An overlapping return and radial visit must not destroy newly placed blocks.
            a.set(a.floor,Blocks.QUARTZ_BLOCK);
            a.set(halfway,Blocks.QUARTZ_BLOCK);
            a.ticks(Rhongomyniad.AFTERGLOW+30);
            t.assertTrue(level.getBlockState(a.floor).is(Blocks.QUARTZ_BLOCK)
                    && level.getBlockState(halfway).is(Blocks.QUARTZ_BLOCK)
                    && level.getBlockState(halfway.east()).is(Blocks.BEDROCK)
                    && chest!=null && level.getBlockEntity(a.floor.west())==chest,"second cut or damaged protected block");
        } finally { rule.set(prior,level.getServer()); }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_excalibur")
    public static void armyBeamAtLeastHalfOfExcalibur(GameTestHelper t) {
        var sword=SwordForm.EXCALIBUR;
        double held=sword.chargeTicks+(7.5-1)*20/SwordForm.POWER_PER_SECOND;
        double power=sword.power(held);
        for (int rings=0;rings<13;rings++) {
            t.assertTrue(Rhongomyniad.damage(rings)>=sword.damage*power
                    && Rhongomyniad.bank(rings)>=sword.pathWidth(held)
                    && Rhongomyniad.beamWidth(rings)>=sword.radius*power
                    && Rhongomyniad.radius(rings,256)>=sword.blastRadius*power
                    && Rhongomyniad.armyDepth(rings)>=sword.blastDepth*Math.sqrt(power)
                    && Rhongomyniad.reach(rings)>=sword.range(held),"underpowered army beam at "+rings);
            t.assertTrue(Rhongomyniad.radius(rings,4)==3,"enlarged cave");
            double wide=Rhongomyniad.radius(rings,256);
            var shortShot=new Vec3(0,1.44,-32);
            t.assertTrue(Math.abs(Rhongomyniad.rearReach(shortShot,wide)-29.4)<1.e-6
                    && Math.abs(Rhongomyniad.rearReach(new Vec3(19.2,1.44,25.6),wide)-29.4)<1.e-6
                    && Math.abs(Rhongomyniad.rearReach(new Vec3(0,16,-32),wide)-13.44)<1.e-6
                    && Rhongomyniad.rearReach(new Vec3(0,1.44,-142),wide)==wide
                    && Rhongomyniad.rearReach(shortShot,3)==3
                    && Rhongomyniad.rearReach(Vec3.ZERO,wide)==wide,
                    "blast warning crossed the rear bank or stretched in a cave: "+rings);
        }
        var level=t.getLevel();
        var at=t.absolutePos(new BlockPos(3,80,3));
        for(int z=0;z<=208;z+=16) level.getChunk(at.south(z));
        for(int x=-32;x<=144;x+=16) {
            level.getChunk(at.offset(x,0,32));
            level.getChunk(at.offset(x,0,144));
        }
        t.runAfterDelay(1,()->{
            try(var a=new Arena(t)) {
                a.draw();
                var end=a.floor.south(144);
                a.set(end,Blocks.STONE);
                a.set(a.floor,Blocks.STONE);
                a.set(a.floor.south(32).below(12),Blocks.STONE);
                a.set(a.floor.south(32).east(24),Blocks.STONE);
                a.set(a.floor.south(32).east(27),Blocks.STONE);
                a.set(end.east(89),Blocks.STONE);
                a.set(end.east(91),Blocks.STONE);
                a.set(end.below(16),Blocks.STONE);
                a.set(end.below(17),Blocks.STONE);
                var direct=a.dummy(10,32);
                var outer=a.dummy(24,32);
                var untouched=a.dummy(27.5,32);
                var core=a.dummy(0,144);
                var edge=a.dummy(89,144);
                var outside=a.dummy(91,144);
                for(var mob:List.of(direct,outer,untouched,core,edge,outside)) {
                    mob.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                            net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE,400,3));
                }
                a.p.setXRot((float)Math.toDegrees(Math.atan2(a.p.getEyeHeight(),144)));
                a.send(Action.RHONGO_PRESS);
                a.ticks(Rhongomyniad.AIM);
                t.assertTrue(a.s().phase()==Phase.LOCK && end.equals(a.s().base()),"144-block shot");
                a.send(Action.RHONGO_RELEASE);
                a.ticks(Rhongomyniad.BEAM-1);
                t.assertTrue(direct.getHealth()==260 && outer.getHealth()>260 && outer.getHealth()<500
                        && untouched.getHealth()==500 && core.getHealth()==500 && !level.isEmptyBlock(end),
                        "7.5x path before burst "+direct.getHealth()+" "+outer.getHealth()+" "+untouched.getHealth());
                a.ticks(1);
                t.assertTrue(core.getHealth()==260 && edge.getHealth()<500 && outside.getHealth()==500
                        && direct.getHealth()==260 && level.isEmptyBlock(end),"terminal burst or duplicate");
                a.ticks(30);
                t.assertTrue(level.isEmptyBlock(a.floor.south(32).below(12))
                        && level.isEmptyBlock(a.floor.south(32).east(24)) && !level.isEmptyBlock(a.floor.south(32).east(27))
                        && level.isEmptyBlock(end.east(89)) && !level.isEmptyBlock(end.east(91))
                        && level.isEmptyBlock(end.below(16)) && !level.isEmptyBlock(end.below(17))
                        && !level.isEmptyBlock(a.floor),"army trench, blast edge, depth or launch bank");
            }
            t.succeed();
        });
    }


    private static void armyRange(GameTestHelper t,java.util.function.Consumer<Arena> verify) {
        var level=t.getLevel();
        var at=t.absolutePos(new BlockPos(3,80,3));
        for(int z=0;z<=160;z+=16) for(int x=-32;x<=32;x+=16) level.getChunk(at.offset(x,0,z));
        t.runAfterDelay(1,()->{
            try(var a=new Arena(t)) {
                a.draw();
                a.set(a.floor,Blocks.STONE);
                var end=a.floor.south(144);
                a.set(end,Blocks.STONE);
                a.p.setXRot((float)Math.toDegrees(Math.atan2(a.p.getEyeHeight(),144)));
                a.send(Action.RHONGO_PRESS);
                a.ticks(Rhongomyniad.AIM);
                t.assertTrue(a.s().phase()==Phase.LOCK && end.equals(a.s().base()),"army test range lock");
                a.send(Action.RHONGO_RELEASE);
                a.ticks(Rhongomyniad.FIRE);
                verify.accept(a);
            }
            t.succeed();
        });
    }

    @GameTest(template="arena", batch="rhongo_front")
    public static void grayExcavatesOnlyTheNewlyLitStrip(GameTestHelper t) {
        armyRange(t,a->{
            var world=a.p.serverLevel();
            double length=a.s().launchOffset().subtract(0,.16,0).length();
            int[] rows={4,18,32,54,61,79,89,97,108,116,121,125,129,133,136,138,140,142,143};
            for(int z:rows) a.set(a.floor.south(z),Blocks.STONE);
            var bank=a.floor.south(32).west(24);
            var safe=a.floor.south(32).west(27);
            var replaced=a.floor.south(18);
            var end=a.floor.south(144);
            a.set(bank,Blocks.STONE);
            a.set(safe,Blocks.STONE);
            a.set(end.east(14),Blocks.STONE);
            a.set(a.floor.south(2),Blocks.STONE);
            for(int age=0;age<Rhongomyniad.BEAM-Rhongomyniad.FIRE;age++) {
                if(age>0) a.ticks(1);
                double front=144*Rhongomyniad.beamReach(age/(double)(Rhongomyniad.BEAM-Rhongomyniad.FIRE),length);
                for(int z:rows) {
                    if (z==18 && age>1) continue;
                    t.assertTrue(world.isEmptyBlock(a.floor.south(z))==(z<=front),
                            "trench separated from beam age="+age+" z="+z+" front="+front);
                }
                t.assertTrue(world.isEmptyBlock(bank)==(front>=32) && !world.isEmptyBlock(safe)
                        && !world.isEmptyBlock(end) && !world.isEmptyBlock(end.east(14))
                        && !world.isEmptyBlock(a.floor.south(2)),"early burst, bank width or loss of footing "+age);
                if(age==1) a.set(replaced,Blocks.QUARTZ_BLOCK);
            }
            a.ticks(1);
            t.assertTrue(world.isEmptyBlock(end) && world.isEmptyBlock(end.north()),"late terminal cut");
            a.ticks(32);
            t.assertTrue(world.isEmptyBlock(end.east(14)) && world.getBlockState(replaced).is(Blocks.QUARTZ_BLOCK)
                    && !world.isEmptyBlock(safe),"terminal revisited the spent wake");
        });
    }

    @GameTest(template="arena", batch="rhongo_cover")
    public static void grayRemembersShatteredCoverUntilTheBurst(GameTestHelper t) {
        armyRange(t,a->{
            var world=a.p.serverLevel();
            var protectedMob=a.dummy(4,80);
            var exposed=a.dummy(-4,80);
            for(int y=1;y<=3;y++) a.set(a.floor.offset(2,y,40),Blocks.STONE);
            a.ticks(1);
            t.assertTrue(!world.isEmptyBlock(a.floor.offset(2,2,40)) && exposed.getHealth()==500,
                    "shield vanished before the beam arrived");
            a.ticks(1);
            t.assertTrue(world.isEmptyBlock(a.floor.offset(2,2,40)) && exposed.getHealth()==500,
                    "shield should break before the second rank");
            a.ticks(2);
            t.assertTrue(exposed.getHealth()<500 && protectedMob.getHealth()==500,"removed cover leaked");
            a.ticks(25);
            t.assertTrue(protectedMob.getHealth()==500 && world.isEmptyBlock(a.floor.south(144)),
                    "covered target damaged or impact lost");
        });
    }

    @GameTest(template="arena", batch="rhongo_shutter")
    public static void grayStopsItsCutAtANewObstruction(GameTestHelper t) {
        armyRange(t,a->{
            var world=a.p.serverLevel();
            var front=a.floor.south(32);
            var rear=a.floor.south(78);
            var wall=a.floor.south(73).above();
            a.set(front,Blocks.STONE);
            a.set(rear,Blocks.STONE);
            a.ticks(2);
            a.set(wall,Blocks.STONE);
            a.set(wall.above(),Blocks.STONE);
            a.ticks(32);
            t.assertTrue(world.isEmptyBlock(front) && !world.isEmptyBlock(rear) && !world.isEmptyBlock(wall)
                    && !world.isEmptyBlock(a.floor.south(144)) && a.s().phase()==Phase.IDLE,
                    "aborted discharge must leave only the already-lit footprint");
        });
    }

    @GameTest(template="arena", batch="rhongo_diagonal")
    public static void grayOpensADiagonalWithoutSkippingSeamsOrIgnoringRules(GameTestHelper t) {
        var world=t.getLevel();
        var at=t.absolutePos(new BlockPos(3,80,3));
        for(int i=0;i<=192;i+=16) {
            world.getChunk(at.offset(i,0,i));
            world.getChunk(at.offset(i,0,i+16));
            world.getChunk(at.offset(i+16,0,i));
        }
        t.runAfterDelay(1,()->{
            var rule=world.getGameRules().getRule(TerrainDestruction.RULE);
            boolean prior=rule.get();
            try (var a=new Arena(t)) {
                rule.set(true,world.getServer());
                a.draw();
                for (int i=0;i<=176;i++) a.set(a.floor.offset(i,0,i),Blocks.STONE);
                var rock=a.floor.offset(35,0,36);
                var safe=a.floor.offset(36,0,35);
                a.set(rock,Blocks.BEDROCK);
                a.set(safe,Blocks.BARREL);
                var barrel=world.getBlockEntity(safe);
                double run=Math.hypot(176,176);
                a.p.setYRot(-45);
                a.p.setXRot((float)Math.toDegrees(Math.atan2(a.p.getEyeHeight(),run)));
                a.send(Action.RHONGO_PRESS);
                a.ticks(Rhongomyniad.AIM);
                var end=a.floor.offset(176,0,176);
                t.assertTrue(end.equals(a.s().base()),"diagonal lock");
                a.send(Action.RHONGO_RELEASE);
                double length=a.s().launchOffset().subtract(0,.16,0).length();
                a.ticks(Rhongomyniad.FIRE);
                boolean[] crossed=new boolean[177];
                double previous=0;
                for (int step=1;step<=14;step++) {
                    boolean allows=step!=4;
                    rule.set(allows,world.getServer());
                    double front=run*Rhongomyniad.beamReach(step/14.,length);
                    t.assertTrue(front>previous && front-previous<=29,"excessive work per strip "+(front-previous));
                    a.ticks(1);
                    for(int i=0;i<=176;i++) {
                        double d=Math.hypot(i,i);
                        if (d>2.6 && d>previous && d<=front && allows) crossed[i]=true;
                        t.assertTrue(world.isEmptyBlock(a.floor.offset(i,0,i))==crossed[i],
                                "wrong diagonal strip or terrain rule at "+i+" step="+step);
                    }
                    previous=front;
                }
                a.ticks(28);
                t.assertTrue(!world.isEmptyBlock(a.floor.offset(65,0,65)) && world.isEmptyBlock(end)
                        && world.getBlockState(rock).is(Blocks.BEDROCK) && barrel!=null && world.getBlockEntity(safe)==barrel,
                        "late retroactive dig or protected block lost");
            } finally { rule.set(prior,world.getServer()); }
            t.succeed();
        });
    }

    @GameTest(template="arena", batch="rhongo_army")
    public static void lesserReleasePiercesTheAdvancingLaneOnlyOnce(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var trainer=a.dummy(0,2);
            for (int n=0;n<7;n++) a.hit(trainer,Action.RHONGO_STRIKE);
            trainer.discard();
            var near=a.dummy(0,6);
            var far=a.dummy(0,20.5);
            var end=a.dummy(0,24);
            var cover=a.dummy(1.68,8);
            var side=a.dummy(-3,10);
            var beyond=a.dummy(-97,10);
            var margin=a.dummy(-21.25,10);
            for (var body:List.of(near,far,side,end,margin))
                body.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                        net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE,400,3));
            float remaining=500-.20f*Rhongomyniad.damage(7);
            var at=a.floor.south(24);
            a.set(at,Blocks.STONE);
            a.set(at.below(4),Blocks.STONE);
            a.set(at.below(16),Blocks.STONE);
            a.set(at.below(17),Blocks.STONE);
            a.set(a.floor.south(13),Blocks.STONE);
            a.set(a.floor.south(13).below(2),Blocks.STONE);
            for(int y=1;y<4;y++) a.set(a.floor.offset(1,y,8),Blocks.STONE);
            a.p.setXRot((float)Math.toDegrees(Math.atan2(a.p.getEyeHeight(),24)));
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.AIM);
            t.assertTrue(a.s().effectAge(-.44)==0 && a.s().effectAge(40.2)==40,"lock lost the held spiral");
            a.send(Action.RHONGO_RELEASE);
            t.assertTrue(a.s().spent()==7 && a.s().launchOffset()!=null && a.s().flight()==34,"wrong lesser branch");
            t.assertTrue(a.s().effectAge(33.75)==33.75 && a.s().effectAge(34.28)==34,
                    "beam vanished before the impact packet");
            a.ticks(Rhongomyniad.FIRE);
            t.assertTrue(near.getHealth()==500,"pivot did damage");
            a.ticks(2);
            t.assertTrue(Math.abs(near.getHealth()-remaining)<.01 && far.getHealth()==500 && end.getHealth()==500,"missing travelling front");
            var late=a.dummy(0,6);
            a.ticks(Rhongomyniad.BEAM-Rhongomyniad.FIRE-3);
            t.assertTrue(Math.abs(far.getHealth()-remaining)<.01 && end.getHealth()==500,"wrong back rank timing");
            far.invulnerableTime=0;
            near.invulnerableTime=0;
            a.ticks(12);
            t.assertTrue(Math.abs(near.getHealth()-remaining)<.01 && Math.abs(far.getHealth()-remaining)<.01 && Math.abs(end.getHealth()-remaining)<.01
                    && Math.abs(side.getHealth()-remaining)<.01 && margin.getHealth()>remaining && margin.getHealth()<500
                    && beyond.getHealth()==500 && cover.getHealth()==500 && late.getHealth()==500
                    && a.s().rings()==0,"late, duplicate, obstructed hit or free seal");
            var world=a.p.serverLevel();
            t.assertTrue(world.isEmptyBlock(at) && world.isEmptyBlock(a.floor.south(13))
                    && world.isEmptyBlock(at.below(4)) && world.isEmptyBlock(a.floor.south(13).below(2))
                    && world.isEmptyBlock(at.below(16)) && !world.isEmptyBlock(at.below(17)),
                    "seven-ring endpoint must match the sword depth law");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_slope")
    public static void obliqueShotDoesNotExcavateBelowItsAxis(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var trainer=a.dummy(0,2);
            for (int n=0;n<7;n++) a.hit(trainer,Action.RHONGO_STRIKE);
            trainer.discard();
            var at=a.floor.south(20).below(14);
            var grazing=at.north(10).above(7);
            var safe=at.north(10).above(2);
            for(var pos:List.of(at,grazing,safe)) a.set(pos,Blocks.STONE);
            a.p.setXRot((float)Math.toDegrees(Math.atan2(a.p.getEyeHeight()+14,20)));
            a.send(Action.RHONGO_PRESS);
            a.ticks(Rhongomyniad.AIM);
            t.assertTrue(at.equals(a.s().base()),"wrong target on slope");
            a.send(Action.RHONGO_RELEASE);
            a.ticks(Rhongomyniad.BEAM+10);
            var level=a.p.serverLevel();
            t.assertTrue(level.isEmptyBlock(at) && level.isEmptyBlock(grazing)
                    && level.getBlockState(safe).is(Blocks.STONE),"beam excavated the space below its path");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_ceiling")
    public static void removingRoofCannotEnlargeAnAnnouncedCast(GameTestHelper t) {
        try (var a=new Arena(t)) {
            a.draw();
            var close=a.dummy(0,2);
            var saved=a.dummy(-7,0);
            for(int i=0;i<13;i++) a.hit(close,Action.RHONGO_STRIKE);
            var ceiling=a.floor.above(5);
            a.set(ceiling,Blocks.STONE);
            a.aim();
            t.assertTrue(a.s().height()==4 && Rhongomyniad.radius(13,a.s().height())==3,"low ceiling expanded");
            a.set(ceiling,Blocks.AIR);
            a.send(Action.RHONGO_RELEASE);
            t.assertTrue(a.s().height()==4,"radius changed at commit");
            close.invulnerableTime=0;
            a.ticks(Rhongomyniad.DESCENT);
            t.assertTrue(a.s().height()==4 && !close.isAlive() && saved.getHealth()==500,
                    "struck outside original warning after removing the ceiling");
        }
        t.succeed();
    }

    @GameTest(template="arena", batch="rhongo_ward", timeoutTicks=120)
    public static void upwardWardBlocksTheAxisOnce(GameTestHelper t) {
        var a=new Arena(t);
        a.draw();
        var guard=MindMenuTests.equip(t);
        guard.setNoGravity(true);
        guard.moveTo(a.feet.x,a.feet.y,a.feet.z,0,-90);
        SpellNet.handle(guard,Action.SELECT_RHO_AIAS);
        SpellNet.handle(guard,Action.WARD_PRESS);
        var victim=a.dummy(2,0);
        t.runAfterDelay(WardGeometry.FULLY_OPEN+1,()->{
            try {
                a.aim();
                t.assertTrue(SpellNet.ward(guard).struck()<0,"preview cost a ward layer");
                a.send(Action.RHONGO_RELEASE);
                a.ticks(Rhongomyniad.BEAM);
                var f=SpellNet.ward(guard);
                t.assertTrue(f.struck()==guard.serverLevel().getGameTime() && Integer.bitCount(f.mask()^WardGeometry.FULL)==1
                        && victim.getHealth()==500,"upward ward must spend exactly one layer against the army beam");
                t.succeed();
            } finally {
                SpellNet.leave(guard);
                guard.discard();
                a.close();
            }
        });
    }
}
