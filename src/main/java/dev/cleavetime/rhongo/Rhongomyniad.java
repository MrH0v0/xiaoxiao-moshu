package dev.cleavetime.rhongo;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.sword.SwordForm;
import dev.cleavetime.rhongo.RhongoSignal.Phase;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.phys.Vec3;

/** One instance alongside the player's other spell controls. Never keep a strong reference to the player. */
public final class Rhongomyniad {
    public static final int DRAW = 18, AIM = 42, HOLD = 40, OVER = 20;
    public static final int STAMP = 14, CALL = STAMP + 4, REVEAL = 34, MANIFEST = 68;
    public static final int CATCH=6, RETRIEVE=CATCH+STAMP, REPLANT=STAMP+6;
    public static final double HANDLE=1.47;
    public static final int DESCENT = 220, PIVOT = 13, FIRE = 20, BEAM = 34;
    public static int flight(int seals) { return seals==13 ? DESCENT : BEAM; }
    public static final int AFTERGLOW = 100, BEAM_WAKE = 28;
    /** Seed shared by the excavated fault lines and the heat left in them. */
    public static double faultPhase(BlockPos base) {
        return (base.getX()*.041+base.getZ()*.071)%(2*Math.PI);
    }
    // Gray starts at half of a full Excalibur. Each open ring adds 1/24 power.
    // Use the sword's charge, footprint and height laws, not a separate damage table.
    private static final SwordForm SWORD= SwordForm.EXCALIBUR;
    private static double armyHold(int seals) {
        double power=SWORD.power(SWORD.fullChargeTicks())*.5+seals/24.;
        return SWORD.chargeTicks+(power-1)*20/SwordForm.POWER_PER_SECOND;
    }
    public static double armyPower(int seals) { return SWORD.power(armyHold(seals)); }
    public static int reach(int seals) { return seals==13 ? 272 : (int)Math.ceil(SWORD.range(armyHold(seals))); }
    public static double bank(int seals) { return SWORD.pathWidth(armyHold(seals)); }
    public static double bankAt(int seals,double along,int headroom) {
        return Math.min(bank(seals)*(.58+.42*Math.clamp(along/12.,0,1)),Math.max(1,headroom*.64));
    }
    public static double armyDepth(int seals) { return SWORD.blastDepth*Math.sqrt(armyPower(seals)); }
    public static double armyCrown(int seals) { return .76*SWORD.blastRadius*Math.sqrt(armyPower(seals)); }

    /** The fixed-size vanilla sine table can skip whole columns at grazing incidence beyond 160 blocks. */
    public static Vec3 sight(float yaw,float pitch) {
        double a=Math.toRadians(yaw), b=Math.toRadians(pitch), d=Math.cos(b);
        return new Vec3(-Math.sin(a)*d,-Math.sin(b),Math.cos(a)*d);
    }

    // The siege footprint is independently bounded. A 15x Excalibur has a 180-block terminus.
    public static final int SIEGE_RADIUS=234;

    /** Collapse the footprint under a low roof. Prediction and collision share this bound. */
    public static double radius(int seals,int clearance) {
        return seals==13 ? Math.clamp(clearance*.5+.87*Math.max(0,clearance-40),3,SIEGE_RADIUS)
                : Math.clamp(clearance*.64,3,SWORD.blastRadius*armyPower(seals));
    }

    /** Horizontal burst: keep the footprint ahead of the casting hand. */
    public static double rearReach(Vec3 muzzle,double radius) {
        double run=muzzle.horizontalDistance();
        if (run<.01) return radius;
        return Math.min(radius,Math.abs(muzzle.y-.16)>.27*run ? run*.42 : Math.max(run*.20,run-2.6));
    }

    /** The true name follows a fully charged Excalibur, including future balance changes. */
    public static float damage(int seals) {
        if (seals<13) return (float)(SWORD.damage*armyPower(seals));
        var sword=SwordForm.EXCALIBUR;
        return (float)(1.30*sword.damage*sword.power(sword.fullChargeTicks()));
    }

    /** Keep the 14-tick flight and close-range snap. A city-length ray used to
     * expose 100 blocks in its first tick. Distribute that work along the beam
     * instead of delaying the terrain behind it. See armyFront in the shader. */
    public static double beamReach(double t,double length) {
        t=Math.clamp(t,0,1);
        double exponent=Math.clamp(420/Math.max(.01,length),1,8);
        return .81*(1-Math.pow(1-t,exponent))+.19*t;
    }

