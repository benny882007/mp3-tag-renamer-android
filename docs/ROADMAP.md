# Дорожная карта — MP3 Tag Renamer for Android

Последнее обновление: 2026-12-08

## Статусы
- [x] выполнено и проверено
- [~] частично выполнено / есть ограничение
- [ ] не начато

## Этап 0. Инициация
- [x] Цель, базовые технологии и roadmap зафиксированы.
- [x] Проверен GitHub-аккаунт benny882007 и права admin/push.
- [x] Создан репозиторий; текущая видимость — public.
- [x] README, требования, техническое исследование и ADR опубликованы.
- [x] Документация проверена повторным чтением из GitHub.

## Этап 1. Техническое исследование
- [x] Исследован кандидат Jaudiotagger Kotlin 1.0.1 и его исходники для чтения.
- [x] Проверены ID3v2.2/2.3/2.4 и Android FileDescriptor I/O.
- [x] Проверен SAF rename API и обновление URI.
- [x] Выявлены ограничения seekability, провайдеров и LGPL-2.1.
- [x] Уточнена поддержка любых языков/Unicode и кодировок ID3.
- [x] Выявлено ограничение кандидата: ID3v1 декодируется только как ISO-8859-1; для legacy charset нужен отдельный путь чтения raw bytes.
- [x] Выявлен риск silent fallback при неизвестном ID3v2 encoding byte и некорректном UTF-8; требуется raw validation.
- [x] Зафиксирована матрица ID3-кодировок и многоязычных тестов.
- [x] Добавлены требования к отдельному офлайн-режиму транслитерации имени файла.
- [x] Добавлены требования к редактированию ID3, безопасной записи и сохранению неизвестных кадров.
- [x] Проведён исходный аудит writer API Jaudiotagger Kotlin: выявлены потери/риски при сохранении ID3v1 и ID3v2; использовать без доработки нельзя.
- [~] Сравнён кандидат mp3agic: raw frame data, часть flags и extended header/footer сериализуются для v2.3/2.4, но парсер может молча оборвать разбор, порядок разных frame IDs меняется, reserved bits теряются, ID3v1 writer lossy; безопасным writer не является без pre-parser/patch.
- [x] Проведён дополнительный source audit TagLib 2.2.1: Android build официально описан, но render path обнуляет frame flags, не сериализует extended header и отбрасывает часть кадров.
- [x] Сформулировано направление raw-preserving writer proof-of-concept с fail-closed parser, побайтным сохранением неизменяемых кадров и проверкой audio hash.
- [~] Все три проверенных writer-кандидата не удовлетворяют строгим требованиям без внешней проверки/патчей; окончательная архитектура записи не утверждена.
- [~] Уточнено: пакет android.icu доступен с API 24, класс Transliterator — с API 29; platform ICU зависит от версии устройства. ICU4J 79.1 официально заявляет работу с Android API 21+ при возможном library desugaring; проект пока не настроен и не протестирован.
- [ ] Проверить ICU4J 79.1 с Java 11+ и core-library desugaring на minSdk 21; подтвердить compile/runtime compatibility.
- [ ] Измерить APK size до/после R8 и проверить сохранение необходимых ICU transliteration data.
- [~] Зафиксирован кандидат общего preset: ICU `Any-Latin; Latin-ASCII`; он преобразует максимально возможную часть текста, но не гарантирует чистый ASCII и не всегда совпадает с привычной языковой романизацией.
- [ ] Проверить офлайн-транслитераторы, покрытие письменностей, языковые варианты, неоднозначности и пользовательские исключения на тестовой матрице.
- [ ] Сравнить объём собственного raw-preserving writer proof-of-concept с вариантом patch/fork одной из библиотек.
- [~] Добавлен fail-closed raw frame scanner POC для простых ID3v2.2/v2.3/v2.4 tags: frame bounds, IDs, sizes, reserved flags, исходный порядок и padding. Scanner читает заголовки/проверяет padding bounded chunks и пропускает payload по offset; добавлен `RandomAccessByteSource` и SAF-backed storage source. Tag-level unsynchronisation, extended headers, compression/footer и malformed flags остаются unsupported/rejected; writer, MPEG region validation и round-trip пока отсутствуют. Тесты scanner/SAF подтверждаются последующими CI runs; первоначальные 13 scanner tests прошли в CI run #64.
- [~] Добавлен отдельный строгий ID3 text-frame decoder POC: кодировки выбираются по encoding byte каждого кадра; поддержаны ISO-8859-1 и UTF-16 BOM для v2.2/v2.3/v2.4, UTF-16BE и UTF-8 только для v2.4; malformed sequences возвращаются как диагностика, без replacement. 14 decoder tests проходят в CI run #78. Run #73 выявил необработанный `java.nio.charset.CharacterCodingException`; исправление и дополнительные проверки BOM/byte order прошли CI. `Id3TextFrameReader` подключён к `DefaultMp3MetadataReader`; TCON остаётся raw text, TXX/TXXX имеют отдельную схему description/value.
- [~] Добавлен `Id3v1TextDecoder` POC с явным выбором `Charset`, строгим декодированием и удалением только хвостового ID3 padding. `LegacyCharsetCatalog.preferred()` отдаёт распространённые кодировки в стабильном порядке, а `available()` дополняет их всеми charset, которые предоставляет текущий runtime. 10 unit tests добавлены; CI run #80 успешно прошёл. Это декодер поля, не полноценный ID3v1 tag parser и не UI selector. Фактический набор кодировок зависит от Android runtime и должен быть проверен на устройстве.
- [ ] Добавить fail-closed обработку malformed/unsupported structures и запретить commit staging при любом несовпадении.
- [ ] Проверить, может ли TagLib использоваться только как reader/reference parser без его writer.
- [ ] Проверить ID3v1 byte-exact representability и длину до writer; запретить автоматическое replacement/truncation.
- [ ] Сверить SHA-256 MPEG frame region до/после на наборе реальных тестовых MP3.
- [ ] Реализовать минимальную ID3 fixture matrix и transliteration matrix из раздела 17 TECHNICAL_RESEARCH.md.
- [ ] Проверить интеграцию библиотек на Android и реальных SAF URI.
- [x] Исследовать базовые условия MusicBrainz API: GET без API key, обязательный User-Agent, лимит 1 запрос/с.
- [x] Проверить AcoustID: ключ приложения обязателен; с 2027-01-01 для lookup потребуется пользовательский ключ; только non-commercial без соглашения.
- [x] Проверить Cover Art Archive API как источник обложек по MusicBrainz Release MBID.
- [ ] Проверить лицензии, атрибуцию и актуальные условия вторичных каталогов перед их включением.
- [ ] Проверить SD-карту и типовые провайдеры.
- [~] Для текущего Compose BOM 2026.12.00 установлено фактическое ограничение Material3 Ripple: minSdk 24. Это временная техническая база каркаса, а не окончательное продуктовое решение; до релиза отдельно оценить необходимость поддержки API 21–23 и возможность отката Compose без потери требуемых функций.

