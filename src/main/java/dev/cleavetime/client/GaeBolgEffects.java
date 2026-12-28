package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.gaebolg.GaeBolg;
import dev.cleavetime.gaebolg.GaeBolgCharge;
import dev.cleavetime.gaebolg.GaeBolgSignal;
import dev.cleavetime.gaebolg.GaeBolgSignal.Result;
import java.util.HashMap;
import java.util.Map;
import java.util.Locale;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@EventBusSubscriber(modid=CleaveTime.ID,value=Dist.CLIENT)
public final class GaeBolgEffects {
    private static final int RED=0xff264c, PEARL=0xffe6cd, GOLD=0xffc364;
    private static final Map<Long,Beat> beats=new HashMap<>();
    private static final class Beat {
        final long first=Util.getMillis(), opened;
        Beat(long opened) { this.opened=opened; }
        long ms, changed, chargeAge=-1, posed=-1;
        GaeBolgSignal phase;
        GaeBolgEruption eruption;
        boolean checkedGround, recallLost;
        Vec3 foot, forward, drawnPalm, leadContact, rearContact;
    }

    private static long clenched, pressedAt;
    static void clench(long id) { clenched=id; pressedAt=Util.getMillis(); }
    static void clear() { beats.clear(); GaeBolgAudio.clear(); GaeBolgSignal.clear(); clenched=0; }
    static void tick(Minecraft game) {
        GaeBolgSignal.expire(game.level);
        GaeBolgAudio.tick(game);
        if (!beats.isEmpty()) beats.values().removeIf(b -> b.phase==null
                ?GaeBolgSignal.expired(game.level,b.opened):b.phase.expired(game.level));
    }

    private static long elapsed(GaeBolgSignal s) {
        var beat=beats.get(s.id());
        return beat==null?0:Math.max(0,Util.getMillis()-beat.first);
    }

    // Freeze the loaded wrist before the body crosses it. This packet's original grip is still
    // the fallback in first person or if the wielder is outside the entity renderer's range.
    static void chamber(LivingEntity actor,Vec3 palm) {
        if (!(actor instanceof Player p)) return;
        var signal=GaeBolgSignal.of(p);
        if(signal==null)return;
        var beat=beats.get(signal.id());
        if(beat!=null && signal.thrown() && GaeBolgRecall.terminal(signal.result())) {
            beat.drawnPalm=palm;
            return;
        }
        if(beat!=null && signal.result()==Result.HIT && beat.ms<270 && palm.distanceToSqr(signal.grip())<2.56) beat.drawnPalm=palm;
    }

    static GaeBolgStance.Frame pose(LivingEntity entity,float partial) {
        if (!(entity instanceof Player p) || !p.getMainHandItem().isEmpty() || !p.isAlive()) return null;
        var s=GaeBolgSignal.of(p);
        if (s==null) return null;
        boolean draw=s.result()==Result.DRAW;
        double age=(draw?p.level().getGameTime()+partial:s.tick())-s.opened();
        long ms=elapsed(s);
        if(s.thrown()) {
            var b=beats.get(s.id());
            if(!draw && ms>=(s.result()==Result.MISS?GaeBolgStance.CHECK:GaeBolgStance.THROW_END)) {
                if(b==null || b.phase!=s || b.recallLost || !GaeBolgRecall.terminal(s.result()))return null;
                double time=ms-b.changed-GaeBolgRecall.START*50.;
                if(time<0 || time>=GaeBolgRecall.END)return null;
                if(!GaeBolgRecall.available(p,s)) { b.recallLost=true; return null; }
                return GaeBolgRecall.receive(s.result(),b.chargeAge,time);
            }
            if(!draw && b!=null && b.chargeAge>=0)age=b.chargeAge;
            // The arm, its item layer and the world pass must agree on the
            // release frame even if a slow render straddles tick three.
            if(b!=null && s.result()==Result.HURL && b.ms<GaeBolgStance.LET_GO) {
                var game=Minecraft.getInstance();
                if(p==game.player && game.options.getCameraType().isFirstPerson())ms=b.ms;
                else {
                    if(b.posed<0)b.posed=ms;
                    ms=b.posed;
                }
            }
            return GaeBolgStance.overhand(s.result(),age,ms);
        }
        if (draw?age>=GaeBolg.END+4:ms>=(s.result()==Result.HIT?GaeBolgStance.END:GaeBolgStance.CHECK)) return null;
        return GaeBolgStance.sample(s.result(),age,ms);
    }

