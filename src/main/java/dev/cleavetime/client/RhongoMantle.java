package dev.cleavetime.client;

import dev.cleavetime.rhongo.Rhongomyniad;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.RhongoStance.ease;

/** A wind-driven mantle of light fixed to the upper back. All four surfaces
 * are true model-space folds. The casing can therefore occlude the far fold,
 * and turning the view round the caster reveals a different silhouette. */
final class RhongoMantle {
    private RhongoMantle() {}
    // Time relative to the pressure front. For each shoulder the free length,
    // crest, hanging edge and elevation of the free corner are in blocks.
    // The crest crosses the spine three times, with the hem lagging behind.
    private static final double[][] KEYS={
        {-.1, .43,.08,-.76,-.94, .47,.08,-.69,-.84},
        { .37,.94,.14,-.25,.03, .99,.31,-.29,-.34},
        {1.17,.93,.21,-.21,.14, 1.26,.65,-.14,-.31},
        {2.46,.94,.37,-.33,.06, 1.15,.64,-.21,-.15},
        {3.61,1.05,.59,-.34,.15,1.21,.52,-.28,-.24},
        {4.79,.96,.64,-.31,.25, 1.28,.26,-.31,-.36},
        {5.88,.91,.69,-.31,.16, 1.42,.03,-.26,.01},
        {6.88,.93,.68,-.27,-.19,1.17,.14,-.29,.07},
        {7.84,1.08,.51,-.14,-.23,1.31,.37,-.33,.16},
        {9.17,1.27,.27,-.08,-.3,1.38,.52,-.35,.09},
        {10.4,1.34,.24,-.13,-.2,1.17,.59,-.32,-.05},
        {11.6,1.43,.12,-.11,.19,1.22,.64,-.34,.02},
        {12.8,1.28,.11,-.29,.38,1.22,.56,-.29,-.28},
        {13.9,1.32,.36,-.34,.25,1.39,.29,-.29,-.4},
        {15.2,1.22,.67,-.39,-.12,1.38,.11,-.16,-.31},
        {16.4,1.07,.7,-.25,-.38,1.23,.22,-.24,-.12},
        {17.7,1.03,.55,-.21,-.49,1.14,.44,-.18,.12},
        {18.6,1.2,.33,-.08,-.42,1.14,.68,-.21,.06},
        {20.1,1.24,.23,-.16,-.23,1.34,.71,-.3,.05},
        {22.6,1.04,.17,-.26,.26,1.22,.49,-.29,-.25},
        {25.4,.78,.19,-.46,-.26,.89,.06,-.37,-.34},
        {28.,.43,.02,-.69,-.92,.59,.03,-.67,-.8}
    };

    static double value(double t,int i) {
        int j=0,n=KEYS.length-1;
        if (t<=KEYS[0][0]) return KEYS[0][i];
        if (t>=KEYS[n][0]) return KEYS[n][i];
        while(KEYS[j+1][0]<t) j++;
        var a=KEYS[j];var b=KEYS[j+1];var before=KEYS[Math.max(0,j-1)];var after=KEYS[Math.min(n,j+2)];
        double d=b[0]-a[0],u=(t-a[0])/d;
        double left=(b[i]-before[i])/(b[0]-before[0]);
        double right=(after[i]-a[i])/(after[0]-a[0]);
        return a[i]+(b[i]-a[i])*ease(u)+d*u*(1-u)*((1-u)*left-u*right);
    }

    static void loft(RhongoRelic.Shaft surface,float turn,double age) {
        double t=age-Rhongomyniad.REVEAL;
        double grow=ease((t+11.1)/9.6),exit=1-ease((t-21.9)/7.3);
        double power=grow*exit;
        if(power<.004)return;
        for(int s=-1;s<=1;s+=2){
            skirt(surface,turn,s,t,power);
            if(t>-.12) canopy(surface,turn,s,t,power);
        }
    }

    private static Vec3 at(RhongoRelic.Shaft surface,float turn,int s,double x,double h,double z) {
        // Account for independent head rotation while leaning or crouched.
        double back=z+Math.max(0,.514-.196*ease((x-.42)/.41)-.195*ease((-h-.11)/.35)-z);
        return surface.grip().add(new Vec3(s*x,-h,back).yRot(turn));
    }

    private static final Vec3 UP=new Vec3(0,-1,0);
    private static void pane(RhongoRelic.Shaft fabric,Vec3 a,Vec3 b,Vec3 c,Vec3 d,int rgb,double alpha) {
        if(alpha<=.03)return;
        // Illumination is baked into the two sides of the fold. Use the same
        // up normal for neighbouring panels so a crease cannot flicker white.
        int color=rgb|((int)(Math.min(.997,alpha)*255)<<24);
        fabric.v(a,color,UP);fabric.v(b,color,UP);fabric.v(c,color,UP);fabric.v(d,color,UP);
    }

