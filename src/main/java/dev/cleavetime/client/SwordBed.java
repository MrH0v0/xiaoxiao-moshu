package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.sword.SwordBeam;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * When the roof of a section vanishes, its old mesh can retire several frames
 * before the one below it uploads. Draw just inside the confirmed solid floor
 * during the handoff. The regular mesh wins the depth test as soon as it exists.
 */
final class SwordBed {
    private record Tile(int x,int y,int z,int w,int h,BlockState stone) {}
    // Face of an uninterrupted run of solid blocks on the high side of a step.
    private record Wall(int x,int z,int top,int bottom,int dx,int dz,BlockState stone) {}
    private record Banks(int expires,List<Wall> walls) {}
    private final HashMap<ChunkPos,Banks> banks=new HashMap<>();
    private record Patch(int expires,net.minecraft.world.phys.AABB bounds,List<Tile> tiles) {}
    private final HashMap<ChunkPos,Patch> patches=new HashMap<>();
    private final Vector3f vertexPos=new Vector3f();
    // A horizontal cut may expose a section while its previous (underground)
    // skylight array is still installed. Hold only newly opened sky-facing
    // stone in front of that stale mesh until light and rebuilds catch up.
    private final HashMap<ChunkPos,Integer> settling=new HashMap<>();
    private boolean daylit;

    private int visibilityCheck=-1;
    private boolean deep;
    void invalidate(ChunkPos key) {
        patches.remove(key);
        settling.remove(key);
        banks.remove(key);
        // A neighbouring strip may be using this chunk as its high wall.
        if(!banks.isEmpty())for(int i=0;i<4;i++){
            var side=Direction.from2DDataValue(i);
            Banks other=banks.get(new ChunkPos(key.x+side.getStepX(),key.z+side.getStepZ()));
            if(other!=null)other.walls.removeIf(w->(w.x>>4)==key.x && (w.z>>4)==key.z);
        }
    }

    // A block notification can also be a grass tick or a buried edit.
    // Punch out just that cell of a merged top/edge. Dropping the whole
    // chunk exposes the sky until its new native mesh reaches the GPU.
    void edited(ChunkPos key,BlockPos p) {
        int x=p.getX(),y=p.getY(),z=p.getZ();
        Patch patch=patches.get(key);
        if (patch!=null) {
            var tiles=patch.tiles;
            for (int i=0;i<tiles.size();i++) {
                Tile t=tiles.get(i);
                if (y!=t.y || x<t.x || x>=t.x+t.w || z<t.z || z>=t.z+t.h) continue;
                tiles.remove(i);
                if (x>t.x) tiles.add(new Tile(t.x,y,t.z,x-t.x,t.h,t.stone));
                if (x+1<t.x+t.w) tiles.add(new Tile(x+1,y,t.z,t.x+t.w-x-1,t.h,t.stone));
                if (z>t.z) tiles.add(new Tile(x,y,t.z,1,z-t.z,t.stone));
                if (z+1<t.z+t.h) tiles.add(new Tile(x,y,z+1,1,t.z+t.h-z-1,t.stone));
                break;
            }
        }
        // Each visible face is owned by the lower tile it borders.
        for (int d=0;d<4;d++) {
            var side=Direction.from2DDataValue(d);
            int dx=side.getStepX(),dz=side.getStepZ();
            Banks b=banks.get(new ChunkPos((x-dx)>>4,(z-dz)>>4));
            if (b==null) continue;
            var walls=b.walls;
            for (int i=walls.size()-1;i>=0;i--) {
                var w=walls.get(i);
                if (w.dx!=dx || w.dz!=dz || w.x!=x || w.z!=z || y<w.bottom || y>w.top) continue;
                walls.remove(i);
                if (w.top>y) walls.add(new Wall(x,z,w.top,y+1,dx,dz,w.stone));
                if (w.bottom<y) walls.add(new Wall(x,z,y-1,w.bottom,dx,dz,w.stone));
            }
        }
    }