**Статус этапа 1:** чтение ID3/SAF исследовано. Все три writer-кандидата (Jaudiotagger Kotlin, mp3agic, TagLib) имеют блокирующие риски. Первый структурный raw scanner POC добавлен; его 13 unit tests прошли в CI run #64, однако serializer, streaming/SAF I/O, MPEG region и round-trip не реализованы. ICU4J 79.1 — кандидат на прототип, но совместимость и размер не проверены. Выбор библиотек и тестовая матрица ещё не завершены. Этап частично завершён.

## Этап 2. Архитектура и Android-каркас
- [x] Выбрана ветка разработки `feature/android-skeleton`; main не изменяется.
- [x] Подобраны по официальным матрицам совместимости версии: AGP 9.5.0, Gradle 9.6.0, Kotlin Compose plugin 2.4.10, Compose BOM 2026.12.00, JDK 17.
- [x] Создана структура Gradle-модулей: app, core:domain, core:metadata, core:storage.
- [x] Добавлен Compose entry screen и минимальные модели домена.
- [x] Добавлен CI workflow для Gradle build и unit tests.
- [x] CI дополнен выводом Java/Gradle/установленных SDK и `--stacktrace`; добавлен запуск unit tests `core:metadata` для нового scanner POC.
- [ ] Добавить Gradle Wrapper (в текущей среде wrapper JAR не получен; CI использует pinned Gradle 9.6.0).
- [ ] Выполнить локальный Gradle sync и сборку; текущая среда не содержит Android SDK.
- [ ] Проверить совместимость Jaudiotagger с Android module.
- [~] CI runner, JDK 17, Android SDK Platform 37.1 и Gradle 9.6.0 настраиваются успешно. Run #64 подтвердил оба unit-test tasks (`core:domain`, `core:metadata`), но остановился на требовании API 37.1. Run #65 подтвердил устранение этой ошибки, затем выявил, что `androidx.compose.material3:material3-ripple:1.5.0` требует minSdk 24 при проектном minSdk 21. `app/build.gradle.kts` обновлён до minSdk 24; требуется новый CI прогон. Это техническая совместимость текущего Compose BOM, окончательное решение о поддержке API 21–23 остаётся открытым.
- [ ] Расширить доменную модель для редактирования, write diagnostics и transliteration policy.
- [ ] Завершить архитектурный аудит перед реализацией функций.

