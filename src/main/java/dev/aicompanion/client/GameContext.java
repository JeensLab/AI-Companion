package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** A compact, read-only snapshot supplied to the model when the player sends a message. */
public final class GameContext {
    private static Object remoteWorld;
    private static String remoteState = "не найден рядом";
    private static long remoteAt;
    /** The trader line the server sent with the state: a companion the client does not see (far off, or a stale copy) still knows his traders. */
    private static String remoteTraders = "";
    public static void setRemoteState(Object world, String state, String traders) { remoteWorld = world; remoteState = state; remoteTraders = traders; remoteAt = System.nanoTime(); }
    static void forgetWorld() { remoteWorld = null; }
    private GameContext() {
    }

    /** Ambient speech needs current nearby facts, not bags, coordinates, known places or a long journal. */
    public static String ambientSnapshot(dev.aicompanion.entity.CompanionEntity speaker) {
        var client = Minecraft.getInstance();
        if (client.level == null || client.player == null) return "";
        String activity = speaker.getActivityForAi().split(";", 2)[0];
        String remembered = PromptMemory.ambient(CompanionMemoryView.current());
        return "Время=" + timeOfDay(client.level.getDayTime()) + "; дождь=" + client.level.isRaining()
                + "; здоровье игрока=" + Math.round(client.player.getHealth()) + "/" + Math.round(client.player.getMaxHealth())
                + "; в его руке=" + client.player.getMainHandItem().getHoverName().getString()
                + "; я=" + activity + "; здоровье=" + Math.round(speaker.getHealth()) + "/" + Math.round(speaker.getMaxHealth())
                + (remembered.isEmpty() ? "" : "; " + remembered);
    }

