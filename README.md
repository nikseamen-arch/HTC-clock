# FlipClock: часы и погода

Виджет для Android в стиле HTC Sense: перекидные часы, погода, прогноз, радар осадков и парный виджет на два города. Kotlin, Jetpack Compose, RemoteViews. Android 8.0 и новее.

## Первый запуск с телефона

1. Создайте на GitHub репозиторий, лучше **Private**.
2. Откройте Settings → Secrets and variables → Actions → New repository secret и добавьте два секрета:
   - `KEYSTORE_BASE64`: ключ подписи в виде текста base64;
   - `KEYSTORE_PROPERTIES`: всё содержимое keystore.properties.
3. На вкладке Code нажмите Add file → Upload files и загрузите архив `FlipClock-3.77-GitHub.zip`, не распаковывая.
4. Нажмите Add file → Create new file, введите имя `.github/workflows/build.yml`, вставьте текст этого файла и сохраните в ветку main.
5. Откройте вкладку Actions. Сборка распакует архив в репозиторий, соберёт и подпишет APK.
6. Откройте завершённую сборку и скачайте FlipClock внизу страницы, в разделе Artifacts. APK лежит внутри zip.

Если сборка упала, текст ошибки будет на её странице, в разделе Summary.

## Обновления

Загрузите в корень новый zip с исходниками **без ключа**: он заменит файлы и запустит сборку. Папка `.github` из архива не берётся. Перед каждым выпуском увеличивайте `versionCode` и `versionName` в `app/build.gradle.kts`.

Выпуск в Releases создаётся сам, когда в `main` попадает новый `versionName`. Описание берётся из [RELEASE.md](RELEASE.md). Непроверенную версию собирайте в другой ветке: Actions → APK → Run workflow.

## Сборка на компьютере

Нужны JDK 21, Android SDK 37.2 и Build Tools 37.0.0. Команда: `sh gradlew :app:assembleRelease`. Подробности и карта кода в [PROJECT.md](PROJECT.md), изменения в [CHANGELOG.md](CHANGELOG.md).

## Данные и лицензии

Погода: Open-Meteo. Радар: RainViewer. Карта: Esri, OpenStreetMap. Адреса: Nominatim. Шрифт Bebas Neue: SIL OFL 1.1, см. [THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt).
