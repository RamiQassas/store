package com.raqamiyat.app.ui.screens

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.raqamiyat.app.model.*
import com.raqamiyat.app.ui.components.*
import com.raqamiyat.app.ui.theme.*
import com.raqamiyat.app.viewmodel.RaqamiyatUiState
import com.raqamiyat.app.viewmodel.RaqamiyatViewModel

// ═══════════════════════════════════════════════════════════════════════════
// 1. NATIVE ORDERS LIST & DIGITAL CODES VAULT (Tab 4 - Section 7)
// ═══════════════════════════════════════════════════════════════════════════
@Composable
fun OrdersListScreen(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    var statusFilter by remember { mutableStateOf("all") }

    if (!uiState.isAuthenticated) {
        EmptyStateBox(
            icon = Icons.Filled.Lock,
            title = "سجّل دخولك لعرض طلباتك وفواتيرك",
            subtitle = "جميع طلباتك وفواتيرك وتحديثات الشحن والضمان محفوظة بأمان في حسابك.",
            actionText = "تسجيل الدخول / إنشاء حساب",
            onAction = { viewModel.openAuthScreen("login") }
        )
        return
    }

    val filteredOrders = remember(uiState.orders, statusFilter) {
        when (statusFilter) {
            "completed" -> uiState.orders.filter { it.status == "completed" }
            "processing" -> uiState.orders.filter { it.status == "processing" || it.status == "pending" }
            else -> uiState.orders
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "طلباتي",
                    color = RaqTextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 28.sp,
                    letterSpacing = (-0.6).sp
                )
                Text(
                    text = "${uiState.orders.size} طلب محفوظ في حسابك",
                    color = RaqTextSecondary,
                    fontSize = 13.sp
                )
            }
            Surface(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .bounceClick { viewModel.refreshOrders() },
                shape = CircleShape,
                color = RaqCardSurface
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Refresh, contentDescription = "تحديث", tint = RaqGold, modifier = Modifier.size(19.dp))
                }
            }
        }

        // Sleek Capsule Status Filter Tabs (Zero Clunky Default Chips)
        val tabs = listOf(
            "all" to "الكل (${uiState.orders.size})",
            "completed" to "المكتملة",
            "processing" to "قيد المعالجة"
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(tabs, key = { it.first }) { (key, label) ->
                val selected = statusFilter == key
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(RaqRadius.pill))
                        .bounceClick { statusFilter = key },
                    shape = RoundedCornerShape(RaqRadius.pill),
                    color = if (selected) RaqGold else RaqCardSurface
                ) {
                    Text(
                        text = label,
                        color = if (selected) RaqOnPrimary else RaqTextPrimary,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                    )
                }
            }
        }

        if (uiState.isOrdersLoading && uiState.orders.isEmpty()) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(4) { ShimmerBox(modifier = Modifier.fillMaxWidth().height(104.dp), cornerRadius = RaqRadius.lg) }
            }
        } else if (filteredOrders.isEmpty()) {
            EmptyStateBox(
                icon = Icons.Filled.ReceiptLong,
                title = "لا توجد طلبات حتى الآن",
                subtitle = "ابدأ بتصفح متجر رقميات للأجهزة التقنية وستظهر جميع طلباتك وفواتيرك هنا.",
                actionText = "تصفح المتجر",
                onAction = { viewModel.selectTab(BottomNavTab.HOME) }
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 108.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filteredOrders, key = { it.id }) { ord ->
                    OrderSummaryCard(
                        order = ord,
                        preferredCurrency = uiState.preferredCurrency,
                        sypRate = uiState.sypRate,
                        onClick = { viewModel.openOrderDetail(ord.id) },
                        onQuickCopyCode = { k, v -> viewModel.copyToClipboard(k, v) }
                    )
                }
            }
        }
    }
}

