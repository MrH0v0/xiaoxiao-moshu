package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.ea.EaCast;
import dev.cleavetime.ea.EaRift;
import dev.cleavetime.ea.EaSignal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** The low wind and the cloud ceiling share the caster's vertical, world-space axis. */
final class EaCasterClouds {
    static final int MAX_FIELDS = 4;
    static final int RELEASE_END = EaCast.IGNITION_TICKS + EaRift.BEAM_END + 3;
    private static final int CANCEL_END = 12;
    record Field(Vec3 center, double time, double charge, double cover, double stored, double seed,
                 double deck, Vec3 outlet, double flight) {}
    private record Cast(int actor, long start) {}
    private record Held(Field field, double lastSeen) {}
    private static final Map<Cast, Held> held = new HashMap<>();
    private static ClientLevel level;

    static void clear() {
        held.clear();
        level = null;
    }

    static List<Field> sample(ClientLevel world, Vec3 eye, double now, float partial) {
        if (level != world) { clear(); level = world; }
        var active = new HashMap<Integer, Field>();
        for (Player player : world.players()) {
            if (!player.isAlive() || player.isSpectator() || player.isInvisible()) continue;
            var hold = EaSignal.held(world, player.getId());
            if (hold == null) continue;
            Vec3 center = player.getEyePosition(partial);
            if (center.distanceToSqr(eye) > 240 * 240) continue;
            double age = now - hold.started();
            Field field = field(world, hold, center, now, age, 1);
            if (field.charge <= 0 && field.cover <= 0) continue;
            held.put(new Cast(hold.actor(), hold.started()), new Held(field, now));
            active.put(hold.actor(), field);
        }
        for (var signal : EaSignal.releases(world)) {
            double since = now - signal.started();
            if (since < 0 || since >= RELEASE_END) continue;
            held.remove(new Cast(signal.actor(), signal.started() - signal.chargedTicks()));
            if (!(world.getEntity(signal.actor()) instanceof Player actor) || !actor.isAlive()
                    || actor.isInvisible() || actor.isSpectator()) continue;
            Vec3 center = actor.getEyePosition(partial);
            if (center.distanceToSqr(eye) > 240 * 240) continue;
            double flight = since - EaCast.IGNITION_TICKS;
            // The first wave parts the wind. The revolving cloud eye stays open while the rotor feeds.
            double fade = (1 - .08 * smooth(flight / 22.)) * (1 - smooth((since - RELEASE_END + 20.) / 20.));
            active.merge(signal.actor(), field(world, signal, center, now, signal.chargedTicks(), fade), EaCasterClouds::overlap);
        }
        var iter = held.entrySet().iterator();
        while (iter.hasNext()) {
            var entry = iter.next();
            Held memory = entry.getValue();
            var actor = world.getEntity(entry.getKey().actor);
            double elapsed = now - memory.lastSeen;
            if (actor == null || !actor.isAlive() || actor.isInvisible() || actor.isSpectator()
                    || elapsed < 0 || elapsed >= CANCEL_END) { iter.remove(); continue; }
            var current = EaSignal.held(world, entry.getKey().actor);
            if (current != null && current.started() == entry.getKey().start) continue;
            double fade = 1 - smooth(elapsed / CANCEL_END);
            Field f = memory.field;
            Vec3 center = actor.getEyePosition(partial);
            active.merge(entry.getKey().actor, new Field(center, now, f.charge * fade, f.cover * fade, f.stored,
                    f.seed, f.deck + f.center.y - center.y, Vec3.ZERO, 0), EaCasterClouds::overlap);
        }
        var fields = new ArrayList<>(active.values());
        fields.sort(Comparator.comparingDouble(f -> f.center.distanceToSqr(eye)));
        if (fields.size() > MAX_FIELDS) fields.subList(MAX_FIELDS, fields.size()).clear();
        return fields;
    }

    private static Field overlap(Field a, Field b) {
        return new Field(a.center, a.time, Math.max(a.charge,b.charge), Math.max(a.cover,b.cover),
                Math.max(a.stored,b.stored), a.seed, a.deck, a.outlet.lengthSqr()>b.outlet.lengthSqr() ? a.outlet : b.outlet,
                Math.max(a.flight,b.flight));
    }

