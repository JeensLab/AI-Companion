package dev.aicompanion.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Wood in CompanionObtain's chain. Planks and logs are counted by their wood («#planks/minecraft:oak»); the bare family
 * («#planks») is «any of them»: what a recipe that takes all planks asks for, and what a log of no named wood is sawn into.
 */
final class CompanionWoodKeys {
    static final String LOGS = "#logs", PLANKS = "#planks";

    /** The key of the planks of that item's wood; bare when the wood has no log to be found by name. */
    static String planks(Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        if (!id.getPath().endsWith("_planks")) return PLANKS;
        String wood = id.getNamespace() + ":" + id.getPath().replace("_planks", "");
        return log(wood) == null ? PLANKS : PLANKS + "/" + wood;
    }

    /** The key of a log, a wood block or a stripped one of them by its wood. */
    static String logs(Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        String path = id.getPath().replaceFirst("^stripped_", ""), wood = path.replaceFirst("_(log|wood|stem|hyphae)$", "");
        return wood.equals(path) ? LOGS : LOGS + "/" + id.getNamespace() + ":" + wood;
    }

    /** The wood of a key of one wood («minecraft:oak»), or null. */
    static String of(String key, String family) {
        return key.startsWith(family + "/") ? key.substring(family.length() + 1) : null;
    }

    /** The block its planks are sawn from as it grows: the log, the stem, or the block of bamboo; null if the game has none. */
    static ResourceLocation log(String wood) {
        for (String end : new String[]{"_log", "_stem", "_block"}) {
            ResourceLocation id = ResourceLocation.parse(wood + end);
            // Only bamboo grows into no log: «<wood>_block» of anything else is no wood at all.
            if ((!end.equals("_block") || id.getPath().equals("bamboo_block")) && BuiltInRegistries.ITEM.containsKey(id)) return id;
        }
        return null;
    }

    private static boolean counts(String entry, String key) {
        return entry.equals(key) || (key.equals(LOGS) || key.equals(PLANKS)) && entry.startsWith(key + "/");
    }

    static int have(Map<String, Integer> bag, String key) {
        return bag.entrySet().stream().filter(entry -> counts(entry.getKey(), key)).mapToInt(Map.Entry::getValue).sum();
    }

    /** Takes up to {@code count} of the key out of the bag and returns how much was taken; «any» takes what has no wood first. */
    static int take(Map<String, Integer> bag, String key, int count) {
        List<String> entries = new ArrayList<>(bag.keySet().stream().filter(entry -> counts(entry, key)).sorted().toList());
        int left = count;
        for (String entry : entries) {
            int taken = Math.min(left, bag.get(entry));
            bag.put(entry, bag.get(entry) - taken);
            left -= taken;
        }
        return count - left;
    }

    /** For a choice among wooden slabs: 0 — his wood (or no slab of a wood at all), 1 — its log stands near, 2 — neither. */
    static int rank(String option, Map<String, Integer> bag, java.util.function.Predicate<Item> near) {
        if (!option.endsWith("_slab")) return 0;
        String wood = option.substring(0, option.length() - "_slab".length());
        ResourceLocation log = log(wood);
        if (log == null || have(bag, PLANKS + "/" + wood) > 0 || have(bag, LOGS + "/" + wood) > 0) return 0;
        return near.test(BuiltInRegistries.ITEM.get(log)) ? 1 : 2;
    }

    /** What an ingredient takes, by key: one that takes planks (or logs) of several woods takes any wood. */
    static List<String> options(ItemStack[] items, java.util.function.Function<Item, String> key) {
        List<String> options = new ArrayList<>();
        for (ItemStack option : items) { String found = key.apply(option.getItem()); if (!options.contains(found)) options.add(found); }
        for (String family : new String[]{LOGS, PLANKS}) {
            if (options.stream().filter(option -> option.equals(family) || of(option, family) != null).count() < 2) continue;
            options.removeIf(option -> of(option, family) != null);
            if (!options.contains(family)) options.add(family);
        }
        return options;
    }

    private CompanionWoodKeys() { }
}
