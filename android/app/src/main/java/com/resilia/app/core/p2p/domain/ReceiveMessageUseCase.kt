package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.model.ProtocolRejectionReason
import com.resilia.app.core.p2p.model.ReceiveResult
import com.resilia.app.core.p2p.model.SignatureVerification
import com.resilia.app.core.p2p.port.MessageStore
import com.resilia.app.core.p2p.port.HashedMessageStore
import com.resilia.app.core.p2p.port.StoreAcceptanceResult
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.ResiliaPacket
import kotlinx.coroutines.CancellationException

class ReceiveMessageUseCase(
    private val messageStore: MessageStore,
    private val contentHasher: ContentHasher,
    private val packetValidator: PacketValidator,
    private val verifySignature: suspend (ResiliaMessage) -> SignatureVerification = {
        SignatureVerification.UNVERIFIED_KEY
    }
) {
    /**
     * Comprueba el paquete antes de guardarlo. Un comprobante de entrega solo se acepta si lo firmó
     * una clave autorizada para ese tipo de acuse.
     *
     * @param packet Mensaje y datos de tránsito que envió el otro teléfono.
     * @param receivedFrom Identificador del teléfono que entregó el paquete.
     * @return Indica si se guardó, ya estaba guardado, se rechazó o falló el almacenamiento.
     */
    suspend fun receive(
        packet: ResiliaPacket,
        receivedFrom: String
    ): ReceiveResult {

        val rejectionReason = packetValidator.validate(packet)

        if (rejectionReason != null) {
            return ReceiveResult.Rejected(rejectionReason)
        }

        val message = packet.message
        val verification = if (message.signature == null) {
            SignatureVerification.UNVERIFIED
        } else {
            verifySignature(message)
        }

        if (verification == SignatureVerification.INVALID_SIGNATURE) {
            return ReceiveResult.Rejected(ProtocolRejectionReason.INVALID_SIGNATURE)
        }

        if (message.type == ResiliaMessageType.DELIVERY_RECEIPT &&
            verification != SignatureVerification.VERIFIED_AUTHORIZED
        ) {
            return ReceiveResult.Rejected(ProtocolRejectionReason.UNAUTHORIZED)
        }

        val hashed = try {
            HashedPacket.create(packet, contentHasher)
        } catch (_: IllegalArgumentException) {
            return ReceiveResult.Rejected(
                ProtocolRejectionReason.INVALID_FORMAT
            )
        } catch (error: Exception) {
            return ReceiveResult.StorageFailure(error)
        }

        val storeResult = try {
            if (messageStore is HashedMessageStore) messageStore.acceptHashed(hashed, receivedFrom, verification)
            else messageStore.acceptIncoming(packet, hashed.contentHash, hashed.canonicalContent, receivedFrom, verification)
        } catch (cancelled: CancellationException) {
            throw cancelled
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
