# MP3 Tag Renamer for Android

Автономное Android-приложение для переименования MP3 по ID3-тегам и редактирования самих тегов.

## Цели первой версии

- Выбор MP3 и папок через Android Storage Access Framework (SAF), включая SD-карты.
- Чтение и редактирование ID3v1 и ID3v2 (v2.2, v2.3, v2.4) в пределах проверенной матрицы возможностей.
- Поддержка любых языков, письменностей и Unicode-текста.
- Корректная обработка кодировок ID3v2 и явная стратегия для ID3v1, где кодировка не маркируется.
- Конструктор шаблонов: `{artist}`, `{title}`, `{album}`, `{album_artist}`, `{track}`, `{disc}`, `{year}`, `{genre}`, `{composer}`.
- Отдельный режим имени: исходное написание или локальная транслитерация на латиницу без перевода и без изменения ID3-тегов.
- Редактор тегов для одного и нескольких файлов с предпросмотром старых/новых значений.
- Предварительный просмотр «старое имя → новое имя», проверка пустых тегов и конфликтов.
- Безопасные пакетные операции, журнал изменений и восстановление там, где это поддерживают SAF-провайдер и стратегия резервирования.

## Язык и кодировки

Интерфейс первой версии планируется на русском, но это не ограничивает язык данных. Теги и имена файлов могут содержать любые письменности, поддерживаемые Unicode. Исходный текст не переводится.

ID3v2 декодируется по маркеру кодировки каждого текстового кадра. Для ID3v1, в котором кодировка не записывается, приложение должно показывать используемую стратегию декодирования и позволять выбрать кодировку для нестандартных legacy-файлов. Запись ID3v1 ограничена возможностями формата; если текст нельзя представить точно, приложение не должно обрезать его или заменять символы.

Режим транслитерации влияет только на вычисляемое имя файла. Он не меняет теги. Поскольку правила романизации различаются между письменностями и языками, неподдержанные/неоднозначные фрагменты должны сопровождаться предупреждением и возможностью ручной правки.

## Текущая структура

- `app` — Android UI и запуск приложения.
- `core:domain` — модели метаданных и статусы декодирования.
- `core:metadata` — независимое чтение ID3v1, структурный разбор ID3v2 и декодирование поддерживаемых текстовых кадров; запись пока не реализована.
- `core:storage` — граница Android SAF и операций с документами.
- `core:templates` — чистый парсер/рендерер шаблонов имён; зависит только от `core:domain`.

Чтение ID3v1, структурный разбор ID3v2.2/2.3/2.4 (включая поддерживаемые extended headers и unsynchronisation), структурное обнаружение APEv2, декодирование текстовых кадров и resolver реализованы. Базовые сценарии выбора файлов и чтения MP3 из папки работают через SAF. В `core:templates` добавлены парсер, renderer и Unicode-safe sanitizer; Compose UI содержит редактор и preview первых 50 файлов. Для системного ICU добавлен device-side diagnostic/benchmark test (API 35+); результаты ещё не получены на физическом API 35/37 устройстве. ICU4J не включён; см. ADR-0006.

## Сборка

