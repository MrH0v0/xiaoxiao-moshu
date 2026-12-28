package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.time.HourField;
import dev.cleavetime.time.HourTrace;
import dev.cleavetime.time.HarvestHour;
import dev.cleavetime.time.ReturnHour;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

@EventBusSubscriber(modid="cleavetime",value=Dist.CLIENT)
public final class HourEffects {
    private static final RenderType RUNES=RenderType.entityTranslucentEmissive(CleaveTime.id("textures/rune/foundation.png"));
    private record Ink(VertexConsumer out,Matrix4f matrix,Vec3 eye) {
        void vertex(Vec3 at,int color,int alpha) {
            Vec3 p=at.subtract(eye);
            out.addVertex(matrix,(float)p.x,(float)p.y,(float)p.z).setColor(color>>16&255,color>>8&255,color&255,alpha);
        }
        void line(Vec3 a,Vec3 b,double width,int color,int alpha) {
            Vec3 side=b.subtract(a).cross(eye.subtract(a)).normalize().scale(width*.5);
            vertex(a.subtract(side),color,alpha); vertex(a.add(side),color,alpha);
            vertex(b.add(side),color,alpha); vertex(b.subtract(side),color,alpha);
        }
        void dial(Vec3 p,double r,double t,int color,int alpha) {
            for(int i=0;i<48;i++) {
                double a=Math.PI*i/24,b=Math.PI*(i+1)/24;
                line(rim(p,r,a),rim(p,r,b),Math.max(.025,r*.009),color,alpha);
                if(i%4==0) line(rim(p,r*.88,a),rim(p,r*1.025,a),Math.max(.025,r*.012),0xffe4af,alpha);
            }
            line(p,rim(p,r*.81,t),Math.max(.025,r*.009),color,alpha);
        }
        private Vec3 rim(Vec3 p,double r,double a) { return p.add(Math.sin(a)*r,0,-Math.cos(a)*r); }
        void pastSelf(Vec3 eye,Vec3 direction,double age,int alpha) {
            Vec3 f=new Vec3(direction.x,0,direction.z).normalize(),side=new Vec3(f.z,0,-f.x);
            Vec3 shoulder=eye.add(0,-.39,0),hip=eye.add(0,-.97,0);
            line(eye.add(0,.19,0),eye.add(0,-.21,0),.43,0xa9baf8,alpha);
            line(shoulder,hip,.50,0x788fdd,alpha);
            for(int sign:new int[]{-1,1}) {
                Vec3 leg=hip.add(side.scale(sign*.14));
                line(leg,leg.add(0,-.64,0).add(f.scale(sign*.09)),.18,0x8297d6,alpha);
            }
            line(shoulder.add(side.scale(-.30)),hip.add(side.scale(-.32)),.18,0xc0c7ee,alpha);
            double swing=Mth.clamp(age/8,0,1);
            Vec3 grip=shoulder.add(side.scale(.42-.55*swing)).add(f.scale(.15+.65*swing)).add(0,.32-.53*swing,0);
            line(shoulder.add(side.scale(.29)),grip,.18,0xd0d8ff,alpha);
            line(grip,grip.add(0,.54-.65*swing,0).add(f.scale(.92)),.064,0xfce6bd,alpha);
        }
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc=Minecraft.getInstance(); var l=mc.level;
        if(l==null) return;
        FlowerEffects.render(event);
        var fields=HourField.in(l); var traces=HourTrace.on(l);
        if(fields.isEmpty() && traces.isEmpty() && !AvengerEffects.visible()) return;
        var batch=mc.renderBuffers().bufferSource(); var type=RenderType.lightning();
        double now=l.getGameTime()+event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var trace : traces) {
            double age=now-trace.start();
            if (age<0 || age>=trace.duration()) continue;
            if (trace.hour()==4 && trace.path().size()==3)
                HarvestEffect.render(event, trace.path(), age);
            if (trace.hour()==6 && mc.player!=null)
                HomecomingEffect.render(event, trace, age);
        }
        if(mc.player!=null) ClockEffects.render(event,fields,traces,now);
        AvengerEffects.render(mc,event.getPoseStack().last().pose(),event.getCamera().getPosition(),now);
        var ink=new Ink(batch.getBuffer(type),event.getPoseStack().last().pose(),event.getCamera().getPosition());
        for(var f:fields) {
            if(now>=f.end() || ClockEffects.custom(f)) continue;
            var body=f.entity()<0?null:l.getEntity(f.entity());
            Vec3 p=body==null?f.center():body.position();
            double radius=f.entity()<0?(f.hour()==10?HourField.COURT_RADIUS:HourField.SMALL_RADIUS)
                    :Math.max(.72,body==null?.72:body.getBbWidth()*.7);
            int color=f.hour()==10?0xf5d38f:f.period()==0?0xb9e8ff:f.period()<0?0xffbf70:0x77bdde;
            ink.dial(p.add(0,.09,0),radius,(now-f.opened())*(f.period()==0?0:f.period()<0?.18:.03),color,166);
            if(body!=null && f.period()==0)
                ink.dial(p.add(0,body.getBbHeight()*.86,0),radius*.85,-Math.PI/6,color,118);
        }
        for(var trace:traces) {
            double age=now-trace.start(); if(age<0 || age>=trace.duration()) continue;
            int alpha=(int)(220*Mth.clamp((trace.duration()-age)/6,0,1));
            int h=trace.hour(),color=switch(h) { case 1,9,11->0xffdb92; case 5,7->0x8ae2ff; case 10->0xfff4ed; default->0xc4a9ff; };
            var pts=trace.path();
            if(h==4 || h==6 || ClockEffects.custom(trace)) continue;
            if(h==8 && pts.size()>1) ink.pastSelf(pts.getFirst(),pts.get(1).subtract(pts.getFirst()),age,alpha);
            double width=h==10?(trace.duration()<=12?.06+.23*Math.sin(Math.PI*age/trace.duration()):.023):.045;
            for(int i=1;i<pts.size() && (h!=8 || age>=6);i++) {
                Vec3 a=pts.get(i-1),b=pts.get(i);
                ink.line(a,(h==1||h==5)?a.lerp(b,.74):b,width,color,alpha);
            }
            Vec3 end=pts.getLast();
            if(h==1 && trace.subject()>=0) {
                var subject=l.getEntity(trace.subject());
                double w=subject==null?.6:subject.getBbWidth()*.55, ht=subject==null?1:subject.getBbHeight();
                // The projected footprint and body rise at the *future* position.
                ink.dial(end.add(0,.06,0),w+.22,age*.06,color,alpha);
                for(int i=0;i<4;i++) {
                    double a=Math.PI/4+i*Math.PI/2,b=a+Math.PI/2;
                    Vec3 lo=end.add(Math.cos(a)*w,0,Math.sin(a)*w),hi=lo.add(0,ht*.85,0);
                    ink.line(lo,hi,.035,color,alpha);
                    ink.line(hi,end.add(Math.cos(b)*w,ht*.85,Math.sin(b)*w),.035,color,alpha);
                }
                if(subject instanceof net.minecraft.world.entity.vehicle.AbstractMinecart) {
                    for(int j:new int[]{-1,1}) for(int k:new int[]{-1,1}) {
                        Vec3 hub=end.add(j*w*.8,.11,k*w*.7);
                        ink.line(hub.add(-.10,0,0),hub.add(.10,0,0),.16,0xffe9bd,alpha);
                    }
                }
            } else if(h!=10) ink.dial(end,.55,age*.09,color,alpha);
        }
        batch.endBatch(type);
        var marks=batch.getBuffer(RUNES);
        for(var f:fields) if(f.end()>now && !ClockEffects.custom(f)) {
            var body=f.entity()<0?null:l.getEntity(f.entity());
            var p=body==null?f.center().add(0,.45,0):body.position().add(0,body.getBbHeight()+.30,0);
            // Slots are the foundation atlas's original tally and gate strokes.
            glyph(event,marks,p,(f.hour()==4 || f.hour()==10)?4:3,.48);
        }
        for(var trace:traces) {
            double age=now-trace.start();
            if(age<0 || age>=trace.duration()) continue;
            var pts=trace.path(); int h=trace.hour();
            if(h==4 && pts.size()==3) {
                var dial=HarvestHour.Dial.read(pts);
                if (age>6 && age<trace.duration()-10) {
                    // Tally on the spindle, underneath the sun hand.
                    var pin=dial.center().add(0,.77,0).subtract(dial.forward().scale(.083*dial.radius()));
                    glyph(event,marks,pin,3,.078*dial.radius(),0x854119,255);
                }
                continue;
            }
            if(h==6) {
                if (pts.size()==2 && age>=ReturnHour.OPEN && age<ReturnHour.TRAVEL-7) {
                    // Gate at six, reverse hook at twelve. Keep the entire window clear.
                    var axis=pts.getLast().subtract(pts.getFirst());
                    double r=axis.length();
                    var center=pts.getFirst().add(0,r+.065,0).subtract(axis.scale(.11));
                    glyph(event,marks,center.add(0,-.926*r,0),4,.107*r,0x176465,255);
                    glyph(event,marks,center.add(0,.926*r,0),5,.08*r,0x854119,255);
                } else if (pts.size()==1 && trace.subject()>=0 && age>6 && age<36
                        && pts.getFirst().distanceToSqr(ink.eye)>4) {
                    glyph(event,marks,pts.getFirst().add(0,2.18,0),0,.37);
                }
                continue;
            }
            if(ClockEffects.custom(trace)) {
                if(h==3 && trace.subject()>=0 && age>7 && age<48)
                    for(var at:pts) glyph(event,marks,at.add(0,1.9,0),3,.31);
                if(h==11 && trace.subject()>=0 && age>3 && age<40)
                    glyph(event,marks,pts.getLast().add(0,2.31,0),5,.47);
                continue;
            }
            if(age>=28) continue;
            int slot=switch(h) { case 1,8,9->2; case 5,7,11->5; case 10->6; default->3; };
            glyph(event,marks,pts.getLast().add(0,.42,0),slot,.52);
        }
        batch.endBatch(RUNES);
        boolean drewItems=false;
        for(var trace:traces) if(ClockEffects.item(trace)) {
            double t=(now-trace.start())/trace.duration(); if(t<0 || t>=1) continue;
            var pts=trace.path();
            var at=ClockScenes.flight(trace.hour(),pts.getFirst(),pts.getLast(),t,trace.subject()+trace.duration()).subtract(ink.eye);
            if(at.lengthSqr()<.38) continue;
            var pose=event.getPoseStack(); pose.pushPose(); pose.translate(at.x,at.y,at.z);
            pose.mulPose(event.getCamera().rotation()); pose.scale(.8F,.8F,.8F);
            mc.getItemRenderer().renderStatic(new ItemStack(BuiltInRegistries.ITEM.byId(-trace.subject()-2)),ItemDisplayContext.GROUND,
                    0xf000f0,OverlayTexture.NO_OVERLAY,pose,batch,l,trace.subject());
            drewItems=true;
            pose.popPose();
        }
        if(drewItems) batch.endBatch();
    }
    private static void glyph(RenderLevelStageEvent event,VertexConsumer out,Vec3 at,int slot,double size) {
        glyph(event,out,at,slot,size,0xffdd9d,205);
    }
    private static void glyph(RenderLevelStageEvent event,VertexConsumer out,Vec3 at,int slot,double size,int rgb,int alpha) {
        var pose=event.getPoseStack(); Vec3 p=at.subtract(event.getCamera().getPosition());
        pose.pushPose(); pose.translate(p.x,p.y,p.z); pose.mulPose(event.getCamera().rotation());
        float u=slot%4*.25F,v=slot/4*.25F,half=(float)size/2;
        for(int i=0;i<4;i++) {
            boolean right=i==1 || i==2, top=i>=2;
            out.addVertex(pose.last().pose(),right?half:-half,top?half:-half,0).setColor(rgb>>16&255,rgb>>8&255,rgb&255,alpha)
                    .setUv(u+(right?.25F:0),v+(top?0:.25F)).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(0xf000f0).setNormal(0,0,1);
        }
        pose.popPose();
    }
}
