# Скрипты AI-Companion

Точки входа запускаются из корня репозитория: в PowerShell — `.\\scripts\\имя.ps1`, в bash — `./scripts/имя.sh` или `bash scripts/имя.sh`.
Каждая проверка имеет одну документированную точку входа; пары `*.ps1` + `*.sh` — это одна и та же проверка для Windows и Linux/macOS с одинаковыми условиями.

## Быстрые проверки GameTest

| Точка входа | Назначение |
| --- | --- |
| `verify-fast.ps1` / `verify-fast.sh` | Парная проверка: все GameTest без трёх длинных сценариев `endurance`, в нескольких процессах-шардах; параметры `-Shards`/`--shards`, `-Repetitions`, `-Force`/`--force`, `-DryRun`/`--dry-run`; итог в `build/diagnostics/fast-summary.json` |
| `verify-scenarios.ps1` | Полный набор GameTest с итоговым JSON |
| `verify-endurance.ps1` | Длинные сценарии (`-Arena Forest`, `Cave`, `Reload` или `-CriticalOnly`) |
| `verify-agenda.ps1` / `verify-agenda-restart.ps1` | Долгая цель: движок, этапы и фразы; отдельно перезапуск сервера (prepare, resume, verify) |
| `verify-goals.ps1` / `verify-goal-restart.ps1` | Сохраняемая цель; отдельно её перезапуск |
| `verify-banter-tools.ps1` | Самостоятельные реплики, характер, темы и обработка команд |
| `verify-quiet-work.ps1` | Тихая работа, речь и восстановление поручений |
| `verify-tasks.ps1` | Очередь задач и восстановление плана |
| `verify-loose.ps1` | Сыпучие блоки, кремень, стекло, огниво |
| `verify-diamond-mine.ps1` | Алмазная шахта и цель `find_diamonds` |
| `verify-mine-restart.ps1` | Шахта при перезапуске сервера (prepare, resume, verify) |
| `verify-mine-world.ps1` | Шахта в обычном мире: серия по трём сидам `-Seeds` (по умолчанию `20261031,314159,7`), 13 сценариев на сид, зачёт 36/36 (12 на сид, `deepdark` исключён); `-Scenarios`/`-Seed` — диагностический прогон без GREEN серии |
| `verify-mine-world-retries.ps1` | Повторы упавших пар «сид и сценарий» на ветке и базе: `-BranchCommit`, `-BaseCommit`, `-Seeds`, `-Scenarios`, `-Repetitions 8`; зачёт требует 8 засчитанных прогонов и не меньше 6 проходов на каждой стороне, меньше 8 повторов — диагностика без зачёта; из `-SummaryPath` берутся не больше трёх упавших пар; JSON и таблица для PR; временный каталог worktree не переиспользуется, удаляются только свои worktree, при ошибке путь остаётся в диагностике |
| `verify-furnace-restart.ps1` | Плавка при перезапуске сервера (prepare, resume, verify) |
| `verify-memory.ps1` | Память, отношения и события; сначала `memory-budget.ps1`, затем фокусный прогон (и `-Full`/`-Banter` по флагам) |
| `verify-memory-live.ps1` | Живое сжатие памяти через OpenRouter; платный, только с `-AllowPaidRequests` |
| `verify-openai-responses-live.ps1` | Прямой OpenAI Responses в клиенте; платный, только с `-AllowPaidRequests` |

## Клиентские и экранные проверки

| Точка входа | Назначение |
| --- | --- |
| `verify-face-animation.ps1` | Анимация лица в настоящем клиенте, снимки |
| `verify-mood-panel.ps1` | Полоска настроения в клиенте, снимки |
| `verify-task-ui.ps1` | Экран задач, снимки |
| `verify-home-terrain.ps1` | Дом и память о сундуках/печах на настоящем рельефе, настоящий клиент, `-Seeds`, `-TimeoutMinutes` |
| `verify-chat-voice.ps1` | Голосовой чат в клиенте (локальный зонд) |
| `verify-voice-stop.ps1` | Остановка озвучки в клиенте (локальный зонд) |
| `verify-jokes-client.sh` | Анекдоты в клиенте (Linux/macOS, `JOKE_CLIENT_PROBE_PASSED`) |
| `verify-jokes.sh` | Полный набор анекдотов (Linux/macOS) |

## Статические проверки, бюджеты и разбор вывода

| Точка входа | Назначение |
| --- | --- |
| `switch-check.ps1` / `switch-check.sh` | Парная проверка: `switch` по enum проекта перечисляет все константы и не имеет `default`; запускает `SwitchCheck.java` |
| `memory-budget.ps1` | Бюджет 800 строк на `entity/*.java` и лимиты исключений из `scripts/memory-budget.ps1` |
| `test-budget.sh` | Гейт бюджета тестов: `--class-share`, `--require-new-gametest`, `--pool`; пороги из `gradle.properties` |
| `test-budget-tests.sh` | Тесты `test-budget.sh` на временных репозиториях |
| `test-budget-java.py` | Общий разбор Java-исходников для `test-budget.sh` (поиск `@GameTest`) |
| `check-gametest-attempt.py` | Разбор одной попытки GameTest из stdin: итог, имена упавших тестов, `--report` с отфильтрованными строками для артефакта |
| `check-gametest-attempt-tests.py` | Модульные тесты `check-gametest-attempt.py` |
| `check-clear-changes-requested-tests.js` | Тесты воркфлоу `clear-changes-requested.yml` |
| `verify-mine-world-retries-tests.py` | Тесты безопасности каталогов и worktree `verify-mine-world-retries.ps1` (нужен `pwsh` и `git`) |

## Библиотеки и вспомогательные инструменты

| Файл | Назначение |
| --- | --- |
| `GameTestRun.ps1` | Общая библиотека PowerShell: выбор тестов свойствами Gradle, сводка и разбор лога; подключается точечно из `verify-*.ps1` |
| `SwitchCheck.java` | Исходник проверки `switch` по enum (компилируется и запускается `switch-check.*`) |
| `HotSwap.java` | Загрузка изменённых классов в живой клиент через JDWP (`java scripts/HotSwap.java 5005 resume` и путь к `.class`) |

## Зонды и профилирование

| Путь | Назначение |
| --- | --- |
| `chat-voice/CompanionChatVoiceProbe.java`, `chat-voice/probe.init.gradle` | Зонд голосового чата; запускается `verify-chat-voice.ps1` |
| `voice-stop/CompanionVoiceStopProbe.java`, `voice-stop/probe.init.gradle` | Зонд остановки озвучки; запускается `verify-voice-stop.ps1` |
| `performance/compare.py`, `performance/test_compare.py`, `performance/PerformanceProbe.java`, `performance/README.md` | Сравнение производительности двух ревизий; отдельное руководство — `performance/README.md` |

## Правила для новых скриптов

- Проверка GameTest не меняет исходники: выбор передаётся свойствами Gradle (`gameTestClasses`, `gameTestMethods`, `gameTestSkipMethods`, `gameTestDirectory`, `gameTestRepeat`).
- Платформенная пара оформляется как `имя.ps1` + `имя.sh` с одинаковыми условиями и одной строкой в таблице выше; отдельная новая точка входа не заменяет существующую пару.
- Отчёты и журналы складываются в `build/diagnostics/`; полные игровые журналы не публикуются.
