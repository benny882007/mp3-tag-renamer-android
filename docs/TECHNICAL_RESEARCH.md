# Техническое исследование

Дата обновления: 2026-12-09

## 1. Краткий вывод и текущее состояние

Приложение сохраняет метаданные как Unicode-текст, не привязываясь к языку. ID3v2 задаёт кодировку на уровне текстового кадра; ID3v1 не содержит маркера кодировки, поэтому legacy charset передаётся явно вызывающим кодом.

**Текущая реализация не использует Jaudiotagger.** Библиотека `io.github.darkstar085:jaudiotagger-kt:1.0.1` рассматривалась на этапе исследования, но была удалена как runtime dependency: проект использует собственные ID3v1 locator/parser/reader и ID3v2 scanner/text decoder. Writer не реализован. Ниже оставлен исторический анализ библиотеки как основание отказа от интеграции, а не описание текущего runtime.

## 2. Историческая оценка Jaudiotagger Kotlin (не используется)

- Проект: https://github.com/Darkstar085/Jaudiotagger-kotlin
- Maven: `io.github.darkstar085:jaudiotagger-kt:1.0.1`
- Лицензия: LGPL-2.1.
- Заявленная поддержка Android: API 21+.

### Подтверждено по исходникам
- ID3v2-декодер распознаёт:
  - encoding byte 0 — ISO-8859-1;
  - encoding byte 1 — UTF-16 с BOM;
  - encoding byte 2 — UTF-16BE;
  - encoding byte 3 — UTF-8.
- Маркер кодировки читается из каждого текстового кадра.
- Для ID3v2.2/v2.3 спецификация допускает значения 0 и 1; UTF-16BE и UTF-8 — ID3v2.4.
- ID3v1 reader библиотеки декодирует байты как ISO-8859-1; поле кодировки в самом ID3v1 отсутствует. В реальных коллекциях встречаются локальные code pages (например, Windows-1251/1254), поэтому одной спецификационной кодировки недостаточно для корректного отображения исторических файлов.
- При записи ID3v1 символы за пределами ISO-8859-1 заменяются на `?`. Поэтому такой write path нельзя использовать без изменения: это нарушает требование отсутствия потери данных.
- Реализация UTF-8 использует lenient decode; некорректные последовательности могут заменяться U+FFFD без отдельного сигнала.
- Неизвестный encoding byte может сводиться к ISO-8859-1. Это поведение не подходит для строгой диагностики.

### Вывод по чтению
Использовать Jaudiotagger Kotlin как кандидата для чтения, но перед интеграцией добавить raw validation ID3 frames. Для ID3v1 потребуется отдельное чтение исходных байтов и декодирование выбранной пользователем кодировкой. Добавлен отдельный `Id3v1TextDecoder` POC и динамический каталог доступных charset: он не угадывает кодировку, а строго декодирует после явного выбора; тесты покрывают Windows-1251, Windows-1254 и ISO-8859-1. Следует проверить доступность кодировок на минимально поддерживаемых версиях Android. Если библиотека не предоставляет достаточно низкоуровневых данных, добавить собственный read-only ID3 frame validation слой или исправление upstream.

## 3. Запись ID3: обязательная проверка перед реализацией

Добавление редактирования тегов меняет архитектурный объём: модуль metadata должен иметь отдельные интерфейсы чтения и записи, а writer нельзя выбирать только по наличию API `write`.

### Требования к writer
1. Раздельно поддержать чтение, изменение и запись ID3v1, ID3v2.2, ID3v2.3 и ID3v2.4; фактическая матрица поддержки будет зависеть от проверенной библиотеки.
2. Для ID3v2 выбирать допустимую кодировку текстовых кадров с учётом версии:
   - v2.2/v2.3: ISO-8859-1 или UTF-16 с BOM;
   - v2.4: ISO-8859-1, UTF-16 с BOM, UTF-16BE или UTF-8.
3. Проверить сохранение неизвестных кадров, обложек (APIC/PIC), комментариев, пользовательских кадров и бинарных данных при редактировании одного текстового поля.
4. Проверить, что writer не перекодирует и не перезаписывает аудиопоток и не повреждает расширенный заголовок, unsynchronisation, padding и прочие особенности файла.
5. Не допускать потерь: никакой тихой замены на `?`, удаления непредставимых символов или обрезки поля.
6. Для ID3v1 проверить длины фиксированных полей, ID3v1.1 track byte и кодирование. ID3v1 не способен хранить произвольный Unicode. Если точная запись невозможна, операция должна быть отклонена для ID3v1, а пользователь может выбрать ID3v2.
7. Поддержать стратегию записи: только v2, только v1 или обе версии. При записи обеих версий нужна явная политика разрешения различий и отчёт о полях, которые не представимы в v1.
8. Запись должна быть транзакционно безопасной настолько, насколько позволяет SAF: работать через временную копию/документ, проверить результат повторным чтением и только затем заменять оригинал. Если провайдер не позволяет безопасную замену, предупредить и не обещать атомарность.
9. После записи перечитать теги и сравнить их с целевыми значениями; сохранить отчёт и возможность восстановления из резервной копии, если это поддерживается.

