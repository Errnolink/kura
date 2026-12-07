package com.kura.sorter.ui

import android.app.Activity
import android.view.View
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import coil.compose.AsyncImage
import com.kura.sorter.data.db.ImageStatus
import com.kura.sorter.data.db.IndexedImage
import com.kura.sorter.data.db.TargetBucket
import com.kura.sorter.data.db.UiVariant
import com.kura.sorter.data.db.isHiddenThumb
import com.kura.sorter.ui.activity.ActivityScreen
import com.kura.sorter.ui.common.BottomNavWithFloatingScan
import com.kura.sorter.ui.library.LibraryScreen
import com.kura.sorter.ui.library.NewBucketDialog
import com.kura.sorter.ui.masonry.FolderMasonryScreen
import com.kura.sorter.ui.review.ReviewScreen
import com.kura.sorter.ui.review.ReviewStartMode
import com.kura.sorter.ui.scan.ThermalCard
import com.kura.sorter.ui.settings.SettingsSheet
import com.kura.sorter.ui.theme.LocalKuraColors
import com.kura.sorter.ui.theme.NavyDeep
import com.kura.sorter.ui.theme.displayName
import com.kura.sorter.ui.variants.blend.BlendHomeScreen
import com.kura.sorter.ui.variants.blend.BlendReviewScreen
import com.kura.sorter.ui.variants.journal.JournalCollectionsScreen
import com.kura.sorter.ui.variants.journal.JournalQuestionsScreen
import com.kura.sorter.ui.variants.journal.JournalTodayScreen
import com.kura.sorter.ui.variants.pulse.PulseOverviewScreen
import com.kura.sorter.ui.variants.pulse.PulseReviewScreen
import com.kura.sorter.ui.variants.shelf.ShelfHomeScreen
import com.kura.sorter.ui.viewer.ImageViewerScreen
import kotlinx.coroutines.CancellationException
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class MainTab { LIBRARY, REVIEW, ACTIVITY }

private data class MasonryOverlayState(
    val title: String,
    val isTrash: Boolean,
    val bucketKey: String?,
    val searchQuery: String?,
    val isSensitive: Boolean
)

