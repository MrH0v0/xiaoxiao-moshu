package dev.cleavetime.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.cleavetime.CleaveTime;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** The spindle and guard are fixed. Each faceted stone drum has its own turn and etched channels. */
final class EaRelic {
    static final double POMMEL = -.273;
    private static final double BLADE_ROOT = .296;
    private static final double BLADE_STRETCH = 1.82;
    static final double TIP = bladeHeight(1.601);
    private static final double ROOT_RADIUS = .115;
    private static final double WAIST_RADIUS = .108;
    private static final double POINT_RADIUS = .098;
    private static final int GROOVE_RED = 0x680d24;
    private static final int CORE_RED = 0xff512e;
    private static final int SIDES = 28;
    private static final double TAU = 2 * Math.PI;
    private static final RenderType SURFACE =
            RenderType.entityCutoutNoCull(CleaveTime.id("textures/item/ea_materials.png"));
    private static final RenderType LIT_CHANNELS =
            RenderType.entityTranslucentEmissive(CleaveTime.id("textures/effect/ea_surface.png"),false);
    private record Drum(List<Face> shell, List<Face> channels) {}
    private record Hilt(List<Face> body, List<Face> wings) {}
    private static final Hilt HILT = hilt();
    private static final Drum ROOT = drum(bladeHeight(.296), bladeHeight(.720), ROOT_RADIUS, .15, 0);
    private static final Drum WAIST = drum(bladeHeight(.729), bladeHeight(1.151), WAIST_RADIUS, -.21, 1);
    private static final Drum POINT = drum(bladeHeight(1.160), bladeHeight(1.555), POINT_RADIUS, .30, 2);

    private static double bladeHeight(double original) {
        return BLADE_ROOT + (original - BLADE_ROOT) * BLADE_STRETCH;
    }

    static double rotorRadius(int rotor) {
        return rotor==0?ROOT_RADIUS:rotor==1?WAIST_RADIUS:POINT_RADIUS;
    }
    static double rotorOrigin(int rotor) {
        return bladeHeight(.49+.43*rotor);
    }

    record Placement(Vec3 grip, Vec3 axis, Vec3 right, double scale) {
        Placement {
            axis = axis.normalize();
            right = right.subtract(axis.scale(right.dot(axis))).normalize();
        }

        Vec3 along(double distance) {
            return grip.add(axis.scale(distance * scale));
        }

        void apply(PoseStack poses) {
            Vec3 front = right.cross(axis);
            var basis = new Matrix3f(new Vector3f((float) right.x, (float) right.y, (float) right.z),
                    new Vector3f((float) axis.x, (float) axis.y, (float) axis.z),
                    new Vector3f((float) front.x, (float) front.y, (float) front.z));
            poses.translate(grip.x, grip.y, grip.z);
            poses.mulPose(new Quaternionf().setFromNormalized(basis));
            poses.scale((float) scale, (float) scale, (float) scale);
        }
    }

    private EaRelic() {}

    static void draw(PoseStack poses, MultiBufferSource buffers, int light, Placement at, double clip,
                     double rootTurn, double waistTurn, double pointTurn, double fire, boolean mirrorView) {
        drawUnsealing(poses,buffers,light,at,clip,clip,rootTurn,waistTurn,pointTurn,fire,mirrorView);
    }

    static void drawUnsealing(PoseStack poses, MultiBufferSource buffers, int light, Placement at, double clip,
                              double guardClip, double rootTurn, double waistTurn, double pointTurn, double fire,
                              boolean mirrorView) {
        poses.pushPose();
        at.apply(poses);
        if (mirrorView) poses.scale(-1, 1, 1);
        VertexConsumer ink = buffers.getBuffer(SURFACE);
        emit(HILT.body, ink, poses.last(), light, clip, fire);
        if (guardClip > POMMEL) emit(HILT.wings, ink, poses.last(), light, guardClip, fire);
        double waistHeat=Math.clamp((fire-.14)/.86,0,1), pointHeat=Math.clamp((fire-.30)/.70,0,1);
        spin(ROOT.shell, ink, poses, light, clip, rootTurn, fire);
        spin(WAIST.shell, ink, poses, light, clip, waistTurn, waistHeat);
        spin(POINT.shell, ink, poses, light, clip, pointTurn, pointHeat);
        // Stone reflects the scene; light from the exposed channels keeps its own red
        // even when the rotating cloud deck puts the entire relic in shadow.
        var channels=buffers.getBuffer(fire>0 ? LIT_CHANNELS : SURFACE);
        spin(ROOT.channels, channels, poses, light, clip, rootTurn, fire);
        spin(WAIST.channels, channels, poses, light, clip, waistTurn, waistHeat);
        spin(POINT.channels, channels, poses, light, clip, pointTurn, pointHeat);
        poses.popPose();
    }

