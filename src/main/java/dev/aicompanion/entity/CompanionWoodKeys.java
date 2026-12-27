package dev.aicompanion.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Wood in CompanionObtain's chain. Planks and logs are counted by their wood («#planks/minecraft:oak»); the bare family
 * («#planks») is «any of them»: what a recipe that takes all planks asks for, and what a log of no named wood is sawn into.
 * «#slabs» is a slab of any wood; a slab carried keeps its own id. The stone of tools and furnaces is counted the same way:
 * «#stone» is any of it, «#stone/minecraft:cobblestone» is what a lever or a piston takes and no deepslate is.
 */
final class CompanionWoodKeys {
    static final String LOGS = "#logs", PLANKS = "#planks", SLABS = "#slabs", STONE = "#stone";

    private static final String BAMBOO = "minecraft:bamboo";

    /** The key of the planks of that item's wood; bare for a wood he cannot chop by name (another mod's): any tree may give it. */
    static String planks(Item item) {
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        String wood = id.replaceFirst("_planks$", "");
        return wood.equals(id) || log(wood) == null ? PLANKS : PLANKS + "/" + wood;
    }

    /** The key of a log, a wood block or a stripped one of them by its species; bare for a species CompanionWoodKind does not know. */
    static String logs(Item item) {
        CompanionWoodKind kind = CompanionWoodKind.of(BuiltInRegistries.ITEM.getKey(item).toString());
        return kind == null ? LOGS : LOGS + "/" + wood(kind);
    }

    private static String wood(CompanionWoodKind kind) { return "minecraft:" + kind.name().toLowerCase(Locale.ROOT); }

    /** The wood of a key of one wood («minecraft:oak»), or null. */
    static String of(String key, String family) {
        return key.startsWith(family + "/") ? key.substring(family.length() + 1) : null;
    }

    /** The block's own id for a key of one stone; any other key as it is. */
    static String block(String key) { return key.startsWith(STONE + "/") ? of(key, STONE) : key; }

    /** The block its planks are sawn from as it grows: the log, the stem, or the block of bamboo; null for a wood he does not know. */
    static ResourceLocation log(String wood) {
        if (wood.equals(BAMBOO)) return ResourceLocation.parse(BAMBOO + "_block");
        for (CompanionWoodKind kind : CompanionWoodKind.values())
            if (wood(kind).equals(wood)) return ResourceLocation.parse(wood + (kind == CompanionWoodKind.CRIMSON || kind == CompanionWoodKind.WARPED ? "_stem" : "_log"));
        return null;
    }

    private static boolean counts(String entry, String key) {
        return entry.equals(key) || key.equals(SLABS) && slab(entry) || (key.equals(LOGS) || key.equals(PLANKS) || key.equals(STONE)) && entry.startsWith(key + "/");
    }

    private static boolean slab(String entry) { return entry.endsWith("_slab") && log(entry.substring(0, entry.length() - "_slab".length())) != null; }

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

    /**
     * Saws of slabs out of the bag, up to {@code saws}: three planks of one wood each, a carried log being four of its wood;
     * planks go first, then logs, and what a log leaves over stays as planks. Returns the saws the bag does not make.
     */
    static int saw(Map<String, Integer> bag, int saws) {
        List<String> woods = bag.keySet().stream().filter(entry -> counts(entry, PLANKS) || counts(entry, LOGS))
                .map(entry -> entry.substring(entry.startsWith(PLANKS) ? PLANKS.length() : LOGS.length())).distinct().sorted().toList();
        for (boolean chop : new boolean[]{false, true}) for (String wood : woods) {
            int planks = bag.getOrDefault(PLANKS + wood, 0), logs = bag.getOrDefault(LOGS + wood, 0);
            int made = Math.min(saws, (planks + (chop ? logs * 4 : 0)) / 3);
            if (made == 0) continue;
            int chopped = Math.max(0, (made * 3 - planks + 3) / 4);
            bag.put(LOGS + wood, logs - chopped);
            bag.put(PLANKS + wood, planks + chopped * 4 - made * 3);
            saws -= made;
        }
        return saws;
    }

    /** What an ingredient takes, by key: one that takes planks, logs or slabs of several woods takes any wood, and so it is with stone. */
    static List<String> options(ItemStack[] items, java.util.function.Function<Item, String> key) {
        List<String> options = new ArrayList<>();
        for (ItemStack option : items) { String found = key.apply(option.getItem()); if (!options.contains(found)) options.add(found); }
        for (String family : new String[]{LOGS, PLANKS, STONE}) {
            if (options.stream().filter(option -> option.equals(family) || of(option, family) != null).count() < 2) continue;
            options.removeIf(option -> of(option, family) != null);
            if (!options.contains(family)) options.add(family);
        }
        if (options.stream().filter(CompanionWoodKeys::slab).count() > 1) {
            options.removeIf(CompanionWoodKeys::slab);
            options.add(SLABS);
        }
        return options;
    }

    private CompanionWoodKeys() { }
}
