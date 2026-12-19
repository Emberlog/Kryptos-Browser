package com.kryptos.browser

import android.app.Activity
import android.app.Dialog
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class PasswordManagerActivity : AppCompatActivity() {

    private lateinit var db: PasswordDatabaseHelper
    private lateinit var recycler: RecyclerView
    private lateinit var txtEmpty: TextView
    private var isAuthenticated = false

    private val authLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            isAuthenticated = true
            loadPasswords()
        } else {
            Toast.makeText(this, "Authentication required to view passwords", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // FLAG_SECURE unconditional — screenshots + recents preview blocked
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        setContentView(R.layout.activity_password_manager)

        db = PasswordDatabaseHelper(this)
        recycler = findViewById(R.id.passwords_recycler_view)
        txtEmpty = findViewById(R.id.txt_empty_passwords)
        recycler.layoutManager = LinearLayoutManager(this)

        findViewById<ImageView>(R.id.btn_back_pm).setOnClickListener {
            finish()
        }

        // Don't load passwords until authenticated
        recycler.visibility = View.GONE
        txtEmpty.visibility = View.GONE

        requestAuth()
    }

    private fun requestAuth() {
        if (isAuthenticated) {
            loadPasswords()
            return
        }
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager

        if (km.isDeviceSecure) {
            val intent = km.createConfirmDeviceCredentialIntent(
                "Unlock Kryptos Vault",
                "Authenticate to view saved passwords"
            )
            if (intent != null) {
                authLauncher.launch(intent)
                return
            }
        }

        // No secure lock screen set — proceed with warning
        Toast.makeText(
            this,
            "Warning: No device lock set. Set a screen lock in Settings to protect your passwords.",
            Toast.LENGTH_LONG
        ).show()
        isAuthenticated = true
        loadPasswords()
    }

    private fun loadPasswords() {
        val list = db.getAllPasswords()

        if (list.isEmpty()) {
            txtEmpty.visibility = View.VISIBLE
            recycler.visibility = View.GONE
        } else {
            txtEmpty.visibility = View.GONE
            recycler.visibility = View.VISIBLE
        }

        recycler.adapter = PasswordAdapter(list,
            onDeleteClick = { item ->
                showDeleteDialog(item)
            }
        )
    }

    private fun showDeleteDialog(item: SavedPassword) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_custom)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val title = dialog.findViewById<TextView>(R.id.dialog_title)
        val message = dialog.findViewById<TextView>(R.id.dialog_message)
        val btnCancel = dialog.findViewById<TextView>(R.id.btn_dialog_cancel)
        val btnConfirm = dialog.findViewById<TextView>(R.id.btn_dialog_confirm)

        title.text = "Delete Password"
        message.text = "Are you sure you want to delete the password for ${item.domain}?"
        btnConfirm.text = "Delete"
        btnConfirm.setTextColor(Color.parseColor("#EF4444"))

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnConfirm.setOnClickListener {
            dialog.dismiss()
            db.deletePassword(item.domain)
            Toast.makeText(this, "Password Deleted", Toast.LENGTH_SHORT).show()
            loadPasswords()
        }
        dialog.show()
    }
}
