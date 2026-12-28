package dev.cleavetime.client;

import dev.cleavetime.sword.SwordCut.Move;
import dev.cleavetime.sword.SwordCut.Stroke;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.RitualFrame.smooth;

/** Light on the moving steel, then a free, tapered wave in the plane of the cut. */
final class SwordSurge {
    private SwordSurge() {}

    record Wave(double reach,double arc,double bank,double depth,double thickness,double life) {
        double radius(double age) {
            double remaining=Math.clamp(1-age/(reach*.42+.15),0,1);
            double drift=Math.clamp(1-age/life,0,1);
            return reach-(reach-1.71)*(.85*remaining*remaining+.15*drift);
        }
        double power(double age) {
            return age<0?0:smooth((life-age)/(.63*life));
        }
        Vec3 span(Vec3 side,Vec3 aim) {
            Vec3 up=side.cross(aim);
            return side.scale(Math.cos(bank)).add(up.scale(Math.copySign(1,up.y)*Math.sin(bank)));
        }
        Vec3 ray(Vec3 aim,Vec3 span,double u) {
            return aim.scale(Math.cos(arc*u)).add(span.scale(Math.sin(arc*u)));
        }
    }

    private static final Wave RISE=new Wave(3,.52,-.56,1.32,.27,4.6);
    private static final Wave REVERSE=new Wave(3.6,.68,-.37,1.50,.32,4.8);
    private static final Wave SPLIT=new Wave(6,.47,1.54,3.04,.62,8.4);
    private static final Wave DRIVE=new Wave(4,.38,-.57,1.88,.38,5.5);
    private static final Wave HAMMER=new Wave(5.5,.91,-.164,2.57,.71,7.8);
    private static final Wave COUNTER=new Wave(4.5,.76,-.59,2.24,.52,6.5);
    private static final Wave WIND=new Wave(8,.148,1.15,4.15,.52,7.7);
    private static final Wave THRUST=new Wave(5.5,.11,.06,3.32,.36,5.3);
    private static final Wave LUNGE=new Wave(4.4,.285,-.60,1.9,.26,4.8);

    static Wave wave(boolean dark,Move move) {
        if(!dark)return switch(move) {
            case FINISH -> THRUST;
            case RUSH -> LUNGE;
            case HEAVY -> WIND;
            default -> null;
        };
        return switch(move) {
            case OPEN -> RISE;
            case RETURN -> REVERSE;
            case FINISH -> SPLIT;
            case RUSH -> DRIVE;
            case HEAVY -> HAMMER;
            case RIPOSTE -> COUNTER;
            case BACK -> null;
        };
    }

