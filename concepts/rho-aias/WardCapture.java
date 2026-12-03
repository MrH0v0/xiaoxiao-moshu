import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE;
import static org.lwjgl.opengl.GL14.GL_DEPTH_COMPONENT24;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.*;
import dev.cleavetime.ward.WardFrame;
import dev.cleavetime.ward.WardGeometry;
import dev.cleavetime.ward.WardChip;
import dev.cleavetime.ward.WardPose;
import dev.cleavetime.ward.WardSurface;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;

/** Hidden OpenGL context: reads the packaged shader and calls the same surface sampler as the client. */
public final class WardCapture {
    static final int W=960,H=540, FPS=60, FRAMES=300, HIT=61, RELEASE=82;
    static final double hitX=.83,hitY=.33;
    static final double elevation=Math.toRadians(Double.parseDouble(System.getProperty("ward.capture.elevation",
            Double.toString(Math.toDegrees(Math.atan2(.375,.927))))));
    static final Vec3 normal=new Vec3(0,Math.sin(elevation),-Math.cos(elevation));
    static final Vec3 across=WardGeometry.across(normal), up=across.cross(normal);
    static final Vec3 eyeOfCaster=new Vec3(0,1.62,0), origin=eyeOfCaster.add(up.scale(.14));
    static Vec3 contact(int layer) {
        double radial=(hitX*hitX+hitY*hitY)/Math.pow(WardGeometry.FULL_RADIUS,2);
        return WardGeometry.axisOrigin(origin,normal).add(normal.scale(WardGeometry.depth(layer)+WardGeometry.bow(layer)*(1-radial)))
                .add(across.scale(hitX)).add(up.scale(hitY));
    }
    static final Vec3 hit=contact(0), outer=contact(6);
    static final UUID owner=new UUID(0,1);
    static int program,lightProgram,grid,count,stone,planks,bark,wool,steel,hair,staff,scene,corolla,worldDepth;
    static ByteBuffer pixels=BufferUtils.createByteBuffer(W*H*3);
    static final Map<String,Integer> locations=new HashMap<>();
    static int uniform(String key) { return locations.computeIfAbsent(key,k->{
        int u=glGetUniformLocation(program,k); if(u<0) throw new IllegalStateException(k); return u; }); }
    static void vector(String key,Vec3 v){glUniform3f(uniform(key),(float)v.x,(float)v.y,(float)v.z);}
    static int texture(ZipFile file,String key) throws IOException {
        BufferedImage im=ImageIO.read(file.getInputStream(file.getEntry(key)));
        int w=im.getWidth(), h=im.getHeight(), id=glGenTextures(); ByteBuffer data=BufferUtils.createByteBuffer(w*h*4);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){int rgb=im.getRGB(x,y);data.put((byte)(rgb>>16)).put((byte)(rgb>>8)).put((byte)rgb).put((byte)(rgb>>24));}
        glBindTexture(GL_TEXTURE_2D,id); glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,w,h,0,GL_RGBA,GL_UNSIGNED_BYTE,data.flip());return id;
    }
    static int material(ZipFile file,String name)throws IOException{return texture(file,"assets/minecraft/textures/block/"+name+".png");}
    static int shader(ZipFile mod,String name)throws IOException{
        int id=glCreateProgram();
        for(String ext:List.of("vsh","fsh")){
            int part=glCreateShader(ext.equals("vsh")?GL_VERTEX_SHADER:GL_FRAGMENT_SHADER);
            String path="assets/cleavetime/shaders/core/"+name+"."+ext;
            glShaderSource(part,new String(mod.getInputStream(mod.getEntry(path)).readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
            glCompileShader(part);
            if(glGetShaderi(part,GL_COMPILE_STATUS)==0)throw new IllegalStateException(path+": "+glGetShaderInfoLog(part));
            glAttachShader(id,part);glDeleteShader(part);
        }
        glBindAttribLocation(id,0,"Position");glLinkProgram(id);
        if(glGetProgrami(id,GL_LINK_STATUS)==0)throw new IllegalStateException(glGetProgramInfoLog(id));
        return id;
    }
    static void clampTexture(int filter){
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,filter);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,filter);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
    }
    static void setup(Path jar,Path vanilla) throws Exception {
        if(!glfwInit())throw new IllegalStateException("GLFW initialization failed");
        glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);glfwWindowHint(GLFW_DEPTH_BITS,24);
        long w=glfwCreateWindow(W,H,"Ward capture",0,0);if(w==0)throw new IllegalStateException("No offline GL context");
        glfwMakeContextCurrent(w);GL.createCapabilities();glViewport(0,0,W,H);
        System.err.println("Ward capture GPU: "+glGetString(GL_RENDERER));
        try(var mod=new ZipFile(jar.toFile());var assets=new ZipFile(vanilla.toFile())){
            program=shader(mod,"rho_aias");lightProgram=shader(mod,"rho_aias_light");
            corolla=texture(mod,"assets/cleavetime/textures/effect/rho_aias_corolla.png");clampTexture(GL_LINEAR);
            stone=material(assets,"cobbled_deepslate");planks=material(assets,"dark_oak_planks");bark=material(assets,"spruce_log");
            wool=material(assets,"white_wool");steel=material(assets,"polished_andesite");hair=material(assets,"calcite");
            staff=texture(mod,"assets/cleavetime/textures/item/staff.png");
        }
        worldDepth=glGenTextures();glBindTexture(GL_TEXTURE_2D,worldDepth);clampTexture(GL_NEAREST);
        glTexImage2D(GL_TEXTURE_2D,0,GL_DEPTH_COMPONENT24,W,H,0,GL_DEPTH_COMPONENT,GL_UNSIGNED_INT,0L);
        int n=48; float[] verts=new float[n*n*6*3];int at=0;
        for(int j=0;j<n;j++)for(int i=0;i<n;i++)for(int corner:new int[]{0,1,2,0,2,3}){
            float x=(2f*(i+(corner==1||corner==2?1:0))/n-1)*1.16f;
            float y=(2f*(j+(corner>=2?1:0))/n-1)*1.16f;
            verts[at++]=x;verts[at++]=y;verts[at++]=WardGeometry.gridEdge(x,y);
        }
        grid=glGenVertexArrays();glBindVertexArray(grid);glBindBuffer(GL_ARRAY_BUFFER,glGenBuffers());
        glBufferData(GL_ARRAY_BUFFER,verts,GL_STATIC_DRAW);glVertexAttribPointer(0,3,GL_FLOAT,false,12,0L);
        glEnableVertexAttribArray(0);glBindVertexArray(0);count=verts.length/3;
        scene=glGenLists(1);glNewList(scene,GL_COMPILE);
        for(int z=0;z<13;z++)for(int x=-2;x<=2;x++){
            block(x-.5,-1,z-.63,1,1,1,planks,.62,.47,.55);
            if(z==0||Math.abs(x)==2)block(x-.5,-2,z-.63,1,1,1,stone,.56,.48,.62);
        }
        for(int z=2;z<12;z+=4)for(int x:new int[]{-2,2})block(x-.10,-.02,z-.15,.22,1.1,.24,bark,.48,.38,.47);
        for(int x=-24;x<25;x++)for(int z=-28;z<-14;z+=2){
            int top=-5+(int)(2.4*Math.sin(x*.23+z*.13)+2.1*Math.cos(z*.41)+1.5*Math.sin(x*.61));
            for(int y=-9;y<top;y+=2)block(x,y,z,1,2,2,stone,.36,.28,.49);
        }
        glEndList();
    }
    static final int[][] sides={{4,5,6,7},{1,0,3,2},{0,4,7,3},{5,1,2,6},{3,7,6,2},{0,1,5,4}};
    static void block(double x,double y,double z,double w,double h,double d,int texture,double r,double g,double b){
        if(texture>0){glEnable(GL_TEXTURE_2D);glBindTexture(GL_TEXTURE_2D,texture);}else glDisable(GL_TEXTURE_2D);
        double[][] corners={{x,y,z},{x+w,y,z},{x+w,y+h,z},{x,y+h,z},{x,y,z+d},{x+w,y,z+d},{x+w,y+h,z+d},{x,y+h,z+d}};
        double[] shade={.75,.62,.65,.88,1,.44};glBegin(GL_QUADS);
        for(int i=0;i<6;i++){glColor3d(r*shade[i],g*shade[i],b*shade[i]);
            for(int j=0;j<4;j++){var p=corners[sides[i][j]];glTexCoord2f(j==1||j==2?1:0,j>=2?0:1);glVertex3d(p[0],p[1],p[2]);}}
        glEnd();
    }
    static void caster(WardPose pose) {
        double lift=pose.brace();
        for(int side:new int[]{-1,1}){
            glPushMatrix();glTranslated(side*.16,.80,0);glRotated(side*7.45*lift,0,0,1);glTranslated(-side*.16,-.80,0);
            block(side*.16-.115,.01,-.11,.23,.79,.24,wool,.25,.17,.30);
            block(side*.16-.12,.24,-.13,.24,.08,.28,steel,.65,.51,.74);
            block(side*.16-.12,.01,-.17,.24,.19,.32,bark,.49,.36,.42);
            glPopMatrix();
            glPushMatrix();glTranslated(side*.18,.8,.07);glRotated(side*(13+15*lift),0,0,1);glRotated(-11*lift,1,0,0);
            block(-.125,-.33,-.13,.25,.45,.29,wool,.63,.10,.23);glPopMatrix();
        }
        block(-.27,.70,-.15,.54,.73,.31,wool,.70,.095,.18);
        block(-.20,.84,.16,.40,.51,.026,wool,.21,.17,.27);
        for(int s:new int[]{-1,1})for(int i=0;i<4;i++)
            block(s*(.035+.037*i)-.017,1.0+i*.036,.19,.039,.045,.012,steel,.80,.70,.83);
        block(-.24,.80,-.145,.48,.065,.33,bark,.41,.28,.33);
        block(-.19,1.40,-.19,.38,.43,.38,wool,.87,.65,.54);
        block(-.21,1.53,-.20,.42,.33,.42,hair,.96,.85,.94);
        for(int i=0;i<7;i++)block(-.208+i*.059,1.48+Math.sin(i*2.45)*.03,.185,.058,.095,.037,hair,.84,.72,.82);
        glPushMatrix();glTranslated(-.34,1.34,0);glRotated(16+102*lift-11.46*pose.pressure(),1,0,0);
        block(-.105,-.52,-.10,.21,.56,.22,wool,.83,.14,.25);
        block(-.103,-.65,-.10,.206,.17,.216,wool,.95,.77,.70);glPopMatrix();
        block(.255,.76,-.06,.19,.62,.22,wool,.65,.11,.18);
        block(.26,.66,-.06,.18,.13,.20,wool,.83,.65,.57);
        block(.30,.64,-.34,.045,.055,.49,0,.80,.53,.21);
    }
    static void orient(Vec3 from, Vec3 to){
        Vec3 d=to.subtract(from).normalize();
        var rot=new Quaternionf().rotationTo(0,1,0,(float)d.x,(float)d.y,(float)d.z);
        glTranslated(from.x,from.y,from.z);glMultMatrixf(new Matrix4f().rotation(rot).get(new float[16]));
    }
    static void hands(WardPose pose) {
        double b=pose.brace();
        glClear(GL_DEPTH_BUFFER_BIT);glMatrixMode(GL_MODELVIEW);glLoadIdentity();
        if(b>.001){
            var elbow=pose.elbow(1);var palm=pose.palm(1);double length=elbow.distanceTo(palm);
            glPushMatrix();orient(elbow,palm);
            block(-.081,0,-.081,.162,length*.73,.162,wool,.74,.11,.22);
            block(-.082,length*.73,-.082,.164,.055,.164,steel,.68,.50,.64);
            block(-.081,length*.73+.055,-.081,.162,length*.27-.055,.162,wool,1,.82,.72);glPopMatrix();
        }
        glPushMatrix();glTranslated(.09*b,-.14*b,.035*b);glRotated(-9*b+3*pose.pressure(),0,0,1);
        glPushMatrix();glTranslated(.38,-.48,-.55);glRotated(22,1,0,1);
        block(-.071,-.09,-.08,.142,.33,.15,wool,.90,.68,.59);glPopMatrix();
        glEnable(GL_BLEND);glBlendFunc(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA);glEnable(GL_TEXTURE_2D);glBindTexture(GL_TEXTURE_2D,staff);
        glColor4f(1,.90f,.97f,1);glBegin(GL_QUADS);
        glTexCoord2f(0,1);glVertex3d(.22,-.51,-.62);glTexCoord2f(1,1);glVertex3d(.60,-.51,-.62);
        glTexCoord2f(1,0);glVertex3d(.60,-.13,-.62);glTexCoord2f(0,0);glVertex3d(.22,-.13,-.62);glEnd();
        glDisable(GL_BLEND);glPopMatrix();
    }
    static void sky(){
        glDisable(GL_DEPTH_TEST);glDisable(GL_TEXTURE_2D);glMatrixMode(GL_PROJECTION);glLoadIdentity();glMatrixMode(GL_MODELVIEW);glLoadIdentity();
        glBegin(GL_QUADS);glColor3f(.12f,.075f,.18f);glVertex2f(-1,-1);glVertex2f(1,-1);
        glColor3f(.029f,.025f,.073f);glVertex2f(1,1);glVertex2f(-1,1);glEnd();
        var rng=new Random(717);glPointSize(1.2f);glBegin(GL_POINTS);
        for(int i=0;i<198;i++){float x=rng.nextFloat()*2-1,y=rng.nextFloat()*1.7f-.65f,k=.19f+rng.nextFloat()*.28f;
            glColor3f(k*.92f,k*.83f,k);glVertex2f(x,y);}
        glEnd();glEnable(GL_DEPTH_TEST);
    }
    static void spear(double time) {
        if(time<HIT-15||time>HIT+15)return;
        Vec3 axis=normal.add(across.scale(.95)).add(up.scale(.46)).normalize();
        double dt=time-HIT;
        Vec3 tip=dt< -1 ? outer.add(axis.scale((-1-dt)*.60))
                : dt<0 ? outer.lerp(hit,dt+1)
                : hit.add(axis.scale(dt*.10)).add(0,-.012*dt*dt,0);
        glPushMatrix();glTranslated(tip.x,tip.y,tip.z);
        var rotation=new Quaternionf().rotationTo(0,0,-1,(float)axis.x,(float)axis.y,(float)axis.z);
        glMultMatrixf(new Matrix4f().rotation(rotation).get(new float[16]));
        block(-.027,-.025,-1.25,.054,.05,1.14,0,.31,.82,.80);
        block(-.108,-.033,-.34,.216,.066,.075,0,.57,.95,.89);
        for(int i=-1;i<=1;i++)block(i*.087-.02,-.025,-.30,.04,.05,.29,0,.65,.98,.89);glPopMatrix();
    }
    static void chips(double age,WardPose pose){
        for(var chip:WardChip.PIECES){
            var pos=chip.site(origin,normal);double lift=chip.lift(age,pose.brace());
            if(lift<.025 || Math.abs(pos.x)>2.5 || pos.z<-.63)continue;
            double s=chip.size()*WardGeometry.ease(lift,0,.25);
            glPushMatrix();glTranslated(pos.x,lift,pos.z);glRotated(Math.toDegrees(chip.yaw(age)),0,1,0);
            glRotated(Math.toDegrees(chip.tilt(age)),0,0,1);
            block(-.7*s,-.335*s,-.5*s,1.4*s,.67*s,s,planks,.69,.58,.70);glPopMatrix();
        }
    }
    static void illumination(Vec3 eye,Matrix4f clip,WardPose pose){
        if(pose.brace()<.002)return;
        glBindTexture(GL_TEXTURE_2D,worldDepth);glCopyTexSubImage2D(GL_TEXTURE_2D,0,0,0,0,0,W,H);
        glUseProgram(lightProgram);
        glUniform1i(glGetUniformLocation(lightProgram,"WorldDepth"),0);
        glUniformMatrix4fv(glGetUniformLocation(lightProgram,"ClipToWorld"),false,new Matrix4f(clip).invert().get(new float[16]));
        var lamp=origin.add(normal.scale(1.65)).subtract(eye);
        glUniform3f(glGetUniformLocation(lightProgram,"Lamp"),(float)lamp.x,(float)lamp.y,(float)lamp.z);
        glUniform3f(glGetUniformLocation(lightProgram,"Facing"),(float)normal.x,(float)normal.y,(float)normal.z);
        glUniform2f(glGetUniformLocation(lightProgram,"Energy"),(float)pose.brace(),(float)pose.flash());
        glDisable(GL_DEPTH_TEST);glDepthMask(false);glEnable(GL_BLEND);glBlendFunc(GL_ONE,GL_ONE);
        glBindVertexArray(grid);glDrawArrays(GL_TRIANGLES,0,count);glBindVertexArray(0);
        glEnable(GL_DEPTH_TEST);glDepthMask(true);glDisable(GL_BLEND);glUseProgram(0);
    }
    static WardFrame frame(double age) {
        int mask=age>=HIT?1:127;boolean released=age>=RELEASE;
        List<Integer> ticks=age>=HIT?List.of(-1,HIT+10,HIT+8,HIT+6,HIT+4,HIT+2,HIT):Collections.nCopies(7,-1);
        var uv=new ArrayList<Vec3>();
        for(int i=0;i<7;i++)uv.add(new Vec3(hitX/WardGeometry.FULL_RADIUS,hitY/WardGeometry.FULL_RADIUS,0));
        return new WardFrame(owner,origin,normal,0,released?RELEASE:(long)age,mask,ticks,uv,
                age>=HIT?HIT:-1000,hit,age>=HIT?0:-1,released);
    }
    static void render(int shot,double age){
        var f=frame(age);var pose=WardPose.at(f,age);
        Vec3 eye=eyeOfCaster, dir=normal;double fov=pose.fov(74,true,1),roll=0;
        if(shot==0){
            var rear=WardPose.rear(eyeOfCaster,normal,1,4.05+.13*pose.pressure());
            eye=eyeOfCaster.subtract(normal.scale(4)).lerp(rear.eye(),pose.cast());
            dir=normal.lerp(rear.look(),pose.cast()).normalize();
            fov=pose.fov(70,false,1);roll=.72*pose.pressure();
        } else if(shot==1){
            eye=new Vec3(10.4,3.75,-.65);dir=new Vec3(0,2.45,-1.87).subtract(eye).normalize();fov=45;
        } else roll=.90*pose.pressure();
        if(shot!=1)dir=dir.add(WardGeometry.across(dir).cross(dir).scale(Math.toRadians((shot==0?1:1.35)*pose.pressure()))).normalize();
        Vec3 target=eye.add(dir);
        var proj=new Matrix4f().perspective((float)Math.toRadians(fov),(float)W/H,.06f,100f);
        var view=new Matrix4f().lookAt((float)eye.x,(float)eye.y,(float)eye.z,(float)target.x,(float)target.y,(float)target.z,0,1,0);
        var rot=new Matrix4f().lookAt(0,0,0,(float)dir.x,(float)dir.y,(float)dir.z,0,1,0);
        if(roll!=0){view.rotateLocalZ((float)Math.toRadians(roll));rot.rotateLocalZ((float)Math.toRadians(roll));}
        var clip=proj.mul(rot,new Matrix4f());
        glUseProgram(0);glDisable(GL_BLEND);glDepthMask(true);glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);sky();
        glMatrixMode(GL_PROJECTION);glLoadMatrixf(proj.get(new float[16]));glMatrixMode(GL_MODELVIEW);glLoadMatrixf(view.get(new float[16]));
        glCallList(scene);if(shot<2)caster(pose);spear(age);chips(age,pose);illumination(eye,clip,pose);
        var surfaces=new ArrayList<WardSurface>();WardSurface.collect(surfaces,f,origin,normal,1,eye,age,shot==2);
        surfaces.sort(WardSurface.PAINTER_ORDER);
        drawSurfaces(surfaces,clip);
        if(shot==2)hands(pose);
        if(glGetError()!=GL_NO_ERROR)throw new IllegalStateException("Invalid draw");
        pixels.clear();glReadPixels(0,0,W,H,GL_RGB,GL_UNSIGNED_BYTE,pixels);
    }
    static void drawSurfaces(List<WardSurface> surfaces,Matrix4f clip) {
        glUseProgram(program);glUniformMatrix4fv(uniform("WorldToClip"),false,clip.get(new float[16]));
        glBindTexture(GL_TEXTURE_2D,corolla);glUniform1i(uniform("Corolla"),0);
        glEnable(GL_BLEND);glBlendFunc(GL_ONE,GL_ONE_MINUS_SRC_ALPHA);glDepthMask(false);glBindVertexArray(grid);
        for(var s:surfaces){
            vector("Center",s.center());vector("Across",s.across());vector("Up",s.up());vector("Facing",s.normal());
            glUniform4f(uniform("Surface"),s.radius(),s.bow(),s.layer(),s.cosine());
            glUniform4f(uniform("Motion"),s.clock(),s.rupture(),s.strike(),s.opacity());
            glUniform3f(uniform("Contact"),s.hitX(),s.hitY(),s.hitStrength());
            glUniform3f(uniform("Bloom"),s.age(),s.open(),s.firstPerson());glDrawArrays(GL_TRIANGLES,0,count);
        }
        glBindVertexArray(0);glUseProgram(0);glDepthMask(true);glDisable(GL_BLEND);
    }
    static void measureLayers() {
        double age=48;
        Vec3 dir=across.scale(-.94).add(normal.scale(-.34)).normalize();
        Vec3 eye=WardGeometry.axisOrigin(origin,normal).add(normal.scale(2.3)).subtract(dir.scale(14));
        var clip=new Matrix4f().ortho(-5.6f*W/H,5.6f*W/H,-5.6f,5.6f,.1f,40f)
                .lookAt(0,0,0,(float)dir.x,(float)dir.y,(float)dir.z,(float)up.x,(float)up.y,(float)up.z);
        var surfaces=new ArrayList<WardSurface>();
        WardSurface.collect(surfaces,frame(age),origin,normal,1,eye,age,false);
        surfaces.sort(WardSurface.PAINTER_ORDER);
        for(int i=-1;i<WardGeometry.LAYERS;i++) {
            int layer=i;
            glClearColor(0,0,0,1);glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
            drawSurfaces(surfaces.stream().filter(s->layer<0 ? s.layer()<7 : s.layer()==WardSurface.SHEETS+layer).toList(),clip);
            pixels.clear();glReadPixels(0,0,W,H,GL_RGB,GL_UNSIGNED_BYTE,pixels);
            int xmin=W,xmax=-1,ymin=H,ymax=-1;
            for(int y=0;y<H;y++)for(int x=0;x<W;x++){
                int at=3*(y*W+x);
                int light=Math.max(Byte.toUnsignedInt(pixels.get(at)),Byte.toUnsignedInt(pixels.get(at+2)));
                if(light<80)continue;
                xmin=Math.min(xmin,x);xmax=Math.max(xmax,x);ymin=Math.min(ymin,y);ymax=Math.max(ymax,y);
            }
            if(xmax<xmin || ymax<ymin)throw new IllegalStateException("No visible surface "+layer);
            System.out.printf("%s %d x %d px%n",layer<0?"corolla":"layer "+(layer+1),xmax-xmin+1,ymax-ymin+1);
        }
        if(glGetError()!=GL_NO_ERROR)throw new IllegalStateException("Invalid layer measurement");
    }
    public static void main(String[] args) throws Exception {
        Path stage=Path.of(args[0]);setup(Path.of(args[2]),Path.of(args[1]));
        if(args.length==4 && args[3].equals("measure")){
            measureLayers();glfwTerminate();return;
        }
        byte[] bytes=new byte[W*H*3];
        for(int shot=0;shot<3;shot++){
            int still=shot==2?(HIT+3)*3:156;
            if(args.length==4 && args[3].equals("stills")){
                for(int frame:new int[]{27,54,72,93,129,still}){
                    render(shot,frame*20.0/FPS-4);pixels.get(0,bytes);
                    Files.write(stage.resolve("phase-"+shot+"-"+frame+".rgb"),bytes);
                }
                Files.write(stage.resolve("view-"+shot+".rgb"),bytes);continue;
            }
            var ff=new ProcessBuilder("ffmpeg","-nostdin","-loglevel","error","-y","-f","rawvideo","-pixel_format","rgb24",
                    "-video_size",W+"x"+H,"-framerate",Integer.toString(FPS),"-i","pipe:0","-vf","vflip","-c:v","libx264","-threads","3",
                    "-crf","18","-pix_fmt","yuv420p",stage.resolve("shot-"+shot+".mp4").toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
            try(var out=new BufferedOutputStream(ff.getOutputStream())){
                for(int frame=0;frame<FRAMES;frame++){
                    render(shot,frame*20.0/FPS-4);pixels.get(0,bytes);out.write(bytes);
                    if(frame==still)Files.write(stage.resolve("view-"+shot+".rgb"),bytes);
                }
            }
            if(ff.waitFor()!=0)throw new IOException("FFmpeg did not finish shot "+shot);
        }
        glfwTerminate();
    }
}
