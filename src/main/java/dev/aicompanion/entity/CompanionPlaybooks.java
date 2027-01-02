package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import dev.aicompanion.entity.CompanionMilestones.Piece;
import dev.aicompanion.entity.CompanionMilestones.Tier;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The closed catalog of long goals: the order of milestones a player learns from guides. Those Oleg does not make alone
 * are listed too, so he says honestly where the two of them go together.
 */
public final class CompanionPlaybooks {
    public static final List<String> IDS = List.of("gear_up", "prepare_nether", "defeat_ender_dragon", "find_diamonds");
    /** Diamonds a find_diamonds goal asks for when none are named, and the most it takes (the count rides in the tier slot of the goal). */
    public static final int DIAMONDS_DEFAULT = 3, DIAMONDS_MAX = 16;

    public record Playbook(String id, int tier, String title, List<Milestone> milestones) {
        /** What he says when he takes the goal: what he will do alone and what he does only with the player. */
        String summary(CompanionFacts facts, boolean fallback, Predicate<Milestone> skip) {
            List<String> todo = new ArrayList<>(), together = new ArrayList<>();
            for (Milestone milestone : milestones)
                if (!milestone.satisfied(facts, fallback, milestones) && !skip.test(milestone)) (milestone.supported() ? todo : together).add(milestone.label(fallback));
            if (todo.isEmpty() && together.isEmpty()) return "Для цели «" + title + "» всё уже есть.";
            String can = todo.isEmpty() ? facts.home() ? "Для цели «" + title + "» всё, что делаю сам, уже сделано." : "Берусь: " + title + "."
                    : "Дело долгое: " + title + ". Сделаю: " + String.join(", ", todo) + ".";
            return can + (together.isEmpty() ? "" : " Дальше — вместе с тобой: " + String.join(", ", together) + ".") + (todo.isEmpty() ? "" : " Начинаю.");
        }

        /**
         * The same goal with the milestones made together that its record keeps. The eyes once made, or the End itself, cover the ones before
         * them: eyes thrown for the way or set in the frames send nobody back to the Nether.
         */
        Playbook reached(Set<String> keys) {
            if (keys.isEmpty()) return this;
            List<Milestone> met = new ArrayList<>(milestones);
            boolean covered = false;
            // Stronghold found and the frames not counted: the eyes are no step any more, the order for the frames counts them.
            boolean uncounted = keys.contains("trip:stronghold") && keys.stream().noneMatch(key -> CompanionMilestones.frames(key) > 0);
            // Eyes for every frame have been in the bags: no portal to the Nether is built for the spare (the walk to the stronghold spends eyes).
            boolean twelve = keys.contains(CompanionAgendaTogether.TWELVE);
            for (int i = met.size() - 1; i >= 0; i--) {
                Milestone milestone = met.get(i);
                // With the eyes made nobody is sent to build a way to the Nether either.
                // The cobblestone once stocked stands while little of it is spent (CompanionAgendaSaid.keepStock).
                boolean stocked = milestone.item() == Items.COBBLESTONE && keys.contains(CompanionAgendaSaid.STOCKED);
                if (milestone.supported() ? !(stocked || (covered || twelve) && (milestone.kind() == Kind.PORTAL || milestone.item() == Items.OBSIDIAN || milestone.item() == Items.FLINT_AND_STEEL))
                        : !covered && !keys.contains(milestone.key()) && !(uncounted && milestone.kind() == Kind.EYES)) continue;
                met.set(i, milestone.met());
                covered |= milestone.kind() == Kind.EYES || milestone.key().equals("trip:end");
            }
            int eyes = CompanionMilestones.eyesWanted(keys);
            met.replaceAll(milestone -> milestone.wanting(eyes));
            return new Playbook(id, tier, title, List.copyOf(met));
        }

        public Milestone milestone(String key) {
            return milestones.stream().filter(milestone -> milestone.key().equals(key)).findFirst().orElse(null);
        }
    }

    private CompanionPlaybooks() { }