### Решение по библиотеке записи
Не объявлять Jaudiotagger Kotlin окончательным writer до аудита исходников и тестовых round-trip файлов. Сравнить его writer с альтернативами, проверить Android совместимость и лицензию. При необходимости выделить собственный безопасный writer adapter или заменить библиотеку. Это исследование должно предшествовать реализации пакетной записи.

## 4. Языки, Unicode и кодировки

1. Хранить значения в Unicode String без перевода и транслитерации.
2. Декодировать каждый ID3v2 text frame по его собственному encoding byte.
3. Для ID3v1 использовать ISO-8859-1 как спецификационный default, но предоставить настройку legacy charset. Основные кандидаты: Windows-1250…1258, KOI8-R/U, IBM866, Shift_JIS, EUC-JP, GBK/GB18030, Big5, EUC-KR и UTF-8 (последний — только как фактически встречающийся нестандартный вариант); показывать только реально доступные на устройстве кодировки.
4. Не полагаться на автоопределение как на гарантированный результат. Профиль хранит кодировку по умолчанию, но отдельный файл может иметь индивидуальное переопределение; при неоднозначности пользователь сравнивает варианты до применения.
5. Для некорректно размеченных ID3v2 кадров encoding byte 0 остаётся ISO-8859-1 в строгом режиме. Отдельный совместимый режим может позволить переинтерпретировать такие байты в выбранной legacy-кодировке (например, CP1251), но не должен менять стандартную обработку encoding byte 1/2/3 и не должен включаться автоматически.
6. Для некорректных/неизвестных ID3v2 encodings показывать предупреждение.
7. Тестировать CJK, RTL, combining marks, emoji и Unicode filenames.
8. Не нормализовать Unicode по умолчанию.
9. При записи проверять, что кодировка может точно представить каждую строку. Никаких silent fallback и потери символов.

## 5. Транслитерация имён файлов

Режим транслитерации — отдельная настройка формирования имени, не настройка редактирования тегов.

- Режимы: «как есть» и «транслитерация на латиницу».
- Применять преобразование к значениям тегов до подстановки в шаблон, чтобы шаблон, разделители и служебные символы оставались под контролем приложения.
- Не переводить текст. Результат должен быть латинской записью исходного звучания/написания настолько, насколько позволяют правила конкретной письменности.
- Реализация должна быть полностью офлайн. Оценить Android ICU Transliterator и/или включённую в приложение ICU4J/другую библиотеку с проверкой размера, лицензии и поддержки нужных скриптов.
- Нельзя обещать одинаково корректный результат для всех письменностей: правила зависят от языка, диалекта, имён собственных и системы романизации. Для неоднозначных случаев нужны ручная правка и пользовательские исключения.
- Если библиотека не может транслитерировать символы, не удалять их молча. Показать непереведённый фрагмент/предупреждение и оставить возможность использовать исходное имя.
- Проверку длины, допустимых символов, дубликатов и конфликтов выполнять после транслитерации.
- Режим и параметры транслитерации сохранять в профиле. ID3 остаётся без изменений, пока пользователь отдельно не запускает редактор тегов.

## 6. Android Storage Access Framework

1. Пользователь выбирает дерево через `ACTION_OPEN_DOCUMENT_TREE` или отдельные файлы через `ACTION_OPEN_DOCUMENT`.
2. Приложение сохраняет доступ через `takePersistableUriPermission`.
3. Каталоги и документы перечисляются через `DocumentsContract`.
4. Для чтения открывается дескриптор через `ContentResolver.openFileDescriptor(uri, "r")`.
5. Для записи необходимо отдельно проверить режимы открытия, поддержку создания временного документа, замены/удаления и переименования у каждого типа провайдера.
6. Для rename проверяется `FLAG_SUPPORTS_RENAME`, затем вызывается `DocumentsContract.renameDocument`; сохраняется возвращённый URI.
7. Для записи ID3 нельзя считать простое открытие URI в режиме `"w"` безопасной атомарной заменой.
8. Если провайдер не предоставляет безопасного пути записи, показать ограничение и не повреждать оригинал.

## 7. Безопасный пакетный rename и tag write

- Сначала построить полный план операций и проверить все конфликты.
- Разделять операции изменения тегов и переименования: каждая имеет отдельный предпросмотр и подтверждение.
- По умолчанию редактирование тегов не должно автоматически запускать rename; пользователь может отдельно пересчитать имя после изменения тегов.
- Журналировать старые и новые значения тегов, целевые версии/кодировки, результат проверки и URI.
- При пакетной записи показывать частичный успех; не скрывать, какие файлы остались без изменений.
- Предусмотреть восстановление из сохранённой исходной копии там, где это безопасно и доступно.
- Проверять конфликты имён после транслитерации и очистки.
- Отмена должна повторно проверять текущее состояние, а не безусловно перезаписывать файлы.

## 8. Предварительные технические решения

