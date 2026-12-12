package dev.cleavetime.client;

import com.mojang.math.Axis;
import dev.cleavetime.time.HourTrace;
import dev.cleavetime.time.ReturnHour;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import static dev.cleavetime.client.HourBrass.*;

@EventBusSubscriber(modid="cleavetime",value=Dist.CLIENT)
public final class HomecomingEffect {
    private static final int ECHO=0x68ffef;
    private static PlayerModel<AbstractClientPlayer> wide, slim;

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        HomeView.forget(Minecraft.getInstance());
        wide=slim=null;
    }

    static void render(RenderLevelStageEvent event,HourTrace trace,double age) {
        var mc=Minecraft.getInstance();
        var points=trace.path();
        if (points.isEmpty()) return;
        boolean gate=points.size()==2, arrival=trace.subject()<0;
        int id=trace.doorOwner();
        boolean own=mc.player.getId()==id;
        if (own && !gate) {
            if (arrival) HomeView.forget(mc);
            else HomeView.remember(mc,trace,age);
        }
        Vec3 foot=points.getFirst().subtract(event.getCamera().getPosition());
        Vec3 radius=gate?points.getLast().subtract(points.getFirst()):Vec3.ZERO;
        Vec3 f=gate?radius.normalize():Vec3.directionFromRotation(0,event.getCamera().getYRot()).normalize();
        Vec3 right=new Vec3(-f.z,0,f.x);
        double fade=ease(age/5)*ease((trace.duration()-age)/8);
        double r=gate?radius.length():.95;
        double open=gate?ease(age/ReturnHour.OPEN):0;
        Vec3 center=foot.add(0,r+.065,0);
        var pose=event.getPoseStack().last().pose();
        boolean view=gate && own && HomeView.draw(mc,pose,center,right,f.reverse(),r*.872*open,fade);
        var mesh=new RitualMesh(mc.renderBuffers().bufferSource(),pose,foot,f,fade);
        if (gate) {
            gate(mesh,foot,right,f,r,age,open,view);
        } else {
            imprint(mesh,foot,right,f,r,age,arrival);
        }
        mesh.finish();
        if (!arrival && mc.level.getEntity(id) instanceof AbstractClientPlayer owner) {
            Vec3 echo=gate ? center.subtract(right.scale(.26*r)).subtract(f.scale(.08*r)).add(0,-.60*r,0) : foot;
            if (gate && center.dot(f)>.24 && open>.72)
                pastSelf(mc,event,owner,echo,f,age,fade*ease((open-.72)/.28),.48*r);
            else if (!gate && foot.horizontalDistanceSqr()>1.2)
                pastSelf(mc,event,owner,foot,f,age,fade,1);
        }
    }

    static void gate(RitualMesh m,Vec3 foot,Vec3 right,Vec3 f,double r,double age,double open,boolean view) {
        if (open<.005) return;
        var center=foot.add(0,r+.065,0);
        var c=new HourBrass(m,center,right,UP);
        double radius=r*open;
        double turn=(1-open)*1.37;
        if (!view) {
            // Other players, and owners after a reconnect, see a sealed blue dial instead of a private view.
            for(int i=0;i<64;i++) {
                double a=i*TAU/64, b=(i+1)*TAU/64;
                m.haze(center,center,c.rim(.88*radius,a,0),c.rim(.88*radius,b,0),
                        i%2==0?0x10354b:0x10324a,211,243);
            }
            m.spark(center,.92*radius,0x38abbf,130);
        }
        c.band(.925*radius,.115*radius,0,0,TAU,COPPER);
        c.band(.92*radius,.062*radius,.019*r,0,TAU,BRASS);
        c.band(1.006*radius,.024*radius,.015*r,0,TAU,BRASS);
        c.edge(.866*radius,.007*radius,.03*r,0,TAU);
        c.edge(.97*radius,.005*radius,.03*r,0,TAU);
        c.edge(1.026*radius,.003*radius,.028*r,0,TAU);
        for (int i=0;i<60;i++) {
            double t=TAU*i/60+turn;
            Vec3 outer=c.rim(.914*radius,t,.04*r);
            Vec3 inner=c.rim(radius*(i%5==0?.80:.838),t,.04*r);
            m.line(inner,outer,radius*(i%5==0?.022:.009),i%2==0?WHITE:BRASS,255);
            if (i%5==0) {
                boolean key=i==45;
                c.jewel(c.rim(.926*radius,t,.057*r),radius*(key?.108:.078),key?ECHO:WHITE);
            }
        }
        for (int i=0;i<4;i++) {
            double a=switch(i) {case 0->2.47;case 1->2.06;case 2->.54;default->-.53;};
            double size=radius*(i==0?.226:i==3?.176:.132);
            Vec3 axle=c.rim(radius+size*.53,a+turn*.41,-.093*r);
            new HourBrass(m,axle,right,UP).gear(size,(i%2==0?1:-1)*(age*.069+turn),i==0?22:14);
        }
        var floor=new HourBrass(m,foot.add(0,.058,0),right,f);
        floor.edge(radius,.012*r,0,0,TAU);
        floor.edge(.83*radius,.009*r,.004,0,TAU);
        for (int i=0;i<12;i++) {
            double a=TAU*i/12-age*.016;
            floor.band(radius*.955,.021*r,0,a,.36,BRASS);
            floor.jewel(floor.rim(radius*.91,a,.017),.032*r,HONEY);
        }
        // The cyan echo stands on its own little circle behind the sill.
        if (open>.68) {
            Vec3 ghost=c.at(-.26*r,-.60*r,.08*r);
            var seal=new HourBrass(m,ghost,right,f);
            seal.edge(.26*r,.008*r,0,0,TAU);
            m.spark(ghost,.42*r,ECHO,177);
            m.shaft(ghost,ghost.add(0,.96*r,0),.43*r,.58*r,ECHO,104,48);
        }
        double finalBeat=ease((age-ReturnHour.TRAVEL+8)/8.);
        c.edge(.79*radius,.007*r,.03*r,Math.PI*1.5,TAU*age/ReturnHour.TRAVEL);
        m.spark(center,radius*1.6,WHITE,(int)(finalBeat*255));
        for(int i=0;i<80;i++) {
            double t=(age*.017+i*.61803)%1;
            double a=i*2.39996+age*.013;
            Vec3 p=c.rim(radius*(.96+.29*t),a,.24*r*t).add(0,t*.51*r,0);
            double size=r*(.003+.01*(i%5)/4)*Math.sin(Math.PI*t);
            Vec3 dx=right.scale(size),dy=UP.scale(size);
            m.veil(p.add(dy),p.subtract(dx),p.subtract(dy),p.add(dx),WHITE,219);
            m.spark(p,size*4,HONEY,182);
        }
    }

    static void imprint(RitualMesh m,Vec3 foot,Vec3 right,Vec3 f,double r,double age,boolean arrival) {
        var seal=new HourBrass(m,foot.add(0,.035,0),right,f);
        double extent=r*ease(age/9);
        seal.edge(extent,.014,0,0,TAU);
        seal.edge(.77*extent,.009,.006,0,TAU);
        for(int i=0;i<12;i++) {
            double a=TAU*i/12+age*(arrival?-.024:.024);
            seal.jewel(seal.rim(.85*extent,a,.018),.061,i%3==0?WHITE:ECHO);
            double k=(age*.036+i*.618)%1;
            double h=arrival?1-k:k;
            Vec3 p=seal.rim(extent*.86,a,h*1.94);
            m.glow(p,p.add(0,.22,0),.036,ECHO,(int)(179*Math.sin(k*Math.PI)));
            m.spark(p,.07,WHITE,174);
        }
        m.spark(foot.add(0,.3,0),.72,ECHO,198);
    }

    /** A dedicated player model avoids modifying the real player's pose or rendering equipment twice. */
    private static void pastSelf(Minecraft mc,RenderLevelStageEvent event,AbstractClientPlayer owner,
                                 Vec3 at,Vec3 facing,double age,double fade,double size) {
        echo(mc,event,owner,at,facing,age,fade,size,0x79fff9,false);
    }

    static void echo(Minecraft mc,RenderLevelStageEvent event,AbstractClientPlayer owner,
                     Vec3 at,Vec3 facing,double age,double fade,double size,int rgb,boolean mining) {
        boolean narrow=owner.getSkin().model()==PlayerSkin.Model.SLIM;
        if(narrow && slim==null) slim=new PlayerModel<>(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM),true);
        if(!narrow && wide==null) wide=new PlayerModel<>(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER),false);
        var model=narrow?slim:wide;
        model.head.yRot=(float)(.12*Math.sin(age*.085));
        model.head.xRot=(float)(.07*Math.cos(age*.126));
        model.hat.copyFrom(model.head);
        model.leftArm.xRot=mining?-.28f:(float)(-1.15+.11*Math.sin(age*.19));
        model.leftArm.zRot=mining?-.08f:-.31f;
        model.leftSleeve.copyFrom(model.leftArm);
        double stroke=ease((age-2)/3.8)-ease((age-6)/4);
        model.rightArm.xRot=mining?(float)(-2.64+1.61*stroke):-.12f;
        model.rightSleeve.copyFrom(model.rightArm);
        var stack=event.getPoseStack();
        stack.pushPose();
        stack.translate(at.x,at.y+size*(1.5+.014*Math.cos(age*.25)),at.z);
        stack.mulPose(Axis.YP.rotation((float)Math.atan2(facing.x,facing.z)));
        stack.scale((float)-size,(float)-size,(float)size);
        var batch=mc.renderBuffers().bufferSource();
        var skin=RenderType.entityTranslucentEmissive(owner.getSkin().texture(),false);
        model.renderToBuffer(stack,batch.getBuffer(skin),0xf000f0,OverlayTexture.NO_OVERLAY,
                ((int)(fade*196)<<24)|rgb);
        batch.endBatch(skin);
        if(mining) {
            model.translateToHand(net.minecraft.world.entity.HumanoidArm.RIGHT,stack);
            stack.mulPose(Axis.XP.rotationDegrees(-90));
            stack.mulPose(Axis.YP.rotationDegrees(180));
            stack.translate(.0625,.125,-.625);
            var tool=owner.getInventory().items.stream().filter(s->s.is(net.minecraft.tags.ItemTags.PICKAXES))
                    .findFirst().orElseGet(()->new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE));
            mc.getItemRenderer().renderStatic(tool,net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                    0xf000f0,OverlayTexture.NO_OVERLAY,stack,batch,mc.level,owner.getId());
            batch.endBatch();
        }
        stack.popPose();
    }
}
