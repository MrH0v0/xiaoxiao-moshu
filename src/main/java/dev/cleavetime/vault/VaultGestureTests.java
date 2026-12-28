package dev.cleavetime.vault;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cleavetime")
@PrefixGameTestTemplate(false)
public final class VaultGestureTests {
    @GameTest(template="arena", batch="cleavetime_vault_stage")
    public static void vaultObserverGetsStableWeaponAndMarksExpire(GameTestHelper test) {
        var level=test.getLevel();
        long t=level.getGameTime();
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            for(var w:VaultTreasure.values()) for(var kind:VaultGesture.Kind.values()) {
                var v=new VaultGesture(334,t,kind,w,new Vec3(2,3,4),new Vec3(-1,0,0));
                buf.clear();
                VaultGesture.CODEC.encode(buf,v);
                var copy=VaultGesture.CODEC.decode(buf);
                test.assertTrue(!buf.isReadable() && copy.weapon()==w && copy.kind()==kind,"Visual ID mismatch");
                VaultGesture.receive(level,copy);
                if (v.effect()) test.assertTrue(copy.equals(v),"Lost trait position");
                else test.assertTrue(VaultGesture.active(334)!=null && VaultGesture.active(334).weapon()==w
                        && copy.center().equals(Vec3.ZERO),"Missing actor or leaked stack information");
            }
            int count=0;
            for(var ignored:VaultGesture.marks()) count++;
            test.assertTrue(count==24,"Visual queue must stay bounded");
            VaultGesture.expire(t+23);
            test.assertTrue(!VaultGesture.hasMarks() && VaultGesture.active(334)==null,"Stale gesture");
        } finally {
            buf.release();
            VaultSignal.bind(null);
        }
        test.succeed();
    }
}
