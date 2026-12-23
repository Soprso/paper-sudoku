package paper.server

import com.google.cloud.firestore.DocumentSnapshot
import com.google.cloud.firestore.FieldPath
import com.google.cloud.firestore.Firestore
import com.google.cloud.firestore.Query
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

internal typealias Fields = Map<String, Any>
internal data class Document(val data: Fields, val generation: String)

internal interface Transaction {
    fun delete(path: String) { error("Deletion unavailable") }
    fun read(paths: List<String>): Map<String, Document>
    fun get(path: String) = read(listOf(path))[path]
    fun create(path: String, fields: Fields)
    fun set(path: String, fields: Fields)
    fun update(path: String, fields: Fields)
}

internal enum class ClosureScan(val collection: String) {
    PENDING("accountClosures"), SWEEP("accountClosures"), EVENTS("championships")
}

internal interface Database {
    fun expiredCosmeticSessions(before: Long, limit: Int): List<String> = error("Query unavailable")
    fun closurePage(scan: ClosureScan, after: String?, limit: Int): List<String> = error("Scan unavailable")
    fun matching(collection: String, field: String, value: String): List<String> = error("Query unavailable")
    fun eraseTree(path: String) { error("Deletion unavailable") }
    fun <T> atomic(operation: (Transaction) -> T): T
    fun read(path: String): Document?
    fun list(collection: String, after: String? = null, pending: Boolean? = null, limit: Int = 10): List<String>
}

private fun DocumentSnapshot.record(): Document? {
    val values = data ?: return null
    val created = checkNotNull(createTime)
    return Document(values, "${created.seconds}:${created.nanos}")
}

internal class FirestoreDatabase(private val db: Firestore) : Database {
    // Immutable session IDs and expirations make a bounded, index-only lookup safe
    // outside the delete transaction. Never sweep transaction receipts.
    override fun expiredCosmeticSessions(before: Long, limit: Int) =
        db.collection("cosmeticRewardSessions").whereLessThan("expires", before)
            .select("expires").limit(limit).get().get(5, TimeUnit.SECONDS).documents.map { it.id }

    override fun closurePage(scan: ClosureScan, after: String?, limit: Int): List<String> {
        var query: Query = db.collection(scan.collection)
        if (scan == ClosureScan.PENDING) query = query.whereEqualTo("pending", true)
        query = query.orderBy(FieldPath.documentId(), Query.Direction.ASCENDING)
        // Use the ID, not a fresh snapshot: processing may remove the cursor from the query.
        if (after != null) query = query.startAfter(after)
        return query.limit(limit).get().get(15, TimeUnit.SECONDS).documents.map { it.id }
    }

    override fun matching(collection: String, field: String, value: String) =
        db.collection(collection).whereEqualTo(field, value).limit(100).get()
            .get(15, TimeUnit.SECONDS).documents.map { it.id }

    // Only for frozen, exclusively owned trees. listDocuments also finds missing
    // intermediate documents with live descendants. Retry from the root on failure.
    override fun eraseTree(path: String) {
        val root = db.document(path)
        for (collection in root.listCollections()) {
            for (child in collection.listDocuments()) eraseTree(child.path)
        }
        root.delete().get(15, TimeUnit.SECONDS)
    }
    override fun read(path: String) = db.document(path).get().get(8, TimeUnit.SECONDS).record()

    override fun list(collection: String, after: String?, pending: Boolean?, limit: Int): List<String> {
        var q: Query = db.collection(collection)
        // Use a single-field index rather than a descending key-only scan.
        // Keep the Saturday key as the cursor even when publication was delayed.
        q = when {
            pending != null -> q.whereEqualTo("pending", pending)
            collection.endsWith("/championshipMedals") -> q.whereIn("place", listOf(1L, 2L, 3L))
            collection.endsWith("/championship/credits/events") -> q.whereEqualTo("schema", 1L)
            else -> q
        }
        q = q.orderBy(FieldPath.documentId(), if (pending == true) Query.Direction.ASCENDING else Query.Direction.DESCENDING)
        if (after != null) q = q.startAfter(after)
        return q.limit(limit).get().get(10, TimeUnit.SECONDS).documents.map { it.id }
    }

    override fun <T> atomic(operation: (Transaction) -> T): T = try {
        db.runTransaction { native ->
            operation(object : Transaction {
                override fun delete(path: String) { native.delete(db.document(path)) }
                override fun read(paths: List<String>): Map<String, Document> {
                    if (paths.isEmpty()) return emptyMap()
                    val refs = paths.distinct().map(db::document).toTypedArray()
                    return native.getAll(*refs).get().mapNotNull { snap ->
                        snap.record()?.let { snap.reference.path to it }
                    }.toMap()
                }

                override fun create(path: String, fields: Fields) { native.create(db.document(path), fields) }
                override fun set(path: String, fields: Fields) { native.set(db.document(path), fields) }
                override fun update(path: String, fields: Fields) { native.update(db.document(path), fields) }
            })
        }.get(45, TimeUnit.SECONDS)
    } catch (e: ExecutionException) {
        // Preserve application rejections across Firestore's async transaction boundary.
        throw (generateSequence(e as Throwable) { it.cause }.filterIsInstance<Rejected>().firstOrNull() ?: e)
    }
}

internal class Rejected(val status: Int, val code: String) : RuntimeException(code)
internal fun ensure(condition: Boolean, status: Int, code: String) {
    if (!condition) throw Rejected(status, code)
}

internal fun Fields.text(key: String) = getValue(key) as String
internal fun Fields.number(key: String) = getValue(key) as Long
internal fun Fields.int(key: String) = Math.toIntExact(number(key))
@Suppress("UNCHECKED_CAST")
internal fun Fields.fields(key: String) = getValue(key) as Fields
internal fun Fields.versioned() = apply { check(number("schema") == 1L) }
internal fun record(vararg pairs: Pair<String, Any>): Fields = mapOf("schema" to 1L, *pairs)
internal fun Document?.required() = (this ?: throw Rejected(404, "NOT_FOUND")).data.versioned()
