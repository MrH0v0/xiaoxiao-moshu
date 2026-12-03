package dev.cleavetime.ward;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.mixin.WardTridentAccessor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid=CleaveTime.ID)
public final class RhoAias {
    public static final double LAYER_STRENGTH = 12;
    private static final String TRIDENT_REMAINDER = "cleavetime_aias_remainder";
    private static final Map<ServerLevel, Map<UUID, RhoAias>> fields = new HashMap<>();
    private final ServerLevel level;
    private final UUID owner;
    private final long opened;
    private final double[] strength = new double[WardGeometry.LAYERS];
    private final Integer[] breaks = new Integer[WardGeometry.LAYERS];
    private final Vec3[] fractureUV = new Vec3[WardGeometry.LAYERS];
    private Vec3 origin, normal, impact = Vec3.ZERO;
    private long struck = -1000, nextEcho;
    private int mask = WardGeometry.FULL, hitLayer = -1;
    private boolean closed;

    public RhoAias(ServerPlayer player) {
        level = player.serverLevel(); owner = player.getUUID(); opened = level.getGameTime();
        Arrays.fill(strength, LAYER_STRENGTH); Arrays.fill(breaks, -1); Arrays.fill(fractureUV,Vec3.ZERO);
        fields.computeIfAbsent(level, k -> new HashMap<>()).put(owner, this);
        pose(player); broadcast();
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, .8f, .78f);
    }
    public static boolean present(ServerLevel level) { return fields.containsKey(level); }
    public static void unload(ServerLevel level) { fields.remove(level); }
    public int mask() { return mask; }
    private void pose(ServerPlayer player) {
        normal = player.getLookAngle().normalize();
        origin = player.getEyePosition().add(WardGeometry.across(normal).cross(normal).scale(.14));
    }
    public void tick(ServerPlayer player) {
        if (closed) return;
        if (mask == 0) {
            if (level.getGameTime() % 20 == 0) broadcast();
            return;
        }
        var oldOrigin = origin; var oldNormal = normal;
        pose(player);
        if (origin.distanceToSqr(oldOrigin) > .0001 || normal.dot(oldNormal) < .9999
                || level.getGameTime() % 10 == 0) broadcast();
    }
    public void close() {
        if (closed) return;
        closed = true;
        broadcast();
        detach();
    }
    private void detach() {
        var map = fields.get(level);
        if (map != null) {
            map.remove(owner, this);
            if (map.isEmpty()) fields.remove(level);
        }
    }
    public WardFrame snapshot() {
        return new WardFrame(owner, origin, normal, opened, level.getGameTime(), mask,
                List.of(breaks), List.of(fractureUV), struck, impact, hitLayer, closed);
    }
    private void broadcast() {
        var frame = snapshot();
        for (var observer : level.players())
            if (observer.position().distanceToSqr(origin) < 112 * 112 && observer.connection.hasChannel(WardFrame.TYPE))
                PacketDistributor.sendToPlayer(observer, frame);
    }

    private record Contact(RhoAias ward, int layer, double time) {}

    /** The caller supplies the exact unobstructed part of vanilla's current movement step. */
    public static boolean intercept(AbstractArrow arrow, ServerLevel level, Vec3 start, Vec3 end) {
        var map = fields.get(level);
        if (map == null) return false;
        Vec3 step = end.subtract(start);
        List<Contact> hits = new ArrayList<>();
        for (var ward : map.values()) {
            if (start.distanceToSqr(ward.origin) > Math.pow(step.length()+WardGeometry.BOUNDING_RADIUS,2)) continue;
            double age=level.getGameTime()-ward.opened, radius=WardGeometry.openRadius(age);
            Vec3 axis=WardGeometry.axisOrigin(ward.origin,ward.normal);
            for (int i = 0; i < WardGeometry.LAYERS; i++) {
                if ((ward.mask & (1 << i)) == 0) continue;
                double t = WardGeometry.crossing(axis,ward.normal,i,age,radius,start,step);
                if (Double.isFinite(t)) hits.add(new Contact(ward, i, t));
            }
        }
        if (hits.isEmpty()) return false;
        hits.sort(Comparator.comparingDouble(Contact::time));
        boolean spear = arrow instanceof ThrownTrident;
        double tridentFraction = arrow.getPersistentData().contains(TRIDENT_REMAINDER)
                ? arrow.getPersistentData().getDouble(TRIDENT_REMAINDER) : 1;
        double initial = arrow.getDeltaMovement().length() * (spear ? 4 * tridentFraction : arrow.getBaseDamage());
        double power = initial;
        var changed = new java.util.LinkedHashSet<RhoAias>();
        Contact last = null;
        for (var contact : hits) {
            var ward = contact.ward; int i = contact.layer;
            double spent = Math.min(power, ward.strength[i]);
            power -= spent; ward.strength[i] -= spent;
            ward.struck = level.getGameTime();
            ward.hitLayer = i;
            ward.impact = start.add(step.scale(contact.time));
            if (ward.strength[i] < .0001) {
                ward.mask &= ~(1 << i);
                long beat = Math.max(ward.struck, ward.nextEcho);
                ward.breaks[i] = (int)(beat - ward.opened);
                var right=WardGeometry.across(ward.normal);
                Vec3 local=ward.impact.subtract(WardGeometry.axisOrigin(ward.origin,ward.normal));
                double radius=WardGeometry.openRadius(ward.struck-ward.opened);
                var uv=WardGeometry.materialUV(local.dot(right),local.dot(right.cross(ward.normal)),radius);
                ward.fractureUV[i]=new Vec3((float)uv.x,(float)uv.y,0);
                ward.nextEcho = beat + 2;
            }
            changed.add(ward); last = contact;
            if (power < .0001) break;
        }
        for (var ward : changed) {
            ward.broadcast();
            level.playSound(null, ward.impact.x, ward.impact.y, ward.impact.z,
                    ward.strength[ward.hitLayer] == 0 ? SoundEvents.AMETHYST_BLOCK_BREAK : SoundEvents.AMETHYST_BLOCK_HIT,
                    SoundSource.PLAYERS, .9f, .72f + .09f * ward.hitLayer);
            if (ward.mask == 0) ward.detach();
        }
        if (power >= .0001) {
            if (spear) arrow.getPersistentData().putDouble(TRIDENT_REMAINDER, tridentFraction * power / initial);
            else arrow.setBaseDamage(arrow.getBaseDamage() * power / initial);
            return false;
        }
        var ward = last.ward;
        arrow.setPos(ward.impact.add(ward.normal.scale(.04)));
        if (arrow instanceof ThrownTrident trident) {
            ((WardTridentAccessor) trident).cleavetime$spent(true);
            arrow.setDeltaMovement(ward.normal.scale(.12).add(0, -.08, 0));
            arrow.hasImpulse = true;
            arrow.hurtMarked = true;
        } else {
            if (arrow.pickup == AbstractArrow.Pickup.ALLOWED) arrow.spawnAtLocation(arrow.getPickupItemStackOrigin().copy());
            arrow.discard();
        }
        return true;
    }

    @SubscribeEvent public static void tridentDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().getDirectEntity() instanceof ThrownTrident trident
                && trident.getPersistentData().contains(TRIDENT_REMAINDER))
            event.setAmount((float)(event.getAmount() * trident.getPersistentData().getDouble(TRIDENT_REMAINDER)));
    }
}
