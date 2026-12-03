package dev.cleavetime.client;

import dev.cleavetime.sword.SwordForm;

/** Actor-space animation in blocks and degrees. C is held time. R starts on a committed release. */
final class SwordMotion {
    record Frame(double angle, double hipZ, double hipY, double chestPitch, double hipYaw,
                 double chestYaw, double gripZ, double gripY, double gripX) {}

    // Columns from the approved keyframes: time, angle, hips Z/Y, chest pitch, hip/chest yaw,
    // grip Z/Y/X, and the signed blade angular velocity. Positive Z is towards the target.
    private static final Track GOLD_LIFT = new Track(new double[][] {
            {0, -34, 0, 0.956, 0.54, 0, 0, 0.2639, 1.018, 0.24, 0.0},
            {8, -6, -0.0134, 0.947, 0.54, -1.98, -2.1, 0.3367, 1.178, 0.23, 4.7209302},
            {16, 52, -0.0301, 0.956, -0.54, -3.3, -3.5, 0.3094, 1.548, 0.14, 5.7395833},
            {24, 90, -0.0402, 0.965, -1.62, -3.96, -4.9, 0.2002, 1.86, 0.055, 0.0},
            {32, 90, -0.0469, 0.965, -2.16, -4.62, -5.6, 0.1911, 1.88, 0.045, 0.0},
            {40, 90, -0.0469, 0.9605, -2.16, -4.62, -5.6, 0.182, 1.895, 0.04, 0.0}
    });
    // A cut keeps the trunk upright. Shift and turn are relative to the held pose.
    // The hands drive forward while the blade is still behind the crown.
    private static double[] cut(double t, double angle, double velocity, double shift, double turn,
                                double z, double y, double x) {
        return new double[]{t,angle,shift,.95,0,0,turn,z,y,x,velocity};
    }
    private static final Track GOLD_CUT = new Track(new double[][] {
            cut(0,     90,   0,      0,   0, .182, 1.895, .040),
            cut(2.7,  110,   4,  -.064,  11, .148, 1.933, .060),
            cut(4,    113,   0,  -.052,  12, .193, 1.939, .053),
            cut(5.4,   97, -22,   .006,   3, .331, 1.869, .047),
            cut(6.4,   69, -35,   .060,  -5, .515, 1.717, .039),
            cut(7.45,  24, -46,   .095, -11, .635, 1.436, .034),
            cut(8,      0, -37,   .107, -13, .649, 1.235, .031),
            cut(8.95, -18,   0,   .123, -14, .622, 1.081, .030),
            cut(11.5,-17.5, .45,  .120, -13, .617, 1.085, .029),
            cut(17,    -9,   0,   .092, -10, .580, 1.149, .036),
            cut(19,    -9,   0,   .086,  -9, .561, 1.153, .046),
            cut(26,   -21,  -3,   .022,  -2, .409, 1.136, .170),
            cut(31,   -34,   0,      0,   0, .2639,1.018, .240)
    });
    private static final Track BLACK_LIFT = new Track(new double[][] {
            {0, -27, 0, 0.949, -0.04, -3.3, -4.2, 0.2366, 1.018, 0.23, 0.0},
            {12, -8, -0.0177, 0.9346, 0.45, -6.6, -8.4, 0.2548, 1.108, 0.25, 2.3774491},
            {23, 43, -0.0391, 0.931, 0.94, -11.22, -14.7, 0.3003, 1.568, 0.16, 3.7090909},
            {34, 77, -0.0532, 0.9256, 1.43, -13.2, -16.8, 0.2457, 1.8, 0.1, 1.6156169},
            {46, 90, -0.0639, 0.9166, 1.92, -15.18, -19.6, 0.2093, 1.91, 0.045, 0.0},
            {60, 90, -0.0639, 0.913, 2.41, -15.84, -20.3, 0.2093, 1.925, 0.035, 0.0}
    });
    private static final Track BLACK_CUT = new Track(new double[][] {
            cut(0,     90,   0,      0,   0, .2093,1.925, .035),
            cut(2.5,  118,   5,  -.084,  14, .128, 1.956, .070),
            cut(3.6,  121,   0,  -.071,  15, .165, 1.950, .063),
            cut(4.6,  106, -29,  -.008,   5, .305, 1.898, .050),
            cut(5.6,   70, -45,   .080,  -7, .535, 1.684, .032),
            cut(6.55,  23, -54,   .126, -14, .669, 1.381, .022),
            cut(7,      0, -46,   .143, -16, .684, 1.205, .020),
            cut(8,    -24,   0,   .159, -17, .640, 1.037, .018),
            cut(11, -23.5, .35,   .151, -16, .636, 1.045, .019),
            cut(18,   -12,   0,   .115, -12, .588, 1.113, .037),
            cut(22,   -12,   0,   .100, -10, .574, 1.124, .054),
            cut(30,   -20,  -1,   .042,  -3, .427, 1.108, .150),
            cut(38,   -27,   0,      0,   0, .2366,1.018, .230)
    });

