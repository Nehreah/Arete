package com.renea.arete_social.data.local.room.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

/** Una entrega pendiente. La clave se lee de epoch_key y nunca se duplica en la cola. */
@Entity(tableName = "community_delivery", primaryKeys = ["op_id", "recipient_ik"])
data class CommunityDeliveryEntity(
    @ColumnInfo(name = "op_id") val opId: String,
    @ColumnInfo(name = "recipient_ik") val recipientIk: String,
    @ColumnInfo(name = "community_id") val communityId: String,
    @ColumnInfo(name = "sender_ik") val senderIk: String,
    @ColumnInfo(name = "epoch_id") val epochId: String?,
    @ColumnInfo(name = "preceding_op_id") val precedingOpId: String?,
    @ColumnInfo(name = "next_attempt_ms") val nextAttemptMs: Long = 0L,
    @ColumnInfo(name = "control_payload") val controlPayload: String? = null
)