**Текущий статус:** каркас создан в отдельной ветке. CI run #83 успешно проверил исправленный ID3v1 parser test и сборку; run #78 ранее подтвердил `:app:assembleDebug`, `:core:domain:testDebugUnitTest` и `:core:metadata:testDebugUnitTest`. Actions обновлены на Node 24 и закреплены SHA; path filters и concurrency восстановлены. В run #78 остались предупреждения `sdkmanager` deprecated (в том числе из `setup-android`) и не-strip-нутой `libandroidx.graphics.path.so`; сборка успешна. minSdk 24 — текущая техническая база; поддержка API 21–23 остаётся открытым продуктовом решением. Этап 2 частично выполнен.

## Этап 3. Сканирование и чтение тегов
- [x] Strict ID3v2 text decoder и bounded `Id3TextFrameReader` реализованы; frame-level diagnostics и TXX/TXXX поддержаны, composition в `DefaultMp3MetadataReader` добавлен отдельным этапом и проверяется CI.
- [~] Добавлен отдельный ID3v1 legacy charset decoder/catalog POC; 10 тестов прошли в CI run #80. Поддержка CP1251/CP1254 реализована на уровне декодирования поля, интеграции с parser/UI пока нет.
- [ ] Выбор файлов и папок через SAF.
- [ ] Сохранение persistable URI permissions.
- [ ] Рекурсивное сканирование.
- [~] Добавлен фиксированный ID3v1 trailer parser POC: проверка сигнатуры/размера, ID3v1.0/1.1 comment/track, явная кодировка и сырой unsigned genre index. Все 9 parser tests и сборка прошли в CI run #83 (commit `9e50161`). Parser пока не подключён к файловому reader и не разрешает жанры по таблице.
- [x] Определить общий read-only контракт `RandomAccessByteSource` (размер + точное чтение диапазона) между storage и metadata без зависимости metadata от Android `Uri`.
- [~] Реализован `ChannelRandomAccessByteSource` и SAF opener: проверка seekability, чтение точного диапазона, short-read loop, EOF и закрытие ресурса. JVM unit tests на границы/порядок чтения/close прошли в CI run #88; отдельная проверка поведения реальных SAF providers на устройствах ещё нужна.
- [x] Добавлен `Id3v1TrailerLocator`: проверяет сигнатуру `TAG` в каноническом конце файла; Lyrics3v2/APEv2 перед ID3v1 не сдвигают его 128-байтовый trailer. Для совместимости распознаётся и валидируется APEv2 после ID3v1. Все 10 synthetic tests прошли в CI run #99 (commit `1d54265`), включая malformed Lyrics3v2 и APEv2 перед каноническим ID3v1. Lyrics3v1 не реализован и не распознаётся.
- [x] Добавлен `Id3v1TagReader`: связывает locator и parser, поддерживает default ISO-8859-1 и явный legacy charset, возвращает offset/layout и отдельные статусы `NotPresent`, `MalformedApeV2`, `InvalidTrailer`. I/O exceptions не перехватываются, source остаётся во владении вызывающего кода. Все 8 reader tests и сборка прошли в CI run #98 на commit `90bd1e6`. `DefaultMp3MetadataReader` объединяет независимые ID3v1/ID3v2 probes; ID3v2 `Found` сохраняет raw layout и ordered text-frame outcomes. Resolver/precedence не реализованы.
- [x] Scanner различает `Unsupported` (распознаваемые, но пока не реализованные ID3v2 tag-level features: unsynchronisation, extended header, v2.2 compression, v2.4 footer) и `Rejected` (reserved flag bits/нарушенная структура). `Id3v2ScanOutcome` также получил `Unsupported`. Добавлены тесты на версионные допустимые флаги и reserved bits. Experimental indicator оставлен допустимым, поскольку не меняет frame layout; отдельный тест подтверждает это. CI #111 успешно проверил исправленное ожидание для extended header (commit `7b80b5b`).
- [x] Устранён риск буферизации всего ID3v2-тега в `Id3RawTagScanner`: overload для `RandomAccessByteSource` читает заголовки и padding чанками до 4 KiB, а frame payload пропускает по offset. Смещения в layout переведены на `Long`; старый ByteArray API сохранён. Тесты подтверждают пропуск большого APIC payload, сохранение владения source и propagation I/O errors. Fixture APIC исправлен для synchsafe size ID3v2.4. CI #100 выявил ошибку fixture, исправленную до повторной проверки.
- [x] `Id3TextFrameReader` подключён к `DefaultMp3MetadataReader`: обычные текстовые кадры читаются с лимитом payload 1 MiB, сохраняются исходный порядок и дубликаты; transformed frames не декодируются без обработки преобразований. TXX/TXXX разбираются отдельно как description + одно value. Для v2.2/v2.3 применяется одна строка до первого терминатора, для v2.4 допускаются несколько null-separated strings. TCON остаётся сырым текстом; genre mapping отложен. Composition и per-frame diagnostics прошли CI #125.
- [x] Зафиксировано архитектурное разделение discovery/structural validation, per-format parsing и metadata resolution в ADR-0002. `MetadataReadResult.Success` теперь возвращает независимые `Id3v1TagReadResult` и `Id3v2ScanOutcome`; `AudioMetadata` остаётся разрешённой проекцией, precedence/fallback задаются отдельной политикой. Изменение безопасно для текущего skeleton: проверены все Kotlin source files, usages прежнего контракта отсутствуют. ID3v2 outcome пока структурный (layout), не декодированные поля.
- [x] В `Id3RawTagScanner` добавлен настраиваемый `maxFrameCount` с default 16 384; превышение возвращает `Rejected`, а неположительный предел отклоняется аргументом. Тесты покрывают превышение, некорректный лимит и padding после достижения лимита. CI #103 успешно проверил commit `b89b269`.
- [ ] Зафиксировать политику разрешения конфликтов ID3v1/ID3v2 и fallback по отдельным полям. Приоритет пока не выбран; не вводить его неявно в reader.

