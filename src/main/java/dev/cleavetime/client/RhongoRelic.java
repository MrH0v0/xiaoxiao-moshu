package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.rhongo.LanceMove;
import dev.cleavetime.rhongo.RhongoSignal;
import dev.cleavetime.rhongo.Rhongomyniad;
import dev.cleavetime.rhongo.RhongoSignal.Phase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.RhongoEffects.*;

/** A woven mint crystal that opens into a white spindle, flowing gold and a separate pommel halo. */
final class RhongoRelic {
    private static final ResourceLocation PIXEL=CleaveTime.id("textures/effect/projection_cell.png");
    private static final int SILVER=0xe0e8fa, STEEL=0x61778f, FROST=0xc1fff1;
    private static final double TAU=Math.PI*2;
    // Keep the near grip compact. Give the distant crystal its own length to
    // compensate for foreshortening without scaling the guard over the target.
    private static final double VIEW_AXIS=.462, VIEW_WIDTH=1.53, VIEW_HOLD=.244;
    private static final double BLADE=2.36, VIEW_BLADE=11.28, EXTENSION=.27;
    // The flame, the stroke and the actual metal tip all terminate here.
    static final double VIEW_REACH=VIEW_AXIS*(VIEW_HOLD+.45+VIEW_BLADE);

    // The hand sits against the cage. Only a two-handed wind-up needs room for
    // the front fist. Slide along the shank, without changing the blade itself.
    private static double shank(RhongoStance key) {
        return VIEW_HOLD+.66*RhongoStance.ease(key.brace());
    }
    private RhongoRelic() {}

    static boolean visible(LivingEntity actor) {
        if (!(actor instanceof AbstractClientPlayer)) return false;
        if (actor.getMainHandItem().is(CleaveTime.RHONGOMYNIAD.get())) return true;
        var s=RhongoSignal.get(actor.level(),actor.getId());
        return actor.getMainHandItem().isEmpty() && s!=null && s.phase()==Phase.PROJECT;
    }