Последняя проверенная CI конфигурация (CI #261): AGP 9.5.0, Kotlin/Compose Compiler plugin 2.4.10, Gradle 9.6.0, JDK 17, Compose BOM 2026.12.00, compileSdk 37 (minor 1), targetSdk 36, minSdk приложения 35 (Android 15+). CI использует Gradle Wrapper 9.6.0 (distribution checksum и JAR SHA-256 проверяются до запуска сборки) и Android SDK Platform 37.1 / Build Tools 37.0.0. Gradle Wrapper 9.6.0 и проверка SHA-256 wrapper JAR до первого запуска подтверждены CI #148 (run `47977850270`); дистрибутив также закреплён по SHA-256. Для локальной сборки нужны JDK 17 и Android SDK; Gradle загружается Wrapper-ом.

## Текущий статус

Разработка ведётся в ветке `feature/android-skeleton`; `main` не изменяется.

- Android/Compose multi-module skeleton и GitHub Actions CI созданы.
- Реализованы независимое чтение ID3v1, структурный scanner ID3v2.2/2.3/2.4, поддерживаемые extended headers, tag-level unsynchronisation ID3v2.3/2.4 и frame-level unsynchronisation ID3v2.4; текстовые кадры декодируются после обратного преобразования.
- Реализованы структурное обнаружение APEv2, per-frame diagnostics, bounded reads, metadata resolver и нормализация стандартных жанровых ссылок TCON.
- Реализованы SAF-backed random-access source, базовый UI выбора отдельных MP3/папки и пакетное чтение с отдельным результатом на файл. Проверка на реальных устройствах и разных SAF providers ещё не выполнена.
- Parser/renderer шаблонов и policy-driven Unicode-safe filename sanitizer реализованы в `core:templates`; Compose UI предоставляет редактор и preview первых 50 файлов. Для системного ICU добавлен device-side diagnostic/benchmark test (API 35+); результаты ещё не получены на физическом API 35/37 устройстве. ICU4J не включён; см. ADR-0006.
- Writer и batch rename пока не реализованы.
- CI #260 ([run 48964713056](https://github.com/benny882007/mp3-tag-renamer-android/actions/runs/48964713056), commit `02a2c3d`) успешно подтвердил APK assembly, dependency reports, CycloneDX SBOM и unit tests всех пяти модулей; Compose preview интеграция скомпилирована.
- CI #259 ([run 48964135450](https://github.com/benny882007/mp3-tag-renamer-android/actions/runs/48964135450), commit `e374677`) успешно подтвердил APK assembly, dependency reports, CycloneDX SBOM и unit tests всех пяти модулей, включая template parser/renderer и filename sanitizer.
- CI #257 ([run 48963081477](https://github.com/benny882007/mp3-tag-renamer-android/actions/runs/48963081477), commit `c0555f3`) успешно подтвердил APK assembly, dependency reports, CycloneDX SBOM и unit tests всех пяти модулей, включая `core:templates`.
- CI #255 ([run 48962160880](https://github.com/benny882007/mp3-tag-renamer-android/actions/runs/48962160880), commit `1d60c7a`) успешно подтвердил APK assembly и unit tests `app`, `domain`, `metadata`, `storage`.
- Текущий план реализации до бета-релиза: [дорожная карта](docs/ROADMAP.md).

Проект пока не является готовым приложением для повседневной обработки музыкальной коллекции.
## Стек

| Компонент | Версия / состояние |
|---|---|
| Android Gradle Plugin | 9.5.0 (последняя успешная CI конфигурация) |
| Gradle | 9.6.0 (Gradle Wrapper, checksum закреплён) |
| Kotlin / Compose Compiler plugin | 2.4.10 (CI #179 success) |
| JDK | 17 |
| Android SDK | compileSdk 37.1; Build Tools 37.0.0 |
| Android API | minSdk 35 (Android 15+), targetSdk 36 |
| Compose BOM | 2026.12.00 |
| Activity Compose | 1.13.0 |
| JUnit | 4.13.2 |
| Metadata | Собственные fail-closed ID3 readers/scanner; writer не реализован |
| Storage | Android SAF; provider/device matrix ещё не проверена |

Версии плагинов и библиотек централизованы в `gradle/libs.versions.toml`. Compose UI/Material3 версии получают из BOM. Jaudiotagger удалён как неиспользуемая зависимость. AGP 9.6.0 / Kotlin 2.4.20 не оставлены: CI #131 не смог разрешить AGP plugin marker. Текущий набор повторно подтверждён CI #179; возврат после неудачной пробы подтверждён CI #133. Прямые Compose dependencies проверены по imports: отдельные `ui-graphics` и `ui-tooling-preview` не используются напрямую и удалены; `ui-tooling` оставлен только в `debugImplementation`.

## Безопасность

Никакой тихой перезаписи или потери данных. Любая операция переименования или изменения тегов начинается с предпросмотра, проверки ограничений и явного подтверждения пользователя.


## Необязательное обновление метаданных
Планируется отдельный ручной поиск по MusicBrainz и получение обложек через Cover Art Archive. Это не фоновая синхронизация: пользователь сам запускает поиск, выбирает релиз и поля, а затем отдельно подтверждает запись ID3. Аудиофайлы не загружаются. AcoustID рассматривается как более поздняя функция fingerprint-поиска с отдельным согласием и пользовательским ключом. Сетевой функционал ещё не реализован; см. раздел «Отдельно после беты» в дорожной карте.
