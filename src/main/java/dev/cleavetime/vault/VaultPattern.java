package dev.cleavetime.vault;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;

/** Stable slot ranges keep regular shots, moving flanks and full release distinct on the wire. */
public final class VaultPattern {
    public static final int SIZE = 72, FULL = 40, FIRST_SHOT = 10, INTERVAL = 4;
    public static final double RANGE = 80;
    // Six moving flank slots precede the near arch and four outlying banks.
    public static final int SKY_FIRST = SIZE+6, SKY_COUNT = 1000, SKY_READY = 48, STATION_RANGE = 32;
    private static final int[] SKY_ROWS = {8,11,14,17,20,23,26,29,32,36};

    private static final int[] OUTER_ROWS={38,45,52,59};
    private static final Vec3[] SKY=new Vec3[SKY_COUNT];
    private static final int[] LIT=new int[SKY_COUNT];
    static {
        int tick=0;
        for (int n=0;n<SKY_COUNT;n++) {
            while (skyCount(tick)<=n) tick++;
            LIT[n]=tick;
            SKY[n]=canopy(n);
        }
    }

    public static int skyCount(double age) {
        if (age<0) return 0;
        if (age<6) return 2;
        if (age<10) return 8;
        double t=Math.clamp((age-10)/(SKY_READY-14),0,1);
        return 8+(int)((SKY_COUNT-8)*t*(.57+.43*t));
    }

    public static int skyDelay(int slot) {
        int n=slot-SKY_FIRST;
        if (n<190) return n/38;
        if (n<540) return 8+(n-190)/39;
        return 20+(n-540)/36;
    }
    private static final int[] ROWS = {7, 10, 13, 16, 20};
    private VaultPattern() {}

    public static int count(double held) {
        if (held < 6) return 1;
        if (held >= FULL) return SIZE;
        double t = (held - 6) / (FULL - 6);
        return 2 + (int)(70 * t * (.38 + .62*t));
    }

    public static int opens(int slot) {
        if (slot>=SKY_FIRST) return LIT[slot-SKY_FIRST];
        if (slot == 0 || slot >= SIZE) return 0;
        for (int tick = 6; tick < FULL; ++tick) if (count(tick) > slot) return tick;
        return FULL;
    }

    public static Vec3 tangent(Vec3 normal) {
        return normal.cross(Math.abs(normal.y) > .97 ? new Vec3(0,0,1) : new Vec3(0,1,0)).normalize();
    }

    public static double noise(int i) {
        int h = i * 0x9e3779b9 + 0x71355f;
        h = (h ^ (h >>> 16)) * 0x45d9f3b;
        return ((h ^ (h >>> 16)) & 65535) / 65535.;
    }

    // Local coordinates are shared by the opening, the stationary cast and the
    // network decoder. The three rear banks fan out. The fourth rolls over the target.
    private static Vec3 canopy(int n) {
        if (n<8) return switch (n) {
            case 0 -> new Vec3(1.82,.16,2.06);
            case 1 -> new Vec3(-2.26,.86,3.08);
            case 2 -> new Vec3(-1.18,1.83,3.38);
            case 3 -> new Vec3(2.08,1.96,4.66);
            case 4 -> new Vec3(4.06,2.46,4.31);
            case 5 -> new Vec3(-4.63,.27,4.86);
            case 6 -> new Vec3(.43,3.87,6.53);
            default -> new Vec3(-4.05,3.27,6.37);
        };
        boolean outer=n>=224;
        int bank=outer?(n-224)%4:0;
        int k=outer?(n-224)/4:n-8, row=0;
        int[] rows=outer?OUTER_ROWS:SKY_ROWS;
        while (k>=rows[row]) k-=rows[row++];
        int size=rows[row];
        int j=(k&1)==0 ? (size-1)/2-k/2 : (size+1)/2+k/2;
        double a=Math.PI*(j+.33+.55*(noise(n)-.5))/(size-.66);
        if (outer) {
            double radius=25.5+row*5.35+bank*.47+1.7*(noise(n+108)-.5);
            double y=radius*Math.sin(a);
            double z=bank==3 ? 9+.47*y : -21-10*bank+.32*y;
            // At low elevation a long diagonal from the rear can sweep across
            // the caster's neighbours. Lift the lower rim into the overhead arc.
            double lift=bank==3 ? 0 : 7.2*Math.exp(-.034*y);
            return new Vec3(1.1*radius*Math.cos(a),y+.96+lift,z+4*(noise(n+245)-.5));
        }
        double radius=3.55+2.03*row+1.26*(noise(n+108)-.5);
        double y=radius*Math.sin(a);
        double lift=.2*radius*Math.exp(-.11*y);
        return new Vec3(1.14*radius*Math.cos(a),y-.18+row*.12+lift,
                -2.75-1.08*row+.62*y+3.85*(noise(n+245)-.5));
    }

