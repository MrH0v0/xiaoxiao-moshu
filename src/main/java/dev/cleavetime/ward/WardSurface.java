package dev.cleavetime.ward;

import java.util.Comparator;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** Camera-relative draws for the seven petals, their projected membranes and the two casting lights. */
public record WardSurface(Vec3 center, Vec3 across, Vec3 up, Vec3 normal, float radius, float bow,
                          int layer, float cosine, float clock, float rupture, float strike, float opacity,
                          float hitX, float hitY, float hitStrength, float age, float open, float firstPerson) {
    public static final int STAMEN=7, PALM=8, SHEETS=9, INSCRIPTION=16, CONTACT=17, SURGE=18;
    private boolean light() { return layer==STAMEN || layer==PALM || layer>=INSCRIPTION; }
    public static final Comparator<WardSurface> PAINTER_ORDER=Comparator.comparing(WardSurface::light)
            .thenComparing(Comparator.comparingDouble((WardSurface s)->s.center.lengthSqr()).reversed());

    public static void collect(List<WardSurface> out,WardFrame f,Vec3 base,Vec3 normal,int hand,Vec3 eye,double now,boolean first) {
        double age=now-f.opened(), poseAge=f.released() ? f.sampled()-f.opened() : age;
        double fade=f.released() ? 1-WardGeometry.ease(now-f.sampled(),0,8) : 1;
        if(age<0 || fade<=0) return;
        int last=-1;
        for(int tick:f.breaks()) last=Math.max(last,tick);
        double lights=f.mask()!=0 ? fade : fade*(1-WardGeometry.ease(age-last,0,10));
        Vec3 right=WardGeometry.across(normal), up=right.cross(normal);
        Vec3 axis=WardGeometry.axisOrigin(base,normal);
        Vec3 flower=axis.add(normal.scale(WardGeometry.depth(0)));
        double radius=WardGeometry.openRadius(poseAge)*fade;
        double opening=radius/WardGeometry.FULL_RADIUS;
        double level=1-WardGeometry.ease(normal.y,.01,.34);
        Vec3 palm=first ? base.add(normal.scale(1.01)).add(right.scale(-.482*hand)).add(up.scale(-.30))
                : base.add(normal.scale(1.42)).add(right.scale(-(.16+.19*level)*hand)).add(up.scale(.29+.39*level));
        double hitAge=f.hitLayer()>=0 ? now-f.struck() : -1;
        float strike=hitAge>=0 && hitAge<20 ? (float)hitAge : -1;
        double front=1.6;
        for(int i=0;i<WardGeometry.LAYERS;i++){
            int tick=f.breaks().get(i);
            double broken=tick>=0 && age>=tick ? age-tick : -1;
            double petal=WardGeometry.petal(poseAge,i)*fade;
            double spread=WardGeometry.spread(poseAge,i)*fade;
            double position=WardGeometry.layerPosition(i,poseAge)*fade;
            double depth=WardGeometry.depth(position), bow=WardGeometry.bow(position)*opening, crest=depth+bow;
            double intact=tick<0 ? 1 : 1-WardGeometry.ease(age-tick,0,2.5);
            front+=Math.max(0,crest-front)*intact*spread;
            if(broken>14) continue;
            float strain=strike<0 ? 0 : 1f/(1+2*Math.abs(i-f.hitLayer()));
            if(petal>.005){
                // The corolla opens at one root. The seven ruled skins then leave it along the attack axis.
                var middle=flower.add(normal.scale(.018*(i-3)));
                add(out,f,eye,middle,right,up,normal,radius,WardGeometry.bow(0)*opening,i,now,broken,strike,fade,
                        strain,age,petal,first,i);
            }
            if(spread>.012){
                var middle=axis.add(normal.scale(depth));
                double opacity=fade*WardGeometry.ease(spread,0,.24);
                add(out,f,eye,middle,right,up,normal,radius,bow,
                        SHEETS+i,now,broken,strike,opacity,strain,age,opening,first,i);
            }
        }
        if(lights>.002){
            double hold=WardGeometry.ease(poseAge,0,4);
            var frontCenter=base.add(normal.scale(front+.05)).add(up.scale(first?.65:1.04+.84*level));
            double reach=WardGeometry.ease(poseAge,8,23);
            Vec3 stamen=palm.lerp(frontCenter,reach);
            if(strike>=0) {
                double pull=(1-WardGeometry.ease(strike,3,15))*.24;
                stamen=stamen.lerp(f.impact(),pull);
            }
            add(out,f,eye,palm,right,up,normal,(first?.16:1.43)*(.22+.78*hold),0,PALM,now,-1,strike,
                    lights*hold,0,age,reach,first,-1);
            add(out,f,eye,stamen,right,up,normal,(first?1.13:1.60)*(.23+.77*reach),0,STAMEN,now,-1,strike,
                    lights*WardGeometry.ease(poseAge,8,16),0,age,reach,first,-1);
            if(poseAge<21) add(out,f,eye,palm.lerp(flower,.65*reach),right,up,normal,1.44,0,INSCRIPTION,
                    now,-1,-1,lights,0,poseAge,reach,first,-1);
            if(poseAge>18 && poseAge<38) add(out,f,eye,flower,right,up,normal,4.8,0,SURGE,
                    now,-1,-1,lights,0,poseAge,reach,first,-1);
        }
        if(strike>=0) add(out,f,eye,f.impact().add(normal.scale(.035)),right,up,normal,first?1.03:1.48,0,CONTACT,
                now,-1,strike,fade*(1-WardGeometry.ease(strike,6,18)),0,age,1,first,-1);
    }
    private static void add(List<WardSurface> out,WardFrame f,Vec3 eye,Vec3 center,Vec3 right,Vec3 up,Vec3 normal,
                            double r,double bow,int layer,double now,double broken,float strike,double fade,float strain,
                            double age,double open,boolean first,int index) {
        if(r<.005 || fade<.002) return;
        Vec3 relative=center.subtract(eye);
        Vec3 plane=normal;
        if((layer==PALM || layer==CONTACT) && relative.lengthSqr()>.0001){
            plane=relative.normalize(); right=WardGeometry.across(plane); up=right.cross(plane);
        }
        Vec3 delta=f.impact().subtract(center);
        double x=delta.dot(right)/r,y=delta.dot(up)/r;
        if(broken>=0 && index>=0){
            Vec3 fracture=f.fractureUV().get(index);
            x=fracture.x; y=fracture.y;
        } else if(strike>=0 && index>=0) {
            Vec3 uv=WardGeometry.materialUV(delta.dot(right),delta.dot(up),r);
            x=uv.x; y=uv.y;
        }
        out.add(new WardSurface(relative,right,up,plane,(float)r,(float)bow,layer,
                (float)relative.normalize().dot(normal),(float)(now%2400),(float)broken,strike,(float)fade,
                (float)x,(float)y,strain,(float)Math.min(age,120), (float)open,first ? 1 : 0));
    }
}
