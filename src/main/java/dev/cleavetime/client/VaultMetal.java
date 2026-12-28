package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.vault.VaultPattern;
import dev.cleavetime.vault.VaultPattern.Shot;
import dev.cleavetime.vault.VaultTreasure;
import net.minecraft.world.phys.Vec3;

/** Solid projections. Longitudinal coordinates run from the tip (0) to the pommel (1). */
final class VaultMetal {
    // Material ids shared with vault.fsh. The profile changes before the first half is exposed.
    private static final int SILVER=0, GOLD=1, NIGHT=2, JADE=3, RUBY=4, GRIP=5, PEARL=6, LAPIS=7;
    private record Station(double z, double x, double width, double height) {}
    private enum Crest { WING, LOTUS, FORK, FIN, HALO, SPIRE }
    private record Design(int finish, Crest crest, Station[] blade) {}

    // Each silhouette has its own sweep and taper. Coordinates are axial fraction, lateral
    // offset and half-width. Split tips and openwork are separate solid facets below.
    private static Design form(int finish, Crest crest, double... outline) {
        Station[] blade=new Station[1+outline.length/3];
        blade[0]=new Station(0,0,0,0);
        for (int i=0;i<outline.length;i+=3) {
            double w=outline[i+2];
            blade[i/3+1]=new Station(outline[i],outline[i+1],w,Math.min(.064,.016+w*.29));
        }
        return new Design(finish,crest,blade);
    }

    private static final Design[] TREASURES = {
        // The eight nearest mouths have deliberately different silhouettes.
        form(SILVER,Crest.WING, .12,0,.153, .28,0,.128, .34,0,.184, .38,0,.117, .71,0,.102),
        form(JADE,Crest.FORK, .105,0,.082, .21,0,.058, .31,0,.115, .36,0,.049),
        form(NIGHT,Crest.HALO, .16,0,.186, .24,0,.196, .32,0,.13, .41,0,.176, .69,0,.142),
        form(PEARL,Crest.FIN, .11,-.112,.08, .23,-.155,.12, .42,-.103,.103, .68,0,.064),
        form(GOLD,Crest.SPIRE, .09,0,.092, .175,0,.186, .205,0,.158, .31,0,.066, .39,0,.046),
        form(LAPIS,Crest.LOTUS, .12,0,.116, .165,0,.073, .33,0,.161, .45,0,.08, .62,0,.057),
        form(RUBY,Crest.WING, .072,.034,.082, .19,.092,.155, .24,.086,.061, .47,.018,.111, .73,0,.084),
        form(SILVER,Crest.HALO, .19,0,.069, .28,0,.17, .305,0,.069, .39,0,.095, .48,0,.043),
        // Broken shoulders, recurved spines, lozenges and long needles.
        form(PEARL,Crest.FORK, .08,0,.052, .27,0,.091, .38,0,.075, .63,0,.095),
        form(GOLD,Crest.LOTUS, .17,0,.134, .19,0,.08, .26,0,.056, .32,0,.129, .48,0,.045),
        form(NIGHT,Crest.FIN, .14,.15,.1, .23,.155,.175, .31,.097,.13, .52,-.032,.055, .68,0,.09),
        form(LAPIS,Crest.SPIRE, .20,0,.042, .31,0,.069, .42,0,.118, .56,0,.051, .75,0,.037),
        form(JADE,Crest.HALO, .065,0,.12, .19,0,.19, .225,0,.063, .3,0,.087, .405,0,.05),
        form(RUBY,Crest.FORK, .14,0,.057, .22,0,.038, .31,0,.083, .49,0,.056),
        form(SILVER,Crest.LOTUS, .16,-.068,.11, .265,.014,.128, .38,.057,.087, .56,-.025,.076, .71,0,.089),
        form(PEARL,Crest.WING, .095,0,.2, .27,0,.155, .285,0,.204, .44,0,.134, .66,0,.134),
        form(NIGHT,Crest.SPIRE, .13,.08,.088, .21,.105,.137, .34,.067,.071, .46,0,.04),
        form(GOLD,Crest.FIN, .07,-.125,.09, .18,-.20,.133, .27,-.12,.108, .47,0,.041),
        form(JADE,Crest.LOTUS, .13,.042,.115, .28,.053,.128, .38,.038,.097, .52,0,.126, .72,0,.065),
        form(SILVER,Crest.SPIRE, .15,0,.12, .24,0,.104, .28,0,.139, .32,0,.092, .66,0,.048),
        form(PEARL,Crest.HALO, .16,0,.145, .235,0,.075, .38,0,.134, .42,0,.096, .58,0,.056),
        form(LAPIS,Crest.WING, .16,-.024,.112, .18,0,.167, .21,0,.088, .34,.029,.138, .67,0,.077),
        form(GOLD,Crest.FORK, .13,0,.091, .25,0,.12, .33,0,.071, .51,0,.073),
        form(RUBY,Crest.FIN, .08,.095,.058, .23,.105,.122, .38,.094,.18, .53,.043,.083, .67,0,.07),
        // The six optional leaders. Preserve the authored profiles of ranks 01–24.
        form(GOLD,Crest.WING, .155,0,.077, .29,0,.10, .34,0,.117, .37,0,.094, .655,0,.105, .715,0,.174),
        form(RUBY,Crest.FORK, .16,0,.129, .28,0,.17, .37,0,.124, .59,0,.19, .69,0,.112),
        form(SILVER,Crest.HALO, .15,0,.151, .33,0,.19, .42,0,.141, .64,0,.158, .72,0,.13),
        form(JADE,Crest.FIN, .09,.16,.046, .19,.22,.09, .25,.134,.133, .41,.01,.064, .58,0,.056),
        form(GOLD,Crest.LOTUS, .13,0,.057, .21,0,.104, .29,0,.041, .38,0,.073, .435,0,.062),
        form(LAPIS,Crest.SPIRE, .10,0,.051, .25,.026,.119, .37,-.029,.094, .49,.027,.126, .73,0,.072)
    };
    // The hand and the selected first gate get long, parallel prongs. Ordinary
    // barrages still index the untouched catalogue above, including slot 01.
    private static final Design TRIDENT=form(JADE,Crest.FORK,
            .106,0,.082, .182,0,.041, .31,0,.037, .41,0,.063, .464,0,.057);

