package dev.cleavetime.client;

import dev.cleavetime.net.SpellNet;
import dev.cleavetime.time.RewindScene;
import net.minecraft.world.phys.Vec3;

/** One small, local motion after the clock has vanished. No change to block light or redstone. */
final class RewindCoda {
    private static final int HONEY = 0xffaf45, MILK = 0xfff5ce, BLUE = 0x98e5ff;
    private static final Vec3 UP = new Vec3(0,1,0);
    private RewindCoda() {}

    static void draw(RitualMesh m, RewindScene.Coda path, Vec3 eye, double age) {
        double start = SpellNet.RELEASE_EFFECT_TICKS;
        double t = (age-start)/(RewindScene.PENDULUM_TICK-start);
        double life = RitualFrame.smooth((age-start)/3) * (1-RitualFrame.smooth((age-RewindScene.PENDULUM_TICK)/13));
        if (life <= 0) return;
        Vec3 head = path.point(t).subtract(eye);
        double scale = Math.clamp(head.length()*.025,.82,2.65);
        int color = path.lit() ? HONEY : 0xffd28a;
        if (path.water() && t < .69) {
            for (int i=0;i<28;i++) {
                double a = 2*Math.PI*i/28, b = 2*Math.PI*(i+1)/28;
                double r = .1+t*1.13;
                Vec3 at = path.start().subtract(eye);
                m.glow(at.add(r*Math.cos(a),0,r*Math.sin(a)),at.add(r*Math.cos(b),0,r*Math.sin(b)),
                        .055,BLUE,(int)(170*life*(1-t/.69)));
            }
        }
        for (int i=0;i<8;i++) {
            Vec3 a = path.point(t-i*.035).subtract(eye);
            Vec3 b = path.point(t-(i+1)*.035).subtract(eye);
            m.shaft(a,b,.065*scale,.052*scale,color,(int)(life*(180-21*i)),(int)(life*(159-21*i)));
        }
        double flash = 1-RitualFrame.smooth(Math.abs(age-RewindScene.PENDULUM_TICK)/4.2);
        m.spark(head,(.29+.36*flash)*scale,color,(int)(126*life));
        m.spark(head,(.085+.063*flash)*scale,MILK,(int)(255*life));
        for (Vec3 axis : new Vec3[]{path.side(),UP})
            for (int sign : new int[]{-1,1})
                m.shaft(head,head.add(axis.scale(sign*scale*(axis==UP ? .51 : .33)*flash)),
                        .05*scale,.003,MILK,(int)(230*flash),0);
    }
}
