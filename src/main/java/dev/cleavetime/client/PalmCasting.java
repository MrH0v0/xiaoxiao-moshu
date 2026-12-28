package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.net.MindMenu;
import dev.cleavetime.net.SpellNet;
import dev.cleavetime.net.SpellNet.Mode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import static dev.cleavetime.client.RitualFrame.smooth;

/** All hand effects live on the model, never in the inventory or the HUD. */
@EventBusSubscriber(modid=CleaveTime.ID,value=Dist.CLIENT)
public final class PalmCasting {
    private static Mode mode;
    private static long opened,closed;
    private static int slot;
    static void begin(Minecraft game, Mode selected){
        mode=selected.sword==null && selected!=Mode.MOON && selected!=Mode.EXPLOSION && selected!=Mode.EA
                && selected!=Mode.FLOWER && selected!=Mode.GAE_BOLG && selected!=Mode.AVENGER && selected!=Mode.RHONGOMYNIAD && !selected.treasury()?selected:null;
        opened=game.level.getGameTime();closed=-1;
        slot=game.player.getInventory().selected;
    }
    static void end(boolean release){
        if(!release)mode=null;
        else if(mode!=null)closed=Minecraft.getInstance().level.getGameTime();
    }
    private record Seal(Mode type,double alpha,double drive,double age) {
        boolean phase(){return type==Mode.CLEAVE || type==Mode.UNBOUND;}
        void phaseAt(PoseStack mat,MultiBufferSource out,Vec3 origin,Vec3 right,Vec3 up,boolean body) {
            boolean open=type==Mode.UNBOUND;
            double radius=open?(body?.30:.198):(body?.222:.156);
            PhaseSeal.draw(mat,out,origin,right,up,radius,alpha,drive,age,body,open);
            var relief=StaffControls.relief();
            if(open && relief!=null)relief.draw(mat,out,origin,right,up,alpha,body,radius);
        }
    }
    private static Seal seal(LivingEntity actor,float partial){
        if(!actor.isAlive() || !actor.getMainHandItem().isEmpty())return null;
        var game=Minecraft.getInstance();
        var state=SpellNet.clientState();
        double now=actor.level().getGameTime()+(double)partial;
        if ((actor!=game.player || state.mode().treasury()) && actor instanceof net.minecraft.world.entity.player.Player player) {
            var pose=VaultEffects.gesture(player,partial);
            if (pose!=null) return new Seal(Mode.VAULT,pose[0],pose[1],now);
        }
        if(actor!=game.player || state.mode()==Mode.RHO_AIAS){
            var ward=RhoAiasEffects.stance(actor,partial);
            return ward==null?null:new Seal(Mode.RHO_AIAS,ward.brace(),ward.pressure()*.30,now%2400);
        }
        if(mode==null || slot!=game.player.getInventory().selected || state.mode()!=mode || !SpellNet.canCast(game.player))return null;
        double age=now-opened;
        double end=closed<0?-1:now-closed;
        if(mode==Mode.SKY && closed>=0){
            if(StaffControls.eclipse()==null)return null;
            end=StaffControls.eclipseEnd();
        }
        if(mode==Mode.TIME && MindMenu.clientHour()==12){
            if(state.phase()==SpellNet.Phase.CANCELLED || state.phase()==SpellNet.Phase.IDLE && age>6)return null;
            if(state.phase()==SpellNet.Phase.RELEASED){
                end=TemporalEffects.releaseAge();
                if(end<0)return null;
            }
        }
        if(mode.fold() && !state.aiming() && end<0 && age>7)return null;
        if(end>=12 || age<0)return null;
        double power=smooth((age+.35)/4)*(1-smooth((end-4)/8));
        double drive=smooth((end+.5)/2.5)*(1-smooth((end-3)/8));
        return power<=.001?null:new Seal(mode,power,drive,age);
    }
    private static int side(LivingEntity actor){return actor.getMainArm()==HumanoidArm.RIGHT?1:-1;}

