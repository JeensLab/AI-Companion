package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionFailureMessages;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.*;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.List;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionQuietWorkTests {
    private static final String IRON = "Добыл 1 из 4 блока «железная руда»: в сумке прибавилось 1 «Рудное железо». Больше доступной руды рядом нет. В сумке: 99 Палка, 12 Дубовое бревно.";

    @GameTest(template = "empty")
    public static void aHousePlanWaitsForTheServerBeforeSayingTheHouseIsReady(GameTestHelper h) {
        var house = new PlannedAction("build_house", 0, 1);
        var dig = new PlannedAction("mine_ore", 0, 1, "minecraft:iron_ore");
        String claim = "Дом готов, пойдём посмотрим.";
        h.assertTrue(CompanionDialogue.modelText(new CompanionReply(claim, List.of(house))).isBlank(), "Spoke an unverified result");
        h.assertTrue(CompanionDialogue.modelText(new CompanionReply(claim, List.of(dig, house))).isBlank(), "A mixed order spoke an unverified result");
        h.assertTrue(CompanionDialogue.modelText(new CompanionReply("Здесь тихо.", List.of())).equals("Здесь тихо."), "Dropped ordinary chat");
        h.assertTrue(CompanionDialogue.summarize(List.of(house), "Дом построен.").contains("Дом готов"), "Lost the server's confirmation");
        h.succeed();
    }

    @GameTest(template="empty")
    public static void expandedArmourOrderHasOneShortFailureInsteadOfAList(GameTestHelper h) {
        var plan=List.of(new PlannedAction("obtain_item",0,1,"minecraft:iron_chestplate"),new PlannedAction("obtain_item",0,1,"minecraft:iron_leggings"));
        String raw="Скрафтил шлем. В сумке: много вещей.\nПлан остановлен: "+IRON+"\nНе выполнено: переплавить 8 железа, сделать нагрудник, проверить, добыть поножи, добыть ботинки.";
        String spoken=CompanionDialogue.summarize(plan,raw);
        h.assertTrue(spoken.startsWith("Накопал только 1 из 4") && spoken.length()<140,"Wrong partial outcome: "+spoken);
        h.assertTrue(!spoken.contains("Не успел")&&!spoken.contains("сумке")&&!spoken.contains("понож")&&!spoken.contains("Скрафтил"),"Technical roll call leaked: "+spoken);
        h.succeed();
    }
    @GameTest(template="empty")
    public static void repeatedFailuresIgnoreChangingCountsAndInventory(GameTestHelper h) throws Exception {
        var c=companion(h);finish(c,"IRON",CompanionActionResult.failed(IRON));int serial=c.autonomyLineSerial();
        String said=c.autonomyLine();
        h.assertTrue(serial>0 && said.length()<120&&!said.contains("сумке")&&!said.contains("минут")&&!said.contains("1 из"),"Robotic autonomous speech: "+said);
        reload(c,true);finish(c,"IRON",CompanionActionResult.failed(IRON.replace("1 из 4","2 из 4").replace("99 Палка","7 Уголь")));
        h.assertTrue(c.autonomyLineSerial()==serial,"Same problem announced after backoff/reload");h.succeed();
    }
    @GameTest(template="empty")
    public static void actualSuccessAllowsANewFailureNotice(GameTestHelper h) throws Exception {
        var c=companion(h);finish(c,"IRON",CompanionActionResult.failed(IRON));int before=c.autonomyLineSerial();
        finish(c,"IRON",CompanionActionResult.ok("Добыл железо."));reload(c,true);
        finish(c,"IRON",CompanionActionResult.failed(IRON));
        h.assertTrue(c.autonomyLineSerial()==before+1,"A new problem after real recovery was hidden");h.succeed();
    }
    @GameTest(template="empty")
    public static void newBlockerIsReportedButCancellationIsSilent(GameTestHelper h) throws Exception {
        var c=companion(h);finish(c,"IRON",CompanionActionResult.failed(IRON));int before=c.autonomyLineSerial();reload(c,true);
        finish(c,"IRON",CompanionActionResult.blocked("В сумке нет места."));
        h.assertTrue(c.autonomyLineSerial()==before+1 && c.autonomyLine().contains("сумка забита"),"A different actionable problem hidden");
        reload(c,true);finish(c,"IRON",CompanionActionResult.cancelled("Прервано."));
        h.assertTrue(c.autonomyLineSerial()==before+1,"Cancellation generated a complaint");h.succeed();
    }
    @GameTest(template="empty")
    public static void loadingCannotResetSpeechCooldownOrReviveOldComplaints(GameTestHelper h) throws Exception {
        var c=companion(h);finish(c,"IRON",CompanionActionResult.failed(IRON));int before=c.autonomyLineSerial();reload(c,false);
        finish(c,"WOOD",CompanionActionResult.failed("Не нашёл доступного дерева."));
        h.assertTrue(c.autonomyLineSerial()==before,"Reload reset global speech spacing");
        CompoundTag old=new CompoundTag();c.addAdditionalSaveData(old);old.remove("AutonomyReportedFailures");old.putInt("AutonomySpeechDelay",0);
        c.readAdditionalSaveData(old);finish(c,"WOOD",CompanionActionResult.failed("Не нашёл доступного дерева."));
        h.assertTrue(c.autonomyLineSerial()==before,"Upgrade replayed an existing five-minute complaint");h.succeed();
    }
    @GameTest(template="empty")
    public static void failureFactsAndRetryDelayRemainWhileSpeechIsQuiet(GameTestHelper h) throws Exception {
        var c=companion(h);finish(c,"WOOD",CompanionActionResult.failed("Не нашёл доступного дерева. Вещи сохранил."));
        var saved=new CompoundTag();c.addAdditionalSaveData(saved);
        h.assertTrue(saved.getCompound("AutonomyBackoff").getInt("WOOD")==CompanionAutonomy.FAILURE_BREAK_TICKS,"Physical retry delay changed");
        h.assertTrue(saved.getCompound("AutonomyReportedFailures").getString("WOOD").equals("WOOD"),"Failure memory absent");
        h.assertTrue(!(boolean)field(c.autonomy(),"explain"),"An automatic failure scheduled another verbose explanation");
        h.succeed();
    }
    @GameTest(template="empty")
    public static void naturalFailuresNeverCopyTechnicalTail(GameTestHelper h) {
        for(String problem:List.of("Не нашёл доступного дерева.","Не хватает материалов.","Не нашёл безопасного хода к 46.","Непонятная ошибка механизма.")) {
            String speech=CompanionFailureMessages.explain("mine_ore",problem+" В сумке: minecraft:iron_ingot, 33 Палка. Координаты: -43, 64, -288.");
            h.assertTrue(speech.length()<120&&!speech.contains("minecraft")&&!speech.contains("33")&&!speech.contains("46")&&!speech.contains("Координаты"),speech);
        }
        h.assertTrue(CompanionFailureMessages.kind("В сумке нет места.")==CompanionFailureMessages.Kind.BAG,"Missed full inventory");h.succeed();
    }
    @GameTest(template="empty")
    public static void multilineFailureCannotTurnIntoAFalseSuccess(GameTestHelper h) {
        String spoken=CompanionDialogue.summarize(List.of(new PlannedAction("craft_item",0,1,"minecraft:iron_sword")),
                "План остановлен: Не хватает материалов.\nВ сумке: 32 minecraft:dirt.\nКоординаты: -43, 64, -288.");
        h.assertTrue(spoken.equals("На всё пока не хватает материалов."),"Multiline report became false success or technical speech: "+spoken);h.succeed();
    }
    @GameTest(template="empty")
    public static void inventoryWordsCannotInventAFailureReason(GameTestHelper h) {
        String spoken=CompanionDialogue.summarize(List.of(new PlannedAction("place_block",0,1,"minecraft:chest")),
                "План остановлен: Не удалось завершить работу. В сумке: 11 брёвен, 32 камня, 4 рудного железа.");
        // A reason without a kind is said in the engine's own words (game 29.10); the bag is neither a reason nor said.
        h.assertTrue(spoken.equals("Не удалось завершить работу."),"Inventory invented a blocker: "+spoken);h.succeed();
    }
    /** Game 29.10: «Можешь построить дом?» on a dark-oak canopy stopped with the engine's reason, the player heard only «С этим пока не справился». */
    @GameTest(template="empty")
    public static void aStoppedPlanSaysTheEnginesOwnReason(GameTestHelper h) {
        String house=CompanionDialogue.summarize(List.of(new PlannedAction("build_house",0,1,"")),
                "План остановлен: Не нашёл ровную свободную площадку 7×7 рядом. Давай выберем место попросторнее.");
        h.assertTrue(house.equals("Не нашёл ровную свободную площадку 7×7 рядом. Давай выберем место попросторнее."),"The reason was lost: "+house);
        String bench=CompanionDialogue.summarize(List.of(new PlannedAction("craft_item",0,1,"minecraft:stone_pickaxe")),
                "План остановлен: Верстак рядом, но я сейчас не у него. Попроси ещё раз — дойду до него и сделаю.");
        h.assertTrue(bench.equals("Верстак рядом, но я сейчас не у него. Попроси ещё раз — дойду до него и сделаю."),"The reason was lost: "+bench);
        String receipt=CompanionDialogue.summarize(List.of(new PlannedAction("build_house",0,1,"")),"План остановлен: "+"Очень длинное объяснение без ключевых слов. ".repeat(4));
        h.assertTrue(receipt.equals("С этим пока не справился."),"A long receipt was spoken: "+receipt);
        // Review: the words go through speakable, IDs and coordinates stay in the journal, Latin leftovers are not said, one line only.
        var craft=List.of(new PlannedAction("craft_item",0,1,"minecraft:stone_pickaxe"));
        String bench2=CompanionDialogue.summarize(craft,"План остановлен: Не смог добраться до верстака на 12, 64, -30.");
        h.assertTrue(bench2.equals("Не смог добраться до верстака."),"Coordinates were spoken: "+bench2);
        String torch=CompanionDialogue.summarize(List.of(new PlannedAction("place_block",0,1,"minecraft:torch")),"План остановлен: Нет блока minecraft:torch в сумке, его подготовку пока не умею.");
        h.assertTrue(torch.equals("Нет блока "+CompanionDialogue.itemName("minecraft:torch")+" в сумке, его подготовку пока не умею."),"An ID was spoken: "+torch);
        String invented=CompanionDialogue.summarize(craft,"План остановлен: Неизвестный предмет: minecraft:steel_sword.");
        h.assertTrue(invented.equals("С этим пока не справился."),"An unknown ID was spoken: "+invented);
        String sword=CompanionDialogue.summarize(List.of(new PlannedAction("equip_item",0,1,"sword")),"План остановлен: В моей сумке нет подходящего предмета «sword» для этого слота.");
        h.assertTrue(sword.equals("С этим пока не справился."),"English was spoken: "+sword);
        String steps=CompanionDialogue.summarize(List.of(new PlannedAction("obtain_item",0,1,"minecraft:iron_helmet")),"План остановлен: слишком много шагов ради одного предмета.");
        h.assertTrue(steps.equals("Слишком много шагов ради одного предмета."),"Lowercase start: "+steps);
        String smelt=CompanionDialogue.summarize(craft,"План остановлен: Не удалось забрать плавку из печи.\nДобыча земли завершена: добыл 4 блоков.");
        h.assertTrue(smelt.equals("Не удалось забрать плавку из печи."),"A later line was spoken: "+smelt);h.succeed();
    }
    @GameTest(template = "empty")
    public static void houseSiteRefusalNamesTheBuildingCatalogue(GameTestHelper h) {
        var house = List.of(new PlannedAction("build_house", 0, 1, ""));
        String reason = "Не нашёл ровную свободную площадку 7×7 рядом. Давай выберем место попросторнее.";
        String stopped = "План остановлен: " + reason;
        String bound = CompanionDialogue.summarize(house, stopped, "Ctrl + K");
        h.assertTrue(bound.startsWith(reason) && bound.contains("«Постройки»") && bound.contains("Ctrl + K"),
                "The refusal should keep the reason and name the catalogue shortcut: " + bound);
        String unbound = CompanionDialogue.summarize(house, stopped, "");
        h.assertTrue(unbound.startsWith(reason) && unbound.contains("«Постройки» в задачах компаньона"),
                "The menu route should work without a shortcut: " + unbound);
        String materials = "План остановлен: Не хватает брёвен.";
        h.assertTrue(CompanionDialogue.summarize(house, materials, "Ctrl + K").equals(CompanionDialogue.summarize(house, materials)),
                "A material shortage should keep its own reply");
        var pen = List.of(new PlannedAction("build_pen", 0, 1, ""));
        h.assertTrue(CompanionDialogue.summarize(pen, stopped, "Ctrl + K").equals(CompanionDialogue.summarize(pen, stopped)),
                "A pen may use the same site refusal and has its own building rules");
        h.succeed();
    }

    /** Issue 61 (stream 01.11): his own cooking was told aloud with the furnaces' places and the whole bag. */
    @GameTest(template="empty")
    public static void furnacePlacesAreNotSpoken(GameTestHelper h) {
        String one=CompanionDialogue.speakable("Переплавил 8 «Сырая говядина» и забрал 8 «Стейк». Печь на 300, 70, -176. В сумке ещё 5 «Сырая говядина» — больше стопки за раз не беру. В сумке: 12 Булыжник, 3 Дуб.");
        h.assertTrue(one.equals("Переплавил 8 «Сырая говядина» и забрал 8 «Стейк». В сумке ещё 5 «Сырая говядина» — больше стопки за раз не беру."),"One furnace: "+one);
        String two=CompanionDialogue.speakable("Переплавил 16 «Сырая говядина» в 2 печах и забрал 16 «Стейк». Печи: 1, 2, 3; -4, 5, 6. В сумке: 12 Булыжник.");
        h.assertTrue(two.equals("Переплавил 16 «Сырая говядина» в 2 печах и забрал 16 «Стейк»."),"Two furnaces: "+two);
        String parked=CompanionDialogue.speakable("Заложил 16 «Сырая говядина» в печи на 1, 2, 3; -4, 5, 6. Жарится дольше 20 секунд, вернусь за продуктом, когда всё будет готово.");
        h.assertTrue(parked.equals("Заложил 16 «Сырая говядина» в печи. Жарится дольше 20 секунд, вернусь за продуктом, когда всё будет готово."),"Parked: "+parked);
        h.assertTrue(CompanionDialogue.speakable("В сумке:").isEmpty(),"A marker alone");
        h.succeed();
    }
    /** Issue 61, review: a collect that failed says where the product stays only to the model (his status), not aloud. */
    @GameTest(template="empty")
    public static void theFurnaceLeftBehindIsKnownButNotSpoken(GameTestHelper h) throws Exception {
        var c=companion(h);
        finish(c,"COLLECT",CompanionActionResult.failed("Переплавил 0 из 8 «Сырая говядина», забрал из печи 0 «Стейк». Печь пропала или недоступна: что в ней было, не забрать. Сырьё и топливо остались в печи на 600, 141, -174 — переплавленное можно забрать оттуда."));
        h.assertTrue(c.autonomyLine().endsWith("Сырьё и топливо остались в печи — переплавленное можно забрать оттуда.") && !c.autonomyLine().contains("600"),"Said: "+c.autonomyLine());
        h.assertTrue(c.getLastTaskResult().contains("в печи на 600, 141, -174"),"The place is lost for the model: "+c.getLastTaskResult());
        h.succeed();
    }
    /** Issue 61: a long goal's snag is said aloud and shown in Tasks with the step's own words, without its places and the bag. */
    @GameTest(template="empty")
    public static void goalSnagIsToldWithoutPlacesOrTheBag(GameTestHelper h) throws Exception {
        var reason=CompanionAgenda.class.getDeclaredMethod("reason",String.class);reason.setAccessible(true);
        String why=(String)reason.invoke(null,"Добыл 3 блока руды.\nПлан остановлен: Не смог добраться до верстака на 12, 64, -30. Вещи сохранил. В сумке: 4 Палка, 2 Рудное железо.");
        h.assertTrue(why.equals("Не смог добраться до верстака. Вещи сохранил."),"Snag: "+why);
        h.assertTrue(reason.invoke(null,"План остановлен: В сумке: 4 Палка.").equals("не получилось."),"An empty reason is said");
        h.succeed();
    }
    /**
     * Game 13.11: «иди домой» with the marker in another world was heard as «С этим пока не справился», and the companion
     * not loaded spoke of himself in the third person. Both are said in his own short words, no world id and no coordinates.
     */
    @GameTest(template="empty")
    public static void placeRefusalsAreSaidInHisOwnShortWords(GameTestHelper h) {
        var walk=List.of(new PlannedAction("go_to_place",0,1,"дом"));
        String elsewhere=CompanionDialogue.summarize(walk,"План остановлен: Метка «дом» в другом измерении (world), пешком отсюда туда не дойти.");
        h.assertTrue(elsewhere.equals("Метка «дом» в другом измерении — туда пешком не дойти."),"The world id or the excuse was spoken: "+elsewhere);
        String home=CompanionDialogue.summarize(walk,"План остановлен: Дом в другом измерении (nether), пешком отсюда туда не дойти.");
        h.assertTrue(home.equals("Дом в другом измерении — туда пешком не дойти."),"The home was not said as the home: "+home);
        String unloaded=CompanionDialogue.summarize(walk,"План остановлен: Компаньон не загружен рядом с тобой.");
        h.assertTrue(unloaded.equals("Я ещё не загрузился рядом с тобой — подожди чуть-чуть."),"An engine line was spoken: "+unloaded);
        String noPath=CompanionDialogue.summarize(walk,"План остановлен: До метки «дача» дойти не смог: нет пути.");
        h.assertTrue(noPath.equals("К метке «дача» пути нет."),"No way was not said as no way: "+noPath);
        for(String said:List.of(elsewhere,home,unloaded,noPath))
            h.assertTrue(said.length()<=80&&!said.contains("world")&&!said.contains("nether")&&!said.contains("Компаньон"),said);
        h.succeed();
    }
    /**
     * «Домой дойти не смог: нет пути.» is the walk note CompanionWork.finish puts after another order's own reason: a
     * store that failed at the chest keeps its own reason in speech, and a quoted item is never named as a marker.
     */
    @GameTest(template="empty")
    public static void anAppendedHomeNoteDoesNotSpeakForAnotherOrder(GameTestHelper h) {
        var store=List.of(new PlannedAction("store_items",0,1,"stone"));
        String report="План остановлен: Сложил 4 предметов. Рядом нет сундука с местом для этих вещей. Домой дойти не смог: нет пути.";
        h.assertTrue(CompanionFailureMessages.kind(report)!=CompanionFailureMessages.Kind.NO_PATH,"The walk home made the order a no-path: "+CompanionFailureMessages.kind(report));
        String chest=CompanionDialogue.summarize(store,report);
        h.assertTrue(chest.contains("нет сундука с местом для этих вещей"),"The order's own reason was dropped: "+chest);
        h.assertTrue(!chest.contains("Туда нет пути"),"The walk home spoke for the order: "+chest);
        // A quoted item is no place: only a marker walk's own line names a marker.
        String smelt="План остановлен: Переплавил 0 из 8 «Сырая говядина», забрал из печи 0 «Стейк». Печь пропала или недоступна. Домой дойти не смог: нет пути.";
        String cooked=CompanionDialogue.summarize(List.of(new PlannedAction("smelt_items",0,1,"minecraft:iron_ingot")),smelt);
        h.assertTrue(!cooked.contains("метке"),"A quoted item was named as a marker: "+cooked);
        h.assertTrue(cooked.contains("Печь пропала"),"The furnace's own reason was dropped: "+cooked);
        h.assertTrue(!CompanionFailureMessages.explain("", "План остановлен: Не смог дойти до сундука с «Булыжник»: нет пути.").contains("метке"),
                "A quoted item named a marker in a no-path: "+CompanionFailureMessages.explain("", "План остановлен: Не смог дойти до сундука с «Булыжник»: нет пути."));
        // A walk that itself found no way is still said as no way: the note is stripped, the reason is not.
        h.assertTrue(CompanionFailureMessages.kind("План остановлен: До места на 20, 1, 8 дойти не смог: нет пути.")==CompanionFailureMessages.Kind.NO_PATH,
                "A station walk's no-path was lost");
        h.assertTrue(CompanionFailureMessages.kind("План остановлен: Домой дойти не смог: нет пути.")==CompanionFailureMessages.Kind.NO_PATH,
                "A home walk's no-path was lost");
        h.succeed();
    }
    private static CompanionEntity companion(GameTestHelper h) {
        var c=h.spawn(AICompanionMod.COMPANION.get(),2,1,2);c.setNoAi(true);return c;
    }
    private static void reload(CompanionEntity c,boolean expireDelay) {
        var saved=new CompoundTag();c.addAdditionalSaveData(saved);
        if(expireDelay){saved.putInt("AutonomySpeechDelay",0);saved.put("AutonomyBackoff",new CompoundTag());}
        c.readAdditionalSaveData(saved);
    }
    private static Object field(Object object,String name) throws Exception {
        var field=object.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(object);
    }
    @SuppressWarnings({"unchecked","rawtypes"})
    private static void finish(CompanionEntity c,String deed,CompanionActionResult result) throws Exception {
        var type=(Class<? extends Enum>)Class.forName("dev.aicompanion.entity.CompanionAutonomy$Deed");
        var method=CompanionAutonomy.class.getDeclaredMethod("finished",type,CompanionActionResult.class);method.setAccessible(true);
        method.invoke(c.autonomy(),Enum.valueOf(type,deed),result);
    }
}
