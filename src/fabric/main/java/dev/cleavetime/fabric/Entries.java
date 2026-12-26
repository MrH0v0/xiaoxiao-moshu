package dev.cleavetime.fabric;

import dev.cleavetime.CleaveTime;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Register the common declarations during Fabric's initializer, before registries freeze. */
public final class Entries {
    public record Ref<T>(T get) implements Supplier<T> {}
    public record ItemRef<T extends Item>(T get) implements Supplier<T> {
        public ItemStack toStack() { return new ItemStack(get); }
    }

    public static <T, V extends T> Ref<V> add(Registry<T> registry, String name, Supplier<V> factory) {
        V value = factory.get();
        Registry.register(registry, CleaveTime.id(name), value);
        return new Ref<>(value);
    }

    public static <T extends Item> ItemRef<T> item(String name, Function<Item.Properties, T> factory) {
        return item(name, new Item.Properties(), factory);
    }

    public static ItemRef<Item> simple(String name, Item.Properties properties) {
        return item(name, properties, Item::new);
    }

    private static <T extends Item> ItemRef<T> item(String name, Item.Properties properties, Function<Item.Properties,T> factory) {
        T value = factory.apply(properties);
        Registry.register(BuiltInRegistries.ITEM, CleaveTime.id(name), value);
        return new ItemRef<>(value);
    }

    private Entries() {}
}
