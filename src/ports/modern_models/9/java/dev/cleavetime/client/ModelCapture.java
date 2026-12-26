package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.item.ItemDisplayContext;

/** Evaluate model submissions against the slice buffer while their original pose is still available. */
final class ModelCapture extends SubmitNodeStorage {
    private final SubmitNodeCollection geometry;

    ModelCapture(MultiBufferSource buffers) {
        geometry = new SubmitNodeCollection(this) {
            @Override
            public <S> void submitModel(Model<? super S> model, S state, PoseStack poses, RenderType type,
                    int light, int overlay, int tint, TextureAtlasSprite sprite, int outline,
                    ModelFeatureRenderer.CrumblingOverlay crumbling) {
                var vertices = buffers.getBuffer(type);
                model.setupAnim(state);
                model.renderToBuffer(poses, sprite == null ? vertices : sprite.wrap(vertices), light, overlay, tint);
            }

            @Override
            public void submitModelPart(ModelPart part, PoseStack poses, RenderType type, int light, int overlay,
                    TextureAtlasSprite sprite, boolean sheeted, boolean foil, int tint,
                    ModelFeatureRenderer.CrumblingOverlay crumbling, int outline) {
                var vertices = buffers.getBuffer(type);
                part.render(poses, sprite == null ? vertices : sprite.wrap(vertices), light, overlay, tint);
            }

            @Override
            public void submitItem(PoseStack poses, ItemDisplayContext display, int light, int overlay, int outline,
                    int[] tints, List<BakedQuad> quads, RenderType type, ItemStackRenderState.FoilType foil) {
                ItemRenderer.renderItem(display, poses, buffers, light, overlay, tints, quads, type, foil);
            }

            @Override
            public void submitCustomGeometry(PoseStack poses, RenderType type, SubmitNodeCollector.CustomGeometryRenderer draw) {
                draw.render(poses.last(), buffers.getBuffer(type));
            }
        };
    }

    @Override public SubmitNodeCollection order(int order) { return geometry; }
}
