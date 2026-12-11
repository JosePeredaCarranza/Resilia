package com.resilia.app.data.p2p

import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.local.entity.MessageMapper
import com.resilia.app.data.local.model.AckScope
import com.resilia.app.data.repository.MessageRepository
import kotlinx.serialization.json.JsonPrimitive

/** Solo se invoca con una firma cuya clave tiene permiso explícito para el alcance. */
class ReceiptProcessor(private val database: ResiliaDatabase, private val messages: MessageRepository) {
    suspend fun applyAuthorized(message: ResiliaMessage) {
        if (message.type != ResiliaMessageType.DELIVERY_RECEIPT) return
        fun text(key: String) = (message.payload[key] as JsonPrimitive).content
        messages.recordDeliveryAck(text("message_id"), AckScope.valueOf(text("scope")),
            text("receiver_id"), text("receipt_id"), text("accepted_at"))
    }

    /**
     * Busca acuses autorizados que llegaron antes que el reporte original y los aplica al
     * encontrarlo.
     *
     * @param originalId Identificador del reporte al que pertenecen los acuses.
     */
    suspend fun applyPreviouslyReceived(originalId: String) {
        database.integrationDao().receiptsFor(originalId).filter { it.verificationStatus == "VERIFIED_AUTHORIZED" }
            .map(MessageMapper::toPacket).forEach {
                if ((it.message.payload["message_id"] as? JsonPrimitive)?.content == originalId) applyAuthorized(it.message)
            }
    }
}
