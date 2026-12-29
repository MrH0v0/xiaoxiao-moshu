"""Gameplay API changes introduced by Minecraft 1.21.2–1.21.4."""
import json
import re


def resource(path: str, data: bytes, minor: int) -> dict[str, bytes]:
    if minor >= 2 and path.startswith("data/cleavetime/recipe/vault_"):
        recipe = json.loads(data)
        recipe["key"] = {k: v["item"] for k, v in recipe["key"].items()}
        data = (json.dumps(recipe, indent=2) + "\n").encode()
    if minor == 2 and path == "cleavetime.mixins.json":
        config = json.loads(data)
        config["mixins"].extend(["ExplosionBlocksMixin", "SwordCooldownMixin"])
        data = (json.dumps(config, indent=2) + "\n").encode()
    if minor >= 9 and path == "cleavetime.mixins.json":
        config = json.loads(data)
        config["mixins"].append("MoonFlightTestMixin")
        data = (json.dumps(config, indent=2) + "\n").encode()
    return {path: data}


def adapt(path: str, text: str, minor: int) -> str:
    if path.startswith("client/"):
        return text

    # The new maximum Y is inclusive. Preserve the old exclusive bound for
    # entity boxes and use the inclusive value directly for block coordinates.
    text = text.replace("getMinBuildHeight()", "getMinY()")
    text = text.replace("getMaxBuildHeight()-1", "getMaxY()")
    text = text.replace("getMaxBuildHeight()", "getMaxY() + 1")
    text = text.replace("Direction.getNearest(", "Direction.getApproximateNearest(")
    text = text.replace(".getNormal()", ".getUnitVec3i()")
    text = text.replace(".registryOrThrow(", ".lookupOrThrow(").replace(".getHolderOrThrow(", ".getOrThrow(")
    text = text.replace("FriendlyByteBuf::readVec3", "input -> input.readVec3()")
    text = text.replace("FriendlyByteBuf::writeVec3", "(output, point) -> output.writeVec3(point)")

    if path.endswith("Tests.java"):
        text = re.sub(r"\b(EntityType\.\w+|type)\.create\((\w+(?:\.\w+\(\))?)\)",
                      r"\1.create(\2, net.minecraft.world.entity.EntitySpawnReason.COMMAND)", text)
        text = text.replace(".hurt(l.damageSources()", ".hurtServer(l, l.damageSources()")

    if path == "net/MoonRiver.java":
        text = text.replace("target.getZ()+.5,p.getYRot(),p.getXRot());",
                            "target.getZ()+.5,Set.of(),p.getYRot(),p.getXRot(),false);")
    elif path == "net/MoonRiverTests.java":
        if minor >= 4:
            text = text.replace("p.setGameMode(GameType.SURVIVAL);", "p.setGameMode(GameType.SURVIVAL);\n            p.setClientLoaded(true);")
        text = text.replace("p.getY(),p.getZ(),false));", "p.getY(),p.getZ(),false,false));")
    if path == "net/AvengerGameTests.java":
        text = text.replace("witness.x+.9,witness.y,witness.z,true)", "witness.x+.9,witness.y,witness.z,true,false)")
    if path in ("net/ClockSurvivalTests.java", "net/AvengerGameTests.java", "net/VaultTreasureTests.java",
                "net/GaeBolgGameTests.java", "net/FlowerGameTests.java", "net/SwordGameTests.java") and minor >= 4:
        # Minecraft ignores damage until the connected client reports its first loaded frame.
        text = text.replace("placeNewPlayer(connection,p,cookie);",
                            "placeNewPlayer(connection,p,cookie);\n        p.setClientLoaded(true);")
    elif path == "net/FoldGameTests.java":
        # ThrowableProjectile now applies inertia before moving. Measure an identical
        # projectile outside the field so we still assert the full native displacement.
        text = text.replace("var shots=List.of(incoming,side,outgoing,blocked);", """var control=EntityType.SNOWBALL.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            control.setPos(center.add(0,12,5));
            control.setDeltaMovement(0,0,-3);
            control.setNoGravity(true);
            level.addFreshEntity(control); mine.entities.add(control);
            level.tickNonPassenger(control);
            double travel = center.z + 5 - control.getZ();
            test.assertTrue(control.isAlive() && Math.abs(travel-2.97)<.005,"Unexpected vanilla snowball drag");
            var shots=List.of(incoming,side,outgoing,blocked);""")
        text = text.replace("side.getZ()-center.z-2", "side.getZ()-center.z-5+travel")
        text = text.replace("outgoing.getX()-center.x-4", "outgoing.getX()-center.x-1-travel")
    elif path == "CleaveTime.java":
        text = text.replace("import net.minecraft.world.item.Tiers;", "import net.minecraft.world.item.ToolMaterial;")
        text = re.sub(r'ITEMS.register\((".*?"), \(\) -> new ProjectedSword\((\d+)\)\)',
                      r'ITEMS.registerItem(\1, properties -> new ProjectedSword(\2, properties))', text)
        text = text.replace("new SwordItem(Tiers.DIAMOND,\n                    properties.attributes(SwordItem.createAttributes(Tiers.DIAMOND, 3, -2.4F)))",
                            "new SwordItem(ToolMaterial.DIAMOND, 3, -2.4F, properties)")
        text = text.replace('.build(ID + ":flying_structure")',
                            '.build(net.minecraft.resources.ResourceKey.create(Registries.ENTITY_TYPE, id("flying_structure")))')
    elif path == "sword/ProjectedSword.java":
        text = text.replace("Tiers", "ToolMaterial")
        text = text.replace("ProjectedSword(int attackBonus)", "ProjectedSword(int attackBonus, Properties properties)")
        text = text.replace("super(ToolMaterial.NETHERITE, new Properties()\n"
                            "                .attributes(createAttributes(ToolMaterial.NETHERITE, attackBonus - ToolMaterial.NETHERITE.getAttackDamageBonus(), -2.4F))",
                            "super(ToolMaterial.NETHERITE, attackBonus - ToolMaterial.NETHERITE.attackDamageBonus(), -2.4F,\n"
                            "                properties")
    elif path == "cleave/CleaveEffects.java":
        text = text.replace("import org.joml.Vector3f;\n", "")
        text = text.replace("new Vector3f(0.94f,0.42f,0.12f)", "0xF06B1F")
    elif path == "cleave/CleavePathTests.java":
        text = text.replace("new GameRules()", "new GameRules(level.enabledFeatures())")
        text = text.replace("new GameRules(new Dynamic", "new GameRules(level.enabledFeatures(), new Dynamic")
    elif path == "cleave/FlyingStructure.java":
        text = text.replace("@Override protected AABB makeBoundingBox() {",
                            "@Override public boolean hurtServer(ServerLevel level, net.minecraft.world.damagesource.DamageSource source, float amount) {\n"
                            "        return false;\n"
                            "    }\n\n"
                            "    @Override protected AABB makeBoundingBox() {")
        if minor >= 4:
            text = text.replace("protected AABB makeBoundingBox()", "protected AABB makeBoundingBox(Vec3 position)")
            text = text.replace("super.makeBoundingBox() : localBounds.move(position())",
                                "super.makeBoundingBox(position) : localBounds.move(position)")
            text = text.replace("sendParticles(viewer, material, true,", "sendParticles(viewer, material, true, false,")
    elif path == "cleave/MobCut.java" and minor >= 4:
        text = text.replace("level.getPartEntities()", "level.dragonParts()")
    elif path == "sword/SwordExcavation.java":
        text = text.replace(".setUnsaved(true)", ".markUnsaved()")
    elif path == "combat/SpellDamage.java":
        text = text.replace("target.hurt(spell,", "target.hurtServer(level, spell,")
    elif path == "combat/DamageCapTests.java":
        text = text.replace("boolean hurt(DamageSource", "boolean hurtServer(ServerLevel level, DamageSource")
        text = text.replace("super.hurt(source,", "super.hurtServer(level, source,")
        text = text.replace(".hurt(magic,", ".hurtServer(level, magic,")
        text = text.replace(".hurt(spell,", ".hurtServer(level, spell,")
    elif path == "mixin/SpellPriorityMixin.java":
        text = text.replace('method="hurt"', 'method="hurtServer"')
        if minor >= 5:
            text = text.replace('method="hurtServer",at=@At(value="INVOKE",\n            target="Lnet/neoforged/neoforge/common/CommonHooks;onDamageBlock',
                                'method="applyItemBlocking",at=@At(value="INVOKE",\n            target="Lnet/neoforged/neoforge/common/CommonHooks;onDamageBlock')
            text = text.replace("DamageContainer;Z)Lnet/neoforged", "DamageContainer;FZ)Lnet/neoforged")
    elif path == "mixin/SpellMeleeMixin.java":
        text = text.replace("world/entity/Entity;hurt(", "world/entity/Entity;hurtOrSimulate(")
        if minor >= 11:
            text = text.replace("damagesource/DamageSources;playerAttack(Lnet/minecraft/world/entity/player/Player;",
                                "entity/player/Player;createAttackSource(Lnet/minecraft/world/item/ItemStack;")
    elif path == "ward/RhoAias.java":
        text = text.replace("arrow.spawnAtLocation(", "arrow.spawnAtLocation(level, ")
    elif path == "time/HourSpells.java":
        text = text.replace("if(v.horizontalDistanceSqr()<.00005) return pts;",
                            "if(v.horizontalDistanceSqr()<.00005) return pts;\n"
                            "            var rails = new net.minecraft.world.entity.vehicle.OldMinecartBehavior(cart);")
        text = text.replace("cart.getPosOffs(", "rails.getPosOffs(")
    elif path == "time/HourSpellTests.java":
        text = text.replace("new Minecart(l,pos.getX()+.5,pos.getY()+.1,pos.getZ()+.5);",
                            "new Minecart(EntityType.MINECART,l);\n"
                            "        cart.setInitialPos(pos.getX()+.5,pos.getY()+.1,pos.getZ()+.5);")
    elif path == "time/HourDrops.java" and minor >= 4:
        text = text.replace('private static final String SOURCE=', 'private static final TicketType<Integer> GRAVE =\n'
                            '            TicketType.create("cleavetime_grave", Integer::compare, 5);\n'
                            '    private static final String SOURCE=')
        text = text.replace("TicketType.POST_TELEPORT", "GRAVE").replace("POST_TELEPORT expires", "GRAVE expires")
    elif path == "time/ReturnHour.java":
        text = text.replace('home.getFloat("pitch"))) {', 'home.getFloat("pitch"), false)) {')
    elif path == "time/LocalTime.java":
        text = text.replace("past.forLoad(),level,e -> e", "past.forLoad(),level,net.minecraft.world.entity.EntitySpawnReason.LOAD,e -> e")
        text = re.sub(r"new ClientboundTeleportEntityPacket\((\w+)\)",
                      r"ClientboundTeleportEntityPacket.teleport(\1.getId(), net.minecraft.world.entity.PositionMoveRotation.of(\1), Set.of(), \1.onGround())", text)
    elif path == "time/RecallBell.java":
        text = text.replace("EntityType.create(f.body.copy(),l)", "EntityType.create(f.body.copy(),l,net.minecraft.world.entity.EntitySpawnReason.LOAD)")
    elif path == "time/BlastRepair.java":
        text = text.replace("!e.getExplosion().interactsWithBlocks()",
                            "e.getExplosion().getBlockInteraction() == net.minecraft.world.level.Explosion.BlockInteraction.KEEP")
    elif path in ("mixin/VaultLootCountMixin.java", "mixin/VaultLootChanceMixin.java"):
        text = text.replace("context.getParamOrNull(", "context.getOptionalParameter(")
    elif path in ("mixin/VaultCombatMixin.java", "mixin/SpellHitMixin.java"):
        text = text.replace('method="hurt"', 'method="hurtServer"')
        text = text.replace("DamageSource source,float", "ServerLevel level,DamageSource source,float")
    elif path == "mixin/FoldArrowMixin.java":
        text = text.replace("@Shadow protected boolean inGround;", "@Shadow protected abstract boolean isInGround();")
        text = text.replace("return inGround", "return isInGround()")
        # Vanilla now applies drag to the original velocity in applyInertia.
        text = text[:text.index('    @Redirect(method="tick",')] + "}\n"
    elif path == "mixin/WardArrowMixin.java":
        text = text.replace('method="tick"', 'method="stepMoveAndHit"')
        text = text.replace("level.clip(new ClipContext", "level.clipIncludingBorder(new ClipContext")
    if minor == 2 and path in ("time/BlastRepair.java", "time/TimeInteractions.java"):
        text = re.sub(r"(\w+)\.getAffectedBlocks\(\)", r"((ExplosionBlocks)\1.getExplosion()).cleavetime$affectedBlocks()", text)
    return text