    static void gather(RitualMesh m,SwordplayMotion.Basis basis,Stroke stroke,boolean dark,boolean strong,
                       Vec3 camera,int grains) {
        double t=stroke.age()-stroke.move().impact;
        double f=smooth(stroke.age()*.97)*smooth(1+t/(strong?4.3:2.2))*smooth((1.26-t)/1.19);
        if(f<.003 || (dark && stroke.move()==Move.BACK))return;
        var blade=basis.pose(dark,stroke);
        Vec3 hilt=blade.grip().subtract(camera),start=hilt.lerp(blade.tip().subtract(camera),.23);
        Vec3 end=blade.tip().subtract(camera).add(blade.axis().scale(f*(strong?.47:.19)));
        Vec3 along=blade.cross(),across=blade.axis().cross(along);
        double force=f*(basis.eyes()?.45:1)*(strong?1:.66);
        int edge=dark?0xff002b:0xffc338,core=dark?0xff9974:0xfffddf;
        double width=force*(dark?.30:.18)*basis.scale();
        m.shaft(start,end,width,width*2.1,edge,(int)(115*force),(int)(222*force));
        for(int j=0;j<4;j++) {
            double a=j*Math.PI*.5+t*1.7;
            Vec3 n=along.scale(Math.cos(a)).add(across.scale(Math.sin(a)));
            Vec3 middle=start.lerp(end,.68).add(n.scale(width));
            Vec3 tail=end.add(n.scale(width*.23)).add(blade.axis().scale(width*(.8+.35*j)));
            m.haze(start.lerp(end,.07),end,tail,middle,dark?0x240421:0x76faff,(int)(208*force),14);
            m.shaft(start,middle,.008,width*.33,edge,0,(int)(238*force));
            m.shaft(middle,tail,width*.31,.003,core,(int)(184*force),0);
        }
        m.line(start,end,.048*force,core,(int)(248*force));
        if(strong && grains!=0)for(int i=0;i<22;i+=grains) {
            double phase=fract(i*.35406+t*.32),r=phase*phase*.73,a=i*2.4+t*.45;
            Vec3 n=along.scale(Math.cos(a)).add(across.scale(Math.sin(a)));
            var p=start.lerp(end,.2+.79*fract(i*.716)).add(n.scale(r));
            m.shaft(p,p.subtract(n.scale(.08+r*.31)).add(blade.axis().scale(.13)),
                    .004,.035,edge,0,(int)(242*force*Math.sin(phase*Math.PI)));
        }
        double flash=smooth(1-Math.abs(t+.38)/.88)*force;
        if(flash>.01) {
            Vec3 at=start.lerp(end,.78);
            SwordImpacts.flare(m,at,basis.side(),basis.up(),strong?1.48:.69,flash,edge,core);
            for(int sign=-1;sign<=1;sign+=2) {
                Vec3 tip=at.add(basis.side().scale(sign*(strong?2.82:1.26)*flash));
                m.shaft(at,tip,.053,0,edge,(int)(240*flash),0);
                m.shaft(at,tip,.012,0,0xfff5db,(int)(255*flash),0);
            }
        }
    }

    static void release(RitualMesh m,Vec3 origin,Vec3 aim,Vec3 side,boolean dark,Move move,double t,
                        boolean eyes,int grains) {
        Wave wave=wave(dark,move);
        if(wave==null || t<0 || t>=wave.life+1.6)return;
        Vec3 span=wave.span(side,aim),normal=span.cross(aim);
        double power=wave.power(t),radius=wave.radius(t);
        if(power>0) {
            double light=power*(dark?.59:.38)*(wave.life>6?1:.54);
            int floor=wave==SPLIT?1:wave==HAMMER || wave==WIND?2:0;
            if(origin.lengthSqr()<24*24)
                SwordAtmosphere.add(SwordAtmosphere.MELEE,dark,origin,aim,span,radius,t,floor,light,Math.tan(wave.arc),1);
            front(m,origin,aim,span,normal,wave,t,radius,power,dark,eyes);
        }
        if(grains!=0) {
            if(wave.life>6)jets(m,origin,aim,span,normal,wave,t,dark,eyes,grains);
            debris(m,origin,aim,span,normal,wave,t,dark,eyes,grains);
        }
    }