    // Use the blade's actual finish, lifted for legibility against a dark inventory tooltip.
    static int titleColor(VaultTreasure treasure) {
        return switch (TREASURES[treasure.ordinal()].finish) {
            case SILVER -> 0xd6f1ff;
            case NIGHT -> 0xc5b5ff;
            case JADE -> 0x72eed2;
            case RUBY -> 0xff9189;
            case PEARL -> 0xffead3;
            case LAPIS -> 0x83c8ff;
            default -> 0xffdb78;
        };
    }

    private final Design design;
    private static final double[] WIDTH = {0,.16,.69,1};
    private static final double[] HEIGHT = {1,.71,.49,0};

    // During resource reload only, emit the same near-field facets with outward winding
    // for the culling item renderer. Band 0 is solid, 1..3 are inlay, body and bevel.
    interface ItemFaces {
        void add(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int material, int band);
    }

    private final ItemFaces item;
    private final VertexConsumer out;
    private final Vec3 tip, axis, wide, ridge;
    private final double exposed, length, waterline;
    private final int shape, light;
    private final boolean leader;

    // Blade thickness and handle diameter are measured against the four-pixel
    // fist. A featured gate uses the same profile; unselected ranks keep theirs.
    private static double breadth(VaultTreasure w) {
        return switch (VaultMotion.family(w)) {
            case EDGE -> .56;
            case SHAFT -> .456;
            case HEAD -> .66;
        };
    }

