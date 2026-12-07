package com.example.happywifehappylifeapp.messaging

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

object MessageDispatcher {

    /**
     * Opens the device's default Messages / SMS / MMS app pre-populated with the recipient,
     * custom message text, and optional matched photo attachment.
     */
    suspend fun openSmsOrMmsComposer(
        context: Context,
        phoneNumber: String,
        body: String,
        photoUriString: String?
    ): Result<String> {
        return try {
            val cleanPhone = phoneNumber.trim()
            val shareablePhotoUri = photoUriString?.let { resolveShareablePhotoUri(context, it) }

            val intent = if (shareablePhotoUri != null) {
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/*"
                    putExtra(Intent.EXTRA_STREAM, shareablePhotoUri)
                    putExtra(Intent.EXTRA_TEXT, body)
                    putExtra("sms_body", body)
                    if (cleanPhone.isNotBlank()) {
                        putExtra("address", cleanPhone)
                    }
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                val smsUri = Uri.parse("smsto:${Uri.encode(cleanPhone)}")
                Intent(Intent.ACTION_SENDTO, smsUri).apply {
                    putExtra("sms_body", body)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }

            val chooser = if (shareablePhotoUri != null) {
                Intent.createChooser(intent, "Send sweet message with photo").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                intent
            }

            context.startActivity(chooser)
            Result.success(
                if (shareablePhotoUri != null) {
                    "Opened messaging chooser with your custom message & matched photo."
                } else {
                    "Opened Messages app ready to send."
                }
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Sends a direct SMS via SmsManager when SEND_SMS permission is granted and recipient phone is set.
     */
    fun sendDirectSms(
        context: Context,
        phoneNumber: String,
        body: String
    ): Result<String> {
        val cleanPhone = phoneNumber.trim()
        if (cleanPhone.isBlank()) {
            return Result.failure(IllegalArgumentException("Add your partner's phone number in Profile first."))
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return Result.failure(SecurityException("SEND_SMS permission is not granted."))
        }

        return try {
            val smsManager = context.getSystemService(SmsManager::class.java)
                ?: return Result.failure(IllegalStateException("SMS service unavailable on this device."))
            val parts = smsManager.divideMessage(body)
            if (parts.size > 1) {
                smsManager.sendMultipartTextMessage(cleanPhone, null, parts, null, null)
            } else {
                smsManager.sendTextMessage(cleanPhone, null, body, null, null)
            }
            Result.success("SMS sent directly to $cleanPhone!")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun resolveShareablePhotoUri(context: Context, uriString: String): Uri? =
        withContext(Dispatchers.IO) {
            try {
                val parsed = Uri.parse(uriString)
                val authority = "${context.packageName}.fileprovider"
                when (parsed.scheme?.lowercase()) {
                    "file" -> {
                        val file = File(parsed.path ?: return@withContext null)
                        if (file.exists()) {
                            FileProvider.getUriForFile(context, authority, file)
                        } else {
                            null
                        }
                    }
                    "content" -> parsed
                    "http", "https" -> {
                        val cacheDir = File(context.cacheDir, "shared_photos").apply { mkdirs() }
                        val outFile = File(cacheDir, "share_${System.currentTimeMillis()}.jpg")
                        URL(uriString).openStream().use { input ->
                            outFile.outputStream().use { output -> input.copyTo(output) }
                        }
                        FileProvider.getUriForFile(context, authority, outFile)
                    }
                    else -> null
                }
            } catch (_: Exception) {
                null
            }
        }
}