    static void arm(PlayerModel<?> model, LivingEntity p, float partial) {
        SwordEffects.preserveStance(model);
        RhongoStance.read(p,partial).apply(model,p,partial);
    }
    static void body(LivingEntity p, PlayerModel<?> model, PoseStack mat, MultiBufferSource out, int light, float partial) {
        var key=RhongoStance.read(p,partial);
        var f=new Vec3(0,0,-1).xRot(-model.head.xRot).yRot(model.head.yRot);
        var right=new Vec3(-1,0,0).yRot(model.head.yRot);
        var up=right.cross(f);
        Vec3 grip=SwordCarry.wrist(model,key.castArm(p));
        double now=p.level().getGameTime()+(double)partial;
        var stroke=RhongoSignal.motion(p.level(),p.getId());
        Vec3 axis=key.axis(right,up,f);
        if (stroke!=null) {
            double age=now-stroke.strikeAt(), best=0;
            int beat=-1;
            var s=RhongoSignal.get(p.level(),p.getId());
            var contact=s==null ? null : s.contact();
            var move=stroke.move();
            boolean sweep=move==LanceMove.EXTRA && age<move.tick(3)+4;
            boolean stopped=contact!=null && contact.blocked();
            if (sweep) {
                // Follow a continuous centre line throughout the cut, not a succession of late aim corrections.
                beat=0;
                for (int j=1;j<4;j++) if (age>(move.tick(j-1)+move.tick(j))*.5) beat=j;
                best=RhongoStance.ease(age/2.2)*(1-RhongoStance.ease((age-move.tick(3)-1.36)/2.64));
                if (stopped) {
                    beat=contact.beat();
                    best*=1-RhongoStance.ease((age-move.tick(beat)-.15)/3.2);
                }
            } else for(int i=0;i<move.count();i++) {
                if (contact!=null && (stopped || move==LanceMove.CHARGE) && i>contact.beat()) break;
                double w=RhongoStance.pulse(age,move.tick(i),1.19,.32,1.52);
                if (w>best) { best=w; beat=i; }
            }
            if (beat>=0) {
                // Aim the point (or the butt) from the moving wrist onto the server's locked ray.
                var dir=sweep?new RhongoFlourish(stopped?Math.min(age,move.tick(beat)):age).direction(stroke.facing())
                        :stroke.facing().yRot((float)Math.toRadians(move.yaw(beat)));
                double length=move.reach(beat);
                boolean butt=beat==0 && (move==LanceMove.LEFT || move==LanceMove.RIGHT);
                if (contact!=null && contact.beat()==beat) {
                    Vec3 start=p.getEyePosition(partial).add(0,p.getVehicle()==null?-.18:-.85,0);
                    // Very close contacts cannot reverse a spear through its wielder.
                    double impact=Math.clamp(contact.at().subtract(start).dot(dir),butt?.9:1.72,length);
                    double carry=sweep && !stopped?1-RhongoStance.ease((age-move.tick(beat))/1.65):1;
                    length+=(impact-length)*carry;
                }
                float bodyYaw=(float)Math.toRadians(net.minecraft.util.Mth.rotLerp(partial,p.yBodyRotO,p.yBodyRot));
                var aim=dir.yRot(bodyYaw);
                double scale=.9375*p.getScale();
                double h=p.getEyeHeight()-(p.getVehicle()==null?.18:.85);
                var end=new Vec3(aim.x*length/scale,1.5-(h+aim.y*length)/scale,-aim.z*length/scale);
                var target=end.subtract(grip).normalize().scale(butt?-1:1);
                var adjusted=axis.lerp(target,best);
                if (adjusted.lengthSqr()>.005) axis=adjusted.normalize();
            }
        }
        var channel=RhongoSignal.get(p.level(),p.getId());
        if (channel!=null && (channel.planting() || channel.phase()==Phase.TAKE)) {
            double t=channel.plantAge(now);
            float yaw=(float)Math.toRadians(net.minecraft.util.Mth.rotLerp(partial,p.yBodyRotO,p.yBodyRot));
            Vec3 path=turn(p,partial,t).yRot(yaw);
            // Model coordinates point down and back. Carry the tip over the
            // outside of the wrist until the final thrust reaches the ground.
            axis=axis.lerp(new Vec3(path.x,-path.y,-path.z),RhongoStance.ease((t-1.82)/3.09)).normalize();
        }
        if (channel!=null && channel.launchOffset()!=null && key.release()>.01) {
            float yaw=(float)Math.toRadians(net.minecraft.util.Mth.rotLerp(partial,p.yBodyRotO,p.yBodyRot));
            Vec3 ray=new Vec3(0,.16,0).subtract(channel.launchOffset()).normalize().yRot(yaw);
            var aimed=new Vec3(ray.x,-ray.y,-ray.z);
            // A backwards or point-blank shot must never twist the blade back through the shoulder.
            if (axis.dot(aimed)>.35 && channel.launchOffset().lengthSqr()>4)
                axis=axis.lerp(aimed,key.release()).normalize();
        }
        boolean empty=RhongoSeal.freeHand(channel,stroke,now);
        if (!empty) draw(mat,out,light,grip,right,up,axis,key,now,null,0,0);
        if (channel!=null && channel.phase()!=Phase.IDLE && stroke==null) {
            var neck=model.body;
            if (channel.phase()==Phase.MANIFEST) {
                var pivot=new Vec3(neck.x/16.,neck.y/16.,neck.z/16.);
                var matrix=mat.last().pose();
                if(matrix.m30()*matrix.m30()+matrix.m31()*matrix.m31()+matrix.m32()*matrix.m32()<32*32) {
                    // Emissive glass writes colour only. The twisting fabric has to
                    // occlude the light field and travelling haze behind the shoulders.
                    var surface=out.getBuffer(RenderType.entityTranslucent(PIXEL,false));
                    RhongoMantle.loft(new Shaft(mat.last(),surface,pivot,new Vec3(0,1,0),right,f,
                            LightTexture.FULL_BRIGHT),neck.yRot,now-channel.started());
                }
            }
            if(!empty) RhongoAdvent.cast(mat,out,grip,axis,right,false,channel,now,BLADE+.45);
        }
    }
    /** Same steel, crystal, thirteen catches, corona and travelling braid as the one in the fist.
     * The hand slides off the grip at contact. The world origin is never the current camera or wrist. */
    static void anchored(Minecraft game,org.joml.Matrix4f pose,Vec3 camera,RhongoSignal s,double now) {
        var at=s.socket().subtract(camera);
        if (at.lengthSqr()>112*112) return;
        var owner=game.level.getEntity(s.actor());
        float scale=owner instanceof LivingEntity actor ? actor.getScale() : 1;
        double age=now-s.started();
        double flare=s.phase()==Phase.MANIFEST ? .294+.706*RhongoStance.ease((age-Rhongomyniad.REVEAL+.16)/.42) : 1;
        double fade=s.phase()==Phase.FLASH ? 1-RhongoStance.ease((age-1)/8) : 1;
        if (fade<=.01) return;
        var state=new RhongoStance(0,0,0,0,0,0,0,1,0,0,flare,13,0,0,1,0,0,0,0);
        var mat=new PoseStack();
        mat.mulPose(pose);
        mat.translate(at.x,at.y+Rhongomyniad.HANDLE*scale*fade,at.z);
        float size=(float)(.9375*scale*fade);
        mat.scale(size,size,size);
        var out=game.renderBuffers().bufferSource();
        var across=new Vec3(-s.facing().z,0,s.facing().x);
        if (across.lengthSqr()<.001) across=new Vec3(-1,0,0);
        draw(mat,out,LightTexture.FULL_BRIGHT,Vec3.ZERO,across.normalize(),new Vec3(0,1,0),
                new Vec3(0,-1,0),state,now,null,0,0);
        out.endBatch(RenderType.entityCutoutNoCull(PIXEL));
        out.endBatch(RenderType.entityTranslucentEmissive(PIXEL,false));
        out.endBatch(RitualMesh.LIGHT);
    }

    // One trajectory for both views, traversed backwards on the draw.
    // With a 2.9 m blade, turning vertically while the wrist is still rising
    // puts half the blade under the pavement long before the stamp.
    private static Vec3 turn(LivingEntity p,float partial,double t) {
        double sweep=RhongoStance.ease((t-4.15)/8);
        double drive=RhongoStance.ease((t-(Rhongomyniad.STAMP-1.68))/1.68);
        double yaw=p.getViewYRot(partial)-(58-44*sweep);
        double pitch=5.6+20.3*sweep;
        return Rhongomyniad.sight((float)yaw,(float)(pitch+(90-pitch)*drive));
    }

