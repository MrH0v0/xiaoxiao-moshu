package dev.cleavetime.net;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.fold.FoldField;
import dev.cleavetime.fold.FoldDistance;
import dev.cleavetime.fold.FoldSpell;
import dev.cleavetime.net.SpellNet.Action;
import io.netty.buffer.Unpooled;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class FoldGameTests {
    private static final class Mine implements AutoCloseable {
        final GameTestHelper test;
        final ServerPlayer player;
        final Vec3 feet;
        final List<Entity> entities = new ArrayList<>();
        final List<BlockPos> placed = new ArrayList<>();

        Mine(GameTestHelper test, int height) {
            this(test,height,false);
        }

        Mine(GameTestHelper test, int height, boolean centerWalkers) {
            this.test = test;
            player = test.makeMockServerPlayerInLevel();
            player.setGameMode(GameType.CREATIVE);
            player.getInventory().setItem(0,ItemStack.EMPTY);
            player.getInventory().selected = 0;
            BlockPos anchor = test.absolutePos(new BlockPos(3,height,3));
            if (centerWalkers) {
                // All three MoveControls must live in the entity-ticking test chunk even at a chunk border.
                var chunk = new net.minecraft.world.level.ChunkPos(anchor);
                anchor = new BlockPos(chunk.getMinBlockX()+7,anchor.getY(),chunk.getMinBlockZ()+8);
            }
            feet = Vec3.atBottomCenterOf(anchor);
            player.moveTo(feet.x,feet.y,feet.z,-90,0);
            for (int x=-6; x<=8; x++) for (int z=-1; z<=1; z++) block(x,-1,z);
        }

        void block(int x, int y, int z) {
            BlockPos at = BlockPos.containing(feet).offset(x,y,z);
            test.getLevel().setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());
            placed.add(at);
        }

        <T extends Mob> T mob(EntityType<T> type,double x,double y,double z) {
            T e = type.create(test.getLevel());
            e.setNoAi(true);
            e.setNoGravity(true);
            e.setPos(feet.add(x,y,z));
            test.getLevel().addFreshEntity(e);
            entities.add(e);
            return e;
        }

        void act(Action action) { SpellNet.handle(player, action); }
        FoldField field() {
            return FoldField.in(test.getLevel()).stream().filter(f->f.owner().equals(player.getUUID())).findFirst().orElse(null);
        }
        @Override public void close() {
            FoldSpell.dispel(player);
            entities.forEach(Entity::discard);
            placed.forEach(p -> test.getLevel().removeBlock(p,false));
            player.discard();
        }
    }

    @GameTest(template="arena",batch="cleavetime_fold")
    public static void singleFoldAcquiresAfterPressingOnEmptySpace(GameTestHelper test) {
        try (var mine=new Mine(test,24,true)) {
            var target=mine.mob(EntityType.ZOMBIE,0,0,6);
            mine.act(Action.SELECT_FOLD);
            mine.act(Action.FOLD_PRESS);
            test.assertTrue(SpellNet.state(mine.player).aiming() && mine.field()==null,
                    "An empty initial ray cancelled the hold");
            mine.player.setYRot(0);
            mine.act(Action.FOLD_RELEASE);
            test.assertTrue(mine.field()!=null && mine.field().targets().containsKey(target.getId()),
                    "Moving the crosshair onto a target did not acquire it");
            test.succeed();
        }
    }

    @GameTest(template="arena",batch="cleavetime_fold")
    public static void singleFoldUsesOnlyTheReleaseRay(GameTestHelper test) {
        try (var mine=new Mine(test,246,true)) {
            var start=mine.mob(EntityType.ZOMBIE,6,0,0);
            var end=mine.mob(EntityType.ZOMBIE,0,0,6);
            mine.act(Action.SELECT_FOLD);
            mine.act(Action.FOLD_PRESS);
            mine.player.setYRot(90);
            mine.act(Action.FOLD_RELEASE);
            test.assertTrue(mine.field()==null && !SpellNet.state(mine.player).aiming(),
                    "Releasing over empty space kept the original target");
            mine.player.setYRot(-90);
            mine.act(Action.FOLD_PRESS);
            mine.player.setYRot(0);
            mine.act(Action.FOLD_RELEASE);
            test.assertTrue(mine.field()!=null && mine.field().targets().containsKey(end.getId())
                    && !mine.field().targets().containsKey(start.getId()),"Release kept the stale initial ray");
            test.succeed();
        }
    }

    @GameTest(template="arena",batch="cleavetime_fold")
    public static void foldSwitchDuringHoldKeepsTheGesture(GameTestHelper test) {
        try (var mine=new Mine(test,260,true)) {
            mine.mob(EntityType.ZOMBIE,6,0,0);
            mine.act(Action.SELECT_FOLD); mine.act(Action.FOLD_PRESS);
            mine.act(Action.SELECT_FOLD_AUTO);
            test.assertTrue(SpellNet.state(mine.player).aiming() && mine.field()==null,
                    "Switching fold mode cancelled the ongoing hold");
            mine.player.setYRot(90);
            mine.act(Action.FOLD_RELEASE);
            test.assertTrue(mine.field()!=null && mine.field().automatic(),"New mode was not used on release");
            mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
            mine.act(Action.FOLD_PRESS); mine.act(Action.SELECT_FOLD);
            mine.act(Action.FOLD_RELEASE);
            test.assertTrue(mine.field()==null,"Empty single release silently used automatic mode");
            test.succeed();
        }
    }

    @GameTest(template="arena",batch="cleavetime_fold",timeoutTicks=230)
    public static void liveFoldSwitchKeepsAnchorAndDeadline(GameTestHelper test) {
        var mine=new Mine(test,274,true);
        var front=mine.mob(EntityType.ZOMBIE,6,0,0);
        var side=mine.mob(EntityType.ZOMBIE,0,0,6);
        mine.act(Action.SELECT_FOLD); mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
        var first=mine.field();
        long start=first.opened();
        test.assertTrue(first.remainingTicks(start)==200 && first.remainingTicks(start+100)==100
                && first.remainingTicks(start+180)==20 && first.remainingTicks(start+199)==1
                && first.remainingTicks(start+200)==0
                && first.closing(false).remainingTicks(start)==0 && first.closing(true).remainingTicks(start)==0,
                "Visible countdown disagrees with the field deadline");
        test.runAfterDelay(130, () -> {
            test.assertTrue(FoldField.active(mine.player)!=null,"Single fold expired before the late mode switch");
            mine.player.setPos(mine.feet.add(0,0,1));
            mine.act(Action.SELECT_FOLD_AUTO);
            var multiple=mine.field();
            test.assertTrue(multiple!=null && multiple.automatic() && multiple.opened()==first.opened()
                    && multiple.origin().equals(first.origin()) && multiple.targets().size()==2,
                    "Changing an open field lost the original anchor, time or new target");
            test.assertTrue(FoldField.active(mine.player)==multiple
                    && multiple.remainingTicks(test.getLevel().getGameTime())==first.remainingTicks(test.getLevel().getGameTime()),
                    "Displayed time restarted on a mode switch");
            mine.player.setYRot(90);
            mine.act(Action.SELECT_FOLD);
            test.assertTrue(mine.field().automatic() && SpellNet.state(mine.player).mode()==SpellNet.Mode.FOLD_AUTO,
                    "Empty quick switch dropped a working automatic field");
            mine.player.setYRot(0);
            mine.act(Action.SELECT_FOLD);
            var single=mine.field();
            test.assertTrue(!single.automatic() && single.opened()==first.opened() && single.origin().equals(first.origin())
                    && single.targets().containsKey(side.getId()) && !single.targets().containsKey(front.getId()),
                    "A live single switch failed to narrow the existing field");
        });
        test.runAfterDelay(199, () -> test.assertTrue(FoldField.active(mine.player)!=null,
                "Switching modes shortened the ten-second field"));
        test.runAfterDelay(202, () -> {
            try {
                test.assertTrue(mine.field()==null && FoldField.active(mine.player)==null,"Quick switching extended the original ten seconds");
                mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
                test.assertTrue(mine.field()!=null,"Expired field swallowed the next cast");
                test.succeed();
            } finally { mine.close(); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_fold")
    public static void foldNeverRescalesItsCastersMovement(GameTestHelper test) {
        try (var mine=new Mine(test,290,true)) {
            mine.mob(EntityType.ZOMBIE,6,0,0);
            for(var mode:List.of(Action.SELECT_FOLD,Action.SELECT_FOLD_AUTO)) {
                mine.act(mode); mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
                for (boolean sprint:List.of(false,true)) {
                    mine.player.setSprinting(sprint);
                    for(var step:List.of(new Vec3(-.25,0,0),new Vec3(.3,0,0),new Vec3(-.2,.12,.1))) {
                        mine.player.setPos(mine.feet);
                        mine.player.move(MoverType.SELF,step);
                        test.assertTrue(mine.player.position().distanceTo(mine.feet.add(step))<1e-5,
                                "Own field altered caster movement "+mode+" sprint="+sprint+" step="+step);
                    }
                }
                mine.player.setPos(mine.feet);
                mine.player.setSprinting(false);
                mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
            }
            test.succeed();
        }
    }

    @GameTest(template="arena",batch="cleavetime_fold")
    public static void foldOneTargetChangesTheRoadForEveryTraveler(GameTestHelper test) {
        try (var mine=new Mine(test,44)) {
            var target=mine.mob(EntityType.ZOMBIE,6,0,0);
            mine.mob(EntityType.ZOMBIE,3,0,4);
            mine.act(Action.SELECT_FOLD);
            mine.act(Action.FOLD_PRESS);
            test.assertTrue(SpellNet.state(mine.player).aiming() && mine.field()==null,"Locking moved space before release");
            mine.act(Action.FOLD_RELEASE);
            var field=mine.field();
            test.assertTrue(field!=null && field.ends().size()==1 && field.retreat()!=null,"Single cast did not isolate the selected path");
            Vec3 feet = target.position();
            target.move(MoverType.SELF,new Vec3(-1,0,0));
            test.assertTrue(target.position().equals(feet),"A selected target slid across the mine floor");
            target.hurtTime = 6;
            target.move(MoverType.SELF,new Vec3(-.3,0,0));
            test.assertTrue(target.position().equals(feet),"A hurt target advanced on the caster");
            target.move(MoverType.SELF,new Vec3(.3,0,0));
            test.assertTrue(target.getX()>feet.x+.29,"The fold swallowed outward knockback");
            var passer=mine.mob(EntityType.PIG,3,0,0);
            passer.move(MoverType.SELF,new Vec3(-1,0,0));
            test.assertTrue(Math.abs(passer.getX()-mine.feet.x-2.8)<.005,"Bystander did not share the road");
            var inside=EntityType.MINECART.create(test.getLevel());
            var outside=EntityType.MINECART.create(test.getLevel());
            for (var cart : List.of(inside,outside)) {
                cart.setPos(mine.feet.add(4,.2,cart==inside ? .8 : 6));
                cart.setNoGravity(true);
                cart.setDeltaMovement(-.4,0,0);
                test.getLevel().addFreshEntity(cart);
                mine.entities.add(cart);
                cart.tick();
            }
            double ordinary=mine.feet.x+4-outside.getX(), folded=mine.feet.x+4-inside.getX();
            test.assertTrue(ordinary>.1 && Math.abs(ordinary-5*folded)<.005,"A moving minecart did not share the fivefold distance");
            mine.player.move(MoverType.SELF,new Vec3(-1,0,0));
            test.assertTrue(Math.abs(mine.player.getX()-mine.feet.x+1)<.005,"The caster lurched down the short road");
            passer.setPos(mine.feet);
            passer.move(MoverType.SELF,new Vec3(-1,0,0));
            test.assertTrue(Math.abs(passer.getX()-mine.feet.x+5)<.005,"Short road lost its fivefold compression for travelers");
            passer.move(MoverType.SELF,new Vec3(-1,0,0));
            test.assertTrue(Math.abs(passer.getX()-mine.feet.x+6)<.005,"Compression leaked beyond the short lane");
            var buf=new FriendlyByteBuf(Unpooled.buffer());
            try {
                FoldField.CODEC.encode(buf,field);
                test.assertTrue(field.equals(FoldField.CODEC.decode(buf)),"Visible paths and server paths differ on the wire");
                var normal=field.closing(false);
                var returned=field.closing(true);
                FoldField.CODEC.encode(buf,normal);
                FoldField.CODEC.encode(buf,returned);
                test.assertTrue(normal.opened()!=returned.opened() && !normal.live(0) && !returned.live(0)
                        && normal.equals(FoldField.CODEC.decode(buf)) && returned.equals(FoldField.CODEC.decode(buf))
                        && !buf.isReadable(),"Client cannot distinguish closing from Star Return");
            } finally { buf.release(); }
            mine.act(Action.FOLD_PRESS);
            mine.act(Action.FOLD_RELEASE);
            test.assertTrue(mine.field()==null,"Tapping an open field recast it instead of closing it");
            test.succeed();
        }
    }

    @GameTest(template="arena",batch="cleavetime_fold")
    public static void foldedArrowUsesTheSameRayAndTheShortExitKeepsCollision(GameTestHelper test) {
        try (var mine=new Mine(test,64)) {
            mine.mob(EntityType.ZOMBIE,7,0,0);
            mine.act(Action.SELECT_FOLD); mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
            var arrow=EntityType.ARROW.create(test.getLevel());
            arrow.setNoGravity(true);
            arrow.setPos(mine.feet.add(4,1,0));
            arrow.setDeltaMovement(-1,0,0);
            test.getLevel().addFreshEntity(arrow);
            mine.entities.add(arrow);
            arrow.tick(); arrow.tick();
            test.assertTrue(Math.abs(arrow.getX()-mine.feet.x-3.602)<.005 && Math.abs(arrow.getDeltaMovement().x+.9801)<.005,
                    "Arrow must fly the longer path without repeatedly damping its stored velocity");
            mine.block(-3,0,0);
            mine.block(-3,1,0);
            var traveler=mine.mob(EntityType.PIG,0,0,0);
            traveler.move(MoverType.SELF,new Vec3(-1,0,0));
            double moved=mine.feet.x-traveler.getX();
            test.assertTrue(moved>1.9 && moved<2.5,"New obstruction was skipped by compressed travel");
            traveler.discard();
            mine.player.setPos(mine.feet.add(0,0,4));
            var backArrow=EntityType.ARROW.create(test.getLevel());
            backArrow.setNoGravity(true); backArrow.setPos(mine.feet.add(-.4,1,0));
            backArrow.setDeltaMovement(-1,0,0);
            test.getLevel().addFreshEntity(backArrow); mine.entities.add(backArrow);
            backArrow.tick();
            test.assertTrue(Math.abs(backArrow.getX()-(mine.feet.x-2.45))<.06,
                    "Arrow sweep on short path stopped at relative x=" + (backArrow.getX()-mine.feet.x));
            test.succeed();
        }
    }

    // The walker fixtures also snap to chunk centers. Their hostile mobs can be
    // six blocks above this empty field, inside the 16-block targeting radius.
    @GameTest(template="arena",batch="cleavetime_fold_empty")
    public static void automaticFoldSuspendsIncomingFlightAndReleasesIt(GameTestHelper test) {
        try (var mine=new Mine(test,142,true)) {
            var level=test.getLevel();
            var witness=mine.mob(EntityType.PIG,1,0,0);
            var outside=mine.mob(EntityType.PIG,5,0,0);
            mine.act(Action.SELECT_FOLD_AUTO); mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
            FoldField field=mine.field();
            test.assertTrue(field.automatic() && field.targets().isEmpty(),"Unoccupied all-direction field did not open");
            Vec3 center=field.origin();
            var arrow=EntityType.ARROW.create(level);
            var data=arrow.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            data.putByte("PierceLevel",(byte)2);
            arrow.load(data);
            float health=witness.getHealth(), outerHealth=outside.getHealth();
            var snow=EntityType.SNOWBALL.create(level);
            var fireball=EntityType.SMALL_FIREBALL.create(level);
            var trident=EntityType.TRIDENT.create(level);
            var shots=List.of(arrow,snow,fireball,trident);
            var from=List.of(new Vec3(9,0,0),new Vec3(0,0,-6),new Vec3(0,6,0),new Vec3(-6,0,0));
            for (int i=0;i<shots.size();i++) {
                var shot=shots.get(i);
                shot.setPos(center.add(from.get(i)));shot.setNoGravity(true);
                shot.setDeltaMovement(from.get(i).reverse().scale(1.4));
                level.addFreshEntity(shot);mine.entities.add(shot);
                level.tickNonPassenger(shot);
                Vec3 retained=shot.getDeltaMovement();
                for (int tick=0;tick<7;tick++) level.tickNonPassenger(shot);
                test.assertTrue(shot.isAlive() && Math.abs(shot.position().distanceTo(center)-3)<.005,
                        "Fast incoming "+shot.getType()+" crossed the folded space");
                test.assertTrue(shot.getDeltaMovement().distanceTo(retained)<1e-5 && retained.length()>from.get(i).length(),
                        "Suspension consumed the projectile's flight velocity");
            }
            test.assertTrue(outside.getHealth()<outerHealth && witness.getHealth()==health,
                    "A piercing shot must hit a nearer creature and still stop before the one inside");
            mine.act(Action.FOLD_PRESS);mine.act(Action.FOLD_RELEASE);
            level.tickNonPassenger(arrow);
            test.assertTrue(witness.getHealth()<health,"Released flight failed to resume its native entity hit");
            test.succeed();
        }
    }

    @GameTest(template="arena",batch="cleavetime_fold")
    public static void foldFlightRespectsDirectionAndEarlierImpacts(GameTestHelper test) {
        try (var mine=new Mine(test,159,true)) {
            var level=test.getLevel();
            mine.mob(EntityType.ZOMBIE,7,0,0);
            mine.act(Action.SELECT_FOLD);mine.act(Action.FOLD_PRESS);mine.act(Action.FOLD_RELEASE);
            Vec3 center=mine.field().origin();
            var incoming=EntityType.SNOWBALL.create(level);
            var side=EntityType.SNOWBALL.create(level);
            var outgoing=EntityType.SNOWBALL.create(level);
            var blocked=EntityType.SNOWBALL.create(level);
            var shots=List.of(incoming,side,outgoing,blocked);
            var from=List.of(new Vec3(5,0,0),new Vec3(0,0,5),new Vec3(1,0,0),new Vec3(6,0,0));
            var steps=List.of(new Vec3(-3,0,0),new Vec3(0,0,-3),new Vec3(3,0,0),new Vec3(-5,0,0));
            for (int i=0;i<shots.size();i++) {
                var shot=shots.get(i);
                shot.setPos(center.add(from.get(i)));shot.setDeltaMovement(steps.get(i));shot.setNoGravity(true);
                level.addFreshEntity(shot);mine.entities.add(shot);
                if (shot==blocked) mine.block(4,0,0);
                level.tickNonPassenger(shot);
            }
            test.assertTrue(incoming.isAlive() && Math.abs(incoming.getX()-center.x-3)<.005,"Single selected lane let a shot through");
            test.assertTrue(side.isAlive() && Math.abs(side.getZ()-center.z-2)<.005,"Single mode blocked an unrelated direction");
            test.assertTrue(outgoing.isAlive() && Math.abs(outgoing.getX()-center.x-4)<.005,"Field caught an outgoing shot");
            test.assertTrue(blocked.isRemoved(),"A terrain impact before the fold was skipped");
            test.succeed();
        }
    }

    @GameTest(template="arena",batch="cleavetime_fold")
    public static void starReturnReversesOnlySuspendedIncomingShots(GameTestHelper test) {
        try (var mine=new Mine(test,184,true)) {
            var level=test.getLevel();
            var sender=mine.mob(EntityType.PIG,-4,0,4);
            mine.act(Action.SELECT_FOLD_AUTO); mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
            var origin=mine.field().origin();
            var held=List.of(EntityType.ARROW.create(level),EntityType.TRIDENT.create(level),
                    EntityType.SMALL_FIREBALL.create(level),EntityType.SNOWBALL.create(level));
            var routes=List.of(new Vec3(5,0,1),new Vec3(-5,0,0),new Vec3(0,5,0),new Vec3(0,0,5));
            var points=new ArrayList<Vec3>();
            var velocities=new ArrayList<Vec3>();
            for (int i=0;i<held.size();i++) {
                var shot=held.get(i);
                shot.setOwner(sender);
                shot.setPos(origin.add(routes.get(i)));
                shot.setNoGravity(true);
                shot.setDeltaMovement(routes.get(i).scale(-.57));
                level.addFreshEntity(shot);
                mine.entities.add(shot);
                for(int j=0;j<4;j++) level.tickNonPassenger(shot);
                test.assertTrue(Math.abs(shot.position().distanceTo(origin)-3)<.005,"Missing held shot "+i);
                points.add(shot.position());
                velocities.add(shot.getDeltaMovement());
            }
            var own=EntityType.SNOWBALL.create(level);
            own.setOwner(mine.player);
            var next=EntityType.SNOWBALL.create(level);
            for (var shot:List.of(own,next)) {
                shot.setPos(origin.add(0,0,-3));
                shot.setDeltaMovement(0,0,1.5);
                level.addFreshEntity(shot);
                mine.entities.add(shot);
            }
            level.tickNonPassenger(own);
            var ownSpeed=own.getDeltaMovement();
            mine.player.setShiftKeyDown(true);
            mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
            test.assertTrue(mine.field()==null && !SpellNet.state(mine.player).aiming(),"Star Return left a pending cast");
            test.assertTrue(own.getDeltaMovement().equals(ownSpeed) && next.getDeltaMovement().z==1.5,
                    "A caster-owned or never-suspended projectile was turned");
            for (int i=0;i<held.size();i++) {
                var shot=held.get(i);
                test.assertTrue(level.getEntity(shot.getId())==shot && shot.getOwner()==sender && shot.position().equals(points.get(i)),
                        "Star Return replaced, stole or moved shot "+i);
                test.assertTrue(shot.getDeltaMovement().distanceTo(velocities.get(i).reverse())<1e-7,
                        "Star Return did not reverse the held velocity of shot "+i);
                level.tickNonPassenger(shot);
                test.assertTrue(shot.position().distanceTo(origin)>4,"Shot did not leave the closed field "+i);
            }
            test.succeed();
        }
    }

    @GameTest(template="arena",batch="cleavetime_fold")
    public static void singleStarReturnHonorsTheSelectedLaneAndTerrain(GameTestHelper test) {
        try (var mine=new Mine(test,200,true)) {
            var level=test.getLevel();
            mine.mob(EntityType.ZOMBIE,7,0,0);
            mine.act(Action.SELECT_FOLD); mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
            Vec3 center=mine.field().origin();
            var front=EntityType.SNOWBALL.create(level);
            var side=EntityType.SNOWBALL.create(level);
            front.setPos(center.add(5,0,0)); front.setDeltaMovement(-2.5,0,0);
            side.setPos(center.add(0,0,5)); side.setDeltaMovement(0,0,-2.5);
            for (var shot:List.of(front,side)) {
                shot.setNoGravity(true);
                level.addFreshEntity(shot);
                mine.entities.add(shot);
                level.tickNonPassenger(shot);
            }
            Vec3 sideSpeed=side.getDeltaMovement();
            mine.block(4,0,0);
            mine.player.setShiftKeyDown(true);
            mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
            test.assertTrue(front.getDeltaMovement().x>2 && side.getDeltaMovement().equals(sideSpeed),
                    "Single Star Return picked the wrong side");
            level.tickNonPassenger(front);
            test.assertTrue(front.isRemoved(),"Returning shot bypassed a new wall");
            test.succeed();
        }
    }

    @GameTest(template="arena",batch="cleavetime_fold")
    public static void starReturnRespectsAnotherCastersEarlierBoundary(GameTestHelper test) {
        try (var mine=new Mine(test,232,true)) {
            var level=test.getLevel();
            var other=test.makeMockServerPlayerInLevel();
            try {
                other.moveTo(mine.feet.x+1,mine.feet.y,mine.feet.z,-90,0);
                mine.act(Action.SELECT_FOLD_AUTO); mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
                test.assertTrue(FoldSpell.open(other,FoldSpell.aim(other,true)),"Overlapping fold could not open");
                var shot=EntityType.SNOWBALL.create(level);
                shot.setNoGravity(true);
                shot.setPos(mine.field().origin().add(6,0,0));
                shot.setDeltaMovement(-4,0,0);
                level.addFreshEntity(shot);
                mine.entities.add(shot);
                level.tickNonPassenger(shot);
                test.assertTrue(Math.abs(shot.getX()-mine.feet.x-4)<.005,"Missed first boundary");
                mine.player.setShiftKeyDown(true);
                mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
                test.assertTrue(shot.getDeltaMovement().x==-4,"Another caster stole the held shot");
                other.setShiftKeyDown(true);
                FoldSpell.dispel(other);
                test.assertTrue(shot.getDeltaMovement().x==4,"The actual custodian could not return the shot");
                test.succeed();
            } finally { FoldSpell.dispel(other); other.discard(); }
        }
    }

    @GameTest(template="arena",batch="cleavetime_fold")
    public static void singleFoldIgnoresObliqueShotsAtBothSpeeds(GameTestHelper test) {
        try (var mine=new Mine(test,110,true)) {
            var level=test.getLevel();
            mine.mob(EntityType.ZOMBIE,7,0,0);
            mine.act(Action.SELECT_FOLD); mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
            Vec3 center=mine.field().origin();
            Vec3 side=new Vec3(.6,0,.8);
            for (double speed : new double[]{3.8,.5}) {
                var shot=EntityType.SNOWBALL.create(level);
                shot.setPos(center.add(side.scale(5)));
                shot.setNoGravity(true);
                shot.setDeltaMovement(side.scale(-speed));
                level.addFreshEntity(shot);
                mine.entities.add(shot);
                int ticks=speed>1 ? 1 : 8;
                for (int i=0;i<ticks;i++) level.tickNonPassenger(shot);
                test.assertTrue(shot.isAlive() && shot.position().distanceTo(center)<1.4,
                        "Off-axis snowball was caught inside the boundary at speed "+speed+" distance "+shot.position().distanceTo(center));
                shot.discard();
            }
            test.succeed();
        }
    }

    @GameTest(template="arena",batch="cleavetime_fold")
    public static void singleFoldFollowsItsTargetAndDropsTheOldRoad(GameTestHelper test) {
        var mine=new Mine(test,128,true);
        var target=mine.mob(EntityType.ZOMBIE,6,0,0);
        mine.act(Action.SELECT_FOLD); mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
        var start=mine.field();
        for (int z=-5;z<=6;z++) mine.block(0,-1,z);
        target.setPos(mine.feet.add(0,0,6));
        test.runAfterDelay(6, () -> {
            try {
                var field=mine.field();
                test.assertTrue(field!=null && field.opened()==start.opened() && field.origin().equals(start.origin())
                        && field.targets().containsKey(target.getId()),"Changing bearing lost or restarted the single cast");
                test.assertTrue(field.ends().equals(List.of(start.origin().add(0,0,6))),
                        "Single fold kept the old road after its target changed bearing");
                test.assertTrue(field.retreat()!=null && field.retreat().z<field.origin().z-4.9,
                        "The exit no longer faces away from the selected target");
                var traveler=mine.mob(EntityType.PIG,3,0,0);
                traveler.move(MoverType.SELF,new Vec3(-1,0,0));
                test.assertTrue(Math.abs(traveler.getX()-mine.feet.x-2)<.005,"Vacated road still slowed a bystander");
                traveler.setPos(mine.feet.add(0,0,3));
                traveler.move(MoverType.SELF,new Vec3(0,0,-1));
                test.assertTrue(Math.abs(traveler.getZ()-mine.feet.z-2.8)<.005,"Updated road was only cosmetic");
                test.succeed();
            } finally { mine.close(); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_fold")
    public static void singleFoldKeepsItsSightOverLowCover(GameTestHelper test) {
        var mine=new Mine(test,95,true);
        var target=mine.mob(EntityType.ZOMBIE,6,0,0);
        mine.block(2,0,0);
        mine.act(Action.SELECT_FOLD); mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
        test.assertTrue(mine.field()!=null,"Low cover blocked a visible cast");
        test.runAfterDelay(9, () -> {
            try {
                test.assertTrue(mine.field()!=null && mine.field().targets().containsKey(target.getId()),
                        "An unchanged sight line over low cover lost the target during refresh");
                test.succeed();
            } finally { mine.close(); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_fold")
    public static void losingSingleTargetFreesTheSuspendedShot(GameTestHelper test) {
        var mine=new Mine(test,174,true);
        mine.mob(EntityType.ZOMBIE,7,0,0);
        mine.act(Action.SELECT_FOLD); mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
        Vec3 origin=mine.field().origin();
        var shot=EntityType.SNOWBALL.create(test.getLevel());
        shot.setPos(origin.add(5,0,0));
        shot.setDeltaMovement(-2.4,0,0);
        shot.setNoGravity(true);
        test.getLevel().addFreshEntity(shot);
        mine.entities.add(shot);
        test.runAfterDelay(3, () -> {
            test.assertTrue(Math.abs(shot.getX()-origin.x-3)<.005,"Incoming shot never reached suspension");
            mine.player.setShiftKeyDown(true);
            mine.block(6,0,0);
            mine.block(6,1,0);
        });
        test.runAfterDelay(10, () -> {
            try {
                test.assertTrue(mine.field()==null,"Occluded single target left an active lane and retreat");
                test.assertTrue(shot.isRemoved() || shot.getX()<origin.x+2,"Invisible road still held an incoming shot");
                mine.mob(EntityType.ZOMBIE,4,0,0);
                mine.act(Action.FOLD_PRESS);
                test.assertTrue(SpellNet.state(mine.player).aiming(),"Old cast consumed the next press");
                test.succeed();
            } finally { mine.close(); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_fold")
    public static void foldLosesObscuredTargetsAndCancelsInterruptedHolds(GameTestHelper test) {
        try (var mine=new Mine(test,84)) {
            mine.mob(EntityType.ZOMBIE,6,0,0);
            mine.act(Action.SELECT_FOLD); mine.act(Action.FOLD_PRESS);
            mine.act(Action.CANCEL); mine.act(Action.FOLD_RELEASE);
            test.assertTrue(mine.field()==null,"Cancelled hold opened a field");
            mine.act(Action.FOLD_PRESS);
            mine.block(3,0,0); mine.block(3,1,0);
            mine.act(Action.FOLD_RELEASE);
            test.assertTrue(mine.field()==null,"A solid wall inserted after targeting did not prevent release");
            mine.act(Action.FOLD_PRESS);
            test.assertTrue(SpellNet.state(mine.player).aiming() && FoldSpell.pick(mine.player)==null,
                    "Blocked hold must remain aimable without previewing a creature through the wall");
            mine.act(Action.FOLD_RELEASE);
            test.assertTrue(mine.field()==null,"Releasing through a wall acquired a hidden target");
            mine.act(Action.SELECT_FOLD_AUTO); mine.act(Action.FOLD_PRESS); mine.act(Action.SELECT_CLEAVE);
            mine.act(Action.FOLD_RELEASE);
            test.assertTrue(mine.field()==null,"A fold survived switching spells mid-hold");
            test.succeed();
        }
    }

    @GameTest(template="arena",batch="cleavetime_fold",timeoutTicks=230)
    public static void automaticFoldTracksRearAndHighTargetsAndExpires(GameTestHelper test) {
        var mine=new Mine(test,104,true);
        var far = mine.mob(EntityType.ZOMBIE,7,0,0);
        var near = mine.mob(EntityType.ZOMBIE,3,0,0);
        var high = mine.mob(EntityType.SKELETON,-5,2,0);
        var passive = mine.mob(EntityType.PIG,0,0,4);
        mine.act(Action.SELECT_FOLD_AUTO); mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
        var first=mine.field();
        test.assertTrue(first!=null && first.ends().size()==2 && first.ends().stream().anyMatch(p->p.y>first.origin().y+1),
                "Omnidirectional fold missed rear/elevated threat, included passive mob, or stacked collinear targets");
        test.assertTrue(first.targets().keySet().containsAll(List.of(far.getId(),near.getId(),high.getId()))
                && !first.targets().containsKey(passive.getId()), "Sharing one lane must bind both chosen walkers but spare passive mobs");
        mine.mob(EntityType.SPIDER,0,0,5);
        var shot=EntityType.SNOWBALL.create(test.getLevel());
        shot.setPos(first.origin().add(0,0,-5));
        shot.setNoGravity(true);
        shot.setDeltaMovement(0,0,2.4);
        test.getLevel().addFreshEntity(shot);
        mine.entities.add(shot);
        test.runAfterDelay(8, () -> test.assertTrue(mine.field()!=null && mine.field().ends().size()==3,"New direction did not open automatically"));
        test.runAfterDelay(199, () -> test.assertTrue(FoldField.active(mine.player)!=null && shot.isAlive()
                && Math.abs(shot.getZ()-first.origin().z+3)<.005,"Omni fold released an incoming shot before ten seconds"));
        test.runAfterDelay(204, () -> {
            try {
                test.assertTrue(mine.field()==null, "Field outlived ten seconds");
                test.assertTrue(shot.isRemoved() || shot.getZ()>first.origin().z-2,"Shot stayed suspended past expiry");
                test.succeed();
            } finally { mine.close(); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_fold",timeoutTicks=110)
    public static void singleTargetWalksInPlaceWithAStationaryCaster(GameTestHelper test) {
        watchFootsteps(test, false, false);
    }

    @GameTest(template="arena",batch="cleavetime_fold")
    public static void movingRoadsStopAndResumeFromTheirOwnStride(GameTestHelper test) {
        var front = new FoldDistance();
        var rear = new FoldDistance();
        front.setStride(40,12);
        rear.setStride(40,8);
        front.setStride(48,0);
        test.assertTrue(front.at(52.5)==1.5f && rear.at(52.5)==1.5625f,
                "An idle target moved its road or stopped another direction");
        front.setStride(64,8);
        test.assertTrue(front.at(64)==1.5f && front.at(68.5)==2.0625f,
                "Retaking a step reset the moving geometry or lost sub-tick motion");
        test.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_fold",timeoutTicks=110)
    public static void allSelectedTargetsWalkInPlaceWithAStationaryCaster(GameTestHelper test) {
        watchFootsteps(test, true, false);
    }

    @GameTest(template="arena",batch="cleavetime_fold",timeoutTicks=110)
    public static void starReturnTurnsGravityShotsOnMovingRoads(GameTestHelper test) {
        watchFootsteps(test, true, true);
    }

    // Real server ticks, gravity and the moving floor must agree on the point at which flight stops.
    private static void watchFlight(Mine mine, AbstractArrow shot, int index, Vec3 start, Vec3 speed, int t, boolean star) {
        int launch=index==0 ? 17 : 32;
        if (t<launch || t>76) return;
        if (t==launch) {
            shot.setPos(mine.feet.add(start));
            shot.setDeltaMovement(speed);
            mine.test.getLevel().addFreshEntity(shot);
            mine.entities.add(shot);
        }
        if (t<=73) mine.test.assertTrue(shot.isAlive() && shot.isAddedToLevel(),"Lost shot "+index+" at "+t);
        if (!shot.isAlive()) return;
        Vec3 p=shot.position().subtract(mine.feet), v=shot.getDeltaMovement();
        double distance=p.distanceTo(new Vec3(0,.9,0));
        if (t>=48 && t<=72) mine.test.assertTrue(Math.abs(distance-3)<.005,
                "Gravity pulled suspended shot "+index+" off the boundary at "+t+" distance "+distance);
        if (t==73) mine.test.assertTrue(star ? distance>3.8 : distance<2.5,
                "Shot "+index+" traveled the wrong way after "+(star ? "Star Return" : "normal release"));
        if (Boolean.getBoolean("cleavetime.fold.trace"))
            LogUtils.getLogger().info("FOLD_{} {} {} {} {} {} {} {} {}",star?"STAR":"SHOT",t,index,p.x,p.y,p.z,v.x,v.y,v.z);
    }

    private static void watchFootsteps(GameTestHelper test, boolean automatic, boolean star) {
        var mine = new Mine(test,star ? 216 : automatic ? 148 : 124,true);
        var walkers = new ArrayList<Mob>();
        walkers.add(mine.mob(EntityType.ZOMBIE,7.6,0,0));
        if (automatic) {
            for (int x=-5; x<=-1; x++) for (int z=-6; z<=-2; z++) mine.block(x,0,z);
            for (int x=-1; x<=1; x++) for (int z=2; z<=6; z++) mine.block(x,-1,z);
            walkers.add(mine.mob(EntityType.SKELETON,-3.4,1,-4.8));
            walkers.add(mine.mob(EntityType.SPIDER,0,0,5.2));
        }
        for (Mob mob : walkers) {
            mob.removeAllGoals(goal -> true);
            mob.setNoAi(false);
            mob.setNoGravity(false);
            mob.setInvulnerable(true);
            Vec3 to = mine.feet.subtract(mob.position());
            mob.setYRot((float)Math.toDegrees(Math.atan2(-to.x,to.z)));
        }
        var anchors = new ArrayList<Vec3>();
        var phases = new ArrayList<Float>();
        var arrow=automatic ? EntityType.ARROW.create(test.getLevel()) : null;
        var trident=automatic ? EntityType.TRIDENT.create(test.getLevel()) : null;
        for (int tick=0; tick<=88; tick++) {
            int t = tick;
            test.runAfterDelay(t+1, () -> {
                if (t==12) {
                    mine.act(automatic ? Action.SELECT_FOLD_AUTO : Action.SELECT_FOLD);
                    mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE);
                    test.assertTrue(mine.field()!=null && mine.field().targets().size()==walkers.size(),"Missing selected walker");
                    for (Mob mob : walkers) { anchors.add(mob.position()); phases.add(mob.walkAnimation.position()); }
                    if (!star && Boolean.getBoolean("cleavetime.fold.trace")) {
                        var field=mine.field();
                        var paths=new ArrayList<>(field.ends());
                        if (field.retreat()!=null) paths.add(field.retreat());
                        for (Vec3 end : paths) {
                            Vec3 a=field.origin().subtract(mine.feet), b=end.subtract(mine.feet);
                            LogUtils.getLogger().info("FOLD_PATH {} {} {} {} {} {} {} {}",automatic?1:0,
                                    end.equals(field.retreat())?1:0,a.x,a.y,a.z,b.x,b.y,b.z);
                        }
                    }
                }
                if (star && t==55) mine.player.setShiftKeyDown(true);
                if (t==72) { mine.act(Action.FOLD_PRESS); mine.act(Action.FOLD_RELEASE); }
                if (automatic) {
                    watchFlight(mine,arrow,0,new Vec3(5.45,2.02,-1.55),new Vec3(-1.46,-.06,.42),t,star);
                    watchFlight(mine,trident,1,new Vec3(4.82,1.68,1.49),new Vec3(-1.32,-.08,-.27),t,star);
                }
                test.assertTrue(mine.player.position().distanceToSqr(mine.feet)<1e-10,"Casting displaced an idle player");
                for (int i=0; i<walkers.size(); i++) {
                    Mob mob = walkers.get(i);
                    // Drive vanilla MoveControl, travel, collision and walkAnimation on real server ticks.
                    mob.getMoveControl().setWantedPosition(mine.feet.x,mob.getY(),mine.feet.z,.82);
                    if (t>=12 && t<72) {
                        test.assertTrue(mob.position().distanceToSqr(anchors.get(i))<1e-8,"Walking target left its anchor at tick "+t);
                        if (t==68) {
                            test.assertTrue(mob.walkAnimation.position()-phases.get(i)>5,"Feet froze when position stopped");
                            test.assertTrue(mine.field().targets().get(mob.getId())>0,"Remote observers did not receive the walking stride");
                        }
                    } else if (t==88) {
                        test.assertTrue(mob.position().distanceToSqr(anchors.get(i))>.025,"Walker did not resume after release");
                    }
                    if (!star && Boolean.getBoolean("cleavetime.fold.trace")) {
                        Vec3 p=mine.player.position().subtract(mine.feet), m=mob.position().subtract(mine.feet);
                        var field=mine.field();
                        LogUtils.getLogger().info("FOLD_TRACE {} {} {} {} {} {} {} {} {} {} {} {} {} {}",
                                automatic?1:0,t,i,p.x,p.y,p.z,m.x,m.y,m.z,mob.walkAnimation.position(),
                                mob.walkAnimation.speed(),field==null?-1:mine.test.getLevel().getGameTime()-field.opened(),
                                field==null?0:field.targets().getOrDefault(mob.getId(),0),mob.getYRot());
                    }
                }
                if (t==88) { mine.close(); test.succeed(); }
            });
        }
    }
}
