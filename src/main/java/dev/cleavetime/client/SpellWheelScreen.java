package dev.cleavetime.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.net.MindDial;
import dev.cleavetime.net.MindDial.Seal;
import dev.cleavetime.net.MindMenu;
import dev.cleavetime.net.VaultDraw;
import dev.cleavetime.vault.VaultTreasure;
import dev.cleavetime.net.SpellNet.Mode;
import java.util.EnumMap;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;
import static dev.cleavetime.net.MindDial.X;
import static dev.cleavetime.net.MindDial.Y;

final class SpellWheelScreen extends StaffControls.StaffScreen {
    private static final ResourceLocation RITUAL_MARKS=CleaveTime.id("textures/effect/ritual_marks.png");
    private record Sheet(ResourceLocation texture,int w,int h,int cols,int rows) {
        Sheet(String name,int w,int h,int cols,int rows) {
            this(CleaveTime.id("textures/gui/mind/"+name+".png"),w,h,cols,rows);
        }
        void draw(GuiGraphics g,int x,int y,int frame) { draw(g,x,y,w,h,frame); }
        void draw(GuiGraphics g,int x,int y,int width,int height,int frame) {
            g.blit(texture,x,y,width,height,(float)(frame%cols*w),(float)(frame/cols*h),w,h,w*cols,h*rows);
        }
    }
    private static final Sheet OCEAN=new Sheet("ocean",312,212,4,8), BED=new Sheet("clock_bed",216,216,1,1),
            FACE=new Sheet("clock_face",216,216,4,4), LIT=new Sheet("hour_lit",48,48,4,3),
            HANDS=new Sheet("hands",20,84,2,1), PIVOT=new Sheet("pivot",16,16,1,1);
    private static final EnumMap<Seal,Sheet> BUBBLES=new EnumMap<>(Seal.class), STREAMS=new EnumMap<>(Seal.class);
    private record Gear(Sheet art,int x,int y,int size,int teeth,int direction,double phase) {
        Gear meshed(Sheet art,int dx,int dy,int size,int teeth) {
            double a=Math.atan2(dy-y,dx-x);
            return new Gear(art,dx,dy,size,teeth,-direction,a+Math.PI-(Math.PI-this.teeth*(a-phase))/teeth);
        }
    }
    private static final Gear[] GEARS;
    static {
        for (Seal s:Seal.values()) {
            BUBBLES.put(s,new Sheet("bubble_"+s.art,64,64,8,8));
            STREAMS.put(s,new Sheet("stream_"+s.art,Math.abs(s.x-X)+30,Math.abs(s.y-Y)+30,4,4));
        }
        var brass=new Sheet("brass",96,96,1,1);
        var copper=new Sheet("copper",72,72,1,1);
        var pinion=new Sheet("pinion",48,48,1,1);
        var drive=new Gear(brass,-21,-15,68,23,1,.15);
        var second=drive.meshed(copper,21,18,49,16);
        GEARS=new Gear[]{drive,second,drive.meshed(pinion,-33,27,29,9),drive.meshed(pinion,17,-38,29,9),
                second.meshed(copper,-8,50,49,16)};
    }
    private final long opened=Util.getMillis();
    private long focused=opened, entered, handChanged, warped;
    private Seal seal;
    private static final Mode[] VAULTS={Mode.VAULT,Mode.CHAIN,Mode.VAULT_SKY};
    private int vault,treasure;
    private boolean drawing() { return !clock && seal==Seal.VAULT && hasShiftDown(); }
    private int chosen() {
        var owned=VaultDraw.owned(minecraft.player);
        return owned.isEmpty() ? -1 : owned.get(Math.floorMod(treasure,owned.size()));
    }
    private boolean plant;
    private int hour,slot;
    private double from,to;
    private Object level;
    private boolean leased,clock,waitForCentre;
    SpellWheelScreen() { super("mind.cleavetime.brain"); }
    private float scale() { return Math.min(width/512f,height/288f); }
    private float left() { return (width-512*scale())/2; }
    private float top() { return (height-288*scale())/2; }
    @Override protected void init() {
        if (!leased && minecraft.player!=null) {
            slot=minecraft.player.getInventory().selected;
            level=minecraft.level;
            MindMenu.send(MindMenu.OPEN);
            leased=true;
        }
        centerPointer();
    }
    private void centerPointer() {
        var w=minecraft.getWindow();
        GLFW.glfwSetCursorPos(w.getWindow(),(left()+X*scale())*w.getScreenWidth()/width,
                (top()+Y*scale())*w.getScreenHeight()/height);
        waitForCentre=true;
        warped=Util.getMillis();
    }
    private boolean usable() {
        return StaffControls.available(minecraft) && level==minecraft.level && minecraft.player.getInventory().selected==slot;
    }
    @Override public void tick() { if (!usable()) onClose(); }
    @Override public void removed() {
        if (leased && minecraft.getConnection()!=null) MindMenu.send(MindMenu.CLOSE);
        leased=false;
    }
    private void enterClock() {
        clock=true; entered=handChanged=Util.getMillis(); hour=0;
        from=to=MindMenu.clientHour()*30.0;
        centerPointer();
    }
    private void point(double x,double y,boolean canEnter) {
        x=(x-left())/scale(); y=(y-top())/scale();
        if(waitForCentre) {
            if(Math.hypot(x-X,y-Y)>4 && Util.getMillis()-warped<70) return;
            waitForCentre=false;
        }
        if (clock) {
            int next=MindDial.hour(x,y,hour);
            if (next==hour) return;
            long now=Util.getMillis();
            from=needle(now);
            hour=next;
            to=from+Math.IEEEremainder((hour==0?MindMenu.clientHour():hour)*30-from,360);
            handChanged=now;
        } else {
            Seal next=MindDial.hit(x,y);
            if (next!=seal) { seal=next; focused=Util.getMillis(); }
            if (canEnter && seal==Seal.TIME && Math.hypot(x-X,y-Y)>=76) enterClock();
        }
    }
    @Override public void mouseMoved(double x,double y) { point(x,y,true); }
    @Override public boolean keyPressed(int key,int scan,int mods) {
        return key==GLFW.GLFW_KEY_TAB || super.keyPressed(key,scan,mods);
    }
    @Override public boolean keyReleased(int key,int scan,int mods) {
        if (key!=GLFW.GLFW_KEY_TAB) return super.keyReleased(key,scan,mods);
        var w=minecraft.getWindow();
        point(minecraft.mouseHandler.xpos()*width/w.getScreenWidth(),minecraft.mouseHandler.ypos()*height/w.getScreenHeight(),false);
        commit();
        return true;
    }
    private boolean sky() { return unbound() && hasControlDown(); }
    private boolean unbound() { return seal==Seal.CLEAVE && hasShiftDown(); }
    private void commit() {
        if (usable()) {
            if (drawing()) {
                int source=chosen();
                if (source>=0) VaultDraw.request(minecraft.player,source);
                onClose();
                return;
            }
            if (clock && hour!=0) StaffControls.loadHour(hour);
            if (!clock && seal==Seal.TIME) { enterClock(); return; }
            if (!clock && seal==Seal.FLOWER) FlowerControls.select(plant);
            if (!clock && seal!=null) StaffControls.select(sky() ? dev.cleavetime.net.SpellNet.Mode.SKY : unbound() ? dev.cleavetime.net.SpellNet.Mode.UNBOUND : seal==Seal.VAULT ? VAULTS[vault] : seal.mode);
        }
        onClose();
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if (button==GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            if (clock) { clock=false; seal=null; hour=0; centerPointer(); }
            else onClose();
        } else if (button==GLFW.GLFW_MOUSE_BUTTON_LEFT) { point(x,y,false); commit(); }
        return true;
    }
    @Override public boolean mouseReleased(double x,double y,int button) { return true; }
    @Override public boolean mouseScrolled(double x,double y,double a,double b) {
        point(x,y,false);
        if (!clock && seal==Seal.FLOWER && b!=0) {
            plant=b>0;
            focused=Util.getMillis();
        }
        if (!clock && seal==Seal.VAULT && b!=0) {
            if (drawing()) treasure+=b<0?1:-1;
            else vault=Math.floorMod(vault+(b<0?1:-1),VAULTS.length);
            focused=Util.getMillis();
        }
        return true;
    }
    private String sealKey() {
        if (seal==Seal.FLOWER && plant) return "flower_keep";
        if (seal==Seal.VAULT) return switch(VAULTS[vault]) {
            case CHAIN -> "vault_chain";
            case VAULT_SKY -> "vault_sky";
            default -> "vault";
        };
        return sky()?"sky":unbound()?"unbound":seal.art;
    }
    private static float smooth(double x) {
        float v=Mth.clamp((float)x,0,1);
        return v*v*(3-2*v);
    }
    private double needle(long now) { return from+(to-from)*smooth((now-handChanged)/160.0); }
    @Override public void render(GuiGraphics g,int x,int y,float tick) {
        if (!usable()) { onClose(); return; }
        point(x,y,true);
        long now=Util.getMillis();
        double t=(now-opened)/1000.0;
        float rise=smooth(t/.43);
        g.fill(0,0,width,height,((int)(87*rise)<<24)|0x080c23);
        var p=g.pose(); p.pushPose();
        p.translate(left(),top(),0); p.scale(scale(),scale(),1);
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
        float entry=clock?smooth((now-entered)/700.0):0;
        if (entry<1) {
            p.pushPose(); p.translate(X,Y+7*(1-rise),0);
            float swell=.86f+.14f*rise-.05f*entry; p.scale(swell,swell,1); p.translate(-X,-Y,0);
            g.setColor(1,1,1,rise*(1-entry));
            OCEAN.draw(g,96,0,(int)(t*8)%32);
            if (seal!=null) STREAMS.get(seal).draw(g,Math.min(X,seal.x)-15,Math.min(Y,seal.y)-15,(int)(t*16/.98)%16);
            double age=(now-focused)/1000.0;
            for(Seal s:Seal.values()) {
                int frame=s!=seal?(int)(t*4)%16:age<1.5?16+(int)(age*16):40+(int)((age-1.5)*12)%24;
                BUBBLES.get(s).draw(g,s.x-32,s.y-32,frame);
            }
            p.popPose();
        }
        if (clock) {
            p.pushPose(); p.translate(X+(Seal.TIME.x-X)*(1-entry),Y+(Seal.TIME.y-Y)*(1-entry),0);
            float zoom=.14f+.86f*entry; p.scale(zoom,zoom,1);
            g.setColor(1,1,1,1); BED.draw(g,-108,-108,0);
            for(Gear wheel:GEARS) {
                p.pushPose(); p.translate(wheel.x,wheel.y,0);
                p.mulPose(Axis.ZP.rotation((float)(wheel.phase+wheel.direction*t*2*Math.PI*1.8/wheel.teeth)));
                wheel.art.draw(g,-wheel.size/2,-wheel.size/2,wheel.size,wheel.size,0); p.popPose();
            }
            FACE.draw(g,-108,-108,(int)(t*16*.82)%16);
            if(hour>0) {
                double a=hour*Math.PI/6;
                LIT.draw(g,(int)Math.round(70*Math.sin(a))-24,(int)Math.round(-70*Math.cos(a))-24,hour-1);
            }
            hand(g,MindMenu.clientHour()*30,0); hand(g,needle(now),1);
            PIVOT.draw(g,-8,-8,0); p.popPose();
        }
        g.setColor(1,1,1,1); p.popPose();
        Component label=clock ? (hour==0?Component.translatable("wheel.cleavetime.time"):hourName(hour))
                : seal==null?title:Component.translatable("mind.cleavetime."+sealKey());
        Component hint=clock?(hour==0?Component.translatable("mind.cleavetime.clock_hint"):Component.translatable("mind.cleavetime.h"+hour+".hint"))
                : Component.translatable(seal==null?"mind.cleavetime.brain_hint":"mind.cleavetime."+sealKey()+".hint");
        int cy=Math.round(top()+219*scale());
        int tint = clock ? RelicText.color(Mode.TIME) : seal == null ? 0xc1f9fa
                : RelicText.color(sky() ? Mode.SKY : seal.mode);
        if (drawing()) {
            int i=chosen();
            if (i<0) {
                caption(g,Component.translatable("mind.cleavetime.vault_empty"),cy,tint);
                caption(g,Component.translatable("mind.cleavetime.vault_recipe"),cy+12,0xe4dee9);
                return;
            }
            var stack=minecraft.player.getInventory().getItem(i);
            var blade=VaultTreasure.of(stack);
            int cx=width/2,mid=Math.round(top()+Y*scale());
            // The actual baked blade sits in a split, pulsing gold diamond on the key page.
            int r=14+(int)(2*Math.sin(t*5));
            for (int dy=-r;dy<=r;dy++) {
                int dx=r-Math.abs(dy);
                g.fill(cx-dx-2,mid+dy,cx+dx+2,mid+dy+1,0xda211623);
                if (Math.abs(dy)>2) {
                    g.fill(cx-dx-2,mid+dy,cx-dx,mid+dy+1,0xffffcb68);
                    g.fill(cx+dx,mid+dy,cx+dx+2,mid+dy+1,0xffffcb68);
                }
            }
            g.renderItem(stack,cx-8,mid-8);
            caption(g,stack.getHoverName(),cy,VaultMetal.titleColor(blade));
            caption(g,Component.translatable(blade.traitKey()),cy+12,0xf4e1cb);
            var source=i==VaultDraw.OFFHAND ? Component.translatable("mind.cleavetime.vault_offhand")
                    : Component.translatable("mind.cleavetime.vault_slot",i+1);
            caption(g,Component.translatable("mind.cleavetime.vault_draw",source),cy+24,0xffda93);
            return;
        }
        caption(g,label,cy,tint);
        caption(g,hint,cy+12,0xd9d4db);
        if (!clock && seal==Seal.FLOWER)
            caption(g,Component.translatable(plant?"mind.cleavetime.flower_down":"mind.cleavetime.flower_up"),cy+24,0xb2efcd);
        if (!clock && seal==Seal.VAULT)
            caption(g,Component.translatable("mind.cleavetime.vault_scroll",vault+1),cy+24,0xffda93);
        if (!clock && seal==Seal.CLEAVE && !sky())
            caption(g,Component.literal(unbound() ? "Ctrl + Shift · " : "Shift · ")
                    .append(Component.translatable(unbound() ? "mind.cleavetime.sky" : "mind.cleavetime.unlock")),cy+24,0xbba9cd);
    }
    static Component hourName(int h) { return Component.translatable("mind.cleavetime.h"+h); }
    private void caption(GuiGraphics g,Component message,int y,int color) {
        int w=font.width(message),x=width/2;
        g.fill(x-w/2-4,y-2,x+(w+1)/2+4,y+font.lineHeight+1,0xc0151825);
        g.drawCenteredString(font,message,x,y,color);
    }
    private static void hand(GuiGraphics g,double degrees,int frame) {
        var p=g.pose(); p.pushPose(); p.mulPose(Axis.ZP.rotationDegrees((float)degrees));
        HANDS.draw(g,-10,-66,frame); p.popPose();
    }
    static void countMark(GuiGraphics gui,int x,int y,int count) {
        if (count<1 || count>7) return;
        var mark=RitualMarks.get(Integer.toString(count));
        int w=Math.round((float)mark.aspect()*10);
        gui.blit(RITUAL_MARKS,x-w/2,y,w,10,mark.u0()*1024,mark.v0()*1024,
                Math.round((mark.u1()-mark.u0())*1024),Math.round((mark.v1()-mark.v0())*1024),1024,1024);
    }
}