@Composable
private fun OrderSummaryCard(
    order: OrderSummaryModel,
    preferredCurrency: String,
    sypRate: Double,
    onClick: () -> Unit,
    onQuickCopyCode: (String, String) -> Unit
) {
    val accent = when (order.status) {
        "completed" -> RaqEmerald
        "cancelled", "refunded", "failed" -> RaqCoralRed
        else -> RaqGold
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = RaqCardSurface,
        border = BorderStroke(1.dp, RaqBorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(RaqDeepNavy),
                    contentAlignment = Alignment.Center
                ) {
                    if (order.imageUrl.isNotBlank()) {
                        AsyncImage(
                            model = order.imageUrl,
                            contentDescription = order.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Filled.Receipt, contentDescription = null, tint = RaqGold)
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("#${order.number}", color = RaqCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        StatusChipBadge(order.statusAr, accent)
                    }
                    Text(order.title, color = RaqTextPrimary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${order.paymentMethodAr} • ${order.createdAt}", color = RaqTextMuted, fontSize = 11.sp)
                        Text(
                            text = CurrencyFormatter.formatPrimary(order.totalUsd, preferredCurrency, sypRate),
                            color = RaqGoldBright,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp
                        )
                    }
                }
            }

            if (order.fulfillment.isNotEmpty()) {
                val firstEntry = order.fulfillment.entries.first()
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = RaqEmerald.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, RaqEmerald.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "🔑 ${firstEntry.value}",
                            color = RaqEmerald,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { onQuickCopyCode(firstEntry.key, firstEntry.value) }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("نسخ الكود", color = RaqEmerald, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// 2. FULL NATIVE ORDER DETAIL SCREEN (Codes, Logs, Sync, Cancel, Refund)
// ═══════════════════════════════════════════════════════════════════════════
@Composable
fun OrderDetailScreen(
    detail: OrderDetailModel,
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    var showRefundDialog by remember { mutableStateOf(false) }
    var refundReason by remember { mutableStateOf("") }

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
                    IconButton(onClick = { viewModel.closeOrderDetail() }) {
                        Icon(Icons.Filled.ArrowForward, contentDescription = "رجوع", tint = RaqTextPrimary)
                    }
                    Text("تفاصيل الطلب #${detail.number}", style = MaterialTheme.typography.titleLarge, color = RaqTextPrimary)
                }
                IconButton(onClick = { viewModel.performOrderAction(detail.id, "sync") }) {
                    Icon(Icons.Filled.Sync, contentDescription = "تحديث الحالة", tint = RaqCyan)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Status Overview Card
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = RaqCardSurface,
                    border = BorderStroke(1.dp, RaqGold.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusChipBadge(
                                detail.statusAr,
                                if (detail.status == "completed") RaqEmerald else if (detail.status == "cancelled") RaqCoralRed else RaqGold
                            )
                            Text(detail.createdAt, color = RaqTextSecondary, fontSize = 12.sp)
                        }
                        Text("وسيلة الدفع: ${detail.paymentMethodAr}", color = RaqTextPrimary, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "الإجمالي: ${CurrencyFormatter.formatPrimary(detail.totalUsd, uiState.preferredCurrency, uiState.sypRate)} (${CurrencyFormatter.formatSecondary(detail.totalUsd, uiState.preferredCurrency, uiState.sypRate)})",
                            color = RaqGoldBright,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp
                        )
                        if (detail.discountUsd > 0) {
                            Text("شامل خصم كوبون بقيمة $${detail.discountUsd}", color = RaqEmerald, fontSize = 12.sp)
                        }
                    }
                }
            }

            // Digital Codes Vault
            if (detail.fulfillment.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = RaqEmerald.copy(alpha = 0.10f),
                        border = BorderStroke(1.5.dp, RaqEmerald)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.ReceiptLong, contentDescription = null, tint = RaqEmerald)
                                Text("بيانات التسليم والضمان (اضغط للنسخ)", color = RaqEmerald, fontWeight = FontWeight.ExtraBold)
                            }
                            detail.fulfillment.forEach { (label, codeVal) ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { viewModel.copyToClipboard(label, codeVal) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = RaqObsidian.copy(alpha = 0.7f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(label, color = RaqTextSecondary, fontSize = 11.sp)
                                            Text(codeVal, color = RaqTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                        }
                                        Icon(Icons.Filled.ContentCopy, contentDescription = "نسخ", tint = RaqEmerald)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Purchased Line Items
            item {
                Text("المنتجات ضمن الطلب:", style = MaterialTheme.typography.titleMedium, color = RaqTextPrimary)
            }
            items(detail.items, key = { it.id }) { item ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = RaqCardSurface,
                    border = BorderStroke(1.dp, RaqBorderSubtle)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.productName, color = RaqTextPrimary, fontWeight = FontWeight.Bold)
                            if (item.variantName.isNotBlank()) {
                                Text("${item.variantName} × ${item.quantity}", color = RaqCyan, fontSize = 12.sp)
                            }
                        }
                        Text(
                            text = CurrencyFormatter.formatPrimary(item.subtotalUsd, uiState.preferredCurrency, uiState.sypRate),
                            color = RaqGoldBright,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Customer Inputs if any
            if (detail.customerInputs.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = RaqCardSurface,
                        border = BorderStroke(1.dp, RaqBorderSubtle)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("البيانات المرفقة مع الطلب:", color = RaqGold, fontWeight = FontWeight.Bold)
                            detail.customerInputs.forEach { (k, v) ->
                                Text("$k: $v", color = RaqTextPrimary, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            // Order Actions (Sync / Cancel / Request Refund)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { viewModel.performOrderAction(detail.id, "sync") },
                        enabled = !uiState.isOrderActionBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Sync, contentDescription = null, tint = RaqCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("مزامنة وتحديث حالة الطلب من المزود", color = RaqCyan, fontWeight = FontWeight.Bold)
                    }

                    if (detail.canCancel) {
                        OutlinedButton(
                            onClick = { viewModel.performOrderAction(detail.id, "cancel") },
                            enabled = !uiState.isOrderActionBusy,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, RaqCoralRed),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Cancel, contentDescription = null, tint = RaqCoralRed)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("إلغاء الطلب غير المدفوع", color = RaqCoralRed, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (detail.refundRequested) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = RaqGold.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, RaqGold)
                        ) {
                            Text(
                                text = "⏳ تم إرسال طلب استرداد الأموال لهذا الطلب وهو قيد المراجعة لدى الإدارة.",
                                color = RaqGoldBright,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    } else if (detail.canRequestRefund) {
                        OutlinedButton(
                            onClick = { showRefundDialog = true },
                            enabled = !uiState.isOrderActionBusy,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, RaqGold),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.CurrencyExchange, contentDescription = null, tint = RaqGold)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("تقديم طلب استرداد الأموال", color = RaqGold, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Order Timeline Logs
            if (detail.logs.isNotEmpty()) {
                item {
                    Text("سجل تتبع الطلب:", style = MaterialTheme.typography.titleMedium, color = RaqTextPrimary)
                }
                items(detail.logs) { lg ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(lg.note.ifBlank { lg.status }, color = RaqTextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(lg.createdAt, color = RaqTextMuted, fontSize = 11.sp)
                    }
                }
            }
        }
    }

    if (showRefundDialog) {
        AlertDialog(
            onDismissRequest = { showRefundDialog = false },
            containerColor = RaqDeepNavy,
            title = { Text("طلب استرداد للطلب #${detail.number}", color = RaqTextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = refundReason,
                    onValueChange = { refundReason = it },
                    label = { Text("سبب طلب الاسترداد") },
                    placeholder = { Text("يرجى توضيح المشكلة ليتم مراجعتها فوراً...") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRefundDialog = false
                        viewModel.performOrderAction(detail.id, "request_refund", refundReason)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary)
                ) {
                    Text("إرسال الطلب", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRefundDialog = false }) {
                    Text("إلغاء", color = RaqTextSecondary)
                }
            }
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// 3. NATIVE ACCOUNT, PROFILE & SETTINGS HUB (Tab 5 - Section 7)
// ═══════════════════════════════════════════════════════════════════════════
@Composable
fun AccountHubScreen(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    val prof = uiState.userProfile

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Text(
                text = "حسابي",
                color = RaqTextPrimary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 28.sp,
                letterSpacing = (-0.6).sp
            )
        }

        if (!uiState.isAuthenticated) {
            item {
                Surface(
                    shape = RoundedCornerShape(RaqRadius.xl),
                    color = RaqCardSurface
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        RaqamiyatBrandLogo()
                        Text(
                            text = "سجّل دخولك للوصول إلى محفظتك، متابعة طلباتك، المفضلة، وكوبونات الخصم الحصرية.",
                            color = RaqTextSecondary,
                            fontSize = 13.5.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )
                        Button(
                            onClick = { viewModel.openAuthScreen("login") },
                            shape = RoundedCornerShape(RaqRadius.pill),
                            colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            Text("تسجيل الدخول", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .clip(RoundedCornerShape(RaqRadius.pill))
                                .bounceClick { viewModel.openAuthScreen("register") },
                            shape = RoundedCornerShape(RaqRadius.pill),
                            color = RaqCardElevated
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("إنشاء حساب جديد", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                            }
                        }
                    }
                }
            }
        } else {
            // Obsidian Premium Profile Card
            item {
                Surface(
                    shape = RoundedCornerShape(RaqRadius.xl),
                    color = Color(0xFF0A0D16)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF090C14), Color(0xFF10192D), Color(0xFF081428))
                                )
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .size(180.dp)
                                .align(Alignment.TopEnd)
                                .background(
                                    Brush.radialGradient(
                                        listOf(Color(0xFF0A84FF).copy(alpha = 0.28f), Color.Transparent)
                                    )
                                )
                        )

                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(58.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF0A84FF)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = prof.fullName.firstOrNull()?.uppercase() ?: "R",
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 24.sp
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = prof.fullName.ifBlank { prof.username },
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(prof.email, color = Color(0xFFA6B0C6), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(
                                        modifier = Modifier.padding(top = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(shape = RoundedCornerShape(RaqRadius.pill), color = Color.White.copy(alpha = 0.12f)) {
                                            Text(prof.tierAr, color = Color(0xFF7CC0FF), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp))
                                        }
                                        if (prof.emailVerified) {
                                            Surface(shape = RoundedCornerShape(RaqRadius.pill), color = Color(0xFF30D158).copy(alpha = 0.18f)) {
                                                Text("حساب موثق", color = Color(0xFF30D158), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp))
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = Color.White.copy(alpha = 0.10f), thickness = 0.6.dp)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(RaqRadius.md))
                                        .bounceClick { viewModel.openWalletScreen(true) }
                                        .padding(vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    AnimatedBalanceText(
                                        amountUsd = uiState.walletState.balanceUsd,
                                        preferredCurrency = uiState.preferredCurrency,
                                        sypRate = uiState.sypRate,
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text("المحفظة", color = Color(0xFF8E97AD), fontSize = 11.sp)
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(RaqRadius.md))
                                        .bounceClick { viewModel.selectTab(BottomNavTab.ORDERS) }
                                        .padding(vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(prof.ordersTotal.toString(), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                    Text("الطلبات", color = Color(0xFF8E97AD), fontSize = 11.sp)
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(RaqRadius.md))
                                        .bounceClick { viewModel.openSearchWithFilter("favorites") }
                                        .padding(vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(uiState.favoriteIds.size.toString(), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                    Text("المفضلة", color = Color(0xFF8E97AD), fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }

            // Grouped iOS-Style Account Settings List
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("الحساب والمحفظة", color = RaqTextMuted, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, modifier = Modifier.padding(horizontal = 4.dp))
                    val liveGatewayNames = remember(uiState.walletState.gateways, uiState.homeFeed?.gateways) {
                        val list = uiState.walletState.gateways.ifEmpty { uiState.homeFeed?.gateways.orEmpty() }
                        list.filter { !it.isBlocked }.joinToString("، ") { it.name }.ifBlank { "وسائل الدفع المفعّلة حالياً" }
                    }
                    Surface(shape = RoundedCornerShape(RaqRadius.xl), color = RaqCardSurface) {
                        Column {
                            AccountMenuTile(Icons.Filled.AccountBalanceWallet, "المحفظة وشحن الرصيد", liveGatewayNames, RaqGold) {
                                viewModel.openWalletScreen(true)
                            }
                            HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 16.dp))
                            AccountMenuTile(Icons.Filled.Edit, "تعديل البيانات الشخصية", "الاسم الكامل ورقم الهاتف", RaqCyan) {
                                viewModel.setEditProfileDialog(true)
                            }
                            HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 16.dp))
                            AccountMenuTile(Icons.Filled.VpnKey, "تغيير كلمة المرور", "تحديث كلمة مرور الحساب بأمان", RaqEmerald) {
                                viewModel.setChangePasswordDialog(true)
                            }
                            if (prof.isAdmin) {
                                HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 16.dp))
                                AccountMenuTile(Icons.Filled.AdminPanelSettings, "لوحة تحكم الإدارة", "إدارة الطلبات، المنتجات، والمحافظ", RaqGold) {
                                    viewModel.openAdminControlPanel()
                                }
                                HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 16.dp))
                                AccountMenuTile(Icons.Filled.PhotoCamera, "استوديو تصوير المنتجات", "عزل الخلفية ورفع الصور", RaqCyan) {
                                    viewModel.launchAdminCameraStudio()
                                }
                            }
                        }
                    }
                }
            }
        }

        // Apple Segmented Theme & Preferences Group
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("المظهر والإعدادات", color = RaqTextMuted, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, modifier = Modifier.padding(horizontal = 4.dp))

                // Sleek 2-Mode Segmented Control
                Surface(
                    shape = RoundedCornerShape(RaqRadius.xl),
                    color = RaqCardSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("مظهر التطبيق", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Surface(
                            shape = RoundedCornerShape(RaqRadius.pill),
                            color = RaqCardElevated,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                AppThemeMode.entries.forEach { mode ->
                                    val active = uiState.themeMode.equals(mode.key, ignoreCase = true)
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(RaqRadius.pill))
                                            .bounceClick { viewModel.setThemeMode(mode.key) },
                                        shape = RoundedCornerShape(RaqRadius.pill),
                                        color = if (active) RaqGold else Color.Transparent
                                    ) {
                                        Text(
                                            text = mode.labelAr,
                                            color = if (active) RaqOnPrimary else RaqTextSecondary,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(vertical = 10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Surface(shape = RoundedCornerShape(RaqRadius.xl), color = RaqCardSurface) {
                    Column {
                        AccountMenuTile(
                            icon = Icons.Filled.CurrencyExchange,
                            title = "العملة المفضلة (${uiState.preferredCurrency})",
                            subtitle = "التبديل بين الدولار ($) والليرة السورية (ل.س)",
                            accent = RaqGold
                        ) {
                            viewModel.toggleCurrency()
                        }
                        HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 16.dp))
                        AccountMenuTile(Icons.Filled.Notifications, "الإشعارات", "تحديثات الطلبات والعروض", RaqCyan) {
                            viewModel.setNotificationsScreen(true)
                        }
                        HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 16.dp))
                        AccountMenuTile(Icons.Filled.Chat, "الدردشة المباشرة مع الدعم", "تحدث مع فريق رقميات مباشرة", RaqEmerald) {
                            viewModel.openSupportChat()
                        }
                        HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 16.dp))
                        AccountMenuTile(Icons.Filled.SupportAgent, "تواصل معنا", uiState.legalPages.supportEmail, RaqGold) {
                            viewModel.setLegalDoc("contact")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text("السياسات والضمان", color = RaqTextMuted, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                Surface(shape = RoundedCornerShape(RaqRadius.xl), color = RaqCardSurface) {
                    Column {
                        AccountMenuTile(Icons.Filled.PrivacyTip, "سياسة الخصوصية", "ضوابط حماية بياناتك", RaqEmerald) {
                            viewModel.setLegalDoc("privacy")
                        }
                        HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 16.dp))
                        AccountMenuTile(Icons.Filled.Gavel, "الشروط والأحكام", "قواعد استخدام متجر رقميات", RaqCyan) {
                            viewModel.setLegalDoc("terms")
                        }
                        HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 16.dp))
                        AccountMenuTile(Icons.Filled.Assignment, "سياسة الاستبدال والاسترداد", "ضمان الطلبات واسترجاع الرصيد", RaqGold) {
                            viewModel.setLegalDoc("refund")
                        }
                    }
                }

                if (uiState.isAuthenticated) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(RaqRadius.pill))
                            .bounceClick { viewModel.logoutNative() },
                        shape = RoundedCornerShape(RaqRadius.pill),
                        color = RaqCoralRed.copy(alpha = 0.12f)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 15.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Logout, contentDescription = null, tint = RaqCoralRed, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("تسجيل الخروج", color = RaqCoralRed, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("تطبيق رقميات الرسمي • متجر الأجهزة التقنية", color = RaqTextMuted, fontSize = 11.5.sp)
                    Text("الإصدار ${com.raqamiyat.app.BuildConfig.VERSION_NAME}", color = RaqTextMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    if (uiState.showEditProfileDialog) {
        EditProfileDialog(prof = prof, isBusy = uiState.isAuthBusy, viewModel = viewModel)
    }
    if (uiState.showChangePasswordDialog) {
        ChangePasswordDialog(isBusy = uiState.isAuthBusy, viewModel = viewModel)
    }
}

@Composable
private fun StatCounterColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = RaqGoldBright, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
        Text(label, color = RaqTextSecondary, fontSize = 11.sp)
    }
}

