package dev.cleavetime.client;

import dev.cleavetime.net.SpellNet.Action;
import dev.cleavetime.rhongo.LanceMove;
import dev.cleavetime.rhongo.RhongoSignal;
import dev.cleavetime.rhongo.RhongoSignal.Phase;
import dev.cleavetime.rhongo.Rhongomyniad;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

final class RhongoEffects {
    static final int GOLD = 0xffdc82, ICE = 0x79f3ed, WHITE = 0xfffbe4;
    private static final double TAU = Math.PI * 2;
    private RhongoEffects() {}

    static Action attack(Minecraft game) {
        var keys = game.options;
        boolean forward = keys.keyUp.isDown() && !keys.keyDown.isDown();
        boolean left = keys.keyLeft.isDown(), right = keys.keyRight.isDown();
        if (left != right) {
            if (left) return forward ? Action.RHONGO_FORWARD_LEFT : Action.RHONGO_LEFT;
            return forward ? Action.RHONGO_FORWARD_RIGHT : Action.RHONGO_RIGHT;
        }
        return forward ? Action.RHONGO_FORWARD : Action.RHONGO_STRIKE;
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("hud.cleavetime.rhongo_" + key, args);
    }
    private static String seconds(long t) {
        return String.format(java.util.Locale.ROOT, "%.1fs", Math.max(0,t)*.05);
    }
    static Component hud(GuiGraphics gui, Minecraft game, int x, int y) {
        var s = RhongoSignal.get(game.level, game.player.getId());
        boolean empty = game.player.getMainHandItem().isEmpty();
        if (s == null) return empty ? label("project") : label("hand",0);
        long now = game.level.getGameTime(), age = Math.max(0,now - s.started());
        int rings = s.rings();
        if (empty && s.phase() != Phase.PROJECT) return label("project");
        for (int i=0; i<13; i++) {
            int w = i == 3 || i == 6 || i == 12 ? 5 : 3, xx = x + (i-6)*7;
            gui.fill(xx-3,y-8,xx+3,y-3,0x9b091e30);
            gui.fill(xx-2,y-3-w,xx+2,y-4,i<rings ? 0xff000000 | (rings==13 ? GOLD : ICE) : 0xff507079);
        }
        int cy = gui.guiHeight()/2;
        boolean extra = s.combo() == 3 && s.comboEnd() >= now && s.move()!=LanceMove.EXTRA;
        if (s.noble() || s.unsealed() && s.phase()==Phase.LOCK) inscription(gui,game,x,cy,s,age);
        boolean planting=s.planting();
        if (s.phase() == Phase.AIM || s.phase() == Phase.PROJECT || planting && age<Rhongomyniad.STAMP) {
            double progress = (double)age / (planting ? Rhongomyniad.STAMP :
                    s.phase()==Phase.AIM ? Rhongomyniad.AIM : Rhongomyniad.DRAW);
            gui.fill(x-17,cy+11,x+17,cy+14,0xc0112735);
            gui.fill(x-17,cy+11,x-17+(int)(34*Math.clamp(progress,0,1)),cy+13,0xff000000|(s.unsealed()?GOLD:ICE));
        } else if (s.phase()==Phase.IDLE) {
            for (int i=-1;i<=1;i++) {
                int xx=x+i*5, yy=cy+12-(extra && i==0 ? 3 : 0);
                gui.fill(xx-1,yy,xx+2,yy+3,extra ? 0xffffe78c :
                        i+1<s.combo() && s.comboEnd()>=now ? 0xff99fff4 : 0x86527288);
            }
        }
        return switch (s.phase()) {
            case PROJECT -> label("draw");
            case TAKE -> label("take");
            case REPLANT -> label(age<Rhongomyniad.STAMP?"plant":"embedded");
            case MANIFEST -> label(age<Rhongomyniad.STAMP ? "plant" : age<Rhongomyniad.REVEAL ? "embedded" : "unveiled");
            case AIM -> s.unsealed()?label("name_aim"):label("aim",rings);
            case LOCK -> {
                String left=seconds(Rhongomyniad.HOLD-age);
                if (s.unsealed()) yield label(age>=Rhongomyniad.OVER?"name_over":"name_lock",left);
                yield age>=Rhongomyniad.OVER?label("over",left):label("lock",rings,left);
            }
            case FALL -> !s.noble() && age<Rhongomyniad.FIRE ? label("pivot",seconds(Rhongomyniad.FIRE-age))
                    : label(RhongoImpulse.following(s)?"watch":s.noble()?"name_fall":"warning",seconds(s.flight()-age));
            default -> {
                if (s.noble() && age<10) yield label("invoke");
                if (s.move()==LanceMove.EXTRA) yield label("five");
                if (extra) yield label(s.manifested()?"extra_true":"extra");
                if (s.manifested() && now>=s.readyAt()) yield label(s.planted()?"present":"carry");
                if (s.unsealed() && now>=s.readyAt()) yield label(s.couched()?"mounted_full":"full");
                if (s.combo()>0 && now<=s.comboEnd()) yield label(rings>=7?"drive":rings>=4?"turn":"heavy",rings);
                if (s.couched()) yield label("ride",rings);
                if (s.readyAt()>now) yield label("cool",rings,seconds(s.readyAt()-now));
                yield label("hand",rings);
            }
        };
    }

