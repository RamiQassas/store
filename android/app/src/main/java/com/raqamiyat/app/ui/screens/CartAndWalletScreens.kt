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
                subtitle = "تصفح بطاقات الألعاب والخدمات الرقمية وأضفها للسلة لإتمام شرائك في ثوانٍ.",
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
                        color = if (selectedPayment == "wallet") Color(0xFF261E0B) else RaqCardSurface,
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
                                    if (!gw.isBlocked) selectedPayment = gw.provider
                                    else viewModel.showToast(if (gw.isMaintenanceMode) "البوابة قيد الصيانة حالياً" else "البوابة ستتوفر قريباً")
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

    val quickAmounts = if (depositCurrency == "SYP") {
        listOf("50000", "100000", "250000", "500000")
    } else {
        listOf("5", "10", "25", "50")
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
            // Luxury Dual-Currency Balance Card
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.5.dp, RaqGold.copy(alpha = 0.55f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF2B1D07), Color(0xFF121C33), Color(0xFF091224))
                                )
                            )
                            .padding(20.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    PulsingLiveDot(color = RaqEmerald, size = 7.dp)
                                    Text("رصيد محفظة رقميات المتاح (مباشر)", color = RaqTextSecondary, fontSize = 13.sp)
                                }
                                StatusChipBadge("سعر الصرف: ${uiState.sypRate.toLong()} ل.س/$", RaqCyan)
                            }
                            AnimatedBalanceText(
                                amountUsd = uiState.walletState.balanceUsd,
                                preferredCurrency = uiState.preferredCurrency,
                                sypRate = uiState.sypRate,
                                color = RaqGoldBright,
                                fontSize = 32.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = CurrencyFormatter.formatSecondary(uiState.walletState.balanceUsd, uiState.preferredCurrency, uiState.sypRate),
                                color = RaqTextPrimary.copy(alpha = 0.85f),
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            // Electronic & Manual Gateways Selector
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("اختر بوابة شحن الرصيد المعتمدة:", style = MaterialTheme.typography.titleMedium, color = RaqTextPrimary)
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

            // Deposit Amount & Execution Box
            selectedGateway?.let { gw ->
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = RaqCardSurface,
                        border = BorderStroke(1.dp, RaqBorderSubtle)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("شحن عبر ${gw.name}", style = MaterialTheme.typography.titleMedium, color = RaqGoldBright)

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
                                        label = { Text("USD $") },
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
                                        label = { Text("SYP ل.س") },
                                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = RaqCyan, selectedLabelColor = RaqObsidian)
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = amountInput,
                                onValueChange = { amountInput = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                label = { Text("المبلغ المطلوب شحنه ($depositCurrency)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(quickAmounts) { preset ->
                                    AssistChip(
                                        onClick = { amountInput = preset },
                                        label = {
                                            Text(
                                                if (depositCurrency == "SYP") "$preset ل.س" else "$$preset",
                                                color = RaqGoldBright,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    )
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
                                    val amt = amountInput.toDoubleOrNull() ?: 0.0
                                    viewModel.initiateWalletDeposit(gw, amt, depositCurrency, manualRefInput)
                                },
                                enabled = !uiState.isWalletBusy && !gw.isBlocked,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqObsidian),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                            ) {
                                Icon(Icons.Filled.Bolt, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (uiState.isWalletBusy) "جاري الاتصال بالبوابة..." else "متابعة الشحن عبر ${gw.name}",
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }

            // Raqamiyat Prepaid Recharge Card Box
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

// ═══════════════════════════════════════════════════════════════════════════
// 3. INLINE NATIVE MTN CASH MOBILE SMS OTP SHEET
// ═══════════════════════════════════════════════════════════════════════════
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MtnCashOtpBottomSheet(
    mtnState: PendingMtnPaymentState,
    savedPhones: List<String>,
    viewModel: RaqamiyatViewModel
) {
    var phoneInput by remember(mtnState.invoiceNumber) { mutableStateOf(mtnState.phone) }
    var otpInput by remember(mtnState.invoiceNumber) { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = { viewModel.dismissMtnSheet() },
        containerColor = RaqDeepNavy
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Filled.PhonelinkLock, contentDescription = null, tint = RaqGold, modifier = Modifier.size(28.dp))
                Column {
                    Text("الدفع المباشر عبر كاش موبايل (MTN)", style = MaterialTheme.typography.titleLarge, color = RaqTextPrimary)
                    Text("الفاتورة #${mtnState.invoiceNumber} • المبلغ: ${mtnState.amountDisplay}", color = RaqGoldBright, fontSize = 13.sp)
                }
            }

            if (mtnState.errorMessage.isNotBlank()) {
                Text(mtnState.errorMessage, color = RaqCoralRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }

            if (mtnState.step == 1) {
                Text("أدخل رقم هاتف محفظة كاش موبايل لإرسال رمز التأكيد عبر SMS:", color = RaqTextSecondary, fontSize = 13.sp)
                if (savedPhones.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(savedPhones) { ph ->
                            AssistChip(
                                onClick = { phoneInput = ph },
                                label = { Text(ph, color = RaqCyan) }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { phoneInput = it.filter { c -> c.isDigit() || c == '+' } },
                    label = { Text("رقم هاتف MTN (مثال: 094xxxxxxx)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.submitMtnPhone(phoneInput) },
                    enabled = !mtnState.isBusy,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqObsidian),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Text(if (mtnState.isBusy) "جاري إرسال الرمز..." else "إرسال رمز التحقق SMS", fontWeight = FontWeight.ExtraBold)
                }
            } else {
                Text("أدخل رمز التحقق (OTP) الذي وصلك في رسالة نصية إلى ${mtnState.phone}:", color = RaqTextSecondary, fontSize = 13.sp)
                OutlinedTextField(
                    value = otpInput,
                    onValueChange = { otpInput = it.filter { c -> c.isDigit() } },
                    label = { Text("رمز التحقق SMS OTP") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.confirmMtnOtp(otpInput) },
                    enabled = !mtnState.isBusy,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RaqEmerald, contentColor = RaqObsidian),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Text(if (mtnState.isBusy) "جاري تأكيد الدفع..." else "تأكيد وإتمام الدفع الآن ✅", fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// 4. INLINE NATIVE SYRIATEL CASH SMS OTP SHEET (paymentRequest / paymentConfirmation / resendOTP)
// ═══════════════════════════════════════════════════════════════════════════
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyriatelCashOtpBottomSheet(
    syrState: PendingSyriatelPaymentState,
    savedPhones: List<String>,
    viewModel: RaqamiyatViewModel
) {
    var phoneInput by remember(syrState.transactionId) { mutableStateOf(syrState.phone) }
    var otpInput by remember(syrState.transactionId) { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = { viewModel.dismissSyriatelSheet() },
        containerColor = RaqDeepNavy
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(RaqCoralRed.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.PhonelinkLock, contentDescription = null, tint = RaqCoralRed, modifier = Modifier.size(24.dp))
                }
                Column {
                    Text("الدفع المباشر عبر سيريتل كاش", style = MaterialTheme.typography.titleLarge, color = RaqTextPrimary)
                    Text("العملية #${syrState.transactionId} • المبلغ: ${syrState.amountDisplay}", color = RaqGoldBright, fontSize = 13.sp)
                }
            }

            if (syrState.infoMessage.isNotBlank()) {
                Text(syrState.infoMessage, color = RaqEmerald, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            if (syrState.errorMessage.isNotBlank()) {
                Text(syrState.errorMessage, color = RaqCoralRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }

            if (syrState.step == 1) {
                Text("أدخل رقم سيريتل كاش الخاص بك (093 / 098 / 099) لإرسال رمز التحقق OTP:", color = RaqTextSecondary, fontSize = 13.sp)
                if (savedPhones.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(savedPhones) { ph ->
                            AssistChip(
                                onClick = { phoneInput = ph },
                                label = { Text(ph, color = RaqCyan) }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { phoneInput = it.filter { c -> c.isDigit() || c == '+' } },
                    label = { Text("رقم سيريتل كاش (مثال: 093xxxxxxx)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.submitSyriatelPhone(phoneInput) },
                    enabled = !syrState.isBusy,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RaqCoralRed, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Text(if (syrState.isBusy) "جاري إرسال رمز OTP..." else "إرسال رمز التحقق (OTP)", fontWeight = FontWeight.ExtraBold)
                }
            } else {
                Text("أدخل رمز التحقق (OTP) الذي وصلك من سيريتل إلى ${syrState.phone} (صالح لمدة 10 دقائق):", color = RaqTextSecondary, fontSize = 13.sp)
                OutlinedTextField(
                    value = otpInput,
                    onValueChange = { otpInput = it.filter { c -> c.isDigit() } },
                    label = { Text("رمز التحقق سيريتل (OTP)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.confirmSyriatelOtp(otpInput) },
                    enabled = !syrState.isBusy,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RaqEmerald, contentColor = RaqObsidian),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Text(if (syrState.isBusy) "جاري تأكيد الدفع..." else "تأكيد وإتمام الدفع الآن ✅", fontWeight = FontWeight.ExtraBold)
                }
                OutlinedButton(
                    onClick = { viewModel.resendSyriatelOtp() },
                    enabled = !syrState.isBusy,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, RaqCyan.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth().height(44.dp)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, tint = RaqCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("إعادة إرسال رمز التحقق (Resend OTP)", color = RaqCyan, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