    static void handModel(AbstractClientPlayer p,PoseStack mat,MultiBufferSource out,int light,GaeBolgStance.Frame f,int sign) {
        var s=GaeBolgSignal.of(p);
        double hold=s!=null && s.id()==clenched && s.result()==Result.DRAW?
                .032*Math.clamp((Util.getMillis()-pressedAt)/65.,0,1):0;
        GaeBolgSteel.first(p,mat,out,light,f,sign,hold);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var game=Minecraft.getInstance();
        if (game.level==null || GaeBolgSignal.in(game.level).isEmpty()) return;
        Vec3 eye=event.getCamera().getPosition();
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        boolean low=game.options.particles().get()!=net.minecraft.client.ParticleStatus.ALL;
        RitualMesh mesh=null;
        boolean vapor=false;
        for (var s:GaeBolgSignal.in(game.level)) {
            boolean draw=s.result()==Result.DRAW, hit=s.result()==Result.HIT;
            double age=(draw?game.level.getGameTime()+partial:s.tick())-s.opened();
            boolean first=s.thrown() && game.player!=null && game.player.getId()==s.actor()
                    && game.options.getCameraType().isFirstPerson();
            if(draw && s.thrown()) {
                if(age>3 && game.level.getEntity(s.actor()) instanceof Player owner
                        && owner.isAlive() && !owner.isInvisible() && owner.distanceToSqr(eye)<48*48) {
                    if(mesh==null) mesh=new RitualMesh(game.renderBuffers().bufferSource(),
                            event.getPoseStack().last().pose(),Vec3.ZERO,new Vec3(0,0,-1),1);
                    vapor=true;
                    GaeBolgPressure.gather(mesh,owner,eye,age,partial,low,1,first);
                }
                continue;
            }
            if(draw && age>=GaeBolg.END+4)continue;
            // The first visible result is always frame zero, even with a delayed packet.
            if (!draw) {
                var b=beats.get(s.id());
                if (b==null) { b=new Beat(s.opened()); beats.put(s.id(),b); }
                else {
                    b.ms=b.posed>=0 && s.result()==Result.HURL?b.posed:Util.getMillis()-b.first;
                    b.posed=-1;
                }
                if (s.result()==Result.SHATTER) {
                    b.phase=s;
                    if (b.ms<GaeBolgTotem.END) {
                        if (mesh==null) mesh=new RitualMesh(game.renderBuffers().bufferSource(),
                                event.getPoseStack().last().pose(),Vec3.ZERO,new Vec3(0,0,-1),1);
                        boolean self=game.player!=null && game.player.getId()==s.target();
                        GaeBolgTotem.draw(mesh,event.getCamera(),self,s.point().subtract(eye),b.ms,low);
                    }
                    continue;
                }
                if (s.thrown()) {
                    // Later contacts have their own event tick. Keep the pose on the original
                    // throw clock when an early shield contact arrives during the follow-through.
                    if(b.chargeAge<0)b.chargeAge=s.tick()-s.opened();
                    if (b.phase!=s) { b.phase=s; b.changed=b.ms; }
                    // A cancelled long draw must keep one return clock beyond the original cooldown.
                    if (s.result()==Result.MISS) continue;
                    long phase=b.ms-b.changed;
                    boolean end=GaeBolgRecall.terminal(s.result());
                    boolean normal=b.ms<=3500 && (s.flying() || phase<=GaeBolgCharge.aftermath(s.power()));
                    long recall=phase-GaeBolgRecall.START*50;
                    // A spent edge only returns on the final contact. A later spell owns the hands.
                    if(end && !b.recallLost && recall>=0 && recall<GaeBolgRecall.END) {
                        var p=game.level.getEntity(s.actor()) instanceof Player player?player:null;
                        if(!GaeBolgRecall.available(p,s)) b.recallLost=true;
                        else if(recall<=GaeBolgRecall.TRAVEL+9) {
                            int sign=p.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT?-1:1;
                            if(mesh==null)mesh=new RitualMesh(game.renderBuffers().bufferSource(),
                                    event.getPoseStack().last().pose(),Vec3.ZERO,new Vec3(0,0,-1),1);
                            var f=GaeBolgRecall.receive(s.result(),b.chargeAge,recall);
                            Vec3 palm=b.drawnPalm==null?GaeBolgRecall.palm(p,partial):b.drawnPalm;
                            if(p==game.player && game.options.getCameraType().isFirstPerson() && f!=null)
                                palm=GaeBolgRecall.closePalm(p,eye,partial,f,sign);
                            GaeBolgRecall.trace(mesh,s,eye,palm,recall,sign,low);
                        }
                    }
                    if(!normal)continue;
                    if (mesh==null) mesh=new RitualMesh(game.renderBuffers().bufferSource(),
                            event.getPoseStack().last().pose(),Vec3.ZERO,new Vec3(0,0,-1),1);
                    vapor=true;
                    boolean left=game.level.getEntity(s.actor()) instanceof LivingEntity thrower
                            && thrower.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT;
                    if (!b.checkedGround && s.result()==Result.HURL) {
                        b.checkedGround=true;
                        if (game.level.getEntity(s.actor()) instanceof LivingEntity p && p.onGround()
                                && !p.isPassenger() && !p.isSwimming() && !p.isFallFlying()) {
                            b.foot=p.getPosition(partial);
                            b.forward=s.point().subtract(s.grip()).normalize();
                            var stance=GaeBolgStance.overhand(Result.HURL,b.chargeAge,GaeBolgStance.PLANT);
                            float yaw=net.minecraft.util.Mth.rotLerp(partial,p.yBodyRotO,p.yBodyRot);
                            b.leadContact=stance.contact(true,left?-1:1,yaw,p.getScale());
                            b.rearContact=stance.contact(false,left?-1:1,yaw,p.getScale());
                        }
                    }
                    if(b.ms<GaeBolgStance.LET_GO && s.result()==Result.HURL && game.level.getEntity(s.actor()) instanceof Player p
                            && !p.isInvisible())
                        GaeBolgPressure.gather(mesh,p,eye,b.chargeAge+b.ms/50.,partial,low,
                                1-GaeBolgStance.ramp(b.ms,0,GaeBolgStance.LET_GO),first);
                    if(b.foot!=null && b.ms<668)
                        GaeBolgPressure.recoil(mesh,b.foot.subtract(eye),b.leadContact,b.rearContact,b.forward,
                                b.ms,GaeBolgCharge.drive(s.power()),low,left?-1:1,first);
                    GaeBolgJavelin.paint(mesh,s,eye,b.ms,phase,low,left?-1:1,first);
                    if(s.result()==Result.BURST && game.player!=null) {
                        if(b.eruption==null) b.eruption=new GaeBolgEruption(game.level,game.player,s,low);
                        b.eruption.draw(mesh,eye,phase,low);
                    }
                    continue;
                }
                if (b.ms>(hit?GaeBolgStance.END:GaeBolgStance.CHECK)) continue;
            }
            var victim=game.level.getEntity(s.target());
            Vec3 point=s.point();
            double skin=.38;
            if (victim instanceof LivingEntity e) {
                if (draw) point=GaeBolg.heart(e).add(e.getPosition(partial).subtract(e.position()));
                skin=Math.min(.85,e.getBbWidth()*.69);
            }
            if (mesh==null) mesh=new RitualMesh(game.renderBuffers().bufferSource(),
                    event.getPoseStack().last().pose(),Vec3.ZERO,new Vec3(0,0,-1),1);
            var frame=GaeBolgStance.sample(s.result(),age,elapsed(s));
            var chamber=hit?beats.get(s.id()).drawnPalm:null;
            GaeBolgScar.draw(mesh,frame,eye,point,chamber==null?s.grip():chamber,skin,
                    victim==game.player && game.options.getCameraType().isFirstPerson(),low);
            if(hit && frame.ms()>=365) {
                var beat=beats.get(s.id());
                if(!beat.checkedGround) {
                    beat.checkedGround=true;
                    if(game.level.getEntity(s.actor()) instanceof Player p && p.onGround() && !p.isPassenger()
                            && !p.isSwimming() && p.getDeltaMovement().horizontalDistance()<.055) {
                        int sign=p.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT?1:-1;
                        var step=new Vec3(sign*3.468/16.,1.48,-10.66/16.);
                        var foot=p.getPosition(partial).add(EaStance.feetOffset(step,p.yBodyRot,p.getScale()));
                        if(!game.level.isEmptyBlock(net.minecraft.core.BlockPos.containing(foot.add(0,-.09,0)))) {
                            beat.foot=foot;
                            beat.forward=Vec3.directionFromRotation(0,p.yBodyRot);
                        }
                    }
                }
                if(beat.foot!=null) GaeBolgScar.foot(mesh,frame,beat.foot.subtract(eye),beat.forward,low);
            }
        }
        if(vapor) GaeBolgVapor.finish();
        if(mesh!=null) mesh.finish();
    }

