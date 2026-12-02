package com.raqamiyat.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.raqamiyat.app.ui.components.RaqamiyatBrandLogo
import com.raqamiyat.app.ui.theme.*
import kotlinx.coroutines.launch

private data class OnboardingSlide(
    val badge: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val accentColor: Color,
    val highlights: List<String>
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingScreen(
    initialCurrency: String,
    onFinish: (selectedCurrency: String, openAuth: Boolean, authMode: String) -> Unit
) {
    val slides = remember {
        listOf(
            OnboardingSlide(
                badge = "مرحباً بك في رقميات ✨",
                title = "متجرك التقني الأول للأجهزة والإلكترونيات",
                description = "تسوّق أحدث الأجهزة الإلكترونية، الإكسسوارات الأصلية، والمنتجات والخدمات التقنية بضمان حقيقي وتوصيل سريع مباشرة من هاتفك.",
                icon = Icons.Filled.Devices,
                accentColor = RaqGold,
                highlights = listOf("أجهزة ومنتجات تقنية أصلية 100% بضمان معتمد", "أسعار حية بالدولار الأمريكي والليرة السورية", "تجربة تسوق عربية فائقة السرعة وسهلة الاستخدام")
            ),
            OnboardingSlide(
                badge = "بوابات دفع محلية وعالمية 🌍",
                title = "ادفع واشحن محفظتك بمرونة وأمان عالمي",
                description = "ربط مباشر ومعتمد مع شام كاش، سيرتيل كاش، كاش موبايل MTN، بيميرا، ووسائل الدفع العالمية (Visa · Mastercard · USDT) ومحفظة رقميات.",
                icon = Icons.Filled.AccountBalanceWallet,
                accentColor = RaqCyan,
                highlights = listOf("شام كاش وسيرتيل كاش وكاش موبايل MTN مباشرة", "بيميرا والبطاقات العالمية (Visa · Mastercard · USDT)", "تشفير كامل ومزامنة فورية مع raqamiyatapp.com")
            ),
            OnboardingSlide(
                badge = "تتبع الطلبات والضمان 🛡️",
                title = "جميع طلباتك وفواتيرك في مكان واحد دائماً",
                description = "تابع حالة طلباتك وشحناتك لحظة بلحظة، احتفظ بفواتيرك وضمان مشترياتك، واستفد من العروض وكوبونات الخصم بسهولة.",
                icon = Icons.Filled.VerifiedUser,
                accentColor = RaqEmerald,
                highlights = listOf("تتبع لحظي لحالة التجهيز والشحن والتوصيل", "فواتير واضحة وضمان استبدال واسترجاع عادل", "دعم فني مباشر وإشعارات فورية بالعروض")
            ),
            OnboardingSlide(
                badge = "تخصيص تجربتك الأولى ⚙️",
                title = "اختر عملة العرض المفضلة وابدأ التسوق!",
                description = "يمكنك التبديل بين الدولار الأمريكي والليرة السورية في أي وقت من الشريط العلوي للتطبيق.",
                icon = Icons.Filled.CurrencyExchange,
                accentColor = RaqGoldBright,
                highlights = emptyList()
            )
        )
    }

    val pagerState = rememberPagerState(pageCount = { slides.size })
    val scope = rememberCoroutineScope()
    var selectedCurrency by remember { mutableStateOf(initialCurrency) }
    var notificationsGranted by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = granted
    }

    val pulseTransition = rememberInfiniteTransition(label = "onboardPulse")
    val iconScale by pulseTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "iconScale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(RaqObsidian, RaqDeepNavy, RaqObsidian)
                )
            )
            .systemBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Bar: Logo + Skip button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                RaqamiyatBrandLogo(compact = true)
                if (pagerState.currentPage < slides.lastIndex) {
                    TextButton(
                        onClick = { onFinish(selectedCurrency, false, "login") }
                    ) {
                        Text("تخطي", color = RaqTextSecondary, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Interactive Pager
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { page ->
                val slide = slides[page]
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    // Glowing Emblem
                    Box(
                        modifier = Modifier
                            .size(132.dp)
                            .scale(iconScale)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        slide.accentColor.copy(alpha = 0.28f),
                                        RaqCardSurface.copy(alpha = 0.9f)
                                    )
                                )
                            )
                            .border(2.dp, slide.accentColor.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = slide.icon,
                            contentDescription = null,
                            tint = slide.accentColor,
                            modifier = Modifier.size(62.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = slide.accentColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, slide.accentColor.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = slide.badge,
                            color = slide.accentColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = slide.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = RaqTextPrimary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = slide.description,
                        style = MaterialTheme.typography.bodyLarge,
                        color = RaqTextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    if (page < slides.lastIndex) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            slide.highlights.forEach { item ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = RaqCardSurface,
                                    border = BorderStroke(1.dp, RaqBorderSubtle)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = slide.accentColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = item,
                                            color = RaqTextPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Page 4: Interactive First-Use Setup (Currency + Notification Opt-in)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "عملة عرض الأسعار والرصيد:",
                                color = RaqTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CurrencyOptionCard(
                                    title = "الدولار الأمريكي",
                                    symbol = "USD $",
                                    selected = selectedCurrency == "USD",
                                    onClick = { selectedCurrency = "USD" },
                                    modifier = Modifier.weight(1f)
                                )
                                CurrencyOptionCard(
                                    title = "الليرة السورية",
                                    symbol = "SYP ل.س",
                                    selected = selectedCurrency == "SYP",
                                    onClick = { selectedCurrency = "SYP" },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        },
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
                                            .padding(14.dp),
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
                                                    text = if (notificationsGranted) "تم تفعيل إشعارات الطلبات ✅" else "تفعيل إشعارات الطلبات والعروض",
                                                    color = RaqTextPrimary,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp
                                                )
                                                Text(
                                                    text = "استلم تنبيهاً فور تحديث حالة طلبك أو تأكيد الدفع",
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
                        }
                    }
                }
            }

            // Bottom Pager Dots + Actions
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(slides.size) { index ->
                        val active = pagerState.currentPage == index
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(if (active) 28.dp else 8.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (active) RaqGold else RaqBorderSubtle)
                        )
                    }
                }

                if (pagerState.currentPage < slides.lastIndex) {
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
                        Text("التالي", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(Icons.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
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
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RaqGold,
                                contentColor = RaqObsidian
                            )
                        ) {
                            Icon(Icons.Filled.Storefront, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("ابدأ التسوق في متجر رقميات", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onFinish(selectedCurrency, true, "login") },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, RaqGold.copy(alpha = 0.6f))
                            ) {
                                Text("تسجيل الدخول", color = RaqGoldBright, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { onFinish(selectedCurrency, true, "register") },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, RaqCyan.copy(alpha = 0.6f))
                            ) {
                                Text("إنشاء حساب جديد", color = RaqCyan, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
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
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) Color(0xFF261E0B) else RaqCardSurface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) RaqGold else RaqBorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = symbol,
                color = if (selected) RaqGoldBright else RaqTextPrimary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 17.sp
            )
            Text(
                text = title,
                color = RaqTextSecondary,
                fontSize = 12.sp
            )
        }
    }
}
