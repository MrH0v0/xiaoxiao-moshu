package dev.cleavetime.gaebolg;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.combat.SpellDamage;
import dev.cleavetime.ward.RhoAias;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static dev.cleavetime.gaebolg.GaeBolgSignal.Result;

/** One server-side attempt, retained only while the player holds the selected empty slot. */
public final class GaeBolg {
    public static final int READY=12, END=24, COOLDOWN=48;
    public static final double REACH=3.5;
    private static final double COS=Math.cos(Math.toRadians(25));
    private static final AtomicLong IDS=new AtomicLong();
    private static final ResourceKey<DamageType> THORN=ResourceKey.create(Registries.DAMAGE_TYPE,CleaveTime.id("gae_bolg"));
    private final ServerLevel level;
    private final ServerPlayer owner;
    private final LivingEntity target;
    private final long id=IDS.incrementAndGet(), opened;
    private boolean finished;
    private Vec3 lastPoint;

    private GaeBolg(ServerPlayer p,LivingEntity victim) {
        owner=p; target=victim; level=p.serverLevel();
        opened=level.getGameTime();
        // Crouch is sampled once, on the server. A throw needs no target and never
        // turns back into a thrust if the player stands up or jumps before releasing.
        lastPoint=victim==null?p.getEyePosition().add(p.getLookAngle().scale(GaeBolgSignal.RANGE)):heart(victim);
    }

    public long id() { return id; }
    public boolean targets(ServerPlayer player) { return target==player; }
    public static Vec3 heart(LivingEntity e) { return e.position().add(0,e.getBbHeight()*.64,0); }
    public static float damage(float health) { return 4+Math.min(health,20); }
    public static boolean ready(long age) { return age>=READY && age<END; }

    static boolean enemy(ServerPlayer owner,LivingEntity target) {
        var level=owner.level();
        if (!target.isAlive() || target.isRemoved() || target.level()!=level || !target.isPickable()
                || target.isSpectator() || target instanceof ArmorStand || owner.isPassengerOfSameVehicle(target)
                || owner.isAlliedTo(target) || target.isAlliedTo(owner)) return false;
        return !(target instanceof Player p) || !p.isCreative() && owner.canHarmPlayer(p);
    }

