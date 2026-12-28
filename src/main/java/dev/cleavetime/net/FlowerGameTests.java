package dev.cleavetime.net;

import com.mojang.authlib.GameProfile;
import dev.cleavetime.flower.FlowerField;
import dev.cleavetime.flower.FlowerSignal;
import dev.cleavetime.flower.FlowerSignal.Gesture;
import dev.cleavetime.flower.FlowerSignal.Input;
import dev.cleavetime.flower.FlowerSignal.Stage;
import dev.cleavetime.flower.FlowerSpell;
import dev.cleavetime.flower.Wildflower;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class FlowerGameTests {
    static BlockPos lawn(GameTestHelper t,int y,int width,int length) {
        var g=t.absolutePos(new BlockPos(11,y,3));
        for (int x=-width;x<=width;x++) for (int z=0;z<length;z++) {
            var pos=g.offset(x,0,z);
            t.getLevel().setBlock(pos,Blocks.GRASS_BLOCK.defaultBlockState(),18);
            t.getLevel().setBlock(pos.above(),Blocks.AIR.defaultBlockState(),18);
        }
        return g;
    }

    private static ServerPlayer login(ServerLevel l,GameProfile profile) {
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(l.getServer(),l,cookie.gameProfile(),cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        l.getServer().getPlayerList().placeNewPlayer(connection,p,cookie);
        return p;
    }

    static ServerPlayer caster(GameTestHelper t, BlockPos g, Wildflower sample, int count) {
        // GameTest's mock overrides isCreative() even after setGameMode(SURVIVAL).
        var p=login(t.getLevel(),new GameProfile(UUID.randomUUID(),"flower"+g.getY()));
        p.setGameMode(GameType.SURVIVAL);
        p.getInventory().clearContent();
        p.getInventory().selected=0;
        p.setNoGravity(true);
        p.moveTo(g.getX()+.5,g.getY()+1,g.getZ()+.5,0,90);
        if (sample!=null) p.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(sample.block));
        if (count>0) p.getInventory().setItem(2,new ItemStack(Items.BONE_MEAL,count));
        SpellNet.handle(p,SpellNet.Action.SELECT_FLOWER);
        t.assertTrue(!p.isCreative() && FlowerSpell.meal(p)==count && SpellNet.flowerSelected(p),
                "expected the selected spell, survival permissions and a funded hotbar");
        return p;
    }

    static void send(ServerPlayer p, Gesture g, int id) {
        var wire=new FriendlyByteBuf(Unpooled.buffer());
        try {
            Input.CODEC.encode(wire,new Input(g,id));
            FlowerSpell.input(p,Input.CODEC.decode(wire));
        } finally { wire.release(); }
    }

    static void done(GameTestHelper t,String name,ServerPlayer... players) {
        for (var p:players) { SpellNet.leave(p); p.discard(); }
        System.out.println("[flower] passed "+name);
        t.succeed();
    }

    @GameTest(template="arena",batch="cleavetime_flower")
    public static void flowerWheelAndFirstSight(GameTestHelper t) {
        for (var s:MindDial.Seal.values()) t.assertTrue(MindDial.hit(s.x,s.y)==s,"lost a wheel centre "+s);
        t.assertTrue(MindDial.hit(153,69)==MindDial.Seal.FLOWER && MindDial.Seal.FLOWER.mode==SpellNet.Mode.FLOWER,
                "the flower icon does not select FLOWER");
        var g=lawn(t,52,2,4);
        var p=caster(t,g,null,8);
        send(p,Gesture.PRESS,1); send(p,Gesture.TAP,1);
        t.assertTrue(FlowerSpell.active(p)==null && Wildflower.memory(p).seen()==0,"grass taught an unseen flower");
        var at=g.south().above();
        var l=t.getLevel();
        l.setBlock(at,Blocks.CORNFLOWER.defaultBlockState(),18);
        var center=l.getBlockState(at).getShape(l,at).bounds().getCenter();
        p.moveTo(at.getX()+center.x,at.getY(),at.getZ()+center.z,0,90);
        t.runAfterDelay(5,()->{
            t.assertTrue(at.equals(FlowerField.aim(p)),"test must target the true specimen");
            send(p,Gesture.PLANT,2); send(p,Gesture.TAP,2);
            var wave=FlowerSpell.active(p);
            t.assertTrue(wave!=null && wave.blooms().size()>1 && wave.blooms().stream()
                    .allMatch(b->!b.plant() && b.kind()==Wildflower.CORNFLOWER),"recognition must open a free blue cluster");
            t.assertTrue(l.getBlockState(at).is(Blocks.CORNFLOWER) && FlowerSpell.meal(p)==8,"recognition harvested or charged");
            var profile=p.getGameProfile();
            l.getServer().getPlayerList().remove(p);
            var again=login(l,profile);
            var memory=Wildflower.memory(again);
            t.assertTrue(memory.last()==Wildflower.CORNFLOWER && Integer.bitCount(memory.seen())==1,
                    "new player instance after logout dropped the last flower");
            var restored=again.getInventory().getItem(2);
            t.assertTrue(again!=p && again.getUUID().equals(p.getUUID()) && restored.is(Items.BONE_MEAL)
                    && restored.getCount()==8,"relogin must recover the same profile and its vanilla inventory from disk");
            again.moveTo(g.getX()+.5,g.getY()+1,g.getZ()+.5,0,90);
            SpellNet.handle(again,SpellNet.Action.SELECT_FLOWER);
            send(again,Gesture.PRESS,1);
            t.runAfterDelay(26,()->{
                send(again,Gesture.RELEASE,1);
                var after=FlowerSpell.active(again);
                t.assertTrue(after!=null && after.stage()==Stage.FIELD && after.blooms().stream()
                        .allMatch(b->b.kind()==Wildflower.CORNFLOWER),"empty hands lost the remembered colour");
                done(t,"flowerWheelAndFirstSight",again);
            });
        });
    }

    @GameTest(template="arena",batch="cleavetime_flower")
    public static void flowerPaletteAndSurface(GameTestHelper t) {
        var g=lawn(t,63,6,24);
        var p=caster(t,g,Wildflower.DAISY,13);
        var l=t.getLevel();
        var tree=g.south(3).above();
        l.setBlock(tree,Blocks.BIRCH_LOG.defaultBlockState(),18);
        for (int x=-6;x<=6;x++) {
            for (int z=5;z<=7;z++) l.setBlock(g.offset(x,1,z),Blocks.STONE.defaultBlockState(),18);
            for (int z=8;z<=10;z++) l.setBlock(g.offset(x,0,z),Blocks.AIR.defaultBlockState(),18);
            for (int z=14;z<=21;z++) l.setBlock(g.offset(x,0,z),Blocks.WATER.defaultBlockState(),18);
        }
        var known=new Wildflower.Memory(9,Wildflower.CORNFLOWER);
        var plan=FlowerField.longCast(p,known,13);
        var cells=new HashSet<BlockPos>();
        boolean jumped=false, farPlant=false;
        for (var b:plan.blooms()) {
            t.assertTrue(cells.add(b.at()) && known.knows(b.kind()),"a duplicate or unlearned flower slipped into a patch");
            t.assertTrue(b.at().getZ()<g.getZ()+14 && !b.at().equals(tree),"crossed wide river or tree");
            if (b.from()!=null && b.at().getZ()==g.getZ()+11) {
                jumped=true;
                if (b.plant()) farPlant=true;
            }
        }
        t.assertTrue(cells.contains(tree.south()) && cells.contains(g.south(6).above(2)) && jumped && farPlant,
                "the field must meet behind the birch, climb exposed stone and seed the opposite bank");
        t.assertTrue(plan.probes()<=512 && plan.cost()==13,"surface or material budget exceeded");
        // At depth three the 60-degree edges fall between columns five and six.
        for (int side : new int[]{-1,1})
            t.assertTrue(cells.contains(g.offset(side*5,1,3)) && !cells.contains(g.offset(side*6,1,3)),
                    "long cast lost a wing or spilled outside its 120-degree fan");
        p.setYRot(30);
        var tilted=FlowerField.longCast(p,known,0);
        t.assertTrue(tilted.blooms().stream().anyMatch(b->b.at().equals(g.offset(-6,1,0)))
                && tilted.blooms().stream().noneMatch(b->b.at().equals(g.offset(2,1,3))),
                "a rotated fan must include its 60-degree boundary and stop beyond it");
        p.setYRot(0);
        for (int z=8;z<=10;z++) for (int x=-6;x<=6;x++)
            l.setBlock(g.offset(x,0,z),Blocks.WATER.defaultBlockState(),18);
        t.assertTrue(FlowerField.longCast(p,known,0).blooms().stream().anyMatch(b->b.from()!=null),
                "a three-wide open channel should carry petals");
        for (int x=-6;x<=6;x++) l.setBlock(g.offset(x,1,9),Blocks.OAK_FENCE.defaultBlockState(),18);
        t.assertTrue(FlowerField.longCast(p,known,0).blooms().stream().noneMatch(b->b.at().getZ()>=g.getZ()+11),
                "the field leapt through a fence");
        done(t,"flowerPaletteAndSurface",p);
    }

    @GameTest(template="arena",batch="cleavetime_flower",timeoutTicks=340)
    public static void flowerGuestCrownLeavesNothing(GameTestHelper t) {
        var g=lawn(t,75,3,10);
        var l=t.getLevel();
        var p=caster(t,g,Wildflower.POPPY,6);
        var friend=caster(t,g.south(2),null,5);
        send(p,Gesture.PRESS,1);
        t.runAfterDelay(26,()->{
            var plan=FlowerSpell.preview(p);
            t.assertTrue(plan!=null && plan.cost()==0 && plan.blooms().size()>10,"view mode made a planting preview");
            send(p,Gesture.RELEASE,1);
            var wave=FlowerSpell.active(p);
            t.assertTrue(wave!=null && wave.blooms().stream().allMatch(b->!b.plant() && b.kind()==Wildflower.POPPY),
                    "offhand must pin the palette without planting");
            var wire=new FriendlyByteBuf(Unpooled.buffer());
            try {
                FlowerSignal.CODEC.encode(wire,wave);
                t.assertTrue(wire.readableBytes()<8192 && FlowerSignal.CODEC.decode(wire).equals(wave),
                        "the field packet lost cells, delays or colours");
            } finally { wire.release(); }
            t.runAfterDelay(15,()->{
                send(friend,Gesture.PRESS,1); send(friend,Gesture.TAP,1);
                t.assertTrue(FlowerSpell.crowns(p)==1 && Wildflower.memory(friend).seen()==0,
                        "a friend should weave once, without learning a projection");
                t.runAfterDelay(5,()->{
                    send(friend,Gesture.PRESS,2); send(friend,Gesture.TAP,2);
                    t.assertTrue(FlowerSpell.crowns(p)==1 && FlowerSpell.active(friend)==null,
                            "a repeat tap duplicated a crown or started another wave");
                });
            });
            t.runAfterDelay(wave.lifetime()+2,()->{
                t.assertTrue(FlowerSpell.active(p)==null && wave.blooms().stream().allMatch(b->l.isEmptyBlock(b.at())),
                        "view mode left blocks or a permanent route");
                t.assertTrue(FlowerSpell.meal(p)==6 && FlowerSpell.meal(friend)==5 && p.getOffhandItem().getCount()==1
                        && friend.getInventory().countItem(Items.POPPY)==0 && friend.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                        && l.getEntitiesOfClass(ItemEntity.class,new AABB(g).inflate(11,3,11)).isEmpty(),
                        "temporary flowers produced drops, equipment or inventory changes");
                done(t,"flowerGuestCrownLeavesNothing",p,friend);
            });
        });
    }

    @GameTest(template="arena",batch="cleavetime_flower")
    public static void flowerUnloadedBankStaysUnloaded(GameTestHelper t) {
        var source=lawn(t,90,0,2);
        var p=caster(t,source,Wildflower.POPPY,5);
        var l=t.getLevel();
        var cache=l.getChunkSource();
        int cx=source.getX()>>4,cz=source.getZ()>>4;
        int limit=cz+64;
        while (cz<limit && cache.getChunkNow(cx,cz)!=null) cz++;
        t.assertTrue(cz<limit && cache.getChunkNow(cx,cz-1)!=null,"expected a real edge of the loaded region");
        var edge=new BlockPos((cx<<4)+8,source.getY(),(cz<<4)-3);
        l.setBlock(edge,Blocks.GRASS_BLOCK.defaultBlockState(),18);
        p.moveTo(edge.getX()+.5,edge.getY()+1,edge.getZ()+.5,0,90);
        t.assertTrue(cache.getChunkNow(cx,cz)==null,"bank was preloaded by fixture");
        var plan=FlowerField.longCast(p,new Wildflower.Memory(3,Wildflower.POPPY),5);
        t.assertTrue(plan.probes()>=4 && plan.probes()<=512 && plan.blooms().size()==1
                && cache.getChunkNow(cx,cz)==null,"search must stop at unknown chunks without loading or bridging them");
        done(t,"flowerUnloadedBankStaysUnloaded",p);
    }

    @GameTest(template="arena",batch="cleavetime_flower")
    public static void flowerAllFourSpecimens(GameTestHelper t) {
        var g=lawn(t,83,1,4);
        var p=caster(t,g,null,0);
        p.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.WITHER_ROSE));
        send(p,Gesture.PRESS,1); send(p,Gesture.TAP,1);
        t.assertTrue(FlowerSpell.active(p)==null && Wildflower.memory(p).seen()==0,"unsupported specimen accepted");
        for (var flower:Wildflower.values()) {
            int id=2+flower.ordinal();
            t.runAfterDelay(5*id,()->{
                p.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(flower.block));
                send(p,Gesture.PRESS,id); send(p,Gesture.CANCEL,id);
                var memory=Wildflower.memory(p);
                t.assertTrue(memory.last()==flower && Integer.bitCount(memory.seen())==id-1
                        && p.getOffhandItem().getCount()==1,"sample lost or not remembered "+flower);
            });
        }
        t.runAfterDelay(28,()->{
            t.assertTrue(Wildflower.memory(p).seen()==15,"the four flowers did not accumulate");
            done(t,"flowerAllFourSpecimens",p);
        });
    }
}