- [ ] Legacy charset selector для ID3v1 (пер-файл override + default в профиле; каталог доступных кодировок уже подготовлен).
- [x] Strict decoder и bounded text-frame reader подключены в `DefaultMp3MetadataReader`; структурный layout и ordered per-frame outcomes возвращаются вместе, без разрешения конфликтов.
- [~] Добавлен `Id3TextFrameReader`: он читает только обычные text-information frames из проверенного raw layout, сохраняет порядок и дубликаты, проверяет frame-level transformations до чтения payload и ограничивает размер payload (default 1 MiB). TXX/TXXX разбираются отдельно как description + одно value. Тесты покрывают v2.2/v2.3/v2.4, transformed flags, oversized payload и независимую диагностику кадров; composition regression tests добавлены.
- [ ] Обработка пустых/повреждённых/неоднозначных тегов.
- [ ] Асинхронная обработка больших коллекций.

## Этап 4. Конструктор имён и транслитерация
- [ ] Переменные `{artist}`, `{title}`, `{album}`, `{album_artist}`, `{track}`, `{disc}`, `{year}`, `{genre}`, `{composer}`.
- [ ] Условные части шаблона.
- [ ] Режим «как есть» без изменения исходного написания.
- [ ] Отдельный режим транслитерации значений тегов на латиницу; без перевода и без изменения самих тегов.
- [ ] Офлайн-движок транслитерации с документированным покрытием письменностей и пользовательскими исключениями.
- [ ] Предупреждения для неоднозначных/неподдержанных фрагментов; отсутствие молчаливого удаления символов.
- [ ] Unicode-safe очистка имени.
- [ ] Настройка Unicode normalization (по умолчанию не менять).
- [ ] Проверка длины, дублей и конфликтов после транслитерации и очистки.
- [ ] Форматирование номера дорожки и сохранение режима/параметров в профиле.

## Этап 5. Редактирование ID3
- [ ] Выбор одного или нескольких MP3 и редактирование поддерживаемых текстовых полей.
- [ ] Различение отсутствующего, пустого и заполненного значения.
- [ ] Запись ID3v2.2/v2.3/v2.4 с кодировкой, допустимой соответствующей версией.
- [ ] Запись ID3v1 только при точной представимости значений; без усечения и замены на `?`.
- [ ] Режим записи: v2, v1 или обе версии с явной политикой синхронизации.
- [ ] Сохранение неизвестных кадров, обложек, комментариев и бинарных данных.
- [ ] Предпросмотр старых/новых значений, версии тега, кодировки и предупреждений.
- [ ] Безопасная запись через временную копию/замену с учётом возможностей SAF.
- [ ] Повторное чтение и проверка записанного результата.
- [ ] Проверка побайтной неизменности аудиопотока.
- [ ] Журнал, частичный успех и восстановление/откат.

## Этап 6. Предпросмотр и безопасное переименование
- [ ] Предпросмотр «текущее → новое».
- [ ] Проверка повторяющихся целевых имён.
- [ ] Проверка конфликтов с существующими файлами.
- [ ] Двухфазное переименование для циклических совпадений.
- [ ] Журнал каждого шага и частичных ошибок.
- [ ] Отмена с повторной проверкой конфликтов.
- [ ] Отдельное подтверждение для rename и tag write; изменение тегов не запускает rename автоматически.

