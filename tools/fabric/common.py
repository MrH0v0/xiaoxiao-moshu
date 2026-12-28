"""Connect the original registrations and packet handlers to Fabric's play phase."""
import hashlib
import re


def registration(text, minor):
    text = re.sub(r"^import net\.neoforged\.(?:bus\.api\.IEventBus|fml\..*|neoforge\.(?:registries\..*|common\.NeoForge));\n", "", text, flags=re.M)
    text = text.replace("public final class CleaveTime {", """public final class CleaveTime implements net.fabricmc.api.ModInitializer {""")
    text = text.replace("import java.util.Arrays;", """import java.util.Arrays;
import dev.cleavetime.fabric.Entries;
import net.minecraft.core.registries.BuiltInRegistries;""")
    text = re.sub(r"    private static final DeferredRegister[^\n]*=\s*DeferredRegister\.create.*?;\n", "", text)
    text = re.sub(r"DeferredHolder<[^,]+,\s*([^;]+?)> (\w+) =", r"Entries.Ref<\1> \2 =", text)
    text = text.replace("DeferredItem<", "Entries.ItemRef<")
    text = text.replace("DeferredHolder<SoundEvent, SoundEvent>", "Entries.Ref<SoundEvent>")
    for field, registry in (("SOUNDS", "SOUND_EVENT"), ("TABS", "CREATIVE_MODE_TAB"), ("ENTITIES", "ENTITY_TYPE")):
        text = text.replace(field + ".register(", "Entries.add(BuiltInRegistries." + registry + ", ")
    text = text.replace("ITEMS.registerItem(", "Entries.item(").replace("ITEMS.registerSimpleItem(", "Entries.simple(")
    text = re.sub(r'ITEMS\.register\(("[a-z_]+"), \(\) ->', r'Entries.item(\1, properties ->', text)
    text = text.replace("CreativeModeTab.builder()", "net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup.builder()")
    text = text.replace(".withTabsBefore(VAULT_TAB.getId())", "")
    if 'SERIALIZERS.register(' in text:
        text = text.replace('SERIALIZERS.register("structure_shape", () -> ', 'new Entries.Ref<>(')
        pos = text.index(';', text.index(' STRUCTURE_SHAPE ='))+1
        text = text[:pos] + '\n    static { net.minecraft.network.syncher.EntityDataSerializers.registerSerializer(STRUCTURE_SHAPE.get()); }' + text[pos:]
    start = text.index('    public CleaveTime(')
    end = text.index('\n    }', start)+6
    return text[:start] + """    @Override public void onInitialize() {
        TerrainDestruction.register();
        net.fabricmc.fabric.api.item.v1.EnchantmentEvents.ALLOW_ENCHANTING.register((enchantment, stack, context) ->
                stack.getItem() instanceof ProjectedSword && !ProjectedSword.allows(enchantment)
                        ? net.fabricmc.fabric.api.util.TriState.FALSE : net.fabricmc.fabric.api.util.TriState.DEFAULT);
        CleaveConfig.register();
        SpellNet.register();
        dev.cleavetime.cleave.CleaveEffects.register();
        dev.cleavetime.fabric.GameplayHooks.init();
    }""" + text[end:]


def packets(text, protocols):
    protocols.extend(re.findall(r'(?:registrar|versioned)\("([^"]+)"\)', text))
    text = re.sub(r'^import net\.neoforged\.neoforge\.(?:client\.)?network\..*;\n', '', text, flags=re.M)
    text = re.sub(r'void register\((?:RegisterPayloadHandlersEvent|PayloadRegistrar) \w+\)', 'void register()', text)
    text = re.sub(r'^\s*var \w+ = (?:event\.registrar|registrar\.versioned)\("[^"]+"\);\n', '\n', text, flags=re.M)
    text = re.sub(r'\.register\(registrar\.versioned\("[^"]+"\)(?:\.optional\(\))?\)', '.register()', text)
    text = re.sub(r'(?:event\.registrar\("[^"]+"\)|\b\w+)(?:\.optional\(\))?\.(playTo(?:Server|Client))\(', r'dev.cleavetime.fabric.FabricPackets.\1(', text)
    text = re.sub(r'\b(?:net\.neoforged\.neoforge\.client\.network\.)?(?:Client)?PacketDistributor\.sendToServer\(', 'dev.cleavetime.fabric.ClientPackets.send(', text)
    text = text.replace('PacketDistributor.', 'dev.cleavetime.fabric.FabricPackets.')
    text = re.sub(r'(\w+)\.connection\.hasChannel\(', r'dev.cleavetime.fabric.FabricPackets.supports(\1, ', text)
    text = text.replace("game.getConnection().hasChannel(", "net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(")
    return text


