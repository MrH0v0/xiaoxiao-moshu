package dev.cleavetime.ward;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/** A handful of loose chips lift from the visible floor; no world blocks are moved. */
public record WardChip(double side,double forward,double height,double size,double phase) {
    public static final List<WardChip> PIECES=List.of(
            new WardChip(-1.8,-.45,1.44,.22,.4), new WardChip(1.7,-.16,1.97,.25,1.1),
            new WardChip(-1.27,-.18,1.94,.09,2.8), new WardChip(2.12,-.65,1.38,.10,4.5),
            new WardChip(-2.14,-.88,2.33,.12,3.1), new WardChip(1.36,-.90,.89,.08,1.8));
    public Vec3 site(Vec3 origin,Vec3 direction) {
        Vec3 flat=new Vec3(direction.x,0,direction.z).normalize();
        if(flat.lengthSqr()<.01) flat=new Vec3(0,0,-1);
        return origin.add(WardGeometry.across(flat).scale(side)).add(flat.scale(forward));
    }
    public double lift(double age,double fade) {
        double rise=WardGeometry.ease(age,12+phase,34+phase);
        return rise*fade*(height+.10*Math.sin(age*.098+phase));
    }
    public double yaw(double age) { return phase+age*.021; }
    public double tilt(double age) { return .40*Math.sin(age*.079+phase); }
}
