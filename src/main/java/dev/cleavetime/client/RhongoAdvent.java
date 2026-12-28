package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleavetime.rhongo.RhongoSignal;
import dev.cleavetime.rhongo.RhongoSignal.Phase;
import dev.cleavetime.rhongo.Rhongomyniad;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.util.Mth;

import static dev.cleavetime.client.RhongoStance.ease;
import static dev.cleavetime.client.RhongoStance.pulse;

/** Only the projection follows the hand. The communion, launch and blast live in world space. */
final class RhongoAdvent {
    private static final int HOT=0xfffee4, SUN=0xffcf22, ROSE=0xff4238, AMBER=0xff7a0e;
    private static final double TAU=Math.PI*2;
    private RhongoAdvent() {}

    static void cast(PoseStack mat,MultiBufferSource out,Vec3 grip,Vec3 axis,Vec3 right,
                     boolean eyes,RhongoSignal s,double now,double reach) {
        if (s.phase()!=Phase.PROJECT && s.phase()!=Phase.MANIFEST) return;
        double age=s.effectAge(now-s.started());
        var matrix=mat.last().pose();
        boolean near=eyes || matrix.m30()*matrix.m30()+matrix.m31()*matrix.m31()+matrix.m32()*matrix.m32()<32*32;
        var ink=new HandLight(mat,out.getBuffer(RitualMesh.LIGHT));
        if (s.phase()==Phase.PROJECT) {
            RhongoArrival.project(ink,grip,axis,right,eyes,near,age,reach);
        } else if (!s.planted()) {
            var x=eyes?right:new Vec3(-1,0,0);
            var up=new Vec3(0,eyes?1:-1,0);
            var front=eyes?new Vec3(0,0,-1):up.cross(x);
            RhongoArrival.motes(ink,grip,x,up,front,eyes,near,age);
        }
    }

