package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.model.ProtocolRejectionReason
import com.resilia.app.core.p2p.model.ReceiveResult
import com.resilia.app.core.p2p.port.MessageStore
import com.resilia.app.core.p2p.port.StoreAcceptanceResult
import com.resilia.app.core.protocol.model.ResiliaPacket

class ReceiveMessageUseCase(
    private val messageStore: MessageStore,
    private val contentHasher: ContentHasher,
    private val packetValidator: PacketValidator
) {
    fun receive(
        packet: ResiliaPacket,
        receivedFrom: String
    ): ReceiveResult {

        val rejectionReason = packetValidator.validate(packet)

        if (rejectionReason != null) {
            return ReceiveResult.Rejected(rejectionReason)
        }

        val canonicalContent = try {
            contentHasher.canonicalContent(packet.message)
        } catch (_: IllegalArgumentException) {
            return ReceiveResult.Rejected(
                ProtocolRejectionReason.INVALID_FORMAT
            )
        } catch (error: Exception) {
            return ReceiveResult.StorageFailure(error)
        }

        val contentHash = try {
            contentHasher.hashCanonical(canonicalContent)
        } catch (error: Exception) {
            return ReceiveResult.StorageFailure(error)
        }

        val storeResult = try {
            messageStore.acceptIncoming(
                packet = packet,
                contentHash = contentHash,
                canonicalContent = canonicalContent,
                receivedFrom = receivedFrom
            )
        } catch (error: Exception) {
            return ReceiveResult.StorageFailure(error)
        }

        return when (storeResult) {

            StoreAcceptanceResult.Inserted ->
                ReceiveResult.Accepted

            StoreAcceptanceResult.AlreadyPresent ->
                ReceiveResult.AlreadyPresent

            StoreAcceptanceResult.IdConflict ->
                ReceiveResult.Rejected(
                    ProtocolRejectionReason.ID_CONFLICT
                )

            is StoreAcceptanceResult.StorageFailure ->
                ReceiveResult.StorageFailure(
                    storeResult.cause
                )
        }
    }
}