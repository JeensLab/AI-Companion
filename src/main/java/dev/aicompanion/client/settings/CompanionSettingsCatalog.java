package dev.aicompanion.client.settings;

import net.neoforged.neoforge.common.ModConfigSpec;
import java.util.List;
import java.util.Set;

import static dev.aicompanion.OpenRouterConfig.*;

/** One catalog drives category navigation, editable rows and search. */
final class CompanionSettingsCatalog {
    record Section(String title, String hint, List<Group> groups) {}
    record Group(String title, String hint, List<Entry> entries) {}
    sealed interface Entry permits Toggle, NumberOption, Text, Link {
        String label();
        String hint();
    }
    record Toggle(String label, String hint, ModConfigSpec.BooleanValue setting,
                  ModConfigSpec.BooleanValue requires) implements Entry {}
    record NumberOption(String label, String hint, ModConfigSpec.IntValue setting,
                        ModConfigSpec.BooleanValue requires) implements Entry {}
    record Text(String label, String hint, ModConfigSpec.ConfigValue<String> setting) implements Entry {
        boolean secret() { return isApiKey(setting); }
    }
    enum Action { PROVIDER, AUTONOMY, SAMPLING, PICK_MODEL, JOKES_FILE, MARKER_LIST, DEATH_LIST, KEYS, MICROPHONE_KEY }
    record Link(String label, String hint, Action action) implements Entry {}

    static final Text SERVER_ADDRESS = new Text("Адрес сервера модели", "Оставьте поле пустым для OpenRouter или введите адрес API своего сервера.", API_URL);
    static final Text MODEL_KEY = new Text("Ключ API модели", "Введите ключ своего сервиса. Для локального сервера его обычно можно оставить пустым.", API_KEY);
    static final Text MODEL_ID = new Text("Модель", "Введите ID модели вашего сервиса.", MODEL);

    static final Group VOICE = new Group("Голос и микрофон", "Озвучка и распознавание речи", List.of(
            new Link("Голосовой сервис", "Выбери Inworld или ElevenLabs для озвучки Олега и распознавания речи.", Action.PROVIDER),
            new Text("Ключ Inworld", "Ключ для озвучки и распознавания речи сервисом Inworld.", INWORLD_API_KEY),
            new Text("Голос Inworld", "Имя голоса Inworld, например Ashley.", INWORLD_VOICE_ID),
            new Text("Ключ ElevenLabs", "Ключ для озвучки и распознавания речи сервисом ElevenLabs.", ELEVENLABS_API_KEY),
            new Text("ID голоса ElevenLabs", "Введите ID голоса из библиотеки ElevenLabs.", ELEVENLABS_VOICE_ID),
            new Link("Клавиша микрофона", "Удерживай клавишу в мире, чтобы говорить. Отпусти, чтобы отправить запись Олегу.", Action.MICROPHONE_KEY),
            new Toggle("Системный голос Windows", "Использовать системный голос без ключа голосового сервиса.", WINDOWS_VOICE, null),
            new Toggle("Системный голос macOS", "Использовать системный голос без ключа голосового сервиса.", MACOS_VOICE, null),
            new NumberOption("Слышимость голоса, блоков", "Расстояние в блоках, на котором слышно голос Олега.", VOICE_DISTANCE, null),
            new Toggle("Микрофон через OpenRouter", "Когда у голосового сервиса нет ключа, запись микрофона может быть отправлена в OpenRouter и провайдеру модели. Выключите, чтобы пользоваться только голосовым сервисом.", OPENROUTER_MICROPHONE, null)));

