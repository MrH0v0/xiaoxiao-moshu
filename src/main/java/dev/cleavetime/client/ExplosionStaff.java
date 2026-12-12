package dev.cleavetime.client;

import dev.cleavetime.explosion.ExplosionView.Resonance;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static dev.cleavetime.client.ProjectedRelic.blend;

/** A block model in grip space. +X points through the jewel toward the target. */
final class ExplosionStaff {
    static final int WOOD=1, BRASS=2, CLOTH=3, RUBY=4, INLAY=5;
    static final Vec3 ORB=new Vec3(.05,.752,0);

    interface Surface {
        void face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int material,int color);
    }

    // One empty voxel around the carving for neighbour checks. The grid is discarded
    // once the exposed faces have been baked into the projection mesh.
    private static final int X=12, Y=52, Z=6;
    private final byte[][][] blocks=new byte[22][122][12];
    private void box(int material,int x0,int x1,int y0,int y1,int halfDepth) {
        for(int x=x0;x<x1;x++)for(int y=y0;y<y1;y++)for(int z=-halfDepth;z<halfDepth;z++)
            blocks[x+X][y+Y][z+Z]=(byte)material;
    }
    private void carve() {
        box(WOOD,-2,2,-51,-48,2);
        box(WOOD,-3,3,-48,35,3);
        box(BRASS,-4,4,-47,-45,4);
        // Thin wrap on the same six-pixel core, with a one-pixel lip at either end.
        box(CLOTH,-3,3,-13,14,3);
        box(BRASS,-4,4,-14,-13,4);
        box(BRASS,-4,4,14,15,4);
        box(BRASS,-4,4,27,29,4);
        box(BRASS,-4,4,31,33,4);

        // Stepped heel, twin ferrules, then the arch behind the stone.
        box(WOOD,-5,3,34,36,3);
        box(BRASS,-8,1,36,38,4);
        box(WOOD,-9,-4,38,40,3);
        box(BRASS,-11,-4,40,42,3);
        box(WOOD,-11,-7,42,54,2);
        box(WOOD,-10,-6,54,57,2);
        box(WOOD,-8,-4,57,60,2);
        box(WOOD,-6,1,59,62,2);
        box(WOOD,1,5,58,61,2);
        box(WOOD,4,7,57,59,2);
        box(WOOD,3,7,59,63,2);
        box(WOOD,2,7,63,66,2);
        box(WOOD,0,6,66,68,2);
    }

    private static final int[] BARK={0x502333,0x6d3129,0x884028,0x9f502b,0xb86632,0xd58045,0xf1a35b};
    private static final int[] GOLD={0x893420,0xbe5f1f,0xe59129,0xffbf39,0xffdc66,0xfff2a2,0xffffdf};
    private static final int[] LINEN={0x997664,0xc3a38a,0xdac6aa,0xf2e2c5,0xfff4db};
    private static final int[] STONE={0x730e37,0xa10a2d,0xd5102e,0xf7252a,0xff5022,0xff9436,0xffb69b,0xfffce5};
    private static final String[] FACETS={
        "001111100","012662210","126772321","126723331","123333331",
        "133444431","124555431","012333210","001122100"
    };
    // A dark channel cut into all four sides between the binding and the neck.
    private static final String[] MARK={"..##..","..##..",".#..#.","#....#",".#..#.","..##..",
                                        "..##..",".#..#.",".#..#.","..##..","..##.."};

    private static final String[] SEAL={".##.","....",".##.","#..#","#..#",".##.","....",".##."};
    private static boolean engraved(int x,int y,int z,int axis) {
        if(axis==1)return false;
        if(y>=16 && y<27)return MARK[y-16].charAt(axis==0?z+3:x+3)=='#';
        if(y>=44 && y<52)return SEAL[y-44].charAt(axis==0?z+2:x+11)=='#';
        return false;
    }

    private static int paint(int m,int x,int y,int z,int axis,int sign) {
        int u=axis==0?z:x;
        boolean top=axis==1 && sign>0, bottom=axis==1 && sign<0;
        int light=top?2:bottom?-2:axis==0?0:-1;
        if(m==RUBY) {
            if(top || bottom)return top?0xf44737:0x980731;
            // Keep one broad specular highlight when two adjacent faces are visible.
            int col=sign<0?u+4:4-u;
            if(axis==2 && y>0)return STONE[y>=3 || Math.abs(u)>2?1:y==1?3:2];
            return STONE[FACETS[4-y].charAt(col)-'0'];
        }
        if(m==CLOTH) {
            // The seam climbs five pixels every half-turn around the square grip.
            int around=axis==0?(sign<0?z+3:14-z):(sign<0?20-x:x+9);
            int wrap=Math.floorMod(y+around*5/12,5);
            return LINEN[Math.clamp((wrap==0?1:wrap==1?4:3)+light,1,4)];
        }
        if(m==BRASS) {
            int glint=switch(Math.floorMod(u-y,8)) {
                case 0 -> 2;
                case 1,7 -> 1;
                case 4 -> -1;
                default -> 0;
            };
            return GOLD[Math.clamp(3+light+glint+Math.floorMod(y,2),0,6)];
        }
        if(m==INLAY && y<44)return 0x51212a;
        if(y==67 && top)return (x==0 || x==3 || Math.abs(z+.5)==1.5)?0xcb7338:0xf5ad61;
        int grain=Math.floorMod(19*u+7*Math.floorDiv(y+u*3,8),13);
        return BARK[Math.clamp(3+light+(grain<=2?-1:grain>=10?1:0),0,6)];
    }

    static int illuminate(Resonance r,int m,int base,double y) {
        if(r==Resonance.IDLE || y<-.12)return base;
        double level=r.heat(y), beat=r.beat(y), flash=r.flash();
        double pulse=level*(.26+.74*beat);
        return switch(m) {
            case INLAY -> blend(base,blend(0xff3713,0xfff6a2,pulse+flash),1.7*level+flash);
            case CLOTH -> base==LINEN[1]
                    ? blend(base,blend(0xff4916,0xffde42,beat),.78*level+flash)
                    : blend(base,0xffc454,.42*pulse+.46*flash);
            case BRASS -> blend(blend(base,0xff6e1c,.49*level),0xfffdd6,.78*pulse+.84*flash);
            case RUBY -> blend(blend(base,0xff5717,.34*level),0xffffd5,.35*pulse+.94*flash);
            default -> blend(base,0xff6627,.33*pulse+.42*flash);
        };
    }

    static Matrix4f rubyBasis(Matrix4f basis,Resonance r) {
        if(r.spin()==0 || r.spin()==2*Math.PI)return basis;
        return new Matrix4f(basis).translate((float)ORB.x,(float)ORB.y,0).rotateY((float)r.spin())
                .translate((float)-ORB.x,(float)-ORB.y,0);
    }

    interface Pixel {
        void draw(Matrix4f transform,int color,double gleam);
    }
    // Four small streams of blocks close into the ruby on the first three release ticks.
    static void orbit(Matrix4f basis,Resonance r,Pixel pixel) {
        if(r.orbit()<.01)return;
        double radius=(.194-.026*r.beat(ORB.y))*r.orbit();
        var m=new Matrix4f();
        for(int i=0;i<4;i++)for(int j=0;j<3;j++){
            double a=.5*Math.PI*i+r.cycles()*1.7-.14*j;
            m.set(basis).translate((float)(ORB.x+.05*r.orbit()*Math.sin(a)),
                    (float)(ORB.y+radius*Math.cos(a)),(float)(radius*Math.sin(a)))
                    .rotateX((float)a).scale((float)((.037-.011*j)*r.orbit()));
            pixel.draw(m,j==0?0xfff9bc:j==1?0xff9d24:0xff380f,.6);
        }
    }

    private int at(int axis,int plane,int row,int col) {
        return switch(axis) {
            case 0 -> blocks[plane][col][row];
            case 1 -> blocks[row][plane][col];
            default -> blocks[row][col][plane];
        };
    }
    private static Vec3 corner(int axis,int plane,int row,int col,boolean gem) {
        int x=(axis==0?plane:row)-X;
        int y=(axis==1?plane:col)-Y;
        int z=(axis==2?plane:axis==0?row:col)-Z;
        if(gem)return ORB.add((x-.5)*.018,(y-.5)*.018,(z-.5)*.018);
        return new Vec3(x*.016,y*.016,z*.016);
    }
    private void bake(Surface sink,boolean gem) {
        int[] lengths={blocks.length,blocks[0].length,blocks[0][0].length};
        for(int axis=0;axis<3;axis++)for(int sign=-1;sign<=1;sign+=2) {
            int rows=lengths[axis==0?2:0], cols=lengths[axis==1?2:1];
            for(int plane=1;plane<lengths[axis]-1;plane++)for(int row=1;row<rows-1;row++){
                // Coalesce matching pixels vertically on the sides and across each cap.
                int start=1,prev=0,tint=0;
                for(int col=1;col<cols;col++){
                    int m=at(axis,plane,row,col);
                    if(m!=0 && at(axis,plane+sign,row,col)!=0)m=0;
                    int x=(axis==0?plane:row)-X;
                    int y=(axis==1?plane:col)-Y;
                    int z=(axis==2?plane:axis==0?row:col)-Z;
                    if(m==WOOD && engraved(x,y,z,axis))m=INLAY;
                    int color=m==0?0:paint(m,x,y,z,axis,sign);
                    if(m==prev && color==tint)continue;
                    if(prev!=0){
                        int edge=sign>0?plane+1:plane;
                        sink.face(corner(axis,edge,row,start,gem),corner(axis,edge,row,col,gem),
                                corner(axis,edge,row+1,col,gem),corner(axis,edge,row+1,start,gem),prev,tint);
                    }
                    start=col;prev=m;tint=color;
                }
            }
        }
    }
    static void build(Surface sink) {
        var staff=new ExplosionStaff();
        staff.carve();
        staff.bake(sink,false);
        var stone=new ExplosionStaff();
        for(int x=-4;x<=4;x++)for(int y=-4;y<=4;y++)for(int z=-4;z<=4;z++){
            int a=Math.abs(x),b=Math.abs(y),c=Math.abs(z);
            if(a+b<=6 && b+c<=6 && c+a<=6 && a+b+c<=9)stone.blocks[x+X][y+Y][z+Z]=RUBY;
        }
        stone.bake(sink,true);
    }
}
