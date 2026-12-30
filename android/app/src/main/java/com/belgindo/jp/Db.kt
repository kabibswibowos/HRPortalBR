package com.belgindo.jp

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

class Db(c: Context) : SQLiteOpenHelper(c, "jadwal.db", null, 1) {
    private val tabel = listOf("master", "jadwal", "catatan")

    override fun onCreate(d: SQLiteDatabase) {
        d.execSQL("CREATE TABLE master(id INTEGER PRIMARY KEY, kode TEXT, profil TEXT, t TEXT, l TEXT, UNIQUE(kode,profil))")
        d.execSQL("CREATE TABLE jadwal(id INTEGER PRIMARY KEY, tgl TEXT, urut INTEGER, kode TEXT, profil TEXT, ket TEXT, jumlah INTEGER, cek INTEGER DEFAULT 0)")
        d.execSQL("CREATE TABLE catatan(tgl TEXT PRIMARY KEY, isi TEXT)")
    }

    override fun onUpgrade(d: SQLiteDatabase, a: Int, b: Int) {}

    fun q(sql: String, vararg a: Any): List<List<String>> {
        readableDatabase.rawQuery(sql, a.map { it.toString() }.toTypedArray()).use { c ->
            val hasil = mutableListOf<List<String>>()
            while (c.moveToNext()) hasil.add((0 until c.columnCount).map { c.getString(it) ?: "" })
            return hasil
        }
    }

    fun run(sql: String, vararg a: Any) = writableDatabase.execSQL(sql, arrayOf(*a))

    fun cadangan(): String {
        val o = JSONObject().put("app", "com.belgindo.jp")
        for (t in tabel) {
            val arr = JSONArray()
            readableDatabase.rawQuery("SELECT * FROM $t", null).use { c ->
                while (c.moveToNext()) {
                    val b = JSONObject()
                    for (i in 0 until c.columnCount) b.put(c.getColumnName(i), c.getString(i) ?: "")
                    arr.put(b)
                }
            }
            o.put(t, arr)
        }
        return o.toString()
    }

    /** Ganti seluruh data dengan isi cadangan. Batal total bila file rusak. */
    fun pulihkan(teks: String) {
        val o = JSONObject(teks)
        require(o.getString("app") == "com.belgindo.jp")
        val d = writableDatabase
        d.beginTransaction()
        try {
            for (t in tabel) {
                d.delete(t, null, null)
                val arr = o.getJSONArray(t)
                for (i in 0 until arr.length()) {
                    val b = arr.getJSONObject(i)
                    val v = ContentValues()
                    for (k in b.keys()) v.put(k, b.getString(k))
                    d.insertOrThrow(t, null, v)
                }
            }
            d.setTransactionSuccessful()
        } finally { d.endTransaction() }
    }

    fun kosongkan() = tabel.forEach { writableDatabase.delete(it, null, null) }
}
