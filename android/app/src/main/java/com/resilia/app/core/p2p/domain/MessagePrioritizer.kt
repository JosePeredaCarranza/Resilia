package com.resilia.app.core.p2p.domain

import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaPacket

class MessagePrioritizer {
    fun sort(packets: Collection<ResiliaPacket>) : List<ResiliaPacket>{
        return packets.sortedBy { packet -> priorityRank(packet.message.priority)  }
    }

    private fun priorityRank(priority: MessagePriority): Int{
        return when (priority){
            MessagePriority.P1 -> 1
            MessagePriority.P2 -> 2
            MessagePriority.P3 -> 3
            MessagePriority.P4 -> 4
            MessagePriority.P5 -> 5
        }
    }
}