    static void hand(AbstractClientPlayer p,PoseStack mat,MultiBufferSource out,int light,float partial) {
        var key=RhongoStance.read(p,partial);
        HumanoidArm main=key.castArm(p);
        int sign=main==HumanoidArm.RIGHT?1:-1;
        double now=p.level().getGameTime()+(double)partial;
        var window=Minecraft.getInstance().getWindow();
        double viewport=(double)window.getWidth()/Math.max(1,window.getHeight())*9/16;
        double fit=Math.clamp(viewport,.55,1);
        double length=VIEW_REACH+VIEW_AXIS*(shank(key)-VIEW_HOLD+EXTENSION*key.flare());
        var channel=RhongoSignal.get(p.level(),p.getId());
        var motion=RhongoSignal.motion(p.level(),p.getId());
        if (RhongoSeal.freeHand(channel,motion,now)) {
            if (channel.planting() || channel.phase()==Phase.TAKE) {
                double away=RhongoSeal.open(channel,now);
                if (away<1) {
                    var camera=Minecraft.getInstance().gameRenderer.getMainCamera();
                    var contact=RhongoExposure.inHand(camera,channel.socket().add(0,Rhongomyniad.HANDLE*p.getScale(),0).subtract(camera.getPosition()));
                    // Vanishing point shared with the world. Drop the hand if the player turns away.
                    if (contact.z<-.24 && Math.abs(contact.x)<-contact.z*1.4) {
                        var wrist=contact.lerp(new Vec3(sign*.83,-1.07,-.52),away);
                        var shoulder=RhongoView.elbow(wrist,sign,fit,false,1-away);
                        SwordArms.drawArm(mat,out,SwordRelic.lit(light,.52),p,main,shoulder,wrist,.917f,.917f);
                    }
                }
            }
            return;
        }
        var view=new RhongoView(key,channel,motion,
                sign,p.getVehicle()!=null,now,viewport,length);
        var pose=view.pose();
        double transfer=0;
        if(channel!=null && (channel.planting() || channel.phase()==Phase.TAKE) && !view.moving()) {
            // Resolve the hand against the same point in the level before the stamp.
            // Project the physical blade and its right-hand grip through the hand lens together.
            double t=channel.plantAge(now);
            var camera=Minecraft.getInstance().gameRenderer.getMainCamera();
            var foot=channel.socket()!=null ? channel.socket() : Rhongomyniad.predictSocket(p,partial);
            double lift=.338*(1-RhongoStance.ease((t-11.1)/2.9));
            var wrist=RhongoExposure.inHand(camera,foot.add(0,(Rhongomyniad.HANDLE+lift)*p.getScale(),0).subtract(camera.getPosition()));
            if(wrist.z<-.24 && Math.abs(wrist.x)<-wrist.z*1.4) {
                transfer=RhongoStance.ease((t-4.25)/4.49);
                var down=RhongoExposure.inHand(camera,turn(p,partial,t).scale((.45+BLADE+EXTENSION*key.flare())*.9375*p.getScale()));
                pose=new RhongoView.Pose(pose.grip().lerp(wrist,transfer),
                        pose.axis().lerp(down.normalize(),transfer).normalize(),pose.roll()*(1-transfer),pose.tail(),pose.fit());
                length+=(down.length()-length)*transfer;
            }
        }
        var grip=pose.grip();
        // A single rigid block from sleeve to fist. The elbow leads an
        // extension and tucks under the shoulder on a pull, never telescopes.
        var shoulder=RhongoView.elbow(grip,sign,fit,false,key.vertical());
        final float arm=.917f;
        double clasp=key.brace();
        if (clasp>.001 && p.getOffhandItem().isEmpty()) {
            // Approach from below the near plane. The free hand is drawn first and meets the same shank.
            // Grip at the inner face of the second fist. The high hand approaches across
            // the frame, leaving a visible strip of the shank between the two sleeves.
            var grasp=grip.add(pose.axis().scale(.379-.112*key.raise()-.061*key.release()))
                    .add(-sign*.079,0,0);
            var tucked=new Vec3(-sign*.43*fit,-.95,-.52);
            var support=tucked.lerp(grasp,RhongoStance.ease(clasp));
            var start=RhongoView.elbow(support,-sign,fit,true,0);
            SwordArms.drawArm(mat,out,SwordRelic.lit(light,.24+key.power()*.6),p,
                    sign==1?HumanoidArm.LEFT:HumanoidArm.RIGHT,start,support,arm,arm);
        }
        SwordArms.drawArm(mat,out,SwordRelic.lit(light,.24+key.power()*.6),p,main,
                shoulder,grip,arm,arm);
        // At the hand-over the full third-person geometry meets the same grip, even in first person.
        Vec3 socket=grip.add(pose.axis().scale(shank(key)*VIEW_AXIS*key.form()*(1-transfer)));
        draw(mat,out,light,socket,new Vec3(1,0,0),new Vec3(0,1,0),pose.axis(),key,now,pose,transfer,length);
        if (view.moving()) view.wake(new HandLight(mat,out.getBuffer(RitualMesh.LIGHT)),pose);
        if (channel!=null && channel.phase()!=Phase.IDLE && !view.moving()) {
            RhongoExposure.arm(mat,grip,grip.add(pose.axis().scale(length*key.form())));
            RhongoAdvent.cast(mat,out,grip,pose.axis(),new Vec3(sign,0,0),true,channel,now,length);
        }
    }

