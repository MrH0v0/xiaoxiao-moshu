"""Bind the common gameplay handlers to Fabric lifecycle events and vanilla call sites."""
import re


def replace(text, old, new):
    if old not in text:
        raise ValueError(f"Missing gameplay port anchor {old!r}")
    return text.replace(old, new)


def body(text, method, signature, contents):
    start = text.index("public static void " + method + "(")
    end = text.index("\n    }", start)
    return text[:start] + f"public static void {method}({signature}) {{\n" + contents + text[end:]


def lifecycle(text):
    text = replace(text, "private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {\n"
                   "        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) SpellNet.leave(player);",
                   "public static void onLogout(net.minecraft.server.level.ServerPlayer player) {\n"
                   "        SpellNet.leave(player);")
    for method, event in (("beforeTick", "LevelTickEvent.Pre"), ("afterTick", "LevelTickEvent.Post"),
                          ("onUnload", "LevelEvent.Unload")):
        start = text.index(f"private static void {method}({event} event)")
        end = text.index("\n        }\n    }", start)
        lines = text[start:end].splitlines()[2:]
        text = (text[:start] + f"public static void {method}(ServerLevel level) {{\n"
                + "\n".join(line[4:] for line in lines) + text[end + len("\n        }"):])
    return text


def interactions(text):
    text = replace(text, "ExplosionEvent.Detonate event) {\n"
                   "        if (!(event.getLevel() instanceof ServerLevel level)) return;",
                   "ServerLevel level, net.minecraft.world.level.Explosion explosion, "
                   "java.util.List<net.minecraft.core.BlockPos> blocks, java.util.List<net.minecraft.world.entity.Entity> entities) {")
    text = text.replace("event.getExplosion()", "explosion").replace("event.getAffectedBlocks()", "blocks")
    text = text.replace("event.getAffectedEntities()", "entities")
    text = replace(text, "LivingIncomingDamageEvent event) {\n"
                   "        if (!(event.getEntity().level() instanceof ServerLevel level)) return;\n"
                   "        var target = event.getEntity();\n"
                   "        var direct = event.getSource().getDirectEntity();",
                   "net.minecraft.world.entity.LivingEntity target, net.minecraft.world.damagesource.DamageSource source) {\n"
                   "        if (!(target.level() instanceof ServerLevel level)) return;\n"
                   "        var direct = source.getDirectEntity();")
    text = body(text, "useBlock", "net.minecraft.world.level.Level world, net.minecraft.world.entity.player.Player player, net.minecraft.core.BlockPos pos",
                "        if (world instanceof ServerLevel level) LocalTime.opening(level, player.getUUID(), pos);")
    text = body(text, "toss", "net.minecraft.server.level.ServerPlayer player, net.minecraft.world.entity.item.ItemEntity item",
                "        LocalTime.transfer(player, item);")
    text = replace(text, "net.neoforged.neoforge.event.level.PistonEvent.Pre event) {\n"
                   "        if (!(event.getLevel() instanceof ServerLevel level)) return;\n"
                   "        var resolver = event.getStructureHelper();\n"
                   "        AABB bounds = new AABB(event.getPos()).minmax(new AABB(event.getFaceOffsetPos()));",
                   "ServerLevel level, net.minecraft.core.BlockPos base, net.minecraft.core.Direction face, boolean extending) {\n"
                   "        var resolver = new net.minecraft.world.level.block.piston.PistonStructureResolver(level, base, face, extending);\n"
                   "        AABB bounds = new AABB(base).minmax(new AABB(base.relative(face)));")
    text = body(text, "joined", "ServerLevel level, net.minecraft.world.entity.Entity entity, boolean disk",
                "        LocalTime.joined(level, entity, disk);")
    text = body(text, "left", "ServerLevel level, net.minecraft.world.entity.Entity entity",
                "        LocalTime.left(level, entity);")
    return body(text, "unloaded", "ServerLevel level, net.minecraft.world.level.chunk.LevelChunk chunk",
                "        LocalTime.chunkUnloaded(level, chunk.getPos());")