    VaultMetal(VertexConsumer out, Shot s, Vec3 tip, double exposed, double roll,
               double waterline, double phase, double flight, double reveal, VaultTreasure featured) {
        this.item=null;
        this.leader=featured!=null;
        this.out=out;
        this.tip=tip;
        this.length=s.length();
        this.axis=s.axis().scale(-length);
        this.exposed=exposed/length;
        this.waterline=waterline;
        shape=(featured==null ? VaultTreasure.forSlot(s.slot()) : featured).ordinal();
        design=featured==VaultTreasure.TIDEFORK?TRIDENT:TREASURES[shape];
        var x=VaultPattern.tangent(s.axis());
        var y=s.axis().cross(x);
        double a=roll+4.8*VaultPattern.noise(s.slot()+2);
        // Preserve the selected physical weapon's aspect ratio, including the canopy leader.
        double ratio=leader ? length*breadth(featured) : 1;
        wide=x.scale(Math.cos(a)).add(y.scale(Math.sin(a))).scale(ratio);
        ridge=s.axis().cross(wide);
        double lift=Math.clamp(flight+.5,0,1)*Math.clamp(5-flight,0,1);
        // The low three red bits select the finish. The other five give the rear reflection strength.
        light=(int)(255*lift)<<24 | (int)Math.round(31*reveal)<<19 | (int)(255*phase)<<8;
    }

    VaultMetal(VaultTreasure treasure, ItemFaces item) {
        this.item=item;
        this.leader=false;
        out=null;
        shape=treasure.ordinal();
        design=treasure==VaultTreasure.TIDEFORK?TRIDENT:TREASURES[shape];
        // Centre the complete projection in model space. The item transform supplies its pose.
        length=1.24;
        double scale=length*breadth(treasure);
        tip=new Vec3(.5,.5+length*.5,.5);
        axis=new Vec3(0,-length,0);
        wide=new Vec3(scale,0,0);
        ridge=new Vec3(0,0,-scale);
        exposed=1;
        waterline=light=0;
    }

