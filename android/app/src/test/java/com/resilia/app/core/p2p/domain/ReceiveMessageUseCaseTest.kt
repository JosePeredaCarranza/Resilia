package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.fake.InMemoryMessageStore
import com.resilia.app.core.p2p.model.ProtocolRejectionReason
import com.resilia.app.core.p2p.model.ReceiveResult
import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.core.protocol.model.TransitMetadata
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class ReceiveMessageUseCaseTest {

    private val clock = Clock.fixed(
        Instant.parse("2026-10-31T12:00:00Z"),
        ZoneOffset.UTC
    )

    @Test
    fun `mensaje nuevo es aceptado`() {

        val store = InMemoryMessageStore()

        val useCase = ReceiveMessageUseCase(
            messageStore = store,
            contentHasher = ContentHasher(),
            packetValidator = PacketValidator(clock)
        )

        val result = useCase.receive(
            packet = createPacket("Emergencia"),
            receivedFrom = "phone-a"
        )

        assertEquals(
            ReceiveResult.Accepted,
            result
        )

        assertEquals(
            1,
            store.size()
        )
    }

    @Test
    fun `mensaje repetido no se almacena dos veces`() {

        val store = InMemoryMessageStore()

        val useCase = ReceiveMessageUseCase(
            messageStore = store,
            contentHasher = ContentHasher(),
            packetValidator = PacketValidator(clock)
        )

        val packet = createPacket("Emergencia")

        val first = useCase.receive(
            packet,
            "phone-a"
        )

        val second = useCase.receive(
            packet,
            "phone-a"
        )

        assertEquals(
            ReceiveResult.Accepted,
            first
        )

        assertEquals(
            ReceiveResult.AlreadyPresent,
            second
        )

        assertEquals(
            1,
            store.size()
        )
    }

    @Test
    fun `mismo uuid con contenido diferente produce id conflict`() {

        val store = InMemoryMessageStore()

        val useCase = ReceiveMessageUseCase(
            messageStore = store,
            contentHasher = ContentHasher(),
            packetValidator = PacketValidator(clock)
        )

        val original = createPacket(
            description = "Emergencia"
        )

        val conflicting = createPacket(
            description = "Contenido modificado"
        )

        useCase.receive(
            original,
            "phone-a"
        )

        val result = useCase.receive(
            conflicting,
            "phone-b"
        )

        assertEquals(
            ReceiveResult.Rejected(
                ProtocolRejectionReason.ID_CONFLICT
            ),
            result
        )

        assertEquals(
            1,
            store.size()
        )
    }

    @Test
    fun `fallo de almacenamiento no produce accepted`() {

        val store = InMemoryMessageStore()

        store.failNextWrite()

        val useCase = ReceiveMessageUseCase(
            messageStore = store,
            contentHasher = ContentHasher(),
            packetValidator = PacketValidator(clock)
        )

        val result = useCase.receive(
            createPacket("Emergencia"),
            "phone-a"
        )

        assertTrue(
            result is ReceiveResult.StorageFailure
        )

        assertEquals(
            0,
            store.size()
        )
    }

    @Test
    fun `recepciones concurrentes almacenan una sola copia`() {

        val store = InMemoryMessageStore()

        val useCase = ReceiveMessageUseCase(
            messageStore = store,
            contentHasher = ContentHasher(),
            packetValidator = PacketValidator(clock)
        )

        val packet = createPacket("Emergencia")

        val executor = Executors.newFixedThreadPool(8)

        val start = CountDownLatch(1)
        val finished = CountDownLatch(20)

        val results =
            ConcurrentLinkedQueue<ReceiveResult>()

        repeat(20) {
            executor.execute {
                try {
                    start.await()

                    results.add(
                        useCase.receive(
                            packet,
                            "phone-a"
                        )
                    )
                } finally {
                    finished.countDown()
                }
            }
        }

        start.countDown()

        assertTrue(
            finished.await(
                5,
                TimeUnit.SECONDS
            )
        )

        executor.shutdownNow()

        assertEquals(
            1,
            results.count {
                it == ReceiveResult.Accepted
            }
        )

        assertEquals(
            19,
            results.count {
                it == ReceiveResult.AlreadyPresent
            }
        )

        assertEquals(
            1,
            store.size()
        )
    }

    private fun createPacket(
        description: String
    ): ResiliaPacket {

        val message = ResiliaMessage(
            protocolVersion = 1,
            id = "550e8400-e29b-41d4-a716-446655440000",
            originId = "android-a-8f42",
            type = ResiliaMessageType.SOS,
            priority = MessagePriority.P1,
            createdAt = "2026-10-31T14:00:00Z",
            expiresAt = "2026-10-31T18:00:00Z",
            maxHops = 5,
            payload = buildJsonObject {
                put(
                    "description",
                    description
                )
            },
            signature = null
        )

        return ResiliaPacket(
            message = message,
            transit = TransitMetadata(
                hopCount = 1
            )
        )
    }
}