@Composable
private fun AccountMenuTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, color = RaqTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
            Text(subtitle, color = RaqTextMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Filled.ChevronLeft, contentDescription = null, tint = RaqTextMuted, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun EditProfileDialog(
    prof: UserProfileModel,
    isBusy: Boolean,
    viewModel: RaqamiyatViewModel
) {
    var firstName by remember { mutableStateOf(prof.firstName) }
    var lastName by remember { mutableStateOf(prof.lastName) }
    var phone by remember { mutableStateOf(prof.phone) }

    AlertDialog(
        onDismissRequest = { viewModel.setEditProfileDialog(false) },
        containerColor = RaqDeepNavy,
        title = { Text("تعديل البيانات الشخصية", color = RaqTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = firstName, onValueChange = { firstName = it }, label = { Text("الاسم الأول") }, singleLine = true)
                OutlinedTextField(value = lastName, onValueChange = { lastName = it }, label = { Text("الكنية / الاسم الأخير") }, singleLine = true)
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = DigitNormalizer.phoneChars(it) },
                    label = { Text("رقم الهاتف") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { viewModel.updatePersonalProfile(firstName, lastName, phone) },
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary)
            ) {
                Text("حفظ التعديلات", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = { viewModel.setEditProfileDialog(false) }) { Text("إلغاء", color = RaqTextSecondary) }
        }
    )
}

