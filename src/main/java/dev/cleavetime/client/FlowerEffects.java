package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleavetime.flower.FlowerField;
import dev.cleavetime.flower.FlowerField.Bloom;
import dev.cleavetime.flower.FlowerSignal;
import dev.cleavetime.flower.FlowerSignal.Stage;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Do not trace another path on the client. Reconstruct the wind from preceding cells
 * of this exact server walk, including uphill turns and the first cell on a new bank. */
final class FlowerEffects {
    private static final Map<FlowerSignal,Site[]> sites=new IdentityHashMap<>();
    private static final int[] DX={1,0,-1,0},DZ={0,1,0,-1};
    record Site(Bloom bloom,FlowerSpray spray) {}

    private static long key(int x,int z) { return ((long)x<<32) ^ (z&0xffffffffL); }

    static Site[] plan(FlowerSignal s) {
        var path=new HashMap<Long,Bloom>();
        for (var b:s.blooms()) path.put(key(b.at().getX(),b.at().getZ()),b);
        var route=new Site[s.blooms().size()];
        if (route.length==0) return route;
        var start=s.blooms().getFirst().at();
        double tx=0,tz=0;
        for (var b:s.blooms()) {
            tx+=b.at().getX()-start.getX(); tz+=b.at().getZ()-start.getZ();
        }
        Vec3 prevailing=new Vec3(tx,0,tz).normalize();
        int j=0;
        for (var b:s.blooms()) {
            BlockPos at=b.at();
            int x=at.getX(), z=at.getZ();
            double seed=((x*73693L ^ z*49367L ^ at.getY()*14983L)&65535)*.03727;
            double u=0,v=0;
            if (b.from()!=null) {
                u=x-b.from().getX(); v=z-b.from().getZ();
            } else {
                for (int i=0;i<4;i++) {
                    var prev=path.get(key(x-DX[i],z-DZ[i]));
                    if (prev!=null && b.delay()>prev.delay() && Math.abs(at.getY()-prev.at().getY())<=1) {
                        u+=DX[i]; v+=DZ[i];
                    }
                }
            }
            Vec3 incoming=new Vec3(u,0,v).normalize();
            Vec3 ray=new Vec3(x-start.getX(),0,z-start.getZ()).normalize();
            // Fan out on grass. At a bank the gust must still come from the actual take-off cell.
            Vec3 wind=s.brief() ? incoming.add(prevailing.scale(.71)).normalize()
                    : b.from()!=null ? incoming
                    : ray.add(incoming.scale(.58)).add(prevailing.scale(.16)).normalize();
            if (wind.lengthSqr()<.01) wind=FlowerGeometry.flat(seed);
            // Turn a few stems back towards the boots without adding roots behind the caster.
            boolean heel=!s.brief() && b.delay()<=3 && ray.dot(prevailing)<.8;
            double wing=ray.z*prevailing.x-ray.x*prevailing.z;
            route[j++]=new Site(b,new FlowerSpray(x,z,seed,wind,b.delay()==0 && !s.brief(),
                    s.brief(),heel?prevailing.scale(-1):Vec3.ZERO,wing));
        }
        return route;
    }

    static int detail(double distanceSquared,int quality,int remaining) {
        // Keep the opening leaves and airborne petals through one complete fan.
        if (quality>=2 || distanceSquared>36*36 || remaining<=256) return 3;
        if (quality==1 && (distanceSquared>23*23 || remaining<=410)) return 3;
        if (quality==1 || distanceSquared>9*9 || remaining<=600) return 2;
        return distanceSquared>3.8*3.8 || remaining<=695?1:0;
    }

    // The field borrows the live block renderer, including resource-pack models.
    // A separate batch keeps its cutout material out of the wind's colour buffer.
    private static final class Plants implements FlowerGeometry.Plant {
        private static final MultiBufferSource.BufferSource models=MultiBufferSource.immediate(new ByteBufferBuilder(65536));
        private final PoseStack stack;
        private final Matrix4f growth=new Matrix4f();
        private BlockState flower;
        private int light;

        Plants(PoseStack stack) { this.stack=stack; }