    // Keep the middle of the screen free for the locked ground and moving targets.
    private static void inscription(GuiGraphics gui,Minecraft game,int x,int cy,RhongoSignal s,long age) {
        boolean wait=s.phase()==Phase.LOCK;
        if (!wait && (s.phase()!=Phase.FALL || age>=29)) return;
        double fade=wait?RhongoStance.ease((age+1)/5.):1-RhongoStance.ease((age-12)/17.);
        if (fade<.025) return;
        int alpha=(int)(255*fade)<<24, y=Math.max(12,cy/6);
        int width=(int)(Math.min(x-6,wait?73:92)*fade);
        gui.fill(x-width,y-5,x+width,y+14,((int)(118*fade)<<24)|0x110f1c);
        for(int sign:new int[]{-1,1}) {
            int edge=x+sign*width;
            gui.fill(edge-1,y+2,edge+1,y+6,alpha|GOLD);
            int len=Math.max(0,width-44);
            gui.fill(sign<0?edge:edge-len,y+3,sign<0?edge+len:edge,y+4,alpha|GOLD);
        }
        for(int i=-6;i<=6;i++) {
            int h=i==0?5:Math.abs(i)==6?3:2;
            gui.fill(x+i*6-1,y-4-h,x+i*6+1,y-4,alpha|(i==0?WHITE:GOLD));
        }
        gui.drawCenteredString(game.font,Component.translatable(wait?"inscription.cleavetime.rhongomyniad":
                "item.cleavetime.rhongomyniad"),x,y,alpha|(wait?GOLD:WHITE));
    }

    static void world(Minecraft game, Matrix4f pose, Vec3 camera, float partial) {
        var frames = RhongoSignal.active(game.level);
        if (frames.isEmpty()) return;
        RitualMesh mesh = null;
        double now = game.level.getGameTime()+(double)partial;
        for (var s : frames) {
            boolean aiming = s.phase()==Phase.AIM && game.getCameraEntity()==game.player && game.player.getId()==s.actor();
            var strike = RhongoSignal.motion(game.level,s.actor());
            boolean attacking = strike!=null && now-strike.strikeAt()<strike.move().last()+8;
            boolean drawing=s.phase()==Phase.MANIFEST || s.phase()==Phase.AIM || s.planted() || s.phase()==Phase.LOCK;
            boolean gray=s.phase()==Phase.AIM && !s.unsealed() || s.phase()==Phase.LOCK && !s.unsealed();
            if (!drawing && s.base()==null && !attacking) continue;
            if (mesh == null) {
                mesh = new RitualMesh(game.renderBuffers().bufferSource(),pose,Vec3.ZERO,new Vec3(0,0,1),1);
                mesh.rhongoViewDistance(game.options.getEffectiveRenderDistance());
            }
            if (s.planted()) RhongoSeal.draw(mesh,s,camera,now);
            if (drawing && game.level.getEntity(s.actor()) instanceof net.minecraft.world.entity.LivingEntity actor) {
                if (s.phase()==Phase.MANIFEST || s.phase()==Phase.AIM)
                    RhongoAdvent.pressure(mesh,actor,camera,s,now-s.started(),partial);
                if (gray) RhongoArmy.windup(mesh,actor,s,camera,now,partial);
            }
            if (aiming) {
                Vec3 eye=game.player.getEyePosition(partial);
                Vec3 axis=Rhongomyniad.sight(game.player.getViewYRot(partial),game.player.getViewXRot(partial));
                var b=game.level.clip(new ClipContext(eye,eye.add(axis.scale(Rhongomyniad.reach(s.rings())+1.e-6)),
                        ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,game.player));
                if (b.getType()==HitResult.Type.BLOCK && b.getDirection()==Direction.UP) {
                    var preview = Vec3.atBottomCenterOf(b.getBlockPos().above()).subtract(camera);
                    double size=Math.clamp(preview.length()*.009,.55,2.38);
                    circle(mesh,preview,size,24,s.unsealed()?GOLD:ICE,155,true,now*.08);
                    mesh.glow(preview,preview.add(0,1.28*size,0),.096*size,GOLD,180);
                }
            }
            if (s.base()!=null) {
                Vec3 center = Vec3.atBottomCenterOf(s.base().above()).subtract(camera);
                int sight=s.noble() || s.unsealed() && s.phase()==Phase.LOCK ? 640 : 384;
                if (center.lengthSqr()<sight*sight) {
                    Vec3 back=s.launchOffset();
                    if (gray && back==null && game.level.getEntity(s.actor()) instanceof net.minecraft.world.entity.LivingEntity actor)
                        back=actor.getEyePosition(partial).add(0,actor.getVehicle()==null?-.18:-.85,0).subtract(camera).subtract(center);
                    tower(mesh,center,s,now-s.started(),back==null?Vec3.ZERO:back);
                }
            }
            if (attacking && game.level.getEntity(s.actor()) instanceof net.minecraft.world.entity.LivingEntity actor) {
                Vec3 root = actor.getEyePosition(partial).subtract(camera).add(0,actor.getVehicle()==null?-.18:-.85,0);
                if (root.lengthSqr()<64*64) {
                    Vec3 boot=RhongoStance.pushOff(actor,partial);
                    RhongoWind.stroke(mesh,root,boot==null?null:boot.subtract(camera),strike,s.contact(),camera,
                            now-strike.strikeAt(),now,actor==game.getCameraEntity() && game.options.getCameraType().isFirstPerson());
                }
            }
        }
        if (mesh != null) mesh.finish();
        for (var s:frames) {
            if (s.onGround(now)) RhongoRelic.anchored(game,pose,camera,s,now);
        }
    }

