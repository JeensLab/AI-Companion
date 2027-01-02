package dev.aicompanion.entity;

import dev.aicompanion.inventory.CompanionEquipmentContainer;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

final class CompanionEquipment {
    /** A player's shield takes no wear from a blow weaker than this. */
    private static final float SHIELD_WEARS_FROM = 3;
    final CompanionEntity c;

    CompanionEquipment(CompanionEntity c) { this.c = c; this.gifts = new CompanionToolGift(c); }

    public String getEquipmentForAi() {
        List<String> equipment = new java.util.ArrayList<>();
        for (EquipmentSlot slot : CompanionEquipmentContainer.SLOTS) {
            ItemStack stack = c.getItemBySlot(slot);
            equipment.add(slot.getName() + "=" + (stack.isEmpty() ? "пусто" : BuiltInRegistries.ITEM.getKey(stack.getItem())
                    + " x" + stack.getCount() + (stack.isDamageableItem() ? " (прочность " + (stack.getMaxDamage() - stack.getDamageValue()) + ")" : "")));
        }
        return String.join(", ", equipment);
    }

    public CompanionActionResult equipItem(String requested, String slotName) {
        var result = "armor".equals(requested) ? equipArmorSet() : equipItemInternal(requested, slotName);
        if (result.success() && ("mainhand".equals(slotName) || "auto".equals(slotName) && matchesEquipment(c.getMainHandItem(), requested)))
            preferCurrentWeapon();
        if (result.success() && isShield(c.getOffhandItem()) && matchesEquipment(c.getOffhandItem(), requested)) c.ownShieldOff = false;
        if (result.success()) c.animateAction(4, c.blockPosition(), c.getMainHandItem());
        return c.recordActionResult(result);
    }

    /** «Надень всё»: every armor slot gets the best piece the bag has for it; the reply says what went on and what the bag lacks. */
    private CompanionActionResult equipArmorSet() {
        String[][] pieces = {{"helmet", "head", "шлема"}, {"chestplate", "chest", "нагрудника"}, {"leggings", "legs", "поножей"}, {"boots", "feet", "ботинок"}};
        var put = new java.util.ArrayList<String>();
        var already = new java.util.ArrayList<String>();
        var missing = new java.util.ArrayList<String>();
        var failed = new java.util.ArrayList<String>();
        for (String[] piece : pieces) {
            EquipmentSlot slot = equipmentSlot(piece[1]);
            ItemStack worn = c.getItemBySlot(slot);
            // Only real armor: elytra, a carved pumpkin or a head are worn there too, but are no part of a set; one already
            // on stays (he does not swap the elytra away), one in the bag is not put on.
            ItemStack best = ItemStack.EMPTY;
            for (ItemStack stack : c.companionInventory)
                if (stack.getItem() instanceof net.minecraft.world.item.ArmorItem && matchesEquipment(stack, piece[0]) && !c.carriedForPlayer(stack)
                        && stack.canEquip(slot, c) && (best.isEmpty() || equipmentScore(stack, slot) > equipmentScore(best, slot))) best = stack;
            boolean keep = !worn.isEmpty() && (!(worn.getItem() instanceof net.minecraft.world.item.ArmorItem)
                    || best.isEmpty() || equipmentScore(worn, slot) >= equipmentScore(best, slot));
            if (keep) { already.add(worn.getHoverName().getString()); continue; }
            if (best.isEmpty()) { missing.add(piece[2]); continue; }
            var result = equipItemInternal(BuiltInRegistries.ITEM.getKey(best.getItem()).toString(), piece[1]);
            if (result.success()) put.add(c.getItemBySlot(slot).getHoverName().getString());
            else failed.add(result.message());
        }
        if (put.isEmpty() && already.isEmpty() && failed.isEmpty()) return CompanionActionResult.failed("В моей сумке нет брони.");
        // One sentence per kind: the voice reads it, and «Надел: … Надел: … Надел: …» sounds like a stuck record.
        String text = (put.isEmpty() ? "" : "Надел: " + list(put) + ".") + (already.isEmpty() ? "" : " Уже надето: " + list(already) + ".")
                + (missing.isEmpty() ? "" : " В сумке нет " + list(missing) + ".") + (failed.isEmpty() ? "" : " " + String.join(" ", failed));
        return put.isEmpty() && already.isEmpty() ? CompanionActionResult.failed(text.strip()) : CompanionActionResult.ok(text.strip());
    }

