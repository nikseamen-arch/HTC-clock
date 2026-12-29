# FlipClock: часы и погода

Перекидные часы и погода для домашнего экрана Android в духе HTC Sense. Сделаны прежде всего для Samsung Galaxy Fold: виджет сам меняет вид на сложенном и раскрытом экране.

<img src="app/src/main/res/drawable-nodpi/preview_flip_5x2.png" width="480" alt="Перекидные часы 5×2">

## Виджеты

- **Перекидные часы** 4×2, 5×2 и компактные 4×1. Четыре стиля: классика, Light Frost, Smoked Glass и Graphite.
- **«Минимал»** 4×2 и 5×2: спокойный вид без карточек.
- **Парный виджет:** время и погода в двух городах, карточками, строками или полоской.
- **Экран блокировки Samsung:** погода 1×1 и 2×1 для строки под часами (One UI 9).

На крупных перекидных часах видны ближайший будильник и режим звука. Что откроется по нажатию, выбирается в настройках.

## Погода

- Прогноз по часам и дням для выбранного города или вашего места.
- Радар осадков на карте.
- Обновление раз в 30, 45 или 60 минут, можно только по Wi-Fi.
- Без сети остаётся последний сохранённый прогноз.

Если стоит [My Launcher](https://github.com/nikseamen-arch/My-launcher), дождь и снег появятся прямо на обоях.

## Установка

Скачайте APK со страницы [Releases](https://github.com/nikseamen-arch/HTC-clock/releases) и откройте его. Потом удерживайте палец на домашнем экране, выберите «Виджеты» и найдите «Часы и погода».

Нужен Android 8 или новее. Рекламы и аналитики нет, интерфейс на русском. Геолокация нужна только для погоды в вашем месте, город можно выбрать и вручную.

Нашли ошибку? Напишите в [Issues](https://github.com/nikseamen-arch/HTC-clock/issues).

## Для разработчиков

Kotlin, Jetpack Compose, RemoteViews. Как собрать: [docs/BUILD.md](docs/BUILD.md). Устройство проекта: [PROJECT.md](PROJECT.md). История версий: [CHANGELOG.md](CHANGELOG.md).

## Данные и лицензии

Погода: Open-Meteo. Радар: RainViewer. Карта: Esri, OpenStreetMap. Адреса: Nominatim. Шрифт Bebas Neue: SIL OFL 1.1, см. [THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt).

С HTC программа не связана.

---

**FlipClock** is a flip clock and weather widget for Android 8+ inspired by HTC Sense: hourly and daily forecast, rain radar, a two-city widget and glass styles, made mainly for the Galaxy Fold. No ads, no analytics. Not affiliated with HTC. The interface is in Russian.
