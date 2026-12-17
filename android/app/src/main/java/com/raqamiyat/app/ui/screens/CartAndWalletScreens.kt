package com.raqamiyat.app.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import coil.compose.AsyncImage
import com.raqamiyat.app.model.*
import com.raqamiyat.app.ui.components.*
import com.raqamiyat.app.ui.theme.*
import com.raqamiyat.app.viewmodel.RaqamiyatUiState
import com.raqamiyat.app.viewmodel.RaqamiyatViewModel

// ═══════════════════════════════════════════════════════════════════════════
// 1. CART & CHECKOUT SCREEN — Apple Store Bag Experience
// ═══════════════════════════════════════════════════════════════════════════
@Composable
fun CartScreen(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    var couponInput by remember { mutableStateOf(uiState.couponState.code) }
    var selectedPayment by remember { mutableStateOf("wallet") }
    val gatewayCurrency = "SYP"
    var deliveryInput by remember(uiState.userProfile.fullName, uiState.userProfile.phone) {
        mutableStateOf(
            DeliveryAddressInput(
                governorateCode = "aleppo",
                governorateName = "حلب",
                area = "الفرقان",
                recipientName = uiState.userProfile.fullName,
                recipientPhone = uiState.userProfile.phone
            )
        )
    }
    var highlightMissingGps by remember { mutableStateOf(false) }
    val govList = remember(uiState.shippingGovernorates, uiState.sypRate) {
        uiState.shippingGovernorates.filter { it.enabled }.ifEmpty { builtinSyrianGovernorates(uiState.sypRate) }
    }
    val selectedGovObj = remember(govList, deliveryInput.governorateCode) {
        govList.firstOrNull { it.code.equals(deliveryInput.governorateCode, ignoreCase = true) } ?: govList.firstOrNull()
    }
    val shippingFeeUsd = remember(selectedGovObj, deliveryInput.area) {
        selectedGovObj?.resolveShippingForArea(deliveryInput.area)?.first ?: 0.0
    }
    val finalCartTotalUsd = uiState.cartNetTotalUsd + shippingFeeUsd

    val apiGateways = remember(uiState.walletState.gateways, uiState.homeFeed?.gateways) {
        val list = uiState.walletState.gateways.ifEmpty { uiState.homeFeed?.gateways.orEmpty() }
        list.filter { it.type == "api_gateway" || it.type == "gateway" }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian)
    ) {
        // Minimal Seamless Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(RaqObsidian)
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .bounceClick { viewModel.openCartScreen(false) },
                        shape = CircleShape,
                        color = RaqCardSurface
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.ArrowForward, contentDescription = "رجوع", tint = RaqTextPrimary, modifier = Modifier.size(19.dp))
                        }
                    }
                    Column {
                        Text("سلة التسوق", color = RaqTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                        if (uiState.totalCartCount > 0) {
                            Text("${uiState.totalCartCount} منتجات", color = RaqTextMuted, fontSize = 11.5.sp)
                        }
                    }
                }
                if (uiState.cartItems.isNotEmpty()) {
                    TextButton(onClick = { viewModel.clearCart() }) {
                        Text("إفراغ", color = RaqCoralRed, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }
            HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.5f), thickness = 0.5.dp)
        }

        if (uiState.cartItems.isEmpty()) {
            EmptyStateBox(
                icon = Icons.Filled.ShoppingBag,
                title = "سلة التسوق فارغة",
                subtitle = "تصفح أحدث الهواتف واللابتوبات والأجهزة التقنية وأضفها للسلة لإتمام شرائك بسهولة.",
                actionText = "تصفح المنتجات",
                onAction = { viewModel.openCartScreen(false) }
            )
            return
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Cart Items List
            items(uiState.cartItems, key = { it.lineKey }) { entry ->
                Surface(
                    shape = RoundedCornerShape(RaqRadius.lg),
                    color = RaqCardSurface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(74.dp)
                                .clip(RoundedCornerShape(RaqRadius.md))
                                .background(RaqStudioImageBg)
                                .padding(6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (entry.imageUrl.isNotBlank()) {
                                AsyncImage(
                                    model = entry.imageUrl,
                                    contentDescription = entry.productName,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(Icons.Filled.Devices, contentDescription = null, tint = RaqTextMuted, modifier = Modifier.size(28.dp))
                            }
                        }

                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = entry.productName,
                                    color = RaqTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { viewModel.removeCartItem(entry.lineKey) },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = "حذف", tint = RaqTextMuted, modifier = Modifier.size(16.dp))
                                }
                            }
                            if (entry.variantName.isNotBlank()) {
                                Text(entry.variantName, color = RaqTextSecondary, fontSize = 12.sp, maxLines = 1)
                            }
                            if (entry.customInput.isNotBlank()) {
                                Text(entry.customInput, color = RaqTextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = CurrencyFormatter.formatPrimary(entry.lineSubtotalUsd, uiState.preferredCurrency, uiState.sypRate),
                                    color = RaqTextPrimary,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 16.sp
                                )

                                // Sleek Capsule Quantity Stepper
                                Surface(
                                    shape = RoundedCornerShape(RaqRadius.pill),
                                    color = RaqCardElevated
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        IconButton(
                                            onClick = { viewModel.updateCartItemQuantity(entry.lineKey, -1) },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(Icons.Filled.Remove, contentDescription = "-", tint = RaqTextPrimary, modifier = Modifier.size(14.dp))
                                        }
                                        Text(entry.quantity.toString(), color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        IconButton(
                                            onClick = { viewModel.updateCartItemQuantity(entry.lineKey, +1) },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(Icons.Filled.Add, contentDescription = "+", tint = RaqGold, modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Sleek Coupon Section
            item {
                Surface(
                    shape = RoundedCornerShape(RaqRadius.lg),
                    color = RaqCardSurface
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("كود الخصم", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextField(
                                value = couponInput,
                                onValueChange = { couponInput = it },
                                placeholder = { Text("أدخل رمز القسيمة...", color = RaqTextMuted, fontSize = 13.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(RaqRadius.md),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = RaqCardElevated,
                                    unfocusedContainerColor = RaqCardElevated,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                    focusedTextColor = RaqTextPrimary,
                                    unfocusedTextColor = RaqTextPrimary,
                                    cursorColor = RaqGold
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            if (uiState.couponState.isValid) {
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(RaqRadius.md))
                                        .bounceClick {
                                            couponInput = ""
                                            viewModel.clearCoupon()
                                        },
                                    shape = RoundedCornerShape(RaqRadius.md),
                                    color = RaqCoralRed.copy(alpha = 0.12f)
                                ) {
                                    Text("إلغاء", color = RaqCoralRed, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp))
                                }
                            } else {
                                Button(
                                    onClick = { viewModel.applyCouponCode(couponInput) },
                                    enabled = !uiState.couponState.isChecking,
                                    shape = RoundedCornerShape(RaqRadius.md),
                                    colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 15.dp)
                                ) {
                                    Text(if (uiState.couponState.isChecking) "..." else "تطبيق", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                        }
                        if (uiState.couponState.message.isNotBlank()) {
                            Text(
                                text = uiState.couponState.message,
                                color = if (uiState.couponState.isValid) RaqEmerald else RaqCoralRed,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Payment Method Selection
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("طريقة الدفع", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(RaqRadius.lg))
                            .bounceClick { selectedPayment = "wallet" },
                        shape = RoundedCornerShape(RaqRadius.lg),
                        color = if (selectedPayment == "wallet") RaqGold.copy(alpha = 0.10f) else RaqCardSurface,
                        border = BorderStroke(
                            width = if (selectedPayment == "wallet") 1.8.dp else 1.dp,
                            color = if (selectedPayment == "wallet") RaqGold else RaqBorderSubtle
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(RaqRadius.sm))
                                        .background(RaqGold.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = RaqGold, modifier = Modifier.size(21.dp))
                                }
                                Column {
                                    Text("محفظة رقميات", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                    Text(
                                        text = "الرصيد المتاح: ${CurrencyFormatter.formatPrimary(uiState.walletState.balanceUsd, uiState.preferredCurrency, uiState.sypRate)}",
                                        color = RaqEmerald,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (selectedPayment == "wallet") Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (selectedPayment == "wallet") RaqGold else RaqTextMuted,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    apiGateways.forEach { gw ->
                        GatewaySelectorCard(
                            gateway = gw,
                            isSelected = selectedPayment == gw.provider,
                            onClick = {
                                if (!gw.isBlocked) {
                                    selectedPayment = gw.provider
                                } else viewModel.showToast(if (gw.isMaintenanceMode) "البوابة قيد الصيانة حالياً" else "البوابة ستتوفر قريباً")
                            }
                        )
                    }
                }
            }

            // Syrian Delivery Location + Mandatory Google Maps GPS Picker
            item {
                SyrianDeliveryLocationCard(
                    governorates = uiState.shippingGovernorates,
                    value = deliveryInput,
                    onChange = {
                        deliveryInput = it
                        if (it.googleMapsUrl.isNotBlank()) highlightMissingGps = false
                    },
                    preferredCurrency = uiState.preferredCurrency,
                    sypRate = uiState.sypRate,
                    onNotify = { viewModel.showToast(it) },
                    highlightLocationRequired = highlightMissingGps
                )
            }

            // Clean Order Summary
            item {
                Surface(
                    shape = RoundedCornerShape(RaqRadius.lg),
                    color = RaqCardSurface
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("ملخص الطلب", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        SummaryLine(
                            label = "المجموع الفرعي",
                            value = CurrencyFormatter.formatPrimary(uiState.cartSubtotalUsd, uiState.preferredCurrency, uiState.sypRate)
                        )
                        SummaryLine(
                            label = "التوصيل (${deliveryInput.governorateName})",
                            value = if (shippingFeeUsd <= 0.0) "مجاني ⚡" else CurrencyFormatter.formatPrimary(shippingFeeUsd, uiState.preferredCurrency, uiState.sypRate),
                            valueColor = if (shippingFeeUsd <= 0.0) RaqEmerald else RaqTextPrimary
                        )
                        if (uiState.couponState.isValid && uiState.couponState.discountUsd > 0) {
                            SummaryLine(
                                label = "الخصم (${uiState.couponState.code})",
                                value = "- ${CurrencyFormatter.formatPrimary(uiState.couponState.discountUsd, uiState.preferredCurrency, uiState.sypRate)}",
                                valueColor = RaqEmerald
                            )
                        }
                        HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.6f))
                        SummaryLine(
                            label = "الإجمالي النهائي",
                            value = CurrencyFormatter.formatPrimary(finalCartTotalUsd, uiState.preferredCurrency, uiState.sypRate),
                            valueColor = RaqTextPrimary,
                            bold = true
                        )
                    }
                }
            }
        }

        // Sleek Bottom Sticky Checkout Dock
        Surface(color = RaqDeepNavy) {
            Column {
                HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.55f), thickness = 0.6.dp)
                Button(
                    onClick = {
                        if (deliveryInput.area.isBlank()) {
                            viewModel.showToast("يرجى اختيار أو كتابة المنطقة السكنية أولاً 📍")
                            return@Button
                        }
                        if (deliveryInput.googleMapsUrl.isBlank()) {
                            highlightMissingGps = true
                            viewModel.showToast("مشاركة موقعك عبر خرائط Google إجبارية لتأكيد طلب السلة 📍")
                            return@Button
                        }
                        viewModel.executeCartCheckout(selectedPayment, gatewayCurrency, delivery = deliveryInput)
                    },
                    enabled = !uiState.isCheckoutBusy,
                    shape = RoundedCornerShape(RaqRadius.pill),
                    colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                        .defaultMinSize(minHeight = 54.dp)
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (uiState.isCheckoutBusy) "جاري تأكيد الطلب..." else "إتمام الشراء • ${CurrencyFormatter.formatPrimary(finalCartTotalUsd, uiState.preferredCurrency, uiState.sypRate)}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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
        Text(label, color = if (bold) RaqTextPrimary else RaqTextSecondary, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, fontSize = if (bold) 15.sp else 13.5.sp)
        Text(value, color = valueColor, fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold, fontSize = if (bold) 18.sp else 14.sp)
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// 2. PREMIUM WALLET & PAYMENT GATEWAYS HUB — Obsidian Card Experience
// ═══════════════════════════════════════════════════════════════════════════
@Composable
fun WalletAndGatewaysScreen(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel,
    isBottomTab: Boolean = false
) {
    val gateways = uiState.walletState.gateways.ifEmpty { uiState.homeFeed?.gateways.orEmpty() }
    var selectedGateway by remember(gateways) {
        mutableStateOf(gateways.firstOrNull { !it.isBlocked } ?: gateways.firstOrNull())
    }
    val depositCurrency = "SYP"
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
        if (!isBottomTab) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(RaqObsidian)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .bounceClick { viewModel.openWalletScreen(false) },
                            shape = CircleShape,
                            color = RaqCardSurface,
                            border = BorderStroke(0.8.dp, RaqCardStroke)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.ArrowForward, contentDescription = "رجوع", tint = RaqTextPrimary, modifier = Modifier.size(19.dp))
                            }
                        }
                        Text("المحفظة", color = RaqTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, maxLines = 1, softWrap = false)
                    }
                    Surface(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .bounceClick { viewModel.refreshWallet() },
                        shape = CircleShape,
                        color = RaqCardSurface,
                        border = BorderStroke(0.8.dp, RaqCardStroke)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Refresh, contentDescription = "تحديث", tint = RaqGold, modifier = Modifier.size(19.dp))
                        }
                    }
                }
                HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.5f), thickness = 0.5.dp)
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("المحفظة", color = RaqTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 27.sp, maxLines = 1, softWrap = false)
                    Text("شحن فوري وإدارة كاملة لرصيدك", color = RaqTextSecondary, fontSize = 13.sp)
                }
                Surface(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .bounceClick { viewModel.refreshWallet() },
                    shape = CircleShape,
                    color = RaqCardSurface,
                    border = BorderStroke(0.8.dp, RaqCardStroke)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Refresh, contentDescription = "تحديث", tint = RaqGold, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }

        if (!uiState.isAuthenticated) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 18.dp,
                    bottom = if (isBottomTab) 108.dp else 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(RaqRadius.xl),
                        color = RaqShowcaseSurface,
                        border = BorderStroke(1.dp, RaqShowcaseBorder.copy(alpha = 0.85f)),
                        shadowElevation = 6.dp
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(RaqShowcaseBrush)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(190.dp)
                                    .align(Alignment.TopEnd)
                                    .background(
                                        Brush.radialGradient(
                                            listOf(RaqShowcaseGlowColor.copy(alpha = 0.22f), Color.Transparent)
                                        )
                                    )
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(RaqShowcasePillBg)
                                        .border(1.dp, RaqShowcasePillBorder, RoundedCornerShape(20.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AccountBalanceWallet,
                                        contentDescription = null,
                                        tint = RaqGold,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                                Text(
                                    text = "محفظتك الخاصة محمية",
                                    color = RaqShowcaseTextPrimary,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 20.sp,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "للاطلاع على رصيدك، شحن محفظتك عبر البوابات المعتمدة، ومتابعة حركاتك المالية بأمان، يرجى تسجيل الدخول أو إنشاء حساب جديد أولاً.",
                                    color = RaqShowcaseTextSecondary,
                                    fontSize = 13.5.sp,
                                    lineHeight = 21.sp,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = { viewModel.openAuthScreen("login") },
                                    shape = RoundedCornerShape(RaqRadius.pill),
                                    colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = Color.White),
                                    modifier = Modifier.fillMaxWidth().height(50.dp)
                                ) {
                                    Text("تسجيل الدخول", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                }
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(RaqRadius.pill))
                                        .bounceClick { viewModel.openAuthScreen("register") },
                                    shape = RoundedCornerShape(RaqRadius.pill),
                                    color = RaqShowcasePillBg,
                                    border = BorderStroke(1.dp, RaqShowcasePillBorder)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "إنشاء حساب جديد",
                                            color = RaqShowcasePillText,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.5.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 14.dp,
                bottom = if (isBottomTab) 108.dp else 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Theme-Aware Luminous Balance Card
            item {
                Surface(
                    shape = RoundedCornerShape(RaqRadius.xl),
                    color = RaqShowcaseSurface,
                    border = BorderStroke(1.dp, RaqShowcaseBorder.copy(alpha = 0.85f)),
                    shadowElevation = 6.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(RaqShowcaseBrush)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(200.dp)
                                .align(Alignment.TopEnd)
                                .background(
                                    Brush.radialGradient(
                                        listOf(RaqShowcaseGlowColor.copy(alpha = 0.24f), Color.Transparent)
                                    )
                                )
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(22.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    PulsingLiveDot(color = RaqEmerald, size = 6.dp)
                                    Text("محفظة رقميات", color = RaqShowcaseTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Surface(
                                    shape = RoundedCornerShape(RaqRadius.pill),
                                    color = RaqShowcasePillBg,
                                    border = BorderStroke(0.7.dp, RaqShowcasePillBorder)
                                ) {
                                    Text(
                                        text = "شحن آمن وفوري",
                                        color = RaqShowcasePillText,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("الرصيد المتاح", color = RaqShowcaseTextSecondary, fontSize = 12.sp)
                                    IconButton(
                                        onClick = { hideBalance = !hideBalance },
                                        modifier = Modifier.size(22.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (hideBalance) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                            contentDescription = "إخفاء أو إظهار الرصيد",
                                            tint = RaqShowcaseTextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                if (hideBalance) {
                                    Text("••••••", color = RaqShowcaseTextPrimary, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                                } else {
                                    AnimatedBalanceText(
                                        amountUsd = uiState.walletState.balanceUsd,
                                        preferredCurrency = uiState.preferredCurrency,
                                        sypRate = uiState.sypRate,
                                        color = RaqShowcaseTextPrimary,
                                        fontSize = 36.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${gateways.count { !it.isBlocked }} بوابات شحن فعالة بالليرة السورية",
                                    color = RaqEmerald,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            // Electronic & Manual Gateways Selector
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("اختر بوابة الشحن", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    if (gateways.isEmpty()) {
                        ShimmerBox(modifier = Modifier.fillMaxWidth().height(90.dp), cornerRadius = RaqRadius.lg)
                    } else {
                        gateways.forEach { gw ->
                            GatewaySelectorCard(
                                gateway = gw,
                                isSelected = selectedGateway?.provider == gw.provider,
                                onClick = {
                                    if (!gw.isBlocked) {
                                        selectedGateway = gw
                                    } else {
                                        viewModel.showToast(if (gw.isMaintenanceMode) "هذه البوابة قيد الصيانة حالياً" else "هذه البوابة ستتوفر قريباً")
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Deposit Amount & Execution Section
            selectedGateway?.let { gw ->
                item {
                    val parsedAmt = DigitNormalizer.decimalChars(amountInput).toDoubleOrNull() ?: 0.0
                    val amtInUsd = if (depositCurrency == "SYP" && uiState.sypRate > 0) parsedAmt / uiState.sypRate else parsedAmt
                    val feeUsd = amtInUsd * (gw.depositFeePercent / 100.0)
                    val netUsd = (amtInUsd - feeUsd).coerceAtLeast(0.0)

                    Surface(
                        shape = RoundedCornerShape(RaqRadius.xl),
                        color = RaqCardSurface
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "الشحن عبر ${gw.name}",
                                    color = RaqTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusChipBadge(
                                    text = if (gw.depositFeePercent > 0.0) "عمولة ${gw.depositFeePercent}%" else "بدون عمولة",
                                    accent = if (gw.depositFeePercent > 0.0) RaqCyan else RaqEmerald
                                )
                            }

                            TextField(
                                value = amountInput,
                                onValueChange = { amountInput = DigitNormalizer.decimalChars(it) },
                                placeholder = { Text("أدخل المبلغ بالليرة السورية (ل.س)", color = RaqTextMuted) },
                                leadingIcon = { Icon(Icons.Filled.Payments, contentDescription = null, tint = RaqGold) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(RaqRadius.md),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = RaqCardElevated,
                                    unfocusedContainerColor = RaqCardElevated,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                    focusedTextColor = RaqTextPrimary,
                                    unfocusedTextColor = RaqTextPrimary,
                                    cursorColor = RaqGold
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )

                            // Synced Quick-Amount Pills
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(quickAmounts) { preset ->
                                    val isPresetActive = amountInput == preset
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(RaqRadius.pill))
                                            .bounceClick { amountInput = preset },
                                        shape = RoundedCornerShape(RaqRadius.pill),
                                        color = if (isPresetActive) RaqGold else RaqCardElevated
                                    ) {
                                        Text(
                                            text = if (depositCurrency == "SYP") "$preset ل.س" else "$$preset",
                                            color = if (isPresetActive) RaqOnPrimary else RaqTextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }

                            if (parsedAmt > 0.0) {
                                Surface(
                                    shape = RoundedCornerShape(RaqRadius.md),
                                    color = RaqCardElevated
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        SummaryLine(
                                            label = "المبلغ المطلوب",
                                            value = CurrencyFormatter.formatSypDirect(parsedAmt)
                                        )
                                        if (gw.depositFeePercent > 0.0) {
                                            SummaryLine(
                                                label = "رسوم البوابة (${gw.depositFeePercent}%)",
                                                value = "- ${CurrencyFormatter.formatPrimary(feeUsd, "SYP", uiState.sypRate)}",
                                                valueColor = RaqCoralRed
                                            )
                                        }
                                        HorizontalDivider(color = RaqBorderSubtle)
                                        SummaryLine(
                                            label = "صافي الرصيد المضاف",
                                            value = CurrencyFormatter.formatPrimary(netUsd, "SYP", uiState.sypRate),
                                            valueColor = RaqEmerald,
                                            bold = true
                                        )
                                    }
                                }
                            }

                            if (gw.type == "manual") {
                                if (gw.manualInstructions.isNotBlank()) {
                                    Text(gw.manualInstructions, color = RaqTextSecondary, fontSize = 12.5.sp, lineHeight = 18.sp)
                                }
                                if (gw.accountIdentifier.isNotBlank()) {
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(RaqRadius.md))
                                            .bounceClick { viewModel.copyToClipboard("عنوان التحويل", gw.accountIdentifier) },
                                        shape = RoundedCornerShape(RaqRadius.md),
                                        color = RaqCardElevated
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = RaqGold, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("نسخ الحساب: ${gw.accountIdentifier}", color = RaqGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        }
                                    }
                                }
                                TextField(
                                    value = manualRefInput,
                                    onValueChange = { manualRefInput = it },
                                    placeholder = { Text("رقم عملية التحويل / الإشعار", color = RaqTextMuted) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(RaqRadius.md),
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = RaqCardElevated,
                                        unfocusedContainerColor = RaqCardElevated,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent,
                                        focusedTextColor = RaqTextPrimary,
                                        unfocusedTextColor = RaqTextPrimary,
                                        cursorColor = RaqGold
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Button(
                                onClick = {
                                    val amt = DigitNormalizer.decimalChars(amountInput).toDoubleOrNull() ?: 0.0
                                    viewModel.initiateWalletDeposit(gw, amt, depositCurrency, manualRefInput)
                                },
                                enabled = !uiState.isWalletBusy && !gw.isBlocked,
                                shape = RoundedCornerShape(RaqRadius.pill),
                                colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 54.dp)
                            ) {
                                Text(
                                    text = if (uiState.isWalletBusy) "جاري الاتصال بالبوابة..." else "متابعة الشحن عبر ${gw.name}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Recent Transactions History
            item {
                Text("سجل المعاملات", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            if (uiState.walletState.recentTransactions.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(RaqRadius.lg),
                        color = RaqCardSurface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.ReceiptLong, contentDescription = null, tint = RaqTextMuted, modifier = Modifier.size(30.dp))
                            Text("لا توجد معاملات بعد", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("ستظهر هنا جميع عمليات الشحن والإيداع فور تنفيذها.", color = RaqTextMuted, fontSize = 12.sp)
                        }
                    }
                }
            } else {
                items(uiState.walletState.recentTransactions, key = { it.id }) { tx ->
                    Surface(
                        shape = RoundedCornerShape(RaqRadius.lg),
                        color = RaqCardSurface
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(tx.methodName, color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(tx.createdAt, color = RaqTextMuted, fontSize = 11.5.sp)
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = CurrencyFormatter.formatSypDirect(tx.amountSyp),
                                    color = RaqTextPrimary,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp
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
            item { Spacer(modifier = Modifier.height(24.dp)) }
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
// 3. SHARED LUXURY FINTECH CARRIER PAYMENT COMPONENTS + CASH MOBILE / SYRIATEL
// ═══════════════════════════════════════════════════════════════════════════
private fun formatCountdownMmSs(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return "%02d:%02d".format(mins, secs)
}

@Composable
private fun CarrierFintechHeader(
    titleAr: String,
    subtitleEn: String,
    referenceLabel: String,
    amountDisplay: String,
    logoUrl: String,
    fallbackIcon: ImageVector,
    accent: Color,
    remainingSec: Int
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = RaqCardSurface,
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.48f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            accent.copy(alpha = 0.16f),
                            RaqCardSurface,
                            accent.copy(alpha = 0.06f)
                        )
                    )
                )
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .border(1.5.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                            .padding(6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (logoUrl.isNotBlank()) {
                            AsyncImage(
                                model = logoUrl,
                                contentDescription = titleAr,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(fallbackIcon, contentDescription = null, tint = accent, modifier = Modifier.size(28.dp))
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PulsingLiveDot(color = accent, size = 6.dp)
                            Text(
                                text = titleAr,
                                color = RaqTextPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "$subtitleEn • $referenceLabel",
                            color = RaqTextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Amount + Live 10-min Countdown Strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = accent.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.Payments, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                            Text(
                                text = amountDisplay,
                                color = accent,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.5.sp
                            )
                        }
                    }

                    val timerColor = if (remainingSec <= 60) RaqCoralRed else RaqTextSecondary
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (remainingSec <= 60) RaqCoralRed.copy(alpha = 0.12f) else RaqCardElevated,
                        border = BorderStroke(1.dp, if (remainingSec <= 60) RaqCoralRed.copy(alpha = 0.4f) else RaqBorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Filled.Timer, contentDescription = null, tint = timerColor, modifier = Modifier.size(14.dp))
                            Text(
                                text = formatCountdownMmSs(remainingSec),
                                color = timerColor,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CarrierFintechStepper(
    step: Int,
    step1Title: String,
    step2Title: String,
    accent: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val step1Done = step > 1
        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(50),
            color = if (step1Done) RaqEmerald.copy(alpha = 0.15f) else accent.copy(alpha = 0.2f),
            border = BorderStroke(1.dp, if (step1Done) RaqEmerald.copy(alpha = 0.65f) else accent.copy(alpha = 0.8f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = if (step1Done) Icons.Filled.CheckCircle else Icons.Filled.PhoneAndroid,
                    contentDescription = null,
                    tint = if (step1Done) RaqEmerald else accent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = step1Title,
                    color = if (step1Done) RaqEmerald else accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(50),
            color = if (step == 2) accent.copy(alpha = 0.2f) else RaqCardSurface,
            border = BorderStroke(1.dp, if (step == 2) accent.copy(alpha = 0.8f) else RaqBorderSubtle)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.VerifiedUser,
                    contentDescription = null,
                    tint = if (step == 2) accent else RaqTextMuted,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = step2Title,
                    color = if (step == 2) accent else RaqTextMuted,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CarrierPhoneStepContent(
    onPhoneChange: (String) -> Unit,
    phoneCheck: CarrierPhoneCheck,
    allowedPrefixes: List<String>,
    carrierTag: String,
    carrierTitleAr: String,
    placeholderExample: String,
    policyBulletAr: String,
    savedPhones: List<String>,
    accent: Color,
    ctaTextColor: Color,
    isBusy: Boolean,
    ctaLabel: String,
    ctaBusyLabel: String,
    onSubmit: () -> Unit
) {
    // 1. Carrier Prefix & 10-Digit Policy Strip
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = RaqCardSurface,
        border = BorderStroke(
            1.dp,
            when {
                phoneCheck.isValid -> RaqEmerald.copy(alpha = 0.55f)
                phoneCheck.hasPrefixMismatch -> RaqCoralRed.copy(alpha = 0.55f)
                else -> RaqBorderSubtle
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.Shield, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                    Text(
                        text = "شروط شبكة $carrierTitleAr",
                        color = RaqTextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.5.sp
                    )
                }

                val countColor = when {
                    phoneCheck.isValid -> RaqEmerald
                    phoneCheck.hasPrefixMismatch -> RaqCoralRed
                    else -> RaqTextMuted
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = countColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "${phoneCheck.cleanPhone.length} / 10 أرقام",
                        color = countColor,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            // Interactive Prefix Chips (094 / 095 / 096 or 093 / 098 / 099)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("النداءات المعتمدة:", color = RaqTextMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                allowedPrefixes.forEach { prefix ->
                    val matched = phoneCheck.cleanPhone.startsWith(prefix)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            matched -> RaqEmerald.copy(alpha = 0.18f)
                            phoneCheck.hasPrefixMismatch -> RaqCoralRed.copy(alpha = 0.1f)
                            else -> accent.copy(alpha = 0.12f)
                        },
                        border = BorderStroke(
                            1.dp,
                            when {
                                matched -> RaqEmerald
                                phoneCheck.hasPrefixMismatch -> RaqCoralRed.copy(alpha = 0.45f)
                                else -> accent.copy(alpha = 0.35f)
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (matched) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(12.dp))
                            }
                            Text(
                                text = prefix,
                                color = if (matched) RaqEmerald else accent,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            Text(
                text = policyBulletAr,
                color = RaqTextSecondary,
                fontSize = 11.5.sp,
                lineHeight = 17.sp
            )
        }
    }

    // 2. Quick Saved Phones Chips
    if (savedPhones.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "أرقامك المستخدمة سابقاً (اضغط للاختيار الفوري)",
                color = RaqTextMuted,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(savedPhones) { rawSaved ->
                    val ph = DigitNormalizer.syrianLocal10(rawSaved)
                    if (ph.length == 10) {
                        val isChosen = phoneCheck.cleanPhone == ph
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .bounceClick { onPhoneChange(ph) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isChosen) accent.copy(alpha = 0.18f) else RaqCardSurface,
                            border = BorderStroke(1.2.dp, if (isChosen) accent else RaqBorderSubtle)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isChosen) Icons.Filled.CheckCircle else Icons.Filled.SimCard,
                                    contentDescription = null,
                                    tint = if (isChosen) accent else RaqTextMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = ph,
                                    color = if (isChosen) accent else RaqTextPrimary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 3. Strictly Enforced 10-Digit LTR Phone Input Field
    val borderColor = when {
        phoneCheck.isValid -> RaqEmerald
        phoneCheck.hasPrefixMismatch -> RaqCoralRed
        else -> RaqBorderSubtle
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        OutlinedTextField(
            value = phoneCheck.cleanPhone,
            onValueChange = { raw -> onPhoneChange(DigitNormalizer.syrianLocal10(raw)) },
            placeholder = {
                Text(
                    text = placeholderExample,
                    color = RaqTextMuted.copy(alpha = 0.5f),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            },
            leadingIcon = {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accent.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    Text(
                        text = carrierTag,
                        color = accent,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            },
            trailingIcon = {
                when {
                    phoneCheck.isValid -> Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = RaqEmerald,
                        modifier = Modifier.padding(end = 6.dp).size(20.dp)
                    )
                    phoneCheck.hasPrefixMismatch -> Icon(
                        Icons.Filled.Cancel,
                        contentDescription = null,
                        tint = RaqCoralRed,
                        modifier = Modifier.padding(end = 6.dp).size(20.dp)
                    )
                    phoneCheck.cleanPhone.isNotEmpty() -> IconButton(
                        onClick = { onPhoneChange("") }
                    ) {
                        Icon(Icons.Filled.Clear, contentDescription = "مسح", tint = RaqTextMuted, modifier = Modifier.size(18.dp))
                    }
                }
            },
            isError = phoneCheck.hasPrefixMismatch,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Send
            ),
            keyboardActions = KeyboardActions(
                onSend = { if (phoneCheck.isValid && !isBusy) onSubmit() }
            ),
            singleLine = true,
            textStyle = LocalTextStyle.current.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.6.sp,
                color = RaqTextPrimary
            ),
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = if (phoneCheck.hasPrefixMismatch) RaqCoralRed else accent,
                unfocusedBorderColor = borderColor,
                errorBorderColor = RaqCoralRed,
                focusedContainerColor = RaqCardElevated,
                unfocusedContainerColor = RaqCardElevated
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }

    // Inline Precision Feedback Under Input
    AnimatedVisibility(visible = phoneCheck.cleanPhone.isNotEmpty()) {
        val statusColor = when {
            phoneCheck.isValid -> RaqEmerald
            phoneCheck.hasPrefixMismatch -> RaqCoralRed
            else -> RaqTextMuted
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = when {
                    phoneCheck.isValid -> Icons.Filled.Verified
                    phoneCheck.hasPrefixMismatch -> Icons.Filled.WarningAmber
                    else -> Icons.Filled.Info
                },
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = if (phoneCheck.isValid) "رقم $carrierTitleAr صحيح ومطابق (10 أرقام) ✓" else phoneCheck.errorMessage,
                color = statusColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }

    Button(
        onClick = onSubmit,
        enabled = !isBusy && phoneCheck.isValid,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = accent,
            contentColor = ctaTextColor,
            disabledContainerColor = accent.copy(alpha = 0.25f),
            disabledContentColor = ctaTextColor.copy(alpha = 0.5f)
        ),
        modifier = Modifier.fillMaxWidth().height(54.dp)
    ) {
        if (isBusy) {
            CircularProgressIndicator(
                color = ctaTextColor,
                strokeWidth = 2.2.dp,
                modifier = Modifier.size(19.dp)
            )
        } else {
            Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = if (isBusy) ctaBusyLabel else ctaLabel,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 15.sp
        )
    }
}

@Composable
private fun CarrierOtpSentBanner(
    phone: String,
    accent: Color,
    isBusy: Boolean,
    subtitle: String,
    onEditPhone: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.1f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Filled.Sms, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(subtitle, color = RaqTextSecondary, fontSize = 11.5.sp)
                Text(
                    text = phone,
                    color = RaqTextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp
                )
            }
            TextButton(
                onClick = onEditPhone,
                enabled = !isBusy,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Filled.Edit, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("تغيير الرقم", color = accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun CarrierSmsAutoReadBanner(
    accent: Color,
    onRestartListener: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .bounceClick(onClick = onRestartListener),
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.11f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PulsingLiveDot(color = accent, size = 5.dp)
            Text(
                text = "سيطلب النظام إذنك لالتقاط رمز SMS تلقائياً فور وصول الرسالة",
                color = RaqTextSecondary,
                fontSize = 11.5.sp,
                modifier = Modifier.weight(1f)
            )
            Icon(Icons.Filled.Sync, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MtnCashOtpBottomSheet(
    mtnState: PendingMtnPaymentState,
    savedPhones: List<String>,
    gatewayLogoUrl: String = "",
    viewModel: RaqamiyatViewModel
) {
    val clipboardManager = LocalClipboardManager.current
    var phoneInput by remember(mtnState.invoiceNumber) { mutableStateOf(DigitNormalizer.syrianLocal10(mtnState.phone)) }
    var otpInput by remember(mtnState.invoiceNumber) { mutableStateOf("") }
    var smsRestartCounter by remember(mtnState.invoiceNumber) { mutableIntStateOf(0) }
    var remainingSec by remember(mtnState.invoiceNumber, mtnState.remainingSeconds) { mutableIntStateOf(mtnState.remainingSeconds) }
    val mtnAccent = Color(0xFFF59E0B)
    val phoneCheck = remember(phoneInput) { DigitNormalizer.validateMtnPhone(phoneInput) }

    LaunchedEffect(mtnState.phone) {
        val norm = DigitNormalizer.syrianLocal10(mtnState.phone)
        if (norm.isNotEmpty() && phoneInput != norm) phoneInput = norm
    }
    LaunchedEffect(mtnState.invoiceNumber, mtnState.step) {
        while (remainingSec > 0) {
            delay(1000L)
            remainingSec = (remainingSec - 1).coerceAtLeast(0)
        }
    }

    SmsOtpUserConsentListener(
        active = mtnState.step == 2,
        restartKey = smsRestartCounter
    ) { detected ->
        otpInput = detected
        viewModel.showToast("تم التقاط رمز التأكيد من الرسالة تلقائياً ✓")
    }
    ClipboardResumeOtpDetector(
        active = mtnState.step == 2,
        sessionKey = "mtn_${mtnState.invoiceNumber}_${mtnState.step}",
        currentCode = otpInput
    ) { detected ->
        otpInput = detected
        viewModel.showToast("تم لصق رمز التأكيد الجديد ✓")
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            CarrierFintechHeader(
                titleAr = "كاش موبايل",
                subtitleEn = "MTN Cash Mobile",
                referenceLabel = "فاتورة #${mtnState.invoiceNumber}",
                amountDisplay = mtnState.amountDisplay,
                logoUrl = gatewayLogoUrl,
                fallbackIcon = Icons.Filled.PhoneAndroid,
                accent = mtnAccent,
                remainingSec = remainingSec
            )

            CarrierFintechStepper(
                step = mtnState.step,
                step1Title = "1. رقم كاش موبايل",
                step2Title = "2. تأكيد رمز SMS",
                accent = mtnAccent
            )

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
                CarrierPhoneStepContent(
                    onPhoneChange = { phoneInput = it },
                    phoneCheck = phoneCheck,
                    allowedPrefixes = DigitNormalizer.MTN_PREFIXES,
                    carrierTag = "MTN 10",
                    carrierTitleAr = "كاش موبايل",
                    placeholderExample = "094XXXXXXX",
                    policyBulletAr = "يلزم رقم سوري مفعّل عليه محفظة كاش موبايل من 10 أرقام فقط (094 / 095 / 096).",
                    savedPhones = savedPhones,
                    accent = mtnAccent,
                    ctaTextColor = Color(0xFF09090B),
                    isBusy = mtnState.isBusy,
                    ctaLabel = "إرسال رمز التأكيد عبر SMS",
                    ctaBusyLabel = "جاري إرسال رسالة التأكيد...",
                    onSubmit = { viewModel.submitMtnPhone(phoneCheck.cleanPhone) }
                )
            } else {
                CarrierOtpSentBanner(
                    phone = mtnState.phone,
                    accent = mtnAccent,
                    isBusy = mtnState.isBusy,
                    subtitle = "تم إرسال رمز من 6 أرقام إلى محفظة كاش موبايل:",
                    onEditPhone = {
                        otpInput = ""
                        viewModel.editMtnPhoneStep()
                    }
                )
                CarrierSmsAutoReadBanner(accent = mtnAccent) {
                    smsRestartCounter++
                    viewModel.showToast("تم تفعيل الانتظار التلقائي لرسالة SMS ✓")
                }
                EditableSegmentedOtpInput(
                    code = otpInput,
                    onCodeChange = { otpInput = it },
                    accent = mtnAccent,
                    onPasteClick = {
                        val pasted = runCatching { clipboardManager.getText()?.text.orEmpty() }.getOrDefault("")
                        val extracted = extractSixDigitOtp(pasted)
                        if (extracted.length == 6) {
                            otpInput = extracted
                            viewModel.showToast("تم لصق الرمز ✓")
                        } else {
                            viewModel.showToast("لا يوجد رمز من 6 أرقام في الحافظة")
                        }
                    }
                )
                Button(
                    onClick = { viewModel.confirmMtnOtp(otpInput) },
                    enabled = !mtnState.isBusy && otpInput.length == 6,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RaqEmerald, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(54.dp)
                ) {
                    if (mtnState.isBusy) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.2.dp, modifier = Modifier.size(19.dp))
                    } else {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(19.dp))
                    }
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
                Text("اتصال مشفّر ورسمي عبر بوابة MTN Cash Mobile", color = RaqTextMuted, fontSize = 11.sp)
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// 4. PREMIUM FINTECH SYRIATEL CASH SHEET (Strict 10-Digit + Prefix + Live Timer)
// ═══════════════════════════════════════════════════════════════════════════
private fun extractSyriatelOtpDigits(raw: String): String {
    val normalized = DigitNormalizer.toAsciiDigits(raw).trim()
    Regex("\\b(\\d{4,6})\\b").find(normalized)?.let { return it.groupValues[1] }
    return DigitNormalizer.digitsOnly(normalized, 8)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyriatelCashOtpBottomSheet(
    syrState: PendingSyriatelPaymentState,
    savedPhones: List<String>,
    gatewayLogoUrl: String = "",
    viewModel: RaqamiyatViewModel
) {
    val clipboardManager = LocalClipboardManager.current
    var phoneInput by remember(syrState.transactionId) { mutableStateOf(DigitNormalizer.syrianLocal10(syrState.phone)) }
    var otpInput by remember(syrState.transactionId) { mutableStateOf("") }
    var smsRestartCounter by remember(syrState.transactionId) { mutableIntStateOf(0) }
    var remainingSec by remember(syrState.transactionId, syrState.remainingSeconds) { mutableIntStateOf(syrState.remainingSeconds) }
    var resendCooldownSec by remember(syrState.transactionId, syrState.resendNonce) {
        mutableIntStateOf(if (syrState.step == 2) 45 else 0)
    }
    val syrAccent = Color(0xFFE11D48)
    val phoneCheck = remember(phoneInput) { DigitNormalizer.validateSyriatelPhone(phoneInput) }

    LaunchedEffect(syrState.phone) {
        val norm = DigitNormalizer.syrianLocal10(syrState.phone)
        if (norm.isNotEmpty() && phoneInput != norm) phoneInput = norm
    }
    LaunchedEffect(syrState.transactionId, syrState.step) {
        while (remainingSec > 0) {
            delay(1000L)
            remainingSec = (remainingSec - 1).coerceAtLeast(0)
        }
    }
    LaunchedEffect(syrState.transactionId, syrState.resendNonce, syrState.step) {
        if (syrState.step == 2) {
            while (resendCooldownSec > 0) {
                delay(1000L)
                resendCooldownSec = (resendCooldownSec - 1).coerceAtLeast(0)
            }
        }
    }

    SmsOtpUserConsentListener(
        active = syrState.step == 2,
        restartKey = smsRestartCounter,
        minLength = 4,
        maxLength = 6
    ) { detected ->
        otpInput = detected
        viewModel.showToast("تم التقاط رمز التأكيد من رسالة سيريتل تلقائياً ✓")
    }
    ClipboardResumeOtpDetector(
        active = syrState.step == 2,
        sessionKey = "syr_${syrState.transactionId}_${syrState.step}",
        currentCode = otpInput,
        minLength = 4,
        maxLength = 6
    ) { detected ->
        otpInput = detected
        viewModel.showToast("تم لصق رمز التأكيد الجديد ✓")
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            CarrierFintechHeader(
                titleAr = "سيريتل كاش",
                subtitleEn = "Syriatel Cash",
                referenceLabel = "عملية #${syrState.transactionId.takeLast(12)}",
                amountDisplay = syrState.amountDisplay,
                logoUrl = gatewayLogoUrl,
                fallbackIcon = Icons.Filled.AccountBalanceWallet,
                accent = syrAccent,
                remainingSec = remainingSec
            )

            CarrierFintechStepper(
                step = syrState.step,
                step1Title = "1. رقم سيريتل كاش",
                step2Title = "2. تأكيد رمز التحقق",
                accent = syrAccent
            )

            if (syrState.infoMessage.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = RaqEmerald.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, RaqEmerald.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.CheckCircleOutline, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(18.dp))
                        Text(
                            text = syrState.infoMessage,
                            color = RaqEmerald,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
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
                CarrierPhoneStepContent(
                    onPhoneChange = { phoneInput = it },
                    phoneCheck = phoneCheck,
                    allowedPrefixes = DigitNormalizer.SYRIATEL_PREFIXES,
                    carrierTag = "SYR 10",
                    carrierTitleAr = "سيريتل كاش",
                    placeholderExample = "093XXXXXXX",
                    policyBulletAr = "حد الصرف اليومي 50,000 ل.س • صلاحية الرمز 10 دقائق • رقم سيريتل من 10 أرقام (093 / 098 / 099).",
                    savedPhones = savedPhones,
                    accent = syrAccent,
                    ctaTextColor = Color.White,
                    isBusy = syrState.isBusy,
                    ctaLabel = "إرسال رمز التأكيد عبر SMS",
                    ctaBusyLabel = "جاري إرسال رمز التأكيد...",
                    onSubmit = { viewModel.submitSyriatelPhone(phoneCheck.cleanPhone) }
                )
            } else {
                CarrierOtpSentBanner(
                    phone = syrState.phone,
                    accent = syrAccent,
                    isBusy = syrState.isBusy,
                    subtitle = "أدخل رمز التحقق المرسل برسالة SMS إلى:",
                    onEditPhone = {
                        otpInput = ""
                        viewModel.editSyriatelPhoneStep()
                    }
                )

                // Policy Info Bar: 3 tries + SMS fee transparency
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = RaqCardSurface,
                    border = BorderStroke(1.dp, RaqBorderSubtle)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Filled.Shield, contentDescription = null, tint = syrAccent, modifier = Modifier.size(14.dp))
                            Text(
                                text = "المحاولات المتبقية: ${syrState.otpTriesRemaining} من 3",
                                color = if (syrState.otpTriesRemaining <= 1) RaqCoralRed else RaqTextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "رسوم الخدمة من سيريتل",
                            color = RaqTextMuted,
                            fontSize = 11.sp
                        )
                    }
                }

                CarrierSmsAutoReadBanner(accent = syrAccent) {
                    smsRestartCounter++
                    viewModel.showToast("تم تفعيل الانتظار التلقائي لرسالة SMS ✓")
                }

                OutlinedTextField(
                    value = otpInput,
                    onValueChange = { raw -> otpInput = DigitNormalizer.digitsOnly(raw, 8) },
                    label = { Text("رمز التحقق من سيريتل (OTP)", color = RaqTextMuted, fontSize = 12.5.sp) },
                    placeholder = { Text("••••••", color = RaqTextMuted.copy(alpha = 0.5f)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (otpInput.length in 4..8 && !syrState.isBusy) viewModel.confirmSyriatelOtp(otpInput) }
                    ),
                    textStyle = LocalTextStyle.current.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = RaqTextPrimary,
                        letterSpacing = 6.sp,
                        textAlign = TextAlign.Center
                    ),
                    trailingIcon = {
                        Surface(
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .clip(RoundedCornerShape(RaqRadius.pill))
                                .bounceClick {
                                    val pasted = runCatching { clipboardManager.getText()?.text.orEmpty() }.getOrDefault("")
                                    val extracted = extractSyriatelOtpDigits(pasted)
                                    if (extracted.length in 4..8) {
                                        otpInput = extracted
                                        viewModel.showToast("تم لصق الرمز ✓")
                                    } else {
                                        viewModel.showToast("لا يوجد رمز تحقق صالح في الحافظة")
                                    }
                                },
                            shape = RoundedCornerShape(RaqRadius.pill),
                            color = syrAccent.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "لصق سريع",
                                color = syrAccent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    },
                    shape = RoundedCornerShape(RaqRadius.md),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = syrAccent,
                        unfocusedBorderColor = RaqBorderSubtle,
                        focusedContainerColor = RaqCardElevated,
                        unfocusedContainerColor = RaqCardElevated
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = { viewModel.confirmSyriatelOtp(otpInput) },
                    enabled = !syrState.isBusy && otpInput.length in 4..8,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RaqEmerald, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(54.dp)
                ) {
                    if (syrState.isBusy) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.2.dp, modifier = Modifier.size(19.dp))
                    } else {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(19.dp))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (syrState.isBusy) "جاري تأكيد الدفع..." else "تأكيد وإتمام الدفع الآن", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }

                val canResend = !syrState.isBusy && resendCooldownSec == 0
                OutlinedButton(
                    onClick = { viewModel.resendSyriatelOtp() },
                    enabled = canResend,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, if (canResend) RaqCyan.copy(alpha = 0.55f) else RaqBorderSubtle),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = if (canResend) RaqCyan else RaqTextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (resendCooldownSec > 0) "إعادة إرسال الرمز خلال ${resendCooldownSec}ث" else "إعادة إرسال رمز التأكيد",
                        color = if (canResend) RaqCyan else RaqTextMuted,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("عملية دفع رسمية مشفّرة عبر بوابة سيريتل كاش", color = RaqTextMuted, fontSize = 11.sp)
            }
        }
    }
}
