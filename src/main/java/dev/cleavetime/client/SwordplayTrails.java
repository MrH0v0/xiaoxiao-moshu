package dev.cleavetime.client;

import dev.cleavetime.sword.SwordCut.Move;
import dev.cleavetime.sword.SwordCut.Stroke;
import net.minecraft.client.ParticleStatus;
import net.minecraft.world.phys.Vec3;

/** A continuous ribbon along the swept blade, independent of confirmed target hits. */
final class SwordplayTrails {
    private SwordplayTrails() {}

    static void draw(RitualMesh mesh,SwordplayMotion.Basis basis,boolean dark,Stroke s,
                     Vec3 camera,Vec3 eye,Vec3 aim,Vec3 side,ParticleStatus detail) {
        double t=s.age()-s.move().impact;
        if(t < -4.4 || t>9.5)return;
        boolean strong=s.move()==Move.HEAVY || s.move()==Move.RIPOSTE || s.move()==Move.FINISH;
        boolean full=detail==ParticleStatus.ALL;
        int grains=detail==ParticleStatus.MINIMAL?0:full?1:2;
        if(eye.distanceToSqr(camera)>36*36)grains=0;
        SwordSurge.gather(mesh,basis,s,dark,strong,camera,grains);
        if(dark && s.move()==Move.BACK) {
            var guard=basis.pose(true,s);
            mesh.glow(guard.grip().lerp(guard.tip(),.25).subtract(camera),guard.tip().subtract(camera),
                    .15,0xea2552,(int)(163*SwordplayMotion.weight(s)));
            return;
        }
        boolean mist=!dark && s.move()==Move.OPEN;
        int edge=dark?0xff2546:mist?0x81dbff:0xffda69;
        int hot=dark?0xffb19d:0xfffcee;
        boolean slam=dark && (s.move()==Move.FINISH || s.move()==Move.HEAVY);
        double strength=RitualFrame.smooth((6.3-t)/3.5)*(basis.eyes()?.48:1);
        if(s.move()==Move.RIPOSTE && s.age()<2.1) {
            var guard=basis.pose(true,new Stroke(Move.BACK,3));
            var at=guard.grip().lerp(guard.tip(),.61).subtract(camera);
            SwordImpacts.flare(mesh,at,basis.up().add(basis.side()).normalize(),guard.axis(),
                    basis.eyes()?.32:.78,RitualFrame.smooth(1-s.age()/2.1),0xff492c,0xfffcd6);
        }
        double tail=Math.max(slam?1.7:.82,s.age()-(slam?3.7:strong?2.95:2.32));
        double head=Math.min(s.age(),s.move().impact+2.7);
        if(head>tail && strength>.001) {
            Vec3 lastTip=null,lastRoot=null,lastCrest=null;
            int slices=strong?24:16;
            double phase=Math.clamp((t+2)/8.4,0,1);
            double reach=(dark?(strong?.47:.28):.21)*RitualFrame.smooth((t+1.85)/1.85);
            for(int i=0;i<=slices;i++) {
                double u=(double)i/slices;
                var pose=basis.pose(dark,s.at(tail+(head-tail)*u));
                Vec3 root=pose.grip().subtract(camera),tip=pose.tip().subtract(camera);
                Vec3 inner=root.lerp(tip,.71-.50*Math.sqrt(u));
                Vec3 crest=tip.add(pose.axis().scale((.18+reach)*Math.sin(u*2.44+.35)));
                if(i>0) {
                    double a=strength*Math.sqrt(u);
                    double alpha=strength*(dark?.99:.73);
                    if(!SwordWake.edge(mesh.transform(),lastRoot,inner,crest,lastCrest,u-1./slices,u,phase,
                            dark,alpha*Math.sqrt(u-1./slices),alpha*Math.sqrt(u)))
                        mesh.haze(lastTip,tip,inner,lastRoot,dark?0xb4082a:mist?0x73e4ff:0xffba3f,
                                (int)(a*(dark?223:148)),0);
                    var mid=inner.lerp(tip,.73);
                    var lastMid=lastRoot.lerp(lastTip,.73);
                    mesh.haze(lastTip,tip,mid,lastMid,edge,(int)(180*a),0);
                    mesh.glow(lastTip,tip,(strong?.32:.18)*u,edge,(int)(211*a));
                    mesh.line(lastTip,tip,(strong?.036:.024)*u,hot,(int)(246*a));
                    mesh.line(lastMid,mid,.012*u,edge,(int)(179*a));
                    if(i%5!=0)mesh.line(lastRoot.lerp(lastTip,.31),inner.lerp(tip,.31),.006,
                            dark?0xfc2256:0xc2f8ff,(int)(121*a));
                }
                lastTip=tip;
                lastRoot=inner;
                lastCrest=crest;
            }
        }
        if(detail!=ParticleStatus.MINIMAL && (strong || mist || s.move()==Move.RUSH))
            scatter(mesh,basis,s,dark,camera,edge,hot,detail==ParticleStatus.ALL?16:8);
        if(t<0)return;
        Vec3 origin=eye.subtract(camera).add(0,-.33,0);
        SwordSurge.release(mesh,origin,aim,side,dark,s.move(),t,basis.eyes(),grains);
        if(!dark && (strong || s.move()==Move.RUSH)) {
            double reach=s.move()==Move.HEAVY?8:s.move()==Move.RUSH?4.4:5.5;
            gust(mesh,origin,aim,side,t,reach,s.move()==Move.HEAVY);
        }
    }

