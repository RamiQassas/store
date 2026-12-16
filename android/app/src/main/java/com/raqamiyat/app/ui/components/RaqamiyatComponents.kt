package com.raqamiyat.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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

/**
 * Tactile Apple-style press spring + subtle haptic feedback for all interactive elements.
 */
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

/**
 * LTR-enforced 6-digit visual OTP boxes so numbers ALWAYS appear Left-to-Right (e.g. 2 0 7 1 0 9)
 * even inside an RTL Arabic screen.
 */
@Composable
fun SegmentedOtpBoxes(
    code: String,
    length: Int = 6,
    accent: Color = RaqGold,
    modifier: Modifier = Modifier
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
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
                        isFocused -> accent.copy(alpha = 0.8f)
                        else -> RaqBorderSubtle
                    },
                    animationSpec = tween(RaqMotion.Fast),
                    label = "otpBoxBorder_$idx"
                )
                val boxScale by animateFloatAsState(
                    targetValue = if (filled) 1.03f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "otpBoxScale_$idx"
                )
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .scale(boxScale),
                    shape = RoundedCornerShape(RaqRadius.md),
                    color = if (filled) accent.copy(alpha = 0.14f) else RaqCardElevated,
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
}

/**
 * Single Unified Tappable 6-Digit OTP Input (eliminates duplicate text fields).
 * Tapping anywhere on the 6 LTR digit boxes opens the numeric keypad directly.
 */
