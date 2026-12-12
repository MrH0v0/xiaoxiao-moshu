package dev.cleavetime.client;

import dev.cleavetime.sword.SwordBeam;
import dev.cleavetime.sword.SwordForm;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class SwordDischarge {
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final double TAU=2*Math.PI;
    private SwordBeam beam;
    private final ClientLevel level;
    private long lastEmission=Long.MIN_VALUE, floorTick=Long.MIN_VALUE;
    private double floorDrop;
    private final Vec3 origin,axis,right,up;
    private final double length, pathLength;
    private final List<Ground> ground=new ArrayList<>();
    private final List<Double> air=new ArrayList<>();
    private static final class Ground {
        final Vec3 point;
        final double distance;
        final boolean water;
        final int seed;
        final BlockState rock;
        Vec3 surface, from, target;
        double change;
        Ground(Vec3 point,double distance,boolean water,int seed,BlockState rock) {
            this.point=surface=from=target=point;
            this.distance=distance;
            this.water=water;
            this.seed=seed;
            this.rock=rock;
        }
        void settle(double age) {
            double t=(age-change)/1.65;
            surface=t>=1 ? target : from.lerp(target,smooth(t));
        }
    }

    // A correction from the former water surface to its exposed bank must not erase
    // the original contact samples. The cut can already be deeper than the eye ray.
    boolean correct(SwordBeam updated) {
        if (!updated.origin().equals(beam.origin()) || !updated.end().equals(beam.end()))return false;
        beam=updated;
        floorTick=Long.MIN_VALUE;
        floorDrop=0;
        return true;
    }

    SwordDischarge(ClientLevel level,net.minecraft.world.entity.Entity witness,SwordBeam beam,Vec3 bladeTip) {
        this.beam=beam;
        this.level=level;
        Vec3 delta=beam.end().subtract(beam.origin());
        pathLength=delta.length();
        Vec3 aim=delta.lengthSqr()<1e-8 ? witness.getLookAngle() : delta.normalize();
        Vec3 toTip = bladeTip.subtract(beam.origin());
        double depth = toTip.dot(aim);
        // Very close cover can lie between the camera and its viewmodel.
        origin = depth > pathLength && depth > .001
                ? beam.origin().add(toTip.scale(.95 * pathLength / depth)) : bladeTip;
        Vec3 path=beam.end().subtract(origin);
        length=path.length();
        axis=length<1e-5 ? aim : path.scale(1/length);
        var cross=axis.cross(UP);
        right=cross.lengthSqr()<.0001 ? Vec3.directionFromRotation(0,witness.getYRot()+90) : cross.normalize();
        up=right.cross(axis).normalize();
        // Only originally grounded segments can sprout a trail. Air casts keep their open gaps.
        for (int i=0;2.2+i*1.65<length;i++) {
            double dist=2.2+i*1.65;
            Vec3 p=origin.add(axis.scale(dist));
            if(!level.hasChunkAt(BlockPos.containing(p))) continue;
            var hit=level.clip(new ClipContext(p.add(0,.16,0),p.add(0,-4.5,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,witness));
            if(hit.getType()==HitResult.Type.BLOCK)
                ground.add(new Ground(hit.getLocation(),dist,level.getFluidState(hit.getBlockPos()).is(FluidTags.WATER),i,level.getBlockState(hit.getBlockPos())));
            else air.add(dist);
        }
    }
    private static double smooth(double v) { return RitualFrame.smooth(v); }
    private static int alpha(double value) { return (int)Math.clamp(value,0,255); }
    private static double noise(int key) {
        double value=Math.sin(key*74.713+9.21)*43758.5453;
        return value-Math.floor(value);
    }

    void draw(RitualMesh mesh,Vec3 camera,double age,Vec3 liveTip) {
        if(age<0)return;
        long tick=level.getGameTime();
        if(pathLength>.04 && length>.04) settleChannel(age,tick);
        if(lastEmission!=tick){
            lastEmission=tick;
            emit(age,tick);
        }
        if(length<.04 || pathLength<.04) {
            if(beam.landfall()!=null) SwordAftermath.draw(mesh,beam.landfall().subtract(camera),age,beam.form()==SwordForm.MORGAN,beam.heightScale(),rootDepth(),pathLength);
            return;
        }
        Vec3 start=origin.subtract(camera);
        boolean dark=beam.form()==SwordForm.MORGAN;
        // Map the authoritative eye ray to the blade tip without changing the time of arrival.
        double progress=Math.min(1,age*beam.form().blocksPerBeat/pathLength);
        double front=length*progress;
        double after=age-pathLength/beam.form().blocksPerBeat;
        double clearance=dark && beam.landfall()!=null
                ? containmentView(start,axis,beam.power(),after) : 0;
        // The light laid down by the swing remains in world space. The travelling front
        // replaces it from near to far, while damage, spray and the landing retain their own arrival times.
        double crossing=length*age*beam.form().blocksPerBeat/pathLength;
        if(crossing<length+6.) {
            double flowClock=beam.releasedAt()+beam.form().impactTick+age*SwordForm.ENERGY_STRETCH;
            SwordAtmosphere.add(SwordAtmosphere.CUT,dark,start,axis,right,length,age,flowClock,1,crossing,beam.heightScale());
            if(!SwordAtmosphere.available()){
                double from=Math.clamp(crossing-2.,0.,length);
                if(from<length)mesh.shaft(start.add(axis.scale(from)),start.add(axis.scale(length)),
                        .28,.40,dark?0xffb0d9:0xffe493,155,192);
            }
        }
        if(age<3.1)impactBurst(mesh,start,age,dark);
        double tail=length*Math.min(1,Math.max(0,age-(dark?1.20:1.55))*beam.form().blocksPerBeat/pathLength);
        if(front-tail>.035) {
            Vec3 head=start.add(axis.scale(front));
            Vec3 rear=start.add(axis.scale(tail));
            if(liveTip!=null) {
                // A short stroke feeds the front. Only the still-emitting end follows the hand.
                Vec3 deviation=liveTip.subtract(origin);
                double coupling=(1-smooth(tail/3.2))*smooth(front/.60);
                rear=rear.add(deviation.scale(coupling*Math.min(1,front*.45/Math.max(.001,deviation.length()))));
            }
            Vec3 flight=head.subtract(rear);
            double span=flight.length();
            if(span>.035) {
                Vec3 travel=flight.scale(1/span);
                Vec3 cross=right.subtract(travel.scale(right.dot(travel))).normalize();
                if(cross.lengthSqr()<.5)cross=up;
                // Gold's travelling face narrows at the actual endpoint, including a late intercept.
                SwordAtmosphere.add(SwordAtmosphere.PATH,dark,rear,travel,cross.scale(-1),span,
                        dark?age:length-front,age,1,tail,beam.power());
                double fading=tail>0?smooth(span/1.6):1;
                if(dark)torrent(mesh,rear,travel,span,tail,age,fading*(SwordAtmosphere.available()?.80:1));
                else sunwave(mesh,rear,travel,span,tail,age,fading);
            }
        }
        Ground first=!ground.isEmpty() && ground.getFirst().seed==0 && Math.abs(axis.y)<.65 ? ground.getFirst() : null;
        if(front>.15 && age<pathLength/beam.form().blocksPerBeat+43) {
            // WAKE_LIGHT has no flow clock. Supply the first contact's material and elevation
            // so the recoil runs over the depth surface, and never starts in mid-air.
            SwordAtmosphere.add(SwordAtmosphere.WAKE_LIGHT,dark,start,axis,right.scale(-1),front,age,
                    first==null?0:first.water?2:1,1,first==null?0:first.point.y-origin.y,beam.power());
        }
        if(front>.2) {
            if(first!=null)strikeGround(mesh,first,camera,age,dark);
            wake(mesh,camera,age,dark);
            Ground previous=null;
            for(Ground g:ground) {
                if(previous!=null && g.seed==previous.seed+1) {
                    double ageA=age-previous.distance/length*pathLength/beam.form().blocksPerBeat;
                    if(ageA>=0) {
                        double reached=Math.clamp((front-previous.distance)/(g.distance-previous.distance),0,1);
                        double ageB=Math.max(0,age-g.distance/length*pathLength/beam.form().blocksPerBeat);
                        Vec3 end=previous.surface.lerp(g.surface,reached);
                        double depthA=previous.point.y-previous.surface.y;
                        double depthB=depthA+(g.point.y-g.surface.y-depthA)*reached;
                        SwordLight.channel(mesh,previous.surface.subtract(camera),end.subtract(camera),right.scale(beam.power()),length,
                                ageA,ageB,dark,previous.seed,previous.distance,previous.distance+(g.distance-previous.distance)*reached,
                                previous.water,depthA,depthB,clearance);
                    }
                }
                previous=g;
            }
        }
        for(double d:air) {
            double local=age-(d/length)*pathLength/beam.form().blocksPerBeat;
            if(local<0)break;
            SwordLight.airborne(mesh,start.add(axis.scale(d)),axis,right,up,local,dark,(int)(d*3));
        }
        if(progress>=1) {
            if(after>=0 && beam.landfall()!=null) {
                Vec3 foot=beam.landfall().subtract(camera);
                if(pathLength/beam.form().blocksPerTick>5)
                    SwordAtmosphere.impact(foot,after*SwordForm.ENERGY_STRETCH-.64,dark,false);
                Vec3 bed=foot.add(0,-rootDepth(),0);
                if(!ground.isEmpty()) {
                    var last=ground.getLast();
                    if(length-last.distance<=1.66) {
                        double ahead=(1-last.distance/length)*pathLength/beam.form().blocksPerBeat;
                        SwordLight.channel(mesh,last.surface.subtract(camera),bed,right.scale(beam.power()),length,
                                after+ahead,after,dark,last.seed,last.distance,length,last.water,last.point.y-last.surface.y,floorDrop,clearance);
                    }
                }
                landfallFlow(mesh,foot,bed,camera,after,dark);
                SwordAftermath.draw(mesh,foot,after,dark,beam.heightScale(),floorDrop,pathLength);
            }
            else if(after>=0 && after<18) {
                double fadeAir=1-smooth(after/18);
                Vec3 p=beam.end().subtract(camera);
                mesh.spark(p,(1+4*smooth(after/5))*fadeAir,dark?0xee307f:0xffdb81,alpha(236*fadeAir));
                SwordLight.ring(mesh,p,right,up,.24+after*.48,.32,dark?0xd65ce8:0xffedb2,195*fadeAir,after*.1);
            }
        }
    }

    // The two overcharged banks overlap in projection at the hilt. Only clear
    // the sightline during confinement. A side witness sees the full wake.
    static double containmentView(Vec3 source,Vec3 direction,double power,double after) {
        if(power<=3 || after<=0 || after>=SwordForm.MORGAN_BURST+3)return 0;
        double along=source.dot(direction);
        double offAxis=Math.sqrt(Math.max(0,source.lengthSqr()-along*along));
        double view=(1-smooth((offAxis-1.8)/6))*(1-smooth((Math.abs(along)-4)/12));
        return view*smooth((power-3)/9)*smooth(after/2.2)
                *(1-smooth((after-SwordForm.MORGAN_BURST)/3));
    }

    // Re-probe loaded columns behind the front only. Once the edits reach the client,
    // let the wake run down the freshly cut steps over several frames.
    private void settleChannel(double age,long tick) {
        double arrival=pathLength/beam.form().blocksPerBeat;
        Vec3 shift=beam.landfall()==null ? Vec3.ZERO : beam.landfall().subtract(beam.end());
        double run=Math.min(length,Math.max(5*beam.heightScale(),2.*shift.horizontalDistance()));
        double reach=beam.form().blastDepth*beam.heightScale()+4.5;
        for(Ground g:ground) {
            double local=age-arrival*g.distance/length;
            if(local<=0)break;
            if(local>44)continue;
            g.settle(age);
            if(tick==lastEmission || local<.28 || ((tick+g.seed)&1)!=0)continue;
            // For an off-axis creature, lead the last few segments into the actual contact.
            double turn=smooth(1-(length-g.distance)/run);
            Vec3 p=g.point.add(shift.x*turn,0,shift.z*turn);
            if(!level.hasChunkAt(BlockPos.containing(p)))continue;
            var hit=level.clip(new ClipContext(p.add(0,1.1,0),p.add(0,-reach,0),
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,
                    net.minecraft.world.phys.shapes.CollisionContext.empty()));
            if(hit.getType()!=HitResult.Type.BLOCK || hit.getLocation().distanceToSqr(g.target)<.0001)continue;
            g.from=g.surface;
            g.target=hit.getLocation();
            g.change=age;
        }
    }

    // Chunk edits arrive after the hit packet, sometimes on different ticks at a chunk edge.
    // Leave the strike, binding and pressure waves where they were born. Extend just the jet
    // down to the exposed bank, through shallow water. Sample either side of walls and seams.
    private double rootDepth() {
        long tick=level.getGameTime();
        if(tick==floorTick)return floorDrop;
        floorTick=tick;
        Vec3 hit=beam.landfall();
        double s=beam.heightScale(), offset=.72*s;
        double reach=beam.form().blastDepth*s+4.5;
        for(int i=0;i<5;i++){
            double x=i==1?offset:i==2?-offset:0, z=i==3?offset:i==4?-offset:0;
            Vec3 from=hit.add(x,.10,z);
            if(!level.hasChunkAt(BlockPos.containing(from)))continue;
            var bed=level.clip(new ClipContext(from,hit.add(x,-reach,z),
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,
                    net.minecraft.world.phys.shapes.CollisionContext.empty()));
            if(bed.getType()==HitResult.Type.BLOCK)
                floorDrop=Math.max(floorDrop,hit.y-bed.getLocation().y);
        }
        return floorDrop;
    }

    private void impactBurst(RitualMesh mesh,Vec3 start,double age,boolean dark) {
        double t=age*SwordForm.ENERGY_STRETCH;
        double extent=Math.min(1,length/4.);
        Vec3 centre=start.add(axis.scale(Math.min(length,2.8)));
        double rise=1-Math.exp(-t*.75), peel=smooth((t-.45)/3.5);
        // The cutting plane strikes the terrain. Two unequal rims roll back along its banks.
        // Viewed end-on the centre is open for the beam and the silhouette of the grip.
        for(int bank=-1;bank<=1;bank+=2){
            Vec3 rim=right.scale(bank);
            for(int i=0;i<6;i++) {
                double f=i/5., k=noise(i+19+7*bank);
                double death=1-smooth((t-.75-f*.75)/(2.15+1.85*k));
                if(death<.008)continue;
                double run=Math.min(length*.80,(.7+rise*(3.4+9.2*f)+t*.51)*extent);
                Vec3 root=centre.add(axis.scale(run*.35)).add(rim.scale(extent*(.32+f*.83))).add(up.scale(-.45*extent));
                Vec3 torn=centre.add(axis.scale(run)).add(rim.scale(extent*(1.05+rise*(2.2+2.6*k))*(1.-.43*f)))
                        .add(up.scale((-.24+rise*(.55+2.8*k)-peel*.68)*extent));
                Vec3 shoulder=root.lerp(torn,.60).add(up.scale(extent*(.32+rise*(.48+.85*k))));
                Vec3 inside=shoulder.subtract(rim.scale((.16+.52*k)*extent)).add(up.scale(-.35*extent));
                int edge=dark?0xffe8fb:0xfff9ce, fill=dark?0xc51644:0xffb936;
                mesh.haze(root,shoulder,torn,inside,fill,alpha(233*death),alpha(111*death));
                mesh.shaft(shoulder,torn,extent*(.13+.14*k)*death,.013,edge,alpha(249*death),alpha(63*death));
                Vec3 fleck=torn.add(rim.scale(peel*(.8+k))).add(up.scale(peel*(1.4+k)));
                mesh.shaft(fleck,fleck.add(axis.scale(.24+.57*k)).add(rim.scale(.32)),.065*extent,.008,
                        edge,alpha(225*death),0);
            }
        }
    }

    /** The descending blade first illuminates the contact plane. Its low, torn lip runs out ahead of the hands. */
    private void strikeGround(RitualMesh mesh,Ground contact,Vec3 camera,double age,boolean dark) {
        double local=age-contact.distance/length*pathLength/beam.form().blocksPerBeat;
        if(local<=0 || local>=11.8)return;
        Vec3 forward=new Vec3(axis.x,0,axis.z).normalize();
        recoil(mesh,camera,forward,local,dark);
        if(local>=5.4)return;
        double progress=local/5.4;
        double opacity=smooth(local/.42)*(1-smooth(progress));
        Vec3 base=contact.point.subtract(camera).add(0,.075,0);
        double travel=(dark?6.0:4.8)*(1-(1-progress)*(1-progress));
        double width=(dark?2.15:1.49)*Math.sqrt(progress);
        Vec3 previousTip=null,previousFoot=null;
        for(int i=0;i<=14;i++) {
            double u=i/7.-1,sideShape=Math.sqrt(Math.max(0,1-u*u));
            double lip=sideShape*(.26+.74*noise(i*19+4));
            Vec3 foot=base.add(forward.scale((.46+.54*sideShape)*travel)).add(right.scale(u*width));
            Vec3 tip=foot.add(forward.scale(-(.18+lip)*progress)).add(0,lip*Math.sin(progress*Math.PI)*(dark?1.18:.68),0);
            if(previousTip!=null) {
                mesh.veil(previousFoot,foot,tip,previousTip,dark?0xb93067:0xffbf59,alpha(137*opacity));
                mesh.shaft(previousTip,tip,.086,.062,dark?0xffcadc:0xfffae4,alpha(218*opacity),alpha(204*opacity));
            }
            previousTip=tip;
            previousFoot=foot;
        }
        // Two banks of torn material break to either side, following the moving surface contact.
        // Their slopes and crests differ, so the seat of the blast stays legible at grazing angles.
        for(int sign:new int[]{-1,1}){
            Vec3 lastFoot=null,lastLip=null;
            double bankTime=Math.max(0,local-(sign>0?.26:0));
            if(bankTime==0)continue;
            double reach=Math.min(length-contact.distance,Math.min(bankTime*beam.form().blocksPerBeat,9.5));
            if(reach<=0)continue;
            for(int i=0;i<=12;i++){
                double u=i/12., fold=Math.sin(Math.PI*u);
                double seam=noise(i*5+(sign>0?73:37));
                Vec3 track=base.add(forward.scale(reach*u));
                track=track.add(right.scale(sign*(.22+width*(1.27-.64*u))));
                Vec3 lip=track.add(right.scale(sign*fold*(.38+1.05*bankTime/(bankTime+1.6))))
                        .add(0,fold*(.38+1.48*seam)*(dark?1.35:1.)*smooth(bankTime/.71),0);
                if(lastFoot!=null){
                    int face=contact.water?(dark?0x8a607e:0x9fbdab):(dark?0x912b46:0xd78d40);
                    mesh.haze(lastFoot,track,lip,lastLip,face,alpha(47*opacity),alpha(151*opacity));
                    mesh.shaft(lastLip,lip,.041+.058*fold,.022+.043*fold,
                            dark?0xffc4d9:0xffffbf,alpha(198*opacity*fold),alpha(216*opacity*fold));
                }
                lastFoot=track;
                lastLip=lip;
            }
        }
    }

    // Material thrown back past the sword outlives the impact print. Launch from the
    // undisturbed bank, not the lowering trench floor. The centre line stays open.
    private void recoil(RitualMesh mesh,Vec3 camera,Vec3 forward,double local,boolean dark) {
        double swell=1+.24*(Math.sqrt(beam.power())-1);
        for(int row=0;row<Math.min(3,ground.size());row++){
            Ground contact=ground.get(row);
            if(contact.seed!=row)break;
            double elapsed=local-(contact.distance-ground.getFirst().distance)/length*pathLength/beam.form().blocksPerBeat;
            if(elapsed<=0)break;
            Vec3 base=contact.point.subtract(camera);
            for(int i=0;i<(dark?56:44);i++){
                int k=71*row+37*i, sign=(i&1)==0?1:-1;
                boolean chip=i%5==0 && !contact.water;
                double r=noise(k+1), span=3.9+(chip?5.7:4.4)*r;
                double t=(elapsed-.85*noise(k+2))/span;
                if(t<=0 || t>=1)continue;
                double out=t*(2-t);
                Vec3 flight=right.scale(sign*(1.7+7.8*noise(k+3)))
                        .add(forward.scale(1.3-10.5*noise(k+4))).scale(swell);
                double apex=swell*(.53+(dark?4.1:2.8)*r*r);
                Vec3 p=base.add(flight.scale(out)).add(0,4*t*(1-t)*apex,0);
                double clear=smooth((p.length()-.54)/.85)*smooth(t/.069)*(1-smooth((t-.59)/.41));
                if(clear<.01)continue;
                if(chip){
                    double size=(dark?.17:.094)*(.54+1.2*noise(k+9))*swell;
                    tumble(mesh,p,forward,sign,size,TAU*(noise(k+5)+t*sign),dark,clear);
                }else{
                    double streak=Math.min(.21+.59*noise(k+5),t*span)/span;
                    Vec3 from=p.subtract(flight.scale((2-2*t+streak)*streak))
                            .add(0,-4*apex*(1-2*t+streak)*streak,0);
                    int edge=dark?0xff4c14:0xffaa1d;
                    double size=(.029+.065*noise(k+7))*swell;
                    mesh.shaft(from,p,.002,size*4,edge,0,alpha(160*clear));
                    mesh.shaft(from,p,.002,size,contact.water?0xfffcf9:0xffef89,alpha(57*clear),alpha(255*clear));
                    mesh.spark(p,size*.81,0xfff3ce,alpha(249*clear));
                }
            }
        }
    }

    private void tumble(RitualMesh mesh,Vec3 p,Vec3 forward,int sign,double size,double angle,boolean dark,double clear) {
        Vec3 out=right.scale(sign);
        Vec3 x=out.scale(Math.cos(angle)).add(UP.scale(Math.sin(angle))).scale(size);
        Vec3 y=out.scale(-Math.sin(angle)).add(UP.scale(Math.cos(angle))).scale(.74*size);
        Vec3 z=forward.scale(size*.79);
        Vec3 a=p.subtract(x).subtract(z), b=p.add(x).subtract(z);
        Vec3 c=p.add(x).add(z), d=p.subtract(x).add(z);
        int shade=dark?0x180e1b:0x3b2522, face=dark?0x491524:0x815138;
        int coverage=alpha(252*clear);
        mesh.veil(a.add(y),b.add(y),c.add(y),d.add(y),face,coverage);
        mesh.veil(a.subtract(y),b.subtract(y),c.subtract(y),d.subtract(y),shade,coverage);
        mesh.veil(a.add(y),b.add(y),b.subtract(y),a.subtract(y),shade,coverage);
        mesh.veil(b.add(y),c.add(y),c.subtract(y),b.subtract(y),shade,coverage);
        mesh.veil(c.add(y),d.add(y),d.subtract(y),c.subtract(y),face,coverage);
        mesh.veil(d.add(y),a.add(y),a.subtract(y),d.subtract(y),face,coverage);
        mesh.glow(d.add(y),a.add(y),size*.28,dark?0xff456e:0xffd283,alpha(191*clear));
    }

    private void emit(double age,long tick) {
        boolean dark=beam.form()==SwordForm.MORGAN;
        for(Ground g:ground) {
            double local=age-g.distance/length*pathLength/beam.form().blocksPerBeat;
            if(local<0 || local>35)continue;
            int key=(int)(tick+g.seed*31);
            if(Math.floorMod(key,local<5?3:11)!=0)continue;
            int sign=(key&1)==0?-1:1;
            double speed=(dark?.26:.18)*(.44+noise(key+2));
            Vec3 point=g.surface.add(right.scale(sign*(.33+.076*local))).add(0,.14,0);
            Vec3 v=right.scale(sign*speed);
            if(local<9 && !g.water && !g.rock.isAir())
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK,g.rock),point.x,point.y,point.z,v.x,.24+.28*noise(key+3),v.z);
            if(g.water && local<14)
                level.addParticle(ParticleTypes.SPLASH,point.x,point.y,point.z,v.x,.26+.33*noise(key+5),v.z);
            if(local>5)
                level.addParticle(g.water?ParticleTypes.CLOUD:ParticleTypes.ASH,point.x,point.y,point.z,v.x*.34,.033+.07*noise(key+3),v.z*.34);
        }
        double after=age-pathLength/beam.form().blocksPerBeat;
        Vec3 hit=beam.landfall();
        if(hit==null || after<0 || after>46)return;
        int count=after<15?4:after<30?2:1;
        for(int i=0;i<count;i++) {
            int key=(int)tick*7+i;
            double a=noise(key)*TAU,r=1+(1+after*.28)*noise(key+31);
            double x=Math.cos(a),z=Math.sin(a);
            if(after>12)level.addParticle(ParticleTypes.LARGE_SMOKE,hit.x+x*r,hit.y+.35+.11*after,hit.z+z*r,
                    x*.057,.041+.039*noise(key+1),z*.057);
            if(after<35)
                level.addParticle(dark?ParticleTypes.ELECTRIC_SPARK:ParticleTypes.END_ROD,hit.x+x*r,hit.y+.15+3.5*noise(key+7),hit.z+z*r,
                        x*.10,.10+.14*noise(key+9),z*.10);
        }
    }
    private void sunwave(RitualMesh m,Vec3 start,Vec3 travelAxis,double span,double tail,double age,double fading) {
        // The guard, blade tip and travelling nose lie on one line. Light already in flight
        // continues into the landing after the source stops feeding the channel.
        double travel=pathLength/beam.form().blocksPerBeat;
        int pieces=Math.clamp((int)Math.ceil(span/1.15),4,76);
        Vec3[] prior=new Vec3[4];
        java.util.Arrays.fill(prior,start);
        double lastFeed=(1-smooth(tail/1.2))*fading,lastRadius=.035;
        Vec3 last=start;
        for(int j=1;j<=pieces;j++) {
            double offset=span*j/pieces,d=tail+offset,behind=span-offset;
            double rear=1-smooth(tail/1.2)*(1-smooth(offset/3.6));
            double feed=fading*rear;
            double crest=smooth(behind/1.9)*(1-smooth((behind-2)/6))*(1-smooth(age-travel));
            double rad=(.09+1.08*smooth((d-.2)/12.8))*(.35+.65*smooth(behind/1.4))*(1+.43*crest)*(.06+.94*rear);
            Vec3 c=start.add(travelAxis.scale(offset));
            m.shaft(last,c,lastRadius*.48,rad*.48,0xffffdb,alpha(224*lastFeed),alpha(240*feed));
            // Unequal, folded ribbons carry separate streaks of hot material downstream.
            for(int k=0;k<prior.length;k++) {
                double stream=d-age*(3.6+k*.31);
                double a=k*TAU/4+.36*Math.sin(stream*.19+k)+.12*Math.sin(stream*.48-k);
                double roll=.77+.17*Math.sin(.31*stream+k*3.2);
                Vec3 p=c.add(right.scale(roll*rad*Math.cos(a))).add(up.scale(rad*.66*Math.sin(a)));
                double light=.27+.73*smooth(.42+.58*Math.sin(stream*.38+1.2*Math.sin(stream*.16)+k));
                double w=k==1?.32:.19;
                m.shaft(prior[k],p,w*lastRadius+.022,w*rad+.027,k==1?0xffffde:0xffdf73,
                        alpha(207*light*lastFeed),alpha(225*light*feed));
                if(k%2==0)m.haze(last,c,p,prior[k],0xffc343,alpha(71*feed),alpha(141*light*feed));
                prior[k]=p;
            }
            last=c;lastFeed=feed;lastRadius=rad;
        }
        // The wave cuts with a tapered vertical face. This rake replaces the round cage at the nose.
        double moving=(1-smooth((age-travel)/1.20))*smooth(span/3.8)*fading;
        if(moving<.003)return;
        Vec3 nose=start.add(travelAxis.scale(span));
        double head=Math.min(span,6.4), grown=smooth((tail+span-.9)/12.);
        for(int k=0;k<5;k++) {
            double fan=(k-2)/2., stagger=noise(k+19);
            Vec3 prev=nose;
            for(int j=1;j<=9;j++) {
                double u=j/9., shoulder=Math.sin(Math.PI*u);
                double lift=(1.25+2.95*grown)*(1-.28*Math.abs(fan));
                Vec3 p=nose.subtract(travelAxis.scale(head*u)).add(right.scale(fan*shoulder*(.40+.62*grown)))
                        .add(up.scale(lift*shoulder*(.30+.70*u)-.18*u+.18*stagger*shoulder));
                double weight=moving*shoulder*(.55+.45*stagger);
                m.shaft(prev,p,.025+.15*shoulder,.017+.12*shoulder,k==2?0xffffe3:0xffd361,
                        alpha(231*weight),alpha(217*weight));
                prev=p;
            }
        }
    }
    private void landfallFlow(RitualMesh m,Vec3 foot,Vec3 bed,Vec3 camera,double t,boolean dark) {
        double horizontal=axis.horizontalDistance();
        if(horizontal<.10 || length<.40)return;
        Vec3 forward=new Vec3(axis.x,0,axis.z).scale(1/horizontal);
        Vec3 contact=foot.add(beam.end().subtract(beam.landfall()));
        double back=Math.min(length*.78,dark?9.2:8.3);
        double feed=smooth(t/.74)*(1-smooth((t-9.8)/13.4));
        if(feed<.002)return;
        Vec3 inlet=contact.subtract(axis.scale(back));
        if(!ground.isEmpty() && length-ground.getLast().distance<=1.66) {
            Ground near=ground.getLast();
            for(int i=ground.size()-2;i>=0 && length-near.distance<back*.65;i--){
                Ground next=ground.get(i);
                if(next.seed!=near.seed-1)break;
                near=next;
            }
            inlet=inlet.lerp(near.surface.subtract(camera).add(0,.12,0),smooth(t/1.7));
        }
        for(int k=0;k<7;k++) {
            double fan=(k-3)/3., magnitude=Math.abs(fan);
            double growth=smooth((t-.31*magnitude)/3.3);
            double height=dark?1.2+5.3*smooth(t/10.):(9.4+3.3*Math.cos(k*1.8))*growth;
            double pinch=dark?2.6:1.55;
            Vec3 start=inlet.add(right.scale(fan*.52));
            Vec3 base=bed.add(forward.scale(-.38)).add(right.scale(fan*pinch)).add(0,.24,0);
            Vec3 exit=base.add(forward.scale(1.15+.53*Math.sin(k))).add(0,height,0)
                    .add(right.scale(fan*(dark?1.9:.46)));
            Vec3 previous=start, lastEdge=start;
            for(int j=1;j<=15;j++) {
                double u=j/15., v=1-u;
                Vec3 p=start.scale(v*v).add(base.scale(2*u*v)).add(exit.scale(u*u));
                Vec3 tangent=base.subtract(start).scale(v).add(exit.subtract(base).scale(u)).normalize();
                Vec3 normal=right.cross(tangent).normalize();
                double mat=Math.sin(u*Math.PI)*(.65+.35*Math.sin(u*9-t*1.25+k));
                double width=(.12+.48*mat)*(1-.50*magnitude);
                Vec3 edge=p.add(normal.scale(width*(.6+.33*Math.sin(k+u*5))));
                double power=feed*smooth((t-u*.7)/.9)*(.24+.76*Math.sin(Math.PI*u));
                int glow=dark?(k%3==0?0xffd3f1:0xf64c76):(k%2==0?0xfff3b4:0xffce56);
                m.haze(previous,p,edge,lastEdge,dark?0xb1244e:0xf5a333,alpha(176*power),alpha(69*power));
                m.shaft(lastEdge,edge,.12+.27*mat,.08+.25*mat,glow,alpha(215*power),alpha(233*power));
                previous=p;lastEdge=edge;
            }
        }
    }

    private void torrent(RitualMesh m,Vec3 start,Vec3 travelAxis,double spanLength,double tail,double age,double fade) {
        // Long, torn faces flank the paired cutting edges. The core meets in a point at the sword and at the wavefront.
        for(int k=0;k<6;k++) {
            double a=k*TAU/6+.22;
            Vec3 face=right.scale(Math.cos(a)).add(up.scale(.57*Math.sin(a)));
            Vec3 tangent=right.scale(-.42*Math.sin(a)).add(up.scale(.60*Math.cos(a)));
            Vec3 previousLip=start,previousFold=start;
            for(int j=1;j<=22;j++){
                double offset=spanLength*j/22.,d=tail+offset;
                double grown=smooth((d-.55)/19.),nose=smooth((spanLength-offset)/2.45);
                double stroke=.5+.5*Math.sin((d-age*3.8)*.26+k*1.83);
                double rear=1-smooth(tail/1.2)*(1-smooth(offset/3.6));
                double reach=(.038+grown*(.94+1.35*stroke*stroke))*nose*rear;
                Vec3 center=start.add(travelAxis.scale(offset));
                Vec3 crease=center.add(face.scale(reach*.58));
                Vec3 lip=center.add(face.scale(reach)).add(tangent.scale(.35*reach*stroke));
                m.veil(previousFold,previousLip,lip,crease,k%3==0?0x520c25:0x160c21,alpha(239*fade));
                if(stroke>.44) m.shaft(previousLip,lip,.023+.078*grown,.014+.07*grown,0xe82455,alpha(171*fade),alpha(189*fade));
                previousLip=lip;previousFold=crease;
            }
        }
        for(int sign:new int[]{-1,1}) {
            Vec3 prior=start;
            double lastWidth=.032;
            for(int j=1;j<=22;j++) {
                double offset=spanLength*j/22.,d=tail+offset;
                double rear=1-smooth(tail/1.2)*(1-smooth(offset/3.6));
                double span=(.032+.84*smooth(d/17.))*(.16+.84*smooth((spanLength-offset)/2.4))*rear;
                Vec3 p=start.add(travelAxis.scale(offset)).add(right.scale(sign*span*.62)).add(up.scale(sign*span*.26));
                m.shaft(prior,p,lastWidth*1.02,span*1.02,0xfa1644,alpha(223*fade),alpha(233*fade));
                m.shaft(prior,p,lastWidth*.43,span*.43,0xffedf7,alpha(249*fade),alpha(253*fade));
                prior=p; lastWidth=span;
            }
        }
        double arcPhase=age*1.3, blend=smooth(arcPhase-Math.floor(arcPhase));
        for(int k=0;k<2;k++) {
            Vec3 last=start.add(travelAxis.scale(spanLength*.045));
            for(int j=1;j<=10;j++) {
                double offset=spanLength*(.045+.94*j/10),d=tail+offset;
                int key=(int)Math.floor(arcPhase)*53+k*121+j*17;
                double twist=noise(key)+(noise(key+53)-noise(key))*blend;
                double spread=noise(key+7)+(noise(key+60)-noise(key+7))*blend;
                double a=k*Math.PI+arcPhase*.52+.46*(twist-.5);
                double r=(.08+2.5*smooth(d/15))*(.68+.58*spread);
                double taper=smooth(offset/2.4)*smooth((spanLength-offset)/2.4);
                Vec3 p=start.add(travelAxis.scale(offset)).add(right.scale(r*taper*Math.cos(a))).add(up.scale(r*taper*Math.sin(a)));
                m.glow(last,p,.18,0xa641dc,alpha(111*fade));
                m.glow(last,p,.065,0xf6d5ff,alpha(161*fade));
                if(j%4==2) {
                    double branch=noise(key+22)+(noise(key+75)-noise(key+22))*blend;
                    Vec3 fork=p.add(up.scale((branch-.45)*1.5*taper)).add(travelAxis.scale(-1.1*taper)).add(right.scale(.55*taper));
                    m.glow(p,fork,.045,0xb588ff,alpha(197*fade));
                }
                last=p;
            }
        }
    }

    private record Bank(Vec3 foot, Vec3 belly, Vec3 lip, double opacity, double phase) {}

    private Bank bank(Vec3 surface,double distance,double elapsed,int side,boolean water,boolean dark) {
        double spent=Math.clamp(elapsed/(dark?22.:25.),0,1);
        double roll=smooth(elapsed/.82)*(1-smooth((elapsed-2.7)/6.7));
        double settle=Math.sin(Math.PI*spent);
        double downstream=smooth((distance-1.7)/9.5);
        double swell=.89+.17*Math.sin(distance*.39+side*2.4)+.11*Math.sin(distance*.81+elapsed*.35+side);
        double height=downstream*swell*((water?(dark?4.25:3.65):1.25)*roll+(water?1.65:.57)*settle);
        double width=downstream*(.60+roll*1.65+Math.sqrt(spent)*(water?5.6:3.1));
        Vec3 base=surface.add(0,.07,0), out=right.scale(side);
        Vec3 foot=base.add(out.scale(.32+spent*1.1));
        Vec3 belly=base.add(out.scale(width+.38)).add(0,height*.67,0);
        Vec3 lip=base.add(out.scale(width+.38+.66*roll)).add(0,height,0)
                .subtract(axis.scale(downstream*roll*(.7+.23*swell)));
        double opacity=downstream*smooth(elapsed/.50)*(1-smooth((elapsed-2.4)/17.));
        return new Bank(foot,belly,lip,opacity,spent);
    }

    private void wake(RitualMesh m,Vec3 camera,double age,boolean dark) {
        double arrival=pathLength/beam.form().blocksPerBeat;
        Ground previous=null;
        for(Ground g:ground) {
            Ground from=previous;
            previous=g;
            if(from==null || from.seed+1!=g.seed || from.water!=g.water || Math.abs(g.point.y-from.point.y)>1.6)
                continue;
            double ageA=age-arrival*from.distance/length;
            if(ageA<=0)break;
            if(ageA>26)continue;
            double reached=Math.clamp((age*length/arrival-from.distance)/(g.distance-from.distance),0,1);
            double endDistance=from.distance+(g.distance-from.distance)*reached;
            double ageB=Math.max(0,age-arrival*endDistance/length);
            Vec3 a=from.surface.subtract(camera), b=from.surface.lerp(g.surface,reached).subtract(camera);
            for(int side:new int[]{-1,1}) {
                Bank left=bank(a,from.distance,ageA,side,g.water,dark);
                Bank rightBank=bank(b,endDistance,ageB,side,g.water,dark);
                double strength=(left.opacity+rightBank.opacity)*.5;
                if(strength<.004)continue;
                double u=from.distance*.26+side*1.64,v=endDistance*.26+side*1.64;
                if(g.water) {
                    // The teal back face turns over into a broken white lip; the inner trough stays open.
                    if(!SwordWake.waterFace(m.transform(),left.foot,rightBank.foot,rightBank.belly,left.belly,
                            u,v,left.phase,dark,alpha(221*strength)))
                        m.haze(left.foot,rightBank.foot,rightBank.belly,left.belly,dark?0x6f6385:0x48757f,
                                alpha(40*strength),alpha(108*strength));
                    boolean foam=SwordWake.foam(m.transform(),left.belly,rightBank.belly,rightBank.lip,left.lip,
                            u,v,left.phase,alpha(253*strength));
                    if(!foam)m.shaft(left.lip,rightBank.lip,.09,.13,0xd3eee7,alpha(191*strength),alpha(165*strength));
                } else {
                    m.haze(left.foot,rightBank.foot,rightBank.lip,left.lip,dark?0x643244:0xb59862,
                            alpha(80*strength),alpha(37*strength));
                }
                int key=g.seed*7+side*3;
                for(int j=0;j<(g.water?3:1);j++) {
                    double scatter=noise(key+j), travel=Math.clamp((ageB-.28-scatter*.86)/7.,0,1);
                    if(travel<=0 || travel>=1)continue;
                    double jump=4*travel*(1-travel);
                    Vec3 lift=right.scale(side*travel*(.5+2.3*scatter))
                            .add(0,jump*(.48+scatter*1.51),0).subtract(axis.scale(.32+j*.24));
                    Vec3 spray=left.lip.lerp(rightBank.lip,scatter).add(lift);
                    Vec3 streak=right.scale(side*(.12+.16*scatter)).add(0,.34*(1-2*travel),0);
                    m.shaft(spray.subtract(streak),spray,.025,.066+.044*scatter,
                            g.water?0xe5fcff:0xe1bb8a,alpha(67*strength*jump),alpha(246*strength*jump));
                }
            }
        }
    }
}

