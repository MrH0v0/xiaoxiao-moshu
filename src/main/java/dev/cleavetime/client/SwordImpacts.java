package dev.cleavetime.client;

import dev.cleavetime.sword.SwordCut;
import dev.cleavetime.sword.SwordCut.Move;
import dev.cleavetime.sword.SwordForm;
import net.minecraft.client.ParticleStatus;
import net.minecraft.world.phys.Vec3;

/** A hit is a fixed point in the world. Sample the same hot fragments at any frame rate. */
final class SwordImpacts {
    private static final Vec3 UP=new Vec3(0,1,0);
    private SwordImpacts() {}

    static Vec3 kick(SwordCut.Impact hit,double t,int hand) {
        if(t<0 || t>=5)return Vec3.ZERO;
        boolean dark=hit.form()==SwordForm.MORGAN;
        double strength=switch(hit.move()) {
            case FINISH -> dark?1.85:.69;
            case HEAVY,RIPOSTE -> dark?1.3:.78;
            default -> dark?.42:.22;
        };
        double recoil=RitualFrame.smooth(t/.82)*RitualFrame.smooth((3-t)/2.18)
                -.24*RitualFrame.smooth((t-1.8)/1.25)*RitualFrame.smooth((5-t)/1.95);
        double tilt=switch(hit.move()) {
            case RETURN,RIPOSTE -> -.66;
            case FINISH -> .08;
            default -> .58;
        };
        return new Vec3(hit.move()==Move.OPEN && dark?-.6:1,0,hand*tilt).scale(strength*recoil);
    }

    static void draw(RitualMesh mesh,SwordCut.Burst burst,double t,Vec3 camera,ParticleStatus detail,boolean eyes) {
        if(t<0 || t>=10)return;
        var hit=burst.hit();
        boolean dark=hit.form()==SwordForm.MORGAN;
        boolean split=dark && hit.move()==Move.FINISH;
        boolean hard=hit.move()==Move.FINISH || hit.move()==Move.HEAVY || hit.move()==Move.RIPOSTE;
        Vec3 aim=hit.forward(),side=aim.cross(UP).normalize();
        if(side.lengthSqr()<.1)side=new Vec3(1,0,0);
        Vec3 up=side.cross(aim).normalize();
        Vec3 slash=split?up:side.add(up.scale(switch(hit.move()) {
            case OPEN -> dark?-.77:.62;
            case RETURN -> dark?-.33:.38;
            case RIPOSTE -> -.64;
            default -> .09;
        })).normalize();
        int edge=dark?0xff183c:0xffc339,core=dark?0xffc9aa:0xffffdd;
        int index=0;
        for(Vec3 point:hit.points()) {
            int id=index++;
            Vec3 at=point.subtract(camera);
            if(at.lengthSqr()>48*48 || at.lengthSqr()<.09)continue;
            double size=(hard?1.14:.76)*(id==0?1:.74)*(eyes?.79:1);
            double flash=RitualFrame.smooth(1-t/(hard?3.15:2.18));
            if(flash>0) {
                flare(mesh,at,slash,up.cross(aim).add(up.scale(.54)).normalize(),size,flash,edge,core);
                if(dark && hard && id==0 && detail!=ParticleStatus.MINIMAL)
                    fracture(mesh,at,slash,aim,size,t,flash,detail==ParticleStatus.ALL?9:4);
                if(split) {
                    var a=at.add(up.scale(1.17+flash*.36));
                    var b=at.subtract(up.scale(1.28));
                    mesh.shaft(a,b,.023,.35,0xfa062c,(int)(195*flash),(int)(105*flash));
                    mesh.line(a,b,.023,0xffc4a0,(int)(242*flash));
                }
            }
            if(detail==ParticleStatus.MINIMAL)continue;
            int count=id==0?(hard?26:15):9;
            if(detail==ParticleStatus.DECREASED || at.lengthSqr()>20*20)count/=2;
            for(int i=0;i<count;i++) {
                double seed=i+id*17+hit.actor()*.31+burst.start()%97;
                double v=fraction(seed*.618034),w=fraction(seed*.414214);
                double age=t-w*.68;
                double life=3.8+v*5.2;
                if(age<0 || age>=life)continue;
                double a=seed*2.399963;
                double fade=RitualFrame.smooth((life-age)/2.35);
                double speed=(.13+.26*w)*size;
                // Eject away from the face and across the cutting plane, then let gravity take over.
                Vec3 velocity=side.scale(Math.cos(a)).add(up.scale(.28+Math.sin(a)))
                        .add(aim.scale(.53-v*1.43)).scale(speed);
                double drag=age/(1+.115*age);
                Vec3 p=at.add(velocity.scale(drag+.31)).add(0,-.017*age*age,0);
                var travel=velocity.scale(1/(1+.115*age)).add(0,-.034*age,0);
                var tail=p.subtract(travel.scale((.24+.61*w)*fade));
                int hue=dark?(i%4==0?0xff763b:edge):(i%3==0?0x7be8ff:edge);
                mesh.shaft(tail,p,.006,(.054+.06*v)*size,hue,0,(int)(218*fade));
                mesh.line(tail.lerp(p,.29),p,.019*size,age<2.4?core:hue,(int)(248*fade));
                if(i%3==0)mesh.spark(p,.115*size,hue,(int)(154*fade));
                if(dark && i%4==1) {
                    Vec3 corner=side.scale(.038*size*Math.sin(a+age)).add(0,.015,0);
                    mesh.veil(tail,p.add(corner),p.add(travel.scale(.13)),p.subtract(corner),0x370617,(int)(214*fade));
                }
            }
        }
    }

