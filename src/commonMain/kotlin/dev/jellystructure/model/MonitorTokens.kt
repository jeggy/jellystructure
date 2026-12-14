package dev.jellystructure.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * DEB-8533 (FR-1) — a monitor token as Settings ▸ API keys lists it. The id is the row's handle for *Revoke*; **no hash and no
 * plaintext** is ever here. Times are epoch seconds.
 */
@Serializable
data class MonitorTokenSummary(
    val id: String,
    val name: String,
    @SerialName("created_at") val createdAt: Long,
    @SerialName("created_by") val createdBy: String,
    @SerialName("last_used_at") val lastUsedAt: Long? = null,
)

/** `POST /api/settings/monitor-tokens` → 201. [token] is the plaintext `jsm_…`, in this response and nowhere else, ever. */
@Serializable
data class MonitorTokenIssued(val token: String, @SerialName("monitor_token") val monitorToken: MonitorTokenSummary)

@Serializable
data class CreateMonitorTokenRequest(val name: String)
