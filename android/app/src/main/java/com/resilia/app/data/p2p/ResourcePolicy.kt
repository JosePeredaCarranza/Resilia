package com.resilia.app.data.p2p

import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.data.preferences.OfflinePreferencesStore
import com.resilia.app.ui.offline.OfflineResourceKind

class ResourcePolicy(private val preferences: OfflinePreferencesStore) {
    fun mayRelay(type: ResiliaMessageType): Boolean = preferences.isResourceEnabled(when (type) {
        ResiliaMessageType.NOTICE -> OfflineResourceKind.NOTICES
        ResiliaMessageType.SOS, ResiliaMessageType.INCIDENT -> OfflineResourceKind.EMERGENCY
        else -> OfflineResourceKind.P2P_MESSAGES
    })
}
