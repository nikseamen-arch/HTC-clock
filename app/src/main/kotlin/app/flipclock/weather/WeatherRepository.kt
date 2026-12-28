package app.flipclock.weather

import android.content.Context
import app.flipclock.data.CityNowStore
import app.flipclock.data.SavedCity
import app.flipclock.data.WidgetPrefs
import kotlin.math.abs

class WeatherRepository(private val context: Context) {
    val prefs = WidgetPrefs(context)
    private val client = OpenMeteoClient(context)

    fun search(query: String): List<Place> = client.search(query)

    fun reverse(latitude: Double, longitude: Double): Place = client.reverse(latitude, longitude)

    fun cached(id: String): WeatherSnapshot? = prefs.citySnapshot(id)

    fun refreshCity(place: Place, id: String, force: Boolean, publishWidget: Boolean): WeatherSnapshot {
        if (!force) freshEnough(prefs.citySnapshot(id), place)?.let { return it }
        val snapshot = client.forecast(place, force)
        if (publishWidget) {
            prefs.widgetCityId = id
            prefs.saveSnapshot(snapshot)
        } else {
            prefs.saveCitySnapshot(id, snapshot)
        }
        return snapshot
    }

    private fun freshEnough(snapshot: WeatherSnapshot?, place: Place): WeatherSnapshot? {
        snapshot ?: return null
        if (snapshot.hours.isEmpty()) return null
        if (abs(snapshot.latitude - place.latitude) > SAME_PLACE) return null
        if (abs(snapshot.longitude - place.longitude) > SAME_PLACE) return null
        val age = System.currentTimeMillis() - snapshot.updatedAtEpochMs
        val maxAge = prefs.intervalMinutes * 60_000L
        if (age < 0L || age >= maxAge) return null
        return snapshot
    }

    /** Обновляет погоду списка городов не чаще интервала из настроек. */
    fun refreshCityList(cities: List<SavedCity>, force: Boolean) {
        val store = CityNowStore(context)
        val interval = prefs.intervalMinutes * 60_000L
        val due = cities.filter { city ->
            val known = store.read(city.id, city.latitude, city.longitude)
            force || known == null || System.currentTimeMillis() - known.atMs !in 0 until interval
        }
        if (due.isEmpty()) return
        client.current(due.map { it.toPlace() }).forEachIndexed { index, now -> store.write(due[index].id, now) }
    }

    fun freshSnapshot(): WeatherSnapshot? {
        val place = prefs.place() ?: return null
        return fresh(place)
    }

    fun refresh(force: Boolean = false): WeatherSnapshot {
        val place = prefs.place() ?: error("Город не выбран")
        if (!force) fresh(place)?.let { return it }

        val leader: Boolean
        val flight: Flight
        synchronized(lock) {
            val current = inflight
            if (current == null || current.placeKey != place.key()) {
                flight = Flight(place.key())
                inflight = flight
                leader = true
            } else {
                flight = current
                leader = false
            }
        }
        if (!leader) {
            val deadline = System.currentTimeMillis() + 25_000
            synchronized(flight.gate) {
                while (!flight.done) {
                    val left = deadline - System.currentTimeMillis()
                    if (left <= 0L) break
                    flight.gate.wait(left)
                }
            }
            flight.snapshot?.let { return it }
            flight.error?.let { throw it }
            if (!force) fresh(place)?.let { return it }
            error("Не удалось обновить погоду")
        }
        try {
            val snapshot = client.forecast(place, force)
            // Пока шёл запрос, могли выбрать другой город: чужую погоду под его именем не сохраняем.
            if (prefs.place()?.key() == place.key()) prefs.saveSnapshot(snapshot)
            flight.snapshot = snapshot
            return snapshot
        } catch (failure: Exception) {
            flight.error = failure
            throw failure
        } finally {
            flight.done = true
            synchronized(flight.gate) { flight.gate.notifyAll() }
            synchronized(lock) {
                if (inflight === flight) inflight = null
            }
        }
    }

    private fun fresh(place: Place): WeatherSnapshot? {
        val snapshot = prefs.snapshot() ?: return null
        if (snapshot.hours.isEmpty()) return null
        if (abs(snapshot.latitude - place.latitude) > SAME_PLACE) return null
        if (abs(snapshot.longitude - place.longitude) > SAME_PLACE) return null
        val age = System.currentTimeMillis() - snapshot.updatedAtEpochMs
        val maxAge = prefs.intervalMinutes * 60_000L
        if (age < 0L || age >= maxAge) return null
        return snapshot
    }

    private fun Place.key(): String = "${(latitude * 100).toInt()}:${(longitude * 100).toInt()}"

    private class Flight(val placeKey: String) {
        val gate = java.lang.Object()
        var snapshot: WeatherSnapshot? = null
        var error: Exception? = null
        @Volatile var done: Boolean = false
    }

    companion object {
        private val lock = Any()
        private var inflight: Flight? = null
        private const val SAME_PLACE = 0.05
    }
}