    private static String list(java.util.List<String> words) {
        return words.size() == 1 ? words.getFirst() : String.join(", ", words.subList(0, words.size() - 1)) + " и " + words.getLast();
    }

    CompanionActionResult equipForSupport(String itemId) {
        return equipItemInternal(itemId, "mainhand");
    }

    CompanionActionResult equipForWork(String itemId) { return equipItemInternal(itemId, "mainhand"); }

    private CompanionActionResult equipItemInternal(String requested, String slotName) {
        if (c.level().isClientSide) return CompanionActionResult.failed("Экипировка меняется на сервере мира.");
        EquipmentSlot explicit = "auto".equals(slotName) ? null : equipmentSlot(slotName);
        if (explicit == null && !"auto".equals(slotName)) return CompanionActionResult.failed("Неизвестный слот экипировки.");
        for (EquipmentSlot slot : CompanionEquipmentContainer.SLOTS) {
            if ((explicit == null || explicit == slot) && matchesEquipment(c.getItemBySlot(slot), requested)) {
                return CompanionActionResult.ok("Уже экипирован: " + c.getItemBySlot(slot).getHoverName().getString() + ".");
            }
        }
        int source = -1;
        double best = -Double.MAX_VALUE;
        for (int index = 0; index < c.companionInventory.size(); index++) {
            ItemStack stack = c.companionInventory.get(index);
            if (!matchesEquipment(stack, requested) || c.carriedForPlayer(stack)) continue;
            EquipmentSlot destination = explicit == null ? c.getEquipmentSlotForItem(stack) : explicit;
            if (!java.util.Arrays.asList(CompanionEquipmentContainer.SLOTS).contains(destination)) continue;
            if (destination.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && !stack.canEquip(destination, c)) continue;
            double score = equipmentScore(stack, destination);
            if (score > best) { source = index; best = score; }
        }
        if (source < 0) return CompanionActionResult.failed("В моей сумке нет подходящего предмета «" + requested + "» для этого слота.");
        ItemStack selected = c.companionInventory.get(source);
        EquipmentSlot destination = explicit == null ? c.getEquipmentSlotForItem(selected) : explicit;
        ItemStack previous = c.getItemBySlot(destination);
        if (destination.getType() == EquipmentSlot.Type.HUMANOID_ARMOR
                && net.minecraft.world.item.enchantment.EnchantmentHelper.has(previous,
                net.minecraft.world.item.enchantment.EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) {
            return CompanionActionResult.failed("Не могу снять предмет с проклятием несъёмности.");
        }
        NonNullList<ItemStack> before = copyBag();
        ItemStack incoming = selected.split(1);
        ItemStack toStore = previous.copy();
        if (!toStore.isEmpty() && !c.storeInCompanionInventory(toStore)) {
            restoreBag(before);
            // No cell for what the slot held: the two trade places, as a player swaps them. The whole stack goes on him (eyes of
            // ender, pearls) and the old item takes its cell. Armor slots take one item, so a stack of several is refused there.
            incoming = before.get(source);
            if (destination.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && incoming.getCount() > 1)
                return CompanionActionResult.failed("В сумке нет места для прежнего предмета. Освободи ячейку.");
            c.companionInventory.set(source, previous);
        }
        c.setItemSlot(destination, incoming);
        dev.aicompanion.CompanionDiagnostics.event(c.diagnostics.trace(), "equipment_changed", "entity", c.getUUID(), "slot", destination.getName(),
                "before", previous.isEmpty() ? "empty" : BuiltInRegistries.ITEM.getKey(previous.getItem()),
                "after", BuiltInRegistries.ITEM.getKey(incoming.getItem()), "requested", requested);
        c.refreshInventorySummary();
        return CompanionActionResult.ok((destination.getType() == EquipmentSlot.Type.HUMANOID_ARMOR ? "Надел: " : "Взял в "
                + (destination == EquipmentSlot.OFFHAND ? "левую" : "правую") + " руку: ") + incoming.getHoverName().getString() + ".");
    }

    public CompanionActionResult unequipItem(String slotName) {
        boolean shield = slotName.equals("offhand") && isShield(c.getOffhandItem());
        var result = unequipForSupport(slotName);
        if (result.success() && (slotName.equals("mainhand") || slotName.equals("auto"))) c.preferredWeapon = "";
        if (result.success() && shield) c.ownShieldOff = true;
        if (result.success()) c.animateAction(4, c.blockPosition(), ItemStack.EMPTY);
        return c.recordActionResult(result);
    }

    CompanionActionResult unequipForSupport(String slotName) {
        EquipmentSlot slot = equipmentSlot(slotName);
        if (slot == null) return CompanionActionResult.failed("Укажи слот: mainhand, offhand, head, chest, legs или feet.");
        ItemStack equipped = c.getItemBySlot(slot);
        if (equipped.isEmpty()) return CompanionActionResult.ok("Эта ячейка уже пуста.");
        if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && net.minecraft.world.item.enchantment.EnchantmentHelper.has(equipped,
                net.minecraft.world.item.enchantment.EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) {
            return CompanionActionResult.failed("Не могу снять предмет с проклятием несъёмности.");
        }
        NonNullList<ItemStack> before = copyBag();
        ItemStack offered = equipped.copy();
        if (!c.storeInCompanionInventory(offered)) {
            restoreBag(before);
            return CompanionActionResult.failed("В сумке нет места для снятого предмета.");
        }
        c.setItemSlot(slot, ItemStack.EMPTY);
        return CompanionActionResult.ok("Убрал в сумку: " + equipped.getHoverName().getString() + ".");
    }

    NonNullList<ItemStack> copyBag() {
        NonNullList<ItemStack> copy = NonNullList.withSize(c.companionInventory.size(), ItemStack.EMPTY);
        for (int index = 0; index < copy.size(); index++) copy.set(index, c.companionInventory.get(index).copy());
        return copy;
    }

    private void restoreBag(List<ItemStack> bag) {
        for (int index = 0; index < bag.size(); index++) c.companionInventory.set(index, bag.get(index).copy());
        c.refreshInventorySummary();
    }

    public static EquipmentSlot equipmentSlot(String name) {
        return switch (name) {
            case "mainhand", "auto" -> EquipmentSlot.MAINHAND;
            case "offhand" -> EquipmentSlot.OFFHAND;
            case "head" -> EquipmentSlot.HEAD;
            case "chest" -> EquipmentSlot.CHEST;
            case "legs" -> EquipmentSlot.LEGS;
            case "feet" -> EquipmentSlot.FEET;
            default -> null;
        };
    }

    private boolean matchesEquipment(ItemStack stack, String requested) {
        if (stack.isEmpty()) return false;
        return switch (requested) {
            case "sword" -> stack.is(ItemTags.SWORDS);
            case "axe" -> stack.is(ItemTags.AXES);
            case "pickaxe" -> stack.is(ItemTags.PICKAXES);
            case "shovel" -> stack.is(ItemTags.SHOVELS);
            case "hoe" -> stack.is(ItemTags.HOES);
            case "shield" -> stack.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK);
            case "helmet" -> c.getEquipmentSlotForItem(stack) == EquipmentSlot.HEAD;
            case "chestplate" -> c.getEquipmentSlotForItem(stack) == EquipmentSlot.CHEST;
            case "leggings" -> c.getEquipmentSlotForItem(stack) == EquipmentSlot.LEGS;
            case "boots" -> c.getEquipmentSlotForItem(stack) == EquipmentSlot.FEET;
            default -> requested.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        };
    }

