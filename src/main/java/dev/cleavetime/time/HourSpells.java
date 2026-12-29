package dev.cleavetime.time;

import dev.cleavetime.combat.SpellDamage;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

@EventBusSubscriber(modid="cleavetime")
public final class HourSpells {
    private static final int RANGE=48;
    private record Slash(Vec3 eye,List<Vec3> rays,double reach,long time) {}
    private record Court(HourField field,List<Slash> strokes) {}
    private record Echo(ServerPlayer caster,Slash swing,long contact) {}
    private record ReturnFlight(AbstractArrow arrow, List<Vec3> path,int next) {}
    private static final class Effects {
        final Map<UUID,Slash> swings=new HashMap<>();
        final Map<UUID,Court> courts=new HashMap<>();
        final Map<UUID,ReturnFlight> arrows=new HashMap<>();
        final Map<UUID,HarvestHour> harvests=new HashMap<>();
        final Map<UUID,ReturnHour> doors=new HashMap<>();
        final Map<UUID,ForgeHour> furnaces=new HashMap<>();
        final Map<UUID,VolleyHour> shields=new HashMap<>();
        final Map<UUID,HourDrops.Pickup> pickups=new HashMap<>();
        final Map<UUID,EchoMiner> miners=new HashMap<>();
        final Map<UUID,BlastRepair> repairs=new HashMap<>();
        final List<Echo> echoes=new ArrayList<>();
    }
    private static final Map<ServerLevel,Effects> LEVELS=new WeakHashMap<>();
    private static Effects effects(ServerLevel level) { return LEVELS.computeIfAbsent(level,l->new Effects()); }
    private HourSpells() {}
    private static BlockHitResult sight(ServerPlayer p) {
        Vec3 eye=p.getEyePosition();
        return clip(p,eye,eye.add(p.getLookAngle().scale(RANGE)));
    }
    private static BlockHitResult clip(Entity e,Vec3 a,Vec3 b) {
        return e.level().clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,e));
    }
    private static Entity target(ServerPlayer p,Vec3 end) {
        Vec3 eye=p.getEyePosition(); Entity result=null; double best=eye.distanceToSqr(end)+.01;
        for(var e:p.level().getEntities(p,new AABB(eye,end).inflate(1),e->e.isAlive() && !(e instanceof Player)
                && (e instanceof LivingEntity || e instanceof AbstractMinecart || e instanceof Projectile))) {
            var box=e.getBoundingBox().inflate(.35);
            Vec3 hit=box.contains(eye)?eye:box.clip(eye,end).orElse(null);
            if(hit!=null && eye.distanceToSqr(hit)<best) { result=e; best=eye.distanceToSqr(hit); }
        }
        return result;
    }
    public static void press(ServerPlayer p,int hour) {
        var l=p.serverLevel(); var hit=sight(p);
        Vec3 end=hit.getLocation();
        if (hour==4 && effects(l).harvests.containsKey(p.getUUID())) return;
        Entity body=target(p,end);
        if(hour==3 && body==null && p.getVehicle()!=null) body=p.getVehicle();
        Vec3 aim=body==null?end:body.position();
        boolean ok=switch(hour) {
            case 1 -> {
                HourField.cast(p,1,p,p.position(),400,1);
                if(body!=null) forecast(p,body);
                p.displayClientMessage(Component.translatable("mind.cleavetime.h1.aim"),true);
                yield true;
            }
            case 2 -> {
                if (hit.getType()==HitResult.Type.MISS && body==null || p.getXRot()>62) aim=p.position();
                HourField.cast(p,2,null,aim,120,10);
                l.playSound(null,BlockPos.containing(aim),SoundEvents.BEACON_DEACTIVATE,SoundSource.PLAYERS,.8f,1.26f);
                yield true;
            }
            case 3 -> {
                if (hit.getType()==HitResult.Type.BLOCK && l.getBlockEntity(hit.getBlockPos()) instanceof net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity) {
                    var jobs=effects(l).furnaces;
                    if (jobs.containsKey(p.getUUID())) yield true;
                    var job=ForgeHour.cast(p,hit.getBlockPos(),jobs.values());
                    if(job!=null) jobs.put(p.getUUID(),job);
                    yield job!=null;
                }
                if(body==null) yield false;
                HourField.cast(p,hour,body,aim,120,p.isShiftKeyDown()?4:-1); yield true;
            }
            case 4 -> {
                var harvests=effects(l).harvests;
                var harvest=HarvestHour.cast(p);
                if (harvest==null) yield false;
                harvests.put(p.getUUID(),harvest);
                yield true;
            }
            case 5 -> {
                if (p.isShiftKeyDown()) yield returnVolley(p,body==null && hit.getType()==HitResult.Type.MISS?
                        p.getEyePosition().add(p.getLookAngle().scale(6)):aim);
                effects(l).shields.computeIfAbsent(p.getUUID(),key->new VolleyHour(p));
                yield true;
            }
            case 6 -> ReturnHour.press(p, effects(l).doors);
            case 7 -> {
                if(!p.isShiftKeyDown()) yield effects(l).pickups.computeIfAbsent(p.getUUID(),
                        id->HourDrops.Pickup.begin(p))!=null;
                if(!(body instanceof LivingEntity living)) yield false;
                var path=LocalTime.pastPath(l,body,60);
                if(!LocalTime.reprise(l,living,60)) yield false;
                HourTrace.show(l,7,body.getId(),28,path); yield true;
            }
            case 8 -> p.isShiftKeyDown()?replay(p):
                    effects(l).miners.computeIfAbsent(p.getUUID(),id->EchoMiner.cast(p,hit))!=null;
            case 9 -> p.isShiftKeyDown() && p.getAbilities().instabuild?
                    hit.getType()!=HitResult.Type.MISS && HourStructures.build(p,hit.getBlockPos()):
                    effects(l).repairs.computeIfAbsent(p.getUUID(),id->BlastRepair.cast(p,end))!=null;
            case 10 -> {
                var court=effects(l).courts.remove(p.getUUID());
                if(court!=null) {
                    HourField.endCourt(p);
                    HourTrace.show(l,10,p.getId(),0,List.of(p.position()));
                    shatter(l,court.field);
                    yield true;
                }
                Vec3 center=p.position();
                var f=HourField.cast(p,10,null,center,160,0);
                l.playSound(null,p.blockPosition(),SoundEvents.BELL_BLOCK,SoundSource.PLAYERS,1.1f,.55f);
                effects(l).courts.put(p.getUUID(),new Court(f,new ArrayList<>())); yield true;
            }
            case 11 -> RecallBell.ring(p,aim.distanceToSqr(p.position())>24*24?p.position():aim);
            default -> false;
        };
        if(ok) {
            p.swing(InteractionHand.MAIN_HAND,false);
            l.playSound(null,p.blockPosition(),SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,.62F,1.35F-hour*.045F);
        } else p.displayClientMessage(Component.translatable("mind.cleavetime.h"+hour+".aim"),true);
    }
    public static void release(ServerPlayer p,int hour) {
        if(hour==5) {
            var shield=effects(p.serverLevel()).shields.remove(p.getUUID());
            if (shield!=null) shield.finish(true);
        }
        if(hour==6) {
            var door=effects(p.serverLevel()).doors.get(p.getUUID());
            if (door!=null) door.release();
        }
    }
    static List<Vec3> predict(Entity e) {
        List<Vec3> pts=new ArrayList<>(); Vec3 at=e.position(),v=e.getDeltaMovement();
        pts.add(at);
        if(e instanceof AbstractMinecart cart) {
            if(v.horizontalDistanceSqr()<.00005) return pts;
            Vec3 direction=v.normalize();
            for(int i=0;i<24;i++) {
                Vec3 a=cart.getPosOffs(at.x,at.y,at.z,.5),b=cart.getPosOffs(at.x,at.y,at.z,-.5);
                if(a==null && b==null) break;
                Vec3 next=a==null?b:b==null?a:a.subtract(at).dot(direction)>=b.subtract(at).dot(direction)?a:b;
                Vec3 step=next.subtract(at);
                if(step.dot(direction)<.005) break;
                pts.add(next); direction=step.normalize(); at=next;
            }
        } else if(e instanceof Creeper c && (c.isIgnited() || c.getSwellDir()>0)) {
            for(int i=0;i<=24;i++) pts.add(at.add(3*Math.cos(i*Math.PI/12),.12,3*Math.sin(i*Math.PI/12)));
        } else if(e instanceof Mob mob && mob.getNavigation().getPath()!=null && !mob.getNavigation().getPath().isDone()) {
            var path=mob.getNavigation().getPath();
            for(int i=path.getNextNodeIndex();i<path.getNodeCount() && pts.size()<16;i++)
                pts.add(path.getEntityPosAtNode(e,i));
        } else if(e instanceof Mob mob && mob.getTarget()!=null && (mob.isUsingItem() || mob.isAggressive())) {
            pts.add(clip(e,e.getEyePosition(),mob.getTarget().getEyePosition()).getLocation());
        } else {
            for(int i=0;i<12 && v.lengthSqr()>.0004;i++) {
                Vec3 next=at.add(v); var hit=clip(e,at,next); pts.add(hit.getLocation());
                if(hit.getType()!=HitResult.Type.MISS) break;
                at=next;
                if(e instanceof Projectile) v=v.scale(.99).add(0,e.isNoGravity()?0:-.05,0);
            }
        }
        return pts;
    }
    private static boolean forecast(ServerPlayer p,Entity target) {
        var pts=predict(target); if(pts.size()<2) return false;
        HourTrace.show(p.serverLevel(),1,target.getId(),40,pts); return true;
    }
    private static boolean returnVolley(ServerPlayer p,Vec3 at) {
        var l=p.serverLevel(); int count=0;
        for(var a:l.getEntitiesOfClass(AbstractArrow.class,new AABB(at,at).inflate(9),a->a.isAlive()
                && a.getOwner()!=p && !a.isNoPhysics() && a.getDeltaMovement().lengthSqr()>.002)) {
            if(count>=32) break;
            var path=LocalTime.pastPath(l,a,64);
            if(path.size()<2 || path.getFirst().distanceToSqr(path.get(1))<1e-6) continue;
            a.setOwner(p);
            a.setNoPhysics(true);
            a.setDeltaMovement(Vec3.ZERO);
            a.hurtMarked=true;
            effects(l).arrows.put(a.getUUID(),new ReturnFlight(a,path,1));
            HourTrace.show(l,5,a.getId(),18,path); count++;
        }
        return count!=0;
    }
    private static void flyBack(ServerLevel l,Effects fx) {
        var it=fx.arrows.entrySet().iterator();
        while(it.hasNext()) {
            var entry=it.next(); var f=entry.getValue(); var a=f.arrow;
            if(a.isRemoved()) { it.remove(); continue; }
            Vec3 dest=f.path.get(f.next),step=dest.subtract(a.position());
            // Give vanilla the real return segment, including its block/entity collision and arrow damage.
            a.setNoPhysics(false); a.setDeltaMovement(step);
            a.setYRot((float)Math.toDegrees(Math.atan2(step.x,step.z)));
            a.hurtMarked=true;
            if(f.next+1>=f.path.size()) it.remove();
            else entry.setValue(new ReturnFlight(a,f.path,f.next+1));
        }
    }
    @SubscribeEvent public static void attack(AttackEntityEvent event) {
        if(event.getEntity() instanceof ServerPlayer p)
            remember(p,p.getEyePosition(),List.of(p.getLookAngle()),4.5);
    }
    public static void remember(ServerPlayer p,Vec3 eye,List<Vec3> rays,double reach) {
        effects(p.serverLevel()).swings.put(p.getUUID(),new Slash(eye,List.copyOf(rays),reach,p.level().getGameTime()));
    }
    private static boolean replay(ServerPlayer p) {
        var swing=effects(p.serverLevel()).swings.get(p.getUUID());
        if(swing==null || p.level().getGameTime()-swing.time>160 || p.distanceToSqr(swing.eye)>64*64) return false;
        var echoes=effects(p.serverLevel()).echoes;
        if(echoes.stream().anyMatch(e->e.caster==p)) return false;
        trace(p,swing,8,26);
        echoes.add(new Echo(p,swing,p.level().getGameTime()+7));
        return true;
    }
    public static boolean cut(ServerPlayer p) {
        var court=effects(p.serverLevel()).courts.get(p.getUUID());
        if(court==null || p.level().getGameTime()>=court.field.end() || p.distanceToSqr(court.field.center())>16*16) return false;
        Vec3 eye=p.getEyePosition();
        Slash swing=new Slash(eye,List.of(p.getLookAngle()),12,p.level().getGameTime());
        court.strokes.add(swing);
        if(court.strokes.size()<3) trace(p,swing,10,(int)(court.field.end()-swing.time));
        else {
            HourField.endCourt(p); effects(p.serverLevel()).courts.remove(p.getUUID());
            shatter(p.serverLevel(),court.field);
            HourTrace.show(p.serverLevel(),10,p.getId(),0,List.of(swing.eye));
            for(var s:court.strokes) trace(p,s,10,12);
            strike(p,court.strokes,12);
            p.serverLevel().playSound(null,p.blockPosition(),SoundEvents.TRIDENT_THUNDER.value(),SoundSource.PLAYERS,.8F,1.4F);
        }
        return true;
    }
    private static void trace(ServerPlayer p,Slash s,int hour,int ticks) {
        List<Vec3> line=new ArrayList<>(); line.add(s.eye);
        for(Vec3 ray:s.rays) line.add(clip(p,s.eye,s.eye.add(ray.scale(s.reach))).getLocation());
        HourTrace.show(p.serverLevel(),hour,p.getId(),ticks,line);
    }
    private static void strike(ServerPlayer p,List<Slash> strokes,float damage) {
        Map<LivingEntity,Integer> hits=new HashMap<>();
        for(var s:strokes) {
            Set<LivingEntity> hit=new HashSet<>();
            Vec3 previous=s.rays.getFirst();
            for(Vec3 ray:s.rays) {
                int steps=Math.max(1,(int)Math.ceil(previous.distanceTo(ray)*s.reach/.65));
                for(int i=1;i<=steps;i++) {
                    Vec3 end=clip(p,s.eye,s.eye.add(previous.lerp(ray,(double)i/steps).normalize().scale(s.reach))).getLocation();
                    for(var mob:p.level().getEntitiesOfClass(LivingEntity.class,new AABB(s.eye,end).inflate(.6),
                            e->!(e instanceof Player) && e.isAlive()))
                        if(mob.getBoundingBox().inflate(.42).clip(s.eye,end).isPresent()) hit.add(mob);
                }
                previous=ray;
            }
            hit.forEach(e->hits.merge(e,1,Integer::sum));
        }
        hits.forEach((e,n)->{
            SpellDamage.hit(p.serverLevel(),e,p.damageSources().magic(),n*damage);
            Vec3 d=e.position().subtract(strokes.getFirst().eye).normalize();
            e.push(d.x*.65,.25,d.z*.65); e.hurtMarked=true;
        });
    }
    public static void before(ServerLevel l) {
        var fx=LEVELS.get(l);
        if(fx!=null) {
            flyBack(l,fx);
            fx.shields.values().removeIf(VolleyHour::tick);
            var iter=fx.echoes.iterator();
            while(iter.hasNext()) {
                var echo=iter.next();
                if(!echo.caster.isAlive() || echo.caster.serverLevel()!=l) { iter.remove(); continue; }
                if(l.getGameTime()>=echo.contact) { strike(echo.caster,List.of(echo.swing),7); iter.remove(); }
            }
        }
    }
    private static void shatter(ServerLevel l,HourField field) {
        HourTrace.show(l,10,-1,18,List.of(field.center()));
        l.playSound(null,BlockPos.containing(field.center()),SoundEvents.GLASS_BREAK,SoundSource.PLAYERS,1,.62f);
    }
    public static void after(ServerLevel l) {
        HourField.expire(l);
        BlastRepair.tick(l);
        var fx=LEVELS.get(l);
        if(fx!=null) {
            fx.harvests.values().removeIf(harvest -> harvest.finished(l));
            fx.furnaces.values().removeIf(job -> job.finished(l));
            fx.doors.values().removeIf(door -> door.finished(l));
            fx.pickups.values().removeIf(job->job.finished(l));
            fx.miners.values().removeIf(job->job.finished(l));
            fx.repairs.values().removeIf(job->job.finished(l));
            fx.courts.values().removeIf(c->{
                if(c.field.end()>l.getGameTime()) return false;
                shatter(l,c.field);
                return true;
            });
            fx.swings.values().removeIf(s->l.getGameTime()-s.time>160);
        }
        HourStructures.tick(l); RecallBell.tick(l);
    }
    public static void cancel(ServerPlayer p) {
        Effects fx=LEVELS.get(p.serverLevel());
        if (fx==null) return;
        var shield=fx.shields.remove(p.getUUID());
        if(shield!=null) shield.finish(false);
        var door=fx.doors.remove(p.getUUID());
        if (door!=null) door.close(p.serverLevel());
        if(fx.courts.remove(p.getUUID())!=null) {
            HourField.endCourt(p);
            HourTrace.show(p.serverLevel(),10,p.getId(),0,List.of(p.position()));
        }
    }
    public static void unload(ServerLevel l) {
        LEVELS.remove(l); HourField.unload(l); HourStructures.unload(l); RecallBell.unload(l); BlastRepair.unload(l);
    }
}
