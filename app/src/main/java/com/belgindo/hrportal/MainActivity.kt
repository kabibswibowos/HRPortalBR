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
import androidx.compose.ui.platform.LocalUriHandler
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
    var attempts by remember { mutableStateOf<List<Map<String, Any?>>>(emptyList()) }
    var dateFrom by remember { mutableStateOf(repo.todayIso()) }
    var dateTo by remember { mutableStateOf(repo.todayIso()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(refresh) {
        loading = true; message = ""
        try {
            employees = repo.employees(); val empIndex = employees.associateBy { it["_id"]?.toString() }; attendance = repo.attendanceToday().map { row -> val emp = empIndex[row["uid"]?.toString()] ?: emptyMap(); row + mapOf("workStart" to emp["workStart"], "position" to emp["position"], "name" to (row["name"] ?: emp["name"])) }
            absences = repo.requests("absences"); late = repo.requests("late_permissions")
            overtime = repo.requests("overtimes", 500); attempts = repo.attempts(100); office = repo.office(); lastPurge = repo.lastPurge()
        } catch (e: Exception) { message = e.message ?: "Gagal memuat data" } finally { loading = false }
    }
    Scaffold(containerColor = Paper, topBar = {
        TopAppBar(title = { Column { Text("HR Portal BR", color = Color.White, fontWeight = FontWeight.Bold); Text("PT Belgindo Raya", color = Color(0xFFBDD6E5), fontSize = 11.sp) } },
            actions = { IconButton(onClick = { refresh++ }) { Icon(Icons.Default.Refresh, null, tint = Color.White) }; IconButton(onClick = logout) { Icon(Icons.Default.Logout, null, tint = Color.White) } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Navy))
    }, bottomBar = {
        NavigationBar(containerColor = Color.White) {
            val visible = listOf("Ringkasan", "Karyawan", "Absensi", "Tidak Masuk", "Lainnya")
            visible.forEach { item -> NavigationBarItem(selected = (if (selected in listOf("Izin Telat", "Lembur", "Percobaan", "Pengaturan")) "Lainnya" else selected) == item,
                onClick = { selected = if (item == "Lainnya") "Pengaturan" else item }, icon = { Icon(when(item) { "Ringkasan" -> Icons.Default.Dashboard; "Karyawan" -> Icons.Default.Groups; "Absensi" -> Icons.Default.EventAvailable; "Tidak Masuk" -> Icons.Default.EventBusy; else -> Icons.Default.MoreHoriz }, null) }, label = { Text(item, fontSize = 10.sp) }) }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (selected in listOf("Izin Telat", "Lembur", "Percobaan", "Pengaturan")) {
                ScrollableTabRow(selectedTabIndex = listOf("Izin Telat", "Lembur", "Percobaan", "Pengaturan").indexOf(selected).coerceAtLeast(0), edgePadding = 12.dp) { listOf("Izin Telat", "Lembur", "Percobaan", "Pengaturan").forEach { TextButton(onClick = { selected = it }) { Text(it) } } }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
            when (selected) {
                "Ringkasan" -> OverviewScreen(employees, attendance, absences, office, repo)
                "Karyawan" -> EmployeesScreen(employees, absences, late, repo) { refresh++ }
                "Absensi" -> AttendanceScreen(attendance, office, repo, dateFrom, dateTo, { dateFrom = it }, { dateTo = it }) { from, to -> scope.launch { try { loading = true; val empIndex = employees.associateBy { it["_id"]?.toString() }; attendance = repo.attendanceRange(from, to).map { row -> val emp = empIndex[row["uid"]?.toString()] ?: emptyMap(); row + mapOf("workStart" to emp["workStart"], "position" to emp["position"], "name" to (row["name"] ?: emp["name"])) }; message = "" } catch (e: Exception) { message = e.message ?: "Gagal memuat riwayat" } finally { loading = false } } }
                "Tidak Masuk" -> RequestsScreen("Pengajuan tidak masuk", absences, "absences", repo) { refresh++ }
                "Izin Telat" -> RequestsScreen("Izin terlambat", late, "late_permissions", repo) { refresh++ }
                "Lembur" -> OvertimeScreen(overtime, repo)
                "Percobaan" -> AttemptsScreen(attempts, office, repo)
                else -> SettingsScreen(office, lastPurge, repo) { refresh++ }
            }
        }
    }
}

@Composable
private fun OverviewScreen(employees: List<Map<String, Any?>>, rows: List<Map<String, Any?>>, absences: List<Map<String, Any?>>, office: Map<String, Any?>, repo: HRRepository) {
    val activeEmployees = employees.filter { it["status"] == "active" }
    val active = activeEmployees.size
    val pending = employees.count { it["status"] == "pending" }
    val activeIds = activeEmployees.mapNotNull { it["_id"]?.toString() }.toSet()
    val todayRows = rows.filter { row -> row["uid"]?.toString()?.let { it in activeIds } == true }
    val presentIds = todayRows.mapNotNull { it["uid"]?.toString() }.toSet()
    val hadir = todayRows.count { it["checkIn"] != null }
    val today = repo.todayIso()
    val absent = (activeIds - presentIds).size
    val approvedAwayDetails = absences.filter { it["status"]?.toString()?.lowercase() == "approved" }.filter { r ->
        val start = (r["startDate"] ?: r["date"])?.toString()?.take(10) ?: ""
        val end = (r["endDate"] ?: r["date"] ?: r["startDate"])?.toString()?.take(10) ?: start
        start.isNotBlank() && start <= today && today <= end
    }.associateBy { it["uid"]?.toString().orEmpty() }
    val terlambat = todayRows.count { row ->
        val check = row["checkIn"] as? Map<*, *>; repo.lateMinutes(check?.get("ts"), row["workStart"]?.toString() ?: "08:00") > 0
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Heading("DASHBOARD HR", "Ringkasan kehadiran hari ini", "Indikator mengikuti status karyawan aktif, absensi, dan jadwal kerja.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Menunggu persetujuan", pending.toString(), Modifier.weight(1f)); StatCard("Hadir hari ini", hadir.toString(), Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp)); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Tidak masuk / belum absen", absent.toString(), Modifier.weight(1f)); StatCard("Terlambat hari ini", terlambat.toString(), Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp)); StatCard("Total karyawan aktif", active.toString(), Modifier.fillMaxWidth())
        Spacer(Modifier.height(18.dp)); Text("Absensi hari ini", fontWeight = FontWeight.Bold, color = Navy)
        todayRows.forEach { row ->
            val checkIn = row["checkIn"] as? Map<*, *>; val checkOut = row["checkOut"] as? Map<*, *>
            val late = repo.lateMinutes(checkIn?.get("ts"), row["workStart"]?.toString() ?: "08:00")
            val flags = repo.attendanceFlags(checkIn, checkOut, office).distinct()
            SimpleRow(row["name"]?.toString() ?: row["uid"]?.toString().orEmpty(),
                "Masuk ${repo.formatTime(checkIn?.get("ts"))} · Pulang ${repo.formatTime(checkOut?.get("ts"))} · Telat $late mnt${if (flags.isNotEmpty()) "\n${flags.joinToString(", ")}" else ""}")
        }
        val missing = activeEmployees.filter { it["_id"]?.toString() !in presentIds }
        if (missing.isNotEmpty()) {
            Spacer(Modifier.height(12.dp)); Text("Belum tercatat absensi (${missing.size})", fontWeight = FontWeight.Bold, color = Color(0xFFB26A00))
            missing.forEach { emp ->
                val uid = emp["_id"]?.toString().orEmpty(); val away = approvedAwayDetails[uid]
                val note = if (away != null) "${away["category"] ?: "Tidak masuk"}: ${away["reason"] ?: "Disetujui"}" else "Belum absen masuk"
                SimpleRow(emp["name"]?.toString() ?: "Tanpa nama", "${emp["position"] ?: "Belum ada jabatan"} · $note")
            }
        }
    }
}

@Composable private fun EmployeesScreen(rows: List<Map<String, Any?>>, absences: List<Map<String, Any?>>, lateRequests: List<Map<String, Any?>>, repo: HRRepository, changed: () -> Unit) {
    var filter by remember { mutableStateOf("active") }; var chosen by remember { mutableStateOf<Map<String, Any?>?>(null) }
    var query by remember { mutableStateOf("") }
    var deviceFilter by remember { mutableStateOf("Semua perangkat") }
    val list = rows.filter { emp ->
        val hay = "${emp["name"] ?: ""} ${emp["email"] ?: ""} ${emp["position"] ?: ""} ${emp["workArea"] ?: emp["jobSection"] ?: ""}".lowercase()
        emp["status"] == filter && (query.isBlank() || hay.contains(query.lowercase())) &&
            (deviceFilter == "Semua perangkat" || (deviceFilter == "Terikat" && !emp["deviceId"]?.toString().isNullOrBlank()) || (deviceFilter == "Bebas" && emp["deviceId"]?.toString().isNullOrBlank()))
    }.sortedBy { it["name"]?.toString()?.lowercase().orEmpty() }
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Heading("DATA KARYAWAN", "Pengajuan & karyawan", "Cari karyawan, saring perangkat, lalu atur jabatan, posisi pekerjaan, jam kerja, dan status.")
        OutlinedTextField(query, { query = it }, label = { Text("Cari nama / email / posisi") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(filter == "active", { filter = "active" }, label = { Text("Karyawan tetap") }); FilterChip(filter == "pending", { filter = "pending" }, label = { Text("Pelamar baru") }); FilterChip(filter == "inactive", { filter = "inactive" }, label = { Text("Nonaktif") }) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Semua perangkat", "Terikat", "Bebas").forEach { FilterChip(deviceFilter == it, { deviceFilter = it }, label = { Text(it) }) } }
        Text("${list.size} karyawan", color = Muted, fontSize = 12.sp)
        LazyColumn { items(list) { emp -> Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { chosen = emp }) { Column(Modifier.padding(13.dp)) { Text(emp["name"]?.toString() ?: "Tanpa nama", fontWeight = FontWeight.Bold, color = Navy); Text("${emp["email"] ?: "—"} · ${emp["position"] ?: "Belum ada jabatan"}", color = Muted, fontSize = 12.sp); Text("${emp["workStart"] ?: "—"} – ${emp["workEnd"] ?: "—"}", fontSize = 12.sp) } } } }
    }
    chosen?.let { EmployeeEditor(it, absences, lateRequests, repo, { chosen = null; changed() }, { chosen = null }) }
}

@Composable private fun EmployeeEditor(emp: Map<String, Any?>, absences: List<Map<String, Any?>>, lateRequests: List<Map<String, Any?>>, repo: HRRepository, saved: () -> Unit, close: () -> Unit) {
    val scope = rememberCoroutineScope(); var position by remember(emp) { mutableStateOf(emp["position"]?.toString().orEmpty()) }; var workArea by remember(emp) { mutableStateOf(emp["workArea"]?.toString().orEmpty()) }; var start by remember(emp) { mutableStateOf(emp["workStart"]?.toString() ?: "08:00") }; var end by remember(emp) { mutableStateOf(emp["workEnd"]?.toString() ?: "16:00") }; var status by remember(emp) { mutableStateOf(emp["status"]?.toString() ?: "pending") }; var err by remember { mutableStateOf("") }; var confirmDelete by remember { mutableStateOf(false) }; var confirmReset by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = close, title = { Text(emp["name"]?.toString() ?: "Karyawan") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val year = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Jakarta")).get(java.util.Calendar.YEAR)
            val yearText = year.toString()
            val leaveBalance = repo.leaveBalance(emp["_id"].toString(), absences, year)
            val history = absences.filter { it["uid"]?.toString() == emp["_id"]?.toString() && (it["startDate"] ?: it["date"])?.toString()?.startsWith("$yearText-") == true && it["status"]?.toString()?.lowercase() == "approved" }
            val leaveCount = history.count { it["category"]?.toString()?.lowercase()?.contains("cuti") == true }
            val absentCount = history.size - leaveCount
            val lateCount = lateRequests.count { it["uid"]?.toString() == emp["_id"]?.toString() && it["status"]?.toString()?.lowercase() == "approved" && it["date"]?.toString()?.startsWith("$yearText-") == true }
            Text("NIK: ${emp["nik"] ?: "—"}\nNama: ${emp["name"] ?: "—"}\nEmail Google: ${emp["email"] ?: "—"}\nTelepon: ${emp["phone"] ?: "—"}\nTempat/tanggal lahir: ${emp["birthPlace"] ?: "—"} / ${emp["birthDate"] ?: "—"}\nJenis kelamin: ${emp["gender"] ?: "—"}\nAlamat: ${emp["address"] ?: "—"}\nAgama: ${emp["religion"] ?: "—"}\nJabatan: ${emp["position"] ?: "—"}\nBagian: ${emp["workArea"] ?: emp["jobSection"] ?: "—"}\nStatus: ${emp["status"] ?: "—"}\nID perangkat: ${emp["deviceId"] ?: "—"}\nFoto KTP: ${emp["ktpPhoto"] ?: "—"}\nFoto wajah: ${emp["masterPhoto"] ?: "—"}\nRiwayat tahun $yearText: Izin terlambat: ${lateCount}x · Ambil cuti: ${leaveCount}x · Tidak masuk disetujui lainnya: ${absentCount}x\nSaldo cuti: ${leaveBalance.remaining} hari (dasar ${leaveBalance.baseRemaining}, terpakai disetujui ${leaveBalance.usedApproved}, menunggu ${leaveBalance.usedPending})", color = Muted, fontSize = 12.sp)
            OutlinedTextField(position, { position = it }, label = { Text("Jabatan") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(workArea, { workArea = it }, label = { Text("Bagian / area kerja") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(start, { start = it }, label = { Text("Jam masuk (HH:mm)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(end, { end = it }, label = { Text("Jam pulang (HH:mm)") }, modifier = Modifier.fillMaxWidth())
            Row { listOf("active", "pending", "inactive").forEach { FilterChip(status == it, { status = it }, label = { Text(it) }, modifier = Modifier.padding(end = 4.dp)) } }
            if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = { TextButton(onClick = { scope.launch { try { repo.updateEmployee(emp["_id"].toString(), position, workArea, start, end, status); saved() } catch(e: Exception) { err = e.message ?: "Gagal menyimpan" } } }) { Text("Simpan") } }, dismissButton = { Row { TextButton(onClick = { confirmReset = true }) { Text("Reset HP") }; TextButton(onClick = { confirmDelete = true }) { Text("Hapus & daftar ulang") }; TextButton(onClick = close) { Text("Tutup") } } })
    if (confirmReset) AlertDialog(onDismissRequest = { confirmReset = false }, title = { Text("Reset perangkat karyawan?") }, text = { Text("Perangkat lama dilepas. Karyawan dapat mengikat HP baru pada absensi berikutnya. Lanjutkan?") }, confirmButton = { TextButton(onClick = { scope.launch { try { repo.resetDevice(emp["_id"].toString()); confirmReset = false; saved() } catch(e: Exception) { err = e.message ?: "Gagal reset perangkat"; confirmReset = false } } }) { Text("Reset perangkat") } }, dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Batal") } })
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("Hapus data karyawan?") }, text = { Text("Profil karyawan akan dihapus agar dapat mendaftar ulang. Riwayat absensi lama tetap tersimpan. Penghapusan file foto master dari penyimpanan harus dilakukan oleh layanan backend tepercaya. Lanjutkan?") }, confirmButton = { TextButton(onClick = { scope.launch { try { repo.deleteEmployeeForReRegistration(emp["_id"].toString()); confirmDelete = false; saved() } catch(e: Exception) { err = e.message ?: "Gagal menghapus karyawan"; confirmDelete = false } } }) { Text("Ya, hapus") } }, dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Batal") } })
}

@Composable private fun AttendanceScreen(rows: List<Map<String, Any?>>, office: Map<String, Any?>, repo: HRRepository,
    from: String, to: String, setFrom: (String) -> Unit, setTo: (String) -> Unit,
    loadRange: (String, String) -> Unit) {
    var query by remember { mutableStateOf("") }
    var dateError by remember { mutableStateOf("") }
    var showFlags by remember { mutableStateOf(true) }
    val uriHandler = LocalUriHandler.current
    val visible = rows.filter { r ->
        val text = "${r["name"] ?: ""} ${r["uid"] ?: ""} ${r["date"] ?: ""}".lowercase()
        query.isBlank() || text.contains(query.lowercase())
    }
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Heading("RIWAYAT KEHADIRAN", "Riwayat absensi", "Filter tanggal mengikuti data absensi yang tersimpan di Firebase.")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(from, setFrom, label = { Text("Dari (YYYY-MM-DD)") }, modifier = Modifier.weight(1f), singleLine = true)
            OutlinedTextField(to, setTo, label = { Text("Sampai") }, modifier = Modifier.weight(1f), singleLine = true)
        }
        Button(onClick = { if (from.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) && to.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) && from <= to) { dateError = ""; loadRange(from, to) } else dateError = "Gunakan format YYYY-MM-DD dan pastikan tanggal awal tidak melebihi tanggal akhir." }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Search, null); Spacer(Modifier.width(6.dp)); Text("Tampilkan riwayat") }
        if (dateError.isNotBlank()) Text(dateError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
        OutlinedTextField(query, { query = it }, label = { Text("Cari nama / UID") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(showFlags, { showFlags = it }); Text("Tampilkan catatan verifikasi") }
        Text("${visible.size} catatan absensi", color = Muted, fontSize = 12.sp)
        LazyColumn { items(visible) { r ->
            val checkIn = r["checkIn"] as? Map<*, *>; val checkOut = r["checkOut"] as? Map<*, *>
            val flags = repo.attendanceFlags(checkIn, checkOut, office)
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Column(Modifier.padding(12.dp)) {
                Text(r["name"]?.toString() ?: r["uid"]?.toString().orEmpty(), fontWeight = FontWeight.Bold, color = Navy)
                Text("${r["date"] ?: "—"} · Masuk ${repo.formatTime(checkIn?.get("ts"))} · Pulang ${repo.formatTime(checkOut?.get("ts"))}", color = Muted, fontSize = 12.sp)
                val late = repo.lateMinutes(checkIn?.get("ts"), r["workStart"]?.toString() ?: "08:00")
                if (late > 0) Text("Terlambat $late menit", color = Color(0xFFB26A00), fontSize = 12.sp)
                if (showFlags && flags.isNotEmpty()) Text("Catatan: ${flags.distinct().joinToString(", ")}", color = Color(0xFFB22222), fontSize = 12.sp)
                val inDistance = (checkIn?.get("distanceM") as? Number)?.toDouble()
                val face = (checkIn?.get("faceScore") as? Number)?.toDouble()
                if (inDistance != null || face != null) Text("Jarak masuk: ${inDistance?.let { "%.1f".format(it) + " m" } ?: "—"} · Skor wajah: ${face?.let { "%.2f".format(it) } ?: "—"}", color = Muted, fontSize = 11.sp)
                val latIn = (checkIn?.get("lat") as? Number)?.toDouble(); val lngIn = (checkIn?.get("lng") as? Number)?.toDouble()
                val latOut = (checkOut?.get("lat") as? Number)?.toDouble(); val lngOut = (checkOut?.get("lng") as? Number)?.toDouble()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (latIn != null && lngIn != null) TextButton(onClick = { uriHandler.openUri("https://www.google.com/maps?q=$latIn,$lngIn") }) { Text("Peta masuk") }
                    if (latOut != null && lngOut != null) TextButton(onClick = { uriHandler.openUri("https://www.google.com/maps?q=$latOut,$lngOut") }) { Text("Peta pulang") }
                }
            } }
        } } }
}

@Composable private fun AttemptsScreen(rows: List<Map<String, Any?>>, office: Map<String, Any?>, repo: HRRepository) {
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Heading("KEAMANAN ABSENSI", "Percobaan verifikasi", "Log percobaan absensi gagal untuk pemeriksaan HRD.")
        LazyColumn { items(rows) { r ->
            val flags = repo.entryFlags(r, office)
            SimpleRow(r["name"]?.toString() ?: r["uid"]?.toString() ?: "Tidak dikenal",
                "${r["date"] ?: repo.formatDate(r["ts"])} · ${repo.formatTime(r["ts"])} · ${r["reason"] ?: r["status"] ?: "Percobaan verifikasi"}\n${flags.joinToString(", ")}")
        } }
    }
}

@Composable private fun RequestsScreen(title: String, rows: List<Map<String, Any?>>, collection: String, repo: HRRepository, changed: () -> Unit) {
    val scope = rememberCoroutineScope(); var selected by remember { mutableStateOf<Map<String, Any?>?>(null) }; var error by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Heading("PERMOHONAN KARYAWAN", title, "Periksa rentang tanggal, alasan, lampiran, dan status sebelum memberi keputusan.")
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        LazyColumn { items(rows) { row -> Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { selected = row }) { Column(Modifier.padding(13.dp)) {
            Text(row["name"]?.toString() ?: row["uid"]?.toString().orEmpty(), fontWeight = FontWeight.Bold, color = Navy)
            val dateText = if (row["startDate"] != null || row["endDate"] != null) "${row["startDate"] ?: row["date"] ?: "—"} – ${row["endDate"] ?: row["date"] ?: "—"}" else row["date"]?.toString() ?: "—"
            Text("$dateText · ${row["status"] ?: "pending"}", color = Muted, fontSize = 12.sp)
            Text("${row["category"] ?: ""} ${row["reason"] ?: "Tanpa alasan"}")
        } } } }
    }
    selected?.let { row ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(title) }, text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("${row["name"] ?: row["uid"]}\nTanggal: ${row["startDate"] ?: row["date"] ?: "—"}${if (row["endDate"] != null) " – ${row["endDate"]}" else ""}\nKategori: ${row["category"] ?: "—"}\nAlasan: ${row["reason"] ?: "—"}\nStatus: ${row["status"] ?: "pending"}")
            if (collection == "late_permissions") Text("Waktu diminta: ${row["requestedTime"] ?: "—"}\nWaktu disetujui: ${row["allowedTime"] ?: "Belum ditetapkan"}")
            if (row["certificate"] != null) Text("Lampiran: ${row["certificate"]}", color = Teal, fontSize = 12.sp)
        } }, confirmButton = { TextButton(enabled = row["status"]?.toString() == "pending", onClick = { scope.launch { try { repo.updateStatus(collection, row["_id"].toString(), "approved"); selected = null; changed() } catch(e: Exception) { error = e.message ?: "Gagal menyetujui" } } }) { Text("Setujui") } }, dismissButton = { Row {
            TextButton(enabled = row["status"]?.toString() == "pending", onClick = { scope.launch { try { repo.updateStatus(collection, row["_id"].toString(), "rejected"); selected = null; changed() } catch(e: Exception) { error = e.message ?: "Gagal menolak" } } }) { Text("Tolak") }
            TextButton(onClick = { selected = null }) { Text("Tutup") }
        } })
    }
}

@Composable private fun OvertimeScreen(rows: List<Map<String, Any?>>, repo: HRRepository) {
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Heading("AKTIVITAS KARYAWAN", "Lembur", "Catatan mulai dan selesai lembur. Sesuai desktop, aktivitas lembur tidak memerlukan persetujuan HR.")
        LazyColumn { items(rows) { r ->
            val start = r["startAt"] as? com.google.firebase.Timestamp
            val end = r["endAt"] as? com.google.firebase.Timestamp
            val minutes = (r["durationMinutes"] as? Number)?.toInt() ?: if (start != null && end != null) maxOf(0, ((end.toDate().time - start.toDate().time) / 60000).toInt()) else 0
            val duration = if (end == null) "Berlangsung" else "${minutes / 60}j ${minutes % 60}m"
            SimpleRow(r["name"]?.toString() ?: r["uid"]?.toString() ?: "Karyawan", "${r["date"] ?: "—"} · ${repo.formatTime(r["startAt"])} – ${repo.formatTime(r["endAt"])} · $duration · ${r["status"] ?: "active"}\n${r["reason"] ?: ""}")
        } }
    }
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
