package dev.cleavetime.mixin;

import dev.cleavetime.client.RhongoRemesh;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A cut can turn several thousand visible sections into air. Finish those as soon
 * as the client receives the blocks. The vanilla path cancels any old build and
 * removes its block entities. Only the old skin of a struck bank shares the fast path. */
@Mixin(SectionRenderDispatcher.RenderSection.class)
abstract class RhongoVacancyMixin {
    @Shadow protected abstract boolean cancelTasks();

    // Only a direct notification from an accepted breach packet arms this hook.
    // Keep the ordinary dirty flag: a later placement or light update still wins.
    @Inject(method="setDirty(Z)V",at=@At("RETURN"),require=0)
    private void cleavetime$retire(boolean player,CallbackInfo ci) {
        if (!RhongoRemesh.retiring()) return;
        var section=(SectionRenderDispatcher.RenderSection)(Object)this;
        if (RhongoRemesh.inspect(section.getOrigin(),!section.getCompiled().hasNoRenderableLayers())) {
            // This section lost blocks. Its pending job predates the packet.
            // Leave the actual rebuild dirty even if the old mesh was hidden.
            cancelTasks();
            return;
        }
        var surface=RhongoRemesh.surface(section.getOrigin());
        if (surface!=null) {
            // PrioritizeChunkUpdates.NONE ignores a player edit flag. Use the
            // same synchronous rebuild as vanilla on actual nearby edits.
            long started=System.nanoTime();
            section.compileSync(surface);
            section.setNotDirty();
            RhongoRemesh.charged(started);
            return;
        }
        if (!RhongoRemesh.retire(section.getOrigin())) return;
        long began=System.nanoTime();
        section.compileSync(new RenderRegionCache());
        RhongoRemesh.charged(began);
    }

    @Inject(method="rebuildSectionAsync",at=@At("HEAD"),cancellable=true,require=0)
    private void cleavetime$vacancy(SectionRenderDispatcher dispatcher,RenderRegionCache cache,CallbackInfo ci) {
        if (!RhongoRemesh.cutting()) return;
        var section=(SectionRenderDispatcher.RenderSection)(Object)this;
        if (!RhongoRemesh.vacant(section.getOrigin())) return;
        long began=System.nanoTime();
        dispatcher.rebuildSectionSync(section,cache);
        RhongoRemesh.charged(began);
        ci.cancel();
    }
}
