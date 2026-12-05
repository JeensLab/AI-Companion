package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class CompanionBehaviorScreen extends Screen {
    private final Screen parent;
    CompanionBehaviorScreen(Screen parent) { super(Component.literal("Поведение компаньона")); this.parent = parent; }
    @Override protected void init() {
        int left = width / 2 - 150, top = CompanionSwitchLayout.top(height);
        addRenderableWidget(Button.builder(Component.literal(CompanionSwitchLayout.MODEL_ENTRY_LABEL), b -> minecraft.setScreen(new CompanionModelScreen(this)))
                .bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                        "Размышление модели, температура и top_p: что и как он отвечает."))).build());
        addRenderableWidget(Button.builder(chatInputHistoryLabel(), b -> {
            OpenRouterConfig.CHAT_INPUT_HISTORY.set(!OpenRouterConfig.CHAT_INPUT_HISTORY.get());
            OpenRouterConfig.CHAT_INPUT_HISTORY.save();
            b.setMessage(chatInputHistoryLabel());
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "В чате Олега ↑ и ↓ листают отправленные сообщения. Выключено: стрелки не вызывают историю, новые сообщения в неё не попадают."))).build());
        addRenderableWidget(Button.builder(speechLabel(), b -> {
            OpenRouterConfig.AUTONOMOUS_SPEECH.set(!OpenRouterConfig.AUTONOMOUS_SPEECH.get()); OpenRouterConfig.AUTONOMOUS_SPEECH.save();
            CompanionActivityClient.reset();
            b.setMessage(speechLabel()); CompanionPreferences.sync();
        }).bounds(left, top, 300, 20).build());
        addRenderableWidget(Button.builder(chunksLabel(), b -> {
            OpenRouterConfig.CHUNK_LOADING.set(!OpenRouterConfig.CHUNK_LOADING.get()); OpenRouterConfig.CHUNK_LOADING.save();
            b.setMessage(chunksLabel()); CompanionPreferences.sync();
        }).bounds(left, top + 24, 300, 20).build());
        numberRow(left, "Слышимость голоса, блоков", OpenRouterConfig.VOICE_DISTANCE, null, () -> {});
        addRenderableWidget(Button.builder(markerLabel(), b -> {
            OpenRouterConfig.COMPANION_MARKER.set(!OpenRouterConfig.COMPANION_MARKER.get()); OpenRouterConfig.COMPANION_MARKER.save();
            b.setMessage(markerLabel());
        }).bounds(left, top + 72, 300, 20).build());
        addRenderableWidget(Button.builder(autonomyLabel(CompanionVoiceAudio.speaker() != null && CompanionVoiceAudio.speaker().autonomyEnabled()), b -> {
            // Kept in the world with Oleg (off in a world that never had it), so the switch asks him, not the config file.
            var client = minecraft;
            var server = client.getSingleplayerServer();
            if (server == null || client.player == null) return;
            var playerId = client.player.getUUID();
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(playerId);
                var companion = player == null ? null : dev.aicompanion.entity.CompanionEvents.getOwnedCompanion(player);
                if (companion == null) return;
                boolean on = !companion.autonomy().enabled();
                companion.autonomy().setEnabled(on);
                client.execute(() -> b.setMessage(autonomyLabel(on)));
            });
        }).bounds(left, top + 96, 300, 20).build());
        Button windowsVoice = addRenderableWidget(Button.builder(windowsVoiceLabel(), b -> {
            localVoiceSetting().set(!localVoiceSetting().get()); localVoiceSetting().save();
            b.setMessage(windowsVoiceLabel());
        }).bounds(left, top + 120, 300, 20).build());
        windowsVoice.setTooltip(Tooltip.create(Component.literal(
                MacOsVoice.macos() ? "Если ключ выбранного голосового сервиса пуст, Олег говорит установленным русским голосом macOS."
                        : "Если ключ выбранного голосового сервиса пуст, Олег говорит русским голосом Windows. Русский язык с речью можно добавить в параметрах Windows.")));
        addRenderableWidget(Button.builder(openRouterMicrophoneLabel(), b -> {
            OpenRouterConfig.OPENROUTER_MICROPHONE.set(!OpenRouterConfig.OPENROUTER_MICROPHONE.get()); OpenRouterConfig.OPENROUTER_MICROPHONE.save();
            b.setMessage(openRouterMicrophoneLabel());
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Если ключ голосового сервиса пуст, запись с микрофона (клавиша V) распознаёт модель через твой ключ OpenRouter: запись получают OpenRouter и Google. Выключено: микрофону нужен ключ голосового сервиса."))).build());
        addRenderableWidget(Button.builder(shortLabel(), b -> {
            OpenRouterConfig.SHORT_MURMURS.set(!OpenRouterConfig.SHORT_MURMURS.get()); OpenRouterConfig.SHORT_MURMURS.save();
            b.setMessage(shortLabel());
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Включено: свои реплики не длиннее 15 слов и без цифр, вдали от игрока он пишет их в чат без голоса. Выключено: как раньше, длинные реплики звучат только рядом."))).build());
        numberRow(left, "Пауза между своими репликами, %", OpenRouterConfig.MURMUR_INTERVAL_PERCENT,
                "Насколько редко он заговаривает сам: 100% как задумано, 200% вдвое реже, 50% вдвое чаще.", CompanionPreferences::sync);
        addRenderableWidget(Button.builder(guardLabel(), b -> {
            OpenRouterConfig.GUARD_NEAREST_TO_PLAYER.set(!OpenRouterConfig.GUARD_NEAREST_TO_PLAYER.get()); OpenRouterConfig.GUARD_NEAREST_TO_PLAYER.save();
            b.setMessage(guardLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).build());
        addRenderableWidget(Button.builder(containersLabel(), b -> {
            OpenRouterConfig.OTHER_CONTAINERS.set(!OpenRouterConfig.OTHER_CONTAINERS.get()); OpenRouterConfig.OTHER_CONTAINERS.save();
            b.setMessage(containersLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Класть в бочки, шалкеры, печи, воронки и раздатчики и брать из них, когда названо; бочки входят в раскладку. Выключено: только сундуки."))).build());
        addRenderableWidget(Button.builder(urgentLabel(), b -> {
            OpenRouterConfig.URGENT_ORDER.set(!OpenRouterConfig.URGENT_ORDER.get()); OpenRouterConfig.URGENT_ORDER.save();
            b.setMessage(urgentLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "«Иди ко мне», «стой», «защищай» посреди добычи: он откладывает остаток и докапывает его, когда освободится. Выключено: приказ просто прерывает работу."))).build());
        addRenderableWidget(Button.builder(boatRideLabel(), b -> {
            OpenRouterConfig.BOAT_RIDE.set(!OpenRouterConfig.BOAT_RIDE.get()); OpenRouterConfig.BOAT_RIDE.save();
            b.setMessage(boatRideLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Ты сел в лодку или на плот, где есть место, — он подходит и садится вторым; ты вышел — выходит и он, на берег. В лодке без тебя не сидит. Выключено: плывёт следом."))).build());
        addRenderableWidget(Button.builder(boatCrossingLabel(), b -> {
            OpenRouterConfig.BOAT_CROSSING.set(!OpenRouterConfig.BOAT_CROSSING.get()); OpenRouterConfig.BOAT_CROSSING.save();
            b.setMessage(boatCrossingLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Скажи «садись за вёсла». Займи второе место и ответь на «Готов?». Можно задать курс словами «плыви прямо», «плыви на север», «к той горе» или «вдоль берега». «Стоп» остановит лодку на воде, «причали» подведёт к месту высадки."))).build());
        addRenderableWidget(Button.builder(boatClutchLabel(), b -> {
            OpenRouterConfig.BOAT_CLUTCH.set(!OpenRouterConfig.BOAT_CLUTCH.get()); OpenRouterConfig.BOAT_CLUTCH.save();
            b.setMessage(boatClutchLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Падение, которое ведро воды не ловит (Незер, нет ведра): он ставит под себя лодку из сумки, садится, потом ломает её и забирает. Выключено: падает как есть."))).build());
        addRenderableWidget(Button.builder(extinguishLabel(), b -> {
            OpenRouterConfig.SELF_EXTINGUISH.set(!OpenRouterConfig.SELF_EXTINGUISH.get()); OpenRouterConfig.SELF_EXTINGUISH.save();
            b.setMessage(extinguishLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Загорелся — выливает под себя ведро воды из сумки и сразу зачерпывает обратно; без ведра отходит в воду или под дождь рядом. Тебя не тушит. Выключено: горит, пока огонь не погаснет сам."))).build());
        addRenderableWidget(Button.builder(ownShieldLabel(), b -> {
            OpenRouterConfig.OWN_SHIELD.set(!OpenRouterConfig.OWN_SHIELD.get()); OpenRouterConfig.OWN_SHIELD.save();
            b.setMessage(ownShieldLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Свой щит из сумки он сам держит в левой руке, а при лишнем железе делает себе щит. «Сними щит» убирает его до «надень щит». Выключено: щит только по твоему «надень», сам не делает."))).build());
        addRenderableWidget(Button.builder(columnDescentLabel(), b -> {
            OpenRouterConfig.COLUMN_DESCENT.set(!OpenRouterConfig.COLUMN_DESCENT.get()); OpenRouterConfig.COLUMN_DESCENT.save();
            b.setMessage(columnDescentLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Застрял на столбе из земли, булыжника или незерака и к тебе не пройти — шагает с края с ведром воды или в воду у подножия, иначе разбирает столб под собой. Выключено: ждёт наверху, как раньше; с деревьев слезает как всегда."))).build());
        addRenderableWidget(Button.builder(critJumpLabel(), b -> {
            OpenRouterConfig.CRIT_JUMP.set(!OpenRouterConfig.CRIT_JUMP.get()); OpenRouterConfig.CRIT_JUMP.save();
            b.setMessage(critJumpLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Дерётся вплотную с одним-двумя — подпрыгивает перед ударом и бьёт в падении: крит, как у игрока, урон оружия ×1,5 и искры. Не прыгает на толпу из трёх, у крипера, у обрыва и лавы, в воде и под низким потолком. Выключено: не прыгает ради крита (удар в случайном падении — крит, как у игрока)."))).build());
        addRenderableWidget(Button.builder(swordSweepLabel(), b -> {
            OpenRouterConfig.SWORD_SWEEP.set(!OpenRouterConfig.SWORD_SWEEP.get()); OpenRouterConfig.SWORD_SWEEP.save();
            b.setMessage(swordSweepLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Удар мечом с земли задевает и врагов рядом с целью, как размах у игрока: 1 + доля «Разящего клинка» от урона меча, с отбросом. Только тех, с кем он и так дерётся: игрока, жителей, питомцев, животных, нейтральных мобов и криперов — нет. Выключено: меч бьёт только цель."))).build());
        addRenderableWidget(Button.builder(campfireLabel(), b -> {
            OpenRouterConfig.PLAYS_BY_THE_FIRE.set(!OpenRouterConfig.PLAYS_BY_THE_FIRE.get()); OpenRouterConfig.PLAYS_BY_THE_FIRE.save();
            b.setMessage(campfireLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Олег сам садится с гитарой у костра, где ты постоял полминуты, и играет по просьбе «сыграй». Выключено: гитары нет, «сыграй» так и отвечает."))).build());
        addRenderableWidget(Button.builder(insistLabel(), b -> {
            OpenRouterConfig.GUITAR_ON_INSIST.set(!OpenRouterConfig.GUITAR_ON_INSIST.get()); OpenRouterConfig.GUITAR_ON_INSIST.save();
            b.setMessage(insistLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Олег ответил «тут неспокойно», а ты в течение минуты попросил сыграть ещё раз — играет, хоть монстры рядом; удар по нему или по тебе прерывает. Выключено: пока монстры рядом, не играет, сколько ни проси."))).build());

        addRenderableWidget(Button.builder(replantLabel(), b -> {
            OpenRouterConfig.REPLANT_SAPLINGS.set(!OpenRouterConfig.REPLANT_SAPLINGS.get()); OpenRouterConfig.REPLANT_SAPLINGS.save();
            b.setMessage(replantLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Срубил дерево — сажает на его место саженец той же породы из своей сумки (тёмный дуб — только из четырёх). У построек не сажает. Выключено: на месте срубленных деревьев ничего не сажает."))).build());
        addRenderableWidget(Button.builder(rightToolLabel(), b -> {
            OpenRouterConfig.RIGHT_TOOL_FOR_BLOCK.set(!OpenRouterConfig.RIGHT_TOOL_FOR_BLOCK.get()); OpenRouterConfig.RIGHT_TOOL_FOR_BLOCK.save();
            b.setMessage(rightToolLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Ломает блок тем инструментом из сумки, которым это быстрее всего: кирка для камня и руды, топор для дерева, лопата для земли, ножницы для листвы. Нет такого — ломает рукой. Выключено: ломает тем, что в руке."))).build());
        addRenderableWidget(Button.builder(gateLabel(), b -> {
            OpenRouterConfig.FENCE_GATES.set(!OpenRouterConfig.FENCE_GATES.get()); OpenRouterConfig.FENCE_GATES.save();
            b.setMessage(gateLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Закрытая деревянная калитка на пути: открывает, проходит и закрывает за собой, как дверь. Калитку под сигналом редстоуна не трогает. Выключено: закрытая калитка для него забор, идёт в обход."))).build());
        addRenderableWidget(Button.builder(highGroundLabel(), b -> {
            OpenRouterConfig.HIGH_GROUND.set(!OpenRouterConfig.HIGH_GROUND.get()); OpenRouterConfig.HIGH_GROUND.save();
            b.setMessage(highGroundLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "На него идут трое зомби (двое, если он ранен): кладёт под себя два-три блока из сумки, бьёт сверху и после боя забирает блоки. Выключено: дерётся на земле."))).build());
        addRenderableWidget(Button.builder(creeperWallLabel(), b -> {
            OpenRouterConfig.CREEPER_WALL.set(!OpenRouterConfig.CREEPER_WALL.get()); OpenRouterConfig.CREEPER_WALL.save();
            b.setMessage(creeperWallLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Под землёй рядом шипит крипер, а бежать некуда: ставит между собой и крипером два блока из сумки, потом разбирает стенку и подбирает блоки, в том числе выпавшие после взрыва. Выключено: бьёт крипера, как раньше."))).build());
        addRenderableWidget(Button.builder(lavaBridgeLabel(), b -> {
            OpenRouterConfig.LAVA_BRIDGE.set(!OpenRouterConfig.LAVA_BRIDGE.get()); OpenRouterConfig.LAVA_BRIDGE.save();
            b.setMessage(lavaBridgeLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Лава в один-два блока на пути к тебе или к работе: кладёт в неё булыжник, землю или незерак из сумки и проходит; мостик остаётся. Блоков мало — просит пару. Выключено: лава для него непроходима, как раньше."))).build());
        addRenderableWidget(Button.builder(digThroughLabel(), b -> {
            OpenRouterConfig.DIG_THROUGH.set(!OpenRouterConfig.DIG_THROUGH.get()); OpenRouterConfig.DIG_THROUGH.save();
            b.setMessage(digThroughLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Стена из земли, песка или камня на пути к тебе или к работе: если обход хотя бы вдвое длиннее, пробивает проход (камень — киркой из сумки). Построенное руками не ломает и не копает рядом с дверью, кроватью и стеклом. Выключено: только обходит, как раньше."))).build());
        addRenderableWidget(Button.builder(pickUpLabel(), b -> {
            OpenRouterConfig.PICK_UP_NEARBY.set(!OpenRouterConfig.PICK_UP_NEARBY.get()); OpenRouterConfig.PICK_UP_NEARBY.save();
            b.setMessage(pickUpLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "«Подбери курицу» — взять то, что уже лежит рядом, в том числе в воде и на другой высоте, а не начинать охоту или добычу. Выключено: сразу обычная охота или добыча."))).build());
        numberRow(left, "Радиус подбора, блоков", OpenRouterConfig.PICK_UP_RADIUS,
                "Насколько далеко он осматривает землю вокруг себя, блоков.", CompanionPreferences::sync);
        addRenderableWidget(Button.builder(sampleOrderLabel(), b -> {
            OpenRouterConfig.SAMPLE_ORDER.set(!OpenRouterConfig.SAMPLE_ORDER.get()); OpenRouterConfig.SAMPLE_ORDER.save();
            b.setMessage(sampleOrderLabel());
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "«Принеси таких же»: Олег запоминает предмет и количество в твоей основной руке и приносит столько же."))).build());
        addRenderableWidget(Button.builder(breakTargetLabel(), b -> {
            OpenRouterConfig.BREAK_TARGET.set(!OpenRouterConfig.BREAK_TARGET.get()); OpenRouterConfig.BREAK_TARGET.save();
            b.setMessage(breakTargetLabel());
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "«Копай вот этот блок»: Олег ломает один блок под прицелом в пределах пяти блоков и подбирает то, что выпало."))).build());
        addRenderableWidget(Button.builder(markersLabel(), b -> {
            OpenRouterConfig.MARKERS.set(!OpenRouterConfig.MARKERS.get()); OpenRouterConfig.MARKERS.save();
            b.setMessage(markersLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "«Запомни это место, дача» — метка с названием; «иди к даче», «охраняй дачу» ведут к ней. Выключено: названия не распознаются и походов нет, список меток в настройках остаётся."))).build());
        addRenderableWidget(Button.builder(caveExitLabel(), b -> {
            OpenRouterConfig.CAVE_EXIT.set(!OpenRouterConfig.CAVE_EXIT.get()); OpenRouterConfig.CAVE_EXIT.save();
            b.setMessage(caveExitLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "«Найди выход из пещеры»: Олег запоминает ваш последний совместный спуск и ведёт тебя назад по нему. Выключено: путь не записывается и забывается, проводник останавливается."))).build());
        addRenderableWidget(Button.builder(deathPlacesLabel(), b -> {
            OpenRouterConfig.PLAYER_DEATH_PLACES.set(!OpenRouterConfig.PLAYER_DEATH_PLACES.get());
            OpenRouterConfig.PLAYER_DEATH_PLACES.save();
            b.setMessage(deathPlacesLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Олег вспоминает, где ты погибал, и по просьбе ведёт к месту смерти в текущем измерении."))).build());
        addRenderableWidget(Button.builder(landscapeLabel(), b -> {
            OpenRouterConfig.LANDSCAPE_UNDERSTANDING.set(!OpenRouterConfig.LANDSCAPE_UNDERSTANDING.get());
            OpenRouterConfig.LANDSCAPE_UNDERSTANDING.save();
            b.setMessage(landscapeLabel()); CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Осмотр местности, запоминание пещер и руды, сопровождение к находкам. Запомненные места снова доступны после включения."))).build());
        addRenderableWidget(Button.builder(Component.literal("Назад"), b -> onClose()).bounds(width / 2 - 50, height - 35, 100, 20).build());
        addRenderableWidget(Button.builder(damageNumbersLabel(), b -> {
            OpenRouterConfig.DAMAGE_NUMBERS.set(!OpenRouterConfig.DAMAGE_NUMBERS.get()); OpenRouterConfig.DAMAGE_NUMBERS.save();
            b.setMessage(damageNumbersLabel());
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).build());
        addRenderableWidget(Button.builder(jokesLabel(), b -> {
            OpenRouterConfig.JOKES.set(!OpenRouterConfig.JOKES.get()); OpenRouterConfig.JOKES.save();
            b.setMessage(jokesLabel());
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Байки до 150 слов без запроса к модели, только в спокойный момент. Один и тот же — не чаще раза в час."))).build());
        numberRow(left, "Пауза между анекдотами, мин.", OpenRouterConfig.JOKE_INTERVAL_MINUTES,
                "Следующий анекдот — не раньше чем через столько минут и не позже чем через вдвое больше.", () -> {});
        addRenderableWidget(Button.builder(Component.literal("Свои анекдоты: файл и перезагрузка"), b -> minecraft.setScreen(new CompanionJokeScreen(this)))
                .bounds(left, top, ROW_WIDTH, ROW_HEIGHT).build());
        addRenderableWidget(Button.builder(activityOffersLabel(), b -> {
            OpenRouterConfig.ACTIVITY_OFFERS.set(!OpenRouterConfig.ACTIVITY_OFFERS.get());
            OpenRouterConfig.ACTIVITY_OFFERS.save();
            CompanionActivityClient.reset();
            b.setMessage(activityOffersLabel());
            CompanionPreferences.sync();
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).tooltip(Tooltip.create(Component.literal(
                "Вкл. — Олег предлагает доступные дела и ждёт твоего согласия. Выкл. — перестаёт их предлагать."))).build());
        numberRow(left, Component.translatable("config.aicompanion.activity_offer_minutes").getString(), OpenRouterConfig.ACTIVITY_OFFER_MINUTES,
                "Минуты активной игры между предложениями дел.", CompanionActivityClient::reset);
        addRenderableWidget(Button.builder(fishingInvitationsLabel(), b -> {
            OpenRouterConfig.FISHING_INVITATIONS.set(!OpenRouterConfig.FISHING_INVITATIONS.get());
            OpenRouterConfig.FISHING_INVITATIONS.save();
            CompanionAmbientClient.resetFishingInvitations();
            b.setMessage(fishingInvitationsLabel());
        }).bounds(left, top, ROW_WIDTH, ROW_HEIGHT).build());
        numberRow(left, "Пауза между приглашениями на рыбалку, мин.", OpenRouterConfig.FISHING_INVITE_MINUTES,
                "Следующее приглашение на рыбалку — не раньше чем через столько минут и не позже чем через вдвое больше.",
                CompanionAmbientClient::resetFishingInvitations);
        numberRow(left, "Сам рыбачит, мин., 0 — выкл.", OpenRouterConfig.FISHING_LEISURE_MINUTES,
                "В режиме самостоятельности Олег может порыбачить рядом с тобой, если у него есть удочка и других дел нет: "
                        + "раз в столько минут или вдвое больше. 0 — не рыбачит сам.", CompanionPreferences::sync);
        addRenderableWidget(Button.builder(Component.literal("Сон Олега…"), b -> minecraft.setScreen(new CompanionSleepScreen(this)))
                .bounds(left, top, ROW_WIDTH, ROW_HEIGHT).build());
        addRenderableWidget(Button.builder(Component.literal("Свой питомец"), b -> minecraft.setScreen(new CompanionPetSettingsScreen(this)))
                .bounds(left, top, ROW_WIDTH, ROW_HEIGHT).build());
        fitRows(top);
    }
    private static Component fishingInvitationsLabel() {
        return Component.literal("Приглашения на рыбалку: " + (OpenRouterConfig.FISHING_INVITATIONS.get() ? "вкл." : "выкл."));
    }
    private static Component activityOffersLabel() {
        return Component.translatable("config.aicompanion.activity_offers").append(": ").append(Component.translatable(OpenRouterConfig.ACTIVITY_OFFERS.get() ? "options.on" : "options.off"));
    }
    private Component jokesLabel() { return Component.literal("Анекдоты: " + (OpenRouterConfig.JOKES.get() ? "вкл." : "выкл.")); }
    private Component shortLabel() { return Component.literal("Короткие реплики (до 15 слов): " + (OpenRouterConfig.SHORT_MURMURS.get() ? "вкл." : "выкл.")); }
    private Component guardLabel() { return Component.literal("Охрана: цель ближе к игроку: " + (OpenRouterConfig.GUARD_NEAREST_TO_PLAYER.get() ? "вкл." : "выкл.")); }
    private Component containersLabel() { return Component.literal("Бочки, шалкеры, печи и другие контейнеры: " + (OpenRouterConfig.OTHER_CONTAINERS.get() ? "вкл." : "выкл.")); }
    private static Component rightToolLabel() { return Component.literal("Олег выбирает инструмент под блок: " + (OpenRouterConfig.RIGHT_TOOL_FOR_BLOCK.get() ? "вкл." : "выкл.")); }
    private static Component replantLabel() { return Component.literal("Саженцы на месте срубленных деревьев: " + (OpenRouterConfig.REPLANT_SAPLINGS.get() ? "вкл." : "выкл.")); }
    private static Component boatCrossingLabel() { return Component.literal("Самостоятельная переправа: " + (OpenRouterConfig.BOAT_CROSSING.get() ? "вкл." : "выкл.")); }
    private static Component boatClutchLabel() { return Component.literal("Лодка при падении: " + (OpenRouterConfig.BOAT_CLUTCH.get() ? "вкл." : "выкл.")); }
    private static Component gateLabel() { return Component.literal("Калитки по пути: " + (OpenRouterConfig.FENCE_GATES.get() ? "вкл." : "выкл.")); }
    private static Component critJumpLabel() { return Component.literal("Олег бьёт критами (прыжок): " + (OpenRouterConfig.CRIT_JUMP.get() ? "вкл." : "выкл.")); }
    private static Component swordSweepLabel() { return Component.literal("Олег бьёт мечом с размахом: " + (OpenRouterConfig.SWORD_SWEEP.get() ? "вкл." : "выкл.")); }
    private static Component columnDescentLabel() { return Component.literal("Слезает со столба: " + (OpenRouterConfig.COLUMN_DESCENT.get() ? "вкл." : "выкл.")); }
    private static Component ownShieldLabel() { return Component.literal("Свой щит в левой руке: " + (OpenRouterConfig.OWN_SHIELD.get() ? "вкл." : "выкл.")); }
    private static Component extinguishLabel() { return Component.literal("Тушится сам: " + (OpenRouterConfig.SELF_EXTINGUISH.get() ? "вкл." : "выкл.")); }
    private static Component lavaBridgeLabel() { return Component.literal("Мостик через лаву: " + (OpenRouterConfig.LAVA_BRIDGE.get() ? "вкл." : "выкл.")); }
    private static Component digThroughLabel() { return Component.literal("Пробивать проход: " + (OpenRouterConfig.DIG_THROUGH.get() ? "вкл." : "выкл.")); }
    private static Component creeperWallLabel() { return Component.literal("Стенка от крипера: " + (OpenRouterConfig.CREEPER_WALL.get() ? "вкл." : "выкл.")); }
    private static Component highGroundLabel() { return Component.literal("Столбик против толпы зомби: " + (OpenRouterConfig.HIGH_GROUND.get() ? "вкл." : "выкл.")); }
    private static Component deathPlacesLabel() {
        return Component.literal("Места смерти игрока: " + (OpenRouterConfig.PLAYER_DEATH_PLACES.get() ? "вкл." : "выкл."));
    }
    private static Component caveExitLabel() { return Component.literal("Выход из пещеры: " + (OpenRouterConfig.CAVE_EXIT.get() ? "вкл." : "выкл.")); }
    private static Component landscapeLabel() { return Component.literal("Понимание ландшафта: " + (OpenRouterConfig.LANDSCAPE_UNDERSTANDING.get() ? "вкл." : "выкл.")); }
    private static Component campfireLabel() { return Component.literal("Олег играет у костра: " + (OpenRouterConfig.PLAYS_BY_THE_FIRE.get() ? "вкл." : "выкл.")); }
    private static Component insistLabel() { return Component.literal("Гитара по настоянию, хоть монстры рядом: " + (OpenRouterConfig.GUITAR_ON_INSIST.get() ? "вкл." : "выкл.")); }
    private static Component urgentLabel() { return Component.literal("Срочный приказ откладывает работу: " + (OpenRouterConfig.URGENT_ORDER.get() ? "вкл." : "выкл.")); }
    private static Component boatRideLabel() { return Component.literal("Лодка с игроком: " + (OpenRouterConfig.BOAT_RIDE.get() ? "вкл." : "выкл.")); }
    private static Component autonomyLabel(boolean on) {
        return Component.literal("Самостоятельность (порядок и запас): " + (on ? "вкл." : "выкл."));
    }
    private Component damageNumbersLabel() { return Component.literal("Цифры урона над Олегом: " + (OpenRouterConfig.DAMAGE_NUMBERS.get() ? "вкл." : "выкл.")); }
    private static Component sampleOrderLabel() { return Component.literal("Принести по образцу: " + (OpenRouterConfig.SAMPLE_ORDER.get() ? "вкл." : "выкл.")); }
    private static Component breakTargetLabel() { return Component.literal("Копать блок под прицелом: " + (OpenRouterConfig.BREAK_TARGET.get() ? "вкл." : "выкл.")); }
    private Component pickUpLabel() { return Component.literal("Подбирать лежащее рядом: " + (OpenRouterConfig.PICK_UP_NEARBY.get() ? "вкл." : "выкл.")); }
    private Component markersLabel() { return Component.literal("Метки на карте: " + (OpenRouterConfig.MARKERS.get() ? "вкл." : "выкл.")); }
    private static Component chatInputHistoryLabel() {
        return Component.literal("История ввода в чате: " + (OpenRouterConfig.CHAT_INPUT_HISTORY.get() ? "вкл." : "выкл."));
    }
    private Component speechLabel() { return Component.literal("Самостоятельные реплики: " + (OpenRouterConfig.AUTONOMOUS_SPEECH.get() ? "вкл." : "выкл.")); }
    private Component chunksLabel() { return Component.literal("Работа вдали от игрока: " + (OpenRouterConfig.CHUNK_LOADING.get() ? "вкл." : "выкл.")); }
    private Component markerLabel() { return Component.literal("Контур Олега и метка вдали (клавиша G): " + (OpenRouterConfig.COMPANION_MARKER.get() ? "вкл." : "выкл.")); }
    private static net.neoforged.neoforge.common.ModConfigSpec.BooleanValue localVoiceSetting() {
        return MacOsVoice.macos() ? OpenRouterConfig.MACOS_VOICE : OpenRouterConfig.WINDOWS_VOICE;
    }
    private static Component openRouterMicrophoneLabel() { return Component.literal("Микрофон через OpenRouter: " + (OpenRouterConfig.OPENROUTER_MICROPHONE.get() ? "вкл." : "выкл.")); }
    private Component windowsVoiceLabel() { return Component.literal("Голос " + (MacOsVoice.macos() ? "macOS" : "Windows") + " без ключа: " + (localVoiceSetting().get() ? "вкл." : "выкл.")); }
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 18, 0xFFFFFF);
        graphics.drawCenteredString(font, "Свои темы и редкие реплики об обстановке идут на сервер модели и в Inworld.", width / 2, height - 64, 0xB8C3D1);
    }
    @Override public void onClose() { minecraft.setScreen(parent); }

    /** A row with a number field in place of a button that cycled ready values (idea NUMIN, #105). */
    private void numberRow(int left, String label, net.neoforged.neoforge.common.ModConfigSpec.IntValue setting, String tooltip, Runnable saved) {
        var row = addRenderableWidget(new CompanionNumberRow(font, left, ROW_WIDTH, ROW_HEIGHT, label, setting, tooltip, saved));
        addRenderableWidget(row.field);
    }

    private static final int ROW_WIDTH = CompanionSwitchLayout.ROW_WIDTH, ROW_HEIGHT = CompanionSwitchLayout.ROW_HEIGHT;
    /** The page of switches shown when they do not all fit above the note. */
    private int page;
    /**
     * The switches, every button as wide as a row, stand one under another in the order they were added: from the
     * usual top and 30 apart while there is room, higher up and closer (down to touching) when they would reach the
     * note. So a switch added anywhere in init needs no place of its own, and the first row opens the model
     * screen, leaving about four switch rows at a GUI height of 240.
     * More than fit 24 apart go on pages, turned by a button beside «Назад»: a small GUI shows fewer rows at a time but
     * every switch stays reachable, and the button names the page it opens.
     */
    private void fitRows(int top) {
        var all = children().stream().filter(child -> child instanceof AbstractWidget widget && widget.getWidth() == ROW_WIDTH)
                .map(AbstractWidget.class::cast).toList();
        int perPage = CompanionSwitchLayout.perPage(height), pages = CompanionSwitchLayout.pages(all.size(), height);
        var rows = all;
        if (all.size() > perPage) {
            int shown = page % pages, from = CompanionSwitchLayout.firstRow(all.size(), height, shown),
                    onPage = CompanionSwitchLayout.rowsOnPage(all.size(), height, shown);
            rows = all.subList(from, from + onPage);
            for (AbstractWidget row : all) row.visible = rows.contains(row);
            addRenderableWidget(Button.builder(Component.literal("Ещё (" + (shown + 1) + "/" + pages + ")"), b -> {
                page = shown + 1; rebuildWidgets();
            }).bounds(width / 2 + 54, height - 35, 100, 20).build());
        }
        int step = CompanionSwitchLayout.step(height, rows.size());
        int y = CompanionSwitchLayout.firstY(top, height, rows.size());
        for (AbstractWidget row : rows) { row.setY(y); y += step; }
        for (AbstractWidget row : all) if (row instanceof CompanionNumberRow number) number.follow();
    }
}
