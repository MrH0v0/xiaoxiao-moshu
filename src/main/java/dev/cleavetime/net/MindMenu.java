package dev.cleavetime.net;

import dev.cleavetime.CleaveTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** A menu is a lease on the server's world clock, shared by both pages of the same screen. */
public final class MindMenu {
    public static final int SYNC = -2, OPEN = -1, CLOSE = 0;
    private record Input(int choice) implements CustomPacketPayload {
        static final Type<Input> TYPE = new Type<>(CleaveTime.id("mind_input"));
        static final StreamCodec<FriendlyByteBuf,Input> CODEC = StreamCodec.of(
                (b,v) -> b.writeByte(v.choice), b -> new Input(b.readByte()));
        public Type<Input> type() { return TYPE; }
    }
    private record Loaded(int hour,boolean confirmed) implements CustomPacketPayload {
        static final Type<Loaded> TYPE = new Type<>(CleaveTime.id("mind_loaded"));
        static final StreamCodec<FriendlyByteBuf,Loaded> CODEC = StreamCodec.of(
                (b,v) -> { b.writeByte(v.hour); b.writeBoolean(v.confirmed); }, b -> new Loaded(b.readUnsignedByte(),b.readBoolean()));
        public Type<Loaded> type() { return TYPE; }
    }
    private record Holder(ServerLevel level, int slot) {}
    private record Clock(float previous, Map<UUID,Holder> holders) {}
    private static final Map<MinecraftServer,Clock> clocks = new WeakHashMap<>();
    private static final ThreadLocal<Boolean> settingRate=new ThreadLocal<>();
    private static int clientHour = 12;

    private MindMenu() {}
    static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Input.TYPE,Input.CODEC,(v,ctx) -> input((ServerPlayer)ctx.player(),v.choice));
        registrar.playToClient(Loaded.TYPE,Loaded.CODEC,(v,ctx) -> {
            if (!validHour(v.hour)) return;
            clientHour=v.hour;
            if (v.confirmed) ctx.player().displayClientMessage(net.minecraft.network.chat.Component.translatable("mind.cleavetime.loaded",
                    net.minecraft.network.chat.Component.translatable("mind.cleavetime.h"+v.hour)),true);
        });
    }
    public static boolean validHour(int h) { return h >= 1 && h <= 12; }
    public static int clientHour() { return clientHour; }
    static void resetClient() { clientHour=12; }
    public static void send(int choice) { PacketDistributor.sendToServer(new Input(choice)); }
    static void sync(ServerPlayer player, int hour) {
        notifyLoaded(player,hour,false);
    }
    static void notifyLoaded(ServerPlayer player,int hour,boolean confirmed) {
        if (player.connection.hasChannel(Loaded.TYPE)) PacketDistributor.sendToPlayer(player,new Loaded(hour,confirmed));
    }
    public static boolean isSettingRate() { return Boolean.TRUE.equals(settingRate.get()); }
    private static void setRate(MinecraftServer server,float value) {
        settingRate.set(true);
        try { server.tickRateManager().setTickRate(value); }
        finally { settingRate.remove(); }
    }
    private static boolean eligible(ServerPlayer p) {
        return SpellNet.canCast(p) && !dev.cleavetime.time.HourField.stopped(p) && MoonRiver.riding(p)==null;
    }
    static void input(ServerPlayer p, int choice) {
        if (choice == SYNC) { SpellNet.syncSelection(p); return; }
        if (choice == CLOSE) { close(p); return; }
        if (!eligible(p)) { close(p); return; }
        MinecraftServer server=p.serverLevel().getServer();
        Clock clock=clocks.get(server);
        if (choice == OPEN) {
            if (clock == null) {
                var rate=server.tickRateManager();
                clock=new Clock(rate.tickrate(),new HashMap<>());
                clocks.put(server,clock);
                setRate(server,clock.previous/20F);
            }
            clock.holders.putIfAbsent(p.getUUID(),new Holder(p.serverLevel(),p.getInventory().selected));
            sync(p,SpellNet.loadedHour(p));
        } else if (validHour(choice) && clock!=null && valid(p,clock.holders.get(p.getUUID()))) {
            SpellNet.loadHour(p,choice);
            close(p);
        }
    }
    private static boolean valid(ServerPlayer p,Holder holder) {
        return holder!=null && holder.level==p.serverLevel() && holder.slot==p.getInventory().selected && eligible(p);
    }
    static boolean ownsMenu(ServerPlayer p) {
        Clock clock=clocks.get(p.serverLevel().getServer());
        return clock!=null && valid(p,clock.holders.get(p.getUUID()));
    }
    static void tick(ServerPlayer p) {
        Clock clock=clocks.get(p.serverLevel().getServer());
        if (clock==null) return;
        Holder holder=clock.holders.get(p.getUUID());
        if (holder!=null && !valid(p,holder)) close(p);
    }
    public static void close(ServerPlayer p) {
        var server=p.serverLevel().getServer();
        Clock clock=clocks.get(server);
        if (clock!=null && clock.holders.remove(p.getUUID())!=null && clock.holders.isEmpty()) restore(server,clock);
    }
    static void unload(ServerLevel level) {
        var server=level.getServer();
        Clock clock=clocks.get(server);
        if (clock==null) return;
        clock.holders.values().removeIf(h -> h.level==level);
        if (clock.holders.isEmpty()) restore(server,clock);
    }
    private static void restore(MinecraftServer server,Clock clock) {
        clocks.remove(server);
        setRate(server,clock.previous);
        // A close packet can run during the slow tick's sleep. Discard its outstanding long deadline.
        var wake=(dev.cleavetime.mixin.MindClockWake)server;
        long next=net.minecraft.Util.getNanos()+server.tickRateManager().nanosecondsPerTick();
        wake.cleavetime$nextTick(Math.min(wake.cleavetime$nextTick(),next));
        wake.cleavetime$delayedTick(Math.min(wake.cleavetime$delayedTick(),next));
    }
}
