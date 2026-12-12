package dev.cleavetime.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.time.HourTrace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** The owner's memory of home. One world-only GPU copy, before hands and HUD, never read back or transmitted. */
final class HomeView extends AbstractTexture {
    private static final ResourceLocation IMAGE = CleaveTime.id("dynamic/homecoming");
    private static final RenderType WINDOW = RenderType.entityTranslucentEmissive(IMAGE,false);
    private static HourTrace lastMark;
    private static boolean ready;

    @Override public void load(ResourceManager resources) {
        // Filled directly from the current world's color attachment.
    }

    static void forget(Minecraft mc) {
        if (ready) mc.getTextureManager().release(IMAGE);
        ready=false;
        lastMark=null;
    }

    static void remember(Minecraft mc, HourTrace mark, double age) {
        if (lastMark==mark) return;
        forget(mc);
        lastMark=mark;
        var target=mc.getMainRenderTarget();
        int size=Math.min(2048,Math.min(target.viewWidth,target.viewHeight));
        if (mc.screen!=null || mc.getOverlay()!=null || mc.getCameraEntity()!=mc.player
                || age>10 || size<2 || mc.player.distanceToSqr(mark.path().getFirst())>9) return;
        int read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int texture=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            var image=new HomeView();
            mc.getTextureManager().register(IMAGE,image);
            image.bind();
            image.setFilter(false,false);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,target.frameBufferId);
            GL11.glCopyTexImage2D(GL11.GL_TEXTURE_2D,0,GL11.GL_RGB8,
                    (target.viewWidth-size)/2,(target.viewHeight-size)/2,size,size,0);
            ready=true;
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
            GlStateManager._bindTexture(texture);
        }
    }

    static boolean draw(Minecraft mc, Matrix4f pose, Vec3 center, Vec3 right, Vec3 front, double r, double fade) {
        if (!ready || r<.03 || fade<=0 || center.dot(front)>0) return false;
        var batch=mc.renderBuffers().bufferSource();
        var vertex=batch.getBuffer(WINDOW);
        // A shallow, clamped parallax offset keeps the remembered landscape behind the turning rim.
        double dx=.045*Math.clamp(center.dot(right)/r,-1,1);
        double dy=.045*Math.clamp(center.y/r,-1,1);
        int a=(int)(255*fade);
        for (int i=0;i<64;i++) {
            double t=i*HourBrass.TAU/64, s=(i+1)*HourBrass.TAU/64;
            corner(vertex,pose,center,right,r,0,0,dx,dy,a);
            corner(vertex,pose,center,right,r,Math.cos(t),Math.sin(t),dx,dy,a);
            corner(vertex,pose,center,right,r,Math.cos(s),Math.sin(s),dx,dy,a);
            corner(vertex,pose,center,right,r,0,0,dx,dy,a);
        }
        batch.endBatch(WINDOW);
        return true;
    }

    private static void corner(VertexConsumer out,Matrix4f pose,Vec3 center,Vec3 right,double r,
                               double x,double y,double dx,double dy,int alpha) {
        Vec3 at=center.add(right.scale(x*r)).add(0,y*r,0);
        // Both source and target are GL images with the origin at the lower left.
        out.addVertex(pose,(float)at.x,(float)at.y,(float)at.z).setColor(255,255,255,alpha)
                .setUv((float)(.5+.45*x+dx),(float)(.5+.45*y+dy))
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(0,0,1);
    }
}
