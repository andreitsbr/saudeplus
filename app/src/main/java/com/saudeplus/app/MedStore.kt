package com.saudeplus.app

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate

/** Dias da semana no formato java.time (1 = segunda … 7 = domingo). */
val ALL_DAYS: Set<Int> = (1..7).toSet()

/** Ordem de exibição começando no domingo, como no calendário brasileiro. */
val WEEK_ORDER: List<Int> = listOf(7, 1, 2, 3, 4, 5, 6)

private val SHORT_DAY = mapOf(1 to "Seg", 2 to "Ter", 3 to "Qua", 4 to "Qui", 5 to "Sex", 6 to "Sáb", 7 to "Dom")

fun dayShort(day: Int): String = SHORT_DAY.getValue(day)

data class Medication(
    val id: Int,
    val name: String,
    val dose: String,
    val hour: Int,
    val minute: Int,
    /** Dias da semana em que deve ser tomado (todos = todo dia). */
    val days: Set<Int> = ALL_DAYS,
    /** Data a partir da qual o medicamento passou a valer (para o calendário). */
    val startDate: LocalDate = LocalDate.now(),
    /** Comprimidos (ou unidades) restantes; null = estoque não controlado. */
    val stock: Double? = null,
    /** Quantos comprimidos por dose (desconta do estoque ao marcar "Tomei"). */
    val perDose: Double = 1.0,
    /** Avisar quando o estoque der para esta quantidade de dias ou menos. */
    val lowDays: Int = 7,
) {
    /** Doses por dia, em média (medicamento semanal toma menos). */
    private val dosesPerDay: Double get() = days.size / 7.0

    /** Dias que o estoque ainda dura, ou null se não controla estoque. */
    val daysLeft: Int?
        get() = stock?.let { st ->
            val perDay = perDose * dosesPerDay
            if (perDay <= 0) null else (st / perDay).toInt()
        }

    val isLowStock: Boolean get() = daysLeft?.let { it <= lowDays } ?: false

    val stockText: String?
        get() = stock?.let { st ->
            val left = daysLeft
            "Estoque: ${fmtQty(st)}" + if (left != null) " (~$left ${if (left == 1) "dia" else "dias"})" else ""
        }

    val timeText: String get() = "%02d:%02d".format(hour, minute)

    val isDaily: Boolean get() = days.containsAll(ALL_DAYS)

    val daysText: String
        get() = when {
            isDaily -> "Todo dia"
            days == setOf(1, 2, 3, 4, 5) -> "Seg a Sex"
            days == setOf(6, 7) -> "Fim de semana"
            else -> WEEK_ORDER.filter { it in days }.joinToString(", ") { dayShort(it) }
        }

    fun isDueOn(date: LocalDate): Boolean =
        !date.isBefore(startDate) && date.dayOfWeek.value in days

    /** Próxima data (a partir de [from], inclusive) em que o medicamento deve ser tomado. */
    fun nextDueDate(from: LocalDate): LocalDate {
        var d = if (from.isBefore(startDate)) startDate else from
        repeat(8) {
            if (d.dayOfWeek.value in days) return d
            d = d.plusDays(1)
        }
        return d
    }
}

fun DayOfWeek.short(): String = dayShort(value)

/** Mostra 10 em vez de 10.0 e 0,5 com vírgula. */
fun fmtQty(v: Double): String =
    if (v == Math.floor(v)) v.toLong().toString() else "%.1f".format(java.util.Locale("pt", "BR"), v)

/** Sintomas mais comuns, mostrados como atalhos na hora de registrar. */
val COMMON_SYMPTOMS = listOf(
    "Dor de cabeça", "Tontura", "Diarreia", "Náusea", "Vômito", "Dor de estômago",
    "Febre", "Cansaço", "Sonolência", "Insônia", "Dor no corpo", "Coceira",
    "Manchas na pele", "Falta de ar", "Palpitação", "Prisão de ventre", "Falta de apetite", "Ansiedade",
)

val INTENSITY_LABELS = mapOf(1 to "Leve", 2 to "Moderado", 3 to "Forte")

data class Symptom(
    val id: Long,
    val date: LocalDate,
    /** Horário do registro, "HH:mm". */
    val time: String,
    val name: String,
    /** 1 = leve, 2 = moderado, 3 = forte. */
    val intensity: Int,
    val note: String,
    /** Medicamento suspeito de causar o sintoma (efeito colateral), opcional. */
    val relatedMed: String = "",
)

