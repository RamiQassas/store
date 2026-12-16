package com.raqamiyat.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.raqamiyat.app.R
import com.raqamiyat.app.model.CurrencyFormatter
import com.raqamiyat.app.model.GatewayModel
import com.raqamiyat.app.model.ProductModel
import com.raqamiyat.app.ui.theme.*

fun Modifier.bounceClick(
    enabled: Boolean = true,
    scaleDown: Float = 0.965f,
    onClick: () -> Unit
): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) scaleDown else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "bounceScale"
    )
    this
        .scale(scale)
        .clickable(
            interactionSource = interactionSource,
            indication = LocalIndication.current,
            enabled = enabled,
            onClick = {
                runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                onClick()
            }
        )
}

@Composable
fun SegmentedOtpBoxes(
    code: String,
    length: Int = 6,
    accent: Color = RaqGold,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (idx in 0 until length) {
            val ch = code.getOrNull(idx)?.toString().orEmpty()
            val isFocused = idx == code.length.coerceAtMost(length - 1) && code.length < length
            val filled = ch.isNotEmpty()
            val borderCol by animateColorAsState(
                targetValue = when {
                    filled -> accent
                    isFocused -> accent.copy(alpha = 0.75f)
                    else -> RaqBorderSubtle
                },
                animationSpec = tween(180),
                label = "otpBoxBorder_$idx"
            )
            val boxScale by animateFloatAsState(
                targetValue = if (filled) 1.04f else 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                label = "otpBoxScale_$idx"
            )
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .scale(boxScale),
                shape = RoundedCornerShape(16.dp),
                color = if (filled) accent.copy(alpha = 0.14f) else RaqCardElevated.copy(alpha = 0.65f),
                border = BorderStroke(if (filled || isFocused) 1.6.dp else 1.dp, borderCol)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = if (filled) ch else "•",
                        color = if (filled) RaqTextPrimary else RaqTextMuted.copy(alpha = 0.45f),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = if (filled) 22.sp else 18.sp
                    )
                }
            }
        }
    }
}

@Composable
fun GoldShimmerSweep(
    modifier: Modifier = Modifier,
    color: Color = RaqGoldBright,
    alpha: Float = 0.14f
) {
    val transition = rememberInfiniteTransition(label = "goldSweep")
    val offsetX by transition.animateFloat(
        initialValue = -500f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "goldSweepX"
    )
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                colors = listOf(Color.Transparent, color.copy(alpha = alpha), Color.Transparent),
                start = Offset(offsetX, 0f),
                end = Offset(offsetX + 280f, 260f)
            )
        )
    )
}

@Composable
fun PulsingLiveDot(
    color: Color = RaqEmerald,
    size: Dp = 8.dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "liveDot")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseScale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.65f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseAlpha"
    )
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size * 2)) {
        Box(
            modifier = Modifier
                .size(size)
                .scale(pulseScale)
                .clip(CircleShape)
                .background(color.copy(alpha = pulseAlpha))
        )
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(color)
        )
    }
}

@Composable
fun AnimatedBalanceText(
    amountUsd: Double,
    preferredCurrency: String,
    sypRate: Double,
    color: Color = RaqGoldBright,
    fontSize: TextUnit = 32.sp,
    fontWeight: FontWeight = FontWeight.ExtraBold
) {
    val animatedUsd by animateFloatAsState(
        targetValue = amountUsd.toFloat(),
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "animatedBalance"
    )
    Text(
        text = CurrencyFormatter.formatPrimary(animatedUsd.toDouble(), preferredCurrency, sypRate),
        color = color,
        fontWeight = fontWeight,
        fontSize = fontSize,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun RaqamiyatBrandLogo(modifier: Modifier = Modifier, compact: Boolean = false) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 34.dp else 44.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(RaqCardElevated),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.raqamiyat_icon),
                contentDescription = "شعار رقميات",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp)
            )
        }
        Column {
            Text(
                text = "رقميات",
                color = RaqTextPrimary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (compact) 17.sp else 20.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (!compact) {
                Text(
                    text = "RAQAMIYAT",
                    color = RaqTextMuted,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    letterSpacing = 1.4.sp,
                    maxLines = 1,
                    softWrap = false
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
    val context = LocalContext.current
    val favScale by animateFloatAsState(
        targetValue = if (isFavorite) 1.22f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "favHeartScale"
    )
    val favColor by animateColorAsState(
        targetValue = if (isFavorite) RaqCoralRed else RaqTextPrimary,
        animationSpec = tween(220),
        label = "favHeartColor"
    )

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .bounceClick(onClick = onCardClick),
        shape = RoundedCornerShape(24.dp),
        color = RaqCardSurface,
        shadowElevation = 2.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Artwork & Badges
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(154.dp)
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
                                Brush.radialGradient(
                                    listOf(RaqCardElevated, RaqDeepNavy)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Devices,
                            contentDescription = null,
                            tint = RaqGold.copy(alpha = 0.55f),
                            modifier = Modifier.size(38.dp)
                        )
                    }
                }

                // Subtle bottom scrim
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, RaqCardSurface.copy(alpha = 0.96f))
                            )
                        )
                )

                // Top-start status badge (shown only when meaningful)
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
                    }
                }

                // Top-end Favorite Heart with spring pop
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(RaqObsidian.copy(alpha = 0.55f))
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "المفضلة",
                        tint = favColor,
                        modifier = Modifier
                            .size(16.dp)
                            .scale(favScale)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = product.categoryName,
                    color = RaqCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = product.name,
                    color = RaqTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    maxLines = 2,
                    minLines = 2,
                    lineHeight = 18.sp,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(3.dp))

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
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = RaqGold,
                            contentColor = RaqObsidian,
                            disabledContainerColor = RaqBorderSubtle
                        ),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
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
            .clip(RoundedCornerShape(50))
            .background(accent.copy(alpha = 0.14f))
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            color = accent,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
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
    val context = LocalContext.current
    val providerKey = gateway.provider.lowercase()
    val providerAccent = when {
        providerKey.contains("syriatel") -> RaqCoralRed
        providerKey.contains("mtn") -> RaqGoldBright
        providerKey.contains("sham") -> RaqEmerald
        providerKey.contains("paymera") -> RaqCyan
        else -> RaqGold
    }
    val borderColor by animateColorAsState(
        targetValue = when {
            gateway.isBlocked -> RaqBorderSubtle.copy(alpha = 0.5f)
            isSelected -> providerAccent
            else -> RaqBorderSubtle
        },
        animationSpec = tween(220),
        label = "gwBorderColor"
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            gateway.isBlocked -> RaqCardSurface.copy(alpha = 0.5f)
            isSelected -> providerAccent.copy(alpha = 0.13f)
            else -> RaqCardSurface
        },
        animationSpec = tween(220),
        label = "gwBgColor"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .bounceClick(enabled = !gateway.isBlocked, onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = bgColor,
        border = if (isSelected) BorderStroke(1.6.dp, borderColor) else null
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
                    .background(Color.White.copy(alpha = 0.96f))
                    .border(1.dp, providerAccent.copy(alpha = if (isSelected) 0.7f else 0.2f), RoundedCornerShape(14.dp))
                    .padding(5.dp),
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
                        fontSize = 14.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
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
                    selectedColor = providerAccent,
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
