package dev.cleavetime.time;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;

/** Keep the rewind journal's NBT representation with the world's registry context. */
public final class SnapshotData {
    private SnapshotData() {}

    public static TagValueOutput output(Level level) {
        return TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
    }

    public static ValueInput input(Level level, CompoundTag tag) {
        return TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag);
    }

    public static CompoundTag withoutId(Entity entity) {
        var output = output(entity.level());
        entity.saveWithoutId(output);
        return output.buildResult();
    }

    public static boolean save(Entity entity, CompoundTag tag) {
        var output = output(entity.level());
        if (!entity.saveAsPassenger(output)) return false;
        output.buildResult().entrySet().forEach(entry -> tag.put(entry.getKey(), entry.getValue()));
        return true;
    }

    public static CompoundTag inventory(Inventory inventory) {
        var output = output(inventory.player.level());
        inventory.save(output.list("items", ItemStackWithSlot.CODEC));
        return output.buildResult();
    }

    public static void restore(Inventory inventory, CompoundTag tag) {
        inventory.load(input(inventory.player.level(), tag).listOrEmpty("items", ItemStackWithSlot.CODEC));
    }
}
