package com.resilia.app.data.auth

internal class MemorySessionStore(var state: SessionState = SessionState()) : SessionStore {
    var failWrites = false

    override suspend fun read(): SessionState = state

    override suspend fun write(state: SessionState) {
        if (failWrites) throw SessionStorageException(java.io.IOException("Fallo de escritura de prueba"))
        this.state = state
    }
}
