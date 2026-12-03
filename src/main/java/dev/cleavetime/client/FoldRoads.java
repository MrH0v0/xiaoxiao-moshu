package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cleavetime.fold.FoldField;
import dev.cleavetime.fold.FoldDistance;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** A repeating section of the actual solid and cutout blocks between the two anchors. */
final class FoldRoads implements AutoCloseable {
    static final double RADIUS = 3.45;
    private FoldField snapshot;
    private List<Road> roads = List.of();

    void update(ClientLevel level, FoldField field, double now) {
        if (snapshot == field) return;
        var old = new ArrayList<>(roads);
        var next = new ArrayList<Road>();
        for (Vec3 end : field.ends()) {
            Vec3 axis = end.subtract(field.origin()).normalize();
            Road nearest = null;
            double best = .94;
            for (Road road : old) {
                double alignment = axis.dot(road.axis);
                if (alignment > best) { best = alignment; nearest = road; }
            }
            if (nearest == null) nearest = new Road();
            else old.remove(nearest);
            nearest.stride = 0;
            nearest.end = end;
            nearest.axis = axis;
            next.add(nearest);
        }
        old.forEach(Road::close);
        roads = next;
        snapshot = field;
        for (var target : field.targets().entrySet()) {
            if (target.getValue() == 0) continue;
            var entity = level.getEntity(target.getKey());
            Road best = null;
            if (next.size() == 1) best = next.getFirst();
            else if (entity != null) {
                Vec3 relative = entity.getBoundingBox().getCenter().subtract(field.origin());
                double nearest = FoldField.RADIUS*FoldField.RADIUS + .75;
                for (Road road : next) {
                    double along = Math.clamp(relative.dot(road.axis),0,road.end.distanceTo(field.origin()));
                    double error = relative.distanceToSqr(road.axis.scale(along));
                    if (error < nearest) { nearest = error; best = road; }
                }
            }
            if (best != null) best.stride = Math.max(best.stride,target.getValue());
        }
        for (Road road : next) road.distance.setStride(now,road.stride);
    }

    List<Road> lanes() { return roads; }

    @Override public void close() {
        roads.forEach(Road::close);
        roads = List.of();
        snapshot = null;
    }

    static final class Road implements AutoCloseable {
        Vec3 axis, end;
        private Vec3 bakedEnd;
        private VertexBuffer mesh;
        private final FoldDistance distance = new FoldDistance();
        private int stride;
        private long signature, nextCheck;

        float travel(double now) { return distance.at(now); }

        long priority() { return bakedEnd == null ? Long.MIN_VALUE : nextCheck; }

        boolean needsCheck(Vec3 origin, long tick) {
            return end.distanceToSqr(origin) > .12 && (bakedEnd == null || bakedEnd.distanceToSqr(end) > .16 || tick >= nextCheck);
        }

        void refresh(ClientLevel level, Vec3 origin, long tick) {
            nextCheck = tick + 12;
            double period = origin.distanceTo(end) + 1.25;
            Vec3 far = origin.add(axis.scale(period));
            AABB box = new AABB(origin,far).inflate(RADIUS+1);
            var min = BlockPos.containing(box.minX,box.minY,box.minZ);
            var max = BlockPos.containing(box.maxX,box.maxY,box.maxZ);
            long hash = 1;
            var blocks = new ArrayList<BlockPos>();
            for (BlockPos pos : BlockPos.betweenClosed(min,max)) {
                Vec3 relative = Vec3.atCenterOf(pos).subtract(origin);
                double axial = Math.clamp(relative.dot(axis),0,period);
                if (relative.distanceToSqr(axis.scale(axial)) > (RADIUS+1)*(RADIUS+1) || !level.hasChunkAt(pos)) continue;
                var state = level.getBlockState(pos);
                if (state.getRenderShape() != RenderShape.MODEL) continue;
                hash = (hash * 31 + pos.asLong()) * 31 + state.hashCode();
                blocks.add(pos.immutable());
            }
            if (bakedEnd != null && bakedEnd.distanceToSqr(end) <= .16 && signature == hash) return;
            bakedEnd = end;
            signature = hash;
            var builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            var renderer = Minecraft.getInstance().getBlockRenderer();
            var poses = new PoseStack();
            var random = RandomSource.create(0);
            for (var pos : blocks) {
                var state = level.getBlockState(pos);
                var model = renderer.getBlockModel(state);
                var data = model.getModelData(level,pos,state,level.getModelDataManager().getAt(pos));
                random.setSeed(state.getSeed(pos));
                poses.pushPose();
                poses.translate(pos.getX()-origin.x,pos.getY()-origin.y,pos.getZ()-origin.z);
                for (var layer : model.getRenderTypes(state,random,data)) {
                    if (layer == RenderType.solid() || layer == RenderType.cutout() || layer == RenderType.cutoutMipped()
                            || layer == RenderType.tripwire())
                        renderer.renderBatched(state,pos,level,poses,builder,true,random,data,layer);
                }
                poses.popPose();
            }
            var vertices = builder.build();
            if (vertices == null) { close(); return; }
            if (mesh == null) mesh = new VertexBuffer(VertexBuffer.Usage.STATIC);
            mesh.bind();
            try { mesh.upload(vertices); }
            finally { VertexBuffer.unbind(); }
        }

        boolean draw(ShaderInstance shader, Vec3 origin, Vec3 eye, float strength, double now, Matrix4f view, Matrix4f projection) {
            float travelled = travel(now);
            if (mesh == null || travelled < .001f || strength < .005f) return false;
            var a = origin.subtract(eye);
            float period = (float)origin.distanceTo(end) + 1.25f;
            shader.getUniform("Origin").set((float)a.x,(float)a.y,(float)a.z);
            shader.getUniform("Axis").set((float)axis.x,(float)axis.y,(float)axis.z);
            shader.getUniform("Period").set(period);
            shader.getUniform("Strength").set(strength);
            float shift = travelled % period;
            mesh.bind();
            try {
                shader.getUniform("Shift").set(shift);
                mesh.drawWithShader(view,projection,shader);
                shader.getUniform("Shift").set(shift-period);
                mesh.drawWithShader(view,projection,shader);
            } finally { VertexBuffer.unbind(); }
            return true;
        }

        @Override public void close() {
            if (mesh != null) { mesh.close(); mesh = null; }
        }
    }
}
