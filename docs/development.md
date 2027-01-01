# Разработка AI Companion через Codex и Claude Code

## Цель и текущие границы

Олег — компаньон для одиночного Minecraft Java 1.21.1: общается по-русски,
помогает добывать и переносить ресурсы, создавать предметы, строить небольшой
дом и сражаться. Важен наблюдаемый результат в настоящем мире: нужные материалы
в инвентаре, достижимый маршрут, выполненный рецепт, полученный игроком предмет.
Произвольное строительство и полностью самостоятельная игра пока вне реализованных возможностей.

OpenRouter отвечает за свободный диалог и предложения планов. Inworld или ElevenLabs распознаёт речь и озвучивает реплики.
Прямые команды и многие проверки доступны без этих сервисов. Сохраняемая
цель в `CompanionGoals` поддерживает конкретный сценарий каменных кирок
для компаньона и игрока. Долгие цели ведёт `CompanionAgenda`, но только из
закрытого каталога `CompanionPlaybooks` (`gear_up`, `prepare_nether`,
`defeat_ender_dragon`, `find_diamonds`); это не универсальный планировщик: модель выбирает id
из каталога и не сочиняет этапы, а умения, которых у Олега ещё нет, он называет честно.

Закреплённый стек указан в `gradle.properties` и `build.gradle`:
Java 21, Minecraft 1.21.1, NeoForge 21.1.262. Номер версии мода (`mod_version`)
меняется только по явному указанию владельца. [README](../README.md) описывает установку и управление.

## Один источник правил для двух помощников

[AGENTS.md](../AGENTS.md) хранит общие ограничения и рабочие правила.
[CLAUDE.md](../CLAUDE.md) импортирует его через `@AGENTS.md`.
Так не нужно вручную синхронизировать две копии инструкций. Открывайте помощника
в корне репозитория. Ссылки на это руководство в AGENTS.md обычные: нужный раздел
читается по задаче, а весь документ не импортируется автоматически.

При переходе со старого `CLAUDE.md` сначала перенесите актуальные ограничения
в общий файл: публикация только по отдельной команде, запрет платных проверок
без разрешения, согласованные предел ответа OpenRouter и история диалога.
Частные имена, локальные пути, переписку и отчёты переносить в публичные правила не нужно.

После обновления мода, успешной сборки и подходящих проверок устанавливайте JAR
локально по правилам раздела «Локальная установка после обновления» в AGENTS.md.
Публикация исходников и JAR требует отдельной прямой команды пользователя;
локальная установка, исправление или одобрение результата не разрешают отправку на GitHub.
Без нового номера версии по прямой команде владельца сохраняйте `mod_version`;
для нескольких выпусков одной версии используйте различимые названия/теги с датой.
Локальный `GITHUB_PUBLICATION.md`, если он есть, содержит порядок безопасной
публикации и не отправляется в репозиторий. Новый JAR собирайте из конкретного
публикуемого коммита; не берите оставшийся файл от прежних исходников.

