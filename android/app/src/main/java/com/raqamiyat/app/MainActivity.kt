package com.raqamiyat.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.raqamiyat.app.model.BottomNavTab
import com.raqamiyat.app.model.CurrencyFormatter
import com.raqamiyat.app.ui.components.RaqamiyatBrandLogo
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Start Background Notification Channel & Poller
        AppNotificationSync(this).startContinuousBackgroundSync()

        // Handle initial Deep Link / App Link if launched via URL
        intent?.dataString?.let { viewModel.handleIncomingDeepLink(it) }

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
                    is UiEffect.StartApkSelfUpdate -> downloadAndInstallApk(effect.apkUrl, effect.versionName)
                }
            }
        }

        setContent {
            RaqamiyatTheme {
                val uiState by viewModel.uiState.collectAsState()
                RaqamiyatMainShell(
                    uiState = uiState,
                    viewModel = viewModel,
                    onLaunchExternalScheme = { openShamCashNativeApp(it) }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.dataString?.let { viewModel.handleIncomingDeepLink(it) }
    }

    override fun onResume() {
        super.onResume()
        viewModel.verifyPendingShamCashOnResume()
        viewModel.refreshWallet()
    }

    /**
     * Launches the official ShamCash Android app directly via shamcash:// or package intent,
     * ensuring the user pays inside ShamCash app rather than getting stuck in a browser.
     */
    private fun openShamCashNativeApp(rawUrl: String) {
        try {
            if (rawUrl.startsWith("intent://")) {
                val parsed = Intent.parseUri(rawUrl, Intent.URI_INTENT_SCHEME)
                startActivity(parsed)
                return
            }
            val uri = Uri.parse(rawUrl)
            // Try explicit ShamCash package first if installed
            val shamIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("com.shamcash.app")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (shamIntent.resolveActivity(packageManager) != null) {
                startActivity(shamIntent)
                return
            }
            // Fallback to generic scheme handler (shamcash:// or Custom Tab)
            val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(fallback)
        } catch (_: Exception) {
            Toast.makeText(
                this,
                "يرجى التأكد من تثبيت تطبيق شام كاش (ShamCash) على هاتفك لإتمام الدفع المباشر.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun openGoogleSsoCustomTab(url: String) {
        try {
            val customTabsIntent = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
            customTabsIntent.launchUrl(this, Uri.parse(url))
        } catch (_: Exception) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    private fun downloadAndInstallApk(apkUrl: String, versionName: String) {
        Toast.makeText(this, "جاري تحميل تحديث رقميات ($versionName)...", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val outDir = File(cacheDir, "updates").apply { mkdirs() }
                val apkFile = File(outDir, "Raqamiyat-Update.apk")
                val conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20000
                    readTimeout = 45000
                    instanceFollowRedirects = true
                    connect()
                }
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { input ->
                        FileOutputStream(apkFile).use { output ->
                            input.copyTo(output)
                        }
                    }
                    withContext(Dispatchers.Main) {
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
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "تعذر تحميل التحديث تلقائياً، حاول لاحقاً.", Toast.LENGTH_SHORT).show()
                }
            }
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
            uiState.selectedProduct != null ||
            uiState.showCartScreen ||
            uiState.showWalletScreen ||
            uiState.selectedOrderDetail != null ||
            uiState.showAuthScreen ||
            uiState.showNotificationsScreen ||
            uiState.activeLegalDoc != null ||
            uiState.fallbackWebUrl != null ||
            uiState.pendingMtnState != null
    )
    BackHandler(enabled = canInterceptBack) {
        viewModel.handleSystemBack()
    }

    // 1. First-Time Install & First-Use Welcome Onboarding Tour
    if (uiState.showOnboarding) {
        OnboardingScreen(
            initialCurrency = uiState.preferredCurrency,
            onFinish = { cur, openAuth, mode ->
                viewModel.completeOnboarding(cur, openAuth, mode)
            }
        )
        return
    }

    // 2. Main Native App Scaffold with Top Header + Persistent 5-Tab Bottom Navigation
    val hideChromeBars = uiState.showAuthScreen ||
        uiState.fallbackWebUrl != null ||
        uiState.selectedProduct != null ||
        uiState.showCartScreen ||
        uiState.showWalletScreen ||
        uiState.selectedOrderDetail != null ||
        uiState.showNotificationsScreen ||
        uiState.activeLegalDoc != null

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
            if (!hideChromeBars) {
                RaqamiyatTopAppBar(uiState = uiState, viewModel = viewModel)
            }
        },
        bottomBar = {
            if (!hideChromeBars) {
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
            when {
                uiState.fallbackWebUrl != null -> {
                    FallbackHostedWebScreen(
                        url = uiState.fallbackWebUrl,
                        title = uiState.fallbackWebTitle,
                        onClose = { viewModel.closeFallbackWebPage() },
                        onLaunchExternalScheme = onLaunchExternalScheme
                    )
                }
                uiState.showAuthScreen -> {
                    AuthFullScreen(uiState = uiState, viewModel = viewModel)
                }
                uiState.activeLegalDoc != null -> {
                    LegalDocumentScreen(
                        docType = uiState.activeLegalDoc,
                        legal = uiState.legalPages,
                        onClose = { viewModel.setLegalDoc(null) }
                    )
                }
                uiState.showNotificationsScreen -> {
                    NotificationsCenterScreen(uiState = uiState, viewModel = viewModel)
                }
                uiState.selectedOrderDetail != null -> {
                    OrderDetailScreen(
                        detail = uiState.selectedOrderDetail,
                        uiState = uiState,
                        viewModel = viewModel
                    )
                }
                uiState.showCartScreen -> {
                    CartScreen(uiState = uiState, viewModel = viewModel)
                }
                uiState.showWalletScreen -> {
                    WalletAndGatewaysScreen(uiState = uiState, viewModel = viewModel)
                }
                uiState.selectedProduct != null -> {
                    ProductDetailScreen(
                        product = uiState.selectedProduct,
                        uiState = uiState,
                        viewModel = viewModel
                    )
                }
                else -> {
                    when (uiState.activeTab) {
                        BottomNavTab.HOME -> HomeScreen(uiState = uiState, viewModel = viewModel)
                        BottomNavTab.CATEGORIES -> CategoriesScreen(uiState = uiState, viewModel = viewModel)
                        BottomNavTab.SEARCH -> SearchAndFilterScreen(uiState = uiState, viewModel = viewModel)
                        BottomNavTab.ORDERS -> OrdersListScreen(uiState = uiState, viewModel = viewModel)
                        BottomNavTab.ACCOUNT -> AccountHubScreen(uiState = uiState, viewModel = viewModel)
                    }
                }
            }
        }
    }

    // Inline MTN Cash Mobile SMS OTP Bottom Sheet (whenever active)
    uiState.pendingMtnState?.let { mtn ->
        MtnCashOtpBottomSheet(
            mtnState = mtn,
            savedPhones = uiState.walletState.savedMtnPhones,
            viewModel = viewModel
        )
    }
}

@Composable
private fun RaqamiyatTopAppBar(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    Surface(
        color = RaqObsidian.copy(alpha = 0.96f),
        border = BorderStroke(0.5.dp, RaqBorderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            RaqamiyatBrandLogo(compact = true)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Live Wallet Balance + Currency Switch Pill
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            if (uiState.isAuthenticated) viewModel.openWalletScreen(true)
                            else viewModel.toggleCurrency()
                        },
                    shape = RoundedCornerShape(50),
                    color = RaqCardSurface,
                    border = BorderStroke(1.dp, RaqGold.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AccountBalanceWallet,
                            contentDescription = null,
                            tint = RaqGold,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (uiState.isAuthenticated) {
                                CurrencyFormatter.formatPrimary(uiState.walletState.balanceUsd, uiState.preferredCurrency, uiState.sypRate)
                            } else {
                                if (uiState.preferredCurrency == "SYP") "ل.س SYP" else "USD $"
                            },
                            color = RaqGoldBright,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                    }
                }

                // Currency Quick Switch Icon
                IconButton(
                    onClick = { viewModel.toggleCurrency() },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CurrencyExchange,
                        contentDescription = "تبديل العملة",
                        tint = RaqCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Notifications Bell
                IconButton(
                    onClick = { viewModel.setNotificationsScreen(true) },
                    modifier = Modifier.size(36.dp)
                ) {
                    BadgedBox(
                        badge = {
                            if (uiState.notifications.isNotEmpty()) {
                                Badge(containerColor = RaqCoralRed)
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Notifications,
                            contentDescription = "الإشعارات",
                            tint = RaqTextPrimary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                // Shopping Cart with Dynamic Item Count Badge
                IconButton(
                    onClick = { viewModel.openCartScreen(true) },
                    modifier = Modifier.size(36.dp)
                ) {
                    BadgedBox(
                        badge = {
                            if (uiState.totalCartCount > 0) {
                                Badge(containerColor = RaqGold, contentColor = RaqObsidian) {
                                    Text(uiState.totalCartCount.toString(), fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ShoppingCart,
                            contentDescription = "السلة",
                            tint = RaqGoldBright,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RaqamiyatBottomNavBar(
    activeTab: BottomNavTab,
    onSelectTab: (BottomNavTab) -> Unit
) {
    NavigationBar(
        containerColor = RaqDeepNavy,
        tonalElevation = 8.dp
    ) {
        BottomNavTab.entries.forEach { tab ->
            val selected = activeTab == tab
            val icon: ImageVector = when (tab) {
                BottomNavTab.HOME -> Icons.Filled.Home
                BottomNavTab.CATEGORIES -> Icons.Filled.GridView
                BottomNavTab.SEARCH -> Icons.Filled.Search
                BottomNavTab.ORDERS -> Icons.Filled.ReceiptLong
                BottomNavTab.ACCOUNT -> Icons.Filled.Person
            }
            NavigationBarItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                icon = { Icon(icon, contentDescription = tab.labelAr) },
                label = {
                    Text(
                        text = tab.labelAr,
                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                        fontSize = 11.sp
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = RaqObsidian,
                    selectedTextColor = RaqGoldBright,
                    indicatorColor = RaqGold,
                    unselectedIconColor = RaqTextSecondary,
                    unselectedTextColor = RaqTextSecondary
                )
            )
        }
    }
}