    /** Small local wake under the caster. This follows feet, never the independently locked target. */
    static void pressure(RitualMesh m,LivingEntity player,Vec3 camera,RhongoSignal s,double age,float partial) {
        if (age<0 || player.isVisuallySwimming() || player.isSleeping()) return;
        boolean form=s.phase()==Phase.MANIFEST;
        if (!form && (!player.onGround() || player.getVehicle()!=null || player.isCrouching())) return;
        double duration=form?Rhongomyniad.MANIFEST:Rhongomyniad.AIM;
        if (age>=duration) return;
        boolean vertical=form || s.manifested();
        if (vertical && !form) age=RhongoStance.ritual(age);
        double end=vertical?24:duration;
        Vec3 origin=player.getPosition(partial).subtract(camera);
        if (origin.lengthSqr()>32*32) return;
        double scale=player.getScale();
        boolean inHand=player.getEyePosition(partial).distanceToSqr(camera)<.16;
        double hit=8.32;
        double t=age-hit;
        double fade=ease(age/(hit-.4))*(1-ease((age-end+6)/6));
        double burst=t<0?0:1-ease(t/(vertical?1.81:6.8));
        double pull=vertical?pulse(age,17,3.5,.1,5.7):0;
        double step=t<0?0:1-Math.pow(1-Math.min(1,t/7.86),2.51);
        float yaw=(float)Math.toRadians(Mth.rotLerp(partial,player.yBodyRotO,player.yBodyRot));
        Vec3 seat=s.planted() ? s.socket().subtract(camera) :
                vertical?RhongoExposure.seat(player,partial).subtract(camera):origin.add(0,.035*scale,0);
        if (form) {
            double dawn=age-Rhongomyniad.REVEAL;
            RhongoArrival.ground(m,seat,age,scale,inHand);
            if (dawn>0 && dawn<23.4) RhongoArrival.corona(m,seat,yaw,scale,dawn,inHand);
            if (dawn>=0 && dawn<6.92) discharge(m,seat,dawn,scale,yaw);
            if (dawn>.54 && dawn<10.16) groundRoll(m,seat,dawn*.266,scale*1.27,yaw);
            return;
        }
        if(!vertical && age<30)
            igniting(m,origin,age,scale,yaw,inHand);
        if(vertical && t>=0) {
            if(t>.17 && t<2.69) groundRoll(m,seat,t,scale,yaw);
            if(age>=13.55) invocation(m,seat,age,scale,inHand);
        }
        int sectors=24;
        Vec3 old=null,lip=null;
        for (int j=0;j<=sectors;j++) {
            double a=j*TAU/sectors;
            Vec3 dir=new Vec3(Math.cos(a),0,Math.sin(a));
            Vec3 far=seat.add(dir.scale(scale*(2.68+.84*pull)));
            Vec3 edge=seat.add(dir.scale(scale*(.11+2.28*step))).add(0,scale*(.044+.081*Math.sin(3*a)*step),0);
            if (j!=0) {
                m.haze(seat,seat,far,old,vertical?0x351647:0x321732,(int)(156*fade),0);
                if (vertical && burst>0) {
                    m.haze(lip,edge,seat,seat,0xff8b52,(int)(105*burst),0);
                    m.shaft(lip,edge,.13*scale,.19*scale,0xffda91,(int)(231*burst),(int)(196*burst));
                }
            }
            old=far;lip=edge;
        }
        if (vertical) pool(m,seat,scale*(.36+.36*burst+.65*pull),SUN,(int)(212*fade));
        for(int k=0;k<37;k++) {
            double f=(k*.618+age*(.051+.017*Math.sin(2.6*k)))%1.;
            double radial=vertical?1.46-1.32*f:1.45-.59*f;
            double a=k*2.4+(vertical?.8:-.6)*f;
            double height=vertical?.07+f*f*(.51+1.33*pull):.11+f*(.61+.73*Math.sin(2.5*k)+1.61*fade);
            double r=scale*(radial+.19*Math.sin(k+.31*age)+burst*step*.79);
            Vec3 p=seat.add(Math.cos(a)*r,height*scale,Math.sin(a)*r);
            Vec3 q=p.add(-.24*r*Math.cos(a+.39),scale*(.021+.23*f*f),-.24*r*Math.sin(a+.39));
            int light=(int)(fade*221*Math.sin(Math.PI*f));
            m.shaft(p,q,.006,.046*scale,k%3==0?HOT:AMBER,0,light);
            if (k%5==2) m.spark(q,.049*scale,0xffb945,light);
        }
    }

