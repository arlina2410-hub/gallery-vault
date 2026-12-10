package com.example.gallerypoc.core.model

/**
 * Provider-neutral failure. [code] and [message] are the provider's raw values; [kind] says
 * where the failure came from. Callers must sanitize [message] before logging it (PRD §9.2).
 */
data class ProviderError(
    val code: Int?,
    val message: String,
    val kind: ProviderErrorKind,
)

enum class ProviderErrorKind {
    /** Remote API error; [ProviderError.code] is the provider's numeric code. */
    API,

    /** Authorization state left Ready (PRD §8.1). */
    AUTHORIZATION,

    /** Network failure without a usable response. */
    NETWORK,

    /** Request or call deadline exceeded. */
    TIMEOUT,

    /** Local staging/copy failure. */
    STAGING_IO,

    /** Local staging failure caused by no free space. */
    DISK_FULL,

    /** Anything the provider cannot attribute. */
    UNKNOWN,
}