    void draw() {
        Station[] profile=design.blade;
        double root=profile[profile.length-1].z;
        boolean distant=!leader && tip.lengthSqr()>22*22;
        ornament(root,distant);
        // At long range the whole blade is only a couple of pixels across. Keep
        // the actual tip, taper and hilt, without drawing subpixel engraving.
        if (distant) {
            Station mid=profile[2];
            section(0,0,0,0,0,mid.z,mid.x,0,mid.width,mid.height,GOLD);
            section(mid.z,mid.x,0,mid.width,mid.height,root,0,0,.074,.043,design.finish);
            section(root-.04,0,0,.22,.055,root+.04,0,0,.086,.046,GOLD);
            section(root,0,0,.047,.047,1,0,0,.038,.038,NIGHT);
            return;
        }
        for (int i=1;i<profile.length && profile[i-1].z<exposed;i++) {
            Station a=profile[i-1], b=profile[i];
            if (b.z>exposed) {
                double t=(exposed-a.z)/(b.z-a.z);
                b=new Station(exposed,a.x+(b.x-a.x)*t,a.width+(b.width-a.width)*t,a.height+(b.height-a.height)*t);
            }
            blade(a,b);
        }
        boolean pole=root<.52;
        int stone=shape%3==0 ? JADE : shape%3==1 ? RUBY : LAPIS;
        if (exposed<root-.17) return;
        boolean royal=shape==VaultTreasure.MERODACH.ordinal();
        boolean thunderbolt=shape==VaultTreasure.VAJRA.ordinal();
        for (int side=-1;side<=1;side+=2) {
            double wing=side*(royal?.237:pole?.195:shape==2?.268:.33);
            if (design==TRIDENT || thunderbolt) {
                section(root-.061,side*.098,0,.024,.021,root+.013,0,0,.069,.038,GOLD);
            } else if (design.crest==Crest.FORK || design.crest==Crest.HALO || design.crest==Crest.SPIRE) {
                // Split fins with a dark inner facet.
                section(root-.16,wing,0,0,0,root-.047,wing*.79,0,.045,.027,GOLD);
                section(root-.047,wing*.79,0,.045,.027,root+.032,0,0,.062,.039,GOLD);
                section(root-.118,wing*.89,0,.005,.006,root-.026,wing*.53,0,.024,.032,NIGHT);
            } else {
                section(root-(royal?.042:.104),wing,0,0,0,root-.025,wing*.82,0,.053,.034,GOLD);
                section(root-.025,wing*.82,0,.053,.034,root+.021,0,0,.12,.048,GOLD);
                section(root-.02,wing*.72,0,.047,.024,root+.053,wing*.48,0,0,0,GOLD);
            }
            section(root-(royal?.061:.11),0,side*.037,0,0,root,0,side*.052,.083,.042,GOLD);
            section(root,0,side*.052,.083,.042,root+.065,0,side*.03,0,0,GOLD);
            section(root-(royal?.048:.073),0,side*.066,0,0,root,0,side*.087,.045,.027,stone);
            section(root,0,side*.087,.045,.027,root+.031,0,side*.066,0,0,stone);
        }
        section(root-.033,0,0,.106,.065,root+.053,0,0,.06,.056,GOLD);
        if (exposed<=root) return;
        if (item!=null || leader) {
            // Thick leather core, high metal ferrule and a weighted end cap. The
            // winding terminates on either side of the palm instead of in the guard.
            section(root,0,0,.060,.060,.952,0,0,.052,.052,GRIP);
            section(root+.035,0,0,.081,.074,root+.061,0,0,.064,.059,GOLD);
            if (shape==VaultTreasure.MERODACH.ordinal()) {
                // The inner wing folds back around the knuckles to the ferrule.
                // Leave the other side open for the forearm and for sheathing.
                section(.685,-.195,0,.034,.029,.739,-.225,-.043,.031,.037,GOLD);
                section(.739,-.225,-.043,.031,.037,.867,-.217,-.046,.029,.029,GOLD);
                section(.867,-.217,-.046,.029,.029,.931,-.141,-.021,.026,.029,GOLD);
                section(.931,-.141,-.021,.026,.029,.949,-.052,0,.027,.025,GOLD);
                section(.749,-.253,-.04,.004,.003,.821,-.246,-.04,.014,.014,JADE);
                section(.821,-.246,-.04,.014,.014,.865,-.244,-.04,0,0,JADE);
            }
            int turns=pole?10:5;
            for(int i=0;i<turns;i++) {
                double z=root+.063+(.898-root-.063)*i/(turns-1);
                section(z,0,0,.064,.064,z+.012,0,0,.060,.060,i%3==0?GOLD:NIGHT);
            }
            if (royal) {
                // A narrow neck exposes leather between the fist and the inset
                // stone. The hand guard terminates on the brass rim.
                section(.914,0,0,.055,.053,.943,0,0,.049,.047,NIGHT);
                section(.943,0,0,.049,.047,.958,0,0,.070,.065,GOLD);
                section(.958,0,0,.070,.065,.974,0,0,.057,.053,NIGHT);
                section(.974,0,0,.057,.053,.985,0,0,.044,.041,GOLD);
                section(.985,0,0,.044,.041,1,0,0,0,0,stone);
                return;
            }
            section(.914,0,0,.056,.055,.937,0,0,.083,.078,GOLD);
            section(.937,0,0,.083,.078,.956,0,0,.10,.093,NIGHT);
            section(.956,0,0,.10,.093,.977,0,0,.073,.070,GOLD);
            section(.977,0,0,.073,.070,1,0,0,0,0,stone);
            return;
        }
        section(root,0,0,.048,.047,.972,0,0,.037,.037,GRIP);
        int rings=pole?6:4;
        for (int n=0;n<rings;n++) {
            double z=root+.055+n*(.873-root)/(rings-1);
            section(z,0,0,.054,.052,z+.015,0,0,.051,.049,GOLD);
        }
        section(.942,0,0,.044,.043,.968,0,0,.079,.063,GOLD);
        section(.968,0,0,.079,.063,1,0,0,0,0,stone);
    }