## Этап 7. UX и профили
- [ ] Поиск, сортировка и фильтры.
- [ ] Сохранение профилей шаблонов, режима транслитерации и charset-настроек ID3v1.
- [ ] Русская локализация интерфейса при независимости от языка тегов.
- [ ] RTL и сложные Unicode-строки в интерфейсе/предпросмотре.
- [ ] Доступность и тёмная тема.

## Этап 8. Тестирование и выпуск
- [ ] Матрица ID3v1/ID3v2 кодировок, многоязычные строки и Unicode filenames.
- [ ] Транслитерация для набора письменностей, неоднозначные имена, ручные исключения и коллизии.
- [ ] Round-trip тесты записи всех поддерживаемых версий ID3.
- [ ] Сохранность неизвестных кадров, обложек, комментариев и аудиопотока.
- [ ] Внутренняя память и SD-карта.
- [ ] Отказ в разрешениях и частичный сбой.
- [ ] Проверка отсутствия потерь при записи непредставимых символов.
- [ ] LGPL notices и notices остальных зависимостей.
- [ ] Release APK и v1.0.0.

## Этап 9. Необязательное онлайн-обогащение метаданных
- [x] Зафиксирован offline-first и opt-in сценарий; MusicBrainz выбран основным кандидатом, Cover Art Archive — источником обложек.
- [x] Исследованы базовые требования AcoustID: application/client key и user key, fingerprint + duration, ограничения запросов и non-commercial условия.
- [x] Пользователь сообщил, что получил оба ключа AcoustID (application/client и user); сами значения не передавались в чат и не сохраняются в репозитории.
- [ ] Определить безопасную конфигурацию application/client key для релизной сборки; помнить, что ключ, включённый в APK, извлекаем и не является секретом.
- [ ] Реализовать отдельное локальное хранение user key через Android Keystore-backed storage; маскирование, замена и удаление ключа; исключить экспорт и логи.
- [ ] Реализовать явное согласие перед передачей fingerprint и duration; не отправлять исходный MP3, путь, имя файла или лишние данные.
- [ ] Реализовать AcoustID lookup и сопоставление результатов с MusicBrainz; корректно обрабатывать отсутствие MBID и несколько кандидатов.
- [ ] Добавить provider attribution, rate limiting, backoff и сетевые ошибки; не выполнять фоновые запросы.
- [ ] Проверить актуальные API-условия, ключевые требования и non-commercial/commercial ограничения непосредственно перед релизом.
- [ ] Покрыть тестами отсутствие ключей, неверные ключи, сетевые ошибки, отмену согласия и отсутствие автоматической записи тегов.

