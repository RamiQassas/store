package com.raqamiyat.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import coil.Coil
import coil.ImageLoader
import coil.decode.SvgDecoder
import com.raqamiyat.app.model.AppVersionInfo
import com.raqamiyat.app.model.BottomNavTab
import com.raqamiyat.app.model.CurrencyFormatter
import com.raqamiyat.app.model.UpdateDownloadState
import com.raqamiyat.app.ui.components.ActionFeedbackOverlay
import com.raqamiyat.app.ui.components.AnimatedBalanceText
import com.raqamiyat.app.ui.components.PulsingLiveDot
import com.raqamiyat.app.ui.components.RaqamiyatBrandLogo
import com.raqamiyat.app.ui.components.bounceClick
import com.raqamiyat.app.ui.screens.*
import com.raqamiyat.app.ui.theme.*
import com.raqamiyat.app.viewmodel.RaqamiyatUiState
import com.raqamiyat.app.viewmodel.RaqamiyatViewModel
import com.raqamiyat.app.viewmodel.UiEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {

    private val viewModel: RaqamiyatViewModel by viewModels()
    private var pendingDownloadedApkForInstall: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Configure global Coil ImageLoader with SVG support & smooth crossfade for all product/gateway media
        Coil.setImageLoader(
            ImageLoader.Builder(applicationContext)
                .components { add(SvgDecoder.Factory()) }
                .crossfade(true)
                .respectCacheHeaders(false)
                .build()
        )

        // Start Background Notification Channel & Poller
        AppNotificationSync(this).startContinuousBackgroundSync()

        // Handle initial Deep Link / App Link if launched via URL (clear afterwards to prevent rotation replay)
        intent?.dataString?.let {
            viewModel.handleIncomingDeepLink(it)
            intent?.data = null
        }

        lifecycleScope.launch {
            viewModel.effects.collectLatest { effect ->
                when (effect) {
                    is UiEffect.LaunchShamCashUri -> openShamCashNativeApp(effect.uri)
                    is UiEffect.LaunchGoogleSso -> openGoogleSsoCustomTab(effect.url)
                    is UiEffect.LaunchAdminCameraStudio -> {
                        startActivity(Intent(this@MainActivity, NativeCameraStudioActivity::class.java))
                    }
                    is UiEffect.CopyText -> {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText(effect.label, effect.value))
                    }
                    is UiEffect.StartApkSelfUpdate -> downloadAndInstallApk(effect.apkUrl, effect.fallbackApkUrl, effect.versionName)
                    is UiEffect.LaunchDownloadedApk -> {
                        val f = File(effect.apkPath)
                        if (f.exists() && f.length() > 1_000_000L) {
                            launchApkInstaller(f)
                        } else {
                            viewModel.onApkDownloadError("ملف التحديث غير موجود، يرجى إعادة التنزيل.")
                        }
                    }
                }
            }
        }

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            RaqamiyatTheme(themeMode = AppThemeMode.fromKey(uiState.themeMode)) {
                var showLaunchSplash by remember { mutableStateOf(true) }
                LaunchedEffect(Unit) {
                    kotlinx.coroutines.delay(1650)
                    showLaunchSplash = false
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    RaqamiyatMainShell(
                        uiState = uiState,
                        viewModel = viewModel,
                        onLaunchExternalScheme = { openShamCashNativeApp(it) }
                    )
                    ActionFeedbackOverlay(
                        state = uiState.actionFeedback,
                        onDismiss = { viewModel.dismissActionFeedback() }
                    )
                    val blockedUpdate = uiState.availableUpdate?.takeIf {
                        it.forceUpdate || it.versionCode > BuildConfig.VERSION_CODE
                    }
                    if (blockedUpdate != null) {
                        BackHandler(enabled = true) { /* Hard-blocked until updated */ }
                        MandatoryUpdateBlockerScreen(
                            upd = blockedUpdate,
                            uiState = uiState,
                            onUpdateNow = { viewModel.triggerApkSelfUpdate() },
                            onRetryCheck = { viewModel.checkAppUpdate(manual = true) },
                            onOpenBrowserDownload = {
                                openTrustedDownloadInBrowser(
                                    blockedUpdate.downloadPageUrl.ifBlank { "https://raqamiyatapp.com/download/app/" }
                                )
                            }
                        )
                    }
                    AnimatedVisibility(
                        visible = showLaunchSplash,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(420)) + scaleOut(targetScale = 1.07f, animationSpec = tween(420))
                    ) {
                        RaqamiyatLaunchSplashOverlay()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.dataString?.let {
            viewModel.handleIncomingDeepLink(it)
            intent.data = null
        }
        setIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.checkAppUpdate()
        viewModel.checkPendingGoogleSsoOnResume()
        viewModel.verifyPendingShamCashOnResume()
        viewModel.refreshWallet()
        pendingDownloadedApkForInstall?.let { apkFile ->
            if (apkFile.exists() && (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls())) {
                pendingDownloadedApkForInstall = null
                launchApkInstaller(apkFile)
            }
        }
    }

    /**
     * Launches the official ShamCash Android app directly via shamcash:// or package intent,
     * ensuring the user pays inside ShamCash app rather than getting stuck in a browser.
     */
    private fun openShamCashNativeApp(rawUrl: String) {
        try {
            if (rawUrl.startsWith("raqamiyat://", ignoreCase = true)) {
                viewModel.closeFallbackWebPage()
                viewModel.handleIncomingDeepLink(rawUrl)
                return
            }
            if (rawUrl.startsWith("intent://", ignoreCase = true)) {
                val parsed = Intent.parseUri(rawUrl, Intent.URI_INTENT_SCHEME).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    component = null
                    selector = null
                }
                if (parsed.resolveActivity(packageManager) != null) {
                    startActivity(parsed)
                    return
                }
                val fallbackUrl = parsed.getStringExtra("browser_fallback_url").orEmpty()
                if (fallbackUrl.startsWith("https://", ignoreCase = true)) {
                    openGoogleSsoCustomTab(fallbackUrl)
                    return
                }
            }
            val uri = Uri.parse(rawUrl)
            val scheme = uri.scheme?.lowercase().orEmpty()
            if (scheme !in setOf("shamcash", "https")) {
                return
            }
            // Try explicit ShamCash package first if installed
            val shamIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("com.shamcash.app")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (shamIntent.resolveActivity(packageManager) != null) {
                startActivity(shamIntent)
                return
            }
            if (scheme == "https") {
                openGoogleSsoCustomTab(rawUrl)
                return
            }
            // Fallback to generic scheme handler (shamcash://)
            val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(fallback)
        } catch (_: Throwable) {
            Toast.makeText(
                this,
                "يرجى التأكد من تثبيت تطبيق شام كاش (ShamCash) على هاتفك لإتمام الدفع المباشر.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun openGoogleSsoCustomTab(url: String) {
        try {
            val darkParams = androidx.browser.customtabs.CustomTabColorSchemeParams.Builder()
                .setToolbarColor(android.graphics.Color.parseColor("#0C1324"))
                .setNavigationBarColor(android.graphics.Color.parseColor("#060A14"))
                .build()
            val customTabsIntent = CustomTabsIntent.Builder()
                .setColorScheme(CustomTabsIntent.COLOR_SCHEME_DARK)
                .setDefaultColorSchemeParams(darkParams)
                .setShowTitle(true)
                .setUrlBarHidingEnabled(true)
                .build()
            customTabsIntent.launchUrl(this, Uri.parse(url))
        } catch (_: Exception) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    private fun isTrustedUpdateHost(host: String?): Boolean {
        val h = host?.lowercase()?.trim().orEmpty()
        return h == "raqamiyatapp.com" ||
            h == "www.raqamiyatapp.com" ||
            h == "github.com" ||
            h.endsWith(".githubusercontent.com")
    }

    private fun openTrustedDownloadInBrowser(rawUrl: String) {
        val parsedUri = runCatching { Uri.parse(rawUrl.trim()) }.getOrNull()
        if (parsedUri == null || !parsedUri.scheme.equals("https", ignoreCase = true) || !isTrustedUpdateHost(parsedUri.host)) {
            Toast.makeText(this, "رابط التحميل غير موثوق.", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, parsedUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }

    private fun launchApkInstaller(apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            pendingDownloadedApkForInstall = apkFile
            Toast.makeText(this, "يرجى السماح لتطبيق رقميات بتثبيت التحديثات ثم العودة.", Toast.LENGTH_LONG).show()
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:$packageName")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { startActivity(settingsIntent) }
            return
        }
        val contentUri = FileProvider.getUriForFile(
            this@MainActivity,
            "$packageName.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(installIntent)
    }

    private fun downloadAndInstallApk(primaryUrl: String, fallbackUrl: String, versionName: String) {
        val candidates = listOf(primaryUrl.trim(), fallbackUrl.trim())
            .filter { url ->
                val uri = runCatching { Uri.parse(url) }.getOrNull()
                url.isNotBlank() && uri != null && uri.scheme.equals("https", ignoreCase = true) && isTrustedUpdateHost(uri.host)
            }
            .distinct()

        if (candidates.isEmpty()) {
            viewModel.onApkDownloadError("رابط التحديث غير موثوق أو غير متوفر حالياً.")
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            val outDir = File(cacheDir, "updates").apply { mkdirs() }
            val tmpFile = File(outDir, "Raqamiyat-Update.apk.tmp")
            val apkFile = File(outDir, "Raqamiyat-Update.apk")
            var succeeded = false

            for (candidateUrl in candidates) {
                var conn: HttpURLConnection? = null
                try {
                    withContext(Dispatchers.Main) {
                        viewModel.onApkDownloadProgress(
                            UpdateDownloadState(
                                isDownloading = true,
                                progressPercent = 2,
                                statusText = "جاري الاتصال بخادم التحديث..."
                            )
                        )
                    }
                    conn = (URL(candidateUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 15000
                        readTimeout = 30000
                        instanceFollowRedirects = true
                        useCaches = false
                        setRequestProperty("Accept-Encoding", "identity")
                        setRequestProperty("User-Agent", "RaqamiyatAndroid/1.0.0 Updater")
                        connect()
                    }
                    val finalHost = conn.url?.host
                    val headerLen = conn.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
                    val totalBytes = if (conn.contentLengthLong > 0L) conn.contentLengthLong else headerLen
                    if (conn.responseCode in 200..299 && conn.url?.protocol.equals("https", ignoreCase = true) && isTrustedUpdateHost(finalHost)) {
                        var downloaded = 0L
                        var lastEmitMs = android.os.SystemClock.elapsedRealtime()
                        var lastWindowBytes = 0L
                        var smoothedSpeed = 0.0
                        val fallbackEstTotal = 18_000_000L

                        withContext(Dispatchers.Main) {
                            viewModel.onApkDownloadProgress(
                                UpdateDownloadState(
                                    isDownloading = true,
                                    progressPercent = 1,
                                    downloadedBytes = 0L,
                                    totalBytes = if (totalBytes > 0L) totalBytes else 0L,
                                    speedBytesPerSec = 0L,
                                    etaSeconds = -1L,
                                    statusText = "جاري بدء تنزيل التحديث..."
                                )
                            )
                        }

                        conn.inputStream.use { input ->
                            FileOutputStream(tmpFile).use { output ->
                                val buf = ByteArray(32768)
                                while (true) {
                                    val read = input.read(buf)
                                    if (read == -1) break
                                    output.write(buf, 0, read)
                                    downloaded += read

                                    val nowMs = android.os.SystemClock.elapsedRealtime()
                                    val dtMs = nowMs - lastEmitMs
                                    if (dtMs >= 220L) {
                                        val deltaBytes = downloaded - lastWindowBytes
                                        val instSpeed = (deltaBytes * 1000.0) / dtMs.coerceAtLeast(1L)
                                        smoothedSpeed = if (smoothedSpeed <= 0.0) instSpeed else (smoothedSpeed * 0.65 + instSpeed * 0.35)
                                        val speedLong = smoothedSpeed.toLong().coerceAtLeast(0L)

                                        val pct = if (totalBytes > 0L) {
                                            ((downloaded * 99L) / totalBytes).toInt().coerceIn(1, 99)
                                        } else {
                                            ((downloaded * 99L) / fallbackEstTotal).toInt().coerceIn(1, 99)
                                        }

                                        val etaSec = if (totalBytes > 0L && speedLong > 512L) {
                                            ((totalBytes - downloaded).coerceAtLeast(0L) / speedLong).coerceAtLeast(1L)
                                        } else {
                                            -1L
                                        }

                                        lastEmitMs = nowMs
                                        lastWindowBytes = downloaded

                                        withContext(Dispatchers.Main) {
                                            viewModel.onApkDownloadProgress(
                                                UpdateDownloadState(
                                                    isDownloading = true,
                                                    progressPercent = pct,
                                                    downloadedBytes = downloaded,
                                                    totalBytes = if (totalBytes > 0L) totalBytes else 0L,
                                                    speedBytesPerSec = speedLong,
                                                    etaSeconds = etaSec,
                                                    statusText = "جاري تنزيل التحديث..."
                                                )
                                            )
                                        }
                                    }
                                }
                                output.flush()
                            }
                        }
                        if (tmpFile.exists() && tmpFile.length() > 1_000_000L) {
                            if (apkFile.exists()) apkFile.delete()
                            if (!tmpFile.renameTo(apkFile)) {
                                tmpFile.copyTo(apkFile, overwrite = true)
                                tmpFile.delete()
                            }
                            val finalLen = apkFile.length()
                            withContext(Dispatchers.Main) {
                                viewModel.onApkDownloadReadyForInstall(apkFile.absolutePath, finalLen)
                                launchApkInstaller(apkFile)
                            }
                            succeeded = true
                            break
                        }
                    }
                } catch (_: Throwable) {
                    // Try next candidate URL automatically
                } finally {
                    try {
                        conn?.disconnect()
                    } catch (_: Throwable) {
                    }
                }
            }

            if (!succeeded) {
                withContext(Dispatchers.Main) {
                    viewModel.onApkDownloadError("تعذر إكمال تنزيل التحديث تلقائياً. حاول مجدداً أو استخدم التحميل عبر المتصفح.")
                }
            }
        }
    }
}

@Composable
private fun MandatoryUpdateBlockerScreen(
    upd: AppVersionInfo,
    uiState: RaqamiyatUiState,
    onUpdateNow: () -> Unit,
    onRetryCheck: () -> Unit,
    onOpenBrowserDownload: () -> Unit
) {
    val st = uiState.updateDownloadState
    val isDownloading = st.isDownloading
    val isReady = st.isReadyToInstall
    val animatedProgress by animateFloatAsState(
        targetValue = (st.progressPercent.coerceIn(0, 100)) / 100f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "updateProgressAnim"
    )
    val haloTransition = rememberInfiniteTransition(label = "updateHalo")
    val haloScale by haloTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "haloScale"
    )

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .clickable(enabled = false) { },
        color = RaqObsidian
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(RaqAmbientAuraBrush)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)
            ) {
                // Hero Logo with Subtle Electric-Blue Breathing Aura
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(124.dp)
                            .scale(haloScale)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    listOf(
                                        (if (isReady) RaqEmerald else RaqGold).copy(alpha = 0.24f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(RaqCardSurface)
                            .border(
                                1.5.dp,
                                (if (isReady) RaqEmerald else RaqGold).copy(alpha = 0.55f),
                                RoundedCornerShape(26.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.raqamiyat_icon),
                            contentDescription = "شعار رقميات",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(58.dp)
                        )
                    }
                }

                // Clean Focused Title & Subtitle
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = (if (isReady) RaqEmerald else RaqGold).copy(alpha = 0.13f),
                        border = BorderStroke(1.dp, (if (isReady) RaqEmerald else RaqGold).copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PulsingLiveDot(color = if (isReady) RaqEmerald else RaqGoldBright, size = 6.dp)
                            Text(
                                text = if (isReady) "التحديث جاهز للتثبيت" else "تحديث إجباري • ${upd.versionName.ifBlank { "1.0.0" }}",
                                color = if (isReady) RaqEmerald else RaqGoldBright,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp
                            )
                        }
                    }

                    Text(
                        text = if (isReady) "اكتمل التنزيل بنجاح ✓" else "تحديث جديد لرقميات",
                        color = RaqTextPrimary,
                        fontWeight = FontWeight.Black,
                        fontSize = 24.sp,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (isReady) {
                            "اضغط على زر التثبيت بالأسفل لفتح النسخة المحدثة فوراً."
                        } else {
                            "أضفنا تحسينات مهمة للسرعة والأمان. حدّث التطبيق للمتابعة."
                        },
                        color = RaqTextSecondary,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center
                    )
                }

                // Optional Clean Release Note Strip (Only when idle & notes exist)
                if (!isDownloading && !isReady && upd.releaseNotes.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = RaqCardSurface.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, RaqBorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = RaqGoldBright,
                                modifier = Modifier.size(17.dp).padding(top = 2.dp)
                            )
                            Text(
                                text = upd.releaseNotes.trim(),
                                color = RaqTextSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 19.sp
                            )
                        }
                    }
                }

                // Live Download Telemetry Card (Size + Speed + Remaining ETA + 0..100% Bar)
                AnimatedVisibility(
                    visible = isDownloading || isReady,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = RaqCardSurface,
                        border = BorderStroke(
                            1.2.dp,
                            (if (isReady) RaqEmerald else RaqGold).copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = st.statusText.ifBlank { "جاري تنزيل التحديث..." },
                                    color = RaqTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "${st.progressPercent}%",
                                    color = if (isReady) RaqEmerald else RaqGoldBright,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 17.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }

                            // Smooth Gradient Progress Track
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(RaqBorderSubtle.copy(alpha = 0.55f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(animatedProgress.coerceIn(0.02f, 1f))
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            Brush.horizontalGradient(
                                                if (isReady) {
                                                    listOf(RaqEmerald, RaqEmerald.copy(alpha = 0.85f))
                                                } else {
                                                    listOf(RaqGold, RaqGoldBright)
                                                }
                                            )
                                        )
                                )
                            }

                            // 3 Crisp Telemetry Chips: Size | Speed | Remaining
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                UpdateTelemetryPill(
                                    label = "الحجم",
                                    value = st.formattedSizeProgress(),
                                    accent = RaqTextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                UpdateTelemetryPill(
                                    label = "السرعة",
                                    value = st.formattedSpeed(),
                                    accent = RaqCyan,
                                    modifier = Modifier.weight(1f)
                                )
                                UpdateTelemetryPill(
                                    label = "المتبقي",
                                    value = st.formattedEta(),
                                    accent = if (isReady) RaqEmerald else RaqGoldBright,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                if (st.errorText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = RaqCoralRed.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, RaqCoralRed.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = RaqCoralRed, modifier = Modifier.size(18.dp))
                            Text(st.errorText, color = RaqCoralRed, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Primary Action Button
                Button(
                    onClick = onUpdateNow,
                    enabled = !isDownloading,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isReady) RaqEmerald else RaqGold,
                        contentColor = RaqOnPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                ) {
                    if (isDownloading) {
                        CircularProgressIndicator(color = RaqOnPrimary, strokeWidth = 2.2.dp, modifier = Modifier.size(18.dp))
                    } else {
                        Icon(
                            imageVector = if (isReady) Icons.Filled.CheckCircle else Icons.Filled.DownloadForOffline,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            isReady -> "تثبيت التحديث الآن ✓"
                            isDownloading -> "جاري التنزيل • ${st.progressPercent}%"
                            else -> "تحديث التطبيق الآن"
                        },
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.5.sp
                    )
                }

                // Subtle Minimal Secondary Links
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onRetryCheck,
                        enabled = !uiState.isCheckingUpdate && !isDownloading
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, tint = RaqTextSecondary, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (uiState.isCheckingUpdate) "جاري الفحص..." else "إعادة الفحص",
                            color = RaqTextSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text("•", color = RaqTextMuted, modifier = Modifier.padding(horizontal = 6.dp))
                    TextButton(onClick = onOpenBrowserDownload) {
                        Icon(Icons.Filled.OpenInBrowser, contentDescription = null, tint = RaqCyan, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "تحميل بالمتصفح",
                            color = RaqCyan,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateTelemetryPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = RaqCardElevated,
        border = BorderStroke(1.dp, RaqBorderSubtle.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(label, color = RaqTextMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
            Text(
                text = value,
                color = accent,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RaqamiyatMainShell(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel,
    onLaunchExternalScheme: (String) -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.toastMessage) {
        val msg = uiState.toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message = msg, duration = SnackbarDuration.Short)
            viewModel.clearToast()
        }
    }

    // Intercept system back whenever not on root Home tab
    val canInterceptBack = !uiState.showOnboarding && (
        uiState.activeTab != BottomNavTab.HOME ||
            uiState.showSearchScreen ||
            uiState.selectedProduct != null ||
            uiState.showCartScreen ||
            uiState.showWalletScreen ||
            uiState.selectedOrderDetail != null ||
            uiState.showAuthScreen ||
            uiState.pendingOtpState != null ||
            uiState.pendingPasswordResetState != null ||
            uiState.showEditProfileDialog ||
            uiState.showChangePasswordDialog ||
            uiState.showPlatformReviewDialog ||
            uiState.showNotificationsScreen ||
            uiState.showSupportChat ||
            uiState.activeLegalDoc != null ||
            uiState.fallbackWebUrl != null ||
            uiState.pendingMtnState != null ||
            uiState.pendingSyriatelState != null
    )
    BackHandler(enabled = canInterceptBack) {
        viewModel.handleSystemBack()
    }

    // 1. First-Time Install & First-Use Welcome Onboarding Tour
    if (uiState.showOnboarding) {
        val onboardingGateways = if (uiState.walletState.gateways.isNotEmpty()) {
            uiState.walletState.gateways
        } else {
            uiState.homeFeed?.gateways.orEmpty()
        }
        OnboardingScreen(
            initialCurrency = uiState.preferredCurrency,
            liveGateways = onboardingGateways,
            isGatewaysLoading = uiState.isHomeLoading && onboardingGateways.isEmpty(),
            onFinish = { cur, openAuth, mode ->
                viewModel.completeOnboarding(cur, openAuth, mode)
            },
            onGoogleQuickSignIn = { cur ->
                viewModel.completeOnboardingWithGoogle(cur)
            }
        )
        return
    }

    // 2. Main Native App Scaffold with Top Header + Persistent 5-Tab Bottom Navigation (with Wallet!)
    val hideChromeBars = uiState.showAuthScreen ||
        uiState.fallbackWebUrl != null ||
        uiState.selectedProduct != null ||
        uiState.showSearchScreen ||
        uiState.showCartScreen ||
        uiState.showWalletScreen ||
        uiState.selectedOrderDetail != null ||
        uiState.showNotificationsScreen ||
        uiState.showSupportChat ||
        uiState.activeLegalDoc != null

    val screenRouteKey = when {
        uiState.fallbackWebUrl != null -> "fallback"
        uiState.showAuthScreen -> "auth"
        uiState.showSupportChat -> "support_chat"
        uiState.activeLegalDoc != null -> "legal_${uiState.activeLegalDoc}"
        uiState.showNotificationsScreen -> "notifications"
        uiState.selectedOrderDetail != null -> "order_${uiState.selectedOrderDetail.id}"
        uiState.showCartScreen -> "cart"
        uiState.showWalletScreen -> "wallet"
        uiState.selectedProduct != null -> "product_${uiState.selectedProduct.id}"
        uiState.showSearchScreen -> "search"
        else -> "tab_${uiState.activeTab.name}"
    }

    Scaffold(
        containerColor = RaqObsidian,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = RaqCardElevated,
                    contentColor = RaqGoldBright,
                    shape = RoundedCornerShape(14.dp)
                )
            }
        },
        topBar = {
            AnimatedVisibility(
                visible = !hideChromeBars,
                enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(160))
            ) {
                RaqamiyatTopAppBar(uiState = uiState, viewModel = viewModel)
            }
        },
        bottomBar = {
            AnimatedVisibility(
                visible = !hideChromeBars,
                enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(160))
            ) {
                RaqamiyatBottomNavBar(
                    activeTab = uiState.activeTab,
                    onSelectTab = { viewModel.selectTab(it) }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (hideChromeBars) {
                        Modifier.statusBarsPadding().navigationBarsPadding()
                    } else {
                        Modifier.padding(innerPadding)
                    }
                )
        ) {
            AnimatedContent(
                targetState = screenRouteKey,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(250, easing = FastOutSlowInEasing)) +
                        scaleIn(initialScale = 0.98f, animationSpec = tween(250, easing = FastOutSlowInEasing)) +
                        slideInVertically(animationSpec = tween(250, easing = FastOutSlowInEasing)) { it / 32 })
                        .togetherWith(fadeOut(animationSpec = tween(160)))
                },
                label = "mainScreenTransition"
            ) { route ->
                when {
                    route == "fallback" && uiState.fallbackWebUrl != null -> {
                        FallbackHostedWebScreen(
                            url = uiState.fallbackWebUrl,
                            title = uiState.fallbackWebTitle,
                            onClose = { viewModel.closeFallbackWebPage() },
                            onLaunchExternalScheme = onLaunchExternalScheme
                        )
                    }
                    route == "auth" && uiState.showAuthScreen -> {
                        AuthFullScreen(uiState = uiState, viewModel = viewModel)
                    }
                    route == "support_chat" && uiState.showSupportChat -> {
                        LiveSupportChatScreen(uiState = uiState, viewModel = viewModel)
                    }
                    route.startsWith("legal_") && uiState.activeLegalDoc != null -> {
                        LegalDocumentScreen(
                            docType = uiState.activeLegalDoc,
                            legal = uiState.legalPages,
                            onClose = { viewModel.setLegalDoc(null) }
                        )
                    }
                    route == "notifications" && uiState.showNotificationsScreen -> {
                        NotificationsCenterScreen(uiState = uiState, viewModel = viewModel)
                    }
                    route.startsWith("order_") && uiState.selectedOrderDetail != null -> {
                        OrderDetailScreen(
                            detail = uiState.selectedOrderDetail,
                            uiState = uiState,
                            viewModel = viewModel
                        )
                    }
                    route == "cart" && uiState.showCartScreen -> {
                        CartScreen(uiState = uiState, viewModel = viewModel)
                    }
                    route == "wallet" && uiState.showWalletScreen -> {
                        WalletAndGatewaysScreen(uiState = uiState, viewModel = viewModel)
                    }
                    route.startsWith("product_") && uiState.selectedProduct != null -> {
                        ProductDetailScreen(
                            product = uiState.selectedProduct,
                            uiState = uiState,
                            viewModel = viewModel
                        )
                    }
                    route == "search" && uiState.showSearchScreen -> {
                        SearchAndFilterScreen(uiState = uiState, viewModel = viewModel)
                    }
                    else -> {
                        when (uiState.activeTab) {
                            BottomNavTab.HOME -> HomeScreen(uiState = uiState, viewModel = viewModel)
                            BottomNavTab.CATEGORIES -> CategoriesScreen(uiState = uiState, viewModel = viewModel)
                            BottomNavTab.WALLET -> WalletAndGatewaysScreen(uiState = uiState, viewModel = viewModel, isBottomTab = true)
                            BottomNavTab.ORDERS -> OrdersListScreen(uiState = uiState, viewModel = viewModel)
                            BottomNavTab.ACCOUNT -> AccountHubScreen(uiState = uiState, viewModel = viewModel)
                        }
                    }
                }
            }
        }
    }

    // Inline MTN Cash Mobile SMS OTP Bottom Sheet (whenever active)
    uiState.pendingMtnState?.let { mtn ->
        val mtnGw = uiState.walletState.gateways.firstOrNull {
            it.provider.contains("mtn", ignoreCase = true) || it.name.contains("cash mobile", ignoreCase = true)
        }
        MtnCashOtpBottomSheet(
            mtnState = mtn,
            savedPhones = uiState.walletState.savedMtnPhones,
            gatewayLogoUrl = mtnGw?.logoUrl.orEmpty(),
            viewModel = viewModel
        )
    }

    // Inline Syriatel Cash SMS OTP Bottom Sheet (whenever active)
    uiState.pendingSyriatelState?.let { syriatel ->
        val syrGw = uiState.walletState.gateways.firstOrNull {
            it.provider.contains("syriatel", ignoreCase = true) || it.name.contains("syriatel", ignoreCase = true)
        }
        SyriatelCashOtpBottomSheet(
            syrState = syriatel,
            savedPhones = uiState.walletState.savedSyriatelPhones,
            gatewayLogoUrl = syrGw?.logoUrl.orEmpty(),
            viewModel = viewModel
        )
    }

    if (uiState.showPlatformReviewDialog) {
        PlatformReviewDialog(
            isBusy = uiState.isReviewSubmitBusy,
            onDismiss = { viewModel.openPlatformReviewDialog(false) },
            onSubmit = { stars, body, isPublic -> viewModel.submitPlatformReview(stars, body, isPublic) }
        )
    }
}