    private static void draw(PoseStack mat,MultiBufferSource out,int light,Vec3 grip,Vec3 right,Vec3 up,Vec3 axis,
                             RhongoStance state,double now,RhongoView.Pose view,double transfer,double length) {
        // A narrow viewport draws the hand inward. Also pull in the outer
        // edge of the open guard so it cannot cover the lock indicator.
        boolean eyes=view!=null;
        double scale=eyes?VIEW_AXIS:1, width=eyes?VIEW_WIDTH*(.54+.46*view.fit()):1;
        if (transfer>0) width+=(.9375*RhongoExposure.worldToHand-width)*transfer;
        Vec3 across=axis.cross(up);
        across=across.lengthSqr()<.001?right:across.normalize();
        if (!eyes && state.vertical()>0 || transfer>.001) {
            // Resolve roll from the shoulders while the player's gaze can cross the upright shaft.
            Vec3 x=right;
            Vec3 fixed=x.subtract(axis.scale(x.dot(axis)));
            if (fixed.lengthSqr()>.001) {
                across=eyes?across.lerp(fixed.normalize(),transfer).normalize():fixed.normalize();
            }
        }
        if (!eyes && state.brace()>0 && state.raise()>0) {
            // Use the shoulder line at the pole, where the head-space up vector is ambiguous.
            var fixed=right.subtract(axis.scale(axis.dot(right)));
            if (fixed.lengthSqr()>.001) {
                double f=RhongoStance.ease(state.raise()/.68);
                across=across.lerp(fixed.normalize(),f).normalize();
            }
        }
        if (eyes) across=across.scale(Math.cos(view.roll())).add(axis.cross(across).scale(Math.sin(view.roll())));
        var mesh=new Shaft(mat.last(),out.getBuffer(RenderType.entityCutoutNoCull(PIXEL)),
                grip,axis.scale(scale),across.scale(width),axis.cross(across).normalize().scale(width),
                SwordRelic.lit(light,Math.max(.23+state.power()*.62,state.vertical()*state.flare())));
        double form=state.form();
        if (form<.16) return;
        // Keep the same ferrule and the same blade length through the inversion.
        var rear=mesh;
        if (!eyes || transfer>.001) {
            if (eyes) rear=new Shaft(mesh.mat,mesh.ink,grip,axis.scale(.9375*transfer),
                    mesh.edge,mesh.cross,mesh.light);
            rear.section(-.91*form,.002,-.735*form,.050,STEEL,SILVER);
            rear.section(-.735*form,.050,-.669*form,.027,STEEL,SILVER);
            rear.section(-.669*form,.028,.054*form,.027,0x617492,0xe8f3ff);
            rear.section(-.704*form,.046,-.652*form,.035,0x91a4bd,0xf3fcff);
            rear.section(-.34*form,.032,-.25*form,.035,STEEL,SILVER);
            for(int i=0;i<3;i++) rear.section((-.61+i*.198)*form,.035,(-.585+i*.198)*form,.032,STEEL,SILVER);
        }
        if (eyes && transfer<.999) {
            // Keep all of the short metalwork between the palm and the socket.
            double reach=shank(state);
            double ferrule=-(reach+.035)*form;
            mesh.section(ferrule,.034,.14*form,.029,0x41546e,0xb9d0de);
            mesh.section(ferrule,.038,-.144*form,.036,0x15202e,0x3e5069);
            mesh.section(-.156*form,.049,-.074*form,.041,0x97612d,0xffdfa0);
            mesh.section(-.063*form,.039,.004*form,.034,STEEL,SILVER);
            if (view.tail()>.02) {
                double tail=-(reach+.035), end=tail-.782*view.tail();
                mesh.section(end,.003,end+.17*view.tail(),.051,STEEL,SILVER);
                mesh.section(end+.17*view.tail(),.051,end+.21*view.tail(),.031,STEEL,SILVER);
                mesh.section(end+.21*view.tail(),.031,tail,.033,STEEL,SILVER);
            }
        }
        if (!eyes) mesh.section(-.265*form,.034,.17*form,.036,0x3f4b65,0x98a7c3);
        double size=(form-.16)/.84;
        double open=state.flare();
        double spin=now*.033;
        double blade=BLADE+(eyes?(VIEW_BLADE-BLADE)*(1-transfer):0);
        double base=.15+.30*size, tip=base+size*(blade+EXTENSION*open);
        if(transfer>0) {
            double axial=(length-shank(state)*VIEW_AXIS*(1-transfer))/(.45+blade+EXTENSION*open);
            mesh=new Shaft(mesh.mat,mesh.ink,grip,axis.scale(axial),mesh.edge,mesh.cross,mesh.light);
        }
        mesh.section(.136,.042,.15+.66*size,.036,0x58748a,SILVER);
        mesh.section(.111,.035,.153,.055,0x96abbb,SILVER);
        // Keep the thirteen silver catches visible through the gaps in the glass.
        for(int i=0;i<13 && i<13*size;i++) {
            boolean free=i<state.rings();
            double r=.051+i*.0016+(free?.021:0);
            mesh.band(.157+i*.037,r,.011,free?spin+i*.38:0,free?5:8,
                    free?0xd98a26:0x688c9b,free?WHITE:0xcddfed);
        }
        // Finish the opaque stream before switching buffer types. The crystal is true
        // translucent geometry, with a separate additive pass only for moving highlights.
        var sheets=out.getBuffer(RenderType.entityTranslucentEmissive(PIXEL,false));
        var glass=new Shaft(mat.last(),sheets,grip,mesh.axis,mesh.edge,mesh.cross,LightTexture.FULL_BRIGHT);
        double bloom=RhongoStance.ease((open-.08)/.92);
        // Release draws the rear halo inward while the butt passes the shoulder.
        double halo=bloom*(1-.50*state.release());
        double root=.15+.62*size;
        // The narrowing socket overlaps both the blade and the silver ferrule.
        for(int i=0;i<8;i++) {
            double a=TAU*i/8,b=TAU*(i+1)/8;
            double y=root-size*(.15+.14*bloom+(i%2)*.046);
            glass.pane(glass.p(y,.041*size,a-.49),glass.p(y,.041*size,b-.49),
                    glass.p(root+.04*size,.12*size,b+.08),glass.p(root+.04*size,.12*size,a+.08),
                    ProjectedRelic.blend(i%2==0?0x81d6cb:0xcbfff0,0xfff8da,bloom),.59+.27*bloom);
        }
        double wave=now*.077;
        double phase=spin*1.77+.30*state.power();
        // The longer view blade recedes further into the screen. Preserve the
        // projected thickness at mid-span while leaving the socket and point fixed.
        double swell=eyes?.083*(1-transfer)+.009:.009;
        crystal(glass,root,tip,size,bloom,wave,swell);
        // The bands grow much wider than the core. Seen from a fist away
        // their base would eclipse the blade. Draw the fire close to the edge,
        // leave the luminous shaft and its thirteen catches visible inside it.
        var braids=eyes?glass.narrow(1-.385*bloom*(1-transfer)):glass;
        var flame=eyes?glass.narrow(.561+.439*transfer):glass;
        current(braids,root,tip,size,bloom,now,state.power());
        if (open>.01) {
            plumes(flame,base,tip,size,open,phase,wave);
            if (bloom>.035) crown(glass,root,tip,size,bloom,phase);
            if (halo>.035 && (!eyes || transfer>.01)) {
                var butt=eyes?new Shaft(mat.last(),sheets,grip,rear.axis,rear.edge,rear.cross,LightTexture.FULL_BRIGHT):glass;
                corona(butt,eyes?halo*transfer:halo,phase,wave);
            }
        }
        var shine=new HandLight(mat,out.getBuffer(RitualMesh.LIGHT));
        fireflies(braids,shine,root,tip,size,bloom,now,state.power(),eyes);
        double power=state.power(), heat=state.rings()/13.;
        int tint=ProjectedRelic.blend(FROST,WHITE,bloom);
        // Catch light on alternating faces. These are short pieces of the same
        // swept edges as the crystal, so they stay on the bevel while the player turns.
        for(int i=0;i<4;i++) {
            Vec3 last=null;
            for(int j=0;j<=16;j++) {
                double u=j/16.,a=helix(2*i,u);
                double sheen=.5+.5*Math.sin(7.1*u-.69*wave+i*1.57);
                double roll=.13+.51*sheen*sheen*sheen;
                Vec3 p=glass.p(root+(tip-root)*u,needle(u,swell)*size*1.081,a);
                if(last!=null) {
                    double w=(eyes?.0068:.0033)*size*(1.13-.67*u);
                    shine.stroke(last,p,w,w*.93,bloom>.68?0xffc13a:0x65ffea,roll*(1-.38*bloom));
                }
                last=p;
            }
        }
        // Two short moving highlights cross the ribs instead of whitening the whole point.
        for (int k=0;k<2;k++) {
            double u=(now*.023+.5*k)%1;
            double v=Math.max(0,u-.082);
            var a=glass.p(root+v*(tip-root),needle(v,swell)*size*1.08,helix(k,v));
            var b=glass.p(root+u*(tip-root),needle(u,swell)*size*1.08,helix(k,u));
            shine.stroke(a,b,.002,.011,tint,Math.sin(u*Math.PI)*.74);
        }
        shine.star(glass.p(root,0,0),.077+.054*heat,tint,.17+.35*power);
        shine.stroke(glass.p(root,0,0),glass.p(tip,0,0),.032,.004,tint,.29+.22*power);
        if(open>.03) {
            for(int i=0;i<2;i++) {
                var last=plumePoint(flame,base,tip,size,open,phase,wave,i,0,0);
                for(int j=1;j<=24;j++) {
                    double u=j/24.;
                    var p=plumePoint(flame,base,tip,size,open,phase,wave,i,u,0);
                    shine.stroke(last,p,.007+.005*open,.006+.004*open,GOLD,.35*open);
                    if(j%12==5) shine.star(p,(.068+.036*Math.sin(phase+j))*open,WHITE,.66*open);
                    last=p;
                }
            }
            if (!eyes && halo>.05) {
                for(int i=0;i<2;i++) {
                    var p=glass.p(-.754,.182*halo,phase*1.6+i*Math.PI);
                    shine.star(p,.052*halo,GOLD,.66*halo);
                }
            }
        }
        if(power>.25 || heat>.25 || open>.01) {
            int n=eyes?6:13;
            for(int i=0;i<n;i++) {
                double u=(i*.618+now*.043)%1;
                double a=i*2.4+phase-u*4;
                double radius=(needle(u,swell)+open*(eyes?.205:.38)*(1-u)+.064)*size;
                var p=glass.p(root+u*(tip-root),radius,a);
                shine.stroke(p,glass.p(root+(u-.052)*(tip-root),radius,a+.18),
                        .008,.001,open>.08?GOLD:ICE,Math.sin(Math.PI*u)*(.31+.42*power));
            }
        }
    }