    @SubscribeEvent public static void hand(RenderHandEvent e){
        var p=Minecraft.getInstance().player;
        if(p==null || p.isInvisible())return;
        var mat=e.getPoseStack();var out=e.getMultiBufferSource();int sign=side(p);
        if (MoonEffects.hand(mat,out,p,e.getPackedLight(),e.getPartialTick(),e.getHand(),e.getItemStack())) {
            e.setCanceled(true);
            return;
        }
        boolean main=e.getHand()==InteractionHand.MAIN_HAND;
        if(main && RhongoRelic.visible(p)){
            e.setCanceled(true);
            if(Minecraft.getInstance().getCameraEntity()!=p)return;
            mat.pushPose();
            RhongoRelic.hand(p,mat,out,e.getPackedLight(),e.getPartialTick());
            mat.popPose();
            return;
        }
        if(!main && !VaultHands.returningToOffhand(p))return;
        var vault=VaultHands.state(p,e.getPartialTick());
        if(vault!=null){
            e.setCanceled(true);
            mat.pushPose();
            if(main)VaultHands.hand(p,mat,out,e.getPackedLight(),vault);
            mat.popPose();
            return;
        }
        if(!main || !e.getItemStack().isEmpty() && !e.getItemStack().is(CleaveTime.EXPLOSION_STAFF.get()))return;
        var avenger=AvengerRig.first(p,e.getPartialTick());
        if(avenger!=null) {
            e.setCanceled(true);
            mat.pushPose();
            AvengerRig.firstPerson(mat,out,p,avenger,e.getPackedLight());
            mat.popPose();
            return;
        }
        var spear=GaeBolgEffects.pose(p,e.getPartialTick());
        if(spear!=null) {
            e.setCanceled(true);
            mat.pushPose();
            GaeBolgEffects.handModel(p,mat,out,e.getPackedLight(),spear,sign);
            mat.popPose();
            return;
        }
        var staff=ExplosionCaster.pose(p,e.getPartialTick());
        if(staff!=null){
            e.setCanceled(true);
            var pose=ExplosionCaster.inHand(staff,sign);
            mat.pushPose();
            if(staff.material()==1 && staff.lift()==0 && staff.brace()==0) {
                SwordCarry.moveHand(mat,p.getMainArm(),e.getSwingProgress(),e.getEquipProgress());
                mat.translate(-.56F*sign,.52F,.72F);
            }
            SwordArms.drawViewArm(mat,out,SwordRelic.lit(e.getPackedLight(),.32+.4*staff.brace()),p,p.getMainArm(),
                    SwordArms.centered(staff.grip(sign),p.getMainArm()));
            ProjectedRelic.drawStaff(mat,out,pose,staff);
            mat.popPose();
            return;
        }
        if(FlowerHands.view(p,mat,out,e.getPackedLight(),e.getPartialTick())){e.setCanceled(true);return;}
        var s=seal(p,e.getPartialTick());
        if(s==null)return;
        e.setCanceled(true);
        mat.pushPose();
        if(s.type.cleave())StaffControls.transformGesture(mat,p.getMainArm());
        double a=s.alpha;
        if (s.type==Mode.VAULT) {
            Vec3 shoulder=new Vec3(sign*.44,-.62,-.035);
            Vec3 wrist=new Vec3(sign*(.51-.14*a-.09*s.drive),-.58+.38*a+.036*s.drive,-.56-.21*a-.115*s.drive);
            SwordArms.drawArm(mat,out,SwordRelic.lit(e.getPackedLight(),.62*a),p,p.getMainArm(),shoulder,wrist,1,1);
            mat.popPose();
            return;
        }
        Vec3 palm=new Vec3(sign*(.55-.05*a-.10*s.drive),-.58+.29*a+.046*s.drive,-.68-.19*a-.10*s.drive);
        if(s.type.cleave()) palm=palm.add(.145*sign,-.137,0);
        SwordArms.drawViewArm(mat,out,SwordRelic.lit(e.getPackedLight(),a*.68),p,p.getMainArm(),palm);
        Vec3 origin=palm.add(-.018*sign,.13,-.14);
        if(s.type==Mode.SKY){
            var sun=StaffControls.eclipse();
            if(sun!=null)sun.draw(mat,out,palm.add(.055*sign,.278,-.096),.124,s.alpha,s.age);
        }else if(s.phase()) {
            s.phaseAt(mat,out,palm.add(.026*sign,s.type==Mode.UNBOUND?.202:.279,-.064),
                    new Vec3(.96,0,.28*sign),new Vec3(0,1,0),false);
        } else new Pattern(mat,out,s,origin,new Vec3(.97,.02,-.24*sign),new Vec3(0,1,.07)).draw();
        mat.popPose();
    }
    public static void poseArms(PlayerModel<?> m,LivingEntity p,float partial){
        if (MoonEffects.pose(m,p,partial)) return;
        if(VaultHands.pose(m,p,partial))return;
        if(AvengerRig.pose(m,p,partial))return;
        if(GaeBolgStance.pose(m,p,partial))return;
        if(FlowerHands.pose(m,p,partial))return;
        if(RhongoRelic.visible(p)){ RhongoRelic.arm(m,p,partial); return; }
        var s=seal(p,partial);
        if(s==null || s.type==Mode.RHO_AIAS)return;
        if(s.type==Mode.VAULT && VaultHands.volleyPose(m,p,partial,s.alpha,s.drive))return;
        int side=side(p);
        var arm=side>0?m.rightArm:m.leftArm;
        arm.xRot+=(float)((m.head.xRot-1.50-arm.xRot)*s.alpha-.16*s.drive);
        double spread=s.type.cleave()?.40:.09;
        arm.yRot+=(float)((m.head.yRot+spread*side-arm.yRot)*s.alpha);
        (side>0?m.rightSleeve:m.leftSleeve).copyFrom(arm);
    }
    static void body(LivingEntity p,PlayerModel<?> model,PoseStack mat,MultiBufferSource out,int light,float partial){
        if(p.isInvisible() || MoonEffects.palm(p,model,mat,out,partial))return;
        if(VaultHands.body(p,mat,out,partial))return;
        if(AvengerRig.body(p,model,mat,out,partial))return;
        if(GaeBolgSteel.body(p,model,mat,out,partial))return;
        if(FlowerHands.body(p,model,mat,out,partial))return;
        if(RhongoRelic.visible(p)){ RhongoRelic.body(p,model,mat,out,light,partial); return; }
        var staff=ExplosionCaster.pose(p,partial);
        var s=seal(p,partial);
        if(staff==null && (s==null || s.type==Mode.VAULT))return;
        int side=side(p);
        Vec3 grip=SwordCarry.wrist(model,p.getMainArm());
        Vec3 forward=new Vec3(0,0,-1).xRot(-model.head.xRot).yRot(model.head.yRot);
        Vec3 right=new Vec3(-1,0,0).yRot(model.head.yRot),up=right.cross(forward);
        if(staff!=null){
            var a=ExplosionCaster.inHand(staff,side);
            Vec3 axis=right.scale(a.axis().x).add(up.scale(a.axis().y)).subtract(forward.scale(a.axis().z));
            Vec3 edge=right.scale(a.cross().x).add(up.scale(a.cross().y)).subtract(forward.scale(a.cross().z));
            var pose=ExplosionCaster.heldAt(grip,axis,edge);
            ProjectedRelic.drawStaff(mat,out,pose,staff);
            if(staff.lift()>0) ExplosionEffects.bodyTip(p.getUUID(),mat.last().pose(),pose);
        }else if(s.type==Mode.SKY){
            var sun=StaffControls.eclipse();
            if(sun!=null)sun.draw(mat,out,grip.add(up.scale(.34)).add(right.scale(.055*side)),.176,s.alpha,s.age);
        }else if(s.phase()){
            s.phaseAt(mat,out,grip.add(up.scale(s.type==Mode.UNBOUND?.19:.32)).add(right.scale(.04*side)),right,up,true);
        }else{
            new Pattern(mat,out,s,grip.add(forward.scale(.19)),right,up).draw();
        }
    }

