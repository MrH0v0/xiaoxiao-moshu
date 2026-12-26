package dev.cleavetime.client;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.vault.VaultTreasure;
import java.util.Locale;
import java.util.function.Function;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.core.Direction;
import net.minecraft.util.FastColor;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.IModelBuilder;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.geometry.SimpleUnbakedGeometry;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;

/** Bake once per resource reload. Held, framed, dropped and GUI stacks use ordinary item rendering. */
@EventBusSubscriber(modid = CleaveTime.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class VaultItemModel extends SimpleUnbakedGeometry<VaultItemModel> {
    private final VaultTreasure treasure;

    private VaultItemModel(VaultTreasure treasure) {
        this.treasure = treasure;
    }

    @SubscribeEvent
    public static void register(ModelEvent.RegisterGeometryLoaders event) {
        IGeometryLoader<VaultItemModel> loader = (json, context) -> new VaultItemModel(
                VaultTreasure.valueOf(GsonHelper.getAsString(json, "treasure").toUpperCase(Locale.ROOT)));
        event.register(CleaveTime.id("vault"), loader);
    }

    // Shadow and lit facets in VaultMetal material order, including the enamel and gilt edges.
    private static final int[] DARK = {0x51618b,0x9c4114,0x170e30,0x005664,0x800b2b,0x150e22,0x976b74,0x142365};
    private static final int[] LIGHT = {0xe0f9ff,0xffdc62,0x635ca6,0x48ffda,0xff4934,0x613440,0xffefd0,0x4cbfff};

    @Override
    protected void addQuads(IGeometryBakingContext context, IModelBuilder<?> model, ModelBaker baker,
                            Function<Material, TextureAtlasSprite> sprites, ModelState state) {
        var white = sprites.apply(context.getMaterial("metal"));
        var quad = new QuadBakingVertexConsumer();
        quad.setSprite(white);
        new VaultMetal(treasure, (a, b, c, d, material, band) -> {
            // Opposing diagonals also work at pointed ends, where two corners coincide.
            Vec3 normal = c.subtract(a).cross(d.subtract(b)).normalize();
            quad.setDirection(Direction.getNearest(normal.x, normal.y, normal.z));
            double light = .52 - normal.x * .85 + normal.y * .36 + Math.abs(normal.z) * .13;
            float shade = (float)Math.clamp(light, 0, 1);
            int color = switch (band) {
                case 1 -> switch (material) {
                    case 1, 6 -> 0x9d331f;
                    case 2 -> 0x47edf5;
                    default -> 0xffbd39;
                };
                case 3 -> FastColor.ARGB32.lerp(shade, 0xc16920, 0xfff5bd);
                default -> FastColor.ARGB32.lerp(shade, DARK[material], LIGHT[material]);
            };
            // On either face A/D lie towards the spine, B/C towards the cutting edge.
            int inner = switch (band) {
                case 1 -> FastColor.ARGB32.lerp(.52f, color, 0xfff4c3);
                case 3 -> FastColor.ARGB32.lerp(.56f, color, 0x6f321b);
                default -> color;
            };
            int outer = switch (band) {
                case 1 -> FastColor.ARGB32.lerp(.41f, color, 0x321025);
                case 3 -> FastColor.ARGB32.lerp(.76f, color, 0xfff6cf);
                default -> color;
            };
            vertex(quad, white, a, inner, normal, band);
            vertex(quad, white, b, outer, normal, band);
            vertex(quad, white, c, outer, normal, band);
            vertex(quad, white, d, inner, normal, band);
            model.addUnculledFace(quad.bakeQuad());
        }).draw();
    }

    private static void vertex(QuadBakingVertexConsumer quad, TextureAtlasSprite white, Vec3 point,
                               int color, Vec3 normal, int band) {
        if (band != 0) {
            // Broken highlights along the bevel and a cooler, darker reflection below the shoulder.
            double reflection = Math.sin(17 * point.y + 6 * point.x + 2 * normal.x);
            double strength = band == 3 ? .6 : .34;
            color = FastColor.ARGB32.lerp((float)(strength * Math.abs(reflection)),
                    color, reflection > 0 ? 0xfff9df : 0x281435);
        }
        quad.addVertex((float)point.x, (float)point.y, (float)point.z)
                .setUv(white.getU(.5f), white.getV(.5f))
                .setNormal((float)normal.x, (float)normal.y, (float)normal.z)
                .setColor(0xff000000 | color);
    }
}
