package com.raqamiyat.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.raqamiyat.app.R
import com.raqamiyat.app.model.GatewayModel
import com.raqamiyat.app.ui.components.PulsingLiveDot
import com.raqamiyat.app.ui.components.RaqamiyatBrandLogo
import com.raqamiyat.app.ui.components.ShimmerBox
import com.raqamiyat.app.ui.components.bounceClick
import com.raqamiyat.app.ui.theme.*
import kotlinx.coroutines.launch

/**
 * Pure Apple Welcome Sheet Style Onboarding (Shown strictly ONCE on first install).
 * Zero boxy outlines, single-line brand header, warm human copy, live-synced payment gateways.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingScreen(
    initialCurrency: String,
    liveGateways: List<GatewayModel>,
    isGatewaysLoading: Boolean,
    onFinish: (selectedCurrency: String, openAuth: Boolean, authMode: String) -> Unit,
    onGoogleQuickSignIn: (selectedCurrency: String) -> Unit
) {
    val activeGateways = remember(liveGateways) {
        liveGateways.sortedBy { if (it.isBlocked) 1 else 0 }
    }
    val dynamicSummary = remember(activeGateways) {
        val working = activeGateways.filter { !it.isBlocked }
        (working.ifEmpty { activeGateways }).joinToString(" • ") { it.name }
            .ifBlank { "وسائل الدفع المعتمدة" }
    }

    val totalPages = 3
    val pagerState = rememberPagerState(pageCount = { totalPages })
    val scope = rememberCoroutineScope()
    var selectedCurrency by remember { mutableStateOf(initialCurrency) }
    var notificationsGranted by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = granted
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Clean Single-Line Top Bar (Never wraps "رقميات")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RaqamiyatBrandLogo(compact = true)
            TextButton(
                onClick = { onFinish(selectedCurrency, false, "login") },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "تخطي",
                    color = RaqTextSecondary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            when (page) {
                0 -> AppleWelcomeSlide1()
                1 -> AppleGatewaysSlide2(
                    gateways = activeGateways,
                    isLoading = isGatewaysLoading,
                    summary = dynamicSummary
                )
                else -> AppleLaunchSlide3(
                    selectedCurrency = selectedCurrency,
                    onSelectCurrency = { selectedCurrency = it },
                    notificationsGranted = notificationsGranted,
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            notificationsGranted = true
                        }
                    }
                )
            }
        }

        // Minimalist Apple Page Indicator Dots
        Row(
            modifier = Modifier.padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(totalPages) { index ->
                val isSelected = pagerState.currentPage == index
                val dotW by animateDpAsState(
                    targetValue = if (isSelected) 22.dp else 7.dp,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy),
                    label = "onbDotW_$index"
                )
                val dotCol by animateColorAsState(
                    targetValue = if (isSelected) RaqGold else RaqBorderSubtle,
                    animationSpec = tween(220),
                    label = "onbDotC_$index"
                )
                Box(
                    modifier = Modifier
                        .height(7.dp)
                        .width(dotW)
                        .clip(CircleShape)
                        .background(dotCol)
                )
            }
        }

        // Clean Full-Width Apple Pill CTA Area
        if (pagerState.currentPage < totalPages - 1) {
            Button(
                onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = RaqGold,
                    contentColor = Color.White
                )
            ) {
                Text("متابعة", fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onFinish(selectedCurrency, false, "login") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RaqGold,
                        contentColor = Color.White
                    )
                ) {
                    Text("ابدأ التسوق الآن", fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(50))
                        .bounceClick { onGoogleQuickSignIn(selectedCurrency) },
                    shape = RoundedCornerShape(50),
                    color = RaqCardSurface
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.AccountCircle, contentDescription = null, tint = RaqGoldBright, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("المتابعة السريعة عبر Google", color = RaqTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { onFinish(selectedCurrency, true, "login") }) {
                        Text("تسجيل الدخول", color = RaqGoldBright, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, maxLines = 1)
                    }
                    Text("•", color = RaqTextMuted, modifier = Modifier.padding(horizontal = 4.dp))
                    TextButton(onClick = { onFinish(selectedCurrency, true, "register") }) {
                        Text("إنشاء حساب جديد", color = RaqTextSecondary, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun AppleWelcomeSlide1() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .shadow(16.dp, RoundedCornerShape(24.dp), ambientColor = RaqGold.copy(alpha = 0.25f))
                .clip(RoundedCornerShape(24.dp))
                .background(RaqCardSurface)
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.raqamiyat_icon),
                contentDescription = "رقميات",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = "جهازك القادم.. أقرب إليك",
            style = MaterialTheme.typography.headlineLarge,
            color = RaqTextPrimary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "اخترنا لك أحدث الهواتف الذكية واللابتوبات والأجهزة الأصلية بأسعار شفافة وضمان حقيقي يريح بالك.",
            style = MaterialTheme.typography.bodyLarge,
            color = RaqTextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        )

        Spacer(modifier = Modifier.height(28.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            AppleCleanFeatureItem(
                icon = Icons.Filled.Devices,
                tint = RaqGoldBright,
                title = "أجهزة أصلية 100% ومفحوصة بعناية",
                subtitle = "كل هاتف ولابتوب يصلك بضمان رسمي وفاتورة معتمدة."
            )
            AppleCleanFeatureItem(
                icon = Icons.Filled.CurrencyExchange,
                tint = RaqEmerald,
                title = "أسعار واضحة بالدولار والليرة السورية",
                subtitle = "بدّل عملة العرض متى شئت وتابع العروض الحصرية أولاً بأول."
            )
            AppleCleanFeatureItem(
                icon = Icons.Filled.LocalShipping,
                tint = RaqCyan,
                title = "متابعة سلسة ودعم حقيقي يقف بجانبك",
                subtitle = "من لحظة الطلب وحتى الاستلام، نحن معك في كل خطوة."
            )
        }
    }
}

@Composable
private fun AppleCleanFeatureItem(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(23.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(subtitle, color = RaqTextSecondary, fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
}

@Composable
private fun AppleGatewaysSlide2(
    gateways: List<GatewayModel>,
    isLoading: Boolean,
    summary: String
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(74.dp)
                .clip(CircleShape)
                .background(RaqEmerald.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(34.dp))
        }

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            text = "ادفع بالطريقة التي تناسبك",
            style = MaterialTheme.typography.headlineLarge,
            color = RaqTextPrimary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "وسائل الدفع المفعلة حالياً: $summary",
            style = MaterialTheme.typography.bodyMedium,
            color = RaqTextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))

        if (isLoading && gateways.isEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                repeat(4) { ShimmerBox(modifier = Modifier.fillMaxWidth().height(64.dp), cornerRadius = 20.dp) }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                gateways.forEach { gw ->
                    val statusLabel = when {
                        gw.isMaintenanceMode -> "صيانة"
                        gw.isComingSoon -> "قريباً"
                        else -> "متاح الآن"
                    }
                    val statusCol = when {
                        gw.isMaintenanceMode -> RaqCoralRed
                        gw.isComingSoon -> RaqGoldBright
                        else -> RaqEmerald
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = RaqCardSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(Color.White)
                                    .padding(4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (gw.logoUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(gw.logoUrl)
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = gw.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(Icons.Filled.Payment, contentDescription = null, tint = Color.Black, modifier = Modifier.size(20.dp))
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = gw.name,
                                    color = RaqTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val currTxt = buildList {
                                    if (gw.supportsUsd) add("USD")
                                    if (gw.supportsSyp) add("SYP")
                                }.joinToString(" • ")
                                if (currTxt.isNotEmpty()) {
                                    Text(currTxt, color = RaqTextMuted, fontSize = 11.sp)
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(statusCol.copy(alpha = 0.13f))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                PulsingLiveDot(color = statusCol, size = 4.dp)
                                Text(statusLabel, color = statusCol, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppleLaunchSlide3(
    selectedCurrency: String,
    onSelectCurrency: (String) -> Unit,
    notificationsGranted: Boolean,
    onRequestNotifications: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "خصّص تجربتك في ثوانٍ",
            style = MaterialTheme.typography.headlineLarge,
            color = RaqTextPrimary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "اختر عملة العرض التي تفضّلها، وفعّل التنبيهات لتصلك العروض وتحديثات طلباتك أولاً بأول.",
            style = MaterialTheme.typography.bodyLarge,
            color = RaqTextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 6.dp)
        )

        Spacer(modifier = Modifier.height(26.dp))

        // Apple Segmented Currency Pill
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = RaqCardSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val isUsd = selectedCurrency == "USD"
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(15.dp))
                        .bounceClick { onSelectCurrency("USD") },
                    shape = RoundedCornerShape(15.dp),
                    color = if (isUsd) RaqGold else Color.Transparent
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("USD $", color = if (isUsd) Color.White else RaqTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        Text("الدولار الأمريكي", color = if (isUsd) Color.White.copy(alpha = 0.85f) else RaqTextMuted, fontSize = 11.sp)
                    }
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(15.dp))
                        .bounceClick { onSelectCurrency("SYP") },
                    shape = RoundedCornerShape(15.dp),
                    color = if (!isUsd) RaqGold else Color.Transparent
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("ل.س SYP", color = if (!isUsd) Color.White else RaqTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        Text("الليرة السورية", color = if (!isUsd) Color.White.copy(alpha = 0.85f) else RaqTextMuted, fontSize = 11.sp)
                    }
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .bounceClick { onRequestNotifications() },
                shape = RoundedCornerShape(20.dp),
                color = RaqCardSurface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background((if (notificationsGranted) RaqEmerald else RaqGold).copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (notificationsGranted) Icons.Filled.NotificationsActive else Icons.Filled.Notifications,
                            contentDescription = null,
                            tint = if (notificationsGranted) RaqEmerald else RaqGoldBright
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (notificationsGranted) "التنبيهات مفعّلة ✓" else "تفعيل إشعارات العروض والطلبات",
                            color = RaqTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "كن أول من يعرف بالخصومات وتحديثات طلبك",
                            color = RaqTextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    if (!notificationsGranted) {
                        Text("تفعيل", color = RaqGoldBright, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
