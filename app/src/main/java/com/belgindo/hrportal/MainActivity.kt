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
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.belgindo.hrportal.data.HRRepository
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private val Navy = Color(0xFF102A43)
private val Teal = Color(0xFF168C83)
private val Ink = Color(0xFF243B53)
private val Muted = Color(0xFF627D98)
private val Paper = Color(0xFFF7F5F0)
private val Line = Color(0xFFE3E8EE)

private data class DetailListItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String = ""
)

class MainActivity : ComponentActivity() {
    private val repo by lazy { HRRepository() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Teal,
                    secondary = Navy,
                    background = Paper
                )
            ) {
                PortalRoot(repo) { signInGoogle() }
            }
        }
    }

    private suspend fun signInGoogle() {
        val option = GetGoogleIdOption.Builder()
            .setServerClientId(getString(R.string.google_web_client_id))
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val result = CredentialManager.create(this).getCredential(this, request)
        val raw = result.credential
        require(raw is CustomCredential && raw.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            "Jenis kredensial Google tidak didukung."
        }
        val credential = GoogleIdTokenCredential.createFrom(raw.data)
        repo.auth.signInWithCredential(GoogleAuthProvider.getCredential(credential.idToken, null)).await()
    }
}

private fun jobSectionOf(emp: Map<String, Any?>?): String {
    if (emp == null) return ""
    for (k in listOf("workArea", "jobSection", "subPosition", "section", "department")) {
        val v = emp[k]?.toString()?.trim().orEmpty()
        if (v.isNotEmpty()) return v
    }
    return ""
}

private fun employeeHistorySummary(
    uid: String,
    absences: List>,
    latePermissions: List>,
    repo: HRRepository
): String {
    val year = repo.currentWibYear()
    val lateCount = latePermissions.count { row ->
        row["uid"]?.toString() == uid &&
            row["status"]?.toString()?.lowercase() == "approved" &&
            (repo.yearOf(row["date"]) ?: year) == year
    }
    var leaveCount = 0
    var unapprovedAbsentCount = 0
    absences.forEach { row ->
        if (row["uid"]?.toString() == uid && row["status"]?.toString()?.lowercase() == "approved") {
            val dRaw = row["startDate"] ?: row["date"]
            val dYear = repo.yearOf(dRaw)
            if (dYear == null || dYear == year) {
                val cat = row["category"]?.toString()?.trim()?.lowercase().orEmpty()
                if (cat.contains("cuti")) {
                    leaveCount++
                } else {
                    unapprovedAbsentCount++
                }
            }
        }
    }
    return "Riwayat $year: Izin terlambat ${lateCount}x · Ambil cuti ${leaveCount}x · Tidak masuk (tanpa izin) ${unapprovedAbsentCount}x"
}

@Composable
private fun PortalRoot(repo: HRRepository, signIn: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf(repo.auth.currentUser) }
    var authorized by remember { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    DisposableEffect(repo.auth) {
        val listener = FirebaseAuth.AuthStateListener {
            user = it.currentUser
            authorized = null
        }
        repo.auth.addAuthStateListener(listener)
        onDispose { repo.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(user?.uid) {
        if (user != null) {
            authorized = try {
                repo.isHrAdmin(user!!.uid)
            } catch (e: Exception) {
                error = e.message ?: "Gagal memeriksa akses"
                false
            }
        }
    }

    when {
        user == null -> LoginScreen(busy, error) {
            busy = true
            error = ""
            scope.launch {
                try {
                    signIn()
                } catch (e: Exception) {
                    error = e.message ?: "Login gagal"
                } finally {
                    busy = false
                }
            }
        }
        authorized == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        authorized == false -> AccessDenied(user?.email.orEmpty()) {
            repo.auth.signOut()
            authorized = null
        }
        else -> HRHome(repo) {
            repo.auth.signOut()
            authorized = null
        }
    }
}

@Composable
private fun LoginScreen(busy: Boolean, error: String, onLogin: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Paper).padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(76.dp).background(Teal, RoundedCornerShape(22.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("BR", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(20.dp))
        Text("Belgindo Attend", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = Navy)
        Text("Portal administrasi SDM PT Belgindo Raya", color = Muted)
        Spacer(Modifier.height(28.dp))
        Button(onClick = onLogin, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            } else {
                Icon(Icons.Default.Login, null)
            }
            Spacer(Modifier.width(8.dp))
            Text("Masuk dengan Google")
        }
        if (error.isNotBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 14.dp))
        }
        Text(
            "Akses hanya untuk akun yang terdaftar sebagai HR/Admin.",
            color = Muted,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 18.dp)
        )
    }
}

