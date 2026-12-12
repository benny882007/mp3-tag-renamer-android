# Дорожная карта — MP3 Tag Renamer for Android

Последнее обновление: 2026-12-12

## Цель бета-релиза

Рабочее Android-приложение для локального чтения ID3v1/ID3v2, редактирования поддерживаемых полей, построения имён по шаблонам и безопасного переименования MP3 через SAF. Бета не должна терять неизвестные кадры или аудиоданные, молча заменять символы, перезаписывать файлы без подтверждения либо зависеть от сети.

## Правила выполнения

- Рабочая ветка: `feature/android-skeleton`. `main` не изменять и не сливать без отдельного указания.
- Перед каждой серией изменений проверять актуальный HEAD и CI; не работать по устаревшему SHA.
- Сначала устранять дефекты существующего ядра, затем добавлять зависящие от него функции.
- Не менять публичные контракты без проверки всех usages и тестов.
- Любая оптимизация должна сохранять поведение и сопровождаться тестом/измерением; не добавлять абстракции без практической необходимости.
- После каждого логически цельного изменения запускать CI; не делать следующий push, пока текущая проверка не завершилась.
- Не считать cancelled/pending runs успешными. При failure читать конкретный лог и исправлять причину, а не ослаблять тест.
- Вести эту дорожную карту и журнал фактических результатов. Не отмечать пункт выполненным до проверки.
- Секреты, пользовательские ключи и реальные музыкальные файлы не помещать в Git/логи.
- Онлайн-обогащение (MusicBrainz/AcoustID) не блокирует offline-first beta и не должно включаться без отдельного согласия пользователя.

## Текущее состояние

- [x] Android multi-module skeleton, Compose entry screen и Android CI.
- [x] Независимые ID3v1 trailer locator/parser/reader.
- [x] ID3v2.2/2.3/2.4 structural scanner с frame offsets, sizes, flags, order, version-specific extended headers и bounded reads.
- [x] ID3v2.3 tag-level и ID3v2.4 tag-level/frame-level unsynchronisation; логические и физические границы кадров учитываются раздельно.
- [x] Strict ID3v2 text decoder и bounded text-frame reader; TXX/TXXX отдельно; version-specific termination; per-frame diagnostics.
- [x] Независимые ID3v1/ID3v2 outcomes, структурный APEv2 scanner и отдельный `MetadataResolver` с проверенной политикой precedence; raw outcomes не мутируются.
- [x] Общий `RandomAccessByteSource` и SAF-backed seekable channel source.
- [x] Базовые unit tests и CI tasks для app assemble, domain и metadata.
- [x] Raw unknown-frame range regression: fixture helper для ID3v2.4 исправлен на synchsafe frame size; CI #129 прошёл успешно.
- [x] Базовый пользовательский поток выбора отдельных MP3/SAF-папки, потокового обхода дерева, чтения ID3-метаданных, отображения девяти полей и выбора legacy charset подключён; пакетное чтение дерева поддерживает progress/cancellation и хранит preview не более 50 результатов. Проверено CI #207 и #208; реальные SAF providers/устройства ещё не проверены.
- [x] Чистый парсер/renderer шаблонов имён добавлен в `core:templates`; синтаксис и поведение описаны в ADR-0004.
- [x] UI preview и Unicode-safe filename sanitization; Compose preview первых 50 файлов и diagnostics подтверждены CI #260.\n- [ ] Transliteration engine, профили шаблонов, запись ID3 и безопасное batch rename ещё не реализованы.
- [ ] Локальная сборка/проверка на физическом Android устройстве и SD-карте не подтверждена.
- [x] Добавлен device-side диагностический тест системного ICU: фиксирует API/устройство/ICU version, доступные IDs, выходы по русскому/немецкому/японскому/английскому корпусу и batch timing/heap/GC. CI компилирует androidTest APK; фактические измерения требуют запуска на API 35/37.

## Зафиксированный стек (2026-12-08)

| Компонент | Значение | Основание / статус |
|---|---|---|
| Android Gradle Plugin | 9.5.0 | Текущая конфигурация повторно прошла CI #141 |
| Gradle | 9.6.0 | Wrapper, checksum дистрибутива и проверка JAR до первого запуска подтверждены CI #148 |
| Kotlin Gradle Plugin / Compose Compiler plugin | 2.4.10 | Текущая конфигурация повторно прошла CI #141 |
| JDK | 17 | Требование Android Gradle Plugin 9.x |
| Android SDK | compileSdk 37, minor 1; Build Tools 37.0.0 | AGP 9.5 поддерживает API 37 |
| App API | minSdk 35 (Android 15+), targetSdk 36 | Целевой минимум приложения; compileSdk 37 используется для сборки и проверки Android 17 API |
| Compose BOM | 2026.12.00 | Текущий stable BOM по документации Compose |
| Activity Compose | 1.13.0 | Зафиксировано в version catalog |
| JUnit | 4.13.2 | Текущий unit-test runner |
| Kotlin Coroutines Android | 1.11.0 | Добавлена для IO-dispatching и cancellation в SAF repository; сборка и `:core:storage:testDebugUnitTest` подтверждены CI #153 |

Версии зависимостей Compose UI/Material3 управляются BOM, поэтому отдельные версии им не задаются. Проба AGP 9.6.0 + Kotlin 2.4.20 + Gradle 9.8.2 была отменена: CI #131 не смог разрешить plugin marker `com.android.application:9.6.0`. Эти версии не считаются установленными или совместимыми в проекте. Конфигурация возвращена к последнему успешно проверенному набору; дальнейшее обновление — отдельная задача с обязательным CI и проверкой доступности артефактов.

## Этап 1. Стабилизация и оптимизация существующего ядра

**Цель:** сделать уже написанное компактным, предсказуемым, проверяемым и готовым к расширению.

