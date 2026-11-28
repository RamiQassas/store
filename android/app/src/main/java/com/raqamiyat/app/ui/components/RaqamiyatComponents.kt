package com.raqamiyat.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.raqamiyat.app.model.CurrencyFormatter
import com.raqamiyat.app.model.GatewayModel
import com.raqamiyat.app.model.ProductModel
import com.raqamiyat.app.ui.theme.*

@Composable
fun RaqamiyatBrandLogo(modifier: Modifier = Modifier, compact: Boolean = false) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 36.dp else 44.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(RaqGoldBright, RaqGold, RaqGoldDeep)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Bolt,
                contentDescription = "شعار رقميات",
                tint = RaqObsidian,
                modifier = Modifier.size(if (compact) 22.dp else 26.dp)
            )
        }
        Column {
            Text(
                text = "رقميات",
                color = RaqTextPrimary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (compact) 17.sp else 20.sp
            )
            if (!compact) {
                Text(
                    text = "RAQAMIYAT STORE",
                    color = RaqGold,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    letterSpacing = 1.2.sp
                )
            }
        }
    }
}

@Composable
fun ShimmerBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp
) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val offsetX by transition.animateFloat(
        initialValue = -400f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerX"
    )
    val brush = Brush.linearGradient(
        colors = listOf(
            RaqCardSurface,
            RaqCardElevated.copy(alpha = 0.95f),
            RaqCardSurface
        ),
        start = Offset(offsetX, 0f),
        end = Offset(offsetX + 320f, 220f)
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(brush)
    )
}

@Composable
fun SectionHeaderRow(
    title: String,
    subtitle: String = "",
    actionLabel: String? = "عرض الكل",
    onActionClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Brush.verticalGradient(listOf(RaqGoldBright, RaqGold)))
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = RaqTextPrimary
                )
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = RaqTextSecondary,
                    modifier = Modifier.padding(start = 12.dp, top = 2.dp)
                )
            }
        }
        if (actionLabel != null && onActionClick != null) {
            TextButton(onClick = onActionClick) {
                Text(
                    text = actionLabel,
                    color = RaqGold,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Icon(
                    imageVector = Icons.Filled.ChevronLeft,
                    contentDescription = null,
                    tint = RaqGold,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun RaqamiyatProductCard(
    product: ProductModel,
    preferredCurrency: String,
    sypRate: Double,
    isFavorite: Boolean,
    onCardClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onQuickAddCart: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onCardClick),
        shape = RoundedCornerShape(20.dp),
        color = RaqCardSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (product.isFeatured) RaqGold.copy(alpha = 0.38f) else RaqBorderSubtle
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Artwork & Badges
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(138.dp)
                    .background(RaqDeepNavy)
            ) {
                if (product.imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = product.imageUrl,
                        contentDescription = product.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    listOf(RaqCardElevated, RaqDeepNavy)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = null,
                            tint = RaqGold.copy(alpha = 0.65f),
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }

                // Subtle bottom scrim
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, RaqCardSurface.copy(alpha = 0.92f))
                            )
                        )
                )

                // Top-start status badge
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (product.isOutOfStock) {
                        StatusChipBadge("نفد المخزون", RaqCoralRed)
                    } else if (product.isSale) {
                        StatusChipBadge("عرض خاص", RaqEmerald)
                    } else if (product.isFeatured) {
                        StatusChipBadge("مميز", RaqGold)
                    } else {
                        StatusChipBadge("فوري ⚡", RaqCyan)
                    }
                }

                // Top-end Favorite Heart
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(RaqObsidian.copy(alpha = 0.68f))
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "المفضلة",
                        tint = if (isFavorite) RaqCoralRed else RaqTextPrimary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = product.categoryName,
                    color = RaqCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = product.name,
                    color = RaqTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 2,
                    minLines = 2,
                    lineHeight = 19.sp,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = CurrencyFormatter.formatPrimary(product.priceUsd, preferredCurrency, sypRate),
                            color = RaqGoldBright,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = CurrencyFormatter.formatSecondary(product.priceUsd, preferredCurrency, sypRate),
                            color = RaqTextMuted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    FilledIconButton(
                        onClick = onQuickAddCart,
                        enabled = !product.isOutOfStock,
                        shape = RoundedCornerShape(12.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = RaqGold,
                            contentColor = RaqObsidian,
                            disabledContainerColor = RaqBorderSubtle
                        ),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddShoppingCart,
                            contentDescription = "إضافة للسلة",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StatusChipBadge(text: String, accent: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(RaqObsidian.copy(alpha = 0.84f))
            .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            color = accent,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun GatewaySelectorCard(
    gateway: GatewayModel,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = when {
        gateway.isBlocked -> RaqBorderSubtle.copy(alpha = 0.5f)
        isSelected -> RaqGold
        else -> RaqBorderSubtle
    }
    val bgColor = when {
        gateway.isBlocked -> RaqCardSurface.copy(alpha = 0.5f)
        isSelected -> Color(0xFF1F2418)
        else -> RaqCardSurface
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = bgColor,
        border = BorderStroke(if (isSelected) 1.8.dp else 1.dp, borderColor)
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
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.95f))
                    .padding(5.dp),
                contentAlignment = Alignment.Center
            ) {
                if (gateway.logoUrl.isNotBlank()) {
                    AsyncImage(
                        model = gateway.logoUrl,
                        contentDescription = gateway.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.AccountBalanceWallet,
                        contentDescription = null,
                        tint = RaqObsidian
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = gateway.name,
                        color = if (gateway.isBlocked) RaqTextSecondary else RaqTextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    if (gateway.isMaintenanceMode) {
                        StatusChipBadge("قيد الصيانة", RaqCoralRed)
                    } else if (gateway.isComingSoon) {
                        StatusChipBadge("قريباً", RaqGold)
                    }
                }
                if (gateway.subtitle.isNotBlank()) {
                    Text(
                        text = gateway.subtitle,
                        color = RaqTextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (gateway.supportsUsd) {
                        Text("USD $", color = RaqGold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    if (gateway.supportsSyp) {
                        Text("SYP ل.س", color = RaqCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            RadioButton(
                selected = isSelected && !gateway.isBlocked,
                onClick = onClick,
                enabled = !gateway.isBlocked,
                colors = RadioButtonDefaults.colors(
                    selectedColor = RaqGold,
                    unselectedColor = RaqTextMuted
                )
            )
        }
    }
}

@Composable
fun OfflineStatusBanner(onRetry: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF2B161B),
        border = BorderStroke(1.dp, RaqCoralRed.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Filled.WifiOff, contentDescription = null, tint = RaqCoralRed)
                Column {
                    Text("وضع التصفح بدون إنترنت", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text("المنتجات المخزنة متاحة، والعمليات المالية تتطلب اتصالاً.", color = RaqTextSecondary, fontSize = 11.sp)
                }
            }
            TextButton(onClick = onRetry) {
                Text("إعادة المحاولة", color = RaqGoldBright, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun EmptyStateBox(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(RaqCardElevated)
                .border(1.dp, RaqBorderSubtle, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = RaqGold, modifier = Modifier.size(36.dp))
        }
        Text(title, style = MaterialTheme.typography.titleLarge, color = RaqTextPrimary)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = RaqTextSecondary
        )
        if (actionText != null && onAction != null) {
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqObsidian)
            ) {
                Text(actionText, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}
