package com.belgindo.hrportal

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.CustomCredential
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.GoogleAuthProvider
import com.belgindo.hrportal.data.HRRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private val Navy = Color(0xFF102A43)
private val Teal = Color(0xFF168C83)
private val Ink = Color(0xFF243B53)
private val Muted = Color(0xFF627D98)
private val Paper = Color(0xFFF7F5F0)
private val Line = Color(0xFFE3E8EE)

class MainActivity : ComponentActivity() {
    private val repo by lazy { HRRepository() }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = lightColorScheme(primary = Teal, secondary = Navy, background = Paper)) {
            PortalRoot(repo) { signInGoogle() }
        } }
    }

    private suspend fun signInGoogle() {
        val option = GetGoogleIdOption.Builder()
            .setServerClientId(getString(R.string.google_web_client_id))
            .setFilterByAuthorizedAccounts(false).setAutoSelectEnabled(false).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val result = CredentialManager.create(this).getCredential(this, request)
        val raw = result.credential
        require(raw is CustomCredential && raw.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) { "Jenis kredensial Google tidak didukung." }
        val credential = GoogleIdTokenCredential.createFrom(raw.data)
        repo.auth.signInWithCredential(GoogleAuthProvider.getCredential(credential.idToken, null)).await()
    }
}

@Composable
private fun PortalRoot(repo: HRRepository, signIn: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf(repo.auth.currentUser) }
    var authorized by remember { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    DisposableEffect(repo.auth) {
        val listener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { user = it.currentUser; authorized = null }
        repo.auth.addAuthStateListener(listener)
        onDispose { repo.auth.removeAuthStateListener(listener) }
    }
    LaunchedEffect(user?.uid) {
        if (user != null) {
            authorized = try { repo.isHrAdmin(user!!.uid) } catch (e: Exception) { error = e.message ?: "Gagal memeriksa akses"; false }
        }
    }
    when {
        user == null -> LoginScreen(busy, error) {
            busy = true; error = ""
            scope.launch { try { signIn() } catch (e: Exception) { error = e.message ?: "Login gagal" } finally { busy = false } }
        }
        authorized == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        authorized == false -> AccessDenied(user?.email.orEmpty()) { repo.auth.signOut(); authorized = null }
        else -> HRHome(repo) { repo.auth.signOut(); authorized = null }
    }
}

@Composable
private fun LoginScreen(busy: Boolean, error: String, onLogin: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Paper).padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(76.dp).background(Teal, RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) { Text("BR", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(20.dp)); Text("HR Portal BR", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = Navy)
        Text("Portal administrasi SDM PT Belgindo Raya", color = Muted)
        Spacer(Modifier.height(28.dp))
        Button(onClick = onLogin, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp) else Icon(Icons.Default.Login, null)
            Spacer(Modifier.width(8.dp)); Text("Masuk dengan Google")
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 14.dp))
        Text("Akses hanya untuk akun yang terdaftar sebagai HR/Admin.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 18.dp))
    }
}

