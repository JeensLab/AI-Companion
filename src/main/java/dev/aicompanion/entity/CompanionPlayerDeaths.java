package dev.aicompanion.entity;

import com.mojang.serialization.Codec;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/** Confirmed player deaths in order, newest first. Separate deaths at the same block keep separate entries. */
public final class CompanionPlayerDeaths {
    /** The order «recall_death» (CompanionEvents.executeAction): the shape of the question is checked here, then it is answered. */
    static CompanionActionResult recallOrder(ServerPlayer player, int count, String item, String slot, String location) {
        if (count != 1 || !("".equals(item) || "explain".equals(item)) || !"auto".equals(slot) || !"near_player".equals(location))
            return CompanionActionResult.failed("Не понял вопрос о месте смерти.");
        return recall(player, "explain".equals(item)).answer();
    }

    private static final String HISTORY = "aicompanion:player_deaths";
    private static final String OLD_PLACES = "aicompanion:death_history";
    private static final String SWITCH = "aicompanion:death_places_enabled";
    public static final int LIMIT = 10;
    /** The item of a guide order that names no number: the place with the most lying there. */
    public static final String DEAREST = "dearest";
    private static final Codec<List<GlobalPos>> POSITIONS = GlobalPos.CODEC.listOf();
    static final String DISABLED = "Память о твоих местах смерти выключена в настройках.";
    static final String EMPTY = "У тебя пока нет сохранённых мест смерти.";
    public record Recall(CompanionActionResult answer, List<GlobalPos> choices) {
        public Recall { choices = List.copyOf(choices); }
    }
    /** {@code note}: what is known of the place, to say with the walk there; empty when nothing is. */
    public record GuideOffer(CompanionActionResult answer, GlobalPos destination, String note) { }

    private CompanionPlayerDeaths() { }

    /** The player's setting «Места смерти игрока», sent by the client (CompanionPreferences); absent means on. */
    public static boolean enabled(Player player) {
        var data = player.getPersistentData();
        return !data.contains(SWITCH) || data.getBoolean(SWITCH);
    }

    public static void setEnabled(ServerPlayer player, boolean on) { player.getPersistentData().putBoolean(SWITCH, on); }

    /** Import a pre-existing vanilla point before the first death replaces it. */
    static void initialize(ServerPlayer player) {
        var persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (!persisted.contains(HISTORY)) save(player, persisted, oldPlaces(player, persisted));
    }

    /** Called after vanilla records a confirmed death, even if the player leaves before respawning. */
    public static void recordDeath(ServerPlayer player) {
        var persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        var places = new ArrayList<>(read(persisted.get(persisted.contains(HISTORY) ? HISTORY : OLD_PLACES)));
        player.getLastDeathLocation().ifPresent(place -> {
            CompanionDeathLoot.record(player, persisted, places.size());
            places.addFirst(place);
            save(player, persisted, places.stream().limit(LIMIT).toList());
        });
    }

    private static void save(ServerPlayer player, CompoundTag persisted, List<GlobalPos> places) {
        POSITIONS.encodeStart(NbtOps.INSTANCE, places).result().ifPresent(tag -> {
            persisted.put(HISTORY, tag);
            persisted.remove(OLD_PLACES);
            player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        });
    }

