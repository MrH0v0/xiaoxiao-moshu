package dev.cleavetime.mixin;

import dev.cleavetime.vault.VaultGesture;
import dev.cleavetime.vault.VaultTraits;
import dev.cleavetime.vault.VaultTreasure;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vanilla and NeoForge reset the swing meter at different points inside attack. */
@Mixin(Player.class)
abstract class VaultAttackMixin {
    @Unique private VaultTreasure cleavetime$blade;
    @Unique private float cleavetime$before;

    @Inject(method="attack",at=@At("HEAD"))
    private void cleavetime$beginStrike(Entity target,CallbackInfo ci) {
        cleavetime$blade=null;
        if ((Object)this instanceof ServerPlayer p && target instanceof LivingEntity e
                && p.getAttackStrengthScale(.5F)>.9F) {
            cleavetime$blade=VaultTreasure.of(p.getMainHandItem());
            if (cleavetime$blade!=null) VaultGesture.move(p,VaultGesture.Kind.STRIKE,cleavetime$blade);
            cleavetime$before=e.getHealth()+e.getAbsorptionAmount();
        }
    }

    @Inject(method="attack",at=@At("RETURN"))
    private void cleavetime$endStrike(Entity target,CallbackInfo ci) {
        var blade=cleavetime$blade;
        cleavetime$blade=null;
        if (blade!=null && target instanceof LivingEntity e && e.getHealth()+e.getAbsorptionAmount()<cleavetime$before) {
            var player=(ServerPlayer)(Object)this;
            VaultGesture.contact(player,e,blade);
            VaultTraits.melee(blade,player,e);
        }
    }
}
