package com.example.happywifehappylifeapp

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.happywifehappylifeapp.ui.HappyWifeApp
import com.example.happywifehappylifeapp.ui.MainViewModel
import com.example.happywifehappylifeapp.ui.theme.HappyWifeHappyLifeAppTheme
import com.example.happywifehappylifeapp.worker.NotificationHelper

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)
        setContent {
            HappyWifeHappyLifeAppTheme {
                HappyWifeApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshFromDisk()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        val notifMessageId = intent.getStringExtra(NotificationHelper.EXTRA_MESSAGE_ID)
        if (!notifMessageId.isNullOrBlank()) {
            viewModel.refreshFromDisk(highlightMessageId = notifMessageId)
            return
        }

        if (intent.action == Intent.ACTION_SEND) {
            val mimeType = intent.type.orEmpty()
            when {
                mimeType.startsWith("text/") -> {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                    if (!sharedText.isNullOrBlank()) {
                        viewModel.ingestSharedSocialText(sharedText)
                    }
                }
                mimeType.startsWith("image/") -> {
                    val imageUri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    if (imageUri != null) {
                        viewModel.importPickedPhotos(listOf(imageUri))
                    }
                }
            }
        }
    }
}
