package com.belgindo.hrportal.data

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class HRRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    suspend fun isHrAdmin(uid: String): Boolean {
        val doc = db.collection("hr_admins").document(uid).get().await()
        return doc.exists() && (doc.getBoolean("active") ?: true)
    }

    suspend fun employees(): List<Map<String, Any?>> = db.collection("employees").get().await().documents.map {
        (it.data ?: emptyMap()).toMutableMap().apply { put("_id", it.id) }
    }.sortedBy { (it["name"] as? String).orEmpty().lowercase() }

    suspend fun attendanceToday(): List<Map<String, Any?>> {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Jakarta") }.format(Date())
        return db.collection("attendance").whereEqualTo("date", day).get().await().documents.map {
            (it.data ?: emptyMap()).toMutableMap().apply { put("_id", it.id) }
        }
    }

    suspend fun attendanceRange(from: String, to: String): List<Map<String, Any?>> =
        db.collection("attendance").whereGreaterThanOrEqualTo("date", from).whereLessThanOrEqualTo("date", to)
            .get().await().documents.map { (it.data ?: emptyMap()).toMutableMap().apply { put("_id", it.id) } }

    suspend fun requests(collection: String, limit: Long = 300): List<Map<String, Any?>> =
        db.collection(collection).orderBy("ts", Query.Direction.DESCENDING).limit(limit).get().await().documents.map {
            (it.data ?: emptyMap()).toMutableMap().apply { put("_id", it.id) }
        }

    suspend fun updateStatus(collection: String, id: String, status: String, extra: Map<String, Any?> = emptyMap()) {
        require(status in setOf("approved", "rejected"))
        db.collection(collection).document(id).update(extra + mapOf("status" to status, "reviewedAt" to Timestamp.now())).await()
    }

    suspend fun updateEmployee(id: String, position: String, start: String, end: String, status: String) {
        require(status in setOf("active", "pending", "inactive"))
        val finalStatus = if (position.isNotBlank() && status == "pending") "active" else status
        require(finalStatus != "active" || position.isNotBlank()) { "Isi jabatan sebelum mengaktifkan karyawan." }
        require(start.matches(Regex("(?:[01]\\d|2[0-3]):[0-5]\\d")) && end.matches(Regex("(?:[01]\\d|2[0-3]):[0-5]\\d"))) { "Format jam harus HH:mm." }
        db.collection("employees").document(id).update(mapOf(
            "position" to position.trim(), "workStart" to start.trim(), "workEnd" to end.trim(), "status" to finalStatus
        )).await()
    }

    suspend fun resetDevice(id: String) {
        db.collection("employees").document(id).update(mapOf("deviceId" to "", "deviceResetAt" to Timestamp.now())).await()
    }

    suspend fun deleteEmployee(id: String) {
        db.collection("employees").document(id).delete().await()
    }

    suspend fun office(): Map<String, Any?> = db.collection("config").document("office").get().await().data ?: emptyMap()
    suspend fun saveOffice(data: Map<String, Any?>) { db.collection("config").document("office").set(data).await() }
    suspend fun lastPurge(): String = db.collection("config").document("cleanup").get().await().getString("lastRun") ?: "belum pernah"

    fun formatTime(value: Any?): String {
        val date = when (value) { is Timestamp -> value.toDate(); is Date -> value; else -> return "—" }
        return SimpleDateFormat("HH:mm", Locale("id", "ID")).apply { timeZone = TimeZone.getTimeZone("Asia/Jakarta") }.format(date)
    }
}