@Composable
private fun ChangePasswordDialog(
    isBusy: Boolean,
    viewModel: RaqamiyatViewModel
) {
    var currentPw by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var confirmPw by remember { mutableStateOf("") }
    var showCurrentPw by remember { mutableStateOf(false) }
    var showNewPw by remember { mutableStateOf(false) }
    var showConfirmPw by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { viewModel.setChangePasswordDialog(false) },
        containerColor = RaqDeepNavy,
        title = { Text("تغيير كلمة المرور", color = RaqTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = currentPw,
                    onValueChange = { currentPw = it },
                    label = { Text("كلمة المرور الحالية") },
                    visualTransformation = if (showCurrentPw) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showCurrentPw = !showCurrentPw }) {
                            Icon(
                                imageVector = if (showCurrentPw) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = "إظهار أو إخفاء كلمة المرور",
                                tint = RaqTextSecondary
                            )
                        }
                    },
                    singleLine = true
                )
                OutlinedTextField(
                    value = newPw,
                    onValueChange = { newPw = it },
                    label = { Text("كلمة المرور الجديدة (8 خانات فأكثر)") },
                    visualTransformation = if (showNewPw) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showNewPw = !showNewPw }) {
                            Icon(
                                imageVector = if (showNewPw) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = "إظهار أو إخفاء كلمة المرور",
                                tint = RaqTextSecondary
                            )
                        }
                    },
                    singleLine = true
                )
                OutlinedTextField(
                    value = confirmPw,
                    onValueChange = { confirmPw = it },
                    label = { Text("تأكيد كلمة المرور الجديدة") },
                    visualTransformation = if (showConfirmPw) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showConfirmPw = !showConfirmPw }) {
                            Icon(
                                imageVector = if (showConfirmPw) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = "إظهار أو إخفاء كلمة المرور",
                                tint = RaqTextSecondary
                            )
                        }
                    },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { viewModel.changePasswordNative(currentPw, newPw, confirmPw) },
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary)
            ) {
                Text("تحديث كلمة المرور", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = { viewModel.setChangePasswordDialog(false) }) { Text("إلغاء", color = RaqTextSecondary) }
        }
    )
}