    private static double needle(double u,double swell) {
        return (.118+swell*Math.sin(Math.PI*u))*(1-u*u*.47-u*.53)+.0017;
    }
    private static double helix(int i,double u) {
        return i*TAU/8+4.35*u+.56*u*u;
    }

    /** A pale, twisted hollow shell over a narrower vein. The vein opens into a white spindle. */
    private static void crystal(Shaft g,double root,double tip,double size,double bloom,double wave,double swell) {
        for(int j=0;j<16;j++) {
            double u=j/16.,v=(j+1)/16.;
            double y=root+(tip-root)*u,z=root+(tip-root)*v;
            double r=needle(u,swell)*size,q=needle(v,swell)*size;
            for(int i=0;i<8;i++) {
                double a=helix(i,u),b=helix(i,v),step=TAU/8;
                int color=switch(i%4) {
                    case 0 -> 0x65cbbd;
                    case 1 -> 0xb3f7df;
                    case 2 -> 0x8ee2cb;
                    default -> 0xd5ffef;
                };
                double sweep=.5+.5*Math.cos(u*12-wave*2+i*1.6);
                int ice=ProjectedRelic.blend(color,0xeafffa,.17*sweep);
                int outer=ProjectedRelic.blend(ice,i%2==0?0xffe6a1:0xfffce4,bloom);
                g.pane(g.p(y,r,a),g.p(y,r,a+step),g.p(z,q,b+step),g.p(z,q,b),outer,
                        .46+.13*sweep-.19*bloom);
                // Alternate long pearl veins with hairline highlights on the bevel.
                double w=i%2==0?.116:.045;
                g.pane(g.p(y,r*1.016,a-w),g.p(y,r*1.068,a),g.p(z,q*1.068,b),g.p(z,q*1.016,b-w),
                        ProjectedRelic.blend(0xd8fff4,0xfff9da,bloom),.51+.28*sweep);
            }
            double core=.29+.47*bloom;
            for(int i=0;i<4;i++) {
                double a=i*TAU/4+u*2,b=i*TAU/4+v*2;
                g.pane(g.p(y,r*core,a),g.p(y,r*core,a+TAU/4),g.p(z,q*core,b+TAU/4),g.p(z,q*core,b),
                        ProjectedRelic.blend(0xb2f9e4,0xfffef7,bloom),.38+.58*bloom);
            }
        }
    }

