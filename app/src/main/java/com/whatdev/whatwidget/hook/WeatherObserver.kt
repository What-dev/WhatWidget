package com.whatdev.whatwidget.hook

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.whatdev.whatwidget.WeatherCondition
import com.whatdev.whatwidget.WeatherSnapshot
import com.whatdev.whatwidget.WhatWidgetSpec.TAG
import io.github.libxposed.api.XposedModule
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

/**
 * Observes live weather from ColorOS's built-in weather provider
 * (`com.oplusos.weather.service.provider.data`), avoiding extra network requests, API keys, or
 * background wakeups.
 */
internal class WeatherObserver(
    private val context: Context,
    private val module: XposedModule,
) {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "WhatWidget-Weather").apply { isDaemon = true }
    }
    private val listeners = CopyOnWriteArraySet<(WeatherSnapshot?) -> Unit>()
    @Volatile
    private var latest: WeatherSnapshot? = null
    @Volatile
    private var registered = false
    @Volatile
    private var closed = false

    private val observer = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            refreshAsync()
        }
    }

    /** Subscribes [listener] to weather updates and returns an unsubscribe handle. */
    fun observe(listener: (WeatherSnapshot?) -> Unit): () -> Unit {
        listeners += listener
        listener(latest)
        ensureRegistered()
        refreshAsync()
        return {
            listeners -= listener
            if (listeners.isEmpty()) unregister()
        }
    }

    fun close() {
        closed = true
        unregister()
        listeners.clear()
        runCatching { io.shutdownNow() }
    }

    private fun ensureRegistered() {
        if (registered || closed) return
        synchronized(this) {
            if (registered || closed) return
            registered = runCatching {
                val cr = context.contentResolver
                cr.registerContentObserver(URI_WEATHER_INFO, true, observer)
                cr.registerContentObserver(URI_ATTENT_CITY, true, observer)
                cr.registerContentObserver(URI_RESIDENT_CITY, true, observer)
                runCatching { cr.registerContentObserver(URI_LOCATION_CALLBACK, true, observer) }
            }.onFailure {
                module.log(Log.WARN, TAG, "Could not observe ColorOS weather provider", it)
            }.isSuccess
        }
    }

    private fun unregister() {
        if (!registered) return
        synchronized(this) {
            if (!registered) return
            registered = false
            runCatching { context.contentResolver.unregisterContentObserver(observer) }
        }
    }

    private fun refreshAsync() {
        if (closed) return
        runCatching {
            io.execute {
                val snapshot = queryWeather()
                if (snapshot != null && snapshot != latest) {
                    latest = snapshot
                    main.post { listeners.forEach { it(snapshot) } }
                } else if (latest == null) {
                    main.post { listeners.forEach { it(snapshot) } }
                }
            }
        }
    }

    private fun queryWeather(): WeatherSnapshot? = runCatching {
        val activeCity = queryActiveCity()
        val activeCityId = activeCity?.cityId

        if (activeCityId != null) {
            queryWeatherRow(activeCityId, activeCity)?.let { return@runCatching it }
        }
        // Fallback to resident (home) city if the located city has no weather row yet,
        // and finally to the most recent weather_index = 0 row.
        val resident = queryResidentCity()
        if (resident?.cityId != null && resident.cityId != activeCityId) {
            queryWeatherRow(resident.cityId, resident)?.let { return@runCatching it }
        }
        queryWeatherRow(cityId = null, activeCity = activeCity ?: resident)
    }.onFailure {
        module.log(Log.WARN, TAG, "Could not query ColorOS weather provider", it)
    }.getOrNull()

    private fun queryWeatherRow(cityId: Int?, activeCity: ActiveCity?): WeatherSnapshot? {
        val cr = context.contentResolver
        val projection = arrayOf(
            "city_id",
            "current_temp",
            "day_temp",
            "night_temp",
            "current_weather",
            "weather_id",
            "sunrise_time",
            "sunset_time",
            "current_wind_speed",
            "current_wind_degrees",
            "date",
        )

        val selection = if (cityId != null) {
            "city_id = ? AND weather_index = 0"
        } else {
            "weather_index = 0"
        }
        val selectionArgs = cityId?.let { arrayOf(it.toString()) }

        var best: WeatherSnapshot? = null
        var bestDate = Long.MIN_VALUE

        cr.query(URI_WEATHER_INFO, projection, selection, selectionArgs, null)?.use { cursor ->
            val currentIdx = cursor.getColumnIndex("current_temp")
            val dayIdx = cursor.getColumnIndex("day_temp")
            val nightIdx = cursor.getColumnIndex("night_temp")
            val descIdx = cursor.getColumnIndex("current_weather")
            val idIdx = cursor.getColumnIndex("weather_id")
            val sunriseIdx = cursor.getColumnIndex("sunrise_time")
            val sunsetIdx = cursor.getColumnIndex("sunset_time")
            val windSpeedIdx = cursor.getColumnIndex("current_wind_speed")
            val windDegIdx = cursor.getColumnIndex("current_wind_degrees")
            val dateIdx = cursor.getColumnIndex("date")

            while (cursor.moveToNext()) {
                if (currentIdx < 0 || cursor.isNull(currentIdx)) continue
                val date = if (dateIdx >= 0 && !cursor.isNull(dateIdx)) cursor.getLong(dateIdx) else 0L
                if (cityId == null && date < bestDate) continue

                val currentTemp = cursor.getInt(currentIdx)
                val dayTemp = if (dayIdx >= 0 && !cursor.isNull(dayIdx)) cursor.getInt(dayIdx) else currentTemp
                val nightTemp = if (nightIdx >= 0 && !cursor.isNull(nightIdx)) cursor.getInt(nightIdx) else currentTemp
                val low = min(dayTemp, nightTemp)
                val high = max(dayTemp, nightTemp)
                val desc = if (descIdx >= 0 && !cursor.isNull(descIdx)) cursor.getString(descIdx).orEmpty() else ""
                val weatherId = if (idIdx >= 0 && !cursor.isNull(idIdx)) cursor.getInt(idIdx) else -1
                val sunrise = if (sunriseIdx >= 0 && !cursor.isNull(sunriseIdx)) cursor.getLong(sunriseIdx) else 0L
                val sunset = if (sunsetIdx >= 0 && !cursor.isNull(sunsetIdx)) cursor.getLong(sunsetIdx) else 0L
                val windSpeed = if (windSpeedIdx >= 0 && !cursor.isNull(windSpeedIdx)) {
                    cursor.getInt(windSpeedIdx).coerceAtLeast(0)
                } else {
                    0
                }
                val windDeg = if (windDegIdx >= 0 && !cursor.isNull(windDegIdx)) {
                    ((cursor.getInt(windDegIdx) % 360) + 360) % 360
                } else {
                    0
                }
                val now = System.currentTimeMillis()
                val isNight = sunrise > 0L && sunset > 0L && (now !in sunrise..<sunset)

                bestDate = date
                best = WeatherSnapshot(
                    currentC = currentTemp,
                    lowC = low,
                    highC = high,
                    condition = classifyCondition(desc, weatherId),
                    isNight = isNight,
                    windSpeedKmh = windSpeed,
                    windDegrees = windDeg,
                    sunriseMs = sunrise,
                    sunsetMs = sunset,
                    latitude = activeCity?.latitude,
                    longitude = activeCity?.longitude,
                )
                if (cityId != null) break
            }
        }
        return best
    }

    private data class ActiveCity(
        val cityId: Int?,
        val latitude: Double?,
        val longitude: Double?,
    )

    private fun queryActiveCity(): ActiveCity? {
        // 1. Prefer the active GPS-located city in `attent_city` (`location = 1`), where `_id`
        //    is the foreign key matching `oplus_weather_info.city_id`.
        queryAttentCity(selection = "location = ?", selectionArgs = arrayOf("1"))?.let { return it }
        // 2. Fallback to the primary (first-sorted) city in `attent_city` if GPS location is off.
        queryAttentCity(selection = null, selectionArgs = null, sortOrder = "sort ASC")?.let { return it }
        // 3. Final fallback to `resident_city` (home city, keyed by `city_id`, e.g. -10000).
        return queryResidentCity()
    }

    private fun queryAttentCity(
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String? = null,
    ): ActiveCity? = runCatching {
        context.contentResolver.query(
            URI_ATTENT_CITY,
            arrayOf("_id", "latitude", "longitude"),
            selection,
            selectionArgs,
            sortOrder,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val idIdx = cursor.getColumnIndex("_id")
            val latIdx = cursor.getColumnIndex("latitude")
            val lonIdx = cursor.getColumnIndex("longitude")
            val cityId = if (idIdx >= 0 && !cursor.isNull(idIdx)) cursor.getInt(idIdx) else null
            val rawLat =
                if (latIdx >= 0 && !cursor.isNull(latIdx)) normalizeCoord(cursor.getDouble(latIdx), 90.0) else null
            val rawLon =
                if (lonIdx >= 0 && !cursor.isNull(lonIdx)) normalizeCoord(cursor.getDouble(lonIdx), 180.0) else null
            val hasCoords = rawLat != null && rawLon != null && (rawLat != 0.0 || rawLon != 0.0)
            ActiveCity(cityId, if (hasCoords) rawLat else null, if (hasCoords) rawLon else null)
        }
    }.getOrNull()

    private fun queryResidentCity(): ActiveCity? = runCatching {
        context.contentResolver.query(
            URI_RESIDENT_CITY,
            arrayOf("city_id", "latitude", "longitude"),
            null,
            null,
            null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val idIdx = cursor.getColumnIndex("city_id")
            val latIdx = cursor.getColumnIndex("latitude")
            val lonIdx = cursor.getColumnIndex("longitude")
            val cityId = if (idIdx >= 0 && !cursor.isNull(idIdx)) cursor.getInt(idIdx) else null
            val rawLat =
                if (latIdx >= 0 && !cursor.isNull(latIdx)) normalizeCoord(cursor.getDouble(latIdx), 90.0) else null
            val rawLon =
                if (lonIdx >= 0 && !cursor.isNull(lonIdx)) normalizeCoord(cursor.getDouble(lonIdx), 180.0) else null
            val hasCoords = rawLat != null && rawLon != null && (rawLat != 0.0 || rawLon != 0.0)
            ActiveCity(cityId, if (hasCoords) rawLat else null, if (hasCoords) rawLon else null)
        }
    }.getOrNull()

    private fun normalizeCoord(raw: Double, limit: Double): Double? {
        if (!raw.isFinite()) return null
        val absRaw = kotlin.math.abs(raw)
        val scaled = when {
            absRaw > limit * 1000.0 -> raw / 1_000_000.0
            absRaw > limit -> raw / 1_000.0
            else -> raw
        }
        return scaled.takeIf { kotlin.math.abs(it) <= limit }
    }

    companion object {
        private val URI_WEATHER_INFO: Uri =
            Uri.parse("content://com.oplusos.weather.service.provider.data/oplus_weather_info")
        private val URI_ATTENT_CITY: Uri =
            Uri.parse("content://com.oplusos.weather.service.provider.data/attent_city")
        private val URI_RESIDENT_CITY: Uri =
            Uri.parse("content://com.oplusos.weather.service.provider.data/resident_city")
        private val URI_LOCATION_CALLBACK: Uri =
            Uri.parse("content://com.oplus.weather.provider.locationCallBack")

        internal val WEATHER_PACKAGES = arrayOf(
            "net.oneplus.weather",
            "com.coloros.weather2",
            "com.coloros.weather",
            "com.oplus.weather",
        )

        internal fun classifyCondition(description: String, weatherId: Int): WeatherCondition {
            val d = description.lowercase()
            return when {
                "thunder" in d || "storm" in d || "lightning" in d || weatherId in listOf(4, 25, 26, 27) ->
                    WeatherCondition.THUNDERSTORM

                "snow" in d || "sleet" in d || "blizzard" in d || "flurr" in d || "hail" in d || "ice" in d ->
                    WeatherCondition.SNOW

                "rain" in d || "shower" in d || "drizzle" in d || weatherId in listOf(3, 7, 8, 9, 10, 11, 12) ->
                    WeatherCondition.RAIN

                "fog" in d || "mist" in d || "haze" in d || "smoke" in d || "dust" in d || "sand" in d ->
                    WeatherCondition.FOG

                "wind" in d || "breez" in d || "gale" in d ->
                    WeatherCondition.WINDY

                "partly" in d || "mostly sunny" in d || "mostly clear" in d || "scattered cloud" in d || weatherId in listOf(
                    55,
                    58
                ) ->
                    WeatherCondition.PARTLY_CLOUDY

                "overcast" in d || "cloud" in d || weatherId in listOf(57, 59) ->
                    WeatherCondition.CLOUDY

                "sun" in d || "clear" in d || "fair" in d || weatherId == 54 ->
                    WeatherCondition.CLEAR

                else -> WeatherCondition.PARTLY_CLOUDY
            }
        }
    }
}