@Composable
fun EditableSegmentedOtpInput(
    code: String,
    onCodeChange: (String) -> Unit,
    accent: Color = RaqGold,
    length: Int = 6,
    onPasteClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(RaqRadius.md))
                .clickable { runCatching { focusRequester.requestFocus() } }
        ) {
            SegmentedOtpBoxes(code = code, length = length, accent = accent)
            BasicTextField(
                value = code,
                onValueChange = { raw ->
                    val filtered = com.raqamiyat.app.model.DigitNormalizer.digitsOnly(raw, length)
                    onCodeChange(filtered)
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                cursorBrush = SolidColor(Color.Transparent),
                textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp),
                modifier = Modifier
                    .matchParentSize()
                    .alpha(0.01f)
                    .focusRequester(focusRequester)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "اضغط على المربعات لإدخال الرمز المكون من $length أرقام",
                color = RaqTextMuted,
                fontSize = 11.5.sp
            )
            if (onPasteClick != null) {
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(RaqRadius.pill))
                        .bounceClick(onClick = onPasteClick),
                    shape = RoundedCornerShape(RaqRadius.pill),
                    color = accent.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Filled.ContentPaste, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                        Text("لصق الرمز", color = accent, fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun GoldShimmerSweep(
    modifier: Modifier = Modifier,
    color: Color = RaqGoldBright,
    alpha: Float = 0.08f
) {
    val transition = rememberInfiniteTransition(label = "subtleSweep")
    val offsetX by transition.animateFloat(
        initialValue = -500f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweepX"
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
    size: Dp = 7.dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "liveDot")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseScale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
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
    color: Color = RaqTextPrimary,
    fontSize: TextUnit = 32.sp,
    fontWeight: FontWeight = FontWeight.ExtraBold
) {
    val animatedUsd by animateFloatAsState(
        targetValue = amountUsd.toFloat(),
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "animatedBalance"
    )
    Text(
        text = CurrencyFormatter.formatPrimary(animatedUsd.toDouble(), preferredCurrency, sypRate),
        color = color,
        fontWeight = fontWeight,
        fontSize = fontSize,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun RaqamiyatBrandLogo(modifier: Modifier = Modifier, compact: Boolean = false) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Surface(
            modifier = Modifier.size(if (compact) 34.dp else 44.dp),
            shape = RoundedCornerShape(11.dp),
            color = RaqCardElevated
        ) {
            Image(
                painter = painterResource(id = R.drawable.raqamiyat_icon),
                contentDescription = "شعار رقميات",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
            )
        }
        Column {
            Text(
                text = "رقميات",
                color = RaqTextPrimary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (compact) 18.sp else 21.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible
            )
            if (!compact) {
                Text(
                    text = "RAQAMIYAT",
                    color = RaqTextMuted,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    letterSpacing = 1.6.sp,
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
    cornerRadius: Dp = RaqRadius.lg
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
            RaqCardElevated,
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
            .padding(horizontal = RaqSpacing.lg, vertical = RaqSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = RaqTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = RaqTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (actionLabel != null && onActionClick != null) {
            TextButton(
                onClick = onActionClick,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = actionLabel,
                    color = RaqGold,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    softWrap = false
                )
                Icon(
                    imageVector = Icons.Filled.ChevronLeft,
                    contentDescription = null,
                    tint = RaqGold,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

/**
 * Apple Studio Product Card:
 * Clean 1:1 studio image stage, consistent 2-line title height, bold tabular price,
 * uncluttered single pill Add-to-Cart CTA, crisp Out-of-Stock / Offer badge.
 */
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
        targetValue = if (isFavorite) 1.18f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "favScale"
    )
    val favColor by animateColorAsState(
        targetValue = if (isFavorite) RaqCoralRed else RaqTextSecondary,
        animationSpec = tween(RaqMotion.Fast),
        label = "favCol"
    )

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(RaqRadius.lg))
            .bounceClick(onClick = onCardClick),
        shape = RoundedCornerShape(RaqRadius.lg),
        color = RaqCardSurface,
        border = BorderStroke(0.8.dp, RaqCardStroke),
        shadowElevation = RaqElevation.sm
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Clean Studio Image Stage (Fixed 1:1 Aspect Ratio)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(RaqStudioImageBg)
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
                            .padding(14.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Devices,
                            contentDescription = null,
                            tint = RaqTextMuted.copy(alpha = 0.5f),
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }

                // Minimal Top-Start Status Pill
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                ) {
                    if (product.isOutOfStock) {
                        StatusChipBadge("نفد المخزون", RaqCoralRed)
                    } else if (product.isSale) {
                        StatusChipBadge("عرض خاص", RaqEmerald)
                    } else if (product.isFeatured) {
                        StatusChipBadge("مميز", RaqGold)
                    }
                }

                // Minimal Top-End Favorite Button
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(9.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .bounceClick(onClick = onToggleFavorite),
                    shape = CircleShape,
                    color = RaqCardSurface.copy(alpha = 0.88f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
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
            }

            // Clean Typography & Primary Price + Add Action
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = product.categoryName,
                    color = RaqGold,
                    fontSize = 10.5.sp,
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
                    lineHeight = 18.5.sp,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(4.dp))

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
                            fontSize = 15.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = CurrencyFormatter.formatSecondary(product.priceUsd, preferredCurrency, sypRate),
                            color = RaqTextMuted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    FilledIconButton(
                        onClick = onQuickAddCart,
                        enabled = !product.isOutOfStock,
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = RaqGold,
                            contentColor = Color.White,
                            disabledContainerColor = RaqCardElevated,
                            disabledContentColor = RaqTextMuted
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
            .clip(RoundedCornerShape(RaqRadius.pill))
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
    val brandAccent = when {
        providerKey.contains("syriatel") -> Color(0xFFE11D48)
        providerKey.contains("mtn") -> Color(0xFFF59E0B)
        providerKey.contains("sham") -> Color(0xFF10B981)
        providerKey.contains("paymera") -> Color(0xFF0284C7)
        else -> RaqGold
    }
    val borderColor by animateColorAsState(
        targetValue = if (isSelected && !gateway.isBlocked) brandAccent else RaqCardStroke,
        animationSpec = tween(RaqMotion.Fast),
        label = "gwBorder"
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            gateway.isBlocked -> RaqCardSurface.copy(alpha = 0.55f)
            isSelected -> brandAccent.copy(alpha = 0.11f)
            else -> RaqCardSurface
        },
        animationSpec = tween(RaqMotion.Fast),
        label = "gwBg"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(RaqRadius.lg))
            .bounceClick(enabled = !gateway.isBlocked, onClick = onClick),
        shape = RoundedCornerShape(RaqRadius.lg),
        color = bgColor,
        border = BorderStroke(if (isSelected && !gateway.isBlocked) 1.6.dp else 0.9.dp, borderColor),
        shadowElevation = if (isSelected) 4.dp else 1.dp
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
                    .clip(RoundedCornerShape(RaqRadius.sm))
                    .background(Color.White)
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
                        tint = brandAccent
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = gateway.name,
                        color = if (gateway.isBlocked) RaqTextMuted else RaqTextPrimary,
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
                    } else {
                        StatusChipBadge("جاهزة", brandAccent)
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
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (gateway.supportsUsd) StatusChipBadge("USD", RaqGold)
                    if (gateway.supportsSyp) StatusChipBadge("SYP", RaqEmerald)
                }
            }

            Icon(
                imageVector = if (isSelected && !gateway.isBlocked) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (isSelected && !gateway.isBlocked) brandAccent else RaqTextMuted,
                modifier = Modifier.size(22.dp)
            )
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
            .padding(horizontal = 28.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(RaqCardElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = RaqGold, modifier = Modifier.size(34.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = RaqTextPrimary,
            textAlign = TextAlign.Center
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = RaqTextSecondary,
            textAlign = TextAlign.Center
        )
        if (actionText != null && onAction != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(RaqRadius.pill),
                colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = Color.White),
                modifier = Modifier.height(48.dp)
            ) {
                Text(actionText, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp))
            }
        }
    }
}

@Composable
fun OfflineStatusBanner(onRetry: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(RaqRadius.md),
        color = RaqCoralRed.copy(alpha = 0.12f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.WifiOff, contentDescription = null, tint = RaqCoralRed, modifier = Modifier.size(18.dp))
                Column {
                    Text("أنت تتصفح بدون إنترنت", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text("المنتجات المخزنة متاحة، والعمليات المالية تتطلب اتصالاً.", color = RaqTextSecondary, fontSize = 11.sp)
                }
            }
            TextButton(onClick = onRetry) {
                Text("تحديث", color = RaqGold, fontWeight = FontWeight.Bold)
            }
        }
    }
}