- [x] Получить успешный CI после исправления v2.4 test fixture; CI #129 прошёл, включая регрессионный тест unknown-frame raw range.
- [x] Проверить scanner boundaries, synchsafe arithmetic, overflow, truncated header/payload, frame count cap, padding, version-specific header flags и reserved frame flags для v2.2/v2.3/v2.4; regression tests `Id3RawTagScannerTest` проходят CI #149.
- [x] Проверить raw layout contract: offsets относятся к исходному source; lifetime source документирован; неизвестные/нетекстовые кадры остаются доступными без eager allocation. Подтверждено тестами source ownership и raw unknown-frame range.
- [x] Проверить frame flags: разрешённые status/format bits сохраняются в raw layout, reserved bits отклоняются, transformed payload не декодируется как обычный текст; scanner/reader tests проходят CI #149.
- [x] Проверить text reader: лимит payload до чтения/allocation; пустой payload vs encoding-only empty value; неизвестные T* IDs всех поддержанных версий без чтения payload; TXX/TXXX description/value включая пустые значения; дубликаты и исходный порядок; TCON декодируется без потери raw значений, стандартизованные genre references нормализуются только в resolver; compression/encryption/grouping fail-closed. Дополнительные стандартные IDs TCR (v2.2), TMOO и TSST (v2.4) добавлены. Тесты подтверждены CI #175, #176, #178 и #255.
- [x] Проверить ID3v1 locator на APEv2/Lyrics3v2, malformed layouts, канонический EOF trailer и нестандартный trailer ordering; excessive APEv2 item count ограничен до обхода.
- [x] Реализовать и проверить ID3v2.3/v2.4 extended headers; CRC values не валидируются и не пересчитываются.
- [x] Реализовать bounded streaming unsynchronisation reader, ID3v2.3 tag-level scanner и ID3v2.4 tag/frame-level decoding; compression/encryption остаются fail-closed. CI #255 прошёл.
- [x] Проверить классификацию `SecurityException → AccessDenied`, `EOFException → UnexpectedEndOfSource`, `UnsupportedRandomAccessException`/явного `UnsupportedOperationException → UnsupportedRandomAccess`, прочих `IOException → IoError`. Подтверждено тестами и CI #179. Структурные `Unsupported/Rejected` outcomes изолированы по тегам; operation-level I/O failure не выдаёт потенциально неполный `Success`.
- [x] Согласовать пакетное чтение выбранных файлов и папки: ошибка отдельного файла превращается в его `Failure`-строку, следующие файлы читаются дальше; cancellation не поглощается. CI #255.
- [x] Общий `UnsupportedRandomAccessException` перенесён в `core:metadata`; reader распознаёт его до общего IOException, storage не требует обратной зависимости.
- [x] Проверить прямые зависимости по исходным imports и удалить неиспользуемые Compose artifacts `ui-graphics` и `ui-tooling-preview`; Jaudiotagger ранее удалён. Оставить `ui-tooling` только в `debugImplementation`.
- [x] Сохранить полный resolved dependency graph для debug/release compile/runtime и debug unit-test compile/runtime всех четырёх Android-модулей, а также build environments; 24 графа и 5 build-environment отчётов сформированы и загружены артефактом CI #185 (run `48228783540`, commit `0575319`).
- [x] Выполнить dependency/license audit через CycloneDX SBOM и ручную проверку исключений: 101 уникальная внешняя координата в четырёх release runtime-графах имеет SPDX license ID; 143 координаты в unit-test runtime-графах имеют лицензионные сведения; build-only/test-only custom licenses, dual-license JNA, внутренние project placeholders и metadata-unresolved CycloneDX plugin entries классифицированы. Подробности и upstream sources — `docs/DEPENDENCY_AUDIT.md`; CI #186 (run `48230210566`, commit `7ff43d1`) успешно прошёл.
- [x] Проверить границы API модулей: `core:domain` не импортирует Android API; `core:metadata` использует только Java/Kotlin API и `core:domain`, без Android Uri; Android-зависимости сосредоточены в `core:storage`.
- [x] Оценить перевод `core:domain` на Kotlin/JVM: исходники и тесты не используют Android API, но миграция отложена — при текущем KGP 2.4.10 официальная таблица полностью поддерживаемой совместимости не включает AGP 9.5.0 / Gradle 9.6.0; потенциальный выигрыш пока не обоснован измерениями. Не менять plugin stack только ради этого.
- [x] Единый version catalog используется для AGP, Kotlin/Compose Compiler, Compose BOM, Activity Compose и JUnit; неиспользуемая Jaudiotagger dependency удалена.
- [x] Добавить Gradle Wrapper с проверенной distribution checksum; перевести CI на `./gradlew`; проверка JAR до первого запуска подтверждена CI #148.
- [x] Добавить бинарные tag-only fixtures и краткую матрицу supported/unsupported ID3 features; v2.2/v2.3/v2.4 text frames, opaque frame raw range, ID3v1.0/v1.1 проверены unit tests; полный CI #183 (run `48224134965`, attempt 2, commit `0ec55fb`) успешно прошёл.
- [x] Синхронизировать README и TECHNICAL_RESEARCH с текущим кодом, CI #179, фактическими minSdk и статусом Jaudiotagger (исторический кандидат, не используется).

**Критерий выхода:** CI зелёный; все metadata tests проходят; нет неиспользуемой runtime-зависимости; raw layout и source lifetime понятны; wrapper воспроизводит CI сборку.

## Этап 2. SAF и жизненный цикл файлов

**Цель:** реальное чтение файлов из системного picker и каталогов, включая SD-карты.