    private static Field field(ClientLevel world, EaSignal cast, Vec3 center, double now, double charged, double fade) {
        double begin = cast.summoning() ? EaTreasury.LIFT+5 : 0;
        double wind = smooth((charged - begin) / (.77 * (cast.readyTicks() - begin)));
        double cloudStart = cast.summoning() ? EaTreasury.GRASP - 14 : 3;
        double cover = smooth((charged - cloudStart) / (cast.readyTicks() - cloudStart));
        float cloudY = world.effects().getCloudHeight();
        BlockPos pos = BlockPos.containing(center);
        if (!Float.isFinite(cloudY) || !world.dimensionType().hasSkyLight() || !world.hasChunkAt(pos)
                || !world.canSeeSky(pos)) cover = 0;
        // The same actor always has one rotating phase, even when the next charge overlaps the previous tail.
        double stored=EaCast.overdrive(cast.powerAt(charged));
        double releaseAge=now-cast.started();
        double collapse=cast.stage()==EaSignal.Stage.RELEASE
                ? smooth((releaseAge-2)/6.)*(1-smooth((releaseAge-10)/5.)) : 0;
        wind *= (.50+.50*stored)*(1-.25*collapse);
        cover *= .55+.45*stored;
        Vec3 outlet=cast.stage()==EaSignal.Stage.RELEASE
                ? cast.direction().scale(.60*smooth((releaseAge-2)/5.)
                +.40*smooth((releaseAge-EaCast.IGNITION_TICKS+1)/8.)) : Vec3.ZERO;
        return new Field(center, now, wind * fade, cover * fade, stored, cast.actor() * 2.41,
                Float.isFinite(cloudY) ? cloudY - center.y : 0, outlet,
                cast.stage()==EaSignal.Stage.RELEASE ? Math.max(0,releaseAge-EaCast.IGNITION_TICKS) : 0);
    }

    // Each bank covers only a sector. The cross-section rolls from a trailing skirt over
    // the illuminated crest and back under the leading lip.
    private record Bank(double angle, double arc, double near, double far, double y, double rise,
                        double width, double rate, int tone) {}
    private static final Bank[] BANKS = {
            new Bank(.4,3.74,12,30,6,8,10,.026,239),
            new Bank(3.68,3.55,15,38,-4,-2,13,.023,208),
            new Bank(1.70,3.81,30,64,12,17,21,.019,147),
            new Bank(4.96,4.20,31,70,-6,4,20,.020,121),
            new Bank(.44,4.06,55,88,19,24,31,.015,67),
            new Bank(3.58,3.88,48,99,-7,4,29,.016,89),
            new Bank(1.38,3.98,76,118,26,30,36,.011,43),
            new Bank(4.73,3.45,78,124,-9,4,32,.012,71),
            new Bank(2.91,3.64,70,165,29,19,57,.009,54),
            new Bank(5.83,3.82,87,177,21,26,55,.010,77),
    };
    private static final int RIBS = 9;
    private record Sector(Field field, Bank bank, double distance) {}

    static void draw(VertexConsumer out, List<Field> fields, Vec3 eye) {
        var sectors = new ArrayList<Sector>(fields.size() * BANKS.length);
        for (Field f : fields) {
            for (Bank b : BANKS) {
                if (f.charge < .009) continue;
                Vec3 mid = station(f, b, .5, .5);
                sectors.add(new Sector(f, b, mid.distanceToSqr(eye)));
            }
        }
        sectors.sort(Comparator.comparingDouble(Sector::distance).reversed());
        for (Sector sector : sectors) {
            Field f = sector.field;
            Bank b = sector.bank;
            double phase = f.time * .062 + f.seed + b.angle;
            int rgb = ((int)(127.5 + 127.5 * Math.cos(phase)) << 16)
                    | ((int)(127.5 + 127.5 * Math.sin(phase)) << 8) | b.tone;
            // The open-air bank carries the mass. These thinner filaments describe its rolling surface.
            // Let the eye of the storm stay clear for an observer inside the near banks.
            double opacity = f.charge * (.77 + .22*smooth((eye.distanceTo(f.center)-6)/23.));
            Vec3 windOrigin=f.center.subtract(eye), heading=f.outlet.normalize();
            double cut=f.outlet.length();
            int steps = sector.distance < 160 * 160 ? 48 : 36;
            Vec3[] prev = new Vec3[RIBS], next = new Vec3[RIBS];
            int[] oldColor=new int[RIBS],newColor=new int[RIBS];
            for (int i = 0; i <= steps; i++) {
                double u = (double)i / steps;
                for (int k = 0; k < RIBS; k++) {
                    next[k] = station(f, b, u, (double)k / (RIBS - 1)).subtract(eye);
                    Vec3 local=next[k].subtract(windOrigin);
                    newColor[k]=rgb | (int)(255*opacity*clearance(local, heading, cut)) << 24;
                }
                if (i > 0) {
                    float u0 = (float)(i - 1) / steps, u1 = (float)u;
                    for (int j = 0; j < RIBS - 1; j++) {
                        float v0 = (float)j / (RIBS - 1);
                        float v1 = v0 + 1f / (RIBS - 1);
                        vertex(out, prev[j], u0, v0, oldColor[j]);
                        vertex(out, next[j], u1, v0, newColor[j]);
                        vertex(out, next[j+1], u1, v1, newColor[j+1]);
                        vertex(out, prev[j+1], u0, v1, oldColor[j+1]);
                    }
                }
                Vec3[] swap = prev; prev = next; next = swap;
                int[] shades=oldColor;oldColor=newColor;newColor=shades;
            }
            if (b.tone >= 120) {
                drawWake(out, f, b, eye, heading, cut, rgb);
                drawMotes(out, f, b, eye, heading, cut, rgb);
            }
        }
    }