    /** {@code message} is the player's current line: it picks which memories are the most relevant to show. */
    public static String snapshot(String message) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) return "Игровой мир сейчас недоступен.";

        var player = minecraft.player;
        String biome = minecraft.level.getBiome(player.blockPosition()).unwrapKey()
                .map(key -> key.location().toString()).orElse("неизвестный биом");
        List<String> inventory = new ArrayList<>();
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty()) inventory.add(stack.getCount() + " " + stack.getHoverName().getString());
            if (inventory.size() >= 8) break;
        }
        if (inventory.isEmpty()) inventory.add("пусто");

        List<String> threats = minecraft.level.getEntitiesOfClass(Monster.class,
                        player.getBoundingBox().inflate(18.0D), monster -> dev.aicompanion.entity.CompanionHostiles.observed(player, monster, 18)).stream()
                .limit(5)
                .map(entity -> entity.getName().getString() + " (" + Math.round(entity.distanceTo(player)) + " блоков)")
                .toList();
        List<CompanionEntity> companions = minecraft.level.getEntitiesOfClass(CompanionEntity.class,
                player.getBoundingBox().inflate(128.0D), entity -> player.getUUID().equals(entity.getOwnerId()));
        // «Какие предметы лежат на полу?» is answered from this, not from «списка дропа перед глазами нет»: the model gets
        // the real drops around him (or around the player when he is away), by the names the game shows, with counts.
        String drops = dev.aicompanion.entity.CompanionPickUp.snapshotLine(minecraft.level,
                companions.isEmpty() ? player.position() : companions.getFirst().position(),
                companions.isEmpty() ? null : companions.getFirst());

        String remembered = PromptMemory.section(CompanionMemoryView.current(), message);
        return "Игровая обстановка (снимок на момент сообщения): измерение=" + minecraft.level.dimension().location()
                + ", биом=" + biome
                + ", поиск выхода из пещеры=" + (dev.aicompanion.OpenRouterConfig.CAVE_EXIT.get() ? "включён" : "выключен")
                // Without it the model made up a name when asked about the player's own (stream 29.11, idea 55LFL).
                + ", ник игрока (называть, только если к месту)=" +net.minecraft.ChatFormatting.stripFormatting(player.getGameProfile().getName())
                + ", самостоятельная переправа=" + (dev.aicompanion.OpenRouterConfig.BOAT_CROSSING.get() ? "включена" : "выключена")
                + ", лодка с игроком=" + (dev.aicompanion.OpenRouterConfig.BOAT_RIDE.get() ? "включена" : "выключена")
                + ", позиция игрока=" + player.blockPosition().getX() + "," + player.blockPosition().getY() + "," + player.blockPosition().getZ()
                + ", здоровье=" + Math.round(player.getHealth()) + "/" + Math.round(player.getMaxHealth())
                + ", сытость=" + player.getFoodData().getFoodLevel()
                + ", предмет в руке=" + player.getMainHandItem().getHoverName().getString()
                + ", инвентарь=" + String.join(", ", inventory)
                + ", время мира=" + Math.floorMod(minecraft.level.getDayTime(), 24000L)
                + ", время суток=" + (minecraft.level.dimensionType().hasSkyLight() ? timeOfDay(minecraft.level.getDayTime()) : "обычного цикла дня и ночи нет")
                + ", дождь=" + minecraft.level.isRaining()
                + ", ближайшие монстры=" + (threats.isEmpty() ? "не замечены" : String.join(", ", threats))
                + boatsPart(message, player, companions.isEmpty() ? player : companions.getFirst())
                + drops
                + ", состояние компаньона=" + (companions.isEmpty() ? (remoteWorld == minecraft.level && System.nanoTime() - remoteAt < 10_000_000_000L ? remoteState : "не найден рядом") : companions.getFirst().getActivityForAi())
                + (companions.isEmpty() ? "" : ", его сумка=" + companions.getFirst().getStoredItemsForAi()
                        + ", его имя=" + companions.getFirst().getName().getString()
                        + ", дальность самостоятельного поиска=" + dev.aicompanion.OpenRouterConfig.SEARCH_RADIUS.get() + " блоков"
                        + ", его экипировка=" + companions.getFirst().getEquipmentForAi()
                        + ", последний использованный сундук=" + companions.getFirst().getStorageForAi()
                        + dev.aicompanion.entity.CompanionContainers.nearbyLine(minecraft.level, companions.getFirst().blockPosition(),
                                dev.aicompanion.OpenRouterConfig.SEARCH_RADIUS.get(), dev.aicompanion.OpenRouterConfig.OTHER_CONTAINERS.get())
                        + ", знакомые постройки и замеченные по дороге находки=" + companions.getFirst().getPlacesForAi()
                        + (companions.getFirst().getFurnacesForAi().isEmpty() ? "" : ", его печи=" + companions.getFirst().getFurnacesForAi())
                        + (companions.getFirst().getGoalForAi().isEmpty() ? "" : ", " + companions.getFirst().getGoalForAi())
                        + ", установленный верстак рядом=" + companions.getFirst().hasCraftingTableNearby()
                        + ", исторический отчёт (не описание текущей экипировки)=" + (companions.getFirst().getLastTaskResult().isBlank()
                        ? "пока нет" : companions.getFirst().getLastTaskResult())
                        + ", журнал его недавних дел (старые первыми, настоящие итоги)=" + companions.getFirst().getDeedsForAi())
                + (remembered.isEmpty() ? "" : ", " + remembered)
                + tradersPart(message, companions)
                + ". Это только видимые клиенту сведения; не додумывай неизвестное. Ход своих дел, печи и цель не докладывай, если товарищ о них не спросил.";
    }

    private static String boatsPart(String message, net.minecraft.world.entity.player.Player player, LivingEntity observer) {
        var boats = observer.level().getEntitiesOfClass(Boat.class, observer.getBoundingBox().inflate(16),
                        boat -> boat.isAlive() && observer.distanceToSqr(boat) <= 16 * 16 && observer.hasLineOfSight(boat)).stream()
                .sorted(Comparator.comparingDouble(observer::distanceToSqr)).limit(3)
                .map(boat -> (boat.getVariant() == Boat.Type.BAMBOO ? "плот" : "лодка") + " в "
                        + Math.round(observer.distanceTo(boat)) + " бл. " + (boat.isInWater() ? "на воде" : "на суше")
                        + " (" + boat.getPassengers().size() + " занятых мест из "
                        + (boat instanceof ChestBoat ? 1 : 2) + ")")
                .toList();
        boolean mentioned = message.toLowerCase(java.util.Locale.ROOT).matches("(?s).*(лодк|плот|берег|причал|греб|в[её]сл|плыв|рул).*");
        if (boats.isEmpty() && !mentioned) return "";
        String items = mentioned ? boatItems(player, observer) : "";
        return (observer instanceof CompanionEntity ? ", видимые лодки около тебя=" : ", видимые лодки около игрока=")
                + (boats.isEmpty() ? "в пределах 16 блоков не замечены" : String.join(", ", boats))
                + (observer instanceof CompanionEntity ? ", твоё место в лодке=" + boatSeat(observer) : "") + items;
    }

    private static String boatItems(net.minecraft.world.entity.player.Player player, LivingEntity observer) {
        boolean held = boatItem(player.getMainHandItem()) || boatItem(player.getOffhandItem());
        boolean carried = player.getInventory().contains(GameContext::boatItem);
        var dropped = observer.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                observer.getBoundingBox().inflate(12), item -> item.isAlive() && boatItem(item.getItem()) && observer.hasLineOfSight(item)).stream()
                .min(Comparator.comparingDouble(observer::distanceToSqr));
        return ", лодка в руках игрока=" + (held ? "есть" : "нет") + ", лодка в инвентаре игрока=" + (carried ? "есть" : "нет")
                + ", лодка-предмет рядом=" + dropped.map(item -> "в " + Math.round(observer.distanceTo(item)) + " бл. "
                        + (item.isInWater() ? "на воде" : "на земле")).orElse("не замечена");
    }

    private static boolean boatItem(ItemStack item) {
        return item.getItem() instanceof net.minecraft.world.item.BoatItem;
    }

    private static String boatSeat(LivingEntity observer) {
        if (!(observer.getVehicle() instanceof Boat seat)) return "сейчас ты вне лодки";
        return seat.getFirstPassenger() == observer ? "рулевой" : "пассажир";
    }

    private static String tradersPart(String message, List<CompanionEntity> companions) {
        if (!CompanionTradeWords.relevant(message, System.currentTimeMillis())) return "";
        // Not seen by the client (game 18.11: the player taken 500 blocks, the client kept a stale copy): the server's line, as the state is.
        boolean remote = remoteWorld == Minecraft.getInstance().level && System.nanoTime() - remoteAt < 10_000_000_000L;
        if (companions.isEmpty() && !remote) return "";
        String traders = companions.isEmpty() ? remoteTraders : companions.getFirst().getTradersForAi();
        return ", торговцы=" + (traders.isEmpty() ? "список пуст: никого из торговцев он ещё не расспрашивал" : traders);
    }

    public static String timeOfDay(long dayTime) {
        long tick = Math.floorMod(dayTime, 24000L);
        return tick < 12000 ? "день" : tick < 13000 ? "закат" : tick < 23000 ? "ночь" : "рассвет";
    }
}
