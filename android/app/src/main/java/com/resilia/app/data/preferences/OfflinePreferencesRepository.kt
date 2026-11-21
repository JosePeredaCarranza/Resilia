package com.resilia.app.data.preferences

import android.content.Context
import android.content.SharedPreferences
import com.resilia.app.ui.offline.OfflineResourceKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

interface OfflinePreferencesStore {
    val enabledResources: StateFlow<Set<OfflineResourceKind>>
    fun isResourceEnabled(kind: OfflineResourceKind): Boolean
    fun setResourceEnabled(kind: OfflineResourceKind, enabled: Boolean)
}

class OfflinePreferencesRepository(
    private val prefs: SharedPreferences
) : OfflinePreferencesStore {

    constructor(context: Context) : this(
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    private val _enabledResources = MutableStateFlow(loadInitialSet())
    override val enabledResources: StateFlow<Set<OfflineResourceKind>> = _enabledResources.asStateFlow()

    override fun isResourceEnabled(kind: OfflineResourceKind): Boolean =
        kind in _enabledResources.value

    override fun setResourceEnabled(kind: OfflineResourceKind, enabled: Boolean) {
        prefs.edit().putBoolean(keyFor(kind), enabled).apply()
        _enabledResources.update { current ->
            if (enabled) current + kind else current - kind
        }
    }

    private fun loadInitialSet(): Set<OfflineResourceKind> =
        OfflineResourceKind.entries.filter { kind ->
            prefs.getBoolean(keyFor(kind), defaultEnabled(kind))
        }.toSet()

    private fun keyFor(kind: OfflineResourceKind): String = "resource_enabled_${kind.name.lowercase()}"

    private fun defaultEnabled(kind: OfflineResourceKind): Boolean = when (kind) {
        OfflineResourceKind.EMERGENCY,
        OfflineResourceKind.P2P_MESSAGES -> true
        OfflineResourceKind.NOTICES -> true
    }

    companion object {
        private const val PREFS_NAME = "resilia_offline_preferences"
    }
}