private val BlobColours = listOf(
    Color(0xFF7DADF9), Color(0xFF5FD8C4), Color(0xFFC4A5F0), Color(0xFFFFB870)
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
fun KuraApp(vm: KuraViewModel) {
    val ctx = LocalContext.current
    val buckets by vm.targetBuckets.collectAsState()
    val watchedFolders by vm.watchedFolders.collectAsState()
    val images by vm.images.collectAsState()
    val userLabels by vm.userLabels.collectAsState()
    val moveHistory by vm.moveHistory.collectAsState()
    val settings by vm.settings.collectAsState()
    val duplicates by vm.duplicates.collectAsState()
    val ecchiUnlocked by vm.ecchiUnlocked.collectAsState()
    val health by vm.health.collectAsState()
    val snackPair by vm.snackbarMessage.collectAsState()

    var currentTab by remember { mutableStateOf(MainTab.LIBRARY) }
    var openedBucket by remember { mutableStateOf<TargetBucket?>(null) }
    var openedTrash by remember { mutableStateOf(false) }
    var searchFilter by remember { mutableStateOf<String?>(null) }
    var showSearchDialog by remember { mutableStateOf(false) }
    var showScanSheet by remember { mutableStateOf(false) }
    LaunchedEffect(settings.isScanning) {
        if (!settings.isScanning) showScanSheet = false
    }
    var viewerImage by remember { mutableStateOf<IndexedImage?>(null) }
    var viewerQueue by remember { mutableStateOf<List<IndexedImage>>(emptyList()) }
    val lockedBucketKeys = remember(buckets) { buckets.filter { it.isLocked }.map { it.key }.toSet() }
    fun canShow(img: IndexedImage): Boolean =
        ecchiUnlocked || (img.bucketKey !in lockedBucketKeys && img.proposedBucket !in lockedBucketKeys)
    val openViewer: (IndexedImage, List<IndexedImage>) -> Unit = { img, list ->
        if (canShow(img)) {
            viewerQueue = list.filter { canShow(it) }
            viewerImage = img
        }
    }
    fun leaveViewerImage(current: IndexedImage) {
        val i = viewerQueue.indexOfFirst { it.path == current.path }
        if (viewerImage == null || i < 0) return
        val next = viewerQueue.getOrNull(i + 1) ?: viewerQueue.getOrNull(i - 1)
        viewerQueue = viewerQueue.filterNot { it.path == current.path }
        viewerImage = next
    }
    var showSettings by remember { mutableStateOf(false) }
    var showNewBucketDialog by remember { mutableStateOf(false) }
    var journalQuestionSource by remember { mutableStateOf<String?>(null) }
    var journalQuestionReason by remember { mutableStateOf<String?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackPair) {
        val pair = snackPair ?: return@LaunchedEffect
        val res = snackbarHostState.showSnackbar(
            message = pair.first,
            actionLabel = if (pair.second != null) "Undo" else null,
            duration = SnackbarDuration.Short
        )
        if (res == SnackbarResult.ActionPerformed) pair.second?.invoke()
        vm.clearSnackbar()
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val resolved = resolveTreeUriPath(uri)
            if (resolved != null) {
                val name = File(resolved).name.ifEmpty { resolved }
                vm.addWatchedFolder(resolved, name)
            } else {
                vm.showMessage("Could not resolve storage path")
            }
        }
    }

    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importModelUri(uri)
    }

    fun authenticateAndOpenBucket(b: TargetBucket) {
        if (!b.isLocked || ecchiUnlocked) {
            openedBucket = b
            return
        }
        val act = ctx as? FragmentActivity
        if (act == null) {
            vm.setEcchiUnlocked(true)
            openedBucket = b
            return
        }
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val canAuth = BiometricManager.from(ctx).canAuthenticate(authenticators)
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            vm.setEcchiUnlocked(true)
            openedBucket = b
            return
        }
        val prompt = BiometricPrompt(
            act,
            ContextCompat.getMainExecutor(ctx),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    vm.setEcchiUnlocked(true)
                    openedBucket = b
                }
            }
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock ${b.displayName}")
                .setSubtitle("Verify to view protected folder")
                .setAllowedAuthenticators(authenticators)
                .build()
        )
    }

    val motionScheme = MaterialTheme.motionScheme
    val haptics = LocalHapticFeedback.current

    val reviewItems = remember(images) {
        images.filter { it.status == ImageStatus.REVIEW || (it.status == ImageStatus.STAGED && it.bucketKey == "needs_review") }
    }
    val stagedItems = remember(images) { images.filter { it.status == ImageStatus.STAGED } }
    val activeImages = remember(images) { images.filter { it.status != ImageStatus.TRASHED } }
    val trashCount = images.size - activeImages.size
    val sortedCount = remember(images) { images.count { it.status != ImageStatus.TRASHED && it.bucketKey != "needs_review" } }
    val ecchiBucket = remember(buckets) { buckets.firstOrNull { it.key == "ecchi" } }

    val openB = openedBucket
    val masonryOpen = openedTrash || openB != null || searchFilter != null
    val activeMasonryTarget = remember(openedTrash, openB, searchFilter) {
        when {
            openedTrash -> MasonryOverlayState("Trash", isTrash = true, bucketKey = null, searchQuery = null, isSensitive = false)
            searchFilter != null -> MasonryOverlayState("Search: $searchFilter", isTrash = false, bucketKey = null, searchQuery = searchFilter, isSensitive = false)
            openB != null -> MasonryOverlayState(openB.displayName, isTrash = false, bucketKey = openB.key, searchQuery = null, isSensitive = openB.isLocked)
            else -> null
        }
    }
    var lastMasonryTarget by remember { mutableStateOf<MasonryOverlayState?>(null) }
    LaunchedEffect(activeMasonryTarget) {
        if (activeMasonryTarget != null) lastMasonryTarget = activeMasonryTarget
    }

    var lastViewerImage by remember { mutableStateOf<IndexedImage?>(null) }
    var lastViewerQueue by remember { mutableStateOf<List<IndexedImage>>(emptyList()) }
    LaunchedEffect(viewerImage, viewerQueue) {
        if (viewerImage != null) lastViewerImage = viewerImage
        if (viewerQueue.isNotEmpty()) lastViewerQueue = viewerQueue
    }
    LaunchedEffect(ecchiUnlocked, lockedBucketKeys) {
        if (!ecchiUnlocked) {
            if (openedBucket?.isLocked == true) {
                openedBucket = null
                if (lastMasonryTarget?.isSensitive == true) lastMasonryTarget = null
            }
            val currentViewer = viewerImage
            if (currentViewer != null && currentViewer.isHiddenThumb(lockedBucketKeys)) {
                viewerImage = null
                viewerQueue = emptyList()
                lastViewerImage = null
            }
        }
    }
    val view = LocalView.current
    val shownMasonry = activeMasonryTarget ?: lastMasonryTarget
    val shownViewer = viewerImage ?: lastViewerImage
    val viewerSensitive = viewerImage != null && shownViewer?.let { img ->
        val fresh = images.firstOrNull { it.path == img.path } ?: img
        fresh.isHiddenThumb(lockedBucketKeys)
    } == true
    val screenSensitive = viewerSensitive || (masonryOpen && shownMasonry?.isSensitive == true)
    DisposableEffect(screenSensitive) {
        view.contentSensitivity = if (screenSensitive) View.CONTENT_SENSITIVITY_SENSITIVE else View.CONTENT_SENSITIVITY_AUTO
        if (screenSensitive) (ctx as? Activity)?.setRecentsScreenshotEnabled(false)
        onDispose {
            view.contentSensitivity = View.CONTENT_SENSITIVITY_AUTO
            if (screenSensitive) (ctx as? Activity)?.setRecentsScreenshotEnabled(true)
        }
    }

    PredictiveBackHandler(enabled = currentTab != MainTab.LIBRARY && !masonryOpen && viewerImage == null && !showScanSheet) { progress ->
        try {
            progress.collect {}
            currentTab = MainTab.LIBRARY
        } catch (_: CancellationException) {
        }
    }

    val cycleVariant: () -> Unit = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        val next = settings.uiVariant.next()
        vm.updateSettings { it.copy(uiVariant = next) }
        vm.showMessage("Look: ${next.displayName}")
    }

    val columns = if (activeImages.size > 400) 3 else 2
    val variant = settings.uiVariant
    val todayLabel = remember { SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(Date()) }
    val tabTitle = when (currentTab) {
        MainTab.LIBRARY -> when (variant) {
            UiVariant.BLEND -> "Today"
            UiVariant.PULSE -> "Overview"
            UiVariant.SHELF -> "Kura"
            UiVariant.JOURNAL -> "Today"
            UiVariant.MIX -> "Library"
        }
        MainTab.REVIEW -> when (variant) {
            UiVariant.SHELF -> "Sift"
            UiVariant.JOURNAL -> "Questions"
            else -> "Review"
        }
        MainTab.ACTIVITY -> if (variant == UiVariant.JOURNAL) "Collections" else "Activity"
    }
    val tabSubtitle = when (currentTab) {
        MainTab.LIBRARY -> if (variant == UiVariant.JOURNAL || variant == UiVariant.BLEND) {
            "$todayLabel · $sortedCount sorted"
        } else {
            "$sortedCount sorted · ${watchedFolders.count { it.enabled }} inboxes watching"
        }
        MainTab.REVIEW -> when {
            reviewItems.isEmpty() -> "all caught up"
            variant == UiVariant.JOURNAL -> "${reviewItems.size} waiting · you answer, Kura learns"
            else -> "${reviewItems.size} waiting · every answer teaches Kura"
        }
        MainTab.ACTIVITY -> if (variant == UiVariant.JOURNAL) {
            "${buckets.count { it.key != "needs_review" }} collections · ${watchedFolders.count { it.enabled }} inboxes watching"
        } else {
            "everything Kura moved · undo any of it"
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .combinedClickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {},
                                    onLongClick = cycleVariant
                                )
                        ) {
                            if (variant == UiVariant.SHELF && currentTab == MainTab.LIBRARY) {
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text(
                                        "Kura",
                                        style = MaterialTheme.typography.headlineLarge,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Box(
                                        modifier = Modifier
                                            .padding(start = 3.dp, bottom = 6.dp)
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                            } else {
                                AnimatedContent(
                                    targetState = tabTitle,
                                    transitionSpec = {
                                        val dir = if (targetState.length >= initialState.length) 1 else -1
                                        (fadeIn(motionScheme.fastEffectsSpec()) + slideInVertically(motionScheme.fastSpatialSpec()) { it / 3 * dir })
                                            .togetherWith(fadeOut(motionScheme.fastEffectsSpec()) + slideOutVertically(motionScheme.fastSpatialSpec()) { -it / 3 * dir })
                                    },
                                    label = "topBarTitle"
                                ) { title ->
                                    Text(
                                        title,
                                        style = MaterialTheme.typography.headlineLarge,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    tabSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 1.dp, top = 1.dp)
                                )
                            }
                        }
                        if (currentTab == MainTab.LIBRARY) {
                            IconButton(onClick = { showSearchDialog = true }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Rounded.Search, contentDescription = "Search")
                            }
                        }
                        if (ecchiUnlocked) {
                            IconButton(onClick = { vm.setEcchiUnlocked(false) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Rounded.Lock, contentDescription = "Lock private collection")
                            }
                        }
                        IconButton(onClick = { vm.refreshSystemHealth(); showSettings = true }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Tune, contentDescription = "Settings")
                        }
                    }
                    if (variant == UiVariant.JOURNAL) {
                        JournalTopTabs(
                            currentTab = currentTab,
                            questionCount = reviewItems.size,
                            onSelect = { tab ->
                                if (tab != currentTab) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    journalQuestionSource = null
                                    journalQuestionReason = null
                                    currentTab = tab
                                }
                            }
                        )
                    }
                }
            }
        ) { innerPadding ->
            AnimatedContent(
                targetState = currentTab,
                transitionSpec = {
                    val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                    (slideInHorizontally(motionScheme.defaultSpatialSpec()) { it / 6 * dir } + fadeIn(motionScheme.defaultEffectsSpec()))
                        .togetherWith(slideOutHorizontally(motionScheme.fastSpatialSpec()) { -it / 6 * dir } + fadeOut(motionScheme.fastEffectsSpec()))
                },
                modifier = Modifier.fillMaxSize(),
                label = "tabTransition"
            ) { tab ->
                when (tab) {
                    MainTab.LIBRARY -> when (variant) {
                        UiVariant.BLEND -> BlendHomeScreen(
                            buckets = buckets,
                            watchedFolders = watchedFolders,
                            images = images,
                            reviewItems = reviewItems,
                            stagedImages = stagedItems,
                            moveHistory = moveHistory,
                            settings = settings,
                            ecchiUnlocked = ecchiUnlocked,
                            onOpenBucket = { authenticateAndOpenBucket(it) },
                            onOpenTrash = { openedTrash = true },
                            onOpenActivity = { currentTab = MainTab.ACTIVITY },
                            onApproveAllStaged = { vm.approveAllStaged() },
                            onOpenQuestions = { src, reason ->
                                journalQuestionSource = src
                                journalQuestionReason = reason
                                currentTab = MainTab.REVIEW
                            },
                            onUndoBatch = { batchId -> vm.undoBatch(batchId) },
                            onOpenViewer = openViewer,
                            onAddCustomBucket = { name, lock, nomedia -> vm.addCustomBucket(name, lock, nomedia) },
                            contentPadding = innerPadding
                        )
                        UiVariant.PULSE -> PulseOverviewScreen(
                            buckets = buckets,
                            watchedFolders = watchedFolders,
                            images = images,
                            reviewItems = reviewItems,
                            settings = settings,
                            ecchiUnlocked = ecchiUnlocked,
                            onOpenBucket = { authenticateAndOpenBucket(it) },
                            onOpenTrash = { openedTrash = true },
                            onOpenScan = { showScanSheet = true },
                            onStartScan = {
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                vm.scanNow()
                            },
                            onOpenReview = { currentTab = MainTab.REVIEW },
                            onOpenActivity = { currentTab = MainTab.ACTIVITY },
                            onAddWatchedFolder = { folderPicker.launch(null) },
                            onToggleWatchedFolder = { id, en -> vm.toggleWatchedFolder(id, en) },
                            onAddCustomBucket = { name, lock, nomedia -> vm.addCustomBucket(name, lock, nomedia) },
                            contentPadding = innerPadding
                        )
                        UiVariant.SHELF -> ShelfHomeScreen(
                            buckets = buckets,
                            watchedFolders = watchedFolders,
                            images = images,
                            reviewItems = reviewItems,
                            settings = settings,
                            ecchiUnlocked = ecchiUnlocked,
                            onOpenBucket = { authenticateAndOpenBucket(it) },
                            onOpenTrash = { openedTrash = true },
                            onOpenReview = { currentTab = MainTab.REVIEW },
                            onOpenActivity = { currentTab = MainTab.ACTIVITY },
                            onStartScan = {
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                vm.scanNow()
                            },
                            onAddCustomBucket = { name, lock, nomedia -> vm.addCustomBucket(name, lock, nomedia) },
                            contentPadding = innerPadding
                        )
                        UiVariant.JOURNAL -> JournalTodayScreen(
                            buckets = buckets,
                            watchedFolders = watchedFolders,
                            images = images,
                            reviewItems = reviewItems,
                            stagedImages = stagedItems,
                            moveHistory = moveHistory,
                            settings = settings,
                            onOpenBucket = { authenticateAndOpenBucket(it) },
                            onOpenScan = { showScanSheet = true },
                            onStartScan = {
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                vm.scanNow()
                            },
                            onStopScan = { vm.stopScan() },
                            onApproveAllStaged = { vm.approveAllStaged() },
                            onOpenQuestions = { src, reason ->
                                journalQuestionSource = src
                                journalQuestionReason = reason
                                currentTab = MainTab.REVIEW
                            },
                            onUndoBatch = { batchId -> vm.undoBatch(batchId) },
                            onOpenViewer = openViewer,
                            contentPadding = innerPadding
                        )
                        UiVariant.MIX -> LibraryScreen(
                            buckets = buckets,
                            watchedFolders = watchedFolders,
                            images = images,
                            settings = settings,
                            ecchiUnlocked = ecchiUnlocked,
                            needsReview = reviewItems.size,
                            onOpenBucket = { authenticateAndOpenBucket(it) },
                            onOpenTrash = { openedTrash = true },
                            onOpenScan = { showScanSheet = true },
                            onOpenReview = { currentTab = MainTab.REVIEW },
                            onOpenActivity = { currentTab = MainTab.ACTIVITY },
                            onAddWatchedFolder = { folderPicker.launch(null) },
                            onAddCustomBucket = { name, lock, nomedia -> vm.addCustomBucket(name, lock, nomedia) },
                            contentPadding = innerPadding
                        )
                    }

                    MainTab.REVIEW -> when (variant) {
                        UiVariant.BLEND -> {
                            val lastBatchEntries = remember(moveHistory) {
                                val first = moveHistory.firstOrNull { !it.undone } ?: return@remember emptyList()
                                moveHistory.filter { !it.undone && it.batchId == first.batchId }
                            }
                            val lastBatchLearnedCount = remember(lastBatchEntries, userLabels) {
                                if (lastBatchEntries.isEmpty()) 0
                                else {
                                    val labelPaths = userLabels.map { it.filePath }.toSet()
                                    lastBatchEntries.count { it.bucketKey != "trash" && it.toPath in labelPaths }
                                }
                            }
                            BlendReviewScreen(
                                reviewItems = reviewItems,
                                allImages = images,
                                buckets = buckets,
                                settings = settings,
                                lastUndoBatchEntries = lastBatchEntries,
                                lastUndoLearnedCount = lastBatchLearnedCount,
                                userLabelCount = userLabels.size,
                                sourceFilter = journalQuestionSource,
                                initialClassFilter = journalQuestionReason,
                                onClearSourceFilter = {
                                    journalQuestionSource = null
                                    journalQuestionReason = null
                                },
                                onMove = { items, key -> vm.moveImages(items, key) },
                                onTrash = { items -> vm.trashImages(items) },
                                onOpenViewer = openViewer,
                                onUndoLast = { batchId -> vm.undoBatch(batchId) },
                                onSettleCloseCalls = { margin, items -> vm.settleCloseCalls(margin, items) },
                                contentPadding = innerPadding
                            )
                        }
                        UiVariant.PULSE -> PulseReviewScreen(
                            reviewItems = reviewItems,
                            buckets = buckets,
                            settings = settings,
                            lastUndoBatch = moveHistory.firstOrNull { !it.undone },
                            onMove = { items, key -> vm.moveImages(items, key) },
                            onTrash = { items -> vm.trashImages(items) },
                            onOpenViewer = openViewer,
                            onUndoLast = { batchId -> vm.undoBatch(batchId) },
                            onSettleCloseCalls = { margin, items -> vm.settleCloseCalls(margin, items) },
                            contentPadding = innerPadding
                        )
                        UiVariant.JOURNAL -> {
                            val lastBatchEntries = remember(moveHistory) {
                                val first = moveHistory.firstOrNull { !it.undone } ?: return@remember emptyList()
                                moveHistory.filter { !it.undone && it.batchId == first.batchId }
                            }
                            val lastBatchLearnedCount = remember(lastBatchEntries, userLabels) {
                                if (lastBatchEntries.isEmpty()) 0
                                else {
                                    val labelPaths = userLabels.map { it.filePath }.toSet()
                                    lastBatchEntries.count { it.bucketKey != "trash" && it.toPath in labelPaths }
                                }
                            }
                            JournalQuestionsScreen(
                                reviewItems = reviewItems,
                                allImages = images,
                                buckets = buckets,
                                settings = settings,
                                lastUndoBatchEntries = lastBatchEntries,
                                lastUndoLearnedCount = lastBatchLearnedCount,
                                userLabelCount = userLabels.size,
                                sourceFilter = journalQuestionSource,
                                initialClassFilter = journalQuestionReason,
                                onClearSourceFilter = {
                                    journalQuestionSource = null
                                    journalQuestionReason = null
                                },
                                onMove = { items, key -> vm.moveImages(items, key) },
                                onTrash = { items -> vm.trashImages(items) },
                                onOpenViewer = openViewer,
                                onUndoLast = { batchId -> vm.undoBatch(batchId) },
                                onSettleCloseCalls = { margin, items -> vm.settleCloseCalls(margin, items) },
                                contentPadding = innerPadding
                            )
                        }
                        else -> ReviewScreen(
                            reviewItems = reviewItems,
                            buckets = buckets,
                            settings = settings,
                            lastUndoBatch = moveHistory.firstOrNull { !it.undone },
                            onMove = { items, key -> vm.moveImages(items, key) },
                            onTrash = { items -> vm.trashImages(items) },
                            onOpenViewer = openViewer,
                            onUndoLast = { batchId -> vm.undoBatch(batchId) },
                            onSettleCloseCalls = { margin, items -> vm.settleCloseCalls(margin, items) },
                            startMode = if (variant == UiVariant.SHELF) ReviewStartMode.DECK else ReviewStartMode.AUTO,
                            contentPadding = innerPadding
                        )
                    }

                    MainTab.ACTIVITY -> if (variant == UiVariant.JOURNAL) {
                        JournalCollectionsScreen(
                            buckets = buckets,
                            watchedFolders = watchedFolders,
                            images = images,
                            settings = settings,
                            ecchiUnlocked = ecchiUnlocked,
                            onOpenBucket = { authenticateAndOpenBucket(it) },
                            onOpenTrash = { openedTrash = true },
                            onToggleWatch = { enabled -> vm.updateSettings { it.copy(watchEnabled = enabled) } },
                            onSetDryRun = { dry -> vm.updateSettings { it.copy(dryRunMode = dry) } },
                            onAddWatchedFolder = { folderPicker.launch(null) },
                            onToggleWatchedFolder = { id, en -> vm.toggleWatchedFolder(id, en) },
                            onToggleSubfolders = { id, inc -> vm.toggleWatchedSubfolders(id, inc) },
                            onRemoveWatchedFolder = { id -> vm.removeWatchedFolder(id) },
                            onAddCustomBucket = { name, lock, nomedia -> vm.addCustomBucket(name, lock, nomedia) },
                            contentPadding = innerPadding
                        )
                    } else {
                        ActivityScreen(
                            settings = settings,
                            watchedFolders = watchedFolders,
                            targetBuckets = buckets,
                            stagedImages = stagedItems,
                            images = images,
                            moveHistory = moveHistory,
                            answerCount = userLabels.size,
                            onToggleWatch = { enabled -> vm.updateSettings { it.copy(watchEnabled = enabled) } },
                            onSetDryRun = { dry -> vm.updateSettings { it.copy(dryRunMode = dry) } },
                            onApproveAllStaged = { vm.approveAllStaged() },
                            onOverrideStaged = { item, key -> vm.overrideStagedProposal(item, key) },
                            onAddWatchedFolder = { folderPicker.launch(null) },
                            onToggleWatchedFolder = { id, en -> vm.toggleWatchedFolder(id, en) },
                            onToggleSubfolders = { id, inc -> vm.toggleWatchedSubfolders(id, inc) },
                            onRemoveWatchedFolder = { id -> vm.removeWatchedFolder(id) },
                            onUndoBatch = { batchId -> vm.undoBatch(batchId) },
                            onStopScan = { vm.stopScan() },
                            onOpenReview = { currentTab = MainTab.REVIEW },
                            onOpenViewer = openViewer,
                            duplicates = duplicates,
                            onFindDuplicates = { vm.findDuplicates() },
                            onTrashDuplicates = { groups -> vm.trashDuplicateExtras(groups) },
                            contentPadding = innerPadding
                        )
                    }
                }
            }
        }

        when (variant) {
            UiVariant.JOURNAL -> JournalScanFab(
                scanning = settings.isScanning,
                scanFraction = if (settings.scanTotal > 0) (settings.scanDone.toFloat() / settings.scanTotal).coerceIn(0f, 1f) else 0f,
                onClick = {
                    if (settings.isScanning) {
                        showScanSheet = true
                    } else {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        vm.scanNow()
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 18.dp)
            )
            else -> {
                val isDynamic = variant == UiVariant.BLEND || variant == UiVariant.SHELF
                val homeLabel = when (variant) {
                    UiVariant.BLEND -> "Today"
                    UiVariant.SHELF -> "Shelf"
                    UiVariant.PULSE -> "Overview"
                    else -> "Library"
                }
                val homeIcon = if (variant == UiVariant.PULSE) Icons.Rounded.GridView else Icons.Rounded.PhotoLibrary
                val reviewLabel = if (variant == UiVariant.SHELF) "Sift" else "Review"
                val reviewIcon = if (isDynamic) Icons.Rounded.Layers else Icons.AutoMirrored.Rounded.FactCheck
                val scanBg = if (variant == UiVariant.MIX) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                val scanFg = if (variant == UiVariant.MIX) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onPrimary

                BottomNavWithFloatingScan(
                    selectedIndex = currentTab.ordinal,
                    dynamicPillStyle = isDynamic,
                    homeLabel = homeLabel,
                    homeIcon = homeIcon,
                    reviewLabel = reviewLabel,
                    reviewIcon = reviewIcon,
                    reviewBadge = reviewItems.size,
                    scanning = settings.isScanning,
                    scanDone = settings.scanDone,
                    scanTotal = settings.scanTotal,
                    scanButtonStyle = settings.scanButtonStyle,
                    scanAccentColor = scanBg,
                    scanOnAccentColor = scanFg,
                    onSelectIndex = { idx ->
                        val tab = MainTab.entries[idx]
                        if (tab != currentTab) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (tab != MainTab.REVIEW) {
                                journalQuestionSource = null
                                journalQuestionReason = null
                            }
                            currentTab = tab
                        }
                    },
                    onStartScan = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        vm.scanNow()
                    },
                    onOpenScanSheet = { showScanSheet = true },
                    idleScanVisible = currentTab != MainTab.REVIEW,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }

        AnimatedVisibility(
            visible = masonryOpen && (activeMasonryTarget ?: lastMasonryTarget) != null,
            enter = scaleIn(initialScale = 0.95f, animationSpec = motionScheme.defaultSpatialSpec()) + fadeIn(motionScheme.defaultEffectsSpec()),
            exit = scaleOut(targetScale = 0.95f, animationSpec = motionScheme.fastSpatialSpec()) + fadeOut(motionScheme.fastEffectsSpec())
        ) {
            val target = activeMasonryTarget ?: lastMasonryTarget ?: return@AnimatedVisibility
            var backProgress by remember { mutableFloatStateOf(0f) }
            PredictiveBackHandler(enabled = masonryOpen && viewerImage == null) { progress ->
                try {
                    progress.collect { backProgress = it.progress }
                    openedTrash = false
                    openedBucket = null
                    searchFilter = null
                } catch (_: CancellationException) {
                    backProgress = 0f
                }
            }

            val list = remember(images, target) {
                when {
                    target.isTrash -> images.filter { it.status == ImageStatus.TRASHED }
                    target.searchQuery != null -> {
                        val q = target.searchQuery.lowercase()
                        images.filter {
                            it.status != ImageStatus.TRASHED && canShow(it) && (
                                File(it.path).name.lowercase().contains(q) ||
                                    it.sourceFolder.lowercase().contains(q) ||
                                    it.predClass.lowercase().contains(q) ||
                                    it.topTags.lowercase().contains(q)
                            )
                        }
                    }
                    else -> images.filter { it.status != ImageStatus.TRASHED && it.bucketKey == target.bucketKey }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = 1f - 0.05f * backProgress
                        scaleX = s
                        scaleY = s
                        alpha = 1f - 0.25f * backProgress
                    }
            ) {
                FolderMasonryScreen(
                    title = target.title,
                    items = list,
                    buckets = buckets,
                    isTrashView = target.isTrash,
                    isSensitive = target.isSensitive,
                    defaultColumns = columns,
                    currentBucketKey = target.bucketKey,
                    onBack = {
                        openedTrash = false
                        openedBucket = null
                        searchFilter = null
                    },
                    onOpenViewer = openViewer,
                    onBatchMove = { chosen, key -> vm.moveImages(chosen, key) },
                    onBatchTrash = { chosen -> vm.trashImages(chosen) },
                    onRestoreTrash = { vm.restoreFromTrash(it) },
                    onDeleteForever = { vm.deletePermanently(it) }
                )
            }
        }

        AnimatedVisibility(
            visible = viewerImage != null && (viewerImage ?: lastViewerImage) != null,
            enter = scaleIn(initialScale = 0.92f, animationSpec = motionScheme.defaultSpatialSpec()) + fadeIn(motionScheme.defaultEffectsSpec()),
            exit = scaleOut(targetScale = 0.92f, animationSpec = motionScheme.fastSpatialSpec()) + fadeOut(motionScheme.fastEffectsSpec())
        ) {
            val active = viewerImage ?: lastViewerImage ?: return@AnimatedVisibility
            val rawQueue = if (viewerQueue.isNotEmpty()) viewerQueue else lastViewerQueue.ifEmpty { listOf(active) }
            val imageByPath = remember(images) { images.associateBy { it.path } }
            val freshQueue = remember(rawQueue, imageByPath) {
                rawQueue.map { imageByPath[it.path] ?: it }
            }
            ImageViewerScreen(
                images = freshQueue,
                currentPath = active.path,
                buckets = buckets,
                ecchiUnlocked = ecchiUnlocked,
                onCurrentImageChanged = { pageImg ->
                    if (viewerImage != null && viewerImage?.path != pageImg.path) {
                        viewerImage = pageImg
                    }
                },
                onBack = { viewerImage = null },
                onMoveToBucket = { img, key ->
                    vm.moveImages(listOf(img), key)
                    leaveViewerImage(img)
                },
                onTrash = { img ->
                    vm.trashImages(listOf(img))
                    leaveViewerImage(img)
                },
                onNotify = { vm.showMessage(it) }
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 8.dp, start = 16.dp, end = 16.dp)
        ) { data ->
            TopToast(data)
        }
    }

    if (showScanSheet && settings.isScanning) {
        ScanSheet(
            settings = settings,
            images = activeImages,
            lockedBucketKeys = lockedBucketKeys,
            onStop = {
                vm.stopScan()
                showScanSheet = false
            },
            onDismiss = { showScanSheet = false }
        )
    }

    if (showSearchDialog) {
        var query by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSearchDialog = false },
            title = { Text("Search") },
            text = {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("filename, source folder or tag") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = query.isNotBlank(),
                    onClick = {
                        searchFilter = query.trim()
                        showSearchDialog = false
                    }
                ) { Text("Search") }
            },
            dismissButton = { TextButton(onClick = { showSearchDialog = false }) { Text("Cancel") } }
        )
    }

    if (showNewBucketDialog) {
        NewBucketDialog(
            onDismiss = { showNewBucketDialog = false },
            onCreate = { name, lock, nomedia ->
                vm.addCustomBucket(name, lock, nomedia)
                showNewBucketDialog = false
            }
        )
    }

    if (showSettings) {
        SettingsSheet(
            settings = settings,
            health = health,
            userLabelCount = userLabels.size,
            ecchiNoMediaEnabled = ecchiBucket?.useNoMedia ?: true,
            onDismiss = { showSettings = false },
            onUpdateSettings = { vm.updateSettings(it) },
            onToggleEcchiNoMedia = { vm.toggleEcchiNoMedia(it) },
            onImportModel = { modelPicker.launch(arrayOf("*/*")) },
            onExportTrainingPack = { vm.exportTrainingPack() },
            onRequestPermissionsRefresh = { vm.refreshSystemHealth() }
        )
    }
}

