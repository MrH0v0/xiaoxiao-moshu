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

    private int visibilityCheck=-1;
    void invalidate(ChunkPos key) {
        patches.remove(key);
        banks.remove(key);
        // A neighbouring strip may be using this chunk as its high wall.
        if(!banks.isEmpty())for(int i=0;i<4;i++){
            var side=Direction.from2DDataValue(i);
            Banks other=banks.get(new ChunkPos(key.x+side.getStepX(),key.z+side.getStepZ()));
            if(other!=null)other.walls.removeIf(w->(w.x>>4)==key.x && (w.z>>4)==key.z);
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
                    bank(chunk,walls,pos,x,z,top,(int)Math.floor(datum),side.getStepX(),side.getStepZ());
                }
            }
        }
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
            // Deeper, wider craters can keep whole lower sections out of the render graph
            // for seconds. Age from receipt, even for the last chunk on the rim.
            int life=Math.min(130,24+(int)(r*.48));
            var bounds=new net.minecraft.world.phys.AABB(x0,lower,z0,x0+16,upper,z0+16);
            patches.put(key,new Patch(tick+life,bounds,tiles));
            if(!walls.isEmpty())banks.put(key,new Banks(tick+8,walls));
            visibilityCheck=tick+Math.min(36,life/2);
        }
    }

    private static void bank(LevelChunk chunk,List<Wall> out,BlockPos.MutableBlockPos pos,
                             int x,int z,int floor,int ceiling,int dx,int dz){
        x+=dx;z+=dz;
        if((x>>4)!=chunk.getPos().x || (z>>4)!=chunk.getPos().z)
            chunk=chunk.getLevel().getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null)return;
        int high=Math.min(ceiling,chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x,z));
        if(high-floor<2)return;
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
        var render=RenderType.solid();
        var buffers=game.renderBuffers().bufferSource();
        VertexConsumer v=null;
        var models=game.getBlockRenderer();
        int light=LightTexture.pack(0,game.level.dimensionType().hasSkyLight()?15:0);
        for(var patch:patches.values())if(frustum.isVisible(patch.bounds)) for(Tile t:patch.tiles) {
            if(eye.y<t.y+.98)continue;
            if(v==null)v=buffers.getBuffer(render);
            TextureAtlasSprite s=models.getBlockModel(t.stone).getParticleIcon();
            float x=(float)(t.x-eye.x),z=(float)(t.z-eye.z),y=(float)(t.y+.94-eye.y);
            float X=x+t.w, Z=z+t.h;
            vertex(v,transform,x,y,z,s.getU0(),s.getV0(),light,255);
            vertex(v,transform,x,y,Z,s.getU0(),s.getV1(),light,255);
            vertex(v,transform,X,y,Z,s.getU1(),s.getV1(),light,255);
            vertex(v,transform,X,y,z,s.getU1(),s.getV0(),light,255);
            if(x>0)edge(v,transform,s,light,x+.045f,Z,x+.045f,z,y,170);
            else if(X<0)edge(v,transform,s,light,X-.045f,z,X-.045f,Z,y,170);
            if(z>0)edge(v,transform,s,light,x,z+.045f,X,z+.045f,y,201);
            else if(Z<0)edge(v,transform,s,light,X,Z-.045f,x,Z-.045f,y,201);
        }
        for(var entry:banks.entrySet()){
            var patch=patches.get(entry.getKey());
            if(patch==null || !frustum.isVisible(patch.bounds))continue;
            for(Wall wall:entry.getValue().walls){
                float x=(float)(wall.x+.5-eye.x)-.49f*wall.dx,z=(float)(wall.z+.5-eye.z)-.49f*wall.dz;
                if(x*wall.dx+z*wall.dz<=0)continue;
                if(v==null)v=buffers.getBuffer(render);
                TextureAtlasSprite s=models.getBlockModel(wall.stone).getParticleIcon();
                edge(v,transform,s,light,x-.5f*wall.dz,z+.5f*wall.dx,x+.5f*wall.dz,z-.5f*wall.dx,
                        (float)(wall.top+1-eye.y),(float)(wall.bottom-eye.y-.06),wall.dx==0?201:170);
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
        var p=m.transformPosition(x,y,z,vertexPos);
        b.addVertex(p.x,p.y,p.z,0xff000000 | tint*0x010101,u,v,0,light,0,1,0);
    }
}