    // Two bowed faces share a leading edge. The rear opens as the pressure decays.
    private static void front(RitualMesh m,Vec3 origin,Vec3 aim,Vec3 span,Vec3 n,Wave wave,
                              double t,double radius,double power,boolean dark,boolean eyes) {
        int count=wave.life>6?44:24;
        double phase=t/wave.life,grow=.57+.43*smooth(t/1.56);
        int edge=dark?0xff0325:0xffc335;
        // A grazing view needs both faces. From the side their projected
        // bevels overlap, so fade the far one before quad sorting can swap them.
        double view=origin.add(aim.scale(radius)).normalize().dot(n);
        double upper=1-smooth((view-.10)/.32),lower=1-smooth((-view-.10)/.32);
        Vec3 lastLip=null,lastHigh=null,lastLow=null;
        double previous=0;
        for(int i=0;i<=count;i++) {
            double x=(double)i/count,u=x*2-1;
            double taper=Math.sqrt(1-u*u),body=grow*taper;
            Vec3 ray=wave.ray(aim,span,u);
            double ridge=Math.sin(12*u+t*1.28)+.4*Math.sin(27*u-t*1.8);
            double bend=wave==SPLIT?1.19:.51;
            Vec3 lip=origin.add(ray.scale(radius-bend*u*u*grow))
                    .add(n.scale(body*wave.thickness*(.035*ridge+.22*u)));
            double length=Math.min(radius-1.02,wave.depth*body*(1+.15*ridge-.10*u));
            Vec3 rear=lip.subtract(ray.scale(length));
            double breadth=wave.thickness*body*(.75+.34*power)*(1+.17*ridge);
            Vec3 high=rear.add(n.scale(breadth)),low=rear.subtract(n.scale(breadth*.85));
            double exposure=eyes?.16+.52*smooth((Math.abs(u)-.095)/.50):1;
            double alpha=power*exposure*(dark?1:.82)*smooth(taper*2.85);
            if(i!=0) {
                double a=(alpha+previous)*.5;
                double from=x-1./count;
                boolean shaded=false;
                if(upper>0)shaded=SwordWake.edge(m.transform(),lastHigh,high,lip,lastLip,from,x,phase,
                        dark,previous*upper,alpha*upper);
                if(lower>0)shaded=SwordWake.edge(m.transform(),lastLow,low,lip,lastLip,from,x,phase,
                        dark,previous*lower,alpha*lower);
                if(!shaded) {
                    m.haze(lastLip,lip,high,lastHigh,edge,(int)(244*a),0);
                    m.haze(lastLip,lip,low,lastLow,edge,(int)(244*a),0);
                }
                m.glow(lastLip,lip,.37*body,edge,(int)(218*a));
                m.line(lastLip,lip,.031*body,dark?0xff6966:0xffffed,(int)(243*a));
                if(dark && i%3!=1) {
                    Vec3 tip=rear.subtract(ray.scale((.21+.86*fract(i*.387))*body))
                            .add(n.scale(breadth*(i%2==0?1.53:-1.41))).add(span.scale(.21*ridge*body));
                    Vec3 root=(i%2==0?high:low).lerp(lip,.45);
                    m.haze(root,root.lerp(lastLip,.42),tip,rear,0x17031d,(int)(186*a),0);
                    m.shaft(tip,root,.004,.059,0xff0455,0,(int)(164*a));
                }
            }
            previous=alpha;
            lastLip=lip;
            lastLow=low;
            lastHigh=high;
        }
    }

    private static double fract(double x) { return x-Math.floor(x); }

    // Secondary jets spring off both shoulders of the wave. Their tips accelerate
    // away from the main sheet, then curl back as the bright seams burn out.
    private static void jets(RitualMesh m,Vec3 origin,Vec3 aim,Vec3 span,Vec3 n,Wave wave,double t,
                             boolean dark,boolean eyes,int stride) {
        for(int i=0;i<(dark?15:9);i+=stride) {
            double v=fract(i*.712+.31),w=fract(i*.457+.73),s=v>.5?1:-1;
            double delay=fract(i*.621)*1.83,age=t-delay;
            if(age<0 || age>=5.6)continue;
            double side=fract(i*.319+.13)>.5?1:-1;
            double u=(.22+.69*w)*side;
            double opacity=smooth(age/.62)*smooth((5.6-age)/3.72)*(eyes?.52:1);
            Vec3 ray=wave.ray(aim,span,u);
            Vec3 base=origin.add(ray.scale(1.43+delay*.81));
            Vec3 outward=n.scale(s*(.52+w)).add(span.scale(side*(.42+.53*v)));
            if(outward.y<-.6)outward=outward.add(0,.53,0);
            double extent=(.48+2.35*(1-Math.exp(-age*.76)))*(.73+w*.44);
            Vec3 prev=null,prevEdge=null;
            for(int j=0;j<=7;j++) {
                double x=j/7.,d=extent*(.20+.80*x);
                double turn=.46*x*x+.10*Math.sin(5*x+.72*age+i);
                Vec3 p=base.add(ray.scale(d*(.62+v*.76-turn))).add(outward.scale(d*(.19+.55*x)));
                double taper=Math.sin(x*Math.PI)*opacity;
                Vec3 rim=p.add(n.scale(s*.19*taper)).add(span.scale(side*.095*taper));
                if(j!=0) {
                    int alpha=(int)(236*opacity*Math.sin((x-1./14)*Math.PI));
                    m.haze(prev,p,rim,prevEdge,dark?0x12021b:0x72dffa,alpha,alpha/3);
                    m.glow(prev,p,.089,dark?0xd6004d:0x90f8ff,alpha/2);
                    m.line(prev,p,.028*(1.3-x),dark?i%3==0?0xff6b23:0xff0038:0xffefb0,alpha);
                }
                prev=p;
                prevEdge=rim;
            }
        }
    }

