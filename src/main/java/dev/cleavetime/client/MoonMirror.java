package dev.cleavetime.client;

import dev.cleavetime.moon.MoonPath;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.MoonPose.ramp;
import static dev.cleavetime.client.MoonWater.*;
import static java.lang.Math.*;

/** Local reflection painted on loaded source water. No framebuffer, sky replacement or fluid edits. */
final class MoonMirror {
    private MoonMirror() {}
    static final int SKY=-1, POOL=-2;
    interface Field { int read(int x,int y,int z); }
    record Light(Field field, double angle) {}
    private static final Map<Vec3,Patch> patches=new LinkedHashMap<>(8,.75f,true);
    private static java.lang.ref.WeakReference<Level> last=new java.lang.ref.WeakReference<>(null);

    static Light light(Level level,float partial) {
        if (last.get()!=level) {
            patches.clear();
            last=new java.lang.ref.WeakReference<>(level);
        }
        double angle=level.getTimeOfDay(partial) * 2 * Math.PI;
        return new Light((x,y,z)->{
            var p=new BlockPos(x,y,z);
            if (!level.hasChunkAt(p)) return SKY;
            var b=level.getBlockState(p);
            if (b.isAir()) return SKY;
            if (b.is(Blocks.WATER)) return b.getFluidState().isSource()?POOL:SKY;
            return b.getMapColor(level,p).col;
        },angle);
    }

    // Cache the reflected half-rays, not the luminous fragments. Water slews on every render.
    private static final class Patch {
        // A small terrain cache bounds block reads even when the eye moves past the bank.
        static final int R=5, N=2*R+1, S=4, P=N*S+1, WIDTH=41, H=16;
        final boolean[] pool=new boolean[N*N];
        final int[] reflection=new int[P*P];
        final int[] land=new int[WIDTH*WIDTH*H];
        int x0,z0,y0;
        double stamp=-99, terrain=-99;
        Vec3 previous;
        boolean cheap;

        int cell(Field field,int x,int y,int z) {
            if(abs(x)>20 || abs(z)>20 || y<0 || y>=H) return SKY;
            int i=((y*WIDTH+z+20)*WIDTH+x+20);
            int c=land[i];
            if(c==0) land[i]=c=field.read(x0+x,y0+y,z0+z)+3;
            return c-3;
        }
        void sample(MoonWater w,Vec3 c) {
            if (previous!=null && cheap==w.low && w.time>=stamp && w.time-stamp<3 &&
                    (w.time-stamp<1 || w.eye.distanceToSqr(previous)<.074)) return;
            stamp=w.time;
            previous=w.eye;
            cheap=w.low;
            Field field=w.light.field;
            x0=(int)floor(c.x);
            z0=(int)floor(c.z);
            y0=(int)floor(c.y);
            if (stamp-terrain>=8 || stamp<terrain) {
                java.util.Arrays.fill(land,0);
                terrain=stamp;
            }
            int limit=w.low?2:R;
            int step=w.low?S:1;
            java.util.Arrays.fill(reflection,Integer.MIN_VALUE);
            for(int dz=-R;dz<=R;dz++) for(int dx=-R;dx<=R;dx++) {
                int index=(dz+R)*N+dx+R;
                pool[index]=dx*dx+dz*dz<=limit*limit && field.read(x0+dx,y0,z0+dz)==POOL &&
                        field.read(x0+dx,y0+1,z0+dz)==SKY;
                if(!pool[index]) continue;
                for(int iz=0;iz<=S;iz+=step) for(int ix=0;ix<=S;ix+=step) {
                    int j=((dz+R)*S+iz)*P+(dx+R)*S+ix;
                    if (reflection[j]!=Integer.MIN_VALUE) continue;
                    double a=dx+ix/(double)S, b=dz+iz/(double)S;
                    var ray=new Vec3(x0+a-w.eye.x,w.eye.y-c.y,z0+b-w.eye.z).normalize();
                    int rgb=SKY;
                    for (double t=.39;t<15;t+=.59+t*.038) {
                        int k=cell(field,(int)floor(a+t*ray.x),(int)floor(c.y-y0+t*ray.y),(int)floor(b+t*ray.z));
                        if(k>=0) {rgb=k;break;}
                    }
                    reflection[j]=rgb;
                }
            }
        }
        int color(int idx,double wave,boolean night) {
            int rgb=reflection[idx];
            if (rgb<0) return blend(night?0x192f59:0x366d89,0x638ab5,.31+.19*wave);
            return blend(0x040f28,rgb,.13+.084*wave);
        }
        int surface(int corner,double x,double z,double time,double moon,boolean night,double power) {
            double wave=sin(7.72*x+3*z-time*.14+sin(z*6.17+time*.07));
            double d=hypot(x,z);
            double shade=1-ramp(.11,1.80,d);
            int c=blend(color(corner,wave,night),0x071d37,.67*shade);
            double sheen=moon*(1-ramp(.21,1.06,d))*(.51+.31*wave);
            c=blend(c,night?0x8c969a:0x6ccfdb,.45*sheen);
            return translucent(c,power*(.63+.1*shade-.22*sheen));
        }
        boolean wet(Vec3 center,Vec3 p) {
            int a=(int)floor(p.x)-(int)floor(center.x)+R,b=(int)floor(p.z)-(int)floor(center.z)+R;
            return a>=0 && b>=0 && a<N && b<N && pool[b*N+a];
        }
    }