| Область | Решение |
|---|---|
| Язык | Kotlin |
| UI | Jetpack Compose |
| Доступ к файлам | SAF |
| ID3 чтение | Собственные ID3v1 locator/parser/reader и ID3v2 scanner/text decoder; Jaudiotagger не используется |
| ID3 запись | Не выбрана; отдельный аудит writer и round-trip тесты обязательны |
| ID3v1 charset | ISO-8859-1 default + настраиваемый legacy charset при чтении; запись только при точной представимости |
| ID3v2 charset | По версии тега и требованиям стандарта |
| Внутреннее представление текста | Unicode String |
| Транслитерация | Отдельный офлайн-режим только для имени файла |
| Unicode normalization | Не менять по умолчанию |
| Минимальный Android API | App minSdk 24; library modules minSdk 21 |
| Сеть | Не добавлять сетевые разрешения |
| Хранение | Локальные профили и журнал |
| Запись | Через проверенный writer adapter и безопасный SAF workflow |

## 9. Каркас и выбранные версии инструментов

По официальным таблицам совместимости выбрана исходная связка:
- Android Gradle Plugin 9.5.0; требует Gradle 9.6.0 и JDK 17.
- Kotlin Compose compiler plugin 2.4.10.
- Compose BOM 2026.12.00.
- compileSdk 37, targetSdk 36, provisional minSdk 21.

Конфигурация реально используется и подтверждена GitHub Actions CI #179: APK assembly, unit tests domain/metadata/storage и Gradle Wrapper verification прошли. App minSdk 24, targetSdk 36; compileSdk 37.1; JDK 17; Gradle Wrapper 9.6.0.

Источники:
- AGP 9.5.0: https://developer.android.com/build/releases/agp-9-5-0-release-notes
- AGP/Gradle compatibility: https://developer.android.com/build/releases/about-agp
- Compose BOM: https://developer.android.com/develop/ui/compose/bom

## 10. Состояние среды разработки

Локальное состояние среды разработки может отличаться; воспроизводимая проверка проекта выполняется через Gradle Wrapper. Последний подтверждённый workflow CI #179 использовал JDK 17 и Android SDK Platform 37.1 / Build Tools 37.0.0, собрал APK и выполнил unit tests трёх core-модулей.

## 11. Источники ID3 и SAF
- Android `DocumentsContract`: https://developer.android.com/reference/android/provider/DocumentsContract
- Android SAF: https://developer.android.com/training/data-storage/shared/documents-files
- Jaudiotagger Kotlin README (исторический кандидат, не runtime dependency): https://github.com/Darkstar085/Jaudiotagger-kotlin
- ID3 text encoding implementation: https://github.com/Darkstar085/Jaudiotagger-kotlin/blob/main/src/commonMain/kotlin/org/jaudiotagger/kt/tag/id3/Id3TextEncoding.kt
- ID3v1 implementation: https://github.com/Darkstar085/Jaudiotagger-kotlin/blob/main/src/commonMain/kotlin/org/jaudiotagger/kt/tag/id3/Id3v1TagIo.kt


## 12. Необязательное онлайн-обогащение метаданных

Режим онлайн-поиска не отменяет offline-first архитектуру. Он не должен запускаться при старте приложения, сканировании каталога или чтении ID3. Только отдельное действие пользователя включает сетевой запрос.

### MusicBrainz — основной кандидат
Официальная документация: https://musicbrainz.org/doc/MusicBrainz_API
- Для публичных GET-запросов API key сейчас не требуется.
- Каждый запрос обязан содержать осмысленный User-Agent с названием приложения, версией и контактным URL/email.
- Документация требует не более одного запроса в секунду; при HTTP 503 нужно прекратить/замедлить запросы и использовать backoff.
- Поиск возвращает кандидатов; последующий lookup выполняется по MBID. Не смешивать recording, release и release-group: один recording может иметь несколько изданий, ремастеров и вариантов.
- Бесплатный режим документацией ограничен non-commercial use. Перед публикацией/коммерческим распространением проверить применимые планы и лицензионные условия.

### Cover Art Archive
Официальная документация: https://musicbrainz.org/doc/Cover_Art_Archive/API
- Использовать как дополнительный сервис изображений релиза по MusicBrainz Release MBID.
- Наличие и тип изображения зависят от релиза; обложка не должна считаться гарантированной.
- API может возвращать redirect и 404/503; корректно обрабатывать отсутствие обложки и ограничения.