    // The same longitudinal clip is used on the curved vanes as on the blade.
    private void ornament(double root, boolean distant) {
        double join=Math.min(.41,root-.04);
        if (exposed<.054) return;
        if (shape==VaultTreasure.VAJRA.ordinal()) {
            // Four curved ribs meet the crown, leaving clear windows around
            // the core. The smaller counterweight opens behind the fingers.
            for (int i=0;i<4;i++) {
                double x=i==0?1:i==1?-1:0, y=i==2?1:i==3?-1:0;
                section(.057,.021*x,.021*y,.012,.012,.149,.179*x,.179*y,.029,.029,PEARL);
                section(.149,.179*x,.179*y,.029,.029,.21,.213*x,.213*y,.035,.035,GOLD);
                section(.21,.213*x,.213*y,.035,.035,.282,.198*x,.198*y,.037,.037,GOLD);
                section(.282,.198*x,.198*y,.037,.037,.359,.122*x,.122*y,.048,.048,GOLD);
                section(.359,.122*x,.122*y,.048,.048,.411,.043*x,.043*y,.036,.036,GOLD);
                section(.821,.05*x,.05*y,.021,.021,.897,.151*x,.151*y,.031,.031,GOLD);
                section(.897,.151*x,.151*y,.031,.031,.983,.056*x,.056*y,.019,.019,PEARL);
            }
            return;
        }
        if (shape==VaultTreasure.MERODACH.ordinal()) {
            // Twin inlaid channels and split quillons. Both are clipped by the same
            // waterline as the blade, whether this is a held item or the first shot.
            for (int side=-1;side<=1;side+=2) {
                section(.18,0,side*.037,0,0,.31,0,side*.046,.034,.009,NIGHT);
                section(.31,0,side*.046,.034,.009,.52,0,side*.041,0,0,NIGHT);
                section(.268,0,side*.047,0,0,.315,0,side*.051,.021,.009,JADE);
                section(.315,0,side*.051,.021,.009,.37,0,side*.044,0,0,JADE);
                section(.61,side*.157,0,0,0,.671,side*.144,0,.026,.022,PEARL);
                section(.671,side*.144,0,.026,.022,.718,side*.087,0,.045,.027,GOLD);
            }
        }
        if (design.crest==Crest.WING) return;
        int jewel=switch (design.finish) {
            case RUBY, NIGHT -> RUBY;
            case LAPIS, JADE -> JADE;
            default -> LAPIS;
        };
        for (int side=-1;side<=1;side+=2) {
            switch (design.crest) {
                case FORK -> {
                    if (design==TRIDENT) {
                        // Two straight barbed prongs with daylight down to the socket.
                        double x=side*.193;
                        section(.041,x,0,0,0,.124,x,0,.039,.026,GOLD);
                        section(.124,x,0,.039,.026,.339,x*.96,0,.03,.021,JADE);
                        section(.339,x*.96,0,.03,.021,.428,0,0,.086,.049,GOLD);
                        section(.119,x,0,.031,.023,.197,x*1.37,0,0,0,GOLD);
                        continue;
                    }
                    double tine=side*(shape==13?.28:.219);
                    section(.054,tine*.83,0,0,0, .18,tine,0,.048,.026,GOLD);
                    section(.18,tine,0,.048,.026,join,0,0,.08,.043,design.finish);
                    if (!distant) section(.16,tine,.01,.04,.018,.23,tine*1.17,.01,0,0,GOLD);
                }
                case HALO -> {
                    double rim=side*.254;
                    section(.155,0,0,.05,.032,.256,rim,0,.031,.03,GOLD);
                    section(.256,rim,0,.031,.03,join,0,0,.076,.038,GOLD);
                    if (!distant) {
                        section(.202,0,side*.064,0,0,.259,0,side*.064,.071,.032,jewel);
                        section(.259,0,side*.064,.071,.032,.33,0,side*.064,0,0,jewel);
                    }
                }
                case FIN -> {
                    if (side!=(shape==3 || shape==17 ? -1 : 1)) continue;
                    section(.13,side*.16,0,.064,.018,.233,side*.326,0,.082,.032,GOLD);
                    section(.233,side*.326,0,.082,.032,.365,side*.32,0,0,0,design.finish);
                }
                case LOTUS -> {
                    for (int i=0;i<(distant?1:2);i++) {
                        double z=.12+i*.088;
                        section(z,side*(.263-.025*i),0,0,0,z+.066,side*.176,0,.048,.027,i==0?GOLD:jewel);
                        section(z+.066,side*.176,0,.048,.027,join,side*.024,0,.071,.04,GOLD);
                    }
                }
                case SPIRE -> {
                    section(.18,side*.037,0,.044,.03,.278,side*.211,0,0,0,GOLD);
                    section(.236,side*.06,0,.056,.035,.354,side*.159,0,0,0,jewel);
                }
                default -> {}
            }
        }
    }