    // Each arc has a moving head and a trailing edge, with a second flow running upstream.
    // The metal and its catches never rotate with the energy, even at rest with zero seals.
    private static Vec3 eddy(Shaft g,double root,double tip,double size,double bloom,double time,
                             int i,double u,double side,double thrust) {
        double winding=i<3?1:-1;
        double spin=time*(.087+.0067*i);
        double lag=.32*Math.sin(6.25*u-1.12*spin+2.2*i);
        double a=TAU*i*.381966+winding*(spin+u*(3.65+.92*bloom)+lag)+side*.128;
        double roll=Math.sin(Math.PI*u);
        double tail=.5+.5*Math.cos(5*u-.73*spin+2.7*i);
        double neck=.104+.017*Math.cos(8*u+spin);
        double r=neck+(.092+.087*tail+.091*bloom+.043*thrust)*roll;
        r+=.017*Math.cos(17*u-1.5*spin+i)*roll+.013*side;
        double y=root+size*(-.647*(1-u)+.064*side*roll+.052*Math.cos(6*u-spin+i)*roll);
        y+=(tip-root)*u*u*(.132+.077*bloom+.026*tail);
        return g.p(y,r*size,a);
    }

    private static void current(Shaft g,double root,double tip,double size,double bloom,double time,double thrust) {
        int steps=26;
        for(int i=0;i<5;i++) {
            Vec3 left=null,ridge=null,right=null;
            int dark=ProjectedRelic.blend(i<3?0x197e82:0x49ac9d,0xde7425,bloom);
            int light=ProjectedRelic.blend(i<3?0xb8ffeb:0xe0fffa,0xfff2a6,bloom);
            for(int j=0;j<=steps;j++) {
                double u=j/(double)steps;
                double f=(u-time*(.017+.0013*i)+1.28*i)%1;
                double gleam=Math.pow(.5+.5*Math.cos(TAU*f),2);
                double taper=Math.pow(Math.sin(Math.PI*u),.67);
                double width=(i<3?1.12:.62)*taper*(.57+.85*gleam);
                var l=eddy(g,root,tip,size,bloom,time,i,u,-width,thrust);
                var m=eddy(g,root,tip,size,bloom,time,i,u,0,thrust);
                var h=eddy(g,root,tip,size,bloom,time,i,u,width,thrust);
                if(j>0) {
                    double op=(.29+.58*gleam)*taper;
                    g.pane(left,ridge,m,l,dark,op*.85);
                    g.pane(ridge,right,h,m,light,op);
                }
                left=l;ridge=m;right=h;
            }
        }
    }

