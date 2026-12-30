**FlipClock** — перекидные часы и погода для домашнего экрана Android в духе HTC Sense. Сделаны прежде всего для Samsung Galaxy Fold.

### Перезапуск телефона в версиях 3.89–3.91

Если вы выдавали программе доступ `DUMP` через ADB, она читала полный список будильников командой `dumpsys alarm`. Когда система приостанавливала программу посреди чтения, служба будильников Android могла зависнуть, и примерно через минуту перезапускалась оболочка телефона. Без этого доступа команда не запускалась.

В 3.92 чтение будильников убрано полностью, вместе со значком будильника на часах. Обновитесь до 3.92. Если пока остаётесь на старой версии, снимите доступ:

```
adb shell pm revoke app.flipclock android.permission.DUMP
```

### Что внутри

- Крупные перекидные часы и компактные виджеты, стеклянные стили Light Frost, Smoked Glass и Graphite.
- Погода и прогноз, радар осадков на карте.
- Парный виджет: время и погода в двух городах.
- Погода 1×1 и 2×1 в строке под часами на экране блокировки Samsung (One UI 9).
- На крупных часах виден режим звука.
- Обновление погоды по расписанию или только по Wi-Fi.
- Погода на обоях в [My Launcher](https://github.com/nikseamen-arch/My-launcher).

### Установка

Скачайте APK ниже, в разделе Assets, и откройте его. Android может попросить разрешить установку из этого источника. Прежняя версия из этого раздела обновится поверх, виджеты останутся. Нужен Android 8 или новее.

Погода: Open-Meteo. Радар: RainViewer. Что изменилось, написано в [списке изменений](https://github.com/nikseamen-arch/HTC-clock/blob/main/CHANGELOG.md).

---

**FlipClock** is a flip clock and weather widget for Android 8+ inspired by HTC Sense: forecast, rain radar, a two-city widget and glass styles, made mainly for the Galaxy Fold. The interface is in Russian.

**3.92 fixes a possible system UI restart** in 3.89–3.91 for users who granted the `DUMP` permission over ADB. The alarm indicator has been removed.