def apply(sources, resources, minor, mixins):
    sources["CleaveTime.java"] = registration(sources["CleaveTime.java"], minor)
    if minor >= 2:
        name = "fabric/Entries.java"
        sources[name] = sources[name].replace("T value = factory.apply(properties);",
                """properties.setId(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.ITEM, CleaveTime.id(name)));
        T value = factory.apply(properties);""")
    sources.pop("client/ClientConfigScreen.java")
    rules = "world/TerrainDestruction.java"
    t = sources[rules]
    if minor == 11:
        t = re.sub(r"^import net\.neoforged\..*;\n", "", t, flags=re.M)
        t = t[:t.index("    private static final DeferredRegister")] + """    public static final java.util.function.Supplier<GameRule<Boolean>> RULE;
    static {
        var rule = net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder.forBoolean(true)
                .category(GameRuleCategory.PLAYER)
                .buildAndRegister(dev.cleavetime.CleaveTime.id("terrain_destruction"));
        RULE = () -> rule;
    }
    public static void register() { /* Trigger registration during the common initializer. */ }

""" + t[t.index("    public static boolean allowed"):]
    else:
        t = t.replace("GameRules.register(", "net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry.register(")
        t = t.replace("GameRules.BooleanValue.create(true)", "net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory.createBooleanRule(true)")
    sources[rules] = t
    sky = "cleave/SkyCut.java"
    sources[sky] = sources[sky].replace("SkyCut::new,SkyCut::load)", "SkyCut::new,SkyCut::load,null)")
    sources[sky] = sources[sky].replace("CompoundTag.CODEC.xmap(SkyCut::load, SkyCut::save));",
                                       "CompoundTag.CODEC.xmap(SkyCut::load, SkyCut::save), null);")
    projected = "sword/ProjectedSword.java"
    text = sources[projected]
    # Fabric handles the sweep check in PlayerAttackMixin, and enchantments below.
    text = text[:text.index("    // Swordplay supplies")] + "}\n"
    text = re.sub(r"^import net\.neoforged\.neoforge\.common\.ItemAbilit(?:ies|y);\n", "", text, flags=re.M)
    sources[projected] = text.replace("attackBonus - Tiers.NETHERITE.getAttackDamageBonus()",
                                     "attackBonus - (int)Tiers.NETHERITE.getAttackDamageBonus()")
    # Fabric supplies the table and survival-anvil checks. Keep the creative exception
    # scoped to the enchantment loop, separate from the player's level cost exemption.
    anvil = "mixin/ProjectedSwordAnvilMixin.java"
    t = sources[anvil]
    t = t[:t.index("    // These are alternate")] + t[t.index("    // Only the first creative"):]
    t = t.replace("createResultInternal", "createResult")
    if minor >= 5:
        t = t.replace('value = "FIELD"', 'value = "INVOKE"').replace(
            "Abilities;instabuild:Z", "Player;hasInfiniteMaterials()Z")
    sources[anvil] = t
    protocols = []
    for name in sorted(sources):
        if 'net.neoforged.neoforge.network' in sources[name] or 'PacketDistributor.' in sources[name] or '.hasChannel(' in sources[name]:
            sources[name] = packets(sources[name], protocols)
    signature = hashlib.sha256("|".join(protocols).encode()).hexdigest()[:24]
    sources["CleaveConfig.java"] = sources["CleaveConfig.java"].replace("/*protocol*/", signature)
    for side in ("mixins", "client"):
        # This compensates for NeoForge's damage container in 21.0 and 21.2 only.
        if "SwordCooldownMixin" in mixins[side]:
            mixins[side].remove("SwordCooldownMixin")
