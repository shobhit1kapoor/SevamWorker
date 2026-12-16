package com.sevam.customer.notifications

import android.util.Base64
import org.json.JSONObject

// The JWT is already stored by Auth; its subject is used only to suppress mismatched alerts.
internal fun pushMatchesSession(accessToken: String?, refreshToken: String?, recipient: String?): Boolean {
    if (accessToken.isNullOrBlank() || refreshToken.isNullOrBlank() || recipient.isNullOrBlank()) return false
    val subject = runCatching {
        val parts = accessToken.split('.')
        if (parts.size != 3) return@runCatching null
        val payload = Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        JSONObject(String(payload, Charsets.UTF_8)).optString("sub").takeIf { it.isNotBlank() }
    }.getOrNull()
    return subject != null && subject == recipient
}
