package com.shemeliak.ytdownloader

import android.Manifest
import android.annotation.SuppressLint
import android.app.PictureInPictureParams
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewHeadline
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

private const val KOFI_URL = "https://ko-fi.com/romashka12"

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val isInPipState = mutableStateOf(false)
    private var pendingApkInstallPath: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val savedThemeId = getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE).getString("theme", "dark") ?: "dark"
        val initialPalette = ThemeSystem.resolvePalette(this, savedThemeId)
        window.setBackgroundDrawable(ColorDrawable(initialPalette.bg.toArgb()))
        val initNavArgb = initialPalette.navBg.toArgb()
        enableEdgeToEdge(
            statusBarStyle = if (initialPalette.isLight) {
                SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
            } else {
                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            },
            navigationBarStyle = if (initialPalette.isLight) {
                SystemBarStyle.light(initNavArgb, initNavArgb)
            } else {
                SystemBarStyle.dark(initNavArgb)
            },
        )
        super.onCreate(savedInstanceState)

        handleShareIntent(intent)
        addOnNewIntentListener { newIntent -> handleShareIntent(newIntent) }
        addOnPictureInPictureModeChangedListener { info ->
            isInPipState.value = info.isInPictureInPictureMode
        }

        setContent {
            val state by vm.ui.collectAsState()
            val player by vm.playerFlow.collectAsState()
            val isInPip by isInPipState
            val palette = ThemeSystem.resolvePalette(this, state.themeId)

            // Dynamically adapt status & navigation bar icons to Light / Dark theme (bugfix)
            LaunchedEffect(palette.isLight, palette.navBg) {
                val navColor = palette.navBg.toArgb()
                if (palette.isLight) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(navColor, navColor),
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(navColor),
                    )
                }
            }

            LaunchedEffect(state.toastMessage) {
                val msg = state.toastMessage
                if (!msg.isNullOrBlank()) {
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                    vm.consumeToast()
                }
            }

            val scheme = if (palette.isLight) {
                lightColorScheme(
                    primary = palette.accent,
                    background = palette.bg,
                    surface = palette.card,
                    onPrimary = Color.White,
                    onBackground = palette.textPrimary,
                    onSurface = palette.textPrimary,
                )
            } else {
                darkColorScheme(
                    primary = palette.accent,
                    background = palette.bg,
                    surface = palette.card,
                    onPrimary = Color.White,
                    onBackground = palette.textPrimary,
                    onSurface = palette.textPrimary,
                )
            }

            // Shake-to-Skip Accelerometer listener (#10) — strictly opt-in & configurable sensitivity!
            DisposableEffect(state.shakeToSkip, state.shakeSensitivity) {
                if (!state.shakeToSkip) {
                    onDispose {}
                } else {
                    val sm = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
                    val accel = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                    val threshold = when (state.shakeSensitivity) {
                        "low" -> 17.5f
                        "high" -> 9.5f
                        else -> 13.0f
                    }
                    var lastShakeMs = 0L
                    val listener = object : SensorEventListener {
                        override fun onSensorChanged(ev: SensorEvent) {
                            val x = ev.values[0]
                            val y = ev.values[1]
                            val z = ev.values[2]
                            val mag = sqrt(x * x + y * y + z * z)
                            val net = abs(mag - SensorManager.GRAVITY_EARTH)
                            val now = System.currentTimeMillis()
                            if (net >= threshold && now - lastShakeMs >= 1300L && vm.ui.value.isPlaying) {
                                lastShakeMs = now
                                vm.stepQueue(1)
                            }
                        }

                        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
                    }
                    if (sm != null && accel != null) {
                        sm.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
                    }
                    onDispose {
                        if (sm != null) runCatching { sm.unregisterListener(listener) }
                    }
                }
            }

            MaterialTheme(colorScheme = scheme, typography = typographyForUiFont(state.uiFont)) {
            CompositionLocalProvider(
                LocalUiShape provides UiShapeTokens.forMode(state.uiShape),
                LocalUiStyle provides UiStyleTokens(
                    glassMode = state.glassMode,
                    uiFont = state.uiFont,
                    uiDensity = state.uiDensity,
                    coverStyle = state.coverStyle,
                ),
            ) {
                val uiShape = LocalUiShape.current
                val folderPicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocumentTree()
                ) { treeUri ->
                    if (treeUri != null) {
                        runCatching {
                            contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        vm.scanFolder(treeUri)
                    }
                }

                val filePicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenMultipleDocuments()
                ) { uris ->
                    if (uris.isNotEmpty()) {
                        uris.forEach { uri ->
                            runCatching {
                                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                        }
                        vm.importFiles(uris)
                    }
                }

                val mediaPermLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { grants ->
                    val hasAudio: Boolean
                    val hasVideo: Boolean
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        hasAudio = grants[Manifest.permission.READ_MEDIA_AUDIO] == true
                        hasVideo = grants[Manifest.permission.READ_MEDIA_VIDEO] == true
                    } else {
                        val ok = grants[Manifest.permission.READ_EXTERNAL_STORAGE] == true
                        hasAudio = ok
                        hasVideo = ok
                    }
                    if (hasAudio || hasVideo) {
                        vm.scanDeviceMedia(includeAudio = hasAudio, includeVideo = hasVideo)
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            I18n.tr(state.lang, "lib_perm_denied"),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }

                val triggerDeviceScan: () -> Unit = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val hasAudio = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.READ_MEDIA_AUDIO,
                        ) == PackageManager.PERMISSION_GRANTED
                        val hasVideo = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.READ_MEDIA_VIDEO,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasAudio || hasVideo) {
                            vm.scanDeviceMedia(includeAudio = hasAudio, includeVideo = hasVideo)
                        } else {
                            mediaPermLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_MEDIA_AUDIO,
                                    Manifest.permission.READ_MEDIA_VIDEO,
                                )
                            )
                        }
                    } else {
                        val ok = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (ok) {
                            vm.scanDeviceMedia(includeAudio = true, includeVideo = true)
                        } else {
                            mediaPermLauncher.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
                        }
                    }
                }

                val unknownSourcesLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) {
                    val pending = pendingApkInstallPath
                    if (pending != null && (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls())) {
                        pendingApkInstallPath = null
                        val f = File(pending)
                        if (f.exists()) launchApkInstaller(f)
                    }
                }

                LaunchedEffect(state.appUpdateReadyPath) {
                    val path = state.appUpdateReadyPath ?: return@LaunchedEffect
                    vm.consumeReadyUpdatePath()
                    val apkFile = File(path)
                    if (!apkFile.exists()) return@LaunchedEffect
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
                        pendingApkInstallPath = path
                        Toast.makeText(
                            this@MainActivity,
                            I18n.tr(state.lang, "app_upd_allow_install"),
                            Toast.LENGTH_LONG,
                        ).show()
                        val intent = Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:$packageName"),
                        )
                        unknownSourcesLauncher.launch(intent)
                    } else {
                        launchApkInstaller(apkFile)
                    }
                }

                val coroutineScope = rememberCoroutineScope()
                val density = LocalDensity.current
                val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx().coerceAtLeast(600f) }
                val dragTravelPx = (screenHeightPx * 0.88f).coerceAtLeast(420f)
                val expandAnim = remember { Animatable(0f) }
                val playerSheetVisible by remember { derivedStateOf { expandAnim.value > 0.001f } }
                var isSheetDragging by remember { mutableStateOf(false) }
                var animGen by remember { mutableIntStateOf(0) }

                LaunchedEffect(state.fullPlayerOpen, state.currentPlayerItem != null) {
                    if (isSheetDragging) return@LaunchedEffect
                    val target = if (state.fullPlayerOpen && state.currentPlayerItem != null) 1f else 0f
                    if (abs(expandAnim.value - target) > 0.001f) {
                        val myGen = ++animGen
                        expandAnim.animateTo(
                            targetValue = target,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = 380f,
                            ),
                        )
                        if (animGen == myGen && target == 0f) {
                            // settled cleanly
                        }
                    }
                }

                val onSheetDragStart: () -> Unit = {
                    animGen++
                    isSheetDragging = true
                    coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) { expandAnim.stop() }
                }

                val onSheetDragDelta: (Float) -> Unit = { dyPx ->
                    val next = (expandAnim.value - (dyPx / dragTravelPx)).coerceIn(0f, 1f)
                    coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) { expandAnim.snapTo(next) }
                }

                val onSheetDragEnd: (Float, Boolean) -> Unit = { velocityYPxPerSec, startedExpanded ->
                    val pNow = expandAnim.value
                    val shouldExpand = when {
                        velocityYPxPerSec < -650f -> true
                        velocityYPxPerSec > 650f -> false
                        startedExpanded -> pNow > 0.68f
                        else -> pNow > 0.28f
                    }
                    val target = if (shouldExpand) 1f else 0f
                    val initVel = (-velocityYPxPerSec / dragTravelPx).coerceIn(-8f, 8f)
                    val myGen = ++animGen
                    coroutineScope.launch {
                        expandAnim.animateTo(
                            targetValue = target,
                            initialVelocity = initVel,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = 420f,
                            ),
                        )
                        if (animGen == myGen) {
                            isSheetDragging = false
                            if (shouldExpand) vm.expandToFullPlayer() else vm.closeFullPlayer()
                        }
                    }
                }

                val onRequestCloseFullPlayer: () -> Unit = {
                    if (state.currentPlayerItem?.kind == "video") {
                        animGen++
                        isSheetDragging = false
                        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) { expandAnim.snapTo(0f) }
                        vm.closeFullPlayer()
                    } else {
                        val myGen = ++animGen
                        isSheetDragging = true
                        coroutineScope.launch {
                            expandAnim.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = 420f,
                                ),
                            )
                            if (animGen == myGen) {
                                isSheetDragging = false
                                vm.closeFullPlayer()
                            }
                        }
                    }
                }

                val pagerState = rememberPagerState(initialPage = state.activeTab, pageCount = { 2 })
                LaunchedEffect(pagerState.settledPage) {
                    if (state.activeTab != pagerState.settledPage) {
                        vm.setActiveTab(pagerState.settledPage)
                    }
                }
                LaunchedEffect(state.activeTab) {
                    if (pagerState.currentPage != state.activeTab) {
                        pagerState.animateScrollToPage(state.activeTab)
                    }
                }

                Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
                    if (palette.isAnimated && !isInPip) {
                        AnimatedThemeBackdrop(
                            palette = palette,
                            reducedMotion = state.reducedMotion,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (!isInPip) {
                        Scaffold(
                            containerColor = if (palette.isAnimated) Color.Transparent else palette.bg,
                            bottomBar = {
                                Column(modifier = Modifier.navigationBarsPadding()) {
                                    AnimatedVisibility(
                                        visible = state.currentPlayerItem != null,
                                        enter = slideInVertically(
                                            initialOffsetY = { it },
                                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                                        ) + fadeIn(tween(180)),
                                        exit = slideOutVertically(
                                            targetOffsetY = { it },
                                            animationSpec = tween(180),
                                        ) + fadeOut(tween(150)),
                                    ) {
                                        InlineMiniPlayer(
                                            state = state,
                                            palette = palette,
                                            expandProgress = { expandAnim.value },
                                            onTogglePlayPause = vm::togglePlayPause,
                                            onPrev = { vm.stepQueue(-1) },
                                            onNext = { vm.stepQueue(1) },
                                            onSeekTo = vm::seekTo,
                                            onExpand = vm::expandToFullPlayer,
                                            onSheetDragStart = onSheetDragStart,
                                            onSheetDragDelta = onSheetDragDelta,
                                            onSheetDragEnd = { velY -> onSheetDragEnd(velY, false) },
                                            onClose = vm::stopPlayer,
                                        )
                                    }
                                    // Sleek compact bottom bar (~46dp) with real-time 1:1 sliding indicator tracking swipe offset!
                                    Surface(
                                        color = palette.navBg,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        val pagePos = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
                                        val color0 = lerp(palette.textMuted, palette.accent, 1f - pagePos)
                                        val color1 = lerp(palette.textMuted, palette.accent, pagePos)
                                        val libLabel = if (state.totalLibraryCount > 0) {
                                            "${I18n.tr(state.lang, "tab_library")} (${state.totalLibraryCount})"
                                        } else I18n.tr(state.lang, "tab_library")
                                        Column {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(0.8.dp)
                                                    .background(palette.cardBorder.copy(alpha = 0.65f))
                                            )
                                            BoxWithConstraints(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(46.dp)
                                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                            ) {
                                                val gap = 8.dp
                                                val tabW = ((maxWidth - gap) / 2f).coerceAtLeast(1.dp)
                                                val travelPx = with(density) { (tabW + gap).toPx() }

                                                // Real-time sliding accent pill glued 1:1 to HorizontalPager swipe offset
                                                Box(
                                                    modifier = Modifier
                                                        .width(tabW)
                                                        .fillMaxSize()
                                                        .graphicsLayer { translationX = pagePos * travelPx }
                                                        .clip(RoundedCornerShape(uiShape.chip))
                                                        .background(palette.accent.copy(alpha = 0.18f))
                                                )

                                                Row(
                                                    modifier = Modifier.fillMaxSize(),
                                                    horizontalArrangement = Arrangement.spacedBy(gap),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .fillMaxSize()
                                                            .clip(RoundedCornerShape(uiShape.chip))
                                                            .clickable {
                                                                vm.setActiveTab(0)
                                                                coroutineScope.launch { pagerState.animateScrollToPage(0) }
                                                            },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.Center,
                                                        ) {
                                                            Icon(
                                                                Icons.Default.Download,
                                                                contentDescription = null,
                                                                tint = color0,
                                                                modifier = Modifier.size(18.dp),
                                                            )
                                                            Spacer(Modifier.width(6.dp))
                                                            Text(
                                                                text = I18n.tr(state.lang, "tab_download"),
                                                                color = color0,
                                                                fontSize = 12.5.sp,
                                                                fontWeight = if (pagePos < 0.5f) FontWeight.Bold else FontWeight.Medium,
                                                                maxLines = 1,
                                                            )
                                                        }
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .fillMaxSize()
                                                            .clip(RoundedCornerShape(uiShape.chip))
                                                            .clickable {
                                                                vm.setActiveTab(1)
                                                                coroutineScope.launch { pagerState.animateScrollToPage(1) }
                                                            },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.Center,
                                                        ) {
                                                            Icon(
                                                                Icons.Default.VideoLibrary,
                                                                contentDescription = null,
                                                                tint = color1,
                                                                modifier = Modifier.size(18.dp),
                                                            )
                                                            Spacer(Modifier.width(6.dp))
                                                            Text(
                                                                text = libLabel,
                                                                color = color1,
                                                                fontSize = 12.5.sp,
                                                                fontWeight = if (pagePos >= 0.5f) FontWeight.Bold else FontWeight.Medium,
                                                                maxLines = 1,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.fillMaxSize().padding(bottom = innerPadding.calculateBottomPadding()),
                            ) { page ->
                                if (page == 0) {
                                    DownloadTab(
                                        state = state,
                                        palette = palette,
                                        vm = vm,
                                        onOpenSettings = { vm.setSettingsOpen(true) },
                                        onOpenUpdate = vm::openAppUpdateDialog,
                                        onOpenSupport = {
                                            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(KOFI_URL))) }
                                        },
                                        onShareItem = ::shareMediaItem,
                                        onOpenExternal = ::openInExternalPlayer,
                                    )
                                } else {
                                    LibraryTab(
                                        state = state,
                                        palette = palette,
                                        vm = vm,
                                        onOpenSettings = { vm.setSettingsOpen(true) },
                                        onOpenUpdate = vm::openAppUpdateDialog,
                                        onPickFiles = { filePicker.launch(arrayOf("audio/*", "video/*")) },
                                        onPickFolder = { folderPicker.launch(null) },
                                        onScanDevice = triggerDeviceScan,
                                        onShareItem = ::shareMediaItem,
                                        onOpenExternal = ::openInExternalPlayer,
                                    )
                                }
                            }
                        }
                    }

                    if (state.settingsOpen && !isInPip) {
                        SettingsScreen(
                            state = state,
                            palette = palette,
                            vm = vm,
                            onClose = { vm.setSettingsOpen(false) },
                            onOpenSupport = {
                                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(KOFI_URL))) }
                            },
                        )
                    }

                    if (state.studioOpen && !isInPip) {
                        CustomizationStudioScreen(
                            state = state,
                            palette = palette,
                            vm = vm,
                            onClose = { vm.setStudioOpen(false) },
                        )
                    }

                    val activeItem = state.currentPlayerItem
                    if (activeItem != null && (playerSheetVisible || state.fullPlayerOpen || isInPip)) {
                        PlayerScreen(
                            state = state,
                            player = player,
                            palette = palette,
                            isInPipMode = isInPip,
                            gesturesEnabled = state.gesturesEnabled,
                            expandProgress = { if (isInPip) 1f else expandAnim.value },
                            onSheetDragStart = onSheetDragStart,
                            onSheetDragDelta = onSheetDragDelta,
                            onSheetDragEnd = { velY -> onSheetDragEnd(velY, true) },
                            onClose = onRequestCloseFullPlayer,
                            onEnterPip = ::enterVideoPip,
                            onTogglePlayPause = vm::togglePlayPause,
                            onSeekTo = vm::seekTo,
                            onSeekBy = vm::seekBy,
                            onStepQueue = vm::stepQueue,
                            onSelectQueueItem = { vm.playItem(it, forceFullScreen = true) },
                            onSetSpeed = vm::setPlaybackSpeed,
                            onTempSpeed = vm::setTemporarySpeed,
                            onToggleSubs = vm::toggleSubtitles,
                            onToggleAutoNext = vm::toggleAutoNext,
                            onOpenExternal = ::openInExternalPlayer,
                            onShare = ::shareMediaItem,
                            onToggleShuffle = vm::toggleShuffle,
                            onCycleRepeat = vm::cycleRepeatMode,
                            onSetSleep = vm::setSleepTimer,
                            onLoadLyrics = { vm.loadLyricsForCurrent(force = true) },
                            onAdjustLyricsOffset = vm::adjustLyricsOffset,
                            onOpenLyricsEditor = { vm.setLyricsEditorOpen(true) },
                            onCloseLyricsEditor = { vm.setLyricsEditorOpen(false) },
                            onSaveManualLyrics = vm::saveManualLyrics,
                            onToggleAudioFxEnabled = vm::toggleAudioFxEnabled,
                            onSelectAudioFxPreset = vm::setAudioFxPreset,
                            onSetPitch = vm::setPlaybackPitch,
                            onSetReverb = vm::setReverbPct,
                            onSelectEqPreset = vm::setEqPreset,
                            onSetEqBand = vm::setEqBand,
                            onSetBassBoost = vm::setBassBoost,
                            onSelectAudioTrack = vm::selectAudioTrack,
                            onToggleFavorite = { vm.toggleFavorite(activeItem) },
                            onTogglePlaylist = { plId -> vm.toggleItemInPlaylist(plId, activeItem.id) },
                        )
                    }

                    val updTag = state.appUpdateTag
                    if (state.appUpdateDialogOpen && updTag != null) {
                        val updErr = state.appUpdateError
                        AlertDialog(
                            onDismissRequest = { if (!state.appUpdateDownloading) vm.dismissAppUpdateDialog() },
                            containerColor = palette.card,
                            titleContentColor = palette.textPrimary,
                            textContentColor = palette.textMuted,
                            title = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = palette.accent)
                                    Text(
                                        text = I18n.tr(state.lang, "app_upd_title", "v" to updTag),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 17.sp,
                                    )
                                }
                            },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    val sizeLabel = if (state.appUpdateApkSize > 0L) " · ${MainViewModel.formatSize(state.appUpdateApkSize)}" else ""
                                    Text(
                                        text = I18n.tr(state.lang, "app_upd_current", "cur" to BuildConfig.VERSION_NAME, "new" to updTag) + sizeLabel,
                                        color = palette.textPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    if (state.appUpdateNotes.isNotBlank() && !state.appUpdateDownloading) {
                                        val richNotes = remember(state.appUpdateNotes, state.lang, palette.textPrimary, palette.textMuted) {
                                            buildRichChangelog(state.appUpdateNotes, state.lang, palette.textPrimary, palette.textMuted)
                                        }
                                        if (richNotes.isNotEmpty()) {
                                            Surface(
                                                shape = RoundedCornerShape(uiShape.chip),
                                                color = palette.inputBg,
                                                border = BorderStroke(1.dp, palette.cardBorder),
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(max = 230.dp)
                                                        .verticalScroll(rememberScrollState())
                                                        .padding(11.dp),
                                                ) {
                                                    Text(
                                                        text = richNotes,
                                                        fontSize = 12.sp,
                                                        lineHeight = 17.5.sp,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (state.appUpdateDownloading) {
                                        Text(
                                            text = I18n.tr(state.lang, "app_upd_downloading"),
                                            color = palette.textPrimary,
                                            fontSize = 12.5.sp,
                                        )
                                        LinearProgressIndicator(
                                            progress = { state.appUpdateProgress.coerceIn(0f, 1f) },
                                            color = palette.accent,
                                            trackColor = palette.cardBorder,
                                            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                                        )
                                        val pct = (state.appUpdateProgress * 100f).toInt().coerceIn(0, 100)
                                        val dlStr = MainViewModel.formatSize(state.appUpdateDownloadedBytes)
                                        val totStr = if (state.appUpdateTotalBytes > 0L) " / ${MainViewModel.formatSize(state.appUpdateTotalBytes)}" else ""
                                        Text(
                                            text = "$pct% · $dlStr$totStr",
                                            color = palette.textMuted,
                                            fontSize = 12.sp,
                                        )
                                    }
                                    if (!updErr.isNullOrBlank()) {
                                        Text(
                                            text = updErr,
                                            color = Color(0xFFFF6B6B),
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                            },
                            confirmButton = {
                                if (!state.appUpdateDownloading) {
                                    Button(
                                        onClick = vm::startInAppUpdate,
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                    ) {
                                        Text(I18n.tr(state.lang, "app_upd_now"), color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                }
                            },
                            dismissButton = {
                                if (state.appUpdateDownloading) {
                                    TextButton(onClick = vm::cancelAppUpdateDownload) {
                                        Text(I18n.tr(state.lang, "del_cancel"), color = Color(0xFFFF6B6B))
                                    }
                                } else {
                                    TextButton(onClick = vm::dismissAppUpdateDialog) {
                                        Text(I18n.tr(state.lang, "app_upd_later"), color = palette.textMuted)
                                    }
                                }
                            },
                        )
                    }

                    state.duplicateItem?.let { dup ->
                        AlertDialog(
                            onDismissRequest = vm::dismissDuplicate,
                            containerColor = palette.card,
                            titleContentColor = palette.textPrimary,
                            textContentColor = palette.textMuted,
                            title = { Text(I18n.tr(state.lang, "dup_title"), fontWeight = FontWeight.Bold) },
                            text = { Text(dup.title) },
                            confirmButton = {
                                Button(
                                    onClick = { vm.dismissDuplicate(); vm.setActiveTab(1); vm.playItem(dup) },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                ) {
                                    Text(I18n.tr(state.lang, "dup_open"), color = Color.White)
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { vm.dismissDuplicate(); vm.startDownload(ignoreDuplicate = true) }) {
                                    Text(I18n.tr(state.lang, "dup_again"), color = palette.textPrimary)
                                }
                            },
                        )
                    }

                    state.editTagTarget?.let { target ->
                        var tVal by remember(target.id) { mutableStateOf(target.title) }
                        var aVal by remember(target.id) { mutableStateOf(target.channel) }
                        AlertDialog(
                            onDismissRequest = { vm.openTagEditor(null) },
                            containerColor = palette.card,
                            title = { Text(I18n.tr(state.lang, "edit_tags"), color = palette.textPrimary, fontWeight = FontWeight.Bold) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = tVal,
                                        onValueChange = { tVal = it },
                                        label = { Text(I18n.tr(state.lang, "tag_title")) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    TextButton(onClick = { tVal = PlatformResolver.stripTitleJunk(tVal) }) {
                                        Text(I18n.tr(state.lang, "tag_clean"), color = palette.accent, fontSize = 12.sp)
                                    }
                                    OutlinedTextField(
                                        value = aVal,
                                        onValueChange = { aVal = it },
                                        label = { Text(I18n.tr(state.lang, "tag_artist")) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = { vm.saveItemTags(target.id, tVal, aVal) },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                ) { Text("OK", color = Color.White) }
                            },
                            dismissButton = {
                                TextButton(onClick = { vm.openTagEditor(null) }) {
                                    Text(I18n.tr(state.lang, "del_cancel"), color = palette.textMuted)
                                }
                            },
                        )
                    }

                    if (state.wifiBlockedParams != null) {
                        AlertDialog(
                            onDismissRequest = vm::dismissWifiBlocked,
                            containerColor = palette.card,
                            titleContentColor = palette.textPrimary,
                            textContentColor = palette.textMuted,
                            title = { Text(I18n.tr(state.lang, "wifi_only"), fontWeight = FontWeight.Bold) },
                            text = { Text(I18n.tr(state.lang, "wifi_only_blocked")) },
                            confirmButton = {
                                Button(
                                    onClick = vm::confirmCellularDownload,
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                ) {
                                    Text(I18n.tr(state.lang, "download_anyway"), color = Color.White)
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = vm::dismissWifiBlocked) {
                                    Text(I18n.tr(state.lang, "del_cancel"), color = palette.textMuted)
                                }
                            }
                        )
                    }

                    // #5 Selective Playlist Picker Dialog
                    if (state.playlistPickerOpen) {
                        AlertDialog(
                            onDismissRequest = vm::dismissPlaylistPicker,
                            containerColor = palette.card,
                            title = {
                                Column {
                                    Text(
                                        text = state.playlistPickerTitle.ifBlank { I18n.tr(state.lang, "playlist_pick_title") },
                                        color = palette.textPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!state.playlistPickerLoading && state.playlistPickerEntries.isNotEmpty()) {
                                        Text(
                                            text = "${state.playlistPickerSelected.size} / ${state.playlistPickerEntries.size}",
                                            color = palette.textMuted,
                                            fontSize = 11.5.sp,
                                        )
                                    }
                                }
                            },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    when {
                                        state.playlistPickerLoading -> {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                CircularProgressIndicator(color = palette.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
                                                Spacer(Modifier.width(10.dp))
                                                Text(I18n.tr(state.lang, "playlist_pick_loading"), color = palette.textMuted, fontSize = 13.sp)
                                            }
                                        }
                                        state.playlistPickerEntries.isEmpty() -> {
                                            Text(I18n.tr(state.lang, "playlist_pick_empty"), color = palette.textMuted, fontSize = 13.sp)
                                        }
                                        else -> {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                val allSel = state.playlistPickerSelected.size == state.playlistPickerEntries.size
                                                TextButton(
                                                    onClick = { vm.selectAllPlaylistPicker(!allSel) },
                                                    contentPadding = PaddingValues(horizontal = 6.dp),
                                                ) {
                                                    Text(
                                                        I18n.tr(state.lang, if (allSel) "playlist_deselect_all" else "playlist_select_all"),
                                                        color = palette.accent,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                }
                                            }
                                            LazyColumn(
                                                modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
                                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                            ) {
                                                items(state.playlistPickerEntries, key = { it.id }) { entry ->
                                                    val checked = entry.id in state.playlistPickerSelected
                                                    Surface(
                                                        shape = RoundedCornerShape(uiShape.chip),
                                                        color = if (checked) palette.accent.copy(alpha = 0.14f) else palette.inputBg,
                                                        border = BorderStroke(1.dp, if (checked) palette.accent else palette.cardBorder),
                                                        onClick = { vm.togglePlaylistPickerEntry(entry.id) },
                                                        modifier = Modifier.fillMaxWidth(),
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                        ) {
                                                            Icon(
                                                                imageVector = if (checked) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                                                                contentDescription = null,
                                                                tint = if (checked) palette.accent else palette.textMuted,
                                                                modifier = Modifier.size(20.dp),
                                                            )
                                                            Spacer(Modifier.width(8.dp))
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text(entry.title, color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                                val m = listOfNotNull(
                                                                    entry.channel.takeIf { it.isNotBlank() },
                                                                    entry.durationSec.takeIf { it > 0L }?.let { MainViewModel.formatDuration(it) },
                                                                ).joinToString(" · ")
                                                                if (m.isNotBlank()) Text(m, color = palette.textMuted, fontSize = 10.5.sp, maxLines = 1)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            SettingsSwitchRow(
                                                label = I18n.tr(state.lang, "playlist_auto_create"),
                                                checked = state.playlistPickerAutoCreate,
                                                palette = palette,
                                                onToggle = vm::togglePlaylistPickerAutoCreate,
                                            )
                                        }
                                    }
                                }
                            },
                            confirmButton = {
                                if (!state.playlistPickerLoading && state.playlistPickerSelected.isNotEmpty()) {
                                    Button(
                                        onClick = vm::downloadSelectedPlaylistEntries,
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                    ) {
                                        Text(
                                            I18n.tr(state.lang, "playlist_dl_selected", "n" to state.playlistPickerSelected.size),
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = vm::dismissPlaylistPicker) {
                                    Text(I18n.tr(state.lang, "del_cancel"), color = palette.textMuted)
                                }
                            },
                        )
                    }

                    // #3 Built-in Audio/Video Cutter + Set as Ringtone Dialog
                    state.cutterTarget?.let { target ->
                        val maxSec = target.durationSec.coerceAtLeast(5L).toFloat()
                        var startSec by remember(target.id) { mutableFloatStateOf(0f) }
                        var endSec by remember(target.id) { mutableFloatStateOf(minOf(maxSec, 30f)) }
                        val clipDur = (endSec - startSec).coerceAtLeast(1f)
                        AlertDialog(
                            onDismissRequest = vm::closeCutter,
                            containerColor = palette.card,
                            title = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.ContentCut, contentDescription = null, tint = palette.accent)
                                    Text(I18n.tr(state.lang, "cutter_title"), color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.5.sp)
                                }
                            },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(target.title, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    // Waveform slice visual preview
                                    Surface(
                                        shape = RoundedCornerShape(uiShape.chip),
                                        color = palette.inputBg,
                                        border = BorderStroke(1.dp, palette.cardBorder),
                                        modifier = Modifier.fillMaxWidth().height(54.dp),
                                    ) {
                                        val bars = state.cutterWaveform.ifEmpty { WaveformRepo.placeholder(target.id, 44) }
                                        val sFrac = (startSec / maxSec).coerceIn(0f, 1f)
                                        val eFrac = (endSec / maxSec).coerceIn(sFrac, 1f)
                                        Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 8.dp)) {
                                            val bw = size.width / bars.size.coerceAtLeast(1)
                                            bars.forEachIndexed { idx, amp ->
                                                val f = idx.toFloat() / bars.size.coerceAtLeast(1)
                                                val inside = f in sFrac..eFrac
                                                val bh = (amp * size.height).coerceAtLeast(4f)
                                                drawRoundRect(
                                                    color = if (inside) palette.accent else palette.textMuted.copy(alpha = 0.28f),
                                                    topLeft = Offset(idx * bw + 1f, (size.height - bh) / 2f),
                                                    size = Size((bw - 2.2f).coerceAtLeast(1.5f), bh),
                                                    cornerRadius = CornerRadius(2f, 2f),
                                                )
                                            }
                                        }
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${I18n.tr(state.lang, "cutter_start")}: ${MainViewModel.formatDuration(startSec.toLong())}", color = palette.textMuted, fontSize = 11.5.sp)
                                        Text("${I18n.tr(state.lang, "cutter_duration")}: ${MainViewModel.formatDuration(clipDur.toLong())}", color = palette.accent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                        Text("${I18n.tr(state.lang, "cutter_end")}: ${MainViewModel.formatDuration(endSec.toLong())}", color = palette.textMuted, fontSize = 11.5.sp)
                                    }
                                    Slider(
                                        value = startSec,
                                        onValueChange = { startSec = it.coerceAtMost((endSec - 1f).coerceAtLeast(0f)) },
                                        valueRange = 0f..maxSec,
                                        enabled = !state.cutterBusy,
                                        colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent),
                                    )
                                    Slider(
                                        value = endSec,
                                        onValueChange = { endSec = it.coerceAtLeast((startSec + 1f).coerceAtMost(maxSec)) },
                                        valueRange = 0f..maxSec,
                                        enabled = !state.cutterBusy,
                                        colors = SliderDefaults.colors(thumbColor = palette.accentSecondary, activeTrackColor = palette.accentSecondary),
                                    )
                                    if (state.cutterBusy) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                            Text(I18n.tr(state.lang, "cutter_processing"), color = palette.textMuted, fontSize = 12.sp)
                                        }
                                    }
                                    if (target.kind == "audio") {
                                        OutlinedButton(
                                            onClick = {
                                                vm.runCutter(startSec, endSec, setAsRingtone = true) {
                                                    runCatching {
                                                        startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
                                                    }
                                                }
                                            },
                                            enabled = !state.cutterBusy,
                                            border = BorderStroke(1.dp, palette.accent),
                                            shape = RoundedCornerShape(uiShape.chip),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(I18n.tr(state.lang, "cutter_set_ringtone"), color = palette.accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = { vm.runCutter(startSec, endSec, setAsRingtone = false) {} },
                                    enabled = !state.cutterBusy,
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                ) { Text(I18n.tr(state.lang, "cutter_save_clip"), color = Color.White, fontWeight = FontWeight.Bold) }
                            },
                            dismissButton = {
                                TextButton(onClick = vm::closeCutter, enabled = !state.cutterBusy) {
                                    Text(I18n.tr(state.lang, "del_cancel"), color = palette.textMuted)
                                }
                            },
                        )
                    }

                    state.deleteTarget?.let { target ->
                        AlertDialog(
                            onDismissRequest = { vm.askRemoveItem(null) },
                            containerColor = palette.card,
                            titleContentColor = palette.textPrimary,
                            textContentColor = palette.textMuted,
                            title = { Text(I18n.tr(state.lang, "del_title"), fontWeight = FontWeight.Bold) },
                            text = { Text(I18n.tr(state.lang, "del_msg", "name" to target.title)) },
                            confirmButton = {
                                Button(
                                    onClick = { vm.confirmRemoveItem(deleteFromDevice = true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                ) {
                                    Text(I18n.tr(state.lang, "del_from_disk"), color = Color.White)
                                }
                            },
                            dismissButton = {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(onClick = { vm.askRemoveItem(null) }) {
                                        Text(I18n.tr(state.lang, "del_cancel"), color = palette.textMuted)
                                    }
                                    OutlinedButton(
                                        onClick = { vm.confirmRemoveItem(deleteFromDevice = false) },
                                        border = BorderStroke(1.dp, palette.cardBorder),
                                    ) {
                                        Text(I18n.tr(state.lang, "del_from_list"), color = palette.textPrimary)
                                    }
                                }
                            }
                        )
                    }
                }
            }
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val st = vm.ui.value
        if (st.fullPlayerOpen && st.currentPlayerItem?.kind == "video" && st.isPlaying) {
            enterVideoPip()
        }
    }

    private fun enterVideoPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(PlaybackService.EXTRA_OPEN_PLAYER, false)) {
            vm.openPlayerFromNotification()
            return
        }
        val playId = intent.getStringExtra(DownloadService.EXTRA_PLAY_ITEM_ID)
        if (!playId.isNullOrBlank()) {
            vm.playItemById(playId)
            return
        }
        val fromQuick = intent.getStringExtra(QuickShareActivity.EXTRA_SHARED_URL)
        if (!fromQuick.isNullOrBlank()) {
            vm.handleSharedText(fromQuick)
            return
        }
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!shared.isNullOrBlank()) vm.handleSharedText(shared)
        }
    }

    private fun resolveShareableUri(item: MediaItem): Uri? = try {
        val raw = Uri.parse(item.uriString)
        if (raw.scheme == "file") {
            val f = File(raw.path ?: return null)
            FileProvider.getUriForFile(this, "${packageName}.provider", f)
        } else raw
    } catch (_: Exception) { null }

    private fun openInExternalPlayer(item: MediaItem) {
        val uri = resolveShareableUri(item) ?: return
        val mime = LibraryRepo.mimeForExt(item.ext, item.kind)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(viewIntent, item.title))
        } catch (_: Exception) {
            Toast.makeText(this, item.displayName, Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchApkInstaller(apkFile: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(this, "${packageName}.provider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }.onFailure { err ->
            Toast.makeText(
                this,
                I18n.tr(vm.ui.value.lang, "app_upd_dl_err", "err" to (err.message ?: "install")),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private fun shareMediaItem(item: MediaItem) {
        val uri = resolveShareableUri(item) ?: return
        val mime = LibraryRepo.mimeForExt(item.ext, item.kind)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, item.title)
            clipData = android.content.ClipData.newRawUri(item.displayName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(Intent.createChooser(sendIntent, item.title)) }
    }
}

@SuppressLint("BatteryLife")
@Composable
private fun SettingsScreen(
    state: UiState,
    palette: AppPalette,
    vm: MainViewModel,
    onClose: () -> Unit,
    onOpenSupport: () -> Unit,
) {
    BackHandler { onClose() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var langMenuOpen by remember { mutableStateOf(false) }
    var ignoringBattery by remember {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        mutableStateOf(pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true)
    }

    // Re-check battery exemption & floating 1-click permissions when user returns from system settings
    DisposableEffect(lifecycleOwner) {
        vm.refreshFloatingPermissions()
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_RESUME) {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                ignoringBattery = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
                vm.refreshFloatingPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        if (palette.isAnimated) {
            AnimatedThemeBackdrop(
                palette = palette,
                reducedMotion = state.reducedMotion,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.textPrimary)
                }
                Text(I18n.tr(state.lang, "settings"), color = palette.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }

            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 1. Appearance — Sleek Customization Studio Hero Card + core display options
                val uiShape = LocalUiShape.current
                SettingsCard(title = I18n.tr(state.lang, "set_appearance"), palette = palette) {
                    Surface(
                        shape = RoundedCornerShape(uiShape.card),
                        color = palette.accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.55f)),
                        onClick = { vm.setStudioOpen(true) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(uiShape.chip),
                                color = palette.accent,
                                modifier = Modifier.size(42.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Palette, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = I18n.tr(state.lang, "studio_open"),
                                        color = palette.textPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (palette.isAnimated) {
                                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = palette.accent, modifier = Modifier.size(14.dp))
                                    }
                                }
                                Text(
                                    text = I18n.tr(state.lang, "studio_sub"),
                                    color = palette.textMuted,
                                    fontSize = 11.5.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(I18n.tr(state.lang, "language_label"), color = palette.textPrimary, fontSize = 14.sp)
                        Box {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = palette.inputBg,
                                border = BorderStroke(1.dp, palette.cardBorder),
                                onClick = { langMenuOpen = true },
                            ) {
                                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Language, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    val curName = if (state.langPref == I18n.LANG_AUTO) I18n.tr(state.lang, "lang_auto")
                                    else I18n.LANGS[state.lang] ?: "English"
                                    Text(curName, color = palette.textPrimary, fontSize = 13.sp)
                                }
                            }
                            DropdownMenu(expanded = langMenuOpen, onDismissRequest = { langMenuOpen = false }, containerColor = palette.card) {
                                DropdownMenuItem(
                                    text = { Text(I18n.tr(state.lang, "lang_auto"), color = if (state.langPref == I18n.LANG_AUTO) palette.accent else palette.textPrimary) },
                                    onClick = { langMenuOpen = false; vm.setLang(I18n.LANG_AUTO) }
                                )
                                I18n.LANGS.forEach { (code, label) ->
                                    DropdownMenuItem(
                                        text = { Text(label, color = if (state.langPref == code) palette.accent else palette.textPrimary) },
                                        onClick = { langMenuOpen = false; vm.setLang(code) }
                                    )
                                }
                            }
                        }
                    }

                    // Start screen picker (Download vs Library)
                    Text(I18n.tr(state.lang, "start_tab_label"), color = palette.textMuted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoicePill(state.startTab == 0, I18n.tr(state.lang, "tab_download"), palette) { vm.setStartTab(0) }
                        ChoicePill(state.startTab == 1, I18n.tr(state.lang, "tab_library"), palette) { vm.setStartTab(1) }
                    }

                    // Library layout size picker
                    Text(I18n.tr(state.lang, "lib_layout_label"), color = palette.textMuted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        ChoicePill(state.libLayout == "compact", I18n.tr(state.lang, "layout_compact"), palette) { vm.setLibLayout("compact") }
                        ChoicePill(state.libLayout == "normal", I18n.tr(state.lang, "layout_normal"), palette) { vm.setLibLayout("normal") }
                        ChoicePill(state.libLayout == "grid", I18n.tr(state.lang, "layout_grid"), palette) { vm.setLibLayout("grid") }
                    }
                }

                // 2. Downloads
                val cookiesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) vm.importCookiesUri(uri)
                }
                val backupSavePicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                    if (uri != null) vm.exportBackup(uri)
                }
                val backupLoadPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) vm.importBackup(uri)
                }
                var historyOpen by remember { mutableStateOf(false) }
                var syncOpen by remember { mutableStateOf(false) }
                var pullUrl by remember { mutableStateOf("") }

                SettingsCard(title = I18n.tr(state.lang, "set_downloads"), palette = palette) {
                    SettingsSwitchRow(I18n.tr(state.lang, "wifi_only"), state.wifiOnly, palette, vm::toggleWifiOnly)
                    SettingsSwitchRow(I18n.tr(state.lang, "sponsorblock"), state.sponsorBlock, palette, vm::toggleSponsorBlock)
                    SettingsSwitchRow(I18n.tr(state.lang, "loudnorm_opt"), state.loudnorm, palette, vm::toggleLoudnorm)
                    SettingsSwitchRow(I18n.tr(state.lang, "dup_warn_opt"), state.dupWarnEnabled, palette, vm::toggleDupWarn)
                    Text(I18n.tr(state.lang, "turbo_dl_label"), color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        ChoicePill(state.turboFragments <= 1, I18n.tr(state.lang, "turbo_off"), palette) { vm.setTurboFragments(1) }
                        ChoicePill(state.turboFragments == 4, I18n.tr(state.lang, "turbo_4"), palette) { vm.setTurboFragments(4) }
                        ChoicePill(state.turboFragments >= 8, I18n.tr(state.lang, "turbo_8"), palette) { vm.setTurboFragments(8) }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = { cookiesPicker.launch(arrayOf("text/plain", "*/*")) },
                            border = BorderStroke(1.dp, palette.cardBorder),
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = I18n.tr(state.lang, if (state.cookiesLoaded) "cookies_loaded" else "cookies_file"),
                                color = if (state.cookiesLoaded) palette.okGreen else palette.textPrimary,
                                fontSize = 12.sp,
                            )
                        }
                        if (state.cookiesLoaded) {
                            TextButton(onClick = vm::clearCookies) { Text(I18n.tr(state.lang, "cookies_clear"), color = Color(0xFFFF6B6B), fontSize = 12.sp) }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.inputBg,
                        border = BorderStroke(1.dp, if (ignoringBattery) palette.okGreen.copy(alpha = 0.5f) else palette.cardBorder),
                        onClick = {
                            if (!ignoringBattery) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                            data = Uri.parse("package:${context.packageName}")
                                        }
                                    )
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Default.BatteryChargingFull, contentDescription = null, tint = if (ignoringBattery) palette.okGreen else palette.textMuted)
                            Text(
                                text = I18n.tr(state.lang, if (ignoringBattery) "battery_opt_done" else "battery_opt"),
                                color = if (ignoringBattery) palette.okGreen else palette.textPrimary,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }

                // 2b. Floating 1-Click Button over YouTube / TikTok / Chrome (100% configurable + guided 2-step wizard!)
                SettingsCard(title = I18n.tr(state.lang, "float_btn_title"), palette = palette) {
                    Text(I18n.tr(state.lang, "float_btn_sub"), color = palette.textMuted, fontSize = 11.5.sp)
                    SettingsSwitchRow(
                        label = I18n.tr(state.lang, "float_btn_enable"),
                        checked = state.floatingBtnEnabled,
                        palette = palette,
                        onToggle = {
                            if (state.floatingBtnEnabled) {
                                vm.setFloatingBtnEnabled(false)
                            } else if (!vm.setFloatingBtnEnabled(true)) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                    )
                                }
                            }
                        },
                    )

                    // Step 1: Overlay permission
                    Surface(
                        shape = RoundedCornerShape(uiShape.chip),
                        color = palette.inputBg,
                        border = BorderStroke(1.dp, if (state.overlayPermGranted) palette.okGreen.copy(alpha = 0.6f) else palette.cardBorder),
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(I18n.tr(state.lang, "float_perm_overlay"), color = palette.textPrimary, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                            Text(
                                text = I18n.tr(state.lang, if (state.overlayPermGranted) "float_perm_ok" else "float_perm_grant"),
                                color = if (state.overlayPermGranted) palette.okGreen else palette.accent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    // Step 2: Accessibility 1-click capture
                    Surface(
                        shape = RoundedCornerShape(uiShape.chip),
                        color = palette.inputBg,
                        border = BorderStroke(1.dp, if (state.accessibilityPermGranted) palette.okGreen.copy(alpha = 0.6f) else palette.cardBorder),
                        onClick = {
                            runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(I18n.tr(state.lang, "float_perm_a11y"), color = palette.textPrimary, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                            Text(
                                text = I18n.tr(state.lang, if (state.accessibilityPermGranted) "float_perm_ok" else "float_perm_grant"),
                                color = if (state.accessibilityPermGranted) palette.okGreen else palette.accent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    // Android 13+/HyperOS restricted settings hint
                    if (!state.accessibilityPermGranted) {
                        Surface(
                            shape = RoundedCornerShape(uiShape.chip),
                            color = palette.accent.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.30f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(I18n.tr(state.lang, "float_restricted_hint"), color = palette.textMuted, fontSize = 11.sp, lineHeight = 15.sp)
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                            )
                                        }
                                    },
                                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f)),
                                    shape = RoundedCornerShape(uiShape.chip),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(I18n.tr(state.lang, "float_open_app_info"), color = palette.accent, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    Text(I18n.tr(state.lang, "float_action_label"), color = palette.textMuted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        ChoicePill(state.floatingBtnAction == "sheet", I18n.tr(state.lang, "float_act_sheet"), palette) { vm.setFloatingBtnAction("sheet") }
                        ChoicePill(state.floatingBtnAction == "audio", I18n.tr(state.lang, "float_act_audio"), palette) { vm.setFloatingBtnAction("audio") }
                        ChoicePill(state.floatingBtnAction == "video", I18n.tr(state.lang, "float_act_video"), palette) { vm.setFloatingBtnAction("video") }
                    }
                    SettingsSwitchRow(I18n.tr(state.lang, "float_autohide"), state.floatingBtnAutohide, palette, vm::toggleFloatingBtnAutohide)
                }

                // 3. Player
                SettingsCard(title = I18n.tr(state.lang, "set_player"), palette = palette) {
                    SettingsSwitchRow(I18n.tr(state.lang, "gestures_opt"), state.gesturesEnabled, palette, vm::toggleGestures)
                    SettingsSwitchRow(I18n.tr(state.lang, "resume_pos"), state.resumeEnabled, palette, vm::toggleResumeEnabled)
                    SettingsSwitchRow(I18n.tr(state.lang, "player_autonext"), state.autoNext, palette, vm::toggleAutoNext)
                    SettingsSwitchRow(I18n.tr(state.lang, "lyrics_auto"), state.autoLyrics, palette, vm::toggleAutoLyrics)
                    SettingsSwitchRow(I18n.tr(state.lang, "sleep_fade_opt"), state.sleepFadeOut, palette, vm::toggleSleepFadeOut)
                    SettingsSwitchRow(I18n.tr(state.lang, "shake_skip_opt"), state.shakeToSkip, palette, vm::toggleShakeToSkip)
                    if (state.shakeToSkip) {
                        Text(I18n.tr(state.lang, "shake_sens_label"), color = palette.textMuted, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ChoicePill(state.shakeSensitivity == "low", I18n.tr(state.lang, "shake_low"), palette) { vm.setShakeSensitivity("low") }
                            ChoicePill(state.shakeSensitivity == "med", I18n.tr(state.lang, "shake_med"), palette) { vm.setShakeSensitivity("med") }
                            ChoicePill(state.shakeSensitivity == "high", I18n.tr(state.lang, "shake_high"), palette) { vm.setShakeSensitivity("high") }
                        }
                    }

                    // Configurable Library Track Swipe Actions
                    SettingsSwitchRow(I18n.tr(state.lang, "swipe_actions_opt"), state.swipeActionsEnabled, palette, vm::toggleSwipeActionsEnabled)
                    if (state.swipeActionsEnabled) {
                        val swipeOpts = listOf(
                            "play_next" to "swipe_act_play_next",
                            "favorite" to "swipe_act_favorite",
                            "playlist" to "swipe_act_playlist",
                            "off" to "swipe_act_off",
                        )
                        Text(I18n.tr(state.lang, "swipe_left_label"), color = palette.textMuted, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            swipeOpts.forEach { (k, tk) ->
                                ChoicePill(state.swipeLeftAction == k, I18n.tr(state.lang, tk), palette) { vm.setSwipeLeftAction(k) }
                            }
                        }
                        Text(I18n.tr(state.lang, "swipe_right_label"), color = palette.textMuted, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            swipeOpts.forEach { (k, tk) ->
                                ChoicePill(state.swipeRightAction == k, I18n.tr(state.lang, tk), palette) { vm.setSwipeRightAction(k) }
                            }
                        }
                    }

                    Text(I18n.tr(state.lang, "crossfade_label"), color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf(0, 2, 3, 4, 5).forEach { sec ->
                            val lbl = if (sec == 0) I18n.tr(state.lang, "crossfade_off") else I18n.tr(state.lang, "crossfade_sec", "n" to sec)
                            ChoicePill(state.crossfadeSec == sec, lbl, palette) { vm.setCrossfadeSec(sec) }
                        }
                    }
                    SettingsSwitchRow(I18n.tr(state.lang, "audio_fx_enable"), state.audioFxEnabled, palette, vm::toggleAudioFxEnabled)
                    if (state.audioFxEnabled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            listOf("normal" to "fx_normal", "slowed" to "fx_slowed", "nightcore" to "fx_nightcore", "space8d" to "fx_8d").forEach { (k, tk) ->
                                ChoicePill(state.audioFxPreset == k, I18n.tr(state.lang, tk), palette) { vm.setAudioFxPreset(k) }
                            }
                        }
                    }
                    Text(I18n.tr(state.lang, "eq_title"), color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("flat", "bass", "rock", "pop", "vocal", "night").forEach { p ->
                            ChoicePill(state.eqPreset == p, I18n.tr(state.lang, "eq_$p"), palette) { vm.setEqPreset(p) }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(I18n.tr(state.lang, "eq_bass_boost"), color = palette.textMuted, fontSize = 12.sp, modifier = Modifier.width(84.dp))
                        Slider(
                            value = state.bassBoost.toFloat(),
                            onValueChange = { vm.setBassBoost(it.toInt()) },
                            valueRange = 0f..100f,
                            enabled = state.audioFxEnabled,
                            colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent),
                            modifier = Modifier.weight(1f),
                        )
                        Text("${state.bassBoost}%", color = palette.textPrimary, fontSize = 11.sp, modifier = Modifier.width(38.dp))
                    }
                }

                // 4. Data & About (QR Wi-Fi Transfer, Storage, Stats, Backup, Sync, History)
                SettingsCard(title = I18n.tr(state.lang, "set_data"), palette = palette) {
                    Text(I18n.tr(state.lang, "wifi_transfer"), color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    Text(I18n.tr(state.lang, "wifi_hint"), color = palette.textMuted, fontSize = 11.5.sp)
                    Button(
                        onClick = vm::toggleWifiServer,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.QrCode2, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(I18n.tr(state.lang, if (state.wifiServerRunning) "wifi_stop" else "wifi_start"), color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    if (state.wifiServerRunning && state.wifiServerUrl.isNotBlank()) {
                        val qrBmp = remember(state.wifiServerUrl) { QrHelper.makeBitmap(state.wifiServerUrl, boxSize = 7, border = 2) }
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Image(
                                bitmap = qrBmp.asImageBitmap(),
                                contentDescription = "QR",
                                modifier = Modifier.size(180.dp).clip(RoundedCornerShape(12.dp)),
                            )
                            Text(state.wifiServerUrl, color = palette.textMuted, fontSize = 11.sp)
                        }
                    }
                    Text(I18n.tr(state.lang, "wifi_pull_hint"), color = palette.textMuted, fontSize = 11.5.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = pullUrl,
                            onValueChange = { pullUrl = it },
                            singleLine = true,
                            placeholder = { Text("http://192.168.../?t=...", fontSize = 11.sp) },
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = { vm.pullFromPcUrl(pullUrl) },
                            enabled = !state.wifiPullBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.card),
                            border = BorderStroke(1.dp, palette.cardBorder),
                        ) { Text(I18n.tr(state.lang, "wifi_fetch"), color = palette.textPrimary, fontSize = 12.sp) }
                    }
                    if (state.wifiPullMessage.isNotBlank()) Text(state.wifiPullMessage, color = palette.okGreen, fontSize = 11.5.sp)

                    Spacer(Modifier.height(4.dp))
                    Text(I18n.tr(state.lang, "storage_title"), color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(I18n.tr(state.lang, "storage_video", "size" to MainViewModel.formatSize(state.storage.videoBytes), "n" to state.storage.videoCount), color = palette.textMuted, fontSize = 12.sp)
                    Text(I18n.tr(state.lang, "storage_audio", "size" to MainViewModel.formatSize(state.storage.audioBytes), "n" to state.storage.audioCount), color = palette.textMuted, fontSize = 12.sp)
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(I18n.tr(state.lang, "storage_cache", "size" to MainViewModel.formatSize(state.cacheSizeBytes)), color = palette.textMuted, fontSize = 12.sp)
                        OutlinedButton(onClick = vm::clearCache, border = BorderStroke(1.dp, palette.cardBorder), shape = RoundedCornerShape(9.dp)) {
                            Text(I18n.tr(state.lang, "clear_cache"), color = palette.textPrimary, fontSize = 11.5.sp)
                        }
                    }

                    Text(I18n.tr(state.lang, "stats_title"), color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${I18n.tr(state.lang, "stats_downloads", "n" to state.stats.downloadsTotal)} · ${I18n.tr(state.lang, "stats_listen_time", "t" to MainViewModel.formatDuration(state.stats.listenSeconds))}",
                        color = palette.textMuted, fontSize = 12.sp,
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { backupSavePicker.launch("savenook-backup.json") }, border = BorderStroke(1.dp, palette.cardBorder), modifier = Modifier.weight(1f)) {
                            Text(I18n.tr(state.lang, "backup_export"), color = palette.textPrimary, fontSize = 11.5.sp)
                        }
                        OutlinedButton(onClick = { backupLoadPicker.launch(arrayOf("application/json", "*/*")) }, border = BorderStroke(1.dp, palette.cardBorder), modifier = Modifier.weight(1f)) {
                            Text(I18n.tr(state.lang, "backup_import"), color = palette.textPrimary, fontSize = 11.5.sp)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { syncOpen = true }, border = BorderStroke(1.dp, palette.cardBorder), modifier = Modifier.weight(1f)) {
                            Text(I18n.tr(state.lang, "sync_playlists"), color = palette.textPrimary, fontSize = 11.5.sp)
                        }
                        OutlinedButton(onClick = { historyOpen = true }, border = BorderStroke(1.dp, palette.cardBorder), modifier = Modifier.weight(1f)) {
                            Text(I18n.tr(state.lang, "history_title"), color = palette.textPrimary, fontSize = 11.5.sp)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("SaveNook v${BuildConfig.VERSION_NAME} · GPL-3.0", color = palette.textMuted, fontSize = 12.sp)
                        if (state.appUpdateTag != null) {
                            Button(
                                onClick = vm::openAppUpdateDialog,
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                shape = RoundedCornerShape(9.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = I18n.tr(state.lang, "app_upd_install_btn", "v" to state.appUpdateTag),
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = { vm.checkAppUpdate(manual = true) },
                                enabled = !state.appUpdateChecking,
                                border = BorderStroke(1.dp, palette.cardBorder),
                                shape = RoundedCornerShape(9.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = I18n.tr(state.lang, if (state.appUpdateChecking) "app_upd_checking" else "app_upd_check_btn"),
                                    color = palette.textPrimary,
                                    fontSize = 11.5.sp,
                                )
                            }
                        }
                    }
                    Button(
                        onClick = onOpenSupport,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.kofiCoral),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Default.LocalCafe, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(cleanButtonLabel(I18n.tr(state.lang, "support")), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }

                if (historyOpen) {
                    AlertDialog(
                        onDismissRequest = { historyOpen = false },
                        containerColor = palette.card,
                        title = { Text(I18n.tr(state.lang, "history_title"), color = palette.textPrimary, fontWeight = FontWeight.Bold) },
                        text = {
                            LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(state.history.take(50)) { h ->
                                    Surface(shape = RoundedCornerShape(8.dp), color = palette.inputBg, onClick = { historyOpen = false; vm.setSettingsOpen(false); vm.setActiveTab(0); vm.onUrlChanged(h.url) }, modifier = Modifier.fillMaxWidth()) {
                                        Text("${h.title} · ${h.format}", color = palette.textPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
                                    }
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = vm::clearHistory) { Text(I18n.tr(state.lang, "history_clear"), color = Color(0xFFFF6B6B)) } },
                        dismissButton = { TextButton(onClick = { historyOpen = false }) { Text("OK", color = palette.textPrimary) } },
                    )
                }

                if (syncOpen) {
                    var newPlUrl by remember { mutableStateOf(state.urlText) }
                    AlertDialog(
                        onDismissRequest = { syncOpen = false },
                        containerColor = palette.card,
                        title = { Text(I18n.tr(state.lang, "sync_playlists"), color = palette.textPrimary, fontWeight = FontWeight.Bold) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (state.syncedPlaylists.isEmpty()) {
                                    Text(I18n.tr(state.lang, "sync_empty"), color = palette.textMuted, fontSize = 12.sp)
                                } else {
                                    state.syncedPlaylists.forEach { sp ->
                                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Text(sp.title, color = palette.textPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                            TextButton(onClick = { vm.syncPlaylistNow(sp) }) { Text(I18n.tr(state.lang, "sync_now"), color = palette.accent, fontSize = 11.sp) }
                                            IconButton(onClick = { vm.removeSyncedPlaylist(sp.id) }, modifier = Modifier.size(28.dp)) { Icon(Icons.Default.Close, contentDescription = null, tint = Color(0xFFFF6B6B), modifier = Modifier.size(16.dp)) }
                                        }
                                    }
                                }
                                OutlinedTextField(value = newPlUrl, onValueChange = { newPlUrl = it }, placeholder = { Text("https://...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                TextButton(onClick = { if (newPlUrl.startsWith("http")) { vm.addSyncedPlaylist(state.previewTitle.ifBlank { newPlUrl }, newPlUrl); newPlUrl = "" } }) {
                                    Text("+ Add", color = palette.accent)
                                }
                            }
                        },
                        confirmButton = {
                            Button(onClick = { state.syncedPlaylists.forEach(vm::syncPlaylistNow); syncOpen = false }, colors = ButtonDefaults.buttonColors(containerColor = palette.accent)) {
                                Text(I18n.tr(state.lang, "sync_all"), color = Color.White, fontSize = 12.sp)
                            }
                        },
                        dismissButton = { TextButton(onClick = { syncOpen = false }) { Text("OK", color = palette.textMuted) } },
                    )
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    palette: AppPalette,
    content: @Composable () -> Unit,
) {
    val uiShape = LocalUiShape.current
    val uiStyle = LocalUiStyle.current
    Surface(
        shape = RoundedCornerShape(uiShape.card),
        color = uiStyle.cardColor(palette),
        border = BorderStroke(1.dp, uiStyle.cardBorder(palette)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, color = palette.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    palette: AppPalette,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onToggle() }.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = palette.textPrimary, fontSize = 13.5.sp, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Switch(
            checked = checked,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = palette.accent),
        )
    }
}

@Composable
private fun DownloadTab(
    state: UiState,
    palette: AppPalette,
    vm: MainViewModel,
    onOpenSettings: () -> Unit,
    onOpenUpdate: () -> Unit,
    onOpenSupport: () -> Unit,
    onShareItem: (MediaItem) -> Unit,
    onOpenExternal: (MediaItem) -> Unit,
) {
    val context = LocalContext.current
    val uiShape = LocalUiShape.current
    val scroll = rememberScrollState()
    var moreOptionsOpen by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        vm.startDownload()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(scroll)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Unified 34dp top strip (v3.5.2 Fix #1: Update emerald badge + 6dp + Support + 6dp + Settings)
        val uiStyle = LocalUiStyle.current
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = I18n.tr(state.lang, "tab_download"),
                color = palette.textPrimary,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.appUpdateTag != null) {
                        Surface(
                            shape = RoundedCornerShape(uiShape.chip),
                            color = Color(0xFF16A34A),
                            onClick = onOpenUpdate,
                            modifier = Modifier.height(34.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 10.dp),
                            ) {
                                Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                Text(
                                    text = state.appUpdateTag,
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(uiShape.chip),
                        color = palette.kofiCoral,
                        onClick = onOpenSupport,
                        modifier = Modifier.height(34.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 11.dp),
                        ) {
                            Icon(Icons.Default.LocalCafe, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                            Text(
                                text = cleanButtonLabel(I18n.tr(state.lang, "support")),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(uiShape.chip),
                        color = uiStyle.cardColor(palette),
                        border = BorderStroke(1.dp, uiStyle.cardBorder(palette)),
                        onClick = onOpenSettings,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Settings, contentDescription = I18n.tr(state.lang, "settings"), tint = palette.textPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // URL / Search input — Search & Paste buttons are exact 50x50dp twins!
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = state.urlText,
                onValueChange = vm::onUrlChanged,
                placeholder = { Text(I18n.tr(state.lang, "url_placeholder"), color = palette.textMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                maxLines = 3,
                trailingIcon = {
                    if (state.urlText.isNotEmpty()) {
                        IconButton(onClick = { vm.onUrlChanged(""); vm.hideSearch() }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear", tint = palette.textMuted)
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = palette.inputBg,
                    unfocusedContainerColor = palette.inputBg,
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.cardBorder,
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary,
                    cursorColor = palette.accent,
                ),
                shape = RoundedCornerShape(uiShape.button),
                modifier = Modifier.weight(1f),
            )

            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                Surface(
                    shape = RoundedCornerShape(uiShape.button),
                    color = palette.card,
                    border = BorderStroke(1.dp, palette.cardBorder),
                    onClick = { vm.runSearch() },
                    modifier = Modifier.size(50.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Search, contentDescription = I18n.tr(state.lang, "search_btn"), tint = palette.textPrimary, modifier = Modifier.size(22.dp))
                    }
                }

                Surface(
                    shape = RoundedCornerShape(uiShape.button),
                    color = palette.card,
                    border = BorderStroke(1.dp, palette.cardBorder),
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val pasted = cb?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                        if (!pasted.isNullOrBlank()) vm.onUrlChanged(pasted.trim())
                    },
                    modifier = Modifier.size(50.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.ContentPaste, contentDescription = I18n.tr(state.lang, "paste"), tint = palette.textPrimary, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }

        // In-app search results
        if (state.searchVisible) {
            Surface(
                shape = RoundedCornerShape(uiShape.card),
                color = palette.card,
                border = BorderStroke(1.dp, palette.cardBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ChoicePill(state.searchSource == "yt", "YouTube", palette) { vm.runSearch("yt") }
                            ChoicePill(state.searchSource == "sc", "SoundCloud", palette) { vm.runSearch("sc") }
                        }
                        IconButton(onClick = vm::hideSearch, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                    when {
                        state.searchLoading -> Text(I18n.tr(state.lang, "searching_results"), color = palette.textMuted, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
                        state.searchResults.isEmpty() -> Text(I18n.tr(state.lang, "search_no_results"), color = palette.textMuted, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
                        else -> state.searchResults.take(6).forEach { r ->
                            Surface(
                                shape = RoundedCornerShape(uiShape.chip),
                                color = palette.inputBg,
                                onClick = { vm.hideSearch(); vm.onUrlChanged(r.url) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(r.title, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val meta = listOfNotNull(
                                        r.channel.takeIf { it.isNotBlank() },
                                        r.durationSec.takeIf { it > 0L }?.let { MainViewModel.formatDuration(it) },
                                    ).joinToString(" · ")
                                    if (meta.isNotBlank()) Text(meta, color = palette.textMuted, fontSize = 11.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Video Preview Card (Glass-aware + Selective Playlist Picker trigger for playlist/album links!)
        val singleUrl = state.detectedUrls.firstOrNull().orEmpty()
        val isPlaylistLike = state.detectedUrls.size == 1 && (
            state.previewTrackCount > 1 ||
                singleUrl.contains("list=", ignoreCase = true) ||
                singleUrl.contains("/playlist", ignoreCase = true) ||
                singleUrl.contains("/album", ignoreCase = true) ||
                singleUrl.contains("/sets/", ignoreCase = true)
            )
        Surface(
            shape = RoundedCornerShape(uiShape.card),
            color = uiStyle.cardColor(palette),
            border = BorderStroke(1.dp, uiStyle.cardBorder(palette)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(width = 112.dp, height = 63.dp).clip(RoundedCornerShape(uiShape.thumb)).background(Color(0xFF131317)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.previewThumbUrl != null) {
                            AsyncImage(model = state.previewThumbUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else if (state.previewLoading) {
                            CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                        } else {
                            Icon(if (state.mode == "audio") Icons.Default.MusicNote else Icons.Default.Videocam, contentDescription = null, tint = palette.textMuted)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        state.previewPlatform?.let { plat ->
                            Surface(shape = RoundedCornerShape(if (uiShape.isSquare) 2.dp else 6.dp), color = Color(plat.colorHex)) {
                                Text(plat.label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                        val pTitle = when {
                            state.detectedUrls.size > 1 -> I18n.tr(state.lang, "n_links", "n" to state.detectedUrls.size)
                            state.previewLoading -> I18n.tr(state.lang, "searching")
                            state.previewTitle.isNotBlank() -> state.previewTitle
                            state.detectedUrls.size == 1 -> state.detectedUrls.first()
                            else -> I18n.tr(state.lang, "preview_title")
                        }
                        val pMeta = when {
                            state.detectedUrls.size > 1 -> I18n.tr(state.lang, "one_by_one")
                            state.previewTrackCount > 1 -> listOfNotNull(
                                I18n.tr(state.lang, "spotify_tracks", "n" to state.previewTrackCount),
                                state.previewChannel.takeIf { it.isNotBlank() },
                            ).joinToString(" · ")
                            state.previewChannel.isNotBlank() -> state.previewChannel
                            else -> I18n.tr(state.lang, "preview_meta")
                        }
                        Text(pTitle, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(3.dp))
                        Text(pMeta, color = palette.textMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (isPlaylistLike) {
                    OutlinedButton(
                        onClick = { vm.openPlaylistPicker(singleUrl) },
                        border = BorderStroke(1.dp, palette.accent),
                        shape = RoundedCornerShape(uiShape.chip),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.fillMaxWidth().height(36.dp),
                    ) {
                        Icon(Icons.Default.Checklist, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(I18n.tr(state.lang, "playlist_pick_btn"), color = palette.accent, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Settings Card
        Surface(
            shape = RoundedCornerShape(uiShape.card),
            color = uiStyle.cardColor(palette),
            border = BorderStroke(1.dp, uiStyle.cardBorder(palette)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(I18n.tr(state.lang, "what"), color = palette.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeButton(state.mode == "video", I18n.tr(state.lang, "mode_video"), palette, { vm.setMode("video") }, Modifier.weight(1f))
                    ModeButton(state.mode == "audio", I18n.tr(state.lang, "mode_audio"), palette, { vm.setMode("audio") }, Modifier.weight(1f))
                }

                Text(I18n.tr(state.lang, "format"), color = palette.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                val formats = if (state.mode == "video") listOf("mp4", "mkv", "webm") else listOf("mp3", "m4a", "opus", "flac", "wav")
                val selectedFmt = if (state.mode == "video") state.videoFormat else state.audioFormat
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    formats.forEach { fmt ->
                        ChoicePill(selectedFmt == fmt, fmt.uppercase(Locale.ROOT), palette) {
                            if (state.mode == "video") vm.setVideoFormat(fmt) else vm.setAudioFormat(fmt)
                        }
                    }
                }

                Text(I18n.tr(state.lang, "quality"), color = palette.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                val isLossless = state.mode == "audio" && (state.audioFormat == "flac" || state.audioFormat == "wav")
                if (isLossless) {
                    Surface(shape = RoundedCornerShape(9.dp), color = palette.inputBg, border = BorderStroke(1.dp, palette.cardBorder)) {
                        Text(I18n.tr(state.lang, "lossless_quality"), color = palette.textMuted, fontSize = 12.5.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
                    }
                } else {
                    val qualities = if (state.mode == "video") {
                        listOf("best" to I18n.tr(state.lang, "best"), "2160" to "4K", "1440" to "2K", "1080" to "1080p", "720" to "720p", "480" to "480p", "360" to "360p")
                    } else {
                        listOf("best" to I18n.tr(state.lang, "best"), "320" to "320 kbps", "256" to "256 kbps", "192" to "192 kbps", "128" to "128 kbps")
                    }
                    val selectedQ = if (state.mode == "video") state.videoQuality else state.audioQuality
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        qualities.forEach { (qKey, qLabel) ->
                            ChoicePill(selectedQ == qKey, qLabel, palette) {
                                if (state.mode == "video") vm.setVideoQuality(qKey) else vm.setAudioQuality(qKey)
                            }
                        }
                    }
                }

                // Collapsed More Options
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { moreOptionsOpen = !moreOptionsOpen }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(I18n.tr(state.lang, "more_options"), color = palette.textMuted, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    Icon(if (moreOptionsOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(18.dp))
                }

                AnimatedVisibility(visible = moreOptionsOpen) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OptionChip(state.embedThumbTags, I18n.tr(state.lang, "thumb_tags"), palette, vm::toggleThumbTags)
                            if (state.mode == "video") {
                                OptionChip(state.embedSubs, I18n.tr(state.lang, "subs"), palette, vm::toggleSubs)
                                OptionChip(state.h264Compat, I18n.tr(state.lang, "compat"), palette, vm::toggleCompat)
                            }
                            OptionChip(state.wholePlaylist, I18n.tr(state.lang, "playlist"), palette, vm::toggleWholePlaylist)
                            OptionChip(state.sponsorBlock, I18n.tr(state.lang, "sponsorblock"), palette, vm::toggleSponsorBlock)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(I18n.tr(state.lang, "trim_label"), color = palette.textMuted, fontSize = 12.sp)
                            OutlinedTextField(
                                value = state.trimFrom,
                                onValueChange = vm::setTrimFrom,
                                placeholder = { Text(I18n.tr(state.lang, "trim_from"), color = palette.textMuted, fontSize = 11.sp) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = palette.inputBg,
                                    unfocusedContainerColor = palette.inputBg,
                                    focusedBorderColor = palette.accent,
                                    unfocusedBorderColor = palette.cardBorder,
                                    focusedTextColor = palette.textPrimary,
                                    unfocusedTextColor = palette.textPrimary,
                                ),
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.weight(1f),
                            )
                            Text("–", color = palette.textMuted)
                            OutlinedTextField(
                                value = state.trimTo,
                                onValueChange = vm::setTrimTo,
                                placeholder = { Text(I18n.tr(state.lang, "trim_to"), color = palette.textMuted, fontSize = 11.sp) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = palette.inputBg,
                                    unfocusedContainerColor = palette.inputBg,
                                    focusedBorderColor = palette.accent,
                                    unfocusedBorderColor = palette.cardBorder,
                                    focusedTextColor = palette.textPrimary,
                                    unfocusedTextColor = palette.textPrimary,
                                ),
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                            Text(I18n.tr(state.lang, "audio_lang_label") + ":", color = palette.textMuted, fontSize = 11.5.sp)
                            listOf("auto", "uk", "en", "pl", "de", "es", "fr").forEach { code ->
                                ChoicePill(state.audioLang == code, code.uppercase(Locale.ROOT), palette) { vm.setAudioLang(code) }
                            }
                        }
                    }
                }
            }
        }

        // Primary Download / + Queue + Stop buttons
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (
                        !state.downloading &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        vm.startDownload()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                shape = RoundedCornerShape(uiShape.button),
                modifier = Modifier.weight(1f).height(52.dp),
            ) {
                Text(
                    text = if (state.downloading) I18n.tr(state.lang, "add_to_queue") else I18n.tr(state.lang, "download"),
                    color = Color.White,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (state.downloading) {
                Button(
                    onClick = vm::cancelDownload,
                    enabled = !state.stopping,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.card),
                    border = BorderStroke(1.dp, palette.cardBorder),
                    shape = RoundedCornerShape(uiShape.button),
                    modifier = Modifier.height(52.dp),
                ) {
                    Text(I18n.tr(state.lang, if (state.stopping) "stopping" else "stop"), color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Progress + Status
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (state.downloading) {
                if (state.progress < 0f) {
                    LinearProgressIndicator(color = palette.accent, trackColor = palette.card, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)))
                } else {
                    LinearProgressIndicator(progress = { state.progress }, color = palette.accent, trackColor = palette.card, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)))
                }
            }
            Text(
                text = state.statusText,
                color = when {
                    state.statusIsError -> Color(0xFFFF6B6B)
                    state.lastDownloadedItem != null && !state.downloading -> palette.okGreen
                    else -> palette.textMuted
                },
                fontSize = 13.sp,
            )
        }

        // Queue card
        if (state.queue.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(13.dp),
                color = palette.card,
                border = BorderStroke(1.dp, palette.cardBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(I18n.tr(state.lang, "queue_title", "n" to state.queue.size), color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        TextButton(onClick = vm::clearQueue) { Text(I18n.tr(state.lang, "queue_clear"), color = palette.textMuted, fontSize = 12.sp) }
                    }
                    state.queue.forEach { qItem ->
                        Surface(shape = RoundedCornerShape(9.dp), color = palette.inputBg, modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(qItem.label, color = palette.textPrimary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(qItem.platformLabel, color = palette.textMuted, fontSize = 10.5.sp)
                                }
                                IconButton(onClick = { vm.moveQueueItem(qItem.id, -1) }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = "Up", tint = palette.textMuted, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { vm.moveQueueItem(qItem.id, 1) }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = "Down", tint = palette.textMuted, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { vm.removeFromQueue(qItem.id) }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove", tint = Color(0xFFFF6B6B), modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Post-download quick card
        state.lastDownloadedItem?.takeIf { !state.downloading }?.let { doneItem ->
            Surface(
                shape = RoundedCornerShape(13.dp),
                color = palette.card,
                border = BorderStroke(1.dp, palette.okGreen.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(doneItem.title, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${doneItem.ext} · ${MainViewModel.formatSize(doneItem.sizeBytes)}", color = palette.textMuted, fontSize = 12.sp)
                    }
                    Button(
                        onClick = { vm.playItem(doneItem) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp), tint = Color.White)
                        Spacer(Modifier.width(4.dp))
                        Text(I18n.tr(state.lang, "play_now"), fontSize = 12.sp, color = Color.White)
                    }
                    IconButton(onClick = { onOpenExternal(doneItem) }) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = I18n.tr(state.lang, "open_ext"), tint = palette.textPrimary)
                    }
                    IconButton(onClick = { onShareItem(doneItem) }) {
                        Icon(Icons.Default.Share, contentDescription = I18n.tr(state.lang, "share"), tint = palette.textPrimary)
                    }
                }
            }
        }

        // Engine footer
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (state.engineReady) "FFmpeg ✓  ·  QuickJS ✓" else I18n.tr(state.lang, "init_engine"),
                color = palette.textMuted,
                fontSize = 12.sp,
            )
            Text(
                text = I18n.tr(state.lang, state.updateStatusKey, "v" to state.ytdlpVersion),
                color = if (state.updateStatusKey == "upd_ready" || state.updateStatusKey == "upd_latest") palette.okGreen else palette.textMuted,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = !state.updatingYtDlp && !state.downloading) { vm.manualUpdateYtDlp() }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun LibraryTab(
    state: UiState,
    palette: AppPalette,
    vm: MainViewModel,
    onOpenSettings: () -> Unit,
    onOpenUpdate: () -> Unit,
    onPickFiles: () -> Unit,
    onPickFolder: () -> Unit,
    onScanDevice: () -> Unit,
    onShareItem: (MediaItem) -> Unit,
    onOpenExternal: (MediaItem) -> Unit,
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    var addMenuOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(state.libQuery.isNotEmpty()) }
    var batchPlMenuOpen by remember { mutableStateOf(false) }
    var batchDelOpen by remember { mutableStateOf(false) }
    var renamePlTarget by remember { mutableStateOf<UserPlaylist?>(null) }
    var deletePlTarget by remember { mutableStateOf<UserPlaylist?>(null) }

    val searchFocus = remember { FocusRequester() }
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val scrollScope = rememberCoroutineScope()
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val latestItems by rememberUpdatedState(state.libraryItems)

    // Auto-collapse secondary utility strip when scrolling down the list
    var prevScrollIdx by remember { mutableIntStateOf(0) }
    var prevScrollOff by remember { mutableIntStateOf(0) }
    var showToolsRow by remember { mutableStateOf(true) }
    val curScrollIdx by remember { derivedStateOf { listState.firstVisibleItemIndex } }
    val curScrollOff by remember { derivedStateOf { listState.firstVisibleItemScrollOffset } }
    LaunchedEffect(curScrollIdx, curScrollOff) {
        if (curScrollIdx == 0 && curScrollOff < 16) {
            showToolsRow = true
        } else {
            val down = curScrollIdx > prevScrollIdx || (curScrollIdx == prevScrollIdx && curScrollOff > prevScrollOff + 18)
            val up = curScrollIdx < prevScrollIdx || (curScrollIdx == prevScrollIdx && curScrollOff < prevScrollOff - 18)
            if (down) showToolsRow = false
            else if (up) showToolsRow = true
        }
        prevScrollIdx = curScrollIdx
        prevScrollOff = curScrollOff
    }

    LaunchedEffect(searchOpen) {
        if (searchOpen) {
            runCatching { searchFocus.requestFocus() }
        }
    }

    val uiShape = LocalUiShape.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = if (uiShape.isSquare && state.libLayout != "grid") 0.dp else 14.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val hdrPadMod = if (uiShape.isSquare && state.libLayout != "grid") Modifier.padding(horizontal = 14.dp) else Modifier
        // Multi-select batch action bar (#6)
        AnimatedVisibility(visible = state.selectionMode) {
            Surface(
                shape = RoundedCornerShape(uiShape.chip),
                color = palette.accent.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, palette.accent),
                modifier = hdrPadMod.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = I18n.tr(state.lang, "selected_count", "n" to state.selectedIds.size),
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextButton(onClick = vm::selectAllVisible, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text(I18n.tr(state.lang, "select_all"), color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        IconButton(onClick = vm::batchFavorite, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Favorite, contentDescription = null, tint = palette.accent, modifier = Modifier.size(19.dp))
                        }
                        Box {
                            IconButton(onClick = { batchPlMenuOpen = true }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(20.dp))
                            }
                            DropdownMenu(expanded = batchPlMenuOpen, onDismissRequest = { batchPlMenuOpen = false }, containerColor = palette.card) {
                                state.playlists.forEach { pl ->
                                    DropdownMenuItem(
                                        text = { Text(pl.name, color = palette.textPrimary) },
                                        onClick = { batchPlMenuOpen = false; vm.batchAddToPlaylist(pl.id) },
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { if (state.selectedIds.isNotEmpty()) batchDelOpen = true },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = Color(0xFFFF6B6B), modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = vm::clearSelection, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Close, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(19.dp))
                        }
                    }
                }
            }
        }

        // Hidden expandable search bar (slides out on 🔍 button click)
        AnimatedVisibility(visible = searchOpen) {
            OutlinedTextField(
                value = state.libQuery,
                onValueChange = vm::setLibQuery,
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = palette.textMuted) },
                trailingIcon = {
                    IconButton(onClick = {
                        vm.setLibQuery("")
                        searchOpen = false
                    }) {
                        Icon(Icons.Default.Clear, contentDescription = "Close", tint = palette.textMuted)
                    }
                },
                placeholder = { Text(I18n.tr(state.lang, "lib_search"), color = palette.textMuted, fontSize = 13.sp) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = palette.inputBg,
                    unfocusedContainerColor = palette.inputBg,
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.cardBorder,
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary,
                    cursorColor = palette.accent,
                ),
                shape = RoundedCornerShape(uiShape.button),
                modifier = hdrPadMod.fillMaxWidth().focusRequester(searchFocus),
            )
        }

        // Pixel-perfect 1-row Library filter bar (v3.5.0 #11 + v3.5.1 shape-aware)
        val filterShape = RoundedCornerShape(if (uiShape.isSquare) 2.dp else 9.dp)
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            BoxWithConstraints(modifier = hdrPadMod.fillMaxWidth()) {
                val playlistsLabel = I18n.tr(state.lang, "lib_playlists")
                val iconOnlyPlaylists = playlistsLabel.length > 10 ||
                    maxWidth < 312.dp ||
                    (state.appUpdateTag != null && maxWidth < 358.dp)
                val chipH = 32.dp
                val chipPadH = if (maxWidth < 350.dp) 7.dp else 9.5.dp
                val chipFont = if (maxWidth < 350.dp) 11.5.sp else 12.sp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    ) {
                        listOf("all" to "lib_all", "video" to "lib_video", "audio" to "lib_audio", "favorites" to "lib_favorites", "playlists" to "lib_playlists").forEach { (key, trKey) ->
                            val sel = state.libFilter == key
                            if (key == "favorites") {
                                Surface(
                                    shape = filterShape,
                                    color = if (sel) palette.accent else palette.inputBg,
                                    border = BorderStroke(1.dp, if (sel) palette.accent else palette.cardBorder),
                                    onClick = { vm.setLibFilter(key) },
                                    modifier = Modifier.size(chipH),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Favorite,
                                            contentDescription = I18n.tr(state.lang, trKey),
                                            tint = if (sel) Color.White else palette.accent,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                            } else if (key == "playlists" && iconOnlyPlaylists) {
                                Surface(
                                    shape = filterShape,
                                    color = if (sel) palette.accent else palette.inputBg,
                                    border = BorderStroke(1.dp, if (sel) palette.accent else palette.cardBorder),
                                    onClick = { vm.setLibFilter(key) },
                                    modifier = Modifier.size(chipH),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                            contentDescription = playlistsLabel,
                                            tint = if (sel) Color.White else palette.textPrimary,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    shape = filterShape,
                                    color = if (sel) palette.accent else palette.inputBg,
                                    border = BorderStroke(1.dp, if (sel) palette.accent else palette.cardBorder),
                                    onClick = { vm.setLibFilter(key) },
                                    modifier = Modifier.height(chipH),
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = chipPadH)) {
                                        Text(
                                            text = I18n.tr(state.lang, trKey),
                                            color = if (sel) Color.White else palette.textPrimary,
                                            fontSize = chipFont,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Surface(
                        shape = filterShape,
                        color = if (searchOpen || state.libQuery.isNotEmpty()) palette.accent else palette.card,
                        border = BorderStroke(1.dp, if (searchOpen || state.libQuery.isNotEmpty()) palette.accent else palette.cardBorder),
                        onClick = {
                            if (searchOpen && state.libQuery.isNotEmpty()) vm.setLibQuery("")
                            searchOpen = !searchOpen
                        },
                        modifier = Modifier.size(chipH),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = "Search",
                                tint = if (searchOpen || state.libQuery.isNotEmpty()) Color.White else palette.textPrimary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                    if (state.appUpdateTag != null) {
                        Surface(
                            shape = filterShape,
                            color = palette.accent,
                            onClick = onOpenUpdate,
                            modifier = Modifier.size(chipH),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.SystemUpdate, contentDescription = "Update", tint = Color.White, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                    Surface(
                        shape = filterShape,
                        color = palette.card,
                        border = BorderStroke(1.dp, palette.cardBorder),
                        onClick = onOpenSettings,
                        modifier = Modifier.size(chipH),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Settings, contentDescription = I18n.tr(state.lang, "settings"), tint = palette.textPrimary, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }

        // #4 Library Grouping & Smart Auto-Playlists strip (List / Folders / Artists / Recent / Top)
        if (state.libFilter != "playlists") {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = hdrPadMod.fillMaxWidth().horizontalScroll(rememberScrollState()),
                ) {
                    listOf(
                        "none" to "group_list",
                        "folder" to "group_folders",
                        "artist" to "group_artists",
                        "recent" to "group_recent",
                        "top" to "group_top",
                    ).forEach { (gKey, trKey) ->
                        val sel = state.libGroupBy == gKey
                        Surface(
                            shape = filterShape,
                            color = if (sel) palette.accent.copy(alpha = 0.20f) else palette.inputBg,
                            border = BorderStroke(1.dp, if (sel) palette.accent else palette.cardBorder),
                            onClick = { vm.setLibGroupBy(gKey) },
                            modifier = Modifier.height(27.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 9.dp)) {
                                Text(
                                    text = I18n.tr(state.lang, trKey),
                                    color = if (sel) palette.accent else palette.textMuted,
                                    fontSize = 11.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Source filter chips (#7: All / Downloaded / On device) when device media exists
        if (state.hasDeviceItems || state.libSource != "all") {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                ) {
                    listOf("all" to "src_all", "downloaded" to "src_downloaded", "device" to "src_device").forEach { (k, tk) ->
                        val sel = state.libSource == k
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (sel) palette.accent.copy(alpha = 0.22f) else palette.inputBg,
                            border = BorderStroke(1.dp, if (sel) palette.accent else palette.cardBorder),
                            onClick = { vm.setLibSource(k) },
                            modifier = Modifier.height(28.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                Text(
                                    I18n.tr(state.lang, tk),
                                    color = if (sel) palette.accent else palette.textMuted,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Auto-hiding uniform utility strip: every button & sort chip is exact 32dp tall with exact 6dp gaps!
        AnimatedVisibility(visible = showToolsRow || state.scanningCount != null) {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                Row(modifier = hdrPadMod.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    val statsText = if (state.scanningCount != null) I18n.tr(state.lang, "lib_scanning", "n" to state.scanningCount)
                    else I18n.tr(state.lang, "lib_stats", "n" to state.libraryItems.size, "size" to MainViewModel.formatSize(state.totalLibraryBytes))
                    Text(statsText, color = palette.textMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = filterShape,
                            color = palette.card,
                            border = BorderStroke(1.dp, palette.cardBorder),
                            onClick = {
                                val next = when (state.libLayout) {
                                    "compact" -> "normal"
                                    "normal" -> "grid"
                                    else -> "compact"
                                }
                                vm.setLibLayout(next)
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                val icon = when (state.libLayout) {
                                    "compact" -> Icons.Default.ViewHeadline
                                    "grid" -> Icons.Default.GridView
                                    else -> Icons.Default.ViewAgenda
                                }
                                Icon(icon, contentDescription = I18n.tr(state.lang, "lib_layout_label"), tint = palette.textPrimary, modifier = Modifier.size(16.dp))
                            }
                        }
                        Box {
                            val sortLabelKey = when (state.libSort) {
                                "oldest" -> "sort_oldest"
                                "name" -> "sort_name"
                                "size" -> "sort_size"
                                "custom" -> "sort_custom"
                                else -> "sort_newest"
                            }
                            Surface(
                                shape = filterShape,
                                color = palette.card,
                                border = BorderStroke(1.dp, palette.cardBorder),
                                onClick = { sortMenuOpen = true },
                                modifier = Modifier.height(32.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.padding(start = 10.dp, end = 6.dp),
                                ) {
                                    Text(
                                        I18n.tr(state.lang, sortLabelKey),
                                        color = palette.textPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(16.dp))
                                }
                            }
                            DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }, containerColor = palette.card) {
                                listOf(
                                    "newest" to "sort_newest",
                                    "oldest" to "sort_oldest",
                                    "name" to "sort_name",
                                    "size" to "sort_size",
                                    "custom" to "sort_custom",
                                ).forEach { (sKey, trKey) ->
                                    DropdownMenuItem(
                                        text = { Text(I18n.tr(state.lang, trKey), color = if (state.libSort == sKey) palette.accent else palette.textPrimary) },
                                        onClick = { sortMenuOpen = false; vm.setLibSort(sKey) }
                                    )
                                }
                            }
                        }
                        Surface(
                            shape = filterShape,
                            color = if (state.selectionMode) palette.accent else palette.card,
                            border = BorderStroke(1.dp, if (state.selectionMode) palette.accent else palette.cardBorder),
                            onClick = { vm.toggleSelectionMode() },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Checklist,
                                    contentDescription = "Select",
                                    tint = if (state.selectionMode) Color.White else palette.textPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        Box {
                            Surface(
                                shape = filterShape,
                                color = palette.card,
                                border = BorderStroke(1.dp, palette.cardBorder),
                                onClick = { addMenuOpen = true },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Add, contentDescription = I18n.tr(state.lang, "lib_add_menu"), tint = palette.textPrimary, modifier = Modifier.size(17.dp))
                                }
                            }
                            DropdownMenu(expanded = addMenuOpen, onDismissRequest = { addMenuOpen = false }, containerColor = palette.card) {
                                DropdownMenuItem(
                                    text = { Text(I18n.tr(state.lang, "lib_add_files"), color = palette.textPrimary) },
                                    leadingIcon = { Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = palette.textMuted) },
                                    onClick = { addMenuOpen = false; onPickFiles() },
                                )
                                DropdownMenuItem(
                                    text = { Text(I18n.tr(state.lang, "lib_add_folder"), color = palette.textPrimary) },
                                    leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null, tint = palette.textMuted) },
                                    onClick = { addMenuOpen = false; onPickFolder() },
                                )
                                DropdownMenuItem(
                                    text = { Text(I18n.tr(state.lang, "lib_scan_device"), color = palette.textPrimary) },
                                    leadingIcon = { Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = palette.accent) },
                                    onClick = { addMenuOpen = false; onScanDevice() },
                                )
                            }
                        }
                        Surface(
                            shape = filterShape,
                            color = palette.card,
                            border = BorderStroke(1.dp, palette.cardBorder),
                            onClick = vm::refreshLibrary,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Refresh, contentDescription = I18n.tr(state.lang, "lib_refresh"), tint = palette.textPrimary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        // Rich Playlists header (#5: 2x2 collage + Play All / Shuffle / Rename / Delete)
        if (state.libFilter == "playlists") {
            var newPlOpen by remember { mutableStateOf(false) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                state.playlists.forEach { pl ->
                    ChoicePill(state.activePlaylistId == pl.id, pl.name, palette) { vm.setActivePlaylist(pl.id) }
                }
                OutlinedButton(onClick = { newPlOpen = true }, border = BorderStroke(1.dp, palette.accent), shape = RoundedCornerShape(9.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                    Text(I18n.tr(state.lang, "pl_new"), color = palette.accent, fontSize = 11.5.sp)
                }
            }

            val activePl = state.playlists.firstOrNull { it.id == state.activePlaylistId }
            if (activePl != null) {
                val collageThumbs = state.libraryItems.mapNotNull { it.thumbPath?.takeIf { p -> File(p).exists() } }.distinct().take(4)
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = palette.card,
                    border = BorderStroke(1.dp, palette.cardBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        // 2x2 artwork collage
                        Box(
                            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(palette.inputBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                collageThumbs.size >= 4 -> {
                                    Column(Modifier.fillMaxSize()) {
                                        Row(Modifier.weight(1f).fillMaxWidth()) {
                                            AsyncImage(model = File(collageThumbs[0]), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxSize())
                                            AsyncImage(model = File(collageThumbs[1]), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxSize())
                                        }
                                        Row(Modifier.weight(1f).fillMaxWidth()) {
                                            AsyncImage(model = File(collageThumbs[2]), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxSize())
                                            AsyncImage(model = File(collageThumbs[3]), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxSize())
                                        }
                                    }
                                }
                                collageThumbs.isNotEmpty() -> {
                                    AsyncImage(model = File(collageThumbs.first()), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                }
                                else -> Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = palette.accent, modifier = Modifier.size(28.dp))
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(activePl.name, color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                IconButton(onClick = { renamePlTarget = activePl }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.Edit, contentDescription = I18n.tr(state.lang, "pl_rename"), tint = palette.textMuted, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { deletePlTarget = activePl }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = I18n.tr(state.lang, "pl_delete"), tint = Color(0xFFFF6B6B), modifier = Modifier.size(16.dp))
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = palette.accent,
                                    onClick = { vm.playPlaylist(activePl.id, shuffle = false) },
                                ) {
                                    Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text(I18n.tr(state.lang, "pl_play_all"), color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = palette.inputBg,
                                    border = BorderStroke(1.dp, palette.cardBorder),
                                    onClick = { vm.playPlaylist(activePl.id, shuffle = true) },
                                ) {
                                    Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Shuffle, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(I18n.tr(state.lang, "pl_shuffle"), color = palette.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (newPlOpen) {
                var nm by remember { mutableStateOf("") }
                AlertDialog(
                    onDismissRequest = { newPlOpen = false },
                    containerColor = palette.card,
                    title = { Text(I18n.tr(state.lang, "lib_playlists"), color = palette.textPrimary) },
                    text = { OutlinedTextField(value = nm, onValueChange = { nm = it }, singleLine = true) },
                    confirmButton = { Button(onClick = { vm.createPlaylist(nm); newPlOpen = false }, colors = ButtonDefaults.buttonColors(containerColor = palette.accent)) { Text("OK", color = Color.White) } },
                )
            }
        }

        renamePlTarget?.let { targetPl ->
            var nm by remember(targetPl.id) { mutableStateOf(targetPl.name) }
            AlertDialog(
                onDismissRequest = { renamePlTarget = null },
                containerColor = palette.card,
                title = { Text(I18n.tr(state.lang, "pl_rename"), color = palette.textPrimary) },
                text = { OutlinedTextField(value = nm, onValueChange = { nm = it }, singleLine = true) },
                confirmButton = { Button(onClick = { vm.renamePlaylist(targetPl.id, nm); renamePlTarget = null }, colors = ButtonDefaults.buttonColors(containerColor = palette.accent)) { Text("OK", color = Color.White) } },
                dismissButton = { TextButton(onClick = { renamePlTarget = null }) { Text(I18n.tr(state.lang, "del_cancel"), color = palette.textMuted) } },
            )
        }

        deletePlTarget?.let { targetPl ->
            AlertDialog(
                onDismissRequest = { deletePlTarget = null },
                containerColor = palette.card,
                title = { Text(I18n.tr(state.lang, "pl_delete"), color = palette.textPrimary, fontWeight = FontWeight.Bold) },
                text = { Text(targetPl.name, color = palette.textMuted) },
                confirmButton = { Button(onClick = { vm.deletePlaylist(targetPl.id); deletePlTarget = null }, colors = ButtonDefaults.buttonColors(containerColor = palette.accent)) { Text(I18n.tr(state.lang, "menu_delete"), color = Color.White) } },
                dismissButton = { TextButton(onClick = { deletePlTarget = null }) { Text(I18n.tr(state.lang, "del_cancel"), color = palette.textMuted) } },
            )
        }

        if (batchDelOpen) {
            AlertDialog(
                onDismissRequest = { batchDelOpen = false },
                containerColor = palette.card,
                titleContentColor = palette.textPrimary,
                textContentColor = palette.textMuted,
                title = { Text(I18n.tr(state.lang, "del_title"), fontWeight = FontWeight.Bold) },
                text = { Text(I18n.tr(state.lang, "selected_count", "n" to state.selectedIds.size)) },
                confirmButton = {
                    Button(
                        onClick = { batchDelOpen = false; vm.batchDelete(deleteFromDevice = true) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                    ) { Text(I18n.tr(state.lang, "del_from_disk"), color = Color.White) }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { batchDelOpen = false }) { Text(I18n.tr(state.lang, "del_cancel"), color = palette.textMuted) }
                        OutlinedButton(onClick = { batchDelOpen = false; vm.batchDelete(deleteFromDevice = false) }, border = BorderStroke(1.dp, palette.cardBorder)) {
                            Text(I18n.tr(state.lang, "del_from_list"), color = palette.textPrimary)
                        }
                    }
                },
            )
        }

        if (state.libraryItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(12.dp))
                    val emptyTitle = if (state.totalLibraryCount == 0) I18n.tr(state.lang, "lib_empty_title") else I18n.tr(state.lang, "lib_no_match")
                    Text(emptyTitle, color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    if (state.totalLibraryCount == 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(I18n.tr(state.lang, "lib_empty_sub"), color = palette.textMuted, fontSize = 13.sp)
                        Spacer(Modifier.height(14.dp))
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onScanDevice, colors = ButtonDefaults.buttonColors(containerColor = palette.accent), shape = RoundedCornerShape(11.dp)) {
                                Text(I18n.tr(state.lang, "lib_scan_device"), color = Color.White)
                            }
                            OutlinedButton(onClick = onPickFiles, border = BorderStroke(1.dp, palette.accent), shape = RoundedCornerShape(11.dp)) {
                                Text(I18n.tr(state.lang, "lib_add_files"), color = palette.accent)
                            }
                        }
                    }
                }
            }
        } else if (state.libLayout == "grid") {
            Box(modifier = Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(2),
                    verticalArrangement = Arrangement.spacedBy(if (uiShape.isSquare) 4.dp else 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (uiShape.isSquare) 4.dp else 10.dp),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    gridItems(state.libraryItems, key = { it.id }) { item ->
                        val isCurrent = state.currentPlayerItem?.id == item.id
                        LibraryGridCard(
                            item = item,
                            lang = state.lang,
                            palette = palette,
                            playlists = state.playlists,
                            activeTrackStyle = state.activeTrackStyle,
                            flowMotion = state.flowMotion,
                            reducedMotion = state.reducedMotion,
                            isCurrent = isCurrent,
                            isPlaying = isCurrent && state.isPlaying,
                            selectionMode = state.selectionMode,
                            selected = item.id in state.selectedIds,
                            onToggleSelect = { vm.toggleSelectItem(item.id) },
                            onPlay = { vm.playItem(item) },
                            onPlayNext = { vm.playNext(item) },
                            onAddToQueue = { vm.addToQueue(item) },
                            onRedownload = { vm.redownloadItem(item) },
                            onShare = { onShareItem(item) },
                            onOpenExternal = { onOpenExternal(item) },
                            onToggleFavorite = { vm.toggleFavorite(item) },
                            onTogglePlaylist = { plId -> vm.toggleItemInPlaylist(plId, item.id) },
                            onEditTags = { vm.openTagEditor(item) },
                            onCut = { vm.openCutter(item) },
                            onDelete = { vm.askRemoveItem(item) },
                        )
                    }
                }
                LibraryFastScrollbar(
                    totalCount = state.libraryItems.size,
                    firstVisibleIndex = { gridState.firstVisibleItemIndex },
                    visibleCount = { gridState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(2) },
                    isScrolling = { gridState.isScrollInProgress },
                    accent = palette.accent,
                    cardColor = palette.card,
                    textColor = palette.textPrimary,
                    firstVisibleOffsetPx = { gridState.firstVisibleItemScrollOffset },
                    avgItemHeightPx = { gridState.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.height ?: 1 },
                    labelAt = { idx ->
                        if (state.libSort == "name") {
                            state.libraryItems.getOrNull(idx)?.title?.trim()?.firstOrNull()?.uppercase() ?: "${idx + 1}"
                        } else "${idx + 1} / ${state.libraryItems.size}"
                    },
                    onScrollToIndex = { idx -> scrollScope.launch { gridState.scrollToItem(idx) } },
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }
        } else {
            val isCompact = state.libLayout == "compact" || state.uiDensity == "compact"
            var collapsedGroups by remember(state.libGroupBy) { mutableStateOf(emptySet<String>()) }
            var swipePlTarget by remember { mutableStateOf<MediaItem?>(null) }
            val isGrouped = state.libGroupBy == "folder" || state.libGroupBy == "artist"
            val groupedEntries = remember(state.libraryItems, state.libGroupBy, state.lang) {
                if (!isGrouped) emptyList()
                else {
                    state.libraryItems.groupBy { it ->
                        if (state.libGroupBy == "folder") {
                            it.folderName.ifBlank { if (it.platform == "device") "Device" else "SaveNook" }
                        } else {
                            it.channel.ifBlank { I18n.tr(state.lang, "group_unknown") }
                        }
                    }.entries.sortedByDescending { it.value.size }.map { it.key to it.value }
                }
            }
            val triggerSwipeAction: (MediaItem, String) -> Unit = { item, act ->
                when (act) {
                    "play_next" -> vm.playNext(item)
                    "favorite" -> vm.toggleFavorite(item)
                    "playlist" -> {
                        if (state.playlists.isEmpty()) vm.createPlaylist("Favorites", item.id)
                        else swipePlTarget = item
                    }
                }
            }
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(if (uiShape.isSquare) 0.dp else if (isCompact) 4.dp else if (state.uiDensity == "spacious") 10.dp else 7.dp),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (isGrouped) {
                        groupedEntries.forEach { (groupName, groupItems) ->
                            val isCollapsed = groupName in collapsedGroups
                            item(key = "hdr_${state.libGroupBy}_$groupName") {
                                Surface(
                                    shape = RoundedCornerShape(if (uiShape.isSquare) 0.dp else uiShape.chip),
                                    color = palette.accent.copy(alpha = 0.12f),
                                    onClick = {
                                        collapsedGroups = if (isCollapsed) collapsedGroups - groupName else collapsedGroups + groupName
                                    },
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                                            Icon(
                                                imageVector = if (state.libGroupBy == "folder") Icons.Default.Folder else Icons.Default.Person,
                                                contentDescription = null,
                                                tint = palette.accent,
                                                modifier = Modifier.size(17.dp),
                                            )
                                            Text(groupName, color = palette.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("${groupItems.size}", color = palette.textMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            Icon(
                                                imageVector = if (isCollapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                                                contentDescription = null,
                                                tint = palette.accent,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            if (!isCollapsed) {
                                items(groupItems, key = { "${groupName}_${it.id}" }) { item ->
                                    val isCurrent = state.currentPlayerItem?.id == item.id
                                    SwipeableLibraryRow(
                                        enabled = state.swipeActionsEnabled && !state.selectionMode && item.exists,
                                        leftAction = state.swipeLeftAction,
                                        rightAction = state.swipeRightAction,
                                        palette = palette,
                                        onTrigger = { act -> triggerSwipeAction(item, act) },
                                    ) {
                                        LibraryCard(
                                            item = item,
                                            lang = state.lang,
                                            palette = palette,
                                            playlists = state.playlists,
                                            activeTrackStyle = state.activeTrackStyle,
                                            flowMotion = state.flowMotion,
                                            reducedMotion = state.reducedMotion,
                                            compact = isCompact,
                                            isDragged = false,
                                            isCurrent = isCurrent,
                                            isPlaying = isCurrent && state.isPlaying,
                                            selectionMode = state.selectionMode,
                                            selected = item.id in state.selectedIds,
                                            onToggleSelect = { vm.toggleSelectItem(item.id) },
                                            onPlay = { vm.playItem(item) },
                                            onPlayNext = { vm.playNext(item) },
                                            onAddToQueue = { vm.addToQueue(item) },
                                            onRedownload = { vm.redownloadItem(item) },
                                            onShare = { onShareItem(item) },
                                            onOpenExternal = { onOpenExternal(item) },
                                            onToggleFavorite = { vm.toggleFavorite(item) },
                                            onTogglePlaylist = { plId -> vm.toggleItemInPlaylist(plId, item.id) },
                                            onEditTags = { vm.openTagEditor(item) },
                                            onCut = { vm.openCutter(item) },
                                            onDelete = { vm.askRemoveItem(item) },
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                    items(state.libraryItems, key = { it.id }) { item ->
                        val isCurrent = state.currentPlayerItem?.id == item.id
                        val isDragged = draggingId == item.id
                        val dragMod = Modifier
                            .zIndex(if (isDragged) 10f else 0f)
                            .graphicsLayer {
                                if (isDragged) {
                                    translationY = dragOffsetY
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                    shadowElevation = 14f
                                }
                            }
                            .pointerInput(item.id, state.selectionMode) {
                                if (state.selectionMode) return@pointerInput
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        draggingId = item.id
                                        dragOffsetY = 0f
                                    },
                                    onDragEnd = {
                                        draggingId = null
                                        dragOffsetY = 0f
                                    },
                                    onDragCancel = {
                                        draggingId = null
                                        dragOffsetY = 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetY += dragAmount.y
                                        val curItems = latestItems
                                        val curIdx = curItems.indexOfFirst { it.id == item.id }
                                        if (curIdx < 0) return@detectDragGesturesAfterLongPress
                                        val visInfo = listState.layoutInfo.visibleItemsInfo
                                        val draggedInfo = visInfo.firstOrNull { it.key == item.id } ?: return@detectDragGesturesAfterLongPress
                                        val draggedCenter = draggedInfo.offset + draggedInfo.size / 2f + dragOffsetY
                                        if (dragOffsetY > 0f && curIdx < curItems.lastIndex) {
                                            val nextId = curItems[curIdx + 1].id
                                            val nextInfo = visInfo.firstOrNull { it.key == nextId }
                                            if (nextInfo != null && draggedCenter > nextInfo.offset + nextInfo.size / 2f) {
                                                vm.reorderLibraryItem(item.id, nextId)
                                                dragOffsetY -= (nextInfo.offset - draggedInfo.offset).toFloat()
                                            }
                                        } else if (dragOffsetY < 0f && curIdx > 0) {
                                            val prevId = curItems[curIdx - 1].id
                                            val prevInfo = visInfo.firstOrNull { it.key == prevId }
                                            if (prevInfo != null && draggedCenter < prevInfo.offset + prevInfo.size / 2f) {
                                                vm.reorderLibraryItem(item.id, prevId)
                                                dragOffsetY -= (prevInfo.offset - draggedInfo.offset).toFloat()
                                            }
                                        }
                                    },
                                )
                            }
                        Box(modifier = dragMod) {
                            SwipeableLibraryRow(
                                enabled = state.swipeActionsEnabled && !state.selectionMode && !isDragged && item.exists,
                                leftAction = state.swipeLeftAction,
                                rightAction = state.swipeRightAction,
                                palette = palette,
                                onTrigger = { act -> triggerSwipeAction(item, act) },
                            ) {
                                LibraryCard(
                                    item = item,
                                    lang = state.lang,
                                    palette = palette,
                                    playlists = state.playlists,
                                    activeTrackStyle = state.activeTrackStyle,
                                    flowMotion = state.flowMotion,
                                    reducedMotion = state.reducedMotion,
                                    compact = isCompact,
                                    isDragged = isDragged,
                                    isCurrent = isCurrent,
                                    isPlaying = isCurrent && state.isPlaying,
                                    selectionMode = state.selectionMode,
                                    selected = item.id in state.selectedIds,
                                    onToggleSelect = { vm.toggleSelectItem(item.id) },
                                    onPlay = { vm.playItem(item) },
                                    onPlayNext = { vm.playNext(item) },
                                    onAddToQueue = { vm.addToQueue(item) },
                                    onRedownload = { vm.redownloadItem(item) },
                                    onShare = { onShareItem(item) },
                                    onOpenExternal = { onOpenExternal(item) },
                                    onToggleFavorite = { vm.toggleFavorite(item) },
                                    onTogglePlaylist = { plId -> vm.toggleItemInPlaylist(plId, item.id) },
                                    onEditTags = { vm.openTagEditor(item) },
                                    onCut = { vm.openCutter(item) },
                                    onDelete = { vm.askRemoveItem(item) },
                                )
                            }
                        }
                    }
                    }
                }
                swipePlTarget?.let { targetItem ->
                    AlertDialog(
                        onDismissRequest = { swipePlTarget = null },
                        containerColor = palette.card,
                        title = { Text(I18n.tr(state.lang, "pl_add_to"), color = palette.textPrimary, fontWeight = FontWeight.Bold) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                state.playlists.forEach { pl ->
                                    val inside = targetItem.id in pl.itemIds
                                    Surface(
                                        shape = RoundedCornerShape(uiShape.chip),
                                        color = if (inside) palette.accent.copy(alpha = 0.16f) else palette.inputBg,
                                        onClick = { vm.toggleItemInPlaylist(pl.id, targetItem.id); swipePlTarget = null },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(modifier = Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                                            if (inside) Icon(Icons.Default.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(if (inside) 6.dp else 0.dp))
                                            Text(pl.name, color = palette.textPrimary, fontSize = 13.sp)
                                        }
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { swipePlTarget = null }) { Text("OK", color = palette.textMuted) }
                        },
                    )
                }
                LibraryFastScrollbar(
                    totalCount = state.libraryItems.size,
                    firstVisibleIndex = { listState.firstVisibleItemIndex },
                    visibleCount = { listState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1) },
                    isScrolling = { listState.isScrollInProgress },
                    accent = palette.accent,
                    cardColor = palette.card,
                    textColor = palette.textPrimary,
                    firstVisibleOffsetPx = { listState.firstVisibleItemScrollOffset },
                    avgItemHeightPx = { listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 1 },
                    labelAt = { idx ->
                        if (state.libSort == "name") {
                            state.libraryItems.getOrNull(idx)?.title?.trim()?.firstOrNull()?.uppercase() ?: "${idx + 1}"
                        } else "${idx + 1} / ${state.libraryItems.size}"
                    },
                    onScrollToIndex = { idx -> scrollScope.launch { listState.scrollToItem(idx) } },
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }
        }
    }
}

@Composable
private fun SwipeableLibraryRow(
    enabled: Boolean,
    leftAction: String,
    rightAction: String,
    palette: AppPalette,
    onTrigger: (String) -> Unit,
    content: @Composable () -> Unit,
) {
    if (!enabled || (leftAction == "off" && rightAction == "off")) {
        content()
        return
    }
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val thresholdPx = with(density) { 64.dp.toPx() }
    val maxPullPx = with(density) { 96.dp.toPx() }
    val leftEdgeGuardPx = with(density) { 38.dp.toPx() }
    var rawX by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val animX by animateFloatAsState(
        targetValue = rawX,
        animationSpec = if (dragging) snap() else spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "swipeRowX",
    )
    val curTrigger by rememberUpdatedState(onTrigger)
    val uiShape = LocalUiShape.current

    fun iconFor(act: String) = when (act) {
        "favorite" -> Icons.Default.Favorite
        "playlist" -> Icons.AutoMirrored.Filled.PlaylistAdd
        else -> Icons.Default.QueuePlayNext
    }

    fun bgFor(act: String) = when (act) {
        "favorite" -> Color(0xFFE5383B)
        "playlist" -> Color(0xFF0EA5E9)
        else -> palette.accent
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (uiShape.isSquare) 0.dp else uiShape.card))
            .pointerInput(leftAction, rightAction) {
                var startedNearLeftEdge = false
                detectHorizontalDragGestures(
                    onDragStart = { off ->
                        startedNearLeftEdge = off.x < leftEdgeGuardPx
                        dragging = false
                        rawX = 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        val next = rawX + dragAmount
                        // Leave left-edge right-drags completely untouched so HorizontalPager switches smoothly back to Download tab!
                        if (startedNearLeftEdge && next > 0f) return@detectHorizontalDragGestures
                        if (next < 0f && leftAction == "off") return@detectHorizontalDragGestures
                        if (next > 0f && rightAction == "off") return@detectHorizontalDragGestures
                        change.consume()
                        dragging = true
                        rawX = next.coerceIn(-maxPullPx, maxPullPx)
                    },
                    onDragEnd = {
                        val dx = rawX
                        dragging = false
                        rawX = 0f
                        if (dx <= -thresholdPx && leftAction != "off") {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            curTrigger(leftAction)
                        } else if (dx >= thresholdPx && rightAction != "off") {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            curTrigger(rightAction)
                        }
                    },
                    onDragCancel = {
                        dragging = false
                        rawX = 0f
                    },
                )
            },
    ) {
        if (abs(animX) > 3f) {
            val isLeftSwipe = animX < 0f
            val act = if (isLeftSwipe) leftAction else rightAction
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(bgFor(act).copy(alpha = (abs(animX) / thresholdPx).coerceIn(0.25f, 0.92f)))
                    .padding(horizontal = 20.dp),
                contentAlignment = if (isLeftSwipe) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Icon(
                    imageVector = iconFor(act),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Box(modifier = Modifier.graphicsLayer { translationX = animX }) {
            content()
        }
    }
}

@Composable
private fun LibraryItemOverflowMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    item: MediaItem,
    lang: String,
    palette: AppPalette,
    playlists: List<UserPlaylist>,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePlaylist: (String) -> Unit,
    onEditTags: () -> Unit,
    onCut: () -> Unit = {},
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, containerColor = palette.card) {
        DropdownMenuItem(
            text = { Text(I18n.tr(lang, "play_next"), color = palette.textPrimary) },
            leadingIcon = { Icon(Icons.Default.QueuePlayNext, contentDescription = null, tint = palette.accent) },
            onClick = { onDismiss(); onPlayNext() },
        )
        DropdownMenuItem(
            text = { Text(I18n.tr(lang, "add_to_player_queue"), color = palette.textPrimary) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = palette.textMuted) },
            onClick = { onDismiss(); onAddToQueue() },
        )
        DropdownMenuItem(
            text = { Text(I18n.tr(lang, "fav_toggle"), color = palette.textPrimary) },
            leadingIcon = { Icon(if (item.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, contentDescription = null, tint = if (item.favorite) palette.accent else palette.textMuted) },
            onClick = { onDismiss(); onToggleFavorite() }
        )
        playlists.take(5).forEach { pl ->
            val inside = item.id in pl.itemIds
            DropdownMenuItem(
                text = { Text("${if (inside) "✓ " else ""}${pl.name}", color = palette.textPrimary) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, tint = palette.textMuted) },
                onClick = { onDismiss(); onTogglePlaylist(pl.id) }
            )
        }
        DropdownMenuItem(
            text = { Text(I18n.tr(lang, "edit_tags"), color = palette.textPrimary) },
            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = palette.textMuted) },
            onClick = { onDismiss(); onEditTags() }
        )
        DropdownMenuItem(
            text = { Text(I18n.tr(lang, "cutter_menu"), color = palette.textPrimary) },
            leadingIcon = { Icon(Icons.Default.ContentCut, contentDescription = null, tint = palette.accent) },
            onClick = { onDismiss(); onCut() }
        )
        DropdownMenuItem(
            text = { Text(I18n.tr(lang, "share"), color = palette.textPrimary) },
            leadingIcon = { Icon(Icons.Default.Share, contentDescription = null, tint = palette.textMuted) },
            onClick = { onDismiss(); onShare() }
        )
        DropdownMenuItem(
            text = { Text(I18n.tr(lang, "open_ext"), color = palette.textPrimary) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = palette.textMuted) },
            onClick = { onDismiss(); onOpenExternal() }
        )
        DropdownMenuItem(
            text = { Text(I18n.tr(lang, "menu_delete"), color = Color(0xFFFF6B6B)) },
            leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = Color(0xFFFF6B6B)) },
            onClick = { onDismiss(); onDelete() }
        )
    }
}

@Composable
private fun LibraryGridCard(
    item: MediaItem,
    lang: String,
    palette: AppPalette,
    playlists: List<UserPlaylist>,
    activeTrackStyle: String = "border",
    flowMotion: String = "playing",
    reducedMotion: Boolean = false,
    isCurrent: Boolean,
    isPlaying: Boolean,
    selectionMode: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onRedownload: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePlaylist: (String) -> Unit,
    onEditTags: () -> Unit,
    onCut: () -> Unit = {},
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val uiShape = LocalUiShape.current
    val uiStyle = LocalUiStyle.current
    val filledActive = isCurrent && activeTrackStyle in setOf("theme_fill", "cover_fill", "cover_flow")
    Surface(
        shape = RoundedCornerShape(uiShape.card),
        color = if (filledActive) Color.Transparent else uiStyle.cardColor(palette),
        border = BorderStroke(
            if (selected || isCurrent) 1.5.dp else 1.dp,
            when {
                selected -> palette.accent
                filledActive -> Color.White.copy(alpha = 0.28f)
                isCurrent -> palette.accent
                else -> uiStyle.cardBorder(palette)
            },
        ),
        onClick = {
            if (selectionMode) onToggleSelect()
            else if (item.exists) onPlay()
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (filledActive) {
                StyledCardBackdrop(
                    style = activeTrackStyle,
                    palette = palette,
                    thumbPath = item.thumbPath,
                    isPlaying = isPlaying,
                    flowMotion = flowMotion,
                    reducedMotion = reducedMotion,
                    modifier = Modifier.matchParentSize(),
                )
            }
        Column {
            Box(
                modifier = Modifier.fillMaxWidth().aspectRatio(1.35f).background(Color(0xFF121216)),
                contentAlignment = Alignment.Center,
            ) {
                if (item.thumbPath != null && File(item.thumbPath).exists()) {
                    AsyncImage(model = File(item.thumbPath), contentDescription = item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(if (item.kind == "audio") Icons.Default.MusicNote else Icons.Default.Videocam, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(34.dp))
                }
                if (selectionMode) {
                    Icon(
                        imageVector = if (selected) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                        contentDescription = null,
                        tint = if (selected) palette.accent else Color.White,
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp),
                    )
                }
                if (item.durationSec > 0L) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color.Black.copy(alpha = 0.78f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(MainViewModel.formatDuration(item.durationSec), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (isCurrent) {
                    Surface(
                        shape = CircleShape,
                        color = if (filledActive) Color.White else palette.accent,
                        modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).size(28.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = null, tint = if (filledActive) palette.accent else Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            Row(modifier = Modifier.padding(start = 9.dp, end = 2.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.title, color = if (filledActive) Color.White else palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub = if (!item.exists) I18n.tr(lang, "lib_missing")
                    else listOfNotNull(item.channel.takeIf { it.isNotBlank() }, item.ext.takeIf { it.isNotBlank() }).joinToString(" · ")
                    Text(sub, color = if (!item.exists) Color(0xFFFF6B6B) else if (filledActive) Color.White.copy(alpha = 0.80f) else palette.textMuted, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!selectionMode) {
                    if (item.exists) {
                        Box {
                            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.MoreVert, contentDescription = "More", tint = if (filledActive) Color.White.copy(alpha = 0.85f) else palette.textMuted, modifier = Modifier.size(17.dp))
                            }
                            LibraryItemOverflowMenu(
                                expanded = menuOpen,
                                onDismiss = { menuOpen = false },
                                item = item,
                                lang = lang,
                                palette = palette,
                                playlists = playlists,
                                onPlayNext = onPlayNext,
                                onAddToQueue = onAddToQueue,
                                onToggleFavorite = onToggleFavorite,
                                onTogglePlaylist = onTogglePlaylist,
                                onEditTags = onEditTags,
                                onCut = onCut,
                                onShare = onShare,
                                onOpenExternal = onOpenExternal,
                                onDelete = onDelete,
                            )
                        }
                    } else if (item.sourceUrl != null) {
                        IconButton(onClick = onRedownload, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Download, contentDescription = null, tint = if (filledActive) Color.White else palette.accent, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun LibraryCard(
    item: MediaItem,
    lang: String,
    palette: AppPalette,
    playlists: List<UserPlaylist>,
    activeTrackStyle: String = "border",
    flowMotion: String = "playing",
    reducedMotion: Boolean = false,
    compact: Boolean = false,
    isDragged: Boolean = false,
    isCurrent: Boolean,
    isPlaying: Boolean,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onPlay: () -> Unit,
    onPlayNext: () -> Unit = {},
    onAddToQueue: () -> Unit = {},
    onRedownload: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePlaylist: (String) -> Unit,
    onEditTags: () -> Unit,
    onCut: () -> Unit = {},
    onDelete: () -> Unit,
) {
    val uiShape = LocalUiShape.current
    val uiStyle = LocalUiStyle.current
    val spacious = !compact && uiStyle.uiDensity == "spacious"
    val filledActive = isCurrent && activeTrackStyle in setOf("theme_fill", "cover_fill", "cover_flow")
    Surface(
        shape = RoundedCornerShape(if (uiShape.isSquare) 0.dp else if (compact) 11.dp else 13.dp),
        color = if (filledActive) Color.Transparent else if (uiShape.isSquare) Color.Transparent else uiStyle.cardColor(palette),
        border = if (uiShape.isSquare) {
            if (isDragged || selected) BorderStroke(1.5.dp, palette.accent)
            else if (isCurrent && !filledActive) BorderStroke(1.2.dp, palette.accent)
            else null
        } else BorderStroke(
            width = if (isDragged || isCurrent || selected) 1.5.dp else 1.dp,
            color = when {
                isDragged || selected -> palette.accent
                filledActive -> Color.White.copy(alpha = 0.28f)
                isCurrent -> palette.accent
                else -> uiStyle.cardBorder(palette)
            },
        ),
        onClick = {
            if (selectionMode) onToggleSelect()
            else if (item.exists) onPlay()
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (filledActive) {
                StyledCardBackdrop(
                    style = activeTrackStyle,
                    palette = palette,
                    thumbPath = item.thumbPath,
                    isPlaying = isPlaying,
                    flowMotion = flowMotion,
                    reducedMotion = reducedMotion,
                    modifier = Modifier.matchParentSize(),
                )
            }
        Row(
            modifier = Modifier.padding(
                horizontal = if (uiShape.isSquare) 12.dp else if (compact) 8.dp else 10.dp,
                vertical = if (compact) 5.dp else if (spacious) 13.dp else 10.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                Icon(
                    imageVector = if (selected) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                    contentDescription = null,
                    tint = if (selected) (if (filledActive) Color.White else palette.accent) else (if (filledActive) Color.White.copy(alpha = 0.8f) else palette.textMuted),
                    modifier = Modifier.padding(end = 8.dp).size(22.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(
                        width = if (compact) 42.dp else if (spacious) 114.dp else 104.dp,
                        height = if (compact) 42.dp else if (spacious) 64.dp else 59.dp,
                    )
                    .clip(RoundedCornerShape(uiShape.thumb))
                    .background(Color(0xFF121216)),
                contentAlignment = Alignment.Center,
            ) {
                if (item.thumbPath != null && File(item.thumbPath).exists()) {
                    AsyncImage(model = File(item.thumbPath), contentDescription = item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(if (item.kind == "audio") Icons.Default.MusicNote else Icons.Default.Videocam, contentDescription = null, tint = palette.textMuted)
                }
                if (!compact && item.durationSec > 0L) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(bottom = if (item.lastPositionMs > 5000L) 6.dp else 4.dp, end = 4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.78f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(MainViewModel.formatDuration(item.durationSec), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (item.lastPositionMs > 5000L && item.durationSec >= 60L) {
                    val frac = (item.lastPositionMs.toFloat() / (item.durationSec * 1000f)).coerceIn(0.03f, 1f)
                    Box(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.Black.copy(alpha = 0.55f))) {
                        Box(modifier = Modifier.fillMaxWidth(frac).height(3.dp).background(palette.accent))
                    }
                }
            }

            Spacer(Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    item.title,
                    color = if (filledActive) Color.White else palette.textPrimary,
                    fontSize = if (compact) 13.sp else 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = if (compact) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(if (compact) 1.dp else 3.dp))
                val sub = if (!item.exists) I18n.tr(lang, "lib_missing")
                else listOfNotNull(
                    item.channel.takeIf { it.isNotBlank() },
                    if (compact && item.durationSec > 0L) MainViewModel.formatDuration(item.durationSec) else null,
                    item.ext.takeIf { it.isNotBlank() },
                    if (!compact) item.resolution.takeIf { it.isNotBlank() } else null,
                    if (!compact) MainViewModel.formatSize(item.sizeBytes) else null,
                ).joinToString(" · ")
                Text(sub, color = if (!item.exists) Color(0xFFFF6B6B) else if (filledActive) Color.White.copy(alpha = 0.80f) else palette.textMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            Spacer(Modifier.width(6.dp))

            if (!selectionMode) {
                if (item.exists) {
                    var menuOpen by remember { mutableStateOf(false) }
                    Surface(
                        shape = RoundedCornerShape(uiShape.chip),
                        color = when {
                            filledActive -> Color.White.copy(alpha = 0.24f)
                            isCurrent -> palette.accent
                            else -> palette.inputBg
                        },
                        onClick = onPlay,
                        modifier = Modifier.size(if (compact) 32.dp else 36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Play", tint = if (isCurrent) Color.White else palette.textPrimary, modifier = Modifier.size(if (compact) 18.dp else 20.dp))
                        }
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More", tint = if (filledActive) Color.White.copy(alpha = 0.85f) else palette.textMuted, modifier = Modifier.size(19.dp))
                        }
                        LibraryItemOverflowMenu(
                            expanded = menuOpen,
                            onDismiss = { menuOpen = false },
                            item = item,
                            lang = lang,
                            palette = palette,
                            playlists = playlists,
                            onPlayNext = onPlayNext,
                            onAddToQueue = onAddToQueue,
                            onToggleFavorite = onToggleFavorite,
                            onTogglePlaylist = onTogglePlaylist,
                            onEditTags = onEditTags,
                            onCut = onCut,
                            onShare = onShare,
                            onOpenExternal = onOpenExternal,
                            onDelete = onDelete,
                        )
                    }
                } else {
                    if (item.sourceUrl != null) {
                        TextButton(onClick = onRedownload) {
                            Text(I18n.tr(lang, "lib_redownload"), color = if (filledActive) Color.White else palette.accent, fontSize = 12.sp)
                        }
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = if (filledActive) Color.White.copy(alpha = 0.85f) else palette.textMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        }
        if (uiShape.isSquare) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.65.dp)
                    .background(palette.cardBorder.copy(alpha = 0.55f))
            )
        }
        }
    }
}

@Composable
private fun InlineMiniPlayer(
    state: UiState,
    palette: AppPalette,
    expandProgress: () -> Float,
    onTogglePlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onExpand: () -> Unit,
    onSheetDragStart: () -> Unit,
    onSheetDragDelta: (Float) -> Unit,
    onSheetDragEnd: (Float) -> Unit,
    onClose: () -> Unit,
) {
    val item = state.currentPlayerItem ?: return
    val density = LocalDensity.current
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var rawSwipeX by remember { mutableFloatStateOf(0f) }
    var isHorizontalDragging by remember { mutableStateOf(false) }
    val animSwipeX by animateFloatAsState(
        targetValue = rawSwipeX,
        animationSpec = if (isHorizontalDragging) snap() else spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium),
        label = "miniSwipeX",
    )
    val curOnPrev by rememberUpdatedState(onPrev)
    val curOnNext by rememberUpdatedState(onNext)
    val curOnSheetDragStart by rememberUpdatedState(onSheetDragStart)
    val curOnSheetDragDelta by rememberUpdatedState(onSheetDragDelta)
    val curOnSheetDragEnd by rememberUpdatedState(onSheetDragEnd)
    val uiShape = LocalUiShape.current
    // v3.5.1 High-DPI Swipe Fix: scale clamps & fling velocities by density (dp -> px)!
    val swipeThresholdPx = with(density) { 44.dp.toPx() }
    val maxSwipePx = with(density) { 104.dp.toPx() }
    val flingVelPx = with(density) { 380.dp.toPx() }
    val minFlingDistPx = with(density) { 16.dp.toPx() }
    val axisSlopPx = with(density) { 8.dp.toPx() }

    val totalMs = state.durationMs.coerceAtLeast(1L)
    val fraction = if (dragging) dragFraction else (state.positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    val curSec = ((fraction * totalMs).toLong() / 1000L).coerceAtLeast(0L)
    val totSec = (state.durationMs / 1000L).coerceAtLeast(item.durationSec)
    val curExpandProgress by rememberUpdatedState(expandProgress)

    // Static outer Box: never translates, so continuous 1:1 vertical drag up to top of screen stays jitter-free!
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(item.id) {
                var axis = 0 // 0 = undecided, 1 = horizontal track skip, 2 = vertical sheet expand
                var accumX = 0f
                var accumY = 0f
                val velocityTracker = VelocityTracker()
                detectDragGestures(
                    onDragStart = {
                        axis = 0
                        accumX = 0f
                        accumY = 0f
                        rawSwipeX = 0f
                        isHorizontalDragging = false
                        velocityTracker.resetTracking()
                    },
                    onDrag = { change, dragAmount ->
                        if (change.isConsumed) return@detectDragGestures
                        accumX += dragAmount.x
                        accumY += dragAmount.y
                        if (axis == 0 && (abs(accumX) > axisSlopPx || abs(accumY) > axisSlopPx)) {
                            axis = if (abs(accumY) >= abs(accumX)) 2 else 1
                            velocityTracker.resetTracking()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            if (axis == 2) {
                                curOnSheetDragStart()
                                curOnSheetDragDelta(accumY)
                                change.consume()
                                return@detectDragGestures
                            } else {
                                isHorizontalDragging = true
                                rawSwipeX = accumX.coerceIn(-maxSwipePx, maxSwipePx)
                                change.consume()
                                return@detectDragGestures
                            }
                        }
                        when (axis) {
                            1 -> {
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                isHorizontalDragging = true
                                rawSwipeX = accumX.coerceIn(-maxSwipePx, maxSwipePx)
                            }
                            2 -> {
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                curOnSheetDragDelta(dragAmount.y)
                            }
                        }
                    },
                    onDragEnd = {
                        when (axis) {
                            1 -> {
                                val dx = accumX
                                val velX = runCatching { velocityTracker.calculateVelocity().x }.getOrDefault(0f)
                                isHorizontalDragging = false
                                rawSwipeX = 0f
                                val nextTrack = dx < -swipeThresholdPx || (velX < -flingVelPx && dx < -minFlingDistPx)
                                val prevTrack = dx > swipeThresholdPx || (velX > flingVelPx && dx > minFlingDistPx)
                                if (nextTrack) curOnNext()
                                else if (prevTrack) curOnPrev()
                            }
                            2 -> {
                                val velY = runCatching { velocityTracker.calculateVelocity().y }.getOrDefault(0f)
                                curOnSheetDragEnd(velY)
                            }
                        }
                        axis = 0
                    },
                    onDragCancel = {
                        if (axis == 1) {
                            isHorizontalDragging = false
                            rawSwipeX = 0f
                        } else if (axis == 2) {
                            curOnSheetDragEnd(0f)
                        }
                        axis = 0
                    },
                )
            },
    ) {
        val uiStyle = LocalUiStyle.current
        val isMiniFilled = state.miniPlayerStyle in setOf("theme_fill", "cover_fill", "cover_flow")
        val fgPrimary = if (isMiniFilled) Color.White else palette.textPrimary
        val fgMuted = if (isMiniFilled) Color.White.copy(alpha = 0.80f) else palette.textMuted
        Surface(
            color = if (isMiniFilled) Color.Transparent else uiStyle.cardColor(palette),
            border = BorderStroke(1.dp, if (isMiniFilled) Color.White.copy(alpha = 0.24f) else uiStyle.cardBorder(palette)),
            shape = RoundedCornerShape(topStart = uiShape.miniTop, topEnd = uiShape.miniTop),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val p = curExpandProgress().coerceIn(0f, 1f)
                    alpha = (1f - p * 3.2f).coerceIn(0f, 1f)
                    translationY = -p * 28f
                },
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (isMiniFilled) {
                    StyledCardBackdrop(
                        style = state.miniPlayerStyle,
                        palette = palette,
                        thumbPath = item.thumbPath,
                        isPlaying = state.isPlaying,
                        flowMotion = state.flowMotion,
                        reducedMotion = state.reducedMotion,
                        modifier = Modifier.matchParentSize(),
                    )
                }
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onExpand() }
                            .padding(top = 1.dp, bottom = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(34.dp)
                                .height(3.5.dp)
                                .clip(CircleShape)
                                .background(fgMuted.copy(alpha = 0.45f))
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { translationX = animSwipeX * 0.45f },
                    ) {
                        Box(
                            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(uiShape.thumb)).background(Color(0xFF111115)).clickable { onExpand() },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (item.thumbPath != null && File(item.thumbPath).exists()) {
                                AsyncImage(model = File(item.thumbPath), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            } else {
                                Icon(Icons.Default.MusicNote, contentDescription = null, tint = palette.accent)
                            }
                        }
                        Spacer(Modifier.width(9.dp))
                        // Tap track title/artist opens Full-Screen Player; swipe left/right skips; drag up expands smoothly
                        Column(modifier = Modifier.weight(1f).clickable { onExpand() }) {
                            Text(item.title, color = fgPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(item.channel.takeIf { it.isNotBlank() }, item.ext).joinToString(" · "), color = fgMuted, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = onPrev, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.SkipPrevious, contentDescription = "Prev", tint = fgPrimary, modifier = Modifier.size(20.dp))
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (isMiniFilled) Color.White else palette.accent,
                            onClick = onTogglePlayPause,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Play/Pause",
                                    tint = if (isMiniFilled) palette.accent else Color.White,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                        IconButton(onClick = onNext, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = fgPrimary, modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = onExpand, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Default.OpenInFull, contentDescription = "Expand", tint = fgMuted, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = fgMuted, modifier = Modifier.size(17.dp))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(MainViewModel.formatDuration(curSec), color = fgMuted, fontSize = 10.5.sp)
                        CustomSeekBar(
                            style = state.miniSeekbarStyle,
                            fraction = fraction,
                            accent = if (isMiniFilled) Color.White else palette.accent,
                            waveform = state.currentWaveform,
                            isPlaying = state.isPlaying,
                            reducedMotion = state.reducedMotion,
                            inactiveColor = if (isMiniFilled) Color.White.copy(alpha = 0.30f) else palette.cardBorder,
                            trackHeight = 4.dp,
                            thumbRadius = 5.5.dp,
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                            onScrub = { v -> dragging = true; dragFraction = v },
                            onScrubFinished = { v -> val target = (v * totalMs).toLong(); dragging = false; onSeekTo(target) },
                        )
                        Text(MainViewModel.formatDuration(totSec), color = fgMuted, fontSize = 10.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeButton(selected: Boolean, label: String, palette: AppPalette, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val uiShape = LocalUiShape.current
    Surface(
        shape = RoundedCornerShape(uiShape.chip),
        color = if (selected) palette.accent else palette.inputBg,
        border = BorderStroke(1.dp, if (selected) palette.accent else palette.cardBorder),
        onClick = onClick,
        modifier = modifier,
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
            Text(label, color = if (selected) Color.White else palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun cleanButtonLabel(raw: String): String =
    raw.trim().removePrefix("☕").removePrefix("↓").removePrefix("■").trim()

@Composable
private fun ChoicePill(selected: Boolean, label: String, palette: AppPalette, onClick: () -> Unit) {
    val uiShape = LocalUiShape.current
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Surface(
            shape = RoundedCornerShape(uiShape.chip),
            color = if (selected) palette.accent else palette.inputBg,
            border = BorderStroke(1.dp, if (selected) palette.accent else palette.cardBorder),
            onClick = onClick,
            modifier = Modifier.height(34.dp),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                Text(
                    text = label,
                    color = if (selected) Color.White else palette.textPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun OptionChip(checked: Boolean, label: String, palette: AppPalette, onClick: () -> Unit) {
    val uiShape = LocalUiShape.current
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Surface(
            shape = RoundedCornerShape(uiShape.chip),
            color = if (checked) palette.accent.copy(alpha = 0.22f) else palette.inputBg,
            border = BorderStroke(1.dp, if (checked) palette.accent else palette.cardBorder),
            onClick = onClick,
            modifier = Modifier.height(34.dp),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                Text(
                    text = label,
                    color = if (checked) palette.textPrimary else palette.textMuted,
                    fontSize = 12.sp,
                    fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}