@Composable
private fun AccessDenied(email: String, logout: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.Lock, null, tint = Color(0xFFB22222), modifier = Modifier.size(48.dp))
        Text("Akses tidak diizinkan", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Navy)
        Text("$email belum memiliki hak HR/Admin.", color = Muted)
        Button(onClick = logout, modifier = Modifier.padding(top = 18.dp)) { Text("Keluar") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HRHome(repo: HRRepository, logout: () -> Unit) {
    var selected by remember { mutableStateOf("Ringkasan") }
    var refresh by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var employees by remember { mutableStateOf<List<Map<String, Any?>>>(emptyList()) }
    var attendance by remember { mutableStateOf<List<Map<String, Any?>>>(emptyList()) }
    var absences by remember { mutableStateOf<List<Map<String, Any?>>>(emptyList()) }
    var late by remember { mutableStateOf<List<Map<String, Any?>>>(emptyList()) }
    var overtime by remember { mutableStateOf<List<Map<String, Any?>>>(emptyList()) }
    var office by remember { mutableStateOf<Map<String, Any?>>(emptyMap()) }
    var lastPurge by remember { mutableStateOf("—") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(refresh) {
        loading = true; message = ""
        try {
            employees = repo.employees(); attendance = repo.attendanceToday()
            absences = repo.requests("absences"); late = repo.requests("late_permissions")
            overtime = repo.requests("overtimes", 500); office = repo.office(); lastPurge = repo.lastPurge()
        } catch (e: Exception) { message = e.message ?: "Gagal memuat data" } finally { loading = false }
    }
    Scaffold(containerColor = Paper, topBar = {
        TopAppBar(title = { Column { Text("HR Portal BR", color = Color.White, fontWeight = FontWeight.Bold); Text("PT Belgindo Raya", color = Color(0xFFBDD6E5), fontSize = 11.sp) } },
            actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Default.Refresh, null, tint = Color.White) }; IconButton(onClick = logout) { Icon(Icons.Default.Logout, null, tint = Color.White) } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Navy))
    }, bottomBar = {
        NavigationBar(containerColor = Color.White) {
            val visible = listOf("Ringkasan", "Karyawan", "Absensi", "Tidak Masuk", "Lainnya")
            visible.forEach { item -> NavigationBarItem(selected = (if (selected in listOf("Izin Telat", "Lembur", "Pengaturan")) "Lainnya" else selected) == item,
                onClick = { selected = if (item == "Lainnya") "Pengaturan" else item }, icon = { Icon(when(item) { "Ringkasan" -> Icons.Default.Dashboard; "Karyawan" -> Icons.Default.Groups; "Absensi" -> Icons.Default.EventAvailable; "Tidak Masuk" -> Icons.Default.EventBusy; else -> Icons.Default.MoreHoriz }, null) }, label = { Text(item, fontSize = 10.sp) }) }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (selected == "Pengaturan") {
                ScrollableTabRow(selectedTabIndex = 0, edgePadding = 12.dp) { listOf("Izin Telat", "Lembur", "Pengaturan").forEach { TextButton(onClick = { selected = it }) { Text(it) } } }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
            when (selected) {
                "Ringkasan" -> OverviewScreen(employees, attendance, repo)
                "Karyawan" -> EmployeesScreen(employees, repo) { refresh++ }
                "Absensi" -> AttendanceScreen(attendance, repo)
                "Tidak Masuk" -> RequestsScreen("Pengajuan tidak masuk", absences, "absences", repo) { refresh++ }
                "Izin Telat" -> RequestsScreen("Izin terlambat", late, "late_permissions", repo) { refresh++ }
                "Lembur" -> OvertimeScreen(overtime, repo)
                else -> SettingsScreen(office, lastPurge, repo) { refresh++ }
            }
        }
    }
}

@Composable
private fun OverviewScreen(employees: List<Map<String, Any?>>, rows: List<Map<String, Any?>>, repo: HRRepository) {
    val active = employees.count { it["status"] == "active" }
    val pending = employees.count { it["status"] == "pending" }
    val hadir = rows.count { it["checkIn"] != null }
    val terlambat = rows.count { row ->
        val check = row["checkIn"] as? Map<*, *>; val ts = check?.get("ts") as? com.google.firebase.Timestamp
        val d = ts?.toDate(); d != null && (d.hours * 60 + d.minutes) > 8 * 60
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Heading("DASHBOARD HR", "Ringkasan kehadiran", "Data diambil langsung dari Firebase.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Karyawan aktif", active.toString(), Modifier.weight(1f)); StatCard("Menunggu", pending.toString(), Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp)); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Hadir hari ini", hadir.toString(), Modifier.weight(1f)); StatCard("Terlambat", terlambat.toString(), Modifier.weight(1f))
        }
        Spacer(Modifier.height(18.dp)); Text("Aktivitas absensi hari ini", fontWeight = FontWeight.Bold, color = Navy)
        rows.forEach { row -> SimpleRow(row["name"]?.toString() ?: row["uid"]?.toString().orEmpty(), "Masuk: ${repo.formatTime((row["checkIn"] as? Map<*, *>)?.get("ts"))} · Pulang: ${repo.formatTime((row["checkOut"] as? Map<*, *>)?.get("ts"))}") }
    }
}

@Composable private fun EmployeesScreen(rows: List<Map<String, Any?>>, repo: HRRepository, changed: () -> Unit) {
    var filter by remember { mutableStateOf("active") }; var chosen by remember { mutableStateOf<Map<String, Any?>?>(null) }
    val list = rows.filter { it["status"] == filter }
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Heading("DATA KARYAWAN", "Pengajuan & karyawan", "Pilih karyawan untuk mengatur jabatan, jam kerja, dan status.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(filter == "active", { filter = "active" }, label = { Text("Karyawan tetap") }); FilterChip(filter == "pending", { filter = "pending" }, label = { Text("Pelamar baru") }); FilterChip(filter == "inactive", { filter = "inactive" }, label = { Text("Nonaktif") }) }
        LazyColumn { items(list) { emp -> Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { chosen = emp }) { Column(Modifier.padding(13.dp)) { Text(emp["name"]?.toString() ?: "Tanpa nama", fontWeight = FontWeight.Bold, color = Navy); Text("${emp["email"] ?: "—"} · ${emp["position"] ?: "Belum ada jabatan"}", color = Muted, fontSize = 12.sp); Text("${emp["workStart"] ?: "—"} – ${emp["workEnd"] ?: "—"}", fontSize = 12.sp) } } } }
    }
    chosen?.let { EmployeeEditor(it, repo, { chosen = null; changed() }, { chosen = null }) }
}

