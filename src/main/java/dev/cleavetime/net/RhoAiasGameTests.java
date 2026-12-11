package dev.cleavetime.net;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.mixin.WardTridentAccessor;
import dev.cleavetime.net.SpellNet.Action;
import dev.cleavetime.ward.WardFrame;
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
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class RhoAiasGameTests {
    private record Setup(GameTestHelper test, ServerPlayer caster, Vec3 eye, List<Entity> entities) {
        static Setup open(GameTestHelper test, int height) {
            var p=test.makeMockServerPlayerInLevel();
            p.setGameMode(GameType.CREATIVE);
            p.getInventory().setItem(0,ItemStack.EMPTY);
            p.getInventory().selected=0;
            var feet=Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(2,height,2)));
            p.moveTo(feet.x,feet.y,feet.z,-90,0);
            p.setNoGravity(true);
            SpellNet.handle(p,Action.SELECT_RHO_AIAS); SpellNet.handle(p,Action.WARD_PRESS);
            return new Setup(test,p,p.getEyePosition(),new ArrayList<>());
        }
        <T extends Entity> T add(T e,Vec3 pos) {
            e.setNoGravity(true); e.setPos(pos); test.getLevel().addFreshEntity(e); entities.add(e); return e;
        }
        Arrow arrow(double x,double z,double speed,double base) {
            var a=add(EntityType.ARROW.create(test.getLevel()),eye.add(x,0,z));
            a.setBaseDamage(base); a.setDeltaMovement(speed,0,0); a.tick(); return a;
        }
        Pig witness(double x,double z) {
            var p=add(EntityType.PIG.create(test.getLevel()),eye.add(x,-.48,z)); p.setNoAi(true); return p;
        }
        void close() { SpellNet.leave(caster); entities.forEach(Entity::discard); caster.discard(); }
    }

    @GameTest(template="arena",batch="cleavetime_aias")
    public static void aiasDirectionalCoverAndNormalWear(GameTestHelper test) {
        var s=Setup.open(test,40);
        test.runAfterDelay(WardGeometry.FULLY_OPEN+1,()->{
            try {
                var pig=s.witness(.5,.65);
                var first=s.arrow(6,.65,-7,.8);
                test.assertTrue(first.isRemoved() && pig.getHealth()==pig.getMaxHealth()
                        && SpellNet.ward(s.caster).mask()==127,"One ordinary arrow should stop outside the undamaged ally; its petal stays up");
                s.arrow(6,.65,-7,2);
                test.assertTrue(SpellNet.ward(s.caster).mask()==63,"Two arrows should wear through the outermost membrane");
                var flank=s.arrow(6,5.2,-7,1);
                test.assertTrue(!flank.isRemoved() && flank.getX()<s.eye.x,"Shield extended beyond its side edge");
                s.arrow(-3,.65,6,1);
                test.assertTrue(pig.getHealth()<pig.getMaxHealth(),"Rear shot should reach the protected-side creature");
                test.succeed();
            } finally { s.close(); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_aias")
    public static void aiasAbsorbsOverflowAndAccumulatesDamage(GameTestHelper test) {
        var s=Setup.open(test,64);
        test.runAfterDelay(WardGeometry.FULLY_OPEN+1,()->{
            try {
                var spear=s.add(EntityType.TRIDENT.create(test.getLevel()),s.eye.add(7,0,.8));
                spear.pickup=AbstractArrow.Pickup.ALLOWED; spear.setDeltaMovement(-19.75,0,0); spear.tick();
                var f=SpellNet.ward(s.caster);
                test.assertTrue(!spear.isRemoved() && ((WardTridentAccessor)spear).cleavetime$spent()
                        && spear.getDeltaMovement().x>0 && f.mask()==127, "A trident should rebound and spend eight points");
                int[] remaining={12,30,40,50,60,70,100};
                for(int n=0;n<remaining.length;n++) {
                    int before=127>>n;
                    var small=s.arrow(6,.8,-8,(remaining[n]-1)/8.0);
                    test.assertTrue(small.isRemoved() && SpellNet.ward(s.caster).mask()==before,
                            "Layer broke before exhausting its own health: "+n);
                    var last=s.arrow(6,.8,-8,n%2==0 ? 125 : .125);
                    f=SpellNet.ward(s.caster);
                    test.assertTrue(last.isRemoved() && f.mask()==(before>>1),
                            "Exact or excess damage must spend only one layer: "+n);
                }
                var buf=new FriendlyByteBuf(Unpooled.buffer());
                try {
                    WardFrame.CODEC.encode(buf,f);
                    test.assertTrue(f.equals(WardFrame.CODEC.decode(buf)) && !buf.isReadable(),"Observer does not receive the same visual state");
                } finally { buf.release(); }
                var over=s.arrow(5,-.8,-10,1);
                test.assertTrue(!over.isRemoved() && over.getBaseDamage()==1 && SpellNet.ward(s.caster).mask()==0,
                        "The next shot after exhaustion must pass at full damage");
                SpellNet.handle(s.caster,Action.WARD_PRESS);
                test.assertTrue(SpellNet.ward(s.caster).mask()==0,"Repeated press within the same hold rebuilt a depleted ward");
                test.succeed();
            } finally { s.close(); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_aias")
    public static void aiasOpensAcrossTheFaceAndTurnsWithTheCaster(GameTestHelper test) {
        var s=Setup.open(test,77);
        var early=s.arrow(6,1.5,-8,.5);
        test.assertTrue(!early.isRemoved(),"Outer petals blocked a flank shot before unfolding");
        test.runAfterDelay(20,()->{
            var first=s.arrow(6,.50,-8,.35);
            test.assertTrue(first.isRemoved() && SpellNet.ward(s.caster).hitLayer()==0,
                    "An arrow did not meet the first opening membrane, or hit a distant membrane before its projection");
        });
        test.runAfterDelay(WardGeometry.FULLY_OPEN+1,()->{
            try {
                test.assertTrue(s.arrow(6,1.5,-8,.5).isRemoved(),"Open flower did not cover the same flank");
                s.caster.moveTo(s.caster.getX()+1,s.caster.getY(),s.caster.getZ(),0,0);
                SpellNet.afterTick(s.caster);
                var f=SpellNet.ward(s.caster);
                var ray=s.add(EntityType.ARROW.create(test.getLevel()),f.origin().add(.7,0,6));
                ray.setBaseDamage(.5); ray.setDeltaMovement(0,0,-8); ray.tick();
                test.assertTrue(ray.isRemoved() && f.normal().z>.99 && f.origin().x>s.eye.x+.9,
                        "Turning or moving left the physical barrier on its former axis");
                SpellNet.leave(s.caster);
                test.assertTrue(SpellNet.ward(s.caster)==null,"Leaving the world retained the held ward");
                test.succeed();
            } finally { s.close(); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_aias")
    public static void aiasInterceptsAtTheCurvedFace(GameTestHelper test) {
        var s=Setup.open(test,119);
        test.runAfterDelay(WardGeometry.FULLY_OPEN+1,()->{
            try {
                var center=s.arrow(6,0,-7,.25);
                var first=SpellNet.ward(s.caster);
                var rim=s.arrow(6,3.7,-7,.25);
                var second=SpellNet.ward(s.caster);
                test.assertTrue(center.isRemoved() && rim.isRemoved() && first.hitLayer()==6 && second.hitLayer()==6,
                        "Both incoming arrows must meet the same outer sheet");
                test.assertTrue(first.impact().x-second.impact().x>1.1,
                        "The outer crown must intercept more than one block ahead of the shoulder");
                test.succeed();
            } finally { s.close(); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_aias")
    public static void aiasKeepsPetalWidthAsLayersSeparate(GameTestHelper test) {
        var s=Setup.open(test,105);
        var axis=WardGeometry.axisOrigin(SpellNet.ward(s.caster).origin(),new Vec3(1,0,0));
        // The upper-left painted lobe reaches past four blocks. A deep cleft lies above the other shoulder.
        Vec3 tip=axis.add(6,2.40,-3.42), cleft=axis.add(6,3.43,1.65);
        test.runAfterDelay(30,()->{
            var edge=s.add(EntityType.ARROW.create(test.getLevel()),tip);
            edge.setBaseDamage(.15);edge.setDeltaMovement(-8,0,0);edge.tick();
            test.assertTrue(edge.isRemoved() && SpellNet.ward(s.caster).hitLayer()>=2,
                    "A separating sheet lost the width of the open petal before reaching full depth");
        });
        test.runAfterDelay(WardGeometry.FULLY_OPEN+1,()->{
            try {
                var gap=s.add(EntityType.ARROW.create(test.getLevel()),cleft);
                gap.setDeltaMovement(-8,0,0);gap.tick();
                test.assertTrue(!gap.isRemoved() && gap.getX()<axis.x,"A shot through the visible petal cleft was blocked");
                for(int layer=6;layer>=0;layer--) {
                    var shot=s.add(EntityType.ARROW.create(test.getLevel()),tip);
                    shot.setBaseDamage(20);shot.setDeltaMovement(-8,0,0);shot.tick();
                    test.assertTrue(shot.isRemoved() && SpellNet.ward(s.caster).hitLayer()==layer,
                            "Near-rim shot missed layer "+layer);
                }
                test.succeed();
            } finally { s.close(); }
        });
    }

    @GameTest(template="arena",batch="cleavetime_aias")
    public static void aiasHonorsNearerCollisionAndLowersWithStaff(GameTestHelper test) {
        var s=Setup.open(test,90);
        BlockPos stone=BlockPos.containing(s.eye.add(5,0,0));
        test.runAfterDelay(WardGeometry.FULLY_OPEN+1,()->{
            try {
                test.getLevel().setBlockAndUpdate(stone,Blocks.STONE.defaultBlockState());
                var blocked=s.arrow(7,0,-8,10);
                test.assertTrue(!blocked.isRemoved() && SpellNet.ward(s.caster).struck()<0,"Ward intercepted through a stone block");
                var bystander=s.witness(5,1.3);
                s.arrow(7,1.3,-8,2);
                test.assertTrue(bystander.getHealth()<bystander.getMaxHealth() && SpellNet.ward(s.caster).mask()==127,
                        "Ward took priority over a creature on its exposed side");
                s.caster.getInventory().selected=1; SpellNet.afterTick(s.caster);
                test.assertTrue(SpellNet.ward(s.caster)==null,"Switching slots left an invisible shield");
                s.caster.getInventory().selected=0;
                SpellNet.handle(s.caster,Action.WARD_PRESS); SpellNet.handle(s.caster,Action.WARD_RELEASE);
                test.assertTrue(SpellNet.ward(s.caster)==null,"Released ward still intercepts shots");
                test.succeed();
            } finally { test.getLevel().removeBlock(stone,false); s.close(); }
        });
    }
}
