package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionPet;

import java.util.regex.Pattern;

/** Common unambiguous work requests also function when the language model is unavailable. */
public final class CompanionWorkCommands {
    private CompanionWorkCommands() { }

    private static volatile WorkContext context = WorkContext.defaults();

    /** The lookups the work phrases ask about; the client makes one and tests hand in their own. */
    public static WorkContext workContext() { return context; }
    public static void useWorkContext(WorkContext value) { context = value; }

    /** The look itself, the client's supplier and a GameTest alike. */
    public static boolean guards(net.minecraft.world.level.Level level, net.minecraft.world.phys.Vec3 player) {
        return !level.getEntitiesOfClass(dev.aicompanion.entity.CompanionEntity.class, net.minecraft.world.phys.AABB.ofSize(player, 128, 128, 128),
                companion -> companion.isProtecting()
                        || companion.getActivityForAi().startsWith(dev.aicompanion.entity.CompanionPost.ON_POST)).isEmpty();
    }

    /** What «сплавь всё железо» and «не плавь» are said with (CompanionWholeWork). */
    static final CompanionWholeWork SMELT = WorkBanCommands.SMELT;
    /** What «всю руду» and «не копай» are said with. */
    static final CompanionWholeWork ORE = WorkBanCommands.ORE;
    /** The words that ask for the block to be handed over after breaking (CompanionCraftOrder). */
    static final Pattern BREAK_GIVE = WorkBreakCommands.BREAK_GIVE;

    /** A line of a ban of our own, of either work. */
    static boolean answers(String text) { return WorkBanCommands.answers(text); }
    /** «Добудь всю руду», understood whole: all of each kind named, without the model; null for any other phrase. */
    static String mineAll(String text, String name) { return WorkBanCommands.mineAll(text, name); }
    /** «Сплавь всё железо», understood whole: every stack of it, without the model; null for any other phrase. */
    static String smeltAll(String text, String name) { return WorkBanCommands.smeltAll(text, name); }

    static String forMe(String command, String text) { return WorkItemCommands.forMe(command, text); }
    /** The hand-over of what such a step brings: all that came into the bag by it, however little, not his own from before. */
    public static PlannedAction gift(String step, String item) { return WorkItemCommands.gift(step, item); }
    /** «Принеси воды», «набери мне ведро воды», «набери воды»: "companion work obtain_item N minecraft:water_bucket". */
    public static String water(String text, String name) { return WorkItemCommands.water(text, name); }
    /** «Добудь обсидиан», «накопай 5 обсидиана»: "companion work obtain_item N minecraft:obsidian". */
    public static String obsidian(String text, String name) { return WorkItemCommands.obsidian(text, name); }
    /** «Добудь тыкву», «принеси мне 2 тыквы»: an order for a thing by its game name. */
    public static String itemOrder(String text, String name, java.util.function.Function<net.minecraft.world.item.Item, String> names) {
        return WorkItemCommands.itemOrder(text, name, names);
    }
    /** «Все такие блоки добудь что видишь», «все заборы сломай», «добудь все заборы». */
    public static String allItems(String text, String name, java.util.function.Function<net.minecraft.world.item.Item, String> names) {
        return WorkItemCommands.allItems(text, name, names);
    }

    /** «Почини кирку», «сними чары с меча», «со всех луков». */
    public static String grind(String text, String name) { return WorkGrindCommands.grind(text, name); }
    /** The model's «disenchant_item» keeps the very thing and is never widened; what the words did not say goes with the step. */
    static CompanionReply grindAsSaid(String request, CompanionReply decoded) { return WorkGrindCommands.grindAsSaid(request, decoded); }

    /** «Сделай костную муку в компостере», «закинь саженцы в компостер». */
    public static String compost(String text, String name) { return WorkFarmCommands.compost(text, name); }

    /** «Добудь блок на который я показываю», «копай тут». */
    static boolean breakTarget(String text, String name) { return WorkBreakCommands.breakTarget(text, name); }
    /** «Сломай печку», «разбей бочку и дай мне»: the standing block by name, broken where it stands. */
    public static String breakBlock(String text, String name, java.util.function.Function<net.minecraft.world.item.Item, String> names) {
        return WorkBreakCommands.breakBlock(text, name, names);
    }

    /** Lower case, ё as е, without his name in front and the full stop or «!» at the end. */
    static String plain(String text, String name) { return WorkPhrases.plain(text, name); }

    /** «Собери», «добудь ресурсы» and nothing more: what and how much is asked back. With a purpose, a condition or a second order the phrase is the model's. */
    public static boolean asksToCollectWithoutItem(String text, String name) {
        return WorkPhrases.plain(text, name).replaceAll("[,!.?]+", " ").strip().replaceAll("\\s+", " ")
                .matches("(?:собери|добудь)(?: пожалуйста)?|(?:(?:давай|надо|нужно|можешь|иди) )?(?:собери|добудь|накопай|добывай|добыть|собрать)"
                        + "(?: (?:мне|нам|еще|больше|побольше|немного|как(?:их|ие)[- ]нибудь))* ресурс(?:ы|ов)(?: пожалуйста)?");
    }

    public static String petTripAnswer(String text, String name) { return WorkPetCommands.petTripAnswer(text, name); }
    public static String petSighting(String text, CompanionPet kind, String name) { return WorkPetCommands.petSighting(text, kind, name); }
    public static String petAnswer(String text, CompanionPet kind, String name, boolean searchPermission) {
        return WorkPetCommands.petAnswer(text, kind, name, searchPermission);
    }

    public static PlannedAction parse(String text, String name) {
        return new WorkCommandParser(workContext()).parse(text, name);
    }

    /** The same with the lookups handed in, for a caller that keeps its own context. */
    public static PlannedAction parse(String text, String name, WorkContext context) {
        return new WorkCommandParser(context).parse(text, name);
    }
}
