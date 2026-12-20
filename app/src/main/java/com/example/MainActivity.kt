package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.ui.MannyChatViewModel
import com.example.ui.components.ErrorBanner
import com.example.ui.components.MannyAssistantMessage
import com.example.ui.components.MannyAttachmentSheet
import com.example.ui.components.MannyHistoryDrawer
import com.example.ui.components.MannyInputBar
import com.example.ui.components.MannyMindAndBehaviorSheet
import com.example.ui.components.MannyModelPickerSheet
import com.example.ui.components.MannyOfflineVaultSheet
import com.example.ui.components.MannyTelegramSheet
import com.example.ui.components.MannyTopBar
import com.example.ui.components.MannyWelcomeView
import com.example.ui.components.OfflineMatchesBanner
import com.example.ui.components.ThinkingIndicatorRow
import com.example.ui.components.UserMessageBubble
import com.example.ui.components.WinterSnowfallOverlay
import com.example.ui.theme.MannyGptTheme
import com.example.util.MannyTtsController
import com.example.util.MannyVoiceController
import java.io.File
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or ViewModel creation.
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            MannyGptApp()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureAppCheck(this, intent)
    }
}

@Composable
fun MannyGptApp(
    viewModel: MannyChatViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    DisposableEffect(uiState.isDarkTheme) {
        val activity = context as? ComponentActivity
        if (activity != null) {
            val style = if (uiState.isDarkTheme) {
                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT
                )
            }
            activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        }
        onDispose {}
    }

    MannyGptTheme(darkTheme = uiState.isDarkTheme) {
        MannyChatContent(viewModel = viewModel)
    }
}

