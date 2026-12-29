# FlipClock 3.77 — передача проекта

Android, Kotlin, Jetpack Compose, RemoteViews. Пакет `app.flipclock`, versionCode 95, minSdk 26, targetSdk 36. Основное устройство — Samsung Galaxy Fold, внешний и внутренний экраны. Стиль One UI, графитовые панели и салатовый акцент. Важны экономия мобильного трафика и работа с сохранёнными данными.

## Сборка обновления

1. Открыть папку с settings.gradle.kts. Установить JDK 21, Android SDK 37.2, Build Tools 37.0.0. Задать ANDROID_HOME или создать local.properties с sdk.dir. Для первой загрузки зависимостей нужен интернет или готовый кэш.
2. Для нового релиза повысить versionCode выше 98 и обновить versionName в app/build.gradle.kts. Сохранить applicationId, подпись, настройки и идентификаторы виджетов.
3. Из корня выполнить `sh gradlew :app:assembleRelease` или в Windows `gradlew.bat :app:assembleRelease`. Результат — app/build/outputs/apk/release/app-release.apk.
4. Выполнить `apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk`. SHA-256 сертификата (общий с 3.72) — `3c33c6bd97df977e509ad5bfba2003bd83a13a54fed2c8ab4814d590b9afc461`.

## Подпись

В репозитории ключа нет. Для GitHub Actions он хранится в секретах KEYSTORE_BASE64 и KEYSTORE_PROPERTIES (см. docs/BUILD.md). Для локальной сборки положить flipclock-release.jks и keystore.properties рядом с gradlew. В properties записаны storeFile, storePassword, keyAlias и keyPassword. Не выводить значения в чат и логи. Не публиковать архив и не включать секреты в обычную раздачу исходников. При отсутствии properties скрипт может выбрать debug-подпись, несовместимую с релизом. Оригинальный README-3.72.txt заменён этим документом.

## Карта кода

Базовый каталог — app/src/main/kotlin/app/flipclock/.

- ui/SettingsActivity.kt, SettingsViewModel.kt, TapActions.kt — внешний вид, города, действия, обновление. Положение значка задаётся во вкладке «Вид».
- widget/WidgetUpdater.kt — часы и погода. XML в app/src/main/res/layout/.
- data/CityNowStore.kt — краткая погода списка городов: один запрос на все, не чаще интервала из настроек; isOutdated в weather/Models.kt задаёт, когда температура серая.
- ui/PairTab.kt, widget/DualUpdater.kt, DualWidgetProvider.kt, data/DualPrefs.kt — парные виджеты. В 3.72 режимы «Карточки», «Строки», «Лента». Прежний DualHalvesProvider скрыт из выбора и сохранён для установленных экземпляров. Оба варианта карточек используют widget_dual_halves.xml. Размеры пересчитываются по ширине и высоте.
- widget/LockWidget.kt, res/xml/lock_*.xml, res/values/samsung_widget_attrs.xml — погода в строке под часами на экране блокировки One UI. Samsung её не документирует; клетка на Fold около 53 dp.
- ui/ForecastActivity.kt, ForecastDetails.kt, SkyBackdrop.kt — прогноз, эффекты и раскладка в две колонки от 680 dp. В 3.71 закреплены кнопки закрытия и ограничена область отрисовки карты.
- ui/RainPanel.kt, PrecipMap.kt — история радара RainViewer и отдельная почасовая вероятность осадков Open-Meteo. Не трактовать отсутствие покрытия как отсутствие дождя.
- weather/OpenMeteoClient.kt, WeatherRepository.kt, WeatherWorker.kt — запросы, кэш и обновление. Сохранить режим Wi-Fi и интервалы 30/45/60 минут.

## Проверки следующей версии

Релиз 3.72 ранее собран и проверен по подписи. Исходники 3.77 исправлены; на момент подготовки не собирались и на устройстве не проверялись, см. CHANGELOG.md. На устройстве не подтверждены масштабирование и поведение One UI. Проверить обновление поверх 3.72 без удаления, сохранение городов, изменение размеров, длинные названия, 12/24 ч, отрицательные температуры, смену экранов Fold. Проверить закрытие карты и прогноза, сохранённый прогноз без сети и расход трафика. Для нового чата сначала прочитать этот файл и изучить только затронутые модули.
