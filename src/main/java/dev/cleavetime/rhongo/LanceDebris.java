package dev.cleavetime.rhongo;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The seam where the wave touches the real floor. Only sample loaded columns.
 * The emitter is isolated so the server tests can exercise the exact same steps
 * and stairs as the client without initializing the particle engine. */
public final class LanceDebris {
    private LanceDebris() {}

    @FunctionalInterface public interface Sink {
        void emit(BlockState state, double x, double y, double z, double dx, double dy, double dz, boolean dust);
    }

    public static int spray(Level level,Vec3 eye,Vec3 p,double t,double width,double power,boolean inward,
                            Vec3 back,int limit,Sink sink) {
        if(limit<=0 || t<0 || p.distanceToSqr(eye)>(width+32)*(width+32)) return 0;
        double draw=Math.min(1,t/12);
        double pull=-.17-.12*draw*draw*(3-2*draw);
        int n=Math.min(limit,back!=null?6:inward?5:width>3?21:10);
        int count=0;
        for (int i=0;i<n;i++) {
            double k=(.754877666*i+.618034*t)%1;
            double a=i*2.4+.589*t;
            double ux=Math.cos(a),uz=Math.sin(a);
            double r=width*(inward?.44+.52*k:(.53+.47*k)*(1-Math.pow(1-Math.min(1,(t+.85)/9),2)));
            double x=p.x+r*ux,z=p.z+r*uz;
            if(eye.distanceToSqr(x,p.y,z)>32*32) continue;
            // Only the local support under this column can break a chip loose.
            // Don't ask for a chunk or use the surface above a cave.
            BlockPos pos=BlockPos.containing(x,p.y+.48,z);
            if(!level.hasChunkAt(pos)) continue;
            for(int dy=0;dy<3;dy++,pos=pos.below()) {
                var material=level.getBlockState(pos);
                if(!material.getFluidState().isEmpty()) break;
                if(material.isAir()) continue;
                var shape=material.getCollisionShape(level,pos);
                if(shape.isEmpty()) continue;
                // For the Y axis the two local coordinates of VoxelShape.max are Z, X.
                double y=pos.getY()+shape.max(Direction.Axis.Y,z-pos.getZ(),x-pos.getX());
                if(!Double.isFinite(y)) continue;
                if(y-p.y>.51 || p.y-y>1.18 || !level.getBlockState(BlockPos.containing(x,y+.035,z)).getFluidState().isEmpty()) break;
                double out=inward?pull:(.24+.46*k)*power;
                double cross=inward?.23:.05*Math.cos(i*1.1);
                double raise=(.11+(.31+.13*power)*(1-k))*power;
                double dx=out*ux+cross*uz,dz=out*uz-cross*ux;
                if(back!=null) {
                    dx=dx*.38+back.x*power;
                    dz=dz*.38+back.z*power;
                }
                sink.emit(material,x,y+.083,z,dx,raise,dz,false);
                count++;
                if(!inward && i%4==0 && count<limit) {
                    sink.emit(material,x,y+.099,z,dx*.61,raise*.34,dz*.61,true);
                    count++;
                }
                break;
            }
            if (count>=limit) break;
        }
        return count;
    }
}
