"""Minecraft 1.21.5+ gameplay API changes, applied after the 1.21.4 port."""
import json
import re


def resource(path: str, data: bytes, minor: int) -> dict[str, bytes]:
    if minor >= 11 and path == "cleavetime.mixins.json":
        config = json.loads(data)
        config["mixins"].append("TerrainRuleMigrationMixin")
        data = (json.dumps(config, indent=2) + "\n").encode()
    if minor >= 11 and path.startswith("assets/cleavetime/lang/") and path.endswith(".json"):
        values = json.loads(data)
        for suffix in ("", ".description"):
            key = "gamerule.cleavetimeTerrainDestruction" + suffix
            if key in values:
                values["gamerule.cleavetime.terrain_destruction" + suffix] = values[key]
        data = (json.dumps(values, ensure_ascii=False, indent=2) + "\n").encode()
    return {path: data}


def adapt(path: str, text: str, minor: int) -> str:
    if minor < 5 or path.startswith("client/"):
        return text

    text = text.replace(".moveTo(", ".snapTo(")
    text = re.sub(r"(\.getInventory\(\)|\binv)\.selected\s*=\s*([^;\n]+);", r"\1.setSelectedSlot(\2);", text)
    text = re.sub(r"(\.getInventory\(\)|\binv)\.selected\b", r"\1.getSelectedSlot()", text)
    text = re.sub(r"(\.getInventory\(\)|\binv)\.items\b", r"\1.getNonEquipmentItems()", text)
    text = text.replace("world.entity.animal.Wolf;", "world.entity.animal.wolf.Wolf;")
    text = text.replace("MobEffects.DAMAGE_RESISTANCE", "MobEffects.RESISTANCE")
    if "Vault" in path:
        text = text.replace("MobEffects.MOVEMENT_SPEED", "MobEffects.SPEED")
        text = text.replace("MobEffects.MOVEMENT_SLOWDOWN", "MobEffects.SLOWNESS")
        text = text.replace("MobEffects.HEAL", "MobEffects.INSTANT_HEALTH")
    text = text.replace(".isControlledByLocalInstance()", ".isLocalInstanceAuthoritative()")
    if path == "net/AvengerGameTests.java" and minor >= 9:
        # The PvP switch became a game rule, then a per-level rule in 1.21.11.
        if minor >= 11:
            rule = "net.minecraft.world.level.gamerules.GameRules.PVP"
            read = f"t.getLevel().getGameRules().get({rule})"
            write = rf"t.getLevel().getGameRules().set({rule},\1,server)"
        else:
            read = "server.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_PVP).get()"
            write = r"server.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_PVP).set(\1,server)"
        text = text.replace("server.isPvpAllowed()", read)
        text = re.sub(r"server\.setPvpAllowed\((\w+)\)", write, text)
    if path in ("time/RecallBell.java", "net/ClockSurvivalTests.java", "avenger/EmberStrike.java"):
        text = re.sub(r"(\w+)\.getOwnerUUID\(\)", r"(\1.getOwnerReference() == null ? null : \1.getOwnerReference().getUUID())", text)

    if path == "CleaveTime.java":
        text = text.replace("import net.minecraft.world.item.SwordItem;\n", "")
        text = text.replace("DeferredItem<SwordItem>", "DeferredItem<Item>")
        text = text.replace("new SwordItem(ToolMaterial.DIAMOND, 3, -2.4F, properties)",
                            "new Item(properties.sword(ToolMaterial.DIAMOND, 3, -2.4F))")
    elif path == "sword/ProjectedSword.java":
        text = text.replace("import net.minecraft.world.item.component.Unbreakable;\n", "")
        text = text.replace("SwordItem", "Item")
        text = text.replace("super(ToolMaterial.NETHERITE, attackBonus - ToolMaterial.NETHERITE.attackDamageBonus(), -2.4F,\n"
                            "                properties\n"
                            "                .component(DataComponents.UNBREAKABLE, new Unbreakable(true)));",
                            "super(properties.sword(ToolMaterial.NETHERITE, attackBonus - ToolMaterial.NETHERITE.attackDamageBonus(), -2.4F)\n"
                            "                .component(DataComponents.UNBREAKABLE, net.minecraft.util.Unit.INSTANCE));")
    elif path == "cleave/MobCut.java":
        text = text.replace("import dev.cleavetime.mixin.LivingDeathAccessor;\n", "")
        start = text.index("            mob.setLastHurtByPlayer(caster);")
        end = text.index("\n", text.index("cleavetime$setLastHurtByPlayerTime(100);", start))
        text = text[:start] + "            mob.setLastHurtByPlayer(caster, 100);" + text[end:]
    elif path == "mixin/ServerLevelMixin.java":
        text = text.replace("limitSwordBreaks(Player player", "limitSwordBreaks(Entity player")
    elif path == "mixin/LevelChunkMixin.java":
        text = text.replace("BlockState next, boolean moving", "BlockState next, int flags")
    elif path == "mixin/ProjectedSwordAnvilMixin.java":
        text = text.replace('method = "createResult"', 'method = "createResultInternal"')
    elif path == "mixin/LivingDeathAccessor.java":
        text = text[:text.index('    @Accessor("lastHurtByPlayerTime")')] + "}\n"
    elif path == "mixin/WardArrowMixin.java":
        text = text.replace("abstract class WardArrowMixin {", """abstract class WardArrowMixin implements dev.cleavetime.ward.ArrowDamage {
    @Shadow private double baseDamage;
    @Override public double cleavetime$baseDamage() { return baseDamage; }
""")
    elif path in ("ward/RhoAias.java", "net/RhoAiasGameTests.java"):
        text = re.sub(r"(\w+)\.getBaseDamage\(\)", r"((dev.cleavetime.ward.ArrowDamage)\1).cleavetime$baseDamage()", text)
        text = text.replace(".getDouble(TRIDENT_REMAINDER)", ".getDoubleOr(TRIDENT_REMAINDER, 0)")
    elif path == "cleave/SkyCut.java":
        text = text.replace("import net.minecraft.core.HolderLookup;", "import net.minecraft.world.level.saveddata.SavedDataType;")
        text = text.replace("    private static SkyCut data(ServerLevel level) {", """    private static final SavedDataType<SkyCut> TYPE = new SavedDataType<>("cleavetime_sky", SkyCut::new,
            CompoundTag.CODEC.xmap(SkyCut::load, SkyCut::save));
    private static SkyCut data(ServerLevel level) {""")
        text = text.replace('computeIfAbsent(\n            new SavedData.Factory<>(SkyCut::new,SkyCut::load),"cleavetime_sky")',
                            "computeIfAbsent(TYPE)")
        text = text.replace("load(CompoundTag tag,HolderLookup.Provider provider)", "load(CompoundTag tag)")
        text = text.replace("    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider provider) {",
                            "    private CompoundTag save() {\n        var tag = new CompoundTag();")
        text = re.sub(r"tag\.getDouble\((name\+\".\")\)", r"tag.getDoubleOr(\1, 0)", text)
    elif path == "cleave/FlyingStructure.java":
        text = text.replace('getIntArray("cells")', 'getIntArray("cells").orElseGet(() -> new int[0])')
        text = text.replace('!tag.contains("impactFeedback") || tag.getBoolean("impactFeedback")',
                            'tag.getBooleanOr("impactFeedback", true)')
        text = text.replace('tag.getList("blocks",Tag.TAG_COMPOUND)', 'tag.getListOrEmpty("blocks")')
        text = text.replace('entry.getLong("offset")', 'entry.getLongOr("offset", 0)')
        text = text.replace('entry.getCompound(', 'entry.getCompoundOrEmpty(')
    elif path == "cleave/MobCutTests.java":
        text = text.replace('getInt("Count")', 'getIntOr("Count", 0)')
    elif path == "time/LocalTime.java":
        start = text.index("    // NeoForge 21.0 only exposes")
        end = text.index("    private record EntityBefore", start)
        text = text[:start] + text[end:]
        text = text.replace("previous==null ? new CompoundTag() :\n                    new SnapshotTag(previous.tag.size() + (item ? 4 : 0))",
                            "new CompoundTag()")
        text = text.replace("tag.getAllKeys()", "tag.keySet()")
        text = text.replace('tag.getString("id")', 'tag.getStringOr("id", "")')
        text = text.replace("tag.getList(name,6)", "tag.getListOrEmpty(name)")
        text = text.replace('tag.getList("Rotation",5)', 'tag.getListOrEmpty("Rotation")')
        text = re.sub(r"\.get(Short|Float|Double)\(([^()]+)\)", r".get\1Or(\2, 0)", text)
        text = re.sub(r"getShortOr\((\"[^\"]+\"), 0\)", r"getShortOr(\1, (short)0)", text)
        text = text.replace('getFloatOr("FallDistance", 0)', 'getDoubleOr("fall_distance", 0)')
    elif path == "flower/Wildflower.java":
        text = text.replace("getCompound(Player.PERSISTED_NBT_TAG)", "getCompoundOrEmpty(Player.PERSISTED_NBT_TAG)")
        text = text.replace("data.getInt(KEY)", "data.getIntOr(KEY, 0)")
    elif path in ("net/MoonRiver.java", "net/MoonRiverTests.java"):
        text = text.replace("getCompound(", "getCompoundOrEmpty(")
        text = text.replace('getString("dimension")', 'getStringOr("dimension", "")')
        for axis in "XYZ":
            text = text.replace(f'data.getDouble(name+"{axis}")', f'data.getDoubleOr(name+"{axis}",0)')
        if minor >= 9:
            text = text.replace("spawn.getSharedSpawnPos()", "spawn.getRespawnData().pos()")
    elif path == "time/ReturnHour.java":
        text = text.replace("getCompound(KEY)", "getCompoundOrEmpty(KEY)")
        text = text.replace('getString("dimension")', 'getStringOr("dimension", "")')
        text = re.sub(r"home\.get(Double|Float)\(([^()]+)\)", r"home.get\1Or(\2, 0)", text)
    elif path == "time/HourDrops.java":
        text = text.replace("getCompound(Player.PERSISTED_NBT_TAG)", "getCompoundOrEmpty(Player.PERSISTED_NBT_TAG)")
        text = text.replace("tag.hasUUID(SOURCE)?tag.getUUID(SOURCE):null", "tag.read(SOURCE, net.minecraft.core.UUIDUtil.CODEC).orElse(null)")
        text = text.replace("saved.hasUUID(LAST)", "saved.read(LAST, net.minecraft.core.UUIDUtil.CODEC).isPresent()")
        text = text.replace("saved.getUUID(LAST)", "saved.read(LAST, net.minecraft.core.UUIDUtil.CODEC).orElseThrow()")
        text = re.sub(r"\.putUUID\((\w+),", r".store(\1, net.minecraft.core.UUIDUtil.CODEC,", text)
        text = text.replace("addRegionTicket(GRAVE,new ChunkPos(grave),2,player.getId())",
                            "addTicketWithRadius(GRAVE,new ChunkPos(grave),2)")
    elif path == "net/ExplosionGameTests.java":
        text = text.replace("RegionTicket(OUTER_TARGET, outerChunk, 2, target)", "TicketWithRadius(OUTER_TARGET, outerChunk, 2)")
    elif path == "net/FoldGameTests.java":
        # LivingEntity.aiStep only calls this on the client starting in 1.21.5.
        # Exercise the actual animation pipeline once per server tick, including
        # FoldWalkMixin, before sampling the unmodified phase and stride checks.
        text = text.replace("                    mob.getMoveControl().setWantedPosition(mine.feet.x,mob.getY(),mine.feet.z,.82);",
                            "                    mob.calculateEntityAnimation(false);\n"
                            "                    mob.getMoveControl().setWantedPosition(mine.feet.x,mob.getY(),mine.feet.z,.82);")
    elif path == "time/VolleyHour.java":
        text = text.replace("SoundEvents.SHIELD_BLOCK,", "SoundEvents.SHIELD_BLOCK.value(),")
    if path in ("time/HourDrops.java", "net/ExplosionGameTests.java"):
        text = re.sub(r"TicketType<\w+>", "TicketType", text)
        text = re.sub(r'TicketType\.create\("[^"]+", \w+::compare(?:To)?, (\d+)\)', r"new TicketType(\1, false, TicketType.TicketUse.LOADING_AND_SIMULATION)", text)
    if minor >= 6:
        text = values(path, text)
        text = text.replace(".serverLevel()", ".level()")
        text = text.replace(",bus=EventBusSubscriber.Bus.MOD", "")
    if minor >= 7:
        text = text.replace("PacketDistributor.sendToServer(", "net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(")
    if minor >= 9:
        text = tracking(path, text)
        if path == "net/GaeBolgGameTests.java" and minor < 11:
            rule = "net.minecraft.world.level.GameRules.RULE_PVP"
            text = text.replace("l.getServer().isPvpAllowed()", f"l.getGameRules().getBoolean({rule})")
            text = text.replace("t.getLevel().getServer().setPvpAllowed(enabled)",
                                f"t.getLevel().getGameRules().getRule({rule}).set(enabled,t.getLevel().getServer())")
    if minor >= 11:
        text = latest(path, text)
    return text


