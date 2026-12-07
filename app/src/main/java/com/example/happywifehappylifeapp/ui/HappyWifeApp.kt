package com.example.happywifehappylifeapp.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.example.happywifehappylifeapp.data.model.InsightSource
import com.example.happywifehappylifeapp.ui.screens.HomeScreen
import com.example.happywifehappylifeapp.ui.screens.MemoriesScreen
import com.example.happywifehappylifeapp.ui.screens.ProfileScreen
import com.example.happywifehappylifeapp.ui.screens.ScheduleScreen
import com.example.happywifehappylifeapp.ui.screens.SocialWebReaderDialog

private enum class AppTab(val label: String, val icon: ImageVector) {
    CRAFT("Craft", Icons.Default.AutoAwesome),
    MEMORIES("Memories", Icons.Default.PhotoLibrary),
    SCHEDULE("Schedule", Icons.Default.Schedule),
    PROFILE("Profile", Icons.Default.Person)
}

@Composable
fun HappyWifeApp(
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    val state by viewModel.appState.collectAsState()
    val selectedTone by viewModel.selectedTone.collectAsState()
    val includePhoto by viewModel.includePhoto.collectAsState()
    val activeDraft by viewModel.activeDraft.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()
    val banner by viewModel.statusBanner.collectAsState()
    val webReaderRequest by viewModel.webReaderRequest.collectAsState()

    var currentTab by remember { mutableStateOf(AppTab.CRAFT) }
    var pendingScreenshotSource by remember { mutableStateOf(InsightSource.FACEBOOK) }
    val snackbarHostState = remember { SnackbarHostState() }

    var hasNotificationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    var hasSmsPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.SEND_SMS
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
    }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasSmsPermission = granted
    }

    val mediaScanPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val hasImages = results[Manifest.permission.READ_MEDIA_IMAGES] == true ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                results[Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED] == true)
        if (hasImages) {
            viewModel.scanDevicePhotos()
        }
    }

    val googlePhotosPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importPickedPhotos(uris)
        }
    }

    val socialScreenshotPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importSocialScreenshot(uri, pendingScreenshotSource)
        }
    }

    LaunchedEffect(banner) {
        val current = banner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(current.message)
        viewModel.dismissBanner()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(snackbarData = data)
            }
        },
        bottomBar = {
            NavigationBar {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = { currentTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentTab) {
                AppTab.CRAFT -> HomeScreen(
                    state = state,
                    selectedTone = selectedTone,
                    includePhoto = includePhoto,
                    activeDraft = activeDraft,
                    isBusy = isBusy,
                    onSelectTone = viewModel::setTone,
                    onToggleIncludePhoto = viewModel::setIncludePhoto,
                    onGenerateMessage = { viewModel.generateCustomMessage() },
                    onUpdateDraftBody = viewModel::updateDraftBody,
                    onClearDraftPhoto = viewModel::clearDraftPhoto,
                    onSendViaComposer = viewModel::sendDraftViaComposer,
                    onSendDirectSms = { msg ->
                        if (hasSmsPermission) {
                            viewModel.sendDraftDirectSms(msg)
                        } else {
                            smsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
                        }
                    },
                    onSelectMessage = viewModel::selectMessageAsDraft,
                    onDeleteMessage = viewModel::deleteMessage,
                    onNavigateToProfile = { currentTab = AppTab.PROFILE },
                    onNavigateToMemories = { currentTab = AppTab.MEMORIES },
                    onLoadSampleDemo = viewModel::loadSampleDemo
                )

                AppTab.MEMORIES -> MemoriesScreen(
                    state = state,
                    isBusy = isBusy,
                    onPickGooglePhotos = {
                        googlePhotosPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onScanDevicePhotos = {
                        val perms = buildList {
                            add(Manifest.permission.READ_MEDIA_IMAGES)
                            add(Manifest.permission.ACCESS_MEDIA_LOCATION)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                            }
                        }.toTypedArray()

                        val alreadyGranted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.READ_MEDIA_IMAGES
                        ) == PackageManager.PERMISSION_GRANTED ||
                            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                                ) == PackageManager.PERMISSION_GRANTED)

                        if (alreadyGranted) {
                            viewModel.scanDevicePhotos()
                        } else {
                            mediaScanPermissionLauncher.launch(perms)
                        }
                    },
                    onSyncGooglePhotosCloud = viewModel::syncGooglePhotosCloud,
                    onOpenFacebookReader = viewModel::syncFacebook,
                    onOpenLinkedInReader = viewModel::syncLinkedIn,
                    onPickSocialScreenshot = { source ->
                        pendingScreenshotSource = source
                        socialScreenshotPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onAddManualInsight = viewModel::addManualInsight,
                    onReanalyzeInsight = viewModel::reanalyzeInsightWithAi,
                    onTogglePin = viewModel::togglePinInsight,
                    onDeleteInsight = viewModel::deleteInsight,
                    onCraftFromSource = { source ->
                        currentTab = AppTab.CRAFT
                        viewModel.generateCustomMessage(preferredSource = source)
                    },
                    onLoadSampleDemo = viewModel::loadSampleDemo
                )

                AppTab.SCHEDULE -> ScheduleScreen(
                    state = state,
                    hasNotificationPermission = hasNotificationPermission,
                    hasSmsPermission = hasSmsPermission,
                    onRequestNotificationPermission = {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    },
                    onRequestSmsPermission = {
                        smsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
                    },
                    onToggleSchedule = viewModel::toggleScheduleEnabled,
                    onUpsertSchedule = viewModel::upsertSchedule,
                    onDeleteSchedule = viewModel::deleteSchedule,
                    onTriggerTestNow = { schedule ->
                        if (!hasNotificationPermission) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        viewModel.triggerScheduleTestNow(schedule)
                    }
                )

                AppTab.PROFILE -> ProfileScreen(
                    profile = state.profile,
                    settings = state.settings,
                    isBusy = isBusy,
                    onSave = viewModel::saveProfileAndSettings,
                    onTestGeminiKey = viewModel::testGeminiApiKey,
                    onLoadSampleDemo = viewModel::loadSampleDemo
                )
            }
        }
    }

    val activeWebReader = webReaderRequest
    if (activeWebReader != null) {
        SocialWebReaderDialog(
            source = activeWebReader.source,
            initialUrl = activeWebReader.url,
            onDismiss = viewModel::closeWebReader,
            onCapturedPageText = { text, src ->
                viewModel.ingestSharedSocialText(text, src)
            }
        )
    }
}