    boolean betterThanWorn(ItemStack piece, EquipmentSlot slot) {
        ItemStack worn = c.getItemBySlot(slot);
        return worn.isEmpty() || worn.getItem() instanceof net.minecraft.world.item.ArmorItem && equipmentScore(piece, slot) > equipmentScore(worn, slot);
    }

    private double equipmentScore(ItemStack stack, EquipmentSlot slot) {
        boolean armor = slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
        var relevant = stack.getAttributeModifiers().modifiers().stream()
                .filter(entry -> entry.attribute().equals(armor ? Attributes.ARMOR : Attributes.ATTACK_DAMAGE)).toList();
        double score = new net.minecraft.world.item.component.ItemAttributeModifiers(relevant, true).compute(armor ? 0 : 1, slot);
        // Diamond and netherite guard alike and differ in toughness: without it a worn netherite piece gave way to a fresh diamond one.
        if (armor && stack.getItem() instanceof net.minecraft.world.item.ArmorItem piece) score += Math.min(piece.getToughness(), 9) / 10;
        return score * 10000 + (stack.isDamageableItem() ? stack.getMaxDamage() - stack.getDamageValue() : 0);
    }

    /**
     * The hand item a tool for the block replaced, kept to be put back after the break (issue #105). Null when nothing is pending:
     * the work puts the tool away when it ends or is cancelled, so a hand kept for one break is not restored into another.
     */
    private ItemStack handBeforeTool;