@Composable
private fun RaqamiyatTopAppBar(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    val cartPulse by animateFloatAsState(
        targetValue = if (uiState.totalCartCount > 0) 1.0f else 0.96f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "cartPillScale"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(RaqGlassTint)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Ample room so "رقميات" ALWAYS renders on a single crisp line
            RaqamiyatBrandLogo(compact = true)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Quick Instant Search Button
                Surface(
                    modifier = Modifier
                        .size(37.dp)
                        .clip(CircleShape)
                        .bounceClick { viewModel.openSearchWithFilter("all") },
                    shape = CircleShape,
                    color = RaqCardSurface,
                    border = BorderStroke(0.8.dp, RaqGlassRim.copy(alpha = 0.7f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "البحث",
                            tint = RaqTextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Direct Live Support Chat Button
                Surface(
                    modifier = Modifier
                        .size(37.dp)
                        .clip(CircleShape)
                        .bounceClick { viewModel.openSupportChat() },
                    shape = CircleShape,
                    color = RaqEmerald.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, RaqEmerald.copy(alpha = 0.35f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.ChatBubbleOutline,
                            contentDescription = "الدردشة المباشرة",
                            tint = RaqEmerald,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                // Shopping Cart Pill with Animated Count
                Surface(
                    modifier = Modifier
                        .height(37.dp)
                        .scale(cartPulse)
                        .clip(RoundedCornerShape(RaqRadius.pill))
                        .bounceClick { viewModel.openCartScreen(true) },
                    shape = RoundedCornerShape(RaqRadius.pill),
                    color = if (uiState.totalCartCount > 0) RaqGold.copy(alpha = 0.16f) else RaqCardSurface,
                    border = BorderStroke(
                        0.8.dp,
                        if (uiState.totalCartCount > 0) RaqGold.copy(alpha = 0.45f) else RaqGlassRim.copy(alpha = 0.7f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = if (uiState.totalCartCount > 0) 11.dp else 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ShoppingBag,
                            contentDescription = "السلة",
                            tint = RaqGoldBright,
                            modifier = Modifier.size(17.dp)
                        )
                        if (uiState.totalCartCount > 0) {
                            Surface(
                                shape = CircleShape,
                                color = RaqGold
                            ) {
                                Text(
                                    text = uiState.totalCartCount.toString(),
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 10.5.sp,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, RaqGlassRim.copy(alpha = 0.8f), Color.Transparent)
                    )
                )
        )
    }
}

@Composable
private fun RaqamiyatLaunchSplashOverlay() {
    var revealed by remember { mutableStateOf(false) }
    var textRevealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        revealed = true
        kotlinx.coroutines.delay(240)
        textRevealed = true
    }

    val entranceScale by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.68f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "splashEntrance"
    )
    val entranceAlpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(480, easing = FastOutSlowInEasing),
        label = "splashAlpha"
    )
    val subOffsetY by animateFloatAsState(
        targetValue = if (textRevealed) 0f else 18f,
        animationSpec = tween(520, easing = FastOutSlowInEasing),
        label = "splashSubY"
    )
    val subAlpha by animateFloatAsState(
        targetValue = if (textRevealed) 1f else 0f,
        animationSpec = tween(520, easing = FastOutSlowInEasing),
        label = "splashSubAlpha"
    )
    val pulse = rememberInfiniteTransition(label = "splashPulse")
    val ringScale by pulse.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.55f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ringScale"
    )
    val ringAlpha by pulse.animateFloat(
        initialValue = 0.52f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ringAlpha"
    )
    val orbitRotation by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(3800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbitRotation"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF05070D), Color(0xFF0D172B), Color(0xFF05070D))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // Expanding Electric Blue Halo Pulse
        Box(
            modifier = Modifier
                .size(182.dp)
                .scale(ringScale)
                .clip(CircleShape)
                .border(2.2.dp, Color(0xFF0A84FF).copy(alpha = ringAlpha), CircleShape)
        )
        Box(
            modifier = Modifier
                .size(320.dp)
                .background(
                    Brush.radialGradient(
                        listOf(Color(0xFF0A84FF).copy(alpha = 0.28f), Color.Transparent)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .scale(entranceScale),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                // Orbital gradient shimmer halo around brand emblem
                Box(
                    modifier = Modifier
                        .size(134.dp)
                        .rotate(orbitRotation)
                        .clip(CircleShape)
                        .border(
                            width = 2.dp,
                            brush = Brush.sweepGradient(
                                listOf(
                                    Color.Transparent,
                                    Color(0xFF38BDF8).copy(alpha = 0.85f),
                                    Color(0xFF0A84FF),
                                    Color.Transparent
                                )
                            ),
                            shape = CircleShape
                        )
                )
                Box(
                    modifier = Modifier
                        .size(116.dp)
                        .shadow(32.dp, CircleShape, ambientColor = Color(0xFF0A84FF), spotColor = Color(0xFF0A84FF))
                        .clip(CircleShape)
                        .background(Color(0xFF141824))
                        .border(
                            width = 2.dp,
                            brush = Brush.linearGradient(listOf(Color(0xFF60B2FF), Color(0xFF0A84FF), Color(0xFF38BDF8))),
                            shape = CircleShape
                        )
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.raqamiyat_icon),
                        contentDescription = "شعار رقميات",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Text(
                text = "رقميات",
                color = Color.White.copy(alpha = entranceAlpha),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 34.sp,
                maxLines = 1,
                softWrap = false,
                letterSpacing = 0.sp
            )

            Text(
                text = "تسوّق التقنية بذكاء وثقة",
                color = Color(0xFF9EC5FE).copy(alpha = subAlpha),
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.offset(y = subOffsetY.dp)
            )

            LinearProgressIndicator(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .width(118.dp)
                    .height(3.5.dp)
                    .clip(RoundedCornerShape(50)),
                color = Color(0xFF0A84FF),
                trackColor = Color(0xFF1E293B)
            )
        }
    }
}

@Composable
private fun RaqamiyatBottomNavBar(
    activeTab: BottomNavTab,
    onSelectTab: (BottomNavTab) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(20.dp, RoundedCornerShape(28.dp), ambientColor = Color.Black.copy(alpha = 0.35f)),
            shape = RoundedCornerShape(28.dp),
            color = RaqGlassTint,
            border = BorderStroke(1.dp, RaqGlassRim.copy(alpha = 0.85f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomNavTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.15f else 1.0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "navIconScale_${tab.name}"
                    )
                    val pillBg by animateColorAsState(
                        targetValue = if (selected) RaqGold.copy(alpha = 0.18f) else Color.Transparent,
                        animationSpec = tween(220),
                        label = "navPillBg_${tab.name}"
                    )
                    val contentCol by animateColorAsState(
                        targetValue = if (selected) RaqGoldBright else RaqTextMuted,
                        animationSpec = tween(200),
                        label = "navCol_${tab.name}"
                    )
                    val icon: ImageVector = when (tab) {
                        BottomNavTab.HOME -> Icons.Filled.Home
                        BottomNavTab.CATEGORIES -> Icons.Filled.GridView
                        BottomNavTab.WALLET -> Icons.Filled.AccountBalanceWallet
                        BottomNavTab.ORDERS -> Icons.Filled.ReceiptLong
                        BottomNavTab.ACCOUNT -> Icons.Filled.Person
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(pillBg)
                            .then(
                                if (selected) Modifier.border(0.7.dp, RaqGold.copy(alpha = 0.32f), RoundedCornerShape(20.dp))
                                else Modifier
                            )
                            .clickable {
                                runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                onSelectTab(tab)
                            }
                            .padding(vertical = 7.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = tab.labelAr,
                            tint = contentCol,
                            modifier = Modifier
                                .size(22.dp)
                                .scale(iconScale)
                        )
                        Text(
                            text = tab.labelAr,
                            color = contentCol,
                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                            fontSize = 10.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
