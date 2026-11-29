package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URLEncoder

object WhatsAppHelper {

    fun sendMessage(context: Context, message: String, phoneE164: String? = null) {
        val encoded = URLEncoder.encode(message, "UTF-8")
        val cleanPhone = phoneE164?.replace(Regex("[^0-9]"), "")?.takeIf { it.isNotBlank() }
        val url = if (cleanPhone != null) {
            "https://wa.me/$cleanPhone?text=$encoded"
        } else {
            "https://wa.me/?text=$encoded"
        }
        val waIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        try {
            context.startActivity(waIntent)
        } catch (_: Exception) {
            // Graceful fallback to standard Share Sheet when WhatsApp is unavailable
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, message)
            }
            context.startActivity(Intent.createChooser(share, "Share JAB Staff Notice"))
        }
    }
}