### AcoustID — поздний этап, не MVP
Официальная документация: https://acoustid.org/webservice
- Идентификация по Chromaprint fingerprint + длительности; сервис связывает совпадения с MusicBrainz.
- Для каждого приложения требуется developer application key (client key).
- Для lookup с 1 января 2027 требуется также user API key; он предоставляется пользователем и не должен встраиваться в APK.
- Пользователь сообщил 2026-12-07, что получил оба типа ключей (application/client и user). Сами значения намеренно не передавались в чат, не записываются в документацию и не коммитятся.
- Application/client key — идентификатор приложения, а не секрет: если он включён в APK, его технически можно извлечь. Хранить значение вне исходников (например, в локальной/CI build configuration), не считать его защищённым от извлечения и не использовать как единственный механизм авторизации.
- User API key — пользовательский секрет. Хранить локально в Android Keystore-backed storage (например, через EncryptedSharedPreferences/современный поддерживаемый механизм), показывать замаскированным, позволять заменить/удалить; исключить из логов, crash reports, экспорта и backup, если это не защищено явно.
- Ограничение ориентировочно 3 запроса/с в соответствии с документацией; при HTTP 429 нужен backoff.
- Бесплатное использование — только non-commercial, коммерческое требует согласования.
- Передавать только fingerprint и duration, не полный MP3; получать отдельное согласие до передачи. Fingerprint всё равно является производным идентификатором аудио и должен быть описан в privacy notice.

### Общая архитектура и безопасность
- Ввести интерфейс уровня домена `MetadataProvider`, не связывать UI напрямую с конкретным HTTP API.
- Каждый адаптер возвращает нормализованные кандидаты с provider ID, MBID/внешними идентификаторами, полями, confidence/match evidence и ссылкой на источник.
- Разделять поиск по тексту, lookup по идентификатору и аудио fingerprinting — это разные сценарии.
- Не применять первый результат автоматически. Пользователь выбирает конкретный релиз/вариант, сравнивает значения по полям и отмечает, что обновить.
- Применение результатов запускает уже существующий отдельный ID3 write preview/confirmation; онлайн-поиск сам по себе ничего не записывает.
- Ввести кеш, дедупликацию одинаковых запросов, последовательный scheduler, лимиты и backoff; не выполнять массовый фоновый polling.
- В сетевом режиме показывать провайдера и источник каждого значения. Отсутствие результата не должно менять текущие теги.
- Не добавлять сетевое разрешение, пока не реализуется отдельная фича и не утверждены privacy/consent UX.

### Провайдеры, не утверждённые к интеграции
- Deezer: потенциальный вспомогательный каталог, но официальная документация/условия доступа и необходимость регистрации требуют повторной проверки.
- Discogs: потенциально полезен для физических изданий, каталожных номеров и вариантов релиза; до интеграции проверить актуальные API Terms, обязательную атрибуцию/ссылки, rate limits и применимость условий к приложению.


## 13. Первичный аудит writer-кандидатов

### Jaudiotagger Kotlin 1.0.1 — writer пока не принимать
Проверены исходники `Id3v1TagIo.kt`, `Id3v2TagWriter.kt`, `Id3v2TagReader.kt`, `Id3v2Frame.kt`, `AudioTagger.kt` и существующий `Id3v2WriteTest.kt`.

Подтверждённые сильные стороны:
- Есть write path для ID3v1 и ID3v2.2/2.3/2.4.
- ID3v2 writer выбирает ISO-8859-1, UTF-16 или UTF-8 по версии и содержимому.
- Unknown frames представлены raw body; тест проверяет сохранение набора frame IDs.
- Есть тесты round-trip версий и сравнение длины аудиоданных в отдельных сценариях.

Блокирующие проблемы:
1. ID3v1 writer заменяет символы вне Latin-1 на `?`; это прямая потеря данных.
2. ID3v2 reader при compressed/encrypted frames снимает служебные байты, сохраняет остаток как Unknown body, но модель Unknown не хранит исходные frame flags/служебный префикс.
3. ID3v2 writer записывает флаги каждого frame как нулевые. Для Unknown compressed/encrypted frames исходная семантика не восстанавливается.
4. Writer пересобирает заголовок с нулевыми flags, без extended header и footer. Reader умеет пропускать extended header, но writer не сохраняет его как исходную структуру.
5. При исключении во время сериализации кадр пропускается (`continue`), а не прерывает запись. Это нарушает требование «никакой тихой потери неизвестных данных».
6. Тест `unknownFramesSurviveRewrite` сравнивает только идентификаторы кадров, а не байты, flags, порядок и семантику.
7. Запись выполняется непосредственно в переданный FileIo. Библиотека не обеспечивает транзакционную временную копию/атомарную замену SAF-документа.

**Вывод:** библиотека остаётся кандидатом для чтения/модели, но текущий writer нельзя использовать для пользовательской записи без изменений и дополнительных тестов. До исправления writer должен работать в fail-closed режиме: если обнаружен кадр/флаг/структура, которую нельзя гарантированно сохранить, операция блокируется.

