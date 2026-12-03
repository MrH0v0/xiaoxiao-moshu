package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.cleavetime.CleaveTime;
import dev.cleavetime.net.SpellNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

@EventBusSubscriber(modid = "cleavetime", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class StaffHandRenderer {
    @SubscribeEvent
    public static void register(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            @Override
            public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm,
                    ItemStack item, float partialTick, float equipProgress, float swingProgress) {
                StaffControls.transformStaff(pose, arm);
                ExplosionCaster.grip(pose,player,arm,partialTick);
                var ward=RhoAiasEffects.stance(player,partialTick);
                if(arm==player.getMainArm() && ward!=null){
                    double hand=arm==HumanoidArm.RIGHT ? 1 : -1;
                    pose.translate(hand*.09*ward.brace(),-.14*ward.brace(),.035*ward.brace());
                    pose.mulPose(Axis.ZP.rotationDegrees((float)(hand*(-9*ward.brace()+3*ward.pressure()))));
                }
                if (arm == player.getMainArm()) rewindGrip(pose,arm,partialTick);
                return false;
            }
        }, CleaveTime.STAFF.get());
    }

    private static void rewindGrip(PoseStack pose,HumanoidArm arm,float partial) {
        SpellNet.State state=SpellNet.clientState();
        if (!state.timeMode() || !StaffControls.available(Minecraft.getInstance())) return;
        float side=arm==HumanoidArm.RIGHT?1:-1;
        double age=TemporalEffects.releaseAge();
        double lift=0, drive=0;
        if (age>=0 && age<13) {
            // The first rendered hand has already left the held pose. A short follow-through
            // goes past neutral before it recovers. This stroke never rotates the player's aim.
            double recover=1-RitualFrame.smooth((age-3)/10);
            drive=(.68+.32*RitualFrame.smooth(age/2.1))*recover;
        } else if (state.phase()==SpellNet.Phase.CHARGING || state.phase()==SpellNet.Phase.READY) {
            lift=state.phase()==SpellNet.Phase.READY?1:RitualFrame.smooth((state.ticks()+partial)/100.0);
        } else if (state.phase()==SpellNet.Phase.CANCELLED) {
            return;
        }
        if (lift==0 && drive==0) return;
        pose.translate(side*(-.095*lift-.29*drive),.105*lift-.16*drive,-.065*lift-.22*drive);
        pose.translate(side*.56,-.52,-.72);
        pose.mulPose(Axis.ZP.rotationDegrees((float)(side*(-12*lift+28*drive))));
        pose.mulPose(Axis.XP.rotationDegrees((float)(-11*lift+28*drive)));
        pose.translate(-side*.56,.52,.72);
    }
}
