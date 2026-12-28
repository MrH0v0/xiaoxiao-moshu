package dev.cleavetime.gaebolg;

/** Timeline shared by the hand, body, incoming mark and reverse trail. Only the result starts the clock. */
public record GaeBolgMotion(double pull, double drive, double scale, double trace, double shine) {
    private static double rise(double value) {
        double x=Math.clamp(value,0,1);
        return x*x*(3-2*x);
    }

    public static GaeBolgMotion draw(double ticks) {
        return new GaeBolgMotion(rise(ticks/11),0,rise((ticks+1)/5),0,.25+.55*rise(ticks/12));
    }

    public static GaeBolgMotion resolve(double ms,boolean hit) {
        if (!hit) {
            double retract=1-rise(ms/225);
            return new GaeBolgMotion(retract,-.18*rise(ms/110)*retract,retract,0,0);
        }
        double drive=rise((ms-247)/85)*(1-rise((ms-352)/170));
        return new GaeBolgMotion(1-drive,drive,1-rise((ms-340)/190),
                rise((ms-100)/147),1-rise((ms-230)/220));
    }
}