    private static double fraction(double x) { return x-Math.floor(x); }

    // Only the server-confirmed point fractures. Keep the broken spokes fixed as they extend.
    private static void fracture(RitualMesh m,Vec3 at,Vec3 slash,Vec3 aim,double size,double t,double flash,int count) {
        Vec3 across=slash.cross(aim);
        double radius=size*(.18+1.63*RitualFrame.smooth((t+.5)/2.66));
        for(int i=0;i<count;i++) {
            double a=2.4*i+.11,scale=.53+.62*fraction(i*.753+.21);
            Vec3 ray=slash.scale(Math.cos(a)).add(across.scale(Math.sin(a)*.73))
                    .add(aim.scale(.84-fraction(i*.293)*1.69));
            Vec3 offset=ray.cross(aim);
            Vec3 last=at;
            for(int j=1;j<=5;j++) {
                double u=j/5.;
                Vec3 p=at.add(ray.scale(radius*scale*u))
                        .add(offset.scale(radius*(fraction(i*.657+j*.389)-.5)*.26));
                m.shaft(last,p,.15*size*(1-u),.021,0xdb0041,(int)(208*flash),(int)(121*flash));
                m.line(last,p,size*(.036-.028*u),i%3==1?0xff714e:0xf096ff,(int)(255*flash));
                last=p;
            }
        }
    }

    static void flare(RitualMesh mesh,Vec3 at,Vec3 axis,Vec3 across,double size,double fade,int edge,int core) {
        mesh.spark(at,size*.66,edge,(int)(223*fade));
        mesh.spark(at,size*.24,core,(int)(255*fade));
        for(int sign=-1;sign<=1;sign+=2) {
            Vec3 end=at.add(axis.scale(sign*size*(.39+.48*fade)));
            Vec3 barb=at.add(across.scale(sign*size*.37));
            mesh.shaft(at,end,.17*size,.005,edge,(int)(246*fade),0);
            mesh.shaft(at,end,.045*size,.003,core,(int)(255*fade),(int)(142*fade));
            mesh.shaft(at,barb,.048*size,0,core,(int)(225*fade),0);
        }
    }
}