    private static void canopy(RhongoRelic.Shaft fabric,float turn,int sign,double t,double power) {
        Vec3 last=null,seam=null,hem=null,lower=null,foldA=null,foldB=null;
        int j=sign<0?1:5;
        double unfold=ease((t+.13)/.625);
        double opacity=power*unfold;
        if(opacity<.01)return;
        for(int k=0;k<=32;k++){
            double u=k/32., arc=Math.sin(u*Math.PI);
            double age=t-.59*u*u;
            double crest=value(age,j+1);
            double tail=value(age,j+3);
            double trough=value(age,j+2);
            // The shoulder is anchored, the outside edge is free. The upper
            // edge leads the shadowed reverse face by a small arc length.
            double sweep=sign*.71+age*.75-u*3.73;
            double travel=u+.063*arc*Math.sin(sweep*.61);
            double returnEdge=ease((u-.728)/.272);
            double x=.118+(1.32*value(age,j)-.118)*travel;
            x-=.102*returnEdge*ease((Math.abs(tail)-.16)/.33);
            double throwOut=ease((u-.81)/.19);
            double z=.413+(.234+.156*Math.sin(sweep))*u+.104*arc-.19*returnEdge;
            double curl=ease((u-.57)/.43);
            double crown=.031+.121*(1-u)+tail*curl+.21*tail*throwOut;
            crown+=.087*arc*Math.cos(.52*t+4.21*u+sign*1.42);
            double high=crown+crest*Math.pow(arc,.64)+.226*(1-u)+.057*arc*Math.sin(sweep);
            double low=crown+trough*arc-.046*(1-u)-.057*arc*Math.sin(sweep);
            double rv=ease((.5*crest+.14+.5*Math.cos(sweep-1.41))/.56);
            double lip=(.117+.186*rv)*ease(.55+.52*Math.sin(.44*t+sign*1.86));
            Vec3 top=at(fabric,turn,sign,x-.09*arc+.064*arc*Math.cos(4.2*u+sweep),high,z-.065*arc);
            Vec3 v=at(fabric,turn,sign,x,(high+low)*.5+.153*arc*Math.cos(sweep),z+.214*arc);
            Vec3 inner=at(fabric,turn,sign,x-.029*arc,low+.018*arc,z-.071*arc);
            Vec3 bottom=at(fabric,turn,sign,x+.061*arc,low-.041*arc,z-.079*arc);
            double opening=.173+.121*Math.sin(t*.42+sign);
            double reveal=arc*ease((u-opening)/.31)*(1-ease((u-.74)/.26));
            double bend=.879-.78*ease((u-.229)/.55)+.118*Math.cos(sweep);
            Vec3 a=v.lerp(inner,bend).add(0,0,-.114*arc);
            Vec3 b=a.lerp(top,lip*reveal);
            if (k!=0) {
                double l=opacity*.989;
                pane(fabric,last,top,v,seam,0xf8fff6,l);
                pane(fabric,seam,v,inner,hem,0xf0f9fc,l);
                pane(fabric,hem,inner,bottom,lower,0xa3b6c5,l);
                // Tapered indigo reverse on the inside of the return fold.
                // Connect to the exact preceding cross-section. Rebuilding its
                // endpoints with the current bend leaves saw teeth at fast turns.
                if (reveal>.001 || foldA.distanceToSqr(foldB)>1.e-6)
                    pane(fabric,foldA,a,b,foldB,0x263254,l*ease(arc*6.84));
            }
            last=top;seam=v;hem=inner;lower=bottom;foldA=a;foldB=b;
        }
    }

    private static void skirt(RhongoRelic.Shaft fabric,float turn,int s,double t,double power) {
        Vec3 last=null,pleat=null,hem=null,rim=null;
        double length=Math.clamp(1.46-fabric.grip().y,.64,1.422);
        for (int k=0;k<=21;k++) {
            double u=k/21.,bulge=Math.sin(Math.PI*u);
            double gust=ease((t+1.12-1.27*u)/1.7)*(1-ease((t-17.)/9.));
            double phi=.576*t-3.52*u+.76*s;
            double trail=.51+.38*Math.sin(phi);
            double x=.117+.011*bulge+(.092+gust*(.071+trail*.109))*u;
            double h=-u*length*(1-gust*(.084+trail*.32))-.053*bulge+.025;
            double z=.311+.167*u+bulge*.174+gust*(.283*u+.121*bulge);
            double width=.263+.181*u+.112*bulge+gust*(.21*bulge+.216*trail);
            double curl=gust*u*u*(trail-.44);
            x+=.059*gust*Math.cos(phi)*bulge;
            Vec3 a=at(fabric,turn,s,x,h,z);
            Vec3 b=at(fabric,turn,s,x+.397*width,h-.051*u,z+.084*bulge);
            Vec3 c=at(fabric,turn,s,x+width,h-.063*u+.246*curl,z-.146*bulge+.21*curl);
            Vec3 d=at(fabric,turn,s,x+width+.014,h-.084*u+.241*curl,z-.168*bulge+.25*curl);
            if(k>0) {
                pane(fabric,last,a,b,pleat,0x24304e,.982*power);
                pane(fabric,pleat,b,c,hem,0x758cb4,.99*power);
                pane(fabric,hem,c,d,rim,0xd5e3ff,.97*power);
            }
            last=a;pleat=b;hem=c;rim=d;
        }
    }
}