    private void blade(Station a, Station b) {
        Vec3 start=point(a.z,a.x,0), end=point(b.z,b.x,0);
        int ca=colour(design.finish,a.z), cb=colour(design.finish,b.z);
        for (int face=-1;face<=1;face+=2) {
            for (int side=-1;side<=1;side+=2) {
                Vec3 v=start.add(ridge.scale(face*a.height)), w=end.add(ridge.scale(face*b.height));
                for (int j=1;j<WIDTH.length;j++) {
                    double x=WIDTH[j]*side, y=HEIGHT[j]*face;
                    Vec3 vn=start.add(wide.scale(x*a.width)).add(ridge.scale(y*a.height));
                    Vec3 wn=end.add(wide.scale(x*b.width)).add(ridge.scale(y*b.height));
                    if (item!=null) {
                        if (face==side) item.add(v,vn,wn,w,design.finish,j);
                        else item.add(w,wn,vn,v,design.finish,j);
                    } else {
                        vertex(v,WIDTH[j-1]*side-4,a.z,ca);
                        vertex(vn,x-4,a.z,ca);
                        vertex(wn,x-4,b.z,cb);
                        vertex(w,WIDTH[j-1]*side-4,b.z,cb);
                    }
                    v=vn;
                    w=wn;
                }
            }
        }
    }

    private Vec3 point(double z,double x,double y) {
        return tip.add(axis.scale(z)).add(wide.scale(x)).add(ridge.scale(y));
    }

    // All sections, including swept guards, advance in z so none cross back through the waterline.
    private void section(double z,double x,double y,double w,double h,
                         double end,double dx,double dy,double dw,double dh,int material) {
        if (z>=exposed) return;
        if (end>exposed) {
            double t=(exposed-z)/(end-z);
            dx=x+(dx-x)*t; dy=y+(dy-y)*t;
            dw=w+(dw-w)*t; dh=h+(dh-h)*t;
            end=exposed;
        }
        Vec3 a=point(z,x,y), b=point(end,dx,dy);
        Vec3 u=wide.scale(w), v=ridge.scale(h), du=wide.scale(dw), dv=ridge.scale(dh);
        Vec3 right=a.add(u), left=a.subtract(u), top=a.add(v), bottom=a.subtract(v);
        Vec3 r=b.add(du), l=b.subtract(du), t=b.add(dv), low=b.subtract(dv);
        if (item!=null) {
            item.add(right,r,t,top,material,0);
            item.add(top,t,l,left,material,0);
            item.add(left,l,low,bottom,material,0);
            item.add(bottom,low,r,right,material,0);
            return;
        }
        int ca=colour(material,z), cb=colour(material,end);
        quad(right,top,t,r,z,end,ca,cb);
        quad(top,left,l,t,z,end,ca,cb);
        quad(left,bottom,low,l,z,end,ca,cb);
        quad(bottom,right,r,low,z,end,ca,cb);
    }

    private void quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d,double z,double end,int ca,int cb) {
        vertex(a,-7,z,ca); vertex(b,-7,z,ca);
        vertex(c,-7,end,cb); vertex(d,-7,end,cb);
    }

    // POSITION_TEX_COLOR carries material, glint phase, distance from the pool, and launch light.
    private int colour(int material,double z) {
        return light | material<<16 | (int)(255*Math.clamp((waterline-z*length)/1.25,0,1));
    }

    private void vertex(Vec3 p,double u,double v,int rgba) {
        out.addVertex((float)p.x,(float)p.y,(float)p.z).setUv((float)u,(float)v).setColor(rgba);
    }
}
