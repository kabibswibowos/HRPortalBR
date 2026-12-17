package com.belgindo.hrportal.data

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class HRRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    private val wibZone: TimeZone = TimeZone.getTimeZone("Asia/Jakarta")

    suspend fun isHrAdmin(uid: String): Boolean {
        val doc = db.collection("hr_admins").document(uid).get().await()
        return doc.exists() && (doc.getBoolean("active") ?: true)
    }

    suspend fun employees(): List> =
        db.collection("employees").get().await().documents.map { doc ->
            (doc.data ?: emptyMap()).toMutableMap().apply { put("_id", doc.id) }
        }.sortedBy { (it["name"] as? String).orEmpty().lowercase() }

    suspend fun attendanceToday(): List> {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = wibZone }.format(Date())
        return db.collection("attendance").whereEqualTo("date", day).get().await().documents.map { doc ->
            (doc.data ?: emptyMap()).toMutableMap().apply { put("_id", doc.id) }
        }
    }

    suspend fun attendanceRange(from: String, to: String): List> =
        db.collection("attendance")
            .whereGreaterThanOrEqualTo("date", toIsoDate(from))
            .whereLessThanOrEqualTo("date", toIsoDate(to))
            .get().await().documents.map { doc ->
                (doc.data ?: emptyMap()).toMutableMap().apply { put("_id", doc.id) }
            }

    suspend fun requests(collection: String, limit: Long = 300): List> =
        db.collection(collection).orderBy("ts", Query.Direction.DESCENDING).limit(limit).get().await().documents.map { doc ->
            (doc.data ?: emptyMap()).toMutableMap().apply { put("_id", doc.id) }
        }

    suspend fun updateStatus(collection: String, id: String, status: String, extra: Map<String, Any?> = emptyMap()) {
        require(status in setOf("approved", "rejected"))
        db.collection(collection).document(id)
            .update(extra + mapOf("status" to status, "reviewedAt" to Timestamp.now())).await()
    }

    suspend fun updateEmployee(
        id: String,
        position: String,
        workArea: String,
        start: String,
        end: String,
        status: String
    ) {
        require(status in setOf("active", "pending", "inactive"))
        val finalStatus = if (position.isNotBlank() && status == "pending") "active" else status
        require(finalStatus != "active" || position.isNotBlank()) { "Isi jabatan sebelum mengaktifkan karyawan." }
        require(start.matches(Regex("(?:[01]\\d|2[0-3]):[0-5]\\d")) && end.matches(Regex("(?:[01]\\d|2[0-3]):[0-5]\\d"))) {
            "Format jam harus HH:mm."
        }
        db.collection("employees").document(id).update(
            mapOf(
                "position" to position.trim(),
                "workArea" to workArea.trim(),
                "workStart" to start.trim(),
                "workEnd" to end.trim(),
                "status" to finalStatus
            )
        ).await()
    }

    suspend fun resetDevice(id: String) {
        db.collection("employees").document(id)
            .update(mapOf("deviceId" to "", "deviceResetAt" to Timestamp.now())).await()
    }

    suspend fun deleteEmployee(id: String) {
        db.collection("employees").document(id).delete().await()
    }

    suspend fun office(): Map<String, Any?> =
        db.collection("config").document("office").get().await().data ?: emptyMap()

    suspend fun saveOffice(data: Map<String, Any?>) {
        db.collection("config").document("office").set(data).await()
    }

    suspend fun lastPurge(): String =
        db.collection("config").document("cleanup").get().await().getString("lastRun") ?: "belum pernah"

    fun currentWibYear(): Int =
        Calendar.getInstance(wibZone).get(Calendar.YEAR)

    fun todayIsoWib(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = wibZone }.format(Date())

    fun parseDate(value: Any?): Date? {
        if (value == null) return null
        if (value is Timestamp) return value.toDate()
        if (value is Date) return value
        val raw = value.toString().trim()
        if (raw.isEmpty() || raw == "—") return null
        val head = raw.take(10)
        val patterns = listOf("dd-MM-yyyy", "yyyy-MM-dd", "dd/MM/yyyy", "yyyy/MM/dd")
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = wibZone
                    isLenient = false
                }
                return sdf.parse(head)
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun formatDateId(value: Any?): String {
        if (value == null) return "—"
        val raw = value.toString().trim()
        if (raw.isEmpty() || raw == "—") return "—"
        val parsed = parseDate(raw) ?: return raw
        return SimpleDateFormat("dd-MM-yyyy", Locale("id", "ID")).apply { timeZone = wibZone }.format(parsed)
    }

    fun toIsoDate(value: Any?): String {
        if (value == null) return ""
        val raw = value.toString().trim()
        val parsed = parseDate(raw) ?: return raw
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = wibZone }.format(parsed)
    }

    fun yearOf(value: Any?): Int? {
        val parsed = parseDate(value) ?: return null
        val cal = Calendar.getInstance(wibZone).apply { time = parsed }
        return cal.get(Calendar.YEAR)
    }

    fun isDateInRange(targetIso: String, startRaw: Any?, endRaw: Any?): Boolean {
        val startIso = toIsoDate(startRaw)
        val endIso = toIsoDate(endRaw ?: startRaw)
        if (startIso.isBlank() || endIso.isBlank()) return false
        return targetIso in startIso..endIso
    }

    fun formatTime(value: Any?): String {
        val date = when (value) {
            is Timestamp -> value.toDate()
            is Date -> value
            else -> return "—"
        }
        return SimpleDateFormat("HH:mm", Locale("id", "ID")).apply { timeZone = wibZone }.format(date)
    }

    fun lateMinutes(tsValue: Any?, workStart: Any?): Int {
        val date = when (tsValue) {
            is Timestamp -> tsValue.toDate()
            is Date -> tsValue
            else -> return 0
        }
        val startStr = (workStart?.toString() ?: "08:00").trim()
        val parts = startStr.split(":")
        val startHour = parts.getOrNull(0)?.toIntOrNull() ?: 8
        val startMin = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val cal = Calendar.getInstance(wibZone).apply { time = date }
        val actualMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val scheduledMinutes = startHour * 60 + startMin
        return (actualMinutes - scheduledMinutes).coerceAtLeast(0)
    }
}
