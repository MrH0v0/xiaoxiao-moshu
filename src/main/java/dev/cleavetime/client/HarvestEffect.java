package dev.cleavetime.client;

import dev.cleavetime.time.HarvestHour;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import static dev.cleavetime.client.HourBrass.*;

final class HarvestEffect {
    static void render(RenderLevelStageEvent event,List<Vec3> points,double age) {
        var dial=HarvestHour.Dial.read(points);
        Vec3 base=dial.center().subtract(event.getCamera().getPosition());
        var mesh=new RitualMesh(Minecraft.getInstance().renderBuffers().bufferSource(),
                event.getPoseStack().last().pose(),base,dial.forward(),
                ease(age/6)*ease((HarvestHour.DURATION-age)/13));
        draw(mesh,dial,base,age);
        mesh.finish();
    }

    static void draw(RitualMesh m,HarvestHour.Dial dial,Vec3 base,double age) {
        var c=new HourBrass(m,base.add(0,.77,0),dial.right(),UP);
        double r=dial.radius();
        double open=ease(age/HarvestHour.RISE);
        double progress=Math.clamp((age-HarvestHour.RISE)/HarvestHour.SWEEP,0,1);
        double angle=Math.acos(progress*2-1);
        // Two concentric brass rails unroll from the western foot towards the east.
        double start=Math.PI*(1-open), span=Math.PI*open;
        c.band(r,r*.016,0,start,span,BRASS);
        c.band(r*1.045,r*.009,0,start,span,COPPER);
        c.edge(1.049*r,.0032*r,.004*r,start,span);
        c.edge(.917*r,.005*r,.005*r,start,span);
        for (int j=0;j<=60;j++) {
            double t=Math.PI*(1-j/60.);
            if (t<start) break;
            boolean major=j%5==0;
            boolean passed=t>=angle;
            Vec3 a=c.rim(r*.914,t,.01*r), b=c.rim(r*(major?.843:.886),t,.01*r);
            m.line(a,b,(major?.011:.005)*r,passed?WHITE:BRASS,245);
            if (major) {
                c.jewel(c.rim(1.023*r,t,.018*r),r*.051,passed?WHITE:0xffc252);
                if (passed) m.glow(a,b,r*.04,HONEY,155);
            }
        }
        for (int i : new int[]{-1,1}) {
            Vec3 foot=c.at(i*r,-.69,0);
            m.line(foot,c.at(i*r,.02,0),.045*r,COPPER,255);
            m.spark(foot.add(0,.24,0),.44,HONEY,190);
        }
        c.gear(.113*r,age*.049,16);
        double x=(2*progress-1)*r;
        Vec3 sun=c.rim(r,angle,.041*r);
        Vec3 hinge=c.at(0,0,.044*r);
        m.line(hinge,sun,.023*r,COPPER,255);
        m.line(hinge.add(c.front.scale(.012*r)),sun.add(c.front.scale(.012*r)),.009*r,WHITE,255);
        c.jewel(hinge.lerp(sun,.54),.034*r,WHITE);
        c.jewel(hinge,.078*r,WHITE);
        // Square solar core, eight rotating, tapered rays and an amber corona.
        var corona=new HourBrass(m,sun,c.x,UP);
        double size=r*(.056+.003*Math.sin(age*.45));
        for(int i=0;i<8;i++) {
            double a=TAU*i/8+age*.018;
            Vec3 p=corona.rim(size*1.55,a,0), q=corona.rim(size*(i%2==0?2.52:1.95),a,0);
            m.line(p,q,size*.14,WHITE,255);
            m.shaft(p,q,size*.66,size*.12,HONEY,221,62);
        }
        m.quad(corona.at(-size,-size,0),corona.at(size,-size,0),corona.at(size,size,0),
                corona.at(-size,size,0),0xfffcd9,255);
        m.spark(sun,size*4.3,HONEY,165);
        m.spark(sun,size*1.9,WHITE,173);
        if (age<HarvestHour.RISE-3 || age>HarvestHour.DURATION-6) return;
        // The lit edge crosses each plant on exactly the tick used by HarvestHour.Dial.when.
        Vec3 far=c.at(x,.12,0),near=far.add(c.front.scale(dial.depth()));
        m.shaft(sun,far.lerp(near,.63),size*1.1,2.36,HONEY,32,63);
        for(int i=0;i<=8;i++) {
            Vec3 spot=far.lerp(near,i*.125);
            m.shaft(sun,spot,size*.58,.74,0xffc351,8,33);
            m.spark(spot,.86,HONEY,83);
        }
        m.glow(far,near,.24,HONEY,213);
        for(int i=0;i<112;i++) {
            double k=(age*.046+i*.618034)%1;
            Vec3 pos=far.lerp(near,(i*.75487)%1).add(c.x.scale(.24*Math.sin(39*i+k*2)-k*.57))
                    .add(0,k*(.52+1.24*Math.pow(Math.sin(i*11),2))-.32,0);
            double w=(.018+.016*(i%4))*Math.sin(k*Math.PI);
            int tint=i%3==0?WHITE:BRASS;
            m.veil(pos,pos.add(c.x.scale(w)),pos.add(c.x.scale(w)).add(0,w,0),pos.add(0,w,0),tint,218);
            if (i%3==0) m.spark(pos,w*3.6,tint,185);
        }
    }
}