@Composable private fun EmployeeEditor(emp: Map<String, Any?>, repo: HRRepository, saved: () -> Unit, close: () -> Unit) {
    val scope = rememberCoroutineScope(); var position by remember(emp) { mutableStateOf(emp["position"]?.toString().orEmpty()) }; var start by remember(emp) { mutableStateOf(emp["workStart"]?.toString() ?: "08:00") }; var end by remember(emp) { mutableStateOf(emp["workEnd"]?.toString() ?: "16:00") }; var status by remember(emp) { mutableStateOf(emp["status"]?.toString() ?: "pending") }; var err by remember { mutableStateOf("") }; var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = close, title = { Text(emp["name"]?.toString() ?: "Karyawan") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("NIK: ${emp["nik"] ?: "—"}\nEmail: ${emp["email"] ?: "—"}\nTelepon: ${emp["phone"] ?: "—"}", color = Muted, fontSize = 12.sp)
            OutlinedTextField(position, { position = it }, label = { Text("Jabatan") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(start, { start = it }, label = { Text("Jam masuk (HH:mm)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(end, { end = it }, label = { Text("Jam pulang (HH:mm)") }, modifier = Modifier.fillMaxWidth())
            Row { listOf("active", "pending", "inactive").forEach { FilterChip(status == it, { status = it }, label = { Text(it) }, modifier = Modifier.padding(end = 4.dp)) } }
            if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = { TextButton(onClick = { scope.launch { try { repo.updateEmployee(emp["_id"].toString(), position, start, end, status); saved() } catch(e: Exception) { err = e.message ?: "Gagal menyimpan" } } }) { Text("Simpan") } }, dismissButton = { Row { TextButton(onClick = { scope.launch { try { repo.resetDevice(emp["_id"].toString()); saved() } catch(e: Exception) { err = e.message ?: "Gagal reset" } } }) { Text("Reset HP") }; TextButton(onClick = { confirmDelete = true }) { Text("Hapus & daftar ulang") }; TextButton(onClick = close) { Text("Tutup") } } })
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("Hapus data karyawan?") }, text = { Text("Data profil dan foto master harus didaftarkan ulang. Riwayat absensi lama tetap tersimpan. Lanjutkan?") }, confirmButton = { TextButton(onClick = { scope.launch { try { repo.deleteEmployee(emp["_id"].toString()); confirmDelete = false; saved() } catch(e: Exception) { err = e.message ?: "Gagal menghapus karyawan"; confirmDelete = false } } }) { Text("Ya, hapus") } }, dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Batal") } })
}

@Composable private fun AttendanceScreen(rows: List<Map<String, Any?>>, repo: HRRepository) {
    Column(Modifier.fillMaxSize().padding(14.dp)) { Heading("RIWAYAT KEHADIRAN", "Absensi hari ini", "Daftar catatan check-in dan check-out."); LazyColumn { items(rows) { r -> SimpleRow(r["name"]?.toString() ?: r["uid"].toString(), "Tanggal ${r["date"] ?: "—"} · Masuk ${repo.formatTime((r["checkIn"] as? Map<*, *>)?.get("ts"))} · Pulang ${repo.formatTime((r["checkOut"] as? Map<*, *>)?.get("ts"))}") } } }
}

@Composable private fun RequestsScreen(title: String, rows: List<Map<String, Any?>>, collection: String, repo: HRRepository, changed: () -> Unit) {
    val scope = rememberCoroutineScope(); var selected by remember { mutableStateOf<Map<String, Any?>?>(null) }; var error by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(14.dp)) { Heading("PERMOHONAN", title, "Pilih pengajuan untuk melihat alasan dan memproses persetujuan."); if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error); LazyColumn { items(rows) { row -> Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { selected = row }) { Column(Modifier.padding(13.dp)) { Text(row["name"]?.toString() ?: row["uid"]?.toString().orEmpty(), fontWeight = FontWeight.Bold); Text("${row["date"] ?: "—"} · ${row["status"] ?: "pending"}", color = Muted, fontSize = 12.sp); Text(row["reason"]?.toString() ?: "Tanpa alasan") } } } } }
    selected?.let { row -> AlertDialog(onDismissRequest = { selected = null }, title = { Text(title) }, text = { Column { Text("${row["name"] ?: row["uid"]}\nTanggal: ${row["date"] ?: "—"}\nAlasan: ${row["reason"] ?: "—"}\nStatus: ${row["status"] ?: "pending"}"); if (collection == "late_permissions") Text("Waktu diminta: ${row["requestedTime"] ?: "—"}") } }, confirmButton = { TextButton(enabled = row["status"] == "pending", onClick = { scope.launch { try { val extra = if (collection == "late_permissions") mapOf("allowedTime" to (row["requestedTime"] ?: "08:31")) else emptyMap(); repo.updateStatus(collection, row["_id"].toString(), "approved", extra); selected = null; changed() } catch(e: Exception) { error = e.message ?: "Gagal" } } }) { Text("Setujui") } }, dismissButton = { Row { TextButton(enabled = row["status"] == "pending", onClick = { scope.launch { try { repo.updateStatus(collection, row["_id"].toString(), "rejected"); selected = null; changed() } catch(e: Exception) { error = e.message ?: "Gagal" } } }) { Text("Tolak") }; TextButton(onClick = { selected = null }) { Text("Tutup") } } }) }
}

@Composable private fun OvertimeScreen(rows: List<Map<String, Any?>>, repo: HRRepository) {
    Column(Modifier.fillMaxSize().padding(14.dp)) { Heading("AKTIVITAS KARYAWAN", "Lembur", "Catatan mulai dan selesai lembur. Tidak memerlukan persetujuan HR."); LazyColumn { items(rows) { r -> SimpleRow(r["name"]?.toString() ?: r["uid"].toString(), "${r["date"] ?: "—"} · ${repo.formatTime(r["startAt"])} – ${repo.formatTime(r["endAt"])} · ${r["status"] ?: "active"}\n${r["reason"] ?: ""}") } } }
}

@Composable private fun SettingsScreen(data: Map<String, Any?>, lastPurge: String, repo: HRRepository, changed: () -> Unit) {
    val keys = listOf("lat", "lng", "radiusM", "maxAccuracyM", "faceThreshold", "spoofThreshold", "hrContact")
    val labels = listOf("Latitude kantor", "Longitude kantor", "Radius absen (meter)", "Akurasi GPS maksimal (meter)", "Ambang kecocokan wajah", "Ambang spoof", "Kontak HR")
    val values = remember(data) { keys.associateWith { mutableStateOf(data[it]?.toString().orEmpty()) } }
    val scope = rememberCoroutineScope(); var status by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) { Heading("KONFIGURASI", "Pengaturan kehadiran", "Perubahan disimpan ke config/office dan digunakan aplikasi karyawan.")
        keys.forEachIndexed { i, key -> OutlinedTextField(values[key]!!.value, { values[key]!!.value = it }, label = { Text(labels[i]) }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), singleLine = true) }
        Button(onClick = { scope.launch { try { val map = keys.associate { key -> key to if (key == "hrContact") values[key]!!.value else values[key]!!.value.toDouble() }; repo.saveOffice(map); status = "Pengaturan tersimpan"; changed() } catch(e: Exception) { status = e.message ?: "Nilai tidak valid" } } }) { Text("Simpan pengaturan") }
        Spacer(Modifier.height(16.dp)); Text("Retensi foto", fontWeight = FontWeight.Bold, color = Navy); Text("Pembersihan foto dilakukan melalui layanan tepercaya. Riwayat absensi Firestore tidak dihapus.", color = Muted); Text("Pembersihan terakhir: $lastPurge", color = Teal); if (status.isNotBlank()) Text(status, color = Teal)
    }
}

@Composable private fun Heading(eyebrow: String, title: String, description: String) { Column(Modifier.padding(bottom = 14.dp)) { Text(eyebrow, color = Teal, fontSize = 10.sp, fontWeight = FontWeight.Bold); Text(title, color = Navy, fontSize = 22.sp, fontWeight = FontWeight.Bold); Text(description, color = Muted, fontSize = 12.sp) } }
@Composable private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) { Card(modifier, colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) { Column(Modifier.padding(14.dp)) { Text(label, color = Muted, fontSize = 11.sp); Text(value, color = Navy, fontSize = 27.sp, fontWeight = FontWeight.Bold) } } }
@Composable private fun SimpleRow(title: String, subtitle: String) { Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) { Column(Modifier.padding(13.dp)) { Text(title, color = Navy, fontWeight = FontWeight.SemiBold); Text(subtitle, color = Muted, fontSize = 12.sp) } } }
