package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static java.lang.Math.*;

/** A split sapphire seal. The same rim lies flat under the relief when the spell is unbound. */
final class PhaseSeal {
    private static final int VIOLET=0x9953ff, ICE=0x64ddff, GOLD=0xffbd55;
    private static final String[] RUNES={"TRACE","E_FIRST","FLOW","E_SECOND","FOLLOW","E_FIRST","FLOW","E_SECOND"};
    private final Vec3 origin,x,y;
    private final double size,alpha,ink;
    private final HandLight light;

    static void draw(PoseStack mat,MultiBufferSource out,Vec3 origin,Vec3 right,Vec3 up,
                     double size,double alpha,double drive,double age,boolean body,boolean open) {
        new PhaseSeal(mat,out,origin,right,up,size,alpha,drive,age,body,open);
    }
    private PhaseSeal(PoseStack mat,MultiBufferSource out,Vec3 origin,Vec3 right,Vec3 up,
                      double size,double alpha,double drive,double age,boolean body,boolean open) {
        this.origin=origin;
        this.size=size*(.68+.32*alpha);this.alpha=alpha;
        ink=this.size*(body?2.3:1);
        x=right.scale(this.size);
        y=(open?up.scale(.15).add(up.cross(right).scale(.79)):up).scale(this.size);
        double turn=age*.029+.24*drive;
        // The shaded glass only covers the inscription band. Keep the centre transparent.
        var shade=out.getBuffer(RenderType.debugQuads());
        // Recede along the eye rays to keep the glass from depth-clipping its own fine strokes.
        Matrix4f glass=new Matrix4f().scaling(1.025f).mul(mat.last().pose());
        for(int i=0;i<80;i++){
            double a=i*PI/40,b=(i+1)*PI/40;
            vertex(shade,glass,at(a,.69),0x1b1346,.38);
            vertex(shade,glass,at(a,1),0x30145a,.63);
            vertex(shade,glass,at(b,1),0x30145a,.63);
            vertex(shade,glass,at(b,.69),0x1b1346,.38);
        }
        light=new HandLight(mat,out);
        for(int k=0;k<4;k++){
            double a=k*PI/2;
            arc(a+.047,a+PI/2-.047,1,.016,VIOLET,1);
            arc(a+.095,a+PI/2-.095,.946,.008,ICE,.8);
            arc(a+.047,a+PI/2-.047,.695,.011,VIOLET,.95);
            arc(a+turn,a+turn+1.10,.629,.011,ICE,.8);
            if(k%2==0){
                double tip=a+turn+1.10;
                light.star(at(tip,.629),this.size*.148,ICE,alpha);
                light.stroke(at(tip-.25,.629),at(tip,.629),0,ink*.018,ICE,alpha);
            }
            gem(a,drive);
            if(!body)for(int j=1;j<8;j++){
                double t=a+j*PI/16;
                line(at(t,.99),at(t,j==4?1.076:1.035),j==4?.012:.007,j==4?GOLD:VIOLET,.9);
            }
        }
        if(!open)blade(StaffControls.strokeAngle(),drive);
        var sink=SlashInscription.textured(out.getBuffer(SlashInscription.Texture.TYPE),mat.last().pose());
        int tint=((int)(alpha*248)<<24)|0xede0ff;
        for(int i=0;i<RUNES.length;i++){
            double t=(i+.5)*PI/4;
            if(open && sin(t)>0)continue;
            Vec3 along=open?right:x.scale(-sin(t)).add(y.scale(cos(t))).normalize();
            Vec3 down=open?up.reverse():at(t,1).subtract(origin).normalize();
            SlashInscription.stamp(sink,RUNES[i],at(t,.822).add(up.scale(open?.012:0)),
                    along,down,this.size*(open?.144:.196),tint);
        }
    }
    private void vertex(VertexConsumer out,Matrix4f matrix,Vec3 p,int color,double a){
        out.addVertex(matrix,(float)p.x,(float)p.y,(float)p.z).setColor(color|((int)(a*alpha*255)<<24));
    }
    private Vec3 at(double a,double r){return origin.add(x.scale(r*cos(a))).add(y.scale(r*sin(a)));}
    private void line(Vec3 a,Vec3 b,double width,int color,double power){
        light.stroke(a,b,ink*width,ink*width,color,power*alpha);
    }
    private void arc(double a,double b,double r,double w,int color,double power){
        int steps=(int)ceil((b-a)*r*13);
        Vec3 prev=at(a,r);
        for(int i=1;i<=steps;i++){
            Vec3 p=at(a+(b-a)*i/steps,r);
            line(prev,p,w,color,power);
            prev=p;
        }
    }
    private void gem(double a,double drive){
        Vec3 point=at(a,1.115+.067*drive),root=at(a,.64);
        for(int sign=-1;sign<=1;sign+=2){
            Vec3 side=at(a+sign*.082,.91);
            line(point,side,.014,ICE,.97);
            line(side,root,.012,VIOLET,1);
            light.stroke(side,at(a+sign*.21,1.03),ink*.013,0,VIOLET,.9*alpha);
        }
        light.stroke(at(a,.77),at(a,.91),0,ink*.033,GOLD,alpha);
        light.stroke(at(a,.91),at(a,1.026),ink*.033,0,GOLD,alpha);
        light.star(at(a,.91),size*(.18+.064*drive),GOLD,.98*alpha);
    }
    private void blade(double a,double drive){
        // Two opposed crescents leave a clear slot along the player's latest movement.
        for(int i=0;i<2;i++){
            double t=a+i*PI;
            double start=t+.22+drive*.16;
            arc(start,t+2.29,.49,.014,VIOLET,.95);
            Vec3 eye=at(start,.49);
            light.stroke(eye,at(t,.09),ink*.023,0,ICE,alpha);
            line(eye,at(t+1.40,.32),.009,ICE,.85);
            line(at(t+1.40,.32),at(t+2.29,.49),.009,VIOLET,.87);
            Vec3 flare=at(t,.60+.30*drive);
            light.stroke(origin,flare,.009*ink,.024*ink,ICE,alpha);
            light.stroke(flare,at(t,1.21+.16*drive),.021*ink,0,i==0?GOLD:ICE,alpha);
            light.star(flare,size*(i==0?.26:.13),i==0?GOLD:ICE,alpha);
        }
    }
}
