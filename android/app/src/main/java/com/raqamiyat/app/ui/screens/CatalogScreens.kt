package com.raqamiyat.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.draw.scale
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
    val searchHints = remember {
        listOf(
            "ابحث عن هاتف، لابتوب أو شاحن أصلي...",
            "جرّب: شاحن سريع PD أو سماعة بلوتوث...",
            "اكتشف عروض اليوم والأجهزة الأكثر مبيعاً..."
        )
    }
    var hintIndex by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(3200)
            hintIndex = (hintIndex + 1) % searchHints.size
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian)
    ) {
        // Subtle living vertical aura wash at top of Home
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(290.dp)
                .background(RaqAmbientAuraBrush)
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 12.dp, bottom = 108.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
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
                    color = RaqGold.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, RaqGold.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("تحديث جديد متاح (${upd.versionName})", color = RaqGoldBright, fontWeight = FontWeight.Bold, fontSize = 14.sp)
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

        // 1. Living Greeting + Unified Control Capsule + Animated Search + Trust Perks Ribbon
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
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PulsingLiveDot(color = RaqCyan, size = 6.dp)
                            Text(
                                text = "توصيل مجاني بحلب بنفس اليوم • ضمان رسمي",
                                color = RaqTextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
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
                                color = RaqGold.copy(alpha = 0.16f),
                                border = BorderStroke(0.8.dp, RaqGold.copy(alpha = 0.35f))
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Filled.AdminPanelSettings, contentDescription = "الإدارة", tint = RaqGoldBright, modifier = Modifier.size(19.dp))
                                }
                            }
                        }

                        // Unified Frosted Currency & Theme Control Capsule
                        Surface(
                            shape = RoundedCornerShape(RaqRadius.pill),
                            color = RaqCardSurface,
                            border = BorderStroke(0.9.dp, RaqGlassRim.copy(alpha = 0.7f)),
                            shadowElevation = 2.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(RaqRadius.pill))
                                        .bounceClick { viewModel.toggleCurrency() },
                                    shape = RoundedCornerShape(RaqRadius.pill),
                                    color = RaqGold.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = if (uiState.preferredCurrency == "SYP") "ل.س" else "$ USD",
                                        color = RaqGoldBright,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .bounceClick { viewModel.cycleThemeMode() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (uiState.themeMode == "light") Icons.Filled.DarkMode else Icons.Filled.LightMode,
                                        contentDescription = "تبديل المظهر",
                                        tint = RaqWarmAmber,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Animated Rotating Prompt Search Capsule
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(RaqRadius.lg))
                        .bounceClick { viewModel.openSearchWithFilter("all") },
                    shape = RoundedCornerShape(RaqRadius.lg),
                    color = RaqCardSurface,
                    border = BorderStroke(1.dp, RaqGlassRim.copy(alpha = 0.75f)),
                    shadowElevation = RaqElevation.sm
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(RaqRadius.md))
                                .background(RaqElectricGradient),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        AnimatedContent(
                            targetState = searchHints[hintIndex],
                            transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(250)) },
                            modifier = Modifier.weight(1f),
                            label = "rotatingSearchHint"
                        ) { currentHint ->
                            Text(
                                text = currentHint,
                                color = RaqTextMuted,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(RaqRadius.pill),
                            color = RaqCardElevated
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = null,
                                tint = RaqCyan,
                                modifier = Modifier.padding(7.dp).size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // Interactive Quick-Perks Ribbon
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    HomeQuickPerkChip(
                        icon = Icons.Filled.LocalShipping,
                        label = "توصيل مجاني بحلب",
                        accent = RaqEmerald,
                        onClick = { viewModel.selectTab(BottomNavTab.CATEGORIES) }
                    )
                }
                item {
                    HomeQuickPerkChip(
                        icon = Icons.Filled.Bolt,
                        label = "عروض سريعة",
                        accent = RaqWarmAmber,
                        onClick = { viewModel.openSearchWithFilter("offers") }
                    )
                }
                item {
                    HomeQuickPerkChip(
                        icon = Icons.Filled.VerifiedUser,
                        label = "أصلية وبضمان",
                        accent = RaqCyan,
                        onClick = { viewModel.openSearchWithFilter("in_stock") }
                    )
                }
                item {
                    HomeQuickPerkChip(
                        icon = Icons.Filled.AccountBalanceWallet,
                        label = "شحن المحفظة",
                        accent = RaqGoldBright,
                        onClick = { viewModel.openWalletScreen(true) }
                    )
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
                                    subtitle = banner.subtitle.ifBlank { "أجهزة أصلية مختارة بعناية مع ضمان حقيقي وتوصيل سريع." },
                                    ctaLabel = banner.ctaLabel.ifBlank {
                                        if (banner.actionType == "wallet") "افتح المحفظة" else "تسوّق الآن"
                                    },
                                    imageUrl = banner.imageUrl.ifBlank { showcaseProd?.imageUrl.orEmpty() },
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

            // 3. Full-Bleed Story Magazine Category Strip (Zero Letterboxing, Crisp Titles)
            if (feed.categories.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeaderRow(
                            title = "تصفح حسب الفئة",
                            subtitle = "اختر القسم المناسب لاكتشاف الأجهزة",
                            actionLabel = "الكل",
                            onActionClick = { viewModel.selectTab(BottomNavTab.CATEGORIES) }
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(feed.categories, key = { it.id }) { cat ->
                                StoryCategoryCard(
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

            // 5. Asymmetric Full-Width Flagship Offer Spotlight (Deep Electric Mesh)
            val flagshipOffer = feed.offerProducts.firstOrNull() ?: feed.bestSellers.firstOrNull()
            if (flagshipOffer != null) {
                item {
                    FlagshipFeatureBanner(
                        product = flagshipOffer,
                        preferredCurrency = uiState.preferredCurrency,
                        sypRate = uiState.sypRate,
                        onClick = { viewModel.openProduct(flagshipOffer) },
                        onQuickAddCart = { viewModel.addToCart(flagshipOffer, flagshipOffer.variants.firstOrNull()) }
                    )
                }
            }

            // 6. Best Sellers / Offers Ranked Horizontal Cards (Distinct Layout Rhythm)
            val secondaryShowcase = if (feed.bestSellers.isNotEmpty()) feed.bestSellers else feed.offerProducts
            if (secondaryShowcase.isNotEmpty()) {
                item {
                    HorizontalProductShowcase(
                        title = if (feed.bestSellers.isNotEmpty()) "الأكثر مبيعاً" else "عروض اليوم",
                        subtitle = "الأكثر ثقة لدى عملاء رقميات",
                        products = secondaryShowcase,
                        uiState = uiState,
                        viewModel = viewModel,
                        rankedLayout = true,
                        onSeeAll = { viewModel.openSearchWithFilter(if (feed.bestSellers.isNotEmpty()) "all" else "offers") }
                    )
                }
            }

            // 7. New Arrivals — Staggered 2-Column Studio Grid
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
                items(chunked.size) { rowIdx ->
                    val pair = chunked[rowIdx]
                    StaggeredEntranceItem(index = rowIdx) {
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

                    // 9. Platform Reviews & Testimonials Showcase (Always Synced with Admin Approvals)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("آراء عملاء رقميات", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text("تقييمات حقيقية ومعتمدة لخدمات المنصة", color = RaqTextMuted, fontSize = 11.5.sp)
                            }
                            Surface(
                                shape = RoundedCornerShape(RaqRadius.pill),
                                color = RaqGold.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, RaqGold.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(RaqRadius.pill))
                                    .bounceClick { viewModel.openPlatformReviewDialog(true) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Filled.Star, contentDescription = null, tint = RaqGold, modifier = Modifier.size(14.dp))
                                    Text("قيّم المنصة", color = RaqGold, fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                                }
                            }
                        }

                        if (feed.platformReviews.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(feed.platformReviews, key = { "plat_${it.id}" }) { rev ->
                                    Surface(
                                        shape = RoundedCornerShape(RaqRadius.lg),
                                        color = RaqCardSurface,
                                        border = BorderStroke(0.8.dp, RaqCardStroke),
                                        modifier = Modifier.width(265.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    repeat(5) { idx ->
                                                        Icon(
                                                            Icons.Filled.Star,
                                                            contentDescription = null,
                                                            tint = if (idx < rev.rating) RaqGold else RaqTextMuted.copy(alpha = 0.25f),
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    }
                                                }
                                                Text(rev.createdAt, color = RaqTextMuted, fontSize = 10.5.sp)
                                            }
                                            Text(
                                                text = "«${rev.text}»",
                                                color = RaqTextPrimary,
                                                fontSize = 12.5.sp,
                                                lineHeight = 19.sp,
                                                maxLines = 4,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (rev.adminReply.isNotBlank()) {
                                                Text(
                                                    text = "رد رقميات: ${rev.adminReply}",
                                                    color = RaqCyan,
                                                    fontSize = 11.sp,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(rev.authorName, color = RaqEmerald, fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                                        }
                                    }
                                }
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(RaqRadius.lg),
                                color = RaqCardSurface,
                                border = BorderStroke(0.8.dp, RaqCardStroke),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(RaqRadius.lg))
                                    .bounceClick { viewModel.openPlatformReviewDialog(true) }
                            ) {
                                Text(
                                    text = "شاركنا تقييمك وتجربتك مع منصة رقميات الآن ⭐",
                                    color = RaqTextSecondary,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }

                    // 10. Official Corporate Identity, Center Address, Maps & Social Media Footer
                    val meta = if (feed.legalMeta.centerAddress.isNotBlank()) feed.legalMeta else uiState.legalPages
                    val socialItems = feed.socialLinks.ifEmpty { uiState.legalPages.socialLinks }
                    Surface(
                        shape = RoundedCornerShape(RaqRadius.xl),
                        color = RaqCardSurface,
                        border = BorderStroke(0.8.dp, RaqCardStroke)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(meta.legalEntity, color = RaqTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 14.5.sp)
                            Text(
                                text = "منصة رقميات (RAQAMIYAT) • سجل تجاري مسجل في حلب رقم ${meta.crNumber}",
                                color = RaqGold,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )

                            Surface(
                                shape = RoundedCornerShape(RaqRadius.md),
                                color = RaqObsidian.copy(alpha = 0.55f),
                                border = BorderStroke(0.8.dp, RaqEmerald.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(RaqRadius.md))
                                    .clickable {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(meta.mapUrl)))
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Filled.LocationOn, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(20.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("مركز رقميات (اضغط للموقع على الخريطة ↗)", color = RaqEmerald, fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                                        Text(meta.centerAddress, color = RaqTextPrimary, fontSize = 12.sp)
                                        Text("عنوان المراسلة: ${meta.mailingAddress}", color = RaqTextSecondary, fontSize = 11.sp)
                                    }
                                }
                            }

                            if (socialItems.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("تواصل معنا عبر القنوات الرسمية:", color = RaqTextMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(socialItems, key = { "home_soc_${it.id}" }) { link ->
                                            Surface(
                                                shape = RoundedCornerShape(RaqRadius.pill),
                                                color = RaqObsidian,
                                                border = BorderStroke(0.8.dp, RaqCardStroke),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(RaqRadius.pill))
                                                    .clickable {
                                                        runCatching {
                                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url)))
                                                        }
                                                    }
                                            ) {
                                                Text(
                                                    text = link.name,
                                                    color = RaqCyan,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.5.sp,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Synced Legal Quick Pills
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val docs = listOf(
                                    "about" to "من نحن",
                                    "privacy" to "الخصوصية",
                                    "terms" to "الشروط والأحكام",
                                    "delivery" to "الشحن والتوصيل",
                                    "refund" to "الاستبدال والضمان"
                                )
                                items(docs, key = { "leg_${it.first}" }) { (docKey, docTitle) ->
                                    Surface(
                                        shape = RoundedCornerShape(RaqRadius.pill),
                                        color = RaqObsidian.copy(alpha = 0.7f),
                                        border = BorderStroke(0.7.dp, RaqBorderSubtle),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(RaqRadius.pill))
                                            .clickable { viewModel.setLegalDoc(docKey) }
                                    ) {
                                        Text(
                                            text = docTitle,
                                            color = RaqTextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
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
}

@Composable
private fun HomeQuickPerkChip(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(RaqRadius.pill))
            .bounceClick(onClick = onClick),
        shape = RoundedCornerShape(RaqRadius.pill),
        color = RaqCardSurface,
        border = BorderStroke(0.8.dp, accent.copy(alpha = 0.28f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(12.dp))
            }
            Text(
                text = label,
                color = RaqTextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp,
                maxLines = 1,
                softWrap = false
            )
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
    val (cleanTitle, _) = remember(title) { cleanDisplayProductTitle(title) }
    val glowPulse = rememberInfiniteTransition(label = "heroAuraPulse")
    val glowAlpha by glowPulse.animateFloat(
        initialValue = 0.22f,
        targetValue = 0.42f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "heroGlowAlpha"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(236.dp)
            .clip(RoundedCornerShape(RaqRadius.xl))
            .bounceClick(onClick = onClick),
        shape = RoundedCornerShape(RaqRadius.xl),
        color = RaqShowcaseSurface,
        border = BorderStroke(1.dp, RaqShowcaseBorder.copy(alpha = 0.85f)),
        shadowElevation = 6.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(RaqShowcaseBrush)
        ) {
            Box(
                modifier = Modifier
                    .size(230.dp)
                    .align(Alignment.TopEnd)
                    .background(
                        Brush.radialGradient(
                            listOf(RaqShowcaseGlowColor.copy(alpha = glowAlpha * 0.72f), RaqCyan.copy(alpha = glowAlpha * 0.25f), Color.Transparent)
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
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
                        color = RaqShowcasePillBg,
                        border = BorderStroke(0.7.dp, RaqShowcasePillBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            PulsingLiveDot(color = RaqCyan, size = 5.dp)
                            Text(
                                text = tag,
                                color = RaqShowcasePillText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp,
                                maxLines = 1
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = cleanTitle,
                            color = RaqShowcaseTextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.5.sp,
                            lineHeight = 24.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                color = RaqShowcaseTextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(RaqRadius.pill))
                            .background(RaqElectricGradient)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(ctaLabel, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, maxLines = 1, softWrap = false)
                            Icon(Icons.Filled.ArrowBack, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }

                if (imageUrl.isNotBlank()) {
                    StudioProductImageStage(
                        imageUrl = imageUrl,
                        contentDescription = cleanTitle,
                        cornerRadius = RaqRadius.lg,
                        imagePadding = 8.dp,
                        modifier = Modifier.size(126.dp)
                    )
                }
            }
        }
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
    val (cleanName, skuBadge) = remember(product.name) { cleanDisplayProductTitle(product.name) }
    val favScale by animateFloatAsState(
        targetValue = if (isFavorite) 1.22f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "wideFavScale"
    )
    Surface(
        modifier = Modifier
            .width(248.dp)
            .clip(RoundedCornerShape(RaqRadius.xl))
            .bounceClick(onClick = onCardClick),
        shape = RoundedCornerShape(RaqRadius.xl),
        color = RaqCardSurface,
        border = BorderStroke(0.9.dp, RaqGlassRim.copy(alpha = 0.65f)),
        shadowElevation = RaqElevation.sm
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(178.dp)
                    .padding(start = 10.dp, end = 10.dp, top = 10.dp)
            ) {
                StudioProductImageStage(
                    imageUrl = product.imageUrl,
                    contentDescription = cleanName,
                    cornerRadius = RaqRadius.lg,
                    imagePadding = 12.dp,
                    modifier = Modifier.fillMaxSize()
                )

                if (product.isSale || product.isOutOfStock) {
                    Box(modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                        StatusChipBadge(
                            text = if (product.isOutOfStock) "نفد المخزون" else "عرض خاص",
                            accent = if (product.isOutOfStock) RaqCoralRed else RaqEmerald
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .bounceClick(onClick = onToggleFavorite),
                    shape = CircleShape,
                    color = RaqGlassTint,
                    border = BorderStroke(0.6.dp, RaqGlassRim.copy(alpha = 0.7f)),
                    shadowElevation = 2.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "المفضلة",
                            tint = if (isFavorite) RaqCoralRed else RaqTextSecondary,
                            modifier = Modifier.size(16.dp).scale(favScale)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = product.categoryName.ifBlank { "مختارات رقميات" },
                        color = RaqCyan,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (skuBadge.isNotBlank()) {
                        Text(text = "#$skuBadge", color = RaqTextMuted, fontSize = 10.sp)
                    }
                }
                Text(
                    text = cleanName,
                    color = RaqTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = CurrencyFormatter.formatPrimary(product.priceUsd, preferredCurrency, sypRate),
                            color = RaqTextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.5.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = CurrencyFormatter.formatSecondary(product.priceUsd, preferredCurrency, sypRate),
                            color = RaqTextMuted,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    MorphingCartButton(
                        inStock = !product.isOutOfStock,
                        compact = false,
                        onAdd = onQuickAddCart
                    )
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
    onClick: () -> Unit,
    onQuickAddCart: () -> Unit
) {
    val (cleanName, _) = remember(product.name) { cleanDisplayProductTitle(product.name) }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(RaqRadius.xl))
            .bounceClick(onClick = onClick),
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                StudioProductImageStage(
                    imageUrl = product.imageUrl,
                    contentDescription = cleanName,
                    cornerRadius = RaqRadius.lg,
                    imagePadding = 8.dp,
                    modifier = Modifier.size(108.dp)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(RaqRadius.pill),
                        color = RaqWarmAmber.copy(alpha = 0.14f),
                        border = BorderStroke(0.6.dp, RaqWarmAmber.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = if (product.isSale) "عرض استثنائي اليوم" else "اختيار المحررين",
                            color = RaqWarmAmber,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.5.sp,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = cleanName,
                        color = RaqShowcaseTextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.5.sp,
                        maxLines = 2,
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
                                color = RaqGold,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 17.5.sp
                            )
                            Text(
                                text = CurrencyFormatter.formatSecondary(product.priceUsd, preferredCurrency, sypRate),
                                color = RaqShowcaseTextSecondary,
                                fontSize = 10.5.sp
                            )
                        }
                        MorphingCartButton(
                            inStock = !product.isOutOfStock,
                            compact = true,
                            onAdd = onQuickAddCart
                        )
                    }
                }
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
    rankedLayout: Boolean = false,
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
            items(products.size, key = { idx -> "${title}_${products[idx].id}" }) { idx ->
                val prod = products[idx]
                if (rankedLayout) {
                    RankedHorizontalProductCard(
                        rank = idx + 1,
                        product = prod,
                        preferredCurrency = uiState.preferredCurrency,
                        sypRate = uiState.sypRate,
                        isFavorite = uiState.favoriteIds.contains(prod.id),
                        onCardClick = { viewModel.openProduct(prod) },
                        onToggleFavorite = { viewModel.toggleFavorite(prod.id) },
                        onQuickAddCart = { viewModel.addToCart(prod, prod.variants.firstOrNull()) }
                    )
                } else {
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
}

// ═══════════════════════════════════════════════════════════════════════════
// 2. CATEGORIES SCREEN — Kinetic Showcase Explorer with Live Filter & Sort
// ═══════════════════════════════════════════════════════════════════════════
@Composable
fun CategoriesScreen(
    uiState: RaqamiyatUiState,
    viewModel: RaqamiyatViewModel
) {
    val feed = uiState.homeFeed
    val categories = feed?.categories.orEmpty()
    val activeCatId = uiState.selectedCategoryId
    val selectedCategory = categories.firstOrNull { it.id == activeCatId }
    var onlyInStock by remember { mutableStateOf(false) }
    var sortByLowestPrice by remember { mutableStateOf<Boolean?>(null) }

    val filteredProducts = remember(feed, activeCatId, onlyInStock, sortByLowestPrice) {
        val all = feed?.allProducts.orEmpty()
        val byCat = if (activeCatId.isBlank()) all else all.filter { it.categoryId == activeCatId }
        val byStock = if (onlyInStock) byCat.filter { !it.isOutOfStock } else byCat
        when (sortByLowestPrice) {
            true -> byStock.sortedBy { it.priceUsd }
            false -> byStock.sortedByDescending { it.priceUsd }
            null -> byStock
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(RaqObsidian)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .background(RaqAmbientAuraBrush)
        )

        Column(modifier = Modifier.fillMaxSize()) {
            // Editorial Category Hero Summary Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = selectedCategory?.name ?: "التصنيفات",
                        color = RaqTextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 25.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        letterSpacing = 0.sp
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusChipBadge("${filteredProducts.size} منتج متاح", RaqCyan)
                        if (activeCatId.isNotBlank()) {
                            Text(
                                text = "عرض جميع الأقسام",
                                color = RaqGoldBright,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                modifier = Modifier.clickable { viewModel.selectCategoryInTab("") }
                            )
                        }
                    }
                }
                Surface(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .bounceClick { viewModel.openSearchWithFilter("all") },
                    shape = CircleShape,
                    color = RaqCardSurface,
                    border = BorderStroke(0.9.dp, RaqGlassRim.copy(alpha = 0.7f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Search, contentDescription = "بحث", tint = RaqGoldBright, modifier = Modifier.size(19.dp))
                    }
                }
            }

            // Sleek Animated Capsule Category Tabs
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    val selected = activeCatId.isBlank()
                    val tabBg by animateColorAsState(if (selected) RaqGold else RaqCardSurface, tween(200), label = "catAllBg")
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(RaqRadius.pill))
                            .bounceClick { viewModel.selectCategoryInTab("") },
                        shape = RoundedCornerShape(RaqRadius.pill),
                        color = tabBg,
                        border = BorderStroke(0.8.dp, if (selected) RaqGoldBright else RaqGlassRim.copy(alpha = 0.65f))
                    ) {
                        Text(
                            text = "الكل",
                            color = if (selected) Color.White else RaqTextPrimary,
                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
                items(categories, key = { it.id }) { cat ->
                    val selected = activeCatId == cat.id
                    val tabBg by animateColorAsState(if (selected) RaqGold else RaqCardSurface, tween(200), label = "catBg_${cat.id}")
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(RaqRadius.pill))
                            .bounceClick { viewModel.selectCategoryInTab(cat.id) },
                        shape = RoundedCornerShape(RaqRadius.pill),
                        color = tabBg,
                        border = BorderStroke(0.8.dp, if (selected) RaqGoldBright else RaqGlassRim.copy(alpha = 0.65f))
                    ) {
                        Text(
                            text = cat.name,
                            color = if (selected) Color.White else RaqTextPrimary,
                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // Inline Quick Sort & Stock Filters Strip
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(RaqRadius.pill))
                            .bounceClick { onlyInStock = !onlyInStock },
                        shape = RoundedCornerShape(RaqRadius.pill),
                        color = if (onlyInStock) RaqEmerald.copy(alpha = 0.16f) else RaqCardElevated,
                        border = BorderStroke(0.7.dp, if (onlyInStock) RaqEmerald.copy(alpha = 0.5f) else RaqBorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (onlyInStock) Icons.Filled.CheckCircle else Icons.Filled.Inventory,
                                contentDescription = null,
                                tint = if (onlyInStock) RaqEmerald else RaqTextMuted,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "المتوفر فقط",
                                color = if (onlyInStock) RaqEmerald else RaqTextSecondary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
                item {
                    val activeLow = sortByLowestPrice == true
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(RaqRadius.pill))
                            .bounceClick { sortByLowestPrice = if (activeLow) null else true },
                        shape = RoundedCornerShape(RaqRadius.pill),
                        color = if (activeLow) RaqCyan.copy(alpha = 0.16f) else RaqCardElevated,
                        border = BorderStroke(0.7.dp, if (activeLow) RaqCyan.copy(alpha = 0.5f) else RaqBorderSubtle)
                    ) {
                        Text(
                            text = "الأقل سعراً ↑",
                            color = if (activeLow) RaqCyan else RaqTextSecondary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                        )
                    }
                }
                item {
                    val activeHigh = sortByLowestPrice == false
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(RaqRadius.pill))
                            .bounceClick { sortByLowestPrice = if (activeHigh) null else false },
                        shape = RoundedCornerShape(RaqRadius.pill),
                        color = if (activeHigh) RaqCyan.copy(alpha = 0.16f) else RaqCardElevated,
                        border = BorderStroke(0.7.dp, if (activeHigh) RaqCyan.copy(alpha = 0.5f) else RaqBorderSubtle)
                    ) {
                        Text(
                            text = "الأعلى سعراً ↓",
                            color = if (activeHigh) RaqCyan else RaqTextSecondary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            if (filteredProducts.isEmpty()) {
                EmptyStateBox(
                    icon = Icons.Filled.Inventory2,
                    title = "لا توجد منتجات مطابقة حالياً",
                    subtitle = "جرّب إزالة الفلاتر أو اختيار قسم آخر."
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 108.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredProducts.size, key = { idx -> filteredProducts[idx].id }) { idx ->
                        val prod = filteredProducts[idx]
                        StaggeredEntranceItem(index = idx % 6) {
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

                // Verified Buyer 5-Star Product Reviews Section
                val revBundle = uiState.selectedProductReviews
                val displayAvg = revBundle?.avgRating ?: product.avgRating
                val displayCnt = revBundle?.reviewsCount ?: product.reviewsCount
                var ratingInput by remember(product.id, revBundle?.userReview?.rating) {
                    mutableIntStateOf(revBundle?.userReview?.rating ?: 5)
                }
                var reviewCommentInput by remember(product.id, revBundle?.userReview?.comment) {
                    mutableStateOf(revBundle?.userReview?.comment.orEmpty())
                }

                Surface(
                    shape = RoundedCornerShape(RaqRadius.lg),
                    color = RaqCardSurface,
                    border = BorderStroke(0.8.dp, RaqCardStroke)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("تقييمات المشترين للمنتج", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
                                Text("تخضع لمراجعة الإدارة قبل النشر", color = RaqTextMuted, fontSize = 11.sp)
                            }
                            Surface(
                                shape = RoundedCornerShape(RaqRadius.pill),
                                color = RaqGold.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = String.format(java.util.Locale.US, "%.1f ★ (%d)", displayAvg, displayCnt),
                                    color = RaqGold,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        if (revBundle?.canReview == true) {
                            Surface(
                                shape = RoundedCornerShape(RaqRadius.md),
                                color = RaqObsidian.copy(alpha = 0.65f),
                                border = BorderStroke(0.8.dp, RaqBorderSubtle)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (revBundle.userReview != null) "تعديل تقييمك للمنتج" else "قيّم هذا المنتج (مشتري موثق)",
                                            color = RaqTextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp
                                        )
                                        revBundle.userReview?.let { ur ->
                                            val stText = when (ur.moderationStatus) {
                                                "approved" -> "منشور"
                                                "rejected" -> "مرفوض"
                                                else -> "بانتظار المراجعة"
                                            }
                                            Text(stText, color = RaqCyan, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                                        }
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        for (s in 1..5) {
                                            IconButton(
                                                onClick = { ratingInput = s },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(
                                                    Icons.Filled.Star,
                                                    contentDescription = null,
                                                    tint = if (s <= ratingInput) RaqGold else RaqTextMuted.copy(alpha = 0.3f),
                                                    modifier = Modifier.size(26.dp)
                                                )
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = reviewCommentInput,
                                        onValueChange = { reviewCommentInput = it },
                                        label = { Text("اكتب تجربتك مع المنتج") },
                                        placeholder = { Text("اذكر رأيك في الجودة، الأداء، وسرعة التوصيل...") },
                                        minLines = 2,
                                        maxLines = 4,
                                        shape = RoundedCornerShape(RaqRadius.md),
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Button(
                                        onClick = { viewModel.submitProductReview(product.id, ratingInput, reviewCommentInput) },
                                        enabled = !uiState.isReviewSubmitBusy,
                                        shape = RoundedCornerShape(RaqRadius.pill),
                                        colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = if (uiState.isReviewSubmitBusy) "جاري الإرسال..." else "إرسال التقييم للمراجعة",
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        if (uiState.isProductReviewsLoading && revBundle == null) {
                            Text("جاري تحميل التقييمات...", color = RaqTextMuted, fontSize = 12.sp)
                        } else if (revBundle != null && revBundle.reviews.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                revBundle.reviews.forEach { rev ->
                                    Surface(
                                        shape = RoundedCornerShape(RaqRadius.md),
                                        color = RaqObsidian.copy(alpha = 0.45f)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(rev.authorName, color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    repeat(5) { idx ->
                                                        Icon(
                                                            Icons.Filled.Star,
                                                            contentDescription = null,
                                                            tint = if (idx < rev.rating) RaqGold else RaqTextMuted.copy(alpha = 0.25f),
                                                            modifier = Modifier.size(13.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(rev.comment, color = RaqTextSecondary, fontSize = 12.5.sp, lineHeight = 19.sp)
                                            if (rev.adminNote.isNotBlank()) {
                                                Text("رد رقميات: ${rev.adminNote}", color = RaqCyan, fontSize = 11.5.sp)
                                            }
                                            Text("${rev.createdAt} • مشتري موثق", color = RaqTextMuted, fontSize = 10.5.sp)
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = "لا توجد تقييمات معتمدة لهذا المنتج حتى الآن.",
                                color = RaqTextMuted,
                                fontSize = 12.sp
                            )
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