def blast_repair(text):
    text = replace(text, "ExplosionEvent.Detonate e) {",
                   "ServerLevel l, net.minecraft.world.level.Explosion explosion, List<BlockPos> blocks) {")
    text = replace(text, "!(e.getLevel() instanceof ServerLevel l) || ", "")
    text = text.replace("e.getExplosion()", "explosion").replace("e.getAffectedBlocks()", "blocks")
    text = replace(text, "EntityJoinLevelEvent event) {\n"
                   "        if(!(event.getEntity() instanceof ItemEntity item) || !(event.getLevel() instanceof ServerLevel l)\n"
                   "                || event.loadedFromDisk()",
                   "ServerLevel l, net.minecraft.world.entity.Entity entity, boolean disk) {\n"
                   "        if(!(entity instanceof ItemEntity item) || disk")
    return replace(text, "            var snapshot=BlockSnapshot.create(l.dimension(),l,at);\n"
                   "            if(!l.setBlock(at,state,Block.UPDATE_CLIENTS)) continue;\n"
                   "            if(EventHooks.onBlockPlace(caster,snapshot,Direction.UP)) { snapshot.restore(); continue; }",
                   "            if(!dev.cleavetime.fabric.BlockHooks.repair(caster,l,at,state)) continue;")


def fold(text, event):
    text = replace(text, f"class {event} extends Event {{",
                   f"""class {event} {{
        public interface Listener {{ void accept({event} event); }}
        public static final net.fabricmc.fabric.api.event.Event<Listener> EVENT =
                net.fabricmc.fabric.api.event.EventFactory.createArrayBacked(Listener.class, listeners -> event -> {{
                    for (var listener : listeners) listener.accept(event);
                }});""")
    text = replace(text, f"NeoForge.EVENT_BUS.post(new {event}(", f"{event}.EVENT.invoker().accept(new {event}(")
    if event == "Suspended":
        start = text.index("public static void beforeFlight(")
        end = text.index("\n    }", start)
        method = text[start:end].replace("void beforeFlight(EntityTickEvent.Pre event)",
                                         "boolean beforeFlight(net.minecraft.world.entity.Entity entity)")
        method = method.replace("event.getEntity()", "entity").replace("return;", "return false;")
        method = replace(method, "        event.setCanceled(true);\n", "")
        text = text[:start] + method + "\n        return true;" + text[end:]
    return text