    private static final class Pattern {
        static final double TAU=2*Math.PI;
        final HandLight lines;
        final Seal s;
        final Vec3 center,x,y;
        final double scale;
        final int color;
        Pattern(PoseStack mat,MultiBufferSource out,Seal state,Vec3 origin,Vec3 across,Vec3 up){
            lines=new HandLight(mat,out);s=state;center=origin;
            scale=.238*(.46+.54*s.alpha+.18*s.drive);
            x=across.scale(scale);y=up.scale(scale);
            color=switch(s.type){case TIME -> 0xffbe46; case RHO_AIAS -> 0xff4bbb;
                default -> 0x62cfff;};
        }
        Vec3 point(double angle,double radius){return center.add(x.scale(Math.cos(angle)*radius)).add(y.scale(Math.sin(angle)*radius));}
        void line(Vec3 a,Vec3 b,double w){lines.stroke(a,b,w*scale,w*scale,color,s.alpha);}
        void arc(double radius,double start,double span,Vec3 shift,double width){
            int n=(int)Math.ceil(15*span);
            Vec3 prev=point(start,radius).add(shift);
            for(int j=1;j<=n;j++){
                Vec3 next=point(start+span*j/n,radius).add(shift);
                line(prev,next,width);prev=next;
            }
        }
        void jewel(double a,double r,double w){
            Vec3[] p={point(a,r-w),point(a+w*.38,r),point(a,r+w),point(a-w*.38,r)};
            for(int j=0;j<4;j++)line(p[j],p[(j+1)%4],.012);
        }
        void draw(){
            arc(1,0,TAU,Vec3.ZERO,.013);
            arc(.953,0,TAU,Vec3.ZERO,.006);
            if(s.type==Mode.TIME){
                for(int j=0;j<60;j++){
                    double t=TAU*j/60;
                    line(point(t,j%5==0?.744:.90),point(t,.94),j%5==0?.015:.006);
                    if(j%15==0)jewel(t,1.05,.109);
                }
                double a=TAU*(.25-MindMenu.clientHour()/12.);
                jewel(a,.54,.14);
                line(point(a,-.1),point(a,.80),.019);
                double turn=Math.PI/2-TAU*Math.min(1,s.age/SpellNet.CAST_TICKS);
                if(MindMenu.clientHour()==12)line(center,point(turn,.82),.009);
                lines.star(point(a,.84),.05,color,s.alpha);
            }else if(s.type==Mode.RHO_AIAS){
                for(int k=0;k<7;k++){
                    double a=Math.PI/2+TAU*k/7;
                    jewel(a,1.01,.11);
                    for(int side=-1;side<=1;side+=2){
                        Vec3 prev=center;
                        for(int j=1;j<=13;j++){
                            double t=j/13.;
                            Vec3 next=point(a+side*.40*Math.sin(Math.PI*(.16+.84*t)),.90*t);
                            line(prev,next,.013);prev=next;
                        }
                    }
                }
            }else{
                for(int i=0;i<4;i++){
                    double a=i*Math.PI/2;
                    jewel(a,1,.095);
                    for(int k=0;k<3;k++){
                        double q=a+k*.24+(s.type==Mode.FOLD_AUTO?.019*s.age:0),r=.87-k*.22;
                        line(point(q,r),point(q+Math.PI/2,r),.011);
                    }
                }
            }
            lines.star(center,.054,color,s.alpha);
        }
    }
}
