package dev.cleavetime.client;

import dev.cleavetime.avenger.EmberPath;
import dev.cleavetime.avenger.EmberSignal;
import dev.cleavetime.avenger.EmberSignal.*;
import dev.cleavetime.avenger.EmberStrike;
import dev.cleavetime.net.SpellNet.Mode;
import dev.cleavetime.time.HourField;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import dev.cleavetime.avenger.EmberCue;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

final class AvengerEffects {
    private static final int EDGE=0x65ffe7;
    private static final java.util.Map<Integer,AvengerImpact> hits=new java.util.HashMap<>();
    private static EmberCue preload;
    private static long sent, at;
    private static Vec3 preview;
    private AvengerEffects() {}
    static boolean frozen(Minecraft mc) { return mc.player!=null && HourField.stopped(mc.player); }
    static boolean armed(Minecraft mc) {
        return StaffControls.holding(mc) && StaffControls.activeMode(mc)==Mode.AVENGER
                && MoonControls.riding(mc.player)==null;
    }
    static boolean hasPath(Minecraft mc) {
        if (!armed(mc)) return false;
        var v=EmberSignal.state(mc.player.getId());
        return v!=null && (v.beat()==Beat.DASH || v.beat()==Beat.STATE) && !v.lines().isEmpty()
                && mc.level.getGameTime()<v.until();
    }
    private static int axis(boolean pos,boolean neg) { return (pos?1:0)-(neg?1:0); }
    private static boolean altDown() {
        long window=GLFW.glfwGetCurrentContext();
        return window!=0 && (GLFW.glfwGetKey(window,GLFW.GLFW_KEY_LEFT_ALT)==GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(window,GLFW.GLFW_KEY_RIGHT_ALT)==GLFW.GLFW_PRESS);
    }
    static Move choose(boolean attack,boolean sneak,boolean alt,boolean bound,int sparks) {
        if (!attack && alt) return sparks==3?Move.RELEASE:null;
        if (bound) return !attack && sneak && sparks==3?Move.ESCAPE:null;
        if (attack) return sneak?Move.SWEEP:Move.GATHER;
        if (sparks==0) return null;
        return sneak?Move.SHORT:Move.STEP;
    }
    static boolean press(Minecraft mc,int button) {
        if (mc.player==null || mc.screen!=null || !mc.isWindowActive() || mc.getOverlay()!=null
                || !mc.mouseHandler.isMouseGrabbed()) return false;
        boolean strike=button==GLFW.GLFW_MOUSE_BUTTON_LEFT;
        if (!strike && button!=GLFW.GLFW_MOUSE_BUTTON_RIGHT) return false;
        if (!armed(mc) || strike && !hasPath(mc)) return frozen(mc);
        var p=mc.player;
        var v=EmberSignal.state(p.getId());
        if (v==null || v.ticket()==0 || sent==v.ticket()) return true;
        boolean sneak=mc.options.keyShift.isDown() || p.isShiftKeyDown();
        boolean release=!strike && altDown();
        Move move=choose(strike,sneak,release,v.restraints()!=0,v.sparks());
        if (move==null) {
            if(release)p.displayClientMessage(Component.translatable("message.cleavetime.avenger_three"),true);
            return true;
        }
        int f=axis(mc.options.keyUp.isDown(),mc.options.keyDown.isDown());
        int r=axis(mc.options.keyRight.isDown(),mc.options.keyLeft.isDown());
        sent=v.ticket();
        at=mc.level.getGameTime();
        preview=strike || release ? null : EmberPath.landing(p,EmberPath.heading(p.getYRot(),f,r),sneak?EmberPath.SHORT:EmberPath.LONG);
        preload=preview==null?null:new EmberCue(p.getId(),at,at+12,move,Beat.STATE,v.restraints(),
                p.getYRot(),p.getXRot(),java.util.List.of(new EmberCue.Print(p.position(),preview,at,p.getYRot(),sneak)),
                java.util.List.of(),java.util.List.of());
        StaffControls.sendCurrentRotation(mc);
        new Input(sent,p.getInventory().selected,move,f,r,at,p.getYRot(),p.getXRot()).send();
        return true;
    }
    static void tick(Minecraft mc) {
        EmberSignal.expire(mc.level,mc.player==null?-1:mc.player.getId());
        hits.values().removeIf(h->!h.cue.equals(EmberCue.get(h.cue.actor())));
        AvengerAudio.tick(mc);
        var v=mc.player==null?null:EmberSignal.state(mc.player.getId());
        if (v==null || v.ticket()!=sent || mc.level.getGameTime()-at>12) {
            preview=null;
            preload=null;
            sent=0;
        }
    }
    static boolean waiting(int id) {
        var v=EmberSignal.state(id);
        return v!=null && sent!=0 && v.ticket()==sent;
    }
    private static boolean releasing(int actor,long now) {
        var cue=EmberCue.get(actor);
        return cue!=null && cue.move()==Move.RELEASE && now<cue.until();
    }
    static void hud(GuiGraphics g,Minecraft mc) {
        var v=EmberSignal.state(mc.player.getId());
        if (v==null) return;
        int x=g.guiWidth()/2,y=g.guiHeight()-55;
        long now=mc.level.getGameTime();
        Component label;
        if (!armed(mc)) label=Component.translatable("hud.cleavetime.avenger_still");
        else {
            for(int i=0;i<3;i++) {
                int px=x-13+i*13;
                int fill=i<v.sparks()?7:i>v.sparks()?0:(int)Math.clamp((40+now-v.refill())*7/40,0,7);
                for(int j=-4;j<=4;j++) {
                    int w=4-Math.abs(j);
                    g.fill(px-w-1,y-12+j,px+w+2,y-11+j,0xdf091723);
                    if(j>=4-fill && w>0) g.fill(px-w,y-12+j,px+w+1,y-11+j,j==0?0xffdefff8:0xff39dbcb);
                }
            }
            if (v.restraints()!=0) label=Component.translatable(v.sparks()==3 ?
                    "hud.cleavetime.avenger_break":"hud.cleavetime.avenger_bound");
            else if (releasing(v.actor(),now))
                label=Component.translatable("hud.cleavetime.avenger_unleashed");
            else if (hasPath(mc)) {
                var shot=EmberStrike.prepare(mc.player,v.lines(),false);
                label=shot==null?Component.translatable("hud.cleavetime.avenger_sweep"):
                        Component.translatable("hud.cleavetime.avenger_gather",shot.lines().size());
                int extent=(int)Math.clamp(v.until()-now,0,32);
                g.fill(x-extent,y-6,x+extent,y-5,0xba70eeef);
            } else if (v.sparks()==0)
                label=Component.translatable("hud.cleavetime.avenger_refill",Math.max(0,(v.refill()-now+19)/20));
            else label=Component.translatable(v.sparks()==3?"hud.cleavetime.avenger_ready":"hud.cleavetime.avenger");
        }
        RelicText.hint(g,mc.font,label.getVisualOrderText(),x,y,EDGE);
    }
    static EmberCue cue(LivingEntity actor) {
        if (preload!=null && actor==Minecraft.getInstance().player && waiting(actor.getId())) return preload;
        return EmberCue.get(actor.getId());
    }
    static AvengerImpact contact(EmberCue v,double now,AvengerSurface.Probe ground,boolean low) {
        if(v.beat()!=Beat.PUNCH || v.contacts().isEmpty() || now>=v.until())return null;
        var seen=hits.get(v.actor());
        // A re-delivered packet can be a different record for the very same blow.
        // Reuse the first visible frame and its ground sample for equal contacts.
        if(seen==null || !seen.cue.equals(v)) {
            seen=new AvengerImpact(v,now,ground,low);
            hits.put(v.actor(),seen);
        }
        return seen;
    }
    static boolean visible() { return preview!=null || !EmberCue.all().isEmpty(); }
    static void render(Minecraft mc,Matrix4f matrix,Vec3 eye,double now) {
        if(!visible())return;
        var m=new RitualMesh(mc.renderBuffers().bufferSource(),matrix,Vec3.ZERO,new Vec3(0,0,1),1);
        AvengerSculpt.Ink vertices=(a,b,c,d,rgb,alpha,outer)->{
            if(outer<0) m.quad(a,b,c,d,rgb,alpha);
            else if(outer==alpha) m.veil(a,b,c,d,rgb,alpha);
            else m.haze(a,b,c,d,rgb,alpha,outer);
        };
        var bloom=new AvengerGlow();
        var fire=new AvengerCinders(eye);
        var ink=AvengerSculpt.place(vertices,p->p.subtract(eye));
        if(preview!=null) {
            Vec3 toe=preview.add(0,.025,0);
            AvengerFlame.shard(ink,toe,new Vec3(0,0,.29),new Vec3(.17,0,0),EDGE,165);
        }
        boolean low=mc.options.particles().get()!=net.minecraft.client.ParticleStatus.ALL;
        var ground=AvengerSurface.in(mc.level);
        for(var v:EmberCue.all()) {
            if(!(mc.level.getEntity(v.actor()) instanceof AbstractClientPlayer p) || p.isInvisible() || !p.isAlive()
                    || v.prints().isEmpty() || p.position().distanceToSqr(eye)>78*78) continue;
            var at=net.minecraft.core.BlockPos.containing(v.prints().getLast().to().add(0,-.07,0));
            int color=mc.level.hasChunkAt(at)?mc.level.getBlockState(at).getMapColor(mc.level,at).col:0;
            if(v.move()==Move.RELEASE && (!mc.level.hasChunkAt(at) ||
                    mc.level.getBlockState(at).getCollisionShape(mc.level,at).isEmpty()))color=-1;
            boolean sparse=low || p.position().distanceToSqr(eye)>32*32;
            AvengerFlame.draw(ink,bloom,v,now,AvengerRig.hand(p),eye,sparse,color==0?0x70645c:color,
                    contact(v,now,ground,sparse),fire);
        }
        m.finish();
        fire.emit(mc,matrix);
        bloom.emit(mc,matrix,eye);
    }
}
