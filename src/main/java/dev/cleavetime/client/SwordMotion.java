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
    private static final Track GOLD_CUT = new Track(new double[][] {
            {0, 90, -0.0469, 0.9605, -2.16, -4.62, -5.6, 0.182, 1.895, 0.04, 0.0},
            {2, 83, -0.0335, 0.9515, -2.16, -2.64, -5.6, 0.249, 1.818, 0.04, -6.5},
            {4, 64.5, 0.0134, 0.938, 2.16, 3.3, -2.1, 0.377, 1.669, 0.055, -12},
            {5, 51, 0.0469, 0.929, 5.4, 5.28, 0, 0.47, 1.586, 0.065, -15.4},
            {6, 34, 0.0737, 0.92, 8.64, 6.6, 3.5, 0.569, 1.507, 0.075, -18},
            {7, 15.8, 0.0972, 0.9065, 11.34, 7.26, 7, 0.685, 1.438, 0.09, -18.1},
            {8, 0, 0.1139, 0.902, 12.96, 7.92, 8.4, 0.7826, 1.398, 0.1, -10},
            {9, -6, 0.124, 0.8952, 14.04, 8.58, 9.8, 0.8099, 1.368, 0.1, 0.0},
            {11, -3, 0.1206, 0.8975, 12.96, 7.92, 8.4, 0.8008, 1.378, 0.1, 2.4},
            {13, 0, 0.1039, 0.911, 11.88, 6.6, 7, 0.7644, 1.398, 0.1, 0.0},
            {19, 0, 0.1039, 0.911, 11.88, 6.6, 7, 0.7644, 1.398, 0.1, 0.0},
            {26, -20, 0.0268, 0.9425, 4.32, 1.98, 2.8, 0.4095, 1.158, 0.17, -3.1},
            {31, -34, 0, 0.956, 0.54, 0, 0, 0.2639, 1.018, 0.24, 0.0}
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
            {0, 90, -0.0639, 0.913, 2.41, -15.84, -20.3, 0.2093, 1.925, 0.035, 0.0},
            {2, 80, -0.0497, 0.9004, 3.39, -12.54, -21.7, 0.279, 1.836, 0.04, -8.9},
            {3, 69, -0.0142, 0.8968, 3.88, -7.26, -18.9, 0.37, 1.732, 0.055, -12.9},
            {4, 54.7, 0.0284, 0.8914, 5.84, -1.98, -11.2, 0.477, 1.594, 0.07, -15.75},
            {5, 37.2, 0.0923, 0.8806, 8.78, 6.6, -2.1, 0.596, 1.452, 0.085, -19.4},
            {6, 17, 0.142, 0.8734, 12.21, 13.2, 10.5, 0.731, 1.306, 0.09, -20},
            {7, 0, 0.1704, 0.868, 14.17, 15.84, 16.8, 0.8463, 1.208, 0.07, -12},
            {8, -8, 0.1846, 0.8626, 15.15, 17.16, 20.3, 0.8645, 1.168, 0.04, -2.5},
            {10, -11, 0.1882, 0.8644, 15.64, 16.5, 21, 0.8736, 1.158, 0.035, 0.0},
            {12, -4, 0.1704, 0.8698, 13.68, 14.52, 17.5, 0.8554, 1.188, 0.06, 4.0},
            {15, 0, 0.142, 0.8842, 11.23, 11.88, 12.6, 0.8281, 1.218, 0.07, 0.0},
            {22, 0, 0.142, 0.8842, 11.23, 11.88, 12.6, 0.8281, 1.218, 0.07, 0.0},
            {30, -14, 0.0745, 0.913, 6.33, 4.62, 5.6, 0.4277, 1.108, 0.15, -2.0},
            {38, -27, 0, 0.949, -0.04, -3.3, -4.2, 0.2366, 1.018, 0.23, 0.0}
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
