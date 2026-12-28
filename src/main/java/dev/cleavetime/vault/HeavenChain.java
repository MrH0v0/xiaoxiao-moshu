package dev.cleavetime.vault;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.vault.VaultPattern.Frame;
import dev.cleavetime.vault.VaultSignal.Tether;
import dev.cleavetime.ward.RhoAias;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** A finite restraint. No teleport, AI flag, gravity flag or attribute survives the tether. */
public final class HeavenChain {
    public static final int REACH=40, TRAVEL=7, HOLD=80;
    private final Tether tether;
    private final LivingEntity target;
    private final ServerLevel level;
    private Vec3 fixed;
    private long last=Long.MIN_VALUE;

    private HeavenChain(ServerLevel level, LivingEntity target, Tether tether) {
        this.level=level;
        this.target=target;
        this.tether=tether;
    }

    public static LivingEntity select(Player owner,Frame f) {
        return VaultCast.trace(owner,f.eye(),f.position(0,0,REACH),.09).body();
    }

    private static boolean clear(Player p,Vec3 a,Vec3 b) {
        return p.level().clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p))
                .getType()==HitResult.Type.MISS;
    }

    public static Vec3 portal(Player p,Frame f,Vec3 center,int i) {
        Vec3 gate=i==0?f.position(1.86,.49,2.1):f.position(-2.24,.14,2.64);
        if (f.eye().distanceTo(center)<5 || !clear(p,f.eye(),gate))
            return VaultCast.origin(p,f,center,i);
        return gate;
    }

    static HeavenChain cast(ServerPlayer p,HeavenChain previous) {
        var level=p.serverLevel();
        var f=Frame.of(p,1);
        var victim=select(p,f);
        if (victim==null) return previous;
        Vec3 center=victim.getBoundingBox().getCenter();
        if (center.distanceToSqr(f.eye())>REACH*REACH || !clear(p,f.eye(),center)
                || RhoAias.interceptProjection(level,f.eye(),center,8)!=null) return previous;
        var gates=new ArrayList<Vec3>();
        int mask=0;
        for (int i=0;i<2;i++) {
            var gate=portal(p,f,center,i);
            if (gate!=null && clear(p,gate,center)) {
                gates.add(gate);
                mask|=1<<i;
            }
        }
        double radius=Math.max(2.6,victim.getBbWidth()*.85+1.7);
        var right=VaultPattern.tangent(f.forward());
        for (int i=0;i<4;i++) {
            double side=switch(i) {case 0->1.18; case 1->-1.4; case 2->1.61; default->-1.03;};
            double rise=switch(i) {case 0->-.22; case 1->.42; case 2->1.12; default->1.48;};
            Vec3 gate=center.add(right.scale(side*radius)).add(f.forward().scale(radius*(.27+.26*i)))
                    .add(0,radius*rise,0);
            if (clear(p,center,gate)) {
                gates.add(gate);
                mask|=1<<(i+2);
            }
        }
        if (gates.size()<2) return previous;
        if (previous!=null) previous.end();
        long now=level.getGameTime();
        var signal=new Tether(p.getId(),victim.getId(),now,now+TRAVEL+HOLD,center,mask,List.copyOf(gates));
        signal.broadcast(level);
        VaultCast.sound(level,p.position(),CleaveTime.VAULT_CHAIN.get(),.88f,1);
        return new HeavenChain(level,victim,signal);
    }

    public boolean advance(ServerPlayer p) {
        long now=level.getGameTime();
        if (now==last) return false;
        last=now;
        Vec3 center=target.getBoundingBox().getCenter();
        if (now>=tether.end() || !p.isAlive() || p.isSpectator() || p.isRemoved()
                || p.serverLevel()!=level || target.level()!=level || target.isRemoved() || !VaultCast.target(p,target)
                || p.distanceToSqr(target)>48*48 || center.distanceToSqr(tether.center())>16
                || !clear(p,p.getEyePosition(),center)) {
            end();
            return true;
        }
        if (now<tether.start()+TRAVEL) return false;
        if (fixed==null) {
            if (RhoAias.interceptProjection(level,p.getEyePosition(),center,8)!=null) {
                end();
                return true;
            }
            fixed=target.position();
            VaultCast.sound(level,center,CleaveTime.VAULT_CLASP.get(),.82f,.96f);
        }
        Vec3 pull=fixed.subtract(target.position());
        if (pull.lengthSqr()>4 || !clear(p,center,center.add(pull))) {
            end();
            return true;
        }
        if (target instanceof Mob mob) mob.getNavigation().stop();
        target.setDeltaMovement(pull.scale(.47));
        target.hurtMarked=true;
        return false;
    }

    public boolean restrains(ServerPlayer victim) {
        return target==victim && fixed!=null && victim.level()==level && level.getGameTime()<tether.end();
    }

    public void end() {
        tether.until(level.getGameTime()).broadcast(level);
    }
}
