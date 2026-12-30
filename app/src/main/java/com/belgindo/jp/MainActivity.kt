package com.belgindo.jp

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.drawerlayout.widget.DrawerLayout
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var db: Db
    private lateinit var laci: DrawerLayout
    private lateinit var isi: LinearLayout
    private lateinit var judul: TextView
    private val tgl = Calendar.getInstance()
    private var halaman = 0
    private val id = Locale("id", "ID")
    private val biru = Color.parseColor("#1E3A5F")

    private fun key() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(tgl.time)
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun pesan(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun teks(s: String, ukuran: Float = 15f) = TextView(this).apply {
        text = s; textSize = ukuran; setPadding(dp(12), dp(10), dp(12), dp(10))
    }
    private fun tombol(s: String, aksi: () -> Unit) = Button(this).apply {
        text = s; isAllCaps = false; setOnClickListener { aksi() }
    }
    private fun input(petunjuk: String, nilai: String = "", angka: Boolean = false) = EditText(this).apply {
        hint = petunjuk; setText(nilai); setSingleLine()
        if (angka) inputType = InputType.TYPE_CLASS_NUMBER
    }
    private fun baris(vararg v: View) = LinearLayout(this).apply { v.forEach { addView(it) } }
    private fun kolom(vararg v: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), 0); v.forEach { addView(it) }
    }
    private fun lebar(v: View) = v.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }

    private fun tanya(s: String, ya: () -> Unit) {
        AlertDialog.Builder(this).setMessage(s).setPositiveButton("Ya") { _, _ -> ya() }
            .setNegativeButton("Batal", null).show()
    }

    /** Dialog form; tetap terbuka bila simpan() mengembalikan false. */
    private fun form(t: String, v: View, simpan: () -> Boolean) {
        val d = AlertDialog.Builder(this).setTitle(t).setView(ScrollView(this).apply { addView(v) })
            .setPositiveButton("Simpan", null).setNegativeButton("Batal", null).show()
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { if (simpan()) { d.dismiss(); tampil() } }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        db = Db(this)
        judul = teks("", 19f).apply { setTextColor(Color.WHITE) }
        val bar = baris(tombol("☰") { laci.openDrawer(Gravity.START) }, judul).apply {
            setBackgroundColor(biru); gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        isi = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val utama = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; addView(bar); addView(isi, -1, -1)
        }
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.WHITE)
            addView(teks("BELGINDO", 22f).apply { setTextColor(biru) })
            listOf("Jadwal Produksi", "Data Master", "Pengaturan", "Tentang").forEachIndexed { i, s ->
                addView(tombol(s) { halaman = i; laci.closeDrawers(); tampil() }, -1, -2)
            }
        }
        laci = DrawerLayout(this).apply {
            addView(utama, DrawerLayout.LayoutParams(-1, -1))
            addView(menu, DrawerLayout.LayoutParams(dp(260), -1, Gravity.START))
        }
        setContentView(laci)
        tampil()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            laci.isDrawerOpen(Gravity.START) -> laci.closeDrawers()
            halaman != 0 -> { halaman = 0; tampil() }
            else -> finish()
        }
    }

    private fun tampil() {
        isi.removeAllViews()
        judul.text = listOf("Jadwal Produksi", "Data Master", "Pengaturan", "Tentang")[halaman]
        when (halaman) {
            0 -> jadwal()
            1 -> master()
            2 -> pengaturan()
            else -> isi.addView(teks("Jadwal Produksi\ncom.belgindo.jp\nData disimpan di HP ini. Buat cadangan berkala lewat Pengaturan."))
        }
    }

    private fun daftar(n: Int, buat: (Int) -> View) = ListView(this).apply {
        adapter = object : BaseAdapter() {
            override fun getCount() = n
            override fun getItem(p: Int) = p
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, v: View?, g: ViewGroup?) = buat(p)
        }
        layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
    }

    // ---------- Jadwal ----------
    private fun jadwal() {
        val data = db.q("SELECT id,kode,profil,ket,jumlah,cek FROM jadwal WHERE tgl=? ORDER BY urut,id", key())
        val note = db.q("SELECT isi FROM catatan WHERE tgl=?", key()).firstOrNull()?.get(0) ?: ""
        val tanggal = tombol("📅 " + SimpleDateFormat("EEEE, d MMM yy", id).format(tgl.time)) {
            DatePickerDialog(this, { _, y, m, d -> tgl.set(y, m, d); tampil() },
                tgl[Calendar.YEAR], tgl[Calendar.MONTH], tgl[Calendar.DAY_OF_MONTH]).show()
        }
        isi.addView(baris(tombol("◀") { tgl.add(Calendar.DATE, -1); tampil() }, lebar(tanggal),
            tombol("▶") { tgl.add(Calendar.DATE, 1); tampil() }))
        isi.addView(tombol(if (note.isEmpty()) "+ Catatan hari ini" else note) {
            val e = input("Contoh: Lem lembur 2 mesin", note)
            form("Catatan", kolom(e)) { db.run("INSERT OR REPLACE INTO catatan VALUES(?,?)", key(), e.text.toString().trim()); true }
        })
        val list = daftar(data.size) { i ->
            val r = data[i]
            val kode = if (i > 0 && data[i - 1][1] == r[1]) "" else r[1]
            val cek = CheckBox(this).apply {
                isChecked = r[5] == "1"; isFocusable = false
                setOnClickListener { db.run("UPDATE jadwal SET cek=? WHERE id=?", if (isChecked) 1 else 0, r[0]); tampil() }
            }
            val info = teks("${if (kode.isEmpty()) "" else "$kode\n"}${r[2]}   ${r[3]}")
            val jml = teks(NumberFormat.getIntegerInstance(id).format(r[4].toLong()), 17f)
            baris(lebar(info), jml, cek).apply {
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(if (i % 2 == 0) Color.WHITE else Color.parseColor("#F1F5F9"))
            }
        }
        list.setOnItemClickListener { _, _, i, _ -> formJadwal(data[i]) }
        list.setOnItemLongClickListener { _, _, i, _ ->
            AlertDialog.Builder(this).setItems(arrayOf("Naik", "Turun", "Hapus")) { _, p ->
                if (p == 2) tanya("Hapus baris ini?") { db.run("DELETE FROM jadwal WHERE id=?", data[i][0]); tampil() }
                else {
                    val j = if (p == 0) i - 1 else i + 1
                    if (j in data.indices) {
                        val ids = data.map { it[0] }.toMutableList()
                        ids[i] = ids[j].also { ids[j] = ids[i] }
                        ids.forEachIndexed { n, x -> db.run("UPDATE jadwal SET urut=? WHERE id=?", n + 1, x) }
                        tampil()
                    }
                }
            }.show()
            true
        }
        isi.addView(list)
        val total = NumberFormat.getIntegerInstance(id).format(data.sumOf { it[4].toLong() })
        isi.addView(teks("Total: $total Btg", 18f))
        isi.addView(tombol("+ Tambah") { formJadwal(null) }, -1, -2)
    }

    private fun pilihan(data: List<String>) =
        ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, data)

    private fun formJadwal(r: List<String>?) {
        val kodes = db.q("SELECT DISTINCT kode FROM master ORDER BY kode").map { it[0] }.toMutableList()
        if (r != null && r[1] !in kodes) kodes.add(r[1])
        if (kodes.isEmpty()) return pesan("Isi Data Master dulu (menu ☰).")
        val kode = Spinner(this).apply { adapter = pilihan(kodes) }
        val profil = Spinner(this)
        val ket = input("Ukuran / Ket.", r?.get(3) ?: "")
        val jml = input("Jumlah (Btg)", r?.get(4) ?: "", true)
        var m = listOf<List<String>>()
        var awal = r != null
        kode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(a: AdapterView<*>?) {}
            override fun onItemSelected(a: AdapterView<*>?, v: View?, p: Int, i: Long) {
                m = db.q("SELECT profil,t,l FROM master WHERE kode=? ORDER BY id", kodes[p])
                var nama = m.map { it[0] }
                if (r != null && r[1] == kodes[p] && r[2] !in nama) nama = nama + r[2]
                profil.adapter = pilihan(nama)
                if (r != null && r[1] == kodes[p]) profil.setSelection(nama.indexOf(r[2]))
            }
        }
        profil.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(a: AdapterView<*>?) {}
            override fun onItemSelected(a: AdapterView<*>?, v: View?, p: Int, i: Long) {
                // saat membuka baris lama, jangan timpa keterangan yang diketik manual
                if (awal && kode.selectedItem == r?.get(1) && profil.selectedItem == r?.get(2)) { awal = false; return }
                val x = m.getOrNull(p) ?: return
                ket.setText(listOf(x[1], x[2]).filter { it.isNotEmpty() }.joinToString(" x "))
            }
        }
        if (r != null) kode.setSelection(kodes.indexOf(r[1]))
        form(if (r == null) "Tambah" else "Ubah", kolom(teks("Kode"), kode, teks("No Profil"), profil, ket, jml)) {
            val n = jml.text.toString().toIntOrNull() ?: 0
            if (n <= 0) { pesan("Isi jumlah."); false } else {
                val k = kode.selectedItem.toString()
                val p = profil.selectedItem?.toString() ?: ""
                if (r == null) db.run("INSERT INTO jadwal(tgl,urut,kode,profil,ket,jumlah) VALUES(?,(SELECT IFNULL(MAX(urut),0)+1 FROM jadwal),?,?,?,?)", key(), k, p, ket.text.toString().trim(), n)
                else db.run("UPDATE jadwal SET kode=?,profil=?,ket=?,jumlah=? WHERE id=?", k, p, ket.text.toString().trim(), n, r[0])
                true
            }
        }
    }

    // ---------- Data Master ----------
    private fun master() {
        val data = db.q("SELECT id,kode,profil,t,l FROM master ORDER BY kode,id")
        val list = daftar(data.size) { i -> data[i].let { teks("${it[1]}   ${it[2]}\nT: ${it[3]}   L: ${it[4]}") } }
        list.setOnItemClickListener { _, _, i, _ -> formMaster(data[i]) }
        list.setOnItemLongClickListener { _, _, i, _ ->
            tanya("Hapus ${data[i][1]} ${data[i][2]}?") { db.run("DELETE FROM master WHERE id=?", data[i][0]); tampil() }
            true
        }
        isi.addView(list)
        isi.addView(tombol("+ Tambah Data Master") { formMaster(null) }, -1, -2)
    }

    private fun formMaster(r: List<String>?) {
        val e = listOf("Kode", "No Profil", "T", "L").mapIndexed { i, s -> input(s, r?.get(i + 1) ?: "") }
        form("Data Master", kolom(*e.toTypedArray())) {
            val v = e.map { it.text.toString().trim() }
            if (v[0].isEmpty()) { pesan("Isi Kode."); false } else try {
                if (r == null) db.run("INSERT INTO master(kode,profil,t,l) VALUES(?,?,?,?)", v[0], v[1], v[2], v[3])
                else db.run("UPDATE master SET kode=?,profil=?,t=?,l=? WHERE id=?", v[0], v[1], v[2], v[3], r[0])
                true
            } catch (x: android.database.sqlite.SQLiteConstraintException) { pesan("Kode dan No Profil sudah ada."); false }
        }
    }

    // ---------- Pengaturan ----------
    private fun pengaturan() {
        isi.addView(tombol("Cadangkan data ke file") {
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, "cadangan_jadwal_${key()}.json"), 1)
        }, -1, -2)
        isi.addView(tombol("Pulihkan data dari file") {
            tanya("Semua data sekarang akan diganti isi file. Lanjut?") {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 2)
            }
        }, -1, -2)
        isi.addView(tombol("Hapus semua data") {
            tanya("Hapus semua jadwal dan data master?") {
                tanya("Yakin? Tidak bisa dibatalkan.") { db.kosongkan(); pesan("Data dikosongkan.") }
            }
        }, -1, -2)
    }

    override fun onActivityResult(kodeMinta: Int, hasil: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (hasil != RESULT_OK) return
        try {
            if (kodeMinta == 1) contentResolver.openOutputStream(uri, "wt")!!.use { it.write(db.cadangan().toByteArray()) }
            else db.pulihkan(contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
            pesan("Berhasil.")
        } catch (e: Exception) { pesan("Gagal: file tidak sesuai atau tidak bisa dibuka.") }
    }
}
