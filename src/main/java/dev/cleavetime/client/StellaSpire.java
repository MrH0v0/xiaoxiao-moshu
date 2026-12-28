package dev.cleavetime.client;

import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.RhongoStance.ease;

/** Relief for the descending lance. The original tapered core is visible
 * through the slots between the raised courses. All lengths are in world space. */
final class StellaSpire {
    private static final double TAU=Math.PI*2;
    private final RitualMesh mesh;
    private final Vec3 point,lean;
    private final double length,spin,torn,eyeX,eyeZ,range,slope;
    private static final int SECTORS=36, VANES=15;

    private StellaSpire(RitualMesh m,Vec3 point,Vec3 lean,double length,double slope,double spin,double torn) {
        this.mesh=m;
        this.point=point;
        this.lean=lean;
        this.length=length;
        this.slope=slope;
        this.spin=spin;
        this.torn=torn;
        eyeX=lean.x*point.y-point.x;
        eyeZ=lean.z*point.y-point.z;
        range=Math.max(.01,Math.hypot(eyeX,eyeZ));
    }

    static void draw(RitualMesh mesh,Vec3 point,Vec3 lean,double length,double slope,double spin,
                     double face,double distant,double torn,double power) {
        if (length<.1 || power<.005) return;
        var shell=new StellaSpire(mesh,point,lean,length,slope,spin,torn);
        double wall=power*(1-face);
        if (wall>.005) {
            shell.undercoat(wall,distant);
            if (distant<.98) shell.courses(wall,distant);
        }
        if (face*power>.005) shell.bore(face*power);
    }

    private double exposed(double v) {
        return ease((v-torn)/.052)*(1-ease((v-.745)/.24));
    }

    private Vec3 at(double c,double s,double v,double ridge) {
        double h=length*v,r=slope*h*ridge;
        return point.add(h*lean.x+c*r,h,h*lean.z+s*r);
    }

    // A wide pool of reflected light crosses the *whole* stack of ribs.
    // The facing edge rolls into shadow, even at the coarse, distant LOD.
    private static double light(double c,double s,double side) {
        return ease(.4+.65*side+.19*s+.04*c);
    }

    private void undercoat(double power,double distant) {
        Vec3[] first=new Vec3[7],second=new Vec3[7];
        int[] colorA=new int[7],colorB=new int[7];
        double[] alphaA=new double[7],alphaB=new double[7];
        for (int j=0;j<=SECTORS;j++) {
            double phase=TAU*j/SECTORS;
            double c=Math.cos(spin+phase),s=Math.sin(spin+phase);
            double lit=light(c,s,(eyeX*s-eyeZ*c)/range);
            double depth=(c*eyeX+s*eyeZ+slope*point.y)/range;
            double edge=1-ease((depth+.04)/.22);
            double weight=power*ease((depth+.13)/.19)*(.306+.20*lit+distant*.167+.08*edge);
            int tone=tint(0xe48233,0xffffcf,lit);
            for (int k=0;k<7;k++) {
                double v=torn+(1-torn)*k/6.;
                double sheen=Math.pow(.5+.5*Math.cos(3*phase-.51*v),12);
                second[k]=at(c,s,v,1+.015*sheen);
                colorB[k]=tint(tone,0xfffee7,Math.min(1,.72*edge+sheen*(.21+.52*distant)));
                alphaB[k]=weight*exposed(v);
                if (j>0 && k>0 && (weight>.002 || alphaA[k]>.002 || alphaA[k-1]>.002)) {
                    ivory(first[k-1],colorA[k-1],alphaA[k-1]);
                    ivory(first[k],colorA[k],alphaA[k]);
                    ivory(second[k],colorB[k],alphaB[k]);
                    ivory(second[k-1],colorB[k-1],alphaB[k-1]);
                }
            }
            Vec3[] pos=first; first=second; second=pos;
            int[] color=colorA; colorA=colorB; colorB=color;
            double[] alpha=alphaA; alphaA=alphaB; alphaB=alpha;
        }
    }

    // The angular term and pitch are those of the 62-window band in the atlas.
    // Compute the centre of each rib where it crosses the next generator.
    private static double course(int j,double u) {
        double v=(j-11*u)/20;
        return v-.0035*Math.sin(TAU*(3*u+v));
    }

