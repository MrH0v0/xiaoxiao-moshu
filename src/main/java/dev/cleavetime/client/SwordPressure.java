package dev.cleavetime.client;

import dev.cleavetime.sword.SwordForm;
import net.minecraft.world.phys.Vec3;

/** Detached wavefronts. Each birth has its own radius, crest and decay. */
final class SwordPressure {
    private static final double TURN = 2 * Math.PI;
    private static final double[] GOLD_LANDING = {.15, 5.8, 12.4, 20.8, 30.0, 39.2};
    private static final double[] DARK_LANDING = {.22, 5.4, 12.1, 17.5, 24.0, 32.1, 40.2};

    private SwordPressure() {}

    static void charge(RitualMesh mesh, Vec3 feet, SwordForm form, double held, double release, double visibility) {
        if (held < 0 || visibility <= .004) return;
        boolean dark = form == SwordForm.MORGAN;
        double now = held + Math.max(0, release);
        int last = held<form.chargeTicks?2:3+(int)((held-form.chargeTicks)/form.pulsePeriod());
        for (int n=Math.max(0,last-3); n<=last; n++) {
            double birth=form.pulseBirth(n), phase=(now-birth)/SwordForm.CHARGE_WAVE_LIFE;
            if(birth>held || phase<=0 || phase>=1)continue;
            double height=.16+.66*Math.sin(Math.PI*phase);
            front(mesh,feet,form.pulseRadius(phase,n),height,phase,n,dark,false,
                    form.pulseStrength(n)*visibility*(1+.66*form.overdrive(birth)));
        }
    }

    // The backwash belongs to the physical stroke. It leaves the contact point
    // and overtakes the caster even as the slower energy front moves downstream.
    static void downstroke(RitualMesh mesh, Vec3 feet, Vec3 heading, double ticks, boolean dark) {
        Vec3 forward=new Vec3(heading.x,0,heading.z).normalize();
        if(forward.lengthSqr()<.01)forward=SwordLight.SOUTH;
        Vec3 side=forward.cross(SwordLight.UP);
        Vec3 foot=feet.add(forward.scale(1.85)).add(0,.12,0);
        for(int i=0;i<84;i++){
            double key=SwordLight.seed(i+70);
            double u=(ticks+.52-1.64*key)/(7.5+6.*SwordLight.seed(i+12));
            if(u<=0 || u>=1)continue;
            double travel=1-Math.pow(1-u,2.15);
            int sign=(i&1)==0?-1:1;
            Vec3 ray=side.scale(sign*(1.65+6.2*key))
                    .add(forward.scale(2.7-11.6*SwordLight.seed(i+23)));
            double height=.33+3.65*Math.pow(SwordLight.seed(i+53),2);
            Vec3 root=foot.add(side.scale(.59*sign));
            Vec3 tip=root.add(ray.scale(travel)).add(0,height*Math.sin(Math.PI*u),0);
            double strength=RitualFrame.smooth(u/.09)*(1-RitualFrame.smooth((u-.38)/.62))
                    *RitualFrame.smooth((tip.length()-.62)/.88);
            if(i%3==0) {
                SwordLight.debris(mesh,tip,Math.min(tip.length()*.031,.038+.102*key),
                        dark?0x270c21:0x573827,SwordLight.alpha(252*strength));
                continue;
            }
            Vec3 tail=tip.lerp(root,.22+.57*(1-u));
            Vec3 elbow=tail.lerp(tip,.46).add(0,.27*Math.sin(8*u+i),0);
            Vec3 path=tip.subtract(tail);
            double closest=Math.clamp(-path.dot(tail)/Math.max(.0001,path.lengthSqr()),0,1);
            double clearance=tail.lerp(tip,closest).length();
            strength*=RitualFrame.smooth((clearance-.86)/.83);
            if(strength<.004)continue;
            double width=Math.min(.13+.28*key,clearance*.069);
            if(dark && i%4<2) {
                Vec3 crest=elbow.add(0,width,0);
                mesh.veil(tail,crest,tip,elbow,0x120414,SwordLight.alpha(250*strength));
                mesh.shaft(crest,tip,.079,.004,0xef123b,SwordLight.alpha(176*strength),0);
            } else {
                int warm=dark?0xfe3f31:0xffc548;
                mesh.shaft(tail,elbow,.014,width,warm,0,SwordLight.alpha(177*strength));
                mesh.shaft(elbow,tip,width,.013,warm,SwordLight.alpha(182*strength),0);
                mesh.shaft(elbow,tip,.045,.009,0xffefb1,SwordLight.alpha(240*strength),0);
                mesh.spark(tip,.06+.04*key,warm,SwordLight.alpha(240*strength));
            }
        }
    }

