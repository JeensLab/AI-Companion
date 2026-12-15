package dev.aicompanion.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * His ready «Зомби!» with no model request: a monster he newly sees is named, and he glances at it. No look round of its own: the
 * monsters come from the one made for his face every second (CompanionSocial.updateExpression). Of a crowd only the first is named,
 * then nothing for a minute (CompanionInstantLines.Event.FOE). A neutral one (an enderman, a piglin, a spider) set on neither of
 * them is no foe, as he would not fight it either. One close behind the player is left to «behind you» and counts as seen, and
 * so does one he has called out behind: the player turning to it brings no second word on it while it stays in view.
 */
final class CompanionFoeSight {
    private static final double SIGHT = 12;
    private static final int GLANCE_TICKS = 10;
    /** The game's own Russian names (lang/ru_ru.json), in lower case for the middle of a line; any other monster is «монстр». */
    private static final Map<EntityType<?>, String> NAMES = Map.ofEntries(
            Map.entry(EntityType.ZOMBIE, "зомби"), Map.entry(EntityType.HUSK, "кадавр"), Map.entry(EntityType.DROWNED, "утопленник"),
            Map.entry(EntityType.ZOMBIE_VILLAGER, "крестьянин-зомби"), Map.entry(EntityType.SKELETON, "скелет"),
            Map.entry(EntityType.STRAY, "зимогор"), Map.entry(EntityType.BOGGED, "болотник"), Map.entry(EntityType.WITHER_SKELETON, "визер-скелет"),
            Map.entry(EntityType.CREEPER, "крипер"), Map.entry(EntityType.SPIDER, "паук"), Map.entry(EntityType.CAVE_SPIDER, "пещерный паук"),
            Map.entry(EntityType.WITCH, "ведьма"), Map.entry(EntityType.ENDERMAN, "эндермен"), Map.entry(EntityType.SILVERFISH, "чешуйница"),
            Map.entry(EntityType.ENDERMITE, "эндермит"), Map.entry(EntityType.BLAZE, "всполох"), Map.entry(EntityType.PILLAGER, "разбойник"),
            Map.entry(EntityType.VINDICATOR, "поборник"), Map.entry(EntityType.EVOKER, "заклинатель"), Map.entry(EntityType.VEX, "вредина"),
            Map.entry(EntityType.RAVAGER, "разоритель"), Map.entry(EntityType.GUARDIAN, "страж"), Map.entry(EntityType.ELDER_GUARDIAN, "древний страж"),
            Map.entry(EntityType.PIGLIN, "пиглин"), Map.entry(EntityType.PIGLIN_BRUTE, "брутальный пиглин"),
            Map.entry(EntityType.ZOMBIFIED_PIGLIN, "зомбифицированный пиглин"), Map.entry(EntityType.BREEZE, "вихрь"),
            Map.entry(EntityType.ZOGLIN, "зоглин"), Map.entry(EntityType.WARDEN, "хранитель"));
    private final CompanionEntity owner;
    /** The monsters he had seen at the last look and still near: only one not among them is new to him. */
    private final Set<UUID> seen = new HashSet<>();
    private Monster glancedAt;
    private int glanceLeft;

    CompanionFoeSight(CompanionEntity owner) { this.owner = owner; }

    /**
     * Every second, the monsters within twelve blocks that he or the owner sees: the nearest one new to his own eyes is called out.
     * One already seen is not looked at again while it stays among them, so only a newcomer costs a line of sight. Looked through
     * every other second, the one without the call behind (CompanionSocial.tick), so the two never fall in one tick, where one would
     * hide the other (a fuse is heard in any tick and may still meet it, once in forty). While a warning is still heard nobody is
     * named: a newcomer stays new, to be named after it, save a creeper whose fuse burns or is going out, taken for the one warned of.
     */
    void look(List<Monster> threats, CompanionSocial social) {
        if (owner.tickCount % 40 != 20) return;
        boolean waiting = social.warningHeard();
        var player = owner.getOwnerPlayer();
        Set<UUID> still = new HashSet<>();
        Monster fresh = null;
        for (var monster : threats) {
            if (seen.contains(monster.getUUID()) || waiting && monster instanceof Creeper creeper && (creeper.getSwellDir() > 0 || creeper.getSwelling(1) > 0)) {
                still.add(monster.getUUID()); continue;
            }
            if (waiting || CompanionCombat.neutral(monster) && !owner.combat.provokes(monster) || !CompanionHostiles.observed(owner, monster, SIGHT)) continue;
            still.add(monster.getUUID());
            // One close behind the player gets «behind you» (CompanionFightTalk) instead, not two calls at once.
            if (player != null && CompanionFightTalk.behind(player, monster)) continue;
            if (fresh == null || owner.distanceToSqr(monster) < owner.distanceToSqr(fresh)) fresh = monster;
        }
        seen.clear(); seen.addAll(still);
        if (fresh != null && social.shout(CompanionInstantLines.Event.FOE, NAMES.getOrDefault(fresh.getType(), "монстр"))) {
            glancedAt = fresh; glanceLeft = GLANCE_TICKS;
        }
    }

    /** A monster he has just called out behind the player: seen, so the player turning to it brings no second word on it while it stays in view. */
    void seen(Monster monster) { seen.add(monster.getUUID()); }

    /** Every tick: his eyes on the monster he called out, for half a second. */
    void glance() {
        if (glanceLeft <= 0) return;
        if (glancedAt.isAlive()) owner.getLookControl().setLookAt(glancedAt, 30, 30);
        if (--glanceLeft == 0) glancedAt = null;
    }
}