Сами принципы работы — в разделе «Как работать» AGENTS.md; здесь они не повторяются.
Подход адаптирован из [Karpathy-Inspired Claude Code Guidelines](https://github.com/multica-ai/andrej-karpathy-skills):
это интерпретация наблюдений Карпатого сообществом, а не инструкция его авторства.
Механика файлов сверена с документацией [Codex](https://developers.openai.com/codex/guides/agents-md/)
и [Claude Code](https://code.claude.com/docs/en/memory#import-additional-files).

## Оформление настроек Олега

На главном экране кнопка с майкой над портретом открывает выбор PNG. Подходят классический скин Minecraft 64×64 и текстура Олега 1254×1254. Одежда хранится в профиле Minecraft и видна в меню и в мире. Голова и мимика берутся из мода. Shift + нажатие на майку возвращает исходную одежду.

В меню BK77G Олег остаётся слева, параметры открываются справа; закатный фон, тёмные панели и шрифт интерфейса Minecraft общие для разделов.

- Шапка страниц настроек: светлое название «Олег AI-Companion» и ссылка «by JeensLab» справа; над правой колонкой — путь через « / » из кликабельных частей, который в узком окне переносится на две строки, а длинные подписи сокращаются и показывают полный путь в подсказке.
- Карточки разделов и групп показывают названия, пояснения доступны при наведении или фокусе с клавиатуры; нажатие на подпись открывает подтверждение перехода в репозиторий AI-Companion.
- При переходе в раздел или редактор размер и положение Олега сохраняются. Для названия используется шрифт Minecraft с более широким пиксельным глифом строчной `m`; в редакторе характера многострочное поле занимает свободное место между подсказкой и кнопками сохранения.

Новые страницы используют `CompanionMenuPage` и геометрию `CompanionSettingsLayout`.

- Палитра элементов — `client/settings/CompanionMenuStyle`, отрисовка карточек и значений — `CompanionMenuButton`.
- Длинные списки прокручиваются в правой панели колёсиком, ползунком или клавишами Page Up и Page Down; на вложенных страницах «Назад» стоит под рамкой у левого края.
- Главная страница: слева «Быстрый старт» с подключением модели, клавишей чата и переходом в «Голос и микрофон», справа «Все настройки» с четырьмя разделами; внизу «Экспорт» и «Импорт» переносят настройки и привязки клавиш через JSON, ключи API и данные мира остаются локальными.
- Новая настройка добавляется в `CompanionSettingsCatalog`; для выключателя на специальной странице используйте `configToggle`.

У переключателя слева название, справа текст состояния. «Вкл.» светло-зелёный, «Выкл.» мягко-красный. Недоступная строка приглушена целиком; при наведении мышью или фокусе с клавиатуры выделяется рамка, а цвет состояния сохраняется.


### Как добавить настройку механики

Пример из меню — **Все настройки → Путь и защита → Лодки и препятствия → Открывать и закрывать калитки**.

1. В `OpenRouterConfig` объявлен параметр `FENCE_GATES` с ключом `fenceGates` и значением по умолчанию `true`.
2. В `client/settings/CompanionSettingsCatalog.java` найдите нужную группу в `SECTIONS`. Для калиток в ней есть запись типа `Toggle` с подписью «Открывать и закрывать калитки», подсказкой о поведении в обоих состояниях и ссылкой на `FENCE_GATES`. Раздел и поиск читают одну запись. Для целого числа используйте `NumberOption`, для строки — `Text`.
3. Для серверной механики передайте значение через `CompanionPreferences`. У калиток оно попадает в `setFenceGates`, а `CompanionGateGoal` и `CompanionNodeEvaluator` учитывают его при движении. Проверьте поведение в обоих состояниях, как в `CompanionGateTests`.

Запустите `./gradlew checkSettingsMenu` (на Windows — `.\gradlew.bat checkSettingsMenu`). Проверка входит в обычный `build` и выводит ключи параметров, для которых в меню нет элемента управления. Расположение и подпись проверьте в игре, открыв раздел и найдя ту же настройку через поиск.

## Карта кода

Пути в таблице относительны к `src/main/java/dev/aicompanion/`.

| Задача | С чего начать |
| --- | --- |
| Регистрация, события, владелец компаньона | `AICompanionMod.java`, `entity/CompanionEvents.java`, `entity/CompanionLost.java`, `entity/CompanionChunks.java`, `entity/CompanionLastChunks.java`, `entity/CompanionOtherAccount.java`; тесты `CompanionLostTests`, `CompanionOtherAccountTests` |
| Чат и прямые команды | `client/CompanionChatScreen.java`, `CompanionLocalCommands.java`, `CompanionWorkCommands.java`, `CompanionGoalCommands.java` |
| Обращение в обычном чате (KRPEW) | `CompanionChatAddress.java`, `client/CompanionChatListener.java`, `OpenRouterConfig.LISTEN_NORMAL_CHAT`; тесты `CompanionChatAddressTests` |
| Мат и оскорбления в речи | `client/CompanionDecency.java`, `client/CompanionSwearing.java`, `CompanionPersonality.spoken`; тесты `CompanionDecencyTests`, `CompanionSwearingTests` |
| Запрос модели, промпт, таймауты | `client/OpenRouterClient.java`, `OpenRouterRetry.java`, `client/OpenAiResponses.java`, `GameContext.java`, `SnapshotLines.java`, `client/CompanionModelScreen.java`, `client/CompanionModelLayout.java`; тесты `CompanionResponsesTests`, `CompanionScreenLayoutTests` |
| Допустимые действия и параметры | `client/CompanionPlanCodec.java`, `CompanionPlanRequirements.java`, `PlannedAction.java` |
| Сломать стоящий блок (`break_block`) | `entity/CompanionBreakBlock.java`, `CompanionHandOver.java`, `client/CompanionWorkCommands.breakBlock`; тесты `CompanionBreakBlockTests` |
| Очередь, приоритеты, отмена, восстановление плана | `client/CompanionTaskQueue.java`, `CompanionActionExecutor.java`, `CompanionPlanRunner.java`, `CompanionServerPlanPort.java`, `client/CompanionPlanGenerations.java` |
| Поведение, добыча, крафт, хранение | `entity/CompanionEntity.java`, `CompanionWork.java` и классы конкретной механики в `entity/` |
| Компоненты после разделения больших классов | `entity/CompanionGathering.java`, `CompanionGatherGoals.java`, `CompanionOreMining.java`, `CompanionWorkCrafting.java`, `CompanionStoneMining.java`, `CompanionHunting.java` |
| Песок, гравий, кремень (`gather_loose`, `obtain_item`) | `entity/CompanionGround.java`, `CompanionDigGoal.java`, `CompanionFlint.java`, `CompanionObtain.java`; тесты `CompanionLooseTests`, `CompanionFlintProtocolTests` |
| Отдать вещь без модели | `client/CompanionGiveOrder.java`, `entity/CompanionGiftKind.java`, `entity/CompanionHandOver.java`; тесты `CompanionGiveOrderTests` |
| Подбор лежащих рядом вещей (`pick_up_nearby`) | `entity/CompanionPickUp.java`, `CompanionEntity.pickUpNearby()`, `client/CompanionPickUpCommands.java`, `entity/CompanionStuckArrows.java`; тесты `CompanionPickUpTests`, `CompanionStuckArrowTests` |
| Срочный приказ посреди добычи | `entity/CompanionParkedOrder.java`, `CompanionEntity.parkWork()`, `client/CompanionActionExecutor.java`, `CompanionParkLink.java`; тесты `CompanionUrgentOrderTests` |
| Выбросить на землю (`drop_items`) | `client/CompanionThrowOrder.java`, `entity/CompanionThrowOut.java`, `client/CompanionDangerAnswer.java`, `entity/CompanionFreeCell.java`; тесты `CompanionThrowOutTests` |
| Предметы, экипировка, сундуки и печи | `entity/CompanionBag.java`, `CompanionEquipment.java`, `CompanionChests.java`, `CompanionFurnaces.java`, `CompanionWholeStock.java`, `CompanionContainers.java`, `client/CompanionWholeStockOrder.java`, `client/CompanionThingAmounts.java`, `client/CompanionWholeStockQuestion.java`; тесты `CompanionWholeStockTests`, `CompanionWholeStockWordTests` |
| «Перенеси всё из этого сундука на дачу» | `client/CompanionMoveCommands.java`, `entity/CompanionMoving.java`; тесты `CompanionMoveThingsTests` |
| Дом и память о сундуках и печах (`set_home`) | `entity/CompanionPlaces.java`, `CompanionPlayerBuilds.java`, `CompanionHomeTrip.java`; тесты `CompanionHomeTests` |
| Постройки по шаблонам деревни | `entity/CompanionVillageBuildings.java`, `CompanionTemplates.java`, `CompanionHouse.java`, `CompanionBuildPlacement.java`, `CompanionHouseOrders.java`, `CompanionHouseRoom.java`, `CompanionBuildOrder.java`, `CompanionSight.java`, `CompanionPlankHouse.java`, `CompanionHouseMaterials.java`, `CompanionScaffold.java`, `CompanionHouseSite.java`, `CompanionSiteClearing.java`, `client/CompanionBuildGhost.java`, `CompanionGhostPlacement.java`; тесты `CompanionBuildReachTests` |
| Метки на карте (`remember_place`, `go_to_place`) | `entity/CompanionMarkers.java`, `CompanionMarkerNames.java`, `CompanionMarkerBoard.java`, `client/CompanionPlaceSpeech.java`, `client/CompanionMarkersScreen.java`; тесты `CompanionPlaceMarkerTests` |
| Пост у метки (охрана точки) | `entity/CompanionPost.java`, `CompanionGuardWatch.java`, `client/CompanionPostSpeech.java`; тесты `CompanionMarkGuardTests` |
| Раскладка по сундукам (`sort_chests`) | `entity/CompanionSorting.java`, `CompanionSortGroups.java`; тесты `CompanionSorting*Tests`, `CompanionStoreGroupsTests` |
| Загон и разведение животных | `entity/CompanionPen.java`, `CompanionBreeding.java`; тесты `CompanionPenTests` |
| Калитка на маршруте | `entity/CompanionGateGoal.java`, `entity/CompanionNodeEvaluator.java`, `OpenRouterConfig.FENCE_GATES`; тесты `CompanionGateTests` |
| Железная дверь на маршруте (тикет 35) | `entity/CompanionIronDoors.java`, `entity/CompanionNodeEvaluator.java`, `entity/CompanionNavigation.java`; тесты `CompanionIronDoorTests`, `CompanionIronDoorWiringTests`, `CompanionIronDoorRecordTests` |
| Путь по стороне света и к крепости Края (`walk_heading`) | `entity/CompanionCourse.java`, `client/CompanionHeadingCommands.java`; тесты `CompanionCourseTests`, `CompanionEyeCourseTests` |
| Путь к постройке (`walk_heading fortress`) | `entity/CompanionPortalClimb.java`, `entity/CompanionSites.java`, `CompanionCourse.tick`, `CompanionLava.heldAtEdge`; тесты `CompanionFortressTests` |
| Постройки и биомы верхнего мира (`walk_heading to_…`) | `entity/CompanionSites.java`, `CompanionMapSearch.java`, `CompanionBiomeSearch.java`, `client/CompanionBiomeWords.java`, `client/CompanionBuildingCommands.java`; тесты `CompanionBiomeWalkTests`, `CompanionBuildingWalkTests` |
| Самостоятельная переправа (`row_boat`) | `entity/CompanionBoatCrossing.java`, `CompanionBoatRoute.java`, `CompanionCoastRoute.java`; тесты `CompanionBoatCrossingTests` |
| Уступить место игроку | `entity/CompanionMakeRoom.java`, `CompanionFootwork.harmless`, `OpenRouterConfig.MAKE_ROOM`; тесты `CompanionMakeRoomTests`, `CompanionRoomEntryTests` |
| Грядки, посадка и урожай | `entity/CompanionFarming.java`, `CompanionCrops.java`; тесты `CompanionFarmTests`, `CompanionStemTests`, `CompanionFarmObtainTests` |
| «Посади всю пшеницу / все семена» (`farm_crops`, `count` 0) | `entity/CompanionSowing.java`; тесты `CompanionSowAllTests` |
| Сохранение, бой, питание и плавание | `entity/CompanionEntityNbt.java`, `CompanionCombat.java`, `CompanionEating.java`, `CompanionSwimming.java` |
| Еда по просьбе (`eat_food`) | `entity/CompanionEating.java`, `client/CompanionEatCommands.java`, `CompanionServerPlanPort.waitForMeal`; тесты `CompanionEatOrderTests` |
| Зелья (`drink_potion`) | `entity/CompanionDrinking.java`, `CompanionEating.java`, `client/CompanionDrinkCommands.java`; тесты `CompanionDrinkTests`, `CompanionDrinkFightTests`, `CompanionDrinkSwingTests` |
| Помощь рубить («Помогу!») | `entity/CompanionChopHelp.java`, `CompanionGatherGoals.java`, `CompanionAutonomy.java`; тесты `CompanionChopHelpTests` |
| Лук в бою: натяжение, стрелы, линия огня | `entity/CompanionArchery.java`; тесты `CompanionBowTests` |
| Рыбалка (`fish`) | `entity/CompanionFishing.java`, `CompanionBobber.java`, `CompanionFishingInvitation.java`, `CompanionChores`, `client/CompanionBobberRenderer.java`; тесты `CompanionFishingTests` |
| Бой с драконом: кристаллы, стрелы, меч | `entity/CompanionEndCrystals.java`, `CompanionDragonArrows.java`, `CompanionDragonBlade.java`, `entity/CompanionDragonRam.java`, `entity/CompanionArrowFlight.java`; тесты `CompanionEndCrystalTests`, `CompanionDragonArrowTests`, `CompanionDragonBladeTests` |
| Долговременная цель и подтверждение выдачи | `entity/CompanionGoals.java`, `CompanionActionResult.java` |
| Долгая цель (броня, Незер, дракон) | `entity/CompanionAgenda.java`, `CompanionPlaybooks.java`, `CompanionMilestones.java`, `CompanionAgendaTogether.java`, `CompanionAgendaDetour.java`, `CompanionAgendaData.java`, `CompanionAgendaView.java`, `client/CompanionTasksScreen.java`, `entity/CompanionTaskBoard.java`; тесты `CompanionAgendaTests`, `CompanionDragonGoalTests` |
| Алмазная шахта (`find_diamonds`, `dig_for_diamonds`) | `entity/CompanionExpedition.java`, `CompanionShaftPlan.java`, `CompanionMineSite.java`, `CompanionCaveSense.java`, `CompanionSeal.java`, `CompanionChunkTicket.java`; тесты `CompanionRetreatTests` |
| Проводник из пещеры (`find_cave_exit`) | `entity/CompanionCaveTrail.java`, `CompanionCaveExit.java`, `CompanionCaveStairs.java`; тесты `CompanionCaveExitTests` |
| Взгляд и повадки | `entity/CompanionAttention.java`, `CompanionGaze.java`, `client/CompanionRenderer.java`; тесты `CompanionAttentionTests`, `CompanionGazeTests` |
| Навигация и выход из сложного рельефа | `entity/CompanionTravel.java`, `CompanionMiningNavigation.java`, `CompanionRecovery.java`, `CompanionPillar.java` |
| Лестница вверх к игроку и основа шахты | `entity/CompanionClimbToPlayer.java`, `CompanionComeBack.java`, `CompanionShaftPlan.java`, `CompanionExpeditionStairsUp.java`, `CompanionExpeditionDig.java`, `CompanionSeal.java`, `CompanionMineArena.java` |
| Портал пешком (`enter_portal`) | `entity/CompanionPortals.java`; тесты `CompanionPortalTests`, `CompanionEndPortalTests` |
| Портал Края (`open_end_portal`) | `entity/CompanionEndPortal.java`; тесты `CompanionEndPortalTests` |
| Первым в портал (`enter_portal` с item) | `entity/CompanionFirstThrough.java`, `CompanionPortals.java`; тесты `CompanionFirstThroughTests` |
| Генератор булыжника (`build_cobble_gen`) | `entity/CompanionCobbleGen.java`; тесты `CompanionCobbleGenTests` |
| Голем (`build_golem`) | `entity/CompanionGolem.java`; тесты `CompanionGolemTests` |
| Окна, клавиши, внешний вид | `client/AICompanionClient.java`, `*Screen.java`, `CompanionRenderer.java`, `assets/aicompanion/` |
| Голос | `client/MicrophoneRecorder.java`, `CompanionSpeech.java`, `SpeechProvider.java`, `SpeechEngine.java`, `MacOsVoice.java`, `InworldSttClient.java`, `InworldTtsClient.java`, `ElevenLabsVoiceClient.java`, `CompanionVoiceAudio.java`, `CloudVoiceHint.java`, `WindowsVoice.java`; тесты `CompanionElevenLabsVoiceTests` |
| Анекдоты | `CompanionJokes.java`, `client/CompanionAmbientClient.tellJoke`, `OpenRouterConfig`; тесты `CompanionJokeTests`, `CompanionMurmurTests`, `CompanionSpeechTests` |
| Факты о Minecraft | `data/aicompanion/knowledge/facts.txt`, `CompanionFacts.java`, `client/CompanionFactCommands.java`, `client/CompanionFactClient.java`; тесты `CompanionFactTests` |
| Облачко с репликой над головой | `client/CompanionSpeechBubble.java`, `client/CompanionBubbleTurns.java`; тесты `CompanionSpeechBubbleTests` |
| Разговор по своей инициативе, память и характер | `CompanionConversation.java`, `CompanionMemoryFlow.java`, `entity/CompanionMemory.java`, `CompanionSoul.java`, `CompanionTopics.java`, `CompanionMemoryCodec.java`, `CompanionBonds.java` |
| Гитара и вечер у костра | `entity/CompanionCampfire.java`, `CompanionMusicLibrary.java`, `client/CompanionMusicPack.java`; подробности ниже |
| Новогодний Олег | `entity/CompanionNewYear.java`, `client/CompanionNewYearCommands.java`, `CompanionSantaHatLayer.java`, `client/CompanionLocalAnswers.java`; тесты `CompanionNewYearTests` |
| Жесты по просьбе | `entity/CompanionGestures.java`, `client/CompanionGestureCommands.java`, `CompanionGestureModel.java`; тесты `CompanionGestureTests` |
| Локальные настройки и диагностика | `OpenRouterConfig.java`, `CompanionDiagnostics.java`, [SECURITY.md](../SECURITY.md) |
| Регрессии и структуры | `gametest/`, `entity/CompanionStairApproachTests.java`, `src/main/resources/data/aicompanion/structure/` |

Детальные правила поведения и краевые случаи — в Javadoc перечисленных классов и профильных разделах этого руководства.

Путь поручения от чата до сообщения игроку описан в AGENTS.md.
Долгая цель не ждёт итога в очереди: `pursue_goal` принимается (`ACCEPTED`),
задача очереди закрывается, а дальше цель живёт на сервере в `CompanionAgenda`.
Она использует только навыки, которые уже есть; этап, который Олег один не может,
идёт «вместе с игроком»: цель ждёт в состоянии `TOGETHER` и засчитывает его по факту.

`client/` содержит и настоящие клиентские классы, и общую логику планов.
Например, сервер регистрирует `CompanionServerPlanPort.tick`, а GameTest используют
`CompanionPlanRunner`. Нельзя определять сторону исполнения только по папке.

При добавлении действия проверьте всю цепочку: список и параметры в codec,
описание инструмента в OpenRouter, прямую команду при необходимости, нормализацию
запроса, серверное исполнение, ожидание результата, отмену и регрессию.
Существующие тесты ищите по имени действия и механики, а не только по имени класса.

## Как добавить постройку

- Набор — список `ALL` в `entity/CompanionVillageBuildings.java`; шаблоны берутся из запущенной игры (`minecraft:village/...`), в JAR мода ничего не кладётся.
- Строка набора: русское имя, вид, путь шаблона под `village/` и размер (ширина × глубина × высота).


1. Возьмите шаблон из клиентского JAR (`data/minecraft/structure/village/<тип>/houses/*.nbt`, файл — gzip-NBT; имя должно совпасть с `ResourceLocation`) и посмотрите размер и палитру.
2. Здание подходит, если: объём ширина × глубина × высота не больше `MAX_VOLUME` (1500), высота не больше `MAX_HEIGHT` (11, самое высокое здание, которое Олег достроил с лесов из земли); у каждого блока есть предмет, и это обычный блок верхнего мира; нет жидкостей (лава, вода, котёл с водой), грядок и посевов, цветочных горшков. Для таких блоков в стройку особых случаев не добавляйте, берите другой шаблон.
3. Главное — здание нужно достроить: запустите стройку из полной сумки с землёй (лесам) и инструментами на арене GameTest. Из 86 зданий пяти типов деревень без воды, лавы, грядок и горшков так достроились 16 — они и есть набор (два запуска подряд, по одному зданию за раз, с первого раза): у остальных опора блока не держится (растения, снег, слой травы), не достают леса до верхних рядов крыши или нужно несколько «дострой», либо не хватает времени. Не добавляйте здание, которое не прошло такой запуск: «дострой» после остановки — это не то же самое, что построил сразу. Трава, цветы, папоротники и слой снега шаблона в здание не входят (их клетки — воздух здания), тропинка ставится землёй. Всё остальное на палитре — из того, что Олег добывает или делает сам, либо из списка того, что приносит игрок (`PLAYER_BRINGS` в `CompanionBuildPartsTests`: стекло, факелы, кровати, печные блоки и т. п.): здание с чем-то ещё этот тест не пропустит.
4. Имя короткое, различимое и не совпадает с домом 5×5: «дом», «маленький дом», «небольшой дом», «деревянный дом» остаются им. Одинаковые по виду здания различайте типом деревни или номером («кузница равнин 2», «таёжный дом»). Вид — один из `KINDS` (с формами, как его просят: «кузницу», «храм»); новый вид добавляйте и туда, с основой слова для «похожих».
5. Размер в строке должен совпадать с шаблоном, а список для модели — укладываться в `MODEL_TEXT_LIMIT` (1500 знаков): его проверяет `CompanionCatalogueTests.everyBuildingOfTheCatalogueIsAFittingTemplateOfTheGame`. Тот же тест проверяет, что «построй <имя>» прямой командой называет именно эту постройку, а не дом 5×5.

Модель видит набор в системном промпте (`OpenRouterClient`, действие `build_house`, текст из `CompanionVillageBuildings.modelText()`): точное имя, `resume` для «дострой», пустой `item` — дом 5×5. Имя не из набора план отклоняет целиком (`CompanionPlanCodec`), а Олег в ответе называет похожие того же вида; согласуйте с этим тесты `CompanionCatalogueTests`.

## Гитара и вечер у костра

- Запуск и посадка — `entity/CompanionCampfire.java` (место напротив игрока или рядом, подход, окончание, выбор записи; ответ называет настоящую запись — номер и имя из файла), поза и гитара — `client/CompanionRenderer.java`, `/sit` — `entity/CompanionSeat.java`.
- Записи — `entity/CompanionMusicLibrary.java`: семь встроенных из JAR (`BUILTIN`, звуки `aicompanion:guitar_builtin/…`) и все `.ogg` из `config/aicompanion/music` и подпапок; длина читается из Ogg Vorbis, настроение — целое число 0–999 в начале имени файла, название — из имени; файл с именем встроенной записи пропускается. Шкала выбора: «самую грустную» — минимум, «самую весёлую» — максимум, «погрустнее»/«повеселее» — ближайшая ниже/выше, «другую» — любая другая; «сыграй из майнкрафта» (`vanilla`) — `CompanionTunes.java`.
- Папка читается при запуске игры, перезагрузке ресурсов и входе в мир, а на просьбу сыграть другую — заново; на сервере и клиенте нужен одинаковый набор своих записей. `client/CompanionMusicPack.java` собирает динамический ресурспак и сверяет отпечаток папки (пути, размеры, время файлов); `client/CompanionCampfireAudio.java` проигрывает синхронизированный id записи на клиенте.
- Встроенные записи и их объявления — `src/main/resources/assets/aicompanion/sounds/guitar_builtin/` и `assets/aicompanion/sounds.json`; новая запись — файл, строка в `sounds.json` и имя в `CompanionMusicLibrary.BUILTIN` (`CompanionGuitarBuiltinTests` сверяет все три и `CREDITS.md`). Авторы и лицензии — `CREDITS.md` рядом с записями, в JAR; все записи — общественное достояние, CC0, CC BY или CC BY-SA.
- Выключатели «Играть на гитаре у костра» и «Гитара по настоянию, хоть монстры рядом» — в «Дела и быт» → «Сон, рыбалка и костёр» (первый включён по умолчанию, в старых сохранениях тоже); фразы и выбор мелодии (`saddest`, `sadder`, `happier`, `happiest`, `next`, `vanilla`) — `client/CompanionLocalCommands.java`, поле «музыка» для модели — `CompanionEntity.getActivityForAi`. Тесты — `gametest/CompanionCampfireTests.java`, снимки — `CompanionCampfireRenderProbe.java` (клиент с `-Daicompanion.campfireProbe=true` или `./gradlew runClient -PcampfireProbe`).

## Выбор проверок

Все команды ниже запускаются из корня репозитория. Нужен JDK 21; для первой
загрузки Gradle, NeoForge и остальных зависимостей нужен интернет.
Примеры для PowerShell; для Gradle-команд на Linux/macOS используйте `./gradlew` вместо `.\gradlew.bat`.
Сценарии `.ps1` рассчитаны на Windows и вызывают `gradlew.bat`. Назначение каждой точки входа и платформенные пары — в [scripts/README.md](../scripts/README.md).

| Изменение | Проверка |
| --- | --- |
| Документация и инструкции | Проверить пути, команды и `git diff --check`; игровой запуск не требуется |
| Java, ресурсы или сборка | `.\gradlew.bat build` плюс подходящая проверка поведения. Компилятор падает на `unchecked`, `rawtypes` и категории javac по умолчанию (`-Werror` в `build.gradle`); необязательные `deprecation`/`removal` не включены |
| `switch` по enum проекта, новая константа enum | `java scripts/SwitchCheck.java` (`.\scripts\switch-check.ps1` или `./scripts/switch-check.sh`): без `default`, все константы перечислены; нужен только JDK; `switch` по вызову метода или `var` без `case` с константами не виден |
| Новое действие плана, автономное занятие или перечислимая прямая команда | `./gradlew runGameTestServer -PgameTestClasses=CompanionAbilitiesTests` (на Windows — `gradlew.bat runGameTestServer -PgameTestClasses=...`): реестр умений сверяется в обе стороны с действиями `CompanionPlanCodec` и `CompanionAutonomy.Deed`; константа без фразы валит тест с её именем, а в игре только пишется в журнал |
| Игровая механика, планы, навигация | Повседневно `.\scripts\verify-fast.ps1` на Windows или `./scripts/verify-fast.sh` на Linux/macOS: все тесты без трёх длинных сценариев `endurance` в нескольких процессах, итог в `build/diagnostics/fast-summary.json`. Число процессов считается по ядрам и свободной памяти, по умолчанию не больше 4 на обеих ОС; `-Shards <1-4>` (Windows) или `--shards <1-4>` (Linux/macOS) задаёт его явно, 5–8 — только с `-Force` / `--force` и без гарантии стабильности (6 не всегда быстрее, 8 флакуют); `-DryRun` / `--dry-run` только печатает выбранное число. Миры `run/shard-N/world` удаляются перед каждым прогоном. Перед PR один раз полный `.\gradlew.bat runGameTestServer` |
| Набор построек по шаблонам деревни (новое здание, размер, имена, вид) | `.\gradlew.bat runGameTestServer -PgameTestClasses=CompanionCatalogueTests,CompanionHouseTests,CompanionBuildPlacementTests,CompanionBuildReviewTests,CompanionBuildResumeTests,CompanionBuildRoomTests,CompanionBuildPartsTests,CompanionHousePlaceTests` (перед правкой набора читайте раздел «Как добавить постройку» ниже) |
| Копание по дороге (ход `dig` в поиске, правила `CompanionDigging`, выключатель «Пробивать проход») | `.\gradlew.bat runGameTestServer -PgameTestClasses=CompanionDigWayTests,CompanionComeFromMineTests`; поиск и ходы — ещё `CompanionOwnSearchTests,CompanionSingleRouteTests,CompanionTravelTests` |
| Очередь и отмена задач | `.\scripts\verify-tasks.ps1 -Repetitions 1` |
| Сохраняемая цель | `.\scripts\verify-goals.ps1 -Repetitions 1` |
| Цель при настоящем перезапуске сервера | `.\scripts\verify-goal-restart.ps1` после создания `build/diagnostics/` |
| Сыпучие блоки, кремень, стекло, огниво | `.\scripts\verify-loose.ps1` (всегда `CompanionLooseTests`; `-Classes CompanionObtainTests,...` добавляет другие классы, `-Repetitions N` повторы) |
| Инструмент под блок (`rightToolForBlock`: чем ломается блок, какой стек берётся из сумки, что остаётся в руке, отмена посреди удара) | `./gradlew runGameTestServer -PgameTestClasses=CompanionRightToolTests,CompanionBanterToolsTests` (на Windows — `.\gradlew.bat runGameTestServer -PgameTestClasses=...`) |
| Лестница к игроку и основа шахты | `./gradlew runGameTestServer -PgameTestClasses=CompanionClimbToPlayerTests,CompanionMineFoundationTests,CompanionMineTemporaryTests` (на Windows — `.\gradlew.bat ...`) |
| Долгая цель: движок, этапы, фразы, строка для модели, доска задач | `.\scripts\verify-agenda.ps1 -Repetitions 1` (`CompanionAgendaTests`, `CompanionAgendaModelTests`, `CompanionAgendaBoardTests`, `CompanionGoalDetourTests`; по умолчанию 3 повтора; нужны загруженные зависимости: Gradle идёт с `--offline`) |
| Долгая цель при настоящем перезапуске сервера | `.\scripts\verify-agenda-restart.ps1`: этапы prepare, resume, verify; каталог `build/diagnostics/` скрипт создаёт сам |
| Алмазная шахта и цель `find_diamonds` | `.\scripts\verify-diamond-mine.ps1` (всегда `CompanionDiamondMineTests`; `-Classes CompanionCaveTests,...` добавляет классы, `-Repetitions N` повторы, останавливается на первом красном; временно переписывает эти файлы, запускать последовательно; журналы `build/diagnostics/diamond-targeted-N.txt` в UTF-16) |
| Шахта при настоящем перезапуске сервера | `.\scripts\verify-mine-restart.ps1`: этапы prepare (шаг прерван под землёй), resume (та же шахта, алмаз, без дублей), verify |
| Шахта в обычном мире: вход, пустота, лава, вода, мобы, отступление, перезапуск | `.\scripts\verify-mine-world.ps1`: серия по трём сидам `-Seeds` (по умолчанию `20261031,314159,7`), 13 сценариев на сид и зачёт 36/36 (12 на сид, `deepdark` исключён; `SKIPPED` другого сценария — красный); `-Scenarios a,b` и `-Seed` — диагностический одиночный прогон без GREEN серии. `.\scripts\verify-mine-world-retries.ps1 -BranchCommit <sha> -BaseCommit <sha> -Seeds ... -Scenarios ... -Repetitions 8` повторяет упавшие пары на ветке и базе, пишет JSON и таблицу для PR. Мир меняется от запуска к запуску, один зелёный или красный прогон ничего не доказывает; сервер, не завершившийся через 60 с после записи итога, снимается, строка получает `[server hung on stop, killed]`, а такой `restart/prepare` считается ERROR |
| Партия плавки при настоящем перезапуске сервера | `.\scripts\verify-furnace-restart.ps1` после создания `build/diagnostics/` |
| Самостоятельные реплики, свои темы Олега и соответствующая обработка команд | `.\scripts\verify-banter-tools.ps1 -Repetitions 1` |
| Тихая работа, речь и восстановление поручений | `.\scripts\verify-quiet-work.ps1` |
| Критические проверки длительной работы | `.\scripts\verify-endurance.ps1 -CriticalOnly -Repetitions 1` |
| Длительные сценарии леса, пещеры или перезагрузки | `.\scripts\verify-endurance.ps1 -Arena Forest -Repetitions 1`; варианты арены: `Cave`, `Reload` |
| Полный набор с итоговым JSON | `.\scripts\verify-scenarios.ps1 -Repetitions 1` |
| Память о доме, сундуках и печах на настоящем рельефе | `.\scripts\verify-home-terrain.ps1` (по умолчанию сиды `1, 20261102, 987654321`, `-Seeds` задаёт свои; `-TimeoutMinutes`, по умолчанию 15, закрывает зависший клиент этой рабочей копии): настоящий клиент в одноразовых обычных мирах, без ключей; отчёты `build/diagnostics/home-terrain-<сид>.txt`, снимки `build/home-terrain-client/screenshots`; успех — `Home terrain verified` |
| Экран задач (в том числе строка долгой цели и её кнопки) | `.\scripts\verify-task-ui.ps1` и просмотр созданных снимков |
| Память, отношения и события | `.\scripts\verify-memory.ps1 -Expected <число тестов>`: сначала `scripts/memory-budget.ps1` (потолок 800 строк на `entity/*.java`; выше потолка разрешены только пять файлов из бюджета — `CompanionEntity` 1495, `CompanionWork` 1157, `CompanionObsidian` 1017, `CompanionPortalBuild` 825 и `CompanionFarming` 811, рост красный, уменьшение просит опустить число, новый файл выше потолка красный) и `build`, затем фокусный прогон `CompanionMemoryTests`, `CompanionBondTests`, `CompanionHappeningsTests`, `CompanionSoulTests`, ровно столько тестов, сколько в `-Expected`; `-Full <N>` добавляет полный `runGameTestServer` (ровно N, один повтор, если упал только известный нестабильный тест); `-Banter` добавляет `verify-banter-tools.ps1 -Repetitions 3`; `-Tag` (по умолчанию `memory`) задаёт префикс отчётов в `build/diagnostics/` |
| Прочие экраны, рендер, клавиши | `.\gradlew.bat runClient`, ручная проверка изменённого сценария |
| ElevenLabs без сети | `.\gradlew.bat runGameTestServer "-PgameTestMethods=elevenLabsTranscribesRussianPcm,elevenLabsVoiceUsesSelectedIdAndPositionalAudioFormat"` |
| Живой диалог, STT/TTS | Ручная проверка с собственными ключами только по отдельному разрешению на платные запросы; локальные GameTest не доказывают работу провайдера |
| Прямой OpenAI Responses в клиенте | `.\scripts\verify-openai-responses-live.ps1 -AllowPaidRequests`: отдельное окно Minecraft и новый одноразовый мир в `build/responses-client`; по 3 платных запроса к Luna и Terra: диалог, текстовая история, нативный план `come` с завершением очереди и проверкой реального подхода. Ключ читается из локального конфига (`-ConfigPath`), временный конфиг и его резервные копии удаляются после выхода; без флага — `SKIP`, не проверка. Успех — `RESPONSES_CLIENT_PROBE_PASSED: 2 models, 6 requests`. Полные журналы остаются частными. |
| Живое сжатие памяти через OpenRouter | `.\scripts\verify-memory-live.ps1 -AllowPaidRequests`: платный запрос к OpenRouter; ключ и модель читаются из `-ConfigPath` (по умолчанию `run\config\aicompanion-client.toml`); без флага или без ключа печатает `SKIP` и выходит с кодом 0, это не проверка; успех — `All 3 required tests passed` |

Для проверки перезапуска заранее выполните `New-Item -ItemType Directory -Force build/diagnostics | Out-Null`:
сам скрипт создаёт отдельный тестовый мир, но не создаёт каталог журналов.
Остальные сценарии могут запускать долгие серии: явно задавайте число повторов,
когда у скрипта есть параметр `Repetitions`. Одна успешная серия не доказывает
стабильность многочасовой игры.

Для механик, зависящих от мира (копание, навигация, экспедиции), GameTest на построенных
аренах — нижний уровень: в аренах нужны лава, гравий, вода и мобы с ИИ. Вердикт выносит
зонд в настоящем созданном мире на нескольких сидах и в нескольких прогонах подряд; один
прогон такого зонда не вердикт. Плоская арена из воздуха, камня и руды не доказывает
работу в настоящем мире. Порядок работы (небольших правок он не касается):

- До кода: таблица ситуаций клетки (можно копать, можно стоять, можно ставить, жидкость,
  падает, закрыта) и один общий тип причины остановки. Арены — срезы настоящего мира:
  с лавой, гравием, водой и мобами с включённым ИИ. Тест в коммите исправления доказывает
  одну клетку, а не то, что арены покрывают мир.
- Вердикт «работает» выносит зонд в настоящем созданном мире: не меньше трёх сидов и
  трёх прогонов; ключи провайдеров для него не нужны. Критерий «готово» записан в плане
  до первой строки кода в терминах мира («не меньше N из M за три прогона»). Условие,
  которое при случайных мобах выполняется не в каждом прогоне, задаётся долей, а не нулём.
- Измерители чинятся до правок поведения: читаемая кодировка журнала (`U+FFFD` в журнале
  GameTest — дефект кодировки, см. ниже), честный счёт упавшего шарда,
  остановка зависшего сервера по таймауту там, где он виснет. Разный итог на одном коде —
  вопрос к измерителю, пока не показано иное.
- План называет бюджет прогонов и исполнителей числом. Три приёмки подряд в пределах
  разброса — остановка: отчёт числами и вопрос владельцу, а не новая серия. Новое условие
  после плейтеста — отдельный PR или строка «вне объёма» в отчёте, в этот PR — только
  по решению владельца.
- Файл, в который ложится большинство исправлений, правит один помощник; параллельно —
  только по разным файлам в отдельных worktree, без ребейзов посреди работы.

`build` компилирует и упаковывает мод, **GameTest он не запускает**.
Тесты находятся в `src/main/java`, а не в обычном `src/test/java`; не объявляйте
проверку игровой механики успешной по пустой стандартной задаче `test`.
Тестовые классы и структуры исключаются из итогового JAR в `build.gradle`.

Полный `runGameTestServer` включает endurance/marathon-сценарии; названия тестов
с «часами» не равны измеренной длительности запуска. Для механических GameTest
ключи OpenRouter/Inworld не нужны. Сценарии с `--offline` сначала требуют
успешной загрузки зависимостей; при отсутствии кеша начните с обычного `build`.

Выборочные скрипты передают выбор свойствами Gradle (`gameTestClasses`,
`gameTestMethods`, `gameTestSkipMethods`, `gameTestDirectory`, `gameTestRepeat`), его применяет
`gametest/CompanionTestSelection`; исходники они не меняют. Исключение —
`verify-memory-live.ps1`: он создаёт временные структуры в `src/main/resources`
и удаляет их в `finally`; после принудительного прерывания проверьте `git status`.
Сервер GameTest не ждёт тиков, поэтому повышение тикрейта прогон не ускоряет:
время определяет загрузка CPU.
Свет считается отдельным потоком, а тики идут без пауз, поэтому `gametest/CompanionTestLight`
в конце каждого тика ждёт этот поток: иначе камень, только что поставленный фикстурой, сотни
тиков «видит небо» (`canSeeSky`, `dark()`), и исход теста зависит от загрузки пакета.
Сервер, который две минуты не сделал ни одного тика, останавливает `gametest/CompanionTestWatchdog`:
в журнале строка `GAMETEST_HUNG` и стеки всех потоков, дважды с разницей в 5 секунд; под отладчиком он выключен.

Символ U+FFFD («�») в журнале GameTest — дефект кодировки, не данных: дочерняя JVM
получает `-Dstdout.encoding=UTF-8` из `configureEach` в `build.gradle`, а скрипты
`scripts/*.ps1` выставляют `[Console]::OutputEncoding` в UTF-8 перед `*>`. Каждый прогон
печатает строку `ENCODING_SENTINEL Олег` (`gametest/CompanionTestSelection`); если она
искажена, сначала чините кодировку, потом читайте причины. При провале `GameTestRun.ps1`
печатает имена упавших тестов и строку `N required tests failed`; `passed` в сводках —
«завершено минус упало», гейт решает строка `All N required tests passed` и код выхода.

Отчёты обычно находятся в `build/diagnostics/`; UI-сценарий складывает снимки
в `build/tasks-client/screenshots/`.

При исправлении сначала получите воспроизводимый сбой или явное наблюдение.
Добавьте небольшую регрессию в подходящий существующий набор, если поведение
можно надёжно проверить. Проверяйте состояние мира и инвентаря, а не только текст
«успешно». Утверждения о сохранении после перезапуска проверяйте отдельным
процессом; одна сериализация в памяти этого не доказывает.

## Виды тестов и бюджет

CI следит, чтобы набор игровых тестов не усох: число обязательных тестов в сводке
шардов сравнивается с нижним порогом из `gradle.properties` (`gameTestPoolMin`).
Сейчас порог равен текущему числу на `main` — 3273; его можно только повышать,
когда тестов становится больше.

Дополнительно проверяются доля файлов с `@GameTest` (`gameTestClassShareMin`)
и новый `@GameTest` в ПР, который меняет боевой код; если менялись только
документация, скрипты или тесты, эта проверка печатает `SKIP`, а не `PASS`.
Эти две проверки — предупреждения (`::warning::`), они не валят сборку и не
скрывают её результат: блокирует только нижний порог пула выше (#385, #396).
Новый тест сравнивается от общей базы ПР и головы; переименование параметра,
перенос или переименование файла и правка одной аннотации новым тестом не
считаются. Порог покрытия модульных тестов (`unitCoverageMin=0`) заведён заранее
и начнёт проверяться вместе с JaCoCo.

Проверки выполняет `scripts/test-budget.sh`; его собственные тесты —
`scripts/test-budget-tests.sh`.

| Вид | Где | Запуск | Порог |
| --- | --- | --- | --- |
| Модульные (unit) | `src/test/java` — сейчас каталога нет | JUnit 5 с `@Tag("unit")`, когда появятся; `./gradlew test` | `unitCoverageMin=0`; JaCoCo отложен |
| Интеграционные игровые | `src/main/java/dev/aicompanion/gametest` и `*Tests.java` в других пакетах (`entity`, `client`) | `@GameTest`; `./gradlew runGameTestServer` или `runGameTestShardN` | `gameTestPoolMin=3273`, `gameTestClassShareMin=40` |
| Ручная проверка ОС | `src/test/macos` | вручную, вне гейта | — |

## Локальная разработка: компиляция и загрузка мода «на лету»

Клиент разработчика (`runClient`) можно запустить с отладчиком и собирать изменённые классы
прямо в работающую игру: правка тела метода становится видна в живом мире, мир и вещи
сохраняются, перезапуск не нужен.

1. Запуск сразу в нужном мире и с портом отладчика (флаг `quickPlay` необязателен):

   ```sh
   ./gradlew runClient -PquickPlay=<папка мира> --debug-jvm
   ```

   Игра ждёт подключения отладчика; адрес печатается в выводе
   (`Listening for transport dt_socket at address: 5005`).
2. Подключение и запуск игры:

   ```sh
   java scripts/HotSwap.java 5005 resume
   ```
3. Правка, компиляция одного класса и загрузка его «на лету» в работающую игру:

   ```sh
   java scripts/HotSwap.java 5005 build/classes/java/main/dev/aicompanion/entity/CompanionEntity.class
   ```

Ограничения:

- На лету загружаются только тела методов. Новый метод, поле или класс — нужен перезапуск.
- Загрузить на лету можно только уже загруженные классы игры: сразу после запуска нужный класс
  мода ещё не загружен, поэтому без шага 2 (подключения) грузить нечего.
- Класс надо компилировать тем же или более старым JDK, чем у игры (21): класс от более новой
  версии виртуальная машина отвергает (`version numbers of class are not supported`).
- Порт 5005 должен быть свободен; при занятом порте клиент не стартует.
- Пока клиент запущен, он занимает каталог `run/` и процессор. Сначала прогоняйте проверки,
  потом играйте. `./gradlew compileJava` рядом с запущенным клиентом работает (пара секунд), но
  пересобирает все классы; если нужен один класс без полной сборки:
  `javac --release 21 -cp build/classes/java/main -d build/classes/java/main <файл>.java`.
- Изменённый код живёт до перезапуска игры; после перезапуска снова работает то, что
  собрано `build`.

## Передача задачи между помощниками

Одна задача — одно изменение с понятным результатом и проверкой. При переходе
между Codex и Claude передайте цель, затронутые файлы, важное принятое решение,
выполненные команды с результатом и оставшуюся работу. Для небольшой задачи
достаточно сообщения; для длинной можно использовать описание PR или issue.
Не создавайте постоянные журналы на каждый диалог.

Для одновременной работы используйте отдельные ветки и worktree. Ветки без
отдельных рабочих каталогов не изолируют изменения. Не запускайте выборочные
скрипты в одном каталоге из двух помощников одновременно.

Один и тот же файл в каждый момент правит один помощник; параллельная работа — только по
разным файлам. Помощник, у которого кончился контекст, передаёт вывод проверок и остаток
работы, а не «готово».

После объединения изменений повторите затронутые проверки.

В PR сообщайте проблему и результат для игрока, затем доказательства проверки
и оставшиеся ограничения. Другой помощник полезен для отдельного review:
проверить выполнение условий, отмену, сохранение и побочные эффекты по diff.

Клиентские проверки анекдотов: `bash scripts/verify-jokes-client.sh` (JDK 21,
графическая среда и заранее загруженные зависимости Gradle). Скрипт запускает
отдельный клиент в `build/jokes-client` с новым плоским миром и пустыми ключами.
Непустой ключ или адрес модели приводит к отказу до изменения настроек.
Проверяются настоящий клиентский обработчик, кнопки «Поведения», общий интервал
реплик и блокировка анекдота при локальном WAV-воспроизведении. Бой и работа
задаются через синхронизируемые флаги тестового Олега: это проверка клиентского
допуска, а не физического поведения мобов. Голос провайдеров и микрофон не используются.
Успех требует маркера `JOKE_CLIENT_PROBE_PASSED`, одного кода Gradle 0 недостаточно.

## Рыбалка вместе с Олегом

«Погнали рыбачить», «айда к речке, рыбки половим» или «а теперь порыбачим» дают
Олегу поручение на три рыбы. На «может, посидим с удочками?» он уточняет, идёте ли
вы рыбачить. Прямые команды «налови пять рыб» и «порыбачь» сохраняют свои условия.
Если у Олега нет удочки, действует обычная цепочка добычи и крафта.

Олег иногда зовёт порыбачить у воды, если рядом спокойно и он свободен. После
приглашения есть минута на согласие или отказ. Подойдут «да погнали тогда» и
«дада емае». Другая реплика или переход в другой мир закрывает приглашение.
В «Дела и быт» → «Сон, рыбалка и костёр» можно выключить приглашения и настроить паузу. По умолчанию
это 20–40 минут активной игры.

В режиме самостоятельности Олег может поймать до трёх рыб рядом с игроком,
если уже носит удочку и других подходящих дел нет. Интервал этой вылазки
настраивается отдельно. Поручение игрока, бой или уход игрока прерывают вылазку.

Игровая проверка `CompanionFishingTests` проверяет разговорные команды,
срок действия согласия и отмену самостоятельной ловли. Команда
`./gradlew runClient -PfishingTogetherProbe` запускает отдельный клиент в
`build/fishing-together-client` с новым плоским миром. Используются пустые
настройки провайдеров. Прогон ускоряет только таймер приглашения, затем проверяет
ответ через экран чата, появление поплавка на клиенте и его удаление по «стоп».
Успех отмечается строкой `FISHING_TOGETHER_CLIENT_PASS`.