@Composable
private fun JournalTopTabs(
    currentTab: MainTab,
    questionCount: Int,
    onSelect: (MainTab) -> Unit
) {
    val tabs = listOf(
        Triple(MainTab.LIBRARY, "Today", 0),
        Triple(MainTab.REVIEW, "Questions", questionCount),
        Triple(MainTab.ACTIVITY, "Collections", 0)
    )
    Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { (tab, label, count) ->
                val selected = tab == currentTab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = { onSelect(tab) }, role = Role.Tab),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (count > 0) {
                            Text(
                                text = "$count",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth(0.56f)
                                .height(3.dp)
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        )
    }
}

@Composable
private fun JournalScanFab(
    scanning: Boolean,
    scanFraction: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = MaterialTheme.colorScheme.primary
    val fg = MaterialTheme.colorScheme.onPrimary
    val track = fg.copy(alpha = 0.22f)
    Surface(
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(22.dp),
        shadowElevation = 8.dp,
        modifier = modifier
            .size(64.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick, role = Role.Button)
            .drawWithContent {
                drawContent()
                if (scanning) {
                    drawCircle(track, style = Stroke(4.dp.toPx()))
                    drawArc(
                        color = fg,
                        startAngle = -90f,
                        sweepAngle = 360f * scanFraction,
                        useCenter = false,
                        style = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                if (scanning) Icons.Rounded.Pause else Icons.Rounded.AutoAwesome,
                contentDescription = if (scanning) "Scan in progress" else "Scan now",
                tint = fg,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ScanSheet(
    settings: com.kura.sorter.data.db.AppSettings,
    images: List<IndexedImage>,
    lockedBucketKeys: Set<String>,
    onStop: () -> Unit,
    onDismiss: () -> Unit
) {
    val recent = remember(images, lockedBucketKeys) { images.asSequence().filterNot { it.isHiddenThumb(lockedBucketKeys) }.take(8).toList() }
    val counts = remember(images) {
        val byBucket = images.groupingBy { it.bucketKey }.eachCount()
        listOf("wallpapers", "artworks", "ecchi", "needs_review").map { k -> k to (byBucket[k] ?: 0) }
    }
    val fraction = if (settings.scanTotal > 0) (settings.scanDone.toFloat() / settings.scanTotal).coerceIn(0f, 1f) else 0f
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Sorting your inboxes", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "${settings.scanDone} of ${settings.scanTotal} · ${settings.scanTimeLeft.ifEmpty { "warming up" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(onClick = onStop, shape = RoundedCornerShape(999.dp)) {
                    Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Stop")
                }
            }
            if (settings.scanTotal > 0) {
                LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                counts.forEachIndexed { i, (k, n) ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(52.dp)
                                .background(BlobColours[i], CircleShape)
                        ) {
                            Icon(
                                when (i) {
                                    0 -> Icons.Rounded.PhotoLibrary
                                    1 -> Icons.Rounded.AutoAwesome
                                    else -> Icons.AutoMirrored.Rounded.FactCheck
                                },
                                contentDescription = null,
                                tint = NavyDeep,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("$n", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            when (i) {
                                0 -> "Wallpapers"
                                1 -> "Artworks"
                                2 -> "Private"
                                else -> "Review"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatChip("${settings.scanMsPerImage} ms/img")
                if (settings.scanTimeLeft.isNotEmpty()) StatChip(settings.scanTimeLeft)
                StatChip(if (settings.dryRunMode) "dry-run" else "live")
            }
            ThermalCard(settings = settings)
            if (recent.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(recent, key = { it.path }) { img ->
                        AsyncImage(
                            model = File(img.path),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = 72.dp, height = 96.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(
                                    2.dp,
                                    BlobColours.getOrNull(listOf("wallpapers", "artworks", "ecchi", "needs_review").indexOf(img.bucketKey).coerceAtLeast(0)) ?: Color.Transparent,
                                    RoundedCornerShape(14.dp)
                                )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatChip(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

private fun resolveTreeUriPath(uri: Uri): String? {
    val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
    val parts = docId.split(":")
    if (parts.size < 2) return null
    val vol = parts[0]
    val rel = parts[1]
    return if (vol.equals("primary", ignoreCase = true)) {
        File(Environment.getExternalStorageDirectory(), rel).absolutePath
    } else null
}

@Composable
private fun TopToast(data: SnackbarData) {
    val action = data.visuals.actionLabel
    var dragY by remember(data) { mutableFloatStateOf(0f) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(50),
        shadowElevation = 6.dp,
        modifier = Modifier
            .widthIn(max = 420.dp)
            .graphicsLayer {
                translationY = dragY.coerceAtMost(0f)
                alpha = (1f + dragY / 160f).coerceIn(0f, 1f)
            }
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { dragY += it },
                onDragStopped = { if (dragY < -40f) data.dismiss() else dragY = 0f }
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(start = 14.dp, end = if (action != null) 6.dp else 18.dp, top = 6.dp, bottom = 6.dp).heightIn(min = 36.dp)
        ) {
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = data.visuals.message,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (action != null) {
                TextButton(
                    onClick = { data.performAction() },
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(action, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