### mp3agic 0.9.1 — альтернативный кандидат, но не решение
Официальный репозиторий: https://github.com/mpatric/mp3agic
- Java library, заявляет чтение/запись ID3v1 и ID3v2.3/2.4; ID3v2.2 читает, но не записывает.
- Репозиторий прямо предупреждает, что больше активно не поддерживается.
- Дополнительная проверка исходников `AbstractID3v2Tag` и `ID3v2Frame` подтвердила хранение исходных frame data, большинства frame flags, extended header/footer и сериализацию frame objects; это более сильная база для сохранения неизвестных кадров, чем у текущего Jaudiotagger Kotlin writer.
- `Mp3File.save(newFilename)` создаёт новый файл и копирует MPEG frame region и custom trailing data; это лучше сочетается с безопасной staging-копией, но требует временного файла и копирования результата через SAF.
- ID3v2.2 всё равно не записывается; v2.2 reader поддерживается, но writer — нет.
- Upstream помечен как неактивно поддерживаемый. Нужно проверить Java NIO/Android compatibility, ID3v1 encoding/loss behavior, сохранность всех флагов/структур, точную побайтную неизменность аудиокадров и поведение на malformed tags.
- Поэтому mp3agic становится сильным кандидатом для отдельного прототипа v2.3/v2.4, но не может быть единственным writer для всего заявленного диапазона.

**Промежуточное решение:** не выбирать mp3agic как основной writer; оставить его для сравнительного аудита. Если ни одна библиотека не проходит строгие тесты, рассмотреть собственный ограниченный ID3 writer adapter с raw frame preservation, а не обещать поддержку всего стандарта.

## 14. Первичная оценка офлайн-транслитерации

### Android platform ICU
Официальный Android guide: https://developer.android.com/guide/topics/resources/internationalization
- `android.icu.text.Transliterator` доступен с API 29.
- Набор доступных transliterator IDs и данные могут отличаться между Android версиями и устройствами. Нельзя полагаться на один ID без runtime проверки.
- Это может дать компактный вариант для новых устройств, но не обеспечивает одинаковый результат для всех пользователей и не покрывает provisional minSdk 21.

### ICU4J как кандидат
Официальная документация: https://unicode-org.github.io/icu/userguide/icu4j/
- Предоставляет общий механизм transliteration и пакетируемые данные ICU/CLDR.
- Документация ICU указывает совместимость ICU4J с Android API 21+ (для отдельных версий/сценариев может потребоваться library desugaring); конкретную версию нужно выбрать и проверить сборкой.
- Пакетируемая версия предпочтительнее системного ICU, если требуется одинаковый результат на разных устройствах. Цена — размер APK и необходимость обновлять Unicode/CLDR данные вместе с приложением.
- Точный размер release APK и покрытие Latin transliterators пока не измерены.

### Технический вывод
- Не принимать platform ICU как единственный движок при minSdk 21 и требовании воспроизводимых результатов.
- ICU4J — основной кандидат для прототипа; проверить реально доступные IDs (например, script-to-Latin rules) и результаты для кириллицы, греческого, арабского, иврита, японского, китайского, корейского, тайского, деванагари и смешанного текста.
- Наличие общей транслитерации не означает корректную языковую романизацию имён. Нужны профиль/правила, примеры, предупреждения и пользовательские исключения.
- Сохранить исходное значение рядом с преобразованным результатом; неизвестные/неизменённые non-Latin символы не удалять автоматически.


### Уточнение по mp3agic после чтения исходников
Исходники `ID3v2Frame` и `AbstractID3v2Tag` показывают, что библиотека сохраняет байтовое содержимое кадра и отдельные флаги, а также поддерживает extended header/footer при сериализации. Это делает её более интересным кандидатом для ID3v2.3/2.4, чем предполагалось по краткому README. Ограничения остаются существенными: upstream неактивен, v2.2 не записывается, API сохранения файловой системой использует `Path`/NIO и требует SAF staging adapter. Проверка ID3v1 и реальные round-trip тесты ещё не завершены.


## 15. Статус проверки сборки
- GitHub Actions run #22 (push, commit `04c5194`) завершился со статусом `failure` на job `build`. Повторный запуск failed job завершился тем же результатом.
- В обоих запусках endpoint шагов вернул пустой список, а получение job logs завершилось `BlobNotFound`.
- Поэтому причина падения не установлена. Нельзя приписывать её AGP, Gradle, SDK или коду без лога.
- Локальная сборка также не выполнялась: в доступной среде отсутствуют Android SDK и Gradle Wrapper.
- Следующий шаг — открыть run #22 в GitHub Actions UI и проверить annotations/timing/runner startup; connector API не возвращает содержимое job logs. До этого считать build status failing/unverified, не passing.


### Дополнительные блокирующие замечания по mp3agic (исходники проверены 2026-12-06)

Проверены `ID3v2Frame.java`, `ID3v2FrameTest.java`, `AbstractID3v2Tag.java`, `ID3v1Tag.java`, `ID3v2TagFactory.java`, `ID3v23Tag.java`, `ID3v24Tag.java`, `Mp3File.java`, `FileWrapper.java`.