    private static void debris(RitualMesh m,Vec3 origin,Vec3 aim,Vec3 span,Vec3 n,Wave wave,double t,
                               boolean dark,boolean eyes,int stride) {
        int count=wave.life>6?(dark?172:92):(dark?67:40);
        for(int i=0;i<count;i+=stride) {
            double v=fract(.173+i*.58973),w=fract(i*.41421+.03),q=fract(i*.32472+.51);
            double born=v*v*wave.life*.44,age=t-born;
            if(age<0)continue;
            double fade=smooth((wave.life*(.51+.44*q)-age)/2.25)*smooth((wave.life+1.6-t)/2);
            if(fade<=0)continue;
            double u=fract(i*.754878+.135)*2-1,sign=fract(i*.61803+.15)>.5?1:-1;
            double scale=wave.life>6?1:.64;
            Vec3 ray=wave.ray(aim,span,u);
            Vec3 launch=origin.add(ray.scale(Math.max(1.18,wave.radius(born)-w*wave.depth*.62-.36*u*u)));
            // Some ejecta blow back across the point of contact, others run with the crest.
            Vec3 velocity=ray.scale(.03+.81*q).add(n.scale(sign*(.18+.69*w)))
                    .add(span.scale(.77*u)).add(0,.23,0).scale(scale);
            if(i%3==1)velocity=velocity.subtract(aim.scale(.68*scale));
            double ageDrag=age/(1+.105*age);
            Vec3 p=launch.add(velocity.scale(ageDrag+.22)).add(0,-.027*age*age,0);
            Vec3 travel=velocity.scale(1/(1+.105*age)).add(0,-.054*age,0);
            double size=scale*(.26+.84*fract(i*.2451))*fade;
            if(eyes) {
                double near=smooth((p.lengthSqr()-.58)/3.5);
                size*=.41+.41*near;
                fade*=(.31+.65*smooth(Math.abs(u)*2))*near;
            }
            if(dark && i%7<4) {
                double spin=age*(.95+.46*w)+i;
                Vec3 cross=travel.cross(p).normalize();
                Vec3 corner=cross.scale(size*(.021+.088*Math.abs(Math.cos(spin))));
                Vec3 point=p.add(travel.scale(size*(.13+w*.31)));
                Vec3 tail=p.subtract(travel.scale(size*(.12+q*.61)));
                Vec3 chip=p.subtract(corner.scale(.18+.62*q)).lerp(tail,w*.61);
                m.veil(tail,p.add(corner),point,chip,i%3==0?0x350324:0x0d0117,(int)(255*fade));
                if(i%3!=1)m.line(point,p.add(corner),.025*size,0xff0038,(int)(238*fade));
            } else {
                int color=dark?(q<.67?0xff0037:0xff5b12):(q<.42?0x52eaff:0xffbe2a);
                Vec3 tail=p.subtract(travel.scale(size*(.32+.85*w)));
                m.shaft(tail,p,.003,.115*size,color,0,(int)(232*fade));
                m.line(tail.lerp(p,.37),p,.021*size,dark?0xff9c57:0xffffe0,(int)(249*fade));
                if(i%3==1)m.spark(p,size*.18,color,(int)(211*fade));
            }
        }
    }
}
