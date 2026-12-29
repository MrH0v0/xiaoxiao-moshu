"""Migrate the annotation-based suite to registered GameTest functions and environments."""

from pathlib import Path
import re


ROOT = Path(__file__).resolve().parents[2] / "src/main/java/dev/cleavetime"
TEST = re.compile(r"@GameTest\(([^)]*)\)\s+public static void (\w+)\(GameTestHelper (\w+)\)")
HOOK = re.compile(r"@(BeforeBatch|AfterBatch)\(batch=(\w+)\)\s+public static void (\w+)\(ServerLevel \w+\)")
ASSERTION = re.compile(r'\.(?:assertTrue|assertFalse|assertValueEqual)\(')
TOKEN = re.compile(r'"(?:[^"\\]|\\.)*"|\'(?:[^\'\\]|\\.)*\'|//[^\n]*|/\*.*?\*/|[(),]', re.S)


def component_messages(text: str) -> str:
    # The final argument can span lines and include nested calls or string concatenations.
    for call in reversed(list(ASSERTION.finditer(text))):
        depth = 1
        comma = None
        for token in TOKEN.finditer(text, call.end()):
            if token[0] == "(":
                depth += 1
            elif token[0] == ")":
                depth -= 1
                if depth == 0:
                    break
            elif token[0] == "," and depth == 1:
                comma = token.end()
        if depth or comma is None:
            raise ValueError("Cannot locate assertion message: " + text[call.start():call.end()+30])
        start = comma + len(text[comma:]) - len(text[comma:].lstrip())
        end = token.start()
        text = text[:start] + "net.minecraft.network.chat.Component.literal(" + text[start:end] + ")" + text[end:]
    return text


def adapt(path: str, text: str, minor: int) -> str:
    if minor < 5 or "@GameTestHolder" not in text:
        return text
    if path == "net/ExplosionGameTests.java":
        # Registered environments run in arbitrary order in the same world. This
        # cast has stopped excavating, but its damage front outlives the assertion.
        start = text.index("void explosionHitsWithoutExcavatingWhenTerrainIsDisabled")
        end = text.index("test.succeed();", start)
        text = (text[:end] + "test.runAfterDelay((int)Math.ceil(ExplosionSpell.REACH / "
                "ExplosionCast.WAVE_SPEED), test::succeed);" + text[end + len("test.succeed();"):])
    text = re.sub(r"^import (?:net\.neoforged\.neoforge\.gametest\..+|net\.minecraft\.gametest\.framework\.(?:GameTest|BeforeBatch|AfterBatch));\n", "", text, flags=re.M)
    text = re.sub(r"^@(?:GameTestHolder|PrefixGameTestTemplate)\([^)]*\)\n", "", text, flags=re.M)
    text = re.sub(r"^    @(?:BeforeBatch|AfterBatch)\([^)]*\)\n", "", text, flags=re.M)
    text = re.sub(r"^    @GameTest\([^)]*\)\s+public static void ", "    public static void ", text, flags=re.M)
    # In 1.21.5–1.21.8 GameTestHelper.fail has no String overload.
    if minor < 9:
        text = re.sub(r'\.fail\(("(?:[^"\\]|\\.)*")\)', r'.fail(net.minecraft.network.chat.Component.literal(\1))', text)
    if minor < 11:
        text = component_messages(text)
    return text


def metadata(value: str, source: str) -> str:
    if value.startswith('"'):
        return value.strip('"')
    constant = re.search(r'private static final String ' + value + r' = "(\w+)";', source)
    if not constant:
        raise ValueError("Unresolved batch " + value)
    return constant[1]