    // Twin fire fronts follow the caster's hips as the point is raised.
    // The outer wall curls behind the shoulders. The inner lobes roll forward
    // on the ground, keeping the middle clear even from inside the wake.
    private static void igniting(RitualMesh m,Vec3 at,double age,double scale,float yaw,boolean eye) {
        double weight=pulse(age,8.44,8.44,9.21,12.1);
        if(weight<.001) return;
        Vec3 side=new Vec3(1,0,0).yRot(-yaw).scale(scale);
        Vec3 face=new Vec3(0,0,1).yRot(-yaw).scale(scale);
        Vec3 rise=new Vec3(0,scale,0);
        double climb=ease(age/7);
        double heat=weight*(eye?.38:.64);
        if(!eye) {
            // Backlight at chest height. Stop at the silhouette using world depth,
            // so a player standing between the caster and a wall still sees cover.
            Vec3 behind=at.subtract(face.scale(.61)).add(rise.scale(1.34));
            m.spark(behind,2.92*scale,0xff9918,(int)(78*weight));
            m.spark(behind,1.42*scale,0xffda2a,(int)(76*weight));
        }
        for(int sign=-1;sign<=1;sign+=2) {
            Vec3 outward=side.scale(sign);
            for(int bank=0;bank<2;bank++) {
                if(eye && bank==0) continue;
                double x=bank==0?2.14:1.72,z=bank==0?-.684:.74;
                Vec3 root=at.add(outward.scale(x)).add(face.scale(z));
                double h=(bank==0?5.28:3.83)*(.12+.88*climb);
                double r=bank==0?1.41:.75;
                double lit=heat*(bank==0?.82:.61);
                // Unroll a small part of the incandescent cloud atlas vertically.
                // A travelling phase moves the lobes; the texture never tiles across its seam.
                Vec3[] old=new Vec3[7];
                double[] last=new double[7];
                for(int k=0;k<=10;k++) {
                    double f=k*.1,phase=age*.36-f*8+sign*2.46+bank;
                    double bend=.113*Math.sin(phase)+.051*Math.cos(2.11*phase);
                    double depth=.23*Math.cos(phase*.63);
                    Vec3 prev=null,corner=null;
                    double front=0,back=0;
                    for(int j=0;j<=6;j++) {
                        double a=j/3.-1;
                        double rad=r*(a+bend*(.54+1.17*f)+.085*Math.sin(phase+j*3.16));
                        double high=h*f*(.92+.061*Math.sin(3.12*j+phase)+.062*Math.sin(2.19*j));
                        Vec3 p=root.add(outward.scale(rad)).add(rise.scale(high))
                                .add(face.scale(depth-.47*a*a+.18*a));
                        double lum=lit*(1-ease((f-.57)/.43))*(1-ease((Math.abs(a)-.48)/.52));
                        if(j>0 && k>0) {
                            fireTexel(m,corner,j-1,k-1,phase+.8,back);
                            fireTexel(m,old[j],j,k-1,phase+.8,last[j]);
                            fireTexel(m,p,j,k,phase,lum);
                            fireTexel(m,prev,j-1,k,phase,front);
                        }
                        corner=old[j];old[j]=p;prev=p;
                        back=last[j];last[j]=lum;front=lum;
                    }
                }
                // Widening overlapping tongues with a white centre and torn tips.
                int tongues=bank==0?9:6;
                for(int i=0;i<tongues;i++) {
                    double a=2.*i/(tongues-1)-1;
                    Vec3 foot=root.add(outward.scale(.83*r*a)).add(face.scale(-.27*a*a+.087*Math.cos(i)));
                    double phase=.338*age+i*2.413+sign*1.13;
                    double span=h*(.8+.19*Math.sin(i*3.46)+.12*Math.cos(phase*1.36));
                    double load=lit*(.29+.14*Math.sin(i*2.36+age*.21));
                    Vec3 previous=foot;
                    double width=r*scale*.13;
                    for(int j=1;j<=8;j++) {
                        double u=j*.125;
                        double wave=Math.sin(phase-u*7)+.61*Math.sin(u*15-phase*1.77);
                        double w=r*scale*(1-Math.pow(u,3))*(.161+.061*wave);
                        Vec3 q=foot.add(rise.scale(span*u)).add(outward.scale(r*wave*(.093+.121*u)))
                                .add(face.scale(.1*Math.cos(u*16-phase)));
                        int light=(int)(240*load*(1-ease((u-.56)/.44)));
                        m.shaft(previous,q,2.92*width,2.92*w,0xff7805,light/2,light/2);
                        m.shaft(previous,q,width*1.71,w*1.71,0xffb318,light,light);
                        m.shaft(previous,q,width*.61,w*.61,HOT,light/3,light/3);
                        previous=q;width=w;
                    }
                }
            }
            for(int i=0;i<(eye?21:39);i++) {
                double v=(age*(.027+.014*Math.sin(2.11*i))+.618*i)%1;
                double a=2.4*i+v*1.93;
                Vec3 center=at.add(outward.scale(1.37+.94*Math.cos(a)+.54*v))
                        .add(rise.scale(v*3.83)).add(face.scale(.95+.49*Math.cos(i*1.78)));
                double w=(.029+.017*Math.sin(a))*Math.sin(Math.PI*v)*heat;
                m.shaft(center,center.add(rise.scale(.111+.076*Math.cos(i))),w*scale,.002,0xffd84c,207,0);
                if(i%3==0) m.spark(center,w*2*scale,0xffdd3d,(int)(217*heat));
            }
        }
    }