def values(path: str, text: str) -> str:
    if path in ("cleave/FlyingStructure.java", "cleave/CleaveTests.java", "cleave/MobCutTests.java",
                "net/FoldGameTests.java", "net/SwordGameTests.java"):
        text = text.replace("\n\nimport ", "\n\nimport dev.cleavetime.time.SnapshotData;\nimport ", 1)
    text = re.sub(r"(\w+)\.saveWithoutId\(new (?:net.minecraft.nbt.)?CompoundTag\(\)\)", r"SnapshotData.withoutId(\1)", text)
    text = re.sub(r"(\w+)\.saveAsPassenger\((\w+)\)", r"SnapshotData.save(\1,\2)", text)
    text = re.sub(r"(\w+)\.loadWithComponents\((.*?),level.registryAccess\(\)\)", r"\1.loadWithComponents(SnapshotData.input(level,\2))", text)
    if path == "cleave/FlyingStructure.java":
        text = text.replace("return saveAsPassenger(tag);", "return SnapshotData.save(this,tag);")
        text = text.replace("try { load(tag); }", "try { load(SnapshotData.input(level(),tag)); }")
        text = text.replace("addAdditionalSaveData(CompoundTag tag)", "addAdditionalSaveData(net.minecraft.world.level.storage.ValueOutput tag)")
        text = text.replace('        tag.put("blocks",sharingSnapshot ? snapshotBlocks : snapshotBlocks.copy());', """        if (tag instanceof net.minecraft.world.level.storage.TagValueOutput nbt) {
            var shape = new CompoundTag();
            shape.put("blocks",sharingSnapshot ? snapshotBlocks : snapshotBlocks.copy());
            nbt.store(shape);
        } else {
            tag.store("blocks", CompoundTag.CODEC.listOf(), snapshotBlocks.stream().map(CompoundTag.class::cast).toList());
        }""")
        text = text.replace("readAdditionalSaveData(CompoundTag tag)", "readAdditionalSaveData(net.minecraft.world.level.storage.ValueInput tag)")
        text = text.replace('        ListTag cells = tag.getListOrEmpty("blocks");\n        if (sharingSnapshot && cells == snapshotBlocks) return;',
                            '        var cells = tag.read("blocks", CompoundTag.CODEC.listOf()).orElse(List.of());')
        text = text.replace("        if (sharingSnapshot) snapshotBlocks = cells;", "")
    elif path == "time/LocalTime.java":
        text = text.replace("else e.load(data);", "else e.load(SnapshotData.input(e.level(),data));")
        text = text.replace("PlayerBefore(ListTag items, ListTag enderChest,", "PlayerBefore(CompoundTag items, CompoundTag enderChest,")
        text = text.replace("            return new PlayerBefore(p.getInventory().save(new ListTag()),p.getEnderChestInventory().createTag(p.registryAccess()),",
                            '            var chest = SnapshotData.output(p.level());\n'
                            '            p.getEnderChestInventory().storeAsSlots(chest.list("items", net.minecraft.world.ItemStackWithSlot.CODEC));\n'
                            '            return new PlayerBefore(SnapshotData.inventory(p.getInventory()),chest.buildResult(),')
        text = text.replace("p.getInventory().load(items.copy());", "SnapshotData.restore(p.getInventory(),items.copy());")
        text = text.replace("p.getEnderChestInventory().fromTag(enderChest.copy(),p.registryAccess());",
                            'p.getEnderChestInventory().fromSlots(SnapshotData.input(p.level(),enderChest.copy()).listOrEmpty("items", net.minecraft.world.ItemStackWithSlot.CODEC));')
    elif path == "time/RecallBell.java":
        text = text.replace("revived.load(f.body.copy())", "revived.load(SnapshotData.input(l,f.body.copy()))")
        text = text.replace("EntityType.create(f.body.copy(),l,", "EntityType.create(SnapshotData.input(l,f.body.copy()),l,")
    elif path == "time/LocalTimeTests.java":
        text = text.replace("seed.load(saved);", "seed.load(SnapshotData.input(level,saved));")
    elif path == "net/SwordGameTests.java":
        text = text.replace("inv.load(inv.save(new net.minecraft.nbt.ListTag()));", "SnapshotData.restore(inv, SnapshotData.inventory(inv));")
    elif path == "net/FoldGameTests.java":
        text = text.replace("arrow.load(data);", "arrow.load(SnapshotData.input(level,data));")
    elif path == "cleave/CleaveTests.java":
        text = text.replace("copy.load(tag);", "copy.load(SnapshotData.input(level,tag));")
    elif path == "time/PearlVision.java":
        text = text.replace("!p.isPassengerOfSameVehicle(e));", "!p.isPassengerOfSameVehicle(e), .3f);")
    return text