def finalize(sources: dict[str, str], resources: dict[str, bytes], minor: int) -> None:
    if minor < 5:
        return
    cases = {}
    hooks = {}
    expected = 0
    for file in sorted(ROOT.rglob("*.java")):
        original = file.read_text("utf-8")
        expected += len(re.findall(r"@GameTest\s*\(", original))
        if "@GameTestHolder" not in original:
            continue
        path = file.relative_to(ROOT).as_posix()
        owner = "dev.cleavetime." + path[:-5].replace("/", ".")
        for hook, batch, method in HOOK.findall(original):
            hooks.setdefault(metadata(batch, original), {})[hook] = owner + "." + method
        for annotation, method, helper in TEST.findall(original):
            args = dict(re.split(r"\s*=\s*", pair.strip()) for pair in annotation.split(","))
            template = args.pop("template").strip('"')
            batch = metadata(args.pop("batch", '"defaultBatch"'), original)
            timeout = args.pop("timeoutTicks", "100")
            if args or f"public static void {method}(GameTestHelper {helper})" not in sources[path]:
                raise ValueError(f"Unmatched GameTest declaration in {path}: {method}")
            if resources and f"data/cleavetime/structure/{template}.nbt" not in resources:
                raise ValueError(f"Missing structure {template}")
            if not timeout.isdecimal():
                # Resolve private constants such as OVERCHARGED in the original class.
                accessor = "timeoutFor" + method[0].upper() + method[1:]
                sources[path] = sources[path].replace(
                    f"    public static void {method}(GameTestHelper {helper})",
                    f"    public static int {accessor}() {{ return {timeout}; }}\n"
                    f"    public static void {method}(GameTestHelper {helper})")
                timeout = f"{owner}.{accessor}()"
            name = f"{file.stem}.{method}".lower()
            if name in cases:
                raise ValueError("Duplicate GameTest id " + name)
            action = f"{owner}::{method}"
            if f"{method}(GameTestHelper {helper}) throws CommandSyntaxException" in original:
                action = (f"helper -> {{ try {{ {owner}.{method}(helper); }} "
                          "catch (com.mojang.brigadier.exceptions.CommandSyntaxException error) { "
                          "throw new IllegalStateException(error); } }")
            cases[name] = f'        new Case("{name}", "{batch}", "{template}", {timeout}, {action})'
    if not expected or len(cases) != expected:
        raise ValueError(f"Expected {expected} GameTests, found {len(cases)}")
    if len(hooks) != 1:
        raise ValueError("Unexpected batch hooks")
    batch, callbacks = next(iter(hooks.items()))
    if not any(f'"{batch}"' in case for case in cases.values()):
        raise ValueError("Missing environment for batch hooks")
    sources["check/RegisteredGameTests.java"] = REGISTRY.replace("/*CASES*/", ",\n".join(cases.values())).replace(
        "/*BATCH*/", batch).replace("/*SETUP*/", callbacks["BeforeBatch"]).replace("/*TEARDOWN*/", callbacks["AfterBatch"])


REGISTRY = """package dev.cleavetime.check;

import com.mojang.serialization.MapCodec;
import java.util.HashMap;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = "cleavetime")
public final class RegisteredGameTests {
    private record Case(String name, String batch, String template, int timeout, Consumer<GameTestHelper> run) {}
    private static final List<Case> TESTS = List.of(
/*CASES*/
    );

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("cleavetime", path);
    }

    private record TerrainRule() implements TestEnvironmentDefinition {
        private static final MapCodec<TerrainRule> CODEC = MapCodec.unit(new TerrainRule());

        @Override public void setup(ServerLevel level) { /*SETUP*/(level); }
        @Override public void teardown(ServerLevel level) { /*TEARDOWN*/(level); }
        @Override public MapCodec<TerrainRule> codec() { return CODEC; }
    }

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_ENVIRONMENT_DEFINITION_TYPE, id("terrain_rule"), () -> TerrainRule.CODEC);
        event.register(Registries.TEST_FUNCTION, registry -> {
            for (Case test : TESTS) registry.register(id(test.name), test.run);
        });
    }

    @SubscribeEvent
    public static void registerInstances(RegisterGameTestsEvent event) {
        var environments = new HashMap<String, Holder<TestEnvironmentDefinition>>();
        for (Case test : TESTS) {
            var environment = environments.computeIfAbsent(test.batch, batch ->
                    event.registerEnvironment(id(batch.toLowerCase(java.util.Locale.ROOT)),
                            batch.equals("/*BATCH*/") ? new TerrainRule() : new TestEnvironmentDefinition.AllOf()));
            var data = new TestData<>(environment, id(test.template), test.timeout, 0, true);
            var function = ResourceKey.create(Registries.TEST_FUNCTION, id(test.name));
            event.registerTest(id(test.name), new FunctionGameTestInstance(function, data));
        }
    }
}
"""
