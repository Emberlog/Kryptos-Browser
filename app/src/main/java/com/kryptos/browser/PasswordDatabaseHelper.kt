package com.kryptos.browser

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class PasswordDatabaseHelper(context: Context) : SQLiteOpenHelper(context, "KryptosPasswords.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        val createTable = """
            CREATE TABLE passwords (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                domain TEXT,
                account_name TEXT,
                username TEXT,
                password TEXT,
                UNIQUE(domain, username) ON CONFLICT REPLACE
            )
        """.trimIndent()
        db.execSQL(createTable)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS passwords")
        onCreate(db)
    }

    fun savePassword(domain: String, accountName: String, username: String, password: String) {
        if (username.isEmpty() || password.isEmpty()) return
        val db = this.writableDatabase
        val values = ContentValues().apply {
            put("domain", domain)
            put("account_name", accountName)
            // 1. ENCRYPT USERNAME AND PASSWORD HERE
            put("username", EncryptionHelper.encrypt(username))
            put("password", EncryptionHelper.encrypt(password))
        }
        db.insert("passwords", null, values)
        db.close()
    }

    fun getPassword(domain: String): Pair<String, String>? {
        val db = this.readableDatabase
        val cursor = db.rawQuery("SELECT username, password FROM passwords WHERE domain=? ORDER BY id DESC LIMIT 1", arrayOf(domain))
        
        var credentials: Pair<String, String>? = null
        if (cursor.moveToFirst()) {
            // 2. DECRYPT WHEN FETCHING FOR AUTO-FILL
            val user = EncryptionHelper.decrypt(cursor.getString(0))
            val pass = EncryptionHelper.decrypt(cursor.getString(1))
            credentials = Pair(user, pass)
        }
        cursor.close()
        db.close()
        return credentials
    }

    fun getAllPasswords(): List<SavedPassword> {
        val list = mutableListOf<SavedPassword>()
        val db = this.readableDatabase
        val cursor = db.rawQuery("SELECT id, domain, account_name, username, password FROM passwords ORDER BY id DESC", null)
        if (cursor.moveToFirst()) {
            do {
                val id = cursor.getInt(0)
                val domain = cursor.getString(1)
                val name = cursor.getString(2) ?: domain
                
                // 3. DECRYPT WHEN FETCHING FOR THE PASSWORD LIST UI
                val user = EncryptionHelper.decrypt(cursor.getString(3))
                val pass = EncryptionHelper.decrypt(cursor.getString(4))
                
                list.add(SavedPassword(id, domain, name, user, pass))
            } while (cursor.moveToNext())
        }
        cursor.close()
        db.close()
        return list
    }

    fun deletePassword(domain: String) {
        val db = this.writableDatabase
        db.delete("passwords", "domain=?", arrayOf(domain))
        db.close()
    }
}