    /** A kept hand the dig itself ended is no longer owed: the recovery restores its own hand instead. */
    public void forgetKeptHand() { handBeforeTool = null; }

    /** The tool that breaks this block best goes into his hand and stays there: for the paths that break many blocks in a row. */
    public void selectToolForBlock(BlockState state) { takeToolForBlock(state, false); }

    /** The same, keeping what was in his hand for {@link #putToolAway()} after the break. */
    public void takeToolForBlock(BlockState state) { takeToolForBlock(state, true); }

    /**
     * The Silk Touch tool that gives the block itself goes into his hand, keeping the hand for {@link #putToolAway()}; false when
     * he carries none of the kind. A plain tool of the same kind would give the block's drop, not the block.
     */
    public boolean takeSilkToolForBlock(BlockState state) {
        ItemStack best = CompanionTools.bestSilkToolForBlock(c, state);
        if (best.isEmpty()) return false;
        if (best == c.getMainHandItem()) return true;
        ItemStack previous = c.getMainHandItem().copy();
        if (best == c.getOffhandItem()) {
            if (!c.unequipForSupport("offhand").success()) return false;
            best = CompanionTools.bestSilkToolForBlock(c, state);
            if (best.isEmpty()) return false;
            if (best == c.getMainHandItem()) return true;
        }
        if (!equipStackForWork(best).success()) return false;
        if (handBeforeTool == null) handBeforeTool = previous;
        return true;
    }

    /** Puts back what was in his hand before the tool for the block: that same stack goes into the hand again, the tool into the bag. */
    public void putToolAway() {
        ItemStack previous = handBeforeTool;
        handBeforeTool = null;
        if (previous == null) return;
        if (previous.isEmpty()) { unequipForSupport("mainhand"); return; }
        // The stack he held, not the first of its item: a plain pickaxe comes back, not the Efficiency one he broke with.
        ItemStack same = findInBag(previous);
        if (!same.isEmpty()) { equipStackForWork(same); return; }
        equipForSupport(BuiltInRegistries.ITEM.getKey(previous.getItem()).toString());
    }

