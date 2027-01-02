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

В меню BK77G Олег остаётся слева, параметры открываются справа. Закатный фон, тёмные панели и шрифт текущего интерфейса Minecraft общие для разделов. На всех страницах настроек общая шапка со светлым названием «Олег AI-Companion» и ссылкой «by JeensLab» справа. Над правой колонкой виден путь через « / » от входа в настройки до текущей страницы. Каждая часть пути набрана обычным шрифтом и открывает соответствующую страницу. В узком окне путь переносится на две строки. Длинные подписи сокращаются, остаются кликабельными и показывают полный путь в подсказке. На карточках разделов и групп видны названия, пояснения доступны при наведении или фокусе с клавиатуры. Нажатие на подпись открывает стандартное окно подтверждения перехода в репозиторий AI-Companion на GitHub. При переходе в раздел или редактор размер и положение Олега сохраняются. Для названия используется шрифт Minecraft с более широким пиксельным глифом строчной `m`. В редакторе характера многострочное поле занимает свободное место между подсказкой и кнопками сохранения.

Новые страницы используют `CompanionMenuPage` и геометрию `CompanionSettingsLayout`. В пакете `client/settings` палитра элементов лежит в `CompanionMenuStyle`, отрисовка карточек и значений — в `CompanionMenuButton`. Длинные списки прокручиваются внутри правой панели колёсиком, ползунком или клавишами Page Up и Page Down. На главной странице слева расположен «Быстрый старт» с подключением модели, клавишей чата и переходом в «Голос и микрофон», справа — «Все настройки» с четырьмя разделами. На вложенных страницах кнопка «Назад» стоит под рамкой у левого края правой панели. Внизу «Всех настроек» кнопки «Экспорт» и «Импорт» переносят настройки мода и его привязки клавиш через JSON. Ключи API и данные мира остаются локальными. Обычная новая настройка добавляется в `CompanionSettingsCatalog`. Для выключателя на специальной странице используйте `configToggle`.