def adapt_mixin(path, text, minor):
    if path == "mixin/ExplosionJournalMixin.java" and minor >= 2:
        text = text.replace("world.level.Level;", "world.level.ServerExplosion;")
        text = text.replace("@Mixin(Explosion.class)", "@Mixin(ServerExplosion.class)")
        text = text.replace("private Level level;", """private ServerLevel level;
    @org.spongepowered.asm.mixin.Unique private List<net.minecraft.core.BlockPos> cleavetime$blocks;

    @ModifyExpressionValue(method = "explode", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/ServerExplosion;calculateExplodedPositions()Ljava/util/List;"))
    private List<net.minecraft.core.BlockPos> cleavetime$positions(List<net.minecraft.core.BlockPos> blocks) {
        cleavetime$blocks = blocks;
        return blocks;
    }""")
        text = text.replace('method = "explode", at = @At(value = "INVOKE",\n            target = "Lnet/minecraft/world/level/Level;getEntities',
                            'method = "hurtEntities", at = @At(value = "INVOKE",\n            target = "Lnet/minecraft/server/level/ServerLevel;getEntities')
        text = replace(text, """        if (level instanceof ServerLevel server) {
            var explosion = (Explosion)(Object)this;
            var blocks = explosion.getToBlow();
            TimeInteractions.recordBlast(server, explosion, blocks, entities);
            BlastRepair.blast(server, explosion, blocks);
        }""", """        var explosion = (Explosion)(Object)this;
        TimeInteractions.recordBlast(level, explosion, cleavetime$blocks, entities);
        BlastRepair.blast(level, explosion, cleavetime$blocks);""")
    elif path == "mixin/LivingDamageMixin.java" and minor >= 2:
        text = text.replace('method = "hurt"', 'method = "hurtServer"')
        text = text.replace("float amount, DamageSource source", "float amount, net.minecraft.server.level.ServerLevel level, DamageSource source")
    elif path == "mixin/EntityLootMixin.java" and minor >= 2:
        text = text.replace("world.level.Level", "server.level.ServerLevel").replace("capture(Level level", "capture(ServerLevel level")
        text = text.replace("world/level/Level;", "server/level/ServerLevel;")
        offset = "Lnet/minecraft/world/phys/Vec3;" if minor >= 6 else "F"
        text = text.replace("spawnAtLocation(Lnet/minecraft/world/item/ItemStack;F)",
                            f"spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;{offset})")
    elif path == "mixin/PlayerAttackMixin.java" and minor >= 11:
        text = replace(text, '@ModifyExpressionValue(method = "attack"', '@ModifyExpressionValue(method = "isSweepAttack"')
    elif path == "mixin/ClientWorldUnloadMixin.java" and minor >= 11:
        text = text.replace("disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V",
                            "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V")
    elif path == "mixin/PlayerLootMixin.java" and minor >= 5:
        text = text.replace("@Mixin(ServerPlayer.class)", "@Mixin(net.minecraft.world.entity.LivingEntity.class)")
        text = text.replace("TimeInteractions.toss((ServerPlayer)(Object)this, item);",
                            "if ((Object)this instanceof ServerPlayer player) TimeInteractions.toss(player, item);")
    elif path == "mixin/EntityDataMixin.java" and minor == 5:
        text = text.replace('tag.contains("cleavetime:data") ? tag.getCompound("cleavetime:data").copy() : null;',
                            'tag.getCompound("cleavetime:data").map(CompoundTag::copy).orElse(null);')
    elif path == "mixin/EntityDataMixin.java" and minor >= 6:
        text = text.replace("CompoundTag tag, CallbackInfoReturnable<CompoundTag> ci",
                            "net.minecraft.world.level.storage.ValueOutput output, CallbackInfo ci")
        text = text.replace('tag.put("cleavetime:data", cleavetime$data.copy());',
                            'output.store("cleavetime:data", CompoundTag.CODEC, cleavetime$data.copy());')
        text = text.replace("CompoundTag tag, CallbackInfo ci", "net.minecraft.world.level.storage.ValueInput input, CallbackInfo ci")
        text = text.replace('tag.contains("cleavetime:data") ? tag.getCompound("cleavetime:data").copy() : null;',
                            'input.read("cleavetime:data", CompoundTag.CODEC).map(CompoundTag::copy).orElse(null);')
    return text