    private static final String HUD="hud.cleavetime.gae_bolg";
    static Component hint(Minecraft game) {
        var s=GaeBolgSignal.of(game.player);
        if (s!=null) {
            long now=game.level.getGameTime(), age=now-s.opened();
            if (s.result()==Result.DRAW) {
                if(s.thrown()) {
                    if(age<GaeBolg.READY) return Component.translatable(HUD+"_throw_draw");
                    double power=GaeBolgCharge.power(age);
                    return Component.translatable(HUD+(power>=GaeBolgCharge.LIMIT?"_throw_peak":"_throw_ready"),
                            RelicText.value(power>=GaeBolgCharge.LIMIT?Integer.toString(GaeBolgCharge.LIMIT)
                                    :String.format(Locale.ROOT,"%.2f",power)));
                }
                return Component.translatable(HUD+(GaeBolg.ready(age)?"_ready":"_draw"));
            }
            if (now-s.tick()<12) return Component.translatable(HUD+"_"+s.result().name().toLowerCase(Locale.ROOT));
            if (age<GaeBolg.COOLDOWN)
                return Component.translatable(HUD+"_cool",String.format(Locale.ROOT,"%.1f",(GaeBolg.COOLDOWN-age)/20.));
        }
        return Component.translatable(HUD);
    }

