package com.belgindo.hrportal.data

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Repository Android. Nama koleksi dan field mengikuti aplikasi desktop Hadiranku. */
class HRRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    companion object {
        val OFFICE_DEFAULTS = mapOf<String, Any>(
            "lat" to -7.050674, "lng" to 110.632633, "radiusM" to 100.0,
            "maxAccuracyM" to 50.0, "faceThreshold" to 0.65, "spoofThreshold" to 0.20,
            "hrContact" to "kabib.belgindo@gmail.com"
        )
        private val WIB = TimeZone.getTimeZone("Asia/Jakarta")
    }

    suspend fun isHrAdmin(uid: String): Boolean {
        val doc = db.collection("hr_admins").document(uid).get().await()
        return doc.exists() && (doc.getBoolean("active") ?: true)
    }

    suspend fun employees(): List<Map<String, Any?>> = db.collection("employees").get().await().documents.map {
        (it.data ?: emptyMap()).toMutableMap().apply { put("_id", it.id) }
    }.sortedBy { (it["name"] as? String).orEmpty().lowercase() }

    suspend fun attendanceToday(): List<Map<String, Any?>> = attendanceRange(todayIso(), todayIso())

    suspend fun attendanceRange(from: String, to: String): List<Map<String, Any?>> =
        db.collection("attendance").whereGreaterThanOrEqualTo("date", from)
            .whereLessThanOrEqualTo("date", to).get().await().documents.map {
                (it.data ?: emptyMap()).toMutableMap().apply { put("_id", it.id) }
            }.sortedWith(compareBy({ it["date"]?.toString().orEmpty() }, { it["name"]?.toString().orEmpty() }))

    suspend fun requests(collection: String, limit: Long = 300): List<Map<String, Any?>> {
        val orderField = if (collection == "overtimes") "startAt" else "ts"
        return db.collection(collection).orderBy(orderField, Query.Direction.DESCENDING).limit(limit).get().await().documents.map {
            (it.data ?: emptyMap()).toMutableMap().apply { put("_id", it.id) }
        }
    }

    suspend fun attempts(limit: Long = 100): List<Map<String, Any?>> = requests("attempts", limit)

    suspend fun updateStatus(collection: String, id: String, status: String) {
        require(collection in setOf("absences", "late_permissions"))
        require(status in setOf("approved", "rejected"))
        val ref = db.collection(collection).document(id)
        val fields = mutableMapOf<String, Any>("status" to status, "reviewedAt" to FieldValue.serverTimestamp())
        if (collection == "late_permissions" && status == "approved") {
            val snap = ref.get().await()
            fields["allowedTime"] = snap.getString("requestedTime") ?: "08:31"
        }
        ref.update(fields).await()
    }

    suspend fun updateEmployee(id: String, position: String, workArea: String, start: String, end: String, status: String) {
        require(status in setOf("active", "pending", "inactive"))
        val finalStatus = if (position.isNotBlank() && status == "pending") "active" else status
        require(finalStatus != "active" || position.isNotBlank()) { "Isi jabatan sebelum mengaktifkan karyawan." }
        require(start.matches(Regex("(?:[01]\\d|2[0-3]):[0-5]\\d")) && end.matches(Regex("(?:[01]\\d|2[0-3]):[0-5]\\d"))) { "Format jam harus HH:mm." }
        db.collection("employees").document(id).update(mapOf(
            "position" to position.trim(), "workArea" to workArea.trim(),
            "workStart" to start.trim(), "workEnd" to end.trim(), "status" to finalStatus
        )).await()
    }

    suspend fun resetDevice(id: String) {
        db.collection("employees").document(id).update(mapOf("deviceId" to "")).await()
    }

    /** Sama dengan reset wajah desktop: hapus profil; riwayat attendance tetap tersimpan.
     * Penghapusan masterPhoto di Supabase wajib dilakukan oleh backend tepercaya, bukan APK.
     */
    suspend fun deleteEmployeeForReRegistration(id: String) {
        db.collection("employees").document(id).delete().await()
    }

    suspend fun office(): Map<String, Any?> {
        val ref = db.collection("config").document("office")
        val snap = ref.get().await()
        if (!snap.exists()) ref.set(OFFICE_DEFAULTS).await()
        val merged = mutableMapOf<String, Any?>()
        merged.putAll(OFFICE_DEFAULTS)
        snap.data?.forEach { (key, value) -> merged[key] = value }
        return merged
    }
    suspend fun saveOffice(data: Map<String, Any?>) { db.collection("config").document("office").set(data).await() }
    suspend fun lastPurge(): String = db.collection("config").document("cleanup").get().await().getString("lastRun") ?: "belum pernah"

    fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = WIB }.format(Date())
    fun formatTime(value: Any?): String {
        val date = when (value) { is Timestamp -> value.toDate(); is Date -> value; else -> return "—" }
        return SimpleDateFormat("HH:mm", Locale("id", "ID")).apply { timeZone = WIB }.format(date)
    }
    fun formatDate(value: Any?): String = value?.toString()?.take(10) ?: "—"
    fun lateMinutes(value: Any?, workStart: String = "08:00"): Int {
        val date = when (value) { is Timestamp -> value.toDate(); is Date -> value; else -> return 0 }
        val c = Calendar.getInstance(WIB).apply { time = date }
        val parts = workStart.split(":"); val start = (parts.getOrNull(0)?.toIntOrNull() ?: 8) * 60 + (parts.getOrNull(1)?.toIntOrNull() ?: 0)
        return maxOf(0, c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE) - start)
    }

    fun entryFlags(entry: Map<*, *>?, office: Map<String, Any?>): List<String> {
        if (entry == null) return emptyList()
        val flags = mutableListOf<String>()
        val ts = entry["ts"] as? Timestamp
        val clientTime = (entry["clientTime"] as? Number)?.toLong()
        if (ts != null && clientTime != null && kotlin.math.abs(ts.toDate().time - clientTime) > 120_000L) flags += "jam HP tidak sinkron"
        val faceRaw = (entry["faceScore"] as? Number)?.toDouble()
        val face = faceRaw?.takeIf { it != 0.0 } ?: 1.0
        val spoof = (entry["spoofScore"] as? Number)?.toDouble() ?: 0.0
        val distance = (entry["distanceM"] as? Number)?.toDouble() ?: 0.0
        if (face < ((office["faceThreshold"] as? Number)?.toDouble() ?: 0.65)) flags += "kecocokan wajah rendah"
        if (spoof > ((office["spoofThreshold"] as? Number)?.toDouble() ?: 0.20)) flags += "dicurigai spoof"
        if (distance > ((office["radiusM"] as? Number)?.toDouble() ?: 100.0)) flags += "di luar radius"
        return flags
    }

    fun attendanceFlags(checkIn: Map<*, *>?, checkOut: Map<*, *>?, office: Map<String, Any?>): List<String> =
        entryFlags(checkIn, office) + entryFlags(checkOut, office).map { "pulang: $it" }

    data class LeaveBalance(val year: Int, val quotaTotal: Int, val lebaranDeducted: Int,
        val baseRemaining: Int, val usedApproved: Int, val usedPending: Int, val remaining: Int)

    /** Menyalin aturan logic.py desktop: kuota 12, potongan Lebaran 6; Senin/Sabtu/tanggal merah 3,
     * Selasa-Jumat 1 per hari, Minggu tidak dihitung (peringatan ditampilkan terpisah).
     */
    fun leaveDeduction(request: Map<String, Any?>, holidays: Set<String> = emptySet()): Int {
        val category = request["category"]?.toString()?.trim()?.lowercase().orEmpty()
        if (category.isNotBlank() && !category.contains("cuti") && !category.contains("tidak masuk")) return 0
        val start = parseDate(request["startDate"] ?: request["date"]) ?: return 1
        val end = parseDate(request["endDate"] ?: request["date"] ?: start)?.takeIf { !it.before(start) } ?: start
        val c = Calendar.getInstance(WIB).apply { time = start }
        var regular = 0; var special = false
        while (!c.time.after(end)) {
            val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.time)
            when (c.get(Calendar.DAY_OF_WEEK)) {
                Calendar.SUNDAY -> Unit
                Calendar.MONDAY, Calendar.SATURDAY -> special = true
                else -> if (iso in holidays) special = true else regular++
            }
            c.add(Calendar.DAY_OF_MONTH, 1)
        }
        return regular + if (special) 3 else 0
    }
    fun leaveBalance(uid: String, absenceRows: List<Map<String, Any?>>, year: Int): LeaveBalance {
        var approved = 0; var pending = 0
        absenceRows.filter { it["uid"]?.toString() == uid }.forEach { r ->
            val status = r["status"]?.toString()?.lowercase() ?: "pending"
            if (status == "rejected") return@forEach
            val date = (r["startDate"] ?: r["date"])?.toString().orEmpty()
            if (date.isNotBlank() && !date.startsWith("$year-")) return@forEach
            val d = leaveDeduction(r)
            if (status == "approved") approved += d else if (status == "pending") pending += d
        }
        val base = 6
        return LeaveBalance(year, 12, 6, base, approved, pending, maxOf(0, base - approved))
    }
    private fun parseDate(v: Any?): Date? = try {
        if (v == null) null else SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false; timeZone = WIB }.parse(v.toString().take(10))
    } catch (_: Exception) { null }
}
