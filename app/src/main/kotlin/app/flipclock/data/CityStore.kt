package app.flipclock.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.flipclock.weather.Place
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs

private val Context.cityDataStore by preferencesDataStore(name = "flipclock_cities")

data class SavedCity(
    val id: String,
    val name: String,
    val country: String,
    val latitude: Double,
    val longitude: Double,
) {
    fun toPlace(): Place = Place(name, country, latitude, longitude)
}

data class CityBook(
    val cities: List<SavedCity>,
    val widgetCityId: String,
)

class CityStore(context: Context) {
    private val app = context.applicationContext
    private val dataStore = app.cityDataStore
    private val prefs = WidgetPrefs(app)

    suspend fun load(): CityBook {
        migrate()
        val raw = dataStore.data.first()
        val id = raw[WIDGET] ?: HERE
        prefs.widgetCityId = id
        return CityBook(decode(raw[CITIES].orEmpty()), id)
    }

    suspend fun add(place: Place): Boolean {
        val book = load()
        // Поиск может отдавать один город с чуть разными координатами.
        val twice = book.cities.any {
            same(it, place) || (
                it.name.equals(place.name, ignoreCase = true) && it.country.equals(place.country, ignoreCase = true) &&
                    abs(it.latitude - place.latitude) < 0.5 && abs(it.longitude - place.longitude) < 0.5
                )
        }
        if (twice) return false
        val city = SavedCity(
            id = UUID.randomUUID().toString(),
            name = place.name,
            country = place.country,
            latitude = place.latitude,
            longitude = place.longitude,
        )
        write(book.cities + city, book.widgetCityId)
        return true
    }

    suspend fun remove(id: String): String {
        val book = load()
        val widget = if (book.widgetCityId == id) HERE else book.widgetCityId
        write(book.cities.filterNot { it.id == id }, widget)
        prefs.clearCitySnapshot(id)
        CityNowStore(app).remove(id)
        return widget
    }

    suspend fun select(id: String) {
        val book = load()
        write(book.cities, id)
    }

    private suspend fun write(cities: List<SavedCity>, widgetId: String) {
        dataStore.edit { raw ->
            raw[CITIES] = encode(cities)
            raw[WIDGET] = widgetId
            raw[MIGRATED] = true
        }
        prefs.widgetCityId = widgetId
    }

    private suspend fun migrate() {
        val raw = dataStore.data.first()
        if (raw[MIGRATED] == true) return
        val cities = mutableListOf<SavedCity>()
        fun push(place: Place) {
            if (cities.any { same(it, place) }) return
            cities += SavedCity(
                id = UUID.randomUUID().toString(),
                name = place.name,
                country = place.country,
                latitude = place.latitude,
                longitude = place.longitude,
            )
        }
        val current = prefs.place()
        val here = prefs.followLocation
        if (here && current != null) prefs.saveHere(current)
        prefs.recentPlaces().forEach { place ->
            if (here && current != null && samePlace(place, current)) return@forEach
            push(place)
        }
        if (current != null && !here) push(current)
        val widget = if (here || current == null) {
            HERE
        } else {
            cities.firstOrNull { same(it, current) }?.id ?: HERE
        }
        write(cities, widget)
    }

    private fun same(city: SavedCity, place: Place): Boolean = samePlace(city.toPlace(), place)

    private fun samePlace(left: Place, right: Place): Boolean {
        val name = left.name.equals(right.name, ignoreCase = true)
        val near = abs(left.latitude - right.latitude) < 0.05 && abs(left.longitude - right.longitude) < 0.05
        return name && near
    }

    private fun encode(cities: List<SavedCity>): String {
        val array = JSONArray()
        cities.forEach { city ->
            array.put(
                JSONObject()
                    .put("id", city.id)
                    .put("n", city.name)
                    .put("c", city.country)
                    .put("a", city.latitude)
                    .put("o", city.longitude),
            )
        }
        return array.toString()
    }

    private fun decode(raw: String): List<SavedCity> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.getJSONObject(index)
                    add(
                        SavedCity(
                            id = item.getString("id"),
                            name = item.getString("n"),
                            country = item.optString("c"),
                            latitude = item.getDouble("a"),
                            longitude = item.getDouble("o"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        const val HERE = "here"
        private val CITIES = stringPreferencesKey("cities")
        private val WIDGET = stringPreferencesKey("widget_city")
        private val MIGRATED = booleanPreferencesKey("migrated")
    }
}
