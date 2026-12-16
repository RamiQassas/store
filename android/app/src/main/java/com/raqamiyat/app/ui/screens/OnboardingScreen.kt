package com.raqamiyat.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.raqamiyat.app.model.GatewayModel
import com.raqamiyat.app.ui.components.GoldShimmerSweep
import com.raqamiyat.app.ui.components.PulsingLiveDot
import com.raqamiyat.app.ui.components.RaqamiyatBrandLogo
import com.raqamiyat.app.ui.components.ShimmerBox
import com.raqamiyat.app.ui.components.bounceClick
import com.raqamiyat.app.ui.theme.*
import kotlinx.coroutines.launch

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
    val dynamicGatewaysText = remember(activeGateways) {
        val working = activeGateways.filter { !it.isBlocked }
        if (working.isNotEmpty()) {
            working.joinToString(" • ") { it.name }
        } else if (activeGateways.isNotEmpty()) {
            activeGateways.joinToString(" • ") { it.name }
        } else {
            "بوابات الدفع الإلكتروني المباشرة والمحفظة الفورية"
        }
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

    val pulseTransition = rememberInfiniteTransition(label = "onboardPulse")
    val orbScale by pulseTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orbScale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF040914), RaqDeepNavy, RaqObsidian)
                )
            )
            .systemBarsPadding()
    ) {
        // Ambient Cyber-Circuit Glow Orbs
        Box(
            modifier = Modifier
                .size(260.dp)
                .align(Alignment.TopEnd)
                .background(
                    Brush.radialGradient(
                        listOf(RaqCyan.copy(alpha = 0.14f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(240.dp)
                .align(Alignment.BottomStart)
                .background(
                    Brush.radialGradient(
                        listOf(RaqEmerald.copy(alpha = 0.10f), Color.Transparent)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Executive Header: Brand Logo + Step Counter + Skip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                RaqamiyatBrandLogo(compact = true)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = RaqCardSurface.copy(alpha = 0.9f),
                        border = BorderStroke(1.dp, RaqBorderSubtle)
                    ) {
                        Text(
                            text = "${pagerState.currentPage + 1} / $totalPages",
                            color = RaqCyan,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    if (pagerState.currentPage < totalPages - 1) {
                        TextButton(
                            onClick = { onFinish(selectedCurrency, false, "login") },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("تخطي", color = RaqTextSecondary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }

            // Main Interactive Pager
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { page ->
                when (page) {
                    0 -> WelcomeHeroSlide(orbScale = orbScale)
                    1 -> LivePaymentGatewaysSlide(
                        gateways = activeGateways,
                        isLoading = isGatewaysLoading,
                        dynamicSummary = dynamicGatewaysText,
                        orbScale = orbScale
                    )
                    else -> PersonalizeAndLaunchSlide(
                        selectedCurrency = selectedCurrency,
                        onSelectCurrency = { selectedCurrency = it },
                        notificationsGranted = notificationsGranted,
                        onRequestNotifications = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        activeGateways = activeGateways
                    )
                }
            }

            // Bottom Progress Indicator + Navigation / Quick Auth Dock
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(totalPages) { index ->
                        val active = pagerState.currentPage == index
                        val dotWidth by animateDpAsState(
                            targetValue = if (active) 32.dp else 9.dp,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                            label = "onbDotW_$index"
                        )
                        val dotColor by animateColorAsState(
                            targetValue = if (active) RaqGoldBright else RaqBorderSubtle,
                            animationSpec = tween(220),
                            label = "onbDotC_$index"
                        )
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(dotWidth)
                                .clip(RoundedCornerShape(50))
                                .background(dotColor)
                        )
                    }
                }

                if (pagerState.currentPage < totalPages - 1) {
                    Button(
                        onClick = {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RaqGold,
                            contentColor = RaqObsidian
                        )
                    ) {
                        Text(
                            text = if (pagerState.currentPage == 0) "استعراض بوابات الدفع المعتمدة" else "تخصيص العملة والانطلاق",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(Icons.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Button(
                            onClick = { onFinish(selectedCurrency, false, "login") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RaqGold,
                                contentColor = RaqObsidian
                            )
                        ) {
                            Icon(Icons.Filled.Storefront, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("ابدأ التسوق في متجر رقميات", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        }

                        OutlinedButton(
                            onClick = { onGoogleQuickSignIn(selectedCurrency) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, RaqEmerald.copy(alpha = 0.65f))
                        ) {
                            Icon(Icons.Filled.AccountCircle, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("الدخول السريع عبر حساب Google", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onFinish(selectedCurrency, true, "login") },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, RaqGold.copy(alpha = 0.55f))
                            ) {
                                Text("تسجيل الدخول", color = RaqGoldBright, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            OutlinedButton(
                                onClick = { onFinish(selectedCurrency, true, "register") },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, RaqCyan.copy(alpha = 0.55f))
                            ) {
                                Text("إنشاء حساب جديد", color = RaqCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeHeroSlide(orbScale: Float) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(122.dp)
                .scale(orbScale)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            RaqCyan.copy(alpha = 0.28f),
                            RaqCardSurface.copy(alpha = 0.95f)
                        )
                    )
                )
                .border(
                    width = 2.dp,
                    brush = Brush.linearGradient(listOf(RaqGoldBright, RaqEmerald, RaqGoldDeep)),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.AutoAwesome,
                contentDescription = null,
                tint = RaqGoldBright,
                modifier = Modifier.size(54.dp)
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Surface(
            shape = RoundedCornerShape(50),
            color = RaqCyan.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, RaqCyan.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PulsingLiveDot(color = RaqEmerald, size = 6.dp)
                Text(
                    text = "أهلاً بك في عائلة رقميات ✨",
                    color = RaqGoldBright,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "جهازك القادم.. أقرب إليك مما تتخيل",
            style = MaterialTheme.typography.headlineMedium,
            color = RaqTextPrimary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "اخترنا لك بعناية أحدث الهواتف الذكية واللابتوبات والإكسسوارات الأصلية، بأسعار شفافة وضمان حقيقي يريح بالك من اللحظة الأولى.",
            style = MaterialTheme.typography.bodyLarge,
            color = RaqTextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 6.dp)
        )

        Spacer(modifier = Modifier.height(18.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OnboardingFeatureRow(
                icon = Icons.Filled.Devices,
                title = "أجهزة أصلية 100% بضمان حقيقي",
                subtitle = "كل هاتف ولابتوب وإكسسوار يصلك مفحوصاً وبضمان رسمي يريح بالك",
                accent = RaqGoldBright
            )
            OnboardingFeatureRow(
                icon = Icons.Filled.CurrencyExchange,
                title = "أسعار واضحة بالدولار والليرة السورية",
                subtitle = "بدّل عملة العرض متى شئت واستفد من العروض والخصومات الحصرية",
                accent = RaqEmerald
            )
            OnboardingFeatureRow(
                icon = Icons.Filled.Favorite,
                title = "تجربة تسوق مريحة ودعم يقف بجانبك",
                subtitle = "تابع طلبك خطوة بخطوة حتى الاستلام مع فريق خدمة عملاء حاضر دائماً",
                accent = RaqCyan
            )
        }
    }
}

@Composable
private fun LivePaymentGatewaysSlide(
    gateways: List<GatewayModel>,
    isLoading: Boolean,
    dynamicSummary: String,
    orbScale: Float
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .scale(orbScale)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            RaqEmerald.copy(alpha = 0.28f),
                            RaqCardSurface.copy(alpha = 0.95f)
                        )
                    )
                )
                .border(1.8.dp, RaqEmerald.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.AccountBalanceWallet,
                contentDescription = null,
                tint = RaqEmerald,
                modifier = Modifier.size(44.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Surface(
            shape = RoundedCornerShape(50),
            color = RaqEmerald.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, RaqEmerald.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PulsingLiveDot(color = RaqEmerald, size = 6.dp)
                Text(
                    text = "طرق دفع مريحة ومعتمدة ✨",
                    color = RaqEmerald,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "ادفع بالطريقة التي تحبها بكل سهولة",
            style = MaterialTheme.typography.headlineMedium,
            color = RaqTextPrimary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "اشترِ جهازك أو اشحن محفظتك خلال لحظات عبر: $dynamicSummary",
            style = MaterialTheme.typography.bodyMedium,
            color = RaqTextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        )

        Spacer(modifier = Modifier.height(16.dp))

        if (isLoading && gateways.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                repeat(2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ShimmerBox(modifier = Modifier.weight(1f).height(88.dp), cornerRadius = 18.dp)
                        ShimmerBox(modifier = Modifier.weight(1f).height(88.dp), cornerRadius = 18.dp)
                    }
                }
            }
        } else if (gateways.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = RaqCardSurface,
                border = BorderStroke(1.dp, RaqBorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = RaqGoldBright)
                    Column {
                        Text("محفظة رقميات الإلكترونية", color = RaqTextPrimary, fontWeight = FontWeight.Bold)
                        Text("تتم مزامنة بوابات الدفع والشعارات تلقائياً فور الاتصال بالإنترنت.", color = RaqTextSecondary, fontSize = 12.sp)
                    }
                }
            }
        } else {
            val rows = gateways.chunked(2)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rows.forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { gw ->
                            OnboardingGatewayBadgeCard(
                                gateway = gw,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingGatewayBadgeCard(
    gateway: GatewayModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val key = gateway.provider.lowercase()
    val accent = when {
        key.contains("sham") -> RaqEmerald
        key.contains("syriatel") -> RaqCoralRed
        key.contains("mtn") || key.contains("cash") -> Color(0xFFFBBF24)
        key.contains("paymera") -> RaqCyan
        else -> RaqGoldBright
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = RaqCardSurface,
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.45f))
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            GoldShimmerSweep(modifier = Modifier.matchParentSize(), color = accent, alpha = 0.06f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            .padding(4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (gateway.logoUrl.isNotBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(gateway.logoUrl)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = gateway.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.AccountBalanceWallet,
                                contentDescription = gateway.name,
                                tint = RaqObsidian,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    val statusLabel = when {
                        gateway.isMaintenanceMode -> "صيانة"
                        gateway.isComingSoon -> "قريباً"
                        else -> "متاح"
                    }
                    val statusColor = when {
                        gateway.isMaintenanceMode -> RaqCoralRed
                        gateway.isComingSoon -> RaqGold
                        else -> accent
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = statusColor.copy(alpha = 0.14f),
                        border = BorderStroke(0.8.dp, statusColor.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            PulsingLiveDot(color = statusColor, size = 4.5.dp)
                            Text(statusLabel, color = statusColor, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }

                Text(
                    text = gateway.name,
                    color = RaqTextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (gateway.supportsUsd) {
                        Text("USD $", color = RaqGoldBright, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    if (gateway.supportsUsd && gateway.supportsSyp) {
                        Text("•", color = RaqTextMuted, fontSize = 10.sp)
                    }
                    if (gateway.supportsSyp) {
                        Text("SYP ل.س", color = RaqEmerald, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonalizeAndLaunchSlide(
    selectedCurrency: String,
    onSelectCurrency: (String) -> Unit,
    notificationsGranted: Boolean,
    onRequestNotifications: () -> Unit,
    activeGateways: List<GatewayModel>
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = RaqGold.copy(alpha = 0.15f),
            border = BorderStroke(1.dp, RaqGold.copy(alpha = 0.45f))
        ) {
            Text(
                text = "خطوتك الأولى نحو التسوق الذكي ✨",
                color = RaqGoldBright,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "خصّص تجربتك كما تحب",
            style = MaterialTheme.typography.headlineMedium,
            color = RaqTextPrimary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "اختر عملة العرض التي تفضّلها، وتصفّح الأجهزة وأضف ما يعجبك للسلة ثم ادفع بالطريقة التي تناسبك.",
            style = MaterialTheme.typography.bodyMedium,
            color = RaqTextSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(12.dp))

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = RaqCardSurface,
            border = BorderStroke(1.dp, RaqBorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("1. اختر جهازك", color = RaqGoldBright, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                Text("•", color = RaqTextMuted, fontSize = 11.sp)
                Text("2. ادفع بأمان", color = RaqEmerald, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                Text("•", color = RaqTextMuted, fontSize = 11.sp)
                Text("3. استلم بضمان", color = RaqCyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CurrencyOptionCard(
                title = "الدولار الأمريكي",
                symbol = "USD $",
                selected = selectedCurrency == "USD",
                onClick = { onSelectCurrency("USD") },
                modifier = Modifier.weight(1f)
            )
            CurrencyOptionCard(
                title = "الليرة السورية",
                symbol = "SYP ل.س",
                selected = selectedCurrency == "SYP",
                onClick = { onSelectCurrency("SYP") },
                modifier = Modifier.weight(1f)
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onRequestNotifications() },
                shape = RoundedCornerShape(16.dp),
                color = RaqCardSurface,
                border = BorderStroke(
                    1.dp,
                    if (notificationsGranted) RaqEmerald else RaqCyan.copy(alpha = 0.45f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (notificationsGranted) Icons.Filled.NotificationsActive else Icons.Filled.Notifications,
                            contentDescription = null,
                            tint = if (notificationsGranted) RaqEmerald else RaqCyan
                        )
                        Column {
                            Text(
                                text = if (notificationsGranted) "تم تفعيل إشعارات العروض والطلبات ✅" else "فعّل إشعارات العروض وحالة الطلبات",
                                color = RaqTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "كن أول من يعرف بالخصومات وتحديثات تجهيز وتوصيل طلبك",
                                color = RaqTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    if (!notificationsGranted) {
                        Text("تفعيل", color = RaqCyan, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                    }
                }
            }
        }

        if (activeGateways.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = RaqCardSurface.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, RaqBorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "بوابات الدفع المتصلة حالياً (${activeGateways.size}):",
                        color = RaqTextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        activeGateways.take(5).forEach { gw ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = RaqDeepNavy,
                                border = BorderStroke(1.dp, RaqBorderSubtle)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(Color.White)
                                            .padding(2.dp),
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
                                            Icon(
                                                Icons.Filled.Payments,
                                                contentDescription = null,
                                                tint = RaqObsidian,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = gw.name.substringBefore("(").trim(),
                                        color = RaqTextPrimary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingFeatureRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = RaqCardSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(text = subtitle, color = RaqTextSecondary, fontSize = 11.sp, lineHeight = 16.sp)
            }
        }
    }
}

@Composable
private fun CurrencyOptionCard(
    title: String,
    symbol: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .bounceClick(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) RaqGold.copy(alpha = 0.16f) else RaqCardSurface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) RaqGoldBright else RaqBorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (selected) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = RaqGoldBright, modifier = Modifier.size(16.dp))
                }
                Text(
                    text = symbol,
                    color = if (selected) RaqGoldBright else RaqTextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp
                )
            }
            Text(
                text = title,
                color = RaqTextSecondary,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
            )
        }
    }
}