    // Each section rises from a dark recessed lip to a luminous bevel, then
    // falls back into the core. Gaps expose the inner light through the shell.
    private static final double[] LIP={-.472,-.274,-.161,.134,.308};
    private static final double[] INTENSITY={.55,.88,1,.44};
    private static final double[] RIDGE={0,1,.942,.413,0};
    private static final int[] INK={0xd5671e,0xffea8a,0xfff8e3,0xe6a83b};
    private static final int[] HUE={0xffde89,0xffffe3,0xffffff,0xffea9f};

    private void courses(double power,double distant) {
        int n=SECTORS;
        double reach=point.y*slope/range;
        double weight=power*(1-ease((distant-.36)/.62));
        Vec3[] a=new Vec3[LIP.length],b=new Vec3[LIP.length];
        int[] left=new int[INK.length],right=new int[INK.length];
        for (int k=0;k<n;k++) {
            double u=(double)k/n,w=(double)(k+1)/n;
            double angle=spin+TAU*u, next=spin+TAU*w;
            double c=Math.cos(angle),s=Math.sin(angle),d=Math.cos(next),t=Math.sin(next);
            double side=(c*eyeX+s*eyeZ)/range, other=(d*eyeX+t*eyeZ)/range;
            if (Math.max(side,other)+reach<-.28) continue;
            double light=light(c,s,(eyeX*s-eyeZ*c)/range),lightB=light(d,t,(eyeX*t-eyeZ*d)/range);
            for (int l=0;l<INK.length;l++) {
                left[l]=tint(INK[l],HUE[l],light);
                right[l]=tint(INK[l],HUE[l],lightB);
            }
            double pa=weight*ease((side+reach+.28)/.51);
            double pb=weight*ease((other+reach+.28)/.51);
            // No z writes in this pass. Paint the high turns first, so a lower
            // lip can hide the one behind it in a steep upward view.
            for (int j=31;j>=0;j--) {
                double v=course(j,u),z=course(j,w);
                // Taper before the lowest vertex of the bevel hits the tear.
                // Neither overhang nor heel may cross the contact plane.
                if (v<torn-.05*LIP[0] || v>.984 || z<torn-.05*LIP[0] || z>.984) continue;
                double ra=.039*exposed(v), rb=.039*exposed(z);
                double qa=pa*exposed(v-.025),qb=pb*exposed(z-.025);
                if (Math.max(qa,qb)<.002) continue;
                for (int l=0;l<LIP.length;l++) {
                    a[l]=at(c,s,v+.05*LIP[l],1+ra*RIDGE[l]);
                    b[l]=at(d,t,z+.05*LIP[l],1+rb*RIDGE[l]);
                }
                for (int l=INK.length-1;l>=0;l--) {
                    int ia=left[l],ib=right[l];
                    double intensity=INTENSITY[l];
                    band(a[l],u,v,l,ia,qa*intensity);
                    band(a[l+1],u,v,l+1,ia,qa*intensity);
                    band(b[l+1],w,z,l+1,ib,qb*intensity);
                    band(b[l],w,z,l,ib,qb*intensity);
                }
            }
        }
    }

    private void band(Vec3 p,double u,double v,int k,int color,double power) {
        mesh.skyVertex(p,(u*1023+.5)/1024,(2304.5+(v+.05*LIP[k])*511)/4096,color,power);
    }

    // Fifteen twisted vanes bound the bore. Distance to the camera is never
    // used to position a vane. The diamond layer remains visible down the slots.
    private static final double[] SLOT={-.24,-.117,.028,.234};
    private static final double[] DEPTH={0,.64,1,0};
    private static final int[] BLADE={0xf7b445,0xfffffe,0xffdf65};
    private static final double[] ALPHA={.29,.92,.41};
    private static double twist(double v) {
        return 11.2*Math.sqrt(v+.001)+4.3*v-.83*v*v;
    }