1. **Парсер может молча оборвать чтение кадров.** `AbstractID3v2Tag.unpackFrames()` перехватывает `InvalidDataException` и делает `break`. Кадры после некорректного/неподдержанного блока не попадают в модель; последующая сериализация может их потерять, а вызывающий код не получает признака неполного разбора. Нужен отдельный строгий raw scanner и fail-closed проверка полного покрытия области кадров.
2. **Порядок разных frame IDs не сохраняется.** Набор кадров хранится в `TreeMap`, а writer перебирает `frameSets.values()`; группы сериализуются по сортировке ID. Порядок кадров внутри одной группы сохраняется, но исходное взаимное расположение разных групп — нет. Для строгого сохранения требуется собственная модель исходной последовательности или отказ от rewrite при неподдерживаемом сценарии.
3. **Зарезервированные frame flag bits не сохраняются.** `ID3v2Frame.unpackFlags()` извлекает только известные флаги, `packFlags()` генерирует только эти флаги. Неизвестные/зарезервированные биты будут очищены. До записи нужно отдельно валидировать reserved bits и запрещать rewrite при неожиданном значении.
4. **ID3v1 writer lossy.** `ID3v1Tag.packField()` использует default ISO-8859-1 и ограничивает исходную строку по количеству UTF-16 char, после чего `String.getBytes(ISO-8859-1)` может заменить непредставимые символы на replacement byte. Кроме того, ограничение символов не эквивалентно проверке фактической длины в байтах. Writer нельзя использовать для пользовательских значений без собственной строгой предварительной проверки кодировки и длины.
5. **ID3v2.2 не записывается.** Factory умеет читать v2.2, но нет writer-реализации, способной безопасно сохранять старые 3-символьные frame IDs.
6. **SAF не поддерживается напрямую.** `Mp3File` строится через `Path`/NIO и читает локальный файл; для SAF нужен локальный staging file, проверка доступного места, копирование и последующая запись в destination URI. Android core-library desugaring с NIO-вариантом может покрывать часть требуемых API на API 21+, но его нужно включить и проверить; нельзя считать это автоматически решённым.
7. **Аудиоданные.** `saveMpegFrames()` копирует диапазон MPEG frame region блоками без декодирования, что потенциально сохраняет сами байты аудиокадров. Но это пока не доказательство: требуется тестировать SHA-256 исходного и выходного MPEG frame region на CBR/VBR, Xing/Info, ID3v1/v2, custom trailing data и malformed files.
8. Метод `ID3v2Frame.packHeader()` пишет заголовочные байты в абсолютные offsets 0/4/8, игнорируя переданный offset. Внутренний `AbstractID3v2Tag` использует `frame.toBytes()` с отдельным массивом, поэтому обычный путь сериализации не зависит от этого дефекта; однако публичный `toBytes(byte[], offset)` небезопасен для записи во встроенную область буфера и должен быть исключён из adapter path или исправлен.

**Обновлённый вывод:** mp3agic — не готовый безопасный writer. Он остаётся полезным источником кода/прототипа для v2.3/v2.4, но для строгой сохранности всё равно потребуется собственный pre-parser, fail-closed validation и, вероятно, patch/fork либо собственная сериализация. Не принимать его как единственную библиотеку записи.

### SAF и NIO desugaring
Android предоставляет отдельную NIO-спецификацию core library desugaring (`desugar_jdk_libs_nio`), включающую поддержку ряда `java.nio.file` и channel API на старых API levels. Это может снять часть барьера mp3agic для minSdk 21, но:
- NIO desugaring увеличивает размер приложения;
- есть неподдерживаемые операции/ограничения на API ниже 26;
- нужно подтвердить конкретные используемые методы `Files`, `Paths`, `Path`, `SeekableByteChannel` в актуальной таблице поддержки и instrumented тестом на API 21/23/25.
Источник: https://developer.android.com/studio/write/java11-nio-support-table

### Уточнение по ICU4J и платформенному ICU
- Android package `android.icu` доступен начиная с API 24; конкретный `android.icu.text.Transliterator` — с API 29. Эти два уровня API нельзя смешивать.
- На Android platform ICU использует данные устройства и меняющиеся вместе с Android версии ICU/CLDR/Unicode, поэтому результаты могут различаться между устройствами.
- На 2026-12-06 последняя официальная ICU4J — 79.1; ICU 79 требует Java 11+ и официально указывает, что должен работать на Android API 21+, возможно с library desugaring.
- ICU4J 79.1 — кандидат для прототипа, но в проекте пока нет core-library-desugaring конфигурации и зависимости. Требуются compile/runtime tests, transliterator ID discovery, тесты реальных письменностей и APK size/R8 анализ.
Источники:
- https://unicode-org.github.io/icu/download/79.html
- https://developer.android.com/guide/topics/resources/internationalization
- https://developer.android.com/reference/android/icu/text/Transliterator


## 16. Сравнение TagLib как дополнительного writer-кандидата

Проект: https://github.com/taglib/taglib
Официальная документация: https://taglib.org/api/
Android build guide: https://github.com/taglib/taglib/blob/master/INSTALL.md

Положительные стороны:
- Активный C++ проект с релизом TagLib 2.2.1 от 2026-03-07.
- Официальная инструкция содержит сборку для Android через NDK/vcpkg и запуск unit tests на устройстве.
- Есть ID3v2::UnknownFrame, который сохраняет неизвестное содержимое кадра и возвращает его при renderFields().
- Поддерживает Unicode, ID3v1 и ID3v2; C++ API можно связать с Kotlin через JNI или C binding.
- Поддерживаемые форматы можно конфигурировать, чтобы уменьшить native binary size.

