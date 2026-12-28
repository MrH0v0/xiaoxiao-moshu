package dev.cleavetime.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.AvengerFlame.*;
import static dev.cleavetime.client.AvengerMotion.*;
import static dev.cleavetime.client.AvengerSculpt.*;

/** A contact print on loaded block tops. Capture the small patch once per confirmed hit.
 * No level or entity is retained. Empty space, water and open shapes receive no decal. */
final class AvengerSurface {
    record Top(int x,int z,double y,int color) {}
    interface Probe { Top below(int x,int z,double height); }
    private final List<Top> tiles=new ArrayList<>();

    static Probe in(Level level) {
        return (x,z,y)->{
            for(int h=(int)Math.floor(y);h>=y-3.25;h--) {
                var at=new BlockPos(x,h,z);
                if(!level.hasChunkAt(at))return null;
                var state=level.getBlockState(at);
                if(!state.getFluidState().isEmpty())return null;
                var shape=state.getCollisionShape(level,at);
                if(shape.isEmpty())continue;
                // A slab, snow layer or carpet can receive the light. Don't bridge gaps on stairs or fences.
                var boxes=shape.toAabbs();
                if(boxes.size()!=1)return null;
                var b=boxes.getFirst();
                double top=h+b.maxY;
                if(b.minX>0 || b.minZ>0 || b.maxX<1 || b.maxZ<1 || top>y+.05 || top<y-2.36)return null;
                int color=state.getMapColor(level,at).col;
                return new Top(x,z,top,color==0?0x685f5c:color);
            }
            return null;
        };
    }

    AvengerSurface(Probe probe,Vec3 p,boolean sparse) {
        int x=(int)Math.floor(p.x),z=(int)Math.floor(p.z);
        Top center=probe.below(x,z,p.y);
        if(center==null)return;
        tiles.add(center);
        int r=sparse?1:2;
        for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++) {
            if(dx==0 && dz==0)continue;
            Top tile=probe.below(x+dx,z+dz,p.y);
            if(tile!=null && Math.abs(tile.y-center.y)<=.6)tiles.add(tile);
        }
    }

    private static int brightness(Vec3 v,Vec3 p,Vec3 d,double front,double hot,boolean thin) {
        double dx=v.x-p.x,dz=v.z-p.z;
        double r=Math.sqrt(dx*dx+dz*dz);
        double drive=(dx*d.x+dz*d.z)/(r+.08);
        double travel=front*(.62+.49*drive*drive)-r;
        return a(hot*(214*(1-ramp(r,.06,2.13))+
                131*(.34+.66*drive*drive)*(1-ramp(Math.abs(travel),.02,.75)))*
                (1-ramp(r,thin?.93:1.79,thin?1.53:2.34)));
    }

    // Four corner tents plus a centre fan interpolate the glow across each tile.
    // Shared edges have the same endpoint values, including on sloped pressure fronts.
    private static void reflected(Ink glow,Top tile,Vec3 p,Vec3 d,double front,double hot,boolean thin) {
        if(hot<.02)return;
        Vec3 origin=new Vec3(tile.x,tile.y+.017,tile.z);
        Vec3 center=origin.add(.5,0,.5);
        Vec3[] corner={origin,origin.add(X),origin.add(1,0,1),origin.add(Z)};
        int mid=brightness(center,p,d,front,hot,thin);
        for(int i=0;i<4;i++) {
            Vec3 v=corner[i],next=corner[(i+1)%4];
            int light=brightness(v,p,d,front,hot,thin);
            if(light>1)glow.face(v,v,next,corner[(i+3)%4],0x0ee3c4,light,0);
            if(mid>1)glow.face(center,center,v,next,0x0ee3c4,mid,0);
        }
    }

    void firelight(AvengerFire f,Vec3 p,Vec3 d,double spread,double power,boolean sparse) {
        if(power<.02)return;
        for(Top tile:tiles)reflected(f.glow,tile,p,d,spread,power,sparse);
    }

    // In the first beat, light pools under the blow. It leaves in opposed fans along
    // the line of travel. The black deposit outlives the reflected hot leading lip.
    void draw(AvengerFire f,Vec3 p,Vec3 along,double age,double amplitude,boolean sparse) {
        if(tiles.isEmpty() || amplitude<.02 || age<0 || age>10)return;
        Vec3 d=new Vec3(along.x,0,along.z).normalize();
        if(d.lengthSqr()<.1)d=Z;
        double front=.38+1.84*ramp(age,-.4,3.1);
        double hot=(1-ramp(age,.84,5.3))*amplitude;
        double ash=amplitude*(1-ramp(age,5,10));
        for(Top tile:tiles) {
            reflected(f.glow,tile,p,d,front,hot,sparse);
            Vec3 center=new Vec3(tile.x+.5,tile.y+.013,tile.z+.5);
            double dx=center.x-p.x,dz=center.z-p.z;
            double r=Math.sqrt(dx*dx+dz*dz);
            if(r>1.92)continue;
            Vec3 at=center.add(-.61*dx,0,-.61*dz);
            // Confine each smoky scuff to the supporting top face.
            Vec3 u=X.scale(Math.max(0,.5-.61*Math.abs(dx))),v=Z.scale(Math.max(0,.5-.61*Math.abs(dz)));
            if(u.lengthSqr()<.001 || v.lengthSqr()<.001)continue;
            int dark=a(193*ash*(1-ramp(r,.25,1.49)));
            Vec3[] rim={at.add(u),at.add(v),at.subtract(u),at.subtract(v)};
            for(int i=0;i<4;i++)f.out.face(at,at,rim[i],rim[(i+1)%4],0x070c17,dark,0);
        }
        if(age>7.5)return;
        Vec3 side=d.cross(Y);
        for(int i=0;i<(sparse?5:15);i++) {
            double k=seed(i+2),sgn=(i&1)==0?1:-1;
            double t=age-.27-.79*k;
            if(t<0)continue;
            double u=Math.clamp(t/(3.43+2.21*k),0,1);
            Vec3 drift=d.scale(sgn*(.59+1.25*k)).add(side.scale((seed(17*i)-.5)*1.74));
            Vec3 at=p.add(drift.scale(.29+.87*u*(2-u)));
            for(Top tile:tiles)if(at.x>=tile.x && at.x<tile.x+1 && at.z>=tile.z && at.z<tile.z+1) {
                at=new Vec3(at.x,tile.y+.027+u*(1-u)*(.92+2.19*k),at.z);
                Vec3 roll=side.scale(.043+.065*k).add(0,.084*Math.sin(i+u*9)*(1-u),0);
                Vec3 edge=drift.scale(.041);
                shard(f.out,at,roll,edge,i%3==0?0x151a28:tint(tile.color,1.14),a(241*ash*(1-ramp(age,4.7,7.5))));
                if(i%3==1)f.glint(at,drift.scale(.16),.026,hot);
                break;
            }
        }
    }
}
