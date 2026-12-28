package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cleavetime.CleaveTime;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** All positions handed to the mesh are camera-relative, including both ends of a rail. */
final class RitualMesh {
    private static final RenderType METAL = RenderType.debugQuads();
    private static final RenderType INLAY = RenderType.entityTranslucentEmissive(
            CleaveTime.id("textures/effect/ritual_marks.png"), false);
    private static final int BUFFER_SIZE = 65536;
    private static final RenderType CHASED = RenderType.create("cleavetime_cast_metal", DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS, BUFFER_SIZE, false, true, RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionTexColorShader))
                    .setTextureState(new RenderStateShard.TextureStateShard(CleaveTime.id("textures/effect/ritual_cast_metal.png"),false,false))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL).createCompositeState(false));
    private static final RenderType SAND = RenderType.create("cleavetime_quartz_sand", DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS, BUFFER_SIZE, false, true, RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionTexColorShader))
                    .setTextureState(new RenderStateShard.TextureStateShard(CleaveTime.id("textures/effect/hourglass_sand.png"),false,false))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL).createCompositeState(false));
    private static final RenderType RHONGO_SKY = RenderType.create("cleavetime_rhongo_sky", DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS, BUFFER_SIZE, false, false, RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionTexColorShader))
                    .setTextureState(new RenderStateShard.TextureStateShard(CleaveTime.id("textures/effect/rhongo_sky.png"),true,false))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL).setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));
    private static final RenderType GLASS = RenderType.create("cleavetime_glass", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, BUFFER_SIZE, false, true, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL).setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));
    static final RenderType LIGHT = RenderType.create("cleavetime_light", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, BUFFER_SIZE, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL).setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));
    // These passes are authored together. Isolated buffers keep a grain inside a
    // transparent vessel visible, while a hill or an opaque part of the vessel still occludes it.
    private static final MultiBufferSource.BufferSource skyBatch = MultiBufferSource.immediate(new ByteBufferBuilder(BUFFER_SIZE));
    private static final MultiBufferSource.BufferSource glassBatch = MultiBufferSource.immediate(new ByteBufferBuilder(BUFFER_SIZE));
    private static final MultiBufferSource.BufferSource lightBatch = MultiBufferSource.immediate(new ByteBufferBuilder(BUFFER_SIZE));
    private static final MultiBufferSource.BufferSource sandBatch = MultiBufferSource.immediate(new ByteBufferBuilder(BUFFER_SIZE));
    private static final MultiBufferSource.BufferSource chasedBatch = MultiBufferSource.immediate(new ByteBufferBuilder(BUFFER_SIZE));
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private record Inscription(Matrix4f pose, Vec3 center, Vec3 right, Vec3 up, RitualMarks.Mark mark, int color, int alpha) {}

    private final MultiBufferSource.BufferSource buffers;
    private final VertexConsumer metal;
    private final VertexConsumer glass;
    private final VertexConsumer light;
    private final VertexConsumer sand;
    private final VertexConsumer chasedMetal;
    private VertexConsumer rhongoSky;
    private double rhongoFar=Double.POSITIVE_INFINITY;
    void rhongoViewDistance(int chunks) {
        rhongoFar=64.*Math.max(2,chunks);
    }
    private final Matrix4f worldPose;
    private Matrix4f pose;
    private Vec3 localEye = Vec3.ZERO;
    private final Vec3 origin, right, forward;
    private final double opacity;
    private final List<Inscription> inlays = new ArrayList<>(20);

    RitualMesh(MultiBufferSource.BufferSource buffers, Matrix4f pose, Vec3 origin, Vec3 forward, double opacity) {
        this.buffers = buffers;
        this.metal = buffers.getBuffer(METAL);
        this.glass = glassBatch.getBuffer(GLASS);
        this.light = lightBatch.getBuffer(LIGHT);
        this.sand = sandBatch.getBuffer(SAND);
        this.chasedMetal = chasedBatch.getBuffer(CHASED);
        this.worldPose = this.pose = pose;
        this.origin = origin;
        this.forward = forward;
        this.right = new Vec3(-forward.z, 0, forward.x);
        this.opacity = opacity;
    }

    Vec3 right() { return right; }
    Vec3 forward() { return forward; }
    Matrix4f transform() { return pose; }
    Vec3 fromEye(Vec3 point) { return localEye == Vec3.ZERO ? point : point.subtract(localEye); }

    // Anchor and destination are camera-relative. All five material passes and the delayed
    // inscriptions use the same placement; camera-facing details use its inverse for the eye.
    void place(Vec3 anchor, Vec3 destination, double yaw, double tilt, double axisX, double axisZ,
               double radialScale, double verticalScale) {
        Matrix4f map = new Matrix4f().translation((float)destination.x,(float)destination.y,(float)destination.z)
                .rotateY((float)yaw).rotate((float)tilt,(float)axisX,0f,(float)axisZ)
                .scale((float)radialScale,(float)verticalScale,(float)radialScale)
                .translate((float)-anchor.x,(float)-anchor.y,(float)-anchor.z);
        pose = new Matrix4f(worldPose).mul(map);
        Vector3f eye = map.invertAffine().getTranslation(new Vector3f());
        localEye = new Vec3(eye.x,eye.y,eye.z);
    }

    void placeInWorld() {
        pose = worldPose;
        localEye = Vec3.ZERO;
    }
    Vec3 world(double x, double y, double z) { return origin.add(x, y, z); }
    // The displayed spindle is on a block's centre, the even-width server box starts at integer corners.
    Vec3 survey(double x,double y,double z) { return world(x-.5,y,z-.5); }
    Vec3 p(double x, double y, double z) {
        return world(right.x * x + forward.x * z, y, right.z * x + forward.z * z);
    }

    private void vertex(VertexConsumer target, Vec3 p, int rgb, int alpha) {
        target.addVertex(pose, (float)p.x, (float)p.y, (float)p.z)
                .setColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alpha);
    }

    void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, int alpha) {
        face(metal, a, b, c, d, color, alpha);
    }

    /** Fixed-scale, pixel-forged metal. Camera movement never shifts the grain on a face. */
    void chased(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int tint, int alpha) {
        int coverage=(int)Math.round(Math.clamp(alpha*opacity,0,255));
        if (coverage==0) return;
        Vec3 normal=b.subtract(a).cross(c.subtract(a));
        double x=Math.abs(normal.x), y=Math.abs(normal.y), z=Math.abs(normal.z);
        int axis=y>=x && y>=z ? 1 : x>=z ? 0 : 2;
        chasedVertex(a,axis,tint,coverage);
        chasedVertex(b,axis,tint,coverage);
        chasedVertex(c,axis,tint,coverage);
        chasedVertex(d,axis,tint,coverage);
    }

    private void chasedVertex(Vec3 p,int axis,int tint,int alpha) {
        double u=axis==0 ? p.z-origin.z : p.x-origin.x;
        double v=axis==1 ? p.z-origin.z : origin.y-p.y;
        chasedMetal.addVertex(pose,(float)p.x,(float)p.y,(float)p.z)
                .setUv((float)(u*.25),(float)(v*.25))
                .setColor(tint>>16&255,tint>>8&255,tint&255,alpha);
    }

    void veil(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, int alpha) {
        face(glass, a, b, c, d, color, alpha);
    }

    void sand(Vec3 a, Vec3 b, Vec3 c, Vec3 d, double u0, double v0, double u1, double v1, int color, int alpha) {
        int coverage = (int)Math.round(Math.clamp(alpha * opacity, 0, 255));
        if (coverage <= 0) return;
        sandVertex(a,u0,v0,color,coverage); sandVertex(b,u1,v0,color,coverage);
        sandVertex(c,u1,v1,color,coverage); sandVertex(d,u0,v1,color,coverage);
    }

    private void sandVertex(Vec3 p,double u,double v,int rgb,int alpha) {
        sand.addVertex(pose,(float)p.x,(float)p.y,(float)p.z).setUv((float)u,(float)v)
                .setColor(rgb>>16 & 255,rgb>>8 & 255,rgb & 255,alpha);
    }

    void skyVertex(Vec3 p,double u,double v,int rgb,double alpha) {
        if (rhongoSky==null) rhongoSky=skyBatch.getBuffer(RHONGO_SKY);
        // A six-chunk client sees the same 400-block descent. Fold only the last
        // quarter of the sky frustum along its sight rays, beyond the terrain
        // range. The projected size, spin and depth occlusion are unchanged.
        double d2=p.lengthSqr();
        if (d2>.5625*rhongoFar*rhongoFar) {
            double d=Math.sqrt(d2);
            double t=(d/rhongoFar-.75)/.22;
            p=p.scale((.75+.22*t/(1+t))*rhongoFar/d);
        }
        rhongoSky.addVertex(pose,(float)p.x,(float)p.y,(float)p.z)
                .setUv((float)u,(float)v)
                .setColor(rgb>>16&255,rgb>>8&255,rgb&255,(int)Math.clamp(Math.round(255*alpha*opacity),0,255));
    }

    void haze(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, int inner, int outer) {
        int from = (int)(inner * opacity), to = (int)(outer * opacity);
        if (from <= 0 && to <= 0) return;
        vertex(glass,a,color,from); vertex(glass,b,color,from);
        vertex(glass,c,color,to); vertex(glass,d,color,to);
    }

    private void face(VertexConsumer target, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb, int alpha) {
        int coverage = (int)Math.round(Math.clamp(alpha * opacity, 0, 255));
        if (coverage <= 0) return;
        vertex(target,a,rgb,coverage);
        vertex(target,b,rgb,coverage);
        vertex(target,c,rgb,coverage);
        vertex(target,d,rgb,coverage);
    }

    void line(Vec3 a, Vec3 b, double width, int rgb, int alpha) {
        Vec3 run = b.subtract(a);
        if (run.lengthSqr() < 1e-9 || width <= 0) return;
        Vec3 normal = run.cross(fromEye(a));
        if (normal.lengthSqr() < 1e-9)
            normal = run.cross(Math.abs(run.y) < .9 * run.length() ? UP : right);
        Vec3 edge = normal.normalize().scale(width * .5);
        quad(a.subtract(edge), a.add(edge), b.add(edge), b.subtract(edge), rgb, alpha);
    }

    void glow(Vec3 a, Vec3 b, double width, int color, int alpha) {
        shaft(a,b,width,width,color,alpha,alpha);
    }

    void shaft(Vec3 a, Vec3 b, double nearWidth, double farWidth, int color, int alphaA, int alphaB) {
        int near = (int)Math.round(Math.clamp(alphaA * opacity, 0, 255));
        int far = (int)Math.round(Math.clamp(alphaB * opacity, 0, 255));
        if ((near == 0 && far == 0) || (nearWidth <= 0 && farWidth <= 0)) return;
        Vec3 run = b.subtract(a);
        if (run.lengthSqr() < 1e-8) return;
        Vec3 side = run.cross(fromEye(a));
        if (side.lengthSqr() < 1e-8)
            side = run.cross(Math.abs(run.y) < .9 * run.length() ? UP : right);
        side = side.normalize();
        Vec3 edgeA = side.scale(nearWidth * .5), edgeB = side.scale(farWidth * .5);
        // A tiny camera bias keeps light etched on metal at the same visible depth as its face.
        a = localEye.lerp(a,.99984);
        b = localEye.lerp(b,.99984);
        vertex(light,a.subtract(edgeA),color,0); vertex(light,b.subtract(edgeB),color,0);
        vertex(light,b,color,far); vertex(light,a,color,near);
        vertex(light,a,color,near); vertex(light,b,color,far);
        vertex(light,b.add(edgeB),color,0); vertex(light,a.add(edgeA),color,0);
    }

    /** An additive strip with an explicit shared edge, so joined arcs have no dark radial notches. */
    void gleam(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb, int inner, int outer) {
        int from = (int)Math.clamp(inner * opacity, 0, 255), to = (int)Math.clamp(outer * opacity, 0, 255);
        if ((from | to) == 0) return;
        vertex(light,a,rgb,from); vertex(light,b,rgb,from);
        vertex(light,c,rgb,to); vertex(light,d,rgb,to);
    }

    void groundLight(double x, double y, double z, int rgb, int alpha) {
        face(light,survey(x,y,z),survey(x+1,y,z),survey(x+1,y,z+1),survey(x,y,z+1),rgb,alpha);
    }

    void spark(Vec3 center, double radius, int color, int alpha) {
        int peak = (int)Math.round(Math.clamp(alpha * opacity, 0, 255));
        Vec3 ray = fromEye(center);
        if (peak <= 0 || radius <= 0 || ray.lengthSqr() < .04) return;
        Vec3 facing = ray.normalize();
        Vec3 side = facing.cross(UP);
        side = side.lengthSqr() > .000001 ? side.normalize() : right;
        Vec3 vertical = side.cross(facing).scale(radius);
        side = side.scale(radius);
        Vec3 l = center.subtract(side), r = center.add(side), top = center.add(vertical), bottom = center.subtract(vertical);
        lightFan(center,l,top,r,color,peak);
        lightFan(center,r,bottom,l,color,peak);
    }

    private void lightFan(Vec3 center, Vec3 a, Vec3 b, Vec3 c, int color, int alpha) {
        // QUADS already indexes (0,1,2), (2,3,0). Both halves share the lit diagonal.
        vertex(light,center,color,alpha); vertex(light,a,color,0);
        vertex(light,b,color,0); vertex(light,c,color,0);
    }

    void inscribe(String key, Vec3 center, Vec3 across, Vec3 upwards, double height, int rgb, int alpha) {
        int coverage = (int)Math.round(opacity * alpha);
        if (height < .02 || coverage <= 0) return;
        RitualMarks.Mark mark = RitualMarks.get(key);
        Vec3 up = upwards.normalize();
        Vec3 horizontal = across.subtract(up.scale(across.dot(up))).normalize();
        Vec3 normal = horizontal.cross(up);
        if (normal.dot(fromEye(center)) > 0) {
            // Reading direction remains correct on the reverse face of a tilted belt.
            horizontal = horizontal.scale(-1);
            normal = normal.scale(-1);
        }
        inlays.add(new Inscription(pose, center.add(normal.scale(.035)), horizontal.scale(height * mark.aspect() * .5),
                up.scale(height * .5), mark, rgb, coverage));
    }

    void finish() {
        // Both materials use the shared immediate vertex buffer. Finish the metal before
        // opening the texture batch, so glass, metal and letters keep terrain depth.
        chasedBatch.endBatch(CHASED);
        buffers.endBatch(METAL);
        if (rhongoSky!=null) skyBatch.endBatch(RHONGO_SKY);
        sandBatch.endBatch(SAND);
        if (!inlays.isEmpty()) {
            VertexConsumer ink = buffers.getBuffer(INLAY);
            for (Inscription row : inlays) {
                Vec3 l = row.center.subtract(row.right), r = row.center.add(row.right);
                RitualMarks.Mark uv = row.mark;
                texel(ink,l.add(row.up),uv.u0(),uv.v0(),row);
                texel(ink,l.subtract(row.up),uv.u0(),uv.v1(),row);
                texel(ink,r.subtract(row.up),uv.u1(),uv.v1(),row);
                texel(ink,r.add(row.up),uv.u1(),uv.v0(),row);
            }
            buffers.endBatch(INLAY);
        }
        glassBatch.endBatch(GLASS);
        lightBatch.endBatch(LIGHT);
    }

    private void texel(VertexConsumer ink, Vec3 p, float u, float v, Inscription row) {
        int rgb = row.color;
        ink.addVertex(row.pose,(float)p.x,(float)p.y,(float)p.z)
                .setColor(rgb >> 16 & 255,rgb >> 8 & 255,rgb & 255,row.alpha)
                .setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0,1,0);
    }
}