    private ItemStack findInBag(ItemStack like) {
        for (ItemStack stack : c.companionInventory)
            if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, like)) return stack;
        return ItemStack.EMPTY;
    }

    /**
     * The chosen stack itself goes into his hand, not a stack of the same item: the one the work picked (the fastest, the enchanted
     * one) is the one that wears. The hand item it replaces goes into the bag first; with no room for it the two trade places, as a
     * player swaps them: the whole stack goes into the hand, the hand item takes its cell and no cell is needed. Only a tool of the
     * other hand (no cell of its own) is refused then.
     */
    CompanionActionResult equipStackForWork(ItemStack chosen) {
        if (c.level().isClientSide) return CompanionActionResult.failed("Экипировка меняется на сервере мира.");
        if (chosen.isEmpty()) return CompanionActionResult.failed("В руке нечего взять.");
        NonNullList<ItemStack> before = copyBag();
        ItemStack previous = c.getMainHandItem();
        int slot = bagSlotOf(chosen);
        ItemStack toStore = previous.copy();
        ItemStack incoming;
        if (!toStore.isEmpty() && !c.storeInCompanionInventory(toStore)) {
            // The bag has no cell for what his hand held (a full bag, a stack that only half fits): the chosen stack leaves its
            // own cell for it.
            if (slot < 0) {
                restoreBag(before);
                return CompanionActionResult.failed("В сумке нет места для прежнего предмета. Освободи ячейку.");
            }
            incoming = before.get(slot);
            restoreBag(before);
            c.companionInventory.set(slot, previous);
            c.setItemSlot(EquipmentSlot.MAINHAND, incoming);
        } else {
            incoming = chosen.split(1);
            c.setItemSlot(EquipmentSlot.MAINHAND, incoming);
        }
        String id = BuiltInRegistries.ITEM.getKey(incoming.getItem()).toString();
        dev.aicompanion.CompanionDiagnostics.event(c.diagnostics.trace(), "equipment_changed", "entity", c.getUUID(), "slot", "mainhand",
                "before", previous.isEmpty() ? "empty" : BuiltInRegistries.ITEM.getKey(previous.getItem()),
                "after", id, "requested", id);
        c.refreshInventorySummary();
        return CompanionActionResult.ok("Взял в правую руку: " + incoming.getHoverName().getString() + ".");
    }

    /** The bag cell this very stack lies in, or -1 for a stack of a hand. */
    private int bagSlotOf(ItemStack stack) {
        for (int slot = 0; slot < c.companionInventory.size(); slot++)
            if (c.companionInventory.get(slot) == stack) return slot;
        return -1;
    }

    private void takeToolForBlock(BlockState state, boolean keepPrevious) {
        // The switch off: he breaks with whatever he happens to hold, as a player who does not bother changing tools.
        if (!c.rightToolForBlock()) return;
        // This path leaves the tool in his hand: a hand kept for a restore belongs to another break.
        if (!keepPrevious) handBeforeTool = null;
        ItemStack best = CompanionTools.bestToolForBlock(c, state);
        if (best.isEmpty()) {
            // Nothing of his speeds the block up: a tool of another class is no faster than a bare hand, and a player puts it away
            // rather than digs with it in the way (the shovel branch emptied the hand like this).
            if (!CompanionTools.wrongToolForBlock(c, c.getMainHandItem(), state)) return;
            ItemStack previous = c.getMainHandItem().copy();
            if (!c.unequipForSupport("mainhand").success()) return;
            if (keepPrevious && handBeforeTool == null) handBeforeTool = previous;
            return;
        }
        if (best == c.getMainHandItem()) return;
        ItemStack previous = c.getMainHandItem().copy();
        if (best == c.getOffhandItem()) {
            // The whole offhand stack goes into the bag first, as unequipping it does; the fastest stack is then taken from there.
            if (!c.unequipForSupport("offhand").success()) return;
            best = CompanionTools.bestToolForBlock(c, state);
            if (best.isEmpty() || best == c.getMainHandItem()) return;
        }
        if (!equipStackForWork(best).success()) return;
        if (keepPrevious && handBeforeTool == null) handBeforeTool = previous;
    }

    /**
     * A piece that was on him when he died goes back on as he takes it up, that very stack (ticket 294: it lay in his bag for seven
     * minutes), unless something as good is on him. So does armor the player threw to him; anything else he picks up stays in the bag.
     */
    void putBackOn(net.minecraft.world.entity.item.ItemEntity fell) {
        gifts.received(fell);
        String was = fell.getPersistentData().getString(CompanionBag.WORN);
        if (was.isEmpty() || !fell.getPersistentData().hasUUID(CompanionBag.BELONGINGS)
                || !fell.getPersistentData().getUUID(CompanionBag.BELONGINGS).equals(c.getOwnerId())) return;
        wearTaken(fell.getItem(), EquipmentSlot.byName(was), "worn_at_death");
    }

    /** Armor the player threw to him, just taken into the bag: on him at once, in a fight too, unless something as good is on. Not a cursed piece he could not take off. */
    boolean wearGift(ItemStack gift) {
        if (!(gift.getItem() instanceof net.minecraft.world.item.ArmorItem) || c.carriedForPlayer(gift) || net.minecraft.world.item.enchantment.EnchantmentHelper.has(gift,
                net.minecraft.world.item.enchantment.EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) return false;
        EquipmentSlot slot = c.getEquipmentSlotForItem(gift);
        return slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && wearTaken(gift, slot, "gift");
    }

    private boolean wearTaken(ItemStack taken, EquipmentSlot slot, String why) {
        if (c.inventoryViewers > 0) return false;
        ItemStack worn = c.getItemBySlot(slot);
        if (!worn.isEmpty() && (!(worn.getItem() instanceof net.minecraft.world.item.ArmorItem) || equipmentScore(worn, slot) >= equipmentScore(taken, slot)
                || net.minecraft.world.item.enchantment.EnchantmentHelper.has(worn, net.minecraft.world.item.enchantment.EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE))) return false;
        for (int index = 0; index < c.companionInventory.size(); index++) {
            ItemStack kept = c.companionInventory.get(index);
            if (!ItemStack.matches(kept, taken)) continue;
            c.companionInventory.set(index, worn.copy()); // one for one: what he wore takes its cell
            c.setItemSlot(slot, kept);
            dev.aicompanion.CompanionDiagnostics.event(c.diagnostics.trace(), "equipment_changed", "entity", c.getUUID(), "slot", slot.getName(),
                    "before", worn.isEmpty() ? "empty" : BuiltInRegistries.ITEM.getKey(worn.getItem()),
                    "after", BuiltInRegistries.ITEM.getKey(kept.getItem()), "requested", why);
            c.refreshInventorySummary();
            return true;
        }
        return false;
    }

    /** What the player threw to him, judged once a second with the hands' own upkeep. */
    final CompanionToolGift gifts;

    /**
     * His own shield goes into his empty left hand and stays there, as a player keeps one (owner 03.12): ready for a blow out of
     * nowhere, and back after work that needed the hand. Not a shield he carries for the player, nor after «сними щит».
     */
    void wearOwnShield() {
        gifts.tick();
        if (ownShieldOn && !c.ownShieldOff && c.getOffhandItem().isEmpty()) equipItemInternal("shield", "offhand");
    }
    /** The player's setting «Свой щит в левой руке» (not saved); off, a shield is worn only when he is told and none is made. */
    boolean ownShieldOn = true;

    private static boolean isShield(ItemStack stack) { return stack.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK); }

    public void selectWeaponForCombat() {
        // The crystals of the End are shot with no target set: the sword the player chose must not come back mid-draw.
        if (c.archery.wants(c.getTarget()) || c.endCrystals.shooting()) {
            if (!(c.getMainHandItem().getItem() instanceof net.minecraft.world.item.BowItem)) equipItemInternal("minecraft:bow", "mainhand");
            return;
        }
        if (!c.preferredWeapon.isEmpty()) {
            if (matchesEquipment(c.getMainHandItem(), c.preferredWeapon)) return;
            if (equipItemInternal(c.preferredWeapon, "mainhand").success()) return;
        }
        ItemStack choice = betterThanHand();
        if (!choice.isEmpty()) equipItemInternal(BuiltInRegistries.ITEM.getKey(choice.getItem()).toString(), "mainhand");
    }

    /** The bag's weapon that beats what he holds, or empty. */
    private ItemStack betterThanHand() {
        ItemStack choice = bestWeapon(stack -> stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES));
        // No sword or axe in the bag or the hand: the hardest-hitting pickaxe, as a player would; a stone pickaxe against a zombie
        // is an even trade he can lose by one blow while an iron one lies in the bag. The hand is not in the bag: a held sword stays.
        ItemStack hand = c.getMainHandItem();
        if (choice.isEmpty() && !hand.is(ItemTags.SWORDS) && !hand.is(ItemTags.AXES)) choice = bestWeapon(stack -> stack.is(ItemTags.PICKAXES));
        return !choice.isEmpty() && meleeScore(choice) > meleeScore(hand) ? choice : ItemStack.EMPTY;
    }

    /** A blow at a foe in reach with the bow out for a far one: the blade's, if he has one. With anything else in hand, or no blade, the blow is of what he holds. */
    void blowPastTheBow(Runnable blow) {
        if (c.getMainHandItem().getItem() instanceof net.minecraft.world.item.BowItem && hasMeleeWeapon()) blowWithWeapon(blow);
        else blow.run();
    }

    /**
     * A blow with the weapon {@link #selectWeaponForCombat} would take (no bow) or a pickaxe over a bare hand, for a goal that must keep its tool: the two trade places for the blow alone and are
     * back after it, the same stacks in the same cells. The game gives a new hand item its damage only on the next tick, so it is given and taken back here.
     */
    void blowWithWeapon(Runnable blow) {
        ItemStack held = c.getMainHandItem(), weapon = ItemStack.EMPTY;
        String chosen = c.preferredWeapon;
        if (!chosen.isEmpty() && matchesEquipment(held, chosen)) weapon = held;
        else if (!chosen.isEmpty()) weapon = bestWeapon(stack -> matchesEquipment(stack, chosen));
        if (weapon.isEmpty()) weapon = betterThanHand();
        // One blow, not a fight: a stone pickaxe loses to a fist by damage over time, yet its blow is three times the fist's.
        if (weapon.isEmpty() && !isMelee(held) && !held.is(ItemTags.PICKAXES)) {
            ItemStack pickaxe = bestWeapon(stack -> stack.is(ItemTags.PICKAXES));
            if (!pickaxe.isEmpty() && equipmentScore(pickaxe, EquipmentSlot.MAINHAND) > equipmentScore(held, EquipmentSlot.MAINHAND)) weapon = pickaxe;
        }
        int slot = -1;
        for (int i = 0; i < c.companionInventory.size(); i++) if (c.companionInventory.get(i) == weapon) slot = i;
        if (weapon.isEmpty() || weapon == held || slot < 0) {
            // The hand may have changed since the game last looked at it (a rescue takes its tool and the weapon comes back between ticks).
            handAttributes(held, held);
            boolean armed = !held.isEmpty();
            blow.run();
            if (armed && held.isEmpty()) c.refreshInventorySummary();
            return;
        }
        ItemStack fresh = weapon.copy();
        c.companionInventory.set(slot, held);
        c.setItemSlot(EquipmentSlot.MAINHAND, weapon);
        handAttributes(held, weapon);
        blow.run();
        // Dead of the blow (thorns): what he held has dropped where he fell.
        if (!c.isAlive()) return;
        ItemStack used = c.getMainHandItem();
        c.setItemSlot(EquipmentSlot.MAINHAND, held);
        c.companionInventory.set(slot, used);
        handAttributes(fresh, held);
        // Broken on the blow: gone from the bag he reads out.
        if (used.isEmpty()) c.refreshInventorySummary();
    }

    private void handAttributes(ItemStack from, ItemStack to) {
        from.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            var instance = c.getAttribute(attribute);
            if (instance != null) instance.removeModifier(modifier.id());
        });
        to.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            var instance = c.getAttribute(attribute);
            if (instance != null) instance.addOrUpdateTransientModifier(modifier);
        });
    }

    /**
     * The sword or axe the player chose (preferredWeapon) if he holds one, else the best in his hand or bag, whatever he held (the bow of the
     * crystals, a pickaxe); one in the hand stays unless a better lies in the bag.
     */
    void takeMelee() {
        ItemStack hand = c.getMainHandItem();
        if (!c.preferredWeapon.isEmpty()) {
            if (isMelee(hand) && matchesEquipment(hand, c.preferredWeapon)) return;
            if (!bestWeapon(stack -> isMelee(stack) && matchesEquipment(stack, c.preferredWeapon)).isEmpty() && equipItemInternal(c.preferredWeapon, "mainhand").success()) return;
        }
        ItemStack choice = bestWeapon(CompanionEquipment::isMelee);
        if (!choice.isEmpty() && (!isMelee(hand) || meleeScore(choice) > meleeScore(hand))) equipItemInternal(BuiltInRegistries.ITEM.getKey(choice.getItem()).toString(), "mainhand");
    }

    /** Damage over time, not per blow: a wooden axe hits harder than a stone sword but twice as rarely, and loses a fight the sword wins. */
    double meleeScore(ItemStack stack) { return equipmentScore(stack, EquipmentSlot.MAINHAND) * CompanionCombat.attackSpeed(stack); }

    static boolean isMelee(ItemStack stack) { return stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES); }

    /** A sword or an axe in the hand or the bag (a pickaxe is a last resort, not a weapon he goes at a creeper with). */
    boolean hasMeleeWeapon() { return isMelee(c.getMainHandItem()) || !bestWeapon(CompanionEquipment::isMelee).isEmpty(); }

    /** The stone pickaxe is in the hand or the bag: the stone he carries is then not what it is still to be made of. */
    boolean hasStonePickaxe() {
        return c.getMainHandItem().is(net.minecraft.world.item.Items.STONE_PICKAXE) || c.companionInventory.stream().anyMatch(stack -> stack.is(net.minecraft.world.item.Items.STONE_PICKAXE));
    }

    private ItemStack bestWeapon(java.util.function.Predicate<ItemStack> kind) {
        ItemStack choice = ItemStack.EMPTY;
        for (ItemStack stack : c.companionInventory)
            if (kind.test(stack) && !c.carriedForPlayer(stack) && (choice.isEmpty() || meleeScore(stack) > meleeScore(choice))) choice = stack;
        return choice;
    }

    /** The blow the raised shield took, as a player's shield takes it: 1 + the whole damage from 3 up; a worn-out shield is gone, and the journal keeps it. */
    void wearShield(float damage) {
        ItemStack shield = c.getUseItem();
        if (damage < SHIELD_WEARS_FROM || !shield.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK) || !(c.level() instanceof ServerLevel level)) return;
        InteractionHand hand = c.getUsedItemHand();
        int wear = 1 + Mth.floor(damage);
        shield.hurtAndBreak(wear, level, c, item -> {
            c.onEquippedItemBroken(item, LivingEntity.getSlotForHand(hand));
            c.stopUsingItem();
        });
        boolean broken = shield.isEmpty();
        if (broken) {
            c.setItemSlot(LivingEntity.getSlotForHand(hand), ItemStack.EMPTY);
            c.playSound(SoundEvents.SHIELD_BREAK, 0.8F, 0.8F + c.getRandom().nextFloat() * 0.4F);
            if (hand == InteractionHand.OFF_HAND) c.bodyguard.broke();
        }
        dev.aicompanion.CompanionDiagnostics.event(c.diagnostics.trace(), broken ? "shield_broken" : "shield_wear", "entity", c.getUUID(), "damage", damage, "wear", wear,
                "left", broken ? 0 : shield.getMaxDamage() - shield.getDamageValue());
    }

    private void preferCurrentWeapon() {
        ItemStack hand = c.getMainHandItem();
        c.preferredWeapon = hand.is(ItemTags.SWORDS) || hand.is(ItemTags.AXES) ? BuiltInRegistries.ITEM.getKey(hand.getItem()).toString() : "";
    }
    public void setEquipmentByPlayer(EquipmentSlot slot, ItemStack stack) {
        c.setItemSlot(slot, stack);
        if (!c.level().isClientSide && slot == EquipmentSlot.MAINHAND) preferCurrentWeapon();
    }
}
