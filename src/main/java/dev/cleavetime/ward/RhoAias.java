package dev.cleavetime.ward;

import dev.cleavetime.CleaveTime;
import dev.cleavetime.mixin.WardTridentAccessor;
import java.util.Arrays;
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
    private static final String TRIDENT_REMAINDER = "cleavetime_aias_remainder";
    private static final Map<ServerLevel, Map<UUID, RhoAias>> fields = new HashMap<>();
    private final ServerLevel level;
    private final UUID owner;
    private final long opened;
    // Index zero is nearest the caster. Each cast owns its remaining hit points.
    private final double[] strength = {100, 70, 60, 50, 40, 30, 20};
    private final Integer[] breaks = new Integer[WardGeometry.LAYERS];
    private final Vec3[] fractureUV = new Vec3[WardGeometry.LAYERS];
    private Vec3 origin, normal, impact = Vec3.ZERO;
    private long struck = -1000, nextEcho;
    private int mask = WardGeometry.FULL, hitLayer = -1;
    private boolean closed;

    public RhoAias(ServerPlayer player) {
        level = player.serverLevel(); owner = player.getUUID(); opened = level.getGameTime();
        Arrays.fill(breaks, -1); Arrays.fill(fractureUV,Vec3.ZERO);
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
    private static Contact firstContact(ServerLevel level, Vec3 start, Vec3 end) {
        var map = fields.get(level);
        if (map == null) return null;
        Vec3 step = end.subtract(start);
        Contact contact = null;
        for (var ward : map.values()) {
            if (start.distanceToSqr(ward.origin) > Math.pow(step.length()+WardGeometry.BOUNDING_RADIUS,2)) continue;
            double age=level.getGameTime()-ward.opened, radius=WardGeometry.openRadius(age);
            Vec3 axis=WardGeometry.axisOrigin(ward.origin,ward.normal);
            for (int i = 0; i < WardGeometry.LAYERS; i++) {
                if ((ward.mask & (1 << i)) == 0) continue;
                double t = WardGeometry.crossing(axis,ward.normal,i,age,radius,start,step);
                if (Double.isFinite(t) && (contact == null || t < contact.time)) contact = new Contact(ward,i,t);
            }
        }
        return contact;
    }

    /** An intervening membrane prevents the curse being pronounced. No projectile or wear. */
    public static Vec3 thrustContact(ServerLevel level, Vec3 start, Vec3 end) {
        var contact = firstContact(level, start, end);
        return contact == null ? null : start.lerp(end, contact.time);
    }

    /** A treasury projection has no arrow entity, but must still stop at the first standing layer. */
    public static Vec3 interceptProjection(ServerLevel level, Vec3 start, Vec3 end, double damage) {
        var contact = firstContact(level, start, end);
        if (contact == null) return null;
        strike(level, contact, start, end, damage);
        return contact.ward.impact;
    }

    private static void strike(ServerLevel level, Contact contact, Vec3 start, Vec3 end, double damage) {
        var ward = contact.ward;
        int i = contact.layer;
        ward.strength[i] = Math.max(0, ward.strength[i] - damage);
        ward.struck = level.getGameTime();
        ward.hitLayer = i;
        ward.impact = start.lerp(end, contact.time);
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
        ward.broadcast();
        level.playSound(null, ward.impact.x, ward.impact.y, ward.impact.z,
                ward.strength[ward.hitLayer] == 0 ? SoundEvents.AMETHYST_BLOCK_BREAK : SoundEvents.AMETHYST_BLOCK_HIT,
                SoundSource.PLAYERS, .9f, .72f + .09f * ward.hitLayer);
        if (ward.mask == 0) ward.detach();
    }

    public static boolean intercept(AbstractArrow arrow, ServerLevel level, Vec3 start, Vec3 end) {
        var contact = firstContact(level, start, end);
        if (contact == null) return false;
        strike(level, contact, start, end, impactDamage(arrow));
        var ward = contact.ward;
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

    // Base incoming damage before armor and target-specific enchantments.
    private static double impactDamage(AbstractArrow arrow) {
        if (arrow instanceof ThrownTrident) {
            var data = arrow.getPersistentData();
            return 8 * (data.contains(TRIDENT_REMAINDER) ? data.getDouble(TRIDENT_REMAINDER) : 1);
        }
        int damage = (int)Math.ceil(Math.clamp((float)arrow.getDeltaMovement().length()
                * arrow.getBaseDamage(), 0, Integer.MAX_VALUE));
        return arrow.isCritArrow() ? (double)damage + arrow.getRandom().nextInt(damage / 2 + 2) : damage;
    }

    @SubscribeEvent public static void tridentDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().getDirectEntity() instanceof ThrownTrident trident
                && trident.getPersistentData().contains(TRIDENT_REMAINDER))
            event.setAmount((float)(event.getAmount() * trident.getPersistentData().getDouble(TRIDENT_REMAINDER)));
    }
}