def apply(sources, resources, minor, mixins):
    mixins["mixins"].extend(["EntityDataMixin", "EntityJoinMixin", "ServerEntityTickMixin", "PistonTransactionMixin",
                             "ExplosionJournalMixin", "LivingDamageMixin", "PlayerAttackMixin", "DeathLootMixin",
                             "EntityLootMixin", "PlayerDeathMixin", "PlayerLootMixin", "PlacementMixin", "PlacementBlocksMixin",
                             "ItemTargetAccessor"])
    mixins.setdefault("client", []).extend(["ClientEntityTickMixin", "ClientWorldUnloadMixin"])
    if minor >= 2:
        # The 21.2 NeoForge adapter is replaced by the vanilla detonation hook.
        sources.pop("mixin/ExplosionBlocksMixin.java", None)
        sources.pop("time/ExplosionBlocks.java", None)
        if "ExplosionBlocksMixin" in mixins["mixins"]:
            mixins["mixins"].remove("ExplosionBlocksMixin")
    damage = []
    for path, text in list(sources.items()):
        if path.startswith("client/"):
            continue
        if path.startswith("mixin/"):
            text = adapt_mixin(path, text, minor)
        elif path == "CleaveTime.java":
            text = lifecycle(text)
        elif path == "fold/FoldField.java":
            text = fold(text, "StarReturn")
        elif path == "fold/FoldProjectiles.java":
            text = fold(text, "Suspended")
        elif path == "fold/FoldSpell.java":
            text = replace(text, "tick(LevelTickEvent.Pre event) {\n        if (!(event.getLevel() instanceof ServerLevel level)) return;",
                           "tick(ServerLevel level) {")
            text = replace(text, "unload(LevelEvent.Unload event) {\n        if (event.getLevel() instanceof Level level) FoldField.unload(level);\n"
                           "        if (event.getLevel() instanceof ServerLevel level) CASTS.remove(level);",
                           "unload(Level level) {\n        FoldField.unload(level);\n        if (level instanceof ServerLevel server) CASTS.remove(server);")
        elif path == "cleave/SkyCut.java":
            text = replace(text, "login(PlayerEvent.PlayerLoggedInEvent event) {\n        if(event.getEntity() instanceof ServerPlayer p && ",
                           "login(ServerPlayer p) {\n        if(")
        elif path == "cleave/MobCut.java":
            start = text.index("        for (var part : level.")
            end = text.index("        List<Target> targets", start)
            text = text[:start] + """        for (var dragon : level.getDragons()) {
            if (dragon.isAlive() && Arrays.stream(dragon.getSubEntities()).anyMatch(part -> search.intersects(part.getBoundingBox())))
                mobs.add(dragon);
        }
""" + text[end:]
            text = replace(text, "mob.isMultipartEntity()\n                    ? Arrays.stream(mob.getParts())",
                           "mob instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon dragon\n"
                           "                    ? Arrays.stream(dragon.getSubEntities())")
        elif path == "cleave/MobCutTests.java":
            text = replace(text, "dragon.getParts()", "dragon.getSubEntities()")
        elif path == "cleave/FlyingStructure.java" and minor >= 6:
            text = replace(text, """            var shape = new CompoundTag();
            shape.put("blocks",sharingSnapshot ? snapshotBlocks : snapshotBlocks.copy());
            nbt.store(shape);""",
                           '            nbt.buildResult().put("blocks",sharingSnapshot ? snapshotBlocks : snapshotBlocks.copy());')
        elif path in ("time/LocalTime.java", "time/RewindScene.java"):
            text = re.sub(r"\.getLightEmission\(level,\s*(?:p|pos)\)", ".getLightEmission()", text)
        elif path == "time/HourField.java":
            text = replace(text, "secondBeat(EntityTickEvent.Post event) {\n        Entity e=event.getEntity();", "secondBeat(Entity e) {")
        elif path == "time/HourSpells.java":
            text = replace(text, "attack(AttackEntityEvent event) {\n        if(event.getEntity() instanceof ServerPlayer p)\n            remember(",
                           "attack(ServerPlayer p) {\n        remember(")
        elif path == "time/TimeInteractions.java":
            text = interactions(text)
        elif path == "time/BlastRepair.java":
            text = blast_repair(text)
        elif path == "net/FlowerGardenTests.java":
            start = text.index("        java.util.function.Consumer<BlockEvent.EntityPlaceEvent> listener=")
            end = text.index("        return hit[0];", start)
            text = text[:start] + """        var position=new java.util.concurrent.atomic.AtomicReference<>(at);
        dev.cleavetime.fabric.BlockHooks.REPAIR.register((player,pos,before,after)->{
            if (!pos.equals(position.get())) return true;
            hit[0]=true;
            return false;
        });
        try { FlowerSpell.tick(l); }
        finally { position.set(null); }
""" + text[end:]
        elif path == "flower/Wildflower.java":
            text = text.replace("Player.PERSISTED_NBT_TAG", "dev.cleavetime.fabric.EntityData.PLAYER_DATA")
        elif path == "flower/FlowerSpell.java":
            text = replace(text, "        var snapshot=BlockSnapshot.create(l.dimension(),l,at);\n"
                           "        if (!l.setBlock(at,state,Block.UPDATE_CLIENTS)) return;\n"
                           "        if (EventHooks.onBlockPlace(caster,snapshot,Direction.UP)) { snapshot.restore(); return; }",
                           "        if (!dev.cleavetime.fabric.BlockHooks.repair(caster,l,at,state)) return;")
        elif path == "time/HourStructures.java":
            text = body(text, "placed", "ServerPlayer p, Collection<BlockPos> positions",
                        "        if(p.mayBuild()) for(var pos:positions) record(p,pos,p.level().getBlockState(pos));")
        elif path == "time/HarvestHour.java":
            text = replace(text, "if (!CommonHooks.canCropGrow(l, pos, state, true) || l.getBlockState(pos) != state) continue;\n            ", "")
            text = replace(text, "if (l.setBlock(pos, mature, Block.UPDATE_CLIENTS)) CommonHooks.fireCropGrowPost(l, pos, state);",
                           "if (!dev.cleavetime.fabric.BlockHooks.GROW.invoker().allow(caster, pos, state, mature) || l.getBlockState(pos) != state) continue;\n"
                           "            if (l.setBlock(pos, mature, Block.UPDATE_CLIENTS))\n"
                           "                dev.cleavetime.fabric.BlockHooks.GROWN.invoker().accept(l, pos, state);")
        elif path == "time/HourDrops.java":
            text = body(text, "death", "ServerPlayer p",
                        "        var saved=p.getPersistentData().get(Player.PERSISTED_NBT_TAG);\n"
                        "        if(saved instanceof net.minecraft.nbt.CompoundTag tag) tag.remove(LAST);")
            text = text.replace("drops(LivingDropsEvent event)", "drops(net.minecraft.world.entity.LivingEntity mob, List<ItemEntity> items)")
            text = text.replace("event.getEntity()", "mob").replace("event.getDrops()", "items")
            text = text.replace("Player.PERSISTED_NBT_TAG", "dev.cleavetime.fabric.EntityData.PLAYER_DATA")
        elif path == "time/RecallBell.java":
            text = replace(text, "death(LivingDeathEvent e) {\n        var mob=e.getEntity();", "death(LivingEntity mob) {")
            text = text.replace("drops(LivingDropsEvent e)", "drops(LivingEntity mob, List<ItemEntity> items)")
            text = text.replace("e.getEntity()", "mob").replace("e.getDrops()", "items")
        elif path == "ward/RhoAias.java":
            text = replace(text, "void tridentDamage(LivingIncomingDamageEvent event)", "float tridentDamage(net.minecraft.world.damagesource.DamageSource source, float amount)")
            text = text.replace("event.getSource()", "source")
            text = replace(text, "event.setAmount((float)(event.getAmount() * ", "return (float)(amount * ")
            text = re.sub(r"(return \(float\)\(amount \* [^\n]*)\);", r"\1;\n        return amount;", text)
        elif path == "net/FoldGameTests.java":
            text = replace(text, "shot.isAddedToLevel()", "mine.test.getLevel().getEntity(shot.getUUID()) == shot")
        # Amount modifiers use the same incoming damage call site as the ward.
        # Preserve early returns and let subsequent handlers see the new amount.
        for match in reversed(list(re.finditer(r"public static void (\w+)\(LivingIncomingDamageEvent event\) \{", text))):
            end = text.index("\n    }", match.end())
            section = text[match.end():end]
            section = section.replace("event.getEntity()", "victim").replace("event.getSource()", "damageSource")
            section = section.replace("event.getAmount()", "amount").replace("return;", "return amount;")
            section = re.sub(r"event\.setAmount\(([^;]+)\);", r"amount = \1;", section)
            if "event." in section:
                raise ValueError("Unsupported damage event action in " + path)
            signature = (f"public static float {match[1]}(net.minecraft.world.entity.LivingEntity victim, "
                         "net.minecraft.world.damagesource.DamageSource damageSource, float amount) {")
            text = text[:match.start()] + signature + section + "\n        return amount;" + text[end:]
            owner = "dev.cleavetime." + path[:-5].replace("/", ".")
            damage.append(f"        amount = {owner}.{match[1]}(target, source, amount);")
        text = text.replace("((ExplosionBlocks)explosion).cleavetime$affectedBlocks()", "blocks")
        if path in ("time/HourDrops.java", "time/BlastRepair.java"):
            text = re.sub(r"(\w+)\.getTarget\(\)", r"((dev.cleavetime.mixin.ItemTargetAccessor)\1).cleavetime$target()", text)
        text = re.sub(r"(\w+)\.getPersistentData\(\)", r"dev.cleavetime.fabric.EntityData.of(\1)", text)
        text = re.sub(r"^import net\.neoforged\.(?:neoforge\.(?:event\..+|common\.(?:NeoForge|CommonHooks|util\.BlockSnapshot))|bus\.api\.Event);[ \t]*\n", "", text, flags=re.M)
        text = text.replace("import net.neoforged.bus.api.*;", "import net.neoforged.bus.api.SubscribeEvent;\nimport net.neoforged.bus.api.EventPriority;")
        sources[path] = text
    if damage:
        key = "mixin/LivingDamageMixin.java"
        anchor = "        return RhoAias.tridentDamage(source, amount);"
        sources[key] = replace(sources[key], anchor, "\n".join(damage + [anchor]))