Блокирующие замечания по проверенному исходнику:
1. `ID3v2::Frame::Header::render()` формирует два байта frame flags как нулевые. Известные и неизвестные исходные flags не сохраняются при перезаписи.
2. `ID3v2::Tag::render()` содержит TODO по сериализации extended header; текущая реализация не сохраняет его как полноценную структуру.
3. Tag render пропускает кадры с tag-alter-preservation flag, а кадры с frame ID длиной не 4 байта отбрасывает. Это означает потерю части неизвестных кадров и невозможность сохранить ID3v2.2 frame IDs при записи.
4. UnknownFrame сохраняет payload, но не делает round-trip безопасным, если header flags теряются.
5. Интеграция Android требует CMake/NDK, ABI сборок, native библиотек, JNI/C binding и отдельной диагностики ошибок. Это существенно сложнее чистого Kotlin/Java решения.

**Вывод:** TagLib лучше подходит для чтения/извлечения неизвестных payload и как reference implementation, но его стандартный render path также не удовлетворяет строгому требованию сохранения всех неизвестных данных. Не принимать его writer без патча и специализированного тестового набора.

### Сводное решение по writer
На данный момент:
- Jaudiotagger Kotlin — writer не проходит из-за потери flags/структур и silent frame skip.
- mp3agic — writer не проходит из-за silent parser break, изменения порядка frame groups, потери reserved flags и lossy ID3v1.
- TagLib — writer не проходит из-за нулевых frame flags, отсутствия extended-header rendering и отбрасывания некоторых кадров.

Наиболее рациональное направление для прототипа — **ограниченный raw-preserving ID3 writer**, который:
1. читает исходный tag header и весь набор frame records как сырые байтовые диапазоны;
2. строго валидирует размеры/границы/версии/флаги; любой неполный или некорректный разбор отменяет операцию;
3. меняет только поддерживаемые текстовые frames (и только известные поля), остальные frame records копирует побайтно и в исходной последовательности;
4. сохраняет неизвестные/бинарные payload и flags без декодирования;
5. явно обрабатывает tag-level/per-frame unsynchronisation, extended headers, footer, padding и CRC; если структура не поддержана или требует пересчёта, операция блокируется, а не упрощается;
6. ID3v1 writer использует CharsetEncoder с CodingErrorAction.REPORT, проверяет байтовую длину каждого поля и не делает replacement/truncation;
7. пишет только в staging-копию, затем повторно разбирает, сравнивает raw frames и SHA-256 MPEG frame region, и лишь после успешной проверки передаёт результат в SAF.
Это не означает, что собственный writer уже выбран окончательно: перед реализацией нужно сделать proof-of-concept на нескольких реальных файлах и оценить полноту ID3v2.2/2.3/2.4.
Источники:
- https://github.com/taglib/taglib/blob/master/taglib/mpeg/id3v2/id3v2tag.cpp
- https://github.com/taglib/taglib/blob/master/taglib/mpeg/id3v2/id3v2frame.cpp
- https://github.com/taglib/taglib/blob/master/taglib/mpeg/id3v2/frames/unknownframe.cpp
- https://github.com/taglib/taglib/blob/master/INSTALL.md


### Лицензия ICU4J
Исходный репозиторий ICU использует Unicode License V3 (SPDX `Unicode-3.0`); в дистрибутив также включены сторонние notices/data license terms. Перед включением ICU4J в APK необходимо:
- добавить полный актуальный ICU LICENSE/third-party notices в каталог лицензий приложения;
- проверить, какие встроенные ICU data files и third-party notices попадают в выбранный artifact;
- не удалять notices при R8/minification и при сборке split APK.
Источник: https://github.com/unicode-org/icu/blob/main/LICENSE


## 17. Минимальная тестовая матрица raw-preserving writer

Эта матрица — критерий допуска writer к пользовательской записи, а не утверждение, что тесты уже реализованы.

### ID3 fixtures
- ID3v2.2: 3-byte frame IDs, 24-bit frame sizes, multiple frames, unknown frame IDs, PIC artwork.
- ID3v2.3: Latin-1 and UTF-16 frames; multiple COMM/TXXX/APIC; tag-level unsynchronisation; extended header; extended header with CRC; padding; compressed/encrypted/grouped frames.
- ID3v2.4: UTF-8/UTF-16BE/UTF-16/Latin-1 per frame; frame-level unsynchronisation; DLI; footer; extended header; multiple pictures and user text.
- Both ID3v1 and ID3v2 present; ID3v1 only; no ID3 tags; ID3v2 plus APE/Lyrics3/trailing custom data.
- Unknown binary frames, private frames, chapters/TOC, embedded objects, duplicate frame IDs and unusual frame order.
- Malformed fixtures: truncated header, frame size overflow, invalid synchsafe bytes, invalid frame IDs, invalid flags, invalid footer, incomplete extended header, truncated compressed/encrypted prefixes.