    private static void fireflies(Shaft g,HandLight ink,double root,double tip,double size,double bloom,
                                  double time,double thrust,boolean eyes) {
        int heat=ProjectedRelic.blend(0x4be7d9,0xffab19,bloom);
        int pearl=ProjectedRelic.blend(0xceffef,0xfff2ba,bloom);
        for(int i=0;i<5;i++) {
            Vec3 last=null;
            for(int j=0;j<=22;j++) {
                double u=j/22.;
                double head=TAU*(u-time*(.017+.0013*i)+1.28*i);
                double crest=Math.pow(.5+.5*Math.cos(head),4);
                double k=(.16+.84*crest)*Math.sin(Math.PI*u);
                var v=eddy(g,root,tip,size,bloom,time,i,u,0,thrust);
                if(last!=null) {
                    double r=(eyes?.024:.017)*size*k;
                    ink.stroke(last,v,r,r*.96,heat,.41*k);
                    ink.stroke(last,v,r*.26,r*.21,pearl,.82*k);
                }
                last=v;
            }
        }
        for(int i=0;i<24;i++) {
            double u=(time*(.016+.0042*Math.cos(1.64*i))+i*.381966)%1;
            var v=eddy(g,root,tip,size,bloom,time,i%5,u,1.15+.92*Math.sin(i),thrust);
            var prev=eddy(g,root,tip,size,bloom,time,i%5,Math.max(0,u-.024),1.24+.92*Math.sin(i),thrust);
            double k=Math.sin(u*Math.PI)*(.55+.45*Math.cos(i+time*.22));
            ink.stroke(prev,v,.0004,.008*k,pearl,.83*k);
            if(i%4==0) ink.star(v,.021*k,heat,.64*k);
        }
    }

    // Angular velocity and radius both vary along the flow. The two fronts open at
    // different heights, curling back towards the core as they approach the point.
    private static Vec3 plumePoint(Shaft g,double base,double tip,double size,double open,double phase,double wave,
                                   int lane,double u,double offset) {
        double a=phase+lane*3.28+TAU*(1.43*u+.26*u*u)+.20*Math.sin(12*u+lane*2.4+wave*.52);
        double envelope=(1-u)*(.78+.47*Math.sin(3.4*u))+.074*Math.sin(Math.PI*u);
        double ripple=.032*Math.sin(24*u+lane*2.1-wave)+.021*Math.sin(46*u+lane+wave);
        double r=(.153*(1-u)+open*(.29+offset+ripple)*envelope+.003)*size;
        double y=base+u*(tip-base)+size*(.112+.044*Math.sin(18*u+phase+lane)-lane*.037)*(1-u);
        return g.p(y,r,a);
    }

    /** Wind-swept sheets with tapered tongues on their trailing edges. */
    private static void plumes(Shaft g,double base,double tip,double size,double open,double phase,double wave) {
        for(int i=0;i<2;i++) {
            Vec3 inner=null,crest=null,outer=null,edge=null;
            for(int j=0;j<=48;j++) {
                double u=j/48.;
                double curl=.50+.31*Math.sin(1.83*j+2.7*i-wave*.76)+.19*Math.cos(j*.92-wave);
                double swell=.5+.5*Math.sin(18*u+3*i+wave);
                double w=(.114+.055*swell)*size*(1-u)*(1+.48*u)*open;
                double flare=.44+.56*RhongoStance.ease(u*7.);
                Vec3 mid=plumePoint(g,base,tip,size,open,phase,wave,i,u,0);
                Vec3 lo=plumePoint(g,base,tip,size,open,phase,wave,i,u,-.055).add(g.axis.scale(w*.80));
                Vec3 hi=plumePoint(g,base,tip,size,open,phase,wave,i,u,.063).subtract(g.axis.scale(w*.62));
                Vec3 rim=plumePoint(g,base,tip,size,open,phase,wave,i,u,.074+.047*curl)
                        .subtract(g.axis.scale(w*(.83+.91*curl)*flare));
                if(j>0) {
                    g.pane(inner,crest,mid,lo,0xfff6bd,open*(.64+.19*swell));
                    g.pane(crest,outer,hi,mid,0xffd878,open*(.78+.16*curl));
                    g.pane(outer,edge,rim,hi,0xffe398,open*(.46+.23*swell));
                    // Curved tongues share the leading rim. Their alternating lengths
                    // keep the outer edge ragged even when viewed along the shaft.
                    if (j<47 && (j+i)%2==1) {
                        double length=w*(.88+1.23*curl)*flare;
                        Vec3 low=outer,high=hi;
                        for(int k=1;k<=4;k++) {
                            double t=k*.25;
                            double ahead=u+.019*t*t-.021*Math.sin(t*Math.PI);
                            double delta=.045+(.094+.035*swell)*t;
                            double gap=.027*(1-t);
                            var start=plumePoint(g,base,tip,size,open,phase,wave,i,ahead-gap,delta)
                                    .subtract(g.axis.scale(w*.62+length*t));
                            var end=plumePoint(g,base,tip,size,open,phase,wave,i,ahead,delta+.018*(1-t))
                                    .subtract(g.axis.scale(w*.62+length*t));
                            g.pane(low,start,end,high,k%2==0?0xffefa2:0xffcf67,open*(.76-.36*t));
                            low=start;high=end;
                        }
                    }
                }
                inner=lo;crest=mid;outer=hi;edge=rim;
            }
        }
    }