    private static void fireTexel(RitualMesh m,Vec3 p,int col,int row,double phase,double opacity) {
        double u=.504+(col-3)*.062+.027*Math.cos(phase+.82*col);
        double v=.594-.031*row+.038*Math.sin(phase+.86*col);
        m.skyVertex(p,u,.25+.25*v,0xffcf6c,opacity);
    }

    private static void pool(RitualMesh m,Vec3 seat,double radius,int color,int power) {
        Vec3 old=seat.add(radius,0,0);
        for (int j=1;j<=24;j++) {
            double a=j*TAU/24;
            Vec3 node=seat.add(radius*Math.cos(a),0,radius*Math.sin(a));
            m.gleam(seat,seat,old,node,color,power,0);
            old=node;
        }
    }

    // The local wake starts at the ground. Coarse droplets move ahead of
    // the returning spray. A feathered radial UV patch lights each cell
    // without putting the straight edges of a billboard in the picture.
    private static void groundRoll(RitualMesh m,Vec3 seat,double t,double scale,float yaw) {
        Vec3 right=new Vec3(1,0,0).yRot(-yaw);
        Vec3 depth=new Vec3(0,0,1).yRot(-yaw);
        Vec3 view=new Vec3(-seat.z,0,seat.x);
        view=view.lengthSqr()<.001?right:view.normalize();
        for(int side=-1;side<=1;side+=2) for(int j=0;j<16;j++) {
            double seed=side*7.126+j*1.619;
            double time=(t-.046-.36*(.5+.5*Math.cos(seed*2.18)))/(1.96+.4*Math.sin(seed*.5));
            if(time<=0 || time>=1) continue;
            double drift=1-Math.pow(1-time,2.34);
            double fade=ease(time/.16)*(1-ease((time-.243)/.757));
            double level=j*.0625;
            double turn=time*4.26+level*2.2-1.51;
            double curl=.19+.26*level;
            double lift=drift*(.13+.61*level+.083*Math.cos(seed))+curl*Math.sin(turn)*drift;
            double x=side*scale*(.19+drift*(1.29+j*.049+.24*Math.sin(seed)+curl*Math.cos(turn)));
            double z=scale*(.31*Math.sin(seed*2.16)+.43*Math.cos(seed*4.21));
            Vec3 centre=seat.add(right.scale(x)).add(depth.scale(z)).add(0,Math.max(.05,lift)*scale,0);
            double w=scale*(.23+.21*level)*(.48+.52*drift);
            Vec3 spread=view.scale(w*(1.25+.28*Math.cos(seed)));
            Vec3 rise=new Vec3(.0,w*(.78+.29*level),0);
            double density=fade*(.65+.21*Math.cos(seed+1.21));
            double angle=seed+time*(side*1.72+.86*Math.cos(seed*3.56));
            double a=Math.cos(angle),b=Math.sin(angle);
            int n=9;
            for(int i=0;i<n;i++) {
                double u=TAU*i/n,v=TAU*(i+1)/n;
                Vec3 p=centre.add(spread.scale(Math.cos(u))).add(rise.scale(Math.sin(u)));
                Vec3 q=centre.add(spread.scale(Math.cos(v))).add(rise.scale(Math.sin(v)));
                double along=.485+.021*Math.sin(seed*.71),high=.482+.042*Math.sin(seed);
                int color=level>.43?0xf4f6ff:0xffeee7;
                m.skyVertex(centre,along,.25+.25*high,color,density);
                m.skyVertex(centre,along,.25+.25*high,color,density);
                m.skyVertex(p,along+.143*(a*Math.cos(u)-b*Math.sin(u)),.25+.25*(high+.172*Math.sin(u+angle)),color,0);
                m.skyVertex(q,along+.143*(a*Math.cos(v)-b*Math.sin(v)),.25+.25*(high+.172*Math.sin(v+angle)),color,0);
            }
        }
    }