    private static double clearance(Vec3 local, Vec3 heading, double cut) {
        if (cut == 0) return 1;
        double along=Math.max(0,local.dot(heading));
        double gap=Math.sqrt(Math.max(0,local.lengthSqr()-along*along));
        return 1-cut*smooth((11+.58*along-gap)/(6+.27*along))*smooth(along/6);
    }

    // A thin trail peels off the lee side of each of the four inner banks. Both ends
    // belong to the moving bank; the suspended droplets and the lip share its world motion.
    private static void drawWake(VertexConsumer out, Field f, Bank b, Vec3 eye, Vec3 heading, double cut, int rgb) {
        Vec3 lastLo=null, lastHi=null;
        int lastColor=0;
        int steps=40;
        for (int i=0;i<=steps;i++) {
            float u=(float)i/steps;
            double arc=Math.sin(Math.PI*u);
            Vec3 bank=station(f,b,.09+.84*u,.23);
            Vec3 radial=bank.subtract(f.center).multiply(1,0,1).normalize();
            double curl=Math.sin(6.9*u+b.angle-.036*f.time);
            Vec3 split=radial.scale(-b.width*.09*arc).add(0,b.width*arc*(.16+.10*curl),0);
            Vec3 center=bank.add(split);
            Vec3 rib=radial.scale(.58+.37*curl).add(0,.72-.35*curl,0)
                    .scale(b.width*arc*(.049+.055*f.stored));
            Vec3 lo=center.subtract(rib).subtract(eye), hi=center.add(rib).subtract(eye);
            int rgba=rgb | (int)(249*f.charge*arc*clearance(center.subtract(f.center),heading,cut)) << 24;
            if (i>0) {
                float prev=(float)(i-1)/steps;
                vertex(out,lastLo,prev,3,lastColor); vertex(out,lo,u,3,rgba);
                vertex(out,hi,u,4,rgba); vertex(out,lastHi,prev,4,lastColor);
            }
            lastLo=lo; lastHi=hi; lastColor=rgba;
        }
    }

    // Small packets shear off the breaking edge and drift inward. Their world-space
    // tangents determine the streak direction even when a spectator turns around.
    private static void drawMotes(VertexConsumer out, Field f, Bank b, Vec3 eye, Vec3 heading, double cut, int rgb) {
        double pressure=f.charge*(.24+.76*f.stored);
        for (int group=0;group<3;group++) {
            double phase=group/3. + b.angle*.73 - f.time*(.0017+.00023*group);
            for (int j=0;j<8;j++) {
                double seed=17.13*group+4.73*j+b.angle;
                double lane=phase+.045*Math.sin(6.1*seed);
                lane-=Math.floor(lane);
                double fade=smooth(lane/.085)*smooth((1-lane)/.085);
                double u=.07+.86*lane;
                Vec3 lip=station(f,b,u,.22);
                Vec3 radial=lip.subtract(f.center).multiply(1,0,1).normalize();
                double peel=.35+.65*Math.sin(Math.PI*u);
                Vec3 at=lip.add(radial.scale(-peel*b.width*(.05+.20*Math.cos(seed*1.21))))
                        .add(0,peel*b.width*(.19+.17*Math.sin(seed)+.065*Math.cos(f.time*.027+seed)),0);
                Vec3 pos=at.subtract(eye), sight=pos.normalize();
                Vec3 tangent=new Vec3(-radial.z,.18*Math.sin(11*u+seed),radial.x);
                Vec3 across=sight.cross(tangent).normalize();
                if (across.lengthSqr()<.5) continue;
                Vec3 along=across.cross(sight);
                double size=(.041+.046*(1+Math.sin(seed*2.7)))*(.76+.39*f.stored)
                        +Math.min(.085,.00065*pos.length());
                Vec3 width=across.scale(size), trail=along.scale(size*(1.4+.85*(1+Math.cos(seed))));
                double glint=.63+.37*Math.sin(f.time*.041+seed*2.1);
                int color=rgb | (int)(255*pressure*fade*glint*clearance(at.subtract(f.center),heading,cut)) << 24;
                Vec3 tail=pos.subtract(trail), nose=pos.add(trail);
                vertex(out,tail.subtract(width),0,5,color); vertex(out,nose.subtract(width),1,5,color);
                vertex(out,nose.add(width),1,6,color); vertex(out,tail.add(width),0,6,color);
            }
        }
    }

