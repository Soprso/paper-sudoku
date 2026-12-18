package com.paper.sudoku.data.repository

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.Query

/** Local fulfillment outbox. The Play token is opaque and is never backed up to gameplay cloud. */
@Entity(tableName = "pencil_purchases", primaryKeys = ["uid", "token"])
data class PencilPurchase(
    val uid: String,
    val token: String,
    val product: String,
    val quantity: Int,
    val state: String = "CREDIT_PENDING",
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface PencilPurchaseDao {
    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun insert(purchase: PencilPurchase): Long

    @Query("SELECT * FROM pencil_purchases WHERE uid = :uid AND state != 'CONSUMED'")
    suspend fun pending(uid: String): List<PencilPurchase>

    @Query("UPDATE pencil_purchases SET state = :next WHERE uid = :uid AND token = :token AND state = :expected")
    suspend fun transition(uid: String, token: String, expected: String, next: String): Int

    @Query("DELETE FROM pencil_purchases WHERE uid = :uid AND token = :token")
    suspend fun remove(uid: String, token: String): Int
}

internal fun consumeResult(code: Int): Boolean =
    code == com.android.billingclient.api.BillingClient.BillingResponseCode.OK ||
        code == com.android.billingclient.api.BillingClient.BillingResponseCode.ITEM_NOT_OWNED