### Assertions
1. Every source byte in tag region belongs to a validated header, frame, extended-header/footer or padding segment; unaccounted bytes cause rejection.
2. Untouched frame records preserve exact byte sequence, payload, flags and relative order.
3. Only explicitly selected supported text frame payloads may change.
4. Unknown frames are never silently dropped; if they cannot be preserved exactly, reject before writing.
5. Malformed or unsupported structures reject before a staging file can replace/copy over the original.
6. Re-read output and verify target values, version, encoding, flags, frame order, and all untouched raw frames.
7. Compute SHA-256 for the exact MPEG audio frame region before/after; hashes must match. Test CBR/VBR, Xing/Info, leading junk, ID3v1 and custom trailing blocks.
8. Test staging failure, no free space, short read/write, cancellation, provider write denial, provider that does not support rename/replace, and recovery after partial copy.

### Transliteration fixtures
- Latin with combining marks and precomposed diacritics.
- Cyrillic (including Russian, Ukrainian, Serbian, Bulgarian), Greek.
- Arabic, Persian, Urdu, Hebrew.
- Han Chinese, Japanese kana/kanji, Korean Hangul.
- Thai, Devanagari, Armenian, Georgian.
- Mixed scripts, digits, punctuation, emoji, variation selectors, combining sequences and unknown/unassigned code points.

### Transliteration assertions
- Store source and result separately; never change ID3 source values.
- Keep a deterministic ICU version and ruleset identifier in profile/settings.
- No silent deletion of non-Latin graphemes; unresolved output produces warning and manual override.
- Compare generic `Any-Latin; Latin-ASCII` against language-specific rules; do not assume generic transliteration equals preferred name romanization.
- Preserve punctuation policy explicitly; validate filesystem-safe output and collisions after transliteration.
- Test deterministic output on the same bundled ICU data across Android API 21, 24, 26, 29 and current API.


### Конкретная базовая transliterator rule для прототипа
ICU User Guide документирует последовательность `Any-Latin; Latin-ASCII` как способ перевести максимально возможную часть входа в ASCII-range representation. Это наиболее разумный общий preset для режима «на латиницу»:
- `Any-Latin` переводит письменности в латинскую графику по доступным ICU/CLDR правилам.
- `Latin-ASCII` приближает диакритические латинские символы и некоторые знаки к ASCII.
- Эта последовательность не гарантирует, что весь выход станет ASCII: непокрытые символы могут остаться; такие фрагменты должны быть отмечены, а не удалены.
- Встроенные правила основаны на распространённых стандартах, но не всегда совпадают с привычной языковой романизацией. ICU отдельно описывает стандартные варианты для кириллицы, японского (вариант Hepburn), корейского и Indic; возможны язык-специфичные правила и варианты.
- Пользовательский выбор языкового профиля должен быть необязательным. Не угадывать язык имени по одному фрагменту и не применять автоматическую «лучшую» романизацию без подтверждения.
- Не использовать `Any-Remove`, blanket ASCII filtering или regex, удаляющий оставшиеся non-ASCII graphemes.
Источник: https://unicode-org.github.io/icu/userguide/transforms/general/


## 18. Первый raw ID3 scanner proof-of-concept

В `core:metadata` добавлен экспериментальный `Id3RawTagScanner` и unit-test набор. Это только структурный scanner ведущего ID3v2-тега, не полноценный parser, decoder или writer.

### Что прототип проверяет
- ID3v2.2, v2.3 и v2.4 заголовки и synchsafe tag size.
- Границы каждого frame header/payload без выхода за tag boundary.
- ID длиной 3 символа для v2.2 и 4 символа для v2.3/v2.4.
- Размеры кадров: 24-bit для v2.2, big-endian 32-bit для v2.3, synchsafe для v2.4.
- Зарезервированные биты frame flags для v2.3/v2.4.
- Сохранение исходного порядка frame records и точных offsets; payload не декодируется.
- Padding допускается только как непрерывная нулевая область в конце tag.

### Намеренно отклоняемые случаи
- Любые tag-level flags, включая unsynchronisation, extended header, experimental indicator и footer.
- Некорректные ID, зарезервированные frame flag bits, truncated headers и выход размеров за границы.
- Любые ненулевые байты после начала padding.

### Ограничения и статус
- Scanner пока работает с уже доступным ByteArray; нет потокового/SAF I/O и ограничения памяти для больших файлов.
- Не проверяет семантику compression/encryption/grouping/DLI и не декодирует текстовые кадры.
- Не сканирует MPEG frame region, ID3v1, APE/Lyrics3 и trailing custom blocks.
- Не формирует новый tag и не доказывает сохранность аудиопотока.
- Unit tests добавлены, но пока не выполнены: Android CI ранее не предоставлял job logs, а локальная среда не содержит Gradle/Android SDK. Не считать POC прошедшим тесты до успешного CI run.