    // Clip to collision shapes first. An ally is an obstruction, not a transparent filtered target.
    private static LivingEntity first(ServerPlayer p,Vec3 end,boolean requireClear) {
        var start=p.getEyePosition();
        var wall=p.level().clip(new ClipContext(start,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        if (wall.getType()!=HitResult.Type.MISS) {
            if (requireClear) return null;
            end=wall.getLocation();
        }
        double nearest=start.distanceToSqr(end);
        LivingEntity body=null;
        for (var e:p.level().getEntitiesOfClass(LivingEntity.class,new AABB(start,end).inflate(.01),
                e -> e!=p && e.isAlive() && !e.isSpectator() && e.isPickable())) {
            var box=e.getBoundingBox();
            Vec3 point=box.contains(start)?start:box.clip(start,end).orElse(null);
            if (point==null) continue;
            double d=start.distanceToSqr(point);
            if (d<nearest) { nearest=d; body=e; }
            else if (d==nearest) body=null; // Ambiguous overlapping bodies.
        }
        return body;
    }

    private boolean valid() {
        if (owner.isRemoved() || owner.level()!=level || !owner.isAlive() || owner.isSpectator()) return false;
        if (target==null) return true;
        if (!enemy(owner,target)) return false;
        Vec3 end=heart(target), start=owner.getEyePosition(), delta=end.subtract(start);
        if (delta.lengthSqr()>REACH*REACH || delta.dot(owner.getLookAngle())<COS*delta.length()
                || first(owner,end,true)!=target) return false;
        lastPoint=end;
        return true;
    }

    public static GaeBolg begin(ServerPlayer p) {
        boolean throwing=p.isShiftKeyDown();
        var body=throwing?null:first(p,p.getEyePosition().add(p.getLookAngle().scale(REACH)),false);
        if (!throwing && body==null) return null;
        var cast=new GaeBolg(p,body);
        if (!cast.valid()) return null;
        cast.signal(Result.DRAW,cast.lastPoint);
        return cast;
    }

    public boolean ongoing() {
        long age=level.getGameTime()-opened;
        if (finished || target!=null && age>=END || !valid()) return false;
        if (target==null && age>=READY) {
            // Refresh observers entering range without advancing the charge on the client.
            if (age%20==0) signal(Result.DRAW,owner.getEyePosition().add(owner.getLookAngle()
                    .scale(GaeBolgCharge.range(GaeBolgCharge.power(age)))));
        }
        return true;
    }

    public void cancel() {
        if (finished) return;
        finished=true;
        signal(Result.MISS,lastPoint);
    }

    public void thrust() {
        if (finished) return;
        if (!GaeBolgCharge.ready(target==null,level.getGameTime()-opened) || !valid()) { cancel(); return; }
        // Consume the attempt BEFORE invoking any damage callbacks, even if the hit is vetoed.
        finished=true;
        if (target==null) {
            var flight=new GaeBolgFlight(level,owner,id,opened);
            if (level.addFreshEntity(flight)) flight.launch();
            else signal(Result.MISS,lastPoint);
            return;
        }
        Vec3 blocked=RhoAias.thrustContact(level,owner.getEyePosition(),lastPoint);
        if (blocked!=null) { signal(Result.WARD,blocked); return; }
        if (target.hasEffect(MobEffects.LUCK)) { signal(Result.LUCK,lastPoint); return; }
        Vec3 grip=grip();
        float health=target.getHealth(), absorption=target.getAbsorptionAmount();
        var type=level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(THORN);
        var source=new Pierce(new DamageSource(type,owner),target);
        boolean hurt=strike(level,target,source,damage(health));
        // A one-health save can leave the exact same health and absorption as before.
        boolean hit=hurt && (source.saved || target.getHealth()<health || target.getAbsorptionAmount()<absorption || !target.isAlive());
        signal(hit?Result.HIT:Result.RESIST,lastPoint,grip);
    }

    // Keep the real projectile source for normal shields, armor, PvP and damage hooks.
    static void impact(ServerLevel level,ServerPlayer owner,GaeBolgFlight spear,LivingEntity target,float amount,
                       Vec3 direction,double strength,boolean direct) {
        if (!enemy(owner,target)) return;
        var source=level.damageSources().thrown(spear,owner);
        if (direct) source=new Pierce(source,target);
        if (strike(level,target,source,amount) && target.isAlive() && direction.horizontalDistanceSqr()>1e-6)
            target.knockback(strength,-direction.x,-direction.z);
    }

    // Lifetime is exactly one damage call. A neighbouring blast, reflected hit or
    // simultaneous ordinary death never inherits a pending "next totem" flag.
    private static final class Pierce extends SpellDamage {
        final int victim;
        boolean saved;
        Pierce(DamageSource source,LivingEntity target) {
            super(source);
            victim=target.getId();
        }
    }

    public static boolean shatter(LivingEntity target,DamageSource source,ItemStack consumed) {
        if (!(source instanceof Pierce pierce) || pierce.saved || pierce.victim!=target.getId()
                || !consumed.is(Items.TOTEM_OF_UNDYING) || !(target.level() instanceof ServerLevel world)
                || !(source.getEntity() instanceof ServerPlayer caster)) return false;
        pierce.saved=true;
        target.removeAllEffects();
        target.setAbsorptionAmount(0);
        long now=world.getGameTime();
        var point=heart(target);
        new GaeBolgSignal(IDS.incrementAndGet(),caster.getId(),target.getId(),now,now,
                Result.SHATTER,point,point).broadcast(world);
        return true;
    }

    // Let the native damage pipeline decide timing, facing, immunity, and cancellations.
    // A blocked hit and a veto both return false. Only spend the shield that took this blow.
    private static boolean strike(ServerLevel level,LivingEntity target,DamageSource source,float amount) {
        var shield=target.getUseItem();
        if (!shield.is(Items.SHIELD) || !target.isBlocking() || !shield.isDamageableItem()
                || target.hasInfiniteMaterials()) return SpellDamage.hit(level,target,source,amount);
        var hand=target.getUsedItemHand();
        int wear=shield.getDamageValue();
        var player=target instanceof ServerPlayer p?p:null;
        int uses=player==null?0:player.getStats().getValue(Stats.ITEM_USED,Items.SHIELD);
        boolean hit=SpellDamage.hit(level,target,source,amount);
        if (hit || shield.isEmpty() || target.getItemInHand(hand)!=shield) return hit;

        if (shield.getDamageValue()==wear) {
            // Unbreaking can suppress all wear. The player still records a real block.
            if (player!=null) {
                if (player.getStats().getValue(Stats.ITEM_USED,Items.SHIELD)==uses) return false;
            } else {
                // Legacy mobs record neither item stats nor shield wear.
                var from=source.getSourcePosition();
                if (target.isInvulnerable() || from==null || from.subtract(target.position())
                        .dot(Vec3.directionFromRotation(0,target.getYHeadRot()))<=0) return false;
            }
        }
        // Consume a single ordinary shield even with Unbreaking. The natural break
        // (e.g. a 15x hit) already returned above, including its equipment event.
        if (target.getUseItem()==shield) target.stopUsingItem();
        shield.shrink(1);
        var slot=hand==InteractionHand.MAIN_HAND?EquipmentSlot.MAINHAND:EquipmentSlot.OFFHAND;
        target.onEquippedItemBroken(Items.SHIELD,slot);
        if (shield.isEmpty() && target.getItemInHand(hand)==shield) target.setItemInHand(hand,ItemStack.EMPTY);
        return false;
    }

    private Vec3 grip() {
        var eye=owner.getEyePosition();
        var side=owner.getLookAngle().cross(new Vec3(0,1,0)).normalize();
        return eye.add(side.scale(owner.getMainArm()==HumanoidArm.RIGHT?.38:-.38)).add(0,-.64,0);
    }

    private void signal(Result result,Vec3 point) { signal(result,point,grip()); }
    private void signal(Result result,Vec3 point,Vec3 grip) {
        new GaeBolgSignal(id,owner.getId(),target==null?GaeBolgSignal.FREE_AIM:target.getId(),opened,level.getGameTime(),result,grip,point).broadcast(level);
    }
}
