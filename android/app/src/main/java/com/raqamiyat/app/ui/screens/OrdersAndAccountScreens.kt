package com.raqamiyat.app.ui.screens

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
        SectionHeaderRow(
            title = "طلباتي وخزنة الأكواد",
            subtitle = "اضغط على أي طلب لعرض الأكواد والتفاصيل الكاملة",
            actionLabel = "تحديث",
            onActionClick = { viewModel.refreshOrders() }
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = statusFilter == "all",
                    onClick = { statusFilter = "all" },
                    label = { Text("كل الطلبات (${uiState.orders.size})") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = RaqGold, selectedLabelColor = RaqObsidian)
                )
            }
            item {
                FilterChip(
                    selected = statusFilter == "completed",
                    onClick = { statusFilter = "completed" },
                    label = { Text("المكتملة ✅") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = RaqEmerald, selectedLabelColor = RaqObsidian)
                )
            }
            item {
                FilterChip(
                    selected = statusFilter == "processing",
                    onClick = { statusFilter = "processing" },
                    label = { Text("قيد المعالجة / الانتظار ⏳") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = RaqCyan, selectedLabelColor = RaqObsidian)
                )
            }
        }

        if (uiState.isOrdersLoading && uiState.orders.isEmpty()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(4) { ShimmerBox(modifier = Modifier.fillMaxWidth().height(104.dp), cornerRadius = 18.dp) }
            }
        } else if (filteredOrders.isEmpty()) {
            EmptyStateBox(
                icon = Icons.Filled.ReceiptLong,
                title = "لا توجد طلبات حتى الآن",
                subtitle = "ابدأ بتصفح متجر رقميات وستظهر جميع طلباتك وأكوادك الفورية هنا.",
                actionText = "تصفح المتجر",
                onAction = { viewModel.selectTab(BottomNavTab.HOME) }
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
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
                    color = Color(0xFF0B251E),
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
                        color = Color(0xFF0A231C),
                        border = BorderStroke(1.5.dp, RaqEmerald)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.VpnKey, contentDescription = null, tint = RaqEmerald)
                                Text("الأكواد الرقمية المسلمة (اضغط للنسخ)", color = RaqEmerald, fontWeight = FontWeight.ExtraBold)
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
                            color = Color(0xFF2B210B),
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
                    colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqObsidian)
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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!uiState.isAuthenticated) {
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = RaqCardSurface,
                    border = BorderStroke(1.dp, RaqGold.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RaqamiyatBrandLogo()
                        Text(
                            text = "سجّل دخولك للوصول إلى محفظتك، متابعة طلباتك، المفضلة، وكوبونات الخصم الحصرية.",
                            color = RaqTextSecondary,
                            fontSize = 13.sp
                        )
                        Button(
                            onClick = { viewModel.openAuthScreen("login") },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqObsidian),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Text("تسجيل الدخول", fontWeight = FontWeight.ExtraBold)
                        }
                        OutlinedButton(
                            onClick = { viewModel.openAuthScreen("register") },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, RaqCyan),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("إنشاء حساب جديد في رقميات", color = RaqCyan, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            // Luxury VIP Authenticated Profile Header Card with Metallic Shimmer
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(
                        width = 1.4.dp,
                        brush = Brush.linearGradient(
                            listOf(RaqGoldBright.copy(alpha = 0.7f), RaqCyan.copy(alpha = 0.4f), RaqGold.copy(alpha = 0.5f))
                        )
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF241A07), Color(0xFF121C34), Color(0xFF0A1224))
                                )
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .size(150.dp)
                                .align(Alignment.TopEnd)
                                .background(
                                    Brush.radialGradient(
                                        listOf(RaqGold.copy(alpha = 0.2f), Color.Transparent)
                                    )
                                )
                        )
                        GoldShimmerSweep(modifier = Modifier.matchParentSize(), alpha = 0.1f)

                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape)
                                        .background(Brush.linearGradient(listOf(RaqGoldBright, RaqGold, RaqGoldDeep)))
                                        .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = prof.fullName.firstOrNull()?.uppercase() ?: "R",
                                        color = RaqObsidian,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 26.sp
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(prof.fullName.ifBlank { prof.username }, style = MaterialTheme.typography.titleLarge, color = RaqTextPrimary)
                                    Text(prof.email, color = RaqTextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(
                                        modifier = Modifier.padding(top = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        StatusChipBadge("UID: ${prof.uid}", RaqCyan)
                                        StatusChipBadge(prof.tierAr, RaqGold)
                                        if (prof.emailVerified) StatusChipBadge("موثق ✓", RaqEmerald)
                                    }
                                }
                            }

                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                            // Interactive 3-Column Live Stats Bar
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .bounceClick { viewModel.openWalletScreen(true) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = RaqObsidian.copy(alpha = 0.55f),
                                    border = BorderStroke(1.dp, RaqGold.copy(alpha = 0.35f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        AnimatedBalanceText(
                                            amountUsd = uiState.walletState.balanceUsd,
                                            preferredCurrency = uiState.preferredCurrency,
                                            sypRate = uiState.sypRate,
                                            color = RaqGoldBright,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Text("رصيد المحفظة", color = RaqTextSecondary, fontSize = 10.sp)
                                    }
                                }
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .bounceClick { viewModel.selectTab(BottomNavTab.ORDERS) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = RaqObsidian.copy(alpha = 0.55f),
                                    border = BorderStroke(1.dp, RaqCyan.copy(alpha = 0.3f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(prof.ordersTotal.toString(), color = RaqCyan, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                        Text("إجمالي الطلبات", color = RaqTextSecondary, fontSize = 10.sp)
                                    }
                                }
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .bounceClick { viewModel.openSearchWithFilter("favorites") },
                                    shape = RoundedCornerShape(14.dp),
                                    color = RaqObsidian.copy(alpha = 0.55f),
                                    border = BorderStroke(1.dp, RaqCoralRed.copy(alpha = 0.3f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(uiState.favoriteIds.size.toString(), color = RaqCoralRed, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                        Text("المفضلة", color = RaqTextSecondary, fontSize = 10.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Account Actions Group
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("إدارة الحساب والمحفظة", style = MaterialTheme.typography.titleMedium, color = RaqGold)
                    val liveGatewayNames = remember(uiState.walletState.gateways, uiState.homeFeed?.gateways) {
                        val list = uiState.walletState.gateways.ifEmpty { uiState.homeFeed?.gateways.orEmpty() }
                        list.filter { !it.isBlocked }.joinToString("، ") { it.name }.ifBlank { "وسائل الدفع المفعّلة حالياً في الموقع" }
                    }
                    AccountMenuTile(Icons.Filled.AccountBalanceWallet, "المحفظة وشحن الرصيد", liveGatewayNames, RaqGold) {
                        viewModel.openWalletScreen(true)
                    }
                    AccountMenuTile(Icons.Filled.Edit, "تعديل البيانات الشخصية", "الاسم الكامل ورقم الهاتف", RaqCyan) {
                        viewModel.setEditProfileDialog(true)
                    }
                    AccountMenuTile(Icons.Filled.VpnKey, "تغيير كلمة المرور", "تحديث كلمة مرور الحساب بأمان", RaqEmerald) {
                        viewModel.setChangePasswordDialog(true)
                    }
                    if (prof.isAdmin) {
                        AccountMenuTile(Icons.Filled.AdminPanelSettings, "لوحة تحكم الإدارة", "إدارة الطلبات، المنتجات، المحافظ، والمستخدمين", RaqGoldBright) {
                            viewModel.openAdminControlPanel()
                        }
                        AccountMenuTile(Icons.Filled.PhotoCamera, "استوديو تصوير المنتجات بالذكاء الاصطناعي", "عزل الخلفية ورفع صور المنتجات فوراً", RaqCyan) {
                            viewModel.launchAdminCameraStudio()
                        }
                    }
                }
            }
        }

        // App Preferences & Legal Pages
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("الإعدادات والسياسات القانونية", style = MaterialTheme.typography.titleMedium, color = RaqGold)
                AccountMenuTile(
                    icon = Icons.Filled.CurrencyExchange,
                    title = "عملة العرض المفضلة (${uiState.preferredCurrency})",
                    subtitle = "اضغط للتبديل الفوري بين الدولار ($) والليرة السورية (ل.س)",
                    accent = RaqGold
                ) {
                    viewModel.toggleCurrency()
                }
                AccountMenuTile(Icons.Filled.Notifications, "مركز الإشعارات والتنبيهات", "تنبيهات الطلبات والعروض الجديدة", RaqCyan) {
                    viewModel.setNotificationsScreen(true)
                }
                AccountMenuTile(Icons.Filled.AutoAwesome, "جولة الترحيب التعريفية", "إعادة عرض شاشة الترحيب ومزايا التطبيق", RaqGoldBright) {
                    viewModel.reopenOnboardingGuide()
                }
                AccountMenuTile(Icons.Filled.PrivacyTip, "سياسة الخصوصية وحماية البيانات", "ضوابط التشفير وحماية معلومات المستخدمين", RaqEmerald) {
                    viewModel.setLegalDoc("privacy")
                }
                AccountMenuTile(Icons.Filled.Gavel, "الشروط والأحكام", "القواعد المنظمة لاستخدام متجر رقميات", RaqCyan) {
                    viewModel.setLegalDoc("terms")
                }
                AccountMenuTile(Icons.Filled.Assignment, "سياسة الاستبدال واسترداد الأموال", "آلية ضمان الطلبات واسترجاع الرصيد", RaqGold) {
                    viewModel.setLegalDoc("refund")
                }
                AccountMenuTile(Icons.Filled.SupportAgent, "تواصل معنا والدعم الفني", uiState.legalPages.supportEmail, RaqEmerald) {
                    viewModel.setLegalDoc("contact")
                }

                if (uiState.isAuthenticated) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { viewModel.logoutNative() },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, RaqCoralRed),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Icon(Icons.Filled.Logout, contentDescription = null, tint = RaqCoralRed)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("تسجيل الخروج من الحساب", color = RaqCoralRed, fontWeight = FontWeight.ExtraBold)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = RaqCardSurface.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, RaqBorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PulsingLiveDot(color = if (uiState.isOnline) RaqEmerald else RaqCoralRed, size = 7.dp)
                            Column {
                                Text("تطبيق رقميات الرسمي", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("متجر الإلكترونيات والتقنية", color = RaqTextSecondary, fontSize = 11.sp)
                            }
                        }
                        StatusChipBadge("الإصدار 1.0.0", RaqGoldBright)
                    }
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
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .bounceClick(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = RaqCardSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.22f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(
                        Brush.radialGradient(
                            listOf(accent.copy(alpha = 0.28f), accent.copy(alpha = 0.08f))
                        )
                    )
                    .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(21.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(subtitle, color = RaqTextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.ChevronLeft, contentDescription = null, tint = accent.copy(alpha = 0.75f))
        }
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
                    onValueChange = { phone = it },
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
                colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqObsidian)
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
                colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqObsidian)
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
    var otpCode by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RaqamiyatBrandLogo(compact = true)
            IconButton(onClick = { viewModel.closeAuthScreen() }) {
                Icon(Icons.Filled.Close, contentDescription = "إغلاق", tint = RaqTextPrimary)
            }
        }

        val otpState = uiState.pendingOtpState
        if (otpState != null) {
            // Email OTP Verification Screen
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = RaqCardSurface,
                border = BorderStroke(1.dp, RaqCyan)
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("التحقق من البريد الإلكتروني 🔐", style = MaterialTheme.typography.headlineMedium, color = RaqTextPrimary)
                    Text(otpState.infoMessage, color = RaqTextSecondary, fontSize = 13.sp)
                    OutlinedTextField(
                        value = otpCode,
                        onValueChange = { otpCode = it.filter { ch -> ch.isDigit() } },
                        label = { Text("رمز التحقق المرسل لبريدك") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { viewModel.verifyEmailOtp(otpCode) },
                        enabled = !uiState.isAuthBusy,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqObsidian),
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) {
                        Text(if (uiState.isAuthBusy) "جاري التحقق..." else "تأكيد وتفعيل الحساب", fontWeight = FontWeight.ExtraBold)
                    }
                    TextButton(
                        onClick = { viewModel.resendEmailOtp() },
                        enabled = !uiState.isAuthBusy,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text("إعادة إرسال الرمز إلى ${otpState.email}", color = RaqCyan)
                    }
                }
            }
            return@Column
        }

        // Mode Switcher Tabs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = mode == "login",
                onClick = { mode = "login" },
                label = { Text("تسجيل الدخول") },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = RaqGold, selectedLabelColor = RaqObsidian)
            )
            FilterChip(
                selected = mode == "register",
                onClick = { mode = "register" },
                label = { Text("إنشاء حساب جديد") },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = RaqGold, selectedLabelColor = RaqObsidian)
            )
            FilterChip(
                selected = mode == "forgot",
                onClick = { mode = "forgot" },
                label = { Text("نسيت كلمة المرور") },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = RaqCyan, selectedLabelColor = RaqObsidian)
            )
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
                        Button(
                            onClick = { viewModel.loginNative(loginId, loginPw) },
                            enabled = !uiState.isAuthBusy,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqObsidian),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            Text(if (uiState.isAuthBusy) "جاري تسجيل الدخول..." else "تسجيل الدخول الآن", fontWeight = FontWeight.ExtraBold)
                        }

                        HorizontalDivider(color = RaqBorderSubtle, modifier = Modifier.padding(vertical = 4.dp))

                        OutlinedButton(
                            onClick = { viewModel.launchGoogleLogin() },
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
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = regPhone,
                            onValueChange = { regPhone = it },
                            label = { Text("رقم الهاتف (اختياري)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = regPw,
                            onValueChange = { regPw = it },
                            label = { Text("كلمة المرور (8 خانات على الأقل) *") },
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
                            onClick = { viewModel.registerNative(firstName, lastName, regEmail, regPhone, regPw, regConfirmPw) },
                            enabled = !uiState.isAuthBusy,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqObsidian),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            Text(if (uiState.isAuthBusy) "جاري إنشاء الحساب..." else "إنشاء الحساب وتفعيله", fontWeight = FontWeight.ExtraBold)
                        }
                    }

                    else -> {
                        Text("استعادة كلمة المرور", style = MaterialTheme.typography.headlineMedium, color = RaqTextPrimary)
                        Text("أدخل بريدك الإلكتروني المسجل وسنرسل لك رابطاً آمناً لتعيين كلمة مرور جديدة.", color = RaqTextSecondary, fontSize = 13.sp)
                        OutlinedTextField(
                            value = forgotEmail,
                            onValueChange = { forgotEmail = it },
                            label = { Text("البريد الإلكتروني") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { viewModel.requestPasswordReset(forgotEmail) },
                            enabled = !uiState.isAuthBusy,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = RaqCyan, contentColor = RaqObsidian),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            Text(if (uiState.isAuthBusy) "جاري الإرسال..." else "إرسال رابط الاستعادة", fontWeight = FontWeight.ExtraBold)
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
                subtitle = "ستظهر هنا تنبيهات الطلبات والأكواد والعروض الترويجية فور وصولها."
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
            "يعمل فريق دعم رقميات على مدار الساعة لمساعدتك في كافة الاستفسارات المتعلقة بالطلبات الرقمية وبوابات الدفع."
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
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val target = request?.url?.toString().orEmpty()
                            if (target.startsWith("shamcash://") || target.startsWith("intent://")) {
                                onLaunchExternalScheme(target)
                                return true
                            }
                            if (target.contains("/payments/status") || target.contains("/dashboard/orders")) {
                                onClose()
                                return true
                            }
                            return false
                        }
                    }
                    loadUrl(url)
                }
            }
        )
    }
}
