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
// 1. NATIVE HOME SCREEN — Editorial Apple-Inspired Premium Tech Experience
// ═══════════════════════════════════════════════════════════════════════════
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    val feed = uiState.homeFeed
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian),
        contentPadding = PaddingValues(top = 12.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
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
                        .padding(horizontal = 20.dp),
                    shape = RoundedCornerShape(RaqRadius.lg),
                    color = RaqGold.copy(alpha = 0.12f)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("تحديث جديد متاح (${upd.versionName})", color = RaqGold, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(upd.releaseNotes, color = RaqTextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Button(
                            onClick = { viewModel.triggerApkSelfUpdate() },
                            colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                            shape = RoundedCornerShape(RaqRadius.pill),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text("تحديث", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // 1. Editorial Greeting + Minimal Quick Controls + Seamless Search
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val firstWord = if (uiState.isAuthenticated) {
                            uiState.userProfile.fullName.ifBlank { uiState.userProfile.username }
                                .trim().split(Regex("\\s+")).firstOrNull().orEmpty()
                        } else ""
                        Text(
                            text = if (firstWord.length in 2..14) "أهلاً، $firstWord" else "أهلاً بك في رقميات",
                            color = RaqTextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 24.sp,
                            letterSpacing = 0.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "هواتف ولابتوبات أصلية بضمان حقيقي",
                            color = RaqTextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (uiState.isAuthenticated && uiState.userProfile.isAdmin) {
                            Surface(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .bounceClick { viewModel.openAdminControlPanel() },
                                shape = CircleShape,
                                color = RaqGold.copy(alpha = 0.14f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Filled.AdminPanelSettings, contentDescription = "الإدارة", tint = RaqGold, modifier = Modifier.size(19.dp))
                                }
                            }
                        }

                        // Compact Currency Switcher Pill
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(RaqRadius.pill))
                                .bounceClick { viewModel.toggleCurrency() },
                            shape = RoundedCornerShape(RaqRadius.pill),
                            color = RaqCardSurface
                        ) {
                            Text(
                                text = if (uiState.preferredCurrency == "SYP") "ل.س" else "USD",
                                color = RaqTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }

                        // Compact Dark/Light Theme Toggle
                        Surface(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .bounceClick { viewModel.cycleThemeMode() },
                            shape = CircleShape,
                            color = RaqCardSurface
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (uiState.themeMode == "light") Icons.Filled.DarkMode else Icons.Filled.LightMode,
                                    contentDescription = "تبديل المظهر",
                                    tint = RaqGold,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                        // Sleek Apple-Style Search Pill
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(RaqRadius.md))
                        .bounceClick { viewModel.openSearchWithFilter("all") },
                    shape = RoundedCornerShape(RaqRadius.md),
                    color = RaqCardSurface,
                    border = BorderStroke(0.8.dp, RaqCardStroke)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = RaqTextMuted, modifier = Modifier.size(20.dp))
                        Text(
                            text = "ابحث عن هاتف، لابتوب، سماعة أو إكسسوار...",
                            color = RaqTextMuted,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(Icons.Filled.Tune, contentDescription = null, tint = RaqGold, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Shimmer Skeleton Loading State
        if (uiState.isHomeLoading && feed == null) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    ShimmerBox(modifier = Modifier.fillMaxWidth().height(280.dp), cornerRadius = RaqRadius.xl)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        repeat(4) {
                            ShimmerBox(modifier = Modifier.weight(1f).height(76.dp), cornerRadius = RaqRadius.md)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ShimmerBox(modifier = Modifier.weight(1f).height(240.dp), cornerRadius = RaqRadius.lg)
                        ShimmerBox(modifier = Modifier.weight(1f).height(240.dp), cornerRadius = RaqRadius.lg)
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
            // 2. Full-Bleed Tall Editorial Hero Showcase (296dp Magazine Card)
            val heroBanners = feed.banners
            val heroProducts = (feed.featuredProducts + feed.offerProducts + feed.latestProducts).distinctBy { it.id }
            if (heroBanners.isNotEmpty() || heroProducts.isNotEmpty()) {
                item {
                    val count = if (heroBanners.isNotEmpty()) heroBanners.size else heroProducts.take(3).size
                    val pagerState = rememberPagerState(pageCount = { count })
                    LaunchedEffect(count) {
                        if (count > 1) {
                            while (true) {
                                delay(5000)
                                val next = (pagerState.currentPage + 1) % count
                                pagerState.animateScrollToPage(next)
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        HorizontalPager(
                            state = pagerState,
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            pageSpacing = 14.dp
                        ) { idx ->
                            val banner = heroBanners.getOrNull(idx)
                            val showcaseProd = heroProducts.getOrNull(idx)
                            if (banner != null) {
                                val cleanTitle = if (banner.title.contains("ShamCash", ignoreCase = true) || banner.title.contains("•")) {
                                    "وسائل دفع مرنة وسريعة"
                                } else banner.title
                                EditorialHeroCard(
                                    tag = banner.tag.ifBlank { "جديد رقميات" },
                                    title = cleanTitle,
                                    subtitle = banner.subtitle.ifBlank { "اختر جهازك القادم بثقة تامة وضمان معتمد." },
                                    ctaLabel = if (banner.actionType == "wallet") "افتح المحفظة" else "تسوّق الآن",
                                    imageUrl = showcaseProd?.imageUrl.orEmpty(),
                                    onClick = { viewModel.handleBannerClick(banner) }
                                )
                            } else if (showcaseProd != null) {
                                EditorialHeroCard(
                                    tag = if (showcaseProd.isSale) "عرض حصري" else "اختيار رقميات",
                                    title = showcaseProd.name,
                                    subtitle = CurrencyFormatter.formatPrimary(showcaseProd.priceUsd, uiState.preferredCurrency, uiState.sypRate),
                                    ctaLabel = "اكتشف الجهاز",
                                    imageUrl = showcaseProd.imageUrl,
                                    onClick = { viewModel.openProduct(showcaseProd) }
                                )
                            }
                        }
                        if (count > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center
                            ) {
                                repeat(count) { i ->
                                    val isCurrent = pagerState.currentPage == i
                                    val dotWidth by animateDpAsState(
                                        targetValue = if (isCurrent) 22.dp else 6.dp,
                                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                        label = "heroDotW_$i"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 3.dp)
                                            .height(5.dp)
                                            .width(dotWidth)
                                            .clip(RoundedCornerShape(RaqRadius.pill))
                                            .background(if (isCurrent) RaqGold else RaqBorderSubtle)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Apple Product Lineup Category Strip (ZERO BOXES — Pure Studio Squircle + Label)
            if (feed.categories.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeaderRow(
                            title = "تصفح حسب الفئة",
                            actionLabel = "الكل",
                            onActionClick = { viewModel.selectTab(BottomNavTab.CATEGORIES) }
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            items(feed.categories, key = { it.id }) { cat ->
                                MinimalCategoryTile(
                                    category = cat,
                                    onClick = { viewModel.selectCategoryInTab(cat.id) }
                                )
                            }
                        }
                    }
                }
            }

            // 4. Wide Editorial Spotlight Cards ("اختيارات رقميات")
            val spotlightList = feed.featuredProducts.ifEmpty { feed.allProducts.take(6) }
            if (spotlightList.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeaderRow(
                            title = "اختيارات رقميات",
                            subtitle = "الأجهزة الأعلى طلباً وتقييماً",
                            actionLabel = "عرض الكل",
                            onActionClick = { viewModel.openSearchWithFilter("all") }
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(spotlightList.take(8), key = { "spot_${it.id}" }) { prod ->
                                WideSpotlightProductCard(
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

            // 5. Asymmetric Full-Width Flagship Offer Spotlight (Breaks Box Monotony)
            val flagshipOffer = feed.offerProducts.firstOrNull() ?: feed.bestSellers.firstOrNull()
            if (flagshipOffer != null) {
                item {
                    FlagshipFeatureBanner(
                        product = flagshipOffer,
                        preferredCurrency = uiState.preferredCurrency,
                        sypRate = uiState.sypRate,
                        onClick = { viewModel.openProduct(flagshipOffer) }
                    )
                }
            }

            // 6. Best Sellers / Offers Horizontal Strip
            val secondaryShowcase = if (feed.bestSellers.isNotEmpty()) feed.bestSellers else feed.offerProducts
            if (secondaryShowcase.isNotEmpty()) {
                item {
                    HorizontalProductShowcase(
                        title = if (feed.bestSellers.isNotEmpty()) "الأكثر مبيعاً" else "عروض اليوم",
                        subtitle = "الأكثر ثقة لدى عملاء رقميات",
                        products = secondaryShowcase,
                        uiState = uiState,
                        viewModel = viewModel,
                        onSeeAll = { viewModel.openSearchWithFilter(if (feed.bestSellers.isNotEmpty()) "all" else "offers") }
                    )
                }
            }

            // 7. New Arrivals — Clean 2-Column Studio Grid
            val gridProducts = feed.latestProducts.ifEmpty { feed.allProducts.take(8) }
            if (gridProducts.isNotEmpty()) {
                item {
                    SectionHeaderRow(
                        title = "وصل حديثاً",
                        subtitle = "أحدث الإصدارات التقنية في المتجر",
                        actionLabel = "تصفح الكل",
                        onActionClick = {
                            viewModel.updateSortOption(ProductSortOption.NEWEST)
                            viewModel.openSearchWithFilter("all")
                        }
                    )
                }
                val chunked = gridProducts.take(8).chunked(2)
                items(chunked) { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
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

            // 8. Minimal Trusted Payments & Store Guarantees Footer (Zero Heavy Boxes)
            val liveGateways = uiState.walletState.gateways.ifEmpty { feed.gateways }
                .filter { it.type == "api_gateway" || it.type == "gateway" }
                .sortedBy { if (it.isBlocked) 1 else 0 }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.6f), thickness = 0.7.dp)

                    if (liveGateways.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("بوابات الدفع المعتمدة", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(
                                    text = "شحن المحفظة",
                                    color = RaqGold,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    modifier = Modifier.clickable { viewModel.openWalletScreen(true) }
                                )
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(liveGateways, key = { it.provider }) { gw ->
                                    HomeLiveGatewayPill(
                                        gateway = gw,
                                        onClick = { viewModel.openWalletScreen(true) }
                                    )
                                }
                            }
                        }
                    }

                    // Minimal 3-Column Trust Promises (Borderless)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MinimalTrustItem(icon = Icons.Filled.Verified, label = "أصلية 100%", tint = RaqEmerald, modifier = Modifier.weight(1f))
                        MinimalTrustItem(icon = Icons.Filled.Shield, label = "ضمان معتمد", tint = RaqGold, modifier = Modifier.weight(1f))
                        MinimalTrustItem(icon = Icons.Filled.LocalShipping, label = "شحن موثوق", tint = RaqCyan, modifier = Modifier.weight(1f))
                    }

                    // Subtle Direct Support CTA
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(RaqRadius.lg))
                            .bounceClick { viewModel.openSupportChat() },
                        shape = RoundedCornerShape(RaqRadius.lg),
                        color = RaqCardSurface
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PulsingLiveDot(color = RaqEmerald, size = 7.dp)
                                Column {
                                    Text("تحتاج مساعدة في اختيار جهازك؟", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text("فريق رقميات متواجد للدردشة المباشرة الآن", color = RaqTextSecondary, fontSize = 11.5.sp)
                                }
                            }
                            Icon(Icons.Filled.ChevronLeft, contentDescription = null, tint = RaqTextMuted, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorialHeroCard(
    tag: String,
    title: String,
    subtitle: String,
    ctaLabel: String,
    imageUrl: String,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(232.dp)
            .clip(RoundedCornerShape(RaqRadius.xl))
            .bounceClick(onClick = onClick),
        shape = RoundedCornerShape(RaqRadius.xl),
        color = Color(0xFF0A0D16),
        shadowElevation = 6.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF090C14), Color(0xFF101B33), Color(0xFF081428))
                    )
                )
        ) {
            Box(
                modifier = Modifier
                    .size(210.dp)
                    .align(Alignment.TopEnd)
                    .background(
                        Brush.radialGradient(
                            listOf(Color(0xFF0A84FF).copy(alpha = 0.28f), Color.Transparent)
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1.25f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = RoundedCornerShape(RaqRadius.pill),
                        color = Color(0xFF0A84FF).copy(alpha = 0.22f)
                    ) {
                        Text(
                            text = tag,
                            color = Color(0xFF7AC0FF),
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = title,
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp,
                            lineHeight = 27.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                color = Color(0xFFB7C3DA),
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(RaqRadius.pill),
                        color = Color(0xFF0A84FF)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(ctaLabel, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1, softWrap = false)
                            Icon(Icons.Filled.ArrowBack, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                        }
                    }
                }

                if (imageUrl.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .size(124.dp)
                            .clip(RoundedCornerShape(RaqRadius.lg))
                            .background(Color.White)
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(imageUrl)
                                .crossfade(true)
                                .build(),
                            contentDescription = title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalCategoryTile(
    category: CategoryModel,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .width(74.dp)
            .bounceClick(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(RaqStudioImageBg)
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            if (category.imageUrl.isNotBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(category.imageUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = category.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Filled.Devices, contentDescription = null, tint = RaqGold, modifier = Modifier.size(28.dp))
            }
        }
        Text(
            text = category.name,
            color = RaqTextPrimary,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun WideSpotlightProductCard(
    product: ProductModel,
    preferredCurrency: String,
    sypRate: Double,
    isFavorite: Boolean,
    onCardClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onQuickAddCart: () -> Unit
) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier
            .width(248.dp)
            .clip(RoundedCornerShape(RaqRadius.xl))
            .bounceClick(onClick = onCardClick),
        shape = RoundedCornerShape(RaqRadius.xl),
        color = RaqCardSurface,
        border = BorderStroke(0.8.dp, RaqCardStroke),
        shadowElevation = RaqElevation.sm
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(186.dp)
                    .background(RaqStudioImageBg)
                    .padding(18.dp)
            ) {
                if (product.imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(product.imageUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = product.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Devices,
                        contentDescription = null,
                        tint = RaqTextMuted,
                        modifier = Modifier.size(44.dp).align(Alignment.Center)
                    )
                }

                if (product.isSale || product.isOutOfStock) {
                    Surface(
                        modifier = Modifier.align(Alignment.TopStart),
                        shape = RoundedCornerShape(RaqRadius.pill),
                        color = if (product.isOutOfStock) RaqCoralRed else RaqGold
                    ) {
                        Text(
                            text = if (product.isOutOfStock) "نفد المخزون" else "عرض",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(32.dp)
                        .clip(CircleShape)
                        .bounceClick(onClick = onToggleFavorite),
                    shape = CircleShape,
                    color = RaqCardSurface.copy(alpha = 0.92f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "المفضلة",
                            tint = if (isFavorite) RaqCoralRed else RaqTextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = product.name,
                    color = RaqTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = CurrencyFormatter.formatPrimary(product.priceUsd, preferredCurrency, sypRate),
                            color = RaqTextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp
                        )
                        Text(
                            text = CurrencyFormatter.formatSecondary(product.priceUsd, preferredCurrency, sypRate),
                            color = RaqTextMuted,
                            fontSize = 11.sp
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .bounceClick(enabled = !product.isOutOfStock, onClick = onQuickAddCart),
                        shape = CircleShape,
                        color = if (product.isOutOfStock) RaqBorderSubtle else RaqGold
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "أضف للسلة",
                                tint = RaqOnPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FlagshipFeatureBanner(
    product: ProductModel,
    preferredCurrency: String,
    sypRate: Double,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(RaqRadius.xl))
            .bounceClick(onClick = onClick),
        shape = RoundedCornerShape(RaqRadius.xl),
        color = RaqCardSurface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(112.dp)
                    .clip(RoundedCornerShape(RaqRadius.lg))
                    .background(RaqStudioImageBg)
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                if (product.imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(product.imageUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = product.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Filled.Devices, contentDescription = null, tint = RaqGold, modifier = Modifier.size(36.dp))
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (product.isSale) "العرض الأبرز اليوم" else "جهاز مميز",
                    color = RaqGold,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp
                )
                Text(
                    text = product.name,
                    color = RaqTextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = CurrencyFormatter.formatPrimary(product.priceUsd, preferredCurrency, sypRate),
                    color = RaqTextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp
                )
                Text(
                    text = "اكتشف المواصفات ←",
                    color = RaqGold,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun MinimalTrustItem(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            color = RaqTextSecondary,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun HomeLiveGatewayPill(
    gateway: GatewayModel,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(RaqRadius.md))
            .bounceClick(onClick = onClick),
        shape = RoundedCornerShape(RaqRadius.md),
        color = RaqCardSurface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White)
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
                    Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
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
                    gateway.isComingSoon -> RaqTextMuted
                    else -> RaqEmerald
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
private fun HorizontalProductShowcase(
    title: String,
    subtitle: String,
    products: List<ProductModel>,
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel,
    onSeeAll: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeaderRow(
            title = title,
            subtitle = subtitle,
            actionLabel = "عرض الكل",
            onActionClick = onSeeAll
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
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
                    modifier = Modifier.width(176.dp)
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// 2. CATEGORIES SCREEN — Apple Store Lineup Explorer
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "التصنيفات",
                color = RaqTextPrimary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 27.sp,
                maxLines = 1,
                softWrap = false,
                letterSpacing = 0.sp
            )
            Text(
                text = "${filteredProducts.size} منتج متاح للتصفح",
                color = RaqTextSecondary,
                fontSize = 13.sp
            )
        }

        // Sleek Capsule Category Tabs (Zero Clunky Default Chips)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                val selected = activeCatId.isBlank()
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(RaqRadius.pill))
                        .bounceClick { viewModel.selectCategoryInTab("") },
                    shape = RoundedCornerShape(RaqRadius.pill),
                    color = if (selected) RaqGold else RaqCardSurface
                ) {
                    Text(
                        text = "الكل",
                        color = if (selected) RaqOnPrimary else RaqTextPrimary,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                    )
                }
            }
            items(categories, key = { it.id }) { cat ->
                val selected = activeCatId == cat.id
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(RaqRadius.pill))
                        .bounceClick { viewModel.selectCategoryInTab(cat.id) },
                    shape = RoundedCornerShape(RaqRadius.pill),
                    color = if (selected) RaqGold else RaqCardSurface
                ) {
                    Text(
                        text = cat.name,
                        color = if (selected) RaqOnPrimary else RaqTextPrimary,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 13.sp,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (filteredProducts.isEmpty()) {
            EmptyStateBox(
                icon = Icons.Filled.Inventory2,
                title = "لا توجد منتجات في هذا القسم حالياً",
                subtitle = "اختر قسماً آخر أو قم بتحديث البيانات."
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 108.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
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
// 3. SEARCH, LIVE SUGGESTIONS, FILTER & SORT SCREEN
// ═══════════════════════════════════════════════════════════════════════════
@Composable
fun SearchAndFilterScreen(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    val context = LocalContext.current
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
        // Editorial Search Title + Back + Sort Trigger (LetterSpacing 0.sp so "البحث" NEVER splits!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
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
                        .bounceClick { viewModel.closeSearchScreen() },
                    shape = CircleShape,
                    color = RaqCardSurface,
                    border = BorderStroke(0.8.dp, RaqCardStroke)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.ArrowForward, contentDescription = "رجوع", tint = RaqTextPrimary, modifier = Modifier.size(19.dp))
                    }
                }
                Text(
                    text = "البحث",
                    color = RaqTextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 24.sp,
                    maxLines = 1,
                    softWrap = false,
                    letterSpacing = 0.sp
                )
            }

            Box {
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(RaqRadius.pill))
                        .bounceClick { showSortMenu = true },
                    shape = RoundedCornerShape(RaqRadius.pill),
                    color = RaqCardSurface,
                    border = BorderStroke(0.8.dp, RaqCardStroke)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Filled.SwapVert, contentDescription = "فرز", tint = RaqGold, modifier = Modifier.size(16.dp))
                        Text(
                            text = uiState.sortOption.labelAr,
                            color = RaqTextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { showSortMenu = false },
                    modifier = Modifier.background(RaqDeepNavy)
                ) {
                    ProductSortOption.entries.forEach { opt ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    opt.labelAr,
                                    fontWeight = if (uiState.sortOption == opt) FontWeight.Bold else FontWeight.Normal,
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

        // Sleek Borderless Search Input
        TextField(
            value = uiState.searchQuery,
            onValueChange = { viewModel.updateSearchQuery(it) },
            placeholder = { Text("ابحث عن هاتف، لابتوب، سماعة أو إكسسوار...", color = RaqTextMuted, fontSize = 14.sp) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = RaqTextMuted, modifier = Modifier.size(20.dp)) },
            trailingIcon = {
                if (uiState.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "مسح", tint = RaqTextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(RaqRadius.md),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = RaqCardSurface,
                unfocusedContainerColor = RaqCardSurface,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedTextColor = RaqTextPrimary,
                unfocusedTextColor = RaqTextPrimary,
                cursorColor = RaqGold
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Sleek Capsule Filter Tabs
        val filters = listOf(
            "all" to "الكل",
            "in_stock" to "المتوفر",
            "offers" to "العروض",
            "favorites" to "المفضلة (${uiState.favoriteIds.size})"
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filters, key = { it.first }) { (key, label) ->
                val selected = uiState.searchFilterType == key
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(RaqRadius.pill))
                        .bounceClick { viewModel.updateSearchFilter(key) },
                    shape = RoundedCornerShape(RaqRadius.pill),
                    color = if (selected) RaqGold else RaqCardSurface,
                    border = if (!selected) BorderStroke(0.8.dp, RaqCardStroke) else null
                ) {
                    Text(
                        text = label,
                        color = if (selected) RaqOnPrimary else RaqTextPrimary,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Trending Quick Tags when Search Query is Empty (Clean single-mode layout, ZERO overlapped grid!)
        if (uiState.searchQuery.isBlank()) {
            val quickTags = listOf("iPhone", "Samsung", "شاحن", "سماعة", "لابتوب")
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(quickTags) { tag ->
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(RaqRadius.pill))
                            .bounceClick { viewModel.updateSearchQuery(tag) },
                        shape = RoundedCornerShape(RaqRadius.pill),
                        color = RaqCardElevated
                    ) {
                        Text(
                            text = tag,
                            color = RaqTextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        Text(
            text = "${results.size} نتيجة متاحة",
            color = RaqTextMuted,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp)
        )

        if (results.isEmpty()) {
            EmptyStateBox(
                icon = Icons.Filled.SearchOff,
                title = "لا توجد نتائج مطابقة",
                subtitle = "جرّب البحث بكلمة أخرى أو إعادة ضبط الفلاتر.",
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
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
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
// 4. PRODUCT DETAIL SCREEN — Apple Studio Product Showcase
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
                .padding(bottom = 112.dp)
        ) {
            // Pure Studio Product Image Gallery Canvas (Tap to Zoom)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(330.dp)
                    .background(RaqStudioImageBg)
                    .clickable(enabled = product.imageUrl.isNotBlank()) { showZoomImageDialog = true }
            ) {
                if (product.imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(product.imageUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = product.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 28.dp, vertical = 44.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Devices,
                        contentDescription = null,
                        tint = RaqTextMuted,
                        modifier = Modifier.size(64.dp).align(Alignment.Center)
                    )
                }

                // Floating Minimal Top Controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .bounceClick { viewModel.closeProductDetail() },
                        shape = CircleShape,
                        color = RaqCardSurface.copy(alpha = 0.92f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.ArrowForward, contentDescription = "رجوع", tint = RaqTextPrimary, modifier = Modifier.size(20.dp))
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (product.imageUrl.isNotBlank()) {
                            Surface(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .bounceClick { showZoomImageDialog = true },
                                shape = CircleShape,
                                color = RaqCardSurface.copy(alpha = 0.92f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Filled.ZoomIn, contentDescription = "تكبير الصورة", tint = RaqGold, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .bounceClick { viewModel.toggleFavorite(product.id) },
                            shape = CircleShape,
                            color = RaqCardSurface.copy(alpha = 0.92f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = "المفضلة",
                                    tint = if (isFav) RaqCoralRed else RaqTextPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Editorial Content Body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Eyebrow Category + Stock Indicator
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = product.categoryName.ifBlank { "أجهزة رقميات" },
                        color = RaqGold,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (product.isOutOfStock) RaqCoralRed else RaqEmerald)
                        )
                        Text(
                            text = if (product.isOutOfStock) "غير متوفر حالياً" else product.deliveryTimeDisplay.ifBlank { "متوفر الآن" },
                            color = if (product.isOutOfStock) RaqCoralRed else RaqEmerald,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }

                // Product Title
                Text(
                    text = product.name,
                    color = RaqTextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 24.sp,
                    lineHeight = 32.sp,
                    letterSpacing = 0.sp
                )

                // Clean Price + Quantity Stepper Row (Zero Boxy Borders)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        AnimatedBalanceText(
                            amountUsd = totalUsd,
                            preferredCurrency = uiState.preferredCurrency,
                            sypRate = uiState.sypRate,
                            color = RaqTextPrimary,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = CurrencyFormatter.formatSecondary(totalUsd, uiState.preferredCurrency, uiState.sypRate),
                            color = RaqTextMuted,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    // Sleek Capsule Quantity Stepper
                    Surface(
                        shape = RoundedCornerShape(RaqRadius.pill),
                        color = RaqCardSurface
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IconButton(
                                onClick = { if (quantity > 1) quantity-- },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Filled.Remove, contentDescription = "إنقاص", tint = RaqTextPrimary, modifier = Modifier.size(18.dp))
                            }
                            Text(
                                text = quantity.toString(),
                                color = RaqTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            IconButton(
                                onClick = { if (quantity < 50) quantity++ },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "زيادة", tint = RaqGold, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                // Minimal Hairline Trust Promises Strip (Zero Boxes)
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.55f), thickness = 0.6.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MinimalTrustItem(icon = Icons.Filled.Verified, label = "أصلي 100%", tint = RaqEmerald, modifier = Modifier.weight(1f))
                        MinimalTrustItem(icon = Icons.Filled.Shield, label = "ضمان رسمي", tint = RaqGold, modifier = Modifier.weight(1f))
                        MinimalTrustItem(icon = Icons.Filled.LocalShipping, label = "شحن موثوق", tint = RaqCyan, modifier = Modifier.weight(1f))
                    }
                    HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.55f), thickness = 0.6.dp)
                }

                // Apple-Style Option / Variant Selector
                if (product.variants.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("اختر المواصفة", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            product.variants.forEach { v ->
                                val active = selectedVariant?.id == v.id
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(RaqRadius.md))
                                        .bounceClick { selectedVariant = v },
                                    shape = RoundedCornerShape(RaqRadius.md),
                                    color = if (active) RaqGold.copy(alpha = 0.10f) else RaqCardSurface,
                                    border = BorderStroke(
                                        width = if (active) 1.8.dp else 1.dp,
                                        color = if (active) RaqGold else RaqBorderSubtle
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = v.name,
                                            color = RaqTextPrimary,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 14.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = CurrencyFormatter.formatPrimary(v.priceUsd, uiState.preferredCurrency, uiState.sypRate),
                                            color = if (active) RaqGold else RaqTextSecondary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Dynamic Custom Form Schema Inputs (e.g. Device Specs, Notes, Phone)
                if (product.formFields.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("ملاحظات ومواصفات الطلب", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        product.formFields.forEach { field ->
                            OutlinedTextField(
                                value = formValues[field.name].orEmpty(),
                                onValueChange = { formValues[field.name] = it },
                                label = { Text(if (field.required) "${field.label} *" else field.label) },
                                placeholder = { Text(field.placeholder) },
                                singleLine = field.type != "textarea",
                                shape = RoundedCornerShape(RaqRadius.md),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                // Clean Editorial Description & Warranty (No Heavy Borders)
                if (product.description.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("نظرة عامة والمواصفات", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(
                            text = product.description,
                            color = RaqTextSecondary,
                            fontSize = 14.sp,
                            lineHeight = 22.sp
                        )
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
                            Text("التوصيل والضمان", color = RaqGold, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(product.instructions, color = RaqTextSecondary, fontSize = 13.5.sp, lineHeight = 20.sp)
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
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("منتجات مشابهة", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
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

        // Sleek Bottom Sticky Purchase Bar
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter),
            color = RaqDeepNavy
        ) {
            Column {
                HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.55f), thickness = 0.6.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(RoundedCornerShape(RaqRadius.pill))
                            .bounceClick(enabled = !product.isOutOfStock) {
                                val missingReq = product.formFields.firstOrNull { it.required && formValues[it.name].isNullOrBlank() }
                                if (missingReq != null) {
                                    viewModel.showToast("يرجى إدخال: ${missingReq.label}")
                                    return@bounceClick
                                }
                                val joined = formValues.entries.joinToString(" | ") { "${it.key}: ${it.value}" }
                                viewModel.addToCart(product, selectedVariant, quantity, joined, openCartImmediately = false)
                            },
                        shape = RoundedCornerShape(RaqRadius.pill),
                        color = RaqCardElevated
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Filled.AddShoppingCart, contentDescription = null, tint = RaqTextPrimary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("أضف للسلة", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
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
                        shape = RoundedCornerShape(RaqRadius.pill),
                        colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                        modifier = Modifier
                            .weight(1.25f)
                            .height(52.dp)
                    ) {
                        Text(
                            text = if (product.isOutOfStock) "غير متوفر" else "شراء مباشر ⚡",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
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
    var deliveryInput by remember {
        mutableStateOf(DeliveryAddressInput(governorateCode = "aleppo", governorateName = "حلب", area = "الفرقان"))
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
    val grandTotalUsd = totalUsd + shippingFeeUsd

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

            // Syrian Governorate / District / Optional Details + Mandatory Google Maps GPS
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

            if (shippingFeeUsd > 0.0) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("رسوم الشحن (${deliveryInput.governorateName})", color = RaqTextSecondary, fontSize = 12.5.sp)
                    Text(
                        text = CurrencyFormatter.formatPrimary(shippingFeeUsd, uiState.preferredCurrency, uiState.sypRate),
                        color = RaqGold,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp
                    )
                }
            }

            Button(
                onClick = {
                    if (deliveryInput.area.isBlank()) {
                        viewModel.showToast("يرجى اختيار أو كتابة المنطقة السكنية أولاً 📍")
                        return@Button
                    }
                    if (deliveryInput.googleMapsUrl.isBlank()) {
                        highlightMissingGps = true
                        viewModel.showToast("يرجى الضغط على زر مشاركة الموقع عبر خرائط Google لإتمام الطلب 📍")
                        return@Button
                    }
                    onDismiss()
                    viewModel.executeDirectProductOrder(
                        product = product,
                        variant = variant,
                        quantity = quantity,
                        formInputs = formValues,
                        paymentMethod = selectedMethod,
                        gatewayCurrency = gatewayCurrency,
                        couponCode = couponCode,
                        delivery = deliveryInput
                    )
                },
                enabled = !uiState.isCheckoutBusy,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqObsidian),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 54.dp)
            ) {
                Text(
                    text = "تأكيد ودفع ${CurrencyFormatter.formatPrimary(grandTotalUsd, uiState.preferredCurrency, uiState.sypRate)}",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
