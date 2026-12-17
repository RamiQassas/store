package com.raqamiyat.app.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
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
                    fontSize = 27.sp,
                    maxLines = 1,
                    softWrap = false,
                    letterSpacing = 0.sp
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

            if (!order.hasPhysicalProducts && order.fulfillment.isNotEmpty()) {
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
            } else if (order.shippingSummary.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = RaqCyan.copy(alpha = 0.09f),
                    border = BorderStroke(0.8.dp, RaqCyan.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.LocalShipping, contentDescription = null, tint = RaqCyan, modifier = Modifier.size(16.dp))
                        Text(
                            text = order.shippingSummary,
                            color = RaqTextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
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
                            text = "الإجمالي: ${CurrencyFormatter.formatPrimary(detail.totalUsd, "SYP", uiState.sypRate)}",
                            color = RaqGoldBright,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp
                        )
                        if (detail.discountUsd > 0) {
                            Text(
                                text = "شامل خصم كوبون بقيمة ${CurrencyFormatter.formatPrimary(detail.discountUsd, "SYP", uiState.sypRate)}",
                                color = RaqEmerald,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // Digital Codes Vault ONLY for digital/non-physical orders with real codes
            if (!detail.hasPhysicalProducts && detail.fulfillment.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = RaqEmerald.copy(alpha = 0.10f),
                        border = BorderStroke(1.5.dp, RaqEmerald)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.ReceiptLong, contentDescription = null, tint = RaqEmerald)
                                Text("الأكواد وبيانات التفعيل (اضغط للنسخ)", color = RaqEmerald, fontWeight = FontWeight.ExtraBold)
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

            // Structured Customer Delivery & Recipient Info Card
            detail.shippingInfo?.takeIf {
                it.name.isNotBlank() || it.phone.isNotBlank() || it.address.isNotBlank() || it.governorate.isNotBlank() || it.googleMapsUrl.isNotBlank()
            }?.let { ship ->
                item {
                    val shipContext = LocalContext.current
                    val formattedSyriaAddress = remember(ship) {
                        if (ship.governorate.isNotBlank() || ship.area.isNotBlank()) {
                            buildList {
                                add("سوريا")
                                if (ship.governorate.isNotBlank()) add(ship.governorate)
                                if (ship.area.isNotBlank()) add(ship.area)
                                if (ship.street.isNotBlank()) add(ship.street)
                                if (ship.building.isNotBlank()) add("بناء ${ship.building}")
                                if (ship.floor.isNotBlank()) add(ship.floor)
                                if (ship.notes.isNotBlank()) add(ship.notes)
                            }.joinToString(" — ")
                        } else {
                            val raw = ship.address.trim()
                            if (raw.isNotBlank() && !raw.startsWith("سوريا")) "سوريا — $raw" else raw
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = RaqCardSurface,
                        border = BorderStroke(1.dp, RaqBorderSubtle)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("بيانات المستلم والتوصيل", color = RaqGold, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                StatusChipBadge(
                                    text = if (ship.isFree || ship.feeUsd <= 0.0) "توصيل مجاني" else CurrencyFormatter.formatPrimary(ship.feeUsd, uiState.preferredCurrency, uiState.sypRate),
                                    accent = if (ship.isFree || ship.feeUsd <= 0.0) RaqEmerald else RaqCyan
                                )
                            }
                            if (ship.name.isNotBlank()) {
                                Text("اسم المستلم: ${ship.name}", color = RaqTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                            if (ship.delegateName.isNotBlank()) {
                                Text("المفوض بالاستلام عند الغياب: ${ship.delegateName}", color = RaqTextPrimary, fontSize = 12.5.sp)
                            }
                            if (ship.phone.isNotBlank()) {
                                Text("رقم هاتف للاتصال: ${ship.phone}", color = RaqCyan, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (ship.altPhone.isNotBlank()) {
                                Text("رقم هاتف ثانٍ: ${ship.altPhone}", color = RaqCyan, fontSize = 12.5.sp)
                            }
                            if (formattedSyriaAddress.isNotBlank()) {
                                Text("العنوان: $formattedSyriaAddress", color = RaqTextSecondary, fontSize = 12.5.sp, lineHeight = 19.sp)
                            }
                            if (ship.googleMapsUrl.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            shipContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ship.googleMapsUrl)))
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, RaqEmerald.copy(alpha = 0.55f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Filled.LocationOn, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("فتح موقع التوصيل على خرائط Google", color = RaqEmerald, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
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
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(item.productName, color = RaqTextPrimary, fontWeight = FontWeight.Bold)
                            if (item.variantName.isNotBlank()) {
                                Text("${item.variantName} × ${item.quantity}", color = RaqCyan, fontSize = 12.sp)
                            }
                            if (item.productId.isNotBlank() && (detail.isPaid || detail.status in listOf("completed", "delivered", "shipped", "processing"))) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(RaqGold.copy(alpha = 0.14f))
                                        .clickable {
                                            viewModel.closeOrderDetail()
                                            viewModel.openProductById(item.productId)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Filled.Star, contentDescription = null, tint = RaqGold, modifier = Modifier.size(13.dp))
                                    Text("قيّم هذا المنتج (5 نجوم)", color = RaqGold, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                }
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

            // Modern Visual Order Tracking Timeline Card
            item {
                OrderTrackingTimelineCard(detail = detail)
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

@Composable
private fun OrderTrackingTimelineCard(detail: OrderDetailModel) {
    val stLow = detail.status.lowercase()
    val stageIndex = when (stLow) {
        "completed", "delivered" -> 3
        "shipped", "processing", "out_for_delivery" -> 2
        else -> if (detail.isPaid) 1 else 0
    }
    val isCancelled = stLow == "cancelled" || stLow == "refunded"
    val steps = listOf(
        "الطلب" to Icons.Filled.ReceiptLong,
        "السداد" to Icons.Filled.VerifiedUser,
        "التجهيز" to Icons.Filled.LocalShipping,
        "التسليم" to Icons.Filled.CheckCircle
    )

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = RaqCardSurface,
        border = BorderStroke(
            1.dp,
            Brush.linearGradient(
                listOf(RaqCyan.copy(alpha = 0.35f), RaqGold.copy(alpha = 0.3f), RaqBorderSubtle)
            )
        ),
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PulsingLiveDot(
                        color = if (isCancelled) RaqCoralRed else if (stageIndex >= 3) RaqEmerald else RaqCyan,
                        size = 6.dp
                    )
                    Text(
                        text = "سجل تتبع الطلب المباشر",
                        color = RaqTextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.5.sp
                    )
                }
                StatusChipBadge(
                    text = if (isCancelled) detail.statusAr else "${detail.logs.size.coerceAtLeast(1)} تحديثات",
                    accent = if (isCancelled) RaqCoralRed else RaqCyan
                )
            }

            if (!isCancelled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(RaqObsidian.copy(alpha = 0.52f))
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    steps.forEachIndexed { idx, (label, ic) ->
                        val reached = idx <= stageIndex
                        val nodeAccent = when {
                            idx == 3 && reached -> RaqEmerald
                            reached -> RaqCyan
                            else -> RaqTextMuted.copy(alpha = 0.45f)
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (reached) nodeAccent.copy(alpha = 0.18f) else RaqCardElevated,
                                border = BorderStroke(1.2.dp, if (reached) nodeAccent else RaqBorderSubtle),
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(ic, contentDescription = null, tint = nodeAccent, modifier = Modifier.size(17.dp))
                                }
                            }
                            Text(
                                text = label,
                                color = if (reached) RaqTextPrimary else RaqTextMuted,
                                fontWeight = if (reached) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 10.5.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                        if (idx < steps.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .width(14.dp)
                                    .height(2.dp)
                                    .clip(CircleShape)
                                    .background(if (idx < stageIndex) RaqCyan else RaqBorderSubtle)
                            )
                        }
                    }
                }
            }

            if (detail.logs.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = RaqObsidian.copy(alpha = 0.45f),
                    border = BorderStroke(0.7.dp, RaqBorderSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.Schedule, contentDescription = null, tint = RaqGold, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("تم إنشاء الطلب وتثبيته", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("سيتم تحديث مراحل التنفيذ والتوصيل هنا لحظياً.", color = RaqTextMuted, fontSize = 11.5.sp)
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    detail.logs.forEachIndexed { idx, lg ->
                        val isLast = idx == detail.logs.lastIndex
                        val lgLow = lg.status.lowercase()
                        val (statusAr, nodeColor, nodeIcon) = when {
                            lgLow in listOf("completed", "delivered", "paid", "approved") ->
                                Triple("مكتمل ومؤكد", RaqEmerald, Icons.Filled.CheckCircle)
                            lgLow in listOf("processing", "shipped", "in_progress") ->
                                Triple("قيد التنفيذ والتجهيز", RaqCyan, Icons.Filled.LocalShipping)
                            lgLow in listOf("cancelled", "failed", "rejected") ->
                                Triple("ملغي / مرفوض", RaqCoralRed, Icons.Filled.Cancel)
                            lgLow == "refunded" ->
                                Triple("مسترد", RaqGold, Icons.Filled.CurrencyExchange)
                            else ->
                                Triple("تحديث حالة الطلب", RaqGold, Icons.Filled.NotificationsActive)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.width(24.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = nodeColor.copy(alpha = 0.16f),
                                    border = BorderStroke(1.2.dp, nodeColor),
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(nodeIcon, contentDescription = null, tint = nodeColor, modifier = Modifier.size(12.dp))
                                    }
                                }
                                if (!isLast) {
                                    Box(
                                        modifier = Modifier
                                            .width(2.dp)
                                            .height(44.dp)
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(nodeColor.copy(alpha = 0.65f), RaqBorderSubtle.copy(alpha = 0.4f))
                                                )
                                            )
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = RaqObsidian.copy(alpha = 0.5f),
                                border = BorderStroke(0.7.dp, RaqBorderSubtle.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(bottom = if (isLast) 0.dp else 10.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = statusAr,
                                            color = nodeColor,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 11.5.sp
                                        )
                                        if (lg.createdAt.isNotBlank()) {
                                            Text(
                                                text = lg.createdAt,
                                                color = RaqTextMuted,
                                                fontSize = 10.5.sp
                                            )
                                        }
                                    }
                                    Text(
                                        text = lg.note.ifBlank { statusAr },
                                        color = RaqTextSecondary,
                                        fontSize = 12.5.sp,
                                        lineHeight = 18.sp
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "حسابي",
                    color = RaqTextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 27.sp,
                    maxLines = 1,
                    softWrap = false,
                    letterSpacing = 0.sp
                )
                if (!uiState.isAuthenticated) {
                    StatusChipBadge("ضيف رقميات", RaqGold)
                }
            }
        }

        if (!uiState.isAuthenticated) {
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
                                        listOf(RaqShowcaseGlowColor.copy(alpha = 0.24f), Color.Transparent)
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(RaqShowcasePillBg)
                                    .border(1.dp, RaqShowcasePillBorder, RoundedCornerShape(16.dp))
                                    .padding(10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Person, contentDescription = null, tint = RaqGold, modifier = Modifier.size(30.dp))
                            }
                            Text(
                                text = "عالم رقميات بين يديك",
                                color = RaqShowcaseTextPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 20.sp,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "سجّل دخولك خلال ثوانٍ لتتابع طلباتك خطوة بخطوة، وتحصل على عروض حصرية وإدارة كاملة لمحفظتك.",
                                color = RaqShowcaseTextSecondary,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                lineHeight = 20.sp
                            )
                            Button(
                                onClick = { viewModel.openAuthScreen("login") },
                                shape = RoundedCornerShape(RaqRadius.pill),
                                colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = Color.White),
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
                                color = RaqShowcasePillBg,
                                border = BorderStroke(1.dp, RaqShowcasePillBorder)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("إنشاء حساب جديد", color = RaqShowcasePillText, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Theme-Aware Premium Profile Card
            item {
                Surface(
                    shape = RoundedCornerShape(RaqRadius.xl),
                    color = RaqShowcaseSurface,
                    border = BorderStroke(1.dp, RaqShowcaseBorder.copy(alpha = 0.85f)),
                    shadowElevation = 5.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(RaqShowcaseBrush)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(180.dp)
                                .align(Alignment.TopEnd)
                                .background(
                                    Brush.radialGradient(
                                        listOf(RaqShowcaseGlowColor.copy(alpha = 0.24f), Color.Transparent)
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
                                        .background(RaqGold),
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
                                        color = RaqShowcaseTextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(prof.email, color = RaqShowcaseTextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(
                                        modifier = Modifier.padding(top = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(shape = RoundedCornerShape(RaqRadius.pill), color = RaqShowcasePillBg) {
                                            Text(prof.tierAr, color = RaqShowcasePillText, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp))
                                        }
                                        if (prof.emailVerified) {
                                            Surface(shape = RoundedCornerShape(RaqRadius.pill), color = RaqEmerald.copy(alpha = 0.16f)) {
                                                Text("حساب موثق", color = RaqEmerald, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp))
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = RaqShowcaseBorder.copy(alpha = 0.65f), thickness = 0.6.dp)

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
                                        color = RaqShowcaseTextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text("المحفظة", color = RaqShowcaseTextSecondary, fontSize = 11.sp)
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(RaqRadius.md))
                                        .bounceClick { viewModel.selectTab(BottomNavTab.ORDERS) }
                                        .padding(vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(prof.ordersTotal.toString(), color = RaqShowcaseTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                    Text("الطلبات", color = RaqShowcaseTextSecondary, fontSize = 11.sp)
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(RaqRadius.md))
                                        .bounceClick { viewModel.openSearchWithFilter("favorites") }
                                        .padding(vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(uiState.favoriteIds.size.toString(), color = RaqShowcaseTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                    Text("المفضلة", color = RaqShowcaseTextSecondary, fontSize = 11.sp)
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
                    Surface(shape = RoundedCornerShape(RaqRadius.xl), color = RaqCardSurface, border = BorderStroke(0.8.dp, RaqCardStroke)) {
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
                    border = BorderStroke(0.8.dp, RaqCardStroke),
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

                Surface(shape = RoundedCornerShape(RaqRadius.xl), color = RaqCardSurface, border = BorderStroke(0.8.dp, RaqCardStroke)) {
                    Column {
                        AccountMenuTile(Icons.Filled.Notifications, "الإشعارات", "تحديثات الطلبات والعروض", RaqCyan) {
                            viewModel.setNotificationsScreen(true)
                        }
                        HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 16.dp))
                        AccountMenuTile(Icons.Filled.Chat, "الدردشة المباشرة مع الدعم", "تحدث مع فريق رقميات مباشرة", RaqEmerald) {
                            viewModel.openSupportChat()
                        }
                        HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 16.dp))
                        AccountMenuTile(Icons.Filled.Star, "قيّم منصة رقميات", "أضف تقييمك لتجربة التسوق في الصفحة الرئيسية", RaqGold) {
                            viewModel.openPlatformReviewDialog(true)
                        }
                        HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 16.dp))
                        AccountMenuTile(Icons.Filled.SupportAgent, "تواصل معنا وموقع المركز", uiState.legalPages.centerAddress, RaqCyan) {
                            viewModel.setLegalDoc("contact")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text("السياسات والشروط القانونية", color = RaqTextMuted, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                Surface(shape = RoundedCornerShape(RaqRadius.xl), color = RaqCardSurface, border = BorderStroke(0.8.dp, RaqCardStroke)) {
                    Column {
                        AccountMenuTile(Icons.Filled.Business, "من نحن والبيانات التجارية", "${uiState.legalPages.legalEntity} • س.ت حلب ${uiState.legalPages.crNumber}", RaqCyan) {
                            viewModel.setLegalDoc("about")
                        }
                        HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 16.dp))
                        AccountMenuTile(Icons.Filled.PrivacyTip, "سياسة الخصوصية", "ضوابط حماية بياناتك", RaqEmerald) {
                            viewModel.setLegalDoc("privacy")
                        }
                        HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 16.dp))
                        AccountMenuTile(Icons.Filled.Gavel, "الشروط والأحكام", "العقد الإلكتروني والاختصاص القضائي", RaqCyan) {
                            viewModel.setLegalDoc("terms")
                        }
                        HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 16.dp))
                        AccountMenuTile(Icons.Filled.LocalShipping, "سياسة الشحن والتوصيل", "التوصيل داخل حلب والمحافظات السورية", RaqEmerald) {
                            viewModel.setLegalDoc("delivery")
                        }
                        HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 16.dp))
                        AccountMenuTile(Icons.Filled.Assignment, "سياسة الاستبدال والاسترداد والضمان", "فحص العيوب وضمان الأجهزة", RaqGold) {
                            viewModel.setLegalDoc("refund")
                        }
                    }
                }

                // Official Center Address (No Mailing Address), Map Icon, Social Icons & Clean Copyright Footer
                val acctCtx = LocalContext.current
                val acctSocial = uiState.legalPages.socialLinks.ifEmpty { uiState.homeFeed?.socialLinks.orEmpty() }
                RaqamiyatOfficialFooterBar(
                    legal = uiState.legalPages,
                    socialLinks = acctSocial,
                    showLegalPills = false,
                    showVersion = true,
                    versionName = com.raqamiyat.app.BuildConfig.VERSION_NAME,
                    onOpenMap = {
                        runCatching {
                            acctCtx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uiState.legalPages.mapUrl)))
                        }
                    },
                    onOpenContact = { viewModel.setLegalDoc("contact") },
                    onOpenLegalDoc = { docKey -> viewModel.setLegalDoc(docKey) }
                )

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
    val initSplit = remember(prof.phone) { InternationalPhoneHelper.splitInitial(prof.phone) }
    var phoneCountry by remember { mutableStateOf(initSplit.first) }
    var phoneDigits by remember { mutableStateOf(initSplit.second) }

    AlertDialog(
        onDismissRequest = { viewModel.setEditProfileDialog(false) },
        containerColor = RaqDeepNavy,
        title = { Text("تعديل البيانات الشخصية", color = RaqTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = firstName, onValueChange = { firstName = it }, label = { Text("الاسم الأول *") }, singleLine = true)
                OutlinedTextField(value = lastName, onValueChange = { lastName = it }, label = { Text("الاسم الأخير / الكنية *") }, singleLine = true)
                Text("رقم الهاتف (تنسيق دولي)", color = RaqTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                RaqInternationalPhoneInput(
                    localDigits = phoneDigits,
                    selectedCountry = phoneCountry,
                    onLocalDigitsChange = { phoneDigits = it },
                    onCountryChange = { phoneCountry = it },
                    required = false,
                    containerColor = RaqCardSurface
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { viewModel.updatePersonalProfile(firstName, lastName, phoneDigits, phoneCountry.code) },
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
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false),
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
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false),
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
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false),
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
// 4. ALIVE NATIVE AUTHENTICATION (Login, Google SSO, Register, Single-Box OTP, Reset PW)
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
    var regPhoneCountry by remember { mutableStateOf(InternationalPhoneHelper.defaultSyria) }
    var regPhone by remember { mutableStateOf("") }
    var regPw by remember { mutableStateOf("") }
    var regConfirmPw by remember { mutableStateOf("") }
    var showRegPw by remember { mutableStateOf(false) }
    var showRegConfirmPw by remember { mutableStateOf(false) }

    var forgotEmail by remember { mutableStateOf("") }
    var otpCode by remember(uiState.pendingOtpState?.pendingUid, uiState.pendingOtpState?.purpose) { mutableStateOf("") }

    var resetOtpCode by remember(uiState.pendingPasswordResetState?.pendingUid) { mutableStateOf("") }
    var resetNewPw by remember(uiState.pendingPasswordResetState?.pendingUid) { mutableStateOf("") }
    var resetConfirmPw by remember(uiState.pendingPasswordResetState?.pendingUid) { mutableStateOf("") }
    var showResetNewPw by remember { mutableStateOf(false) }
    var showResetConfirmPw by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    val resetState = uiState.pendingPasswordResetState
    val otpState = uiState.pendingOtpState

    LaunchedEffect(resetState?.pendingUid, otpState?.pendingUid, mode) {
        scrollState.animateScrollTo(0)
    }

    // Receive 6-digit code directly if user tapped quick-fill link from Gmail
    LaunchedEffect(uiState.deepLinkOtpCode, otpState?.pendingUid, resetState?.pendingUid) {
        val incoming = uiState.deepLinkOtpCode
        if (incoming.length == 6) {
            if (resetState != null) {
                resetOtpCode = incoming
                viewModel.consumeDeepLinkOtpCode()
            } else if (otpState != null) {
                otpCode = incoming
                viewModel.consumeDeepLinkOtpCode()
            }
        }
    }

    // Smart Clipboard Detector: ONLY auto-pastes NEW 6-digit code copied AFTER entering OTP screen
    ClipboardResumeOtpDetector(
        active = otpState != null,
        sessionKey = "otp_${otpState?.pendingUid}_${otpState?.purpose}",
        currentCode = otpCode
    ) { detected ->
        otpCode = detected
        viewModel.showToast("تم التقاط رمز التحقق الجديد ✓")
    }
    ClipboardResumeOtpDetector(
        active = resetState != null,
        sessionKey = "rst_${resetState?.pendingUid}",
        currentCode = resetOtpCode
    ) { detected ->
        resetOtpCode = detected
        viewModel.showToast("تم التقاط رمز الاستعادة الجديد ✓")
    }

    val fieldColors = TextFieldDefaults.colors(
        focusedContainerColor = RaqCardElevated,
        unfocusedContainerColor = RaqCardElevated,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        focusedTextColor = RaqTextPrimary,
        unfocusedTextColor = RaqTextPrimary,
        cursorColor = RaqGold
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian)
            .imePadding()
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Minimal Top Header Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RaqamiyatBrandLogo(compact = true)
            Surface(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .bounceClick {
                        runCatching { focusManager.clearFocus() }
                        viewModel.closeAuthScreen()
                    },
                shape = CircleShape,
                color = RaqCardSurface,
                border = BorderStroke(0.8.dp, RaqCardStroke)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Close, contentDescription = "إغلاق", tint = RaqTextPrimary, modifier = Modifier.size(19.dp))
                }
            }
        }

        val authViewState = when {
            resetState != null -> "reset"
            otpState != null -> "otp"
            else -> mode
        }

        AnimatedContent(
            targetState = authViewState,
            transitionSpec = {
                (fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it / 18 })
                    .togetherWith(fadeOut(tween(150)))
            },
            label = "authStepTransition"
        ) { step ->
            when {
                step == "reset" && resetState != null -> key("auth_reset_${resetState.pendingUid}") {
                    Surface(
                        shape = RoundedCornerShape(RaqRadius.xl),
                        color = RaqCardSurface,
                        border = BorderStroke(1.dp, RaqCardStroke),
                        shadowElevation = 4.dp
                    ) {
                        Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(RaqCyan.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.LockReset, contentDescription = null, tint = RaqCyan, modifier = Modifier.size(24.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "تعيين كلمة مرور جديدة",
                                        color = RaqTextPrimary,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 18.sp
                                    )
                                    Text(
                                        text = resetState.email,
                                        color = RaqCyan,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            Text(
                                text = "أرسلنا رمزاً من 6 أرقام إلى بريدك الإلكتروني. أدخله أدناه ثم اختر كلمة مرور جديدة لحسابك.",
                                color = RaqTextSecondary,
                                fontSize = 13.sp,
                                lineHeight = 20.sp
                            )

                            EditableSegmentedOtpInput(
                                code = resetOtpCode,
                                onCodeChange = { resetOtpCode = it },
                                accent = RaqCyan,
                                onPasteClick = {
                                    val clip = clipboardManager.getText()?.text.orEmpty()
                                    val pasted = DigitNormalizer.digitsOnly(clip, 6)
                                    if (pasted.length == 6) {
                                        resetOtpCode = pasted
                                        viewModel.showToast("تم لصق الرمز بنجاح ✓")
                                    } else {
                                        viewModel.showToast("لا يوجد رمز من 6 أرقام منسوخ حالياً")
                                    }
                                }
                            )

                            TextField(
                                value = resetNewPw,
                                onValueChange = { resetNewPw = it },
                                placeholder = { Text("كلمة المرور الجديدة (8 خانات على الأقل)", color = RaqTextMuted, fontSize = 13.sp) },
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
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false),
                                visualTransformation = if (showResetNewPw) VisualTransformation.None else PasswordVisualTransformation(),
                                singleLine = true,
                                shape = RoundedCornerShape(RaqRadius.md),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )

                            TextField(
                                value = resetConfirmPw,
                                onValueChange = { resetConfirmPw = it },
                                placeholder = { Text("تأكيد كلمة المرور الجديدة", color = RaqTextMuted, fontSize = 13.sp) },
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
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false),
                                visualTransformation = if (showResetConfirmPw) VisualTransformation.None else PasswordVisualTransformation(),
                                singleLine = true,
                                shape = RoundedCornerShape(RaqRadius.md),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Button(
                                onClick = {
                                    focusManager.clearFocus()
                                    viewModel.confirmPasswordReset(resetOtpCode, resetNewPw, resetConfirmPw)
                                },
                                enabled = !uiState.isAuthBusy,
                                shape = RoundedCornerShape(RaqRadius.pill),
                                colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                                modifier = Modifier.fillMaxWidth().height(54.dp)
                            ) {
                                Text(
                                    text = if (uiState.isAuthBusy) "جاري الحفظ..." else "حفظ كلمة المرور الجديدة",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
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
                                    Text("إعادة إرسال الرمز", color = RaqCyan, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                }
                                TextButton(
                                    onClick = {
                                        focusManager.clearFocus()
                                        viewModel.cancelPasswordResetOtp()
                                    },
                                    enabled = !uiState.isAuthBusy
                                ) {
                                    Text("تغيير البريد", color = RaqTextSecondary, fontSize = 12.5.sp)
                                }
                            }
                        }
                    }
                }

                step == "otp" && otpState != null -> key("auth_otp_${otpState.pendingUid}_${otpState.purpose}") {
                    val isLoginOtp = otpState.purpose.equals("login", ignoreCase = true)
                    Surface(
                        shape = RoundedCornerShape(RaqRadius.xl),
                        color = RaqCardSurface,
                        border = BorderStroke(1.dp, RaqCardStroke),
                        shadowElevation = 4.dp
                    ) {
                        Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(RaqEmerald.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.MarkEmailRead, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(24.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isLoginOtp) "تأكيد تسجيل الدخول" else "خطوة أخيرة لتفعيل حسابك",
                                        color = RaqTextPrimary,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 18.sp
                                    )
                                    Text(
                                        text = otpState.email,
                                        color = RaqGold,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Text(
                                text = if (isLoginOtp) {
                                    "لأمان حسابك في رقميات، أرسلنا رمزاً من 6 أرقام إلى بريدك الإلكتروني. أدخله للمتابعة فوراً."
                                } else {
                                    "أهلاً بك في رقميات! أدخل رمز التفعيل المكون من 6 أرقام الذي وصل إلى بريدك لتبدأ التسوق."
                                },
                                color = RaqTextSecondary,
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp
                            )

                            EditableSegmentedOtpInput(
                                code = otpCode,
                                onCodeChange = { otpCode = it },
                                accent = RaqGold,
                                onPasteClick = {
                                    val clip = clipboardManager.getText()?.text.orEmpty()
                                    val pasted = DigitNormalizer.digitsOnly(clip, 6)
                                    if (pasted.length == 6) {
                                        otpCode = pasted
                                        viewModel.showToast("تم لصق الرمز بنجاح ✓")
                                    } else {
                                        viewModel.showToast("انسخ الرمز من البريد أولاً ثم اضغط هنا")
                                    }
                                }
                            )

                            Button(
                                onClick = {
                                    focusManager.clearFocus()
                                    viewModel.verifyEmailOtp(otpCode)
                                },
                                enabled = !uiState.isAuthBusy && otpCode.length == 6,
                                shape = RoundedCornerShape(RaqRadius.pill),
                                colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                                modifier = Modifier.fillMaxWidth().height(54.dp)
                            ) {
                                Text(
                                    text = when {
                                        uiState.isAuthBusy -> "جاري التحقق..."
                                        isLoginOtp -> "تأكيد الدخول والمتابعة"
                                        else -> "تفعيل الحساب والانطلاق"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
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
                                    Icon(Icons.Filled.Refresh, contentDescription = null, tint = RaqGold, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("إرسال رمز جديد", color = RaqGold, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                }
                                TextButton(
                                    onClick = {
                                        focusManager.clearFocus()
                                        viewModel.cancelEmailOtp()
                                    },
                                    enabled = !uiState.isAuthBusy
                                ) {
                                    Text(if (isLoginOtp) "العودة للدخول" else "تعديل البيانات", color = RaqTextSecondary, fontSize = 12.5.sp)
                                }
                            }
                        }
                    }
                }

                else -> key("auth_form_container") {
                    val authPulse = rememberInfiniteTransition(label = "authHeaderAura")
                    val auraScale by authPulse.animateFloat(
                        initialValue = 0.92f,
                        targetValue = 1.12f,
                        animationSpec = infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                        label = "authAuraScale"
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        // Theme-Aware Editorial Animated Welcome Header Card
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
                                        .size(180.dp)
                                        .align(Alignment.TopEnd)
                                        .background(
                                            Brush.radialGradient(
                                                listOf(RaqShowcaseGlowColor.copy(alpha = 0.28f * auraScale.coerceAtMost(1f)), Color.Transparent)
                                            )
                                        )
                                )
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(RaqRadius.pill),
                                            color = RaqShowcasePillBg,
                                            border = BorderStroke(0.8.dp, RaqShowcasePillBorder)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                PulsingLiveDot(color = RaqCyan)
                                                Text(
                                                    text = when (step) {
                                                        "register" -> "عضوية رقميات المميزة"
                                                        "forgot" -> "استعادة آمنة"
                                                        else -> "دخول سريع وآمن"
                                                    },
                                                    color = RaqShowcasePillText,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(RaqShowcasePillBg),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = when (step) {
                                                    "register" -> Icons.Filled.PersonAddAlt1
                                                    "forgot" -> Icons.Filled.LockReset
                                                    else -> Icons.Filled.VerifiedUser
                                                },
                                                contentDescription = null,
                                                tint = RaqGold,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }

                                    AnimatedContent(
                                        targetState = step,
                                        transitionSpec = {
                                            (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 6 })
                                                .togetherWith(fadeOut(tween(150)))
                                        },
                                        label = "authHeaderCopy"
                                    ) { targetStep ->
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = when (targetStep) {
                                                    "register" -> "انضم إلى عائلة رقميات"
                                                    "forgot" -> "استعادة حسابك بسرعة"
                                                    else -> "مرحباً بعودتك"
                                                },
                                                color = RaqShowcaseTextPrimary,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 22.sp
                                            )
                                            Text(
                                                text = when (targetStep) {
                                                    "register" -> "ثوانٍ معدودة تفصلك عن تسوّق أحدث الأجهزة واللابتوبات بضمان حقيقي وتوصيل سريع."
                                                    "forgot" -> "لا تقلق! سنرسل لك رمزاً سريعاً لتستعيد وصولك خلال لحظات."
                                                    else -> "سجّل دخولك لمتابعة طلباتك، إدارة محفظتك، والاستفادة من العروض الحصرية."
                                                },
                                                color = RaqShowcaseTextSecondary,
                                                fontSize = 13.sp,
                                                lineHeight = 19.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Sleek Apple Segmented 2-Tab Mode Switcher (Login | Register)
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
                                val isLoginTab = step == "login"
                                val isRegisterTab = step == "register"
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(RaqRadius.pill))
                                        .bounceClick {
                                            focusManager.clearFocus()
                                            viewModel.clearAuthError()
                                            mode = "login"
                                        },
                                    shape = RoundedCornerShape(RaqRadius.pill),
                                    color = if (isLoginTab) RaqGold else Color.Transparent
                                ) {
                                    Text(
                                        text = "تسجيل الدخول",
                                        color = if (isLoginTab) RaqOnPrimary else RaqTextSecondary,
                                        fontWeight = if (isLoginTab) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(vertical = 11.dp)
                                    )
                                }
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(RaqRadius.pill))
                                        .bounceClick {
                                            focusManager.clearFocus()
                                            viewModel.clearAuthError()
                                            mode = "register"
                                        },
                                    shape = RoundedCornerShape(RaqRadius.pill),
                                    color = if (isRegisterTab) RaqGold else Color.Transparent
                                ) {
                                    Text(
                                        text = "حساب جديد",
                                        color = if (isRegisterTab) RaqOnPrimary else RaqTextSecondary,
                                        fontWeight = if (isRegisterTab) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(vertical = 11.dp)
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(RaqRadius.xl),
                            color = RaqCardSurface,
                            border = BorderStroke(0.9.dp, RaqCardStroke),
                            shadowElevation = 2.dp
                        ) {
                            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                AnimatedVisibility(visible = uiState.authErrorMessage.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(RaqRadius.md),
                                        color = RaqCoralRed.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, RaqCoralRed.copy(alpha = 0.45f))
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = RaqCoralRed, modifier = Modifier.size(18.dp))
                                            Text(
                                                text = uiState.authErrorMessage,
                                                color = RaqCoralRed,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                                AnimatedContent(
                                    targetState = step,
                                    transitionSpec = {
                                        (fadeIn(tween(240)) + expandVertically(tween(240)))
                                            .togetherWith(fadeOut(tween(140)))
                                    },
                                    label = "authTabContent"
                                ) { currentStep ->
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                when (currentStep) {
                                    "login" -> {
                                        TextField(
                                            value = loginId,
                                            onValueChange = {
                                                loginId = it
                                                viewModel.clearAuthError()
                                            },
                                            placeholder = { Text("البريد الإلكتروني أو اسم المستخدم أو الهاتف", color = RaqTextMuted, fontSize = 13.sp) },
                                            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null, tint = RaqGold) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrect = false),
                                            singleLine = true,
                                            shape = RoundedCornerShape(RaqRadius.md),
                                            colors = fieldColors,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        TextField(
                                            value = loginPw,
                                            onValueChange = {
                                                loginPw = it
                                                viewModel.clearAuthError()
                                            },
                                            placeholder = { Text("كلمة المرور", color = RaqTextMuted, fontSize = 13.5.sp) },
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
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false),
                                            visualTransformation = if (showLoginPw) VisualTransformation.None else PasswordVisualTransformation(),
                                            singleLine = true,
                                            shape = RoundedCornerShape(RaqRadius.md),
                                            colors = fieldColors,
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
                                                Text("نسيت كلمة المرور؟", color = RaqGold, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                            }
                                        }

                                        Button(
                                            onClick = {
                                                focusManager.clearFocus()
                                                viewModel.loginNative(loginId, loginPw)
                                            },
                                            enabled = !uiState.isAuthBusy,
                                            shape = RoundedCornerShape(RaqRadius.pill),
                                            colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                                            modifier = Modifier.fillMaxWidth().height(54.dp)
                                        ) {
                                            Text(if (uiState.isAuthBusy) "جاري الدخول..." else "دخول", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            HorizontalDivider(color = RaqBorderSubtle, modifier = Modifier.weight(1f))
                                            Text("أو", color = RaqTextMuted, fontSize = 12.sp)
                                            HorizontalDivider(color = RaqBorderSubtle, modifier = Modifier.weight(1f))
                                        }

                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(52.dp)
                                                .clip(RoundedCornerShape(RaqRadius.pill))
                                                .bounceClick {
                                                    focusManager.clearFocus()
                                                    viewModel.launchGoogleLogin()
                                                },
                                            shape = RoundedCornerShape(RaqRadius.pill),
                                            color = RaqCardElevated,
                                            border = BorderStroke(0.9.dp, RaqCardStroke)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxSize(),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Filled.AccountCircle, contentDescription = null, tint = RaqGold, modifier = Modifier.size(20.dp))
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text("المتابعة السريعة عبر Google", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                            }
                                        }
                                    }

                                    "register" -> {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextField(
                                                value = firstName,
                                                onValueChange = {
                                                    firstName = it
                                                    viewModel.clearAuthError()
                                                },
                                                placeholder = { Text("الاسم الأول *", color = RaqTextMuted, fontSize = 13.sp) },
                                                singleLine = true,
                                                shape = RoundedCornerShape(RaqRadius.md),
                                                colors = fieldColors,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextField(
                                                value = lastName,
                                                onValueChange = {
                                                    lastName = it
                                                    viewModel.clearAuthError()
                                                },
                                                placeholder = { Text("الاسم الأخير / الكنية *", color = RaqTextMuted, fontSize = 13.sp) },
                                                singleLine = true,
                                                shape = RoundedCornerShape(RaqRadius.md),
                                                colors = fieldColors,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        TextField(
                                            value = regEmail,
                                            onValueChange = {
                                                regEmail = it
                                                viewModel.clearAuthError()
                                            },
                                            placeholder = { Text("البريد الإلكتروني *", color = RaqTextMuted, fontSize = 13.5.sp) },
                                            leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null, tint = RaqGold) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrect = false),
                                            singleLine = true,
                                            shape = RoundedCornerShape(RaqRadius.md),
                                            colors = fieldColors,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        RaqInternationalPhoneInput(
                                            localDigits = regPhone,
                                            selectedCountry = regPhoneCountry,
                                            onLocalDigitsChange = {
                                                regPhone = it
                                                viewModel.clearAuthError()
                                            },
                                            onCountryChange = {
                                                regPhoneCountry = it
                                                viewModel.clearAuthError()
                                            },
                                            required = true,
                                            showValidationWhenEmpty = uiState.authErrorMessage.isNotBlank()
                                        )
                                        TextField(
                                            value = regPw,
                                            onValueChange = {
                                                regPw = it
                                                viewModel.clearAuthError()
                                            },
                                            placeholder = { Text("كلمة المرور (8 خانات فأكثر) *", color = RaqTextMuted, fontSize = 13.5.sp) },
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
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false),
                                            visualTransformation = if (showRegPw) VisualTransformation.None else PasswordVisualTransformation(),
                                            singleLine = true,
                                            shape = RoundedCornerShape(RaqRadius.md),
                                            colors = fieldColors,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        // Live animated Password Strength Indicator
                                        AnimatedVisibility(visible = regPw.isNotEmpty()) {
                                            val pwScore = remember(regPw) {
                                                var sc = 0
                                                if (regPw.length >= 8) sc++
                                                if (regPw.any { it.isDigit() }) sc++
                                                if (regPw.any { it.isLetter() }) sc++
                                                if (regPw.length >= 10 && regPw.any { !it.isLetterOrDigit() }) sc++
                                                sc
                                            }
                                            val (strengthColor, strengthText, progressVal) = when (pwScore) {
                                                0, 1 -> Triple(RaqCoralRed, "كلمة مرور قصيرة/ضعيفة", 0.3f)
                                                2 -> Triple(RaqCyan, "كلمة مرور متوسطة", 0.62f)
                                                else -> Triple(RaqEmerald, "كلمة مرور قوية ✓", 1f)
                                            }
                                            val animProg by animateFloatAsState(targetValue = progressVal, animationSpec = tween(250), label = "pwStrength")
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                LinearProgressIndicator(
                                                    progress = { animProg },
                                                    color = strengthColor,
                                                    trackColor = RaqBorderSubtle,
                                                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50))
                                                )
                                                Text(strengthText, color = strengthColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                        TextField(
                                            value = regConfirmPw,
                                            onValueChange = {
                                                regConfirmPw = it
                                                viewModel.clearAuthError()
                                            },
                                            placeholder = { Text("تأكيد كلمة المرور *", color = RaqTextMuted, fontSize = 13.5.sp) },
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
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false),
                                            visualTransformation = if (showRegConfirmPw) VisualTransformation.None else PasswordVisualTransformation(),
                                            singleLine = true,
                                            shape = RoundedCornerShape(RaqRadius.md),
                                            colors = fieldColors,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Button(
                                            onClick = {
                                                focusManager.clearFocus()
                                                viewModel.registerNative(
                                                    firstName = firstName,
                                                    lastName = lastName,
                                                    email = regEmail,
                                                    phone = regPhone,
                                                    password = regPw,
                                                    confirmPassword = regConfirmPw,
                                                    phoneCountryCode = regPhoneCountry.code
                                                )
                                            },
                                            enabled = !uiState.isAuthBusy,
                                            shape = RoundedCornerShape(RaqRadius.pill),
                                            colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                                            modifier = Modifier.fillMaxWidth().height(54.dp)
                                        ) {
                                            Text(
                                                text = if (uiState.isAuthBusy) "جاري تجهيز حسابك..." else "إنشاء حسابي الآن",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp
                                            )
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            HorizontalDivider(color = RaqBorderSubtle, modifier = Modifier.weight(1f))
                                            Text("أو", color = RaqTextMuted, fontSize = 12.sp)
                                            HorizontalDivider(color = RaqBorderSubtle, modifier = Modifier.weight(1f))
                                        }

                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(52.dp)
                                                .clip(RoundedCornerShape(RaqRadius.pill))
                                                .bounceClick {
                                                    focusManager.clearFocus()
                                                    viewModel.launchGoogleLogin()
                                                },
                                            shape = RoundedCornerShape(RaqRadius.pill),
                                            color = RaqCardElevated,
                                            border = BorderStroke(0.9.dp, RaqCardStroke)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxSize(),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Filled.AccountCircle, contentDescription = null, tint = RaqGold, modifier = Modifier.size(20.dp))
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text("التسجيل بضغطة واحدة عبر Google", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                            }
                                        }
                                    }

                                    else -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("استعادة كلمة المرور", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                            TextButton(
                                                onClick = {
                                                    focusManager.clearFocus()
                                                    mode = "login"
                                                }
                                            ) {
                                                Text("رجوع", color = RaqGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                            }
                                        }
                                        Text(
                                            text = "أدخل بريدك الإلكتروني وسنرسل لك فوراً رمزاً مكوناً من 6 أرقام لتعيين كلمة مرور جديدة.",
                                            color = RaqTextSecondary,
                                            fontSize = 13.sp,
                                            lineHeight = 20.sp
                                        )
                                        TextField(
                                            value = forgotEmail,
                                            onValueChange = {
                                                forgotEmail = it
                                                viewModel.clearAuthError()
                                            },
                                            placeholder = { Text("البريد الإلكتروني المسجل", color = RaqTextMuted, fontSize = 13.5.sp) },
                                            leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null, tint = RaqGold) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrect = false),
                                            singleLine = true,
                                            shape = RoundedCornerShape(RaqRadius.md),
                                            colors = fieldColors,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Button(
                                            onClick = {
                                                focusManager.clearFocus()
                                                viewModel.requestPasswordReset(forgotEmail)
                                            },
                                            enabled = !uiState.isAuthBusy,
                                            shape = RoundedCornerShape(RaqRadius.pill),
                                            colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                                            modifier = Modifier.fillMaxWidth().height(54.dp)
                                        ) {
                                            Text(if (uiState.isAuthBusy) "جاري الإرسال..." else "إرسال رمز الاستعادة", fontWeight = FontWeight.Bold, fontSize = 15.sp)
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
fun PlatformReviewDialog(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (Int, String, Boolean) -> Unit
) {
    var rating by remember { mutableIntStateOf(5) }
    var text by remember { mutableStateOf("") }
    var showPublicName by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RaqDeepNavy,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Star, contentDescription = null, tint = RaqGold)
                Text("قيّم منصة رقميات", color = RaqTextPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("رأيك الصادق يظهر في الصفحة الرئيسية بعد مراجعة الإدارة.", color = RaqTextSecondary, fontSize = 12.5.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (s in 1..5) {
                        IconButton(onClick = { rating = s }) {
                            Icon(
                                Icons.Filled.Star,
                                contentDescription = null,
                                tint = if (s <= rating) RaqGold else RaqTextMuted.copy(alpha = 0.28f),
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("اكتب رأيك وتجربتك مع المنصة") },
                    placeholder = { Text("سرعة التوصيل، التعامل، جودة الأجهزة...") },
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showPublicName = !showPublicName },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = showPublicName, onCheckedChange = { showPublicName = it })
                    Text("إظهار اسمي مع التقييم", color = RaqTextPrimary, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(rating, text, showPublicName) },
                enabled = !isBusy && text.trim().length >= 5,
                colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary)
            ) {
                Text(if (isBusy) "جاري الإرسال..." else "إرسال التقييم", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء", color = RaqTextSecondary)
            }
        }
    )
}

@Composable
fun LegalDocumentScreen(
    docType: String,
    legal: LegalPagesModel,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val (title, content) = when (docType) {
        "about" -> "من نحن والبيانات التجارية" to (
            legal.aboutUs.ifBlank {
                "${legal.legalEntity}\nمنصة رقميات (RAQAMIYAT)\nس.ت حلب ${legal.crNumber}\n\n" +
                "عنوان المركز: ${legal.centerAddress}\nعنوان المراسلة: ${legal.mailingAddress}"
            }
        )
        "privacy" -> "سياسة الخصوصية" to legal.privacyPolicy
        "terms" -> "الشروط والأحكام" to legal.termsOfService
        "delivery" -> "سياسة الشحن والتوصيل" to legal.deliveryPolicy
        "refund" -> "سياسة الاستبدال والاسترجاع" to legal.refundPolicy
        else -> "تواصل معنا وموقع المركز" to (
            "${legal.legalEntity} — منصة رقميات (${legal.storeName})\n" +
            "س.ت حلب ${legal.crNumber}\n\n" +
            "عنوان المركز:\n${legal.centerAddress}\n\n" +
            "عنوان المراسلة:\n${legal.mailingAddress}\n\n" +
            "الموقع الإلكتروني الرسمي: ${legal.officialUrl}\n" +
            "البريد الإلكتروني الرسمي للدعم: ${legal.supportEmail}\n\n" +
            "يسعدنا استقبال استفساراتكم ومتابعة طلباتكم عبر القنوات الرسمية."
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
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (docType == "contact" || docType == "about") {
                Button(
                    onClick = {
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(legal.mapUrl)))
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RaqEmerald, contentColor = RaqOnPrimary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.LocationOn, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("فتح موقع مركز رقميات على خرائط Google", fontWeight = FontWeight.Bold)
                }
            }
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
