package dev.cleavetime.client;

import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Draw the broken hot lip after the soot/glass batch. The emission is local to the geometry. */
final class AvengerGlow implements AvengerSculpt.Ink {
    private record Glow(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int rgb,int light,int edge) {}
    private final ArrayList<Glow> facets=new ArrayList<>();
    public void face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int rgb,int light,int edge) {
        facets.add(new Glow(a,b,c,d,rgb,light,edge));
    }
    void emit(Minecraft mc,Matrix4f matrix,Vec3 eye) {
        if(facets.isEmpty()) return;
        var batch=mc.renderBuffers().bufferSource();
        // Share the project's color-only additive pass. A transparent lip must never
        // write depth into an enemy, cloud or the next spell behind it.
        var type=EaPressure.RADIANCE;
        var out=batch.getBuffer(type);
        for(var g:facets) {
            for(int i=0;i<4;i++) {
                Vec3 p=i==0?g.a:i==1?g.b:i==2?g.c:g.d;
                out.addVertex(matrix,(float)(p.x-eye.x),(float)(p.y-eye.y),(float)(p.z-eye.z))
                        .setColor(g.rgb>>16&255,g.rgb>>8&255,g.rgb&255,i<2?g.light:g.edge);
            }
        }
        batch.endBatch(type);
    }
}