    static final List<Section> SECTIONS = List.of(
            new Section("Общение", "Голос, характер, реплики и модель", List.of(
                    VOICE,
                    new Group("Имя, характер и память", "Как Олег представляется и что запоминает", List.of(
                            new Text("Имя компаньона", "", COMPANION_NAME),
                            new Text("Характер Олега", "Опишите своими словами, как Олег говорит и ведёт себя.", PERSONALITY),
                            new Toggle("Долговременная память", "Запоминать разговоры, факты и обещания между игровыми сессиями.", LONG_TERM_MEMORY, null))),
                    new Group("Реплики и анекдоты", "Частота разговоров и свои истории", List.of(
                            new Toggle("Олег заговаривает сам", "", AUTONOMOUS_SPEECH, null),
                            new Toggle("Короткие самостоятельные реплики", "Включено: свои реплики не длиннее 15 слов и без цифр, вдали от игрока он пишет их в чат без голоса. Выключено: как раньше, длинные реплики звучат только рядом.", SHORT_MURMURS, null),
                            new NumberOption("Пауза между репликами, %", "% от обычной паузы", MURMUR_INTERVAL_PERCENT, null),
                            new Toggle("Рассказывать анекдоты", "Байки до 150 слов без запроса к модели, только в спокойный момент. Один и тот же — не чаще раза в час.", JOKES, null),
                            new NumberOption("Пауза между анекдотами, мин.", "минут, до удвоенного интервала", JOKE_INTERVAL_MINUTES, JOKES),
                            new Link("Свои анекдоты", "Открыть файл или перечитать истории.", Action.JOKES_FILE))),
                    new Group("Модель и подключение", "Сервер, выбор модели и параметры ответа", List.of(
                            SERVER_ADDRESS,
                            MODEL_KEY,
                            MODEL_ID,
                            new Link("Параметры ответа", "Размышление модели, температура и top_p. Справка о времени и бюджете ответа.", Action.SAMPLING),
                            new Link("Выбрать модель из списка", "Проверенные и доступные модели OpenRouter.", Action.PICK_MODEL))))),
            new Section("Дела и быт", "Поручения, ресурсы, отдых и питомцы", List.of(
                    new Group("Самостоятельность и поручения", "Что Олег может делать во время работы", List.of(
                            new Link("Самостоятельные дела", "Самостоятельные занятия Олега в текущем одиночном мире.", Action.AUTONOMY),
                            new Toggle("Работа вдали от игрока", "", CHUNK_LOADING, null),
                            new Toggle("Откладывать добычу при срочном приказе", "«Иди ко мне», «стой», «защищай» посреди добычи: он откладывает остаток и докапывает его, когда освободится. Выключено: приказ просто прерывает работу.", URGENT_ORDER, null),
                            new Toggle("Приносить предметы по образцу из руки", "«Принеси таких же»: Олег запоминает предмет и количество в твоей основной руке и приносит столько же.", SAMPLE_ORDER, null),
                            new Toggle("Копать блок под прицелом", "«Копай вот этот блок»: Олег ломает один блок под прицелом в пределах пяти блоков и подбирает то, что выпало.", BREAK_TARGET, null))),
                    new Group("Ресурсы и инвентарь", "Поиск, подбор и хранение вещей", List.of(
                            new NumberOption("Дальность поиска, блоков", "Как далеко Олег уходит за ресурсами и на прогулку.", SEARCH_RADIUS, null),
                            new Toggle("Подбирать предметы с земли", "«Подбери курицу» — взять то, что уже лежит рядом, в том числе в воде и на другой высоте, а не начинать охоту или добычу. Выключено: сразу обычная охота или добыча.", PICK_UP_NEARBY, null),
                            new NumberOption("Радиус подбора, блоков", "Расстояние от Олега до лежащих на земле предметов.", PICK_UP_RADIUS, PICK_UP_NEARBY),
                            new Toggle("Выбирать инструмент под блок", "Ломает блок тем инструментом из сумки, которым это быстрее всего: кирка для камня и руды, топор для дерева, лопата для земли, ножницы для листвы. Нет такого — ломает рукой. Выключено: ломает тем, что в руке.", RIGHT_TOOL_FOR_BLOCK, null),
                            new Toggle("Сажать деревья после рубки", "Срубил дерево — сажает на его место саженец той же породы из своей сумки (тёмный дуб — только из четырёх). У построек не сажает. Выключено: на месте срубленных деревьев ничего не сажает.", REPLANT_SAPLINGS, null),
                            new Toggle("Использовать дополнительные контейнеры", "Класть в бочки, шалкеры, печи, воронки и раздатчики и брать из них, когда названо; бочки входят в раскладку. Выключено: только сундуки.", OTHER_CONTAINERS, null))),
                    new Group("Сон, рыбалка и костёр", "Отдых с игроком и самостоятельно", List.of(
                            new Toggle("Спать в кровати", "", SLEEP, null),
                            new Toggle("Ложиться вместе с игроком", "", SLEEP_WITH_PLAYER, SLEEP),
                            new Toggle("Приглашать игрока на рыбалку", "", FISHING_INVITATIONS, null),
                            new NumberOption("Интервал приглашений, мин.", "минут, до удвоенного интервала", FISHING_INVITE_MINUTES, FISHING_INVITATIONS),
                            new NumberOption("Самостоятельная рыбалка, мин.", "0 отключает самостоятельную рыбалку.", FISHING_LEISURE_MINUTES, null),
                            new Toggle("Играть на гитаре у костра", "Олег сам садится с гитарой у костра, где ты постоял полминуты, и играет по просьбе «сыграй». Выключено: гитары нет, «сыграй» так и отвечает.", PLAYS_BY_THE_FIRE, null))),
                    new Group("Питомцы", "Виды животных и дальность поиска", List.of(
                            new Toggle("Свой кот", "", PET_CAT, null),
                            new Toggle("Своя собака", "", PET_DOG, null),
                            new Toggle("Свой попугай", "", PET_PARROT, null),
                            new Toggle("Своя лошадь", "", PET_HORSE, null),
                            new NumberOption("Радиус поиска питомцев, блоков", "Дальность поиска животных в загруженных чанках.", PET_SEARCH_RADIUS, null))))),
            new Section("Путь и защита", "Маршруты, лодки, опасности и спасение", List.of(
                    new Group("Маршруты и метки", "Память о местности и список мест", List.of(
                            new Toggle("Осматривать и запоминать местность", "Осмотр местности, запоминание пещер и руды, сопровождение к находкам. Запомненные места снова доступны после включения.", LANDSCAPE_UNDERSTANDING, null),
                            new Toggle("Запоминать спуск и выводить из пещеры", "«Найди выход из пещеры»: Олег запоминает ваш последний совместный спуск и ведёт тебя назад по нему. Выключено: путь не записывается и забывается, проводник останавливается.", CAVE_EXIT, null),
                            new Toggle("Ходить к именованным меткам", "«Запомни это место, дача» — метка с названием; «иди к даче», «охраняй дачу» ведут к ней. Выключено: названия не распознаются и походов нет, список меток в настройках остаётся.", MARKERS, null),
                            new Link("Список меток", "Добавить, изменить или удалить место.", Action.MARKER_LIST))),
                    new Group("Лодки и препятствия", "Как Олег передвигается по миру", List.of(
                            new Toggle("Ехать в лодке с игроком", "Ты сел в лодку или на плот, где есть место, — он подходит и садится вторым; ты вышел — выходит и он, на берег. В лодке без тебя не сидит. Выключено: плывёт следом.", BOAT_RIDE, null),
                            new Toggle("Самостоятельно управлять лодкой и переправляться", "Скажи «садись за вёсла». Займи второе место и ответь на «Готов?». Можно задать курс словами «плыви прямо», «плыви на север», «к той горе» или «вдоль берега». «Стоп» остановит лодку на воде, «причали» подведёт к месту высадки.", BOAT_CROSSING, null),
                            new Toggle("Открывать и закрывать калитки", "Закрытая деревянная калитка на пути: открывает, проходит и закрывает за собой, как дверь. Калитку под сигналом редстоуна не трогает. Выключено: закрытая калитка для него забор, идёт в обход.", FENCE_GATES, null),
                            new Toggle("Спускаться со столба", "Застрял на столбе из земли, булыжника или незерака и к тебе не пройти — шагает с края с ведром воды или в воду у подножия, иначе разбирает столб под собой. Выключено: ждёт наверху, как раньше; с деревьев слезает как всегда.", COLUMN_DESCENT, null),
                            new Toggle("Строить мост через лаву", "Лава в один-два блока на пути к тебе или к работе: кладёт в неё булыжник, землю или незерак из сумки и проходит; мостик остаётся. Блоков мало — просит пару. Выключено: лава для него непроходима, как раньше.", LAVA_BRIDGE, null),
                            new Toggle("Пробивать проход в препятствии", "Стена из земли, песка или камня на пути к тебе или к работе: если обход хотя бы вдвое длиннее, пробивает проход (камень — киркой из сумки). Построенное руками не ломает и не копает рядом с дверью, кроватью и стеклом. Выключено: только обходит, как раньше.", DIG_THROUGH, null))),
                    new Group("Охрана и спасение", "Выбор цели и защитные действия", List.of(
                            new Toggle("Атаковать ближайшего к игроку врага при охране", "", GUARD_NEAREST_TO_PLAYER, null),
                            new Toggle("Делать и автоматически брать щит", "Свой щит из сумки он сам держит в левой руке, а при лишнем железе делает себе щит. «Сними щит» убирает его до «надень щит». Выключено: щит только по твоему «надень», сам не делает.", OWN_SHIELD, null),
                            new Toggle("Ставить стену от крипера", "Под землёй рядом шипит крипер, а бежать некуда: ставит между собой и крипером два блока из сумки, потом разбирает стенку и подбирает блоки, в том числе выпавшие после взрыва. Выключено: бьёт крипера, как раньше.", CREEPER_WALL, null),
                            new Toggle("Подниматься на столб от толпы зомби", "На него идут трое зомби (двое, если он ранен): кладёт под себя два-три блока из сумки, бьёт сверху и после боя забирает блоки. Выключено: дерётся на земле.", HIGH_GROUND, null),
                            new Toggle("Тушиться при возгорании", "Загорелся — выливает под себя ведро воды из сумки и сразу зачерпывает обратно; без ведра отходит в воду или под дождь рядом. Тебя не тушит. Выключено: горит, пока огонь не погаснет сам.", SELF_EXTINGUISH, null),
                            new Toggle("Спасаться лодкой при падении", "Падение, которое ведро воды не ловит (Незер, нет ведра): он ставит под себя лодку из сумки, садится, потом ломает её и забирает. Выключено: падает как есть.", BOAT_CLUTCH, null))),
                    new Group("После смерти", "Место гибели игрока и вещи Олега", List.of(
                            new Toggle("Место гибели игрока", "Олег вспоминает, где ты погибал, и по просьбе ведёт к месту смерти в текущем измерении.", PLAYER_DEATH_PLACES, null),
                            new Toggle("Возвращаться за вещами Олега", "", DEATH_RECOVERY, null),
                            new NumberOption("Попытки возврата", "Сколько раз Олег попробует добраться до одной точки со своими вещами.", DEATH_RECOVERY_ATTEMPTS, DEATH_RECOVERY),
                            new NumberOption("Предел повторных смертей", "После стольких повторных смертей Олег оставит эту точку.", DEATH_RECOVERY_DEATHS, DEATH_RECOVERY),
                            new Link("Где остались вещи Олега", "Посмотреть и забыть места, куда Олег может вернуться.", Action.DEATH_LIST))))),
            new Section("Экран и управление", "Подсветка, клавиши и диагностика", List.of(
                    new Group("Отображение в игре", "Подсветка Олега и информация на экране", List.of(
                            new Toggle("Контур Олега и указатель вдали", "", COMPANION_MARKER, null),
                            new Toggle("Панель настроения и отношений", "", MOOD_PANEL, null),
                            new Toggle("Цифры урона над Олегом", "", DAMAGE_NUMBERS, null))),
                    new Group("Клавиши Minecraft", "Чат, задачи, микрофон и индикация", List.of(
                            new Link("Назначить клавиши", "Открыть привязки клавиш Minecraft.", Action.KEYS))),
                    new Group("Диагностика", "Запись событий для разбора проблем", List.of(
                            new Toggle("Вести диагностический журнал", "Записывать диалог, координаты и игровые события в локальные журналы.", DIAGNOSTICS, null))))));

    private static final Set<ModConfigSpec.ConfigValue<?>> CONNECTION = Set.of(
            API_KEY, API_URL, MODEL, SPEECH_PROVIDER, INWORLD_API_KEY, INWORLD_VOICE_ID,
            ELEVENLABS_API_KEY, ELEVENLABS_VOICE_ID, WINDOWS_VOICE, MACOS_VOICE, OPENROUTER_MICROPHONE);

    static boolean isApiKey(ModConfigSpec.ConfigValue<?> setting) {
        return setting == API_KEY || setting == INWORLD_API_KEY || setting == ELEVENLABS_API_KEY;
    }

    static void resetPreferences() {
        for (Object entry : SPEC.getValues().valueMap().values()) {
            if (entry instanceof ModConfigSpec.ConfigValue<?> value && !CONNECTION.contains(value))
                restoreDefault(value);
        }
        SPEC.save();
    }

    private static <T> void restoreDefault(ModConfigSpec.ConfigValue<T> value) {
        value.set(value.getDefault());
    }

    private CompanionSettingsCatalog() {}
}
