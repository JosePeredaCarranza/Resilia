package com.resilia.app.data.p2p

import androidx.room.withTransaction
import com.resilia.app.core.p2p.domain.PacketValidator
import com.resilia.app.core.p2p.model.SignatureVerification
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.local.entity.MessageMapper
import com.resilia.app.data.repository.MessageRepository
import com.resilia.app.domain.trust.MobileTrustVerifier
import com.resilia.app.domain.trust.verificationFor
import java.time.Clock

class StoredTrustUpdater(
    private val database: ResiliaDatabase,
    private val messages: MessageRepository,
    private val trust: MobileTrustVerifier,
) {
    /**
     * Vuelve a verificar los mensajes guardados con las claves disponibles. Si un comprobante ahora
     * es válido y está autorizado, lo aplica al reporte.
     */
    suspend fun refresh() {
        val validator = PacketValidator(Clock.systemUTC())
        val dao = database.integrationDao()
        val receipts = ReceiptProcessor(database, messages)
        var after = ""
        while (true) {
            val rows = dao.signedMessages(after)
            if (rows.isEmpty()) return
            val verified = rows.map { row ->
                val packet = MessageMapper.toPacket(row)
                Triple(row, packet, trust.verificationFor(packet.message))
            }.filter { (row, packet, verification) ->
                row.verificationStatus != verification.name ||
                    (packet.message.type == ResiliaMessageType.DELIVERY_RECEIPT &&
                        verification == SignatureVerification.VERIFIED_AUTHORIZED)
            }
            after = rows.last().id
            if (verified.isEmpty()) continue
            database.withTransaction {
                for ((row, packet, verification) in verified) {
                    if (row.verificationStatus != verification.name) dao.setVerification(row.id, verification.name)
                    if (packet.message.type == ResiliaMessageType.DELIVERY_RECEIPT &&
                        verification == SignatureVerification.VERIFIED_AUTHORIZED &&
                        validator.validate(packet, receivingPeer = false) == null) {
                        receipts.applyAuthorized(packet.message)
                    }
                }
            }
        }
    }
}