    static void hud(Minecraft game,GuiGraphics gui) {
        int self=game.player.getId(), cx=gui.guiWidth()/2, cy=gui.guiHeight()/2;
        boolean warn=false;
        for (var s:GaeBolgSignal.in(game.level)) {
            if (s.result()==Result.SHATTER) continue;
            boolean incoming=s.target()==self;
            if (!incoming && s.actor()!=self) continue;
            long age=game.level.getGameTime()-s.opened(), ms=elapsed(s);
            boolean draw=s.result()==Result.DRAW,hit=s.result()==Result.HIT;
            if (draw?!s.thrown() && age>=GaeBolg.END+4:ms>500) continue;
            int x=cx, y=cy, side=1;
            if (incoming) {
                var enemy=game.level.getEntity(s.actor());
                var position=draw && enemy!=null?enemy.position():s.grip();
                var delta=position.subtract(game.player.position()).multiply(1,0,1).normalize();
                var forward=Vec3.directionFromRotation(0,game.player.getYRot());
                double right=forward.cross(new Vec3(0,1,0)).dot(delta);
                side=right<0?-1:1;
                if (draw) {
                    x+=(int)(right*52);
                    y-=(int)(forward.dot(delta)*32);
                    warn=true;
                } else {
                    x-=69;
                    y=gui.guiHeight()-52;
                }
            }
            if (s.thrown()) {
                if (draw) {
                    int span=(int)(15-9*GaeBolgStance.ramp(age,0,GaeBolg.READY));
                    int ink=age>=GaeBolgCharge.FULL?0xffffedcc:age>=GaeBolg.READY?0xffffbb68:0xffdd3751;
                    double power=GaeBolgCharge.power(age);
                    if(age>=GaeBolg.READY) for(int j=0;j<GaeBolgCharge.LIMIT;j++) {
                        int at=x+3*j-22;
                        int top=y+13-(j%5==4?2:0);
                        gui.fill(at,top,at+2,y+16,0x9821061d);
                        if(power>=j+1)gui.fill(at,top,at+2,y+15,j%5==4?ink:0xfffc3451);
                    }
                    for (int i=-1;i<=1;i+=2) {
                        int start=x+i*span;
                        gui.fill(start-1,y-3,start+1,y+4,ink);
                        gui.fill(start+i*2-1,y-1,start+i*2+1,y+2,ink);
                    }
                }
                continue;
            }
            if (s.result()==Result.WARD) {
                gui.fill(x-10,y-1,x+11,y+2,0xffff97ee);
                continue;
            }
            int gap=hit?6:draw?9+(int)(9*(1-Math.clamp(age/12.,0,1))):9+(int)(ms*.024);
            int tint=0xff000000|(hit?RED:s.result()==Result.LUCK?GOLD:PEARL);
            for (int d=-1;d<=1;d+=2) {
                int ox=x+d*gap, oy=y-d*gap, len=hit?gap*2:5;
                gui.fill(ox-Math.max(len*d,0)-1,oy-1,ox-Math.min(len*d,0)+2,oy+2,tint);
                gui.fill(ox-1,oy+Math.min(len*d,0)-1,ox+2,oy+Math.max(len*d,0)+2,tint);
            }
            if (incoming && hit) {
                double trace=GaeBolgStance.trail(ms);
                for (int i=0;i<3 && i<3*trace;i++) {
                    int a=x+side*(10+i*8), h=(i==1?1:-1);
                    gui.fill(Math.min(a,a+side*7),y-1,Math.max(a,a+side*7),y+1,tint);
                    gui.fill(a-1,Math.min(y,y+5*h),a+1,Math.max(y,y+5*h),tint);
                }
            }
        }
        if (warn) RelicText.hint(gui,game.font,Component.translatable(HUD+"_warn").getVisualOrderText(),
                cx,cy-51,PEARL);
    }
}
