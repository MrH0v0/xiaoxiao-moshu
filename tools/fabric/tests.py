"""Use the same fixtures, batch IDs, deadlines and test bodies as the common suite."""
import re
from ports.modern_tests import ROOT, TEST


def apply(sources, resources, minor, mixins):
    entries = []
    cases = []
    registry = sources.pop("check/RegisteredGameTests.java", None)
    for path in sorted(ROOT.rglob("*.java")):
        original = path.read_text("utf8")
        if "@GameTestHolder" not in original:
            continue
        key = path.relative_to(ROOT).as_posix()
        owner = "dev.cleavetime." + key[:-5].replace("/", ".")
        if minor < 5:
            entries.append(owner)
        text = sources[key]
        if minor < 5:
            text = re.sub(r'(\btemplate\s*=\s*")(\w+)"', r'\1cleavetime:\2"', text)
        text = text.replace("caster.connection.getConnection().channel()", "caster.connection.connection.channel")
        text = text.replace(".getTagEnchantments()", ".getEnchantments()")
        text = re.sub(r'sword\.isPrimaryItemFor\((registry\.get(?:Holder)?OrThrow\(key\)|unbreaking|mending)\)',
                      r'((net.fabricmc.fabric.api.item.v1.FabricItemStack)(Object)sword).canBeEnchantedWith(\1, net.fabricmc.fabric.api.item.v1.EnchantingContext.PRIMARY)', text)
        text = re.sub(r"^import net\.neoforged\.neoforge\.gametest\..*;\n", "", text, flags=re.M)
        text = re.sub(r"^@(?:GameTestHolder|PrefixGameTestTemplate)\([^\n]*\)\n", "", text, flags=re.M)
        for annotation, method, helper in TEST.findall(original):
            args = dict(re.split(r"\s*=\s*", arg.strip()) for arg in annotation.split(","))
            template = args["template"].strip('"')
            if f"data/cleavetime/structure/{template}.nbt" not in resources:
                raise ValueError("Missing " + template)
            cases.append(owner + "." + method)
        sources[key] = text
    if registry:
        # Register the shared Case records directly. This also works on production
        # intermediary mappings where annotation defaults for enum values can differ.
        text = registry[:registry.index("    @SubscribeEvent")]
        text = re.sub(r"^import net\.neoforged\..*;\n", "", text, flags=re.M)
        text += """    public static void init() {
        net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.TEST_ENVIRONMENT_DEFINITION_TYPE,
                id("terrain_rule"), TerrainRule.CODEC);
        for (Case test : TESTS) {
            net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.TEST_FUNCTION,
                    id(test.name), test.run);
        }
        net.fabricmc.fabric.api.event.registry.DynamicRegistrySetupCallback.EVENT.register(view -> {
            if (view.getOptional(Registries.TEST_INSTANCE).isEmpty()) return;
            var instances = view.getOptional(Registries.TEST_INSTANCE).orElseThrow();
            var definitions = view.getOptional(Registries.TEST_ENVIRONMENT).orElseThrow();
"""
        body = registry[registry.index("        var environments ="):]
        body = body.replace("event.registerEnvironment(", "net.minecraft.core.Registry.registerForHolder(definitions, ")
        body = body.replace("event.registerTest(", "net.minecraft.core.Registry.register(instances, ")
        body = body[:body.rindex("    }\n}")]
        text += "".join("    " + line for line in body.splitlines(True)) + "        });\n    }\n}\n"
        sources["check/RegisteredGameTests.java"] = text
        key = "CleaveTime.java"
        sources[key] = sources[key].replace("        TerrainDestruction.register();",
            '        TerrainDestruction.register();\n        if (System.getProperty("fabric-api.gametest") != null) dev.cleavetime.check.RegisteredGameTests.init();')
    expected = sum(len(re.findall(r"@GameTest\s*\(", file.read_text("utf-8"))) for file in ROOT.rglob("*.java"))
    if not cases or len(set(cases)) != expected or len(cases) != expected:
        raise ValueError("Incomplete Fabric GameTest suite")
    return entries, cases
