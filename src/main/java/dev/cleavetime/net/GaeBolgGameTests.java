package dev.cleavetime.net;

import dev.cleavetime.gaebolg.GaeBolg;
import dev.cleavetime.gaebolg.GaeBolgMotion;
import dev.cleavetime.gaebolg.GaeBolgSignal;
import dev.cleavetime.net.SpellNet.Action;
import dev.cleavetime.ward.WardGeometry;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class GaeBolgGameTests {
    private static final class Duel {
        final GameTestHelper t;
        final ServerPlayer p;
        final Vec3 origin;
        final IronGolem victim;
        long id, start;
        Duel(GameTestHelper t) { this(t,null); }

        // Vanilla mocks all share the same scoreboard name and can ignore entity invulnerability.
        Duel(GameTestHelper t,String name) { this(t,name,3); }
        Duel(GameTestHelper t,String name,int centerZ) {
            this.t=t;
            origin=Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(2,48,centerZ)));
            p=name==null?player(0,0,-90):survival(t,origin,name,-90);
            victim=golem(3,0);
            var seal=MindDial.hit(222,83);
            t.assertTrue(seal==MindDial.Seal.GAE_BOLG && seal.art.equals("gae_bolg"),"Missing inner red spear");
            SpellNet.handle(p,seal.mode.select);
            t.assertTrue(SpellNet.state(p).mode()==SpellNet.Mode.GAE_BOLG,"Wheel selection did not reach server");
        }
        ServerPlayer player(double x,double z,float yaw) {
            var actor=MindMenuTests.equip(t);
            actor.moveTo(origin.x+x,origin.y,origin.z+z,yaw,0);
            actor.setNoGravity(true);
            return actor;
        }
        IronGolem golem(double x,double z) {
            var e=EntityType.IRON_GOLEM.create(t.getLevel());
            e.setNoGravity(true); e.setNoAi(true); e.setPos(origin.add(x,0,z));
            t.getLevel().addFreshEntity(e);
            return e;
        }
        void draw() {
            SpellNet.handle(p,Action.GAE_BOLG_PRESS);
            id=SpellNet.thrustId(p); start=t.getLevel().getGameTime();
            t.assertTrue(id>0 && victim.getHealth()==victim.getMaxHealth(),"No legal warning or premature damage");
        }
        void confirm(long token) {
            var b=new FriendlyByteBuf(Unpooled.buffer());
            try {
                GaeBolgSignal.Confirm.CODEC.encode(b,new GaeBolgSignal.Confirm(token));
                SpellNet.confirmThrust(p,GaeBolgSignal.Confirm.CODEC.decode(b));
            } finally { b.release(); }
        }
        void expect(int tick,float hp) {
            t.assertTrue(t.getLevel().getGameTime()-start==tick,"Fixture missed boundary "+tick);
            confirm(id);
            t.assertTrue(SpellNet.thrustId(p)==0 && victim.getHealth()==hp,
                    "Expected "+hp+" at tick "+tick+", got "+victim.getHealth());
        }
        void finish() {
            SpellNet.leave(p);
            if (p.isCreative()) p.discard();
            else t.getLevel().getServer().getPlayerList().remove(p);
            victim.discard(); t.succeed();
        }
    }

    private static void boundary(GameTestHelper t,int tick,boolean hit) {
        var d=new Duel(t); d.draw();
        t.runAfterDelay(tick,()->{
            d.expect(tick,hit?76:100);
            SpellNet.handle(d.p,Action.GAE_BOLG_PRESS);
            t.assertTrue(SpellNet.thrustId(d.p)==0,"Rearmed before cooldown");
            d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornElevenFumbles(GameTestHelper t) { boundary(t,11,false); }
    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornTwelveOpens(GameTestHelper t) { boundary(t,12,true); }
    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornTwentyThreeLast(GameTestHelper t) { boundary(t,23,true); }
    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornTwentyFourExpired(GameTestHelper t) { boundary(t,24,false); }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornOnceEvenAfterImmunityAndNewCast(GameTestHelper t) {
        var d=new Duel(t); d.draw(); long old=d.id;
        t.runAfterDelay(12,()->{
            d.confirm(old+1);
            t.assertTrue(SpellNet.thrustId(d.p)==old && d.victim.getHealth()==100,"Forged token consumed active cast");
            d.expect(12,76);
            d.victim.setPos(d.origin.add(4,0,0));
        });
        t.runAfterDelay(40,()->{
            d.victim.setPos(d.origin.add(3,0,0));
            d.confirm(old);
            t.assertTrue(d.victim.getHealth()==76,"Replayed after invulnerability expired");
            d.victim.setHealth(100);
        });
        t.runAfterDelay(48,()->{
            d.draw();
            t.assertTrue(d.id!=old,"New cast reused token");
        });
        t.runAfterDelay(60,()->{
            d.confirm(old);
            t.assertTrue(SpellNet.thrustId(d.p)==d.id && d.victim.getHealth()==100,"Delayed token hit a new cast");
            d.expect(12,76); d.finish();
        });
    }

    private static void ward(GameTestHelper t,double x,float yaw,boolean block,boolean late) {
        var d=new Duel(t);
        d.p.moveTo(d.origin.x+x,d.origin.y,d.origin.z,yaw,0);
        var guard=d.player(3,1.55,90);
        SpellNet.handle(guard,Action.SELECT_RHO_AIAS);
        if (!late) SpellNet.handle(guard,Action.WARD_PRESS);
        t.runAfterDelay(48,d::draw);
        t.runAfterDelay(60,()->{
            var crossing=dev.cleavetime.ward.RhoAias.thrustContact(t.getLevel(),d.p.getEyePosition(),GaeBolg.heart(d.victim));
            t.assertTrue((crossing!=null)==block,"Unexpected ward geometry before confirmation");
            d.expect(12,block?100:76);
            if (late) SpellNet.handle(guard,Action.WARD_PRESS);
        });
        t.runAfterDelay(78,()->{
            var frame=SpellNet.ward(guard);
            t.assertTrue(frame.struck()<0 && frame.mask()==WardGeometry.FULL,"Thrust must not wear even a single shield point");
            t.assertTrue(d.victim.getHealth()==(block?100:76),"Changed after the verdict");
            SpellNet.leave(guard); guard.discard(); d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornFacingWardStopsWithoutWear(GameTestHelper t) { ward(t,0,-90,true,false); }
    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornInsideInnermostLayer(GameTestHelper t) { ward(t,2,-90,false,false); }
    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornRearOfWard(GameTestHelper t) { ward(t,6,90,false,false); }
    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornLateWardCannotUndo(GameTestHelper t) { ward(t,0,-90,false,true); }

    private static void block(IronGolem e,InteractionHand hand,float yaw) {
        e.setYRot(yaw);
        e.setYHeadRot(yaw);
        e.setItemInHand(hand,new ItemStack(Items.SHIELD));
        e.startUsingItem(hand);
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornOrdinaryShield(GameTestHelper t) {
        var d=new Duel(t);
        block(d.victim,InteractionHand.MAIN_HAND,90);
        var reserve=new ItemStack(Items.SHIELD);
        d.victim.setItemInHand(InteractionHand.OFF_HAND,reserve);
        d.draw();
        t.runAfterDelay(12,()->{
            t.assertTrue(d.victim.isBlocking() && d.victim.getLookAngle().x<-.9,"Shield was not raised toward caster");
            d.expect(12,100);
            d.confirm(d.id);
            t.assertTrue(!d.victim.isBlocking() && d.victim.getMainHandItem().isEmpty()
                    && d.victim.getOffhandItem()==reserve && reserve.getDamageValue()==0,
                    "Only the blocking main-hand shield should break");
            d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornShieldBackExposed(GameTestHelper t) {
        var d=new Duel(t);
        block(d.victim,InteractionHand.OFF_HAND,-90);
        d.draw();
        t.runAfterDelay(12,()->{
            t.assertTrue(d.victim.isBlocking() && d.victim.getLookAngle().x>.9,"Expected a raised but reversed shield");
            d.expect(12,76);
            t.assertTrue(d.victim.getOffhandItem().is(Items.SHIELD) && d.victim.getOffhandItem().getDamageValue()==0,
                    "A rear thrust should ignore the shield");
            d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornShieldTooLate(GameTestHelper t) {
        var d=new Duel(t);
        d.draw();
        t.runAfterDelay(11,()->block(d.victim,InteractionHand.MAIN_HAND,90));
        t.runAfterDelay(12,()->{
            t.assertTrue(d.victim.isUsingItem() && !d.victim.isBlocking(),"Expected vanilla block delay");
            d.expect(12,76);
        });
        t.runAfterDelay(22,()->{
            d.confirm(d.id);
            t.assertTrue(d.victim.getHealth()==76 && d.victim.getMainHandItem().is(Items.SHIELD)
                    && d.victim.getMainHandItem().getDamageValue()==0,"Late guard rewrote the verdict");
            d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornLuckBeforeCurse(GameTestHelper t) {
        var d=new Duel(t); block(d.victim,InteractionHand.OFF_HAND,90); d.draw();
        t.runAfterDelay(12,()->{
            d.victim.addEffect(new MobEffectInstance(MobEffects.LUCK,80));
            d.expect(12,100);
            t.assertTrue(d.victim.isBlocking() && d.victim.getOffhandItem().getDamageValue()==0,"Luck should spare the shield");
            d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornTotemSurvivesOneRealHit(GameTestHelper t) {
        var d=new Duel(t); d.draw();
        d.victim.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(Items.TOTEM_OF_UNDYING));
        t.runAfterDelay(12,()->{
            d.victim.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,200));
            d.victim.setHealth(16); d.expect(12,1);
            d.confirm(d.id);
            t.assertTrue(d.victim.isAlive() && d.victim.getOffhandItem().isEmpty()
                    && d.victim.getHealth()==1 && d.victim.getAbsorptionAmount()==0 && d.victim.getActiveEffects().isEmpty(),
                    "A shattered totem must leave one health with no effects");
            d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornKillBeforeTrace(GameTestHelper t) {
        var d=new Duel(t); d.draw();
        t.runAfterDelay(12,()->{
            d.victim.setHealth(16); d.expect(12,0);
            t.assertTrue(d.victim.isDeadOrDying(),"Damage waited for the visual trail");
            SpellNet.leave(d.p); d.confirm(d.id);
            d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornFriendlyBodyIntercepts(GameTestHelper t) {
        var d=new Duel(t,"thornAlly"); d.draw();
        t.runAfterDelay(12,()->{
            var ally=d.golem(1.5,0);
            var board=t.getLevel().getScoreboard();
            var team=board.addPlayerTeam("thorn_friend");
            try {
                board.addPlayerToTeam(d.p.getScoreboardName(),team);
                board.addPlayerToTeam(ally.getScoreboardName(),team);
                t.assertTrue(d.p.isAlliedTo(ally),"Missing team relationship");
                d.expect(12,100);
                t.assertTrue(ally.getHealth()==100,"Friendly bystander took damage");
            } finally { board.removePlayerTeam(team); ally.discard(); }
            d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornAllyAtSelectionAndOnTeamChange(GameTestHelper t) {
        var d=new Duel(t,"thornTeam");
        var board=t.getLevel().getScoreboard();
        var team=board.addPlayerTeam("thorn_switch");
        board.addPlayerToTeam(d.p.getScoreboardName(),team);
        board.addPlayerToTeam(d.victim.getScoreboardName(),team);
        SpellNet.handle(d.p,Action.GAE_BOLG_PRESS);
        t.assertTrue(SpellNet.thrustId(d.p)==0,"Marked a teammate");
        board.removePlayerFromTeam(d.victim.getScoreboardName(),team);
        d.draw();
        t.runAfterDelay(12,()->{
            try {
                board.addPlayerToTeam(d.victim.getScoreboardName(),team);
                t.assertTrue(d.p.isAlliedTo(d.victim),"Victim must actually be on the caster's team at T");
                d.expect(12,100);
            } finally { board.removePlayerTeam(team); }
            d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornBreakRangeCannotReacquire(GameTestHelper t) {
        var d=new Duel(t); d.draw();
        t.runAfterDelay(11,()->{ d.victim.setPos(d.origin.add(4,0,0)); SpellNet.afterTick(d.p); });
        t.runAfterDelay(12,()->{ d.victim.setPos(d.origin.add(3,0,0)); d.expect(12,100); d.finish(); });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornWallAtCommit(GameTestHelper t) {
        var d=new Duel(t); d.draw();
        t.runAfterDelay(12,()->{
            var pos=BlockPos.containing(d.origin.add(1,1,0));
            t.getLevel().setBlock(pos,Blocks.STONE.defaultBlockState(),18);
            try { d.expect(12,100); }
            finally { t.getLevel().removeBlock(pos,false); }
            d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornTurnAway(GameTestHelper t) {
        var d=new Duel(t); d.draw();
        t.runAfterDelay(12,()->{ d.p.setYRot(-60); d.expect(12,100); d.finish(); });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornInterruptedByHurt(GameTestHelper t) {
        var d=new Duel(t); d.draw();
        t.runAfterDelay(12,()->{ d.p.hurtTime=8; d.expect(12,100); d.finish(); });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornDisconnectedCannotFinish(GameTestHelper t) {
        var d=new Duel(t); d.draw();
        t.runAfterDelay(12,()->{ SpellNet.leave(d.p); d.expect(12,100); d.finish(); });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornSlotChangeAndReleaseCancel(GameTestHelper t) {
        var d=new Duel(t); d.draw();
        d.p.getInventory().selected=1;
        SpellNet.afterTick(d.p);
        d.p.getInventory().selected=0;
        t.runAfterDelay(12,()->d.expect(12,100));
        t.runAfterDelay(48,()->{d.draw(); SpellNet.handle(d.p,Action.CANCEL);});
        t.runAfterDelay(60,()->{ d.expect(12,100); d.finish(); });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornNoThrustBeforeImpact(GameTestHelper t) {
        var draw=GaeBolgMotion.draw(20);
        t.assertTrue(draw.pull()==1 && draw.trace()==0 && draw.drive()==0,"Warning disclosed a hit");
        for (int ms=0;ms<=540;ms++) {
            var hit=GaeBolgMotion.resolve(ms,true);
            var miss=GaeBolgMotion.resolve(ms,false);
            t.assertTrue(miss.trace()==0 && miss.drive()<=0,"Miss grew a trail");
            t.assertTrue(ms>100 || hit.trace()==0 && hit.drive()==0 && hit.pull()==1,"Impact frame lost");
            t.assertTrue(hit.drive()==0 || hit.trace()==1,"Arm moved before the third thorn");
        }
        t.assertTrue(GaeBolgMotion.resolve(168,true).trace()>0 && GaeBolgMotion.resolve(340,true).drive()==1
                && GaeBolgMotion.resolve(540,true).scale()==0,"Thrust never finished");
        t.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornDamageVetoAndNoRetry(GameTestHelper t) {
        var d=new Duel(t,"thornVeto");
        block(d.victim,InteractionHand.MAIN_HAND,90);
        t.assertTrue(!d.p.isCreative() && !d.p.getAbilities().instabuild,"Creative bypasses entity invulnerability");
        d.draw();
        t.runAfterDelay(12,()->{
            d.victim.setInvulnerable(true);
            d.expect(12,100);
            t.assertTrue(d.victim.isBlocking() && d.victim.getMainHandItem().getDamageValue()==0,"A veto is not a block");
            d.victim.setInvulnerable(false);
            d.confirm(d.id);
            t.assertTrue(d.victim.getHealth()==100,"A veto turned into deferred damage");
            d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornStepOffReticleNotOffLine(GameTestHelper t) {
        var d=new Duel(t); d.draw();
        t.runAfterDelay(11,()->d.victim.setPos(d.origin.add(3,0,.88)));
        t.runAfterDelay(12,()->{
            t.assertTrue(d.victim.getBoundingBox().minZ>d.p.getZ(),"Still under the crosshair");
            d.expect(12,76);
            var ally=d.golem(1.5,.44);
            d.confirm(d.id);
            t.assertTrue(ally.getHealth()==100,"Trail touched a late arrival");
            ally.discard(); d.finish();
        });
    }

    // Exercise real player PvP, spawn protection, shield geometry and a one-health resurrection.
    private static ServerPlayer survival(GameTestHelper t,Vec3 position,String name,float yaw) {
        var l=t.getLevel();
        var cookie=CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(),name),false);
        var p=new ServerPlayer(l.getServer(),l,cookie.gameProfile(),cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        l.getServer().getPlayerList().placeNewPlayer(connection,p,cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.setNoGravity(true);
        p.moveTo(position.x,position.y,position.z,yaw,9);
        p.getInventory().clearContent();
        return p;
    }

    private static void pvp(GameTestHelper t,boolean enabled) {
        t.getLevel().getServer().setPvpAllowed(enabled);
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg_duel",timeoutTicks=160)
    public static void thornSurvivalPvPAndLivingWard(GameTestHelper t) {
        var l=t.getLevel();
        var origin=Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(2,48,3)));
        var p=survival(t,origin,"thornCaster",-90);
        var q=survival(t,origin.add(3,0,0),"thornWard",90);
        boolean was=l.getServer().isPvpAllowed();
        SpellNet.handle(p,MindDial.hit(222,83).mode.select);
        SpellNet.handle(q,Action.SELECT_RHO_AIAS);
        SpellNet.handle(q,Action.WARD_PRESS);
        long[] ids=new long[3];
        t.runAfterDelay(65,()->{
            try {
                pvp(t,false);
                SpellNet.handle(p,Action.GAE_BOLG_PRESS);
                ids[0]=SpellNet.thrustId(p);
                pvp(t,true);
                SpellNet.handle(p,Action.GAE_BOLG_PRESS);
                ids[1]=SpellNet.thrustId(p);
            } catch (RuntimeException | Error e) { pvp(t,was); throw e; }
        });
        t.runAfterDelay(77,()->{
            try {
                SpellNet.confirmThrust(p,new GaeBolgSignal.Confirm(ids[1]));
                var shield=SpellNet.ward(q);
                t.assertTrue(!p.isCreative() && !q.isCreative() && ids[0]==0 && ids[1]>0,"PvP gating failed");
                t.assertTrue(q.getHealth()==20 && shield!=null && shield.mask()==WardGeometry.FULL && shield.struck()<0,
                        "Open living ward failed to stop a frontal thrust for free");
            } finally { pvp(t,was); }
        });
        t.runAfterDelay(113,()->{
            try {
                pvp(t,true);
                p.moveTo(origin.x+2,origin.y,origin.z,-90,18);
                q.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(Items.TOTEM_OF_UNDYING));
                SpellNet.handle(p,Action.GAE_BOLG_PRESS);
                ids[2]=SpellNet.thrustId(p);
            } catch (RuntimeException | Error e) { pvp(t,was); throw e; }
        });
        t.runAfterDelay(125,()->{
            try {
                q.setHealth(1);
                var token=new GaeBolgSignal.Confirm(ids[2]);
                SpellNet.confirmThrust(p,token);
                SpellNet.confirmThrust(p,token);
                var shield=SpellNet.ward(q);
                t.assertTrue(ids[2]>ids[1] && q.isAlive() && q.getHealth()==1 && q.getOffhandItem().isEmpty()
                        && q.getAbsorptionAmount()==0 && q.getActiveEffects().isEmpty(),
                        "Inside the ward the totem must save its owner exactly once");
                t.assertTrue(shield!=null && shield.mask()==WardGeometry.FULL && shield.struck()<0,"A layer took damage");
            } finally {
                pvp(t,was);
                SpellNet.leave(p); SpellNet.leave(q);
                l.getServer().getPlayerList().remove(p);
                l.getServer().getPlayerList().remove(q);
            }
            t.succeed();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg_shield_player",timeoutTicks=140)
    public static void thornShieldSurvivalOffhand(GameTestHelper t) {
        var l=t.getLevel();
        var origin=Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(2,48,3)));
        var p=survival(t,origin,"thornPike",-90);
        var q=survival(t,origin.add(3,0,0),"thornShield",90);
        var spare=new ItemStack(Items.TOTEM_OF_UNDYING);
        var shield=new ItemStack(Items.SHIELD);
        boolean was=l.getServer().isPvpAllowed();
        long[] token={0};
        SpellNet.handle(p,Action.SELECT_GAE_BOLG);
        t.runAfterDelay(64,()->{
            try {
                pvp(t,true);
                q.setYHeadRot(90);
                q.setItemInHand(InteractionHand.MAIN_HAND,spare);
                q.setItemInHand(InteractionHand.OFF_HAND,shield);
                q.startUsingItem(InteractionHand.OFF_HAND);
                SpellNet.handle(p,Action.GAE_BOLG_PRESS);
                token[0]=SpellNet.thrustId(p);
            } catch (RuntimeException | Error e) { pvp(t,was); throw e; }
        });
        // EmbeddedChannel isn't in the server's connection tick list. Advance the
        // defender's vanilla item-use clock once per tick, including the shield delay.
        for (int i=65;i<76;i++) t.runAfterDelay(i,q::doTick);
        t.runAfterDelay(76,()->{
            try {
                t.assertTrue(token[0]>0,"No thrust at "+p.position()+" toward "+q.position()+" look "+p.getLookAngle());
                t.assertTrue(q.getTicksUsingItem()>=5 && q.isBlocking() && q.getUseItem()==shield,
                        "No live survival shield after "+q.getTicksUsingItem()+" ticks, using "+q.getUseItem());
                int n=q.getStats().getValue(net.minecraft.stats.Stats.ITEM_BROKEN,Items.SHIELD);
                var packet=new GaeBolgSignal.Confirm(token[0]);
                SpellNet.confirmThrust(p,packet);
                SpellNet.confirmThrust(p,packet);
                t.assertTrue(q.getHealth()==20 && q.getMainHandItem()==spare && spare.is(Items.TOTEM_OF_UNDYING)
                        && q.getOffhandItem().isEmpty() && !q.isBlocking(),"Shield did not save its owner");
                t.assertTrue(q.getStats().getValue(net.minecraft.stats.Stats.ITEM_BROKEN,Items.SHIELD)==n+1,
                        "Missing or duplicated break event");
            } finally {
                pvp(t,was);
                SpellNet.leave(p); SpellNet.leave(q);
                l.getServer().getPlayerList().remove(p);
                l.getServer().getPlayerList().remove(q);
            }
            t.succeed();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornWireAndWheel(GameTestHelper t) {
        for (var seal:MindDial.Seal.values())
            t.assertTrue(MindDial.hit(seal.x,seal.y)==seal,"Lost wheel entry "+seal);
        for (int i=-12;i<12;i++) for (int j=-12;j<12;j++)
            t.assertTrue(MindDial.hit(222+i+.5,83+j+.5)==MindDial.Seal.GAE_BOLG,"Missing hot spot pixel");
        for (var kind:GaeBolgSignal.Result.values()) {
            var s=new GaeBolgSignal(325685,735,12,2223,2236,kind,new Vec3(4,5,6),new Vec3(-2,5,88));
            var b=new FriendlyByteBuf(Unpooled.buffer());
            try {
                GaeBolgSignal.CODEC.encode(b,s);
                t.assertTrue(s.equals(GaeBolgSignal.CODEC.decode(b)) && !b.isReadable(),"Verdict wire drift "+kind);
            } finally { b.release(); }
        }
        t.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornTargetGoneAndModeChange(GameTestHelper t) {
        var d=new Duel(t);
        d.draw();
        t.runAfterDelay(12,()->{
            SpellNet.handle(d.p,Action.SELECT_CLEAVE);
            d.expect(12,100);
            SpellNet.handle(d.p,Action.SELECT_GAE_BOLG);
        });
        t.runAfterDelay(48,d::draw);
        t.runAfterDelay(60,()->{
            d.victim.discard();
            var replacement=d.golem(3,0);
            d.confirm(d.id);
            t.assertTrue(SpellNet.thrustId(d.p)==0 && replacement.getHealth()==100,"Retargeted a replacement body");
            replacement.discard(); d.finish();
        });
    }

    private static void raise(Duel d) {
        d.p.setShiftKeyDown(true);
        d.draw();
        d.p.setShiftKeyDown(false);
    }

    private static void throwAtShields(GameTestHelper t,int hold) {
        // Keep both flanks inside the ticking arena so shields get all eight warm-up ticks.
        var d=new Duel(t,null,6);
        d.victim.setPos(d.origin.add(7,0,0));
        var front=d.golem(6,4);
        var back=d.golem(6,-4);
        back.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(Items.TOTEM_OF_UNDYING));
        var spare=new ItemStack(Items.TOTEM_OF_UNDYING);
        d.victim.setItemInHand(InteractionHand.MAIN_HAND,spare);
        raise(d);
        t.runAfterDelay(hold-8,()->{
            block(d.victim,InteractionHand.OFF_HAND,90);
            // Both face -Z. The blast comes from -Z for only one of them.
            block(front,InteractionHand.MAIN_HAND,180);
            block(back,InteractionHand.MAIN_HAND,180);
        });
        t.runAfterDelay(hold,()->{
            t.assertTrue(d.victim.isBlocking() && front.isBlocking() && back.isBlocking(),"Missing raised shields");
            d.expect(hold,100);
            t.assertTrue(d.victim.getOffhandItem().is(Items.SHIELD),"Shield spent before projectile arrival");
        });
        t.runAfterDelay(hold+15,()->{
            t.assertTrue(d.victim.getHealth()==100 && d.victim.getOffhandItem().isEmpty()
                    && d.victim.getMainHandItem()==spare && spare.is(Items.TOTEM_OF_UNDYING),
                    "Shield failed on direct hit, splash reapplied or totem consumed");
            t.assertTrue(front.getHealth()==100 && front.getMainHandItem().isEmpty(),
                    "Splash should consume the shield facing the explosion");
            t.assertTrue(back.getHealth()<100 && back.getMainHandItem().is(Items.SHIELD)
                    && back.getMainHandItem().getDamageValue()==0,"Rear blast or protection leaked across targets");
            front.discard(); back.discard(); d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg_hurl")
    public static void thornThrowTotemDirectOnly(GameTestHelper t) {
        var d=new Duel(t);
        d.victim.setPos(d.origin.add(7,0,0));
        var side=d.golem(6,4);
        var reserve=new ItemStack(Items.TOTEM_OF_UNDYING);
        d.victim.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.TOTEM_OF_UNDYING));
        d.victim.setItemInHand(InteractionHand.OFF_HAND,reserve);
        side.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(Items.TOTEM_OF_UNDYING));
        raise(d);
        t.runAfterDelay(12,()->{
            d.expect(12,100);
            d.victim.setHealth(16);
            d.victim.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,200));
            side.setHealth(16);
        });
        t.runAfterDelay(24,()->{
            t.assertTrue(d.victim.getHealth()==1 && d.victim.getAbsorptionAmount()==0 && d.victim.getActiveEffects().isEmpty()
                    && d.victim.getMainHandItem().isEmpty() && d.victim.getOffhandItem()==reserve
                    && reserve.is(Items.TOTEM_OF_UNDYING),"Direct throw must shatter just one totem");
            t.assertTrue(side.isAlive() && side.getOffhandItem().isEmpty() && side.hasEffect(MobEffects.REGENERATION)
                    && side.getAbsorptionAmount()>0,"Splash must keep vanilla totem effects");
            side.discard(); d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg")
    public static void thornNonLethalLeavesTotem(GameTestHelper t) {
        var d=new Duel(t);
        d.victim.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.TOTEM_OF_UNDYING));
        d.draw();
        t.runAfterDelay(12,()->{
            d.victim.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,200));
            d.expect(12,76);
            t.assertTrue(d.victim.getMainHandItem().is(Items.TOTEM_OF_UNDYING) && d.victim.hasEffect(MobEffects.FIRE_RESISTANCE),
                    "Nonlethal damage must not trigger death protection");
            d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg_hurl")
    public static void thornShieldStopsBaseThrow(GameTestHelper t) { throwAtShields(t,12); }

    @GameTest(template="arena",batch="cleavetime_gaebolg_peak",timeoutTicks=270)
    public static void thornShieldStopsPeakThrow(GameTestHelper t) { throwAtShields(t,199); }

    @GameTest(template="arena",batch="cleavetime_gaebolg_hurl")
    public static void thornHurlLockedOnPressAndSingleBlast(GameTestHelper t) {
        var d=new Duel(t);
        d.victim.setPos(d.origin.add(7,0,0));
        var side=d.golem(6.5,4.7);
        raise(d);
        t.runAfterDelay(12,()->{
            d.expect(12,100);
            d.confirm(d.id);
            SpellNet.handle(d.p,Action.CANCEL);
            t.assertTrue(SpellNet.thrustId(d.p)==0 && side.getHealth()==100,"Throw hit on confirm");
        });
        t.runAfterDelay(14,()->t.assertTrue(d.victim.getHealth()==100,"Skipped overhand windup"));
        t.runAfterDelay(24,()->{
            t.assertTrue(d.victim.getHealth()==64 && side.getHealth()<80 && side.getHealth()>77,
                    "Expected one direct impact and one full-strength impact on the second rank");
            side.discard(); d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg_hurl")
    public static void thornHurlDodgeAndLateCover(GameTestHelper t) {
        var d=new Duel(t);
        d.victim.setPos(d.origin.add(7,0,0));
        var back=d.golem(8.4,0);
        raise(d);
        var wall=BlockPos.containing(d.origin.add(5,1,0));
        t.runAfterDelay(23,()->d.expect(23,100));
        t.runAfterDelay(24,()->{
            d.victim.setPos(d.origin.add(7,0,4));
            t.getLevel().setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
        });
        t.runAfterDelay(36,()->{
            try {
                t.assertTrue(d.victim.getHealth()==100 && back.getHealth()==100,"Homing or blast through cover");
                t.assertTrue(t.getLevel().getBlockState(wall).is(Blocks.STONE),"Destructive throw");
            } finally { t.getLevel().setBlockAndUpdate(wall,Blocks.AIR.defaultBlockState()); }
            back.discard(); d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg_hurl")
    public static void thornHurlAllyStopsBeforeBurst(GameTestHelper t) {
        var d=new Duel(t,"thornHurl");
        d.victim.setPos(d.origin.add(6,0,0));
        var blocker=d.golem(4.1,0);
        var board=t.getLevel().getScoreboard();
        var team=board.addPlayerTeam("thorn_hurl");
        board.addPlayerToTeam(d.p.getScoreboardName(),team);
        board.addPlayerToTeam(blocker.getScoreboardName(),team);
        raise(d);
        t.runAfterDelay(12,()->d.expect(12,100));
        t.runAfterDelay(24,()->{
            try {
                t.assertTrue(d.p.isAlliedTo(blocker) && d.victim.getHealth()==100 && blocker.getHealth()==100,
                        "Friendly interception damaged or splashed through a teammate");
            } finally { board.removePlayerTeam(team); }
            blocker.discard(); d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg_hurl",timeoutTicks=120)
    public static void thornHurlPeelsWardAndStops(GameTestHelper t) {
        var d=new Duel(t);
        d.victim.setPos(d.origin.add(8,0,0));
        var guard=d.player(8,1.3,90);
        SpellNet.handle(guard,Action.SELECT_RHO_AIAS);
        SpellNet.handle(guard,Action.WARD_PRESS);
        t.runAfterDelay(50,()->raise(d));
        t.runAfterDelay(62,()->d.expect(12,100));
        t.runAfterDelay(84,()->{
            var ward=SpellNet.ward(guard);
            t.assertTrue(ward!=null && ward.mask()==1 && ward.hitLayer()==0 && d.victim.getHealth()==100,
                    "Expected the inner membrane to survive with no damage behind it");
            SpellNet.leave(guard); guard.discard(); d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg_hurl")
    public static void thornHurlCancelBeforeRelease(GameTestHelper t) {
        var d=new Duel(t);
        raise(d);
        t.runAfterDelay(12,()->{
            SpellNet.handle(d.p,Action.CANCEL);
            d.confirm(d.id);
        });
        t.runAfterDelay(28,()->{
            t.assertTrue(SpellNet.thrustId(d.p)==0 && d.victim.getHealth()==100,"Cancelled throw escaped");
            d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg_charge",timeoutTicks=100)
    public static void thornHurlContinuesPastThrustWindow(GameTestHelper t) {
        var d=new Duel(t);
        d.victim.setPos(d.origin.add(7,0,0));
        raise(d);
        t.runAfterDelay(24,()->t.assertTrue(SpellNet.thrustId(d.p)==d.id,"Lost charged throw at thrust cutoff"));
        t.runAfterDelay(32,()->{ d.expect(32,100); d.confirm(d.id); });
        t.runAfterDelay(41,()->{
            t.assertTrue(Math.abs(d.victim.getHealth()-10)<.001,"Expected a single 2.5x projectile");
            d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg_peak",timeoutTicks=300)
    public static void thornHurlPeakHeldThenReleased(GameTestHelper t) {
        var d=new Duel(t);
        d.victim.setPos(d.origin.add(7,0,0));
        var row=d.golem(6,12);
        var beyond=d.golem(6,19);
        raise(d);
        t.runAfterDelay(199,()->t.assertTrue(SpellNet.thrustId(d.p)==d.id,"Peak auto-fired"));
        t.runAfterDelay(233,()->d.expect(233,100));
        t.runAfterDelay(246,()->{
            t.assertTrue(!d.victim.isAlive() && !row.isAlive() && beyond.getHealth()==100,
                    "Expected capped anti-army blast, wrong footprint or timing");
            row.discard(); beyond.discard(); d.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_gaebolg_tag")
    public static void thornHurlPowerOnEveryContact(GameTestHelper t) {
        for(int n:new int[]{12,24,32,198,199,201,350}) {
            int tag=GaeBolgSignal.throwTag(n);
            double expected=Math.min(15,1+(n-12)*.075);
            for(var kind:new GaeBolgSignal.Result[]{GaeBolgSignal.Result.HURL,GaeBolgSignal.Result.REND,
                    GaeBolgSignal.Result.PARRY,GaeBolgSignal.Result.BURST}) {
                var msg=new GaeBolgSignal(888,12,tag,77,77+n+15,kind,Vec3.ZERO,new Vec3(12,2,-8));
                var buf=new FriendlyByteBuf(Unpooled.buffer());
                try {
                    GaeBolgSignal.CODEC.encode(buf,msg);
                    var got=GaeBolgSignal.CODEC.decode(buf);
                    t.assertTrue(msg.equals(got) && got.thrown() && Math.abs(got.power()-expected)<.0001
                            && !buf.isReadable(),"Flight changed stored power at "+n);
                } finally { buf.release(); }
            }
        }
        t.succeed();
    }
}
