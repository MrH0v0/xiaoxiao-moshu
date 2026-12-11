package dev.cleavetime.ward;

import net.minecraft.world.phys.Vec3;

/** Seven finite, shallow paraboloids. Index zero rests nearest the palm. Units are blocks. */
public final class WardGeometry {
    public static final int LAYERS = 7, FULL = (1 << LAYERS) - 1;
    public static final int FULLY_OPEN = 46;
    public static final double FULL_RADIUS = 4.40;
    private static final double AXIS_LIFT=.27;
    // The painted corona samples at 93% UV scale. Its luminous lip extends beyond the pigment.
    private static final double HALO_UV_SCALE=.93;
    // Visible edge of rho_aias_corolla.png, counterclockwise from +X at equal angles.
    // Samples follow the continuous painted lip, excluding isolated wisps outside it.
    private static final float[] COROLLA_EDGE = {
            .913f, .947f, .876f, .820f, .963f, .989f, 1.010f, .993f, 1.005f, .947f, .960f, .960f,
            .945f, .920f, .882f, .663f, .872f, .985f, .993f, 1.014f, .963f, .889f, .954f, .994f,
            .967f, .960f, .954f, .916f, .749f, .909f, .968f, .963f, .954f, .970f, 1.035f, .999f,
            .950f, .981f, .969f, .964f, .947f, .867f, .940f, .983f, .990f, .949f, .991f, .968f,
            .987f, 1.015f, .995f, .912f, .793f, .926f, 1.023f, 1.011f, 1.016f, .984f, .974f, 1.007f,
            .954f, .878f, .849f, .938f, .930f, .966f, .990f, .958f, .894f, .956f, .935f, .955f,
            .928f, .906f, .788f, .924f, .951f, .985f, .963f, .974f, .994f, .959f, .995f, .972f
    };
    public static final double BOUNDING_RADIUS=boundingRadius();
    private WardGeometry() {}

    private static double boundingRadius(){
        float max=0;
        for(float edge:COROLLA_EDGE) max=Math.max(max,edge);
        return Math.hypot(AXIS_LIFT+FULL_RADIUS*max/HALO_UV_SCALE,depth(LAYERS-1)+bow(LAYERS-1));
    }
    // Keep the rim clear of the hand. The crown advances farther than the rim on each successive sheet.
    public static double depth(double layer) { return 1.19 + .25*layer; }
    public static double bow(double layer) { return 1.25 + .095*layer; }
    public static double edgeAt(double angle) {
        double sample=angle*(COROLLA_EDGE.length/(2*Math.PI));
        int low=(int)Math.floor(sample), n=COROLLA_EDGE.length, i=Math.floorMod(low,n);
        double fraction=sample-low;
        double left=(COROLLA_EDGE[(i+n-1)%n]+4*COROLLA_EDGE[i]+COROLLA_EDGE[(i+1)%n])/6;
        double right=(COROLLA_EDGE[i]+4*COROLLA_EDGE[(i+1)%n]+COROLLA_EDGE[(i+2)%n])/6;
        return (left+(right-left)*fraction)/HALO_UV_SCALE;
    }
    public static float gridEdge(float x,float y) { return (float)edgeAt(Math.atan2(y,x)); }
    public static double ease(double age, double begin, double end) {
        double t = Math.clamp((age-begin)/(end-begin),0,1);
        return t * t * (3 - 2 * t);
    }
    public static double petal(double age, int layer) {
        double delay=.48*Math.sin(layer*1.79);
        return ease(age,11+delay,28+delay);
    }
    public static double openRadius(double age) { return FULL_RADIUS*petal(age,0); }
    /** Outward travel of a sheet. Its lateral extent is inherited from the corolla. */
    public static double spread(double age, int layer) {
        if (layer==0) return petal(age,0);
        double start=22+2.45*(layer-1);
        return ease(age,start,start+11.5);
    }
    /** Each new sheet peels from the one in front of the palm. Adjacent gaps open without crossing. */
    public static double layerPosition(int layer,double age) {
        double position=0;
        for(int gap=1;gap<=layer;gap++) position+=spread(age,gap);
        return position;
    }
    public static Vec3 axisOrigin(Vec3 anchor,Vec3 normal) {
        return anchor.add(across(normal).cross(normal).scale(AXIS_LIFT));
    }
    /** Map a physical impact into the uncurled material coordinates used for dents and fractures. */
    public static Vec3 materialUV(double x,double y,double radius) {
        double u=x/radius, v=y/radius, r2=u*u+v*v;
        double angle=(1-radius/FULL_RADIUS)*(1.60*ease(Math.sqrt(r2),.035,1.02)+.24*r2);
        double c=Math.cos(angle),s=Math.sin(angle);
        return new Vec3(u*c-v*s,u*s+v*c,0);
    }
    public static int standing(int mask,double age) {
        int count=0;
        for(int layer=0;layer<LAYERS;layer++)
            if((mask & (1<<layer))!=0 && spread(age,layer)>=.02) count++;
        return count;
    }
    public static Vec3 across(Vec3 normal) {
        Vec3 right = normal.cross(new Vec3(0, 1, 0));
        return right.lengthSqr() < 1e-7 ? new Vec3(1, 0, 0) : right.normalize();
    }

    /** Parameter on the actual flight segment, or infinity if it misses or enters from behind. */
    public static double crossing(Vec3 axis, Vec3 normal, int layer, double age, double radius, Vec3 start, Vec3 step) {
        double dz = step.dot(normal);
        if (dz >= -1e-7 || spread(age,layer) < .02 || radius<=0) return Double.POSITIVE_INFINITY;
        Vec3 local = start.subtract(axis);
        double position=layerPosition(layer,age), z=local.dot(normal), bow=bow(position)*radius/FULL_RADIUS;
        Vec3 radial = local.subtract(normal.scale(z)), drift = step.subtract(normal.scale(dz));
        double k = bow / (radius * radius);
        double a = k * drift.lengthSqr(), b = dz + 2 * k * radial.dot(drift);
        double c = z - depth(position) - bow + k * radial.lengthSqr();
        double disc = b * b - 4 * a * c;
        if (disc <= 0) return Double.POSITIVE_INFINITY;
        double t = a < 1e-10 ? -c / b : (-b - Math.sqrt(disc)) / (2 * a);
        if (t < 0 || t > 1) return Double.POSITIVE_INFINITY;
        Vec3 p = radial.add(drift.scale(t)), right = across(normal);
        var uv=materialUV(p.dot(right),p.dot(right.cross(normal)),radius);
        double edge = radius*edgeAt(Math.atan2(uv.y,uv.x));
        if (p.lengthSqr() > edge * edge) return Double.POSITIVE_INFINITY;
        return t;
    }
}