    private static void spin(List<Face> faces, VertexConsumer ink, PoseStack poses, int light, double clip,
                             double angle, double fire) {
        poses.pushPose();
        poses.mulPose(Axis.YP.rotation((float) angle));
        emit(faces, ink, poses.last(), light, clip, fire);
        poses.popPose();
    }

    private enum Surface {
        METAL(0), GILT(0), ENAMEL(1), ROTOR(2), GROOVE(3), CORE(3);
        final int strip;
        Surface(int strip) { this.strip = strip; }
    }

    private record Face(Vec3[] corners, Vec3 normal, int color, Surface surface, double bottom, double top) {}

    private static void emit(List<Face> faces, VertexConsumer out, PoseStack.Pose pose, int light,
                             double clip, double fire) {
        double heat = fire * fire;
        // A narrow warm key and a broad, cool sky reflection on the actual rotating facet normals.
        // Transform those directions only once per spindle section.
        Matrix3f eyeNormals = RenderSystem.getModelViewMatrix().get3x3(new Matrix3f()).mul(pose.normal()).transpose();
        Vector3f highlight = eyeNormals.transform(new Vector3f(-.36f, .63f, .69f)).normalize();
        Vector3f sky = eyeNormals.transform(new Vector3f(.72f, .58f, .38f)).normalize();
        for (Face face : faces) {
            if (face.bottom() >= clip) continue;
            int glow = switch (face.surface()) {
                case METAL, ENAMEL -> 3;
                case GILT -> 11;
                case ROTOR -> 3;
                case GROOVE -> 8 + (int) (7 * fire);
                case CORE -> 8 + (int) (7 * heat);
            };
            int block = Math.max(LightTexture.block(light), glow);
            int packed = LightTexture.pack(block, LightTexture.sky(light));
            int color = switch (face.surface()) {
                case GILT -> {
                    Vec3 n=face.normal();
                    double shine=Math.max(0,n.x*highlight.x+n.y*highlight.y+n.z*highlight.z);
                    double stripe=Math.max(0,1-5.4*Math.abs(shine-.74));
                    int brass=blend(face.color(),0x845328,.42*(1-shine));
                    yield blend(brass,0xffefbd,.08+.82*stripe*stripe+.10*shine);
                }
                case METAL, ENAMEL, ROTOR -> {
                    Vec3 n = face.normal();
                    double key = Math.max(0, n.x * highlight.x + n.y * highlight.y + n.z * highlight.z);
                    double rim = Math.max(0, n.x * sky.x + n.y * sky.y + n.z * sky.z);
                    double lobe = key * key;
                    lobe *= lobe;
                    lobe *= lobe;
                    lobe *= lobe;
                    boolean stone = face.surface() == Surface.ROTOR;
                    boolean inlay = face.surface() == Surface.ENAMEL;
                    int base = blend(face.color(), stone ? 0x090b15 : inlay ? 0x072f39 : 0x523019,
                            stone ? .15 : .36 * (1 - key));
                    double horizon=Math.max(0,1-Math.abs(rim-.67)*(stone ? 4.7 : 6.0));
                    base = blend(base, stone ? 0x65738a : inlay ? 0x74a3b0 : 0xf6bd74,
                            .18*rim*rim + (stone ? .61 : .46)*horizon*horizon);
                    if(stone) base=blend(base,0x842c38,.21*heat*(1-rim)*(1-key));
                    yield blend(base, stone ? 0xcebdad : inlay ? 0xbdffed : 0xfff1c9,
                            lobe * (stone ? .56 : .92));
                }
                case GROOVE -> blend(face.color(), 0xff2941, fire);
                case CORE -> blend(0xb62c35, blend(face.color(), 0xffc590, .58), fire);
            };
            if (face.top() <= clip) {
                Vec3[] p = face.corners();
                quad(out, pose, packed, color, face, p[0], p[1], p[2], p[p.length - 1]);
            } else {
                List<Vec3> visible = clip(face.corners(), clip);
                for (int i = 2; i < visible.size(); i++) {
                    Vec3 end = visible.get(i);
                    quad(out, pose, packed, color, face, visible.getFirst(), visible.get(i - 1), end, end);
                }
            }
        }
    }

