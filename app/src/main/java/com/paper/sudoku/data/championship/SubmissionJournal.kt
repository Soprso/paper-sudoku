package com.paper.sudoku.data.championship

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.paper.sudoku.domain.championship.Round
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class SubmissionId(val owner: String, val event: String, val version: String, val round: Round) {
    init { require(owner.isNotBlank() && version.isNotBlank()); eventId(event) }
}

// Do not generate a data-class toString containing the answer.
internal class Submission(val id: SubmissionId, val key: String, val created: Long,
                          val grid: String?, val receipt: Receipt?, val expired: Boolean = false) {
    init {
        require(listOf(grid != null, receipt != null, expired).count { it } == 1)
        require(grid == null || grid.matches(Regex("[1-9]{81}")))
        require(receipt == null || receipt.round == id.round)
    }
}

/** Single-process serialized read/modify/write across navigation entries.
 * A failed decrypt or write stops dispatch, never silently replacing a request. */
internal class SubmissionJournal(
    private val root: File, private val environment: String, private val key: () -> SecretKey
) {
    companion object {
        private val lock = Any()
        private const val ALIAS = "paper.championship.submissions.v1"
        fun android(context: Context, origin: String) =
            SubmissionJournal(File(context.noBackupFilesDir, "contest-v1"), origin) {
                val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                store.getKey(ALIAS, null) as? SecretKey ?: KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                    init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256).build())
                    generateKey()
                }
            }
    }

    private fun hash(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        .joinToString("") { "%02x".format(it) }
    private fun directory(owner: String) = File(root, hash("$environment\u0000$owner"))
    internal fun eraseAccount(owner: String) = synchronized(lock) {
        val dir = directory(owner)
        if (dir.exists()) {
            checkNotNull(dir.listFiles()).forEach { check(it.isFile && it.delete()) }
            check(dir.delete())
        }
    }
    private fun file(id: SubmissionId) = File(directory(id.owner), hash("${id.event}:${id.round}") + ".sealed")
    private fun aad(file: File) = "v1/${file.parentFile!!.name}/${file.name}".toByteArray()

    private fun read(file: File, owner: String): Submission {
        val bytes = file.readBytes()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        cipher.updateAAD(aad(file))
        val obj = JSONObject(String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8))
        val id = SubmissionId(obj.text("uid"), obj.text("event"), obj.text("version"), Round.valueOf(obj.text("round")))
        check(id.owner == owner && file(id) == file)
        val state = obj.text("state")
        return Submission(id, obj.text("key"), obj.number("created"),
            if (state == "pending") obj.text("grid") else null,
            if (state == "accepted") obj.getJSONObject("receipt").receipt(id.round) else null, state == "expired")
    }

    private fun write(request: Submission) {
        val id = request.id
        val target = file(id)
        val parent = target.parentFile!!
        check(parent.isDirectory || parent.mkdirs())
        val data = JSONObject().put("uid", id.owner).put("event", id.event).put("round", id.round.name)
            .put("version", id.version).put("key", request.key).put("created", request.created)
        if (request.expired) data.put("state", "expired")
        else if (request.receipt == null) data.put("state", "pending").put("grid", request.grid)
        else data.put("state", "accepted").put("receipt", request.receipt.payload())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(aad(target))
        check(cipher.iv.size == 12)
        val bytes = cipher.iv + cipher.doFinal(data.toString().toByteArray())
        val temp = File(parent, "${target.name}.tmp")
        FileOutputStream(temp).use { stream -> stream.write(bytes); stream.fd.sync() }
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private fun <T> access(block: () -> T): T = synchronized(lock) {
        try { block() } catch (e: ContestError) { throw e }
        catch (_: Exception) { throw ContestError("JOURNAL") }
    }

    fun list(owner: String): List<Submission> = access {
        val dir = directory(owner)
        if (!dir.exists()) emptyList() else checkNotNull(dir.listFiles()).filter { it.extension == "sealed" }
            .map { read(it, owner) }.sortedBy { it.created }
    }

    fun reserve(id: SubmissionId, grid: String): Submission = access {
        if (!grid.matches(Regex("[1-9]{81}"))) throw ContestError("INVALID_GRID")
        if (file(id).exists()) {
            val saved = read(file(id), id.owner)
            if (saved.id != id || saved.receipt == null) throw ContestError("PENDING")
            saved
        } else Submission(id, UUID.randomUUID().toString(), System.currentTimeMillis(), grid, null).also(::write)
    }

    fun load(id: SubmissionId): Submission = access { read(file(id), id.owner).also { check(it.id == id) } }

    fun accept(request: Submission, receipt: Receipt): Receipt = access {
        val saved = load(request.id)
        check(saved.key == request.key)
        if (saved.receipt != null) check(saved.receipt == receipt)
        else write(Submission(saved.id, saved.key, saved.created, null, receipt))
        receipt
    }

    // A delayed committed receipt can supersede this marker. Never post again.
    fun expire(request: Submission): Receipt? = access {
        val saved = load(request.id)
        check(saved.key == request.key)
        if (saved.receipt == null && !saved.expired)
            write(Submission(saved.id, saved.key, saved.created, null, null, expired = true))
        saved.receipt
    }

    /** Only an explicitly viewed durable receipt can be pruned. */
    fun acknowledge(id: SubmissionId, receipt: Receipt) = access {
        if (file(id).exists()) {
            check(load(id).receipt == receipt)
            Files.delete(file(id).toPath())
        }
    }
}