    // Grip is the lead-in to the lift, measured back from the first charge tick.
    // Continue the lift curve backwards through the blend. At contact both its
    // position and velocity match the charge, regardless of projection length.
    record Grip(int duration, double contactKey, double raisedKey, double arcHeight) {
        double progress(double held) { return Math.clamp(1+held/duration,0,1); }
        double travel(double held) { return ease(progress(held)); }
        double support(double held) { return ease(progress(held)/.92); }
        double arc(double held) {
            double p=progress(held), bow=4*p*(1-p);
            return arcHeight*bow*bow;
        }
        double liftKey(double held) {
            if(held>=raisedKey)return held;
            return contactKey+(raisedKey-contactKey)*Math.max(-duration,held)/raisedKey;
        }
        private static double ease(double p) { return p>=1?1:p*p*(3-2*p); }
    }
    private static final Grip GOLD_GRIP = new Grip(SwordForm.EXCALIBUR.gripTicks(),15,24,.12);
    private static final Grip BLACK_GRIP = new Grip(SwordForm.MORGAN.gripTicks(),21,46,.15);
    static Grip grip(SwordForm form) { return form==SwordForm.EXCALIBUR?GOLD_GRIP:BLACK_GRIP; }

    // State packets arrive between frames. Use them to authorize transitions, never
    // as the per-frame position. The level renderer's tick + fraction pauses with play.
    static final class Clock {
        private int previous;
        private double frame, position;
        private boolean running, projected;
        boolean fromProjection() { return projected; }
        void stop() { running=false; }
        double at(double now, int report, int gripTicks, boolean solid) {
            if(!running || report<previous) {
                frame=now;
                position=report;
                projected=!solid;
                running=true;
            }
            previous=report;
            position+=Math.max(0,now-frame);
            frame=Math.max(frame,now);
            if(!solid) position=Math.min(position,-gripTicks);
            else position=Math.max(position,-gripTicks);
            // The hand can reach the contact pose, but effects require server confirmation.
            if(report<0) position=Math.min(position,-.000001);
            return position;
        }
    }

    private SwordMotion() {}

    static Frame sample(SwordForm form, double held, double released) {
        boolean gold = form == SwordForm.EXCALIBUR;
        Track track = released >= 0 ? (gold ? GOLD_CUT : BLACK_CUT) : (gold ? GOLD_LIFT : BLACK_LIFT);
        return track.at(released >= 0 ? released : held);
    }

    private static final class Track {
        private final double[][] rows;
        private final double[][] tangent;
        Track(double[][] rows) {
            this.rows = rows;
            tangent = new double[rows.length][10];
            int end = rows.length - 1;
            for (int i = 0; i <= end; i++) {
                tangent[i][1] = rows[i][10];
                for (int column = 2; column <= 9; column++) {
                    // Constant ghost keys one tick before and after the sequence give zero end slopes.
                    if (i != 0 && i != end) {
                        double a = slope(i - 1, i, column), b = slope(i, i + 1, column);
                        if (a * b <= 0) continue;
                        double h = span(i - 1, i), k = span(i, i + 1);
                        tangent[i][column] = 3 * (h + k) / ((2 * k + h) / a + (k + 2 * h) / b);
                    }
                }
            }
        }
        double span(int i, int j) { return rows[j][0] - rows[i][0]; }
        double slope(int i, int j, int column) { return (rows[j][column] - rows[i][column]) / span(i, j); }
        Frame at(double time) {
            int i = 0;
            while (i + 2 < rows.length && time > rows[i + 1][0]) i++;
            double h = span(i, i + 1);
            double u = Math.clamp((time - rows[i][0]) / h, 0, 1), v = 1 - u;
            double[] p = new double[10];
            for (int c = 1; c <= 9; c++) {
                p[c] = (1 + 2 * u) * v * v * rows[i][c] + u * v * v * h * tangent[i][c]
                        + u * u * (3 - 2 * u) * rows[i + 1][c] - u * u * v * h * tangent[i + 1][c];
            }
            return new Frame(p[1],p[2],p[3],p[4],p[5],p[6],p[7],p[8],p[9]);
        }
    }
}