- [x] Реализовать выбор одного/нескольких MP3 через `OpenMultipleDocuments` и дерева через `OpenDocumentTree`; выбранная папка сканируется через `SafDocumentRepository`. APK build и app/core unit tests подтверждены CI #192.
- [x] Реализовать `takePersistableUriPermission(READ)`, сохранение URI в `SharedPreferences` и восстановление выбора при создании экрана; при замене выбора освобождать больше не используемые grants. `SafSelectionStore` covered by app unit tests in CI #192.
- [ ] Проверить, что реальные DocumentsProviders выдают persistable grants и что доступ переживает process death/restart на физическом устройстве.
- [x] Начальная реализация `DocumentRepository` в `core:storage`: рекурсивное перечисление SAF tree, MP3 extension/MIME filter, rename capability и возврат URI от `renameDocument`; компиляция подтверждена CI #151.
- [x] Покрыть `DocumentRepository` Robolectric `DocumentsProvider`: рекурсивный обход и фильтр, недоступный вложенный каталог (fail-closed), цикл каталогов, provider-updated URI/имя, ошибка rename и cancellation/cursor cleanup. Подтверждено CI #172–#173 и #189.
- [ ] Проверить поведение разных реальных providers на устройстве: Downloads, внутреннее хранилище, SD-карта, pipe/non-seekable descriptor и нестандартные flags. Robolectric не моделирует надёжно pipe seekability.
- [x] Robolectric test подтвердил открытие SAF file descriptor в read-only mode, size и random-range reads, а также закрытие descriptor при `source.close()`; CI #189.
- [x] Проверить rename capability и входные данные: provider без `FLAG_SUPPORTS_RENAME` не вызывается; пустые имена, `.`, `..`, `/`, `\\` и NUL отклоняются до обращения к provider; `SecurityException` и `UnsupportedOperationException` классифицируются отдельно. Подтверждено CI #190.
- [ ] Проверить реальные provider capabilities: seekable vs pipe descriptors, size, read-only, rename, delete/create; не считать все SAF providers одинаковыми.
- [x] Проверить раздельную классификацию SecurityException и неподдерживаемого seekability при открытии SAF source; platform-independent probe tests проходят CI #141. Реальный SAF provider/device test остаётся отдельной задачей.
- [x] Базовое рекурсивное перечисление SAF tree с visited-ID guard, `Dispatchers.IO` и cancellation checks между запросами/строками; compilation подтверждена CI #151.
- [x] Проверить доставку `CancellationSignal` при отмене активного `ContentResolver.query`: Robolectric tests блокирующего `ContentProvider` подтвердили вызов cancel listener для Bundle-overload (API 35, CI #168) и legacy-overload (API 25, CI #171). Это не доказывает принудительное прерывание произвольного `DocumentsProvider.queryChildDocuments` и не заменяет device tests.
- [x] Проверить поздний возврат cursor после отмены: тест generic `ContentProvider` и отдельный тест настоящего `DocumentsProvider` подтвердили закрытие cursor после возврата из неотменяемого синхронного query; CI #169 и #170 прошли. Сам блокирующий `queryChildDocuments()` остаётся заблокированным до освобождения provider — `CancellationSignal` не может принудительно прервать этот вызов.
- [x] Зафиксировать fail-closed поведение SAF listing: ошибка чтения вложенного каталога прерывает весь обход, частичный список не выдаётся как полный; Robolectric regression test подтверждён CI #172. Это не гарантирует принудительное прерывание блокирующего provider-вызова (см. тесты cancellation выше).
- [x] Проверить циклические ссылки SAF-каталогов: regression test создаёт цикл `root → loop → root`; обход завершается без повторного запроса уже посещённого каталога. Подтверждено CI #173.
- [ ] Оценить дублирующиеся ссылки на каталоги и повторные MP3 URI от нестандартных providers до введения дедупликации: текущий `visited` не допускает повторного обхода каталога, но очередь может временно содержать повторные ID; семантика дубликатов файлов пока не определена. Не менять алгоритм без измеримого выигрыша и теста.
- [x] Ограничить UI preview первыми 50 документами и хранить общий count отдельно; Compose state не удерживает весь результат сканирования. `SafDocumentRepository` пока возвращает полный `List<Mp3Document>`; Flow/paging отложены до измерений и требований сортировки, выбора и batch-операций.
- [x] Добавить отмену SAF folder scan в UI через `Job.cancel()`; во время сканирования блокируется смена выбранного дерева. Ограничение provider API сохраняется: синхронный `DocumentsProvider.queryChildDocuments()` может не прерваться до возврата из provider.
- [ ] Не держать открытыми descriptors для всей коллекции; закрывать source через `use` на границе операции.
- [ ] Разделить ошибки доступа, исчезнувшего документа, неподдерживаемого random access, I/O и повреждённого файла.
- [ ] Выполнить физические device/provider проверки по `docs/SAF_DEVICE_TEST_MATRIX.md`: Downloads, internal storage, SD-card, persistable grants после restart, seekable/non-seekable descriptors и rename capabilities.

**Критерий выхода:** пользователь выбирает файлы/папку, видит список, может отменить сканирование; приложение не падает на недоступном или нестандартном документе.

## Этап 3. Полная модель метаданных и чтение коллекции

### Решение по постраничной обработке коллекций

- Индексировать найденные документы в локальной SQLite-таблице: идентификатор прохода, порядковый номер, URI, display name и доступность rename. Не сохранять открытые descriptors.
- Публиковать новый индекс только после успешного полного обхода. Отменённый/неудачный обход не должен подменять последний завершённый индекс; незавершённые проходы очищать при следующем запуске.
- Загружать метаданные лениво только для текущей страницы (начальный размер 50). В Compose держать только текущую страницу; при переходе назад/вперёд читать соответствующие URI из индекса и заново загружать их метаданные.
- Не сериализовать `AudioMetadata` в БД на первом этапе: это дублировало бы доменную модель и создавало отдельную схему миграций для состояний полей и provenance. В БД хранится только компактный индекс URI; результат чтения живёт в ограниченном page-state.
- Изменение charset override перечитывает текущую страницу; переходы страниц и отмена должны быть coroutine-aware. Ошибка одного файла отображается в его строке и не должна скрывать остальные элементы страницы.
- Инварианты: память UI ограничена размером страницы; descriptors закрываются в рамках чтения каждого файла; полный обход не держит все `Mp3Document` в памяти; предыдущие страницы доступны без повторного обхода дерева.


**Цель:** превратить независимые raw outcomes в UI-ready значения без потери происхождения.

- [x] Определить `MetadataFieldState`: `Absent`, `Empty`, `Decoded` (сохраняет multi-values), `Invalid`, `Unsupported`, `AmbiguousLegacy`; добавить provenance (`Id3Version`, byte offset, frame ID/index, charset) и alternatives для конфликтующих источников. Реализовано в `core:domain`, тесты CI #196.
- [x] Реализовать `MetadataResolver` отдельно от readers; raw outcomes остаются неизменными.
- [x] Зафиксировать default precedence: ID3v2 выше ID3v1; первый usable candidate побеждает; `Empty` блокирует fallback; `Invalid`/`Unsupported` остаются alternatives и позволяют fallback; дубликаты сохраняют порядок; ID3v2.4 `TDRC` выше `TYER`.
- [x] Сопоставить artist, title, album, album_artist, track, disc, year, genre и composer; multi-values и alternatives сохраняются. ID3v1 genre names resolved by catalog; TCON genre references normalised by version; unknown values remain unchanged; unknown frames remain in raw outcomes.
- [x] Добавить ID3v1 genre catalog: 0–79 standard, 80–147 Winamp extensions, 148–191 later legacy extensions; 192–254 остаются числовыми, 255 означает отсутствие жанра. Источники: ID3.org и FFmpeg; CI #199.
- [x] Заполнять `MetadataSource.charsetName` для успешно декодированных ID3v2 кадров по encoding byte: ISO-8859-1, UTF-16BE/LE (по BOM), UTF-16BE и UTF-8. Unsupported/invalid encoding не получает выдуманное имя. CI #198.
- [x] Создать `SafMetadataReadService`: открывает `SafRandomAccessByteSource`, читает через `Mp3MetadataReader`, закрывает source через `use`, возвращает raw result и resolved `AudioMetadata`; ошибки открытия/чтения классифицируются. App tests проверяют close on success/failure; CI #200.
- [x] Подключить `SafMetadataReadService` к выбранным SAF-файлам: показывать title/artist/album/albumArtist/track/disc/year/genre/composer, состояния поля, альтернативы и provenance; ошибки чтения показываются отдельно. CI #201.
- [x] Для выбранных файлов читать последовательно в IO dispatcher, показывать progress и поддерживать cancellation; каждый SAF source закрывается сервисом до перехода к следующему файлу.
- [x] Подключить batch metadata reading для всего выбранного дерева; progress/cancellation работают, UI удерживает только первые 50 результатов. Полноценная навигация по остальным результатам (paging/Flow) остаётся отдельной задачей. CI #207/#208.
- [x] Перевести folder scan на `forEachMp3`: считать документы потоково и удерживать только preview до 50 элементов, не создавать полный список в памяти. CI #208.
- [x] Добавить `LegacyCharsetSettingsStore`: profile default и per-file override хранятся отдельно, per-file override имеет приоритет; null наследует профиль, null профиль оставляет ISO-8859-1 default. Тесты проверяют persistence, precedence, clearing и отказ неизвестной charset; CI #202.
- [x] Подключить UI selectors для profile default и per-file override. Выбранные настройки применяются при следующем запуске чтения; после изменения экран явно просит перечитать файлы. CI #203.
- [x] Для ID3v2 сохранить совместимость стандартных encoding bytes и diagnostics; legacy charset selection остаётся изолированным от ID3v2 и применяется только к ID3v1. Reader-level tests проверяют unsupported encoding bytes 2/3/4 с точной диагностикой для ID3v2.2/2.3/2.4; CI #224.
- [ ] Добавить paging/batched state для больших коллекций; сейчас чтение идёт последовательно, progress/cancellation поддерживаются, UI preview ограничен 50 файлами.
- [x] Проверить mixed encoding в одном файле, Unicode (Cyrillic, Latin, CJK, RTL, combining marks, emoji) и malformed sequences. Покрыто decoder UTF-8/UTF-16 BOM матрицей и reader regression tests для независимых UTF-8/UTF-16LE/ISO-8859-1 кадров в одном ID3v2.4 теге; malformed кадр не мешает чтению следующего. Тесты `decodesUnicodeScriptAndCombiningMarkMatrixAsUtf8ForV24`, `decodesUnicodeScriptAndSupplementaryCharacterMatrixWithUtf16Bom`, `decodesEachV24TextFrameUsingItsOwnEncoding`, `reportsMalformedTextEncodingWithoutLosingOtherFrames`; CI #224.

**Критерий выхода:** список MP3 отображает понятные значения и диагностику; выбор charset не меняет файл; precedence прозрачен и тестируется.

## Этап 4. Конструктор имён и офлайн-транслитерация

**Цель:** предсказуемо строить имя без изменения исходных тегов.

- [x] Парсер шаблонов для `{artist}`, `{title}`, `{album}`, `{album_artist}`, `{track}`, `{disc}`, `{year}`, `{genre}`, `{composer}`; неизвестные поля и некорректный синтаксис отклоняются.
- [x] Условные секции `[ ... ]` включаются только если все содержащиеся поля доступны; вложенные секции отклоняются.
- [x] Форматирование `{track:02}`/`{disc:02}`: нули добавляются к ведущему числу, суффикс `/total` сохраняется; неподходящие значения не изменяются и сопровождаются diagnostic.
- [x] Renderer использует выбранный MetadataFieldState: multi-values сохраняет порядок; AmbiguousLegacy выводит verbatim с warning; Absent/Empty/Invalid/Unsupported считаются отсутствующими; sanitization/transliteration не выполняются внутри renderer.
- [ ] Режим «как есть» и отдельный режим transliteration; исходные ID3 значения остаются неизменными.
- [x] Проверить ограничения ICU на Android и упаковку ICU4J 79.1: platform `android.icu.text.Transliterator` доступен только с API 29; Android ICU version и IDs зависят от версии ОС; полный `icu4j:79.1` JAR — 14.6 MB. См. ADR-0006.
- [ ] Проверить системный `android.icu.text.Transliterator` на API 35 и API 37: доступные IDs, фактические результаты для русского/немецкого/японского/английского, создание экземпляра, warm throughput, heap delta и GC. Android 17 — основная среда измерений.
- [ ] Зафиксировать проверенные IDs отдельно для API 35 и API 37; не считать `Any-Latin` корректной японской романизацией без тестов кандзи. Неизвестные/непрочитанные фрагменты не удалять.
- [ ] Пользовательские исключения/ручная корректировка результата; явно различать транслитерацию и перевод.
- [x] Unicode-safe sanitization, явная NFC/NFD policy (по умолчанию сохранять исходную последовательность), provider-supplied UTF-8 byte limit и code-point-safe truncation.
- [x] Реализовать отдельный filename sanitizer: path separators/NUL/control characters заменяются с diagnostics; Unicode normalization выбирается явно и по умолчанию сохраняется; UTF-8 byte limit задаётся вызывающей стороной и не разрезает code point.
- [ ] Проверять дубликаты и коллизии в filename preview; provider-specific byte limits и сохранение расширения должны задаваться до безопасного batch rename.
- [x] Подключить parser/renderer к Compose UI preview; шаблон редактируется в памяти и preview ограничен первыми 50 файлами.
- [ ] Сохранять профили шаблонов и настроек.

**Критерий выхода:** превью имени детерминировано, повторяемо, без сетевого доступа и без потери исходного текста.

## Этап 5. Безопасное редактирование и запись ID3

**Цель:** изменить только выбранные поля и сохранить всё остальное побайтно.

- [ ] Зафиксировать writer design после fixture-based spike: собственный raw-preserving writer или проверенный patch/fork; не принимать библиотеку без доказательства.
- [ ] Реализовать планирование изменений на уровне frame records; сохранять порядок, дубликаты, flags, unknown frames, APIC, comments и padding.
- [ ] Поддержать ID3v2.2/2.3/2.4 в явно ограниченном наборе возможностей; неподдерживаемые структуры fail-closed.
- [ ] Выбирать кодировку допустимую для версии и проверять точное round-trip представление до записи.
- [ ] ID3v1 writer: фиксированные размеры и точная кодируемость; никакой truncation/replacement. Невозможное поле блокирует соответствующую запись.
- [ ] Явные режимы target: v2 / v1 / обе; синхронизация двух версий — отдельная выбранная политика.
- [ ] Staging во временную копию/документ; commit только после повторного чтения и проверки структуры.
- [ ] Проверять SHA-256 аудиорегиона до/после, а также raw bytes всех неизменённых кадров.
- [ ] Проверить поведение при нехватке места, отказе провайдера, частичной записи, невозможности rename/replace и отмене.
- [ ] Preview old → new, diagnostics, target version, encoding и отдельное подтверждение.
- [ ] Per-file/per-field journal, backup/restore strategy и recovery после частичного сбоя.

**Критерий выхода:** round-trip тесты всех поддержанных сценариев; неизменённые frames и MPEG audio region идентичны; при сомнении запись запрещается.

## Этап 6. Безопасное переименование и пакетные операции

- [ ] Preview current path → target path, sanitization, provider limits и точные причины блокировки.
- [ ] Проверка duplicate target names, существующих файлов и case/Unicode normalization collisions.
- [ ] Двухфазное переименование для циклических совпадений; промежуточные имена уникальны и журналируются.
- [ ] После каждого шага сохранять актуальный URI, возвращённый provider.
- [ ] Не перезаписывать существующие файлы без явной отдельной политики; безопасный default — block.
- [ ] Частичный успех, retry только безопасных шагов и отмена с повторной проверкой конфликтов.
- [ ] Rename и tag write — независимые операции с разными подтверждениями.
- [ ] Тесты на provider, который меняет URI, отказывает в rename, меняет display name или возвращает конфликт.

**Критерий выхода:** пакетные операции предсказуемы, не теряют документы, а состояние каждого файла восстанавливаемо/объяснимо.

## Этап 7. Интерфейс, профили и доступность

- [ ] Основной экран: источники, список файлов, поиск/сортировка/фильтры и прогресс.
- [ ] Экран сведений и диагностики тегов; редактор одиночного файла.
- [ ] Batch editor с явным режимом «заменить / оставить / очистить» для каждого поля.
- [x] Template editor с предпросмотром и предупреждениями: редактор шаблона, preview первых 50 файлов, missing-field/decoder/sanitization diagnostics. CI #260 подтвердил сборку; ручная проверка на устройстве ещё не выполнена.
- [ ] Профили charset, шаблонов, transliteration и write policy.
- [ ] Русская локализация интерфейса; данные любых языков отображаются без перевода.
- [ ] RTL, длинные Unicode strings, font fallback, тёмная тема, accessibility semantics и масштабирование шрифта.
- [ ] Понятное подтверждение опасных действий и экран истории/ошибок.

**Критерий выхода:** пользователь может выполнить полный сценарий без debug экранов и без знания внутренних ID3 терминов.

## Этап 8. Beta hardening и выпуск

- [ ] Fixture corpus: реальные и synthetic MP3 с ID3v1/2.2/2.3/2.4, unknown frames, APIC, comments, duplicates, malformed/truncated tags.
- [ ] Round-trip: изменённые поля меняются; unknown frames, flags, order и MPEG audio hash сохраняются.
- [ ] SAF provider matrix: внутреннее хранилище, Downloads, SD-card и provider с ограничениями.
- [ ] Проверки больших коллекций, больших APIC, oversized text frame, memory pressure, cancellation и long-running tasks.
- [ ] Тесты отказа разрешений, исчезнувших URI, I/O failure и частичного batch failure.
- [ ] Проверка APK install/upgrade, minSdk/targetSdk, permissions и отсутствие ненужных network permissions.
- [x] Dependency/license audit: release runtime dependencies have license metadata; build/test-only exceptions reviewed. См. `docs/DEPENDENCY_AUDIT.md`.
- [ ] Сформировать notices и приложить тексты лицензий для фактического beta APK/AAB; включать только распространяемые runtime-компоненты и проверить требования выбранных лицензий. Build-only и test-only зависимости не переносить в notices приложения.
- [ ] Удалить debug-only функции, проверить privacy/offline guarantees, crash-free базовые сценарии.
- [ ] Подготовить beta release notes, known limitations, тестовый APK/AAB и инструкцию обратной связи.
- [ ] Выпустить beta tag только после зелёного CI и ручной проверки на физическом устройстве.
- [ ] Beta acceptance checklist подписан; все известные ограничения перечислены.

**Критерий бета-релиза:** приложение устанавливается и проходит полный сценарий «выбрать → прочитать → сформировать имя/изменить теги → preview → подтвердить → проверить результат» без потери неизвестных данных и аудиопотока на проверенной матрице устройств/providers.

## Отдельно после беты — онлайн-обогащение

MusicBrainz, Cover Art Archive и AcoustID остаются необязательными. Реализация после offline beta: актуальная проверка API/лицензий, opt-in, rate limits, privacy review, Keystore для user key, никаких автоматических записей и загрузки MP3.

## Журнал текущего этапа

| 2026-12-09 | CI #183 (run `48224134965`, attempt 2, commit `0ec55fb`) успешно завершился: APK assembly, Gradle Wrapper verification, domain/metadata/storage unit tests прошли. В первой попытке был внешний Maven Central HTTP 429 при загрузке Robolectric runtime; повтор failed job завершился success. Бинарные tag-only fixtures и ID3 support matrix подтверждены полным CI. Следующий незакрытый пункт этапа 1 — полный resolved dependency graph и аудит лицензий. |

| 2026-12-09 | CI #182 (run `48222579491`, commit `dbfd397`) завершился failure на компиляции `Id3BinaryFixtureTest`: `Triple` получил четыре аргумента, а destructuring ожидал `component4()`. Ошибка находится только в тестовом коде; ID3 production compilation прошла. Исправление — заменить `Triple` на локальную `FixtureCase`; фикстуры и матрица остаются непроверенными до зелёного CI. |
| 2026-12-09 | CI #181 (run `48221256919`, commit `33c19b9`) завершился failure: 106 metadata tests, 1 failure в новом `Id3BinaryFixtureTest`. Причина — тест ожидал нормализованный ID `TIT2` для ID3v2.2, тогда как reader сохраняет исходный трёхсимвольный ID `TT2`. Исправляется ожидание теста; production reader не меняется. |
| 2026-12-09 | CI #179 (run `48218443670`, commit `ef8eac5`) успешно завершился: APK assembly, Gradle Wrapper verification и все настроенные unit tests прошли. `EOFException` теперь классифицируется отдельно как `UnexpectedEndOfSource`; произвольный `IOException` остаётся `IoError`. |
| 2026-12-09 | Неиспользуемые прямые Compose dependencies `ui-graphics` и `ui-tooling-preview` удалены из app dependencies/version catalog; `ui-tooling` оставлен в `debugImplementation`. CI #180 (run `48219764088`, commit `28217a3`) успешно подтвердил APK assembly и все настроенные unit tests. Полный resolved dependency graph с транзитивными версиями и лицензиями остаётся открытым. |
| 2026-12-09 | README и TECHNICAL_RESEARCH синхронизируются с фактическим состоянием: собственные ID3 readers, Jaudiotagger как исторический/удалённый кандидат, minSdk app 24 и успешный CI #179. |

| 2026-12-09 | CI #175 (run `48210391413`, commit `a9f4989`) успешно завершился: APK assembly, Gradle Wrapper verification и настроенные unit tests прошли; добавлена проверка различия пустого payload и пустого текстового значения. |
| 2026-12-09 | CI #176 (run `48211961568`, commit `f90aac4`) успешно завершился: неизвестные `T*` frame IDs всех поддерживаемых версий распознаются как unsupported без чтения payload. |
| 2026-12-09 | Реестр стандартных текстовых кадров дополнен `TCR` (ID3v2.2), `TMOO` и `TSST` (ID3v2.4); добавлен regression test. CI #177 (run `48214498459`) был отменён после появления следующего push и не засчитывается; итоговый CI #178 (run `48214503835`, commit `17405bd`) успешно подтвердил APK assembly, Gradle Wrapper verification и все настроенные unit tests. |
| 2026-12-09 | Начат аудит error classification: `EOFException` сейчас попадает в общий `IOException → IoError`; `InvalidMetadata` в `MetadataReadFailure` пока не используется. Структурные `Unsupported/Rejected` outcomes изолированы по тегам, но произвольная source I/O exception завершает всю операцию. Нужна явная семантика EOF/изменившегося документа и частичного результата до изменения контракта. |
| 2026-12-09 | `main` не изменялась; рабочая ветка остаётся `feature/android-skeleton`. |

| Дата | Изменение / проверка |
|---|---|
| 2026-12-08 | CI #153 (run `47981119662`, commit `9fb29ca`) успешно завершился: APK assembly, domain/metadata/storage unit tests и Gradle Wrapper verification — success. `:core:storage:testDebugUnitTest` впервые включён в CI и прошёл. |
| 2026-12-08 | Workflow обновлён: добавлена задача `:core:storage:testDebugUnitTest` (коммит `9fb29ca`); запуск и результат подтверждены CI #153. |
| 2026-12-08 | CI #150 (run `47979485286`, commit `07d0cce`) завершился failure из-за сравнения `Long` с `Int` у `FLAG_SUPPORTS_RENAME`; исправление подтверждено следующим успешным CI #151. |
| 2026-12-08 | CI #149 (run `47978687615`, commit `b10bbe2`) успешно подтвердил propagation IOException из ID3v1 trailer locator, Gradle Wrapper integrity checks, APK assembly и domain/metadata unit tests. |
| 2026-12-08 | Повторный аудит ID3v1/ID3v2 не выявил дополнительных подтверждённых дефектов в проверенных границах. Открытыми оставлены text-reader edge cases, общая семантика partial I/O failures, dependency graph audit, fixture/support matrix и обновление technical research. |
| 2026-12-08 | CI #143 (run `47973033659`, commit `d3279ca`) успешно подтвердил перенос `UnsupportedRandomAccessException` в общий metadata-контракт. CI #144 (run `47973726162`, commit `11aa4a5`) успешно подтвердил исправление SAF probe: только явный `UnsupportedOperationException` классифицируется как неподдерживаемый random access; `IOException` сохраняется без подмены. |
| 2026-12-08 | CI #145 (run `47975561402`, commit `4c15860`) успешно подтвердил ограничение APEv2 item count (16 384) до обхода таблицы элементов и fail-closed тест для чрезмерного количества. |
| 2026-12-08 | Добавлен Gradle Wrapper 9.6.0: POSIX/Windows scripts и JAR из репозитория Gradle, `distributionSha256Sum` закреплён по официальному release-checksum. CI #147 подтвердил сборку и тесты; CI #148 (run `47977850270`, commit `0b17674`) дополнительно подтвердил проверку JAR SHA-256 до первого запуска Wrapper. |
| 2026-12-08 | Аудит подтвердил, что `core:domain` и его тесты не используют Android API. Перевод на Kotlin/JVM отложен: текущая связка KGP 2.4.10 / AGP 9.5.0 / Gradle 9.6.0 выходит за пределы полностью поддерживаемой таблицы совместимости KGP, а измеренного выигрыша пока нет. |
| 2026-12-08 | CI #127 (run `47967740429`, commit `2bf05f1`) выявил один failing test из 91: `preservesUnknownFrameRawRangeWithoutReadingItsPayload`. Причина — fixture helper `frame34` кодировал размер кадра обычным big-endian UInt32 вместо synchsafe size ID3v2.4; helper исправлен. |
| 2026-12-08 | Из `core:metadata` удалена неиспользуемая Jaudiotagger dependency: проект использует собственные parser/scanner/decoder; кодовых импортов не найдено. CI #129 подтвердил сборку после удаления. |
| 2026-12-08 | ADR-0002 уточнён: raw offsets валидны только в пределах lifetime исходного caller-owned source. |
| 2026-12-08 | CI #129 (run `47968261340`, commit `c408352`) успешно завершился: Build and test — success. |
| 2026-12-08 | Попытка обновить toolchain до AGP 9.6.0 / Kotlin 2.4.20 / Gradle 9.8.2 не прошла CI #131: Gradle не разрешил marker `com.android.application:9.6.0` из Google/Maven/Plugin Portal. Это ошибка разрешения версии плагина, а не compile/test failure. |
| 2026-12-08 | После неудачной попытки стек возвращён к последней проверенной конфигурации AGP 9.5.0 / Kotlin 2.4.10 / Gradle 9.6.0. README и roadmap исправлены; новый CI запущен для проверки возврата. |
| 2026-12-08 | CI #133 (run `47969611414`, commit `e5092ad`) успешно завершился после отката toolchain: Build and test — success. Возврат конфигурации подтверждён CI. |
| 2026-12-08 | Усилены регрессионные тесты `Id3RawTagScanner`: truncated frame header, invalid frame ID, v2.4 synchsafe high bit и v2.3 frame size выше Int range. Исправлен KDoc: scanner читает только leading tag с offset 0. CI #134 (run `47970707453`, commit `c571dd2`) успешно завершился. |
| 2026-12-08 | CI #135 (run `47971079712`, commit `3340c65`) успешно завершился. Два regression tests `Id3TextFrameReader` подтвердили пропуск payload нетекстового APIC без чтения и propagation IOException при чтении текстового payload. |
| 2026-12-08 | Static audit нашёл ошибку: SAF `UnsupportedRandomAccessException` наследовался от IOException, но reader классифицировал его как общий IoError. Тип перенесён в `core:metadata`, reader ловит его до IOException; storage импортирует общий контракт. Добавлен regression test для реального exception type и сохранён legacy `UnsupportedOperationException` mapping; CI #143 успешно прошёл. |
| 2026-12-08 | CI #141 (run `47972225107`, commit `4fe095d`) успешно завершился: Build and test — success. Включает SAF probe classification tests и регрессию: malformed trailing APEv2 не скрывает корректный leading ID3v2. |
| 2026-12-08 | Static audit SAF source обнаружил, что `SecurityException` при `channel.position/size` оборачивался в `UnsupportedRandomAccessException`. Исправлено разделение access-denied и non-seekable probe; тесты для отказа на `position` и `size` прошли в CI #141. Последующий аудит убрал чрезмерное преобразование произвольного IOException; CI #144 подтвердил propagation I/O errors и отдельную классификацию UnsupportedOperationException. |
| 2026-12-08 | Проверка `DefaultMp3MetadataReader` подтвердила независимость структурных outcomes: Unsupported/Rejected ID3v2 не прерывает ID3v1 и наоборот. Ошибка random-access source остаётся operation-level failure; продолжать probing после произвольной IOException без отдельного контракта пока небезопасно. Добавлен обратный regression test для malformed APEv2 + корректного leading ID3v2. |
| 2026-12-08 | Новая roadmap заменяет прежний разрозненный список задач последовательным планом от стабилизации metadata core до beta acceptance. |
| 2026-12-08 | CI #122 (run `47965814118`, commit `8c726a3`) успешно подтвердил composition baseline ID3v1 + ID3v2. |
| 2026-12-07 | CI #119 (run `47878437346`, commit `89e8110`) успешно подтвердил version-specific text termination, TXX/TXXX schema и TCON raw text. |
| 2026-12-08 | CI #163 (run `47993229728`, commit `3582ebc`) успешно завершился: Android SDK setup, Gradle Wrapper verification, APK build и все настроенные unit tests прошли. Исправление Bundle-based `ContentResolver.query` для API 26+ подтверждено; тест legacy query API 25 также прошёл. SAF provider integration и физические устройства остаются непроверенными. |
| 2026-12-08 | CI #164 (run `47993927067`, commit `1fe8ee6`) успешно завершился. |
| 2026-12-08 | CI #165 (run `47996889492`, commit `2d2b073`) выявил, что `FileNotFoundException` из fake DocumentsProvider проходит через ContentResolver как `SecurityException`; классификация отсутствующего SAF-документа не подтверждена и была удалена вместе с тестом, ожидавшим такую классификацию. |
| 2026-12-08 | CI #166 (run `48001474459`, commit `1ec5f0f`) успешно подтвердил откат неподтверждённой классификации: APK build и все настроенные unit tests прошли. `main` не изменялась. |
| 2026-12-08 | CI #167 (run `48016704873`, commit `c699f50`) завершился ошибкой компиляции: `queryDocument()` вызывал suspend `query()` без suspend-контекста. Исправлено объявлением `queryDocument()` как suspend-функции. |
| 2026-12-08 | CI #168 (run `48096411100`, commit `6c28a09`) успешно завершился: APK build и все настроенные unit tests прошли, включая тест доставки `CancellationSignal` при отмене активного `ContentResolver.query`. Это подтверждает cancellation bridge на уровне resolver, но не поведение произвольных SAF providers и не физические устройства. |
| 2026-12-08 | CI #169 (run `48097670684`, commit `b729f90`) успешно завершился: добавленный тест подтвердил закрытие cursor, возвращённого generic non-cooperative `ContentProvider` уже после отмены coroutine. |
| 2026-12-08 | CI #170 (run `48099073454`, commit `037ff20`) успешно завершился: APK build и все настроенные unit tests прошли. Новый тест использует настоящий тестовый `DocumentsProvider`, блокирует `queryChildDocuments()` (API без `CancellationSignal`), отменяет listing и проверяет закрытие cursor после освобождения provider. Это проверяет cleanup после позднего возврата, но не обещает принудительное прерывание provider-вызова. `main` не изменялась. |
| 2026-12-08 | CI #171 (run `48104760982`, commit `ead2631`) успешно завершился: APK assembly, domain/metadata/storage unit tests и Gradle Wrapper verification прошли. Добавленный Robolectric test подтвердил доставку `CancellationSignal` при отмене legacy `ContentResolver.query` overload на API 25; вместе с CI #168 теперь проверены оба resolver overload. `main` не изменялась. |

| 2026-12-08 | CI #172 (run `48107359011`, commit `c66c723`) успешно завершился: APK build, все настроенные unit tests и Gradle Wrapper verification прошли. Добавлен тест, подтверждающий, что `SecurityException` при чтении вложенного SAF-каталога прерывает перечисление вместо возврата частичного списка. `main` не изменялась. |
| 2026-12-09 | CI #173 (run `48116518024`, commit `e2a327f`) успешно подтвердил защиту обхода SAF от цикла каталогов `root → loop → root`. Проверка относится к unit/Robolectric тестам, не к физическим providers. |
| 2026-12-09 | CI #174 (run `48199472560`, commit `5e8a78e`) успешно завершился: APK assembly, Gradle Wrapper verification и настроенные unit tests прошли. Исправлена классификация `renameDocument() == null`: это ошибка provider, а не `Unsupported`; `UnsupportedOperationException` остаётся отдельным результатом. |
| 2026-12-09 | MP3 sample archive создан для ручной проверки, но отклонён как постоянный fixture corpus: FFmpeg добавил служебный ID3v2 `TSSE` в базовый аудиофайл, поэтому случай `no tags` оказался некорректным. Архив не добавлен в репозиторий; требуется пересобрать и проверить fixtures до интеграции. |
| 2026-12-09 | CI #185 (run `48228783540`, commit `0575319`) успешно завершился. Артефакт содержит 24 resolved dependency graphs для debug/release compile/runtime и debug unit-test compile/runtime четырёх Android-модулей, плюс root и module build-environment отчёты. Графы просмотрены; отдельная проверка лицензий не выполнена, так как Gradle `dependencies` не предоставляет license evidence. Следующий шаг — получить CycloneDX SBOM с metadata resolution и проверить неизвестные/неоднозначные лицензии. |
| 2026-12-09 | CI #186 (run `48230210566`, commit `7ff43d1`) успешно завершился: CycloneDX 1.6 aggregate/direct SBOM сформированы, отчёты загружены, APK build и все настроенные unit tests прошли. Aggregate SBOM содержит 314 компонентов: 8 записей без license field — 5 внутренних Gradle project placeholders, 2 CycloneDX plugin artifacts с `metadata-unresolved` и 1 `unspecified` placeholder; plugin license дополнительно проверена по upstream Apache-2.0. Сопоставление четырёх release runtime-графов выявило 101 уникальную внешнюю координату, каждая имеет SPDX license ID; 143 внешние unit-test runtime координаты имеют license metadata. Проверены custom metadata AOP Alliance, kXML2, Bouncy Castle и JDOM2; JNA 5.6.0 / jna-platform 5.6.0 подтверждены как альтернативно LGPL-2.1 / Apache-2.0 (build-only). Полный разбор — `docs/DEPENDENCY_AUDIT.md`. Осталось сформировать notices именно для фактического beta APK/AAB; это release packaging task, не блокер inventory audit. |
| 2026-12-09 | CI #189 (run `48232644548`, commit `6c6b288`) успешно завершился: APK assembly, dependency/SBOM generation и все настроенные unit tests прошли. Добавлен Robolectric DocumentsProvider test для открытия seekable SAF descriptor в read-only mode, чтения size и произвольных диапазонов, а также закрытия descriptor. CI #187/#188 выявили сначала отсутствие test-tree entries в fixture, затем то, что Robolectric pipe descriptor не воспроизводит non-seekable поведение; fixture исправлен, недостоверный pipe test удалён. Реальный pipe/provider matrix остаётся device-test задачей. |
| 2026-12-09 | CI #190 (run `48233357329`, commit `807d67d`) успешно завершился: APK assembly, dependency/SBOM generation и все настроенные unit tests прошли. Добавлены проверки отсутствия rename capability, ранней валидации имени (blank, `.`, `..`, `/`, `\\`, NUL), mapping `SecurityException → AccessDenied` и `UnsupportedOperationException → Unsupported`; provider-call counters подтверждают, что invalid names и отсутствие rename flag не приводят к вызову rename. |
| 2026-12-09 | CI #191 (run `48234303991`, commit `f8993a5`) успешно подтвердил сборку нового SAF picker и существующие тесты; при проверке выявлено, что workflow не запускал app unit tests. В CI добавлен `:app:testDebugUnitTest`.
| 2026-12-09 | CI #192 (run `48234840164`, commit `b38da3d`) успешно завершился с `:app:assembleDebug`, `:app:testDebugUnitTest` и unit tests всех core-модулей. `SafSelectionStoreTest` проверяет сохранение и восстановление нескольких file URIs и tree URI, а также очистку выбора. Реализованы OpenMultipleDocuments/OpenDocumentTree, MIME/extension filter, persistable read grants, SharedPreferences persistence, освобождение прежних grants и tree scan preview. Физическая проверка persistable grants после process death остаётся открытой. |
| 2026-12-09 | CI #193 (run `48235559415`, commit `e698e2d`) успешно завершился. UI preview папки ограничен 50 `Mp3Document`, полный count хранится отдельно; это не меняет текущий full-list контракт `SafDocumentRepository`, а уменьшает удержание объектов в Compose state. Полноценный paging/Flow отложен до измерений и появления batch/sort требований. |
| 2026-12-09 | CI #194 (run `48236233222`, commit `d7ad473`) успешно завершился: добавлена кнопка отмены SAF folder scan, cancellation передаётся в coroutine/repository; отменённый scan не показывается как пустая папка. CI #195 (run `48236889117`, commit `d0a26e6`) успешно завершился после блокировки смены дерева во время активного сканирования, чтобы старый запрос не мог перезаписать результаты нового выбора. Ограничение синхронного `queryChildDocuments()` остаётся документированным. |
| 2026-12-09 | CI #196 (run `48237714294`, commit `b2723b8`) успешно завершился. В `core:domain` введены явные состояния metadata field: Absent, Empty, Decoded, Invalid, Unsupported и AmbiguousLegacy; `Decoded` хранит list значений без flattening, `MetadataSource` сохраняет ID3 version, byte offset, frame ID/index и charset, `MetadataField.alternatives` удерживает невыбранные кандидаты. Тесты покрывают absent vs empty, multivalue, alternatives/provenance, invalid/unsupported/legacy и Unicode без нормализации. Следующий шаг — MetadataResolver поверх независимых ID3v1/ID3v2 outcomes; precedence пока не реализован.
| 2026-12-09 | CI #197 (run `48238550061`, commit `95a53d8`) успешно завершился. Добавлен отдельный `MetadataResolver`: ID3v2 выше ID3v1; первый usable candidate выбирается по полю; явный Empty останавливает fallback; Invalid/Unsupported сохраняются в alternatives и допускают fallback; duplicates остаются в исходном порядке; ID3v2.4 TDRC имеет приоритет над TYER. Маппинг покрывает artist/title/album/album_artist/track/disc/year/genre/composer; ID3v1 genre пока выдаётся числовым индексом. Unknown frames остаются в исходном raw result. Тесты покрывают precedence, per-field fallback, explicit empty, invalid/unsupported, duplicate frames, multi-value, legacy ambiguity и ID3v2.2 mapping. Следующие небольшие задачи: genre catalog и ID3v2 charset provenance.
| 2026-12-09 | CI #198 (run `48239304744`, commit `6666969`) успешно завершился. `Id3DecodedTextFrame` и `Id3DecodedUserTextFrame` теперь сохраняют charset, установленный из encoding byte: ISO-8859-1, UTF-16LE/BE по BOM, UTF-16BE без BOM и UTF-8. `MetadataResolver` переносит charset в `MetadataSource`; unsupported/invalid encoding не получает предположительное имя. Reader и resolver tests проверяют charset provenance для поддерживаемых вариантов.
| 2026-12-09 | CI #199 (run `48240043336`, commit `f3af82e`) успешно завершился. Добавлен `Id3v1GenreCatalog`: стандартные 0–79, Winamp 80–147 и расширенные legacy 148–191; неизвестные 192–254 остаются числовыми, 255 не имеет жанра. Resolver отображает известные индексы названиями, сохраняя исходный raw tag в `MetadataReadResult`. Проверены граничные значения 0/79/80/147/148/191/192/254/255. Источники: ID3.org, NRSC genre table и FFmpeg implementation.
| 2026-12-09 | CI #200 (run `48240722128`, commit `7321a44`) успешно завершился. Добавлен app-level `SafMetadataReadService`: открывает SAF random-access source, вызывает `Mp3MetadataReader`, гарантированно закрывает source через `use`, классифицирует ошибки открытия/чтения и возвращает raw result вместе с `MetadataResolver` output. App tests проверяют закрытие source после success и IOException; подключение сервиса к экрану/пакетному чтению ещё не выполнено.
| 2026-12-09 | CI #201 (run `48241701173`, commit `40673b7`) успешно завершился. Экран подключён к `SafMetadataReadService`: выбранные отдельные MP3 читаются последовательно в IO dispatcher, показываются девять стандартных полей, состояния/alternatives/provenance и ошибки. Есть прогресс и отмена; UI preview ограничен 50 результатами, полный набор результатов пока хранится в памяти. Чтение всего дерева каталога и полноценный paging остаются следующими задачами.
| 2026-12-09 | CI #202 (run `48242401472`, commit `3575946`) успешно завершился. Добавлен `LegacyCharsetSettingsStore`: сохраняет profile default и per-file override, override имеет приоритет над профилем, null означает наследование; неизвестные charset names отклоняются. Unit tests подтверждают восстановление настроек, precedence, clearing override и валидацию. UI selectors и повторное чтение ещё не подключены.
| 2026-12-09 | CI #203 (run `48243085885`, commit `cde45fb`) успешно завершился. Экран получил selector для profile default и per-file ID3v1 charset override; варианты берутся из `LegacyCharsetCatalog.preferred()`. Null profile = ISO-8859-1 format default (с AmbiguousLegacy marker для non-ASCII), null file override = наследование профиля. Выбранные имена charset передаются в `SafMetadataReadService`; изменение настройки просит перечитать файлы, не меняя source file.
| 2026-12-09 | Следующий приоритет по плану: завершить этап 1 (точечный аудит text-reader edge cases, error classification и dependency graph; затем валидный fixture corpus и синхронизация README/TECHNICAL_RESEARCH). После критерия выхода — этап 2: provider integration и реальная проверка SAF. |

| 2026-12-10 | CI #207 (run `48450207880`, commit `092cc0e`) успешно завершился. Исправлена тестовая конфигурация `SafTreeMetadataReadServiceTest`: добавлены Robolectric runner и SDK 35; оба теста пакетного чтения прошли, включая per-file charset и cancellation из consumer. Предыдущий CI #206 завершился failure только из-за отсутствующей Android runtime среды при вызове `Uri.parse()`; production compile/build проходили. |
| 2026-12-10 | CI #209 (run `48452265186`, commit `f7fe94d`) успешно завершился: APK build, настроенные unit tests, dependency reports и CycloneDX SBOM прошли. Добавлена матрица Unicode script/combining mark/supplementary character для UTF-8 v2.4 и UTF-16 BOM v2.3/v2.4. Последующая проверка исходника выявила, что combining-mark fixture был записан как буквальная escape-последовательность `\\u0301`, поэтому этот конкретный случай пока не считался проверенным; исправление вошло в следующий коммит. |
| 2026-12-10 | CI #210 (run `48453169010`, commit `3c6d4f7`) успешно завершился: сборка, настроенные unit tests, resolved dependency reports и CycloneDX SBOM прошли. Исправлен Unicode fixture: теперь он содержит реальную декомпозированную последовательность `e` + U+0301, а не буквальные символы `\\u0301`. |
| 2026-12-10 | CI #212 (run `48456434034`, commit `5e22cfe`) успешно завершился: APK build, настроенные unit tests, resolved dependency reports и CycloneDX SBOM прошли. Добавлен тест многозначного UTF-16LE текста в одном ID3v2.4 кадре: один BOM в начале кадра, несколько значений, включая supplementary character; проверено декодирование в исходном порядке. `main` не изменялась. |
| 2026-12-10 | CI #211 (run `48455126949`, commit `2af9cac`) успешно завершился: APK build, настроенные unit tests, dependency reports и CycloneDX SBOM прошли. Добавлен интеграционный тест одного ID3v2.4 тега с тремя текстовыми кадрами в независимых кодировках UTF-8, UTF-16LE с BOM и ISO-8859-1; проверены значения, charset provenance, порядок кадров и исходные offsets. `main` не изменялась. |
| 2026-12-10 | CI #208 (run `48451124615`, commit `184e724`) успешно завершился. `MainActivity` переведён с накопления полного `listMp3()` на `SafDocumentRepository.forEachMp3`: общий count считается отдельно, в UI state сохраняются только первые 50 `Mp3Document`. Проверка сборки и настроенных unit tests прошла. Репозиторий по-прежнему может временно удерживать MP3-документы текущего каталога до закрытия cursor; полный tree list больше не накапливается. Следующая проверка — тесты Unicode/ID3 text decoding и границ сохранения исходных значений. |

| 2026-12-11 | CI #213 (run `48457360062`, commit `7efd370`) успешно завершился. Добавлен regression test для нескольких значений в одном ID3v2.4 UTF-16LE frame: один BOM в начале payload, значения декодируются по отдельности и сохраняют порядок, включая supplementary character. Сохранены charset provenance и исходный header offset. |
| 2026-12-11 | CI #214 (run `48725432198`, commit `6fce57f`) отменён; результат не учитывается как проверка. |
| 2026-12-11 | CI #215 (run `48725471383`, commit `16e8ff0`) завершился failure на компиляции `MetadataResolver.kt`: после перехода на `mapNotNull` остались ссылки на несуществующий `index` (строки 84 и 92). Это ошибка реализации, не теста; исправление продолжено в следующих коммитах. |
| 2026-12-11 | CI #216 (run `48744554569`, commit `dfb293d`) завершился failure на компиляции `MetadataResolver.kt`: `headerOffset` отсутствовал у общего типа результата в использованном обращении (строка 59). Следующая правка извлекает offset через exhaustive `when` по вариантам outcome. |
| 2026-12-11 | CI #217 (run `48770215488`, commit `3ed8044`) успешно завершился. `MetadataResolver` сопоставляет текстовый outcome с исходным `Id3RawTagLayout.frames` по `headerOffset` и записывает физический `frameIndex`, поэтому пропущенные нетекстовые кадры (например APIC) учитываются. Regression test `frameIndexPointsToOriginalTagFrameIncludingSkippedNonTextFrames` подтверждает индекс 1 для TIT2 после APIC и сохраняет byte offset 21. Полный workflow прошёл: build/tests, resolved dependency reports и CycloneDX SBOM. `main` не изменялась. |

| 2026-12-12 | CI #218 (run `48798355100`, commit `c623ba2`) успешно завершился. Добавлен тест `diagnosticOutcomesKeepOriginalFrameIndexesAfterSkippedNonTextFrames`: Invalid TIT2 и Unsupported TPE1 сохраняют физические индексы исходных кадров после пропущенного APIC. `main` не изменялась. |
| 2026-12-12 | CI #219–#221 (runs `48921209114`, `48921219854`, `48921232537`) отменены автоматикой `cancel-in-progress` после последовательных push в одну ветку. Эти запуски не являются ни успешными, ни неуспешными результатами тестирования. Выявлен процессный недостаток: несколько логически связанных файлов/тестов были отправлены отдельными коммитами; дальнейшие связанные изменения следует группировать в один commit и ждать завершения CI перед следующим push. |
| 2026-12-12 | CI #222 (run `48921245802`, commit `7424f3a`) успешно завершился. `Id3TextFrameOutcome.Invalid` сохраняет известный charset для некорректной последовательности в стандартном text frame и TXXX; `MetadataResolver` переносит charset в `MetadataSource`. Добавлены reader и resolver regression tests: UTF-8 с malformed byte sequence `C3 28` сохраняет `UTF-8`, не пытаясь исправить или переинтерпретировать текст. Build/tests, resolved dependency reports, CycloneDX SBOM и upload dependency audit reports завершились успешно. `main` не изменялась. |

| 2026-12-12 | CI #223 (run `48924525870`, commit `7069752`) успешно завершился. Для TXXX без разделителя description/value reader теперь сохраняет charset, если его можно достоверно определить по encoding byte/BOM; тест `rejectsUserDefinedTextFrameWithoutDescriptionValueSeparator` проверяет `UTF-8`. Build/tests, resolved dependency reports, CycloneDX SBOM и upload dependency audit reports завершились успешно. `main` не изменялась. |

| 2026-12-12 | CI #224 (run `48925913662`, commit `2a3877f`) успешно завершился. Reader-level regression test проверяет unsupported encoding bytes 2/3/4 и точные version-specific diagnostics для ID3v2.2/2.3/2.4, включая frame ID и source offset. Подтверждена изоляция legacy charset: `DefaultMp3MetadataReader` передаёт её только в `Id3v1TagReader`; `Id3v2` декодируется по стандартному encoding byte и не переинтерпретируется настройкой ID3v1. Build/tests, resolved dependency reports, CycloneDX SBOM и upload dependency audit reports завершились успешно. `main` не изменялась.

| 2026-12-12 | Аудит Unicode/encoding coverage этапа 3: существующие тесты подтверждают кириллицу, Latin, CJK, арабское и еврейское письмо (RTL), combining mark и emoji в UTF-8 и UTF-16 с BOM. Интеграционный reader test проверяет один ID3v2.4 tag с кадрами UTF-8, UTF-16LE и ISO-8859-1, включая charset provenance и offsets; malformed UTF-8 frame помечается Invalid, следующий корректный кадр всё равно декодируется. Пункт закрыт по уже успешному CI #224; production behavior не менялся.

| 2026-12-12 | CI #255 (run `48962160880`, commit `1d60c7a`) успешно завершился: APK assembly, app/domain/metadata/storage unit tests, dependency reports и CycloneDX SBOM прошли. Проверены ID3v2.4 tag-level/frame-level unsynchronisation, ID3v2.3 tag-level unsynchronisation и per-file batch failure handling. |
| 2026-12-12 | Документация синхронизирована с кодом в commit `a4a6737`: README, ID3 support matrix, ADR-0002 и ADR-0003 отражают resolver, extended headers, unsynchronisation и APEv2 scanner. |
| 2026-12-12 | Начат этап 4: создан независимый `core:templates` module и зафиксирован grammar/rendering contract в ADR-0004. Парсер/renderer не выполняют sanitization, transliteration или файловые операции. |
| 2026-12-12 | CI #256 (run `48962957258`, commit `f5370a1`) завершился failure на разрешении plugin artifact `org.jetbrains.kotlin.plugin.compose:2.4.10` в dependency-audit step, до компиляции проекта; это transient dependency-resolution failure. |
| 2026-12-12 | CI #257 (run `48963081477`, commit `c0555f3`) успешно завершился: APK assembly, app/domain/metadata/storage/templates unit tests, 30 dependency configuration reports, build-environment reports и CycloneDX SBOM прошли. `core:templates` включён в dependency audit и CI test tasks. |
| 2026-12-12 | Добавлен policy-driven filename sanitizer в `core:templates`. Он отделён от parser/renderer, не транслитерирует текст и возвращает список всех изменений. CI #259 подтвердил его тесты. |

| 2026-12-12 | CI #258 (run `48963730331`, commit `7603e11`) завершился failure только из-за неверного ожидаемого количества замен в тесте sanitizer (ожидалось 4 вместо 3). Реализация не менялась; исправлен тест и его название. |
| 2026-12-12 | CI #259 (run `48964135450`, commit `e374677`) успешно завершился: APK assembly, все пять модульных unit-test tasks, dependency reports и CycloneDX SBOM прошли. |

| 2026-12-12 | CI #260 (run `48964713056`, commit `02a2c3d`) успешно завершился: APK assembly, app/domain/metadata/storage/templates unit tests, dependency reports и CycloneDX SBOM прошли. Compose template editor/preview скомпилирован; физическое устройство и SAF provider integration не проверялись. |

| 2026-12-12 | Исследование обновлено под Android 15+: `minSdk` приложения повышен с 24 до 35. Системный `android.icu.text.Transliterator` доступен с API 29, но набор IDs зависит от ОС/устройства. API 35 использует ICU 75.1; точную версию на API 37 нужно измерить на целевом устройстве. Японские кандзи требуют отдельной проверки чтения и не считаются покрытыми одной лишь kana→Latin транслитерацией. ICU4J не добавляется до доказательства необходимости; см. ADR-0006. |
