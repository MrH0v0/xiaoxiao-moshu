package dev.cleavetime.ward;

import net.minecraft.world.phys.Vec3;

/** Camera and hand cues in ticks, sampled at render time in both the client and the offscreen scene. */
public record WardPose(double brace, double pressure, double cast, double flash) {
    public static WardPose at(WardFrame frame,double now) {
        double age=now-frame.opened(), ending=frame.released() ? 1-WardGeometry.ease(now-frame.sampled(),0,8) : 1;
        int last=-1;
        double fracture=0;
        for(int tick:frame.breaks()) if(tick>=0){
            last=Math.max(last,tick);
            double t=age-tick;
            if(t>=0 && t<8) fracture+=Math.exp(-t*.45)*Math.sin(t*.80+.45);
        }
        if(frame.mask()==0) ending*=1-WardGeometry.ease(age-last,1,10);
        double hit=now-frame.struck();
        double contact=frame.hitLayer()>=0 && hit>=0 && hit<15 ? Math.exp(-hit*.27)*Math.sin(hit*.68+.48) : 0;
        return new WardPose(WardGeometry.ease(age,-.25,8)*ending,
                Math.clamp(contact+.35*fracture,-.65,1.25)*ending,
                WardGeometry.ease(age,0,9)*ending,
                Math.clamp(Math.max(0,contact)+.28*Math.max(0,fracture),0,1)*ending);
    }
    public Vec3 elbow(int hand) { return new Vec3(-hand*.54,-.70,-.31); }
    public Vec3 palm(int hand) {
        return new Vec3(-hand*(.47-.12*brace+.028*pressure),-.62+.41*brace-.043*pressure,
                -.37-.48*brace+.10*pressure);
    }
    public record Rear(Vec3 eye,Vec3 look) {}
    public static Rear rear(Vec3 eye, Vec3 facing, int hand, double distance) {
        Vec3 flat=new Vec3(facing.x,0,facing.z).normalize(), right=WardGeometry.across(flat);
        double level=1-WardGeometry.ease(facing.y,.01,.34);
        Vec3 camera=eye.subtract(flat.scale(distance)).subtract(0,.46,0).add(right.scale((.16-.86*level)*hand));
        Vec3 target=eye.add(flat.scale(2.0)).add(0,.03+1.05*facing.y,0);
        return new Rear(camera,target.subtract(camera).normalize());
    }
    public double fov(double base,boolean first,double effect) {
        return base*(1+(first ? 0 : -.21)*cast*effect)+(first ? 1.8 : 1.2)*pressure*effect;
    }
}
