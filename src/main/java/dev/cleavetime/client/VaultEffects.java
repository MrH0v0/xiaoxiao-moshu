package dev.cleavetime.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.vault.HeavenChain;
import dev.cleavetime.vault.VaultCast;
import dev.cleavetime.vault.VaultPattern;
import dev.cleavetime.vault.VaultPattern.Frame;
import dev.cleavetime.vault.VaultPattern.Shot;
import dev.cleavetime.vault.VaultTreasure;
import dev.cleavetime.vault.VaultGesture;
import dev.cleavetime.vault.VaultSignal;
import dev.cleavetime.vault.VaultSignal.Stage;
import dev.cleavetime.vault.VaultSignal.Surface;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

import static dev.cleavetime.vault.VaultPattern.noise;
import static dev.cleavetime.vault.VaultPattern.tangent;

@EventBusSubscriber(modid=CleaveTime.ID, value=Dist.CLIENT)
public final class VaultEffects {
    private static ShaderInstance shader;
    private static VaultSignal localBank;
    private static int localDoors;

    static int ready(Player player) {
        return localBank != null && localBank == VaultSignal.held(player.getId()) ? localDoors : 0;
    }

    @EventBusSubscriber(modid=CleaveTime.ID, value=Dist.CLIENT, bus=EventBusSubscriber.Bus.MOD)
    public static final class Shaders {
        @SubscribeEvent public static void register(RegisterShadersEvent e) throws IOException {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), CleaveTime.id("vault"),
                    DefaultVertexFormat.POSITION_TEX_COLOR), s -> shader = s);
        }
    }

    private static double ease(double t) {
        double u = Math.clamp(t,0,1);
        return u*u*(3-2*u);
    }

    /** The casting gesture is shared by the first person skin and the remote player model. */
    static double[] gesture(Player player, float partial) {
        double now = player.level().getGameTime() + (double)partial;
        var held = VaultSignal.held(player.getId());
        if (held != null) {
            double age = now-held.opened();
            if (held.stage()==Stage.AIM_CHAIN) return new double[]{ease(age/4),.08*Math.sin(age*.43)};
            if (held.canopy()) return new double[]{ease(age/8),-.35*ease(age/24)};
            double pulse = Math.max(0, Math.sin((age-13)*Math.PI/2));
            return new double[]{ease((age+.5)/5), age > 13 ? .22*pulse : 0};
        }
        var link=VaultSignal.tether(player.getId());
        if (link!=null && now-link.start()>=0 && now-link.start()<14) {
            double age=now-link.start();
            return new double[]{1-ease((age-7)/7),.97*ease(age/3)-1.52*ease((age-5)/3)};
        }
        for (var v : VaultSignal.waves().reversed()) {
            if (v.actor()!=player.getId() || v.stage().detached() || v.stage()!=Stage.SALVO && !v.canopy()) continue;
            double age = now-v.stamp();
            if (v.canopy() && age>=0 && age<39)
                return new double[]{1-ease((age-30)/9),.58+.34*Math.cos(.61*age)};
            if (age < 0 || age > 15) return null;
            double drive = age - (v.shots().isEmpty() ? 0 : v.shots().getFirst().delay());
            return new double[]{ease((now-v.opened()+.5)/5)*(1-ease((age-6)/9)),
                    ease((drive+1.7)/2.4)*(1-ease((drive-1)/6))};
        }
        return null;
    }

    @SubscribeEvent public static void camera(ViewportEvent.ComputeCameraAngles event) {
        var mc = Minecraft.getInstance();
        if (mc.level==null || mc.player==null || event.getCamera().getEntity()!=mc.player) return;
        double scale = mc.options.damageTiltStrength().get();
        if (scale<=0) return;
        double now = mc.level.getGameTime()+event.getPartialTick();
        double pitch=0, roll=0;
        for (var v : VaultSignal.waves()) {
            if (v.actor()!=mc.player.getId() || v.stage().detached() || v.shots().isEmpty()) continue;
            double t = now-v.stamp()-v.shots().getFirst().delay();
            if (v.canopy()) t-=t>=20 ? 20 : t>=8 ? 8 : 0;
            if (t<0 || t>16) continue;
            double amp = v.canopy()?1.18:v.stage()==Stage.FLANK ? .25 : .49 + .84*v.shots().size()/VaultPattern.SIZE;
            pitch -= amp*Math.sin(2.26*t)*Math.exp(-.46*t);
            roll += amp*.46*Math.sin(t*1.53)*Math.exp(-.31*t);
        }
        event.setPitch(event.getPitch()+(float)(scale*pitch));
        event.setRoll(event.getRoll()+(float)(scale*roll));
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        // Vanilla clouds would paint over luminous surfaces drawn with particles.
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_WEATHER || shader==null) return;
        var mc=Minecraft.getInstance();
        if (mc.level==null) return;
        VaultSignal.bind(mc.level);
        boolean hand=mc.level.players().stream().anyMatch(VaultEffects::opening);
        if (!hand && VaultSignal.waves().isEmpty() && !VaultSignal.banks().iterator().hasNext()
                && !VaultSignal.tethers().iterator().hasNext() && !VaultSignal.stations().iterator().hasNext()
                && !VaultSignal.retiring().iterator().hasNext() && !VaultGesture.hasMarks()) return;
        var pass = new VaultEffects(event);
        for (var v : VaultSignal.banks()) pass.bank(v,0);
        for (var v : VaultSignal.stations()) pass.station(v,0);
        for (var v : VaultSignal.retiring()) pass.station(v,ease((pass.now-v.stamp())/6));
        for (var v : VaultSignal.waves()) {
            if (v.stage()==Stage.CANCEL) pass.bank(v,pass.now-v.stamp());
            else {
                VaultSky sky=null;
                if (v.horizon()!=null && pass.now-v.stamp()<=67) {
                    sky=new VaultSky(v.horizon(),pass.now-v.opened(),pass.now-v.stamp());
                    pass.skies.add(sky);
                }
                for (var s : v.shots()) {
                    if (sky!=null) sky.admit(s.slot());
                    pass.project(v,s);
                }
            }
        }
        for (var t:VaultSignal.tethers()) pass.tether(t);
        if (hand || !pass.items.isEmpty() || !pass.chains.isEmpty() || !pass.skies.isEmpty() || VaultGesture.hasMarks()) pass.draw();
    }

    private record Item(Shot shot, Vec3 gate, Vec3 tip, double length, double age, double flight,
                        double fade, VaultSignal.Hit hit, double landed, VaultTreasure featured) {}
    private final RenderLevelStageEvent event;
    private final Vec3 eye, across, up;
    private final float partial;
    private final double now;
    private final List<VaultSky> skies=new ArrayList<>();
    private final List<Item> items = new ArrayList<>();
    private BufferBuilder out;
    private double nearImpactGain = 1;
    private double skyImpactGain = 1;
    private final VaultGold gold=new VaultGold(this::enamel);
    private final VaultGold.Budget budget=new VaultGold.Budget();

    private void enamel(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int rgb,double alpha,boolean glow) {
        int color=rgb | (int)(Math.clamp(alpha,0,1)*255)<<24;
        int u=glow?36:32;
        vertex(a,u,0,color); vertex(b,u,0,color); vertex(c,u,0,color); vertex(d,u,0,color);
    }

    private static boolean opening(Player owner) {
        var event=VaultGesture.active(owner.getId());
        if (event==null) return false;
        return switch (event.kind()) {
            case DRAW, STOW, STOW_OFFHAND -> true;
            default -> false;
        };
    }

    private void hands() {
        var mc=Minecraft.getInstance();
        int left=8;
        for (var player:mc.level.players()) {
            if (!opening(player) || player.position().distanceToSqr(eye)>48*48) continue;
            var state=VaultHands.state(player,partial);
            if (state==null || state.action()!=VaultMotion.Action.DRAW && state.action()!=VaultMotion.Action.STOW)
                continue;
            boolean first=player==mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
            float yaw=net.minecraft.util.Mth.rotLerp(partial,player.yBodyRotO,player.yBodyRot);
            var foot=player.getPosition(partial).subtract(eye);
            if (player.isCrouching()) foot=foot.add(0,-player.getScale()/8,0);
            transfer(state.frame(),state.weapon(),state.action(),state.age(),foot,yaw,player.getScale(),first);
            if (--left==0) break;
        }
    }

    private Vec3 cameraPoint(Vec3 point) {
        return across.scale(point.x).add(up.scale(point.y)).add(across.cross(up).scale(point.z));
    }

    private void transfer(VaultMotion.Frame f,VaultTreasure w,VaultMotion.Action action,double age,
                          Vec3 feet,float yaw,float scale,boolean first) {
        if (f.opening()<=.005) return;
        Vec3 center, normal;
        double r;
        var lens=first?VaultGrip.view(w,f):null;
        if (first) {
            Vec3 mouth=lens.mouth(f);
            center=cameraPoint(mouth);
            normal=cameraPoint(lens.normal());
            r=(.233+.031*(1-VaultMotion.ramp(f.transferTick(),5.6,9)))*Math.abs(mouth.z);
        } else {
            Vec3 offset=EaStance.feetOffset(f.gate().scale(1./16),yaw,scale);
            center=feet.add(offset);
            normal=EaStance.feetOffset(f.gate().add(f.outward()).scale(1./16),yaw,scale).subtract(offset).normalize();
            r=.81*scale;
        }
        double t=f.transferTick();
        double swell=VaultMotion.ramp(t,3.8,5.3)*(1-VaultMotion.ramp(t,5.3,8.85));
        double a=age*1.81;
        double size=r*f.opening()*(1+.10*swell);
        double gain=f.opening()*(first?.78:1);
        double phase=poolPhase(a,0);
        Vec3 x=tangent(normal);
        pool(center,normal,x,size,a,-10,gain,phase,.29+.31*swell,.24*swell,w,true,true);
        flare(center,size*(1.04+.39*swell),gain*(.08+.38*swell),.59);
        if (t>5.41 && t<11.78) {
            var wet=VaultGrip.visibleEnd(f);
            Vec3 edge=first?cameraPoint(lens.point(wet)):
                    feet.add(EaStance.feetOffset(wet.scale(1./16),yaw,scale));
            double heat=VaultMotion.ramp(t,5.41,6.69)*(1-VaultMotion.ramp(t,9.3,11.78));
            flare(edge,r*.46,heat*gain*.95,.96);
            // A sliding point of light on the bevel follows the last visible drop.
            Vec3 grip=first?cameraPoint(lens.point(f.grip())):
                    feet.add(EaStance.feetOffset(f.grip().scale(1./16),yaw,scale));
            Vec3 glint=grip.lerp(edge,VaultMotion.ramp(t,5.41,9.47));
            flare(glint,r*.23,heat*gain*.78,.66);
        }
        // The crest and its spray originate at the entering fist, then the waterline.
        for (int j=0;j<14;j++) {
            double dt=t-4.54-2.96*noise(183+j);
            if (dt<0 || dt>5.2) continue;
            double q=noise(320+j), az=2.40*j+.054*dt;
            Vec3 direction=x.scale(Math.cos(az)).add(normal.cross(x).scale(Math.sin(az)));
            Vec3 bead=center.add(direction.scale(r*(.19+dt*(.125+.043*q))))
                    .add(normal.scale(r*(.15+.18*q)*dt)).add(0,-.035*r*dt*dt,0);
            double hot=gain*VaultMotion.ramp(dt,0,.65)*(1-VaultMotion.ramp(dt,1.35,5.2));
            flare(bead,r*(.044+.086*q),hot,.57);
        }
    }

    private void pool(Vec3 center,Vec3 normal,Vec3 x,double size,double age,double flight,double alpha,
                      double phase,double wash,double flash,VaultTreasure w,boolean carved,boolean fine) {
        quad(center,across.scale(size*1.52),up.scale(size*1.35),24,phase,flash,.42,wash*.44*alpha);
        VaultGold.liquid(out,center,x.scale(size),normal.cross(x).scale(size),age,flight,phase,alpha);
        if (carved) gold.gate(center,normal,x,size,age,flight,alpha,w,fine);
    }

    private void contactLight(VaultTreasure weapon,Vec3 p,Vec3 vector,double age) {
        double gain=ease((p.length()-.22)/1.16);
        gold.strike(weapon,p,vector,age,gain);
        double t=age-VaultGold.contactTick(weapon);
        if (t<-.55 || t>5 || gain<=.01) return;
        double spark=VaultMotion.ramp(t,-.55,.08)*(1-VaultMotion.ramp(t,.12,2.17));
        Vec3 origin=p.subtract(vector.scale(.079));
        flare(origin,.64,spark*gain*.82,.75);
        boolean pole=VaultMotion.family(weapon)==VaultMotion.Family.SHAFT;
        boolean heavy=VaultMotion.family(weapon)==VaultMotion.Family.HEAD;
        Vec3 x=tangent(vector), y=x.cross(vector);
        for (int j=0;j<9;j++) {
            double dt=t-.42*noise(234+j);
            if (dt<=0) continue;
            double q=noise(j+7);
            Vec3 fan=x.scale(Math.cos(j*2.4)).add(y.scale(Math.sin(j*2.4)));
            Vec3 v=pole?fan.scale(.13).subtract(vector.scale(.31+.14*q)):
                    heavy?fan.scale(.25).add(0,-.16,0).subtract(vector.scale(.139)):
                    x.subtract(y.scale(.38)).scale((j%2==0?-1:1)*(.21+.26*q))
                            .add(fan.scale(.09)).subtract(vector.scale(.17*q+.13));
            Vec3 tip=origin.add(v.scale(dt/(1+.091*dt))).add(0,-.023*dt*dt,0);
            Vec3 tail=tip.subtract(v.add(0,-.046*dt,0).scale(.83));
            double hot=gain*(1-VaultMotion.ramp(dt,.41,4.55));
            ribbon(tip,tail,v.cross(tip).normalize(),.053,hot);
            flare(tip,.092+.065*q,hot,.43);
        }
    }

    private void marks() {
        for (var mark:VaultGesture.marks()) {
            Vec3 delta=mark.center().subtract(eye);
            double age=now-mark.stamp();
            if (mark.kind()==VaultGesture.Kind.CONTACT) {
                if (delta.lengthSqr()<48*48)
                    contactLight(mark.weapon(),delta,mark.vector(),age);
                continue;
            }
            if (mark.kind()==VaultGesture.Kind.HAND) age-=VaultGold.contactTick(mark.weapon());
            if (delta.lengthSqr()<48*48)
                gold.mark(mark.weapon(),delta,mark.vector(),age,mark.kind()==VaultGesture.Kind.BREAK,
                        ease((delta.length()-.2)/1.32));
        }
    }

    double tanX() { return 1.08/Math.abs(event.getProjectionMatrix().m00()); }
    double tanY() { return 1.08/Math.abs(event.getProjectionMatrix().m11()); }

    private VaultEffects(RenderLevelStageEvent event) {
        this.event=event;
        eye=event.getCamera().getPosition();
        across=new Vec3(event.getCamera().getLeftVector()).reverse();
        up=new Vec3(event.getCamera().getUpVector());
        partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        now=Minecraft.getInstance().level.getGameTime()+(double)partial;
    }

    private record Strand(Vec3 gate,Vec3 axis,ChainLinks links,int id,double time,
                          double fade,double tension,double size,double flight) {}
    private final List<Strand> chains=new ArrayList<>();

    private void aimChain(Player owner,Frame frame,double age) {
        Vec3 aim=VaultCast.aim(owner,frame);
        for (int i=0;i<2;i++) {
            Vec3 gate=HeavenChain.portal(owner,frame,aim,i);
            if (gate==null || !visible(gate,2.5)) continue;
            Vec3 axis=aim.subtract(gate).normalize();
            double reach=VaultCast.clearLength(owner.level(),new Shot(i,gate,axis,0),
                    (1.48+.091*Math.sin(age*.32+i))*ease((age-i*.68)/5.2));
            Vec3 start=gate.subtract(eye);
            var links=new ChainLinks(i,age,0,.28,.91);
            for(int j=0;j<=14;j++) {
                double u=j/14.;
                links.add(start.add(axis.scale(reach*u)).add(0,-.085*reach*Math.sin(Math.PI*u),0));
            }
            chains.add(new Strand(start,axis,links,i,age,ease((age-i*.68)/6.4),0,1.04,-1));
        }
    }

    private void tether(VaultSignal.Tether binding) {
        double age=now-binding.start(), release=now-binding.end();
        double fade=1-ease(release/6);
        if (fade<=0 || age<-.5) return;
        var victim=Minecraft.getInstance().level.getEntity(binding.target());
        Vec3 center=binding.center();
        double height=1.9, width=.7;
        if (victim!=null && victim.isAlive() && victim.getBoundingBox().getCenter().distanceToSqr(center)<25) {
            height=victim.getBbHeight();
            width=victim.getBbWidth();
            center=victim.getPosition(partial).add(0,height*.52,0);
        }
        if (!visible(center,5) && binding.anchors().stream().noneMatch(p->visible(p,4))
                && !visible(center.lerp(binding.anchors().getFirst(),.5),23)) return;
        // A humanoid's arms extend outside its collision box. Fit the belt to
        // the turning shoulders and the shallower chest in local body space.
        boolean broad=victim instanceof IronGolem;
        boolean upright=height>2.35*width;
        double radius=width*(broad?.627:upright?.80:.53)+.055;
        double depth=width*(broad?.295:upright?.38:.53)+.055;
        float yaw=victim instanceof LivingEntity body
                ? net.minecraft.util.Mth.rotLerp(partial,body.yBodyRotO,body.yBodyRot) : 0;
        Vec3 front=Vec3.directionFromRotation(0,yaw), shoulder=new Vec3(front.z,0,-front.x);
        center=center.subtract(eye);
        double catchTime=HeavenChain.TRAVEL;
        double snap=Math.exp(-Math.abs(age-catchTime-.19)*.94);
        double ring=Math.max(0,age-catchTime);
        // Sample actual motion. A strand going taut and one going slack respond
        // differently even if both are attached to the same moving target.
        Vec3 motion=victim==null?Vec3.ZERO:victim.getPosition(1).subtract(victim.getPosition(0));
        double bound=ease(ring/1.6)*(1-ease(release/3));
        for (int i=0,index=0;i<6;i++) {
            if ((binding.mask() & (1<<i))==0) continue;
            boolean lead=i<2;
            int side=(i%2==0?1:-1);
            Vec3 gate=binding.anchors().get(index++).subtract(eye);
            Vec3 axis=center.subtract(gate).normalize();
            Vec3 lateral=tangent(axis);
            double distance=gate.distanceTo(center);
            double start=lead ? .42*i : 1.22+.51*(i%3);
            double u=ease((age-start)/(catchTime-start-.78+.19*(i%3)));
            double depart=ease((release-.37*(i%3))/4.9);
            double alive=lead ? fade : fade*ease((age+.19-start)/2.6);
            if (alive<=0) continue;
            double slack=1-ease((age-4.1)/3.2);
            double wrap=ease((age-4.43-.21*(i%3))/3.78)*(1-ease(release/2.7));
            double pull=Math.clamp(motion.dot(axis)*4.5,-1,1)*bound;
            double sway=Math.clamp(motion.dot(lateral)*3.2,-1,1)*bound;
            double tension=Math.sin(2.63*ring)*Math.exp(-ring*.31);
            double strain=Math.min(1,Math.abs(pull)+.48*Math.abs(sway));
            double catchLight=Math.min(1,snap+.7*strain);
            double stretch=1+.32*(1-wrap)+.024*(i%3)-.038*tension-.032*Math.max(0,pull);
            double r=radius*stretch;
            Vec3 along=shoulder.scale(r), deep=front.scale(depth*stretch);
            // Solve the tangent on a unit circle, then stretch it back to the body.
            double gx=-axis.dot(shoulder)*distance/r, gz=-axis.dot(front)*distance/(depth*stretch);
            double angle=Math.atan2(gz,gx)+side*Math.acos(1/Math.max(1,Math.hypot(gx,gz)));
            double belt=height*(lead ? (side>0?.18:-.16) : i<4?-.19+.106*(i-2):.18-.105*(i-4));
            Vec3 catchAt=center.add(along.scale(Math.cos(angle))).add(deep.scale(Math.sin(angle))).add(0,belt,0);
            Vec3 initial=gate.add(axis.scale(lead?Math.min(distance*.62,1.48):0));
            Vec3 tip=gate.lerp(initial.lerp(catchAt,u),1-depart);
            double swing=Math.sin(u*Math.PI);
            double lag=slack*swing;
            double loose=Math.min(2.17,distance*.27);
            double bow=loose*(lag+.42*slack*u)+.08*tension;
            double head=(lead?.91:.62)*(1-(lead?.48:.71)*wrap);
            var links=new ChainLinks(i,age,catchLight,slack,head);
            // Bend the leading segment outwards first. A transverse pulse then travels
            // backwards from the clasp to the gate, decaying along the tightened length.
            int samples=Math.clamp((int)(distance*5),18,68);
            for (int j=0;j<=samples;j++) {
                double v=(double)j/samples;
                double envelope=Math.sin(Math.PI*v)*(1-depart);
                double pulse=ring-(2.1+Math.min(4.6,.27*distance))*(1-v);
                double kick=Math.exp(-Math.abs(pulse)*.84)*Math.sin(3.72*pulse)*u;
                double twist=.14*Math.sin(8*v-age*1.45+i)*lag;
                double breathe=.014*Math.sin(.27*age+6*v+i);
                double recoil=Math.sin(Math.PI*depart)*Math.min(.67,distance*.12);
                double x=(bow*(.56+.52*Math.sin(4*v-age*.61+i))+.24*kick+twist+u*breathe)*side
                        -.36*sway*(.4+v)+side*recoil*Math.sin(4.7*v+depart*3.4);
                double y=-Math.min(.52,.027*distance)*u*(1-.81*pull)-.13*(1-u)*(lead?1:0)
                        +(.51*loose*Math.sin(5*v-age*.86+i)+.45*side)*lag+.26*kick-.62*recoil;
                links.add(gate.lerp(tip,v).add(lateral.scale(envelope*x)).add(0,envelope*y,0));
            }
            // Carry the same chain around the target. The contact is tangent to the turn.
            double turn=lead ? 4.59 : 1.73+.39*(i%3);
            int steps=(int)Math.ceil(turn*r*wrap/.079);
            for(int j=1;j<=steps;j++) {
                double v=wrap*j/steps;
                double a=angle+turn*side*v;
                double y=belt*(1-(lead?1.32:.63)*v)+.025*height*Math.sin(v*5.5)*side;
                Vec3 arc=center.add(along.scale(Math.cos(a))).add(deep.scale(Math.sin(a))).add(0,y,0);
                links.add(tip.add(arc.subtract(catchAt).scale(1-depart)));
            }
            chains.add(new Strand(gate,axis,links,i,age,alive,catchLight,lead?1.04:1.13+.34*noise(i+17),u));
        }
        if (snap>.02) {
            flashes.add(new Flash(center,radius,snap));
        }
    }

    private record Flash(Vec3 center,double radius,double power) {}
    private final List<Flash> flashes=new ArrayList<>();

    private void chainMetal() {
        for (var c:chains) c.links.draw(out);
    }

    private void chainLight() {
        for (var c:chains) {
            double size=c.size*Math.sqrt(c.fade)*ease((c.gate.length()-.44)/1.15);
            if (size<.01) continue;
            double phase=poolPhase(c.time,c.id);
            Vec3 x=tangent(c.axis), y=c.axis.cross(x);
            quad(c.gate,x.scale(size),y.scale(size),0,phase,
                    c.tension,.51+.49*ease(c.time/11),.93*c.fade);
            quad(c.gate,across.scale(size*1.56),up.scale(size*1.44),24,phase,c.tension,.36,.41*c.fade);
            double length=c.links.length();
            if (length<.01) continue;
            double running=c.flight<0?.11:Math.sin(Math.PI*c.flight);
            flare(c.gate,size*.39,.63*c.fade,.42);
            // Follow the tip during the throw, then sweep a reflection back along the chain.
            double reflect=length*(1-((c.time+2.7*c.id)/24)%1);
            Vec3 light=c.links.at(reflect);
            flare(light,.34+.32*c.tension,(.26+.3*running)*c.fade,.96);
            if (running>.14 && length>.64) {
                Vec3 tail=c.links.at(length-Math.min(length*.52,1.9));
                Vec3 head=c.links.end();
                streak(head,tail,head.cross(tail).normalize(),.115,running*.83,phase,c.time);
            }
            flare(c.links.end(),.34+.38*c.tension+.26*running,(.14+.39*c.tension+.5*running)*c.fade,.82);
            for (int j=0;j<Math.min(40,4+length*1.7);j++) {
                int seed=c.id*101+j;
                double u=(c.time*(.021+.008*noise(seed+65))+noise(seed+27))%1;
                Vec3 at=c.links.at(length*u);
                double star=Math.pow(Math.max(0,Math.cos(c.time*.61+j*6.51+seed)),7);
                flare(at,.105+.29*star,c.fade*(.12+.58*star+.16*running),.89);
                if (running>.1 || c.tension>.03) {
                    Vec3 mote=at.add(x.scale((noise(seed)-.5)*running)).add(y.scale(.52*noise(seed+32)));
                    flare(mote,.056+.059*noise(seed+28),(.47*running+c.tension)*c.fade,.71);
                }
            }
        }
        for(var f:flashes) {
            flare(f.center,2.43*f.radius,.64*f.power,1);
            quad(f.center,across.scale(4.2*f.radius),up.scale(.32*f.radius),4,1,1,1,.68*f.power);
        }
    }

    private void station(VaultSignal v, double closing) {
        if (closing>=1) return;
        // Freeze the set of open gates at recall. Winding their ages back would
        // replay the ignition and jump to a different ripple on a long-held bank.
        double age=(closing>0 ? v.stamp() : now)-v.opened();
        VaultSky sky=null;
        if (v.canopy()) {
            sky=new VaultSky(v.horizon(),age,-100,1-closing);
            skies.add(sky);
        }
        for (var shot:v.shots()) {
            double a=gateAge(shot,age);
            if (a<0) continue;
            if (sky!=null) sky.admit(shot.slot());
            if (!visible(shot.gate(),3)) continue;
            double lead=VaultCast.clearLength(Minecraft.getInstance().level,shot,emerge(shot,a)*(1-closing));
            items.add(new Item(shot,shot.gate().subtract(eye),shot.point(lead).subtract(eye),lead,a,-100,1-closing,null,-1,v.feature(shot.slot())));
        }
    }

    private void bank(VaultSignal v, double closing) {
        if (closing>=5) return;
        if (!(Minecraft.getInstance().level.getEntity(v.actor()) instanceof Player p) || !p.isAlive()) return;
        Frame frame=Frame.of(p,partial);
        double age=now-v.opened();
        double fade=1-ease(closing/5);
        if (v.stage()==Stage.AIM_CHAIN) {
            aimChain(p,frame,age);
            return;
        }
        int n=v.canopy() ? VaultPattern.skyCount(age) : VaultPattern.count(age-closing);
        int first=v.canopy() ? VaultPattern.SKY_FIRST : 0;
        Vec3 aim=VaultCast.aim(p,frame);
        VaultSky sky=null;
        if (v.canopy()) {
            sky=new VaultSky(new VaultSignal.Horizon(frame,aim),age,-100);
            skies.add(sky);
        }
        boolean local=p==Minecraft.getInstance().player && v.stage()!=Stage.CANCEL;
        if (local) {
            localBank=v;
            localDoors=0;
        }
        for (int i=first;i<first+n;i++) {
            // Rear doors still count for the caster. Only geometry can be culled by the camera.
            if (!local && sky==null && !visible(frame.gate(i),4.5)) continue;
            Vec3 origin=VaultCast.origin(p,frame,aim,i);
            if (origin==null) continue;
            if (local) localDoors++;
            if (sky!=null) sky.admit(i);
            if (!visible(origin,2.8)) continue;
            Shot s=new Shot(i,origin,frame.destination(i,aim).subtract(origin).normalize(),0);
            double a=gateAge(s,age);
            double lead=VaultCast.clearLength(p.level(),s,lead(s,a)*fade);
            var featured=v.feature(i);
            if (featured!=null && !origin.equals(frame.origin(i,aim))) featured=null;
            items.add(new Item(s,origin.subtract(eye),s.point(lead).subtract(eye),lead,a,-100,fade,null,-1,featured));
        }
    }

    // The front eight are already reserved on the server. Stagger their visible
    // ignition in the same frozen order before and after parking or release.
    private static double gateAge(Shot s,double elapsed) {
        int n=s.slot()-VaultPattern.SKY_FIRST;
        double stagger=n>=0 && n<8 ? (n<2 ? n*2.35 : (n-2)*.94) : 0;
        return elapsed-VaultPattern.opens(s.slot())-stagger;
    }

    private static double emerge(Shot s,double age) {
        // Normal taps and flanks can leave after five ticks. Keep their tip on time.
        return VaultGold.emerge(s,age);
    }

    private static double lead(Shot s, double age) {
        return emerge(s,age) + .035*Math.sin(.16*age+s.slot())*ease((age-9)/7);
    }

    private boolean visible(Vec3 p, double radius) {
        return event.getFrustum().isVisible(new AABB(p,p).inflate(radius));
    }

    private void project(VaultSignal v, Shot s) {
        double flight=now-v.stamp()-s.delay();
        double a=s.flank() ? now-v.stamp()+1 : gateAge(s,now-v.opened());
        var impact=v.impact(s.slot());
        // Render one simulation step behind in flight, so the confirmed surface wins over extrapolation.
        double landed=impact==null ? -1 : now-impact.when();
        if (landed>28 || flight>(s.sky()?54:37) && impact==null) return;
        var hit=impact==null || landed<0 ? null : impact.hit();
        boolean block=hit!=null && hit.surface()==Surface.BLOCK;
        if (hit!=null && !block && landed>10 && flight>9) return;
        double dist=flight<0 ? (v.stage().detached()?emerge(s,a):lead(s,a)) : s.distance(Math.max(0,flight-1));
        if (hit==null && flight<=1) dist=VaultCast.clearLength(Minecraft.getInstance().level,s,dist);
        Vec3 tip=s.point(dist);
        if (hit!=null) {
            Vec3 stop=hit.position();
            tip=dist>=s.gate().distanceTo(stop) ? stop : tip.lerp(stop,ease(landed));
            dist=s.gate().distanceTo(tip);
        }
        if (!(flight<9 && visible(s.gate(),3)) && !visible(tip,s.sky()?22:12)) return;
        double show=hit==null ? 1-ease((flight-(s.sky()?50:32))/4) : block ? 1-ease((landed-19)/8) : 1-ease(landed/3);
        items.add(new Item(s,s.gate().subtract(eye),tip.subtract(eye),Math.min(dist,s.length())*show,a,flight,1,hit,landed,v.feature(s.slot())));
    }

    // The liquid shader emits two crests per turn. Use the same clock for
    // reflections on the metal; the short discharge pulse has its own clock.
    private static double poolPhase(double age,int slot) {
        return (Math.max(0,age)/(50+10*noise(slot+41))+noise(slot))%1;
    }

    private static double phase(Item item) {
        return poolPhase(item.age,item.shot.slot());
    }

    private void metal(Item item, double reveal) {
        double visible=item.shot.visibleLength(item.tip,item.length);
        if (visible<.009) return;
        double spin=.045*Math.max(0,item.flight-Math.max(0,item.landed));
        double waterline=item.tip.distanceTo(item.gate);
        new VaultMetal(out,item.shot,item.tip,visible,spin,waterline,phase(item),item.flight,reveal,item.featured).draw();
    }

    // The back of a nearby luminous pool lies between the viewer and its projection.
    // Recover only the visible metal, fading to white gold at the liquid surface.
    private void reveal() {
        boolean started=false;
        int previous=0;
        try {
            for (var item : items) {
                if (item.flight>1 || item.gate.lengthSqr()>100 || item.length<.05) continue;
                double rear=item.gate.dot(item.shot.axis());
                if (rear<=0) continue;
                double strength=.91*ease(rear/1.2)*(1-ease((item.gate.length()-5.5)/4.5))
                        *(1-ease(item.flight))*item.fade;
                if (strength<.035) continue;
                if (!started) {
                    flush();
                    previous=GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
                    started=true;
                    RenderSystem.depthFunc(GL11.GL_EQUAL);
                    begin();
                }
                metal(item,strength);
            }
            if (started) flush();
        } finally {
            if (started) RenderSystem.depthFunc(previous);
        }
        if (started) begin();
    }

    private void draw() {
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST), cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND), write=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int sr=GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dr=GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int sa=GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), da=GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        int nearImpacts=0;
        double skyImpacts=0;
        for (var item : items) {
            if (item.hit==null || item.hit.surface()==Surface.END || item.landed>=8) continue;
            if (item.tip.lengthSqr()<25) nearImpacts++;
            if (item.shot.sky()) skyImpacts+=1-ease(item.landed/8);
        }
        // Keep single contacts crisp and ease off as successive ranks hit the same patch.
        skyImpactGain=1/Math.sqrt(1+skyImpacts/25);
        if (nearImpacts>1) nearImpactGain = 1./Math.pow(nearImpacts,.84);
        try {
            RenderSystem.enableDepthTest();
            RenderSystem.disableCull();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            shader.setDefaultUniforms(VertexFormat.Mode.QUADS,event.getModelViewMatrix(),event.getProjectionMatrix(),
                    Minecraft.getInstance().getWindow());
            begin();
            for (var item : items) metal(item,0);
            chainMetal();
            flush();
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ZERO,GL11.GL_ONE);
            items.sort(Comparator.comparingDouble((Item i)->i.gate.lengthSqr()).reversed());
            begin();
            if (!skies.isEmpty()) {
                Vec3 look=new Vec3(event.getCamera().getLookVector());
                for (var sky:skies) sky.ambient(this,eye);
                for (var sky:skies) sky.draw(this,eye,across,up,look);
            }
            for (var item : items) gate(item);
            chainLight();
            reveal();
            for (var item : items) {
                if (item.flight>=0) fly(item);
                if (item.hit!=null) contact(item);
            }
            hands();
            marks();
            flush();
        } finally {
            RenderSystem.depthMask(write);
            RenderSystem.blendFuncSeparate(sr,dr,sa,da);
            if (!blend) RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull();
            if (!depth) RenderSystem.disableDepthTest();
        }
    }

    private void begin() {
        out=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
    }
    private void flush() {
        var mesh=out.build();
        if (mesh==null) return;
        shader.apply();
        try { BufferUploader.draw(mesh); }
        finally { shader.clear(); }
    }

    private void gate(Item item) {
        if (item.flight>8 || item.age<0) return;
        var s=item.shot;
        int i=s.slot();
        double a=item.age, t=item.flight, flash=Math.exp(-Math.abs(t-.27)*1.65);
        double span=s.sky()?10:s.flank()?5:7.4;
        double rise=(a+.2)/span, end=1-ease((t-1.4)/6.6);
        boolean lead=s.sky() && i<VaultPattern.SKY_FIRST+8;
        double size=VaultGold.gateRadius(s,a,t,item.fade,item.gate.length());
        if (size<.01) return;
        Vec3 x=tangent(s.axis()), y=s.axis().cross(x);
        double alpha=end*item.fade;
        if (s.sky() && !lead) {
            double far=ease((item.gate.length()-9)/22);
            size*=1-.21*far;
            alpha*=1-.29*far;
        } else if (!s.sky() && !s.flank() && i>=6) {
            double far=ease((item.gate.length()-6)/19);
            size*=1-.105*far;
            alpha*=1-far*(.27+.16*noise(i+312))*(1-.65*flash);
        }
        double wash=.5+.19*Math.sin(phase(item)*Math.PI*2)+.25*flash;
        boolean focus=item.featured!=null;
        boolean carved=budget.rim(focus,item.gate.lengthSqr());
        pool(item.gate,s.axis(),x,size,a,t,alpha,phase(item),wash,flash,item.featured,carved,focus || i<3);
        if (!carved && item.gate.lengthSqr()<12*12 && (t>=0 || rise<1.55))
            spray(item,x,y,size,t<0 ? a-.54*span : t,alpha,t>=0);
        double ignite=Math.exp(-Math.abs(rise-.67)*6.2);
        flare(item.gate,size*(.92+.5*flash),.12*alpha,.24);
        if (flash>.014 || ignite>.02) flare(item.gate,size*(1.48+.83*flash),(.69*flash+.55*ignite)*item.fade*(carved?.40:1),1);
        // A few lights leave the liquid at different depths. Their positions follow the gate,
        // never the camera, and die off before the loop restarts.
        if (a>3 && t<1 && item.gate.lengthSqr()<256) {
            for (int j=0;j<5;j++) {
                int seed=i*37+j;
                double u=(a/(33+15*noise(seed+6))+noise(seed+89))%1;
                double az=noise(seed+42)*Math.PI*2+.31*u, d=(.32+.45*u)*size;
                Vec3 p=item.gate.add(x.scale(d*Math.cos(az))).add(y.scale(d*Math.sin(az)))
                        .add(s.axis().scale((.05+.42*u)*noise(seed+15)));
                double light=Math.sin(u*Math.PI)*ease((a-3)/4)*(1-ease(t));
                flare(p,size*(.036+.063*noise(seed+23)),alpha*light*light*.82,.79);
            }
        }
        if (rise<1.5 || t>=0) {
            double k=t>=0?t:rise*6;
            for (int j=0;j<7;j++) {
                double az=noise(i+19*j)*Math.PI*2, d=(.18+.077*k)*size;
                Vec3 p=item.gate.add(x.scale(d*Math.cos(az))).add(y.scale(d*Math.sin(az)))
                        .add(s.axis().scale(.12*k*noise(j+83)));
                flare(p,.048+.055*noise(j+i),.75*alpha*(1-ease((k-3)/6)),.73);
            }
        }
    }

    private void spray(Item item, Vec3 x, Vec3 y, double size, double time, double alpha, boolean launch) {
        if (time<0 || time>6) return;
        for (int k=0;k<(launch?12:6);k++) {
            int seed=239*item.shot.slot()+k*17;
            double t=time-noise(seed)*1.16;
            if (t<=0) continue;
            double angle=k*2.4+noise(seed+1);
            Vec3 radial=x.scale(Math.cos(angle)).add(y.scale(Math.sin(angle)));
            Vec3 velocity=radial.scale(size*(.047+.074*noise(seed+2)))
                    .add(item.shot.axis().scale((launch?.215:.082)*(.62+noise(seed+3))));
            Vec3 drop=item.gate.add(radial.scale(.108*size)).add(velocity.scale(t)).add(0,-.012*t*t,0);
            double strength=alpha*ease(t/.55)*(1-ease((t-1)/3.9));
            if (strength<.01) continue;
            Vec3 tail=drop.subtract(velocity.add(0,-.024*t,0).scale(.54));
            ribbon(drop,tail,drop.cross(velocity).normalize(),.046*size,strength);
            flare(drop,.085*size,strength,.29);
        }
    }

    private void fly(Item item) {
        var s=item.shot;
        double t=item.flight, fade=(1-ease((t-(s.sky()?50:32))/4))*(1-ease(item.landed/4))*ease((item.tip.length()-.55)/1.2);
        if (fade<.01) return;
        double dist=item.tip.distanceTo(item.gate);
        if (s.sky()) fade*=.64+.3*noise(s.slot()+416);
        double len=s.visibleLength(item.tip,Math.min(dist,(s.sky()?17.:9.6)+noise(s.slot())*4));
        Vec3 behind=s.axis().reverse();
        Vec3 side=behind.cross(item.tip).normalize();
        if (side.lengthSqr()<.5) side=across;
        double width=.145+.095*noise(s.slot())+Math.min(.18,item.tip.length()*.0026);
        Vec3 tail=item.tip.add(behind.scale(len));
        if (s.sky()) {
            // Leave the leading facets legible where thousands of tails converge.
            Vec3 neck=item.tip.add(behind.scale(Math.min(.45*len,.64*s.length())));
            streak(neck,tail,side,width*(.84+.32*noise(s.slot()+126)),fade,noise(s.slot()),t);
            flare(neck,.31+width,.56*fade,.31);
        } else if (item.featured!=null) {
            Vec3 base=item.tip.add(behind.scale(Math.min(len,.86*s.length())));
            ribbon(base,tail,side,width*.71,fade*.57);
            flare(item.tip,.24+width,.38*fade,.24);
        } else {
            ribbon(item.tip,tail,side,width,fade);
            flare(item.tip,.55+width,.84*fade,.27);
        }
        if (item.featured!=null && item.hit==null && budget.wake())
            gold.wake(item.tip,s.axis(),s.length(),dist,t,fade,item.featured);
        Vec3 lift=side.cross(behind);
        for (int j=0;j<(s.sky()?(item.tip.lengthSqr()>256?2:6):20);j++) {
            int seed=23*j+s.slot();
            double u=(noise(seed)+t*.24)%1;
            double spread=Math.sqrt(u)*Math.min(1,len*.36);
            Vec3 p=item.tip.lerp(tail,u).add(side.scale((noise(seed+43)-.5)*spread*.54))
                    .add(lift.scale((noise(seed+72)-.5)*spread*.43));
            double w=.031+.107*noise(seed+18);
            flare(p,w,ease(u*12)*(1-u)*fade,.36);
        }
    }

    private void contact(Item item) {
        double age=item.landed;
        if (item.hit.surface()==Surface.END || age<0) return;
        Vec3 normal=item.hit.normal();
        Vec3 p=item.hit.position().subtract(eye).add(normal.scale(.034));
        Vec3 x=tangent(normal), y=normal.cross(x);
        // Half a block away the regular contact flare covers the entire screen. Limit its
        // angular extent and share brightness across a cluster of simultaneous impacts.
        double distance=p.length();
        double scale=Math.min(1,distance/3.8);
        double gain=(.22+.78*ease((distance-.28)/2.55))*(distance<5 ? nearImpactGain : 1);
        if (item.shot.sky()) gain*=.47*skyImpactGain;
        boolean relief=age<11 && budget.impact(item.featured!=null,p.lengthSqr());
        if (relief) gold.collision(p,item.shot.axis(),normal,age,scale,gain,item.hit.surface()==Surface.BLOCK,item.featured);
        double fade=(1-ease((age-.5)/7))*gain*(relief?.23:1);
        if (age<9 && fade>.001) {
            double size=(.38+1.56*ease(age/7))*scale;
            quad(p,x.scale(size),y.scale(size),12,0,noise(item.shot.slot()),0,fade*.83);
            flare(p,2.63*scale*Math.sqrt(fade),fade*.83,1);
            for (int j=0;j<(relief?0:item.shot.sky()?3:11);j++) {
                int seed=19*item.shot.slot()+j;
                double a=noise(seed)*Math.PI*2;
                Vec3 dir=x.scale(Math.cos(a)).add(y.scale(Math.sin(a))).add(normal.scale(.24+noise(seed+36)));
                Vec3 q=p.add(dir.scale((.15+age*.39)*(.28+.86*noise(seed+74))*scale)).add(0,-.018*age*age*scale,0);
                ribbon(q,q.lerp(p,.62),dir.cross(q).normalize(),.087*scale,fade);
                flare(q,.12*scale,fade,.25);
            }
        }
        if (item.hit.surface()==Surface.BLOCK && age>17 && age<28) {
            double u=(age-17)/11;
            Vec3 back=item.shot.axis().reverse();
            Vec3 origin=p.add(back.scale(Math.max(0,item.length-.15)));
            flare(origin,.55*scale,gain*Math.sin(u*Math.PI),.78);
            for (int i=0;i<5;i++) {
                Vec3 mote=origin.add(x.scale(.29*Math.cos(4*i+6*u))).add(y.scale(.29*Math.sin(4*i+6*u))).add(0,.6*u,0);
                flare(mote,.12*scale,gain*Math.sin(u*Math.PI),.47);
            }
        }
    }

    private void ribbon(Vec3 head, Vec3 tail, Vec3 side, double width, double alpha) {
        if (alpha<=.001) return;
        Vec3 w=side.scale(width), tip=w.scale(.27);
        int color=pack(1,1,1,alpha);
        vertex(head.subtract(w),7,-1,color); vertex(tail.subtract(tip),9,-1,color);
        vertex(tail.add(tip),9,1,color); vertex(head.add(w),7,1,color);
    }
    void streak(Vec3 head,Vec3 tail,Vec3 side,double width,double alpha,double seed,double t) {
        Vec3 w=side.scale(width),tip=w.scale(.32);
        int color=pack(seed,(t/7)%1,0,alpha);
        vertex(head.subtract(w),27,-1,color); vertex(tail.subtract(tip),29,-1,color);
        vertex(tail.add(tip),29,1,color); vertex(head.add(w),27,1,color);
    }

    void flare(Vec3 origin, double r, double alpha, double star) {
        if (alpha>.003 && r>.001) {
            r=Math.min(r,origin.length()*.86);
            quad(origin,across.scale(r),up.scale(r*(1-.38*star)),4,0,1,star,alpha);
        }
    }
    void quad(Vec3 origin, Vec3 x, Vec3 y, int u, double r,double g,double b,double a) {
        int color=pack(r,g,b,a);
        // Hot path for thousands of pools. Avoid eight temporary vectors per quad.
        float ox=(float)origin.x,oy=(float)origin.y,oz=(float)origin.z;
        float dx=(float)x.x,dy=(float)x.y,dz=(float)x.z;
        float ex=(float)y.x,ey=(float)y.y,ez=(float)y.z;
        out.addVertex(ox-dx-ex,oy-dy-ey,oz-dz-ez).setUv(u-1,-1).setColor(color);
        out.addVertex(ox+dx-ex,oy+dy-ey,oz+dz-ez).setUv(u+1,-1).setColor(color);
        out.addVertex(ox+dx+ex,oy+dy+ey,oz+dz+ez).setUv(u+1,1).setColor(color);
        out.addVertex(ox-dx+ex,oy-dy+ey,oz-dz+ez).setUv(u-1,1).setColor(color);
    }
    static int pack(double r,double g,double b,double a) {
        return (int)(255*Math.clamp(a,0,1))<<24 | (int)(r*255)<<16 | (int)(g*255)<<8 | (int)(b*255);
    }
    void vertex(Vec3 p,float u,float v,int color) {
        out.addVertex((float)p.x,(float)p.y,(float)p.z).setUv(u,v).setColor(color);
    }
}
