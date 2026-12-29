package dev.cleavetime.sword;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.combat.SpellDamage;
import dev.cleavetime.net.SpellNet;
import dev.cleavetime.sword.SwordCut.Move;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import java.util.Comparator;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** One server clock per wielder. An input never supplies a target, range, or damage value. */
@EventBusSubscriber(modid=CleaveTime.ID)
public final class Swordplay {
    private static final int LINK_TICKS=27;
    private ItemStack held=ItemStack.EMPTY;
    private SwordForm form;
    private Move move;
    private int age, link, recovery;
    private LivingEntity contact;
    private float bonus;

    public void clear() {
        held=ItemStack.EMPTY;
        move=null;
        age=link=recovery=0;
    }

    private boolean equipped(ServerPlayer p) {
        return held==p.getMainHandItem() && SpellNet.canChannel(p) && !p.isUsingItem() && !p.isSpectator();
    }

    public void start(ServerPlayer p, SwordForm sword, boolean back) {
        if(!equipped(p)) clear();
        if(p.isUsingItem() || p.isSpectator() || recovery>0 || p.getAttackStrengthScale(.5f)<.78f)return;
        held=p.getMainHandItem();
        form=sword;
        Move next=p.isShiftKeyDown() ? Move.HEAVY : back ? Move.BACK : p.isSprinting() ? Move.RUSH
                : link==1 ? Move.RETURN : link==2 ? Move.FINISH : Move.OPEN;
        link=0;
        begin(p,next);
        if(next==Move.RUSH || next==Move.BACK && !dark()) {
            if(!p.isPassenger() && !p.isFallFlying() && p.onGround()) {
                Vec3 dir=Vec3.directionFromRotation(0,p.getYRot());
                double speed=next==Move.BACK ? -.78 : dark() ? .63 : 1.08;
                if(speed>0) {
                    // Stop short of a nearby opponent rather than propelling the player through it.
                    for(var e:p.serverLevel().getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(4),
                            e->SwordBeam.enemy(p,e))) {
                        Vec3 delta=e.position().subtract(p.position());
                        double along=delta.dot(dir);
                        if(along>0 && delta.subtract(dir.scale(along)).lengthSqr()<1.6)
                            speed=Math.min(speed,Math.max(0,(along-1.6)*.48));
                    }
                }
                p.setDeltaMovement(dir.scale(speed).add(0,p.getDeltaMovement().y,0));
                p.hurtMarked=true;
            }
        }
    }

    private boolean dark() { return form==SwordForm.MORGAN; }
    private void begin(ServerPlayer p,Move next) {
        move=next;
        age=0;
        recovery=next.recovery;
        SwordSignal.broadcast(p,new SwordCut(p.getId(),form,move),true);
        var swing=switch(next) {
            case OPEN -> dark()?CleaveTime.MORGAN_LIFT:CleaveTime.EXCALIBUR_CUT;
            case RETURN -> dark()?CleaveTime.MORGAN_RETURN:CleaveTime.EXCALIBUR_RETURN;
            case RUSH -> dark()?CleaveTime.MORGAN_RUSH:CleaveTime.EXCALIBUR_RUSH;
            case BACK -> dark()?CleaveTime.MORGAN_GUARD:CleaveTime.EXCALIBUR_BACK;
            case RIPOSTE -> CleaveTime.MORGAN_PARRY;
            case HEAVY,FINISH -> dark()?CleaveTime.MORGAN_COIL:CleaveTime.EXCALIBUR_COIL;
        };
        // The same 5-tick intake tightens to the 4-tick finisher. It contains no discharge.
        float pitch=next==Move.FINISH?(float)Move.HEAVY.impact/next.impact:1f;
        var at=p.getEyePosition();
        p.serverLevel().playSound(null,at.x,at.y-.32,at.z,swing.get(),SoundSource.PLAYERS,.83f,pitch);
    }

    public void tick(ServerPlayer p) {
        if(move==null)return;
        if(!equipped(p) || ++age>LINK_TICKS) { clear(); return; }
        if(recovery>0)recovery--;
        if(age==move.impact-1 && (move==Move.FINISH || move==Move.HEAVY || move==Move.RUSH || move==Move.RIPOSTE))
            plant(p);
        if(age!=move.impact)return;
        if(move==Move.BACK && dark()) {
            p.resetAttackStrengthTicker();
            return;
        }
        if(p.getAttackStrengthScale(.5f)<.84f && move!=Move.RIPOSTE) { link=0; return; }
        resolve(p);
    }

    @SubscribeEvent
    public static void incoming(LivingIncomingDamageEvent event) {
        var source=event.getSource();
        if(source.getDirectEntity() instanceof ServerPlayer wielder && source.is(DamageTypes.PLAYER_ATTACK)) {
            var attack=SpellNet.melee(wielder);
            if(attack!=null && attack.contact==event.getEntity() && attack.bonus>0)
                event.setAmount(event.getAmount()+attack.bonus);
        }
        if(!(event.getEntity() instanceof ServerPlayer p) || !(source.getDirectEntity() instanceof LivingEntity enemy)
                || !(source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.PLAYER_ATTACK)))return;
        var guard=SpellNet.melee(p);
        if(guard==null || guard.move!=Move.BACK || !guard.dark() || guard.age>=6 || !guard.equipped(p)
                || !SwordBeam.enemy(p,enemy) || !p.hasLineOfSight(enemy) || p.distanceToSqr(enemy)>25)return;
        Vec3 incoming=enemy.position().subtract(p.position()).multiply(1,0,1).normalize();
        if(incoming.dot(Vec3.directionFromRotation(0,p.getYRot()))<.45)return;
        // Only the first frontal blow qualifies. Resolve the return outside this damage call.
        event.setAmount(event.getAmount()*.2f);
        guard.begin(p,Move.RIPOSTE);
    }

    private record Hit(LivingEntity target, double along, boolean central) {}
    private record Arc(double reach,double halfWidth,double spread,float extra,float splash,double push) {}

    private void plant(ServerPlayer p) {
        if(!p.onGround() || p.isPassenger() || p.isInWater())return;
        var dir=Vec3.directionFromRotation(0,p.getYRot());
        double side=p.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT?.155:-.155;
        var foot=p.position().add(dir.scale(.43)).add(dir.z*side,0,-dir.x*side);
        var level=p.serverLevel();
        var pos=BlockPos.containing(foot.x,foot.y-.09,foot.z);
        var material=level.getBlockState(pos);
        if(material.getCollisionShape(level,pos).isEmpty())return;
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,material),foot.x,foot.y+.055,foot.z,
                dark()?9:5,.15,.025,.11,.064);
    }

    private Arc arc(ServerPlayer p) {
        double base=p.entityInteractionRange();
        return switch(move) {
            case OPEN -> dark() ? new Arc(base,.24,.18,0,3,.08) : new Arc(base+.55,.2,0,0,0,0);
            case RETURN -> dark() ? new Arc(base+.6,.48,.54,2,8,.17) : new Arc(base+.35,.32,.46,1,6,.12);
            case FINISH -> dark() ? new Arc(6,.82,0,6,12,.5) : new Arc(5.5,.42,0,5,10,.68);
            case RUSH -> dark() ? new Arc(4,.42,.24,3,7,.26) : new Arc(4.4,.35,0,2,6,.14);
            case BACK -> new Arc(3,.4,.52,0,4,.85);
            case HEAVY -> dark() ? new Arc(5.5,.75,.92,7,14,.65) : new Arc(8,1.1,.07,3,10,1.18);
            case RIPOSTE -> new Arc(4.5,.74,.62,0,16,.72);
        };
    }

    private void resolve(ServerPlayer p) {
        var level=p.serverLevel();
        var a=arc(p);
        Vec3 origin=p.getEyePosition(), forward=p.getLookAngle();
        // A committed wave has its own sound even on a miss. Cancelled windups never reach here.
        var wave=switch(move) {
            case FINISH -> dark()?CleaveTime.MORGAN_SPLIT:CleaveTime.EXCALIBUR_THRUST;
            case HEAVY -> dark()?CleaveTime.MORGAN_WAVE:CleaveTime.EXCALIBUR_WIND;
            case RIPOSTE -> CleaveTime.MORGAN_RIPOSTE;
            default -> null;
        };
        if(wave!=null) {
            var at=origin.add(forward.scale(1.05));
            level.playSound(null,at.x,at.y-.32,at.z,wave.get(),SoundSource.PLAYERS,.91f,1f);
        }
        Vec3 end=origin.add(forward.scale(a.reach));
        var hits=new ArrayList<Hit>();
        for(var target:level.getEntitiesOfClass(LivingEntity.class,new AABB(origin,origin).inflate(a.reach+1),
                e->SwordBeam.enemy(p,e) && e.isAttackable() && !e.isPassengerOfSameVehicle(p))) {
            AABB box=target.getBoundingBox();
            Vec3 offset=box.getCenter().subtract(origin);
            double along=offset.dot(forward);
            if(along<0 || box.distanceToSqr(origin)>a.reach*a.reach)continue;
            Vec3 onRay=origin.add(forward.scale(Math.min(a.reach,along)));
            boolean central=box.contains(origin) || box.clip(origin,end).isPresent();
            double width=a.halfWidth+a.spread*along;
            if(!central && box.distanceToSqr(onRay)>width*width)continue;
            Vec3 point=box.clip(origin,end).orElse(box.getCenter());
            if(level.clip(new ClipContext(origin,point,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p))
                    .getType()!=HitResult.Type.MISS)continue;
            hits.add(new Hit(target,along,central));
        }
        hits.sort(Comparator.comparing(Hit::central).reversed().thenComparingDouble(Hit::along));
        var impacts=new ArrayList<Vec3>();
        boolean primary=false;
        for(var hit:hits) {
            var target=hit.target;
            var bounds=target.getBoundingBox();
            boolean landed;
            if(!primary && move!=Move.RIPOSTE) {
                primary=true;
                float before=target.getHealth()+target.getAbsorptionAmount();
                // Keep vanilla crits, attributes, enchantments, shield checks and attack callbacks.
                contact=target;
                bonus=a.extra;
                try { p.attack(target); } finally { contact=null; }
                landed=target.getHealth()+target.getAbsorptionAmount()<before;
                if(landed)link=move==Move.OPEN ? 1 : move==Move.RETURN ? 2 : 0;
            } else {
                if(a.splash<=0)break;
                float sweep=(float)(p.getAttributeValue(Attributes.SWEEPING_DAMAGE_RATIO)
                        *p.getAttributeValue(Attributes.ATTACK_DAMAGE));
                landed=SpellDamage.hit(level,target,level.damageSources().playerAttack(p),a.splash+sweep);
            }
            if(!landed)continue;
            if(a.push>0)target.knockback(a.push,-forward.x,-forward.z);
            if(impacts.size()<SwordCut.Impact.LIMIT) {
                var center=bounds.getCenter().add(0,bounds.getYsize()*.09,0);
                impacts.add(bounds.clip(origin,center).orElse(center));
            }
        }
        if(!impacts.isEmpty()) {
            SwordSignal.broadcast(p,new SwordCut.Impact(p.getId(),form,move,forward,impacts),true);
            // A sweep may damage a crowd. Anchor one contact to the first confirmed point.
            var at=impacts.getFirst();
            var impact=dark() ? (wave!=null?CleaveTime.MORGAN_HEAVY_HIT:CleaveTime.MORGAN_HIT)
                    : (wave!=null?CleaveTime.EXCALIBUR_HEAVY_HIT:CleaveTime.EXCALIBUR_HIT);
            level.playSound(null,at.x,at.y,at.z,impact.get(),SoundSource.PLAYERS,wave!=null?.86f:.77f,1f);
        }
        if(!primary)p.resetAttackStrengthTicker();
    }
}