    private static Vec3 station(Field f, Bank b, double u, double v) {
        double t = f.time, seed = f.seed + b.angle;
        double wave = Math.sin(5.2*u-.029*t+seed)+.28*Math.sin(12.1*u+.026*t-seed);
        double arch = Math.sin(Math.PI * u);
        // The trailing skirts still reach the horizon as the leading lips pass inward over the caster.
        double pressure = f.charge*(.50+.50*f.stored);
        double radius = (b.near + (b.far - b.near)*u + .09*b.width*wave)
                * (1.65-.68*f.charge-.29*f.stored*f.charge + .38*pressure*u*u);
        double breadth = (.026+.974*Math.pow(arch,.72))*b.width*(1+.14*wave)*(1+.38*pressure);
        // Delay by the undisturbed distance of each bank. The inner lip folds up
        // first, then the gust reaches the high deck and leaves a wake downwind.
        double arrival = f.flight - radius / (3.4 + 2.7*f.stored);
        double crest = pressure*smooth(arrival/4.5)*(1-smooth((arrival-5.)/16.));
        double wake = pressure*smooth(arrival/14.)*(1-smooth((arrival-73.)/32.));
        double roll = (.36+.34*pressure)*Math.sin(u*6.2-t*.033+seed) - .65*crest;
        double bend = -1.04+3.05*v+roll;
        // Tighten the radius without unwinding the bank. Both tips must still
        // overlap the next sector at full pressure, even seen from the side.
        double angle = b.angle + f.seed + t*b.rate + b.arc*u + pressure*(1.03+.43*u) + .036*wave
                + arch*(.15+.11*pressure)*Math.sin(bend) + .23*crest + .35*wake;
        double r = Math.max(7.2,radius + breadth*(1.39*(v-.50)+.52*Math.cos(bend)));
        double rise=.19*b.width*wave+breadth*((.78+.17*pressure)*Math.sin(bend)-.29*(v-.5));
        double y;
        if(b.y>0) {
            double duct=3.0+.052*radius;
            double height=b.y+b.rise*u+rise-8.5*pressure;
            y=duct+3.*Math.log1p(Math.exp((height-duct)/3.));
        } else {
            // Let the windward lip climb back over the ground. Clamping the whole
            // front below eye level flattened it into a razor-thin line from the side.
            double breaking=Math.sin(u*Math.PI)*(.5+.5*Math.sin(7.6*u-.022*t+seed));
            y=.54*b.y+b.rise*u+.69*rise+.16*b.width*breaking;
        }
        double cos=Math.cos(angle), sin=Math.sin(angle);
        double outflow=smooth(.38+.62*(cos*f.outlet.x+sin*f.outlet.z));
        r += (5.5+.21*b.width)*crest + (3.+7.*outflow)*wake;
        y += (b.y>0 ? 1 : -.46)*((4.+.22*b.width)*crest + outflow*5.*wake);
        return f.center.add(r*cos, y, r*sin);
    }
    private static void vertex(VertexConsumer out, Vec3 p, float u, float v, int rgba) {
        out.addVertex((float)p.x, (float)p.y, (float)p.z).setUv(u,v).setColor(rgba);
    }
    static double smooth(double t) {
        t = Math.clamp(t, 0, 1);
        return t*t*(3-2*t);
    }
}