@Composable
private fun MannyChatContent(
    viewModel: MannyChatViewModel
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val telegramState by viewModel.telegramState.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()

    val dismissKeyboardAndFocus: () -> Unit = {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }

    LaunchedEffect(drawerState.targetValue) {
        if (drawerState.targetValue == DrawerValue.Closed) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    var inputText by rememberSaveable { mutableStateOf("") }
    var showModelPicker by rememberSaveable { mutableStateOf(false) }
    var showAttachSheet by rememberSaveable { mutableStateOf(false) }
    var showMindSheet by rememberSaveable { mutableStateOf(false) }
    var showOfflineVault by rememberSaveable { mutableStateOf(false) }
    var showTelegramSheet by rememberSaveable { mutableStateOf(false) }
    var fullscreenBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var fullscreenVideoPath by remember { mutableStateOf<String?>(null) }

    val copiedMessage = stringResource(R.string.copied_toast)
    val savedOfflineMessage = stringResource(R.string.saved_offline_toast)
    val shareTitle = stringResource(R.string.share_chooser_title)
    val micPermissionNeeded = stringResource(R.string.mic_permission_needed)
    val speechUnavailable = stringResource(R.string.speech_unavailable)

    val ttsController = remember { MannyTtsController(context) }
    val speakingMessageId by ttsController.speakingMessageId.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        onDispose { ttsController.shutdown() }
    }

    val voiceController = remember {
        MannyVoiceController(
            context = context,
            onPartialText = { partial -> inputText = partial },
            onFinalText = { finalText -> inputText = finalText },
            onError = {
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(speechUnavailable)
                }
            }
        )
    }
    val isListening by voiceController.isListening.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        onDispose { voiceController.stopListening() }
    }

    val speechFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            .orEmpty()
        if (spoken.isNotBlank()) {
            inputText = spoken
        }
    }

    val startVoiceInput: () -> Unit = {
        if (voiceController.isAvailable()) {
            voiceController.startListening()
        } else {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                speechFallbackLauncher.launch(intent)
            } else {
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(speechUnavailable)
                }
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceInput()
        } else {
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(micPermissionNeeded)
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.attachImageUri(uri)
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.attachVideoUri(uri)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            viewModel.attachCameraBitmap(bitmap)
        }
    }

    val documentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.attachDocumentUri(uri)
        }
    }

    val onCopyText: (String) -> Unit = { textToCopy ->
        clipboardManager.setText(AnnotatedString(textToCopy))
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(copiedMessage)
        }
    }

    val onSaveOffline: (String) -> Unit = { textToSave ->
        viewModel.saveAnswerOffline(textToSave)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(savedOfflineMessage)
        }
    }

    val onShareText: (String) -> Unit = { textToShare ->
        dismissKeyboardAndFocus()
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, textToShare)
            type = "text/plain"
        }
        context.startActivity(Intent.createChooser(sendIntent, shareTitle))
    }

    val latestModelMessageId = remember(uiState.messages) {
        uiState.messages.lastOrNull { it.role == "model" }?.id
    }

    LaunchedEffect(uiState.messages.size, uiState.isLoading) {
        val totalItems = uiState.messages.size +
            (if (uiState.isLoading || uiState.streamingText.isNotEmpty()) 1 else 0)
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    val isStreamingActive = uiState.streamingText.isNotEmpty()
    LaunchedEffect(isStreamingActive) {
        if (!isStreamingActive) return@LaunchedEffect
        snapshotFlow { uiState.streamingText.length }
            .collect {
                val totalItems = uiState.messages.size + 1
                if (totalItems > 0) {
                    listState.scrollToItem(totalItems - 1)
                }
                delay(140L)
            }
    }

    val bgColor = MaterialTheme.colorScheme.background

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val hasCmd = keyEvent.isCtrlPressed || keyEvent.isMetaPressed
                when {
                    hasCmd && keyEvent.key == Key.N -> {
                        dismissKeyboardAndFocus()
                        ttsController.stop()
                        voiceController.stopListening()
                        viewModel.startNewChat()
                        true
                    }
                    hasCmd && keyEvent.key == Key.T -> {
                        dismissKeyboardAndFocus()
                        showTelegramSheet = true
                        true
                    }
                    hasCmd && keyEvent.key == Key.M -> {
                        dismissKeyboardAndFocus()
                        showMindSheet = true
                        true
                    }
                    hasCmd && keyEvent.key == Key.D -> {
                        viewModel.toggleTheme()
                        true
                    }
                    keyEvent.key == Key.Escape -> {
                        when {
                            fullscreenVideoPath != null -> {
                                fullscreenVideoPath = null
                                true
                            }
                            fullscreenBitmap != null -> {
                                fullscreenBitmap = null
                                true
                            }
                            showModelPicker -> {
                                showModelPicker = false
                                true
                            }
                            showAttachSheet -> {
                                showAttachSheet = false
                                true
                            }
                            showMindSheet -> {
                                showMindSheet = false
                                true
                            }
                            showOfflineVault -> {
                                showOfflineVault = false
                                true
                            }
                            showTelegramSheet -> {
                                showTelegramSheet = false
                                true
                            }
                            drawerState.isOpen -> {
                                scope.launch { drawerState.close() }
                                true
                            }
                            uiState.isGenerating -> {
                                viewModel.stopGeneration()
                                true
                            }
                            else -> false
                        }
                    }
                    else -> false
                }
            }
    ) {
        val isDesktopWide = maxWidth >= 840.dp
        val readingMaxWidth = if (isDesktopWide) 860.dp else 720.dp

        val drawerContent: @Composable () -> Unit = {
            MannyHistoryDrawer(
                sessions = uiState.sessions,
                currentSessionId = uiState.currentSessionId,
                savedAnswersCount = uiState.savedAnswers.size,
                isOnline = uiState.isOnline,
                isDarkTheme = uiState.isDarkTheme,
                isTelegramActive = telegramState.isConnected && telegramState.isAutoReplyEnabled,
                isPermanent = isDesktopWide,
                onOpenMindSheet = {
                    dismissKeyboardAndFocus()
                    if (!isDesktopWide) scope.launch { drawerState.close() }
                    showMindSheet = true
                },
                onOpenOfflineVault = {
                    dismissKeyboardAndFocus()
                    if (!isDesktopWide) scope.launch { drawerState.close() }
                    showOfflineVault = true
                },
                onOpenTelegramSheet = {
                    dismissKeyboardAndFocus()
                    if (!isDesktopWide) scope.launch { drawerState.close() }
                    showTelegramSheet = true
                },
                onToggleTheme = { viewModel.toggleTheme() },
                onNewChat = {
                    dismissKeyboardAndFocus()
                    ttsController.stop()
                    voiceController.stopListening()
                    viewModel.startNewChat()
                    if (!isDesktopWide) scope.launch { drawerState.close() }
                },
                onSelectSession = { sessionId ->
                    dismissKeyboardAndFocus()
                    ttsController.stop()
                    voiceController.stopListening()
                    viewModel.selectSession(sessionId)
                    if (!isDesktopWide) scope.launch { drawerState.close() }
                },
                onDeleteSession = { sessionId ->
                    viewModel.deleteSession(sessionId)
                }
            )
        }

        val mainScaffoldContent: @Composable () -> Unit = {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = bgColor,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.imePadding().navigationBarsPadding()
                )
            },
            topBar = {
                MannyTopBar(
                    wisdomMode = uiState.wisdomMode,
                    isOnline = uiState.isOnline,
                    isTelegramActive = telegramState.isConnected && telegramState.isAutoReplyEnabled,
                    showMenuButton = !isDesktopWide,
                    onOpenModelPicker = {
                        dismissKeyboardAndFocus()
                        showModelPicker = true
                    },
                    onOpenMindSheet = {
                        dismissKeyboardAndFocus()
                        showMindSheet = true
                    },
                    onOpenTelegramSheet = {
                        dismissKeyboardAndFocus()
                        showTelegramSheet = true
                    },
                    onOpenDrawer = {
                        dismissKeyboardAndFocus()
                        scope.launch { drawerState.open() }
                    },
                    onNewChat = {
                        dismissKeyboardAndFocus()
                        ttsController.stop()
                        voiceController.stopListening()
                        viewModel.startNewChat()
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding()
                    .imePadding(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    WinterSnowfallOverlay(
                        flakeColor = MaterialTheme.colorScheme.secondary
                    )

                    if (uiState.messages.isEmpty() && !uiState.isGenerating) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.Center
                        ) {
                            MannyWelcomeView(
                                onStarterClick = { starterPrompt ->
                                    viewModel.sendMessage(starterPrompt)
                                }
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = readingMaxWidth),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(22.dp)
                        ) {
                            itemsIndexed(
                                items = uiState.messages,
                                key = { _, item -> item.id },
                                contentType = { _, item -> item.role }
                            ) { _, msg ->
                                if (msg.role == "user") {
                                    UserMessageBubble(
                                        message = msg,
                                        isDarkTheme = uiState.isDarkTheme,
                                        onEditPrompt = { editable ->
                                            ttsController.stop()
                                            inputText = viewModel.prepareEditMessage(editable)
                                        },
                                        onImageClick = { bmp ->
                                            dismissKeyboardAndFocus()
                                            fullscreenBitmap = bmp
                                        },
                                        onVideoClick = { path ->
                                            dismissKeyboardAndFocus()
                                            fullscreenVideoPath = path
                                        }
                                    )
                                } else {
                                    MannyAssistantMessage(
                                        messageId = msg.id,
                                        text = msg.text,
                                        sourceLabel = msg.sourceLabel,
                                        isStreaming = false,
                                        isLatestModelMessage = msg.id == latestModelMessageId && !uiState.isGenerating,
                                        isSpeaking = speakingMessageId == msg.id,
                                        onSpeakToggle = { id, content ->
                                            ttsController.toggleSpeak(id, content)
                                        },
                                        onCopy = onCopyText,
                                        onShare = onShareText,
                                        onSaveOffline = onSaveOffline,
                                        onRegenerate = {
                                            ttsController.stop()
                                            viewModel.regenerateLastResponse()
                                        },
                                        onFollowUpClick = { followUp ->
                                            ttsController.stop()
                                            viewModel.sendMessage(followUp)
                                        }
                                    )
                                }
                            }

                            if (uiState.isLoading) {
                                item(key = "thinking_indicator") {
                                    ThinkingIndicatorRow()
                                }
                            } else if (uiState.streamingText.isNotEmpty()) {
                                item(key = "streaming_message") {
                                    MannyAssistantMessage(
                                        messageId = "streaming",
                                        text = uiState.streamingText,
                                        sourceLabel = null,
                                        isStreaming = true,
                                        isLatestModelMessage = false,
                                        isSpeaking = false,
                                        onSpeakToggle = { _, _ -> },
                                        onCopy = onCopyText,
                                        onShare = onShareText,
                                        onSaveOffline = {},
                                        onRegenerate = {},
                                        onFollowUpClick = {}
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = uiState.infoBanner != null,
                    enter = fadeIn() + expandVertically(spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)),
                    exit = fadeOut() + shrinkVertically(spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow))
                ) {
                    uiState.infoBanner?.let { banner ->
                        OfflineMatchesBanner(
                            infoMessage = banner,
                            matches = uiState.offlineMatches,
                            onCopy = onCopyText,
                            onDismiss = { viewModel.dismissInfoBanner() },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = uiState.errorMessage != null,
                    enter = fadeIn() + expandVertically(spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)),
                    exit = fadeOut() + shrinkVertically(spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow))
                ) {
                    uiState.errorMessage?.let { errorMsg ->
                        ErrorBanner(
                            message = errorMsg,
                            canRetry = uiState.lastFailedPrompt != null,
                            onRetry = { viewModel.retryLastPrompt() },
                            onDismiss = { viewModel.dismissError() },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                }

                MannyInputBar(
                    inputText = inputText,
                    onInputTextChange = { inputText = it },
                    wisdomMode = uiState.wisdomMode,
                    behaviorStyle = uiState.behaviorStyle,
                    onOpenModelPicker = {
                        dismissKeyboardAndFocus()
                        showModelPicker = true
                    },
                    onOpenMindSheet = {
                        dismissKeyboardAndFocus()
                        showMindSheet = true
                    },
                    attachedImageBitmap = uiState.attachedImageBitmap,
                    attachedFile = uiState.attachedFile,
                    attachedVideo = uiState.attachedVideo,
                    onAttachClick = {
                        dismissKeyboardAndFocus()
                        showAttachSheet = true
                    },
                    onClearAttachment = { viewModel.clearAttachment() },
                    isListening = isListening,
                    onVoiceClick = {
                        dismissKeyboardAndFocus()
                        if (isListening) {
                            voiceController.stopListening()
                        } else {
                            val hasMic = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasMic) {
                                startVoiceInput()
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    isGenerating = uiState.isGenerating,
                    onSendClick = {
                        ttsController.stop()
                        voiceController.stopListening()
                        val outgoing = inputText
                        inputText = ""
                        dismissKeyboardAndFocus()
                        viewModel.sendMessage(outgoing)
                    },
                    onStopClick = { viewModel.stopGeneration() },
                    isDesktopWide = isDesktopWide,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
        }

        if (isDesktopWide) {
            PermanentNavigationDrawer(
                drawerContent = drawerContent
            ) {
                mainScaffoldContent()
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = drawerContent
            ) {
                mainScaffoldContent()
            }
        }
    }

    if (showModelPicker) {
        MannyModelPickerSheet(
            currentMode = uiState.wisdomMode,
            onSelectMode = { viewModel.setWisdomMode(it) },
            onDismiss = { showModelPicker = false }
        )
    }

    if (showAttachSheet) {
        MannyAttachmentSheet(
            onPickGallery = {
                dismissKeyboardAndFocus()
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onPickVideo = {
                dismissKeyboardAndFocus()
                videoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                )
            },
            onTakePhoto = {
                dismissKeyboardAndFocus()
                cameraLauncher.launch(null)
            },
            onPickDocument = {
                dismissKeyboardAndFocus()
                documentLauncher.launch(
                    arrayOf(
                        "application/pdf",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "application/msword",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        "application/vnd.ms-excel",
                        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                        "application/vnd.ms-powerpoint",
                        "text/plain",
                        "text/csv",
                        "application/json",
                        "text/*"
                    )
                )
            },
            onDismiss = { showAttachSheet = false }
        )
    }

    if (showMindSheet) {
        MannyMindAndBehaviorSheet(
            currentBehavior = uiState.behaviorStyle,
            onSelectBehavior = { viewModel.setBehaviorStyle(it) },
            cognitiveProfile = uiState.cognitiveProfile,
            memoryNotes = uiState.memoryNotes,
            onToggleAutoLearn = { viewModel.toggleAutoLearnThinking() },
            onAddMemoryNote = { viewModel.addCustomMemoryNote(it) },
            onDeleteMemoryNote = { viewModel.deleteMemoryNote(it) },
            onResetMemory = { viewModel.resetCognitiveMemory() },
            isOnline = uiState.isOnline,
            offlineRoutingMode = uiState.offlineRoutingMode,
            onSelectRoutingMode = { viewModel.setOfflineRoutingMode(it) },
            onDeviceStatus = uiState.onDeviceStatus,
            onDeviceDownloadProgress = uiState.onDeviceDownloadProgress,
            onDownloadNano = { viewModel.downloadOnDeviceModel() },
            onDismiss = { showMindSheet = false }
        )
    }

    if (showOfflineVault) {
        MannyOfflineVaultSheet(
            savedAnswers = uiState.savedAnswers,
            onCopy = onCopyText,
            onDelete = { viewModel.deleteSavedAnswer(it) },
            onDismiss = { showOfflineVault = false }
        )
    }

    if (showTelegramSheet) {
        MannyTelegramSheet(
            state = telegramState,
            onConnect = { viewModel.connectTelegram(it) },
            onDisconnect = { viewModel.disconnectTelegram() },
            onToggleAutoReply = { viewModel.setTelegramAutoReplyEnabled(it) },
            onSaveDefaultInstruction = { viewModel.updateTelegramDefaultInstruction(it) },
            onCheckNow = { viewModel.checkTelegramNow() },
            onSaveRule = { existingId, target, name, instruction, chatId, enabled ->
                viewModel.saveTelegramRule(existingId, target, name, instruction, chatId, enabled)
            },
            onToggleRule = { viewModel.toggleTelegramRuleEnabled(it) },
            onDeleteRule = { viewModel.deleteTelegramRule(it) },
            onClearBanner = { viewModel.clearTelegramBanner() },
            onDismiss = { showTelegramSheet = false }
        )
    }

    fullscreenVideoPath?.let { path ->
        Dialog(
            onDismissRequest = { fullscreenVideoPath = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            val controller = MediaController(ctx)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                            setVideoURI(Uri.fromFile(File(path)))
                            setOnPreparedListener { mp ->
                                mp.isLooping = false
                                start()
                            }
                        }
                    },
                    onRelease = { view ->
                        runCatching { view.stopPlayback() }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(16.dp)
                ) {
                    IconButton(
                        onClick = { fullscreenVideoPath = null },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("fullscreen_video_close")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.close_viewer_desc),
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }

    fullscreenBitmap?.let { bmp ->
        Dialog(
            onDismissRequest = { fullscreenBitmap = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.92f))
                    .clickable { fullscreenBitmap = null },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = stringResource(R.string.attached_image_desc),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentScale = ContentScale.Fit
                )
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.6f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(16.dp)
                ) {
                    IconButton(
                        onClick = { fullscreenBitmap = null },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("fullscreen_image_close")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.close_viewer_desc),
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}