    // Lightning belongs to the wake beyond the shoulders. Each filament
    // follows a longer channel with irregular side branches; its core only
    // lights after the much wider red air around it has started to glow.
    private static void discharge(RitualMesh m,Vec3 seat,double dawn,double scale,float yaw) {
        Vec3 right=new Vec3(1,0,0).yRot(-yaw);
        Vec3 rear=new Vec3(0,0,-1).yRot(-yaw);
        Vec3 center=seat.add(rear.scale(1.4*scale));
        for(int j=0;j<9;j++) {
            double seed=j*2.41;
            double delay=.26+.42*(.5+.5*Math.sin(seed));
            double life=(dawn-delay)/(5.37+.68*Math.cos(seed*1.17));
            if (life<=0 || life>=1) continue;
            double open=ease(life/.33),fade=ease(life/.11)*(1-ease((life-.192)/.808));
            double side=j%2==0?1:-1;
            boolean low=j%4<2;
            double h=low?.083:1.73+.42*Math.cos(seed);
            Vec3 origin=center.add(0,h*scale,0);
            Vec3 last=origin;
            double span=(low?4.44:3.73)+.79*Math.sin(seed);
            double slope=low?.18:.86+.48*Math.cos(seed*1.91);
            int n=28;
            for(int k=1;k<=n;k++){
                double u=open*k/n;
                double surge=.312*Math.sin(6*u+seed)+.134*Math.cos(16*u+seed*1.17)
                        +.057*Math.sin(37*u+seed*9.1)+.026*Math.cos(67*u+seed);
                double crest=(.83+.17*Math.sin(18*u+seed*.35))*slope;
                double y=u*crest+Math.sin(Math.PI*u)*(low?.34:1)*surge;
                double z=(low?-.17:.11)*u+.127*Math.sin(seed+u*17)*u;
                Vec3 p=origin.add(right.scale(side*span*u*scale)).add(rear.scale(z*scale)).add(0,y*scale,0);
                double light=fade*(.71+.24*Math.cos(6*u-seed))*(1-.84*u);
                double w=(low?.037:.028)*scale*(1-.51*u);
                int alpha=(int)(204*light);
                m.shaft(last,p,w*5,w*5,0xff2417,alpha/2,alpha/2);
                m.shaft(last,p,w,w,0xff8d86,alpha,alpha);
                if(k%8==5 && u<.86) {
                    Vec3 twig=p.add(right.scale(.356*scale*side)).add(0,scale*(low?.099:.21*Math.cos(k)),0);
                    m.shaft(p,twig,w*.61,w*.24,ROSE,alpha,0);
                }
                last=p;
            }
        }
    }