    // Only exposed source cells support the tug. Reuse the reflection cache, including at low detail.
    static boolean wet(MoonWater w,Vec3 center,Vec3 point) {
        if (w.light==null || w.eye.y<=center.y || w.eye.distanceToSqr(center)>28*28) return false;
        Patch patch=patches.get(center);
        return patch!=null && patch.wet(center,point);
    }

    static void pool(MoonWater w,Vec3 center,int phase,double moon,double contact,double strength) {
        if (w.light==null || w.eye.y<=center.y || w.eye.distanceToSqr(center)>28*28 || strength<.01) return;
        Patch p=patches.computeIfAbsent(center,k->new Patch());
        if (patches.size()>6) patches.remove(patches.keySet().iterator().next());
        p.sample(w,center);
        if (!p.wet(center,center)) return;
        double angle=w.light.angle;
        Vec3 light=new Vec3(sin(angle),-cos(angle),0);
        boolean night=phase!=8;
        for(int i=0;i<p.pool.length;i++) {
            if(!p.pool[i]) continue;
            int dx=i%Patch.N-Patch.R,dz=i/Patch.N-Patch.R;
            int n=w.low?1:Patch.S, stride=Patch.S/n;
            int base=Patch.S*(i/Patch.N*Patch.P+i%Patch.N);
            double size=1./n;
            for(int j=0;j<n*n;j++) {
                int column=j%n,row=j/n;
                int corner=base+(row*Patch.P+column)*stride;
                double u=dx+((column+.5)/n-.5), v=dz+((row+.5)/n-.5);
                double d=hypot(u,v);
                double fade=(1-ramp(1.2,w.low?2.6:5.2,d))*strength;
                if(fade<.01) continue;
                Vec3 a=center.add(u,-.008,v);
                var ray=new Vec3(a.x-w.eye.x,w.eye.y-a.y,a.z-w.eye.z).normalize();
                double wobble=sin(7.72*u+3*v-w.time*.14+sin(v*6.17+w.time*.07));
                double strike=night?pow(max(0,ray.dot(light)),96):0;
                double swell=max(0,.5+.32*wobble+.18*cos(v*18-u*3+w.time*.19));
                double h=.5*size;
                {
                    // Share the reflected water colour at the corners as the pool
                    // darkens. No block-sized backing plane behind a lifted moon.
                    double t=w.time;
                    int c0=p.surface(corner,u-h,v-h,t,moon,night,fade);
                    int c1=p.surface(corner+Patch.P*stride,u-h,v+h,t,moon,night,fade);
                    int c2=p.surface(corner+(Patch.P+1)*stride,u+h,v+h,t,moon,night,fade);
                    int c3=p.surface(corner+stride,u+h,v-h,t,moon,night,fade);
                    w.film(a.add(-h,0,-h),a.add(-h,0,h),a.add(h,0,h),a.add(h,0,-h),c0,c1,c2,c3);
                }
                if (w.low || d<.55 || (swell<.68 && strike<.25)) continue;
                var f=a.add((swell-.5)*.148,.004,.045*wobble);
                double shine=p.reflection[corner]<0?strike*moon:0;
                w.ribbon(f.add(0,0,-.14),f.add(0,0,.13),X,.004+.016*swell,.002,
                        blend(0x6da6c9,0xffedc6,shine),SILVER,fade*(.19*swell+.66*shine));
            }
        }
        if(moon<.006) return;
        // Keep the reflection on the source block. The folds of water run across
        // the reflected ray, so neither end of the lake sees a barcode of vertical bars.
        Vec3 side=Y.cross(w.eye.subtract(center));
        side=side.lengthSqr()<.004?Z:side.normalize();
        Vec3 away=Y.cross(side);
        int strips=w.low?12:24;
        double rad=.497;
        double term=phase==8?-.69:cos(phase*PI/4);
        boolean wax=phase>4 && phase!=8;
        double skew=.046*sin(angle)+.011*cos(w.time*.14);
        for(int i=0;i<strips;i++) {
            double k=(i+.5)/strips,v=2*k-1,edge=sqrt(max(0,1-v*v));
            double wave=sin(15*v-w.time*.28)+.59*sin(31*v+w.time*.21);
            double pulse=.5+.5*cos(.21*w.time-1.73*i+.66*wave);
            double width=rad*edge*(.93+.098*pulse);
            double height=rad/strips*(1.01+.04*pulse-.29*contact);
            double e=ramp(.62*k,.62*k+.38,moon);
            if(e<=0) continue;
            Vec3 c=center.add(away.scale(rad*v+contact*.094*wave))
                    .add(side.scale(.023*wave+skew*v-.14*contact*(1-k)));
            if(!p.wet(center,c)) continue;
            double bright=e*strength*(.67+.33*edge);
            Vec3 l=c.subtract(side.scale(width)),r=c.add(side.scale(width));
            Vec3 seam=c.add(side.scale((wax?-term:term)*width));
            if(term<.999) strip(w,wax?l:r,seam,away,height,0x254475,0x112d51,e*.79*strength);
            if(term>-.999) {
                Vec3 start=wax?r:l;
                int warm=phase==8?SILVER:IVORY;
                // Wind shears the silver skin into short, uneven facets. Preserve
                // the same dark seas and warm highlands as on the airborne moon.
                int pieces=w.low?3:7;
                Vec3 last=null,upper=null;
                int from=0,shade=0;
                for(int j=0;j<=pieces;j++) {
                    double a=(double)j/pieces;
                    double u=edge*(wax?1:-1)*(1-(1+term)*a);
                    double wind=sin(6.83*u+3.91*v+w.time*.13);
                    double shift=wave*1.25+1.63*j+w.time*.13;
                    double crest=.5+.5*cos(shift-.41*i+.89*wind);
                    double shear=.018*wind+.006*sin(shift)+contact*.125*cos(shift*.77);
                    double widthY=height*(.90+.35*crest-.32*contact);
                    Vec3 mid=start.lerp(seam,a).add(away.scale(shear));
                    if (!p.wet(center,mid)) {last=null;continue;}
                    Vec3 top=mid.add(away.scale(widthY)),bot=mid.subtract(away.scale(widthY));
                    int tint=highlands(u,v,term,warm);
                    double alpha=bright*(.55+.43*crest)*(.92+.08*wind);
                    int lightTint=translucent(blend(tint,0xfffee8,.42*pulse),alpha);
                    int shadow=translucent(blend(tint,0x76bccf,.14),alpha*.81);
                    if(last!=null) w.film(last,bot,top,upper,shade,shadow,lightTint,from);
                    last=bot;upper=top;from=lightTint;shade=shadow;
                }
            }
            for(int sign:new int[]{1,-1}) {
                Vec3 end=sign<0?l:r;
                double seed=.5+.5*sin(w.time*.19+i*2.47+sign);
                Vec3 fleck=end.add(side.scale(sign*(.017+.084*seed)));
                Vec3 tip=fleck.add(side.scale(sign*(.012+.12*seed)));
                if(!p.wet(center,fleck) || !p.wet(center,tip)) continue;
                w.ribbon(fleck,tip,away,height*.62,height*.15,SILVER,0xf6fbff,bright*seed);
                if (term<-.9 || seed>.62)
                    w.ribbon(end,end.add(side.scale(-sign*.061)),away,height*.51,height*.19,
                            IVORY,SILVER,e*(.29+.55*seed)*strength);
            }
        }
        int n=w.low?9:42;
        for(int j=0;j<n;j++) {
            double d=2.5*seed(j+41),step=fract(w.time*.017+seed(j*3));
            Vec3 f=center.add(away.scale((j%3==0?-1:1)*(.46+d)))
                    .add(side.scale((seed(j)-.5)*(.75+.2*d))).add(0,.003,0);
            double length=.05+.246*seed(31*j);
            Vec3 l=f.subtract(side.scale(length)),r=f.add(side.scale(length));
            if(!p.wet(center,l) || !p.wet(center,r)) continue;
            double reflect=moon*strength*(1-d/3)*sin(step*PI)*.66*ramp(.96,2.95,f.distanceTo(w.eye));
            w.ribbon(l,r,away,.006+.012*step,.003,j%3==0?IVORY:SILVER,IVORY,reflect);
        }
    }
    // The borrowed moon lays down its own broken path. Use the virtual image
    // in the water plane, widening only the gloss towards the viewer.
    static void moonlight(MoonWater w,Vec3 source,Vec3 at,double radius,int phase,double power) {
        if(w.light==null || power<.01 || w.eye.y<=source.y || w.eye.distanceToSqr(source)>32*32) return;
        double y=at.y-source.y;
        if(y<.21) return;
        Vec3 ray=at.subtract(w.eye).multiply(1,0,1);
        double range=ray.length();
        if(range<.86) return;
        Vec3 axis=ray.scale(1/range), side=Y.cross(axis);
        double h=w.eye.y-source.y, t=h/(h+y);
        Vec3 center=w.eye.add(ray.scale(t)).add(0,.009-h,0);
        int count=w.low?10:38;
        double len=min(5.3,.6*radius+range*t*radius/(h+y)+.46);
        for(int i=0;i<count;i++){
            double a=2.*(i+.5)/count-1;
            double flicker=.5+.5*sin(i*13.22+w.time*.36+.71*cos(i*4.78-w.time*.23));
            double width=radius*t*(1-a*a)*(.21+.88*flicker);
            Vec3 p=center.add(axis.scale(a*len+.09*flicker)).add(side.scale((seed(i*3+9)-.5)*.61));
            int x=(int)floor(p.x), by=(int)floor(source.y), z=(int)floor(p.z);
            Field field=w.light.field;
            if(field.read(x,by,z)!=POOL || field.read(x,by+1,z)!=SKY)continue;
            double alpha=power*(1-a*a)*(.18+.69*flicker);
            Vec3 start=p.subtract(side.scale(width)), end=p.add(side.scale(width));
            if (!w.low) w.ribbon(start,end,axis,.14,.042,0x678bc7,0xa2cde5,alpha*.32);
            w.ribbon(start,end,axis,.017+.034*flicker,.009,phase==8?SILVER:IVORY,SILVER,alpha);
        }
    }