## Журнал изменений
| 2026-12-08 | CI #122 (run ID `47965814118`, commit `8c726a3`) успешно завершил `Build and test`; подтверждён composition baseline ID3v1 + ID3v2 raw scanner и тесты независимых tag outcomes. |
| 2026-12-08 | CI #125 (run ID `47967132313`, commit `0909e7d`) успешно завершил `Build and test`; подтверждены `DefaultMp3MetadataReader` composition с `Id3TextFrameReader`, декодирование TIT2 и независимые per-frame diagnostics. После этого прогона добавлен дополнительный raw-range regression test для неизвестного APIC frame; он ожидает CI. |
| 2026-12-07 | CI #119 (run ID `47878437346`, commit `89e8110`) успешно завершил `Build and test`: подтверждены version-specific text termination для v2.2/v2.3/v2.4, отдельная схема TXX/TXXX (description + one value) и сохранение TCON как raw text без genre mapping. |
| 2026-12-07 | CI #118 (run ID `47877725126`, commit `65fe881`) успешно завершил `Build and test` после исправления разделителей в TCON test fixtures. Этот прогон относится к предыдущей версии decoder; найденная при сверке ID3v2.2/v2.3/v2.4 разница в семантике терминаторов исправлялась отдельным последующим изменением. |
| 2026-12-07 | CI #116 (run ID `47833905557`, commit `9744b78`) успешно завершил `Build and test`, подтвердив исправление структуры TXXX test cases. В ходе последующего аудита ID3.org specs обнаружено, что decoder ошибочно применял multi-value splitting к v2.2/v2.3 и TXXX; исправление version-specific string termination и отдельный one-value TXXX parser подготовлены вместе с TCON raw-value regression tests. |
| 2026-12-07 | CI #113 (run ID `47732781216`, commit `974ec23`) успешно завершил сборку и тесты bounded ID3 text-frame reader: проверены v2.2/v2.3/v2.4, порядок/дубликаты, transformed frames, payload limit и per-frame diagnostics. Затем TXX/TXXX выделены в отдельную ветку декодирования: description отделяется от одного или нескольких values, поддерживаются кодировки существующего strict decoder, пустое описание/значение сохраняются; отсутствие разделителя и transformed payload не декодируются. Новые TXX/TXXX tests ожидают CI. |
| 2026-12-07 | В scanner и публичном scan outcome разделены unsupported ID3v2 features и malformed/reserved flags. Добавлены тесты для v2.2/v2.3/v2.4; CI ожидается. |
| 2026-12-07 | `MetadataReadResult.Success` переведён с единственного `AudioMetadata + id3Version` на независимые ID3v1 и ID3v2 scan outcomes. Добавлен `Id3v2ScanOutcome` с `Found(layout)`, `NotPresent`, `Rejected(reason)`; текстовое декодирование и merge не приписываются этому структурному результату. Изменение пока ожидает CI. |
| 2026-12-07 | CI #103 (`47729740810`, commit `b89b269`) успешно прошёл после исправления проверки padding на границе `maxFrameCount`. Добавлен ADR-0002: ID3v1/ID3v2 читаются и диагностируются независимо; нормализация в `AudioMetadata` вынесена в отдельный resolver, precedence/fallback остаются отложенными. Отдельно зафиксированы ограничения размера text-frame payload и запрет декодировать transformed frames без их обработки. |
| Дата | Изменение |
|---|---|
| 2026-12-07 | Ограничен рост `Id3RawTagScanner.frames`: `maxFrameCount` по умолчанию 16 384, настраивается вызывающим кодом; превышение закрывается fail-closed. Добавлены тесты на превышение, некорректный лимит и допустимый padding после достижения лимита; ожидается CI. |
| 2026-12-07 | CI run #98 (workflow run ID `47722101792`, commit `90bd1e6`) успешно завершил `Build and test`; подтверждены `Id3v1TagReader` и исправление теста после failure #97. |
| 2026-12-07 | CI run #99 (workflow run ID `47726094300`, commit `1d54265`) успешно завершил `Build and test`; подтверждены все 10 `Id3v1TrailerLocator` tests, включая два новых malformed-preceding-layout cases. |
| 2026-12-07 | Добавлен потоковый по структуре `Id3RawTagScanner.scan(RandomAccessByteSource)` в commit `30dc04c`: чтение frame headers и padding ограничено запросами до 4 KiB, payload пропускается без копирования. Layout offsets переведены на `Long`; добавлены три теста. CI #100 (`47728260287`) обнаружил неверное кодирование размера APIC fixture: использовался v2.3 вместо synchsafe v2.4. Исправлено в `7e895d7`; overlap assertion теперь проверяет пересечение диапазонов. CI #101 первая попытка упала до компиляции из-за недоступного Gradle plugin `org.jetbrains.kotlin.plugin.compose:2.4.10`; повторная попытка выполняется. |
| 2026-12-07 | Добавлены два negative-layout tests: malformed Lyrics3v2 и malformed APEv2 перед каноническим ID3v1. Они проверяют, что корректный trailer остаётся адресуемым по фиксированному EOF offset; ожидается CI. |
| 2026-12-07 | CI run #95 (workflow run ID `47719887407`, commit `ce7b009`) успешно завершил `Build and test`; этим подтверждены исправление APEv2 offset arithmetic и 8 тестов `Id3v1TrailerLocator`. Run #94 выявил смешение `Int`/`Long`, исправленное явным `toLong()`. |
| 2026-12-07 | Добавлен `Id3v1TagReader` и 8 тестов. CI run #97 завершился failure на compileDebugUnitTestKotlin: тест передал String в helper с параметром ByteArray. Исправлено явным `toByteArray(Charsets.ISO_8859_1)` в commit `90bd1e6`; последующий CI #98 прошёл. |
| 2026-12-07 | CI run #88 (workflow run ID `47716146524`, commit `56d684d`) успешно завершил `:app:assembleDebug`, `:core:domain:testDebugUnitTest` и `:core:metadata:testDebugUnitTest`; run #85 был отменён и не считается проверкой итогового кода. SAF range source покрыт JVM unit tests; проверка реальных SAF providers остаётся отдельной задачей. |
| 2026-12-07 | Добавлен `Id3v1TrailerLocator` и 8 synthetic tests: канонический ID3v1 после Lyrics3v2/APEv2, совместимый поиск ID3v1 перед завершающим APEv2, валидация APEv2 header/footer/item bounds и отказ на malformed footer. CI run #94 (`99f4088`) выявил Kotlin compile error в смешении Int/Long при вычислении начала APEv2 header. Исправлено явным `toLong()` в commit `ce7b009`; CI run #95 ожидается. Run #93 (`13394de`) был отменён из-за нового push. Успешного подтверждения locator пока нет. |
| 2026-12-07 | Дополнительно разобран полный лог CI run #68: `setup-java@v4` и Actions на Node 20 выдавали deprecation warnings; после обновления workflow на `setup-java@v6`, `setup-android@v4` и `setup-gradle@v6` эти предупреждения в run #83 не повторяются. `punycode` warning был только в #68 и не воспроизвёлся в #82. Предупреждение о `libandroidx.graphics.path.so` сохраняется в #83: native library попадает в APK без stripping; сборка успешна, но причину strip failure ещё следует выяснить при необходимости оптимизации APK. |
| 2026-12-07 | CI run #83 (workflow run ID `47715012352`, commit `9e50161`) успешно завершил сборку и тесты после исправления проверки ID3v1.0 comment padding. Run #82 (`47714944657`) был отменён, а не успешен; run #81 (`47711338326`) успешно проверял предыдущий commit. В логе #83 остались предупреждения `sdkmanager` deprecated и невозможность strip-нуть `libandroidx.graphics.path.so`; ошибок Kotlin/Gradle нет. Архитектурная проверка обнаружила прямую зависимость `Mp3MetadataReader` от Android `Uri`; reader переведён на `RandomAccessByteSource`, добавлены SAF-backed channel source и тесты диапазонного чтения. |
| 2026-12-07 | `Id3TextFrameDecoder` POC расширен до 14 тестов: дополнительно проверены запрещённый BOM для UTF-16BE и смена byte order в одном кадре. CI run #78 успешен: сборка, domain tests и metadata tests проходят. Decoder пока не подключён к основному reader. |
| 2026-12-07 | CI run #80 успешно проверил ID3v1 decoder POC и 8 тестов. Каталог расширен: `preferred()` сохраняет короткий список распространённых charset в стабильном порядке, `available()` добавляет весь набор из `Charset.availableCharsets()`; добавлены тесты полноты и отсутствия дублей. Это не гарантирует идентичный список на Android runtime — требуется device-level проверка. |
| 2026-12-07 | По уточнению о старых MP3 добавлен `Id3v1TextDecoder` и динамический каталог legacy charset. Первоначальные 8 тестов покрывают Windows-1251/CP1251, Windows-1254/CP1254, ISO-8859-1, padding и неизвестную кодировку. Это POC уровня отдельного поля; полный ID3v1 parser и selector UI ещё не готовы. В требования добавлен отдельный compatibility mode для ID3v2 encoding byte 0, который остаётся выключенным по умолчанию. |
| 2026-12-07 | CI run #75 успешно завершил `:app:assembleDebug`, `:core:domain:testDebugUnitTest`, `:core:metadata:testDebugUnitTest` на commit `fe0c354`. API 37.1 устанавливается явно; Actions обновлены на Node 24 и закреплены SHA; path filters и concurrency восстановлены. В логах #75 остались предупреждения `sdkmanager` deprecated (в том числе из `setup-android`) и `libandroidx.graphics.path.so` не удалось strip-нуть, поэтому библиотека включена без stripping. `punycode` deprecation warning в #75 не воспроизвёлся. |
| 2026-12-07 | CI run #68 успешно завершил сборку и оба unit-test набора. Аудит обнаружил устаревшие версии Actions и зависимость от предустановленного API 37.1; workflow обновлён и теперь устанавливает точную платформу самостоятельно. |
| 2026-12-07 | CI run #65: установка Android SDK 37.1 и Gradle прошла успешно; сборка дошла до manifest merger. Выявлено реальное требование `material3-ripple:1.5.0` — minSdk 24. `app/build.gradle.kts` обновлён с minSdk 21 до 24; это временная техническая совместимость, решение о поддержке API 21–23 отложено до отдельной оценки. Требовался повторный CI. 
| 2026-12-07 | CI run #64: Android SDK 37.0 и Gradle установились; `core:domain:testDebugUnitTest` и `core:metadata:testDebugUnitTest` прошли. Сборка приложения остановлена на AAR metadata: Compose 1.13.1 требует API 37.1. Обновлены `compileSdkMinor = 1` и SDK platform `android-37.1`; run #65 проверял исправление. |
| 2026-12-07 | Исправлен `Id3RawTagScanner.scan`: короткий файл без сигнатуры `ID3` теперь возвращает `NotPresent`, а короткий файл с сигнатурой — `Rejected`. В CI run #64 все 13 metadata unit tests прошли. |
| 2026-12-07 | После добавления scanner POC и CI diagnostics получен run #56: build failure; job logs снова недоступны (`BlobNotFound`). Никаких причин сбоя не приписывать без логов. Добавлены дополнительные unit cases для reserved flags и неизвестных frame IDs. |
| 2026-12-07 | Добавлен первый fail-closed ID3 raw scanner POC (v2.2/v2.3/v2.4 простые теги), тесты на границы/порядок/flags/padding; тесты ещё не выполнены. CI расширен metadata unit tests, environment diagnostics и Gradle stacktrace. Последний run #46 failure, logs endpoint BlobNotFound; причина не установлена. |
| 2026-12-06 | Репозиторий создан и проверен: private, права admin/push. |
| 2026-12-06 | Добавлена проектная документация: README, требования, техническое исследование, ADR-0001. |
| 2026-12-06 | Ветка feature/android-skeleton создана от main. |
| 2026-12-06 | Уточнены требования: любые языки и письменности; ID3v2 charset per frame; ID3v1 default ISO-8859-1 с пользовательским legacy charset. |
| 2026-12-06 | По исходникам Jaudiotagger зафиксированы риски silent fallback; добавлен пункт raw validation. |
| 2026-12-06 | Добавлен Android/Compose multi-module skeleton и CI; сборка пока не проверена из-за отсутствия Android SDK и wrapper JAR в рабочей среде. |
| 2026-12-06 | По дополнительным требованиям расширен scope: независимый режим транслитерации имён на латиницу и редактирование ID3v1/v2. Обновлены README, REQUIREMENTS, TECHNICAL_RESEARCH и ADR-0001. Реализация функций не начата. |
| 2026-12-06 | По согласию пользователя добавлен отдельный этап необязательного онлайн-обогащения: MusicBrainz, Cover Art Archive и перспективно AcoustID. Зафиксированы opt-in, приватность, rate limits, лицензии и ручное подтверждение записи. |
| 2026-12-06 | Writer audit: Jaudiotagger Kotlin сохраняет Unknown frame body в части сценариев, но writer теряет frame flags/extended header/footer и пропускает не кодируемые кадры; ID3v1 молча заменяет символы на '?'. Mp3agic умеет писать v2.3/v2.4, но upstream неактивен и v2.2 не пишет. Ни один вариант пока не принят. |
| 2026-12-06 | Transliteration audit: Android ICU Transliterator доступен только с API 29 и его ID/данные зависят от версии Android/устройства; ICU4J — более воспроизводимый кандидат для API 21+, но нужны проверки desugaring, размера и покрытия. |
| 2026-12-06 | Уточнён аудит mp3agic по исходникам: v2.3/v2.4 frame data, frame flags, extended header/footer сериализуются; это перспективный кандидат для прототипа, но v2.2 не пишет, upstream неактивен, Android/SAF и ID3v1 не проверены. |
| 2026-12-06 | После обновления ветки обнаружен запуск Android CI #22 для commit 04c5194: build завершился failure. Получить логи через доступный GitHub API не удалось (BlobNotFound); причину не угадывать, этап 2 остаётся частичным. |
| 2026-12-06 | Углублён аудит mp3agic: обнаружены silent parser break, сортировка frame IDs вместо сохранения исходного порядка, потеря reserved flags и lossy ID3v1 writer. Уточнён путь NIO desugaring для minSdk 21; mp3agic не признан безопасным без внешнего raw validator. |
| 2026-12-06 | Уточнена ICU-совместимость: android.icu package API 24, Transliterator API 29; ICU4J 79.1 официально поддерживает Java 11+ и заявляет Android API 21+ при возможном desugaring. Добавлены проверки APK size/R8 и тесты на minSdk. |
| 2026-12-06 | Проверен TagLib 2.2.1: есть Android NDK build guide и UnknownFrame, но render обнуляет frame flags, пропускает extended header, отбрасывает не 4-символьные IDs и frames с tag-alter-preservation. Все три writer-кандидата пока не проходят строгие требования. Добавлен план raw-preserving writer proof-of-concept. |
| 2026-12-06 | Добавлена обязательная тестовая матрица writer/transliteration: ID3v2.2/2.3/2.4, malformed/unknown frames, flags, unsync/CRC/footer, SHA-256 аудиорегиона, SAF partial failures и набор письменностей. |
| 2026-12-06 | Повторно запущен Android CI run #22; job build снова failure. Логи и шаги недоступны через API (BlobNotFound/empty steps), поэтому причина не определена и сборка не считается подтверждённой. |
| 2026-12-06 | Для прототипа зафиксирован базовый ICU preset Any-Latin; Latin-ASCII. Добавлено требование не удалять остаточные non-ASCII символы и не путать общий script transliteration с языковой романизацией. |
| 2026-12-07 | Пользователь подтвердил получение обоих ключей AcoustID: application/client и user. Секретные значения не передаются в чат и не фиксируются в Git; в этапе 9 добавлены отдельные задачи по конфигурации client key и безопасному хранению user key. |
