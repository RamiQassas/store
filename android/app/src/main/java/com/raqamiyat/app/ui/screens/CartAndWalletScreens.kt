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
import androidx.compose.ui.text.style.TextAlign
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
// 1. CART & CHECKOUT SCREEN — Apple Store Bag Experience
// ═══════════════════════════════════════════════════════════════════════════
@Composable
fun CartScreen(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    var couponInput by remember { mutableStateOf(uiState.couponState.code) }
    var selectedPayment by remember { mutableStateOf("wallet") }
    var gatewayCurrency by remember { mutableStateOf(uiState.preferredCurrency) }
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
                                    if (!gw.supportsUsd && gw.supportsSyp) gatewayCurrency = "SYP"
                                    else if (gw.supportsUsd && !gw.supportsSyp) gatewayCurrency = "USD"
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
                        Text(
                            text = CurrencyFormatter.formatSecondary(finalCartTotalUsd, uiState.preferredCurrency, uiState.sypRate),
                            color = RaqTextMuted,
                            fontSize = 12.sp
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
                                    Text(
                                        text = CurrencyFormatter.formatSecondary(uiState.walletState.balanceUsd, uiState.preferredCurrency, uiState.sypRate),
                                        color = RaqShowcaseTextSecondary,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 13.sp
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${gateways.count { !it.isBlocked }} بوابات نشطة الآن",
                                    color = RaqEmerald,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(RaqRadius.pill))
                                        .bounceClick { viewModel.toggleCurrency() },
                                    shape = RoundedCornerShape(RaqRadius.pill),
                                    color = RaqShowcasePillBg,
                                    border = BorderStroke(0.7.dp, RaqShowcasePillBorder)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(Icons.Filled.CurrencyExchange, contentDescription = null, tint = RaqShowcasePillText, modifier = Modifier.size(13.dp))
                                        Text(
                                            text = if (uiState.preferredCurrency == "SYP") "ل.س" else "USD $",
                                            color = RaqShowcasePillText,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.5.sp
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

                            // Capsule Currency Toggle
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (gw.supportsUsd) {
                                    val active = depositCurrency == "USD"
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(RaqRadius.pill))
                                            .bounceClick {
                                                depositCurrency = "USD"
                                                amountInput = ""
                                            },
                                        shape = RoundedCornerShape(RaqRadius.pill),
                                        color = if (active) RaqGold else RaqCardElevated
                                    ) {
                                        Text(
                                            text = "USD $",
                                            color = if (active) RaqOnPrimary else RaqTextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                                if (gw.supportsSyp) {
                                    val active = depositCurrency == "SYP"
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(RaqRadius.pill))
                                            .bounceClick {
                                                depositCurrency = "SYP"
                                                amountInput = ""
                                            },
                                        shape = RoundedCornerShape(RaqRadius.pill),
                                        color = if (active) RaqGold else RaqCardElevated
                                    ) {
                                        Text(
                                            text = "SYP ل.س",
                                            color = if (active) RaqOnPrimary else RaqTextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }

                            TextField(
                                value = amountInput,
                                onValueChange = { amountInput = DigitNormalizer.decimalChars(it) },
                                placeholder = { Text("أدخل المبلغ ($depositCurrency)", color = RaqTextMuted) },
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
                                            label = "صافي الرصيد المضاف",
                                            value = CurrencyFormatter.formatPrimary(netUsd, uiState.preferredCurrency, uiState.sypRate),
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
                                    text = "${tx.amount} ${tx.currency}",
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
    var smsRestartCounter by remember(mtnState.invoiceNumber) { mutableIntStateOf(0) }
    val mtnAccent = Color(0xFFF59E0B)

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
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .bounceClick {
                            smsRestartCounter++
                            viewModel.showToast("تم تفعيل الانتظار التلقائي لرسالة SMS ✓")
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = mtnAccent.copy(alpha = 0.12f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PulsingLiveDot(color = mtnAccent, size = 5.dp)
                        Text(
                            text = "سيطلب النظام إذنك لقراءة رسالة SMS تلقائياً فور وصولها",
                            color = RaqTextSecondary,
                            fontSize = 11.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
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
                    shape = RoundedCornerShape(RaqRadius.pill),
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
private fun extractSyriatelOtpDigits(raw: String): String {
    val normalized = com.raqamiyat.app.model.DigitNormalizer.toAsciiDigits(raw).trim()
    Regex("\\b(\\d{4,6})\\b").find(normalized)?.let { return it.groupValues[1] }
    return normalized.filter { it in '0'..'9' }.take(8)
}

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
    var smsRestartCounter by remember(syrState.transactionId) { mutableIntStateOf(0) }
    val syrAccent = Color(0xFFE11D48)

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
                    text = "أدخل رمز التأكيد المرسل برسالة SMS من سيريتل إلى ${syrState.phone}:",
                    color = RaqTextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .bounceClick {
                            smsRestartCounter++
                            viewModel.showToast("تم تفعيل الانتظار التلقائي لرسالة SMS ✓")
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = syrAccent.copy(alpha = 0.12f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PulsingLiveDot(color = syrAccent, size = 5.dp)
                        Text(
                            text = "سيطلب النظام إذنك لقراءة رسالة SMS تلقائياً فور وصولها",
                            color = RaqTextSecondary,
                            fontSize = 11.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                OutlinedTextField(
                    value = otpInput,
                    onValueChange = { raw ->
                        otpInput = com.raqamiyat.app.model.DigitNormalizer.digitsOnly(raw, 8)
                    },
                    label = { Text("رمز التحقق (OTP)", color = RaqTextMuted, fontSize = 12.5.sp) },
                    placeholder = { Text("••••••", color = RaqTextMuted.copy(alpha = 0.5f)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = LocalTextStyle.current.copy(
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