def tracking(path: str, text: str) -> str:
    text = text.replace("false, TicketType.TicketUse.LOADING_AND_SIMULATION",
                        "TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION")
    if path == "CleaveTime.java":
        text = text.replace("    private static final DeferredRegister<SoundEvent> SOUNDS", """    private static final DeferredRegister<net.minecraft.network.syncher.EntityDataSerializer<?>> SERIALIZERS =
            DeferredRegister.create(net.neoforged.neoforge.registries.NeoForgeRegistries.Keys.ENTITY_DATA_SERIALIZERS, ID);
    public static final DeferredHolder<net.minecraft.network.syncher.EntityDataSerializer<?>,
            net.minecraft.network.syncher.EntityDataSerializer<net.minecraft.nbt.CompoundTag>> STRUCTURE_SHAPE =
            SERIALIZERS.register("structure_shape", () -> net.minecraft.network.syncher.EntityDataSerializer.forValueType(
                    net.minecraft.network.codec.ByteBufCodecs.COMPOUND_TAG));
    private static final DeferredRegister<SoundEvent> SOUNDS""")
        text = text.replace("        ITEMS.register(modBus);", "        SERIALIZERS.register(modBus);\n        ITEMS.register(modBus);")
    elif path == "net/FlowerGameTests.java":
        # Since 1.21.9 PrepareSpawnTask.Ready restores disk data before placeNewPlayer.
        # Our embedded connection starts after configuration, so reproduce that load here.
        place = "        l.getServer().getPlayerList().placeNewPlayer(connection,p,cookie);"
        if text.count(place) != 1:
            raise ValueError("Missing flower relogin fixture")
        text = text.replace(place, """        l.getServer().getPlayerList().loadPlayerData(new net.minecraft.server.players.NameAndId(profile))
                .map(tag -> dev.cleavetime.time.SnapshotData.input(l,tag))
                .ifPresent(p::load);
""" + place)
    elif path == "cleave/FlyingStructure.java":
        text = text.replace("EntityDataSerializers.COMPOUND_TAG", "dev.cleavetime.CleaveTime.STRUCTURE_SHAPE.get()")
        text = text.replace("level().isClientSide)", "level().isClientSide())")
    elif path == "time/LocalTime.java":
        text = text.replace("getChunkSource().broadcast(", "getChunkSource().sendToTrackingPlayers(")
        text = text.replace("startRiding(mount,true)", "startRiding(mount,true,false)")
        text = text.replace('.cleavetime$loadedChunks()', '.cleavetime$visibleChunks().values()')
    elif path == "sword/SwordExcavation.java":
        text = text.replace("new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY,AIR,PalettedContainer.Strategy.SECTION_STATES)",
                            "level.palettedContainerFactory().createForBlockStates()")
    elif path == "mixin/LoadedChunksAccessor.java":
        text = text.replace("mixin.gen.Invoker;", "mixin.gen.Accessor;")
        text = text.replace('@Invoker("getChunks")\n    Iterable<ChunkHolder> cleavetime$loadedChunks();',
                            '@Accessor("visibleChunkMap")\n'
                            '    it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap<ChunkHolder> cleavetime$visibleChunks();')
    return text