// ═══════════════════════════════════════════════════════════════════════════
// 4. NATIVE AUTHENTICATION (Login, Google SSO, Register, OTP, Forgot PW)
// ═══════════════════════════════════════════════════════════════════════════
@Composable
fun AuthFullScreen(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    val focusManager = LocalFocusManager.current
    val clipboardManager = LocalClipboardManager.current

    var mode by remember(uiState.authMode) { mutableStateOf(uiState.authMode) }
    var loginId by remember { mutableStateOf("") }
    var loginPw by remember { mutableStateOf("") }
    var showLoginPw by remember { mutableStateOf(false) }

    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var regEmail by remember { mutableStateOf("") }
    var regPhone by remember { mutableStateOf("") }
    var regPw by remember { mutableStateOf("") }
    var regConfirmPw by remember { mutableStateOf("") }
    var showRegPw by remember { mutableStateOf(false) }
    var showRegConfirmPw by remember { mutableStateOf(false) }

    var forgotEmail by remember { mutableStateOf("") }
    var otpCode by remember(uiState.pendingOtpState?.pendingUid) { mutableStateOf("") }

    var resetOtpCode by remember(uiState.pendingPasswordResetState?.pendingUid) { mutableStateOf("") }
    var resetNewPw by remember(uiState.pendingPasswordResetState?.pendingUid) { mutableStateOf("") }
    var resetConfirmPw by remember(uiState.pendingPasswordResetState?.pendingUid) { mutableStateOf("") }
    var showResetNewPw by remember { mutableStateOf(false) }
    var showResetConfirmPw by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    val resetState = uiState.pendingPasswordResetState
    val otpState = uiState.pendingOtpState

    LaunchedEffect(resetState?.pendingUid, otpState?.pendingUid) {
        scrollState.scrollTo(0)
    }

    ClipboardResumeOtpDetector(
        active = otpState != null,
        currentCode = otpCode
    ) { detected ->
        otpCode = detected
        viewModel.showToast("تم التقاط رمز التحقق من البريد تلقائياً ✓")
    }
    ClipboardResumeOtpDetector(
        active = resetState != null,
        currentCode = resetOtpCode
    ) { detected ->
        resetOtpCode = detected
        viewModel.showToast("تم التقاط رمز الاستعادة من البريد تلقائياً ✓")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian)
            .imePadding()
            .verticalScroll(scrollState)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RaqamiyatBrandLogo(compact = true)
            IconButton(
                onClick = {
                    runCatching { focusManager.clearFocus() }
                    viewModel.closeAuthScreen()
                }
            ) {
                Icon(Icons.Filled.Close, contentDescription = "إغلاق", tint = RaqTextPrimary)
            }
        }

        // Clean mutually-exclusive branching (NO return@Column inside inline Column)
        when {
            resetState != null -> key("auth_reset_${resetState.pendingUid}") {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = RaqCardSurface,
                border = BorderStroke(1.2.dp, RaqCyan)
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(RaqCyan.copy(alpha = 0.16f))
                                .border(1.dp, RaqCyan.copy(alpha = 0.45f), RoundedCornerShape(13.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.LockReset, contentDescription = null, tint = RaqCyan)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "تعيين كلمة مرور جديدة",
                                style = MaterialTheme.typography.titleLarge,
                                color = RaqTextPrimary,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = resetState.email,
                                color = RaqCyan,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = RaqDeepNavy,
                        border = BorderStroke(1.dp, RaqCyan.copy(alpha = 0.3f))
                    ) {
                        Text(
                            text = resetState.infoMessage,
                            color = RaqTextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }

                    SegmentedOtpBoxes(code = resetOtpCode, length = 6, accent = RaqCyan)

                    OutlinedTextField(
                        value = resetOtpCode,
                        onValueChange = { resetOtpCode = DigitNormalizer.digitsOnly(it, 6) },
                        label = { Text("رمز الاستعادة المرسل لبريدك (6 أرقام)") },
                        leadingIcon = { Icon(Icons.Filled.Pin, contentDescription = null, tint = RaqCyan) },
                        trailingIcon = {
                            TextButton(
                                onClick = {
                                    val clip = clipboardManager.getText()?.text.orEmpty()
                                    val pasted = DigitNormalizer.digitsOnly(clip, 6)
                                    if (pasted.isNotEmpty()) resetOtpCode = pasted
                                }
                            ) {
                                Text("لصق", color = RaqCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = resetNewPw,
                        onValueChange = { resetNewPw = it },
                        label = { Text("كلمة المرور الجديدة (8 خانات فأكثر)") },
                        leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = RaqGold) },
                        trailingIcon = {
                            IconButton(onClick = { showResetNewPw = !showResetNewPw }) {
                                Icon(
                                    imageVector = if (showResetNewPw) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = "إظهار أو إخفاء كلمة المرور",
                                    tint = RaqTextSecondary
                                )
                            }
                        },
                        visualTransformation = if (showResetNewPw) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = resetConfirmPw,
                        onValueChange = { resetConfirmPw = it },
                        label = { Text("تأكيد كلمة المرور الجديدة") },
                        leadingIcon = { Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = RaqGold) },
                        trailingIcon = {
                            IconButton(onClick = { showResetConfirmPw = !showResetConfirmPw }) {
                                Icon(
                                    imageVector = if (showResetConfirmPw) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = "إظهار أو إخفاء كلمة المرور",
                                    tint = RaqTextSecondary
                                )
                            }
                        },
                        visualTransformation = if (showResetConfirmPw) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.confirmPasswordReset(resetOtpCode, resetNewPw, resetConfirmPw)
                        },
                        enabled = !uiState.isAuthBusy,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) {
                        Text(
                            text = if (uiState.isAuthBusy) "جاري التحقق وتحديث كلمة المرور..." else "تأكيد الرمز وحفظ كلمة المرور",
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { viewModel.resendPasswordResetOtp() },
                            enabled = !uiState.isAuthBusy
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, tint = RaqCyan, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("إعادة إرسال الرمز", color = RaqCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        TextButton(
                            onClick = {
                                focusManager.clearFocus()
                                viewModel.cancelPasswordResetOtp()
                            },
                            enabled = !uiState.isAuthBusy
                        ) {
                            Text("تغيير البريد الإلكتروني", color = RaqTextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
            }

            otpState != null -> key("auth_otp_${otpState.pendingUid}") {
            val isLoginOtp = otpState.purpose.equals("login", ignoreCase = true)
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = RaqCardSurface,
                border = BorderStroke(1.2.dp, RaqEmerald)
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(RaqEmerald.copy(alpha = 0.16f))
                                .border(1.dp, RaqEmerald.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.MarkEmailRead, contentDescription = null, tint = RaqEmerald)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isLoginOtp) "تأكيد الدخول برمز التحقق" else "تفعيل حسابك برمز التحقق (OTP)",
                                style = MaterialTheme.typography.titleLarge,
                                color = RaqTextPrimary,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = otpState.email,
                                color = RaqGoldBright,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = RaqDeepNavy,
                        border = BorderStroke(1.dp, RaqEmerald.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = otpState.infoMessage,
                            color = RaqTextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }

                    SegmentedOtpBoxes(code = otpCode, length = 6, accent = RaqEmerald)

                    OutlinedTextField(
                        value = otpCode,
                        onValueChange = { otpCode = DigitNormalizer.digitsOnly(it, 6) },
                        label = { Text("رمز التحقق المكون من 6 أرقام") },
                        placeholder = { Text("000000") },
                        leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null, tint = RaqGold) },
                        trailingIcon = {
                            TextButton(
                                onClick = {
                                    val clip = clipboardManager.getText()?.text.orEmpty()
                                    val pasted = DigitNormalizer.digitsOnly(clip, 6)
                                    if (pasted.isNotEmpty()) otpCode = pasted
                                }
                            ) {
                                Text("لصق", color = RaqCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.verifyEmailOtp(otpCode)
                        },
                        enabled = !uiState.isAuthBusy,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) {
                        Text(
                            text = if (uiState.isAuthBusy) "جاري التحقق من الرمز..." else "تأكيد الرمز وتفعيل الحساب",
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { viewModel.resendEmailOtp() },
                            enabled = !uiState.isAuthBusy
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, tint = RaqCyan, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("إعادة إرسال الرمز", color = RaqCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        TextButton(
                            onClick = {
                                focusManager.clearFocus()
                                viewModel.cancelEmailOtp()
                            },
                            enabled = !uiState.isAuthBusy
                        ) {
                            Text("رجوع لتعديل البيانات", color = RaqTextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
            }

            else -> key("auth_form_$mode") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // 3. Clean Full-Width 2-Tab Mode Switcher (Login | Register)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = RaqDeepNavy,
            border = BorderStroke(1.dp, RaqBorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(5.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val isLoginTab = mode == "login"
                val isRegisterTab = mode == "register"
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            focusManager.clearFocus()
                            mode = "login"
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isLoginTab) RaqGold else Color.Transparent
                ) {
                    Text(
                        text = "تسجيل الدخول",
                        color = if (isLoginTab) RaqObsidian else RaqTextSecondary,
                        fontWeight = if (isLoginTab) FontWeight.ExtraBold else FontWeight.SemiBold,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 11.dp)
                    )
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            focusManager.clearFocus()
                            mode = "register"
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isRegisterTab) RaqGold else Color.Transparent
                ) {
                    Text(
                        text = "إنشاء حساب جديد",
                        color = if (isRegisterTab) RaqObsidian else RaqTextSecondary,
                        fontWeight = if (isRegisterTab) FontWeight.ExtraBold else FontWeight.SemiBold,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 11.dp)
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = RaqCardSurface,
            border = BorderStroke(1.dp, RaqBorderSubtle)
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (mode) {
                    "login" -> {
                        Text("مرحباً بعودتك إلى رقميات", style = MaterialTheme.typography.headlineMedium, color = RaqTextPrimary)
                        OutlinedTextField(
                            value = loginId,
                            onValueChange = { loginId = it },
                            label = { Text("البريد الإلكتروني أو اسم المستخدم") },
                            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null, tint = RaqGold) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = loginPw,
                            onValueChange = { loginPw = it },
                            label = { Text("كلمة المرور") },
                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = RaqGold) },
                            trailingIcon = {
                                IconButton(onClick = { showLoginPw = !showLoginPw }) {
                                    Icon(
                                        imageVector = if (showLoginPw) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = "إظهار أو إخفاء كلمة المرور",
                                        tint = RaqTextSecondary
                                    )
                                }
                            },
                            visualTransformation = if (showLoginPw) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = {
                                    focusManager.clearFocus()
                                    if (forgotEmail.isBlank() && loginId.contains("@")) {
                                        forgotEmail = loginId.trim()
                                    }
                                    mode = "forgot"
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Filled.LockReset, contentDescription = null, tint = RaqCyan, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "نسيت كلمة المرور؟ استعادة فورية",
                                    color = RaqCyan,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                viewModel.loginNative(loginId, loginPw)
                            },
                            enabled = !uiState.isAuthBusy,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            Text(if (uiState.isAuthBusy) "جاري تسجيل الدخول..." else "تسجيل الدخول الآن", fontWeight = FontWeight.ExtraBold)
                        }

                        HorizontalDivider(color = RaqBorderSubtle, modifier = Modifier.padding(vertical = 4.dp))

                        OutlinedButton(
                            onClick = {
                                focusManager.clearFocus()
                                viewModel.launchGoogleLogin()
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, RaqCyan),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Icon(Icons.Filled.AccountCircle, contentDescription = null, tint = RaqCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("المتابعة السريعة عبر حساب Google", color = RaqTextPrimary, fontWeight = FontWeight.Bold)
                        }
                    }

                    "register" -> {
                        Text("إنشاء حساب جديد في رقميات", style = MaterialTheme.typography.headlineMedium, color = RaqTextPrimary)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = RaqDeepNavy,
                            border = BorderStroke(1.dp, RaqEmerald.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "سيصلك رمز تحقق (OTP) من 6 أرقام إلى بريدك الإلكتروني لتفعيل حسابك بأمان.",
                                    color = RaqTextSecondary,
                                    fontSize = 11.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = firstName,
                                onValueChange = { firstName = it },
                                label = { Text("الاسم الأول *") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = lastName,
                                onValueChange = { lastName = it },
                                label = { Text("الكنية (اختياري)") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = regEmail,
                            onValueChange = { regEmail = it },
                            label = { Text("البريد الإلكتروني *") },
                            leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null, tint = RaqGold) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = regPhone,
                            onValueChange = { regPhone = DigitNormalizer.phoneChars(it) },
                            label = { Text("رقم الهاتف (اختياري)") },
                            leadingIcon = { Icon(Icons.Filled.PhoneAndroid, contentDescription = null, tint = RaqCyan) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = regPw,
                            onValueChange = { regPw = it },
                            label = { Text("كلمة المرور (8 خانات على الأقل) *") },
                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = RaqGold) },
                            trailingIcon = {
                                IconButton(onClick = { showRegPw = !showRegPw }) {
                                    Icon(
                                        imageVector = if (showRegPw) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = "إظهار أو إخفاء كلمة المرور",
                                        tint = RaqTextSecondary
                                    )
                                }
                            },
                            visualTransformation = if (showRegPw) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = regConfirmPw,
                            onValueChange = { regConfirmPw = it },
                            label = { Text("تأكيد كلمة المرور *") },
                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = RaqGold) },
                            trailingIcon = {
                                IconButton(onClick = { showRegConfirmPw = !showRegConfirmPw }) {
                                    Icon(
                                        imageVector = if (showRegConfirmPw) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = "إظهار أو إخفاء كلمة المرور",
                                        tint = RaqTextSecondary
                                    )
                                }
                            },
                            visualTransformation = if (showRegConfirmPw) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                viewModel.registerNative(firstName, lastName, regEmail, regPhone, regPw, regConfirmPw)
                            },
                            enabled = !uiState.isAuthBusy,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            Text(
                                text = if (uiState.isAuthBusy) "جاري إنشاء الحساب وإرسال الرمز..." else "إنشاء الحساب وإرسال رمز التحقق",
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        HorizontalDivider(color = RaqBorderSubtle, modifier = Modifier.padding(vertical = 4.dp))

                        OutlinedButton(
                            onClick = {
                                focusManager.clearFocus()
                                viewModel.launchGoogleLogin()
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, RaqCyan),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Icon(Icons.Filled.AccountCircle, contentDescription = null, tint = RaqCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("التسجيل السريع عبر حساب Google", color = RaqTextPrimary, fontWeight = FontWeight.Bold)
                        }
                    }

                    else -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("استعادة كلمة المرور", style = MaterialTheme.typography.headlineMedium, color = RaqTextPrimary)
                            TextButton(
                                onClick = {
                                    focusManager.clearFocus()
                                    mode = "login"
                                }
                            ) {
                                Text("رجوع للدخول", color = RaqGold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                        Text(
                            text = "أدخل بريدك الإلكتروني المسجل وسنرسل لك فوراً رمز استعادة مكوناً من 6 أرقام لتعيين كلمة مرور جديدة من داخل التطبيق مباشرة.",
                            color = RaqTextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 20.sp
                        )
                        OutlinedTextField(
                            value = forgotEmail,
                            onValueChange = { forgotEmail = it },
                            label = { Text("البريد الإلكتروني المسجل") },
                            leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null, tint = RaqCyan) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                runCatching { focusManager.clearFocus() }
                                viewModel.requestPasswordReset(forgotEmail)
                            },
                            enabled = !uiState.isAuthBusy,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = RaqCyan, contentColor = RaqOnPrimary),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            Text(
                                text = if (uiState.isAuthBusy) "جاري إرسال رمز الاستعادة..." else "إرسال رمز الاستعادة (6 أرقام)",
                                fontWeight = FontWeight.ExtraBold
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
}

// ═══════════════════════════════════════════════════════════════════════════
// 5. NOTIFICATIONS CENTER, LEGAL PAGES & MINIMAL HOSTED PAYMENT WEBVIEW
// ═══════════════════════════════════════════════════════════════════════════
@Composable
fun NotificationsCenterScreen(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    Column(modifier = Modifier.fillMaxSize().background(RaqObsidian)) {
        Surface(color = RaqDeepNavy, border = BorderStroke(1.dp, RaqBorderSubtle)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.setNotificationsScreen(false) }) {
                    Icon(Icons.Filled.ArrowForward, contentDescription = "رجوع", tint = RaqTextPrimary)
                }
                Text("الإشعارات والتنبيهات 🔔", style = MaterialTheme.typography.titleLarge, color = RaqTextPrimary)
            }
        }

        if (uiState.notifications.isEmpty()) {
            EmptyStateBox(
                icon = Icons.Filled.NotificationsNone,
                title = "لا توجد إشعارات جديدة",
                subtitle = "ستظهر هنا تنبيهات الطلبات والشحن والعروض الترويجية فور وصولها."
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(uiState.notifications, key = { it.id }) { n ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { viewModel.openNotificationTarget(n) },
                        shape = RoundedCornerShape(16.dp),
                        color = RaqCardSurface,
                        border = BorderStroke(1.dp, RaqBorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = RaqGold)
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(n.title, color = RaqTextPrimary, fontWeight = FontWeight.Bold)
                                Text(n.body, color = RaqTextSecondary, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LegalDocumentScreen(
    docType: String,
    legal: LegalPagesModel,
    onClose: () -> Unit
) {
    val (title, content) = when (docType) {
        "privacy" -> "سياسة الخصوصية وحماية البيانات" to legal.privacyPolicy
        "terms" -> "الشروط والأحكام" to legal.termsOfService
        "refund" -> "سياسة الاسترجاع واسترداد الأموال" to legal.refundPolicy
        else -> "تواصل معنا والدعم الرسمي" to (
            "متجر رقميات الرسمي (Raqamiyat)\n\n" +
            "الموقع الإلكتروني الرسمي: ${legal.officialUrl}\n" +
            "البريد الإلكتروني للدعم الفني: ${legal.supportEmail}\n\n" +
            "يعمل فريق دعم رقميات على مدار الساعة لمساعدتك في كافة الاستفسارات المتعلقة بالأجهزة التقنية والطلبات وبوابات الدفع."
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(RaqObsidian)) {
        Surface(color = RaqDeepNavy, border = BorderStroke(1.dp, RaqBorderSubtle)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.ArrowForward, contentDescription = "رجوع", tint = RaqTextPrimary)
                }
                Text(title, style = MaterialTheme.typography.titleLarge, color = RaqTextPrimary)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = RaqCardSurface,
                border = BorderStroke(1.dp, RaqBorderSubtle)
            ) {
                Text(
                    text = content,
                    color = RaqTextPrimary,
                    lineHeight = 26.sp,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(18.dp)
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun FallbackHostedWebScreen(
    url: String,
    title: String,
    onClose: () -> Unit,
    onLaunchExternalScheme: (String) -> Unit
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            try {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
            } catch (_: Throwable) {
            }
            webViewRef = null
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(RaqObsidian)) {
        Surface(color = RaqDeepNavy, border = BorderStroke(1.dp, RaqBorderSubtle)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Filled.Close, contentDescription = "إغلاق", tint = RaqTextPrimary)
                    }
                    Text(title, style = MaterialTheme.typography.titleMedium, color = RaqTextPrimary)
                }
                StatusChipBadge("اتصال مشفر 🔒", RaqEmerald)
            }
        }

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    webViewRef = this
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.setSupportMultipleWindows(false)
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val target = request?.url?.toString().orEmpty()
                            val lower = target.lowercase()
                            if (lower.startsWith("file:") || lower.startsWith("content:") || lower.startsWith("javascript:")) {
                                return true
                            }
                            if (lower.startsWith("shamcash://") || lower.startsWith("intent://") || lower.startsWith("raqamiyat://")) {
                                onLaunchExternalScheme(target)
                                return true
                            }
                            if (
                                target.contains("/payments/status") ||
                                target.contains("/dashboard/orders") ||
                                target.contains("/dashboard/deposits") ||
                                target.contains("/dashboard/wallet")
                            ) {
                                onClose()
                                return true
                            }
                            return false
                        }
                    }
                    val safeInitialUrl = url.trim()
                    if (safeInitialUrl.startsWith("https://", ignoreCase = true)) {
                        loadUrl(safeInitialUrl)
                    }
                }
            }
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// 6. NATIVE LIVE SUPPORT CHAT SCREEN (Apple iMessage Style — Synced with Web)
// ═══════════════════════════════════════════════════════════════════════════
@Composable
fun LiveSupportChatScreen(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    var draft by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(4500)
            viewModel.refreshSupportChat(silent = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian)
            .imePadding()
    ) {
        // Header Bar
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
                            .bounceClick { viewModel.closeSupportChat() },
                        shape = CircleShape,
                        color = RaqCardSurface
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.ArrowForward, contentDescription = "رجوع", tint = RaqTextPrimary, modifier = Modifier.size(19.dp))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(RaqEmerald.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.SupportAgent, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text("دعم رقميات المباشر", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            PulsingLiveDot(color = RaqEmerald, size = 5.dp)
                            Text("متصل الآن • نرد خلال دقائق", color = RaqEmerald, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                Surface(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .bounceClick { viewModel.refreshSupportChat(silent = false) },
                    shape = CircleShape,
                    color = RaqCardSurface
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Refresh, contentDescription = "تحديث", tint = RaqGold, modifier = Modifier.size(19.dp))
                    }
                }
            }
            HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.5f), thickness = 0.5.dp)
        }

        // Chat Messages List
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (uiState.supportMessages.isEmpty() && uiState.isSupportChatBusy) {
                item {
                    ShimmerBox(modifier = Modifier.fillMaxWidth(0.75f).height(56.dp), cornerRadius = 20.dp)
                }
            }
            items(uiState.supportMessages, key = { it.id }) { msg ->
                val isIncoming = msg.isStaff
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isIncoming) Arrangement.Start else Arrangement.End
                ) {
                    Surface(
                        shape = RoundedCornerShape(
                            topStart = 20.dp,
                            topEnd = 20.dp,
                            bottomStart = if (isIncoming) 6.dp else 20.dp,
                            bottomEnd = if (isIncoming) 20.dp else 6.dp
                        ),
                        color = if (isIncoming) RaqCardSurface else RaqGold,
                        modifier = Modifier.widthIn(max = 290.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isIncoming && msg.senderName.isNotBlank()) {
                                Text(msg.senderName, color = RaqEmerald, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = msg.text,
                                color = if (isIncoming) RaqTextPrimary else Color.White,
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            )
                            if (msg.createdAt.isNotBlank()) {
                                Text(
                                    text = msg.createdAt,
                                    color = if (isIncoming) RaqTextMuted else Color.White.copy(alpha = 0.75f),
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // Composer Bar
        Surface(color = RaqDeepNavy) {
            if (!uiState.isAuthenticated) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    Button(
                        onClick = { viewModel.openAuthScreen("login") },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("سجّل دخولك لبدء الدردشة المباشرة", fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text("اكتب رسالتك لفريق الدعم...") },
                        maxLines = 3,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.weight(1f)
                    )
                    FilledIconButton(
                        onClick = {
                            if (draft.isNotBlank()) {
                                val toSend = draft
                                draft = ""
                                runCatching { focusManager.clearFocus() }
                                viewModel.sendSupportMessage(toSend)
                            }
                        },
                        enabled = !uiState.isSupportChatBusy && draft.isNotBlank(),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = RaqGold,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Filled.Send, contentDescription = "إرسال", modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}
