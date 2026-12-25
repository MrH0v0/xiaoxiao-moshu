package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.ea.EaRift;
import dev.cleavetime.ea.EaSignal;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** A single volume joins the rotor to the advancing pressure front and buries its far end in exposed rock. */
record EaColumn(Vec3 root, Vec3 axis, double head, double reach, double age, double power,
                BlockHitResult ground, int earth, double distance, double wake, double casterSpan, Bank leftBank, Bank rightBank) {
    private record Bank(Vec3 surface, Vec3 outward, double station, int material) {}
    private static final int SIDES = 32;
    private static final double TAU = Math.PI * 2;
    private static final double[] COS = new double[SIDES+1], SIN = new double[SIDES+1];
    static {
        for(int j=0;j<=SIDES;j++) {
            COS[j]=Math.cos(j*TAU/SIDES);
            SIN[j]=Math.sin(j*TAU/SIDES);
        }
    }

    static Vec3 mouth(EaSignal wave, Level level, float partial) {
        Vec3 eye = wave.source(level, partial);
        Vec3 axis = wave.target().subtract(eye).normalize();
        var entity = level.getEntity(wave.actor());
        int hand = entity instanceof LivingEntity p && p.getMainArm()==HumanoidArm.LEFT ? -1 : 1;
        Camera camera = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera();
        if (entity != null && camera.getEntity() == entity && !camera.isDetached()) {
            // The viewmodel is projected with its own FOV and carries this depth across passes.
            double depth = Math.min(1, eye.distanceTo(wave.target()) / 3.);
            return eye.add(axis.scale(1.85*depth)).add(EaRift.side(axis).scale(.46*hand*depth)).add(0,-.38*depth,0);
        }
        if (entity instanceof LivingEntity actor) {
            Vec3 point = EaRelicHands.renderedPoint(actor,wave,partial);
            if (point != null && wave.target().subtract(point).dot(axis) > .025) return point;
        }
        // A distant or culled player has no hand render for this presentation.
        double scale = entity instanceof LivingEntity p ? p.getScale() : 1.;
        double room = Math.min(scale, eye.distanceTo(wave.target()) / 4.);
        return eye.add(axis.scale((EaRelic.TIP+.54)*room)).add(EaRift.side(axis).scale(.37*hand*room)).add(0,-.38*room,0);
    }

    static EaColumn sample(EaSignal wave, Level world, Vec3 eye, Frustum frustum, double age, float partial,
                           boolean holderView, Camera camera) {
        if (age <= 0 || age >= EaRift.BEAM_END) return null;
        Vec3 mouth = mouth(wave,world,partial);
        boolean inside = holderView && eye.distanceToSqr(wave.source(world,partial)) < 1.5
                && EaRelicHands.inFront(wave,camera);
        if (inside) mouth=EaRelicHands.muzzleForWorld(wave,camera,mouth);
        Vec3 from = mouth.subtract(eye);
        Vec3 aim = wave.target().subtract(mouth);
        if (aim.lengthSqr()<1e-6) return null;
        Vec3 axis = aim.normalize();
        double lead = Math.max(.01,mouth.subtract(wave.source(world,partial)).dot(axis));
        double flight = Math.min(EaRift.range(wave.power())-lead,Math.max(0,EaRift.front(age,wave.power())-lead));
        if (flight < .015) return null;
        Vec3 tip = mouth.add(axis.scale(flight));
        double nearest = from.add(axis.scale(Math.clamp(-from.dot(axis),0,flight))).length();
        if (nearest>190 || !frustum.isVisible(new AABB(mouth,tip).inflate(Math.max(14,2.1*radius(flight,wave.power()))))) return null;
        // Raycast the currently exposed bed. Once an outer block opens the light can enter the cut.
        var hit = world.clip(new ClipContext(mouth,tip,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,CollisionContext.empty()));
        boolean contact = hit.getType()==HitResult.Type.BLOCK;
        double reach = contact ? Math.max(.04,mouth.distanceTo(hit.getLocation())) : EaRift.range(wave.power())-lead;
        double head = contact ? Math.min(flight,reach+Math.min(1.4,.2*radius(reach,wave.power()))) : flight;
        int color = contact ? world.getBlockState(hit.getBlockPos()).getMapColor(world,hit.getBlockPos()).col : 0;
        double station=aim.length(), width=radius(station,wave.power());
        Bank left=null,right=null;
        // Once the centre block has gone, a downward shot still scours the two exposed banks.
        // An air shot has no original surface; a wall stops the effect at its direct contact.
        if(axis.y<-.12 && wave.reach()<EaRift.range(wave.power())-.10 && flight>station+.4*width && reach>station+.4*width) {
            Vec3 cross=EaRift.side(wave.direction());
            left=bank(world,wave.target(),eye,cross.scale(-1),width,station);
            right=bank(world,wave.target(),eye,cross,width,station);
        }
        // The visible hot stream narrows continuously as the viewer approaches
        // its rear axis. Crossing the shoulder used to swap two unrelated meshes.
        double ahead=from.dot(axis);
        double offset=from.subtract(axis.scale(ahead)).length();
        double rear=EaCasterClouds.smooth((ahead+.55)/1.85)
                * (1-EaCasterClouds.smooth((offset-2.45)/7.1));
        // Angular distance from the visible point to the aim point, as seen
        // by the caster. The world and hand passes can have different FOVs.
        // Use the stable aim point, not the moving front or the excavated bed.
        double span=inside ? Math.clamp(Math.atan2(offset*station,from.dot(from.add(aim))),.10,.50) : 0;
        return new EaColumn(from,axis,head,reach,age,wave.power(),contact?hit:null,color,nearest,
                inside ? 1 : rear,span,left,right);
    }

    private static Bank bank(Level world,Vec3 target,Vec3 eye,Vec3 outward,double width,double station) {
        Vec3 edge=target.add(outward.scale(width*1.06));
        if(!world.hasChunkAt(BlockPos.containing(edge))) return null;
        var hit=world.clip(new ClipContext(edge.add(0,.74*width,0),edge.add(0,-1.6*width,0),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,CollisionContext.empty()));
        if(hit.getType()!=HitResult.Type.BLOCK || hit.isInside()) return null;
        int tint=world.getBlockState(hit.getBlockPos()).getMapColor(world,hit.getBlockPos()).col;
        return new Bank(hit.getLocation().subtract(eye).add(0,.08,0),outward,station,tint);
    }

    // Collimate within a few blocks. A wide linear flare hides its own far
    // half under perspective, even for an observer ten blocks off axis.
    private static double opticalWidth(double power) {
        return 1 + .96 * dev.cleavetime.ea.EaCast.overdrive(power);
    }

    static double radius(double d,double power) {
        return (.12 + 1.73*(-Math.expm1(-d/2.75)) + .57*(-Math.expm1(-d/5.5))
                + .035*d/(1+d/94.)) * opticalWidth(power);
    }

    // Match radiusAt in ea_sky_rend. Compensate near-axis foreshortening
    // without moving the emitter, hit point, or the world-space depth of a slice.
    private double boreRadius(double d,double feed) {
        double full=radius(d,power);
        // The eye can be just outside the sheath at the hilt. Fade its
        // optically thin front face there, retaining the bright middle from
        // end to end. At a distance the whole outer column is visible.
        double near=.24*(1-EaCasterClouds.smooth((root.length()-15)/27.));
        double apparent=root.add(axis.scale(d)).length()*(.086+.049*opticalWidth(power));
        double lit=apparent*(.10+.90*(-Math.expm1(-d/1.65)))*(.86+.14*Math.exp(-d/8.));
        full+=(Math.min(1.34*full,lit)-full)*near;
        double eyeDepth=Math.clamp(root.dot(axis),1.1,5.5);
        double throat=.032+.047*(-Math.expm1(-d/(.078*eyeDepth)));
        double stream=throat*(eyeDepth+d)*(.70+.30/(1+d/(2.35*eyeDepth)));
        stream*=.54+.25*opticalWidth(power);
        return (full+(Math.min(full,stream)-full)*rearCompression())*Math.sqrt(feed);
    }

    // 'wake' selects volumetric slices when seen from behind. It must not
    // squeeze the world column into the narrow channel used by the viewmodel.
    private double rearCompression() {
        return casterSpan>0 ? 1 : .25*wake;
    }

    void uniforms(ShaderInstance program) {
        program.getUniform("ColumnRoot").set((float)root.x,(float)root.y,(float)root.z);
        program.getUniform("ColumnAxis").set((float)axis.x,(float)axis.y,(float)axis.z);
        double eye=Math.clamp(root.dot(axis),1.1,5.5);
        float depthScale=casterSpan>0 ? (float)Math.max(1.,1.6/Math.log1p(head/eye)) : 1f;
        program.getUniform("ColumnView").set((float)rearCompression(),(float)eye,depthScale);
        program.getUniform("ColumnShape").set((float)head,(float)opticalWidth(power),(float)age,ground==null ? 1f : 0f);
    }

    void draw(VertexConsumer out) {
        double core=EaCasterClouds.smooth((wake-.32)/.66);
        if (core>=.999) {
            if(ground!=null) foot(out);
            dustAtBank(out,leftBank);
            dustAtBank(out,rightBank);
            if(casterSpan>0) downAxis(out);
            else sourcePlasma(out,1);
            return;
        }
        Vec3 lateral = axis.cross(root);
        lateral = lateral.lengthSqr() < .00001 ? EaRift.side(axis) : lateral.normalize();
        double through=ground!=null ? 0 : EaCasterClouds.smooth((-root.normalize().dot(axis)-.86)/.12);
        if(through<.999) corona(out,lateral,1-through);
        Vec3 right=EaRift.side(axis), up=EaRift.up(axis);
        // Draw the windward folds behind the opaque current. Their root and
        // cutoff use the same moving mouth and clipped reach as the core.
        double flank=(1-core)*(1-through)*EaCasterClouds.smooth((head-1)/6.);
        if(flank>.004) pressureFront(out,right,up,flank);
        if(through>.001) {
            openBore(out,right,up,through);
            emitter(out,-root.normalize().dot(axis));
            if(through>=.999 && leftBank==null && rightBank==null) return;
        }
        int rows=Math.clamp((int)Math.ceil(head/1.85)+10,12,76);
        boolean fromEnd=-root.dot(axis)>head*.5;
        float[][] previous=new float[SIDES+1][3], next=new float[SIDES+1][3];
        double lastD=0,lastAlpha=0;
        for(int i=0;i<=rows;i++) {
            double t=fromEnd ? (double)i/rows : 1.-(double)i/rows;
            double d=head*t*t;
            double fill=EaRift.feed(age,d/reach);
            double width=boreRadius(d,fill);
            if(ground==null && head+.1<reach)
                width*=.76+.24*Math.clamp((head-d)/Math.max(.18,width*.8),0,1);
            Vec3 center=root.add(axis.scale(d));
            for(int j=0;j<=SIDES;j++) {
                double a=j*TAU/SIDES;
                double slip = .065*d-.16*age;
                double w=width*(1+.056*Math.sin(3*a+slip+.49*Math.sin(1.7*slip))
                        +.024*Math.sin(7*a-.13*d+.24*age));
                float[] v=next[j];
                v[0]=(float)(center.x+w*(right.x*COS[j]+up.x*SIN[j]));
                v[1]=(float)(center.y+w*(right.y*COS[j]+up.y*SIN[j]));
                v[2]=(float)(center.z+w*(right.z*COS[j]+up.z*SIN[j]));
            }
            if(i>0 && Math.max(fill,lastAlpha)>.003) for(int j=0;j<SIDES;j++) {
                wall(out,previous[j],j,lastD,lastAlpha);wall(out,next[j],j,d,fill);
                wall(out,next[j+1],j+1,d,fill);wall(out,previous[j+1],j+1,lastD,lastAlpha);
            }
            float[][] swap=previous;previous=next;next=swap;
            lastAlpha=fill;lastD=d;
        }
        if(ground!=null) foot(out);
        else if(fromEnd) {
            if (age < EaRift.TRAVEL_TICKS+3 && through<.999) nose(out,right,up,1-through);
        }
        dustAtBank(out,leftBank);
        dustAtBank(out,rightBank);
        if(core>.001) sourcePlasma(out,core);
        if(core<.999 && through<.999) shearLines(out,right,up,.92*(1-core)*(1-through));
    }

    // Looking straight into the jet, the profile of the outside wall
    // collapses onto the point. Integrate the cross sections instead. Their
    // radii expand just past the tip, then stay almost constant in the world.
    private void downAxis(VertexConsumer out) {
        // In the caster's view this basis follows the projected tip-to-hit line,
        // including steep shots where the world's up vector is nearly axial.
        Vec3 up=axis.scale(root.dot(axis)).subtract(root);
        up=up.lengthSqr()<1e-8 ? EaRift.up(axis) : up.normalize();
        Vec3 right=axis.cross(up);
        double eye=Math.clamp(root.dot(axis),1.1,5.5);
        // The raised wrist shortens the projected tip-to-hit span. Compensate
        // only in the caster's view, keeping the world radius unchanged.
        double size=1.20*eye*casterSpan*(.66+.43*opticalWidth(power));
        // Sample evenly in log depth so the nearest metres and the distant
        // pressure front both move smoothly. A shortened ray stops at rock.
        double limit=Math.log1p(head/eye);
        int slices=Math.clamp((int)Math.ceil(limit*13),8,56);
        for(int i=slices-1;i>=0;i--) {
            double z=(i+.5)*limit/slices;
            double d=eye*Math.expm1(z);
            double feed=EaRift.feed(age,d/reach);
            if(feed<.004) continue;
            double radius=1.22*sectionRadius(size,z,feed);
            Vec3 center=root.add(axis.scale(d)).add(up.scale(radius*.54*(1.-.71*Math.exp(-z))));
            Vec3 x=right.scale(1.28*radius),y=up.scale(1.28*radius);
            for(int j=0;j<4;j++) {
                int a=(j==1||j==2)?1:-1, b=j<2?-1:1;
                Vec3 p=center.add(x.scale(a)).add(y.scale(b));
                out.addVertex((float)p.x,(float)p.y,(float)p.z).setUv(a,130+b)
                        .setColor((float)(limit/slices),1f,1f,(float)feed);
            }
        }
        // Two streams peel away from the point. A faster, thinner pair
        // curls back across them. Draw all four in depth order and subdivide
        // across the width to keep UVs smooth through the steepest bends.
        double end=Math.min(limit,1.4);
        int rows=Math.max(5,(int)Math.ceil(38*end));
        int spans=7;
        Vec3[][] back=new Vec3[4][spans+1], front=new Vec3[4][spans+1];
        double lastZ=0,lastLight=0;
        for(int i=rows;i>=0;i--) {
            double z=end*i/rows, d=eye*Math.expm1(z);
            double feed=EaRift.feed(age,d/reach);
            double radius=sectionRadius(size,z,feed);
            Vec3 station=root.add(axis.scale(d));
            for(int k=0;k<4;k++) {
                double x,y,dx,dy;
                if (k<2) {
                    int side=2*k-1;
                    double stretch=-Math.expm1(-2.31*z);
                    double a=-1.12+1.45*(-Math.expm1(-1.51*z))+.11*Math.sin(3.3*z-.125*age+2*k)+side*.22;
                    // Give the incandescent core room just beyond the tip. The
                    // offset falls away with depth as the two sheets roll in.
                    x=side*stretch*(.98*Math.cos(a)+.42*Math.exp(-3.1*z)-.023*Math.sin(5*z+side*1.3-age*.21));
                    y=stretch*(.78+.93*Math.sin(a)+1.22*z);
                    dx=side*stretch*.72*Math.cos(a+.12);
                    dy=stretch*.34*Math.sin(a+.14);
                } else {
                    double stretch=-Math.expm1(-9.3*z);
                    double a=(k-2)*Math.PI+.41*Math.sin(k*2.32)+.135*age-2.57*z;
                    double r=1.16-.47*z+.074*Math.sin(.161*age-6*z+k);
                    double width=.21+.092*Math.sin(.22*age-3.2*z+k);
                    x=stretch*r*Math.cos(a);
                    y=stretch*(.31+.8*r*Math.sin(a));
                    dx=stretch*width*Math.cos(a);
                    dy=stretch*width*.8*Math.sin(a);
                }
                Vec3 center=station.add(right.scale(radius*x)).add(up.scale(radius*y));
                Vec3 edge=right.scale(radius*dx).add(up.scale(radius*dy));
                for(int j=0;j<=spans;j++) {
                    double u=2.*j/spans-1;
                    front[k][j]=center.add(edge.scale(u));
                    if(j==0 || i==rows || Math.max(lastLight,feed)<.005) continue;
                    double left=3*k+u-2./spans, rightU=3*k+u;
                    skin(out,front[k][j-1],left,z,feed);
                    skin(out,back[k][j-1],left,lastZ,lastLight);
                    skin(out,back[k][j],rightU,lastZ,lastLight);
                    skin(out,front[k][j],rightU,z,feed);
                }
            }
            var tmp=back; back=front; front=tmp;
            lastZ=z; lastLight=feed;
        }
        // Thin incandescent fragments are entrained by the stream. Their
        // trails shorten in perspective and stop at the exposed surface.
        for(int i=0;i<36;i++) {
            double phase=i*.61803399+age*(.037+.018*Math.sin(i*1.63));
            double t=phase-Math.floor(phase), z=.24+1.58*t;
            if(z>=limit) continue;
            double d=eye*Math.expm1(z), feed=EaRift.feed(age,d/reach);
            double pulse=Math.sin(Math.PI*t);
            float light=(float)(.92*pulse*pulse*feed*EaCasterClouds.smooth((limit-z)/.2));
            if(light<.03) continue;
            double a=i*2.4+.16*age-.91*z;
            Vec3 radial=right.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
            Vec3 tangent=radial.cross(axis);
            double r=size*(3.12+.54*Math.sin(i*7.1))*Math.sqrt(feed);
            Vec3 p=root.add(axis.scale(d)).add(radial.scale(r));
            double length=.037+.035*(1.+Math.sin(i*4.1));
            Vec3 tail=p.subtract(axis.scale((eye+d)*length)).subtract(tangent.scale(r*length*1.26));
            Vec3 edge=radial.add(tangent).scale(size*.041);
            streakVertex(out,p.add(edge),95,i,light);
            streakVertex(out,p.subtract(edge),97,i,light);
            streakVertex(out,tail.subtract(edge),97,i,0);
            streakVertex(out,tail.add(edge),95,i,0);
        }
    }

    private static double sectionRadius(double size,double z,double feed) {
        return size*(.072+2.22*(-Math.expm1(-6.7*Math.expm1(z)))+.34*z)*Math.sqrt(feed);
    }

    private static void skin(VertexConsumer out,Vec3 point,double u,double z,double light) {
        out.addVertex((float)point.x,(float)point.y,(float)point.z)
                .setUv((float)u,(float)(140+z)).setColor(1f,1f,1f,(float)light);
    }

    private void corona(VertexConsumer out, Vec3 cross, double opacity) {
        int rows=Math.clamp((int)Math.ceil(head/1.35),3,84);
        for(int i=0;i<rows;i++) {
            double a=(double)i/rows, b=(double)(i+1)/rows;
            double near=head*a, far=head*b;
            for(int j=0;j<4;j++) {
                double d=j==1 || j==2 ? far : near;
                double side=j>=2 ? 1 : -1;
                Vec3 center=root.add(axis.scale(d));
                double feed=EaRift.feed(age,d/reach);
                double shell=boreRadius(d,1)*1.85;
                double ripple=1+.092*Math.sin(.28*d-.22*age+side*1.9)+.054*Math.sin(.53*d-.35*age-side);
                double launch=Math.min(1,.19+.24*d);
                Vec3 p=center.add(cross.scale(side*shell*ripple*launch*Math.sqrt(feed)));
                out.addVertex((float)p.x,(float)p.y,(float)p.z).setUv((float)d,(float)(68+side))
                        .setColor(1f,1f,1f,(float)(feed*opacity));
            }
        }
    }

    // The caster sees down the bore. Back-to-front sections accumulate real optical
    // depth up to each opaque block instead of projecting the shaft onto a flat sail.
    private void sourcePlasma(VertexConsumer out,double opacity) {
        Vec3 lateral=axis.cross(root);
        if (lateral.lengthSqr()>1e-7 && opacity>=.999) corona(out,lateral.normalize(),.65);
        Vec3 right=EaRift.side(axis), up=EaRift.up(axis);
        // Each slice carries its physical interval into the absorption shader. Wider
        // intervals in deep plasma retain the integrated brightness and reduce overdraw.
        int slices=Math.clamp((int)Math.ceil(head*.55),26,42);
        for(int i=slices-1;i>=0;i--) {
            double u=(double)i/slices, v=(double)(i+1)/slices;
            double start=head*u*u, end=head*v*v, d=.5*(start+end);
            double feed=EaRift.feed(age,d/reach);
            if(feed<.004)continue;
            Vec3 center=root.add(axis.scale(d));
            double extent=1.26*boreRadius(d,feed);
            for(int k=0;k<4;k++) {
                int x=k==1||k==2?1:-1, y=k>=2?1:-1;
                Vec3 pos=center.add(right.scale(x*extent)).add(up.scale(y*extent));
                out.addVertex((float)pos.x,(float)pos.y,(float)pos.z).setUv(x,103+y)
                        .setColor((float)((end-start)/8.),1f,1f,(float)(feed*opacity));
            }
        }
        // Seen over the shoulder the projected side strip flattens the whole
        // volume into a diamond. Let the backlit slices carry the broad face.
        double sideView=EaCasterClouds.smooth(axis.cross(root.normalize()).length()/.75);
        axialCurrent(out,opacity*(.39+.44*sideView));
        shearLines(out,right,up,opacity*(.18+.39*sideView));
    }

    private void axialCurrent(VertexConsumer out,double opacity) {
        Vec3 across=axis.cross(root);
        if(across.lengthSqr()<1e-7) return; // A perfectly axial observer sees the volume in section.
        across=across.normalize();
        int rows=Math.clamp((int)Math.ceil(head/1.6),12,64);
        Vec3 left=root,right=root;
        float lastFeed=0;
        double lastD=0;
        for(int i=0;i<=rows;i++) {
            double t=(double)i/rows,d=head*t*t;
            double feed=EaRift.feed(age,d/reach);
            Vec3 center=root.add(axis.scale(d));
            double width=boreRadius(d,feed)*(.62+.052*Math.sin(.37*d-.29*age));
            Vec3 a=center.subtract(across.scale(width)),b=center.add(across.scale(width));
            if(i>0) {
                axialVertex(out,left,lastD,-1,lastFeed); axialVertex(out,a,d,-1,feed*opacity);
                axialVertex(out,b,d,1,feed*opacity); axialVertex(out,right,lastD,1,lastFeed);
            }
            lastD=d; lastFeed=(float)(feed*opacity); left=a; right=b;
        }
    }

    private static void axialVertex(VertexConsumer out,Vec3 p,double station,int edge,double feed) {
        out.addVertex((float)p.x,(float)p.y,(float)p.z).setUv((float)station,120+edge)
                .setColor(1f,1f,1f,(float)feed);
    }

    private void pressureFront(VertexConsumer out, Vec3 right, Vec3 up, double opacity) {
        double gain=dev.cleavetime.ea.EaCast.overdrive(power);
        double end=Math.min(head,128.);
        double startPulse=1-EaCasterClouds.smooth((age-3.)/17.);
        // Long tongues break out of the sheath, advect towards the hit and
        // dive back under it. Neither end is pinned to a screen-space circle.
        int steps=Math.clamp((int)(end*.9),18,64);
        for(int lane=0;lane<8;lane++) {
            double seed=lane*2.4;
            Vec3 inner=Vec3.ZERO,outer=Vec3.ZERO;
            double last=0,previous=0;
            for(int i=0;i<=steps;i++) {
                double t=(double)i/steps, d=end*t;
                double feed=EaRift.feed(age,d/reach), width=boreRadius(d,feed);
                double a=.082*d-.155*age+seed+.23*Math.sin(.14*d-.27*age+seed);
                double run=.21*d-(.39+.04*Math.cos(seed))*age+2.*seed;
                double lift=.5+.5*Math.sin(run+.7*Math.cos(.53*run+seed));
                double belly=EaCasterClouds.smooth(d/5.)*(1-EaCasterClouds.smooth((t-.74)/.26));
                double crest=(.14+.43*gain+.18*startPulse)*belly*(.16+.84*lift);
                Vec3 radial=right.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
                Vec3 tangent=up.scale(Math.cos(a)).subtract(right.scale(Math.sin(a)));
                Vec3 center=root.add(axis.scale(d));
                Vec3 lo=center.add(radial.scale(width*.78));
                Vec3 hi=center.add(radial.scale(width*(.89+crest))).add(tangent.scale(width*.37*belly));
                double light=opacity*feed*(.62+.36*gain)*belly;
                if(i>0) {
                    streamVertex(out,inner,previous+seed,160,last);
                    streamVertex(out,lo,d+seed,160,light);
                    streamVertex(out,hi,d+seed,161,light);
                    streamVertex(out,outer,previous+seed,161,last);
                }
                inner=lo;outer=hi;previous=d;last=light;
            }
        }
        if(startPulse<=.001) return;
        // The sonic front breaks into three swept arcs as it clears the hand.
        for(int wing=0;wing<3;wing++) {
            Vec3 inner=Vec3.ZERO,outer=Vec3.ZERO;
            double last=0;
            for(int i=0;i<=32;i++) {
                double t=i/32.,a=TAU*wing/3.+2.68*t-.062*age;
                double peel=Math.sin(t*Math.PI);
                double d=Math.min(head,1.+age*(.87+.40*t)+.55*Math.cos(3*a));
                double r=boreRadius(d,1)+(.48+.58*gain)*age*(.71+.3*peel);
                Vec3 radial=right.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
                Vec3 p=root.add(axis.scale(d)).add(radial.scale(r));
                Vec3 q=p.subtract(axis.scale((1.3+.29*age)*peel)).add(radial.scale(.19*r*peel));
                double light=opacity*peel*startPulse*(.59+.36*gain);
                if(i>0) {
                    streamVertex(out,inner,(i-1)*.31,170,last);
                    streamVertex(out,p,i*.31,170,light);
                    streamVertex(out,q,i*.31,171,light);
                    streamVertex(out,outer,(i-1)*.31,171,last);
                }
                inner=p;outer=q;last=light;
            }
        }
    }

    private static void streamVertex(VertexConsumer out,Vec3 p,double u,float v,double light) {
        out.addVertex((float)p.x,(float)p.y,(float)p.z).setUv((float)u,v).setColor(1f,1f,1f,(float)light);
    }

    private void shearLines(VertexConsumer out,Vec3 right,Vec3 up,double opacity) {
        double end=Math.min(head,43.);
        Vec3 nearSide=axis.scale(root.dot(axis)).subtract(root).normalize();
        for(int lane=0;lane<3;lane++) {
            Vec3 a=Vec3.ZERO,b=Vec3.ZERO;
            float lastLight=0;
            for(int i=0;i<=38;i++) {
                double t=i/38.,d=end*t*t;
                Vec3 center=root.add(axis.scale(d));
                double feed=EaRift.feed(age,d/reach),radius=boreRadius(d,feed);
                double adv=.11*d+.91*Math.log1p(d)-.19*age+lane*2.094;
                double angle=adv+.40*Math.sin(.71*adv+lane)+.25*Math.sin(1.74*adv-lane);
                Vec3 radial=right.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
                Vec3 across=right.scale(-Math.sin(angle)).add(up.scale(Math.cos(angle)));
                double lift=.71+.25*lane+.13*Math.sin(1.8*adv);
                Vec3 seam=center.add(radial.scale(radius*lift));
                double spread=radius*(.071+.022*lane)*(.79+.21*Math.sin(2.1*adv));
                Vec3 c=seam.subtract(across.scale(spread)),e=seam.add(across.scale(spread*1.3)).add(radial.scale(.06*radius));
                float light=(float)(opacity*feed*(.62+.32*radial.dot(nearSide))*(1-EaCasterClouds.smooth((t-.73)/.27)));
                if(i>0) {
                    streakVertex(out,a,111,lane,lastLight); streakVertex(out,c,111,lane,light);
                    streakVertex(out,e,113,lane,light); streakVertex(out,b,113,lane,lastLight);
                }
                a=c;b=e;lastLight=light;
            }
        }
    }

    private static void streakVertex(VertexConsumer out,Vec3 p,float v,int lane,float light) {
        out.addVertex((float)p.x,(float)p.y,(float)p.z).setUv(lane,v).setColor(1f,1f,1f,light);
    }

    private void wall(VertexConsumer out,float[] v,int j,double d,double alpha) {
        out.addVertex(v[0],v[1],v[2]).setUv((float)d,32f+(float)j/SIDES).setColor(1f,1f,1f,(float)(alpha*(1-EaCasterClouds.smooth((wake-.32)/.66))));
    }
    private void nose(VertexConsumer out, Vec3 right, Vec3 up, double opacity) {
        double feed=EaRift.feed(age,head/reach)*(1-EaCasterClouds.smooth((age-EaRift.TRAVEL_TICKS+2)/5.))*opacity;
        if(feed<.005) return;
        double w=boreRadius(head,feed);
        Vec3 center=root.add(axis.scale(head));
        for(int i=0;i<6;i++) for(int j=0;j<SIDES;j++) for(int k=0;k<4;k++) {
            double r=(i+(k>=2?1:0))*.21;
            int side=j+(k==1 || k==2 ? 1:0);
            double x=r*COS[side],y=r*SIN[side];
            // Return the rim inside the narrowing tube. The previous cap
            // started beyond the last ring, leaving daylight between them.
            double shoulder=.63-1.06*r*r;
            Vec3 p=center.add(axis.scale(w*shoulder))
                    .add(right.scale(x*w)).add(up.scale(y*w));
            out.addVertex((float)p.x,(float)p.y,(float)p.z).setUv((float)x,(float)(56+y)).setColor(1f,1f,1f,(float)feed);
        }
    }

    // End-on open air is optically thin. Integrate its density at successive physical depths;
    // nearer terrain can occlude each layer independently.
    private void openBore(VertexConsumer out,Vec3 right,Vec3 up,double through) {
        int slices=Math.clamp((int)Math.ceil(head/3.4),4,34);
        double step=head/slices;
        for(int i=0;i<slices;i++) {
            double d=(i+.5)*step, feed=EaRift.feed(age,d/reach);
            if(feed<.005) continue;
            Vec3 center=root.add(axis.scale(d));
            double extent=radius(d,power)*1.48*Math.sqrt(feed);
            for(int k=0;k<4;k++) {
                int x=k==1||k==2?1:-1, y=k>=2?1:-1;
                Vec3 p=center.add(right.scale(extent*x)).add(up.scale(extent*y));
                out.addVertex((float)p.x,(float)p.y,(float)p.z).setUv(x,86+y)
                        .setColor((float)(step/4.),1f,1f,(float)(through*feed));
            }
        }
    }

    // Through the unconfined end one can see back to the rotating source. Its flare sits at the
    // actual rotor and remains depth tested against terrain when seen from downrange.
    private void emitter(VertexConsumer out,double facing) {
        Vec3 look=root.normalize(), right=EaRift.side(look), up=right.cross(look);
        double energy=EaRift.feed(age,0)*EaCasterClouds.smooth((facing-.80)/.18);
        double size=2.4+.059*Math.min(150,root.length());
        for(int i=0;i<4;i++) {
            int x=i==1||i==2?1:-1, y=i>=2?1:-1;
            Vec3 p=root.add(right.scale(x*size)).add(up.scale(y*size*.62));
            out.addVertex((float)p.x,(float)p.y,(float)p.z).setUv(x,61+y).setColor(1f,1f,1f,(float)energy);
        }
    }

    /** Reflected hot lip and a pair of uneven dust banks disperse outward in the actual struck face's plane. */
    private void foot(VertexConsumer out) {
        double intensity=EaRift.feed(age,1)*Math.clamp((EaRift.front(age,power)-reach)/4.,0,1);
        if(intensity<.01) return;
        Vec3 normal=Vec3.atLowerCornerOf(ground.getDirection().getNormal());
        Vec3 hit=root.add(axis.scale(reach)).add(normal.scale(.10));
        Vec3 along=axis.subtract(normal.scale(axis.dot(normal)));
        along=along.lengthSqr()>.012 ? along.normalize() : EaRift.side(normal);
        Vec3 across=normal.cross(along).normalize();
        double width=radius(reach,power)*(.79-.31*wake);
        for(int layer=0;layer<2;layer++) {
            for(int j=0;j<SIDES;j++) {
                for(int k=0;k<4;k++) {
                    int n=j+(k==1 || k==2 ? 1 : 0);
                    double outer=k>=2?1:0,a=TAU*n/SIDES;
                    double roll=.5+.5*Math.sin(3*a-.13*age+1.4*Math.sin(2*a+.06*age));
                    double fan=width*(layer==0 ? .32+outer*(1.27+.20*roll)
                            : .84+outer*(1.08+.42*roll));
                    double height=layer==0 ? .09+(.12+.11*roll)*width*(1-outer)
                            : .14+outer*width*(.19+.58*roll);
                    Vec3 p=hit.add(along.scale(fan*(.30+1.18*COS[n])))
                            .add(across.scale(fan*1.21*SIN[n])).add(normal.scale(height));
                    out.addVertex((float)p.x,(float)p.y,(float)p.z).setUv((float)n/SIDES,(float)(40+layer*3+outer))
                            .setColor((earth&0xffffff)|((int)(255*intensity)<<24));
                }
            }
        }
        // Incandescent material is thrown along the live face, including
        // when the beam reaches a deeper bed after the first contact.
        for (int i=0;i<24;i++) {
            double cycle=9+3*(i%4);
            double t=(age/cycle+.618034*i)%1;
            double theta=2.39996*i+.33*Math.sin(1.35*i+age*.077);
            Vec3 outward=across.scale(Math.cos(theta)).add(along.scale(.55+Math.sin(theta)));
            double lift=.51+.84*Math.sin(i*2.18)*Math.sin(i*2.18);
            double end=t*(1.75+.96*Math.sin(i*4.5));
            Vec3 a=hit.add(outward.scale(width*(.54+end))).add(normal.scale(width*(.05+lift*t*(1.-.67*t))));
            Vec3 b=a.add(outward.scale(width*(.16+.65*t))).add(normal.scale(width*lift*(.12-.20*t)));
            Vec3 edge=b.subtract(a).cross(a).normalize().scale(width*(.014+.040*(1.-t)));
            float light=(float)(intensity*(1.-t*t)*EaCasterClouds.smooth(t*8));
            streakVertex(out,a.subtract(edge),95,i,light);
            streakVertex(out,b.subtract(edge.scale(.07)),95,i,0);
            streakVertex(out,b.add(edge.scale(.07)),97,i,0);
            streakVertex(out,a.add(edge),97,i,light);
        }
        ejecta(out, hit, along, across, normal, width, intensity, reach, earth, false);
    }

    private void dustAtBank(VertexConsumer out,Bank bank) {
        if(bank==null) return;
        Vec3 up=new Vec3(0,1,0), along=bank.outward;
        double feed=EaRift.feed(age,bank.station/reach);
        ejecta(out,bank.surface,along,up.cross(along),up,radius(bank.station,power)*(.63-.26*wake),
                feed,bank.station,bank.material,true);
    }

    /** Fine dust spreads along the struck face and out to the banks. */
    private void ejecta(VertexConsumer out, Vec3 hit, Vec3 along, Vec3 across, Vec3 normal,
                        double width, double intensity, double station, int material, boolean bank) {
        double contactAge = Math.max(0, age - station * EaRift.TRAVEL_TICKS / EaRift.range(power));
        for (int i = 0; i < (bank ? 12 : 24); i += 2) {
            double cycle = 21 + i % 7;
            double phase = (contactAge / cycle + i * .618034) % 1.;
            if (phase * cycle > contactAge) continue;
            double a = i * 2.39996 + .42 * Math.sin(i * 3.11);
            double spread = (.44 + 2.0 * phase) * width;
            double lift = .12 + .58 * phase;
            double push = bank ? .67+.57*Math.cos(a) : .32+1.12*Math.cos(a);
            Vec3 center = hit.add(along.scale(push * spread))
                    .add(across.scale(1.17 * Math.sin(a) * spread))
                    .add(normal.scale(width * lift * (1.13 + .41 * Math.sin(i * 1.11))));
            double fade = Math.clamp(phase * 10, 0, 1) * Math.clamp((1 - phase) * 4, 0, 1);
            int rgba = (material & 0xffffff) | ((int)(255 * fade * intensity) << 24);
            double size = width * (.23 + .42 * phase);
            Vec3 sight = center.normalize();
            Vec3 right = EaRift.side(sight), up = right.cross(sight);
            double spin = a * .31 + .42 * phase;
            Vec3 xAxis = right.scale(Math.cos(spin)).add(up.scale(Math.sin(spin))).scale(size);
            Vec3 yAxis = up.scale(Math.cos(spin)).subtract(right.scale(Math.sin(spin))).scale(size * .80);
            for (int k = 0; k < 4; k++) {
                int x = (k == 1 || k == 2) ? 1 : -1, y = k >= 2 ? 1 : -1;
                Vec3 p = center.add(xAxis.scale(x)).add(yAxis.scale(y));
                out.addVertex((float)p.x,(float)p.y,(float)p.z)
                        .setUv(4*i+1+x,74+y).setColor(rgba);
            }
        }
    }
}
