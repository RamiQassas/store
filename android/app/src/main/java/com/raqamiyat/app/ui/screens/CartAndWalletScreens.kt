package com.raqamiyat.app.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.raqamiyat.app.model.*
import com.raqamiyat.app.ui.components.*
import com.raqamiyat.app.ui.theme.*
import com.raqamiyat.app.viewmodel.RaqamiyatUiState
import com.raqamiyat.app.viewmodel.RaqamiyatViewModel

// ═══════════════════════════════════════════════════════════════════════════
// 1. NATIVE CART & SERVER COUPON CHECKOUT SCREEN (Section 8)
// ═══════════════════════════════════════════════════════════════════════════
@Composable
fun CartScreen(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    var couponInput by remember { mutableStateOf(uiState.couponState.code) }
    var selectedPayment by remember { mutableStateOf("wallet") }
    var gatewayCurrency by remember { mutableStateOf(uiState.preferredCurrency) }

    val apiGateways = remember(uiState.walletState.gateways, uiState.homeFeed?.gateways) {
        val list = uiState.walletState.gateways.ifEmpty { uiState.homeFeed?.gateways.orEmpty() }
        list.filter { it.type == "api_gateway" || it.type == "gateway" }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian)
    ) {
        // Header Bar
        Surface(color = RaqDeepNavy, border = BorderStroke(1.dp, RaqBorderSubtle)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { viewModel.openCartScreen(false) }) {
                        Icon(Icons.Filled.ArrowForward, contentDescription = "رجوع", tint = RaqTextPrimary)
                    }
                    Text("سلة المشتريات (${uiState.totalCartCount})", style = MaterialTheme.typography.titleLarge, color = RaqTextPrimary)
                }
                if (uiState.cartItems.isNotEmpty()) {
                    TextButton(onClick = { viewModel.clearCart() }) {
                        Text("إفراغ السلة", color = RaqCoralRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        if (uiState.cartItems.isEmpty()) {
            EmptyStateBox(
                icon = Icons.Filled.ShoppingCartCheckout,
                title = "سلة المشتريات فارغة",
                subtitle = "تصفح أحدث الهواتف واللابتوبات والأجهزة التقنية وأضفها للسلة لإتمام شرائك بسهولة.",
                actionText = "تصفح المنتجات الآن",
                onAction = { viewModel.openCartScreen(false) }
            )
            return
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(uiState.cartItems, key = { it.lineKey }) { entry ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = RaqCardSurface,
                    border = BorderStroke(1.dp, RaqBorderSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(RaqDeepNavy),
                            contentAlignment = Alignment.Center
                        ) {
                            if (entry.imageUrl.isNotBlank()) {
                                AsyncImage(
                                    model = entry.imageUrl,
                                    contentDescription = entry.productName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(Icons.Filled.Bolt, contentDescription = null, tint = RaqGold)
                            }
                        }

                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(entry.productName, color = RaqTextPrimary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (entry.variantName.isNotBlank()) {
                                Text(entry.variantName, color = RaqCyan, fontSize = 12.sp)
                            }
                            if (entry.customInput.isNotBlank()) {
                                Text(entry.customInput, color = RaqTextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                text = CurrencyFormatter.formatPrimary(entry.lineSubtotalUsd, uiState.preferredCurrency, uiState.sypRate),
                                color = RaqGoldBright,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp
                            )
                        }

                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton(
                                onClick = { viewModel.removeCartItem(entry.lineKey) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "حذف", tint = RaqCoralRed, modifier = Modifier.size(19.dp))
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilledTonalIconButton(
                                    onClick = { viewModel.updateCartItemQuantity(entry.lineKey, -1) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "-", modifier = Modifier.size(15.dp))
                                }
                                Text(entry.quantity.toString(), color = RaqTextPrimary, fontWeight = FontWeight.Bold)
                                FilledTonalIconButton(
                                    onClick = { viewModel.updateCartItemQuantity(entry.lineKey, +1) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "+", modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Server-Validated Coupon Box
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = RaqCardSurface,
                    border = BorderStroke(1.dp, if (uiState.couponState.isValid) RaqEmerald else RaqBorderSubtle)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("كوبون وقسيمة الخصم 🎟️", color = RaqTextPrimary, fontWeight = FontWeight.Bold)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = couponInput,
                                onValueChange = { couponInput = it },
                                placeholder = { Text("أدخل كود الخصم هنا...") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                            if (uiState.couponState.isValid) {
                                OutlinedButton(
                                    onClick = {
                                        couponInput = ""
                                        viewModel.clearCoupon()
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("إلغاء", color = RaqCoralRed)
                                }
                            } else {
                                Button(
                                    onClick = { viewModel.applyCouponCode(couponInput) },
                                    enabled = !uiState.couponState.isChecking,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqObsidian)
                                ) {
                                    Text(if (uiState.couponState.isChecking) "..." else "تطبيق", fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                        if (uiState.couponState.message.isNotBlank()) {
                            Text(
                                text = uiState.couponState.message,
                                color = if (uiState.couponState.isValid) RaqEmerald else RaqCoralRed,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Payment Method Selection
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("اختر طريقة الدفع:", style = MaterialTheme.typography.titleMedium, color = RaqTextPrimary)

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { selectedPayment = "wallet" },
                        shape = RoundedCornerShape(16.dp),
                        color = if (selectedPayment == "wallet") RaqGold.copy(alpha = 0.12f) else RaqCardSurface,
                        border = BorderStroke(if (selectedPayment == "wallet") 2.dp else 1.dp, if (selectedPayment == "wallet") RaqGold else RaqBorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = RaqGold)
                                Column {
                                    Text("محفظة رقميات (تنفيذ فوري)", color = RaqTextPrimary, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "المتاح: ${CurrencyFormatter.formatPrimary(uiState.walletState.balanceUsd, uiState.preferredCurrency, uiState.sypRate)}",
                                        color = RaqEmerald,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            RadioButton(selected = selectedPayment == "wallet", onClick = { selectedPayment = "wallet" })
                        }
                    }

                    if (uiState.cartItems.size == 1) {
                        apiGateways.forEach { gw ->
                            GatewaySelectorCard(
                                gateway = gw,
                                isSelected = selectedPayment == gw.provider,
                                onClick = {
                                    if (!gw.isBlocked) {
                                        selectedPayment = gw.provider
                                        if (!gw.supportsUsd && gw.supportsSyp) gatewayCurrency = "SYP"
                                        else if (gw.supportsUsd && !gw.supportsSyp) gatewayCurrency = "USD"
                                    } else viewModel.showToast(if (gw.isMaintenanceMode) "البوابة قيد الصيانة حالياً" else "البوابة ستتوفر قريباً")
                                }
                            )
                        }
                    } else {
                        Text(
                            text = "💡 للسلة متعددة المنتجات يتم الخصم الفوري الموحد من محفظة رقميات (يمكنك شحن المحفظة بأي بوابة في ثوانٍ).",
                            color = RaqTextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // Order Summary Breakdown
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = RaqCardSurface,
                    border = BorderStroke(1.dp, RaqGold.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SummaryLine(
                            label = "المجموع الفرعي",
                            value = CurrencyFormatter.formatPrimary(uiState.cartSubtotalUsd, uiState.preferredCurrency, uiState.sypRate)
                        )
                        if (uiState.couponState.isValid && uiState.couponState.discountUsd > 0) {
                            SummaryLine(
                                label = "خصم الكوبون (${uiState.couponState.code})",
                                value = "- ${CurrencyFormatter.formatPrimary(uiState.couponState.discountUsd, uiState.preferredCurrency, uiState.sypRate)}",
                                valueColor = RaqEmerald
                            )
                        }
                        HorizontalDivider(color = RaqBorderSubtle)
                        SummaryLine(
                            label = "الإجمالي النهائي المطلوب",
                            value = CurrencyFormatter.formatPrimary(uiState.cartNetTotalUsd, uiState.preferredCurrency, uiState.sypRate),
                            valueColor = RaqGoldBright,
                            bold = true
                        )
                        Text(
                            text = CurrencyFormatter.formatSecondary(uiState.cartNetTotalUsd, uiState.preferredCurrency, uiState.sypRate),
                            color = RaqTextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        // Sticky Checkout CTA
        Surface(color = RaqDeepNavy, border = BorderStroke(1.dp, RaqBorderSubtle)) {
            Button(
                onClick = { viewModel.executeCartCheckout(selectedPayment, gatewayCurrency) },
                enabled = !uiState.isCheckoutBusy,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqObsidian),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .height(54.dp)
            ) {
                Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (uiState.isCheckoutBusy) "جاري تنفيذ الطلب..." else "تأكيد وإتمام الشراء الآن (${CurrencyFormatter.formatPrimary(uiState.cartNetTotalUsd, uiState.preferredCurrency, uiState.sypRate)})",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                )
            }
        }
    }
}

@Composable
private fun SummaryLine(
    label: String,
    value: String,
    valueColor: Color = RaqTextPrimary,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = if (bold) RaqTextPrimary else RaqTextSecondary, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(value, color = valueColor, fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold, fontSize = if (bold) 17.sp else 14.sp)
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// 2. LUXURY FINTECH WALLET & ELECTRONIC GATEWAYS HUB (Section 9)
// ═══════════════════════════════════════════════════════════════════════════
@Composable
fun WalletAndGatewaysScreen(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    val gateways = uiState.walletState.gateways.ifEmpty { uiState.homeFeed?.gateways.orEmpty() }
    var selectedGateway by remember(gateways) {
        mutableStateOf(gateways.firstOrNull { !it.isBlocked } ?: gateways.firstOrNull())
    }
    var depositCurrency by remember { mutableStateOf(uiState.preferredCurrency) }
    var amountInput by remember { mutableStateOf("") }
    var manualRefInput by remember { mutableStateOf("") }
    var rechargeCardPin by remember { mutableStateOf("") }
    var hideBalance by remember { mutableStateOf(false) }

    val quickAmounts = if (depositCurrency == "SYP") {
        uiState.walletState.quickAmountsSyp.ifEmpty { listOf("10000", "25000", "50000", "100000") }
    } else {
        uiState.walletState.quickAmountsUsd.ifEmpty { listOf("5", "10", "25", "50", "100") }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian)
    ) {
        Surface(color = RaqDeepNavy, border = BorderStroke(1.dp, RaqBorderSubtle)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { viewModel.openWalletScreen(false) }) {
                        Icon(Icons.Filled.ArrowForward, contentDescription = "رجوع", tint = RaqTextPrimary)
                    }
                    Text("المحفظة وبوابات الدفع ⚡", style = MaterialTheme.typography.titleLarge, color = RaqTextPrimary)
                }
                IconButton(onClick = { viewModel.refreshWallet() }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "تحديث", tint = RaqGold)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Luxury Virtual Metal Fintech Balance Card with Metallic Sheen
            item {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    border = BorderStroke(
                        width = 1.5.dp,
                        brush = Brush.linearGradient(
                            listOf(RaqGoldBright.copy(alpha = 0.75f), RaqCyan.copy(alpha = 0.4f), RaqGold.copy(alpha = 0.6f))
                        )
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(RaqCardSurface, RaqCardElevated)
                                )
                            )
                    ) {
                        // Ambient radial glow orbs
                        Box(
                            modifier = Modifier
                                .size(180.dp)
                                .align(Alignment.TopEnd)
                                .background(
                                    Brush.radialGradient(
                                        listOf(RaqGold.copy(alpha = 0.22f), Color.Transparent)
                                    )
                                )
                        )
                        Box(
                            modifier = Modifier
                                .size(140.dp)
                                .align(Alignment.BottomStart)
                                .background(
                                    Brush.radialGradient(
                                        listOf(RaqCyan.copy(alpha = 0.14f), Color.Transparent)
                                    )
                                )
                        )
                        // Animated diagonal metallic sheen
                        GoldShimmerSweep(modifier = Modifier.matchParentSize(), alpha = 0.11f)

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    PulsingLiveDot(color = RaqEmerald, size = 6.dp)
                                    Text("محفظة رقميات", color = RaqTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                                StatusChipBadge("1$ = ${uiState.sypRate.toLong()} ل.س", RaqCyan)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("الرصيد المتاح حالياً", color = RaqTextMuted, fontSize = 11.5.sp)
                                        IconButton(
                                            onClick = { hideBalance = !hideBalance },
                                            modifier = Modifier.size(22.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (hideBalance) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                contentDescription = "إخفاء أو إظهار الرصيد",
                                                tint = RaqTextMuted,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    if (hideBalance) {
                                        Text(
                                            text = "••••••",
                                            color = RaqTextPrimary,
                                            fontSize = 32.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    } else {
                                        AnimatedBalanceText(
                                            amountUsd = uiState.walletState.balanceUsd,
                                            preferredCurrency = uiState.preferredCurrency,
                                            sypRate = uiState.sypRate,
                                            color = RaqTextPrimary,
                                            fontSize = 34.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Text(
                                            text = CurrencyFormatter.formatSecondary(uiState.walletState.balanceUsd, uiState.preferredCurrency, uiState.sypRate),
                                            color = RaqTextSecondary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                                // Decorative Metallic EMV Chip
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            Brush.linearGradient(
                                                listOf(RaqGoldBright.copy(alpha = 0.35f), RaqGoldDeep.copy(alpha = 0.2f))
                                            )
                                        )
                                        .border(1.dp, RaqGold.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.Memory, contentDescription = null, tint = RaqGoldBright, modifier = Modifier.size(24.dp))
                                }
                            }

                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatusChipBadge("${gateways.count { !it.isBlocked }} بوابات نشطة", RaqEmerald)
                                    StatusChipBadge("شحن فوري 24/7", RaqGold)
                                }
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .bounceClick { viewModel.toggleCurrency() },
                                    shape = RoundedCornerShape(50),
                                    color = RaqObsidian.copy(alpha = 0.55f),
                                    border = BorderStroke(1.dp, RaqGold.copy(alpha = 0.45f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(Icons.Filled.CurrencyExchange, contentDescription = null, tint = RaqCyan, modifier = Modifier.size(13.dp))
                                        Text(
                                            text = if (uiState.preferredCurrency == "SYP") "ل.س SYP" else "USD $",
                                            color = RaqTextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Electronic & Manual Gateways Selector
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("طرق الشحن المتاحة", style = MaterialTheme.typography.titleMedium, color = RaqTextPrimary)
                        StatusChipBadge("فوري وآمن", RaqEmerald)
                    }
                    if (gateways.isEmpty()) {
                        ShimmerBox(modifier = Modifier.fillMaxWidth().height(90.dp), cornerRadius = 18.dp)
                    } else {
                        gateways.forEach { gw ->
                            GatewaySelectorCard(
                                gateway = gw,
                                isSelected = selectedGateway?.provider == gw.provider,
                                onClick = {
                                    if (!gw.isBlocked) {
                                        selectedGateway = gw
                                        if (!gw.supportsUsd && gw.supportsSyp) depositCurrency = "SYP"
                                        else if (gw.supportsUsd && !gw.supportsSyp) depositCurrency = "USD"
                                    } else {
                                        viewModel.showToast(if (gw.isMaintenanceMode) "هذه البوابة قيد الصيانة حالياً" else "هذه البوابة ستتوفر قريباً")
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Deposit Amount & Real-Time Fee/Summary Execution Box
            selectedGateway?.let { gw ->
                item {
                    val parsedAmt = DigitNormalizer.decimalChars(amountInput).toDoubleOrNull() ?: 0.0
                    val amtInUsd = if (depositCurrency == "SYP" && uiState.sypRate > 0) parsedAmt / uiState.sypRate else parsedAmt
                    val feeUsd = amtInUsd * (gw.depositFeePercent / 100.0)
                    val netUsd = (amtInUsd - feeUsd).coerceAtLeast(0.0)

                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = RaqCardSurface,
                        border = BorderStroke(1.2.dp, RaqGold.copy(alpha = 0.4f))
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(13.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("2. تفاصيل الشحن عبر ${gw.name}", style = MaterialTheme.typography.titleMedium, color = RaqGoldBright)
                                if (gw.depositFeePercent > 0.0) {
                                    StatusChipBadge("عمولة ${gw.depositFeePercent}%", RaqCyan)
                                } else {
                                    StatusChipBadge("بدون عمولة ✨", RaqEmerald)
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("عملة الإيداع:", color = RaqTextSecondary, fontSize = 13.sp)
                                if (gw.supportsUsd) {
                                    FilterChip(
                                        selected = depositCurrency == "USD",
                                        onClick = {
                                            depositCurrency = "USD"
                                            amountInput = ""
                                        },
                                        label = { Text("USD $", fontWeight = FontWeight.Bold) },
                                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = RaqGold, selectedLabelColor = RaqObsidian)
                                    )
                                }
                                if (gw.supportsSyp) {
                                    FilterChip(
                                        selected = depositCurrency == "SYP",
                                        onClick = {
                                            depositCurrency = "SYP"
                                            amountInput = ""
                                        },
                                        label = { Text("SYP ل.س", fontWeight = FontWeight.Bold) },
                                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = RaqCyan, selectedLabelColor = RaqObsidian)
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = amountInput,
                                onValueChange = { amountInput = DigitNormalizer.decimalChars(it) },
                                label = { Text("المبلغ المطلوب شحنه ($depositCurrency)") },
                                leadingIcon = {
                                    Icon(Icons.Filled.Payments, contentDescription = null, tint = RaqGold)
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            // Tactile Bounce Quick-Amount Pills
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(quickAmounts) { preset ->
                                    val isPresetActive = amountInput == preset
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .bounceClick { amountInput = preset },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isPresetActive) RaqGold.copy(alpha = 0.22f) else RaqCardElevated,
                                        border = BorderStroke(
                                            width = if (isPresetActive) 1.5.dp else 1.dp,
                                            color = if (isPresetActive) RaqGoldBright else RaqBorderSubtle
                                        )
                                    ) {
                                        Text(
                                            text = if (depositCurrency == "SYP") "$preset ل.س" else "$$preset",
                                            color = if (isPresetActive) RaqGoldBright else RaqTextPrimary,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }

                            // Live Deposit Summary Preview
                            if (parsedAmt > 0.0) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = RaqObsidian.copy(alpha = 0.72f),
                                    border = BorderStroke(1.dp, RaqEmerald.copy(alpha = 0.35f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        SummaryLine(
                                            label = "المبلغ المطلوب",
                                            value = if (depositCurrency == "SYP") "${parsedAmt.toLong()} ل.س" else CurrencyFormatter.formatUsd(parsedAmt)
                                        )
                                        if (gw.depositFeePercent > 0.0) {
                                            SummaryLine(
                                                label = "رسوم البوابة (${gw.depositFeePercent}%)",
                                                value = "- ${CurrencyFormatter.formatUsd(feeUsd)}",
                                                valueColor = RaqCoralRed
                                            )
                                        }
                                        HorizontalDivider(color = RaqBorderSubtle)
                                        SummaryLine(
                                            label = "صافي الرصيد المضاف لمحفظتك",
                                            value = CurrencyFormatter.formatPrimary(netUsd, uiState.preferredCurrency, uiState.sypRate),
                                            valueColor = RaqEmerald,
                                            bold = true
                                        )
                                    }
                                }
                            }

                            if (gw.type == "manual") {
                                if (gw.manualInstructions.isNotBlank()) {
                                    Text(gw.manualInstructions, color = RaqTextSecondary, fontSize = 12.sp)
                                }
                                if (gw.accountIdentifier.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = { viewModel.copyToClipboard("عنوان / حساب التحويل", gw.accountIdentifier) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("نسخ الحساب: ${gw.accountIdentifier}", color = RaqCyan)
                                    }
                                }
                                OutlinedTextField(
                                    value = manualRefInput,
                                    onValueChange = { manualRefInput = it },
                                    label = { Text("رقم عملية التحويل / الإشعار") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Button(
                                onClick = {
                                    val amt = DigitNormalizer.decimalChars(amountInput).toDoubleOrNull() ?: 0.0
                                    viewModel.initiateWalletDeposit(gw, amt, depositCurrency, manualRefInput)
                                },
                                enabled = !uiState.isWalletBusy && !gw.isBlocked,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqObsidian),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                            ) {
                                Icon(Icons.Filled.Bolt, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (uiState.isWalletBusy) "جاري الاتصال بالبوابة..." else "متابعة الشحن الآمن عبر ${gw.name}",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(13.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "دفع آمن ومضمون بالكامل",
                                    color = RaqTextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }

            // Raqamiyat Prepaid Recharge Card Box (temporarily hidden; set true to restore)
            val showRechargeCardsSection = false
            if (showRechargeCardsSection) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = RaqCardSurface,
                        border = BorderStroke(1.dp, RaqCyan.copy(alpha = 0.4f))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.CardGiftcard, contentDescription = null, tint = RaqCyan)
                                Text("شحن عبر بطاقة رقميات المسبقة الدفع", color = RaqTextPrimary, fontWeight = FontWeight.Bold)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = rechargeCardPin,
                                    onValueChange = { rechargeCardPin = it },
                                    placeholder = { Text("أدخل كود بطاقة الشحن...") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        viewModel.redeemRechargeCard(rechargeCardPin)
                                        rechargeCardPin = ""
                                    },
                                    enabled = !uiState.isWalletBusy,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = RaqCyan, contentColor = RaqObsidian)
                                ) {
                                    Text("تفعيل", fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                }
            }

            // Recent Deposits & Transactions
            if (uiState.walletState.recentTransactions.isNotEmpty()) {
                item {
                    Text("آخر عمليات الإيداع والشحن:", style = MaterialTheme.typography.titleMedium, color = RaqTextPrimary)
                }
                items(uiState.walletState.recentTransactions, key = { it.id }) { tx ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = RaqCardSurface,
                        border = BorderStroke(1.dp, RaqBorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(tx.methodName, color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(tx.createdAt, color = RaqTextMuted, fontSize = 11.sp)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "${tx.amount} ${tx.currency}",
                                    color = RaqGoldBright,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                StatusChipBadge(
                                    text = tx.statusAr,
                                    accent = when (tx.status) {
                                        "approved", "completed" -> RaqEmerald
                                        "rejected", "cancelled" -> RaqCoralRed
                                        else -> RaqGold
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun extractSixDigitOtp(raw: String): String {
    val normalized = buildString {
        raw.forEach { ch ->
            when (ch) {
                in '٠'..'٩' -> append(('0'.code + (ch.code - '٠'.code)).toChar())
                in '۰'..'۹' -> append(('0'.code + (ch.code - '۰'.code)).toChar())
                else -> append(ch)
            }
        }
    }
    Regex("\\b(\\d{6})\\b").find(normalized)?.let { return it.groupValues[1] }
    return normalized.filter { it in '0'..'9' }.take(6)
}

// ═══════════════════════════════════════════════════════════════════════════
// 3. PREMIUM FINTECH MTN CASH MOBILE SHEET (2-Step Progress + 6-Box Code UI)
// ═══════════════════════════════════════════════════════════════════════════
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MtnCashOtpBottomSheet(
    mtnState: PendingMtnPaymentState,
    savedPhones: List<String>,
    viewModel: RaqamiyatViewModel
) {
    val clipboardManager = LocalClipboardManager.current
    var phoneInput by remember(mtnState.invoiceNumber) { mutableStateOf(mtnState.phone) }
    var otpInput by remember(mtnState.invoiceNumber) { mutableStateOf("") }
    val mtnAccent = Color(0xFFF59E0B)

    SmsOtpUserConsentListener(active = mtnState.step == 2) { detected ->
        otpInput = detected
        viewModel.showToast("تم التقاط رمز التأكيد من الرسالة تلقائياً ✓")
    }
    ClipboardResumeOtpDetector(active = mtnState.step == 2, currentCode = otpInput) { detected ->
        otpInput = detected
        viewModel.showToast("تم لصق رمز التأكيد تلقائياً ✓")
    }

    ModalBottomSheet(
        onDismissRequest = { viewModel.dismissMtnSheet() },
        containerColor = RaqDeepNavy,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .padding(bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp)
        ) {
            // Branded Fintech Header Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = RaqCardSurface,
                border = BorderStroke(1.2.dp, mtnAccent.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(mtnAccent.copy(alpha = 0.16f))
                            .border(1.dp, mtnAccent.copy(alpha = 0.5f), RoundedCornerShape(15.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.PhoneAndroid, contentDescription = null, tint = mtnAccent, modifier = Modifier.size(26.dp))
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("كاش موبايل — Cash Mobile", style = MaterialTheme.typography.titleMedium, color = RaqTextPrimary, fontWeight = FontWeight.ExtraBold)
                        Text("فاتورة #${mtnState.invoiceNumber}", color = RaqTextMuted, fontSize = 11.sp)
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = mtnAccent.copy(alpha = 0.15f),
                        border = BorderStroke(1.dp, mtnAccent.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = mtnState.amountDisplay,
                            color = mtnAccent,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Visual 2-Step Progress Indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                    color = mtnAccent.copy(alpha = if (mtnState.step == 1) 0.22f else 0.12f),
                    border = BorderStroke(1.dp, mtnAccent.copy(alpha = if (mtnState.step == 1) 0.7f else 0.35f))
                ) {
                    Text(
                        text = if (mtnState.step > 1) "✓ 1. رقم المحفظة" else "1. رقم المحفظة",
                        color = mtnAccent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                    color = if (mtnState.step == 2) RaqEmerald.copy(alpha = 0.2f) else RaqCardSurface,
                    border = BorderStroke(1.dp, if (mtnState.step == 2) RaqEmerald else RaqBorderSubtle)
                ) {
                    Text(
                        text = "2. تأكيد الدفع",
                        color = if (mtnState.step == 2) RaqEmerald else RaqTextMuted,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            if (mtnState.errorMessage.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = RaqCoralRed.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, RaqCoralRed.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = RaqCoralRed, modifier = Modifier.size(18.dp))
                        Text(mtnState.errorMessage, color = RaqCoralRed, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (mtnState.step == 1) {
                Text(
                    text = "أدخل رقم محفظة كاش موبايل (MTN) الخاصة بك لنرسل لك رسالة التأكيد فوراً:",
                    color = RaqTextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
                if (savedPhones.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(savedPhones) { ph ->
                            val isChosen = phoneInput == ph
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .bounceClick { phoneInput = ph },
                                shape = RoundedCornerShape(50),
                                color = if (isChosen) mtnAccent.copy(alpha = 0.2f) else RaqCardSurface,
                                border = BorderStroke(1.dp, if (isChosen) mtnAccent else RaqBorderSubtle)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (isChosen) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = mtnAccent, modifier = Modifier.size(14.dp))
                                    }
                                    Text(ph, color = if (isChosen) mtnAccent else RaqTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { phoneInput = DigitNormalizer.phoneChars(it) },
                    label = { Text("رقم هاتف كاش موبايل (094 / 095 / 096)") },
                    leadingIcon = { Icon(Icons.Filled.Dialpad, contentDescription = null, tint = mtnAccent) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.submitMtnPhone(phoneInput) },
                    enabled = !mtnState.isBusy,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = mtnAccent, contentColor = Color(0xFF09090B)),
                    modifier = Modifier.fillMaxWidth().height(54.dp)
                ) {
                    Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (mtnState.isBusy) "جاري إرسال رسالة التأكيد..." else "إرسال رمز التأكيد عبر SMS", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
            } else {
                Text(
                    text = "أدخل رمز التأكيد المكون من 6 أرقام الذي وصلك في رسالة نصية إلى ${mtnState.phone}:",
                    color = RaqTextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
                SegmentedOtpBoxes(code = otpInput, length = 6, accent = mtnAccent)
                OutlinedTextField(
                    value = otpInput,
                    onValueChange = { otpInput = extractSixDigitOtp(it) },
                    label = { Text("اكتب أو الصق رمز التأكيد (6 أرقام)") },
                    trailingIcon = {
                        TextButton(onClick = {
                            val pasted = runCatching { clipboardManager.getText()?.text.orEmpty() }.getOrDefault("")
                            val extracted = extractSixDigitOtp(pasted)
                            if (extracted.isNotEmpty()) otpInput = extracted
                        }) {
                            Text("لصق سريع", color = RaqCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.confirmMtnOtp(otpInput) },
                    enabled = !mtnState.isBusy && otpInput.length == 6,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RaqEmerald, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(54.dp)
                ) {
                    Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (mtnState.isBusy) "جاري تأكيد الدفع..." else "تأكيد وإتمام الدفع الآن", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("عملية دفع رسمية وآمنة عبر بوابة Cash Mobile", color = RaqTextMuted, fontSize = 11.sp)
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// 4. PREMIUM FINTECH SYRIATEL CASH SHEET (2-Step Progress + 6-Box Code UI)
// ═══════════════════════════════════════════════════════════════════════════
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyriatelCashOtpBottomSheet(
    syrState: PendingSyriatelPaymentState,
    savedPhones: List<String>,
    viewModel: RaqamiyatViewModel
) {
    val clipboardManager = LocalClipboardManager.current
    var phoneInput by remember(syrState.transactionId) { mutableStateOf(syrState.phone) }
    var otpInput by remember(syrState.transactionId) { mutableStateOf("") }
    val syrAccent = Color(0xFFE11D48)

    SmsOtpUserConsentListener(active = syrState.step == 2) { detected ->
        otpInput = detected
        viewModel.showToast("تم التقاط رمز التأكيد من رسالة سيريتل تلقائياً ✓")
    }
    ClipboardResumeOtpDetector(active = syrState.step == 2, currentCode = otpInput) { detected ->
        otpInput = detected
        viewModel.showToast("تم لصق رمز التأكيد تلقائياً ✓")
    }

    ModalBottomSheet(
        onDismissRequest = { viewModel.dismissSyriatelSheet() },
        containerColor = RaqDeepNavy,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .padding(bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp)
        ) {
            // Branded Fintech Header Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = RaqCardSurface,
                border = BorderStroke(1.2.dp, syrAccent.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(syrAccent.copy(alpha = 0.16f))
                            .border(1.dp, syrAccent.copy(alpha = 0.5f), RoundedCornerShape(15.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = syrAccent, modifier = Modifier.size(26.dp))
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("سيريتل كاش — Syriatel Cash", style = MaterialTheme.typography.titleMedium, color = RaqTextPrimary, fontWeight = FontWeight.ExtraBold)
                        Text("العملية #${syrState.transactionId}", color = RaqTextMuted, fontSize = 11.sp)
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = syrAccent.copy(alpha = 0.15f),
                        border = BorderStroke(1.dp, syrAccent.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = syrState.amountDisplay,
                            color = syrAccent,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Visual 2-Step Progress Indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                    color = syrAccent.copy(alpha = if (syrState.step == 1) 0.22f else 0.12f),
                    border = BorderStroke(1.dp, syrAccent.copy(alpha = if (syrState.step == 1) 0.7f else 0.35f))
                ) {
                    Text(
                        text = if (syrState.step > 1) "✓ 1. رقم سيريتل كاش" else "1. رقم سيريتل كاش",
                        color = syrAccent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                    color = if (syrState.step == 2) RaqEmerald.copy(alpha = 0.2f) else RaqCardSurface,
                    border = BorderStroke(1.dp, if (syrState.step == 2) RaqEmerald else RaqBorderSubtle)
                ) {
                    Text(
                        text = "2. تأكيد الدفع",
                        color = if (syrState.step == 2) RaqEmerald else RaqTextMuted,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            if (syrState.infoMessage.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = RaqEmerald.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, RaqEmerald.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = syrState.infoMessage,
                        color = RaqEmerald,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                    )
                }
            }
            if (syrState.errorMessage.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = RaqCoralRed.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, RaqCoralRed.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = RaqCoralRed, modifier = Modifier.size(18.dp))
                        Text(syrState.errorMessage, color = RaqCoralRed, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (syrState.step == 1) {
                Text(
                    text = "أدخل رقم سيريتل كاش الخاص بك (093 / 098 / 099) لنرسل لك رسالة التأكيد فوراً:",
                    color = RaqTextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
                if (savedPhones.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(savedPhones) { ph ->
                            val isChosen = phoneInput == ph
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .bounceClick { phoneInput = ph },
                                shape = RoundedCornerShape(50),
                                color = if (isChosen) syrAccent.copy(alpha = 0.2f) else RaqCardSurface,
                                border = BorderStroke(1.dp, if (isChosen) syrAccent else RaqBorderSubtle)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (isChosen) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = syrAccent, modifier = Modifier.size(14.dp))
                                    }
                                    Text(ph, color = if (isChosen) syrAccent else RaqTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { phoneInput = DigitNormalizer.phoneChars(it) },
                    label = { Text("رقم سيريتل كاش (093 / 098 / 099)") },
                    leadingIcon = { Icon(Icons.Filled.Dialpad, contentDescription = null, tint = syrAccent) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.submitSyriatelPhone(phoneInput) },
                    enabled = !syrState.isBusy,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = syrAccent, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(54.dp)
                ) {
                    Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (syrState.isBusy) "جاري إرسال رمز التأكيد..." else "إرسال رمز التأكيد عبر SMS", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
            } else {
                Text(
                    text = "أدخل رمز التأكيد (6 أرقام) الذي وصلك من سيريتل إلى ${syrState.phone}:",
                    color = RaqTextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
                SegmentedOtpBoxes(code = otpInput, length = 6, accent = syrAccent)
                OutlinedTextField(
                    value = otpInput,
                    onValueChange = { otpInput = extractSixDigitOtp(it) },
                    label = { Text("اكتب أو الصق رمز التأكيد (6 أرقام)") },
                    trailingIcon = {
                        TextButton(onClick = {
                            val pasted = runCatching { clipboardManager.getText()?.text.orEmpty() }.getOrDefault("")
                            val extracted = extractSixDigitOtp(pasted)
                            if (extracted.isNotEmpty()) otpInput = extracted
                        }) {
                            Text("لصق سريع", color = RaqCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.confirmSyriatelOtp(otpInput) },
                    enabled = !syrState.isBusy && otpInput.length == 6,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RaqEmerald, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(54.dp)
                ) {
                    Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (syrState.isBusy) "جاري تأكيد الدفع..." else "تأكيد وإتمام الدفع الآن", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
                OutlinedButton(
                    onClick = { viewModel.resendSyriatelOtp() },
                    enabled = !syrState.isBusy,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, RaqCyan.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, tint = RaqCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("إعادة إرسال رمز التأكيد", color = RaqCyan, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("عملية دفع رسمية وآمنة عبر بوابة سيريتل كاش", color = RaqTextMuted, fontSize = 11.sp)
            }
        }
    }
}
