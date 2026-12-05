package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** The sealing blocks held back mid-column ({@link CompanionMineSite#hold}) in the save, apart from the mine record (moved out of {@link CompanionMineSite}). */
final class CompanionMineHeldNbt {
    private CompanionMineHeldNbt() { }

    static void save(CompoundTag tag, List<CompanionMineSite.Held> held) {
        if (held.isEmpty()) return;
        ListTag list = new ListTag();
        for (CompanionMineSite.Held drop : held) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("Pos", drop.pos().asLong());
            ListTag stacks = new ListTag();
            for (ItemStack stack : drop.drops()) {
                CompoundTag item = new CompoundTag();
                item.putString("Item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                item.putInt("Count", stack.getCount());
                stacks.add(item);
            }
            entry.put("Drops", stacks);
            list.add(entry);
        }
        tag.put(CompanionMineSite.HELD_KEY, list);
    }

    /** The held drops of {@code tag} into {@code held} (cleared first), at most {@code max}. */
    static void load(CompoundTag tag, List<CompanionMineSite.Held> held, int max) {
        held.clear();
        ListTag list = tag.getList(CompanionMineSite.HELD_KEY, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && held.size() < max; i++) {
            CompoundTag entry = list.getCompound(i);
            if (!entry.contains("Pos", Tag.TAG_LONG)) continue;
            List<ItemStack> drops = new ArrayList<>();
            ListTag stacks = entry.getList("Drops", Tag.TAG_COMPOUND);
            for (int j = 0; j < stacks.size(); j++) {
                CompoundTag item = stacks.getCompound(j);
                ResourceLocation id = ResourceLocation.tryParse(item.getString("Item"));
                int count = Math.max(0, Math.min(64, item.getInt("Count")));
                if (id == null || count == 0) continue;
                BuiltInRegistries.ITEM.getOptional(id).ifPresent(found -> drops.add(new ItemStack(found, count)));
            }
            if (!drops.isEmpty()) held.add(new CompanionMineSite.Held(BlockPos.of(entry.getLong("Pos")), drops));
        }
    }
}
