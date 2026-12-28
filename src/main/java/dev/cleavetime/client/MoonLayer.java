package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;

final class MoonLayer {
    private MoonLayer() {}
    // Sorted with depth testing, two faces and color writes only. The same profile as ritual glass.
    static final RenderType FLOW = RenderType.create("cleavetime_moon_flow", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 262144, false, true, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL).setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));
    private static final RenderType GLOW=RenderType.create("cleavetime_moon_haze", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 16384, false, false, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL).setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));

    // The 1.21.5+ material path and legacy RenderType use different alpha factors.
    // Preserve the target alpha for both. Neither pass writes depth. Do not mask
    // while collecting the player's model, which may also flush unrelated layers.
    static void finish(MultiBufferSource.BufferSource batch,MoonWater detailed,MoonWater simple) {
        try (var stack=MemoryStack.stackPush()) {
            var channels=stack.malloc(4);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK,channels);
            boolean r=channels.get(0)!=0,g=channels.get(1)!=0,b=channels.get(2)!=0,a=channels.get(3)!=0;
            GL11.glColorMask(r,g,b,false);
            try {
                batch.endBatch(FLOW);
                if (detailed.hasGlow() || simple.hasGlow()) {
                    var sink=batch.getBuffer(GLOW);
                    detailed.emitGlow(sink);
                    simple.emitGlow(sink);
                    batch.endBatch(GLOW);
                }
            } finally {
                GL11.glColorMask(r,g,b,a);
            }
        }
    }
}
