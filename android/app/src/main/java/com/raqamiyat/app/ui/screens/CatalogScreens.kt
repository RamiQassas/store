package com.raqamiyat.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.raqamiyat.app.model.*
import com.raqamiyat.app.ui.components.*
import com.raqamiyat.app.ui.theme.*
import com.raqamiyat.app.viewmodel.RaqamiyatUiState
import com.raqamiyat.app.viewmodel.RaqamiyatViewModel
import kotlinx.coroutines.delay

// ═══════════════════════════════════════════════════════════════════════════
// 1. NATIVE HOME SCREEN (Section 4)
// ═══════════════════════════════════════════════════════════════════════════
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    val feed = uiState.homeFeed

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian),
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Offline Warning if disconnected
        if (!uiState.isOnline) {
            item {
                OfflineStatusBanner(onRetry = { viewModel.refreshAll(silent = false) })
            }
        }

        // In-App APK Update Banner if available
        uiState.availableUpdate?.let { upd ->
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = RaqCardSurface,
                    border = BorderStroke(1.dp, RaqCyan)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("تحديث جديد متاح (${upd.versionName}) 🚀", color = RaqCyan, fontWeight = FontWeight.Bold)
                            Text(upd.releaseNotes, color = RaqTextSecondary, fontSize = 11.sp, maxLines = 2)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { viewModel.triggerApkSelfUpdate() },
                            colors = ButtonDefaults.buttonColors(containerColor = RaqCyan, contentColor = RaqObsidian),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("تحديث الآن", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Live Interactive Hero Wallet & Sync Card
        item {
            HomeLiveWalletHeroCard(uiState = uiState, viewModel = viewModel)
        }

        // Modern Floating Pill Search Bar
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(50))
                    .bounceClick { viewModel.openSearchWithFilter("all") },
                shape = RoundedCornerShape(50),
                color = RaqCardSurface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = RaqTextMuted, modifier = Modifier.size(20.dp))
                    Text(
                        text = "ابحث عن هاتف، لابتوب، سماعة أو إكسسوار...",
                        color = RaqTextSecondary,
                        fontSize = 13.5.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(Icons.Filled.Tune, contentDescription = null, tint = RaqGold, modifier = Modifier.size(19.dp))
                }
            }
        }

        // Apple-Style Horizontal Control Pills (Wallet / Currency / Theme / Live Support) — Zero Overflow
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .bounceClick { viewModel.openWalletScreen(true) },
                        shape = RoundedCornerShape(50),
                        color = RaqCardSurface
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = RaqGoldBright, modifier = Modifier.size(16.dp))
                            Text(
                                text = if (uiState.isAuthenticated) {
                                    CurrencyFormatter.formatPrimary(uiState.walletState.balanceUsd, uiState.preferredCurrency, uiState.sypRate)
                                } else {
                                    "المحفظة"
                                },
                                color = RaqTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                item {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .bounceClick { viewModel.openSupportChat() },
                        shape = RoundedCornerShape(50),
                        color = RaqEmerald.copy(alpha = 0.14f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PulsingLiveDot(color = RaqEmerald, size = 5.dp)
                            Text("دردشة الدعم المباشر", color = RaqEmerald, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                    }
                }
                item {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .bounceClick { viewModel.toggleCurrency() },
                        shape = RoundedCornerShape(50),
                        color = RaqCardSurface
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.CurrencyExchange, contentDescription = null, tint = RaqCyan, modifier = Modifier.size(15.dp))
                            Text(
                                text = if (uiState.preferredCurrency == "SYP") "ل.س SYP" else "USD $",
                                color = RaqTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                item {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .bounceClick { viewModel.cycleThemeMode() },
                        shape = RoundedCornerShape(50),
                        color = RaqCardSurface
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val tIcon = when (uiState.themeMode) {
                                "light" -> Icons.Filled.LightMode
                                "gold" -> Icons.Filled.AutoAwesome
                                else -> Icons.Filled.DarkMode
                            }
                            Icon(tIcon, contentDescription = null, tint = RaqGoldBright, modifier = Modifier.size(15.dp))
                            Text(
                                text = AppThemeMode.fromKey(uiState.themeMode).labelAr,
                                color = RaqTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        // Shimmer Skeleton Loading State
        if (uiState.isHomeLoading && feed == null) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ShimmerBox(modifier = Modifier.fillMaxWidth().height(168.dp), cornerRadius = 22.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(4) {
                            ShimmerBox(modifier = Modifier.weight(1f).height(76.dp), cornerRadius = 16.dp)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ShimmerBox(modifier = Modifier.weight(1f).height(235.dp), cornerRadius = 20.dp)
                        ShimmerBox(modifier = Modifier.weight(1f).height(235.dp), cornerRadius = 20.dp)
                    }
                }
            }
            return@LazyColumn
        }

        if (feed == null && uiState.homeError.isNotBlank()) {
            item {
                EmptyStateBox(
                    icon = Icons.Filled.CloudOff,
                    title = "تعذر تحميل واجهة المتجر",
                    subtitle = uiState.homeError,
                    actionText = "إعادة المحاولة",
                    onAction = { viewModel.refreshAll(silent = false) }
                )
            }
            return@LazyColumn
        }

        if (feed != null) {
            // Clickable Promotional Banners Carousel
            if (feed.banners.isNotEmpty()) {
                item {
                    val pagerState = rememberPagerState(pageCount = { feed.banners.size })
                    LaunchedEffect(feed.banners.size) {
                        if (feed.banners.size > 1) {
                            while (true) {
                                delay(4500)
                                val next = (pagerState.currentPage + 1) % feed.banners.size
                                pagerState.animateScrollToPage(next)
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HorizontalPager(
                            state = pagerState,
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            pageSpacing = 12.dp
                        ) { idx ->
                            val banner = feed.banners[idx]
                            PromoBannerCard(
                                banner = banner,
                                index = idx,
                                onClick = { viewModel.handleBannerClick(banner) }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            repeat(feed.banners.size) { i ->
                                val isCurrent = pagerState.currentPage == i
                                val dotWidth by animateDpAsState(
                                    targetValue = if (isCurrent) 24.dp else 6.dp,
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                    label = "bannerDotW_$i"
                                )
                                val dotColor by animateColorAsState(
                                    targetValue = if (isCurrent) RaqGold else RaqBorderSubtle,
                                    animationSpec = tween(220),
                                    label = "bannerDotC_$i"
                                )
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 3.dp)
                                        .height(6.dp)
                                        .width(dotWidth)
                                        .clip(RoundedCornerShape(50))
                                        .background(dotColor)
                                )
                            }
                        }
                    }
                }
            }

            // Apple-style Trust & Conversion Value Strip (horizontally scrollable, zero clipping)
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Surface(shape = RoundedCornerShape(50), color = RaqCardSurface) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Filled.Verified, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(15.dp))
                                Text("أجهزة أصلية 100%", color = RaqTextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    item {
                        Surface(shape = RoundedCornerShape(50), color = RaqCardSurface) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Filled.LocalShipping, contentDescription = null, tint = RaqGoldBright, modifier = Modifier.size(15.dp))
                                Text("توصيل سريع", color = RaqTextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    item {
                        Surface(shape = RoundedCornerShape(50), color = RaqCardSurface) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Filled.Shield, contentDescription = null, tint = RaqCyan, modifier = Modifier.size(15.dp))
                                Text("ضمان رسمي معتمد", color = RaqTextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            // Quick Services Access Row
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickServicePill(
                        icon = Icons.Filled.AccountBalanceWallet,
                        label = "شحن المحفظة",
                        accent = RaqGold,
                        onClick = { viewModel.openWalletScreen(true) },
                        modifier = Modifier.weight(1f)
                    )
                    QuickServicePill(
                        icon = Icons.Filled.LocalOffer,
                        label = "العروض",
                        accent = RaqEmerald,
                        onClick = { viewModel.openSearchWithFilter("offers") },
                        modifier = Modifier.weight(1f)
                    )
                    QuickServicePill(
                        icon = Icons.Filled.Favorite,
                        label = "المفضلة",
                        accent = RaqCoralRed,
                        onClick = { viewModel.openSearchWithFilter("favorites") },
                        modifier = Modifier.weight(1f)
                    )
                    QuickServicePill(
                        icon = Icons.Filled.ReceiptLong,
                        label = "طلباتي",
                        accent = RaqCyan,
                        onClick = { viewModel.selectTab(BottomNavTab.ORDERS) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Live Payment Gateways Strip (exact server status)
            val liveGateways = uiState.walletState.gateways.ifEmpty { feed.gateways }
                .filter { it.type == "api_gateway" || it.type == "gateway" }
                .sortedBy { if (it.isBlocked) 1 else 0 }
            if (liveGateways.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeaderRow(
                            title = "طرق الدفع المتوفرة",
                            subtitle = "وسائل شحن ودفع معتمدة وآمنة",
                            actionLabel = "شحن المحفظة",
                            onActionClick = { viewModel.openWalletScreen(true) }
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(liveGateways, key = { it.provider }) { gw ->
                                HomeLiveGatewayPill(
                                    gateway = gw,
                                    onClick = { viewModel.openWalletScreen(true) }
                                )
                            }
                        }
                    }
                }
            }

            // Categories Horizontal Strip
            if (feed.categories.isNotEmpty()) {
                item {
                    Column {
                        SectionHeaderRow(
                            title = "أقسام المتجر",
                            subtitle = "تصفح حسب التصنيف",
                            actionLabel = "كل الأقسام",
                            onActionClick = { viewModel.selectTab(BottomNavTab.CATEGORIES) }
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(feed.categories, key = { it.id }) { cat ->
                                CategoryChipCard(
                                    category = cat,
                                    onClick = { viewModel.selectCategoryInTab(cat.id) }
                                )
                            }
                        }
                    }
                }
            }

            // Featured Products
            if (feed.featuredProducts.isNotEmpty()) {
                item {
                    HorizontalProductShowcase(
                        title = "اختيارات مميزة",
                        subtitle = "أفضل منتجات متجر رقميات",
                        products = feed.featuredProducts,
                        uiState = uiState,
                        viewModel = viewModel,
                        onSeeAll = { viewModel.openSearchWithFilter("all") }
                    )
                }
            }

            // Special Offers
            if (feed.offerProducts.isNotEmpty()) {
                item {
                    HorizontalProductShowcase(
                        title = "عروض اليوم",
                        subtitle = "تخفيضات وأسعار تنافسية",
                        products = feed.offerProducts,
                        uiState = uiState,
                        viewModel = viewModel,
                        onSeeAll = { viewModel.openSearchWithFilter("offers") }
                    )
                }
            }

            // Best Sellers
            if (feed.bestSellers.isNotEmpty()) {
                item {
                    HorizontalProductShowcase(
                        title = "الأكثر مبيعاً",
                        subtitle = "المنتجات الأكثر طلباً لدى عملائنا",
                        products = feed.bestSellers,
                        uiState = uiState,
                        viewModel = viewModel,
                        onSeeAll = { viewModel.openSearchWithFilter("all") }
                    )
                }
            }

            // Tech Products
            if (feed.digitalProducts.isNotEmpty()) {
                item {
                    HorizontalProductShowcase(
                        title = "أحدث المنتجات التقنية",
                        subtitle = "تشكيلة مختارة من الأجهزة والمنتجات الموثوقة",
                        products = feed.digitalProducts,
                        uiState = uiState,
                        viewModel = viewModel,
                        onSeeAll = { viewModel.openSearchWithFilter("digital") }
                    )
                }
            }

            // Latest Arrivals Grid (2-column cards inside LazyColumn)
            if (feed.latestProducts.isNotEmpty()) {
                item {
                    SectionHeaderRow(
                        title = "وصل حديثاً",
                        subtitle = "أحدث الإضافات في المتجر",
                        actionLabel = "تصفح الكل",
                        onActionClick = {
                            viewModel.updateSortOption(ProductSortOption.NEWEST)
                            viewModel.openSearchWithFilter("all")
                        }
                    )
                }
                val chunked = feed.latestProducts.chunked(2)
                items(chunked) { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        for (prod in pair) {
                            RaqamiyatProductCard(
                                product = prod,
                                preferredCurrency = uiState.preferredCurrency,
                                sypRate = uiState.sypRate,
                                isFavorite = uiState.favoriteIds.contains(prod.id),
                                onCardClick = { viewModel.openProduct(prod) },
                                onToggleFavorite = { viewModel.toggleFavorite(prod.id) },
                                onQuickAddCart = { viewModel.addToCart(prod, prod.variants.firstOrNull()) },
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
private fun HomeLiveWalletHeroCard(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.horizontalGradient(
                listOf(RaqGold.copy(alpha = 0.55f), RaqCyan.copy(alpha = 0.35f), RaqGold.copy(alpha = 0.25f))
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
            // Subtle ambient radial glow orb
            Box(
                modifier = Modifier
                    .size(140.dp)
                    .align(Alignment.TopEnd)
                    .background(
                        Brush.radialGradient(
                            listOf(RaqGold.copy(alpha = 0.18f), Color.Transparent)
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        PulsingLiveDot(
                            color = if (uiState.isOnline) RaqEmerald else RaqCoralRed,
                            size = 6.dp
                        )
                        Text(
                            text = if (uiState.isAuthenticated) {
                                "أهلاً بك، ${uiState.userProfile.fullName.ifBlank { uiState.userProfile.username.ifBlank { "عميلنا" } }}"
                            } else {
                                "أهلاً بك في متجر رقميات"
                            },
                            color = RaqTextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (uiState.isAuthenticated && uiState.userProfile.isAdmin) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .bounceClick { viewModel.openAdminControlPanel() },
                            shape = RoundedCornerShape(50),
                            color = RaqGold.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, RaqGold.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, tint = RaqGoldBright, modifier = Modifier.size(13.dp))
                                Text("لوحة الإدارة", color = RaqGoldBright, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp)
                            }
                        }
                    }
                }

                if (uiState.isAuthenticated) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "رصيد محفظتك المتاح",
                                color = RaqTextMuted,
                                fontSize = 11.sp
                            )
                            AnimatedBalanceText(
                                amountUsd = uiState.walletState.balanceUsd,
                                preferredCurrency = uiState.preferredCurrency,
                                sypRate = uiState.sypRate,
                                color = RaqGoldBright,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = CurrencyFormatter.formatSecondary(
                                    uiState.walletState.balanceUsd,
                                    uiState.preferredCurrency,
                                    uiState.sypRate
                                ),
                                color = RaqCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .bounceClick { viewModel.refreshAll(silent = false) },
                                shape = RoundedCornerShape(12.dp),
                                color = RaqCardElevated.copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, RaqBorderSubtle)
                            ) {
                                Box(
                                    modifier = Modifier.padding(10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "تحديث البيانات",
                                        tint = RaqCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Button(
                                onClick = { viewModel.openWalletScreen(true) },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = RaqGold,
                                    contentColor = RaqObsidian
                                )
                            ) {
                                Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("شحن الرصيد", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "متجر رقميات للأجهزة والمنتجات التقنية ⚡",
                                color = RaqTextPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "سجّل دخولك لمزامنة رصيدك وطلباتك وبوابات الدفع الفورية.",
                                color = RaqTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { viewModel.openAuthScreen("login") },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RaqGold,
                                contentColor = RaqObsidian
                            )
                        ) {
                            Text("تسجيل الدخول", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeLiveGatewayPill(
    gateway: GatewayModel,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val providerKey = gateway.provider.lowercase()
    val accent = when {
        providerKey.contains("syriatel") -> RaqCoralRed
        providerKey.contains("mtn") -> RaqGoldBright
        providerKey.contains("sham") -> RaqEmerald
        providerKey.contains("paymera") -> RaqCyan
        else -> RaqGold
    }
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .bounceClick(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = RaqCardSurface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color.White.copy(alpha = 0.96f))
                    .padding(3.dp),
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
                    Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = RaqObsidian, modifier = Modifier.size(16.dp))
                }
            }
            Column {
                Text(
                    text = gateway.name,
                    color = RaqTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    maxLines = 1
                )
                val statusTxt = when {
                    gateway.isMaintenanceMode -> "قيد الصيانة"
                    gateway.isComingSoon -> "قريباً"
                    else -> "متاح الآن"
                }
                val statusCol = when {
                    gateway.isMaintenanceMode -> RaqCoralRed
                    gateway.isComingSoon -> RaqGold
                    else -> accent
                }
                Text(
                    text = statusTxt,
                    color = statusCol,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
private fun PromoBannerCard(
    banner: BannerModel,
    index: Int,
    onClick: () -> Unit
) {
    val gradient = if (index % 2 == 0) {
        Brush.linearGradient(listOf(RaqCardSurface, RaqCardElevated))
    } else {
        Brush.linearGradient(listOf(RaqCardElevated, RaqCardSurface))
    }
    val accent = if (index % 2 == 0) RaqGold else RaqCyan

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp)
            .clip(RoundedCornerShape(28.dp))
            .bounceClick(onClick = onClick),
        shape = RoundedCornerShape(28.dp),
        shadowElevation = 4.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(gradient)
        ) {
            // Decorative Ambient Glow Orb
            Box(
                modifier = Modifier
                    .size(160.dp)
                    .align(Alignment.BottomEnd)
                    .background(
                        Brush.radialGradient(
                            listOf(accent.copy(alpha = 0.24f), Color.Transparent)
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                StatusChipBadge(banner.tag, accent)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = banner.title,
                        color = RaqTextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (banner.subtitle.isNotBlank()) {
                        Text(
                            text = banner.subtitle,
                            color = RaqTextSecondary,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = accent.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text("استكشف الآن", color = accent, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        Icon(Icons.Filled.ArrowBack, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickServicePill(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .bounceClick(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = RaqCardSurface
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(accent.copy(alpha = 0.28f), accent.copy(alpha = 0.08f))
                        )
                    )
                    .border(1.dp, accent.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(19.dp))
            }
            Text(
                text = label,
                color = RaqTextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CategoryChipCard(
    category: CategoryModel,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier
            .width(116.dp)
            .clip(RoundedCornerShape(22.dp))
            .bounceClick(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = RaqCardSurface
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(RaqCardElevated)
                    .border(1.dp, RaqGold.copy(alpha = 0.25f), RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (category.imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(category.imageUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = category.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Filled.Category, contentDescription = null, tint = RaqGold)
                }
            }
            Text(
                text = category.name,
                color = RaqTextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${category.productCount} منتج",
                color = RaqCyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun HorizontalProductShowcase(
    title: String,
    subtitle: String,
    products: List<ProductModel>,
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel,
    onSeeAll: () -> Unit
) {
    Column {
        SectionHeaderRow(
            title = title,
            subtitle = subtitle,
            actionLabel = "عرض الكل",
            onActionClick = onSeeAll
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(products, key = { "${title}_${it.id}" }) { prod ->
                RaqamiyatProductCard(
                    product = prod,
                    preferredCurrency = uiState.preferredCurrency,
                    sypRate = uiState.sypRate,
                    isFavorite = uiState.favoriteIds.contains(prod.id),
                    onCardClick = { viewModel.openProduct(prod) },
                    onToggleFavorite = { viewModel.toggleFavorite(prod.id) },
                    onQuickAddCart = { viewModel.addToCart(prod, prod.variants.firstOrNull()) },
                    modifier = Modifier.width(178.dp)
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// 2. CATEGORIES SCREEN (Tab 2)
// ═══════════════════════════════════════════════════════════════════════════
@Composable
fun CategoriesScreen(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    val feed = uiState.homeFeed
    val categories = feed?.categories.orEmpty()
    val activeCatId = uiState.selectedCategoryId
    val filteredProducts = remember(feed, activeCatId) {
        val all = feed?.allProducts.orEmpty()
        if (activeCatId.isBlank()) all else all.filter { it.categoryId == activeCatId }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian)
    ) {
        SectionHeaderRow(
            title = "الأقسام والتصنيفات",
            subtitle = "اختر القسم لاستعراض أحدث الأجهزة والمنتجات التقنية"
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = activeCatId.isBlank(),
                    onClick = { viewModel.selectCategoryInTab("") },
                    label = { Text("الكل (${feed?.allProducts?.size ?: 0})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = RaqGold,
                        selectedLabelColor = RaqObsidian
                    )
                )
            }
            items(categories, key = { it.id }) { cat ->
                FilterChip(
                    selected = activeCatId == cat.id,
                    onClick = { viewModel.selectCategoryInTab(cat.id) },
                    label = { Text("${cat.name} (${cat.productCount})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = RaqGold,
                        selectedLabelColor = RaqObsidian
                    )
                )
            }
        }

        if (filteredProducts.isEmpty()) {
            EmptyStateBox(
                icon = Icons.Filled.Inventory2,
                title = "لا توجد منتجات في هذا القسم حالياً",
                subtitle = "اختر قسماً آخر أو قم بتحديث البيانات."
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredProducts, key = { it.id }) { prod ->
                    RaqamiyatProductCard(
                        product = prod,
                        preferredCurrency = uiState.preferredCurrency,
                        sypRate = uiState.sypRate,
                        isFavorite = uiState.favoriteIds.contains(prod.id),
                        onCardClick = { viewModel.openProduct(prod) },
                        onToggleFavorite = { viewModel.toggleFavorite(prod.id) },
                        onQuickAddCart = { viewModel.addToCart(prod, prod.variants.firstOrNull()) }
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// 3. SEARCH, FILTER & SORT SCREEN (Tab 3)
// ═══════════════════════════════════════════════════════════════════════════
@Composable
fun SearchAndFilterScreen(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    val allProducts = uiState.homeFeed?.allProducts.orEmpty()
    var showSortMenu by remember { mutableStateOf(false) }

    val results = remember(
        allProducts,
        uiState.searchQuery,
        uiState.searchFilterType,
        uiState.searchCategoryId,
        uiState.sortOption,
        uiState.favoriteIds
    ) {
        val q = uiState.searchQuery.trim().lowercase()
        var list = allProducts.filter { p ->
            val matchQuery = q.isEmpty() ||
                p.name.lowercase().contains(q) ||
                p.code.lowercase().contains(q) ||
                p.categoryName.lowercase().contains(q) ||
                p.description.lowercase().contains(q)
            val matchFilter = when (uiState.searchFilterType) {
                "digital" -> p.productType == "digital"
                "offers" -> p.isSale || p.isFeatured
                "favorites" -> uiState.favoriteIds.contains(p.id)
                "in_stock" -> !p.isOutOfStock
                else -> true
            }
            val matchCat = uiState.searchCategoryId.isBlank() || p.categoryId == uiState.searchCategoryId
            matchQuery && matchFilter && matchCat
        }
        list = when (uiState.sortOption) {
            ProductSortOption.FEATURED -> list.sortedByDescending { if (it.isFeatured) 1 else 0 }
            ProductSortOption.NEWEST -> list
            ProductSortOption.PRICE_LOW_HIGH -> list.sortedBy { it.priceUsd }
            ProductSortOption.PRICE_HIGH_LOW -> list.sortedByDescending { it.priceUsd }
        }
        list
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian)
    ) {
        // Search Input + Sort Trigger
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = { viewModel.updateSearchQuery(it) },
                placeholder = { Text("ابحث بالاسم، القسم، أو الكود...", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = RaqGold) },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                            Icon(Icons.Filled.Close, contentDescription = "مسح")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f)
            )

            Box {
                FilledTonalIconButton(
                    onClick = { showSortMenu = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(Icons.Filled.SwapVert, contentDescription = "فرز", tint = RaqGold)
                }
                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { showSortMenu = false }
                ) {
                    ProductSortOption.entries.forEach { opt ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    opt.labelAr,
                                    fontWeight = if (uiState.sortOption == opt) FontWeight.ExtraBold else FontWeight.Normal,
                                    color = if (uiState.sortOption == opt) RaqGold else RaqTextPrimary
                                )
                            },
                            onClick = {
                                viewModel.updateSortOption(opt)
                                showSortMenu = false
                            }
                        )
                    }
                }
            }
        }

        // Quick Filter Chips
        val filters = listOf(
            "all" to "الكل",
            "in_stock" to "المتوفر فقط",
            "offers" to "العروض 🔥",
            "favorites" to "المفضلة ❤️ (${uiState.favoriteIds.size})"
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filters, key = { it.first }) { (key, label) ->
                FilterChip(
                    selected = uiState.searchFilterType == key,
                    onClick = { viewModel.updateSearchFilter(key) },
                    label = { Text(label, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = RaqGold,
                        selectedLabelColor = RaqObsidian
                    )
                )
            }
        }

        Text(
            text = "عدد النتائج: ${results.size} • الفرز: ${uiState.sortOption.labelAr}",
            color = RaqTextSecondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
        )

        if (results.isEmpty()) {
            EmptyStateBox(
                icon = Icons.Filled.SearchOff,
                title = "لا توجد نتائج مطابقة",
                subtitle = "جرب البحث بكلمة أخرى أو إعادة ضبط فلاتر التصفية.",
                actionText = "عرض كافة المنتجات",
                onAction = {
                    viewModel.updateSearchQuery("")
                    viewModel.updateSearchFilter("all")
                    viewModel.updateSearchCategory("")
                }
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(results, key = { it.id }) { prod ->
                    RaqamiyatProductCard(
                        product = prod,
                        preferredCurrency = uiState.preferredCurrency,
                        sypRate = uiState.sypRate,
                        isFavorite = uiState.favoriteIds.contains(prod.id),
                        onCardClick = { viewModel.openProduct(prod) },
                        onToggleFavorite = { viewModel.toggleFavorite(prod.id) },
                        onQuickAddCart = { viewModel.addToCart(prod, prod.variants.firstOrNull()) }
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// 4. FULL NATIVE PRODUCT DETAIL & INSTANT CHECKOUT SCREEN (Section 6 & 8)
// ═══════════════════════════════════════════════════════════════════════════
@Composable
fun ProductDetailScreen(
    product: ProductModel,
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    var selectedVariant by remember(product.id) { mutableStateOf(product.variants.firstOrNull()) }
    var quantity by remember(product.id) { mutableIntStateOf(1) }
    val formValues = remember(product.id) { mutableStateMapOf<String, String>() }
    var showDirectBuySheet by remember { mutableStateOf(false) }
    var showZoomImageDialog by remember(product.id) { mutableStateOf(false) }

    val context = LocalContext.current
    val unitUsd = selectedVariant?.priceUsd ?: product.priceUsd
    val totalUsd = unitUsd * quantity
    val isFav = uiState.favoriteIds.contains(product.id)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 110.dp)
        ) {
            // Immersive Hero Image Header with Radial Glow & Crossfade
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
                    .background(RaqDeepNavy)
            ) {
                if (product.imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(product.imageUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = product.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(listOf(RaqGold.copy(alpha = 0.2f), RaqDeepNavy))
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Bolt, contentDescription = null, tint = RaqGold, modifier = Modifier.size(68.dp))
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(RaqObsidian.copy(alpha = 0.55f), Color.Transparent, RaqObsidian)
                            )
                        )
                )

                // Top Bar inside Product Detail
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { viewModel.closeProductDetail() },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(RaqCardSurface.copy(alpha = 0.88f))
                    ) {
                        Icon(Icons.Filled.ArrowForward, contentDescription = "رجوع", tint = RaqTextPrimary)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (product.imageUrl.isNotBlank()) {
                            IconButton(
                                onClick = { showZoomImageDialog = true },
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(RaqCardSurface.copy(alpha = 0.88f))
                            ) {
                                Icon(Icons.Filled.ZoomIn, contentDescription = "تكبير الصورة", tint = RaqGold)
                            }
                        }
                        IconButton(
                            onClick = { viewModel.toggleFavorite(product.id) },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(RaqCardSurface.copy(alpha = 0.88f))
                        ) {
                            Icon(
                                imageVector = if (isFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = "المفضلة",
                                tint = if (isFav) RaqCoralRed else RaqTextPrimary
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Badges Row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusChipBadge(product.categoryName, RaqCyan)
                    StatusChipBadge(
                        if (product.isOutOfStock) "غير متوفر حالياً" else product.deliveryTimeDisplay,
                        if (product.isOutOfStock) RaqCoralRed else RaqEmerald
                    )
                    if (product.code.isNotBlank()) {
                        StatusChipBadge("#${product.code}", RaqGold)
                    }
                }

                Text(
                    text = product.name,
                    style = MaterialTheme.typography.headlineMedium,
                    color = RaqTextPrimary
                )

                // Trust & Instant Delivery Micro-Badges Strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = RaqCardSurface,
                        border = BorderStroke(1.dp, RaqEmerald.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Filled.Bolt, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("شحن سريع ومضمون", color = RaqTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = RaqCardSurface,
                        border = BorderStroke(1.dp, RaqGold.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = RaqGold, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("ضمان رسمي", color = RaqTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = RaqCardSurface,
                        border = BorderStroke(1.dp, RaqCyan.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = RaqCyan, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("دفع مشفّر", color = RaqTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Animated Rolling Total Price Card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.2.dp, RaqGold.copy(alpha = 0.45f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(listOf(RaqCardSurface, RaqCardElevated))
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("السعر الإجمالي", color = RaqTextSecondary, fontSize = 12.sp)
                                AnimatedBalanceText(
                                    amountUsd = totalUsd,
                                    preferredCurrency = uiState.preferredCurrency,
                                    sypRate = uiState.sypRate,
                                    color = RaqGoldBright,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = CurrencyFormatter.formatSecondary(totalUsd, uiState.preferredCurrency, uiState.sypRate),
                                    color = RaqCyan,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            // Quantity Selector
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FilledTonalIconButton(
                                    onClick = { if (quantity > 1) quantity-- },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "إنقاص")
                                }
                                Text(
                                    text = quantity.toString(),
                                    color = RaqTextPrimary,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 18.sp
                                )
                                FilledTonalIconButton(
                                    onClick = { if (quantity < 50) quantity++ },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "زيادة")
                                }
                            }
                        }
                    }
                }

                // Variants Selection with bounceClick & animated gold border
                if (product.variants.size > 1) {
                    Text("اختر الباقة / الفئة المطلوبة:", style = MaterialTheme.typography.titleMedium, color = RaqTextPrimary)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        product.variants.forEach { v ->
                            val active = selectedVariant?.id == v.id
                            val vBg by animateColorAsState(
                                targetValue = if (active) RaqGold.copy(alpha = 0.12f) else RaqCardSurface,
                                animationSpec = tween(200),
                                label = "varBg_${v.id}"
                            )
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .bounceClick { selectedVariant = v },
                                shape = RoundedCornerShape(16.dp),
                                color = vBg,
                                border = BorderStroke(if (active) 1.8.dp else 1.dp, if (active) RaqGold else RaqBorderSubtle)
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
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        RadioButton(
                                            selected = active,
                                            onClick = { selectedVariant = v },
                                            colors = RadioButtonDefaults.colors(selectedColor = RaqGold)
                                        )
                                        Text(v.name, color = RaqTextPrimary, fontWeight = FontWeight.Bold)
                                    }
                                    Text(
                                        text = CurrencyFormatter.formatPrimary(v.priceUsd, uiState.preferredCurrency, uiState.sypRate),
                                        color = RaqGoldBright,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                }

                // Dynamic Custom Form Schema Inputs (e.g. Device Specs, Notes, Phone)
                if (product.formFields.isNotEmpty()) {
                    Text("البيانات المطلوبة لتنفيذ الخدمة:", style = MaterialTheme.typography.titleMedium, color = RaqTextPrimary)
                    product.formFields.forEach { field ->
                        OutlinedTextField(
                            value = formValues[field.name].orEmpty(),
                            onValueChange = { formValues[field.name] = it },
                            label = { Text(if (field.required) "${field.label} *" else field.label) },
                            placeholder = { Text(field.placeholder) },
                            singleLine = field.type != "textarea",
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Description & Instructions
                if (product.description.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = RaqCardSurface,
                        border = BorderStroke(1.dp, RaqBorderSubtle)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("وصف وتفاصيل المنتج", style = MaterialTheme.typography.titleMedium, color = RaqGold)
                            Text(product.description, style = MaterialTheme.typography.bodyMedium, color = RaqTextSecondary)
                        }
                    }
                }

                if (product.instructions.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(RaqRadius.lg),
                        color = RaqCardSurface
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("معلومات إضافية والضمان", style = MaterialTheme.typography.titleMedium, color = RaqGold)
                            Text(product.instructions, style = MaterialTheme.typography.bodyMedium, color = RaqTextSecondary)
                        }
                    }
                }

                // Related Products Carousel
                val related = remember(product.id, uiState.homeFeed?.allProducts) {
                    uiState.homeFeed?.allProducts.orEmpty()
                        .filter { it.id != product.id && (it.categoryId == product.categoryId || product.categoryId.isBlank()) }
                        .take(6)
                }
                if (related.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("منتجات مشابهة قد تعجبك", style = MaterialTheme.typography.titleMedium, color = RaqTextPrimary)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(related, key = { "rel_${it.id}" }) { rel ->
                                RaqamiyatProductCard(
                                    product = rel,
                                    preferredCurrency = uiState.preferredCurrency,
                                    sypRate = uiState.sypRate,
                                    isFavorite = uiState.favoriteIds.contains(rel.id),
                                    onCardClick = { viewModel.openProduct(rel) },
                                    onToggleFavorite = { viewModel.toggleFavorite(rel.id) },
                                    onQuickAddCart = { viewModel.addToCart(rel, rel.variants.firstOrNull()) },
                                    modifier = Modifier.width(168.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Sticky Action Bar (Add to Cart + Instant Buy)
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter),
            color = RaqDeepNavy,
            border = BorderStroke(1.dp, RaqBorderSubtle)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val missingReq = product.formFields.firstOrNull { it.required && formValues[it.name].isNullOrBlank() }
                        if (missingReq != null) {
                            viewModel.showToast("يرجى إدخال: ${missingReq.label}")
                            return@OutlinedButton
                        }
                        val joined = formValues.entries.joinToString(" | ") { "${it.key}: ${it.value}" }
                        viewModel.addToCart(product, selectedVariant, quantity, joined, openCartImmediately = false)
                    },
                    enabled = !product.isOutOfStock,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, RaqGold),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                ) {
                    Icon(Icons.Filled.AddShoppingCart, contentDescription = null, tint = RaqGoldBright)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("أضف للسلة", color = RaqGoldBright, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        val missingReq = product.formFields.firstOrNull { it.required && formValues[it.name].isNullOrBlank() }
                        if (missingReq != null) {
                            viewModel.showToast("يرجى إدخال الحقل المطلوب: ${missingReq.label}")
                            return@Button
                        }
                        showDirectBuySheet = true
                    },
                    enabled = !product.isOutOfStock && !uiState.isCheckoutBusy,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqObsidian),
                    modifier = Modifier
                        .weight(1.2f)
                        .height(52.dp)
                ) {
                    Icon(Icons.Filled.Bolt, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (product.isOutOfStock) "غير متوفر" else "شراء فوري الآن",
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }

    if (showZoomImageDialog && product.imageUrl.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { showZoomImageDialog = false },
            containerColor = RaqDeepNavy,
            title = {
                Text(product.name, color = RaqTextPrimary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .clip(RoundedCornerShape(RaqRadius.lg))
                        .background(RaqStudioImageBg)
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = product.imageUrl,
                        contentDescription = product.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showZoomImageDialog = false }) {
                    Text("إغلاق", color = RaqGold, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showDirectBuySheet) {
        DirectCheckoutBottomSheet(
            product = product,
            variant = selectedVariant,
            quantity = quantity,
            totalUsd = totalUsd,
            formValues = formValues.toMap(),
            uiState = uiState,
            viewModel = viewModel,
            onDismiss = { showDirectBuySheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DirectCheckoutBottomSheet(
    product: ProductModel,
    variant: VariantModel?,
    quantity: Int,
    totalUsd: Double,
    formValues: Map<String, String>,
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel,
    onDismiss: () -> Unit
) {
    var selectedMethod by remember { mutableStateOf("wallet") }
    var gatewayCurrency by remember { mutableStateOf(uiState.preferredCurrency) }
    var couponCode by remember { mutableStateOf("") }

    val apiGateways = remember(uiState.walletState.gateways, uiState.homeFeed?.gateways) {
        val list = uiState.walletState.gateways.ifEmpty { uiState.homeFeed?.gateways.orEmpty() }
        list.filter { it.type == "api_gateway" || it.type == "gateway" }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = RaqDeepNavy
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("إتمام الشراء الفوري ⚡", style = MaterialTheme.typography.headlineMedium, color = RaqTextPrimary)
            Text(
                text = "${product.name} ${if (variant != null) "• ${variant.name}" else ""} × $quantity",
                color = RaqTextSecondary,
                fontSize = 13.sp
            )

            // Wallet Option
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { selectedMethod = "wallet" },
                shape = RoundedCornerShape(16.dp),
                color = if (selectedMethod == "wallet") RaqGold.copy(alpha = 0.12f) else RaqCardSurface,
                border = BorderStroke(if (selectedMethod == "wallet") 2.dp else 1.dp, if (selectedMethod == "wallet") RaqGold else RaqBorderSubtle)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = RaqGold)
                        Column {
                            Text("محفظة رقميات (خصم فوري)", color = RaqTextPrimary, fontWeight = FontWeight.Bold)
                            Text(
                                text = "رصيدك الحالي: ${CurrencyFormatter.formatPrimary(uiState.walletState.balanceUsd, uiState.preferredCurrency, uiState.sypRate)}",
                                color = RaqEmerald,
                                fontSize = 12.sp
                            )
                        }
                    }
                    RadioButton(selected = selectedMethod == "wallet", onClick = { selectedMethod = "wallet" })
                }
            }

            // Electronic Gateways
            apiGateways.forEach { gw ->
                GatewaySelectorCard(
                    gateway = gw,
                    isSelected = selectedMethod == gw.provider,
                    onClick = {
                        if (!gw.isBlocked) {
                            selectedMethod = gw.provider
                            if (!gw.supportsUsd && gw.supportsSyp) gatewayCurrency = "SYP"
                            else if (gw.supportsUsd && !gw.supportsSyp) gatewayCurrency = "USD"
                        } else {
                            viewModel.showToast(if (gw.isMaintenanceMode) "البوابة قيد الصيانة حالياً" else "البوابة ستتوفر قريباً")
                        }
                    }
                )
            }

            if (selectedMethod != "wallet") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val selGw = apiGateways.firstOrNull { it.provider == selectedMethod }
                    Text("عملة الدفع بالبوابة:", color = RaqTextSecondary, fontSize = 13.sp)
                    if (selGw == null || selGw.supportsUsd) {
                        FilterChip(
                            selected = gatewayCurrency == "USD",
                            onClick = { gatewayCurrency = "USD" },
                            label = { Text("USD $") }
                        )
                    }
                    if (selGw == null || selGw.supportsSyp) {
                        FilterChip(
                            selected = gatewayCurrency == "SYP",
                            onClick = { gatewayCurrency = "SYP" },
                            label = { Text("SYP ل.س") }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = couponCode,
                onValueChange = { couponCode = it },
                label = { Text("كود خصم (اختياري)") },
                leadingIcon = { Icon(Icons.Filled.ConfirmationNumber, contentDescription = null, tint = RaqGold) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    onDismiss()
                    viewModel.executeDirectProductOrder(
                        product = product,
                        variant = variant,
                        quantity = quantity,
                        formInputs = formValues,
                        paymentMethod = selectedMethod,
                        gatewayCurrency = gatewayCurrency,
                        couponCode = couponCode
                    )
                },
                enabled = !uiState.isCheckoutBusy,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqObsidian),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text(
                    text = "تأكيد ودفع ${CurrencyFormatter.formatPrimary(totalUsd, uiState.preferredCurrency, uiState.sypRate)}",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp
                )
            }
        }
    }
}
