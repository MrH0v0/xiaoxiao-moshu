package dev.cleavetime.net;

import dev.cleavetime.avenger.EmberSignal;
import dev.cleavetime.moon.MoonPath;
import dev.cleavetime.moon.MoonSignal;
import dev.cleavetime.moon.MoonSignal.Command;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class MoonRiverTests {
    private static boolean pending(ServerPlayer p) { return p.getPersistentData().contains(MoonRiver.KEY); }
    private static final class Banks {
        final GameTestHelper t;
        final BlockPos base;
        final Vec3 start, end;
        final ServerPlayer a,b,c;
        MoonRiver river;
        ServerPlayer rejoined;
        Banks(GameTestHelper t) {
            this.t=t;
            base=t.absolutePos(new BlockPos(4,96,2));
            start=Vec3.atBottomCenterOf(base.above());
            end=start.add(0,8,14);
            for(int x=-2;x<=2;x++) {
                for(int z=-1;z<=1;z++) block(x,0,z,Blocks.STONE);
                for(int z=2;z<=4;z++) {
                    block(x,-1,z,Blocks.STONE);
                    block(x,0,z,Blocks.WATER);
                }
                for(int y=0;y<=8;y++) block(x,y,14,Blocks.STONE);
            }
            a=at(0,ItemStack.EMPTY);
            b=at(-1,new ItemStack(Items.TORCH));
            c=at(1,new ItemStack(Items.IRON_PICKAXE));
            SpellNet.handle(a,MindDial.hit(358,151).mode.select);
            t.assertTrue(SpellNet.state(a).mode()==SpellNet.Mode.MOON,"moon dial did not select MOON");
            face(a,start.add(0,-.1,3));
            SpellNet.handle(a,SpellNet.Action.MOON_PRESS);
        }
        void beam() {
            // Leave the sightline to the stone face open but block the arch above it.
            for (int y=7;y<=10;y++) block(0,y,7,Blocks.STONE);
        }
        void block(int x,int y,int z,net.minecraft.world.level.block.Block block) {
            t.getLevel().setBlock(base.offset(x,y,z),block.defaultBlockState(),18);
        }
        ServerPlayer at(int x,ItemStack item) {
            var p=MindMenuTests.equip(t);
            // Finish the login handshake. Otherwise the vanilla move handler silently waits for teleport 1.
            p.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(1));
            p.setGameMode(GameType.SURVIVAL);
            p.getInventory().setItem(0,item);
            p.moveTo(start.x+x,start.y,start.z,0,0);
            p.setOnGround(true);
            p.connection.resetPosition();
            face(p,start.add(0,.18,0));
            return p;
        }
        void face(ServerPlayer p,Vec3 at) {
            Vec3 delta=at.subtract(p.getEyePosition());
            p.setYRot((float)Math.toDegrees(Math.atan2(-delta.x,delta.z)));
            p.setXRot((float)-Math.toDegrees(Math.atan2(delta.y,delta.horizontalDistance())));
        }
        void launch() {
            face(a,end.add(0,-.35,-.5));
            SpellNet.handle(a,SpellNet.Action.MOON_RELEASE);
            river=MoonRiver.riding(a);
        }
        void input(ServerPlayer p,Command cmd,int forward) {
            var state=river.snapshot();
            var packet=new MoonSignal.Input(state.caster(),state.cast(),cmd,forward,0);
            var buf=new FriendlyByteBuf(Unpooled.buffer());
            try {
                MoonSignal.Input.CODEC.encode(buf,packet);
                MoonRiver.input(p,MoonSignal.Input.CODEC.decode(buf));
            } finally { buf.release(); }
        }
        void share() {
            launch();
            t.assertTrue(river!=null,"a valid side hit should reach the top of the wall");
            input(b,Command.JOIN,0);
            input(c,Command.JOIN,0);
            input(c,Command.JOIN,0);
            t.assertTrue(MoonRiver.riding(b)==river && MoonRiver.riding(c)==river && river.snapshot().swimmers().size()==3,
                    "held items or a duplicate join changed the party");
        }
        void paddle(ServerPlayer p,int first,int ticks) {
            for(int n=0;n<ticks;n+=5) t.runAfterDelay(first+n,()->input(p,Command.PADDLE,1));
        }
        void finish() {
            for (var p:new ServerPlayer[]{a,b,c}) { SpellNet.leave(p); p.discard(); }
            if (rejoined!=null) { SpellNet.leave(rejoined); rejoined.discard(); }
            t.succeed();
        }
    }

    @GameTest(template="arena",batch="moon_dial")
    public static void moonDialPassesClockAndArcClearsLip(GameTestHelper t) {
        for (var icon:MindDial.Seal.values()) t.assertTrue(MindDial.hit(icon.x,icon.y)==icon,"lost dial icon "+icon);
        for (int pixel=1;pixel<=102;pixel++) {
            double x=MindDial.X+pixel, y=MindDial.Y+pixel*42./102;
            t.assertTrue(Math.hypot(x-MindDial.X,y-MindDial.Y)<76 || MindDial.hit(x,y)!=MindDial.Seal.TIME,
                    "clock would open before the moon at "+pixel);
        }
        for (int run=4;run<=24;run++) for (int height=0;height<=12;height++) {
            var end=new Vec3(0,height,run);
            var path=MoonPath.between(Vec3.ZERO,end);
            t.assertTrue(path.point(0,.6).equals(Vec3.ZERO) && path.point(path.length(),-.6).distanceToSqr(end)<1e-9
                            && path.length()<MoonPath.SWIM*MoonPath.SPEED,"invalid length or landing");
            t.assertTrue(path.point(path.rise()*.5,0).y>path.crest().y*.5,"river did not arch over the straight chord");
            Vec3 last=Vec3.ZERO;
            for (double d=MoonPath.SPEED;d<path.length()+MoonPath.SPEED;d+=MoonPath.SPEED) {
                Vec3 pos=path.point(d,0);
                t.assertTrue(pos.distanceTo(last)<=MoonPath.SPEED+.00001 && (pos.z<run-.8 || pos.y+.00001>=height),
                        "step speed or ledge clearance changed");
                if (d<path.rise()) t.assertTrue(Math.abs(path.progress(pos)-d)<.00001,"guide misread curved progress");
                last=pos;
            }
        }
        t.succeed();
    }

    @GameTest(template="arena",batch="moon_exit",timeoutTicks=135)
    public static void ownerExitLeavesGuestsAndOnlyWallStopsThem(GameTestHelper t) {
        var f=new Banks(t);
        t.runAfterDelay(12,f::share);
        f.paddle(f.a,13,20); f.paddle(f.b,13,92); f.paddle(f.c,13,23);
        t.runAfterDelay(32,()->f.input(f.a,Command.EXIT,0));
        t.runAfterDelay(70,()->{
            t.assertTrue(f.a.distanceToSqr(f.start)<.01 && !MoonRiver.supported(f.a)
                    && MoonRiver.supported(f.b) && MoonRiver.supported(f.c),"one exit dropped the party");
            // The curved route climbs first. Prove the two bodies are on opposite sides before placing the wall.
            t.assertTrue(f.b.getBoundingBox().minZ>f.base.getZ()+8 && f.c.getBoundingBox().maxZ<f.base.getZ()+7,
                    "the new wall must be behind the leader and in front of the last swimmer");
            f.beam();
        });
        f.paddle(f.c,72,36);
        t.runAfterDelay(110,()->{
            t.assertTrue(f.c.distanceToSqr(f.start.add(1,0,0))<.01 && !pending(f.c),"a new wall stranded the trailing swimmer");
            t.assertTrue(f.b.distanceToSqr(f.end)<.01 && f.river.snapshot().stage()==MoonSignal.Stage.RAIN,
                    "a swimmer past the obstruction did not reach shore");
            f.finish();
        });
    }

    @GameTest(template="arena",batch="moon_share",timeoutTicks=180)
    public static void threeSwimmersOneMoonAndLastArrivalRain(GameTestHelper t) {
        var f=new Banks(t);
        t.runAfterDelay(12,()->{
            f.share();
            var frame=f.river.snapshot();
            var buf=new FriendlyByteBuf(Unpooled.buffer());
            try {
                MoonSignal.CODEC.encode(buf,frame);
                t.assertTrue(frame.equals(MoonSignal.CODEC.decode(buf)) && buf.readableBytes()==0,"river frame codec");
            } finally { buf.release(); }
        });
        f.paddle(f.a,13,85); f.paddle(f.c,13,85); f.paddle(f.b,45,90);
        t.runAfterDelay(44,()->{
            t.assertTrue(f.river.snapshot().guide(f.a.level())==f.b.getId(),"the guide did not turn back for the slowest");
        });
        t.runAfterDelay(94,()->{
            t.assertTrue(f.a.position().distanceToSqr(f.end)<2 && f.c.position().distanceToSqr(f.end)<2,
                    "leaders failed to clear the lip together");
            t.assertTrue(f.river.snapshot().stage()==MoonSignal.Stage.RIVER && MoonRiver.riding(f.b)==f.river,
                    "rain interrupted the last swimmer");
        });
        t.runAfterDelay(135,()->{
            t.assertTrue(f.b.position().distanceToSqr(f.end)<2 && f.river.snapshot().stage()==MoonSignal.Stage.RAIN,
                    "last landing should return the moon");
            t.assertTrue(f.b.getMainHandItem().is(Items.TORCH) && f.c.getMainHandItem().is(Items.IRON_PICKAXE)
                    && f.a.getMainHandItem().isEmpty(),"swim changed inventory");
            for (var p:new ServerPlayer[]{f.a,f.b,f.c}) t.assertTrue(!MoonRiver.supported(p)
                    && !p.getPersistentData().contains(MoonRiver.KEY),"stale rider");
            t.assertTrue(MoonPath.poolAt(f.a.level(),f.base.offset(0,0,3))
                    && f.a.level().getFluidState(f.base.offset(0,5,8)).isEmpty(),"water duplicated or removed");
            f.finish();
        });
    }

    @GameTest(template="arena",batch="moon_disconnect",timeoutTicks=135)
    public static void logoutRejoinAndBrokenShoreDoNotDropFollowers(GameTestHelper t) {
        var f=new Banks(t);
        t.runAfterDelay(12,()->{
            f.share();
        });
        f.paddle(f.a,13,24); f.paddle(f.b,13,90); f.paddle(f.c,13,18);
        t.runAfterDelay(33,()->{
            t.assertTrue(f.a.getY()>f.start.y+1 && f.c.getY()>f.start.y+1,"riders never left the bank");
            f.input(f.c,Command.EXIT,0);
            var owner=f.a;
            var saved=owner.getPersistentData().getCompound(MoonRiver.KEY).copy();
            SpellNet.leave(f.a);
            t.assertTrue(!MoonRiver.supported(f.a) && owner.getPersistentData().contains(MoonRiver.KEY),"logout lost recovery");
            f.block(0,0,0,Blocks.AIR);
            Vec3 suspended=owner.position();
            owner.discard();
            // Load the saved marker into a different player object, then let the level's pre-tick recover it.
            var fresh=f.at(0,ItemStack.EMPTY);
            fresh.setPos(suspended);
            fresh.setOnGround(false);
            fresh.fallDistance=27;
            fresh.getPersistentData().put(MoonRiver.KEY,saved);
            f.rejoined=fresh;
        });
        t.runAfterDelay(37,()->{
            var p=f.rejoined;
            t.assertTrue(!pending(p) && p.fallDistance==0 && MoonPath.safe(p,p.position())
                    && p.distanceToSqr(f.start)>0 && p.distanceToSqr(f.start)<10,"unsafe re-entry on a mined bank");
        });
        t.runAfterDelay(40,()->{
            t.assertTrue(f.c.position().distanceToSqr(f.start.add(1,0,0))<.01 && !MoonRiver.supported(f.c),
                    "guest did not return to the correct footprint");
            f.input(f.c,Command.JOIN,0);
            t.assertTrue(MoonRiver.riding(f.c)==null && MoonRiver.riding(f.b)==f.river,"replayed boarding or lost follower");
        });
        t.runAfterDelay(107,()->{
            t.assertTrue(f.b.position().distanceToSqr(f.end)<.01 && !MoonRiver.supported(f.b),"caster logout killed the river");
            f.finish();
        });
    }

    // Scope the 1.21.9+ GameTestServer flight setting to this one synchronous packet.
    private static ServerPlayer flightProbe;
    public static boolean checkingFlight(ServerPlayer player) { return flightProbe==player; }

    @GameTest(template="arena",batch="moon_float",timeoutTicks=290)
    public static void hoverBeyondEightyTicksThenExpireSafely(GameTestHelper t) {
        var f=new Banks(t);
        t.runAfterDelay(12,()->{
            f.launch();
            t.assertTrue(f.river!=null,"river missing");
        });
        f.paddle(f.a,13,20);
        for (int n=48;n<157;n++) t.runAfterDelay(n,()->{
            // Feed identical airborne motion to the supported player and a non-participant.
            for (var p:new ServerPlayer[]{f.a,f.c}) if (p.connection.isAcceptingMessages()) {
                if (p==f.c) p.setPos(f.a.position().add(4,0,0));
                p.setOnGround(false);
                p.connection.resetPosition();
                flightProbe=p;
                try {
                    p.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(p.getX(),p.getY(),p.getZ(),false));
                } finally { flightProbe=null; }
                p.connection.tick();
            }
        });
        t.runAfterDelay(172,()->{
            t.assertTrue(f.a.getY()>f.start.y+2 && f.a.connection.isAcceptingMessages() && MoonRiver.supported(f.a)
                    && !f.a.getAbilities().mayfly && !MoonRiver.supported(f.b),"hover broke or granted general flight");
            t.assertTrue(!f.c.connection.isAcceptingMessages(),"ordinary hover was not rejected by the same vanilla connection check");
            f.input(f.b,Command.JOIN,0);
            t.assertTrue(!MoonRiver.supported(f.b),"joined after the rings disappeared");
        });
        t.runAfterDelay(256,()->{
            t.assertTrue(f.a.position().distanceToSqr(f.start)<.01 && !MoonRiver.supported(f.a)
                    && !pending(f.a) && f.a.fallDistance==0
                    && f.river.snapshot().stage()==MoonSignal.Stage.END,"timeout left a suspended swimmer or rained");
            f.finish();
        });
    }

    @GameTest(template="arena",batch="moon_block")
    public static void blockedArcAndEarlyReleaseStayDry(GameTestHelper t) {
        var f=new Banks(t);
        f.launch();
        t.assertTrue(f.river==null,"instant release launched");
        f.face(f.a,f.start.add(0,-.1,3));
        f.block(0,2,1,Blocks.GLASS);
        t.assertTrue(MoonPath.pool(f.a)==null,"picked water through glass");
        f.block(0,2,1,Blocks.AIR);
        SpellNet.handle(f.a,SpellNet.Action.MOON_PRESS);
        t.runAfterDelay(12,()->{
            f.beam();
            f.face(f.a,f.end.add(0,-.35,-.5));
            var aim=MoonPath.aim(f.a,f.start);
            t.assertTrue(aim!=null && !aim.open(),"sweep did not see a head-height obstruction");
            f.launch();
            t.assertTrue(f.river==null && f.a.position().distanceToSqr(f.start)<.01,"launch through a beam");
            f.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_sm10_river_avenger",timeoutTicks=80)
    public static void boardingInvalidatesDashUntilBackOnShore(GameTestHelper t) {
        var f=new Banks(t);
        var p=f.b;
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        SpellNet.handle(p,SpellNet.Action.SELECT_AVENGER);
        long ticket=SpellNet.avengerTicket(p);
        t.assertTrue(ticket!=0,"passenger must start armed");
        t.runAfterDelay(12,()->{
            f.launch();
            t.assertTrue(f.river!=null,"no river");
            f.input(p,Command.JOIN,0);
            t.assertTrue(MoonRiver.riding(p)==f.river,"passenger did not board");
            var start=p.position();
            SpellNet.avenger(p,new EmberSignal.Input(ticket,p.getInventory().selected,EmberSignal.Move.STEP,
                    1,0,p.level().getGameTime(),0,0));
            t.assertTrue(p.position().equals(start) && SpellNet.avengerTicket(p)==ticket,"dash consumed on boarding tick");
        });
        t.runAfterDelay(15,()->{
            t.assertTrue(MoonRiver.riding(p)==f.river && SpellNet.avengerTicket(p)==0,"dash stayed active on river");
            f.input(p,Command.EXIT,0);
        });
        t.runAfterDelay(20,()->{
            long fresh=SpellNet.avengerTicket(p);
            t.assertTrue(MoonRiver.riding(p)==null && SpellNet.state(p).mode()==SpellNet.Mode.AVENGER
                    && fresh!=0 && fresh!=ticket,"dash did not rearm on shore");
            SpellNet.avenger(p,new EmberSignal.Input(ticket,p.getInventory().selected,EmberSignal.Move.STEP,
                    1,0,p.level().getGameTime(),0,0));
            t.assertTrue(SpellNet.avengerTicket(p)==fresh,"replayed a stale dash after leaving the river");
            f.finish();
        });
    }

    @GameTest(template="arena",batch="cleavetime_sm10_river",timeoutTicks=80)
    public static void boardingPausesHandCastingWithoutStealingMode(GameTestHelper t) {
        var f=new Banks(t);
        var p=f.b;
        var weapon=dev.cleavetime.vault.VaultTreasure.values()[29];
        var stack=new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(weapon.id()).orElseThrow());
        var stow=new VaultDraw(VaultDraw.STOW,weapon.id());
        f.c.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,stack);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        SpellNet.handle(p,SpellNet.Action.SELECT_FLOWER);
        t.assertTrue(SpellNet.flowerSelected(p),"flower selection failed on shore");
        t.runAfterDelay(12,()->{
            f.launch();
            t.assertTrue(f.river!=null,"river did not open");
            f.input(p,Command.JOIN,0);
            f.input(f.c,Command.JOIN,0);
            t.assertTrue(MoonRiver.riding(f.c)==f.river,"treasure blocked boarding");
            f.c.setShiftKeyDown(true);
            stow.handle(f.c);
            t.assertTrue(f.c.getMainHandItem()==stack && MoonRiver.riding(f.c)==f.river,"lost a carried weapon while swimming");
            f.c.setShiftKeyDown(false);
            f.input(f.c,Command.EXIT,0);
            t.assertTrue(MoonRiver.riding(p)==f.river && !SpellNet.flowerSelected(p),"flower input while riding");
            var rate=t.getLevel().getServer().tickRateManager().tickrate();
            MindMenu.input(p,MindMenu.OPEN);
            t.assertTrue(!MindMenu.ownsMenu(p) && rate==t.getLevel().getServer().tickRateManager().tickrate(),"passenger slowed the world");
            SpellNet.handle(p,SpellNet.Action.SELECT_GAE_BOLG);
            t.assertTrue(SpellNet.state(p).mode()==SpellNet.Mode.FLOWER,"changed passenger mode");
            f.input(p,Command.EXIT,0);
        });
        t.runAfterDelay(18,()->{
            t.assertTrue(MoonRiver.riding(p)==null && SpellNet.flowerSelected(p),"hand casting not restored");
            t.assertTrue(MoonRiver.riding(f.a)!=null,"passenger closed the caster's river");
            t.assertTrue(MoonRiver.riding(f.c)==null && f.c.getMainHandItem()==stack,"weapon did not follow the passenger to shore");
            f.c.setShiftKeyDown(true);
            stow.handle(f.c);
            t.assertTrue(f.c.getMainHandItem().isEmpty() && f.c.getInventory().countItem(stack.getItem())==1,"stow did not recover on shore");
            f.finish();
        });
    }
}