    private static void scatter(RitualMesh m,SwordplayMotion.Basis basis,Stroke s,boolean dark,
                                Vec3 camera,int edge,int hot,int count) {
        // A fleck leaves the blade once. Never reroll positions on a render frame.
        for(int i=0;i<count;i++) {
            double v=(i*.618034)%1,w=(i*.414214)%1;
            double born=s.move().impact-1.65+3.55*v;
            double t=s.age()-born;
            if(t<0 || t>=4.75)continue;
            var blade=basis.pose(dark,s.at(born));
            Vec3 dir=blade.axis().scale(.068+.115*w).add(basis.side().scale((v-.5)*.19));
            var root=blade.grip().lerp(blade.tip(),.72+.28*w).subtract(camera);
            var p=root.add(dir.scale(t)).add(0,t*(dark?.056-.018*t:.073),0);
            if(p.lengthSqr()<.4)continue;
            double fade=RitualFrame.smooth((4.75-t)/3.2)*(basis.eyes()?.38:1);
            m.shaft(p.subtract(dir.scale(.98)),p,0,.057,edge,0,(int)(192*fade));
            m.spark(p,.05+.034*v,i%4==0?hot:edge,(int)(216*fade));
        }
    }

    private static void gust(RitualMesh mesh,Vec3 origin,Vec3 aim,Vec3 side,double t,double reach,boolean wide) {
        Vec3 up=side.cross(aim).normalize();
        double fade=RitualFrame.smooth((6-t)/4.9);
        double end=reach*(.69+.31*RitualFrame.smooth(t/2.6));
        for(int strand=0;strand<3;strand++) {
            Vec3 last=null;
            for(int i=0;i<=20;i++) {
                double u=i/20.,ang=strand*Math.PI*2/3+u*4.7-t*.73;
                double r=wide?.26+u*.89:.31-.28*u;
                var p=origin.add(aim.scale(.9+(end-.9)*u)).add(side.scale(Math.cos(ang)*r)).add(up.scale(Math.sin(ang)*r));
                if(last!=null) {
                    double a=fade*Math.sin(Math.PI*u);
                    mesh.glow(last,p,wide?.31:.16,0x5acfff,(int)(156*a));
                    mesh.line(last,p,wide?.037:.022,strand==0?0xffda6d:0xe8ffff,(int)(229*a));
                    if(wide) {
                        var near=last.subtract(aim.scale(.47*a));
                        var next=p.subtract(aim.scale(.47*a));
                        mesh.haze(last,p,next,near,0x8fdefc,(int)(99*a),0);
                        if(i%4!=0)mesh.line(near,next,.012,0xffefac,(int)(143*a));
                    }
                }
                last=p;
            }
        }
    }
}