У переключателя слева название, справа текст состояния. «Вкл.» светло-зелёный, «Выкл.» мягко-красный. Недоступная строка приглушена целиком. При наведении мышью или фокусе с клавиатуры выделяется рамка, а цвет состояния сохраняется.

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
| Регистрация, события, владелец компаньона | `AICompanionMod.java`, `entity/CompanionEvents.java`; пропал из сохранения — `entity/CompanionLost.java`, `entity/CompanionChunks.java`, `entity/CompanionLastChunks.java`; тесты `entity/CompanionLostTests.java`; мир открыт под другим аккаунтом — `entity/CompanionOtherAccount.java`, тесты `entity/CompanionOtherAccountTests.java` |
| Чат и прямые команды | `client/CompanionChatScreen.java`, `CompanionLocalCommands.java`, `CompanionWorkCommands.java`, `CompanionGoalCommands.java` |
| Обращение в обычном чате (KRPEW, #105) | `CompanionChatAddress.java` (имя целым словом и его словоформы), `client/CompanionChatListener.java` (только сообщения самого игрока), вход — `client/CompanionChatScreen.fromNormalChat`; выключатель «Слушать обычный чат» — «Общение» → «Имя, характер и память», `OpenRouterConfig.LISTEN_NORMAL_CHAT`, `client/settings/CompanionSettingsCatalog.java`; тесты `gametest/CompanionChatAddressTests.java` |
| Мат и оскорбления в речи | `client/CompanionDecency.java` (оскорбления вырезаются всегда), `client/CompanionSwearing.java` (замена мата, когда он выключен), `CompanionPersonality.spoken`; выключатель «Мат в речи» — «Общение» → «Имя, характер и память», `OpenRouterConfig.SWEARING`; тесты `gametest/CompanionDecencyTests.java`, `gametest/CompanionSwearingTests.java` |
| Запрос модели, промпт, таймауты | `client/OpenRouterClient.java`, `OpenRouterRetry.java`, снимок мира — `GameContext.java` и `SnapshotLines.java`; прямой OpenAI Responses — `client/OpenAiResponses.java`, контракты — `gametest/CompanionResponsesTests.java`; настройки модели (размышление, температура, top_p) — `client/CompanionModelScreen.java` и `client/CompanionModelLayout.java`, вход — «Общение» → «Модель и подключение» → «Параметры ответа», проверка — `gametest/CompanionNumberInputTests.java`, `CompanionModelLayoutTests.java`, `CompanionSettingsLayoutTests.java` |
| Допустимые действия и параметры | `client/CompanionPlanCodec.java`, `CompanionPlanRequirements.java`, `PlannedAction.java` |
| Сломать стоящий блок («сломай печку [и отдай мне]», действие `break_block`) | `entity/CompanionBreakBlock.java` (поиск ближайшего к игроку, отказы, удары, подбор), `CompanionHandOver.java` (передача «пачкой»), `client/CompanionWorkCommands.breakBlock`, `CompanionPlanCodec.java`; тесты `gametest/CompanionBreakBlockTests.java` |
| Очередь, приоритеты, отмена, восстановление плана | `client/CompanionTaskQueue.java`, `CompanionActionExecutor.java`, `CompanionPlanRunner.java`, `CompanionServerPlanPort.java`; какие просьбы ещё ждут ответа модели после новых приказов — `client/CompanionPlanGenerations.java` |
| Поведение, добыча, крафт, хранение | `entity/CompanionEntity.java`, `CompanionWork.java` и классы конкретной механики в `entity/` |
| Компоненты после разделения больших классов | `entity/CompanionGathering.java`, `CompanionGatherGoals.java`, `CompanionStoneMining.java`, `CompanionOreMining.java`, `CompanionWorkCrafting.java`, `CompanionHunting.java` |
| Песок, красный песок, гравий и кремень (`gather_loose`; стекло и огниво выходят из них через `obtain_item`) | `entity/CompanionGround.java` (каталог сыпучих блоков и их правила), `CompanionDigGoal.java` (копание лопатой), `CompanionFlint.java` (кремень: поставить гравий из сумки и выкопать), `CompanionObtain.java`; тесты `gametest/CompanionLooseTests.java`, `CompanionFlintProtocolTests.java`, `CompanionObtainTests.java` |
| Отдать вещь без модели («дай мне кирку», «брось дерево», «кинь 4 бревна»): что он несёт, по названию или по виду (инструмент и броня, дерево, камень, доски, глина, уголь, еда, «любой предмет» из мусора), число из слова, честное «У меня нет …»; просьба посреди дела ждёт его конца, отложенная копка не отменяется | `client/CompanionGiveOrder.java` (фраза и число), `entity/CompanionGiftKind.java` (виды и отказ), `entity/CompanionHandOver.java` (выбор и бросок); тесты `gametest/CompanionGiveOrderTests.java` |
| Подбор лежащих рядом вещей («подбери курицу»: взять то, что уже лежит, в том числе в воде и на другой высоте; «подбери всё»/«подбери» — все дропы в радиусе; «ещё» повторяет последний подбор и добирает остаток; ничего подходящего — честный ответ о том, что лежит вокруг, и запасная работа, которая продолжает план; отклонённый моделью план для «подбери» откатывается в локальный подбор; снимок для модели перечисляет лежащие рядом дропы) | `entity/CompanionPickUp.java` (значения и осмотр земли), `CompanionEntity.pickUpNearby()`, работа `pick_up_nearby` — `entity/CompanionWork.java`, `entity/CompanionEvents.java`; фраза — `client/CompanionPickUpCommands.java`, `client/CompanionLocalCommands.java`, действие `pick_up` — `client/CompanionPlanCodec.java`; выключатель «Подбирать лежащее рядом» и радиус — `OpenRouterConfig.PICK_UP_NEARBY`, `PICK_UP_RADIUS`, `client/settings/CompanionSettingsCatalog.java`, `client/CompanionPreferences.java`; тесты `gametest/CompanionPickUpTests.java`; воткнувшиеся стрелы (по просьбе и свои промахи сам) — `entity/CompanionStuckArrows.java`, тесты `gametest/CompanionStuckArrowTests.java` |
| Срочный приказ («иди сюда», «стой», «защищай») посреди добычи: остаток откладывается и докапывается, когда он свободен; поручения, которые стояли в очереди, ждут «продолжай» | `entity/CompanionParkedOrder.java` (остаток, сохранение, возобновление; вход — `CompanionEntity.parkWork()` из `CompanionEvents.java`), флаг срочной отмены — `client/CompanionLocalCommands.java`, `CompanionActionExecutor.java`, `CompanionParkLink.java`, `CompanionTaskQueue.java`, `CompanionServerPlanPort.java`; выключатель «Срочный приказ откладывает работу» — `OpenRouterConfig.URGENT_ORDER`, `client/settings/CompanionSettingsCatalog.java`, `client/CompanionPreferences.java`; тесты `gametest/CompanionUrgentOrderTests.java` |
| Выбросить на землю («выброси порох», «выкинь лишнее»; вопрос перед нужным, ценным и твоим) | `client/CompanionThrowOrder.java` (фраза), `entity/CompanionThrowOut.java` (что и как, действие `drop_items`), `client/CompanionDangerAnswer.java` («да» на вопрос), правило лишнего — `entity/CompanionFreeCell.java`; тесты `gametest/CompanionThrowOutTests.java` |
| Предметы, экипировка, сундуки и печи | `entity/CompanionBag.java`, `CompanionEquipment.java`, `CompanionChests.java`, `CompanionContainers.java` (какие блоки служат хранилищем и что названный контейнер принимает и отдаёт), `CompanionFurnaces.java`, `CompanionHandOver.java`; «всё» одного предмета (крафт из сумки, выдача, взятие) — `CompanionWholeStock.java` и `client/CompanionWholeStockOrder.java`, `client/CompanionThingAmounts.java` (к какому предмету относятся «всё» и числа), `client/CompanionWholeStockQuestion.java` (вопрос «Сколько именно?» и ответ), тесты `CompanionWholeStockTests`, `CompanionWholeStockWordTests` |
| «Перенеси всё из этого сундука на дачу» | `client/CompanionMoveCommands.java` (фразы), `entity/CompanionMoving.java` (ходки и запись взятого); тесты `gametest/CompanionMoveThingsTests.java` |
| Дом и память о сундуках и печах: что считается домом (`set_home`, постройки игрока, готовый дом Олега), походы к запомненному и новый блок дома | `entity/CompanionPlaces.java` (дом, запомненные места), `CompanionPlayerBuilds.java` (постройки игрока в сохранении `aicompanion_player_builds`), `CompanionHomeTrip.java` (поход и установка дома); тесты `gametest/CompanionHomeTests.java` |
| Постройки по шаблонам деревни («построй кузницу», «построй пустынный дом»; дом 5×5 — `CompanionHouse` без шаблона): набор, выбор по виду и местности, чертёж, стройка, призрак, материалы | `entity/CompanionVillageBuildings.java` (закрытый набор: имя, вид, шаблон, размер; `resolve` выбирает здание по имени или виду, `refusal` называет похожие, `modelText` — текст для модели), `CompanionTemplates.java` (клетки шаблона), `CompanionHouse.java` (стройка), `CompanionBuildPlacement.java` (подтверждение места), `CompanionHouseOrders.java` (начало заказа и «дострой»: что продолжается, чем кончается круг добычи), `CompanionHouseRoom.java` (клетки, где кто-то стоит: над ними не строят, ждут не дольше пяти минут), `CompanionBuildOrder.java` (какой блок следующий: слой за слоем, слой без доступных блоков не держит верхние, двери последними; что осталось и почему), `CompanionSight.java` (виден ли блок из точки: клетка, середина, середины граней, повёрнутых к глазу), `CompanionPlankHouse.java` (дом 5×5), `CompanionHouseMaterials.java`, `CompanionScaffold.java`, `CompanionHouseSite.java`, `CompanionSiteClearing.java` (расчистка площадки); прямая команда — `client/CompanionWorkCommands.java`, имя от модели — `CompanionPlanCodec.java`, подсказка — `OpenRouterClient.java`; призрак и клавиши — `client/CompanionBuildGhost.java`, `CompanionGhostPlacement.java` (только клиент); тесты `gametest/CompanionCatalogueTests.java`, `CompanionHouseTests.java`, `CompanionBuildPlacementTests.java`, `CompanionBuildReviewTests.java`, `CompanionBuildResumeTests.java`, `CompanionBuildRoomTests.java`, `CompanionBuildReachTests.java`, `entity/CompanionBuildPartsTests.java`, `CompanionHousePlaceTests.java` |
| Метки на карте («Запомни это место», 3GFBJ): названные места игрока, поход к метке обычным путём, «иди домой» — к метке «дом» или к знакомому дому (названному игроком, его постройке, своему достроенному), честный ответ про другое измерение, переименование, удаление, координаты и выключатель | `entity/CompanionMarkers.java` (сохранение `aicompanion_markers`, предел 20, вытеснение старой), `CompanionMarkerNames.java` (название и русские словоформы), `CompanionMarkerBoard.java` (список и правки для экрана), `entity/CompanionWork.java` (работа `go_to_place`), фразы — `client/CompanionPlaceSpeech.java`, `client/CompanionLocalCommands.java`, `client/CompanionChatScreen.java`, действия `remember_place`/`go_to_place` — `client/CompanionPlanCodec.java`; экран — `client/CompanionMarkersScreen.java`, выключатель — `OpenRouterConfig.MARKERS`, `client/settings/CompanionSettingsCatalog.java`; тесты `gametest/CompanionPlaceSpeechTests.java`, `CompanionPlaceActionTests.java`, `CompanionPlacePlanTests.java`, `CompanionMarkedDepositTests.java`, `CompanionMarkersTests.java`, `CompanionMarkerBoardTests.java`, `CompanionMarkerNamesTests.java`, `CompanionMarkerViewTests.java` |
| Пост у метки («охраняй дачу», «отгони мобов от дачи», 6KLVZ): обход точки, выбор целей вокруг неё, поводок, «стоп»/«продолжай», сохранение | `entity/CompanionPost.java`, `entity/CompanionGuardWatch.java` (середина охраны — пост или игрок), `client/CompanionPostSpeech.java`; выключатель общий с метками; тесты `entity/CompanionMarkGuardTests.java` |
| Раскладка по сундукам (`sort_chests`) | `entity/CompanionSorting.java` (набор, ходки, несомое для игрока), `CompanionSortGroups.java` (группы и «куда что»); тесты `gametest/CompanionSorting*Tests.java`, `CompanionStoreGroupsTests.java` |
| Загон и разведение животных | `entity/CompanionPen.java` (забор с калиткой вокруг животных), `CompanionBreeding.java` (кормление пар); тесты `gametest/CompanionPenTests.java` |
| Калитка на маршруте (BDGLW, #105): закрытая деревянная калитка открывается, он проходит и закрывает её за собой, как дверь; калитку под сигналом редстоуна не трогает; найденную открытой оставляет открытой; выключатель «Открывать и закрывать калитки» в «Путь и защита» → «Лодки и препятствия» | `entity/CompanionGateGoal.java` (открытие, проход, состояние, в котором нашёл: закрывает только ту, что открыл сам, и при удалении сущности посреди калитки), `entity/CompanionNodeEvaluator.java` (закрытая калитка без сигнала — проходимая клетка `WALKABLE_DOOR`), `OpenRouterConfig.FENCE_GATES`, `client/settings/CompanionSettingsCatalog.java`; тесты `gametest/CompanionGateTests.java` |
| Железная дверь на маршруте (тикет 35): закрытую железную дверь он открывает кнопкой, рычагом или нажимной плитой не дальше двух блоков от неё на своей стороне, которые сами питают эту дверь (касаются её или стоят на проводящем блоке вплотную к ней; проводку пылью и повторителями не распознаёт) (кнопку и рычаг только если видит их, как игрок; кнопку жмёт и проходит, пока она держит; рычаг ставит обратно, когда он прошёл середину двери и створка закроется за его спиной, а рычаг (на косяке тоже) ещё виден из проёма, или уже позади двери, если виден оттуда; иначе оставляет и пишет событие `lever_left`; на плиту встаёт; открыватель, который не открыл дверь, больше не трогает); сторона засчитывается, только если с неё при закрытой двери кнопку или рычаг видно и можно достать с прямого подхода к ним от клетки перед дверью (рычаг в нише в плоскости стены, открытой лишь с одной стороны, другой стороне не выход); с одной из сторон открыть нечем — проход односторонний, поиск его не берёт; дальний рычаг (от поршня) не трогает. Дверь тюремной камеры крепости (`PrisonHall`: двери камер генерируются без кнопок; у малых дверей других частей крепости кнопки с обеих сторон, но внешняя теряется, если часть кончается на границе чанка, — тогда проход для него односторонний), если её ничто не питает (ни подключённый к ней открывающий с любой стороны, в том числе под полом и отложенный как неработающий, ни другой источник редстоуна рядом) и она не в постройке игрока и не у его сундука (тайник под камнем тоже считается), ломает своей киркой по-настоящему — только саму дверь мира: в одной из двух клеток зала и повёрнутую, как её ставит генерация; поставленную игроком на её место помнит `entity/CompanionPlayerBuilds.java` (дроп в сумку; поставленные записываются только в таких клетках, до 256 без вытеснения, не поместилась — не ломает больше ни одной двери) или обходит — по цене обхода против ударов; любая другая железная дверь (в том числе в крепости вне тюремных камер) — дверь игрока, не ломает. Выключатель «Проходить железные двери» в «Путь и защита» → «Лодки и препятствия» | `entity/CompanionIronDoors.java` (проход: исполнение, состояние, рычаги к возврату; вердикт по двери для поиска, структура ищется один раз на дверь и только когда открывающего нет), `entity/CompanionNodeEvaluator.java` (закрытая железная дверь с вердиктом «проходима» — клетка `WALKABLE_DOOR`, дороже на цену прохода), `entity/CompanionNavigation.java` (вызов хода из `tick`), `OpenRouterConfig.IRON_DOORS`, `client/settings/CompanionSettingsCatalog.java`; тесты `gametest/CompanionIronDoorTests.java`, `gametest/CompanionIronDoorWiringTests.java`, `entity/CompanionIronDoorRecordTests.java` |
| Путь по стороне света (`walk_heading`, «веди на северо-восток») и к крепости Края по оку (`walk_heading stronghold`, «веди к крепости», «брось око») | `entity/CompanionCourse.java` (точки на линии курса, лава и широкая вода, ожидание игрока, цель пути; бросок ока, подбор упавшего, три броска до крепости), фразы — `client/CompanionHeadingCommands.java`; тесты `gametest/CompanionCourseTests.java`, `entity/CompanionEyeCourseTests.java` (в `entity/`: подставляет точку крепости, которой в плоском мире тестов нет) |
| Путь к постройке («веди к адской крепости», `walk_heading fortress`; тикет 69) | `entity/CompanionPortalClimb.java` (портал высоко над ним, пешего пути нет: цель для самоспасения `CompanionRecovery`), `entity/CompanionSites.java` (таблица построек, поиск по карте структур игры — одно место за такт, без загрузки чанков; точки пути, до которых есть целый маршрут; обход; отказы), шаг пути — `CompanionCourse.tick`, фразы — `client/CompanionHeadingCommands.java`, выключатель «Находит постройки»; шаг с края в лаву или в смертельный обрыв держит `CompanionLava.heldAtEdge`; тесты `entity/CompanionFortressTests.java` |
| Постройки и биомы верхнего мира («пойдём в деревню», «где ближайший особняк?», «в другую»; `walk_heading to_…`, тикет 105) | `entity/CompanionSites.java` (таблица, ход рядом с игроком, «где»), `entity/CompanionMapSearch.java` (поиск по карте порциями за тик, радиус, клад, монумент), биомы («пойдём в пустыню», `to_biome_…`) — `entity/CompanionBiomeSearch.java` (источник биомов сеткой порциями, «в другую», берег океана) и `client/CompanionBiomeWords.java`, тесты `entity/CompanionBiomeWalkTests.java`; фразы — `client/CompanionBuildingCommands.java`, новый поход на место прежнего — `CompanionHeadingCommands.leavesTheRound`, выключатель «Водить к постройкам» — `OpenRouterConfig.LEAD_TO_BUILDINGS`; тесты `entity/CompanionBuildingWalkTests.java` |
| Самостоятельная переправа (`row_boat`, «переплыви на лодке к той горе» по прицелу, «левее» и «правее» на 15°, «сильно налево» и «сильно направо» на 40°, «плыви вдоль берега» и «оплыви этот остров» с отступом около четырёх блоков, «провези меня на лодке» с игроком на втором месте) | `entity/CompanionBoatCrossing.java` (поручение и лодка), `CompanionBoatRoute.java` (переправа), `CompanionCoastRoute.java` (путь вдоль берега и вокруг острова), `gametest/CompanionBoatCrossingTests.java` |
| Уступить место: игрок ставит блок туда, где стоит свободный Олег, — шаг на соседнюю клетку по безопасному полу; в тоннеле 1×2 он и хозяин не толкаются; выключатель «Уступает место» (только на шаг) в «Путь и защита» → «Лодки и препятствия» | `entity/CompanionMakeRoom.java` (`RightClickBlock`, цель-шаг, `squeezed` для `doPush`/`push`), `CompanionFootwork.harmless`, `OpenRouterConfig.MAKE_ROOM`; тесты `gametest/CompanionMakeRoomTests.java`, ожидание в комнате — `CompanionRoomEntryTests.java` |
| Грядки, посадка и урожай | `entity/CompanionFarming.java` (поле у воды, мотыга, семена, посадка, сбор), `CompanionCrops.java` (культуры, стебли тыквы и арбуза); костная мука на грядки и саженец (`use_bone_meal`) и дозревание в цепочке «добудь» — там же; тесты `gametest/CompanionFarmTests.java`, `CompanionFarmObtainTests.java`, `CompanionStemTests.java` (тыква и арбуз) |
| «Посади всю пшеницу», «посади все семена», «посади всё» (`farm_crops` с `count` 0): все семена из сумки, вид за видом, пока хватает земли у воды | `entity/CompanionSowing.java` (сколько сажать: число или всё, отчёт о поле); тесты `gametest/CompanionSowAllTests.java` |
| Сохранение, бой, питание и плавание | `entity/CompanionEntityNbt.java`, `CompanionCombat.java`, `CompanionEating.java`, `CompanionSwimming.java` |
| Еда по просьбе («поешь», «перекуси», действие `eat_food`): ранен хоть немного — ест сразу, цел — «Я не голоден», без безопасной еды — «Есть нечего»; еда — с наименьшим перебором над недостающим здоровьем (так же выбирает автоеда) | `entity/CompanionEating.java` (`order`, `mealOutcome`, выбор еды), `client/CompanionEatCommands.java` (только голая просьба — локально, составная — у модели), `CompanionLocalCommands.java`, `CompanionPlanCodec.java`, `CompanionServerPlanPort.waitForMeal` (ответ после еды, с фактами), `entity/CompanionEvents.java`; тесты `gametest/CompanionEatOrderTests.java` |
| Зелья («выпей зелье лечения / огнестойкости / силы», действие `drink_potion`; сам — лечение при 8 здоровья и враге рядом, огнестойкость в огне без воды; на вылазке в шахту сам не пьёт; тумблер «Пить зелья»): пьёт 32 такта с шагом игрока, без ударов, лука и щита; рефлекс бегства убирает склянку | `entity/CompanionDrinking.java`, `CompanionEating.java`, `client/CompanionDrinkCommands.java`; тесты `gametest/CompanionDrinkTests.java`, `CompanionDrinkFightTests.java`, `entity/CompanionDrinkSwingTests.java` |
| Помощь рубить («Помогу!»): игрок сломал три бревна дерева, свободный Олег валит соседнее и отдаёт ровно нарубленное; выключатель «Помогает рубить» | `entity/CompanionChopHelp.java` (дерево игрока по `BreakEvent`, шаги `HELP_CHOP` и `HELP_GIVE` из `CompanionAutonomy.java`), обход дерева игрока — `CompanionGatherGoals.java`; тесты `gametest/CompanionChopHelpTests.java` |
| Лук в бою: натяжение, стрелы из сумки, линия огня | `entity/CompanionArchery.java`; тесты `gametest/CompanionBowTests.java` |
| Рыбалка («порыбачь», «налови 5 рыб», `fish`; «добудь треску» без рыбы рядом): берег ближайшей воды, заброс, поклёвка, улов по таблице рыбалки игры, износ удочки | `entity/CompanionFishing.java` (шаг, вызывается из `CompanionChores`), `entity/CompanionBobber.java` (ванильный `FishingHook` живёт только на леске игрока), `client/CompanionBobberRenderer.java`, фразы — `client/CompanionWorkCommands.java`; приглашения — `CompanionFishingInvitation.java`, `client/CompanionAmbientClient.java`; самостоятельные вылазки — `entity/CompanionAutonomy.java`; тесты `gametest/CompanionFishingTests.java` |
| Бой с драконом: кристаллы на колоннах, стрелы по летящему дракону, полёт стрелы, меч по севшему на портал (бьёт сбоку, как игрок, ту часть дракона, что достаёт, чаще шею или тело: 2,5 железным мечом вместо 6 в голову; вне клетки пасти, крыльев и облаков дыхания); «убей дракона» и «сбей кристаллы» в самом бою, строка о бое для модели | `entity/CompanionEndCrystals.java`, `entity/CompanionDragonArrows.java`, `entity/CompanionDragonBlade.java`, `entity/CompanionDragonRam.java`, `entity/CompanionArrowFlight.java`; тесты `gametest/CompanionEndCrystalTests.java`, `gametest/CompanionDragonArrowTests.java`, `gametest/CompanionDragonBladeTests.java` |
| Долговременная цель и подтверждение выдачи | `entity/CompanionGoals.java`, `CompanionActionResult.java` |
| Долгая цель (броня, Незер, дракон): каталог, этапы, состояние, экран | `entity/CompanionAgenda.java` (движок, раз в секунду), `CompanionPlaybooks.java` (каталог), `CompanionMilestones.java` и `CompanionFacts.java` (этапы по фактам), `CompanionAgendaTogether.java` (этапы вместе с игроком: Незер, крепости, Край, очи; тесты `gametest/CompanionDragonGoalTests.java`), `CompanionAgendaDetour.java` (этап, который не вышел без игрока, откладывается; тесты `entity/CompanionGoalDetourTests.java`), `CompanionAgendaData.java` (сохранение `aicompanion_agenda`), `CompanionAgendaView.java` (экран и строка «Долгая цель» для модели); действие `pursue_goal` — `client/CompanionPlanCodec.java`; фразы «отмени цель», «отложи цель» — `client/CompanionLocalCommands.java`; экран — `client/CompanionTasksScreen.java`, `entity/CompanionTaskBoard.java`; тесты `gametest/CompanionAgendaTests.java`, `CompanionAgendaModelTests.java`, `CompanionAgendaBoardTests.java` |
| Алмазная шахта (`find_diamonds`, шаг `dig_for_diamonds`): лестница, тоннель 2×2, пещеры, отступление, свои чанки | `entity/CompanionExpedition.java` (стадии шага) и `CompanionExpedition*.java` (копание, ходьба, подъём, руда, пещера, отступление), `CompanionShaftPlan.java` (клетки лестницы и тоннеля), `CompanionMineSite.java` (запись шахты в NBT), `CompanionCaveSense.java` (оценка опасности), `CompanionSeal.java` (заделка), `CompanionChunkTicket.java` (загрузка своих чанков); этап `EXPEDITION` — `CompanionMilestones.java`; фразы — `client/CompanionWorkCommands.java`; выключатель «Шахта за алмазами» — `OpenRouterConfig.DIAMOND_MINE`, `client/settings/CompanionSettingsCatalog.java`, `client/CompanionPreferences.java`, отказ — `CompanionAgenda.accept`; тесты `gametest/CompanionDiamond*Tests.java`, `CompanionExpedition*Tests.java`, `CompanionCave*Tests.java`, `CompanionRetreatTests.java`, `CompanionMineFoundationTests.java` |
| Проводник из пещеры (`find_cave_exit`) | `entity/CompanionCaveTrail.java` хранит путь совместного спуска, `CompanionCaveExit.java` ведёт игрока, `CompanionCaveStairs.java` прорубает проходимые ступени. Сценарии развилки, обвала, воды и отмены находятся в `gametest/CompanionCaveExitTests.java`. |
| Взгляд и повадки: глаза на игрока, когда Олег говорит или его трогают; поворот головы на голос монстра и взрыв, взгляд туда, куда долго смотрит игрок, присед рядом с присевшим; выключатель «Живые повадки» | `entity/CompanionAttention.java`, правило отношения — `entity/CompanionGaze.java`, присед в модели — `client/CompanionRenderer.java`; тесты `gametest/CompanionAttentionTests.java`, `CompanionGazeTests.java` |
| Навигация и выход из сложного рельефа | `entity/CompanionTravel.java`, `CompanionMiningNavigation.java`, `CompanionRecovery.java`, `CompanionPillar.java` |
| Лестница вверх к игроку, когда пути к нему нет (отдача вещей, «иди ко мне»); основа алмазной шахты: геометрия, запись в NBT, заделка | `entity/CompanionClimbToPlayer.java` (ступени вверх), `CompanionComeBack.java` («иди ко мне»), `CompanionExpeditionStairsUp.java` и `CompanionExpeditionDig.java` (ступень и копание), `CompanionShaftPlan.java` (клетки), `CompanionMineSite.java` (запись шахты в NBT, пустая у игрока без шахты), `CompanionSeal.java` (заделка); тесты `gametest/CompanionClimbToPlayerTests.java`, `CompanionMineFoundationTests.java`, `CompanionMineTemporaryTests.java` (общая арена — `CompanionMineArena.java`) |
| Портал пешком: за игроком (Незер, Край) и по поручению `enter_portal` | `entity/CompanionPortals.java`; тесты `gametest/CompanionPortalTests.java`; открытый выход из Края и портал крепости — `gametest/CompanionEndPortalTests.java` |
| Портал Края («открой портал Края», «вставь очи», `open_end_portal`): свои очи в пустые рамки рядом, стоя снаружи кольца | `entity/CompanionEndPortal.java` (состояние — сами рамки, в NBT ничего); тесты `gametest/CompanionEndPortalTests.java` |
| Первым в портал («зайди в портал», «заходи первым»; Незер или открытый портал Края, `enter_portal`, item `nether`/`end`, если назван): вход, место ожидания на той стороне, зов, сохранение | `entity/CompanionFirstThrough.java` (доводит до портала `CompanionPortals`); тесты `gametest/CompanionFirstThroughTests.java` |
| Генератор булыжника («сделай генератор булыжника», `build_cobble_gen`): место, канал, ведро лавы и ведро воды из сумки, бортики блоками | `entity/CompanionCobbleGen.java` (шаг читается из мира каждый такт); тесты `gametest/CompanionCobbleGenTests.java` |
| Голем («сделай железного голема», «слепи снеговика», `build_golem`, item `iron`/`snow`): место до 6 блоков от игрока, блоки тела из сумки, голова последней (вырезанная тыква, светильник Джека или тыква, вырезанная ножницами на месте), нехватка — через `obtain_item` (`CompanionPlanRunner`), снеговик в жарком биоме — отказ | `entity/CompanionGolem.java` (шаг читается из мира каждый такт; остановленный голем достраивается на том же месте); тесты `gametest/CompanionGolemTests.java` |
| Окна, клавиши, внешний вид | `client/AICompanionClient.java`, `*Screen.java`, `CompanionRenderer.java`, ресурсы `src/main/resources/assets/aicompanion/` |
| Голос | `client/MicrophoneRecorder.java`, `CompanionSpeech.java`, `SpeechProvider.java`, `InworldSttClient.java`, `InworldTtsClient.java`, `ElevenLabsVoiceClient.java`, `CompanionVoiceAudio.java`; почему облачный голос молчит — `CloudVoiceHint.java`. Без ключа выбранного сервиса используются `SpeechEngine.java`, `WindowsVoice.java` (SAPI через JNA) или `MacOsVoice.java` (`say` → WAV). Проверки ElevenLabs без сети — `CompanionElevenLabsVoiceTests.java`. |
| Анекдоты (JGGKS, #105) | `CompanionJokes.java` — локальный набор, интервал и часовая история; `client/CompanionAmbientClient.tellJoke` — свободное окно разговора, без работы, боя и воспроизведения речи. Настройки — `OpenRouterConfig`, «Общение» → «Реплики и анекдоты». Проверки: `CompanionJokeTests`, `CompanionMurmurTests`, `CompanionSpeechTests`, `CompanionSoulTests`. |
| Факты о Minecraft (26DKY, #105): «расскажи факт», «а ты знал?» и редкий факт сам | `data/aicompanion/knowledge/facts.txt` (теги и текст; числа сверены с 1.21.1), `CompanionFacts.java` — выбор и история; `client/CompanionFactCommands.java` — фраза и что вокруг игрока, `client/CompanionFactClient.java` — сам; тесты `gametest/CompanionFactTests.java` |
| Облачко с репликой над головой (выключатель «Облачко с репликой») | `client/CompanionSpeechBubble.java` (раскладка один раз на реплику, видимость раз в тик, рисование), `client/CompanionBubbleTurns.java` (какая реплика и сколько, без клиентских классов); тесты `gametest/CompanionSpeechBubbleTests.java` |
| Разговор по своей инициативе, память и характер | `CompanionConversation.java` (сцены и темп), `CompanionTopics.java` (банк тем), `CompanionPersonality.java`, `client/CompanionAmbientClient.java`; память в мире и её сжатие вместе с чертами и своими темами — `client/CompanionMemoryFlow.java`, `CompanionMemoryCodec.java`, `entity/CompanionMemory.java`, `CompanionSoul.java`, `CompanionBonds.java`; тесты `gametest/CompanionSoulTests.java`, `CompanionMemoryTests.java`, `CompanionMemoryFlowTests.java`, `CompanionMemoryCodecTests.java`, `CompanionMemoryDigestTests.java`, `CompanionMemoryViewTests.java`, `PromptMemoryTests.java`, `OpenRouterClientTests.java`, `CompanionLocalCommandsTests.java` |
| Гитара и вечер у костра: сам садится у горящего костра, у которого стоит игрок; по просьбе (`campfire_song`, «сыграй», «поставь костёр и сыграй») — у горящего костра, у своего из сумки или без костра рядом с игроком; выключатель «Играть на гитаре у костра» в «Дела и быт» → «Сон, рыбалка и костёр» (по умолчанию включён, в старых сохранениях тоже) — `entity/CompanionCampfire.java` (запуск, место напротив игрока или рядом с ним, подход, посадка, окончание, выбор записи; ответ называет настоящую запись — номер и имя из файла; цель `SitGoal`), `entity/CompanionMusicLibrary.java` (общий список записей: семь встроенных из JAR (`BUILTIN`, звуки `aicompanion:guitar_builtin/…`) плюс записи из папки игрока `config/aicompanion/music` и её подпапок: чтение всех `.ogg`, длина из Ogg Vorbis, настроение — целое число в начале имени (0–999), выбор по шкале: «самую грустную» — минимум, «самую весёлую» — максимум, «погрустнее»/«повеселее» — ближайшая ниже/выше, «другую» — любая другая, и честный отказ; файл папки с именем встроенной записи пропускается), `CompanionTunes.java` (пластинки Minecraft — sound id, название, длина в тиках, весёлая или спокойная: только для просьбы «сыграй из майнкрафта» (`vanilla`), в общий список не входят), `client/CompanionMusicPack.java` (динамический ресурспак: `sounds.json` из папки и её файлы для звукового движка; встроенные записи ему не нужны — их `sounds.json` лежит в JAR; пересобирается при перезагрузке ресурсов, а на просьбу сыграть другую сверяет отпечаток папки — пути, размеры и время файлов — и перечитывает ресурсы, если папка изменилась), `client/CompanionCampfireAudio.java` (проигрывание синхронизированного id записи на клиенте), поза и гитара — `client/CompanionRenderer.java`, предмет-реквизит `AICompanionMod.GUITAR` и `assets/aicompanion/models/item/guitar.json`, встроенные записи — `src/main/resources/assets/aicompanion/sounds/guitar_builtin/` и их объявления в `assets/aicompanion/sounds.json` (новая встроенная запись — файл, строка в `sounds.json` и имя в `CompanionMusicLibrary.BUILTIN`; `CompanionGuitarBuiltinTests` сверяет все три и `CREDITS.md`); авторы и лицензии — `CREDITS.md` в той же папке, в JAR рядом с записями; фразы и выбор мелодии (`item`: saddest, sadder, happier, happiest, next, vanilla) — `client/CompanionLocalCommands.java`; поле «музыка» в состоянии для модели — `CompanionEntity.getActivityForAi`; `/sit` для игрока — `entity/CompanionSeat.java`; тесты `gametest/CompanionCampfireTests.java`, снимки — `gametest/CompanionCampfireRenderProbe.java` (клиент с `-Daicompanion.campfireProbe=true` или `./gradlew runClient -PcampfireProbe`: снимки в `screenshots` игровой папки клиента и проверка, что «повеселее» и «спокойнее» заставляют клиент включить другую запись) |
| Новогодний Олег: колпак с 20 декабря по 10 января, снежки («давай в снежки») и салют («запусти фейерверк») без модели, поздравление 1–2 января раз в год в мире; выключатель «Новогодний Олег» в «Дела и быт» → «Сон, рыбалка и костёр» (по умолчанию включён) — `entity/CompanionNewYear.java` (игра, салют, поздравление, реплики; сохраняется только год поздравления, у игрока), фразы — `client/CompanionNewYearCommands.java`, ответ, когда он мёртв или в другом мире, — `client/CompanionLocalAnswers.java`, колпак — `client/CompanionSantaHatLayer.java` и `assets/aicompanion/textures/entity/santa_hat.png`; тесты — `gametest/CompanionNewYearTests.java` (дату задают сами, часы компьютера не читают) |
| Жесты по просьбе без модели («помаши зрителям», «поклонись», «станцуй», «попрыгай», «сядь», «встань»); выключатель «Жесты по просьбе» в «Дела и быт» → «Сон, рыбалка и костёр» (по умолчанию включён) — `entity/CompanionGestures.java` (что и с какого тика показывает — одно синхронизируемое число, отказы, реплики, что прерывает), фразы — `client/CompanionGestureCommands.java`, поза — `client/CompanionGestureModel.java` поверх обычной в `client/CompanionRenderer.java`; тесты — `gametest/CompanionGestureTests.java` |
| Локальные настройки и диагностика | `OpenRouterConfig.java`, `CompanionDiagnostics.java`, [SECURITY.md](../SECURITY.md) |
| Регрессии и структуры | `gametest/`, `entity/CompanionStairApproachTests.java`, `src/main/resources/data/aicompanion/structure/` |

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

Набор — список `ALL` в `entity/CompanionVillageBuildings.java`; шаблоны берутся из запущенной игры (`minecraft:village/...`), в JAR мода ничего не кладётся. Строка набора: русское имя, вид, путь шаблона под `village/` и размер (ширина × глубина × высота).

1. Возьмите шаблон из клиентского JAR (`data/minecraft/structure/village/<тип>/houses/*.nbt`, файл — gzip-NBT; имя должно совпасть с `ResourceLocation`) и посмотрите размер и палитру.
2. Здание подходит, если: объём ширина × глубина × высота не больше `MAX_VOLUME` (1500), высота не больше `MAX_HEIGHT` (11, самое высокое здание, которое Олег достроил с лесов из земли); у каждого блока есть предмет, и это обычный блок верхнего мира; нет жидкостей (лава, вода, котёл с водой), грядок и посевов, цветочных горшков. Для таких блоков в стройку особых случаев не добавляйте, берите другой шаблон.
3. Главное — здание нужно достроить: запустите стройку из полной сумки с землёй (лесам) и инструментами на арене GameTest. Из 86 зданий пяти типов деревень без воды, лавы, грядок и горшков так достроились 16 — они и есть набор (два запуска подряд, по одному зданию за раз, с первого раза): у остальных опора блока не держится (растения, снег, слой травы), не достают леса до верхних рядов крыши или нужно несколько «дострой», либо не хватает времени. Не добавляйте здание, которое не прошло такой запуск: «дострой» после остановки — это не то же самое, что построил сразу. Трава, цветы, папоротники и слой снега шаблона в здание не входят (их клетки — воздух здания), тропинка ставится землёй. Всё остальное на палитре — из того, что Олег добывает или делает сам, либо из списка того, что приносит игрок (`PLAYER_BRINGS` в `CompanionBuildPartsTests`: стекло, факелы, кровати, печные блоки и т. п.): здание с чем-то ещё этот тест не пропустит.
4. Имя короткое, различимое и не совпадает с домом 5×5: «дом», «маленький дом», «небольшой дом», «деревянный дом» остаются им. Одинаковые по виду здания различайте типом деревни или номером («кузница равнин 2», «таёжный дом»). Вид — один из `KINDS` (с формами, как его просят: «кузницу», «храм»); новый вид добавляйте и туда, с основой слова для «похожих».
5. Размер в строке должен совпадать с шаблоном, а список для модели — укладываться в `MODEL_TEXT_LIMIT` (1500 знаков): его проверяет `CompanionCatalogueTests.everyBuildingOfTheCatalogueIsAFittingTemplateOfTheGame`. Тот же тест проверяет, что «построй <имя>» прямой командой называет именно эту постройку, а не дом 5×5.

Модель видит набор в системном промпте (`OpenRouterClient`, действие `build_house`, текст из `CompanionVillageBuildings.modelText()`): точное имя, `resume` для «дострой», пустой `item` — дом 5×5. Имя не из набора план отклоняет целиком (`CompanionPlanCodec`), а Олег в ответе называет похожие того же вида; согласуйте с этим тесты `CompanionCatalogueTests`.

## Выбор проверок

Все команды ниже запускаются из корня репозитория. Нужен JDK 21; для первой
загрузки Gradle, NeoForge и остальных зависимостей нужен интернет.
Примеры для PowerShell; для Gradle-команд на Linux/macOS используйте `./gradlew` вместо `.\gradlew.bat`.
Сценарии `.ps1` рассчитаны на Windows и вызывают `gradlew.bat`.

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
| Шахта в обычном мире: вход, пустота, лава, вода, мобы, отступление, перезапуск | `.\scripts\verify-mine-world.ps1` (около 6 минут, итог в `build/diagnostics/mine-world-*-summary.json`; сценарии `-Scenarios a,b`; мир меняется от запуска к запуску, один зелёный или красный прогон ничего не доказывает; сервер, не завершившийся через 60 с после записи итога, снимается, строка получает `[server hung on stop, killed]`, а такой `restart/prepare` считается ERROR) |
| Партия плавки при настоящем перезапуске сервера | `.\scripts\verify-furnace-restart.ps1` после создания `build/diagnostics/` |
| Самостоятельные реплики, свои темы Олега и соответствующая обработка команд | `.\scripts\verify-banter-tools.ps1 -Repetitions 1` |
| Тихая работа, речь и восстановление поручений | `.\scripts\verify-quiet-work.ps1` |
| Критические проверки длительной работы | `.\scripts\verify-endurance.ps1 -CriticalOnly -Repetitions 1` |
| Длительные сценарии леса, пещеры или перезагрузки | `.\scripts\verify-endurance.ps1 -Arena Forest -Repetitions 1`; варианты арены: `Cave`, `Reload` |
| Полный набор с итоговым JSON | `.\scripts\verify-scenarios.ps1 -Repetitions 1` |
| Память о доме, сундуках и печах на настоящем рельефе | `.\scripts\verify-home-terrain.ps1` (по умолчанию сиды `1, 20261102, 987654321`, `-Seeds` задаёт свои; `-TimeoutMinutes`, по умолчанию 15, закрывает зависший клиент этой рабочей копии): настоящий клиент в одноразовых обычных мирах, без ключей; отчёты `build/diagnostics/home-terrain-<сид>.txt`, снимки `build/home-terrain-client/screenshots`; успех — `Home terrain verified` |
| Экран задач (в том числе строка долгой цели и её кнопки) | `.\scripts\verify-task-ui.ps1` и просмотр созданных снимков |
| Память, отношения и события | `.\scripts\verify-memory.ps1 -Expected <число тестов>`: сначала `scripts/memory-budget.ps1` (потолок 800 строк на `entity/*.java`; выше потолка разрешены только пять файлов из бюджета — `CompanionEntity` 1495, `CompanionWork` 1157, `CompanionObsidian` 1017, `CompanionPortalBuild` 825 и `CompanionFarming` 811, рост красный, уменьшение просит опустить число, новый файл выше потолка красный) и `build`, затем фокусный прогон `CompanionMemoryTests` (и разнесённые `CompanionMemory*Tests`, `PromptMemoryTests`, `OpenRouterClientTests`, `CompanionLocalCommandsTests`), `CompanionBondTests`, `CompanionHappeningsTests`, `CompanionSoulTests`, ровно столько тестов, сколько в `-Expected`; `-Full <N>` добавляет полный `runGameTestServer` (ровно N, один повтор, если упал только известный нестабильный тест); `-Banter` добавляет `verify-banter-tools.ps1 -Repetitions 3`; `-Tag` (по умолчанию `memory`) задаёт префикс отчётов в `build/diagnostics/` |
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
