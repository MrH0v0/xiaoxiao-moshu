package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.cleave.CleaveEffects;
import dev.cleavetime.cleave.FlyingStructure;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = "cleavetime", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class StructureRenderer extends EntityRenderer<FlyingStructure> {
    private final Map<BlockState,BlockEntity> chestModels = new HashMap<>();
    private ClientLevel chestLevel;

    public StructureRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(CleaveTime.ASSEMBLY.get(), StructureRenderer::new);
    }

    @Override
    public ResourceLocation getTextureLocation(FlyingStructure entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }

    @Override
    public void render(FlyingStructure entity, float yaw, float partialTick, PoseStack poses,
                       MultiBufferSource buffers, int light) {
        Minecraft game = Minecraft.getInstance();
        var blocks = game.getBlockRenderer();
        if (chestLevel != game.level) {
            chestModels.clear();
            chestLevel = game.level;
        }
        entity.getRenderBlocks().forEach((offset, state) -> {
            BlockPos position = entity.blockPosition().offset(offset);
            int blockLight = LevelRenderer.getLightColor(entity.level(), state, position);
            poses.pushPose();
            poses.translate(offset.getX(), offset.getY(), offset.getZ());
            if (state.getBlock() instanceof AbstractChestBlock<?> chest) {
                BlockEntity model = chestModels.computeIfAbsent(state,key -> {
                    // Outside build height the chest renderer uses this model's state and cannot
                    // accidentally pair its lid or lighting with a real, stationary chest.
                    BlockEntity be = chest.newBlockEntity(new BlockPos(0,chestLevel.getMaxBuildHeight()+1,0),key);
                    be.setLevel(chestLevel);
                    return be;
                });
                game.getBlockEntityRenderDispatcher().renderItem(model,poses,buffers,blockLight,OverlayTexture.NO_OVERLAY);
            } else {
                blocks.renderSingleBlock(state, poses, buffers, blockLight, OverlayTexture.NO_OVERLAY);
            }
            poses.popPose();
        });
        super.render(entity, yaw, partialTick, poses, buffers, light);
    }

    private static final class Flash {
        final ClientLevel level;
        final CleaveEffects.Blade blade;
        long impactDraw=-1;
        long revealDraw=-1;
        long inscriptionAge=-1;

        Flash(ClientLevel level,CleaveEffects.Blade blade) {
            this.level=level;
            this.blade=blade;
        }

        long age(long now) {
            if(impactDraw<0)return 0;
            if(revealDraw<0) {
                if(this==casterFlash ? CasterImpact.isHoldingContact(blade.contact(),now)
                        : now-impactDraw<WorldSlash.REVEAL)return 0;
                return WorldSlash.REVEAL;
            }
            return WorldSlash.REVEAL+now-revealDraw;
        }
    }
    private static Flash casterFlash;
    private static final ArrayDeque<Flash> flashes = new ArrayDeque<>();

    public static void showBlade(CleaveEffects.Blade blade) {
        Flash flash=new Flash(Minecraft.getInstance().level,blade);
        if (blade.casterImpact()) {
            casterFlash=flash;
            var d=blade.disc();
            if(d!=null && d.sky()) {
                Vec3 half=d.right().scale(d.radius());
                CasterImpact.strike(d.center().subtract(half),d.center().add(half),blade.contact(),true);
            } else CasterImpact.strike(blade.start(),blade.end(),blade.contact(),false);
        }
        // A single stroke can deliver twelve independently clipped segments before the next draw.
        if (flashes.size()>=2*dev.cleavetime.net.SpellNet.MAX_STROKE_POINTS) {
            var it=flashes.iterator();
            while(it.hasNext())if(it.next()!=casterFlash){it.remove();break;}
        }
        flashes.addLast(flash);
    }

    @EventBusSubscriber(modid="cleavetime",value=Dist.CLIENT)
    public static final class WorldEffects {
        @SubscribeEvent
        public static void render(RenderLevelStageEvent event) {
            if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || flashes.isEmpty()) return;
            Minecraft game = Minecraft.getInstance();
            long now = Util.getMillis();
            var batch = game.renderBuffers().bufferSource();
            VertexConsumer vertices = batch.getBuffer(RenderType.debugQuads());
            Matrix4f pose = event.getPoseStack().last().pose();
            Vec3 camera = event.getCamera().getPosition();
            Flash confirmed=null, opening=null;
            for (var it=flashes.iterator();it.hasNext();) {
                Flash flash=it.next();
                flash.inscriptionAge=-1;
                if(flash.level!=game.level) { if(flash==casterFlash)casterFlash=null; it.remove();continue; }
                // A fast reply can arrive before the very first local swing frame.
                if(flash==casterFlash && flash.impactDraw<0 && StaffControls.needsSwingFrame())continue;
                long age=flash.age(now);
                CleaveEffects.Blade blade=flash.blade;
                if(blade.disc()!=null && blade.disc().sky() && age>WorldSlash.REVEAL)
                    age=WorldSlash.REVEAL+(age-WorldSlash.REVEAL)/3;
                if(age>=(blade.lips().isEmpty()?WorldSlash.DURATION:560)) { if(flash==casterFlash)casterFlash=null; it.remove();continue; }
                if (age < WorldSlash.DURATION && WorldSlash.draw(vertices,pose,blade,camera,age)) {
                    flash.inscriptionAge=age;
                    if(flash.impactDraw<0) {
                        flash.impactDraw=now;
                        if(flash==casterFlash)confirmed=flash;
                    } else if(age>=WorldSlash.REVEAL && flash.revealDraw<0) {
                        flash.revealDraw=now;
                        if(flash==casterFlash)opening=flash;
                    }
                }
                if (!blade.lips().isEmpty()) WorldSlash.drawLips(vertices,pose,blade,camera,age);
            }
            batch.endBatch(RenderType.debugQuads());
            if(!flashes.isEmpty()) {
                var type=SlashInscription.Texture.TYPE;
                var sink=SlashInscription.textured(batch.getBuffer(type),pose);
                boolean fullMarks=game.options.particles().get()!=net.minecraft.client.ParticleStatus.MINIMAL;
                for(Flash flash:flashes) if(flash.inscriptionAge>=0)
                    SlashInscription.world(flash.blade,camera,flash.inscriptionAge,fullMarks,sink);
                batch.endBatch(type);
            }
            if(confirmed!=null)CasterImpact.contactDrawn(confirmed.blade.contact());
            if(opening!=null)CasterImpact.revealDrawn(opening.blade.contact());
        }
    }
}