    // Virtual image of the bright current. Intersect each reflected ray with the
    // real water plane. Dry banks, roofs over water and unloaded cells receive nothing.
    static void below(MoonWater w,Vec3 source,MoonPath path,double length,double fade) {
        if (w.light==null || length<.1 || w.eye.y<=source.y || w.eye.distanceToSqr(source)>32*32) return;
        int n=w.low?15:min(104,(int)ceil(7*length));
        Field field=w.light.field;
        double h=w.eye.y-source.y;
        for(int i=0;i<n;i++) {
            double d=i/(double)n*length;
            double u=d-w.time*.224;
            double pulse=sq(.5+.5*sin(u*2.68+1.2*cos(2.74*u)));
            double v=(seed(i*13)-.5)*2.17;
            Vec3 there=path.point(d,v).add(0,.22+.19*cos(u*1.9),0);
            Vec3 a=w.eye.lerp(there,h/(h+max(.06,there.y-source.y)));
            double x=a.x+.115*sin(w.time*.17+i*.81);
            double z=a.z+.095*cos(w.time*.12+i*.68);
            int bx=(int)floor(x), bz=(int)floor(z), by=(int)floor(source.y);
            if(field.read(bx,by,bz)!=POOL || field.read(bx,by+1,bz)!=SKY) continue;
            Vec3 axis=Y.cross(w.eye.subtract(there)).normalize();
            Vec3 radial=axis.cross(Y);
            Vec3 mid=new Vec3(x,source.y+.003,z);
            double size=.08+.19*pulse;
            double alpha=fade*(.27+.68*pulse)*ramp(.1,1,length-d);
            w.ribbon(mid.subtract(axis.scale(size)),mid.add(axis.scale(size)),radial,.034,.013,
                    i%5==0?IVORY:0x7de6fd,SILVER,alpha*.68);
            if(!w.low) w.ribbon(mid.subtract(axis.scale(size*1.64)),mid.add(axis.scale(size*1.64)),radial,
                    .143,.046,0x389ece,0x194592,.24*alpha);
        }
    }

    private static void strip(MoonWater w,Vec3 a,Vec3 b,Vec3 dir,double height,int l,int r,double fade) {
        Vec3 d=dir.scale(height);
        w.quad(a.subtract(d),a.add(d),b.add(d),b.subtract(d),l,r,fade,fade*.97);
    }
}