    /** Four swept vanes gather into the piercing point. Their tips stay on the strike axis. */
    private static void crown(Shaft g,double root,double tip,double size,double bloom,double phase) {
        for(int i=0;i<4;i++) {
            Vec3 left=null,rib=null,right=null;
            for(int j=0;j<=6;j++) {
                double u=j/6.,a=i*TAU/4+.37*phase+u*.94;
                double r=(.052*(1-u)+.043*Math.sin(Math.PI*u))*size;
                double y=tip-(tip-root)*.183*(1-u);
                double w=.08+.53*Math.sin(Math.PI*u);
                var l=g.p(y,r*.73,a-w);
                var m=g.p(y,r,a);
                var h=g.p(y,r*.73,a+w);
                if(j>0) {
                    g.pane(left,rib,m,l,0xffcf68,bloom*(.28+.55*u));
                    g.pane(rib,right,h,m,0xfff2b8,bloom*(.31+.48*u));
                }
                left=l;rib=m;right=h;
            }
        }
    }

    /** A separate, thin corona at the butt. Its waves travel against the main stream. */
    private static void corona(Shaft g,double bloom,double phase,double wave) {
        Vec3 inner=null,ridge=null,outer=null;
        for (int j=0;j<=40;j++) {
            double a=j*TAU/40-phase*.71;
            double v=.5+.5*Math.sin(a*9+wave+.65*Math.sin(5*a));
            double size=bloom*(.182+.007*Math.sin(5*a-wave));
            double y=-.754+.013*Math.sin(a*3+wave);
            Vec3 lo=g.p(y+.004,size-.019*bloom,a);
            Vec3 mid=g.p(y-.006,size+.004*bloom,a);
            Vec3 hi=g.p(y+.021+.033*v,size+bloom*(.015+.022*v),a+.057*v);
            if(j>0) {
                g.pane(inner,ridge,mid,lo,0xfff1ac,.91*bloom);
                g.pane(ridge,outer,hi,mid,0xffcb58,(.61+.30*v)*bloom);
            }
            inner=lo;ridge=mid;outer=hi;
        }
    }
    record Shaft(PoseStack.Pose mat,VertexConsumer ink,Vec3 grip,Vec3 axis,Vec3 edge,Vec3 cross,int light) {
        Shaft narrow(double amount) {
            return new Shaft(mat,ink,grip,axis,edge.scale(amount),cross.scale(amount),light);
        }
        Vec3 p(double y,double r,double a) {
            return grip.add(axis.scale(y)).add(edge.scale(r*Math.cos(a))).add(cross.scale(r*Math.sin(a)));
        }
        void v(Vec3 p,int color,Vec3 normal) {
            ink.addVertex(mat.pose(),(float)p.x,(float)p.y,(float)p.z).setColor(color)
                    .setUv(.5f,.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                    .setNormal(mat,(float)normal.x,(float)normal.y,(float)normal.z);
        }
        void facet(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int rgb) {
            pane(a,b,c,d,rgb,1);
        }
        void pane(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int rgb,double opacity) {
            int alpha=(int)(255*opacity);
            if(alpha<8) return;
            int color=(alpha<<24)|rgb;
            Vec3 normal=c.subtract(a).cross(d.subtract(b));
            double area=normal.length();
            if (area<1.e-10) return;
            Vec3 r=a.subtract(grip);
            double outward=normal.dot(r)-normal.dot(axis)*r.dot(axis)/axis.lengthSqr();
            normal=normal.scale((outward<0?-1:1)/area);
            v(a,color,normal);v(b,color,normal);v(c,color,normal);v(d,color,normal);
        }
        void section(double y,double r,double z,double q,int first,int second) {
            for(int i=0;i<8;i++) {
                double a=i*TAU/8,b=a+TAU/8;
                int tint=switch(i%4){case 0 -> first; case 1 -> ProjectedRelic.blend(first,second,.36);default -> second;};
                facet(p(y,r,a),p(y,r,b),p(z,q,b),p(z,q,a),tint);
            }
        }
        void band(double y,double r,double depth,double start,int n,int first,int second) {
            // The cap faces the grip. Its radial component is exactly zero, so
            // using the side-wall sign test flips it with floating-point noise.
            Vec3 cap=axis.normalize().scale(-1);
            int color=0xff000000|first;
            for(int i=0;i<n;i++) {
                double a=start+i*TAU/8,b=a+TAU/8;
                Vec3 left=p(y,r,a), right=p(y,r,b);
                facet(left,right,p(y+depth,r,b),p(y+depth,r,a),i%3==0?first:second);
                v(left,color,cap); v(right,color,cap);
                v(p(y,.039,b),color,cap); v(p(y,.039,a),color,cap);
            }
        }
    }
}
