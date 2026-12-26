package dev.cleavetime.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.state.PlayerRenderState;

/** Resolve the player for effects that still depend on live spell and equipment data. */
public final class RenderActors {
    private RenderActors() {}

    public static AbstractClientPlayer player(PlayerRenderState state) {
        var level = Minecraft.getInstance().level;
        return level != null && level.getEntity(state.id) instanceof AbstractClientPlayer actor ? actor : null;
    }
}
