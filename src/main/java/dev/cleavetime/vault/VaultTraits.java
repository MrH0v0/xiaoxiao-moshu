package dev.cleavetime.vault;

import dev.cleavetime.ward.RhoAias;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server only. A successful primary contact may spend one small rider, never another damage event. */
public final class VaultTraits {
    private VaultTraits() {}

    private static final class State {
        long ready, sunder, brace, sever;
        ItemStack sword=ItemStack.EMPTY;
        final Map<UUID,Long> wounds=new HashMap<>();
    }
    private static final Map<LivingEntity,State> states=new WeakHashMap<>();
    private static State state(LivingEntity e) { return states.computeIfAbsent(e,k -> new State()); }
    private static boolean ready(LivingEntity e,long now) {
        State s=states.get(e);
        return s==null || now>=s.ready;
    }

    /** Bind once per draw. The field owns this handle and calls close when the instance expires. */
    public static Projection projection(ServerPlayer owner,ResourceLocation id) {
        var weapon=VaultTreasure.byId(id);
        return weapon==null ? null : new Projection(owner,weapon);
    }

    public static final class Projection implements AutoCloseable {
        private final ServerPlayer owner;
        private final ServerLevel level;
        private final VaultTreasure weapon;
        private boolean spent;
        private Projection(ServerPlayer owner,VaultTreasure weapon) {
            this.owner=owner;
            level=owner.serverLevel();
            this.weapon=weapon;
        }
        /** Call only after a successful primary hit, with the pre-swing attack scale. */
        public boolean hit(ServerPlayer player,LivingEntity target,float strength) {
            if (spent || player!=owner || owner.serverLevel()!=level || !(strength>.9F)
                    || !eligible(player,target)) return false;
            spent=true;
            return apply(weapon,player,target,player.getLookAngle(),false);
        }
        public boolean spent() { return spent; }
        @Override public void close() { spent=true; }
    }

    public static boolean melee(VaultTreasure weapon,ServerPlayer owner,LivingEntity target) {
        return apply(weapon,owner,target,owner.getLookAngle(),true);
    }

    static boolean gate(VaultTreasure weapon,ServerPlayer owner,LivingEntity target,Vec3 axis) {
        return apply(weapon,owner,target,axis,false);
    }

    private static boolean eligible(ServerPlayer owner,LivingEntity target) {
        var type=target.getType();
        return owner.isAlive() && !owner.isRemoved() && !owner.isSpectator() && target.level()==owner.level()
                && type.getCategory()==MobCategory.MONSTER && type!=EntityType.WITHER && type!=EntityType.ENDER_DRAGON
                && !(target instanceof TamableAnimal pet && pet.isTame()) && VaultCast.target(owner,target);
    }

    private static boolean grant(LivingEntity who,Holder<MobEffect> effect,int duration) {
        return !who.hasEffect(effect) && who.addEffect(new MobEffectInstance(effect,duration,0));
    }

