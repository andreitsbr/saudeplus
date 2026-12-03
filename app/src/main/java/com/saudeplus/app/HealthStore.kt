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

/** Tipos de medição acompanhados. */
enum class MeasureType(val key: String, val label: String, val unit: String, val emoji: String) {
    PRESSURE("pressao", "Pressão", "mmHg", "🩺"),
    GLUCOSE("glicemia", "Glicemia", "mg/dL", "🩸"),
    WEIGHT("peso", "Peso", "kg", "⚖️"),
    MOOD("humor", "Humor", "", "🙂"),
    TEMPERATURE("temperatura", "Temperatura", "°C", "🌡️"),
    OXYGEN("saturacao", "Saturação", "%", "🫁");

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key }
    }
}

val GLUCOSE_CONTEXTS = listOf("Jejum", "Antes de comer", "Depois de comer", "Ao deitar", "Outro")

val MOOD_LABELS = mapOf(1 to "😢 Muito mal", 2 to "🙁 Mal", 3 to "😐 Normal", 4 to "🙂 Bem", 5 to "😄 Muito bem")

data class Measurement(
    val id: Long,
    val type: MeasureType,
    val dateTime: LocalDateTime,
    /** Pressão: sistólica; Humor: 1..5; demais: o valor. */
    val value: Double,
    /** Pressão: diastólica. */
    val value2: Double? = null,
    /** Pressão: pulso (bpm), opcional. */
    val pulse: Double? = null,
    /** Glicemia: jejum, depois de comer… */
    val context: String = "",
    val note: String = "",
)

/** Nível de atenção de uma medição (referência geral; siga a orientação do seu médico). */
enum class Flag(val label: String) { OK("Normal"), LOW("Baixa"), ATTENTION("Atenção"), HIGH("Alta") }

fun Measurement.flag(): Flag = when (type) {
    MeasureType.PRESSURE -> {
        val sys = value
        val dia = value2 ?: 0.0
        when {
            sys >= 140 || dia >= 90 -> Flag.HIGH
            sys < 90 || dia < 60 -> Flag.LOW
            sys >= 130 || dia >= 80 -> Flag.ATTENTION
            else -> Flag.OK
        }
    }
    MeasureType.GLUCOSE -> {
        val after = context == "Depois de comer"
        when {
            value < 70 -> Flag.LOW
            after && value >= 200 -> Flag.HIGH
            after && value >= 140 -> Flag.ATTENTION
            !after && value >= 126 -> Flag.HIGH
            !after && value >= 100 -> Flag.ATTENTION
            else -> Flag.OK
        }
    }
    MeasureType.TEMPERATURE -> when {
        value >= 37.8 -> Flag.HIGH
        value >= 37.3 -> Flag.ATTENTION
        value < 35.5 -> Flag.LOW
        else -> Flag.OK
    }
    MeasureType.OXYGEN -> when {
        value < 92 -> Flag.LOW
        value < 95 -> Flag.ATTENTION
        else -> Flag.OK
    }
    MeasureType.MOOD -> if (value <= 2) Flag.ATTENTION else Flag.OK
    MeasureType.WEIGHT -> Flag.OK
}

/** Texto curto do valor, ex.: "130/85 mmHg", "98 mg/dL", "🙂 Bem". */
fun Measurement.valueText(): String = when (type) {
    MeasureType.PRESSURE -> "${fmtQty(value)}/${fmtQty(value2 ?: 0.0)} mmHg" +
        (pulse?.let { " · ${fmtQty(it)} bpm" } ?: "")
    MeasureType.MOOD -> MOOD_LABELS[value.toInt()] ?: fmtQty(value)
    else -> "${fmtQty(value)} ${type.unit}"
}

/** Faixa de referência desenhada no gráfico (null = sem faixa). */
fun MeasureType.referenceBand(): ClosedFloatingPointRange<Double>? = when (this) {
    MeasureType.PRESSURE -> 60.0..130.0
    MeasureType.GLUCOSE -> 70.0..99.0
    MeasureType.TEMPERATURE -> 35.5..37.2
    MeasureType.OXYGEN -> 95.0..100.0
    else -> null
}

/** Medições de saúde (pressão, glicemia, peso, humor…). */
object HealthStore {
    private const val PREFS = "saudeplus_health"
    private const val KEY = "measurements"
    private const val KEEP_DAYS = 800L

    private lateinit var prefs: SharedPreferences

    private val _items = MutableStateFlow<List<Measurement>>(emptyList())
    val items: StateFlow<List<Measurement>> = _items.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _items.value = parse(prefs.getString(KEY, "[]") ?: "[]")
    }

    @Synchronized
    fun add(m: Measurement) {
        val cutoff = LocalDate.now().minusDays(KEEP_DAYS)
        val id = maxOf(System.currentTimeMillis(), (_items.value.maxOfOrNull { it.id } ?: 0L) + 1)
        val list = (_items.value + m.copy(id = id)).filterNot { it.dateTime.toLocalDate().isBefore(cutoff) }
        save(list)
    }

    @Synchronized
    fun remove(id: Long) = save(_items.value.filterNot { it.id == id })

    private fun save(list: List<Measurement>) {
        prefs.edit().putString(KEY, toJson(list)).apply()
        _items.value = list
    }

    fun exportJson(): JSONArray = JSONArray(toJson(_items.value))

    @Synchronized
    fun importJson(arr: JSONArray) = save(parse(arr.toString()))

    private fun parse(json: String): List<Measurement> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            runCatching {
                Measurement(
                    id = o.getLong("id"),
                    type = MeasureType.of(o.getString("type"))!!,
                    dateTime = LocalDateTime.parse(o.getString("dateTime")),
                    value = o.getDouble("value"),
                    value2 = if (o.has("value2") && !o.isNull("value2")) o.getDouble("value2") else null,
                    pulse = if (o.has("pulse") && !o.isNull("pulse")) o.getDouble("pulse") else null,
                    context = o.optString("context", ""),
                    note = o.optString("note", ""),
                )
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    private fun toJson(list: List<Measurement>): String {
        val arr = JSONArray()
        list.forEach { m ->
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("type", m.type.key)
                    .put("dateTime", m.dateTime.toString())
                    .put("value", m.value)
                    .put("value2", m.value2 ?: JSONObject.NULL)
                    .put("pulse", m.pulse ?: JSONObject.NULL)
                    .put("context", m.context)
                    .put("note", m.note)
            )
        }
        return arr.toString()
    }
}
