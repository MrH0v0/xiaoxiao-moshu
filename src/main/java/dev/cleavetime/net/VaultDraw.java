package dev.cleavetime.net;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.vault.VaultTreasure;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import dev.cleavetime.vault.VaultGesture;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** The treasury is a view of real inventory slots. No second store and no stack on the wire. */
public record VaultDraw(int slot,ResourceLocation expected) implements CustomPacketPayload {
    static final Type<VaultDraw> TYPE = new Type<>(CleaveTime.id("vault_draw"));
    static final StreamCodec<FriendlyByteBuf,VaultDraw> CODEC = StreamCodec.of(
            (b,v) -> { b.writeByte(v.slot); b.writeResourceLocation(v.expected); },
            b -> new VaultDraw(b.readByte(),b.readResourceLocation()));
    public Type<VaultDraw> type() { return TYPE; }
    public static final int STOW=-1, OFFHAND=40;
    private static final Map<ServerPlayer,Integer> origins=new WeakHashMap<>();

    static void register(PayloadRegistrar registrar) {
        registrar.playToServer(TYPE,CODEC,(v,ctx) -> v.handle((ServerPlayer)ctx.player()));
    }

    public static List<Integer> owned(Player player) {
        var slots=new ArrayList<Integer>();
        for (int i=0;i<36;i++)
            if (VaultTreasure.of(player.getInventory().getItem(i))!=null) slots.add(i);
        if (VaultTreasure.of(player.getOffhandItem())!=null) slots.add(OFFHAND);
        return slots;
    }

    public static void request(Player player,int slot) {
        var weapon=VaultTreasure.of(slot==STOW ? player.getMainHandItem() : player.getInventory().getItem(slot));
        if (weapon!=null) PacketDistributor.sendToServer(new VaultDraw(slot,weapon.id()));
    }

    private static int free(ServerPlayer p) {
        var inv=p.getInventory();
        int preferred=origins.getOrDefault(p,-1);
        if (preferred>=0 && inv.getItem(preferred).isEmpty()) return preferred;
        for (int i=9;i<36;i++) if (inv.getItem(i).isEmpty()) return i;
        for (int i=0;i<9;i++) if (inv.getItem(i).isEmpty()) return i;
        return -1;
    }

    void handle(ServerPlayer player) {
        if (dev.cleavetime.time.HourField.stopped(player) || MoonRiver.riding(player)!=null) return;
        boolean stow=slot==STOW;
        var inv=player.getInventory();
        if (stow) {
            if (!player.isShiftKeyDown() || !player.mayBuild() || !player.isAlive() || player.isSpectator()
                    || player.containerMenu!=player.inventoryMenu) return;
        } else {
            boolean allowed=MindMenu.ownsMenu(player);
            MindMenu.close(player);
            if (!allowed || (slot!=OFFHAND && (slot<0 || slot>=36))) return;
        }
        int from=stow ? inv.selected : slot;
        var stack=inv.getItem(from);
        var weapon=VaultTreasure.of(stack);
        if (weapon==null || !weapon.id().equals(expected) || stack.getCount()!=1) return;
        int to=stow ? free(player) : inv.selected;
        if (to<0) {
            player.displayClientMessage(Component.translatable("hud.cleavetime.vault_full"),true);
            return;
        }
        if (!inv.getItem(to).isEmpty()) return;
        inv.setItem(from,ItemStack.EMPTY);
        inv.setItem(to,stack);
        if (stow) origins.remove(player); else origins.put(player,from);
        inv.setChanged();
        player.inventoryMenu.broadcastChanges();
        player.swing(InteractionHand.MAIN_HAND,true);
        player.displayClientMessage(Component.translatable(stow ? "hud.cleavetime.vault_stowed"
                : "hud.cleavetime.vault_drawn",stack.getHoverName()),true);
        var level=player.serverLevel();
        var look=player.getLookAngle();
        var right=Vec3.directionFromRotation(0,player.getYRot()+90);
        var motion=to==OFFHAND?VaultGesture.Kind.STOW_OFFHAND:stow?VaultGesture.Kind.STOW:VaultGesture.Kind.DRAW;
        VaultGesture.move(player,motion,weapon);
        var center=player.getEyePosition().add(look.scale(.96)).add(right.scale(.32)).add(0,-.23,0);
        level.playSound(null,center.x,center.y,center.z,CleaveTime.VAULT_OPEN.get(),SoundSource.PLAYERS,.46F,stow?.85F:1.25F);
    }
}
