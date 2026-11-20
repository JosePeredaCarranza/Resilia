package com.resilia.app.core.p2p.model

enum class SignatureVerification {
    UNVERIFIED,
    UNVERIFIED_KEY,
    INVALID_SIGNATURE,
    VERIFIED,

    /** Firma verificada y emisor autorizado para el tipo y el alcance del mensaje. */
    VERIFIED_AUTHORIZED
}