    private void bore(double power) {
        // At the needle, the original diamond atlas would be magnified past
        // its texel size. An ivory hot core sits below small solid cut-outs.
        if (torn<.24) {
            lining(power);
            insets(power);
        }
        int slices=32;
        Vec3[] a=new Vec3[SLOT.length],b=new Vec3[SLOT.length];
        for (int k=0;k<VANES;k++) {
            double last=0, sheen=power*(.85+.13*Math.cos(TAU*k/5));
            for (int j=slices;j>=0;j--) {
                double q=(double)j/slices,v=torn+(1-torn)*q*q;
                double strength=ease((v-torn)/.012)*(1-ease((v-.46)/.34));
                double drift=twist(v);
                for (int i=0;i<SLOT.length;i++) {
                    double a0=spin+TAU*(k+SLOT[i]-drift)/VANES;
                    b[i]=at(Math.cos(a0),Math.sin(a0),v,1+.084*strength*DEPTH[i]);
                }
                if (j<slices && Math.max(last,strength)>.002) for (int i=0;i<BLADE.length;i++) {
                    int color=BLADE[i];
                    double w=sheen*ALPHA[i];
                    ivory(a[i],color,last*w);
                    ivory(b[i],color,strength*w);
                    ivory(b[i+1],color,strength*w);
                    ivory(a[i+1],color,last*w);
                }
                Vec3[] swap=a;a=b;b=swap;last=strength;
            }
        }
    }

    private static final double[] WELL={0,.008,.019,.049,.108,.193,.32};
    private static final int[] GOLD={0xffffff,0xfffff8,0xfff7a4,0xffec8a,0xffd361,0xffad33,0xff8a24};
    private static final double[] OPACITY={.84,.94,.86,.73,.67,.44,0};

    private void lining(double power) {
        int n=20;
        for (int j=0;j<n;j++) {
            double s=spin+TAU*j/n,t=spin+TAU*(j+1)/n;
            double x=Math.cos(s),z=Math.sin(s),u=Math.cos(t),w=Math.sin(t);
            Vec3 a=null,b=null;
            double prev=0;
            for(int k=0;k<WELL.length;k++) {
                double v=Math.max(torn,WELL[k]);
                double opacity=power*OPACITY[k]*(torn>0 ? ease((v-torn)/.03) : 1);
                Vec3 c=at(x,z,v,1.006);
                Vec3 d=at(u,w,v,1.006);
                if (k>0 && v>torn) {
                    ivory(a,GOLD[k-1],prev);
                    ivory(c,GOLD[k],opacity);
                    ivory(d,GOLD[k],opacity);
                    ivory(b,GOLD[k-1],prev);
                }
                a=c;b=d;prev=opacity;
            }
        }
    }

    // Apertures are set into the rotating well behind the raised blades. As
    // the camera follows the arrow they grow and leave frame at different rates.
    private void insets(double power) {
        for (int j=0;j<21;j++) {
            double v=.011+.00555*j+.000327*j*j;
            if (v-.004<torn) continue;
            double h=.00127+.000101*j;
            double a=power*ease((v-torn)/.039)*(1-ease((v-.076)/.17));
            double angle=spin+TAU*(.52-twist(v))/VANES;
            for (int i=0;i<VANES;i++) {
                double centre=angle+TAU*i/VANES;
                double delta=.056-.014*ease((v-.05)/.12);
                double c=Math.cos(centre),s=Math.sin(centre);
                Vec3 top=at(c,s,v+h,1.022),foot=at(c,s,v-h,1.022);
                Vec3 left=at(Math.cos(centre-delta),Math.sin(centre-delta),v,1.022);
                Vec3 right=at(Math.cos(centre+delta),Math.sin(centre+delta),v,1.022);
                ivory(top,0xd46e20,a*.63);
                ivory(left,0xf0a441,a*.82);
                ivory(foot,0xffbc54,a*.63);
                ivory(right,0xf09038,a*.88);
            }
        }
    }

    // The centre of the bore texture is the ivory swatch for the relief.
    private void ivory(Vec3 p,int color,double alpha) {
        mesh.skyVertex(p,.5/1024,2816.5/4096,color,alpha);
    }

    private static int tint(int a,int b,double amount) {
        int g=(int)((a>>8&255)*(1-amount)+(b>>8&255)*amount);
        int r=(int)((a>>16&255)*(1-amount)+(b>>16&255)*amount);
        return r<<16 | g<<8 | (int)((a&255)*(1-amount)+(b&255)*amount);
    }
}
