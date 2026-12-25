package com.paper.sudoku.data.repository

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.paper.sudoku.BuildConfig
import java.io.File
import java.security.MessageDigest
import java.util.UUID

internal fun sightInventory(context: Context): SightInventory? {
    if (!BuildConfig.DEBUG || context.packageName != "com.paper.sudoku.staging") return null
    val auth = FirebaseAuth.getInstance()
    if (auth.app.options.projectId != "paper-sudoku-staging") return null
    return SightFixture(File(context.noBackupFilesDir, "future_sight_test")) {
        auth.currentUser?.takeUnless { it.isAnonymous }?.uid
    }
}

/** Finite device-local QA allowance. Each exclusive file creation is one receipt
 * and the debit itself: no separate counter to tear, refund or replay on restart. */
internal class SightFixture(private val root: File, private val current: () -> String?) : SightInventory {
    private fun key(value: String) = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun folder(uid: String) = File(root, key(uid))
    private fun receipts(uid: String): List<String> {
        val dir = folder(uid)
        if (!dir.exists()) return emptyList()
        return checkNotNull(dir.list()).toList()
    }

    override fun balance(uid: String) = if (uid.isBlank() || uid != current()) 0
        else (12 - receipts(uid).size).coerceAtLeast(0)

    @Synchronized override fun consume(uid: String, attempt: String, operation: UUID): Boolean {
        if (balance(uid) <= 0 || receipts(uid).any { it.endsWith(":$operation") }) return false
        val dir = folder(uid)
        check(dir.isDirectory || dir.mkdirs())
        val file = File(dir, "${key(attempt)}:$operation")
        return uid == current() && file.createNewFile()
    }

    override fun assisted(uid: String, attempt: String): Boolean {
        val prefix = key(attempt) + ":"
        return receipts(uid).any { it.startsWith(prefix) }
    }

    @Synchronized override fun eraseAccount(uid: String) { check(folder(uid).deleteRecursively()) }
}
