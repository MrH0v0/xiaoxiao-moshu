"""Fail on new event subscribers that lost their dispatch site during loader adaptation."""
from pathlib import Path
import re


SUBSCRIBER = re.compile(
    r"@SubscribeEvent(?:\([^)]*\))?\s+(?:(?:public|private|protected) )?static void (\w+)\(([^)]*)\)")


def bindings(sources):
    handlers = set()
    for path, text in sources.items():
        events = SUBSCRIBER.findall(text)
        if len(events) != text.count("@SubscribeEvent"):
            raise ValueError("Unrecognised event declaration in " + path)
        for method, arg in events:
            owner = Path(path).stem
            if owner == "RegisteredGameTests" and method in ("registerFunctions", "registerInstances"):
                # One initializer replaces both registry events, checked by the GameTest report.
                method = "init"
            elif owner == "VaultItemModel" and method == "register":
                method = "read"
            elif owner == "TemporalAudio" and method in ("staticSound", "streamingSound"):
                method = "started"
            elif owner == "StaffControls" and method == "interaction":
                method = "blockUse"
            elif "RenderLevelStageEvent.After" in arg:
                method = method.split("After")[0]
            handlers.add((owner, method))
        for line in text.splitlines():
            if re.search(r"\b(?:modBus|NeoForge\.EVENT_BUS)\.addListener\(", line):
                match = re.search(r"(\w+)::(\w+)", line)
                if not match:
                    raise ValueError("Review manual registration in " + path + ": " + line)
                handlers.add(match.groups())
    return handlers


def check(handlers, sources):
    hooks = "\n".join(text for path, text in sources.items() if
                      path.startswith(("fabric/", "mixin/")) or
                      path in ("CleaveTime.java", "client/SpellRegistration.java"))
    missing = []
    for owner, method in sorted(handlers):
        # Renderer and shader events may be nested in helpers such as Programs.
        if not re.search(r"\b" + owner + r"(?:\.\w+)*(?:\.|::)" + method + r"\b", hooks):
            missing.append(f"{owner}.{method}")
    if missing:
        raise ValueError("Missing Fabric bindings: " + ", ".join(missing))
    for path, text in sources.items():
        if "net.neoforged." in text:
            raise ValueError("NeoForge reference in Fabric: " + path)