        @Override public void draw(Vec3 root,Vec3 axis,double width,double depth,double angle) {
            // The lower edge stays planted. Shear the stem above the root, then
            // unfold the two axes separately from inside the opening calyx.
            growth.translation((float)root.x,(float)root.y,(float)root.z)
                    .m10((float)axis.x).m11((float)axis.y).m12((float)axis.z)
                    .rotateY((float)angle).scale((float)width,1,(float)depth).translate(-.5f,0,-.5f);
            stack.pushPose();
            try {
                stack.mulPose(growth);
                Minecraft.getInstance().getBlockRenderer().renderSingleBlock(flower,stack,models,light,OverlayTexture.NO_OVERLAY);
            } finally { stack.popPose(); }
        }
    }

    static void render(RenderLevelStageEvent event) {
        var game=Minecraft.getInstance();
        var signals=FlowerSignal.on(game.level);
        if (signals.isEmpty()) { sites.clear(); return; }
        sites.keySet().removeIf(s->!signals.contains(s));
        if (signals.stream().noneMatch(s->!s.blooms().isEmpty())) return;
        Vec3 eye=event.getCamera().getPosition();
        double now=game.level.getGameTime()+(double)event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var particles=game.options.particles().get();
        int quality=particles==ParticleStatus.MINIMAL?2:particles==ParticleStatus.DECREASED?1:0;
        var mesh=new RitualMesh(game.renderBuffers().bufferSource(),event.getPoseStack().last().pose(),
                Vec3.ZERO,new Vec3(0,0,1),1);
        // The colour-only mesh has no light map. Share one light sample across
        // the entire clump, keeping both shaded banks and lanterns legible.
        var ink=new FlowerGeometry.Ink() {
            int exposure=256;
            public void face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int rgb,int alpha) {
                if (exposure<256) rgb=((rgb&0xff00ff)*exposure>>>8&0xff00ff)
                        | ((rgb&0x00ff00)*exposure>>>8&0x00ff00);
                if (alpha>=220) mesh.quad(a,b,c,d,rgb,alpha);
                else if (alpha>2) mesh.veil(a,b,c,d,rgb,alpha);
            }
        };
        var levels=new FlowerGeometry[]{new FlowerGeometry(ink,0),new FlowerGeometry(ink,1),
                new FlowerGeometry(ink,2),new FlowerGeometry(ink,3)};
        // Preview is private and reserved, even in a crowd. Never draw over a new obstruction.
        for (var signal:signals) {
            if (signal.stage()!=Stage.PREVIEW) continue;
            for (var b:signal.blooms()) {
                if (FlowerField.visible(game.level.getBlockState(b.at()))) {
                    var base=Vec3.atBottomCenterOf(b.at()).subtract(eye);
                    levels[Math.min(1,detail(base.lengthSqr(),quality,768))]
                            .preview(base,b.kind().ordinal(),now-signal.start(),b.delay());
                }
            }
        }
        int left=768;
        var plants=new Plants(event.getPoseStack());
        for (var signal:signals) {
            if (!signal.brief() && signal.stage()!=Stage.FIELD) continue;
            for (var site:sites.computeIfAbsent(signal,FlowerEffects::plan)) {
                var b=site.bloom();
                double t=now-signal.start()-b.delay();
                if (t<(b.from()==null?-4:-13) || t>=(signal.brief()?56:176)) continue;
                var base=Vec3.atBottomCenterOf(b.at()).subtract(eye);
                if (base.lengthSqr()>48*48) continue;
                int kind=b.kind().ordinal();
                var g=levels[detail(base.lengthSqr(),quality,left)];
                var state=game.level.getBlockState(b.at());
                boolean planted=b.plant() && state.is(b.kind().block);
                if (!planted && !FlowerField.visible(state)) continue;
                int sky=game.level.getBrightness(LightLayer.SKY,b.at());
                int block=game.level.getBrightness(LightLayer.BLOCK,b.at());
                int level=Math.max(sky,block);
                ink.exposure=Math.max(144,256-13*(15-level));
                if (b.from()!=null && t<3) g.crossing(Vec3.atBottomCenterOf(b.from()).subtract(eye),base,t,kind,site.spray().phase);
                if (planted) g.landed(base,kind,t,site.spray().phase);
                else if (t>=-4) {
                    plants.flower=b.kind().block.defaultBlockState();
                    plants.light=LightTexture.pack(block,sky);
                    g.field(base,site.spray(),kind,t,signal.brief(),plants);
                }
                if (--left<=0) break;
            }
            if (left<=0) break;
        }
        Plants.models.endBatch();
        mesh.finish();
    }
}
