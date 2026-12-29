package dev.aicompanion.client;

import dev.aicompanion.CompanionFacts;
import dev.aicompanion.OpenRouterConfig;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * «Расскажи факт», «расскажи что-нибудь интересное про Minecraft», «а ты знал?»: one fact of the knowledge base, without the model.
 * The whole phrase or nothing: a topic («про криперов»), a number, a «не» or a second order stays the model's. No client classes.
 */
public final class CompanionFactCommands {
    public static final String COMMAND = "companion fact";
    static final String NOTHING_NEW = "Всё, что помню, я за этот час уже рассказал. Спроси попозже.";

    private static final String GAME = "(?:(?:про|о|об|по)\\s+(?:minecraft|майнкрафт[уе]?)|из\\s+(?:minecraft|майнкрафта))";
    private static final Pattern ASK = Pattern.compile("(?U)(?:а\\s+ты\\s+знала?|(?:(?:а|ну|давай|слушай|пожалуйста)[\\s,]+){0,2}"
            + "(?:расскажи|расскажешь|скажи|подкинь|выдай)(?:[\\s,]+(?:мне|нам))?(?:[\\s,]+пожалуйста)?\\s+(?:"
            + "(?:что-нибудь|что нибудь|чего-нибудь|чего нибудь|что-то)\\s+интересн(?:ое|енькое|ого)\\s+" + GAME
            + "|(?:(?:еще|какой-нибудь|какой нибудь|один|интересный|любой)\\s+){0,2}факт(?:ик)?(?:\\s+" + GAME + ")?))");

    /** The player's switch «Рассказывать факты». */
    public static java.util.function.BooleanSupplier on = () -> !OpenRouterConfig.SPEC.isLoaded() || OpenRouterConfig.FACTS.get();

    /** One history for the asked facts and his own, kept over a change of world: the hour is real time. */
    static final CompanionFacts TOLD = new CompanionFacts();

    public static String route(String text, String name) {
        if (!on.getAsBoolean()) return null;
        String said = CompanionWorkCommands.plain(text.replaceAll("[?!.\\s]+$", ""), name);
        return ASK.matcher(said).matches() ? COMMAND : null;
    }

    /** The answer to the ask: in a fight a question of small talk is hushed like any other, and no fact is spent on it. */
    public static String reply(Player player, String text, boolean fighting) {
        return CompanionLocalCommands.hushed(fighting, text) ? CompanionLocalCommands.FIGHT_HUSH : tell(player);
    }

    private static String tell(Player player) {
        String fact = TOLD.poll(System.currentTimeMillis(), player == null ? Set.of() : around(player), false,
                java.util.concurrent.ThreadLocalRandom.current());
        return fact == null ? NOTHING_NEW : fact;
    }

    /** What stands around the player, in the words of the facts' tags. Only what the client knows too. */
    public static Set<String> around(Player player) {
        var level = player.level();
        var at = player.blockPosition();
        var around = new HashSet<String>();
        if (level.dimension() == Level.NETHER) around.add("nether");
        else if (level.dimension() == Level.END) around.add("end");
        else {
            long time = Math.floorMod(level.getDayTime(), 24000L);
            if (time >= 13000 && time < 23000) around.add("night");
            if (player.getY() < level.getSeaLevel() - 4 && !level.canSeeSky(at)) around.add("cave");
        }
        var biome = level.getBiome(at);
        biome.unwrapKey().ifPresent(key -> around.add("biome:" + key.location().getPath()));
        if (biome.is(BiomeTags.IS_MOUNTAIN)) around.add("mountain");
        if (biome.is(BiomeTags.IS_BADLANDS)) around.add("badlands");
        for (var hand : net.minecraft.world.InteractionHand.values()) {
            var stack = player.getItemInHand(hand);
            if (!stack.isEmpty()) around.add("item:" + BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath());
        }
        for (var mob : level.getEntities(player, player.getBoundingBox().inflate(16),
                entity -> entity instanceof LivingEntity && !(entity instanceof Player) || entity instanceof net.minecraft.world.entity.boss.enderdragon.EndCrystal))
            around.add("mob:" + BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath());
        return around;
    }

    private CompanionFactCommands() { }
}