    static double frontAt(int age,double length) {
        return beamReach((double)(age-FIRE)/(BEAM-FIRE),length);
    }

    public static double beamWidth(int seals) {
        return SWORD.radius*armyPower(seals);
    }

    /** Open the wide army beam in front of both cameras, without moving the barrel towards either one. */
    public static double aperture(double distance) {
        double u=Math.clamp(distance/26.,0,1);
        return .026+.974*u*u*(3-2*u);
    }

    private static final int WINDOW = 14;
    private static final Vec3 FORWARD = new Vec3(0,0,1);
    private int rings, combo, sequence, age, stageAge, cooldown, chainEnds, recovery, attackSlot, attackingMount;
    private int pendingSide;
    private boolean pendingForward;
    private int mount = -1, height, spent;
    private long lastSwing, commandUntil;
    private double straight;
    private float durabilityAtPress;
    private boolean couched, hit, dirty, visible, manifested, openSky, spoken;
    private Vec3 planted, socket;
    private Vec3 facing = FORWARD, lastRider, lane, previousTipRoot;
    private LanceMove move = LanceMove.REST;
    private Phase phase = Phase.IDLE;
    private BlockPos base;
    // World-space muzzle at release. Later attacks may change facing while the beam is in flight.
    private Vec3 launch;
    private RhongoSignal.Contact contact;
    private LanceCrater surveyed;
    private final ArrayDeque<LanceCrater> cuts = new ArrayDeque<>();
    private final Set<Integer> heardFront = new HashSet<>();
    // Separate from melee. A later thrust can overlap the released beam.
    private final Set<Integer> pierced=new HashSet<>();
    private final Set<Integer> touched = new HashSet<>(), viewers = new HashSet<>();

    public void inherit(Rhongomyniad previous) {
        rings = previous.rings;
        spoken = previous.spoken;
        cooldown = previous.cooldown;
        commandUntil = previous.commandUntil;
    }

    public boolean channeling() { return phase == Phase.PROJECT || phase == Phase.MANIFEST
            || phase == Phase.TAKE || phase == Phase.REPLANT || phase == Phase.AIM || phase == Phase.LOCK; }
    public boolean needsItem() { return phase == Phase.PROJECT && stageAge == DRAW - 1; }
    public boolean wounded(ServerPlayer player) {
        return channeling() && player.getHealth() + player.getAbsorptionAmount() < durabilityAtPress;
    }