    /**
     * The goal by its catalog id; {@code tier} 2 asks gear_up for diamond, anything else for iron, and for find_diamonds it is the count
     * (a count out of range comes back as the nearest one in range, so a saved record with another count is not loaded). Null for an unknown id.
     */
    public static Playbook of(String id, int tier) { return of(id, tier, 0); }

    /** The same goal with {@code given} of its diamonds already the player's: the mine is asked for the rest only. */
    static Playbook of(String id, int tier, int given) {
        return switch (id == null ? "" : id) {
            case "gear_up" -> tier >= 2 ? new Playbook("gear_up", 2, "алмазное снаряжение", gear(Tier.DIAMOND))
                    : new Playbook("gear_up", 1, "железное снаряжение", gear(Tier.IRON));
            case "prepare_nether" -> new Playbook("prepare_nether", 0, "подготовка к Незеру", nether());
            case "defeat_ender_dragon" -> new Playbook("defeat_ender_dragon", 0, "победа над драконом Края", dragon());
            case "find_diamonds" -> {
                int count = tier < 1 ? DIAMONDS_DEFAULT : Math.min(tier, DIAMONDS_MAX);
                yield new Playbook("find_diamonds", count, "добыча алмазов: " + count, diamonds(Math.max(1, count - given)));
            }
            default -> null;
        };
    }

    /** The pickaxe is not used up by the mine, so it is a milestone; torches and food are not, the mine step tops them up itself. */
    private static List<Milestone> diamonds(int count) {
        return new ArrayList<>(List.of(CompanionMilestones.piece(Piece.PICKAXE, Tier.IRON), CompanionMilestones.expedition(count)));
    }

    /** Diamonds want an iron pickaxe first; then the material for every piece at once, so the ore is mined and smelted in one go. */
    private static List<Milestone> gear(Tier tier) {
        List<Milestone> list = new ArrayList<>();
        if (tier == Tier.DIAMOND) list.add(CompanionMilestones.piece(Piece.PICKAXE, Tier.IRON));
        list.add(CompanionMilestones.materials(tier));
        for (Piece piece : Piece.values()) list.add(CompanionMilestones.piece(piece, tier));
        return list;
    }

    private static List<Milestone> nether() {
        List<Milestone> list = gear(Tier.DIAMOND);
        list.add(CompanionMilestones.food(CompanionMilestones.FOOD_STOCK));
        list.add(CompanionMilestones.stock(Items.COBBLESTONE, 64, "64 булыжника для мостов и столбов", true));
        list.add(CompanionMilestones.stock(Items.FLINT_AND_STEEL, 1, "огниво", true));
        return list;
    }

    private static List<Milestone> dragon() {
        List<Milestone> list = nether();
        // Against the fall when the dragon's ram flings him (CompanionWaterBucket); not for the Nether, where water boils away.
        list.add(CompanionMilestones.stock(Items.WATER_BUCKET, 1, "ведро воды", true));
        // A portal's frame without its corners; set lava, mined with the diamond pickaxe (CompanionObsidian).
        list.add(CompanionMilestones.stock(Items.OBSIDIAN, 10, "10 обсидиана", true));
        list.add(CompanionMilestones.bow());
        list.add(CompanionMilestones.portal("портал в Незер"));
        list.add(CompanionMilestones.trip("nether", Items.BLAZE_ROD, "поход в Незер"));
        list.add(CompanionMilestones.trip("fortress", Items.BLAZE_ROD, "найти крепость Незера"));
        // A rod grinds into two powders; a brewing stand's rod of the guides is not counted, nothing is brewed here.
        list.add(CompanionMilestones.prey(Items.BLAZE_ROD));
        list.add(CompanionMilestones.prey(Items.ENDER_PEARL));
        list.add(CompanionMilestones.eyes());
        list.add(CompanionMilestones.trip("stronghold", null, "найти крепость Края"));
        list.add(CompanionMilestones.trip("end", null, "открыть портал и войти в Край"));
        list.add(CompanionMilestones.dragon());
        return list;
    }
}
