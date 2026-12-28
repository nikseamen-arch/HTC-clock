package app.flipclock.ui

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.flipclock.data.CityNowStore
import app.flipclock.data.CityStore
import app.flipclock.data.SavedCity
import app.flipclock.data.WidgetLook
import app.flipclock.location.LocationHelper
import app.flipclock.weather.CityNow
import app.flipclock.weather.Place
import app.flipclock.weather.WeatherRepository
import app.flipclock.weather.WeatherScheduler
import app.flipclock.weather.WeatherSnapshot
import app.flipclock.weather.isOnline
import app.flipclock.widget.TapZones
import app.flipclock.widget.WidgetTheme
import app.flipclock.widget.WidgetUpdater
import app.flipclock.widget.templateForWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = WeatherRepository(app)
    private val citiesStore = CityStore(app)

    var query by mutableStateOf("")
    var city by mutableStateOf(repository.prefs.place()?.name.orEmpty())
    var saved by mutableStateOf(repository.prefs.place())
    var recent by mutableStateOf(repository.prefs.recentPlaces())
    var followLocation by mutableStateOf(repository.prefs.followLocation)
    var cities by mutableStateOf<List<SavedCity>>(emptyList())
    var widgetCityId by mutableStateOf(repository.prefs.widgetCityId)
    var cityNow by mutableStateOf<Map<String, CityNow>>(emptyMap())
    private val cityNowStore = CityNowStore(app)
    var results by mutableStateOf<List<Place>>(emptyList())
    var message by mutableStateOf("")
    var busy by mutableStateOf(false)
    var use24 by mutableStateOf(repository.prefs.use24)
    var celsius by mutableStateOf(repository.prefs.celsius)
    var bgAlpha by mutableIntStateOf(repository.prefs.bgAlpha)
    var panelHeight by mutableIntStateOf(repository.prefs.panelHeight)
    var panelText by mutableIntStateOf(repository.prefs.panelText)
    var resumes by mutableIntStateOf(0)
    var theme by mutableStateOf(repository.prefs.theme)
    var skin by mutableStateOf(repository.prefs.skin)
    var iconScale by mutableIntStateOf(repository.prefs.iconScale)
    var iconShift by mutableIntStateOf(repository.prefs.iconShift)
    var intervalMinutes by mutableIntStateOf(repository.prefs.intervalMinutes)
    var wifiOnly by mutableStateOf(repository.prefs.wifiOnly)
    var hourTap by mutableStateOf(repository.prefs.tapAction(TapZones.HOUR))
    var minuteTap by mutableStateOf(repository.prefs.tapAction(TapZones.MINUTE))
    var weatherTap by mutableStateOf(repository.prefs.tapAction(TapZones.WEATHER))
    var weatherAbove by mutableStateOf(repository.prefs.weatherAbove)
    var panelBelow by mutableStateOf(repository.prefs.panelBelow)
    var snapshot by mutableStateOf<WeatherSnapshot?>(repository.prefs.snapshot())
    var boundId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
        private set
    var style: String = "flip"
        private set
    private var locateJob: Job? = null
    private var refreshTurn = 0

    fun bind(id: Int) {
        boundId = id
        if (id > 0) style = templateForWidget(getApplication(), id)
        repository.prefs.ensureStyles()
        show(repository.prefs.templateLook(style))
    }

    fun useStyle(template: String) {
        style = if (template == "minimal") "minimal" else "flip"
        repository.prefs.ensureStyles()
        show(repository.prefs.templateLook(style))
    }

    init {
        val place = repository.prefs.place()
        if (place != null && repository.prefs.recentPlaces().isEmpty()) {
            repository.prefs.remember(place)
            recent = repository.prefs.recentPlaces()
        }
        WeatherScheduler.ensure(app)
        viewModelScope.launch {
            val book = withContext(Dispatchers.IO) { citiesStore.load() }
            cities = book.cities
            widgetCityId = book.widgetCityId
            followLocation = book.widgetCityId == CityStore.HERE
        }
    }

    /** Сначала показывает сохранённое, затем догружает то, что старше интервала. */
    fun refreshCities() {
        val list = cities
        fun known() = list.mapNotNull { city ->
            cityNowStore.read(city.id, city.latitude, city.longitude)?.let { city.id to it }
        }.toMap()
        viewModelScope.launch {
            cityNow = withContext(Dispatchers.IO) { known() }
            val fresh = withContext(Dispatchers.IO) {
                runCatching { repository.refreshCityList(list, false) }
                known()
            }
            if (cities == list) cityNow = fresh
        }
    }

    fun search() {
        val text = query.trim()
        if (text.length < 2) {
            message = "Введите хотя бы 2 буквы"
            return
        }
        busy = true
        message = ""
        viewModelScope.launch {
            try {
                val found = withContext(Dispatchers.IO) { repository.search(text) }
                results = found
                if (found.isEmpty()) message = "Ничего не найдено"
            } catch (_: Exception) {
                message = if (isOnline(getApplication())) "Ошибка поиска" else "Нет сети"
            } finally {
                busy = false
            }
        }
    }

    fun chooseHere() {
        refreshTurn++
        busy = false
        widgetCityId = CityStore.HERE
        followLocation = true
        city = repository.prefs.herePlace()?.name ?: "Моё место"
        saved = repository.prefs.herePlace()
        repository.prefs.followLocation = true
        repository.prefs.widgetCityId = CityStore.HERE
        val here = repository.prefs.herePlace()
        if (here != null) {
            repository.prefs.savePlace(here)
            saved = here
            city = here.name
            repository.prefs.citySnapshot(CityStore.HERE)?.let {
                repository.prefs.saveSnapshot(it)
                snapshot = it
            }
            WidgetUpdater.updateAll(getApplication())
        } else {
            city = "Моё место"
        }
        viewModelScope.launch(Dispatchers.IO) { citiesStore.select(CityStore.HERE) }
    }

    fun selectSaved(cityItem: SavedCity) {
        // Запоздавший ответ геолокации не должен отменить выбор города.
        locateJob?.cancel()
        widgetCityId = cityItem.id
        followLocation = false
        repository.prefs.widgetCityId = cityItem.id
        snapshot = repository.prefs.citySnapshot(cityItem.id)
        snapshot?.let { repository.prefs.saveSnapshot(it) }
        viewModelScope.launch(Dispatchers.IO) { citiesStore.select(cityItem.id) }
        applyPlace(cityItem.toPlace(), fromGps = false)
    }

    fun addCity(place: Place) {
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) { citiesStore.add(place) }
            cities = withContext(Dispatchers.IO) { citiesStore.load().cities }
            message = if (added) "Город добавлен" else "Этот город уже есть"
            if (added) refreshCities()
            results = emptyList()
            query = ""
        }
    }

    fun deleteCity(id: String, onNeedHere: () -> Unit) {
        val wasWidget = widgetCityId == id
        viewModelScope.launch {
            val widget = withContext(Dispatchers.IO) { citiesStore.remove(id) }
            val book = withContext(Dispatchers.IO) { citiesStore.load() }
            cities = book.cities
            widgetCityId = book.widgetCityId
            if (!wasWidget) return@launch
            followLocation = true
            repository.prefs.followLocation = true
            val here = repository.prefs.herePlace()
            if (here != null) {
                repository.prefs.savePlace(here)
                saved = here
                city = here.name
                snapshot = repository.prefs.citySnapshot(CityStore.HERE)
                snapshot?.let { repository.prefs.saveSnapshot(it) }
                WidgetUpdater.updateAll(getApplication())
            } else {
                city = "Моё место"
                snapshot = null
            }
            message = "На виджете снова «Моё место»"
            if (widget == CityStore.HERE) onNeedHere()
        }
    }

    fun select(place: Place) = applyPlace(place, fromGps = false)

    fun lockSaved() {
        val place = saved ?: return
        select(place)
    }

    fun locate(context: Context) {
        if (!LocationHelper.hasPermission(context)) {
            message = "Разрешение на геолокацию не выдано. Оставлен прежний город."
            return
        }
        if (locateJob?.isActive == true) return
        busy = true
        message = "Определяю место…"
        locateJob = viewModelScope.launch {
            val location = LocationHelper.await(context)
            if (location == null) {
                busy = false
                message = "Не удалось получить координаты. Оставлен прежний город."
                return@launch
            }
            try {
                val place = withContext(Dispatchers.IO) {
                    repository.reverse(location.latitude, location.longitude)
                }
                applyPlace(place, fromGps = true)
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (_: Exception) {
                busy = false
                message = if (isOnline(getApplication())) {
                    "Не удалось определить город. Оставлен прежний город."
                } else {
                    "Нет сети. Оставлен прежний город."
                }
            }
        }
    }

    private fun applyPlace(place: Place, fromGps: Boolean) {
        repository.prefs.followLocation = fromGps
        followLocation = fromGps
        repository.prefs.savePlace(place)
        if (fromGps) {
            repository.prefs.saveHere(place)
            widgetCityId = CityStore.HERE
            repository.prefs.widgetCityId = CityStore.HERE
            viewModelScope.launch(Dispatchers.IO) { citiesStore.select(CityStore.HERE) }
        }
        repository.prefs.remember(place)
        saved = place
        recent = repository.prefs.recentPlaces()
        city = place.name
        message = "Обновляю погоду…"
        busy = true
        val turn = ++refreshTurn
        WidgetUpdater.updateAll(getApplication())
        viewModelScope.launch {
            try {
                // Свежий прогноз этого же места берётся из кэша, без лишнего трафика.
                val fresh = withContext(Dispatchers.IO) { repository.refresh(force = false) }
                if (turn != refreshTurn) return@launch
                snapshot = fresh
                message = if (fromGps) "Геолокация зафиксирована" else "Город зафиксирован"
                WidgetUpdater.updateAll(getApplication())
            } catch (_: Exception) {
                if (turn != refreshTurn) return@launch
                message = if (isOnline(getApplication())) {
                    "Выбор сохранён, но погоду получить не удалось"
                } else {
                    WeatherScheduler.refreshWhenOnline(getApplication())
                    if (fromGps) "Геолокация зафиксирована" else "Город зафиксирован"
                }
                WidgetUpdater.updateAll(getApplication())
            } finally {
                if (turn == refreshTurn) busy = false
            }
        }
    }

    fun choose24(value: Boolean) {
        use24 = value
        commit()
    }

    fun chooseCelsius(value: Boolean) {
        celsius = value
        commit()
    }

    fun chooseTheme(value: String) {
        theme = if (value == WidgetTheme.DAY || value == WidgetTheme.NIGHT) value else WidgetTheme.SYSTEM
        commit()
    }

    fun chooseSkin(value: String) {
        skin = WidgetTheme.skin(value)
        commit()
    }

    fun chooseScale(percent: Int) {
        iconScale = percent.coerceIn(100, 200)
        commit()
    }

    fun choosePanelHeight(percent: Int) {
        if (percent == panelHeight) return
        panelHeight = percent
        commit()
    }

    fun choosePanelText(percent: Int) {
        if (percent == panelText) return
        panelText = percent
        commit()
    }

    fun moveIcon(next: Int) {
        if (next == iconShift) return
        iconShift = next
        commit()
    }

    fun setTransparency(fraction: Float) {
        val next = fraction.coerceIn(0f, 1f)
        bgAlpha = ((1f - next) * 255f).roundToInt().coerceIn(0, 255)
        commit()
    }

    fun tapRaw(zone: String): String? = when (zone) {
        TapZones.HOUR -> hourTap
        TapZones.MINUTE -> minuteTap
        else -> weatherTap
    }

    fun setTap(zone: String, value: String?) {
        val stored = value?.ifBlank { null }
        when (zone) {
            TapZones.HOUR -> hourTap = stored
            TapZones.MINUTE -> minuteTap = stored
            else -> weatherTap = stored
        }
        commit()
    }

    fun resetTaps() {
        hourTap = null
        minuteTap = null
        weatherTap = null
        commit()
    }

    fun chooseWifi(value: Boolean) {
        wifiOnly = value
        repository.prefs.wifiOnly = value
        WeatherScheduler.ensure(getApplication())
        WeatherScheduler.arm(getApplication())
    }

    fun chooseInterval(minutes: Int) {
        intervalMinutes = if (minutes == 30 || minutes == 60) minutes else 45
        repository.prefs.intervalMinutes = intervalMinutes
        WeatherScheduler.ensure(getApplication())
        WeatherScheduler.arm(getApplication())
    }

    fun refreshNow() {
        val place = saved ?: repository.prefs.place()
        if (place == null) {
            message = "Сначала выберите город"
            return
        }
        if (!isOnline(getApplication())) {
            message = ""
            WeatherScheduler.refreshWhenOnline(getApplication())
            return
        }
        busy = true
        message = ""
        viewModelScope.launch {
            try {
                snapshot = withContext(Dispatchers.IO) { repository.refresh(force = true) }
                WidgetUpdater.updateAll(getApplication())
            } catch (_: Exception) {
                message = if (isOnline(getApplication())) {
                    "Не удалось обновить. Показаны сохранённые данные."
                } else {
                    WeatherScheduler.refreshWhenOnline(getApplication())
                    ""
                }
            } finally {
                busy = false
            }
        }
    }

    private fun show(look: WidgetLook) {
        theme = look.theme
        skin = look.skin
        iconScale = look.iconScale
        iconShift = look.iconShift
        bgAlpha = look.bgAlpha
        panelHeight = look.panelHeight
        panelText = look.panelText
        use24 = look.use24
        celsius = look.celsius
        widgetCityId = look.cityId
        city = look.cityName.ifBlank { repository.prefs.place()?.name.orEmpty() }
        saved = if (look.cityName.isBlank()) repository.prefs.place() else Place(look.cityName, "", look.latitude, look.longitude)
        followLocation = look.cityId == CityStore.HERE
        hourTap = look.hourTap
        minuteTap = look.minuteTap
        weatherTap = look.weatherTap
        weatherAbove = look.weatherAbove
        panelBelow = look.panelBelow
        snapshot = repository.prefs.citySnapshot(look.cityId)
            ?: if (look.cityId == repository.prefs.widgetCityId) repository.prefs.snapshot() else null
    }

    private fun currentLook(): WidgetLook {
        val place = saved
        return WidgetLook(
            theme = theme,
            iconScale = iconScale,
            iconShift = iconShift,
            bgAlpha = bgAlpha,
            panelHeight = panelHeight,
            panelText = panelText,
            use24 = use24,
            celsius = celsius,
            cityId = widgetCityId,
            cityName = place?.name ?: city,
            latitude = place?.latitude ?: 0.0,
            longitude = place?.longitude ?: 0.0,
            hourTap = hourTap,
            minuteTap = minuteTap,
            weatherTap = weatherTap,
            weatherAbove = weatherAbove,
            panelBelow = panelBelow,
            skin = skin,
        )
    }

    private fun commit() {
        val look = currentLook()
        repository.prefs.ensureStyles()
        repository.prefs.saveTemplateLook(style, look)
        WidgetUpdater.updateStyle(getApplication(), style)
    }
}