@Composable
private fun AccessDenied(email: String, logout: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.Lock, null, tint = Color(0xFFB22222), modifier = Modifier.size(48.dp))
        Text("Akses tidak diizinkan", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Navy)
        Text("$email belum memiliki hak HR/Admin.", color = Muted)
        Button(onClick = logout, modifier = Modifier.padding(top = 18.dp)) { Text("Keluar") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HRHome(repo: HRRepository, logout: () -> Unit) {
    // Urutan menu: Ringkasan, Absensi, Tidak Masuk, Izin Telat, Lembur, Pengaturan, lalu Karyawan di paling belakang
    val menuItems = listOf("Ringkasan", "Absensi", "Tidak Masuk", "Izin Telat", "Lembur", "Pengaturan", "Karyawan")
    var selected by remember { mutableStateOf("Ringkasan") }
    var refresh by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var employees by remember { mutableStateOf<List>>(emptyList()) }
    var attendance by remember { mutableStateOf<List>>(emptyList()) }
    var absences by remember { mutableStateOf<List>>(emptyList()) }
    var late by remember { mutableStateOf<List>>(emptyList()) }
    var overtime by remember { mutableStateOf<List>>(emptyList()) }
    var office by remember { mutableStateOf>(emptyMap()) }
    var lastPurge by remember { mutableStateOf("—") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(refresh) {
        loading = true
        message = ""
        try {
            employees = repo.employees()
            attendance = repo.attendanceToday()
            absences = repo.requests("absences")
            late = repo.requests("late_permissions")
            overtime = repo.requests("overtimes", 500)
            office = repo.office()
            lastPurge = repo.lastPurge()
        } catch (e: Exception) {
            message = e.message ?: "Gagal memuat data"
        } finally {
            loading = false
        }
    }

    val navItems = listOf("Ringkasan", "Absensi", "Tidak Masuk", "Karyawan", "Lainnya")

    Scaffold(
        containerColor = Paper,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Belgindo Attend", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("Portal HR · $selected", color = Color(0xFFBDD6E5), fontSize = 11.sp)
                    }
                },
                actions = {
                    IconButton(onClick = { refresh++ }) {
                        Icon(Icons.Default.Refresh, null, tint = Color.White)
                    }
                    IconButton(onClick = logout) {
                        Icon(Icons.Default.Logout, null, tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Navy)
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                navItems.forEach { item ->
                    val isSelected = if (item == "Lainnya") {
                        selected in listOf("Izin Telat", "Lembur", "Pengaturan")
                    } else {
                        selected == item
                    }
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = { selected = if (item == "Lainnya") "Izin Telat" else item },
                        icon = {
                            Icon(
                                when (item) {
                                    "Ringkasan" -> Icons.Default.Dashboard
                                    "Absensi" -> Icons.Default.EventAvailable
                                    "Tidak Masuk" -> Icons.Default.EventBusy
                                    "Karyawan" -> Icons.Default.Groups
                                    else -> Icons.Default.MoreHoriz
                                },
                                null
                            )
                        },
                        label = { Text(item, fontSize = 10.sp) }
                    )
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (selected in listOf("Izin Telat", "Lembur", "Pengaturan")) {
                val subTabs = listOf("Izin Telat", "Lembur", "Pengaturan")
                ScrollableTabRow(
                    selectedTabIndex = subTabs.indexOf(selected).coerceAtLeast(0),
                    edgePadding = 12.dp
                ) {
                    subTabs.forEach { tab ->
                        TextButton(onClick = { selected = tab }) {
                            Text(tab, fontWeight = if (selected == tab) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (message.isNotBlank()) {
                Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
            }
            when (selected) {
                "Ringkasan" -> OverviewScreen(
                    employees = employees,
                    rows = attendance,
                    absences = absences,
                    repo = repo,
                    onDataChanged = { refresh++ }
                )
                "Absensi" -> AttendanceScreen(attendance, employees, repo)
                "Tidak Masuk" -> RequestsScreen("Pengajuan tidak masuk", absences, "absences", repo) { refresh++ }
                "Izin Telat" -> RequestsScreen("Izin terlambat", late, "late_permissions", repo) { refresh++ }
                "Lembur" -> OvertimeScreen(overtime, repo)
                "Pengaturan" -> SettingsScreen(office, lastPurge, repo) { refresh++ }
                "Karyawan" -> EmployeesScreen(employees, absences, late, repo) { refresh++ }
            }
        }
    }
}

@Composable
private fun OverviewScreen(
    employees: List>,
    rows: List>,
    absences: List>,
    repo: HRRepository,
    onDataChanged: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val todayIso = repo.todayIsoWib()
    val empById = employees.associateBy { it["_id"]?.toString().orEmpty() }
    val activeEmps = employees.filter { it["status"]?.toString() == "active" }
    val recByUid = rows.associateBy { it["uid"]?.toString().orEmpty() }

    val approvedAbsenceToday = remember(absences, todayIso) {
        val map = mutableMapOf<String, String>()
        absences.forEach { row ->
            if (row["status"]?.toString()?.lowercase() == "approved") {
                val uid = row["uid"]?.toString().orEmpty()
                if (uid.isNotEmpty() && repo.isDateInRange(todayIso, row["startDate"] ?: row["date"], row["endDate"] ?: row["date"])) {
                    val cat = row["category"]?.toString()?.trim().orEmpty().ifEmpty { "Tidak Masuk" }
                    val reason = row["reason"]?.toString()?.trim().orEmpty()
                    map[uid] = if (reason.isNotEmpty()) "$cat: $reason" else cat
                }
            }
        }
        map
    }

    val pendingList = remember(employees) {
        employees.filter { it["status"]?.toString() == "pending" }.map { emp ->
            val uid = emp["_id"]?.toString().orEmpty()
            val name = emp["name"]?.toString() ?: uid
            val pos = emp["position"]?.toString()?.takeIf { it.isNotBlank() } ?: "(belum diisi)"
            val sec = jobSectionOf(emp).ifEmpty { "—" }
            DetailListItem(
                id = uid,
                title = name,
                subtitle = "Jabatan: $pos · Posisi: $sec · HP: ${emp["phone"] ?: "—"}",
                badge = "Pending"
            )
        }
    }

    val presentList = mutableListOf<DetailListItem>()
    val absentList = mutableListOf<DetailListItem>()
    val lateList = mutableListOf<DetailListItem>()

    activeEmps.forEach { emp ->
        val uid = emp["_id"]?.toString().orEmpty()
        val name = emp["name"]?.toString() ?: uid
        val pos = emp["position"]?.toString().orEmpty()
        val sec = jobSectionOf(emp).ifEmpty { "—" }
        val rec = recByUid[uid]
        val ci = rec?.get("checkIn") as? Map<*, *>
        val co = rec?.get("checkOut") as? Map<*, *>

        if (rec == null || ci == null) {
            val ket = approvedAbsenceToday[uid] ?: "Belum absen masuk"
            absentList.add(
                DetailListItem(
                    id = uid,
                    title = name,
                    subtitle = "${pos.ifEmpty { "—" }} · Posisi: $sec · $ket",
                    badge = "Tidak masuk"
                )
            )
        } else {
            val masuk = repo.formatTime(ci["ts"])
            val pulang = repo.formatTime(co?.get("ts"))
            presentList.add(
                DetailListItem(
                    id = uid,
                    title = name,
                    subtitle = "${pos.ifEmpty { "—" }} · Posisi: $sec · Masuk: $masuk · Pulang: $pulang",
                    badge = "Hadir"
                )
            )
            val lateMin = repo.lateMinutes(ci["ts"], emp["workStart"])
            if (lateMin > 0) {
                lateList.add(
                    DetailListItem(
                        id = uid,
                        title = name,
                        subtitle = "${pos.ifEmpty { "—" }} · Masuk: $masuk · Terlambat $lateMin mnt",
                        badge = "+${lateMin}m"
                    )
                )
            }
        }
    }

    var activeDialogTitle by remember { mutableStateOf<String?>(null) }
    var activeDialogItems by remember { mutableStateOf<List<DetailListItem>>(emptyList()) }
    var allowActivatePending by remember { mutableStateOf(false) }
    var dialogError by remember { mutableStateOf("") }

    fun openCardModal(title: String, items: List<DetailListItem>, canActivate: Boolean = false) {
        dialogError = ""
        activeDialogTitle = title
        activeDialogItems = items
        allowActivatePending = canActivate
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Heading(
            "DASHBOARD HR",
            "Ringkasan kehadiran hari ini",
            "Klik setiap indikator untuk melihat daftar karyawan. Format tanggal dd-mm-yyyy & jam hh:mm."
        )

        // Urutan: Menunggu persetujuan -> Hadir hari ini -> Tidak masuk hari ini -> Terlambat hari ini
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard(
                label = "Menunggu persetujuan",
                value = pendingList.size.toString(),
                clickable = true,
                onClick = { openCardModal("Menunggu Persetujuan", pendingList, canActivate = true) },
                modifier = Modifier.weight(1f)
            )
            StatCard(
                label = "Hadir hari ini",
                value = presentList.size.toString(),
                clickable = true,
                onClick = { openCardModal("Hadir Hari Ini", presentList) },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard(
                label = "Tidak masuk hari ini",
                value = absentList.size.toString(),
                clickable = true,
                onClick = { openCardModal("Tidak Masuk Hari Ini", absentList) },
                modifier = Modifier.weight(1f)
            )
            StatCard(
                label = "Terlambat hari ini",
                value = lateList.size.toString(),
                clickable = true,
                onClick = { openCardModal("Terlambat Hari Ini", lateList) },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(18.dp))
        Text("Aktivitas absensi hari ini", fontWeight = FontWeight.Bold, color = Navy)
        rows.forEach { row ->
            val uid = row["uid"]?.toString().orEmpty()
            val emp = empById[uid]
            val masuk = repo.formatTime((row["checkIn"] as? Map<*, *>)?.get("ts"))
            val pulang = repo.formatTime((row["checkOut"] as? Map<*, *>)?.get("ts"))
            val tgl = repo.formatDateId(row["date"])
            val pos = emp?.get("position")?.toString()?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
            SimpleRow(
                title = (row["name"]?.toString() ?: uid) + pos,
                subtitle = "Tanggal $tgl · Masuk: $masuk · Pulang: $pulang"
            )
        }
    }

    activeDialogTitle?.let { title ->
        AlertDialog(
            onDismissRequest = { activeDialogTitle = null },
            title = { Text(title, color = Navy, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (dialogError.isNotBlank()) {
                        Text(dialogError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                    if (activeDialogItems.isEmpty()) {
                        Text("Tidak ada data pada daftar ini.", color = Muted)
                    } else {
                        Column(
                            Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            activeDialogItems.forEach { item ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = Paper)
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(item.title, fontWeight = FontWeight.SemiBold, color = Navy)
                                            Text(item.subtitle, color = Muted, fontSize = 12.sp)
                                        }
                                        if (allowActivatePending) {
                                            TextButton(onClick = {
                                                scope.launch {
                                                    val targetEmp = empById[item.id]
                                                    val pos = targetEmp?.get("position")?.toString()?.trim().orEmpty()
                                                    if (pos.isBlank()) {
                                                        dialogError = "Isi jabatan ${item.title} di tab Karyawan terlebih dahulu."
                                                        return@launch
                                                    }
                                                    try {
                                                        repo.updateEmployee(
                                                            id = item.id,
                                                            position = pos,
                                                            workArea = jobSectionOf(targetEmp),
                                                            start = targetEmp?.get("workStart")?.toString() ?: "08:00",
                                                            end = targetEmp?.get("workEnd")?.toString() ?: "16:00",
                                                            status = "active"
                                                        )
                                                        activeDialogItems = activeDialogItems.filterNot { it.id == item.id }
                                                        onDataChanged()
                                                    } catch (e: Exception) {
                                                        dialogError = e.message ?: "Gagal mengaktifkan"
                                                    }
                                                }
                                            }) {
                                                Text("Aktifkan")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { activeDialogTitle = null }) { Text("Tutup") }
            }
        )
    }
}

@Composable
private fun EmployeesScreen(
    rows: List>,
    absences: List>,
    latePermissions: List>,
    repo: HRRepository,
    changed: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("active") }
    var chosen by remember { mutableStateOf?>(null) }

    val list = rows.filter { emp ->
        val matchesStatus = when (filter) {
            "active" -> emp["status"]?.toString() != "pending"
            "inactive" -> emp["status"]?.toString() == "inactive"
            else -> true
        }
        val q = query.trim().lowercase()
        val matchesQuery = q.isEmpty() ||
            emp["name"]?.toString()?.lowercase()?.contains(q) == true ||
            emp["email"]?.toString()?.lowercase()?.contains(q) == true ||
            emp["position"]?.toString()?.lowercase()?.contains(q) == true ||
            jobSectionOf(emp).lowercase().contains(q)
        matchesStatus && matchesQuery
    }

    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Heading("DATA KARYAWAN", "Karyawan", "Pilih karyawan untuk melihat riwayat serta mengatur jabatan, posisi, jam kerja, dan status.")
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Cari nama / email / jabatan / posisi") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
            FilterChip(filter == "active", { filter = "active" }, label = { Text("Karyawan") })
            FilterChip(filter == "inactive", { filter = "inactive" }, label = { Text("Nonaktif") })
            FilterChip(filter == "all", { filter = "all" }, label = { Text("Semua") })
        }
        LazyColumn {
            items(list) { emp ->
                val uid = emp["_id"]?.toString().orEmpty()
                val sec = jobSectionOf(emp)
                val hist = employeeHistorySummary(uid, absences, latePermissions, repo)
                Card(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { chosen = emp },
                    colors = CardDefaults.cardColors(containerColor = Color.White)
                ) {
                    Column(Modifier.padding(13.dp)) {
                        Text(emp["name"]?.toString() ?: "Tanpa nama", fontWeight = FontWeight.Bold, color = Navy)
                        Text(
                            "${emp["email"] ?: "—"} · ${emp["position"]?.toString()?.ifBlank { "Belum ada jabatan" } ?: "Belum ada jabatan"}",
                            color = Muted,
                            fontSize = 12.sp
                        )
                        if (sec.isNotEmpty()) {
                            Text("Posisi pekerjaan: $sec", color = Ink, fontSize = 12.sp)
                        }
                        Text(
                            "Jam kerja: ${emp["workStart"] ?: "—"} – ${emp["workEnd"] ?: "—"} · Lahir: ${repo.formatDateId(emp["birthDate"])}",
                            fontSize = 12.sp
                        )
                        Text(hist, color = Teal, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }

    chosen?.let { emp ->
        val uid = emp["_id"]?.toString().orEmpty()
        EmployeeEditor(
            emp = emp,
            historyText = employeeHistorySummary(uid, absences, latePermissions, repo),
            repo = repo,
            saved = { chosen = null; changed() },
            close = { chosen = null }
        )
    }
}

@Composable
private fun EmployeeEditor(
    emp: Map<String, Any?>,
    historyText: String,
    repo: HRRepository,
    saved: () -> Unit,
    close: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var position by remember(emp) { mutableStateOf(emp["position"]?.toString().orEmpty()) }
    var workArea by remember(emp) { mutableStateOf(jobSectionOf(emp)) }
    var start by remember(emp) { mutableStateOf(emp["workStart"]?.toString() ?: "08:00") }
    var end by remember(emp) { mutableStateOf(emp["workEnd"]?.toString() ?: "16:00") }
    var status by remember(emp) { mutableStateOf(emp["status"]?.toString() ?: "pending") }
    var err by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = close,
        title = { Text(emp["name"]?.toString() ?: "Karyawan") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "NIK: ${emp["nik"] ?: "—"}\nEmail: ${emp["email"] ?: "—"}\nTelepon: ${emp["phone"] ?: "—"}\nTanggal lahir: ${repo.formatDateId(emp["birthDate"])}",
                    color = Muted,
                    fontSize = 12.sp
                )
                Card(colors = CardDefaults.cardColors(containerColor = Paper)) {
                    Text(historyText, color = Navy, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
                }
                OutlinedTextField(
                    position,
                    { position = it },
                    label = { Text("Jabatan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    workArea,
                    { workArea = it },
                    label = { Text("Posisi pekerjaan / bagian") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    start,
                    { start = it },
                    label = { Text("Jam masuk (HH:mm)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    end,
                    { end = it },
                    label = { Text("Jam pulang (HH:mm)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row {
                    listOf("active", "pending", "inactive").forEach { st ->
                        FilterChip(
                            status == st,
                            { status = st },
                            label = { Text(st) },
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                }
                if (err.isNotBlank()) {
                    Text(err, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    try {
                        repo.updateEmployee(emp["_id"].toString(), position, workArea, start, end, status)
                        saved()
                    } catch (e: Exception) {
                        err = e.message ?: "Gagal menyimpan"
                    }
                }
            }) { Text("Simpan") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    scope.launch {
                        try {
                            repo.resetDevice(emp["_id"].toString())
                            saved()
                        } catch (e: Exception) {
                            err = e.message ?: "Gagal reset"
                        }
                    }
                }) { Text("Reset HP") }
                TextButton(onClick = { confirmDelete = true }) { Text("Hapus & daftar ulang") }
                TextButton(onClick = close) { Text("Tutup") }
            }
        }
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Hapus data karyawan?") },
            text = { Text("Data profil dan foto master harus didaftarkan ulang. Riwayat absensi lama tetap tersimpan. Lanjutkan?") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        try {
                            repo.deleteEmployee(emp["_id"].toString())
                            confirmDelete = false
                            saved()
                        } catch (e: Exception) {
                            err = e.message ?: "Gagal menghapus karyawan"
                            confirmDelete = false
                        }
                    }
                }) { Text("Ya, hapus") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun AttendanceScreen(
    rows: List>,
    employees: List>,
    repo: HRRepository
) {
    val empById = employees.associateBy { it["_id"]?.toString().orEmpty() }
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Heading("RIWAYAT KEHADIRAN", "Absensi hari ini", "Daftar catatan check-in dan check-out (dd-mm-yyyy · hh:mm).")
        LazyColumn {
            items(rows) { r ->
                val uid = r["uid"]?.toString().orEmpty()
                val emp = empById[uid]
                val ci = r["checkIn"] as? Map<*, *>
                val co = r["checkOut"] as? Map<*, *>
                val lateMin = if (ci != null) repo.lateMinutes(ci["ts"], emp?.get("workStart")) else 0
                val lateTag = if (lateMin > 0) " · Telat $lateMin mnt" else ""
                SimpleRow(
                    title = r["name"]?.toString() ?: uid,
                    subtitle = "Tanggal ${repo.formatDateId(r["date"])} · Masuk ${repo.formatTime(ci?.get("ts"))} · Pulang ${repo.formatTime(co?.get("ts"))}$lateTag"
                )
            }
        }
    }
}

@Composable
private fun RequestsScreen(
    title: String,
    rows: List>,
    collection: String,
    repo: HRRepository,
    changed: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf?>(null) }
    var error by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Heading("PERMOHONAN", title, "Pilih pengajuan untuk melihat alasan dan memproses persetujuan.")
        if (error.isNotBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error)
        }
        LazyColumn {
            items(rows) { row ->
                val dStart = repo.formatDateId(row["startDate"] ?: row["date"])
                val dEnd = repo.formatDateId(row["endDate"] ?: row["date"])
                val dateLabel = if (dStart == dEnd) dStart else "$dStart – $dEnd"
                Card(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { selected = row },
                    colors = CardDefaults.cardColors(containerColor = Color.White)
                ) {
                    Column(Modifier.padding(13.dp)) {
                        Text(row["name"]?.toString() ?: row["uid"]?.toString().orEmpty(), fontWeight = FontWeight.Bold, color = Navy)
                        Text("$dateLabel · ${row["status"] ?: "pending"}", color = Muted, fontSize = 12.sp)
                        Text(row["reason"]?.toString() ?: "Tanpa alasan")
                    }
                }
            }
        }
    }

    selected?.let { row ->
        val dStart = repo.formatDateId(row["startDate"] ?: row["date"])
        val dEnd = repo.formatDateId(row["endDate"] ?: row["date"])
        val dateLabel = if (dStart == dEnd) dStart else "$dStart – $dEnd"
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(title) },
            text = {
                Column {
                    Text("${row["name"] ?: row["uid"]}\nTanggal: $dateLabel\nAlasan: ${row["reason"] ?: "—"}\nStatus: ${row["status"] ?: "pending"}")
                    if (collection == "late_permissions") {
                        Text("Waktu diminta: ${row["requestedTime"] ?: "—"}")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = row["status"] == "pending",
                    onClick = {
                        scope.launch {
                            try {
                                val extra = if (collection == "late_permissions") {
                                    mapOf("allowedTime" to (row["requestedTime"] ?: "08:31"))
                                } else {
                                    emptyMap()
                                }
                                repo.updateStatus(collection, row["_id"].toString(), "approved", extra)
                                selected = null
                                changed()
                            } catch (e: Exception) {
                                error = e.message ?: "Gagal"
                            }
                        }
                    }
                ) { Text("Setujui") }
            },
            dismissButton = {
                Row {
                    TextButton(
                        enabled = row["status"] == "pending",
                        onClick = {
                            scope.launch {
                                try {
                                    repo.updateStatus(collection, row["_id"].toString(), "rejected")
                                    selected = null
                                    changed()
                                } catch (e: Exception) {
                                    error = e.message ?: "Gagal"
                                }
                            }
                        }
                    ) { Text("Tolak") }
                    TextButton(onClick = { selected = null }) { Text("Tutup") }
                }
            }
        )
    }
}

@Composable
private fun OvertimeScreen(rows: List>, repo: HRRepository) {
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Heading("AKTIVITAS KARYAWAN", "Lembur", "Catatan mulai dan selesai lembur. Tidak memerlukan persetujuan HR.")
        LazyColumn {
            items(rows) { r ->
                val startTs = r["startAt"] as? Timestamp
                val endTs = r["endAt"] as? Timestamp
                val durationStr = if (startTs != null && endTs != null) {
                    val mins = ((endTs.seconds - startTs.seconds) / 60).coerceAtLeast(0)
                    " · ${mins / 60}j ${mins % 60}m"
                } else {
                    ""
                }
                SimpleRow(
                    title = r["name"]?.toString() ?: r["uid"].toString(),
                    subtitle = "${repo.formatDateId(r["date"])} · ${repo.formatTime(r["startAt"])} – ${repo.formatTime(r["endAt"])}$durationStr · ${r["status"] ?: "active"}\n${r["reason"] ?: ""}"
                )
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    data: Map<String, Any?>,
    lastPurge: String,
    repo: HRRepository,
    changed: () -> Unit
) {
    val keys = listOf("lat", "lng", "radiusM", "maxAccuracyM", "faceThreshold", "spoofThreshold", "hrContact")
    val labels = listOf(
        "Latitude kantor",
        "Longitude kantor",
        "Radius absen (meter)",
        "Akurasi GPS maksimal (meter)",
        "Ambang kecocokan wajah",
        "Ambang spoof",
        "Kontak HR"
    )
    val values = remember(data) { keys.associateWith { mutableStateOf(data[it]?.toString().orEmpty()) } }
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Heading("KONFIGURASI", "Pengaturan kehadiran", "Perubahan disimpan ke config/office dan digunakan aplikasi karyawan.")
        keys.forEachIndexed { i, key ->
            OutlinedTextField(
                values[key]!!.value,
                { values[key]!!.value = it },
                label = { Text(labels[i]) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                singleLine = true
            )
        }
        Button(onClick = {
            scope.launch {
                try {
                    val map = keys.associate { key ->
                        key to if (key == "hrContact") values[key]!!.value else values[key]!!.value.toDouble()
                    }
                    repo.saveOffice(map)
                    status = "Pengaturan tersimpan"
                    changed()
                } catch (e: Exception) {
                    status = e.message ?: "Nilai tidak valid"
                }
            }
        }) { Text("Simpan pengaturan") }
        Spacer(Modifier.height(16.dp))
        Text("Retensi foto", fontWeight = FontWeight.Bold, color = Navy)
        Text("Pembersihan foto dilakukan melalui layanan tepercaya. Riwayat absensi Firestore tidak dihapus.", color = Muted)
        Text("Pembersihan terakhir: $lastPurge", color = Teal)
        if (status.isNotBlank()) {
            Text(status, color = Teal)
        }
    }
}

@Composable
private fun Heading(eyebrow: String, title: String, description: String) {
    Column(Modifier.padding(bottom = 14.dp)) {
        Text(eyebrow, color = Teal, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text(title, color = Navy, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(description, color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    clickable: Boolean = false,
    onClick: () -> Unit = {}
) {
    Card(
        modifier = if (clickable) modifier.clickable(onClick = onClick) else modifier,
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(label, color = if (clickable) Teal else Muted, fontSize = 11.sp, fontWeight = if (clickable) FontWeight.Bold else FontWeight.Normal)
            Text(value, color = Navy, fontSize = 27.sp, fontWeight = FontWeight.Bold)
            if (clickable) {
                Text("Lihat daftar →", color = Teal, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SimpleRow(title: String, subtitle: String) {
    Card(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(13.dp)) {
            Text(title, color = Navy, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Muted, fontSize = 12.sp)
        }
    }
}