    public record Frame(Vec3 eye, Vec3 forward, Vec3 right, Vec3 up, int hand) {
        public static Frame of(Player player, float partial) {
            // getViewYRot can use the interpolated head. A rotation packet only guarantees body yaw.
            float yaw = net.minecraft.util.Mth.rotLerp(partial, player.yRotO, player.getYRot());
            float pitch = net.minecraft.util.Mth.lerp(partial, player.xRotO, player.getXRot());
            Vec3 front = Vec3.directionFromRotation(pitch, yaw).normalize();
            Vec3 side = Vec3.directionFromRotation(0, yaw + 90).normalize();
            return new Frame(player.getEyePosition(partial), front, side, side.cross(front).normalize(),
                    player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1);
        }

        public Vec3 position(double x, double y, double z) {
            return eye.add(right.scale(x * hand)).add(up.scale(y)).add(forward.scale(z));
        }

        public Vec3 gate(int slot) {
            if (slot>=SKY_FIRST) {
                Vec3 p=SKY[slot-SKY_FIRST];
                return position(p.x,p.y,p.z);
            }
            int sign = (slot & 1) == 0 ? 1 : -1;
            if (slot >= SIZE) {
                int pair = (slot - SIZE) / 2;
                return position(sign*(1.85+.55*pair+.27*noise(slot)),.59+.56*pair+.51*noise(43+slot),
                        .35-.36*pair+.63*(noise(52+slot)-.5));
            }
            if (slot<6) return switch (slot) {
                case 0 -> position(1.38,.18,1.48);
                case 1 -> position(-1.81,.72,2.36);
                case 2 -> position(.91,1.65,2.91);
                case 3 -> position(-.64,1.12,1.84);
                case 4 -> position(1.37,.68,-1.54);
                default -> position(-1.12,.24,-.95);
            };
            int i = slot - 6, row = 0;
            while (i >= ROWS[row]) i -= ROWS[row++];
            int size = ROWS[row];
            // Fill the arch from its crown to the edges, alternating both sides.
            int k = (i & 1) == 0 ? (size-1)/2 - i/2 : (size+1)/2 + i/2;
            double a = Math.PI * (k + .32 + .54*(noise(slot)-.5)) / (size - .47);
            double r = 2.82 + row*1.78 + 1.0*(noise(slot+98)-.5);
            return position(r*Math.cos(a), r*Math.sin(a) - .34 + .17*row,
                    -1.8 - 1.45*row + 2.44*(noise(slot+300)-.5) + 1.15*Math.abs(Math.cos(a)));
        }

        /** Clamp only the forward component so that even the overhead gates face the target. */
        public Vec3 origin(int slot,Vec3 aim) {
            Vec3 gate=gate(slot);
            double ahead=gate.subtract(eye).dot(forward)-eye.distanceTo(aim)*.48;
            return ahead>0 ? gate.subtract(forward.scale(ahead)) : gate;
        }

        public Shot skyShot(int slot,Vec3 aim) {
            Vec3 gate=origin(slot,aim);
            Vec3 axis=destination(slot,aim).subtract(gate).normalize();
            return new Shot(slot,gate,axis.lengthSqr()<.99?forward:axis,skyDelay(slot));
        }

        public Vec3 destination(int slot, Vec3 aim) {
            if (slot>=SKY_FIRST) {
                int n=slot-SKY_FIRST;
                if (n%9==0) return aim;
                double radius=Math.min(8.4,eye.distanceTo(aim)*.205)*Math.sqrt(noise(n+191));
                double angle=n*2.399963;
                return aim.add(right.scale(radius*Math.cos(angle))).add(up.scale(.61*radius*Math.sin(angle)));
            }
            if (slot == 0 || slot >= SIZE || slot % 7 == 0) return aim;
            double r = Math.min(5.4, eye.distanceTo(aim)*.115) * Math.sqrt((slot+.5)/SIZE);
            double a = slot * 2.399963;
            return aim.add(right.scale(r*Math.cos(a))).add(up.scale(r*Math.sin(a)*.76));
        }
    }

    public record Shot(int slot, Vec3 gate, Vec3 axis, int delay) {
        public boolean flank() { return slot >= SIZE && slot < SKY_FIRST; }
        public boolean sky() { return slot >= SKY_FIRST; }
        public double speed() { return 2.95 + noise(slot+74)*.63; }
        public double length() { return switch (slot%5) {
            case 1, 4 -> 2.65;
            case 2 -> 1.85;
            default -> 2.18;
        }; }
        public double ready() { return length()*((slot<4?.45:.56)+.19*noise(slot+33)); }
        public double distance(double flight) { return ready() + speed()*flight; }
        public double limit(Vec3 eye) {
            // Intersect the ray with the cast range measured from the player, including the last row.
            Vec3 delta = gate.subtract(eye);
            double b = delta.dot(axis);
            return Math.sqrt(Math.max(0,b*b + RANGE*RANGE - delta.lengthSqr())) - b;
        }
        /** Keep only the uninterrupted part between the tip and the near viewing sphere. */
        public double visibleLength(Vec3 relativeTip, double exposed) {
            double outside = relativeTip.lengthSqr() - .85*.85;
            if (outside <= 0) return 0;
            double along = relativeTip.dot(axis);
            double chord = along*along - outside;
            if (along <= 0 || chord <= 0) return exposed;
            return Math.min(exposed, along - Math.sqrt(chord));
        }
        public Vec3 point(double length) { return gate.add(axis.scale(length)); }
    }
}