    private static void invocation(RitualMesh m,Vec3 p,double age,double scale,boolean inHand) {
        double fracture=ease((age-13.55)/.61)*(1-ease((age-16.73)/1.89));
        if (fracture>0) {
            for(int j=0;j<3;j++) {
                double u=ease((age-13.59-.225*j)/2.71);
                if(u<=0) continue;
                double radius=scale*(.072+u*(2.63-.274*j)+4.61*ease((age-16.27)/.85));
                double width=scale*(.067+.047*u);
                Vec3 prev=null,inner=null,outer=null;
                for(int k=0;k<=48;k++) {
                    double a=TAU*k/48;
                    Vec3 dir=new Vec3(Math.cos(a),0,Math.sin(a));
                    Vec3 node=p.add(dir.scale(radius)),rim=p.add(dir.scale(Math.max(0,radius-width*2.77)));
                    Vec3 edge=p.add(dir.scale(radius+width*3.3));
                    if(prev!=null) {
                        int alpha=(int)(255*fracture);
                        m.haze(p,p,prev,node,0xfff7d7,(int)(alpha*(.67+.33*u)),(int)(alpha*(.54+.36*u)));
                        m.gleam(prev,node,edge,outer,0xff805f,alpha,0);
                        m.gleam(prev,node,rim,inner,0xffbd7c,alpha/3,0);
                        m.gleam(prev,node,node.lerp(rim,.27),prev.lerp(inner,.27),HOT,alpha,alpha);
                    }
                    prev=node; inner=rim; outer=edge;
                }
            }
            double wash=ease((age-15.13)/1.48);
            pool(m,p,scale*(.25+3.16*wash),0xfff1d0,(int)(244*fracture*(.45+.55*wash)));
            // The flash expands along the stone. It can fill the overhead
            // shot without washing out the horizon at eye height.
            double flare=ease((age-15.73)/.975)*(1-ease((age-17.79)/.928));
            if(flare>0) {
                pool(m,p,scale*(2.53+18.2*flare),0xfff8fb,(int)(255*flare));
                pool(m,p,scale*(2.48+12.3*flare),0xe5f6ff,(int)(236*flare));
            }
        }
        // The owner sees the same marks at their feet, then the near spray in
        // hand space. The full columns here would pass right through the near plane.
        if(inHand || age<16.41) return;
        // Broad pink-white streams race up from the foot, turn, then enter one
        // fixed opening. The tips arrive before the blue light spreads out.
        double t=ease((age-16.41)/5.29);
        double hot=ease((age-16.41)/.91)*(1-ease((age-21.27)/1.4));
        Vec3 eye=p.add(0,14.04*scale,0);
        if (hot>.001) for(int j=0;j<7;j++) {
            double start=Math.max(0,(age-18.92-.14*j)/3.34);
            double end=Math.min(1,t*(1.19-.024*j));
            if (start>=end) continue;
            Vec3 prev=null,edge=null;
            for(int k=0;k<=23;k++) {
                double u=start+(end-start)*k/23;
                double a=j*2.4+u*(3.14+1.27*Math.cos(j*2.69))+.31*age;
                double taper=Math.sin(Math.PI*u);
                double r=scale*(1.51+.71*Math.cos(j*3.45))*taper;
                Vec3 next=p.lerp(eye,u).add(r*Math.cos(a),0,r*Math.sin(a));
                double tail=k/23.;
                double point=ease(tail/.21)*ease((1-tail)/.19);
                double w=point*scale*(.056+Math.pow(Math.max(0,taper),.65)*(.47+.287*Math.cos(j*3.45)));
                if (prev!=null) {
                    int power=(int)(hot*248*Math.min(1,4*(1-u)+.19));
                    Vec3 side=next.subtract(prev).cross(prev).normalize().scale(w);
                    if (edge==null) edge=Vec3.ZERO;
                    if (edge.dot(side)<0) side=side.scale(-1);
                    for (int sign=-1;sign<=1;sign+=2) {
                        Vec3 left=edge.scale(sign),right=side.scale(sign);
                        m.gleam(prev,next,next.add(right),prev.add(left),0xff6e6f,power*3/4,0);
                        m.gleam(prev,next,next.add(right.scale(.44)),prev.add(left.scale(.44)),0xffedb5,power,0);
                        m.gleam(prev,next,next.add(right.scale(.19)),prev.add(left.scale(.19)),HOT,power,power*2/3);
                    }
                    edge=side;
                }
                prev=next;
            }
        }
        double ray=pulse(age,21.66,.56,.17,1.32);
        if(ray>0) {
            Vec3 horiz=eye.cross(new Vec3(0,1,0)).normalize();
            m.spark(eye,.71*scale,HOT,(int)(244*ray));
            for(int s=-1;s<=1;s+=2) {
                var tip=eye.add(horiz.scale(s*6.11*scale*ray));
                m.shaft(eye,tip,.341*scale,.017,0x8cc9ff,(int)(245*ray),0);
                m.shaft(eye,tip,.091*scale,.011,HOT,(int)(251*ray),0);
            }
        }
        double v=ease((age-21.51)/2.45);
        if(v>0) {
            // The incoming threads cross a cold star, a white iris and a smaller,
            // warmer core, in this order. They all share the same world-space pole.
            double flash=ease((age-21.62)/.72);
            double fade=1-ease((age-23.64)/.36);
            double cross=flash*(1-ease((age-22.83)/.55));
            Vec3 right=eye.cross(new Vec3(0,1,0)).normalize();
            if (right.lengthSqr()<.001) right=m.right();
            Vec3 up=right.cross(eye.normalize());
            Vec3 prev=null,outer=null,inner=null;
            double radius=scale*(.18+v*5.48);
            int power=(int)(255*fade*(.72+.28*flash));
            for (int k=0;k<=48;k++) {
                double a=k*TAU/48;
                Vec3 dir=right.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
                Vec3 next=eye.add(dir.scale(radius)),edge=next.add(dir.scale(.93*scale));
                Vec3 rim=eye.add(dir.scale(Math.max(0,radius-.88*scale)));
                if(prev!=null) {
                    m.gleam(prev,next,edge,outer,0x9c9fff,power,0);
                    m.gleam(prev,next,rim,inner,0x76a4ff,power,0);
                    m.gleam(prev,next,next.lerp(edge,.41),prev.lerp(outer,.41),0xfff9ff,power,power/2);
                    m.gleam(prev,next,next.lerp(rim,.43),prev.lerp(inner,.43),0xfff3ee,power,power/3);
                }
                prev=next; outer=edge; inner=rim;
            }
            for(int i=-1;i<=1;i+=2) {
                Vec3 source=eye.add(up.scale(i*scale*2.33));
                Vec3 left=source.subtract(right.scale(11.57*scale)), end=source.add(right.scale(11.57*scale));
                m.shaft(left,source,.01,.45*scale,0xff3924,0,(int)(164*flash*fade));
                m.shaft(source,end,.45*scale,.01,0xff3924,(int)(164*flash*fade),0);
                m.shaft(left,source,.01,.096*scale,0xffc8aa,0,(int)(223*flash*fade));
                m.shaft(source,end,.096*scale,.01,0xffc8aa,(int)(223*flash*fade),0);
            }
            double a=age*2.31;
            Vec3 star=eye.add(right.scale(radius*Math.cos(a)))
                    .add(up.scale(radius*Math.sin(a)));
            Vec3 axis=right.scale(.655).add(up.scale(.756));
            m.spark(star,2.6*scale,0x829aff,(int)(253*cross));
            for(int k=0;k<4;k++) {
                Vec3 end=star.add(axis.scale((k%2==0?5.9:3.8)*scale));
                m.shaft(star,end,1.34*scale,.064,0x9dacff,(int)(219*cross),0);
                m.shaft(star,end,.69*scale,.032,HOT,(int)(255*cross),0);
                axis=axis.cross(eye.normalize());
            }
            double core=ease((age-23.05)/.24);
            m.spark(eye,(1.47-.54*core)*scale,0x457aff,(int)(184*cross));
            if(core>.001) {
                Vec3 edge=eye.add(right.scale(1.56*scale));
                for(int i=1;i<=24;i++) {
                    double phi=TAU*i/24;
                    Vec3 dir=up.scale(Math.sin(phi)).add(right.scale(Math.cos(phi)));
                    Vec3 next=eye.add(dir.scale(scale*1.56));
                    m.gleam(eye,eye,edge,next,SUN,(int)(power*core),0);
                    m.gleam(eye,eye,edge.lerp(eye,.334),next.lerp(eye,.334),HOT,(int)(power*core),(int)(.17*power*core));
                    edge=next;
                }
            }
        }
    }
}
