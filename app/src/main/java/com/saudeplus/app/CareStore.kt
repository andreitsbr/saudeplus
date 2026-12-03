package com.saudeplus.app

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime

val APPOINTMENT_KINDS = listOf("Consulta", "Retorno", "Exame", "Vacina", "Outro")

/** Consulta, retorno ou exame agendado. */
data class Appointment(
    val id: Int,
    val kind: String,
    val title: String,
    val dateTime: LocalDateTime,
    val place: String,
    val notes: String,
)

/** Familiar/cuidador avisado por SMS quando uma dose atrasa. */
data class Caregiver(
    val enabled: Boolean = false,
    val patientName: String = "",
    val name: String = "",
    val phone: String = "",
    /** Minutos após o horário da dose para avisar o familiar. */
    val delayMinutes: Int = 60,
)

/** Dados de cuidado compartilhado e agenda de consultas/exames. */
object CareStore {
    private const val PREFS = "saudeplus_care"
    private const val KEY_APPTS = "appointments"
    private const val KEY_NEXT_ID = "next_appt_id"
    private const val KEY_CAREGIVER = "caregiver"

    private lateinit var prefs: SharedPreferences
    private lateinit var appContext: Context

    private val _appointments = MutableStateFlow<List<Appointment>>(emptyList())
    val appointments: StateFlow<List<Appointment>> = _appointments.asStateFlow()

    private val _caregiver = MutableStateFlow(Caregiver())
    val caregiver: StateFlow<Caregiver> = _caregiver.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        appContext = context.applicationContext
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _appointments.value = parseAppointments(prefs.getString(KEY_APPTS, "[]") ?: "[]")
        _caregiver.value = parseCaregiver(prefs.getString(KEY_CAREGIVER, null))
    }

    @Synchronized
    fun saveAppointment(appt: Appointment): Appointment {
        val saved = if (appt.id == 0) {
            val id = prefs.getInt(KEY_NEXT_ID, 1)
            prefs.edit().putInt(KEY_NEXT_ID, id + 1).apply()
            appt.copy(id = id)
        } else appt
        val list = _appointments.value.filterNot { it.id == saved.id } + saved
        prefs.edit().putString(KEY_APPTS, appointmentsToJson(list)).apply()
        _appointments.value = list
        return saved
    }

    @Synchronized
    fun removeAppointment(id: Int) {
        val list = _appointments.value.filterNot { it.id == id }
        prefs.edit().putString(KEY_APPTS, appointmentsToJson(list)).apply()
        _appointments.value = list
    }

    @Synchronized
    fun saveCaregiver(c: Caregiver) {
        prefs.edit().putString(KEY_CAREGIVER, caregiverToJson(c).toString()).apply()
        _caregiver.value = c
    }

    fun exportJson(): JSONObject = JSONObject()
        .put("appointments", JSONArray(appointmentsToJson(_appointments.value)))
        .put("caregiver", caregiverToJson(_caregiver.value))
        .put("nextApptId", prefs.getInt(KEY_NEXT_ID, 1))

    /** Substitui os dados pelos do backup, cancelando e reagendando os lembretes de consultas. */
    @Synchronized
    fun importJson(o: JSONObject) {
        _appointments.value.forEach { Reminders.cancelAppointment(appContext, it.id) }
        val appts = parseAppointments(o.optJSONArray("appointments")?.toString() ?: "[]")
        val caregiver = parseCaregiver(o.optJSONObject("caregiver")?.toString())
        val nextId = maxOf(o.optInt("nextApptId", 1), (appts.maxOfOrNull { it.id } ?: 0) + 1)
        prefs.edit()
            .putString(KEY_APPTS, appointmentsToJson(appts))
            .putString(KEY_CAREGIVER, caregiverToJson(caregiver).toString())
            .putInt(KEY_NEXT_ID, nextId)
            .apply()
        _appointments.value = appts
        _caregiver.value = caregiver
        appts.forEach { Reminders.scheduleAppointment(appContext, it) }
    }

    private fun parseAppointments(json: String): List<Appointment> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            runCatching {
                Appointment(
                    id = o.getInt("id"),
                    kind = o.optString("kind", "Consulta"),
                    title = o.getString("title"),
                    dateTime = LocalDateTime.parse(o.getString("dateTime")),
                    place = o.optString("place", ""),
                    notes = o.optString("notes", ""),
                )
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    private fun appointmentsToJson(list: List<Appointment>): String {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("kind", a.kind)
                    .put("title", a.title)
                    .put("dateTime", a.dateTime.toString())
                    .put("place", a.place)
                    .put("notes", a.notes)
            )
        }
        return arr.toString()
    }

    private fun parseCaregiver(json: String?): Caregiver = runCatching {
        val o = JSONObject(json ?: return Caregiver())
        Caregiver(
            enabled = o.optBoolean("enabled", false),
            patientName = o.optString("patientName", ""),
            name = o.optString("name", ""),
            phone = o.optString("phone", ""),
            delayMinutes = o.optInt("delayMinutes", 60),
        )
    }.getOrDefault(Caregiver())

    private fun caregiverToJson(c: Caregiver): JSONObject = JSONObject()
        .put("enabled", c.enabled)
        .put("patientName", c.patientName)
        .put("name", c.name)
        .put("phone", c.phone)
        .put("delayMinutes", c.delayMinutes)
}
