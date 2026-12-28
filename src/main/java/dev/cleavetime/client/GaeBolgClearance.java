package dev.cleavetime.client;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static dev.cleavetime.client.GaeBolgSteel.BUTT;
import static dev.cleavetime.client.GaeBolgSteel.TIP;

/** In the overhand turn the butt can meet the back of a helmet, notably while
 * looking up. Keep the grip fixed. Test the entire rod, once in each part's frame. */
final class GaeBolgClearance {
    private GaeBolgClearance() {}

    private static final class Shell {
        final double x,y,z;
        final Vec3 side,up,front;
        final double width,height,depth;

        Shell(ModelPart part,boolean head,Vec3 grip,double margin) {
            var q=new Quaternionf().rotationZYX(part.zRot,part.yRot,part.xRot);
            side=new Vec3(q.transform(new Vector3f(1,0,0)));
            up=new Vec3(q.transform(new Vector3f(0,1,0)));
            front=new Vec3(q.transform(new Vector3f(0,0,1)));
            var delta=grip.scale(16).subtract(part.x,part.y,part.z);
            x=delta.dot(side);
            y=delta.dot(up)+(head?4:-6);
            z=delta.dot(front);
            width=4+margin;
            height=(head?4:6)+margin;
            depth=(head?4:2)+margin;
        }

        boolean clear(Vec3 ray,double a,double b) {
            double dx=side.dot(ray),dy=up.dot(ray),dz=front.dot(ray);
            if(Math.abs(dx)<1e-7) { if(Math.abs(x)>width)return true; }
            else {
                double t=-x/dx,h=width/Math.abs(dx);
                a=Math.max(a,t-h);b=Math.min(b,t+h);
            }
            if(a>b)return true;
            if(Math.abs(dy)<1e-7) { if(Math.abs(y)>height)return true; }
            else {
                double t=-y/dy,h=height/Math.abs(dy);
                a=Math.max(a,t-h);b=Math.min(b,t+h);
            }
            if(a>b)return true;
            if(Math.abs(dz)<1e-7)return Math.abs(z)>depth;
            double t=-z/dz,h=depth/Math.abs(dz);
            return Math.max(a,t-h)>Math.min(b,t+h);
        }
    }

    static Vec3 steer(PlayerModel<?> model,Vec3 wrist,Vec3 ray,double size,double floor,int hand) {
        if(size<.001)return ray;
        double a=BUTT*size*16,b=TIP*size*16;
        // One model pixel for the armour, plus the maximum radius of the chased haft.
        double margin=1.045+.061*size*16;
        var head=new Shell(model.head,true,wrist,margin);
        var coat=new Shell(model.body,false,wrist,margin);
        if(head.clear(ray,a,b) && coat.clear(ray,a,b))return ray;

        // On a grazing pass slide the weapon out along the tangent to the
        // shoulder. This choice stays on the same side when the actor turns.
        var radial=wrist.scale(16).subtract(model.head.x,model.head.y,model.head.z);
        var turn=new Vec3(-hand*radial.z,0,hand*radial.x).normalize();
        if(head.clear(turn,a,b) && coat.clear(turn,a,b)) {
            double lo=0,hi=1;
            Vec3 best=turn;
            for(int k=0;k<10;k++) {
                double fraction=(lo+hi)*.5;
                var candidate=ray.lerp(turn,fraction).normalize();
                if(candidate.y>=floor/BUTT && candidate.y<=floor/TIP &&
                        head.clear(candidate,a,b) && coat.clear(candidate,a,b)) {
                    hi=fraction;best=candidate;
                }else lo=fraction;
            }
            return best;
        }
        return ray;
    }
}