    private void stage(Phase next) {
        phase = next;
        if (next!=Phase.FALL) surveyed=null;
        stageAge = 0;
        dirty = true;
        if (next == Phase.IDLE) {
            base = null; planted = launch = null; pierced.clear(); heardFront.clear(); height = spent = 0; openSky=false;
            if (!manifested) socket=null;
        }
    }
    private void breakChain() {
        if (combo != 0) dirty = true;
        combo = chainEnds = 0;
    }
    private void sound(ServerPlayer p, SoundEvent sound, float pitch) {
        play(p,p.position(),sound,.85f,pitch);
    }
    private void play(ServerPlayer p, Vec3 location, SoundEvent sound, float gain, float pitch) {
        // Let the planting strike ring out before the voice starts.
        // Lower only this weapon in that player's mix. A bystander still
        // needs the full positional attack and warning, including on horseback.
        boolean speaking=p.serverLevel().getGameTime()<commandUntil;
        p.serverLevel().playSound(speaking?p:null,location.x,location.y,location.z,sound,SoundSource.PLAYERS,gain,pitch);
        if (speaking) {
            p.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound),
                    SoundSource.PLAYERS,location.x,location.y,location.z,gain*.29f,pitch,p.getRandom().nextLong()));
        }
    }
    private static void hint(ServerPlayer p, String key) {
        p.displayClientMessage(Component.translatable("hud.cleavetime.rhongo_" + key), true);
    }

    public boolean press(ServerPlayer p, boolean empty) {
        if (recovery > 0 || move != LanceMove.REST || channeling()) return false;
        if (!empty && (cooldown > 0 || phase != Phase.IDLE)) { hint(p,"cooldown"); return false; }
        if (empty && phase != Phase.IDLE) return false;
        boolean summon = !empty && rings == 13 && !manifested;
        boolean replant = !empty && manifested && socket==null;
        if ((summon || replant) && !new LanceGround(p).footing(feet(p))) { hint(p,"footing"); return false; }
        breakChain();
        durabilityAtPress = p.getHealth() + p.getAbsorptionAmount();
        stage(empty ? Phase.PROJECT : summon ? Phase.MANIFEST : replant ? Phase.REPLANT : Phase.AIM);
        if (empty) sound(p,CleaveTime.RHONGO_DRAW.get(),1);
        else if (summon || replant) sound(p,CleaveTime.RHONGO_TURN.get(),replant?1.12f:1);
        else if (manifested) sound(p,CleaveTime.RHONGO_CALL.get(),1);
        else sound(p,CleaveTime.RHONGO_COIL.get(),.88f);
        return true;
    }
    public void interrupt() {
        if (channeling()) {
            if (phase == Phase.LOCK) recovery = 10;
            if (phase == Phase.TAKE && stageAge>=CATCH) socket=null;
            stage(Phase.IDLE);
        }
        if (move != LanceMove.REST) finish(false);
        breakChain();
    }
    private static LivingEntity footing(LivingEntity p) {
        return p.getVehicle() instanceof AbstractHorse horse ? horse : p;
    }
    private static Vec3 feet(ServerPlayer p) {
        return footing(p).position();
    }
    static Vec3 offset(LivingEntity p,float yaw) {
        return new Vec3(p.isCrouching()?-.413:-.087,0,.857).yRot((float)-Math.toRadians(yaw)).scale(p.getScale());
    }
    /** Only for the wind-up. The server clips and publishes the actual socket on contact. */
    public static Vec3 predictSocket(LivingEntity actor,float partial) {
        return footing(actor).getPosition(partial).add(offset(actor,actor.getViewYRot(partial)));
    }

    public void release(ServerPlayer p) {
        // Releasing after contact neither cancels the reveal nor commits the noble phantasm.
        if (phase == Phase.TAKE || phase == Phase.MANIFEST && stageAge >= STAMP) return;
        if (phase != Phase.LOCK || stageAge > HOLD) { interrupt(); return; }
        var ground = new LanceGround(p);
        // Removing a roof must never turn a small warning into an unannounced town-wide strike.
        height = Math.min(height,ground.height(base));
        if (height < 4) { hint(p,"blocked"); interrupt(); return; }
        openSky &= ground.openSky(base,height);
        if (rings < 13) {
            launch = root(p);
            if (!ground.clearShot(launch, base, rings)) { hint(p,"lane"); interrupt(); return; }
        }
        cooldown = (rings==13 ? DESCENT+24 : 120) + (stageAge>=OVER ? 0 : 20);
        pierced.clear();
        spent = rings;
        spoken = false;
        rings = 0;
        manifested = false;
        lastSwing = -1; // Only a post-release strike can interrupt the caster's follow-through.
        stage(Phase.FALL);
        if (spent == 13) {
            sound(p,CleaveTime.RHONGO_RELEASE_ANCHOR.get(),1);
            at(p,CleaveTime.RHONGO_CLOUD.get(),1);
        } else sound(p,CleaveTime.RHONGO_PIVOT.get(),1);
    }

    private void at(ServerPlayer p, SoundEvent sound, float pitch) {
        play(p,Vec3.atBottomCenterOf(base.above()),sound,.99f,pitch);
    }

    // Send exactly once to each listener as the wave reaches them. A player
    // who walks back across the moving front must not hear a second report.
    private void pressure(ServerPlayer owner) {
        Vec3 at=Vec3.atBottomCenterOf(base.above());
        double r=radius(spent,height);
        long seed=owner.getRandom().nextLong();
        for (ServerPlayer listener:owner.serverLevel().players()) {
            if (heardFront.contains(listener.getId()) || listener.distanceToSqr(at)>516*516) continue;
            double distance=Math.hypot(listener.getX()-at.x,listener.getZ()-at.z);
            if (stageAge<RhongoSignal.echoTick(distance,r)) continue;
            heardFront.add(listener.getId());
            listener.connection.send(new ClientboundSoundPacket(
                    BuiltInRegistries.SOUND_EVENT.wrapAsHolder(CleaveTime.RHONGO_ECHO.get()),
                    SoundSource.PLAYERS,at.x,at.y,at.z,.99f,1,seed));
        }
    }

    private void advanceTower(ServerPlayer p, boolean held) {
        stageAge++;
        switch (phase) {
            case PROJECT -> {
                if (stageAge == 8) sound(p,CleaveTime.RHONGO_WEAVE.get(),1);
                // A single press can only materialise the projection. A long hold
                // can never run on into either the beam or the planting ritual.
                if (stageAge >= DRAW) stage(Phase.IDLE);
            }
            case TAKE -> {
                if (!held || p.isUsingItem() || horse(p)!=attackingMount
                        || stageAge<=CATCH && !new LanceGround(p).withinGrasp(socket)) {
                    if (stageAge<=CATCH) stage(Phase.IDLE);
                    else interrupt();
                    break;
                }
                if (stageAge==CATCH) {
                    dirty=true;
                    play(p,socket,CleaveTime.RHONGO_TURN.get(),.49f,1.32f);
                }
                if (stageAge>=RETRIEVE) {
                    socket=null;
                    stage(Phase.IDLE);
                    swing(p,pendingSide,pendingForward);
                }
            }
            case MANIFEST, REPLANT -> {
                if (!held) { interrupt(); break; }
                if (stageAge >= STAMP) {
                    var at = feet(p);
                    if (planted == null) planted = at;
                    if (planted.distanceToSqr(at) > .75*.75 || !new LanceGround(p).footing(at)) {
                        hint(p,"footing");
                        interrupt();
                        break;
                    }
                }
                if (stageAge == STAMP) {
                    socket=new LanceGround(p).socket(planted);
                    if (socket==null) { hint(p,"footing"); interrupt(); break; }
                    dirty=true;
                    facing=sight(p.getYRot(),0);
                    sound(p,CleaveTime.RHONGO_SET.get(),1);
                }
                if (stageAge >= STAMP && !new LanceGround(p).footing(socket)) {
                    hint(p,"footing"); interrupt(); break;
                }
                if (phase==Phase.REPLANT) {
                    if (stageAge>=REPLANT) {
                        stage(Phase.AIM);
                        sound(p,CleaveTime.RHONGO_CALL.get(),1);
                    }
                    break;
                }
                if (stageAge == CALL && !spoken) {
                    // A real, still-supported contact, never just the thirteenth hit.
                    spoken = true;
                    commandUntil = p.serverLevel().getGameTime()+64;
                    p.connection.send(new ClientboundSoundEntityPacket(
                            BuiltInRegistries.SOUND_EVENT.wrapAsHolder(CleaveTime.RHONGO_FULL.get()),
                            SoundSource.PLAYERS,p,1,1,p.getRandom().nextLong()));
                }
                if (stageAge == STAMP+6) sound(p,CleaveTime.RHONGO_INTAKE.get(),1);
                if (stageAge == REVEAL) sound(p,CleaveTime.RHONGO_ADVENT.get(),1);
                if (stageAge >= MANIFEST) {
                    manifested = true;
                    stage(Phase.IDLE);
                }
            }
            case AIM -> {
                if (rings==13) {
                    if (stageAge==14) sound(p,CleaveTime.RHONGO_ANCHOR.get(),1);
                    if (stageAge==30) sound(p,CleaveTime.RHONGO_SURGE.get(),1);
                } else {
                    if (stageAge==12) sound(p,CleaveTime.RHONGO_SURGE.get(),1.14f);
                    if (stageAge==29) sound(p,CleaveTime.RHONGO_COIL.get(),1.17f);
                }
                if (stageAge < AIM) break;
                var ground = new LanceGround(p);
                base = ground.pick(reach(rings));
                if (base == null || (height = ground.height(base)) < 4) {
                    hint(p,base == null ? "miss" : "blocked");
                    interrupt();
                    break;
                }
                openSky = rings==13 && ground.openSky(base,height);
                stage(Phase.LOCK);
                sound(p,CleaveTime.RHONGO_LOCK.get(),rings==13 ? .84f : 1.12f);
            }
            case LOCK -> {
                if (stageAge > HOLD || !new LanceGround(p).loaded(base)) interrupt();
            }
            case FALL -> {
                var ground = new LanceGround(p,surveyed==null?null:surveyed.cover());
                if (!ground.loaded(base)) { stage(Phase.IDLE); break; }
                if (launch != null && !ground.clearShot(launch,base,spent)) {
                    at(p,CleaveTime.RHONGO_SHATTER.get(),1.12f);
                    stage(Phase.IDLE);
                    break;
                }
                // The caster may already have stepped away. Keep the discharge at the frozen muzzle.
                if (spent < 13 && stageAge==FIRE) {
                    play(p,launch,CleaveTime.RHONGO_STREAM.get(),.98f,1);
                    surveyed=LanceCrater.begin(p,base,height,spent,launch);
                }
                if (spent == 13) {
                    if (stageAge==DESCENT-120) surveyed=LanceCrater.begin(p,base,height,spent,socket);
                    if (surveyed!=null) surveyed.survey(8);
                    if (stageAge==40) at(p,CleaveTime.RHONGO_GYRE.get(),.86f);
                    if (stageAge==92) at(p,CleaveTime.RHONGO_GYRE.get(),.99f);
                    if (stageAge==144) at(p,CleaveTime.RHONGO_GYRE.get(),1.13f);
                    if (stageAge==DESCENT-26) at(p,CleaveTime.RHONGO_PLUNGE.get(),1);
                }
                if (launch!=null && stageAge>FIRE && !ground.pierce(launch,base,spent,height,stageAge,pierced)) {
                    at(p,CleaveTime.RHONGO_SHATTER.get(),.85f);
                    stage(Phase.IDLE);
                    break;
                }
                if (stageAge < flight(spent)) {
                    // Pierce the intact strip first. A ward or a new obstacle cancels
                    // this strip and everything ahead of it, never the wake behind it.
                    if (launch!=null && stageAge>FIRE && surveyed!=null) surveyed.follow(p,stageAge);
                    break;
                }
                height = Math.min(height,ground.height(base));
                openSky &= ground.openSky(base,height);
                if (height < 4 || !ground.impact(base, height, spent, pierced, launch)) {
                    at(p,CleaveTime.RHONGO_SHATTER.get(),.85f);
                    stage(Phase.IDLE);
                    break;
                }
                var cut=surveyed!=null && surveyed.matches(p.serverLevel(),height) && p.serverLevel().mayInteract(p,base)
                        ? surveyed : LanceCrater.begin(p,base,height,spent,spent==13?socket:launch);
                if (cut!=null) {
                    // The last lit strip may extend beyond a cave-sized blast.
                    // Do not enqueue that part behind the expanding terminal ring.
                    if (launch!=null) cut.follow(p,stageAge);
                    cuts.add(cut);
                }
                at(p,spent==13 ? CleaveTime.RHONGO_IMPACT.get() : CleaveTime.RHONGO_SPLINTER.get(),1);
                stage(Phase.FLASH);
            }
            case FLASH -> {
                if (spent==13 && stageAge>=3 && stageAge<=36) pressure(p);
                if (stageAge >= (spent==13 ? AFTERGLOW : BEAM_WAKE)) stage(Phase.IDLE);
            }
            default -> { }
        }
    }

    /** A queued attack claims the channel only while the wielder takes the lance out of the ground. */
    public boolean attack(ServerPlayer p, int side, boolean forward) {
        if (move != LanceMove.REST || recovery > 0 || channeling() || p.isUsingItem()) return false;
        if (p.getVehicle() != null && !(p.getVehicle() instanceof AbstractHorse)) return false;
        if (manifested && socket!=null) {
            if (!new LanceGround(p).withinGrasp(socket)) { hint(p,"approach"); return false; }
            breakChain();
            pendingSide=side;
            pendingForward=forward;
            durabilityAtPress=p.getHealth()+p.getAbsorptionAmount();
            attackingMount=horse(p);
            stage(Phase.TAKE);
            sync(p,true);
            return true;
        }
        swing(p,side,forward);
        return false;
    }

    private void swing(ServerPlayer p,int side,boolean forward) {
        // After manual payment, an accepted new projection replaces the old afterimage.
        if (spent==13 && (phase==Phase.FALL || phase==Phase.FLASH)) socket=null;
        if (attackSlot != p.getInventory().selected || horse(p) != attackingMount) breakChain();
        move = LanceMove.choose(rings, combo, side, forward, couched && mount == horse(p));
        sequence++;
        lastSwing = p.serverLevel().getGameTime();
        contact = null;
        touched.clear();
        hit = false;
        age = 0;
        attackingMount = horse(p);
        attackSlot = p.getInventory().selected;
        facing = p.getLookAngle().normalize();
        previousTipRoot = root(p);
        if (move == LanceMove.CHARGE) { straight = 0; couched = false; }
        play(p,p.position(),CleaveTime.RHONGO_DRAWBACK.get(),.39f,
                (move == LanceMove.EXTRA || move == LanceMove.HEAVY ? .88f : 1.09f) * variation(0));
        dirty = true;
        sync(p, true);
    }

    private static int horse(ServerPlayer p) {
        return p.getVehicle() instanceof AbstractHorse h ? h.getId() : -1;
    }
    private static Vec3 root(ServerPlayer p) {
        return p.getEyePosition().add(0, p.getVehicle() == null ? -.18 : -.85, 0);
    }
    private void ride(ServerPlayer p, boolean held) {
        int id = horse(p);
        boolean before = couched;
        if (!held || id < 0 || id != mount) {
            if (mount != id) breakChain();
            mount = id;
            lane = null;
            straight = 0;
            couched = false;
        } else if (lastRider != null) {
            Vec3 step = p.position().subtract(lastRider).multiply(1,0,1);
            Vec3 look = p.getLookAngle().multiply(1,0,1).normalize();
            double d = step.length();
            var course = step.normalize();
            if (d < .04 || d > 2.5 || course.dot(look) < .87) {
                lane = null;
                straight = 0;
            } else {
                if (lane == null || lane.dot(course) < .94) { lane = course; straight = 0; }
                straight += d;
            }
            couched = straight >= 3 && move == LanceMove.REST && !channeling();
        }
        lastRider = p.position();
        if (couched != before) {
            dirty = true;
            if (couched) sound(p,CleaveTime.RHONGO_LATCH.get(),.75f);
        }
    }

    private void connect(ServerPlayer p) {
        if (hit) return;
        hit = true;
        if (rings < 13) {
            rings++;
            // Seal thirteen arms the ritual. Voice belongs to the planted weapon.
            if (rings == 4 || rings == 7) hint(p,"open" + rings);
        }
        dirty = true;
    }

    private void finish(boolean connected) {
        recovery = move.recovery();
        if (!connected || move == LanceMove.EXTRA || combo == 2 && rings < 13) breakChain();
        else {
            combo++;
            chainEnds = recovery + WINDOW;
        }
        move = LanceMove.REST;
        touched.clear();
        dirty = true;
    }

    private float variation(int beat) {
        return .94f + Math.floorMod(sequence*5 + beat*3, 11) * .012f;
    }
    // A miss still moves air. Only the contact test below can add stone or flesh.
    private void air(ServerPlayer p, int i) {
        boolean sweep = move==LanceMove.LEFT || move==LanceMove.RIGHT || move==LanceMove.EXTRA && (i==0 || i==1 || i==3);
        float pitch = switch (move) {
            case EXTRA -> switch (i) {
                case 0 -> .91f;
                case 1 -> 1.22f;
                case 2 -> 1.41f;
                case 3 -> .79f;
                default -> .7f;
            };
            case CHARGE, HEAVY -> .82f;
            case CHASE -> 1.38f-i*.13f;
            default -> i==0 ? 1 : 1.27f;
        };
        float gain = move==LanceMove.CHASE && i<2 ? .47f : move==LanceMove.EXTRA && i==4 ? .93f : .68f;
        play(p,p.position(),sweep ? CleaveTime.RHONGO_SWEEP.get() : CleaveTime.RHONGO_THRUST.get(),gain,pitch*variation(i));
    }
    private void strike(ServerPlayer p, boolean held) {
        if (!held || attackSlot != p.getInventory().selected || horse(p) != attackingMount || p.isUsingItem()) {
            finish(false);
            return;
        }
        int lead = move.beat(++age + 1);
        if (lead >= 0 && move != LanceMove.CHARGE) air(p,lead);
        int i = move.beat(age);
        if (i < 0) return;
        Vec3 start = root(p);
        Vec3 dir = facing.yRot((float)Math.toRadians(move.yaw(i)));
        boolean charge = move == LanceMove.CHARGE;
        if (charge && (lane == null || p.getLookAngle().dot(facing) < .85 ||
                start.distanceToSqr(previousTipRoot) > 9 || start.subtract(previousTipRoot).dot(facing) <= .01)) {
            finish(false);
            return;
        }
        if (charge && i==0) air(p,i);
        var ground = new LanceGround(p);
        double width = (move == LanceMove.LEFT || move == LanceMove.RIGHT) && i == 0 ? .44 : .12;
        Vec3 end = start.add(dir.scale(move.reach(i)));
        var strike = ground.thrust(charge ? previousTipRoot : start, end, width, move.damage, touched);
        previousTipRoot = start;
        if (strike.result() != LanceGround.Result.MISS) {
            boolean blocked = strike.result() == LanceGround.Result.STOP;
            contact = new RhongoSignal.Contact(i, p.serverLevel().getGameTime(), strike.point(), blocked);
            dirty = true;
            if (!blocked) connect(p);
            var at = strike.point();
            boolean heavy = move==LanceMove.HEAVY || move==LanceMove.CHARGE || move==LanceMove.EXTRA && i==4;
            var sample = blocked ? CleaveTime.RHONGO_METAL : heavy ? CleaveTime.RHONGO_CRUSH : CleaveTime.RHONGO_STRIKE;
            play(p,at,sample.get(),blocked ? .74f : heavy ? .79f : .61f, (heavy ? .94f : 1+i*.024f)*variation(i+1));
        }
        if (strike.result() == LanceGround.Result.STOP || charge && hit || age == move.last()) finish(hit);
    }

    public void tick(ServerPlayer p, boolean held) {
        if (!p.isAlive() || p.isRemoved() || p.isSpectator()) { leave(p); return; }
        if (recovery > 0) recovery--;
        if (cooldown > 0) cooldown--;
        if (!held || attackSlot != p.getInventory().selected || move == LanceMove.REST && chainEnds > 0 && --chainEnds == 0) breakChain();
        ride(p, held);
        if (move != LanceMove.REST) strike(p, held);
        if (manifested && socket!=null && (phase!=Phase.TAKE || stageAge<CATCH) && (feet(p).distanceToSqr(socket)>16*16
                || !new LanceGround(p).footing(socket))) {
            // A broken support dissolves the anchor in place, without paying the seals.
            manifested=false;
            socket=null;
            if (channeling()) interrupt();
            dirty=true;
        }
        if (phase != Phase.IDLE) advanceTower(p, held);
        if (!cuts.isEmpty() && cuts.peek().advance(p)) cuts.remove();
        sync(p, held || manifested || phase != Phase.IDLE);
    }

    public RhongoSignal snapshot(ServerPlayer p) {
        long now = p.serverLevel().getGameTime();
        return new RhongoSignal(p.getId(), now, rings, combo, now + chainEnds, couched, sequence, move,
                move == LanceMove.REST ? lastSwing : now - age, facing, phase, now - stageAge, base, height, spent, now + cooldown,
                contact != null && (now-contact.tick()<10 || contact.blocked() && recovery>0) ? contact : null,
                launch == null ? null : launch.subtract(Vec3.atBottomCenterOf(base.above())), manifested, socket, openSky);
    }

    private void sync(ServerPlayer p, boolean active) {
        if (!active && !visible && !dirty) return;
        long now = p.serverLevel().getGameTime();
        boolean send = dirty || visible != active || (now + p.getId()) % 30 == 0;
        visible = active;
        dirty = false;
        if (!send && base == null) return;
        RhongoSignal signal = null;
        int sight=base!=null && (spent==13 || rings==13 && phase==Phase.LOCK) ? 640 : 384;
        for (ServerPlayer viewer : p.serverLevel().players()) {
            boolean near = active && (viewer == p || viewer.distanceToSqr(p) < 96*96
                    || base != null && viewer.distanceToSqr(Vec3.atCenterOf(base)) < sight*sight);
            boolean changed = near ? viewers.add(viewer.getId()) : viewers.remove(viewer.getId());
            if (changed || near && send) {
                if (signal == null) signal = snapshot(p);
                signal.send(viewer);
            }
        }
        if (!active) viewers.clear();
        else if (send) viewers.removeIf(id -> p.serverLevel().getEntity(id) == null);
    }

    public void leave(ServerPlayer p) {
        cuts.clear();
        socket=null; manifested=false;
        if (!visible && !dirty && phase == Phase.IDLE) return;
        interrupt();
        stage(Phase.IDLE);
        sync(p, false);
    }
}