    void accept(LevelChunk chunk,SwordBeam beam,int tick,double travelTicks) {
        var key=chunk.getPos();
        Vec3 p=beam.landfall();
        Vec3 origin=beam.origin(), ray=beam.end().subtract(origin);
        double horizontal=ray.horizontalDistance();
        boolean cutting=horizontal>1 && travelTicks<=ray.length()/beam.form().blocksPerTick+2;
        double width=beam.form().pathWidth(beam.held());
        if(cutting){
            double x=key.getMiddleBlockX()-origin.x,z=key.getMiddleBlockZ()-origin.z;
            double along=(x*ray.x+z*ray.z)/horizontal;
            cutting=along>=-12 && along<horizontal+12 && Math.abs(x*ray.z-z*ray.x)<(width+12)*horizontal;
        }
        if(p==null && !cutting)return;
        double r=p==null?0:beam.blastRadius();
        if(p==null)p=beam.end();
        if(!cutting && (Math.abs(key.getMiddleBlockX()-p.x)>r+8 || Math.abs(key.getMiddleBlockZ()-p.z)>r+8))return;
        int x0=key.getMinBlockX(), z0=key.getMinBlockZ();
        double depth=beam.form().blastDepth*beam.heightScale();
        int[] y=new int[256];
        BlockState[] surface=new BlockState[256];
        var pos=new BlockPos.MutableBlockPos();
        List<Wall> walls=cutting?new ArrayList<>():List.of();
        double lower=p.y-depth-4,upper=p.y;
        for(int i=0;i<256;i++){
            int x=x0+(i&15),z=z0+(i>>4);
            double a=x+.5-p.x,b=z+.5-p.z;
            double along=cutting?((x+.5-origin.x)*ray.x+(z+.5-origin.z)*ray.z)/(horizontal*horizontal):-1;
            boolean channel=along>=0 && along<=1 && Math.abs((x+.5-origin.x)*ray.z-(z+.5-origin.z)*ray.x)<width*horizontal;
            if(!channel && a*a+b*b>=r*r)continue;
            double datum=channel?origin.y+along*ray.y:p.y;
            int top=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x,z);
            if(top>=datum-1 || top<datum-depth-3 || top<chunk.getMinBuildHeight())continue;
            var stone=chunk.getBlockState(pos.set(x,top,z));
            if(stone.hasBlockEntity() || !stone.isSolidRender(chunk,pos))continue;
            y[i]=top;
            surface[i]=stone;
            if(channel){
                lower=Math.min(lower,top-1);
                upper=Math.max(upper,datum+1);
                for(int j=0;j<4;j++){
                    var side=Direction.from2DDataValue(j);
                    bank(chunk,walls,pos,x,z,top,(int)Math.floor(datum),side.getStepX(),side.getStepZ(),2);
                }
            }
        }
        // Age from receipt, even for the last chunk on the rim.
        publish(key,tick,Math.min(130,24+(int)(r*.48)),8,lower,upper,y,surface,walls);
    }

    /** A vertical cut has no projectile path. Only changed columns reported by
     * the server can contribute. Retain per-block walls across the deep steps. */
    boolean breach(LevelChunk chunk,int[] before,int tick,boolean beam) {
        var key=chunk.getPos();
        int x0=key.getMinBlockX(),z0=key.getMinBlockZ(),lo=Integer.MAX_VALUE,hi=Integer.MIN_VALUE;
        int[] y=new int[256];
        BlockState[] surface=new BlockState[256];
        var pos=new BlockPos.MutableBlockPos();
        var walls=new ArrayList<Wall>();
        for (int i=0;i<256;i++) {
            int x=x0+(i&15),z=z0+(i>>4);
            int top=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x,z);
            if (top>=before[i] || top<chunk.getMinBuildHeight()) continue;
            var stone=chunk.getBlockState(pos.set(x,top,z));
            if (stone.hasBlockEntity() || !stone.isSolidRender(chunk,pos)) continue;
            surface[i]=stone;
            lo=Math.min(lo,top);
            hi=Math.max(hi,before[i]);
            y[i]=top;
            for (int j=0;j<4;j++) {
                var side=Direction.from2DDataValue(j);
                int dx=side.getStepX(),dz=side.getStepZ();
                bank(chunk,walls,pos,x,z,top,before[i],dx,dz,1);
                if (beam) continue;
                // At a chunk boundary the low neighbour may have arrived first.
                // Its stale high strip retired before this packet was applied.
                int nx=x+dx,nz=z+dz;
                if ((nx>>4)==key.x && (nz>>4)==key.z || !patches.containsKey(new ChunkPos(nx>>4,nz>>4))) continue;
                var other=chunk.getLevel().getChunkSource().getChunkNow(nx>>4,nz>>4);
                if (other==null) continue;
                int low=other.getHeight(Heightmap.Types.WORLD_SURFACE,nx,nz);
                if (low>=top || low<chunk.getMinBuildHeight()) continue;
                lo=Math.min(lo,low);
                bank(chunk,walls,pos,nx,nz,low,top,-dx,-dz,1);
            }
        }
        if (beam) restitch(chunk,pos,key);
        if (lo>hi) return false;
        deep=true;
        if (beam && chunk.getLevel().dimensionType().hasSkyLight()) settling.put(key,tick);
        publish(key,tick,340,340,lo-1,hi+1,y,surface,walls);
        return true;
    }

    // Replacing an entire chunk retires its faces in the four neighbouring
    // patches, including intact cells. Rebuild the shared seam from the low
    // side's confirmed tiles even if the incoming column never moved.
    private void restitch(LevelChunk chunk,BlockPos.MutableBlockPos pos,ChunkPos key) {
        for(int j=0;j<4;j++) {
            var d=Direction.from2DDataValue(j);
            int dx=d.getStepX(),dz=d.getStepZ();
            var low=new ChunkPos(key.x+dx,key.z+dz);
            var patch=patches.get(low);
            if(patch==null) continue;
            var sides=banks.computeIfAbsent(low,k->new Banks(patch.expires,new ArrayList<>()));
            for(var t:patch.tiles) {
                int x=t.x+(dx<0?t.w-1:0),z=t.z+(dz<0?t.h-1:0);
                if(((x-dx)>>4)!=key.x || ((z-dz)>>4)!=key.z) continue;
                for(int i=0;i<(dx==0?t.w:t.h);i++)
                    bank(chunk,sides.walls,pos,x+i*Math.abs(dz),z+i*Math.abs(dx),t.y,Integer.MAX_VALUE,-dx,-dz,1);
            }
        }
    }

    private void publish(ChunkPos key,int tick,int life,int wallLife,double lower,double upper,
                         int[] y,BlockState[] surface,List<Wall> walls) {
        int x0=key.getMinBlockX(),z0=key.getMinBlockZ();
        // Merge contiguous equal-height rock, never spanning missing columns or air.
        var tiles=new ArrayList<Tile>();
        for(int i=0;i<256;i++) {
            if(surface[i]==null)continue;
            int w=1,h=1;
            while((i&15)+w<16 && surface[i+w]==surface[i] && y[i+w]==y[i])w++;
            rows:for(; (i>>4)+h<16;h++) {
                for(int k=i+16*h;k<i+16*h+w;k++)
                    if(surface[k]!=surface[i] || y[k]!=y[i])break rows;
            }
            tiles.add(new Tile(x0+(i&15),y[i],z0+(i>>4),w,h,surface[i]));
            for(int j=0;j<h;j++)java.util.Arrays.fill(surface,i+16*j,i+16*j+w,null);
        }
        if(!tiles.isEmpty()){
            var bounds=new net.minecraft.world.phys.AABB(x0,lower,z0,x0+16,upper,z0+16);
            patches.put(key,new Patch(tick+life,bounds,tiles));
            if(!walls.isEmpty())banks.put(key,new Banks(tick+wallLife,walls));
            visibilityCheck=tick+Math.min(36,life/2);
        }
    }

    private static void bank(LevelChunk chunk,List<Wall> out,BlockPos.MutableBlockPos pos,
                             int x,int z,int floor,int ceiling,int dx,int dz,int step){
        x+=dx;z+=dz;
        if((x>>4)!=chunk.getPos().x || (z>>4)!=chunk.getPos().z)
            chunk=chunk.getLevel().getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null)return;
        int high=Math.min(ceiling,chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x,z));
        if(high-floor<step)return;
        BlockState run=null;
        int start=high;
        for(int y=high;y>=floor;y--){
            BlockState state=y==floor?null:chunk.getBlockState(pos.set(x,y,z));
            if(state==run)continue;
            if(run!=null)out.add(new Wall(x,z,start,y+1,dx,dz,run));
            run=state!=null && !state.hasBlockEntity() && state.isSolidRender(chunk,pos)?state:null;
            start=y;
        }
    }

    // Match SectionOcclusionGraph. A distant observer can have the block
    // packets for the whole basin while only its near half belongs to the
    // camera's vanilla tracking circle. Do not extend the horizon with a
    // temporary surface that would pop out when normal meshes take over.
    private static boolean inRange(ChunkPos key,Vec3 eye,int range) {
        return net.minecraft.server.level.ChunkTrackingView.isInViewDistance((int)Math.floor(eye.x)>>4,
                (int)Math.floor(eye.z)>>4,range,key.x,key.z);
    }

    void draw(Minecraft game,Matrix4f transform,Vec3 eye,int tick,net.minecraft.client.renderer.culling.Frustum frustum) {
        // A stationary camera may still cull now-exposed sections after the last
        // chunk replacement. Coalesce the burst into one visibility pass (no world rebuild).
        if(visibilityCheck>=0 && tick>=visibilityCheck) {
            visibilityCheck=-1;
            game.levelRenderer.needsUpdate();
        }
        banks.entrySet().removeIf(e->e.getValue().expires<=tick || !patches.containsKey(e.getKey()));
        if(patches.isEmpty())return;
        patches.entrySet().removeIf(e -> e.getValue().expires<=tick ||
                !game.level.hasChunk(e.getKey().x,e.getKey().z));
        if(!settling.isEmpty()) {
            boolean idle=game.levelRenderer.hasRenderedAllSections();
            settling.entrySet().removeIf(e->!patches.containsKey(e.getKey()) ||
                    tick-e.getValue()>=(idle?14:48));
        }
        var render=RenderType.solid();
        var buffers=game.renderBuffers().bufferSource();
        VertexConsumer v=null;
        // A siege can expose more than a hundred thousand columns. Keep the
        // staging buffer bounded even when the eye sees the entire basin.
        int vertices=0;
        var models=game.getBlockRenderer();
        int light=LightTexture.pack(0,game.level.dimensionType().hasSkyLight()?15:0);
        int distance=game.options.getEffectiveRenderDistance();
        int low=((int)Math.floor(eye.y)>>4)-distance;
        for (var entry:patches.entrySet()) {
            if (deep && !inRange(entry.getKey(),eye,distance)) continue;
            var patch=entry.getValue();
            if (!frustum.isVisible(patch.bounds)) continue;
            daylit=settling.containsKey(entry.getKey());
            for(Tile t:patch.tiles) {
                if(eye.y<t.y+.98 || deep && (t.y>>4)<low)continue;
                if (deep && !daylit && (vertices+=4)>16380) {
                    if(v!=null) buffers.endBatch(render);
                    v=null; vertices=4;
                }
                if(v==null)v=buffers.getBuffer(render);
                TextureAtlasSprite s=models.getBlockModel(t.stone).getParticleIcon();
                float x=(float)(t.x-eye.x),z=(float)(t.z-eye.z),y=(float)(t.y+(deep?1.:.94)-eye.y);
                float X=x+t.w, Z=z+t.h;
                // Keep one texel grid per block near the player. In the
                // distance, cap the size of the merged rock seen during relight.
                int step=!daylit?16:x*x+z*z<48*48?1:x*x+z*z<98*98?2:4;
                for (int dz=0;dz<t.h;dz+=step) for (int dx=0;dx<t.w;dx+=step) {
                    if (daylit && (vertices+=4)>16380) {
                        buffers.endBatch(render);
                        v=buffers.getBuffer(render);
                        vertices=4;
                    }
                    float bx=x+dx,bz=z+dz,bX=Math.min(X,bx+step),bZ=Math.min(Z,bz+step);
                    vertex(v,transform,bx,y,bz,s.getU0(),s.getV0(),light,255);
                    vertex(v,transform,bx,y,bZ,s.getU0(),s.getV1(),light,255);
                    vertex(v,transform,bX,y,bZ,s.getU1(),s.getV1(),light,255);
                    vertex(v,transform,bX,y,bz,s.getU1(),s.getV0(),light,255);
                }
                if(deep)continue; // Only actual exposed steps need side walls.
                if(x>0)edge(v,transform,s,light,x+.045f,Z,x+.045f,z,y,170);
                else if(X<0)edge(v,transform,s,light,X-.045f,z,X-.045f,Z,y,170);
                if(z>0)edge(v,transform,s,light,x,z+.045f,X,z+.045f,y,201);
                else if(Z<0)edge(v,transform,s,light,X,Z-.045f,x,Z-.045f,y,201);
            }
        }
        for(var entry:banks.entrySet()){
            if (deep && !inRange(entry.getKey(),eye,distance)) continue;
            var patch=patches.get(entry.getKey());
            if(patch==null || !frustum.isVisible(patch.bounds))continue;
            daylit=settling.containsKey(entry.getKey());
            for(Wall wall:entry.getValue().walls){
                if(deep && (wall.top>>4)<low)continue;
                float offset=deep?.5f:.49f;
                float x=(float)(wall.x+.5-eye.x)-offset*wall.dx,z=(float)(wall.z+.5-eye.z)-offset*wall.dz;
                if(x*wall.dx+z*wall.dz<=0)continue;
                if (deep && (vertices+=4)>16380) {
                    if(v!=null) buffers.endBatch(render);
                    v=null; vertices=4;
                }
                if(v==null)v=buffers.getBuffer(render);
                TextureAtlasSprite s=models.getBlockModel(wall.stone).getParticleIcon();
                edge(v,transform,s,light,x-.5f*wall.dz,z+.5f*wall.dx,x+.5f*wall.dz,z-.5f*wall.dx,
                        (float)(wall.top+1-eye.y),(float)(wall.bottom-eye.y-(deep?0:.06)),wall.dx==0?201:170);
            }
        }
        if(v!=null)buffers.endBatch(render);
    }
    private void edge(VertexConsumer v,Matrix4f m,TextureAtlasSprite s,int light,
                             float x,float z,float X,float Z,float y,int tint) {
        edge(v,m,s,light,x,z,X,Z,y,y-1.04f,tint);
    }
    private void edge(VertexConsumer v,Matrix4f m,TextureAtlasSprite s,int light,
                      float x,float z,float X,float Z,float y,float bottom,int tint) {
        vertex(v,m,x,y,z,s.getU0(),s.getV0(),light,tint);
        vertex(v,m,X,y,Z,s.getU1(),s.getV0(),light,tint);
        vertex(v,m,X,bottom,Z,s.getU1(),s.getV1(),light,tint);
        vertex(v,m,x,bottom,z,s.getU0(),s.getV1(),light,tint);
    }
    private void vertex(VertexConsumer b,Matrix4f m,float x,float y,float z,
                               float u,float v,int light,int tint) {
        // The packed overload lets BLOCK buffers write a whole vertex in one pass.
        // Project all touching corners by the same ratio. Once lighting settles
        // the patch falls behind the native mesh and only bridges missing faces.
        // Separate offsets on the walls and tops crack at grazing angles.
        float bias=daylit?.99952f:deep?1.00048f:1f;
        var p=m.transformPosition(x*bias,y*bias,z*bias,vertexPos);
        b.addVertex(p.x,p.y,p.z,0xff000000 | tint*0x010101,u,v,0,light,0,1,0);
    }
}