/**
 * Armazenamento simples em SharedPreferences (JSON).
 * - Lista de medicamentos
 * - Registros de "tomado": chave "id|aaaa-mm-dd" -> horário (epoch ms)
 * - Sintomas registrados por dia
 */
object MedStore {
    private const val PREFS = "saudeplus"
    private const val KEY_MEDS = "meds"
    private const val KEY_TAKEN = "taken"
    private const val KEY_NEXT_ID = "next_id"
    private const val KEY_SYMPTOMS = "symptoms"
    /** Histórico mantido para o calendário (~13 meses). */
    private const val KEEP_DAYS = 400L

    private lateinit var prefs: SharedPreferences
    private lateinit var appContext: Context

    private val _meds = MutableStateFlow<List<Medication>>(emptyList())
    val meds: StateFlow<List<Medication>> = _meds.asStateFlow()

    private val _taken = MutableStateFlow<Map<String, Long>>(emptyMap())
    val taken: StateFlow<Map<String, Long>> = _taken.asStateFlow()

    private val _symptoms = MutableStateFlow<List<Symptom>>(emptyList())
    val symptoms: StateFlow<List<Symptom>> = _symptoms.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        appContext = context.applicationContext
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        CareStore.init(appContext)
        HealthStore.init(appContext)
        WaterStore.init(appContext)
        reload()
    }

    @Synchronized
    fun reload() {
        val taken = parseTaken(prefs.getString(KEY_TAKEN, "{}") ?: "{}")
        _taken.value = taken
        _symptoms.value = parseSymptoms(prefs.getString(KEY_SYMPTOMS, "[]") ?: "[]")
        val json = prefs.getString(KEY_MEDS, "[]") ?: "[]"
        val meds = parseMeds(json, taken)
        _meds.value = meds
        // Grava a data de início calculada para medicamentos de versões antigas.
        if (meds.isNotEmpty() && !json.contains("\"start\"")) {
            prefs.edit().putString(KEY_MEDS, medsToJson(meds)).apply()
        }
    }

    fun key(medId: Int, date: LocalDate = LocalDate.now()) = "$medId|$date"

    fun takenAt(medId: Int, date: LocalDate = LocalDate.now()): Long? = _taken.value[key(medId, date)]

    fun find(id: Int): Medication? = _meds.value.firstOrNull { it.id == id }

    /** Adiciona um medicamento novo a partir de um modelo (o id é gerado aqui). */
    @Synchronized
    fun add(template: Medication): Medication {
        val id = prefs.getInt(KEY_NEXT_ID, 1)
        val med = template.copy(
            id = id,
            name = template.name.trim(),
            dose = template.dose.trim(),
            days = template.days.ifEmpty { ALL_DAYS },
        )
        DiagLog.log(appContext, "MED", "Novo #$id ${med.name} ${med.timeText} dias=${med.daysText} início=${med.startDate}")
        val list = _meds.value + med
        prefs.edit().putInt(KEY_NEXT_ID, id + 1).putString(KEY_MEDS, medsToJson(list)).apply()
        _meds.value = list
        return med
    }

    @Synchronized
    fun update(med: Medication) {
        DiagLog.log(appContext, "MED", "Editado #${med.id} ${med.name} ${med.timeText} dias=${med.daysText}")
        val fixed = med.copy(name = med.name.trim(), dose = med.dose.trim(), days = med.days.ifEmpty { ALL_DAYS })
        val list = _meds.value.map { if (it.id == med.id) fixed else it }
        prefs.edit().putString(KEY_MEDS, medsToJson(list)).apply()
        _meds.value = list
    }

    @Synchronized
    fun remove(id: Int) {
        DiagLog.log(appContext, "MED", "Excluído #$id ${find(id)?.name}")
        val list = _meds.value.filterNot { it.id == id }
        val taken = _taken.value.filterKeys { !it.startsWith("$id|") }
        prefs.edit()
            .putString(KEY_MEDS, medsToJson(list))
            .putString(KEY_TAKEN, takenToJson(taken))
            .apply()
        _meds.value = list
        _taken.value = taken
    }

    /** Soma (ou corrige) o estoque, ex.: comprou uma caixa nova. */
    @Synchronized
    fun addStock(medId: Int, amount: Double) {
        val med = find(medId) ?: return
        saveMed(med.copy(stock = ((med.stock ?: 0.0) + amount).coerceAtLeast(0.0)))
    }

    private fun saveMed(med: Medication) {
        val list = _meds.value.map { if (it.id == med.id) med else it }
        prefs.edit().putString(KEY_MEDS, medsToJson(list)).apply()
        _meds.value = list
    }

    @Synchronized
    fun setTaken(medId: Int, taken: Boolean, date: LocalDate = LocalDate.now()) {
        DiagLog.log(appContext, "TOMADO", "#$medId ${find(medId)?.name} em $date: ${if (taken) "tomado" else "desmarcado"}")
        val cutoff = LocalDate.now().minusDays(KEEP_DAYS)
        val map = _taken.value.toMutableMap()
        val wasTaken = map.containsKey(key(medId, date))
        // Estoque: desconta ao marcar, devolve ao desmarcar.
        find(medId)?.let { med ->
            val st = med.stock
            if (st != null && wasTaken != taken) {
                val newStock = (if (taken) st - med.perDose else st + med.perDose).coerceAtLeast(0.0)
                val updated = med.copy(stock = newStock)
                saveMed(updated)
                // Avisa ao entrar na faixa de estoque baixo e quando acabar.
                if (taken && ((updated.isLowStock && !med.isLowStock) || (newStock <= 0.0 && st > 0.0))) {
                    Reminders.showLowStock(appContext, updated)
                }
            }
        }
        if (taken) {
            // Dia passado marcado depois: registra o horário previsto daquele dia.
            val med = find(medId)
            val time = if (date == LocalDate.now() || med == null) {
                System.currentTimeMillis()
            } else {
                date.atTime(med.hour, med.minute).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            }
            map[key(medId, date)] = time
        } else {
            map.remove(key(medId, date))
        }
        // Remove registros antigos para manter o armazenamento pequeno.
        map.keys.removeAll { k ->
            val d = runCatching { LocalDate.parse(k.substringAfter('|')) }.getOrNull()
            d == null || d.isBefore(cutoff)
        }
        prefs.edit().putString(KEY_TAKEN, takenToJson(map)).apply()
        _taken.value = map
    }

    @Synchronized
    fun addSymptom(date: LocalDate, time: String, name: String, intensity: Int, note: String, relatedMed: String = "") {
        val cutoff = LocalDate.now().minusDays(KEEP_DAYS)
        // Id único mesmo ao salvar vários sintomas no mesmo milissegundo.
        val id = maxOf(System.currentTimeMillis(), (_symptoms.value.maxOfOrNull { it.id } ?: 0L) + 1)
        val item = Symptom(id, date, time, name.trim(), intensity.coerceIn(1, 3), note.trim(), relatedMed.trim())
        val list = (_symptoms.value + item).filterNot { it.date.isBefore(cutoff) }
        prefs.edit().putString(KEY_SYMPTOMS, symptomsToJson(list)).apply()
        _symptoms.value = list
    }

    @Synchronized
    fun removeSymptom(id: Long) {
        val list = _symptoms.value.filterNot { it.id == id }
        prefs.edit().putString(KEY_SYMPTOMS, symptomsToJson(list)).apply()
        _symptoms.value = list
    }

    private fun parseSymptoms(json: String): List<Symptom> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            runCatching {
                Symptom(
                    id = o.getLong("id"),
                    date = LocalDate.parse(o.getString("date")),
                    time = o.optString("time", ""),
                    name = o.getString("name"),
                    intensity = o.optInt("intensity", 1),
                    note = o.optString("note", ""),
                    relatedMed = o.optString("relatedMed", ""),
                )
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    private fun symptomsToJson(list: List<Symptom>): String {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("date", s.date.toString())
                    .put("time", s.time)
                    .put("name", s.name)
                    .put("intensity", s.intensity)
                    .put("note", s.note)
                    .put("relatedMed", s.relatedMed)
            )
        }
        return arr.toString()
    }

    /** Gera o conteúdo do arquivo de backup (medicamentos + histórico). */
    @Synchronized
    fun exportBackup(): String = JSONObject()
        .put("app", "saudeplus")
        .put("version", 1)
        .put("exportedAt", java.time.LocalDateTime.now().toString())
        .put("nextId", prefs.getInt(KEY_NEXT_ID, 1))
        .put("meds", JSONArray(medsToJson(_meds.value)))
        .put("taken", JSONObject(takenToJson(_taken.value)))
        .put("symptoms", JSONArray(symptomsToJson(_symptoms.value)))
        .put("care", CareStore.exportJson())
        .put("measurements", HealthStore.exportJson())
        .put("water", WaterStore.exportJson())
        .toString(2)

    /**
     * Substitui todos os dados pelos do backup. Lança exceção se o arquivo for inválido
     * (nesse caso nada é alterado). Retorna os ids antigos, para cancelar seus lembretes.
     */
    @Synchronized
    fun importBackup(content: String): List<Int> {
        val o = JSONObject(content)
        require(o.optString("app") == "saudeplus") { "Arquivo não é um backup do Saúde+" }
        val medsJson = o.getJSONArray("meds").toString()
        val takenJson = o.optJSONObject("taken")?.toString() ?: "{}"
        val taken = parseTaken(takenJson)
        val meds = parseMeds(medsJson, taken)
        require(meds.isNotEmpty() || JSONArray(medsJson).length() == 0) { "Backup inválido" }
        val nextId = maxOf(o.optInt("nextId", 1), (meds.maxOfOrNull { it.id } ?: 0) + 1)
        val symptoms = parseSymptoms(o.optJSONArray("symptoms")?.toString() ?: "[]")
        val oldIds = _meds.value.map { it.id }
        prefs.edit()
            .putString(KEY_SYMPTOMS, symptomsToJson(symptoms))
            .putString(KEY_MEDS, medsToJson(meds))
            .putString(KEY_TAKEN, takenToJson(taken))
            .putInt(KEY_NEXT_ID, nextId)
            .apply()
        _taken.value = taken
        _symptoms.value = symptoms
        _meds.value = meds
        o.optJSONObject("care")?.let { CareStore.importJson(it) }
        o.optJSONArray("measurements")?.let { HealthStore.importJson(it) }
        o.optJSONObject("water")?.let { WaterStore.importJson(it) }
        return oldIds
    }

    private fun parseMeds(json: String, taken: Map<String, Long>): List<Medication> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val id = o.getInt("id")
            val days = o.optJSONArray("days")
                ?.let { a -> (0 until a.length()).map { a.getInt(it) }.filter { it in 1..7 }.toSet() }
                ?.ifEmpty { null } ?: ALL_DAYS
            // Medicamentos de versões antigas não têm data de início: usa o 1º registro.
            val start = o.optString("start", "").takeIf { it.isNotEmpty() }
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: taken.keys.filter { it.startsWith("$id|") }
                    .mapNotNull { runCatching { LocalDate.parse(it.substringAfter('|')) }.getOrNull() }
                    .minOrNull()
                ?: LocalDate.now()
            Medication(
                id = id,
                name = o.getString("name"),
                dose = o.optString("dose", ""),
                hour = o.getInt("hour"),
                minute = o.getInt("minute"),
                days = days,
                startDate = start,
                stock = if (o.has("stock") && !o.isNull("stock")) o.getDouble("stock") else null,
                perDose = o.optDouble("perDose", 1.0).takeIf { it > 0 } ?: 1.0,
                lowDays = o.optInt("lowDays", 7),
            )
        }
    }.getOrDefault(emptyList())

    private fun medsToJson(list: List<Medication>): String {
        val arr = JSONArray()
        list.forEach { m ->
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("name", m.name)
                    .put("dose", m.dose)
                    .put("hour", m.hour)
                    .put("minute", m.minute)
                    .put("days", JSONArray(m.days.sorted()))
                    .put("start", m.startDate.toString())
                    .put("stock", m.stock ?: JSONObject.NULL)
                    .put("perDose", m.perDose)
                    .put("lowDays", m.lowDays)
            )
        }
        return arr.toString()
    }

    private fun parseTaken(json: String): Map<String, Long> = runCatching {
        val o = JSONObject(json)
        o.keys().asSequence().associateWith { o.getLong(it) }
    }.getOrDefault(emptyMap())

    private fun takenToJson(map: Map<String, Long>): String {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v) }
        return o.toString()
    }
}
