package com.saudeplus.app

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime

/** Bebidas registradas na tela principal. Só a água conta para a meta do dia. */
enum class Drink(val key: String, val label: String, val emoji: String, val defaultMl: Int) {
    WATER("agua", "Água", "💧", 500),
    COFFEE("cafe", "Café", "☕", 100),
    SODA("refri", "Refrigerante", "🥤", 350),
    TEA("cha", "Chá", "🍵", 200);

    companion object {
        fun of(key: String?) = Drink.entries.firstOrNull { it.key == key } ?: WATER
    }
}

data class WaterEntry(val id: Long, val dateTime: LocalDateTime, val ml: Int, val drink: Drink = Drink.WATER)

data class WaterSettings(
    /** Quantidade de cada toque na garrafa (padrão 500 ml). */
    val cupMl: Int = 500,
    /** Meta diária (padrão 2,5 litros). */
    val goalMl: Int = 2500,
    val coffeeMl: Int = Drink.COFFEE.defaultMl,
    val sodaMl: Int = Drink.SODA.defaultMl,
    val teaMl: Int = Drink.TEA.defaultMl,
) {
    fun sizeOf(d: Drink): Int = when (d) {
        Drink.WATER -> cupMl
        Drink.COFFEE -> coffeeMl
        Drink.SODA -> sodaMl
        Drink.TEA -> teaMl
    }
}

/** "500 ml", "1,5 L", "2 L". */
fun fmtWater(ml: Int): String =
    if (ml < 1000) "$ml ml" else fmtQty(ml / 1000.0).let { "$it L" }

/** Controle de água: quanto bebeu por dia, quantidade padrão e meta. */
object WaterStore {
    private const val PREFS = "saudeplus_water"
    private const val KEEP_DAYS = 400L

    private lateinit var prefs: SharedPreferences

    private val _entries = MutableStateFlow<List<WaterEntry>>(emptyList())
    val entries: StateFlow<List<WaterEntry>> = _entries.asStateFlow()

    private val _settings = MutableStateFlow(WaterSettings())
    val settings: StateFlow<WaterSettings> = _settings.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _settings.value = WaterSettings(
            cupMl = prefs.getInt("cupMl", 500),
            goalMl = prefs.getInt("goalMl", 2500),
            coffeeMl = prefs.getInt("coffeeMl", Drink.COFFEE.defaultMl),
            sodaMl = prefs.getInt("sodaMl", Drink.SODA.defaultMl),
            teaMl = prefs.getInt("teaMl", Drink.TEA.defaultMl),
        )
        _entries.value = parse(prefs.getString("entries", "[]") ?: "[]")
    }

    fun totalOn(date: LocalDate, list: List<WaterEntry> = _entries.value, drink: Drink = Drink.WATER): Int =
        list.filter { it.drink == drink && it.dateTime.toLocalDate() == date }.sumOf { it.ml }

    fun countOn(date: LocalDate, drink: Drink, list: List<WaterEntry> = _entries.value): Int =
        list.count { it.drink == drink && it.dateTime.toLocalDate() == date }

    @Synchronized
    fun add(ml: Int, at: LocalDateTime = LocalDateTime.now(), drink: Drink = Drink.WATER) {
        val cutoff = LocalDate.now().minusDays(KEEP_DAYS)
        val id = maxOf(System.currentTimeMillis(), (_entries.value.maxOfOrNull { it.id } ?: 0L) + 1)
        save((_entries.value + WaterEntry(id, at, ml, drink)).filterNot { it.dateTime.toLocalDate().isBefore(cutoff) })
    }

    /** Desfaz o último registro do dia (de qualquer bebida, ou só da indicada). */
    @Synchronized
    fun undoLast(date: LocalDate = LocalDate.now(), drink: Drink? = null): WaterEntry? {
        val last = _entries.value
            .filter { it.dateTime.toLocalDate() == date && (drink == null || it.drink == drink) }
            .maxByOrNull { it.id } ?: return null
        save(_entries.value.filterNot { it.id == last.id })
        return last
    }

    @Synchronized
    fun saveSettings(s: WaterSettings) {
        val fixed = s.copy(
            cupMl = s.cupMl.coerceIn(50, 2000),
            goalMl = s.goalMl.coerceIn(500, 6000),
            coffeeMl = s.coffeeMl.coerceIn(20, 1000),
            sodaMl = s.sodaMl.coerceIn(50, 2000),
            teaMl = s.teaMl.coerceIn(50, 1000),
        )
        prefs.edit()
            .putInt("cupMl", fixed.cupMl).putInt("goalMl", fixed.goalMl)
            .putInt("coffeeMl", fixed.coffeeMl).putInt("sodaMl", fixed.sodaMl).putInt("teaMl", fixed.teaMl)
            .apply()
        _settings.value = fixed
    }

    private fun save(list: List<WaterEntry>) {
        prefs.edit().putString("entries", toJson(list)).apply()
        _entries.value = list
    }

    fun exportJson(): JSONObject = JSONObject()
        .put("cupMl", _settings.value.cupMl)
        .put("goalMl", _settings.value.goalMl)
        .put("coffeeMl", _settings.value.coffeeMl)
        .put("sodaMl", _settings.value.sodaMl)
        .put("teaMl", _settings.value.teaMl)
        .put("entries", JSONArray(toJson(_entries.value)))

    @Synchronized
    fun importJson(o: JSONObject) {
        saveSettings(
            WaterSettings(
                o.optInt("cupMl", 500), o.optInt("goalMl", 2500),
                o.optInt("coffeeMl", Drink.COFFEE.defaultMl),
                o.optInt("sodaMl", Drink.SODA.defaultMl),
                o.optInt("teaMl", Drink.TEA.defaultMl),
            )
        )
        save(parse(o.optJSONArray("entries")?.toString() ?: "[]"))
    }

    private fun parse(json: String): List<WaterEntry> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            runCatching {
                WaterEntry(
                    o.getLong("id"), LocalDateTime.parse(o.getString("dateTime")), o.getInt("ml"),
                    Drink.of(o.optString("drink", "agua")),
                )
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    private fun toJson(list: List<WaterEntry>): String {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("dateTime", it.dateTime.toString()).put("ml", it.ml).put("drink", it.drink.key)) }
        return arr.toString()
    }
}