    private static Vec3 around(Vec3 p,double r,double theta,double rise) {
        return p.add(r*Math.cos(theta),rise,r*Math.sin(theta));
    }
    static Vec3 rimPoint(Vec3 p,double r,double a,double up,Vec3 back,double squeeze) {
        Vec3 q=around(p,r,a,up);
        if (squeeze>=1) return q;
        double projection=(q.x-p.x)*back.x+(q.z-p.z)*back.z;
        return projection>0 ? q.add(back.scale(projection*(squeeze-1))) : q;
    }
    private static void circle(RitualMesh m,Vec3 p,double r,int n,int color,int alpha,boolean dashed,double twist) {
        circle(m,p,r,n,color,alpha,dashed,twist,Vec3.ZERO,1);
    }
    static void circle(RitualMesh m,Vec3 p,double r,int n,int color,int alpha,boolean dashed,double twist,
                       Vec3 back,double squeeze) {
        for(int i=0;i<n;i++) {
            Vec3 a=rimPoint(p,r,twist+TAU*i/n,.044,back,squeeze);
            Vec3 b=rimPoint(p,r,twist+TAU*(i+(dashed?.65:1))/n,.044,back,squeeze);
            m.line(a,b,.047,color,alpha);
            m.glow(a,b,.19,color,alpha/2);
        }
    }

    private static void tower(RitualMesh m,Vec3 p,RhongoSignal s,double age,Vec3 muzzle) {
        boolean locked=s.phase()==Phase.LOCK, impact=s.phase()==Phase.FLASH;
        boolean full=s.noble() || locked && s.unsealed();
        age=s.effectAge(age);
        if (impact && age>(full?Rhongomyniad.AFTERGLOW:Rhongomyniad.BEAM_WAKE)) return;
        if (full) {
            RhongoNoble.draw(m,p,s,age);
            return;
        }
        boolean near=p.lengthSqr()<48*48;
        double fade=impact?1-age/Rhongomyniad.BEAM_WAKE:1;
        double rim=Rhongomyniad.radius(locked?s.rings():s.spent(),s.height());
        double squeeze=Rhongomyniad.rearReach(muzzle,rim)/rim;
        Vec3 back=new Vec3(muzzle.x,0,muzzle.z).normalize();
        circle(m,p,rim,near?64:40,locked?ICE:GOLD,(int)(215*fade),locked,0,back,squeeze);
        if (locked) {
            // The target warns the whole footprint. The launch animation stays with the caster until commit.
            for(int i=0;i<13;i++) {
                double a=i*TAU/13;
                m.shaft(rimPoint(p,rim,a,.062,back,squeeze),rimPoint(p,rim-.44,a,.07,back,squeeze),.10,.013,i<s.rings()?GOLD:ICE,216,92);
            }
            circle(m,p,.58+.11*Math.sin(age*.23),18,WHITE,172,true,age*.09);
        } else if (s.launchOffset()!=null) {
            RhongoArmy.beam(m,p,p.add(s.launchOffset()),s,age,near,back,squeeze);
        }
    }
}