    static void watch(net.minecraft.server.MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers())
            if (enabled(player)) CompanionDeathLoot.watch(player, places(player));
    }

    static List<GlobalPos> places(ServerPlayer player) {
        var persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        return persisted.contains(HISTORY) ? read(persisted.get(HISTORY)).stream().limit(LIMIT).toList() : oldPlaces(player, persisted);
    }

    private static List<GlobalPos> oldPlaces(ServerPlayer player, CompoundTag persisted) {
        var places = new ArrayList<GlobalPos>();
        player.getLastDeathLocation().ifPresent(places::add);
        for (var place : read(persisted.get(OLD_PLACES))) {
            if (!places.contains(place)) places.add(place);
        }
        return places.stream().limit(LIMIT).toList();
    }

    private static List<GlobalPos> read(Tag tag) {
        return tag == null ? List.of() : POSITIONS.parse(NbtOps.INSTANCE, tag).result().orElse(List.of());
    }

    public static Recall recall(ServerPlayer player) {
        return recall(player, false);
    }

    public static Recall recall(ServerPlayer player, boolean explain) {
        if (!enabled(player)) return new Recall(CompanionActionResult.blocked(DISABLED), List.of());
        var places = places(player);
        if (places.isEmpty()) return new Recall(CompanionActionResult.ok(EMPTY), List.of());
        String line = explain ? "Я сохранил места твоих смертей. Скажи, какая тебя интересует, например «последний раз»."
                : "Помню. Какой раз тебя интересует?";
        return new Recall(CompanionActionResult.ok(line + CompanionDeathLoot.list(player, places)), places);
    }

    /** Bind a conversation's choice to a saved position before the work order enters the queue. */
    public static String key(GlobalPos place) { return place.dimension().location() + "@" + place.pos().asLong(); }

    public static GuideOffer offerGuide(ServerPlayer player, int count, String item) {
        if (!enabled(player)) return blocked(DISABLED);
        if (count < 1 || item == null)
            return new GuideOffer(CompanionActionResult.failed("Не понял просьбу о месте смерти."), null, "");
        var places = places(player);
        if (places.isEmpty()) return blocked(EMPTY);
        if ("unlisted".equals(item) || item.isEmpty() && count > places.size())
            return blocked("Места смерти с таким номером у тебя нет.");
        boolean dearest = DEAREST.equals(item);
        var keys = places.stream().map(CompanionPlayerDeaths::key).toList();
        // Two deaths on one block share the key: the number said picks between them.
        int index = dearest ? CompanionDeathLoot.dearest(player, places) : item.isEmpty() ? count - 1
                : count <= keys.size() && keys.get(count - 1).equals(item) ? count - 1 : keys.indexOf(item);
        if (dearest && index < 0)
            return blocked("Не знаю ни одного места, где сейчас могло бы лежать что-то ценное." + CompanionDeathLoot.list(player, places));
        if (index < 0) return blocked("Я уже не помню эту смерть. Спроси ещё раз, где ты умер.");
        GlobalPos destination = places.get(index);
        String about = CompanionDeathLoot.about(player, index, destination);
        String which = (dearest ? "Больше всего ценного — №" + (index + 1) + ": " : about.isEmpty() ? "" : "№" + (index + 1) + ": ")
                + (about.isEmpty() ? "" : about + ". ");
        if (!destination.dimension().equals(player.level().dimension()))
            return blocked(which + "Ты умер " + dimensionName(destination) + ". Сначала перейди в это измерение.");
        // «Да» to an offer comes back as number 1 with the key: where two deaths share it, which one was offered is not known.
        String note = count == 1 && java.util.Collections.frequency(keys, item) > 1 ? "" : which.strip();
        return new GuideOffer(CompanionActionResult.ok("Помню. " + which + "Хочешь, отведу тебя туда?"), destination, note);
    }

    private static GuideOffer blocked(String line) {
        return new GuideOffer(CompanionActionResult.blocked(line), null, "");
    }

    /** Said aloud as he sets off: the message of an accepted order is replaced by the walk's final line before the player hears it. */
    static CompanionActionResult noted(CompanionEntity companion, CompanionActionResult walk, String note) {
        if (!note.isEmpty() && walk.status() == CompanionActionResult.Status.ACCEPTED) companion.autonomySay(note, false);
        return walk;
    }

    static String dimensionName(GlobalPos place) {
        var dimension = place.dimension();
        return dimension.equals(Level.OVERWORLD) ? "в обычном мире"
                : dimension.equals(Level.NETHER) ? "в Незере"
                : dimension.equals(Level.END) ? "в Крае"
                : "в измерении " + dimension.location();
    }
}
