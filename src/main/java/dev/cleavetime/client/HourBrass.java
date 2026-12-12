package dev.cleavetime.client;

import net.minecraft.world.phys.Vec3;

/** A clock face in world space. All distances below are in blocks, measured from the spindle. */
final class HourBrass {
    static final int HONEY=0xffb434, WHITE=0xfff2bb, BRASS=0xffcb66, COPPER=0xb5682b;
    static final Vec3 UP=new Vec3(0,1,0);
    static final double TAU=2*Math.PI;
    final RitualMesh mesh;
    final Vec3 center, x, y, front;

    HourBrass(RitualMesh mesh, Vec3 center, Vec3 right, Vec3 up) {
        this.mesh=mesh;
        this.center=center;
        this.x=right;
        this.y=up;
        this.front=right.cross(up).normalize();
    }

    static double ease(double progress) {
        double u=Math.clamp(progress,0,1);
        return u*u*(3-2*u);
    }

    Vec3 at(double u,double v,double depth) {
        return center.add(x.scale(u)).add(y.scale(v)).add(front.scale(depth));
    }

    Vec3 rim(double radius,double angle,double depth) {
        return at(radius*Math.cos(angle),radius*Math.sin(angle),depth);
    }

    void band(double r,double w,double z,double from,double arc,int color) {
        // A small gear hub needs far fewer faces than the sun rail across the field.
        int n=Math.max(1,(int)Math.ceil(Math.abs(arc)*Math.clamp(12*r,4,16)));
        Vec3 a=rim(r-w*.5,from,z), b=rim(r+w*.5,from,z);
        for (int i=1;i<=n;i++) {
            double t=from+arc*i/n;
            Vec3 c=rim(r+w*.5,t,z), d=rim(r-w*.5,t,z);
            mesh.chased(a,b,c,d,i%4==0 && color==BRASS?0xffdc88:color,255);
            if (w>.022)
                mesh.quad(b,b.subtract(front.scale(w*.8)),c.subtract(front.scale(w*.8)),c,0x99502b,255);
            a=d; b=c;
        }
    }

    void edge(double r,double width,double depth,double start,double arc) {
        int edges=Math.max(1,(int)Math.ceil(arc*Math.clamp(r*12,6,14)));
        Vec3 a=rim(r,start,depth);
        for (int i=1;i<=edges;i++) {
            Vec3 b=rim(r,start+i*arc/edges,depth);
            mesh.line(a,b,width,WHITE,234);
            mesh.glow(a,b,width*6,HONEY,93);
            a=b;
        }
    }

    void jewel(Vec3 c,double radius,int gem) {
        Vec3 top=c.add(y.scale(radius)), bottom=c.subtract(y.scale(radius));
        Vec3 left=c.subtract(x.scale(radius)), right=c.add(x.scale(radius));
        Vec3 tip=c.add(front.scale(radius*.38));
        mesh.chased(top,left,tip,tip,0xffe397,255);
        mesh.chased(left,bottom,tip,tip,COPPER,255);
        mesh.chased(bottom,right,tip,tip,0xe19739,255);
        mesh.chased(right,top,tip,tip,BRASS,255);
        Vec3 dx=x.scale(.63*radius), dy=y.scale(.63*radius);
        mesh.quad(tip.add(dy),tip.subtract(dx),tip.subtract(dy),tip.add(dx),gem,255);
        mesh.spark(tip.add(front.scale(radius*.04)),radius*2.16,gem,91);
    }

    void gear(double size, double angle, int teeth) {
        band(.82*size,.16*size,0,0,TAU,BRASS);
        band(.27*size,.18*size,0,0,TAU,COPPER);
        for (int i=0;i<teeth;i++) {
            double t=angle+i*TAU/teeth;
            double w=TAU/teeth*.28;
            mesh.chased(rim(.87*size,t-w,0),rim(1.04*size,t-w*.76,0),
                    rim(1.04*size,t+w*.76,0),rim(.87*size,t+w,0),BRASS,255);
        }
        for(int i=0;i<6;i++) {
            double t=angle+i*TAU/6;
            mesh.chased(rim(.3*size,t-.22,0),rim(.81*size,t-.08,0),
                    rim(.81*size,t+.08,0),rim(.3*size,t+.22,0),0xeb963b,255);
        }
        jewel(center,size*.16,WHITE);
    }
}