    private static boolean apply(VaultTreasure weapon,ServerPlayer owner,LivingEntity target,Vec3 axis,boolean hand) {
        if (!eligible(owner,target)) return false;
        var level=owner.serverLevel();
        long now=level.getGameTime();
        if (!ready(owner,now) || !ready(target,now)) return false;
        int ticks=hand ? 30 : 15;
        double push=hand ? .4 : .2;
        Vec3 center=target.getBoundingBox().getCenter();
        Vec3 force=axis;
        switch (weapon.trait()) {
            case SPEED -> {
                if (!grant(owner,MobEffects.MOVEMENT_SPEED,ticks)) return false;
                center=owner.position().add(0,.18,0);
            }
            case PUSH -> {
                push(target,axis,push);
            }
            case LIGHT -> {
                if (!grant(target,MobEffects.GLOWING,ticks)) return false;
            }
            case WEAKEN -> {
                if (!grant(target,MobEffects.WEAKNESS,ticks)) return false;
            }
            case SLOW -> {
                if (!grant(target,MobEffects.MOVEMENT_SLOWDOWN,ticks)) return false;
                center=target.position().add(0,.16,0);
            }
            case PIERCE -> {
                var rear=behind(owner,target,center,axis,hand ? 2 : 1);
                if (rear==null || !ready(rear,now)) return false;
                push(rear,axis,push);
                state(rear).ready=now+40;
                force=rear.getBoundingBox().getCenter().subtract(center);
            }
            case SUNDER -> {
                var sword=target.getMainHandItem();
                if (!sword.is(ItemTags.SWORDS)) return false;
                var s=state(target);
                s.sword=sword;
                s.sunder=now+ticks;
                center=target.getEyePosition().add(0,-.18,0);
            }
            case REVENGE -> {
                if (state(owner).wounds.getOrDefault(target.getUUID(),0L)<=now
                        || !grant(target,MobEffects.WEAKNESS,ticks)) return false;
                grant(owner,MobEffects.MOVEMENT_SLOWDOWN,hand ? 10 : 5);
                force=owner.getBoundingBox().getCenter().subtract(center);
            }
            case BRACE -> {
                state(owner).brace=now+ticks;
                center=owner.position().add(0,.14,0);
            }
            case SEVER -> {
                state(target).sever=now+ticks;
            }
            case SPARK -> {
                push(target,axis,push);
                var type=target.getType();
                if (hand && (type==EntityType.SKELETON || type==EntityType.STRAY || type==EntityType.BOGGED
                        || type==EntityType.WITHER_SKELETON) && target.getUseItem().is(Items.BOW))
                    target.stopUsingItem();
            }
            case FALL -> {
                if (target.onGround() || target.getType()!=EntityType.PHANTOM && target.getType()!=EntityType.VEX)
                    return false;
                target.push(0,-push*(1-target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)),0);
            }
        }
        state(owner).ready=state(target).ready=now+40;
        VaultGesture.mark(level,owner,hand?VaultGesture.Kind.HAND:VaultGesture.Kind.MARK,weapon,center,force);
        return true;
    }

    private static void push(LivingEntity target,Vec3 axis,double power) {
        var force=axis.multiply(1,0,1).normalize().scale(power*(1-target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)));
        target.push(force.x,0,force.z);
    }

    // Resolve the nearest body before filtering allies. Do not pass through a friendly body or a pane.
    private static LivingEntity behind(ServerPlayer owner,LivingEntity hit,Vec3 from,Vec3 axis,double distance) {
        var level=owner.serverLevel();
        var end=from.add(axis.scale(distance));
        Vec3 stop=level.clip(new ClipContext(from,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,owner)).getLocation();
        LivingEntity nearest=null;
        for (var e:level.getEntitiesOfClass(LivingEntity.class,new AABB(from,stop).inflate(.08),
                e->e!=owner && e!=hit && !e.isSpectator() && e.isAlive())) {
            var box=e.getBoundingBox().inflate(.08);
            var at=box.contains(from) ? from : box.clip(from,stop).orElse(null);
            if (at!=null && at.distanceToSqr(from)<stop.distanceToSqr(from)) {
                nearest=e;
                stop=at;
            }
        }
        return nearest!=null && eligible(owner,nearest) && RhoAias.interceptProjection(level,from,stop,0)==null
                ? nearest : null;
    }

    public static void wound(ServerPlayer victim,DamageSource source) {
        if (source.getEntity() instanceof LivingEntity attacker && eligible(victim,attacker)) {
            long now=victim.level().getGameTime();
            var wounds=state(victim).wounds;
            wounds.values().removeIf(end->end<=now);
            wounds.put(attacker.getUUID(),now+40);
        }
    }

    private static boolean melee(DamageSource source) {
        return source.getDirectEntity()==source.getEntity() && (source.is(DamageTypes.MOB_ATTACK)
                || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO) || source.is(DamageTypes.PLAYER_ATTACK));
    }

    public static void unequip(LivingEntity who) {
        State s=states.get(who);
        if (s!=null) { s.sword=ItemStack.EMPTY; s.sunder=0; }
    }

    public static float swordDamage(DamageSource source,float amount) {
        if (amount>0 && source.getEntity() instanceof LivingEntity e && e.level() instanceof ServerLevel level
                && melee(source)) {
            var s=states.get(e);
            if (s!=null && s.sunder>level.getGameTime() && !s.sword.isEmpty() && s.sword==e.getMainHandItem()) {
                unequip(e);
                VaultGesture.mark(level,e,VaultGesture.Kind.BREAK,VaultTreasure.MERODACH,e.getEyePosition(),e.getLookAngle());
                return amount*.5F;
            }
        }
        return amount;
    }

    public static double knockback(LivingEntity victim,DamageSource source,double force) {
        if (victim instanceof ServerPlayer p && melee(source)) {
            var s=states.get(victim);
            if (s!=null && s.brace>p.level().getGameTime()) {
                s.brace=0;
                VaultGesture.mark(p.serverLevel(),p,VaultGesture.Kind.BREAK,VaultTreasure.DURANDAL,p.position().add(0,.15,0),p.getLookAngle());
                return force*.5;
            }
        }
        return force;
    }

    public static boolean sever(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level)) return false;
        var s=states.get(target);
        if (s==null || s.sever<=level.getGameTime()) return false;
        s.sever=0;
        var center=target.getBoundingBox().getCenter();
        VaultGesture.mark(level,target,VaultGesture.Kind.BREAK,VaultTreasure.HARPE,center,target.getLookAngle());
        return true;
    }
}
