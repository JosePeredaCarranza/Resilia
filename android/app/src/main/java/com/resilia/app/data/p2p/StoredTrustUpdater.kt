package com.resilia.app.data.p2p

import androidx.room.withTransaction
import com.resilia.app.core.p2p.domain.PacketValidator
import com.resilia.app.core.p2p.model.SignatureVerification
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
    suspend fun refresh() {
        val validator = PacketValidator(Clock.systemUTC())
        database.integrationDao().allMessages().forEach { row ->
            val packet = MessageMapper.toPacket(row)
            val verification = trust.verificationFor(packet.message)
            database.withTransaction {
                if (row.verificationStatus != verification.name) {
                    database.integrationDao().setVerification(row.id, verification.name)
                }
                if (verification == SignatureVerification.VERIFIED_AUTHORIZED &&
                    validator.validate(packet, receivingPeer = false) == null) {
                    ReceiptProcessor(database, messages).applyAuthorized(packet.message)
                }
            }
        }
    }
}