    static void landing(RitualMesh mesh, Vec3 foot, double time, boolean dark,double scale) {
        double[] births = dark ? DARK_LANDING : GOLD_LANDING;
        for (int n = 0; n < births.length; n++) {
            double age = time - births[n];
            double life = n == 0 ? 12.8 : 14.9;
            if (age <= 0 || age >= life) continue;
            double u = age / life;
            double strength = n < 2 ? .90 : Math.max(.30, 1.0 - .14 * (n - 2));
            if (dark && n == 2) strength = 1.26;
            double radius = 1.05 + (n == 0 ? 28.5 : 22.5) * (1 - Math.pow(1 - u, 1.34));
            // The first pulse sweeps the ground. Later crests peel off successively higher up the plume.
            double height = n == 0 ? .23 + .61*u : 1.9 + 1.25*n + u*(4.2 + .74*n);
            if (n == (dark ? 2 : 0)) radius *= 1 + (scale - 1) * (dark ? .80 : .27);
            front(mesh, foot, radius, height, u, n, dark, true, strength);
        }
    }

    private static void front(RitualMesh mesh, Vec3 anchor, double radius, double height, double u,
                              int number, boolean dark, boolean landing, double strength) {
        double life = strength * RitualFrame.smooth(u / .11) * (1 - RitualFrame.smooth((u - .43) / .57));
        if (life < .008) return;
        double seed = number * 2.39996 + (dark ? .91 : 0);
        double breadth = (landing ? 3.0 : 1.60) * (.55 + 1.15 * u);
        double breaking = landing ? RitualFrame.smooth((number-1.4)/2.6)*RitualFrame.smooth((u-.16)/.49) : 0;
        int steps = landing ? 64 : 48;
        Vec3 previousLip = null, previousBack = null;
        double previousLight = 0;
        for (int j = 0; j <= steps; j++) {
            double a = TURN * j / steps;
            double large = Math.sin(3*a + seed - 2.1*u), curl = Math.sin(5*a - seed + 4.2*u);
            double folds = .5 + .5*Math.sin(2*a + .93*seed + 1.65*curl - 2.7*u);
            double distance = radius + (landing ? 1.3 : .56)*u*(large + .54*curl);
            double flutter = (landing && number > 0 ? 1.10 + 1.3*u : .19 + .29*u);
            double level = height + flutter*(.65*large + .37*curl + .21*Math.sin(9*a + seed + 5*u));
            double crest = (landing ? 1.90 : .83)*(.38+.82*folds)*Math.sin(Math.PI*u);
            Vec3 normal = new Vec3(Math.cos(a), 0, Math.sin(a));
            Vec3 lip = anchor.add(normal.scale(distance)).add(0, Math.max(.17,level+.60*crest), 0);
            Vec3 back = anchor.add(normal.scale(Math.max(.05,distance-breadth*(.44+1.38*folds))))
                    .add(0, Math.max(.11,level-.65*crest + .20*breadth*(folds-.70)), 0);
            double light = life * (.48 + .52*folds);
            if(dark && !landing)light*=.43*RitualFrame.smooth((folds-.22)/.58);
            if (breaking > .001) {
                // The unsupported, high crests split around the circumference as the column drains.
                double islands = .49+.27*large+.16*Math.sin(7*a+seed*.59+3.2*u)+.13*curl;
                light *= 1-breaking*(1-RitualFrame.smooth((islands-.43)/.30));
                if (j<steps && (j+2*number)%5==0) {
                    double fly = (u-.22-.18*(.5+.5*Math.sin(4*a+seed)))/.55;
                    if (fly>0 && fly<1) {
                        Vec3 fragment = lip.add(normal.scale(fly*(1.6+2.3*folds)))
                                .add(0,fly*(1.6-2.4*fly)+.65*fly*curl,0);
                        double glow = strength*breaking*Math.sin(Math.PI*fly)*(.48+.45*folds);
                        Vec3 tail = fragment.subtract(normal.scale(.25+.38*fly)).add(0,-.13,0);
                        mesh.shaft(tail,fragment,.05,.17,dark?0xf7b2e1:0xffde9a,
                                SwordLight.alpha(32*glow),SwordLight.alpha(187*glow));
                    }
                }
            }
            double tex = 5.0*j/steps + seed*.34;
            if (previousLip != null) {
                if (!SwordWake.pressure(mesh.transform(),previousBack,back,lip,previousLip,
                        tex-5.0/steps,tex,u,dark,previousLight,light)) {
                    mesh.haze(previousLip,lip,back,previousBack,dark?0xf78dc4:0xffe88d,
                            SwordLight.alpha(205*light),0);
                }
                if (folds > .62) {
                    double filament = (folds-.62) / .38;
                    mesh.shaft(previousLip,lip,.035+.11*filament,.035+.12*filament,
                            dark?0xffcbe7:0xfff7cf,SwordLight.alpha(147*previousLight*filament),
                            SwordLight.alpha(171*light*filament));
                }
            }
            previousLip=lip; previousBack=back; previousLight=light;
        }
    }
}
