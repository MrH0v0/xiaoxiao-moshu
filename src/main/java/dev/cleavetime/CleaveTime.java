package dev.cleavetime;

import dev.cleavetime.cleave.FlyingStructure;
import dev.cleavetime.ea.EaRift;
import dev.cleavetime.explosion.ExplosionSpell;
import dev.cleavetime.net.SpellNet;
import dev.cleavetime.sword.ProjectedSword;
import dev.cleavetime.time.LocalTime;
import dev.cleavetime.time.HourSpells;
import dev.cleavetime.vault.VaultTreasure;
import dev.cleavetime.world.TerrainDestruction;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(CleaveTime.ID)
public final class CleaveTime {
    public static final String ID = "cleavetime";
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ID);
    public static final DeferredHolder<SoundEvent, SoundEvent> VAULT_OPEN = rangedSound("vault_open", 72);
    public static final DeferredHolder<SoundEvent, SoundEvent> VAULT_SKY = rangedSound("vault_sky", 128);
    public static final DeferredHolder<SoundEvent, SoundEvent> VAULT_CHAIN = rangedSound("vault_chain", 72);
    public static final DeferredHolder<SoundEvent, SoundEvent> VAULT_CLASP = rangedSound("vault_clasp", 72);
    public static final DeferredHolder<SoundEvent, SoundEvent> VAULT_FLY = rangedSound("vault_fly", 72);
    public static final DeferredHolder<SoundEvent, SoundEvent> VAULT_RAIN = rangedSound("vault_rain", 108);
    public static final DeferredHolder<SoundEvent, SoundEvent> VAULT_HIT = rangedSound("vault_hit", 104);
    public static final DeferredHolder<SoundEvent, SoundEvent> VAULT_CASCADE = rangedSound("vault_cascade", 104);
    public static final DeferredHolder<SoundEvent, SoundEvent> EA_DRAW = rangedSound("ea_draw", 156);
    public static final DeferredHolder<SoundEvent, SoundEvent> EA_VAULT = rangedSound("ea_vault", 168);
    public static final DeferredHolder<SoundEvent, SoundEvent> EA_GRASP = sound("ea_grasp");
    public static final DeferredHolder<SoundEvent, SoundEvent> EA_TURN = rangedSound("ea_turn", 144);
    public static final DeferredHolder<SoundEvent, SoundEvent> EA_RELEASE = rangedSound("ea_release", 144);
    public static final DeferredHolder<SoundEvent, SoundEvent> EA_FAULT = rangedSound("ea_fault", 144);
    public static final DeferredHolder<SoundEvent, SoundEvent> EA_STRATA = rangedSound("ea_strata", 180);
    public static final DeferredHolder<SoundEvent, SoundEvent> EA_HIT = rangedSound("ea_hit", 128);
    public static final DeferredHolder<SoundEvent, SoundEvent> EA_READY = rangedSound("ea_ready", 116);
    public static final DeferredHolder<SoundEvent, SoundEvent> EA_FULL = rangedSound("ea_full", 164);
    public static final DeferredHolder<SoundEvent, SoundEvent> EA_PASS = rangedSound("ea_pass", 144);
    public static final DeferredHolder<SoundEvent, SoundEvent> EA_RECOIL = rangedSound("ea_recoil", 150);
    public static final DeferredHolder<SoundEvent, SoundEvent> PHASE_SHEAR = rangedSound("phase_shear", 24);
    public static final DeferredHolder<SoundEvent, SoundEvent> PHASE_SHEAR_UNBOUND = rangedSound("phase_shear_unbound", 36);
    public static final DeferredHolder<SoundEvent, SoundEvent> CLOCK_TICK = sound("clock_tick");
    public static final DeferredHolder<SoundEvent, SoundEvent> CLOCK_TOCK = sound("clock_tock");
    public static final DeferredHolder<SoundEvent, SoundEvent> REWIND_WIND = sound("rewind_wind");
    public static final DeferredHolder<SoundEvent, SoundEvent> REWIND_TENSION = sound("rewind_tension");
    public static final DeferredHolder<SoundEvent, SoundEvent> REWIND_READY = sound("rewind_ready");
    public static final DeferredHolder<SoundEvent, SoundEvent> REWIND_CANCEL = sound("rewind_cancel");
    public static final DeferredHolder<SoundEvent, SoundEvent> REWIND_RELEASE = sound("rewind_release");
    public static final DeferredHolder<SoundEvent, SoundEvent> REWIND_SNAP = sound("rewind_snap");
    public static final DeferredHolder<SoundEvent, SoundEvent> REWIND_RECOVERY = sound("rewind_recovery");
    public static final DeferredHolder<SoundEvent, SoundEvent> REWIND_ECHO = sound("rewind_echo");
    public static final DeferredHolder<SoundEvent, SoundEvent> EXCALIBUR_CUT = sound("excalibur_cut");
    public static final DeferredHolder<SoundEvent, SoundEvent> EXCALIBUR_RETURN = sound("excalibur_return");
    public static final DeferredHolder<SoundEvent, SoundEvent> EXCALIBUR_RUSH = sound("excalibur_rush");
    public static final DeferredHolder<SoundEvent, SoundEvent> EXCALIBUR_BACK = sound("excalibur_back");
    public static final DeferredHolder<SoundEvent, SoundEvent> EXCALIBUR_COIL = sound("excalibur_coil");
    public static final DeferredHolder<SoundEvent, SoundEvent> EXCALIBUR_THRUST = sound("excalibur_thrust");
    public static final DeferredHolder<SoundEvent, SoundEvent> EXCALIBUR_WIND = sound("excalibur_wind");
    public static final DeferredHolder<SoundEvent, SoundEvent> EXCALIBUR_HIT = sound("excalibur_hit");
    public static final DeferredHolder<SoundEvent, SoundEvent> EXCALIBUR_HEAVY_HIT = sound("excalibur_heavy_hit");
    public static final DeferredHolder<SoundEvent, SoundEvent> MORGAN_LIFT = sound("morgan_lift");
    public static final DeferredHolder<SoundEvent, SoundEvent> MORGAN_RETURN = sound("morgan_return");
    public static final DeferredHolder<SoundEvent, SoundEvent> MORGAN_RUSH = sound("morgan_rush");
    public static final DeferredHolder<SoundEvent, SoundEvent> MORGAN_GUARD = sound("morgan_guard");
    public static final DeferredHolder<SoundEvent, SoundEvent> MORGAN_PARRY = sound("morgan_parry");
    public static final DeferredHolder<SoundEvent, SoundEvent> MORGAN_COIL = sound("morgan_coil");
    public static final DeferredHolder<SoundEvent, SoundEvent> MORGAN_SPLIT = sound("morgan_split");
    public static final DeferredHolder<SoundEvent, SoundEvent> MORGAN_WAVE = sound("morgan_wave");
    public static final DeferredHolder<SoundEvent, SoundEvent> MORGAN_RIPOSTE = sound("morgan_riposte");
    public static final DeferredHolder<SoundEvent, SoundEvent> MORGAN_HIT = sound("morgan_hit");
    public static final DeferredHolder<SoundEvent, SoundEvent> MORGAN_HEAVY_HIT = sound("morgan_heavy_hit");
    public static final DeferredHolder<SoundEvent, SoundEvent> EXCALIBUR_CHARGE = sound("excalibur_charge");
    public static final DeferredHolder<SoundEvent, SoundEvent> MORGAN_CHARGE = sound("morgan_charge");
    public static final DeferredHolder<SoundEvent, SoundEvent> EXCALIBUR_HOLD = sound("excalibur_hold");
    public static final DeferredHolder<SoundEvent, SoundEvent> MORGAN_HOLD = sound("morgan_hold");
    public static final DeferredHolder<SoundEvent, SoundEvent> EXCALIBUR_RELEASE = rangedSound("excalibur_release", 144);
    public static final DeferredHolder<SoundEvent, SoundEvent> MORGAN_RELEASE = rangedSound("morgan_release", 144);
    public static final DeferredHolder<SoundEvent, SoundEvent> EXCALIBUR_AFTERMATH = rangedSound("excalibur_aftermath", 448);
    public static final DeferredHolder<SoundEvent, SoundEvent> MORGAN_AFTERMATH = rangedSound("morgan_aftermath", 448);
    public static final DeferredHolder<SoundEvent, SoundEvent> EXPLOSION_ARRAY = sound("explosion_array");
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_FULL = sound("rhongo_full");
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_WEAVE = rangedSound("rhongo_weave", 32);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_TURN = rangedSound("rhongo_turn", 38);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_INTAKE = rangedSound("rhongo_intake", 48);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_ADVENT = rangedSound("rhongo_advent", 80);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_CALL = rangedSound("rhongo_call", 48);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_ANCHOR = rangedSound("rhongo_anchor", 54);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_SURGE = rangedSound("rhongo_surge", 59);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_RELEASE_ANCHOR = rangedSound("rhongo_release_anchor", 83);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_CRUSH = rangedSound("rhongo_crush", 38);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_DRAW = rangedSound("rhongo_draw", 36);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_SET = rangedSound("rhongo_set", 54);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_LIFT = rangedSound("rhongo_lift", 56);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_DRAWBACK = rangedSound("rhongo_drawback", 22);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_THRUST = rangedSound("rhongo_thrust", 28);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_SWEEP = rangedSound("rhongo_sweep", 32);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_METAL = rangedSound("rhongo_metal", 34);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_STRIKE = rangedSound("rhongo_strike", 32);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_LATCH = rangedSound("rhongo_latch", 28);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_COIL = rangedSound("rhongo_coil", 48);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_LOCK = rangedSound("rhongo_lock", 64);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_PIVOT = rangedSound("rhongo_pivot", 52);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_STREAM = rangedSound("rhongo_stream", 115);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_SPLINTER = rangedSound("rhongo_splinter", 128);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_CLOUD = rangedSound("rhongo_cloud", 495);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_GYRE = rangedSound("rhongo_gyre", 482);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_PLUNGE = rangedSound("rhongo_plunge", 525);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_IMPACT = rangedSound("rhongo_impact", 560);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_ECHO = rangedSound("rhongo_echo", 516);
    public static final DeferredHolder<SoundEvent, SoundEvent> RHONGO_SHATTER = rangedSound("rhongo_shatter", 72);
    public static final DeferredHolder<SoundEvent, SoundEvent> EXPLOSION_CALL = rangedSound("explosion_call", 128);
    public static final DeferredHolder<SoundEvent, SoundEvent> EXPLOSION_IMPACT = rangedSound("explosion_impact", 160);

    private static DeferredHolder<SoundEvent, SoundEvent> rangedSound(String path, int range) {
        return SOUNDS.register(path, () -> SoundEvent.createFixedRangeEvent(id(path), range));
    }

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String path) {
        return SOUNDS.register(path, () -> SoundEvent.createVariableRangeEvent(id(path)));
    }

    public static final DeferredItem<Item> EXCALIBUR = ITEMS.register("excalibur", () -> new ProjectedSword(9));
    public static final DeferredItem<Item> MORGAN = ITEMS.register("morgan", () -> new ProjectedSword(10));
    public static final DeferredItem<Item> EA = ITEMS.register("ea", () -> new ProjectedSword(9));
    public static final DeferredItem<Item> RHONGOMYNIAD = ITEMS.registerSimpleItem("rhongomyniad", new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> EXPLOSION_STAFF = ITEMS.registerSimpleItem("explosion_staff", new Item.Properties().stacksTo(1));

    private static final List<DeferredItem<SwordItem>> TREASURES = Arrays.stream(VaultTreasure.values())
            .map(treasure -> ITEMS.registerItem(treasure.itemId(), properties -> new SwordItem(Tiers.DIAMOND,
                    properties.attributes(SwordItem.createAttributes(Tiers.DIAMOND, 3, -2.4F)))))
            .toList();

    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> VAULT_TAB = TABS.register("vault", () ->
            CreativeModeTab.builder().title(Component.translatable("itemGroup.cleavetime.vault"))
                    .icon(() -> TREASURES.getFirst().toStack())
                    .displayItems((parameters, output) -> TREASURES.forEach(item -> output.accept(item.get()))).build());
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAGIC_TAB = TABS.register("magic", () ->
            CreativeModeTab.builder().title(Component.translatable("itemGroup.cleavetime.magic"))
                    .icon(EA::toStack).withTabsBefore(VAULT_TAB.getId())
                    .displayItems((parameters, output) -> {
                        output.accept(EXCALIBUR.get());
                        output.accept(MORGAN.get());
                        output.accept(EA.get());
                        output.accept(EXPLOSION_STAFF.get());
                        output.accept(RHONGOMYNIAD.get());
                    }).build());

    // Registry entry only, so existing saves containing the retired item still load.
    public static final DeferredItem<Item> STAFF = ITEMS.registerSimpleItem("staff", new Item.Properties().stacksTo(1));
    public static final DeferredHolder<EntityType<?>, EntityType<FlyingStructure>> ASSEMBLY =
        ENTITIES.register("flying_structure", () -> EntityType.Builder.<FlyingStructure>of(FlyingStructure::new, MobCategory.MISC)
            .sized(1, 1).clientTrackingRange(12).updateInterval(1).build(ID + ":flying_structure"));

    public CleaveTime(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, CleaveConfig.SPEC);
        ITEMS.register(modBus);
        TABS.register(modBus);
        ENTITIES.register(modBus);
        SOUNDS.register(modBus);
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(TerrainDestruction::register));
        modBus.addListener(SpellNet::register);
        NeoForge.EVENT_BUS.addListener(CleaveTime::beforeTick);
        NeoForge.EVENT_BUS.addListener(CleaveTime::afterTick);
        NeoForge.EVENT_BUS.addListener(CleaveTime::onUnload);
        NeoForge.EVENT_BUS.addListener(CleaveTime::onLogout);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }

    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) SpellNet.leave(player);
    }

    private static void beforeTick(LevelTickEvent.Pre event) {
        if (event.getLevel() instanceof ServerLevel level) {
            dev.cleavetime.net.MoonRiver.recover(level);
            LocalTime.tickStart(level);
            HourSpells.before(level);
        }
    }

    private static void afterTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) {
            ExplosionSpell.tick(level);
            EaRift.tick(level);
            HourSpells.after(level);
            dev.cleavetime.flower.FlowerSpell.tick(level);
            LocalTime.tickEnd(level);
            dev.cleavetime.avenger.EmberStrike.expire(level);
            dev.cleavetime.net.MoonRiver.tick(level);
            level.players().forEach(SpellNet::afterTick);
        }
    }

    private static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            LocalTime.unload(level);
            HourSpells.unload(level);
            SpellNet.unload(level);
            EaRift.unload(level);
            ExplosionSpell.unload(level);
        }
    }
}