    private static List<Vec3> clip(Vec3[] corners, double y) {
        var visible = new ArrayList<Vec3>(5);
        Vec3 previous = corners[corners.length - 1];
        for (Vec3 next : corners) {
            if ((previous.y <= y) != (next.y <= y)) {
                visible.add(previous.lerp(next, (y - previous.y) / (next.y - previous.y)));
            }
            if (next.y <= y) visible.add(next);
            previous = next;
        }
        return visible;
    }

    private static int blend(int color, int other, double t) {
        int red = (int) ((color >> 16) * (1 - t) + (other >> 16) * t);
        int green = (int) ((color >> 8 & 255) * (1 - t) + (other >> 8 & 255) * t);
        int blue = (int) ((color & 255) * (1 - t) + (other & 255) * t);
        return red << 16 | green << 8 | blue;
    }

    private static void quad(VertexConsumer out, PoseStack.Pose pose, int light, int color, Face face,
                             Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        vertex(out, pose, light, color, face, a);
        vertex(out, pose, light, color, face, b);
        vertex(out, pose, light, color, face, c);
        vertex(out, pose, light, color, face, d);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, int light, int color, Face face, Vec3 p) {
        Vec3 normal = face.normal();
        // Object-space UVs keep the grain across adjacent bevels and clipped summon triangles.
        boolean longBlade = p.y > .66 || face.surface().strip >= 2;
        double lateral = Math.abs(normal.z) > Math.abs(normal.x) ? p.x : p.z;
        double uLocal = .5 + lateral * (longBlade ? 4.7 : 1.95);
        double vLocal = Math.abs(normal.y) > .86 ? .5 + (p.x + p.z) * 1.7
                : (p.y - POMMEL) / (longBlade ? TIP - POMMEL : .94);
        float u = (float)((face.surface().strip + Math.clamp(uLocal, .007, .993)) * .25);
        float v = (float)Math.clamp(1 - vLocal, .002, .998);
        out.addVertex(pose.pose(), (float) p.x, (float) p.y, (float) p.z)
                .setColor(0xff000000 | color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }

    private static void face(List<Face> mesh, int color, Vec3... corners) {
        face(mesh, color, Surface.METAL, corners);
    }

    private static void face(List<Face> mesh, int color, Surface surface, Vec3... corners) {
        Vec3 n = corners[1].subtract(corners[0]).cross(corners[2].subtract(corners[0])).normalize();
        double bottom = Double.POSITIVE_INFINITY;
        double top = Double.NEGATIVE_INFINITY;
        for (Vec3 p : corners) {
            bottom = Math.min(bottom, p.y);
            top = Math.max(top, p.y);
        }
        if (surface == Surface.CORE) {
            // The narrow channel floor only reaches pale incandescence in short pockets.
            // Bake these in drum coordinates so the hot spots turn with the stone.
            double phase = (bottom + top) * 7.4 + Math.atan2(n.z, n.x) * 3;
            double hot = Math.clamp((Math.cos(phase) - .82) / .18, 0, 1);
            color = blend(color, 0xff9d63, hot * hot);
        }
        mesh.add(new Face(corners, n, color, surface, bottom, top));
    }

    private static Hilt hilt() {
        var mesh = new ArrayList<Face>();
        tube(mesh, new double[][] {
            {-.227, .017}, {-.212, .035}, {-.195, .047}, {-.166, .041}, {-.149, .027},
            {-.068, .024}, {.052, .030}, {.087, .037}, {.102, .045}, {.123, .054}
        }, 0xa9773b);
        tube(mesh, new double[][] {{.078, .038}, {.085, .046}, {.096, .043}}, 0xe8bd72,Surface.GILT);
        tube(mesh, new double[][] {{-.181, .044}, {-.172, .047}, {-.160, .041}}, 0xce9d5e,Surface.GILT);
        // A dark grip between the two gold ferrules remains legible against the open vault.
        tube(mesh, new double[][] {{-.151,.032},{-.133,.037},{-.046,.033},{.053,.035},{.078,.038}},0x522d2b);
        for(int i=0;i<3;i++) {
            double y=-.120+i*.065;
            tube(mesh,new double[][] {{y,.036},{y+.004,.0385},{y+.010,.036}},0xcd9e5d,Surface.GILT);
        }
        // Narrow leaf-gold flutes follow the grip profile around all six bearings.
        // At least two polished edges turn toward the viewer from either hand.
        double[][] wrap={{-.154,.034},{-.132,.038},{-.046,.034},{.052,.036},{.078,.039}};
        for(int flute=0;flute<6;flute++) {
            double a=flute*TAU/6+.22;
            for(int row=1;row<wrap.length;row++) {
                double[] lo=wrap[row-1],hi=wrap[row];
                face(mesh,0xeac782,Surface.GILT,polar(lo[0],lo[1],a-.105),polar(hi[0],hi[1],a-.105),
                        polar(hi[0],hi[1],a+.105),polar(lo[0],lo[1],a+.105));
            }
        }
        tube(mesh, new double[][] {{.112, .064}, {.160, .078}, {.283, .064}, {.329, .057}}, 0x97642f);
        tube(mesh, new double[][] {{bladeHeight(.298), .060}, {bladeHeight(1.562), .060}}, 0x291920);
        collar(mesh, bladeHeight(.720), bladeHeight(.729), ROOT_RADIUS, WAIST_RADIUS);
        collar(mesh, bladeHeight(1.151), bladeHeight(1.160), WAIST_RADIUS, POINT_RADIUS);
        tube(mesh, new double[][] {{bladeHeight(1.549), POINT_RADIUS - .007}, {bladeHeight(1.557), POINT_RADIUS - .001},
                {bladeHeight(1.570), POINT_RADIUS - .002}, {bladeHeight(1.578), .064}}, 0xcc9d4f);
        tube(mesh, new double[][] {{bladeHeight(1.572), .061}, {bladeHeight(1.586), .047}, {TIP, .025}}, 0x511c29);

        for (int i = 0; i < SIDES; i++) {
            double a = TAU * i / SIDES, b = TAU * (i + 1) / SIDES;
            double ra = i % 2 == 0 ? .052 : .043;
            double rb = i % 2 == 0 ? .043 : .052;
            Vec3 bottomA = polar(POMMEL, ra, a), bottomB = polar(POMMEL, rb, b);
            Vec3 topA = polar(-.222, .018, a), topB = polar(-.222, .018, b);
            int silk = i % 2 == 0 ? 0xf4d997 : 0xcaa86c;
            face(mesh, silk, bottomA, topA, topB, bottomB);
            face(mesh, 0xa77847, bottomA, bottomB, new Vec3(0, POMMEL, 0));

            double start = -.200 + .013 * Math.sin(2 * a);
            double end = -.200 + .013 * Math.sin(2 * b);
            Vec3 spinA = polar(start, .0485, a), spinB = polar(end, .0485, b);
            face(mesh, 0x6d432d, spinA, spinA.add(0, .004, 0), spinB.add(0, .004, 0), spinB);
        }

        // Keep the same face order for normal drawing. During the draw from the vault,
        // the hand can take the shaft before the three overlapping guard plates clear the socket.
        int firstWing = mesh.size();
        // Rows define height, half span, depth, edge slope and lateral offset.
        double[][] rearPlate = {
            {.173, .130, .073, .041, -.070}, {.224, .143, .103, .048, -.056},
            {.290, .128, .118, .032, -.033}, {.374, .102, .123, .024, .006},
            {.464, .067, .108, .018, .079}, {.553, .039, .090, .008, .128},
            {.642, .003, .069, 0, .168}
        };
        double[][] frontPlate = {
            {.092, .132, .081, -.047, -.046}, {.145, .150, .112, -.046, -.034},
            {.211, .130, .127, -.034, -.014}, {.268, .105, .121, -.024, .012},
            {.329, .074, .106, -.014, .037}, {.394, .039, .089, -.006, .065},
            {.467, .003, .070, 0, .086}
        };
        double[][] heelPlate = {
            {.045, .164, .060, .070, .016}, {.101, .152, .084, .060, .022},
            {.158, .118, .093, .043, .031}, {.209, .074, .084, .024, .045},
            {.249, .012, .073, 0, .066}
        };
        double front = Math.PI / 2, rear = 3 * Math.PI / 2, heel = Math.PI * .91;
        shell(mesh, rear, rearPlate, 0xb58b47);
        shell(mesh, front, frontPlate, 0xd5aa58);
        shell(mesh, heel, heelPlate, 0xc39a58);
        inlay(mesh, rear, rearPlate, new double[][] {
            {.43, .43}, {.28, .51}, {.18, .68}, {.19, .64}, {.15, .60}, {.10, .46}, {.13, .13}
        }, 0x145260);
        inlay(mesh, rear, rearPlate, new double[][] {
            {-.48, -.48}, {-.60, -.38}, {-.60, -.23}, {-.55, -.17}, {-.37, -.14}, {-.19, -.09}, {-.12, -.12}
        }, 0x1c5366);
        inlay(mesh, front, frontPlate, new double[][] {
            {.45, .45}, {.37, .58}, {.23, .70}, {.16, .62}, {.16, .60}, {.09, .43}, {.11, .11}
        }, 0x145462);
        inlay(mesh, front, frontPlate, new double[][] {
            {-.29, -.29}, {-.65, -.34}, {-.56, -.22}, {-.47, -.17}, {-.39, -.15}, {-.22, -.09}, {-.09, -.09}
        }, 0x1b5364);
        inlay(mesh, front, frontPlate, new double[][] {
            {.45, .45}, {.42, .46}, {.34, .44}, {.26, .34}, {.21, .29}, {.142, .22}, {.11, .11}
        }, 0x5d9d9e);
        inlay(mesh, heel, heelPlate, new double[][] {
            {-.32, -.32}, {-.56, -.25}, {-.42, -.16}, {-.32, -.16}, {-.17, -.17}
        }, 0x18505c);
        return new Hilt(List.copyOf(mesh.subList(0,firstWing)), List.copyOf(mesh.subList(firstWing,mesh.size())));
    }

    private static Vec3 platePoint(double[] row, double angle, double u, double depth) {
        double span = Math.abs(u);
        double forward = row[2] + .018 * (1 - span) - .007 * Math.max(0, (span - .78) / .22) + depth;
        double lateral = row[4] + row[1] * u;
        return new Vec3(Math.cos(angle) * forward - Math.sin(angle) * lateral,
                row[0] + row[3] * u,
                Math.sin(angle) * forward + Math.cos(angle) * lateral);
    }

    private static void shell(List<Face> mesh, double angle, double[][] profile, int gold) {
        double[] edges = {-1, -.936, -.78, 0, .78, .936, 1};
        for (int i = 1; i < profile.length; i++) {
            double[] lower = profile[i - 1], upper = profile[i];
            for (int j = 1; j < edges.length; j++) {
                double a = edges[j - 1], b = edges[j];
                int tint = switch (j) {
                    case 1, 6 -> blend(gold, 0x67472d, .67);
                    case 2 -> blend(gold, 0xffdfa0, .65);
                    case 3 -> blend(gold, 0xce9d5c, .18);
                    case 4 -> blend(gold, 0x92612f, .21);
                    default -> blend(gold, 0xffd089, .47);
                };
                Vec3 p = platePoint(lower, angle, a, 0), q = platePoint(upper, angle, a, 0);
                Vec3 r = platePoint(upper, angle, b, 0), s = platePoint(lower, angle, b, 0);
                face(mesh, tint, p, q, r, s);
                face(mesh, blend(gold, 0x745132, .47), platePoint(lower, angle, b, -.011),
                        platePoint(upper, angle, b, -.011), platePoint(upper, angle, a, -.011),
                        platePoint(lower, angle, a, -.011));
            }
            for (double edge : new double[] {-1, 1}) {
                face(mesh, 0xb18650, platePoint(lower, angle, edge, -.011),
                        platePoint(upper, angle, edge, -.011), platePoint(upper, angle, edge, 0),
                        platePoint(lower, angle, edge, 0));
            }
        }
        double[] root = profile[0];
        double[] tip = profile[profile.length - 1];
        for (int j = 1; j < edges.length; j++) {
            double a = edges[j - 1], b = edges[j];
            face(mesh, 0xb18440, platePoint(root, angle, a, 0), platePoint(root, angle, b, 0),
                    platePoint(root, angle, b, -.011), platePoint(root, angle, a, -.011));
            face(mesh, 0xd7ae67, platePoint(tip, angle, a, 0), platePoint(tip, angle, a, -.011),
                    platePoint(tip, angle, b, -.011), platePoint(tip, angle, b, 0));
        }
    }

    private static void inlay(List<Face> mesh, double angle, double[][] rows, double[][] feathers, int tint) {
        for (int i = 1; i < rows.length; i++) {
            double[] lower = rows[i - 1], upper = rows[i];
            double[] a = feathers[i - 1], b = feathers[i];
            Vec3 p = platePoint(lower, angle, a[0], .0014), q = platePoint(upper, angle, b[0], .0014);
            Vec3 r = platePoint(upper, angle, b[1], .0014), s = platePoint(lower, angle, a[1], .0014);
            if (a[0] == a[1]) face(mesh, tint, Surface.ENAMEL, p, q, r);
            else if (b[0] == b[1]) face(mesh, tint, Surface.ENAMEL, p, q, s);
            else face(mesh, tint, Surface.ENAMEL, p, q, r, s);
            for (int side = 0; side < 2; side++) {
                int sign = side == 0 ? -1 : 1;
                double bevel = sign * .035;
                Vec3 wallA = platePoint(lower, angle, a[side], .002);
                Vec3 wallB = platePoint(upper, angle, b[side], .002);
                Vec3 lipA = platePoint(lower, angle, a[side] + bevel, .0065);
                Vec3 lipB = platePoint(upper, angle, b[side] + bevel, .0065);
                if (side == 0) face(mesh, 0x805333, lipA, lipB, wallB, wallA);
                else face(mesh, 0xefbe72, wallA, wallB, lipB, lipA);
            }
        }
    }

    private static void collar(List<Face> mesh, double bottom, double top, double lowerRadius, double upperRadius) {
        tube(mesh, new double[][] {{bottom - .004, lowerRadius - .010}, {bottom + .001, lowerRadius - .005},
                {top - .001, upperRadius - .005}, {top + .004, upperRadius - .010}}, 0x755047);
    }

    private static Drum drum(double bottom, double top, double radius, double turn, int index) {
        var mesh = new ArrayList<Face>();
        double lower = bottom + .008, upper = top - .008;
        double bevel = .004;
        for (int i = 0; i < SIDES; i++) {
            double a = turn + TAU * i / SIDES, b = turn + TAU * (i + 1) / SIDES;
            Vec3 lowA = polar(bottom, radius - bevel, a), lowB = polar(bottom, radius - bevel, b);
            Vec3 sideA = polar(lower, radius, a), sideB = polar(lower, radius, b);
            Vec3 endA = polar(upper, radius, a), endB = polar(upper, radius, b);
            Vec3 highA = polar(top, radius - bevel, a), highB = polar(top, radius - bevel, b);
            double facet = .5 + .32 * Math.cos(a * 3 + index) + .18 * Math.cos(a * 7 - index);
            int metal = blend(0x111624, 0x37323f, facet);
            int heel = blend(metal, 0x56333a, .50);
            int edge = blend(metal, 0xb1847b, .36 + .16 * facet);
            face(mesh, heel, lowA, sideA, sideB, lowB);
            face(mesh, metal, Surface.ROTOR, sideA, endA, endB, sideB);
            face(mesh, edge, endA, highA, highB, endB);
            face(mesh, 0x20131c, lowA, lowB, new Vec3(0, bottom, 0));
            face(mesh, 0x3a262f, highB, highA, new Vec3(0, top, 0));
        }
        double[][] path = switch (index) {
            case 0 -> new double[][] {
                {0,.024},{0,.22},{.136,.43},{.136,.58},{.024,.77},{.024,.976}
            };
            case 1 -> new double[][] {
                {0,.023},{.121,.205},{.121,.37},{-.019,.556},{-.019,.765},{.114,.976}
            };
            default -> new double[][] {
                {0,.025},{0,.184},{-.103,.355},{-.103,.48},{.109,.757},{.109,.977}
            };
        };
        var wrap = new DrumSkin(lower, upper, radius, turn);
        double[] bearings = {.025, .286, .528, .783};
        for (int i = 0; i < bearings.length; i++) {
            double angle = bearings[i] + index * .066;
            double lean = i % 2 == 0 ? 1 : .84;
            groove(mesh,wrap,offsetTrack(path,angle,lean,0,1),i%2==0?.0195:.014);
            // Forks are rooted at a real corner of the trunk. Each drum has a
            // different return circuit, visible when the next rotor counterturns.
            double u=lean*path[2][0],v=path[2][1];
            double[][] fork={{u,v},{u+.069,v+.067},{u+.069,v+.197},{u+.094,v+.224}};
            groove(mesh,wrap,offsetTrack(fork,angle,1,0,1),.0075);
            double[][] heel={{.035,.035},{.104,.106},{.104,.194}};
            groove(mesh,wrap,offsetTrack(heel,angle,1,0,1),.006);
        }
        var shell=new ArrayList<Face>();
        var channels=new ArrayList<Face>();
        for(Face f:mesh) {
            if(f.surface==Surface.CORE || f.surface==Surface.GROOVE) channels.add(f);
            else shell.add(f);
        }
        return new Drum(List.copyOf(shell),List.copyOf(channels));
    }

    private static double[][] offsetTrack(double[][] path, double bearing, double lean, double bottom, double length) {
        double[][] track = new double[path.length][2];
        for (int i = 0; i < path.length; i++) {
            track[i][0] = bearing + path[i][0] * lean;
            track[i][1] = bottom + path[i][1] * length;
        }
        return track;
    }

    private static void groove(List<Face> mesh, DrumSkin wrap, double[][] track, double width) {
        stroke(mesh, wrap, track, width + .0043, .0007, 0x100c13, Surface.ROTOR);
        stroke(mesh, wrap, track, width, .0013, GROOVE_RED, Surface.GROOVE);
        stroke(mesh, wrap, track, width * .69, .0019, CORE_RED, Surface.CORE);
    }

    private record Mark(double u, double v) {
        Mark shift(Mark offset, int sign) {
            return new Mark(u + sign * offset.u, v + sign * offset.v);
        }
    }

    private record DrumSkin(double bottom, double top, double radius, double turn) {
        Vec3 point(Mark mark, int sector, double offset) {
            double a = turn + TAU * sector / SIDES, b = turn + TAU * (sector + 1) / SIDES;
            double t = Math.clamp(mark.u * SIDES - sector, 0, 1);
            double height = bottom + (top - bottom) * Math.clamp(mark.v, 0, 1);
            return polar(height, radius + offset, a).lerp(polar(height, radius + offset, b), t);
        }

        Vec3 tangent(double[] a, double[] b) {
            return new Vec3((b[0] - a[0]) * TAU * radius, (b[1] - a[1]) * (top - bottom), 0).normalize();
        }

        Mark miter(Vec3 incoming, Vec3 outgoing, double width) {
            Vec3 n = new Vec3(-outgoing.y, outgoing.x, 0);
            Vec3 mean = incoming.add(outgoing).normalize();
            Vec3 edge = new Vec3(-mean.y, mean.x, 0);
            double reach = width / Math.max(.62, edge.dot(n));
            return new Mark(edge.x * reach / (TAU * radius), edge.y * reach / (top - bottom));
        }
    }

    private static void stroke(List<Face> mesh, DrumSkin wrap, double[][] track, double width,
                               double offset, int color, Surface surface) {
        int end = track.length - 1;
        Vec3 entry = wrap.tangent(track[0], track[1]);
        Vec3 exit = wrap.tangent(track[end - 1], track[end]);
        Mark[] edges = new Mark[track.length];
        for (int i = 0; i <= end; i++) {
            Vec3 incoming = i > 0 ? wrap.tangent(track[i - 1], track[i]) : entry;
            Vec3 outgoing = i < end ? wrap.tangent(track[i], track[i + 1]) : exit;
            edges[i] = wrap.miter(incoming, outgoing, width);
        }
        for (int i = 1; i <= end; i++) {
            Mark a = new Mark(track[i - 1][0], track[i - 1][1]);
            Mark b = new Mark(track[i][0], track[i][1]);
            List<Mark> strip = List.of(a.shift(edges[i - 1], -1), a.shift(edges[i - 1], 1),
                    b.shift(edges[i], 1), b.shift(edges[i], -1));
            int startSector = (int) Math.floor(strip.stream().mapToDouble(Mark::u).min().orElseThrow() * SIDES);
            int endSector = (int) Math.floor(strip.stream().mapToDouble(Mark::u).max().orElseThrow() * SIDES);
            for (int sector = startSector; sector <= endSector; sector++) {
                List<Mark> piece = angularClip(strip, (double) sector / SIDES, true);
                piece = angularClip(piece, (double) (sector + 1) / SIDES, false);
                if (piece.size() < 3) continue;
                Vec3 p = wrap.point(piece.getFirst(), sector, offset);
                for (int j = 2; j < piece.size(); j++) {
                    face(mesh, color, surface, p, wrap.point(piece.get(j - 1), sector, offset),
                            wrap.point(piece.get(j), sector, offset));
                }
            }
        }
    }

    private static List<Mark> angularClip(List<Mark> shape, double u, boolean right) {
        if (shape.isEmpty()) return shape;
        var result = new ArrayList<Mark>(5);
        Mark previous = shape.getLast();
        for (Mark next : shape) {
            boolean keep = right ? next.u >= u : next.u <= u;
            boolean keptPrevious = right ? previous.u >= u : previous.u <= u;
            if (keep != keptPrevious) {
                double t = (u - previous.u) / (next.u - previous.u);
                result.add(new Mark(u, previous.v + (next.v - previous.v) * t));
            }
            if (keep) result.add(next);
            previous = next;
        }
        return result;
    }

    private static void tube(List<Face> mesh, double[][] profile, int color) {
        tube(mesh,profile,color,Surface.METAL);
    }

    private static void tube(List<Face> mesh, double[][] profile, int color, Surface surface) {
        for (int i = 0; i < SIDES; i++) {
            double a = TAU * i / SIDES, b = TAU * (i + 1) / SIDES;
            int facet = blend(color, 0xecd08d, .07 + .11 * (.5 + .5 * Math.cos(a * 2)));
            for (int j = 1; j < profile.length; j++) {
                double[] bottom = profile[j - 1], top = profile[j];
                face(mesh, facet,surface,polar(bottom[0], bottom[1], a), polar(top[0], top[1], a),
                        polar(top[0], top[1], b), polar(bottom[0], bottom[1], b));
            }
            double[] bottom = profile[0], top = profile[profile.length - 1];
            face(mesh, blend(color, 0x3c2830, .35),
                    polar(bottom[0], bottom[1], a), polar(bottom[0], bottom[1], b), new Vec3(0, bottom[0], 0));
            face(mesh, blend(color, 0xf8cb85, .16),
                    polar(top[0], top[1], b), polar(top[0], top[1], a), new Vec3(0, top[0], 0));
        }
    }

    private static Vec3 polar(double y, double radius, double angle) {
        return new Vec3(Math.cos(angle) * radius, y, Math.sin(angle) * radius);
    }
}
