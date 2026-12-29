package dev.cleavetime.avenger;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.combat.SpellDamage;
import dev.cleavetime.avenger.EmberSignal.Line;
import dev.cleavetime.ward.RhoAias;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

/** Freeze the intended lines, not the victim. Cover, shields, and the victim are checked on impact. */
public record EmberStrike(List<Line> lines, UUID victim, long impact) {
    private static final double HAND=.85, REACH=12;
    private static final AttributeModifier FRACTURE=new AttributeModifier(CleaveTime.id("ember_fracture"),
            -4, AttributeModifier.Operation.ADD_VALUE);
    private static final Map<LivingEntity, Long> marks=new WeakHashMap<>();

    static boolean hostile(Player p, LivingEntity e) {
        if (e==p || !e.isAlive() || e.isSpectator() || e.isInvulnerable() || e instanceof ArmorStand
                || e instanceof Animal || e instanceof AbstractVillager || p.isAlliedTo(e) || e.isAlliedTo(p)) return false;
        if (e instanceof net.minecraft.world.entity.OwnableEntity pet && pet.getOwnerUUID()!=null) return false;
        return !(e instanceof Player other) || (!other.isCreative() && p.canHarmPlayer(other));
    }
    // A clear ray returns the exact endpoint object. Contact with any block returns a new point.
    static Vec3 clip(Player p, Vec3 a, Vec3 b) {
        var box=new AABB(a,b).inflate(1);
        var level=p.level();
        if (!level.hasChunksAt(BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) return a;
        var h=level.clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        return h.getType()==HitResult.Type.MISS ? b : h.getLocation();
    }
    public static EmberStrike prepare(Player p, List<Line> path, boolean sweep) {
        long when=p.level().getGameTime()+3;
        if (sweep) return new EmberStrike(List.copyOf(path),null,when);
        var a=p.getEyePosition();
        var b=clip(p,a,a.add(p.getLookAngle().scale(REACH)));
        LivingEntity pick=null;
        double nearest=Double.POSITIVE_INFINITY;
        for (var e:p.level().getEntitiesOfClass(LivingEntity.class,new AABB(a,b).inflate(.15),v->hostile(p,v))) {
            var box=e.getBoundingBox().inflate(.1);
            Vec3 hit=box.contains(a) ? a : box.clip(a,b).orElse(null);
            if (hit==null || hit.distanceToSqr(a)>=nearest) continue;
            pick=e;
            nearest=hit.distanceToSqr(a);
        }
        if (pick==null || p.distanceToSqr(pick)>REACH*REACH) return null;
        Vec3 point=pick.getBoundingBox().getCenter();
        if (clip(p,a,point)!=point) return null;
        List<Line> shots=new ArrayList<>();
        for (var line:path) {
            Vec3 start=line.from().add(0,HAND,0);
            if (line.from().distanceToSqr(pick.position())<=REACH*REACH && clip(p,start,point)==point)
                shots.add(new Line(line.from(),point.add(0,-HAND,0)));
        }
        return shots.isEmpty()?null:new EmberStrike(List.copyOf(shots),pick.getUUID(),when);
    }
    List<Line> land(ServerPlayer p,List<Vec3> contacts) {
        ServerLevel level=p.serverLevel();
        Map<LivingEntity,Integer> hits=new LinkedHashMap<>();
        List<Line> visible=new ArrayList<>();
        for (var line:lines) {
            Vec3 a=line.from().add(0,HAND,0), point=line.to().add(0,HAND,0);
            Vec3 b=clip(p,a,point);
            if (a.distanceToSqr(b)<.0001) continue;
            Vec3 shield=RhoAias.interceptProjection(level,a,b,8);
            if (shield!=null) b=shield;
            visible.add(new Line(line.from(),b.add(0,-HAND,0)));
            if (victim!=null) {
                if (b==point && level.getEntity(victim) instanceof LivingEntity e && hostile(p,e)
                        && e.getBoundingBox().contains(point)) hits.merge(e,1,Integer::sum);
            } else {
                for (var e:level.getEntitiesOfClass(LivingEntity.class,new AABB(a,b).inflate(.4),v->hostile(p,v))) {
                    var box=e.getBoundingBox().inflate(.35);
                    if (!box.contains(a) && box.clip(a,b).isEmpty()) continue;
                    var center=e.getBoundingBox().getCenter();
                    if (center.subtract(b).dot(b.subtract(a))>0 && b!=point) continue;
                    if (clip(p,a,center)==center) hits.put(e,1);
                }
            }
        }
        hits.forEach((e,count)->{
            float damage=8+4*(Math.min(3,count)-1);
            hit(p,e,damage,contacts,8);
        });
        return visible;
    }
    static void hit(ServerPlayer p,LivingEntity e,float damage,List<Vec3> contacts,int shown) {
        ServerLevel level=p.serverLevel();
        boolean landed=SpellDamage.magic(level, e, p, damage);
        if (landed && contacts.size()<shown) contacts.add(e.getBoundingBox().getCenter());
        if (landed && e.isAlive()) {
            var armor=e.getAttribute(Attributes.ARMOR);
            if (armor!=null) {
                armor.removeModifier(FRACTURE.id());
                armor.addTransientModifier(FRACTURE);
                marks.put(e,level.getGameTime()+60);
            }
            e.addEffect(new MobEffectInstance(MobEffects.WITHER,60,0,false,true),p);
        }
    }
    public static void expire(ServerLevel level) {
        marks.entrySet().removeIf(entry -> {
            var e=entry.getKey();
            if (e.level()!=level || e.isAlive() && !e.isRemoved() && level.getGameTime()<entry.getValue()) return false;
            var armor=e.getAttribute(Attributes.ARMOR);
            if (armor!=null) armor.removeModifier(FRACTURE.id());
            return true;
        });
    }
}