def latest(path: str, text: str) -> str:
    if path == "net/GaeBolgGameTests.java":
        rule = "net.minecraft.world.level.gamerules.GameRules.PVP"
        text = text.replace("l.getServer().isPvpAllowed()", f"l.getGameRules().get({rule})")
        text = text.replace("t.getLevel().getServer().setPvpAllowed(enabled)",
                            f"t.getLevel().getGameRules().set({rule},enabled,t.getLevel().getServer())")
    if path == "net/ClockSurvivalTests.java":
        text = text.replace("import net.minecraft.world.entity.projectile.*;",
                            "import net.minecraft.world.entity.projectile.*;\nimport net.minecraft.world.entity.projectile.Arrow;")
    for old, new in (
        ("projectile.AbstractArrow", "projectile.arrow.AbstractArrow"),
        ("projectile.Arrow", "projectile.arrow.Arrow"),
        ("projectile.ThrownTrident", "projectile.arrow.ThrownTrident"),
        ("projectile.Fireball", "projectile.hurtingprojectile.Fireball"),
        ("animal.IronGolem", "animal.golem.IronGolem"),
        ("animal.Pig", "animal.pig.Pig"),
        ("animal.horse.AbstractHorse", "animal.equine.AbstractHorse"),
        ("npc.Villager", "npc.villager.Villager"),
        ("npc.AbstractVillager", "npc.villager.AbstractVillager"),
        ("monster.Skeleton", "monster.skeleton.Skeleton"),
        ("monster.Zombie", "monster.zombie.Zombie"),
        ("vehicle.AbstractMinecart", "vehicle.minecart.AbstractMinecart"),
        ("vehicle.Minecart", "vehicle.minecart.Minecart"),
        ("vehicle.OldMinecartBehavior", "vehicle.minecart.OldMinecartBehavior"),
    ):
        text = text.replace("world.entity." + old, "world.entity." + new)
        text = text.replace("world/entity/" + old.replace(".", "/"), "world/entity/" + new.replace(".", "/"))
    text = text.replace("net.minecraft.Util.", "net.minecraft.util.Util.")
    text = text.replace(".dimension().location()", ".dimension().identifier()")
    text = text.replace("p.setClientLoaded(true)", "p.connection.markClientLoaded()")
    text = text.replace("hasImpulse = true;", "hurtMarked = true;").replace("hasImpulse=true;", "hurtMarked=true;")
    text = text.replace("arrow.hurtMarked = true;\n            arrow.hurtMarked = true;", "arrow.hurtMarked = true;")
    if path == "mixin/FoldArrowMixin.java":
        text = text.replace('"tick","findHitEntity"', '"tick","findHitEntity","findHitEntities"')
    elif path == "mixin/WardArrowMixin.java":
        text = text.replace("findHitEntity(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/EntityHitResult;",
                            "findHitEntities(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)Ljava/util/Collection;")
    elif path == "cleave/SkyCut.java":
        text = text.replace("level.getTimeOfDay(1)*Math.PI*2",
                            "Math.toRadians(level.environmentAttributes().getDimensionValue(net.minecraft.world.attribute.EnvironmentAttributes.SUN_ANGLE))")
    elif path == "cleave/CleaveEffects.java":
        text = re.sub(r"caster\.playNotifySound\(([^,]+),([^;]+)\);",
                      r"caster.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(\n"
                      r"                    net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(\1),\n"
                      r"                    SoundSource.PLAYERS,caster.getX(),caster.getY(),caster.getZ(),\2,caster.getRandom().nextLong()));", text)
        text = text.replace("SoundSource.PLAYERS,caster.getX(),caster.getY(),caster.getZ(),SoundSource.PLAYERS,",
                            "SoundSource.PLAYERS,caster.getX(),caster.getY(),caster.getZ(),")
    elif path == "CleaveTime.java":
        text = text.replace("        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(TerrainDestruction::register));",
                            "        TerrainDestruction.register(modBus);")
    elif path == "world/TerrainDestruction.java":
        text = text.replace("import net.minecraft.world.level.GameRules;", """import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.gamerules.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;""")
        start = text.index("    public static final GameRules.Key")
        end = text.index("    public static boolean allowed", start)
        text = text[:start] + """    private static final DeferredRegister<GameRule<?>> RULES =
            DeferredRegister.create(Registries.GAME_RULE, "cleavetime");
    public static final DeferredHolder<GameRule<?>, GameRule<Boolean>> RULE =
            RULES.register("terrain_destruction", () -> new GameRule<>(GameRuleCategory.PLAYER, GameRuleType.BOOL,
                    BoolArgumentType.bool(), GameRuleTypeVisitor::visitBoolean, Codec.BOOL,
                    value -> value ? 1 : 0, true, FeatureFlagSet.of()));

    private TerrainDestruction() {}

    public static void register(IEventBus bus) {
        RULES.register(bus);
    }

""" + text[end:]
        text = text.replace("getBoolean(RULE)", "get(RULE.get())")
    elif path.endswith("Tests.java"):
        text = text.replace("import net.minecraft.world.level.GameRules;", "import net.minecraft.world.level.gamerules.GameRules;")
        text = text.replace("gamerule cleavetimeTerrainDestruction", "gamerule cleavetime:terrain_destruction")
        text = text.replace("getBoolean(TerrainDestruction.RULE)", "get(TerrainDestruction.RULE.get())")
        text = text.replace("new GameRules(level.enabledFeatures(), new Dynamic<>(NbtOps.INSTANCE,level.getGameRules().createTag()))",
                            "GameRules.codec(level.enabledFeatures()).parse(NbtOps.INSTANCE,\n"
                            "                    GameRules.codec(level.enabledFeatures()).encodeStart(NbtOps.INSTANCE, level.getGameRules()).getOrThrow()).getOrThrow()")
        text = text.replace(".getRule(TerrainDestruction.RULE).set(", ".set(TerrainDestruction.RULE.get(), ")
        text = text.replace(".getRule(TerrainDestruction.RULE);", ";")
        text = text.replace("rule.get()", "rule.get(TerrainDestruction.RULE.get())")
        text = text.replace("rule.set(", "rule.set(TerrainDestruction.RULE.get(), ")
    return text
