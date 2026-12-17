package com.raqamiyat.app.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.raqamiyat.app.R
import com.raqamiyat.app.model.ActionFeedbackState
import com.raqamiyat.app.model.CategoryModel
import com.raqamiyat.app.model.CheckoutCostBreakdown
import com.raqamiyat.app.model.CouponState
import com.raqamiyat.app.model.CurrencyFormatter
import com.raqamiyat.app.model.DeliveryAddressInput
import com.raqamiyat.app.model.DigitNormalizer
import com.raqamiyat.app.model.GatewayModel
import com.raqamiyat.app.model.GovernorateShippingModel
import com.raqamiyat.app.model.LegalPagesModel
import com.raqamiyat.app.model.ProductModel
import com.raqamiyat.app.model.SocialLinkModel
import com.raqamiyat.app.ui.theme.*
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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

private val LeadingSkuPrefixRegex = Regex("^(\\d+(?:-\\d+)?)\\s*[-–—]+\\s*(.+)$")

/**
 * Separates leading numeric warehouse/SKU prefixes (e.g., "124-124-راسية شاومي...")
 * into a clean display title + discreet code badge without breaking products whose titles are normal.
 */
fun cleanDisplayProductTitle(rawName: String): Pair<String, String> {
    val trimmed = rawName.trim()
    val match = LeadingSkuPrefixRegex.matchEntire(trimmed)
    return if (match != null) {
        val code = match.groupValues[1].trim()
        val clean = match.groupValues[2].trim()
        if (clean.length >= 2) clean to code else trimmed to ""
    } else {
        trimmed to ""
    }
}

@Composable
fun StaggeredEntranceItem(
    index: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val delayMs = (index.coerceIn(0, 6) * 42L)
        if (delayMs > 0L) delay(delayMs)
        visible = true
    }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "staggerAlpha_$index"
    )
    val offsetY by animateFloatAsState(
        targetValue = if (visible) 0f else 18f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "staggerY_$index"
    )
    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha
            translationY = offsetY
        }
    ) {
        content()
    }
}

@Composable
fun MorphingCartButton(
    inStock: Boolean,
    compact: Boolean = false,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var addedState by remember { mutableStateOf(false) }
    LaunchedEffect(addedState) {
        if (addedState) {
            delay(1050)
            addedState = false
        }
    }
    val containerColor by animateColorAsState(
        targetValue = when {
            !inStock -> RaqCardElevated
            addedState -> RaqEmerald
            else -> RaqGold
        },
        animationSpec = tween(220),
        label = "morphCartBg"
    )
    Surface(
        modifier = modifier
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
            .clip(RoundedCornerShape(RaqRadius.pill))
            .bounceClick(enabled = inStock) {
                runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                addedState = true
                onAdd()
            },
        shape = RoundedCornerShape(RaqRadius.pill),
        color = containerColor,
        shadowElevation = if (inStock && addedState) 4.dp else 0.dp
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact && !addedState) 10.dp else 13.dp,
                vertical = if (compact) 7.dp else 8.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = when {
                    !inStock -> Icons.Filled.Block
                    addedState -> Icons.Filled.Check
                    else -> Icons.Filled.AddShoppingCart
                },
                contentDescription = if (inStock) "إضافة للسلة" else "نفد المخزون",
                tint = if (inStock) Color.White else RaqTextMuted,
                modifier = Modifier.size(if (compact) 15.dp else 16.dp)
            )
            if (!compact || addedState || !inStock) {
                Text(
                    text = when {
                        !inStock -> "نفد"
                        addedState -> "تمّت"
                        else -> "أضف"
                    },
                    color = if (inStock) Color.White else RaqTextMuted,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
fun StudioProductImageStage(
    imageUrl: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = RaqRadius.lg,
    imagePadding: Dp = 8.dp
) {
    val context = LocalContext.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.radialGradient(
                    listOf(RaqCardElevated.copy(alpha = 0.72f), RaqDeepNavy)
                )
            )
            .border(0.75.dp, RaqGlassRim.copy(alpha = 0.55f), RoundedCornerShape(cornerRadius))
            .padding(6.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape((cornerRadius - 4.dp).coerceAtLeast(8.dp)))
                .background(RaqStudioImageBg)
                .padding(imagePadding),
            contentAlignment = Alignment.Center
        ) {
            if (imageUrl.isNotBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(imageUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.Devices,
                    contentDescription = null,
                    tint = RaqTextMuted.copy(alpha = 0.55f),
                    modifier = Modifier.size(36.dp)
                )
            }
        }
    }
}

@Composable
fun StoryCategoryCard(
    category: CategoryModel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Surface(
        modifier = modifier
            .width(136.dp)
            .height(104.dp)
            .clip(RoundedCornerShape(RaqRadius.lg))
            .bounceClick(onClick = onClick),
        shape = RoundedCornerShape(RaqRadius.lg),
        color = RaqCardSurface,
        border = BorderStroke(0.9.dp, RaqGlassRim.copy(alpha = 0.65f)),
        shadowElevation = RaqElevation.sm
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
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
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(RaqCardElevated, RaqGold.copy(alpha = 0.25f))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Devices, contentDescription = null, tint = RaqGoldBright, modifier = Modifier.size(32.dp))
                }
            }

            // Bottom gradient scrim for crisp readable Arabic title over any banner
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.08f),
                            0.45f to Color.Black.copy(alpha = 0.35f),
                            1.0f to Color(0xFF040814).copy(alpha = 0.92f)
                        )
                    )
            )

            if (category.productCount > 0) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp),
                    shape = RoundedCornerShape(RaqRadius.pill),
                    color = Color(0xFF060B18).copy(alpha = 0.72f),
                    border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.16f))
                ) {
                    Text(
                        text = "${category.productCount}",
                        color = Color(0xFF93C5FD),
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = category.name,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun RankedHorizontalProductCard(
    rank: Int,
    product: ProductModel,
    preferredCurrency: String,
    sypRate: Double,
    isFavorite: Boolean,
    onCardClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onQuickAddCart: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (cleanName, _) = remember(product.name) { cleanDisplayProductTitle(product.name) }
    val rankAccent = when (rank) {
        1 -> RaqWarmAmber
        2 -> RaqCyan
        3 -> RaqGoldBright
        else -> RaqTextMuted
    }

    Surface(
        modifier = modifier
            .width(296.dp)
            .clip(RoundedCornerShape(RaqRadius.xl))
            .bounceClick(onClick = onCardClick),
        shape = RoundedCornerShape(RaqRadius.xl),
        color = RaqCardSurface,
        border = BorderStroke(0.9.dp, RaqGlassRim.copy(alpha = 0.65f)),
        shadowElevation = RaqElevation.sm
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(RaqGold.copy(alpha = 0.05f), Color.Transparent)
                    )
                )
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(modifier = Modifier.size(102.dp)) {
                StudioProductImageStage(
                    imageUrl = product.imageUrl,
                    contentDescription = cleanName,
                    cornerRadius = RaqRadius.md,
                    imagePadding = 6.dp,
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp),
                    shape = RoundedCornerShape(RaqRadius.pill),
                    color = Color(0xFF070B16).copy(alpha = 0.88f),
                    border = BorderStroke(0.8.dp, rankAccent.copy(alpha = 0.7f))
                ) {
                    Text(
                        text = "#$rank",
                        color = rankAccent,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = product.categoryName.ifBlank { "أجهزة تقنية" },
                        color = RaqCyan,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "المفضلة",
                        tint = if (isFavorite) RaqCoralRed else RaqTextMuted,
                        modifier = Modifier
                            .size(17.dp)
                            .clickable(onClick = onToggleFavorite)
                    )
                }

                Text(
                    text = cleanName,
                    color = RaqTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    minLines = 2,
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
                            fontSize = 15.5.sp,
                            maxLines = 1,
                            softWrap = false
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
            .padding(horizontal = RaqSpacing.lg, vertical = RaqSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(if (subtitle.isNotBlank()) 32.dp else 20.dp)
                    .clip(RoundedCornerShape(RaqRadius.pill))
                    .background(RaqElectricGradient)
            )
            Column {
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
        }
        if (actionLabel != null && onActionClick != null) {
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(RaqRadius.pill))
                    .bounceClick(onClick = onActionClick),
                shape = RoundedCornerShape(RaqRadius.pill),
                color = RaqGold.copy(alpha = 0.12f),
                border = BorderStroke(0.7.dp, RaqGold.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = actionLabel,
                        color = RaqGoldBright,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                    Icon(
                        imageVector = Icons.Filled.ChevronLeft,
                        contentDescription = null,
                        tint = RaqGoldBright,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

/**
 * Kinetic Studio Product Card:
 * Sculpted luminous image tray, cleaned product titles, specular border,
 * bouncing favorite pill, bold tabular dual-currency pricing, and Morphing Cart CTA.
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
    val (cleanName, skuBadge) = remember(product.name) { cleanDisplayProductTitle(product.name) }
    val favScale by animateFloatAsState(
        targetValue = if (isFavorite) 1.22f else 1.0f,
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
            .clip(RoundedCornerShape(RaqRadius.xl))
            .bounceClick(onClick = onCardClick),
        shape = RoundedCornerShape(RaqRadius.xl),
        color = RaqCardSurface,
        border = BorderStroke(0.9.dp, RaqGlassRim.copy(alpha = 0.65f)),
        shadowElevation = RaqElevation.sm
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Sculpted 1:0.96 Studio Stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.02f)
                    .padding(start = 8.dp, end = 8.dp, top = 8.dp)
            ) {
                StudioProductImageStage(
                    imageUrl = product.imageUrl,
                    contentDescription = cleanName,
                    cornerRadius = RaqRadius.lg,
                    imagePadding = 9.dp,
                    modifier = Modifier.fillMaxSize()
                )

                // Top-Start Status Pill
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                ) {
                    if (product.isOutOfStock) {
                        StatusChipBadge("نفد المخزون", RaqCoralRed)
                    } else if (product.isSale) {
                        StatusChipBadge("عرض", RaqEmerald)
                    } else if (product.isFeatured) {
                        StatusChipBadge("مختار", RaqGoldBright)
                    }
                }

                // Top-End Frosted Favorite Pill
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .size(31.dp)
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
                            tint = favColor,
                            modifier = Modifier
                                .size(15.dp)
                                .scale(favScale)
                        )
                    }
                }
            }

            // Crisp Product Info + Morphing Action
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = product.categoryName.ifBlank { "رقميات" },
                        color = RaqCyan,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (skuBadge.isNotBlank()) {
                        Text(
                            text = "#$skuBadge",
                            color = RaqTextMuted,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }

                Text(
                    text = cleanName,
                    color = RaqTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    maxLines = 2,
                    minLines = 2,
                    lineHeight = 18.5.sp,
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
                            color = RaqTextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.5.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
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
    val isLight = RaqThemeState.current == AppThemeMode.LIGHT
    val opaqueSelectedBg = brandAccent.copy(alpha = if (isLight) 0.11f else 0.16f).compositeOver(RaqCardSurface)
    val opaqueBlockedBg = RaqCardElevated.copy(alpha = 0.72f).compositeOver(RaqCardSurface)
    val borderColor by animateColorAsState(
        targetValue = if (isSelected && !gateway.isBlocked) brandAccent else RaqGlassRim.copy(alpha = 0.75f),
        animationSpec = tween(RaqMotion.Fast),
        label = "gwBorder"
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            gateway.isBlocked -> opaqueBlockedBg
            isSelected -> opaqueSelectedBg
            else -> RaqCardSurface
        },
        animationSpec = tween(RaqMotion.Fast),
        label = "gwBg"
    )
    val cardScale by animateFloatAsState(
        targetValue = if (isSelected && !gateway.isBlocked) 1.015f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "gwScale"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .scale(cardScale)
            .clip(RoundedCornerShape(RaqRadius.lg))
            .bounceClick(enabled = !gateway.isBlocked, onClick = onClick),
        shape = RoundedCornerShape(RaqRadius.lg),
        color = bgColor,
        border = BorderStroke(if (isSelected && !gateway.isBlocked) 1.8.dp else 0.9.dp, borderColor),
        shadowElevation = if (isSelected && !gateway.isBlocked && !isLight) 4.dp else 0.dp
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

/**
 * Global expressive feedback overlay:
 * - Loading: orbital Electric Blue sweep ring + crisp Arabic title
 * - Success: animated drawn Emerald checkmark + bounce
 * - Error: horizontal damped shake + animated Coral X + dismiss action
 */
@Composable
fun ActionFeedbackOverlay(
    state: ActionFeedbackState,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(
        visible = state.visible,
        enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.9f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)),
        exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.94f)
    ) {
        val haptic = LocalHapticFeedback.current
        LaunchedEffect(state.visible, state.isLoading, state.isSuccess) {
            if (state.visible && !state.isLoading) {
                haptic.performHapticFeedback(
                    if (state.isSuccess) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
                )
            }
        }

        val shakeOffset = remember { Animatable(0f) }
        val drawProgress = remember { Animatable(0f) }
        LaunchedEffect(state.visible, state.isLoading, state.isSuccess, state.title) {
            drawProgress.snapTo(0f)
            if (state.visible && !state.isLoading) {
                drawProgress.animateTo(1f, animationSpec = tween(420, easing = FastOutSlowInEasing))
                if (!state.isSuccess) {
                    shakeOffset.animateTo(
                        targetValue = 0f,
                        animationSpec = keyframes {
                            durationMillis = 360
                            -14f at 60
                            14f at 120
                            -10f at 180
                            10f at 240
                            -4f at 300
                            0f at 360
                        }
                    )
                }
            }
        }

        val spin = rememberInfiniteTransition(label = "feedbackSpin")
        val spinAngle by spin.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1050, easing = LinearEasing)),
            label = "arcSpin"
        )

        val accent = when {
            state.isLoading -> RaqGold
            state.isSuccess -> RaqEmerald
            else -> RaqCoralRed
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.64f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = !state.isLoading
                ) { onDismiss() },
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .padding(horizontal = 32.dp)
                    .fillMaxWidth()
                    .graphicsLayer { translationX = shakeOffset.value }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {},
                shape = RoundedCornerShape(RaqRadius.xl),
                color = RaqDeepNavy,
                border = BorderStroke(1.2.dp, accent.copy(alpha = 0.45f)),
                shadowElevation = 24.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(82.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.14f))
                            .border(1.5.dp, accent.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.isLoading) {
                            Canvas(modifier = Modifier.size(64.dp)) {
                                drawArc(
                                    color = accent,
                                    startAngle = spinAngle,
                                    sweepAngle = 250f,
                                    useCenter = false,
                                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.VerifiedUser,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(26.dp)
                            )
                        } else if (state.isSuccess) {
                            Canvas(modifier = Modifier.size(44.dp)) {
                                val p = drawProgress.value
                                val path = Path().apply {
                                    val x1 = size.width * 0.18f
                                    val y1 = size.height * 0.54f
                                    val x2 = size.width * 0.42f
                                    val y2 = size.height * 0.78f
                                    val x3 = size.width * 0.84f
                                    val y3 = size.height * 0.25f
                                    moveTo(x1, y1)
                                    val firstSeg = (p / 0.42f).coerceIn(0f, 1f)
                                    lineTo(x1 + (x2 - x1) * firstSeg, y1 + (y2 - y1) * firstSeg)
                                    if (p > 0.42f) {
                                        val secondSeg = ((p - 0.42f) / 0.58f).coerceIn(0f, 1f)
                                        lineTo(x2 + (x3 - x2) * secondSeg, y2 + (y3 - y2) * secondSeg)
                                    }
                                }
                                drawPath(
                                    path = path,
                                    color = RaqEmerald,
                                    style = Stroke(width = 4.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        } else {
                            Canvas(modifier = Modifier.size(38.dp)) {
                                val p = drawProgress.value
                                val s1 = (p / 0.5f).coerceIn(0f, 1f)
                                val s2 = ((p - 0.5f) / 0.5f).coerceIn(0f, 1f)
                                val pad = size.width * 0.18f
                                drawLine(
                                    color = RaqCoralRed,
                                    start = Offset(pad, pad),
                                    end = Offset(pad + (size.width - 2 * pad) * s1, pad + (size.height - 2 * pad) * s1),
                                    strokeWidth = 4.4.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                                if (s2 > 0f) {
                                    drawLine(
                                        color = RaqCoralRed,
                                        start = Offset(size.width - pad, pad),
                                        end = Offset((size.width - pad) - (size.width - 2 * pad) * s2, pad + (size.height - 2 * pad) * s2),
                                        strokeWidth = 4.4.dp.toPx(),
                                        cap = StrokeCap.Round
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = state.title,
                        color = RaqTextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        textAlign = TextAlign.Center
                    )

                    if (state.subtitle.isNotBlank()) {
                        Text(
                            text = state.subtitle,
                            color = RaqTextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.Center
                        )
                    }

                    if (!state.isLoading && !state.isSuccess) {
                        Button(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(RaqRadius.pill),
                            colors = ButtonDefaults.buttonColors(containerColor = RaqCoralRed, contentColor = Color.White),
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .fillMaxWidth()
                                .height(46.dp)
                        ) {
                            Text("حسناً", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

fun builtinSyrianGovernorates(sypRate: Double): List<GovernorateShippingModel> {
    fun g(code: String, name: String, fee: Double, free: Boolean, aleppo: Boolean, eta: String, areas: List<String>) =
        GovernorateShippingModel(
            code = code, name = name, feeUsd = fee, feeSyp = fee * sypRate,
            isFree = free, isAleppo = aleppo, sameDay = aleppo, eta = eta, enabled = true, areas = areas
        )
    return listOf(
        g("aleppo", "حلب", 0.0, true, true, "بنفس اليوم (خلال ساعات)", listOf(
            "الفرقان", "الموكامبو", "الشهباء", "الشهباء الجديدة", "الشهباء القديمة",
            "حلب الجديدة", "حلب الجديدة شمالي", "حلب الجديدة جنوبي", "الميريديان",
            "السريان الجديدة", "السريان القديمة", "الأعظمية", "الحمدانية",
            "سيف الدولة", "صلاح الدين", "الجميلية", "العزيزية", "السبيل",
            "الأشرفية", "الميدان", "السليمانية", "المحافظة", "الفيلات",
            "جمعية الزهراء", "شارع النيل", "تشرين", "الخالدية", "مارتيني",
            "الأنصاري الشرقي", "الأنصاري الغربي", "الإذاعة", "بستان القصر",
            "الكلاسة", "السكري", "المشهد", "الراموسة", "الشيخ سعيد",
            "الشعار", "مساكن هنانو", "هنانو", "الصاخور", "قاضي عسكر",
            "باب الفرج", "باب النيرب", "باب الحديد", "الجبيلة", "الشيخ مقصود",
            "الليرمون", "خان العسل", "السفيرة", "الأتارب", "دارة عزة",
            "اعزاز", "عفرين", "منبج", "الباب", "تادف", "جرابلس"
        )),
        g("damascus", "دمشق", 4.0, false, false, "24 - 48 ساعة", listOf(
            "المزة", "المزة فيلات غربية", "المزة فيلات شرقية", "المزة 86",
            "أبو رمانة", "المالكي", "الشعلان", "ساحة المحافظة", "الصالحية",
            "ساروجة", "كفرسوسة", "تنظيم كفرسوسة", "الميدان", "الزاهرة الجديدة",
            "الزاهرة القديمة", "البرامكة", "الحلبوني", "القصاع", "باب توما",
            "باب شرقي", "العباسيين", "التجارة", "العدوي", "المزرعة",
            "ركن الدين", "المهاجرين", "مشروع دمر", "دمر البلد", "برزة",
            "مساكن برزة", "القابون", "باب مصلى", "الدويلعة", "الطبالة",
            "القدم", "نهر عيشة", "مخيم اليرموك", "الحميدية", "الحريقة"
        )),
        g("rural_damascus", "ريف دمشق", 5.0, false, false, "24 - 48 ساعة", listOf(
            "جرمانا", "صحنايا", "أشرفية صحنايا", "قدسيا", "ضاحية قدسيا",
            "الهامة", "جديدة عرطوز", "معضمية الشام", "داريا", "التل",
            "معربا", "صيدنايا", "التل الكبير", "دوما", "حرستا", "عربين",
            "سقبا", "كفربطنا", "المليحة", "ببيلا", "يلدا", "السيدة زينب",
            "الكسوة", "قطنا", "خان الشيح", "يبرود", "النبك", "قارة",
            "دير عطية", "القطيفة", "الضمير", "الزبداني", "مضايا", "بلودان"
        )),
        g("homs", "حمص", 4.0, false, false, "24 - 48 ساعة", listOf(
            "الوعر", "الوعر الجديد", "الغوطة", "الإنشاءات", "عكرمة",
            "الزهراء", "الحمرا", "المحطة", "الدبلان", "باب السباع",
            "الخالدية", "جورة الشياح", "القرابيص", "باب تدمر", "دير بعلبة",
            "الأرمن", "النزهة", "وادي الذهب", "المهاجرين", "كرم الزيتون",
            "كرم الشامي", "المشرفة", "تدمر", "القصير", "تلكلخ", "الرستن", "تلبيسة"
        )),
        g("hama", "حماة", 4.0, false, false, "24 - 48 ساعة", listOf(
            "القصور", "الشريعة", "المرابط", "جنوب الملعب", "الحاضر",
            "حي البعث", "الصابونية", "المدينة", "البياض", "الطريق الحلبي",
            "كازو", "الفيحاء", "الشهباء", "جنوب الثكنة", "ضاحية أبي الفداء",
            "مصياف", "السلمية", "محردة", "السقيلبية", "طيبة الإمام", "صوران", "حلفايا"
        )),
        g("latakia", "اللاذقية", 4.5, false, false, "24 - 48 ساعة", listOf(
            "الزراعة", "المشروع السابع", "المشروع العاشر", "مشروع صليبة",
            "الصليبة", "الأوقاف", "ضاحية تشرين", "الرمل الشمالي", "الرمل الجنوبي",
            "الكورنيش الغربي", "الكورنيش الجنوبي", "الأميركان", "الشاطئ الأزرق",
            "مشروع الأوقاف", "سقوبين", "مار تقلا", "طابيات", "الدعتور",
            "جبلة", "القرداحة", "الحفة", "كسب", "صلنفة"
        )),
        g("tartus", "طرطوس", 4.5, false, false, "24 - 48 ساعة", listOf(
            "الكورنيش البحري", "الميناء", "الحمرات", "الإنشاءات", "المشبكة",
            "الغدير", "الثورة", "الرادار", "الرمل", "العمارية", "ضاحية المجد",
            "بانياس", "صافيتا", "الدريكيش", "الشيخ بدر", "مشتى الحلو", "القدموس"
        )),
        g("idlib", "إدلب", 3.0, false, false, "24 ساعة", listOf(
            "وسط المدينة", "القصور", "الضبيط", "الجامعة", "الشمالي",
            "الصناعة", "الثورة", "الدانا", "سرمدا", "أطمة", "سرمين",
            "بنش", "تفتناز", "معرتمصرين", "أريحا", "سراقب", "معرة النعمان",
            "جسر الشغور", "حارم", "سلقين", "كفرنبل", "خان شيخون"
        )),
        g("deir_ez_zor", "دير الزور", 6.0, false, false, "48 - 72 ساعة", listOf(
            "القصور", "الجورة", "الموظفين", "الوادي", "هرابش",
            "الطابية", "الحميدية", "الشيخ ياسين", "العرفي", "الميادين",
            "البوكمال", "العشارة", "موحسن", "القورية", "التبني"
        )),
        g("raqqa", "الرقة", 5.5, false, false, "48 - 72 ساعة", listOf(
            "وسط المدينة", "المشلب", "الرميلة", "السباهية", "الثكنة",
            "الفردوس", "الدرعية", "سيف الدولة", "الطبقة", "المنصورة",
            "معدان", "تل أبيض", "سلوك", "الكرامة"
        )),
        g("hasakah", "الحسكة", 6.5, false, false, "48 - 72 ساعة", listOf(
            "العزيزية", "الصالحية", "غويران", "النشوة", "المفتي",
            "المشيرفة", "تل حجر", "الناصرية", "القامشلي", "عامودا",
            "الدرباسية", "رأس العين", "المالكية", "تل تمر", "الشدادي", "اليعربية"
        )),
        g("daraa", "درعا", 5.5, false, false, "48 - 72 ساعة", listOf(
            "المحطة", "السحاري", "السبيل", "المطار", "الكاشف",
            "شمال الخط", "درعا البلد", "طفس", "المزيريب", "إزرع",
            "نوى", "الصنمين", "بصرى الشام", "جاسم", "الحراك", "الشيخ مسكين"
        )),
        g("sweida", "السويداء", 5.5, false, false, "48 - 72 ساعة", listOf(
            "وسط المدينة", "طريق قنوات", "الشعلة", "المشنف", "تشرين",
            "النهضة", "دوار المشنقة", "قنوات", "شهبا", "صلخد",
            "القريا", "عتيل", "الكفر", "عريقة", "شقا"
        )),
        g("quneitra", "القنيطرة", 6.0, false, false, "48 - 72 ساعة", listOf(
            "خان أرنبة", "مدينة البعث", "جبا", "حضر", "نبع الصخر",
            "الحميدية", "الصمدانية", "مسحرة", "جباتا الخشب"
        ))
    )
}

/**
 * Interactive Syrian Governorates & Districts Delivery + Mandatory Google Maps GPS Location Card.
 * Features Aleppo Same-Day Free Delivery celebration banner + Manual Area fallback + Courier GPS link.
 */
@Composable
fun SyrianDeliveryLocationCard(
    governorates: List<GovernorateShippingModel>,
    value: DeliveryAddressInput,
    onChange: (DeliveryAddressInput) -> Unit,
    preferredCurrency: String,
    sypRate: Double,
    onNotify: (String) -> Unit,
    highlightLocationRequired: Boolean = false
) {
    val context = LocalContext.current
    val resolvedGovs = remember(governorates, sypRate) {
        governorates.filter { it.enabled }.ifEmpty { builtinSyrianGovernorates(sypRate) }
    }
    val selectedGov = remember(resolvedGovs, value.governorateCode, value.governorateName) {
        resolvedGovs.firstOrNull {
            it.code.equals(value.governorateCode, ignoreCase = true) || it.name == value.governorateName
        } ?: resolvedGovs.first()
    }

    LaunchedEffect(selectedGov.code) {
        if (value.governorateCode != selectedGov.code || value.governorateName != selectedGov.name) {
            onChange(
                value.copy(
                    governorateCode = selectedGov.code,
                    governorateName = selectedGov.name,
                    area = if (value.area.isBlank() && selectedGov.areas.isNotEmpty()) selectedGov.areas.first() else value.area
                )
            )
        }
    }

    var showGovDropdown by remember { mutableStateOf(false) }
    var showAreaDropdown by remember { mutableStateOf(false) }
    var showDetailsFields by remember { mutableStateOf(false) }
    var isFetchingGps by remember { mutableStateOf(false) }

    val shimmer = rememberInfiniteTransition(label = "aleppoShimmer")
    val shimmerX by shimmer.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing)),
        label = "aleppoShine"
    )
    val aleppoPulse by shimmer.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "aleppoPulse"
    )

    @Suppress("MissingPermission")
    fun captureDeviceGps() {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm == null) {
            onNotify("تعذر الوصول لخدمة الموقع على هذا الجهاز.")
            return
        }
        val gpsEnabled = runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
        val netEnabled = runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)
        if (!gpsEnabled && !netEnabled) {
            onNotify("يرجى تفعيل الموقع (GPS) من إعدادات الهاتف ثم الضغط مجدداً.")
            return
        }

        isFetchingGps = true
        val bestLast: Location? = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        ).mapNotNull { prov ->
            runCatching { lm.getLastKnownLocation(prov) }.getOrNull()
        }.maxByOrNull { it.time }

        if (bestLast != null && (System.currentTimeMillis() - bestLast.time) < 10 * 60 * 1000L) {
            val mapUrl = String.format(Locale.US, "https://www.google.com/maps?q=%.6f,%.6f", bestLast.latitude, bestLast.longitude)
            onChange(value.copy(latitude = bestLast.latitude, longitude = bestLast.longitude, googleMapsUrl = mapUrl))
            isFetchingGps = false
            onNotify("تم التقاط موقعك الدقيق لخرائط Google للمندوب بنجاح! 📍")
            return
        }

        val targetProvider = if (gpsEnabled) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER
        val listener = object : LocationListener {
            override fun onLocationChanged(loc: Location) {
                val mapUrl = String.format(Locale.US, "https://www.google.com/maps?q=%.6f,%.6f", loc.latitude, loc.longitude)
                onChange(value.copy(latitude = loc.latitude, longitude = loc.longitude, googleMapsUrl = mapUrl))
                isFetchingGps = false
                runCatching { lm.removeUpdates(this) }
                onNotify("تم تحديد موقعك بدقة وإرفاقه للمندوب بنجاح! 📍")
            }
            @Suppress("DEPRECATION")
            override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
            override fun onProviderEnabled(p: String) {}
            override fun onProviderDisabled(p: String) {}
        }
        runCatching {
            lm.requestLocationUpdates(targetProvider, 0L, 0f, listener, Looper.getMainLooper())
        }.onFailure {
            if (bestLast != null) {
                val mapUrl = String.format(Locale.US, "https://www.google.com/maps?q=%.6f,%.6f", bestLast.latitude, bestLast.longitude)
                onChange(value.copy(latitude = bestLast.latitude, longitude = bestLast.longitude, googleMapsUrl = mapUrl))
                onNotify("تم إرفاق آخر موقع معروف على خرائط Google.")
            } else {
                onNotify("تعذر التقاط إشارة GPS حالياً، يمكنك إدخال العنوان التفصيلي.")
            }
            isFetchingGps = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            captureDeviceGps()
        } else {
            onNotify("لم يتم منح إذن الموقع، يمكنك إدخال العنوان والتفاصيل يدوياً.")
        }
    }

    val breakdown = remember(selectedGov, value.area) {
        selectedGov.resolveDetailedShipping(value.area)
    }
    val effectiveFeeUsd = breakdown.effectiveFeeUsd
    val effectiveIsFree = breakdown.isFree
    val isAreaOverride = breakdown.isAreaOverride

    Surface(
        shape = RoundedCornerShape(RaqRadius.xl),
        color = RaqCardSurface,
        border = BorderStroke(1.dp, RaqCardStroke)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.LocalShipping, contentDescription = null, tint = RaqGold, modifier = Modifier.size(20.dp))
                    Text("عنوان التوصيل داخل سوريا", color = RaqTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
                StatusChipBadge(
                    text = if (effectiveIsFree) "مجاني" else CurrencyFormatter.formatPrimary(effectiveFeeUsd, preferredCurrency, sypRate),
                    accent = if (effectiveIsFree) RaqEmerald else RaqGold
                )
            }

            // Governorate Dropdown + Quick Scrollable Pills
            Box(modifier = Modifier.fillMaxWidth()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(RaqRadius.md))
                        .bounceClick { showGovDropdown = true },
                    shape = RoundedCornerShape(RaqRadius.md),
                    color = RaqCardElevated,
                    border = BorderStroke(1.dp, RaqGold.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("المحافظة السورية", color = RaqTextMuted, fontSize = 11.sp)
                            Text(selectedGov.name, color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (selectedGov.isFree) "مجاني" else CurrencyFormatter.formatPrimary(selectedGov.feeUsd, preferredCurrency, sypRate),
                                color = if (selectedGov.isFree) RaqEmerald else RaqCyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = RaqGold)
                        }
                    }
                }
                DropdownMenu(
                    expanded = showGovDropdown,
                    onDismissRequest = { showGovDropdown = false },
                    modifier = Modifier.background(RaqDeepNavy)
                ) {
                    resolvedGovs.forEach { gov ->
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(gov.name, color = RaqTextPrimary, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = if (gov.isFree) "مجاني ⚡" else CurrencyFormatter.formatPrimary(gov.feeUsd, preferredCurrency, sypRate),
                                        color = if (gov.isFree) RaqEmerald else RaqCyan,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            },
                            onClick = {
                                showGovDropdown = false
                                onChange(
                                    value.copy(
                                        governorateCode = gov.code,
                                        governorateName = gov.name,
                                        isManualArea = false,
                                        area = gov.areas.firstOrNull().orEmpty()
                                    )
                                )
                            }
                        )
                    }
                }
            }

            // Creative Free Same-Day / Free Delivery Banner vs Paid Inter-City or Custom District Banner
            AnimatedVisibility(
                visible = effectiveIsFree,
                enter = fadeIn(tween(300)) + expandVertically(),
                exit = fadeOut(tween(180)) + shrinkVertically()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(RaqRadius.lg))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    RaqEmerald.copy(alpha = 0.22f),
                                    RaqGold.copy(alpha = 0.16f),
                                    RaqEmerald.copy(alpha = 0.14f)
                                ),
                                start = Offset(shimmerX - 240f, 0f),
                                end = Offset(shimmerX + 240f, 160f)
                            )
                        )
                        .border(1.3.dp, RaqEmerald.copy(alpha = 0.5f), RoundedCornerShape(RaqRadius.lg))
                        .padding(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .scale(aleppoPulse)
                                .clip(CircleShape)
                                .background(RaqEmerald.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Bolt, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(22.dp))
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = when {
                                    isAreaOverride && value.area.isNotBlank() -> "توصيل مجاني إلى ${value.area}! ⚡"
                                    selectedGov.isAleppo -> "توصيل مجاني بنفس اليوم في حلب! ⚡"
                                    else -> "توصيل مجاني متاح إلى ${selectedGov.name}!"
                                },
                                color = RaqEmerald,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.5.sp
                            )
                            Text(
                                text = "رسوم الشحن: 0 ل.س (مجاني) • المدة: ${selectedGov.eta}",
                                color = RaqTextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = !effectiveIsFree,
                enter = fadeIn(tween(240)) + expandVertically(),
                exit = fadeOut(tween(150)) + shrinkVertically()
            ) {
                Surface(
                    shape = RoundedCornerShape(RaqRadius.md),
                    color = RaqGold.copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, RaqGold.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isAreaOverride && value.area.isNotBlank()) {
                                    "توصيل إلى ${selectedGov.name} — ${value.area}"
                                } else {
                                    "شحن مؤمّن إلى ${selectedGov.name}"
                                },
                                color = RaqTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp
                            )
                            Text(
                                text = when {
                                    breakdown.pricingMode == "addon" && breakdown.extraFeeUsd > 0.0 ->
                                        "محافظة (${CurrencyFormatter.formatPrimary(breakdown.govFeeUsd, preferredCurrency, sypRate)}) + إضافي (${CurrencyFormatter.formatPrimary(breakdown.extraFeeUsd, preferredCurrency, sypRate)}) • ${selectedGov.eta}"
                                    isAreaOverride ->
                                        "تسعيرة المنطقة المعتمدة • ${selectedGov.eta}"
                                    else ->
                                        "حسب تسعيرة المحافظة • ${selectedGov.eta}"
                                },
                                color = RaqTextMuted,
                                fontSize = 11.sp
                            )
                        }
                        Text(
                            text = "${CurrencyFormatter.formatPrimary(effectiveFeeUsd, preferredCurrency, sypRate)}",
                            color = RaqGold,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp
                        )
                    }
                }
            }

            // District / Area Selector + Manual Entry Fallback
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(RaqRadius.md))
                            .bounceClick { showAreaDropdown = true },
                        shape = RoundedCornerShape(RaqRadius.md),
                        color = RaqCardElevated
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("المنطقة / الحي في ${selectedGov.name}", color = RaqTextMuted, fontSize = 11.sp)
                                Text(
                                    text = if (value.isManualArea) "إدخال يدوي مخصص" else value.area.ifBlank { "اختر المنطقة أو الحي" },
                                    color = RaqTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = RaqTextSecondary)
                        }
                    }
                    DropdownMenu(
                        expanded = showAreaDropdown,
                        onDismissRequest = { showAreaDropdown = false },
                        modifier = Modifier.background(RaqDeepNavy)
                    ) {
                        selectedGov.areas.forEach { areaItem ->
                            val ab = selectedGov.resolveDetailedShipping(areaItem)
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(areaItem, color = RaqTextPrimary)
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            text = when {
                                                ab.isFree -> "مجاني"
                                                ab.pricingMode == "addon" && ab.extraFeeUsd > 0.0 ->
                                                    "${CurrencyFormatter.formatPrimary(ab.effectiveFeeUsd, preferredCurrency, sypRate)} (+${CurrencyFormatter.formatPrimary(ab.extraFeeUsd, preferredCurrency, sypRate)})"
                                                else -> CurrencyFormatter.formatPrimary(ab.effectiveFeeUsd, preferredCurrency, sypRate)
                                            },
                                            color = when {
                                                ab.isFree -> RaqEmerald
                                                ab.pricingMode == "addon" -> RaqCyan
                                                ab.isAreaOverride -> RaqGold
                                                else -> RaqTextMuted
                                            },
                                            fontSize = 11.sp,
                                            fontWeight = if (ab.isAreaOverride) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                },
                                onClick = {
                                    showAreaDropdown = false
                                    onChange(value.copy(area = areaItem, isManualArea = false))
                                }
                            )
                        }
                        HorizontalDivider(color = RaqBorderSubtle)
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Filled.EditLocationAlt, contentDescription = null, tint = RaqGold) },
                            text = { Text("منطقة أخرى (إدخال يدوي)", color = RaqGold, fontWeight = FontWeight.Bold) },
                            onClick = {
                                showAreaDropdown = false
                                onChange(value.copy(isManualArea = true, area = if (selectedGov.areas.contains(value.area)) "" else value.area))
                            }
                        )
                    }
                }

                AnimatedVisibility(visible = value.isManualArea) {
                    OutlinedTextField(
                        value = value.area,
                        onValueChange = { onChange(value.copy(area = it)) },
                        label = { Text("اكتب اسم المنطقة أو القرية يدوياً") },
                        leadingIcon = { Icon(Icons.Filled.EditLocation, contentDescription = null, tint = RaqGold) },
                        singleLine = true,
                        shape = RoundedCornerShape(RaqRadius.md),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // 3. Detailed Address (Always Visible Right After Area)
            OutlinedTextField(
                value = value.street,
                onValueChange = { onChange(value.copy(street = it)) },
                label = { Text("العنوان التفصيلي (الشارع، البناء، الطابق، علامة مميزة) *") },
                placeholder = { Text("مثال: جانب جامع ..., بناء رقم 4, الطابق 2", color = RaqTextMuted, fontSize = 12.sp) },
                leadingIcon = { Icon(Icons.Filled.Home, contentDescription = null, tint = RaqGold) },
                singleLine = false,
                maxLines = 2,
                shape = RoundedCornerShape(RaqRadius.md),
                modifier = Modifier.fillMaxWidth()
            )

            // Optional Extra Address Notes Toggle (Building / Floor / Courier Notes)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(RaqRadius.sm))
                    .bounceClick { showDetailsFields = !showDetailsFields },
                shape = RoundedCornerShape(RaqRadius.sm),
                color = Color.Transparent
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (showDetailsFields) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = RaqCyan,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = if (showDetailsFields) "إخفاء الحقول الإضافية" else "إضافة رقم البناء / الطابق / ملاحظات إضافية (اختياري)",
                        color = RaqCyan,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp
                    )
                }
            }

            AnimatedVisibility(visible = showDetailsFields) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = value.building,
                            onValueChange = { onChange(value.copy(building = it)) },
                            label = { Text("رقم/اسم البناء (اختياري)") },
                            singleLine = true,
                            shape = RoundedCornerShape(RaqRadius.md),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = value.floor,
                            onValueChange = { onChange(value.copy(floor = it)) },
                            label = { Text("الطابق / الشقة (اختياري)") },
                            singleLine = true,
                            shape = RoundedCornerShape(RaqRadius.md),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = value.notes,
                        onValueChange = { onChange(value.copy(notes = it)) },
                        label = { Text("ملاحظات أو علامة مميزة للمندوب (اختياري)") },
                        maxLines = 2,
                        shape = RoundedCornerShape(RaqRadius.md),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // 4. Explicit GPS Location Card ("نحتاج إلى تحديد موقعك لإكمال الطلب")
            val missingGpsAlert = highlightLocationRequired && value.googleMapsUrl.isBlank()
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(RaqRadius.md))
                    .bounceClick {
                        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        if (hasFine || hasCoarse) {
                            captureDeviceGps()
                        } else {
                            permissionLauncher.launch(
                                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                            )
                        }
                    },
                shape = RoundedCornerShape(RaqRadius.md),
                color = when {
                    value.googleMapsUrl.isNotBlank() -> RaqEmerald.copy(alpha = 0.14f)
                    missingGpsAlert -> RaqCoralRed.copy(alpha = 0.15f)
                    else -> RaqGold.copy(alpha = 0.12f)
                },
                border = BorderStroke(
                    width = if (missingGpsAlert) 1.6.dp else 1.dp,
                    color = when {
                        value.googleMapsUrl.isNotBlank() -> RaqEmerald.copy(alpha = 0.48f)
                        missingGpsAlert -> RaqCoralRed
                        else -> RaqGold.copy(alpha = 0.42f)
                    }
                )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isFetchingGps) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = RaqGold)
                    } else {
                        Icon(
                            imageVector = if (value.googleMapsUrl.isNotBlank()) Icons.Filled.MyLocation else Icons.Filled.AddLocationAlt,
                            contentDescription = null,
                            tint = when {
                                value.googleMapsUrl.isNotBlank() -> RaqEmerald
                                missingGpsAlert -> RaqCoralRed
                                else -> RaqGold
                            },
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = when {
                                isFetchingGps -> "جاري تحديد موقعك بدقة..."
                                value.googleMapsUrl.isNotBlank() -> "تم تحديد موقعك لإكمال الطلب ✓"
                                else -> "نحتاج إلى تحديد موقعك لإكمال الطلب"
                            },
                            color = when {
                                value.googleMapsUrl.isNotBlank() -> RaqEmerald
                                missingGpsAlert -> RaqCoralRed
                                else -> RaqTextPrimary
                            },
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.5.sp
                        )
                        Text(
                            text = if (value.googleMapsUrl.isNotBlank()) {
                                "اضغط لتحديث الموقع أو الأيقونة لمعاينته على خرائط Google"
                            } else {
                                "اضغط هنا لمشاركة موقعك الدقيق على الخريطة ليصل إليك المندوب"
                            },
                            color = RaqTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    if (value.googleMapsUrl.isNotBlank()) {
                        IconButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(value.googleMapsUrl)))
                                }
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = "معاينة", tint = RaqEmerald, modifier = Modifier.size(17.dp))
                        }
                    } else {
                        StatusChipBadge(
                            text = "تحديد الموقع 📍",
                            accent = if (missingGpsAlert) RaqCoralRed else RaqGold
                        )
                    }
                }
            }

            // 5. Recipient Info + Optional Authorized Delegate (Always Visible Directly Below Location)
            HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.55f), modifier = Modifier.padding(vertical = 2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(Icons.Filled.Person, contentDescription = null, tint = RaqGold, modifier = Modifier.size(18.dp))
                Text("بيانات المستلم والشخص المفوض", color = RaqTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            }

            OutlinedTextField(
                value = value.recipientName,
                onValueChange = { onChange(value.copy(recipientName = it)) },
                label = { Text("اسم المستلم الكامل *") },
                leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null, tint = RaqGold) },
                singleLine = true,
                shape = RoundedCornerShape(RaqRadius.md),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = value.recipientPhone,
                onValueChange = { onChange(value.copy(recipientPhone = DigitNormalizer.phoneChars(it))) },
                label = { Text("رقم هاتف للتواصل *") },
                placeholder = { Text("09XXXXXXXX", color = RaqTextMuted) },
                leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = null, tint = RaqGold) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                shape = RoundedCornerShape(RaqRadius.md),
                modifier = Modifier.fillMaxWidth()
            )

            Surface(
                shape = RoundedCornerShape(RaqRadius.md),
                color = RaqCardElevated.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, RaqBorderSubtle)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "شخص مفوض بالاستلام في حال غياب المستلم الأساسي (اختياري)",
                        color = RaqTextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = value.delegateName,
                        onValueChange = { onChange(value.copy(delegateName = it)) },
                        label = { Text("اسم الشخص المفوض (اختياري)") },
                        singleLine = true,
                        shape = RoundedCornerShape(RaqRadius.md),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = value.altPhone,
                        onValueChange = { onChange(value.copy(altPhone = DigitNormalizer.phoneChars(it))) },
                        label = { Text("رقم هاتف المفوض (اختياري)") },
                        placeholder = { Text("09XXXXXXXX", color = RaqTextMuted) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        shape = RoundedCornerShape(RaqRadius.md),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
fun CheckoutCouponCard(
    couponInput: String,
    onCouponInputChange: (String) -> Unit,
    couponState: CouponState,
    onApply: () -> Unit,
    onClear: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(RaqRadius.lg),
        color = RaqCardSurface,
        border = BorderStroke(1.dp, RaqCardStroke)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(Icons.Filled.ConfirmationNumber, contentDescription = null, tint = RaqGold, modifier = Modifier.size(18.dp))
                Text("كود الكوبون (اختياري)", color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextField(
                    value = couponInput,
                    onValueChange = onCouponInputChange,
                    placeholder = { Text("أدخل رمز الكوبون...", color = RaqTextMuted, fontSize = 13.sp) },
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
                if (couponState.isValid) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(RaqRadius.md))
                            .bounceClick(onClick = onClear),
                        shape = RoundedCornerShape(RaqRadius.md),
                        color = RaqCoralRed.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = "إلغاء",
                            color = RaqCoralRed,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp)
                        )
                    }
                } else {
                    Button(
                        onClick = onApply,
                        enabled = !couponState.isChecking,
                        shape = RoundedCornerShape(RaqRadius.md),
                        colors = ButtonDefaults.buttonColors(containerColor = RaqGold, contentColor = RaqOnPrimary),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 15.dp)
                    ) {
                        Text(if (couponState.isChecking) "..." else "تطبيق", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
            if (couponState.message.isNotBlank()) {
                Text(
                    text = couponState.message,
                    color = if (couponState.isValid) RaqEmerald else RaqCoralRed,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
fun CheckoutBreakdownSummaryCard(
    breakdown: CheckoutCostBreakdown,
    couponCode: String = "",
    governorateName: String = "",
    gatewayName: String = ""
) {
    Surface(
        shape = RoundedCornerShape(RaqRadius.xl),
        color = RaqCardSurface,
        border = BorderStroke(1.dp, RaqGold.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.ReceiptLong, contentDescription = null, tint = RaqGold, modifier = Modifier.size(19.dp))
                Text("حساب الطلب النهائي", color = RaqTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            }

            // 1. Goods Price (Always shown)
            CheckoutBreakdownRow(
                label = "ثمن البضاعة",
                value = CurrencyFormatter.formatSypDirect(breakdown.goodsSyp.toDouble()),
                valueColor = RaqTextPrimary
            )

            // 2. Discount (Hidden if 0)
            if (breakdown.hasDiscount) {
                CheckoutBreakdownRow(
                    label = if (couponCode.isNotBlank()) "الخصم ($couponCode)" else "الخصم",
                    value = "- ${CurrencyFormatter.formatSypDirect(breakdown.discountSyp.toDouble())}",
                    valueColor = RaqEmerald
                )
            }

            // 3. Delivery Fee (Hidden completely if 0)
            if (breakdown.hasShippingFee) {
                CheckoutBreakdownRow(
                    label = if (governorateName.isNotBlank()) "أجور التوصيل ($governorateName)" else "أجور التوصيل",
                    value = CurrencyFormatter.formatSypDirect(breakdown.shippingFeeSyp.toDouble()),
                    valueColor = RaqTextPrimary
                )
            }

            // 4. Gateway Fee (Hidden completely if 0)
            if (breakdown.hasGatewayFee) {
                CheckoutBreakdownRow(
                    label = if (gatewayName.isNotBlank()) "رسوم البوابة ($gatewayName)" else "رسوم البوابة",
                    value = "+ ${CurrencyFormatter.formatSypFee(breakdown.gatewayFeeSyp)}",
                    valueColor = RaqWarmAmber
                )
            }

            HorizontalDivider(color = RaqBorderSubtle.copy(alpha = 0.65f))

            CheckoutBreakdownRow(
                label = "الإجمالي النهائي",
                value = CurrencyFormatter.formatSypFee(breakdown.finalTotalSyp),
                valueColor = RaqGoldBright,
                bold = true
            )
        }
    }
}

@Composable
private fun CheckoutBreakdownRow(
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
        Text(
            text = label,
            color = if (bold) RaqTextPrimary else RaqTextSecondary,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.Medium,
            fontSize = if (bold) 15.sp else 13.sp
        )
        Text(
            text = value,
            color = valueColor,
            fontWeight = if (bold) FontWeight.Black else FontWeight.Bold,
            fontSize = if (bold) 16.sp else 13.5.sp
        )
    }
}

data class IntlPhoneCountry(
    val code: String,
    val nameAr: String,
    val dialCode: String,
    val minLen: Int,
    val maxLen: Int,
    val startsWith: List<String>,
    val example: String,
    val flagEmoji: String = "",
    val isSyria: Boolean = false
)

data class PhoneValidationResult(
    val isValid: Boolean,
    val isEmpty: Boolean,
    val e164: String,
    val normalizedLocal: String,
    val errorMessage: String
)

object InternationalPhoneHelper {
    val countries: List<IntlPhoneCountry> = listOf(
        IntlPhoneCountry("SY", "سوريا", "+963", 9, 9, listOf("9"), "962685312 أو 0962685312", isSyria = true),
        IntlPhoneCountry("AE", "الإمارات", "+971", 9, 9, listOf("5"), "501234567", flagEmoji = "🇦🇪"),
        IntlPhoneCountry("SA", "السعودية", "+966", 9, 9, listOf("5"), "501234567", flagEmoji = "🇸🇦"),
        IntlPhoneCountry("LB", "لبنان", "+961", 7, 8, listOf("3", "7", "8", "9"), "71123456", flagEmoji = "🇱🇧"),
        IntlPhoneCountry("JO", "الأردن", "+962", 9, 9, listOf("7"), "791234567", flagEmoji = "🇯🇴"),
        IntlPhoneCountry("IQ", "العراق", "+964", 10, 10, listOf("7"), "7701234567", flagEmoji = "🇮🇶"),
        IntlPhoneCountry("EG", "مصر", "+20", 10, 10, listOf("1"), "1012345678", flagEmoji = "🇪🇬"),
        IntlPhoneCountry("TR", "تركيا", "+90", 10, 10, listOf("5"), "5301234567", flagEmoji = "🇹🇷"),
        IntlPhoneCountry("KW", "الكويت", "+965", 8, 8, listOf("5", "6", "9"), "50123456", flagEmoji = "🇰🇼"),
        IntlPhoneCountry("QA", "قطر", "+974", 8, 8, listOf("3", "5", "6", "7"), "55123456", flagEmoji = "🇶🇦"),
        IntlPhoneCountry("OM", "عُمان", "+968", 8, 8, listOf("7", "9"), "92123456", flagEmoji = "🇴🇲"),
        IntlPhoneCountry("BH", "البحرين", "+973", 8, 8, listOf("3", "6"), "33123456", flagEmoji = "🇧🇭"),
        IntlPhoneCountry("DE", "ألمانيا", "+49", 10, 11, listOf("1"), "15123456789", flagEmoji = "🇩🇪"),
        IntlPhoneCountry("SE", "السويد", "+46", 9, 9, listOf("7"), "701234567", flagEmoji = "🇸🇪"),
        IntlPhoneCountry("US", "الولايات المتحدة", "+1", 10, 10, emptyList(), "2025550123", flagEmoji = "🇺🇸"),
        IntlPhoneCountry("GB", "بريطانيا", "+44", 10, 10, listOf("7"), "7400123456", flagEmoji = "🇬🇧")
    )

    val defaultSyria: IntlPhoneCountry get() = countries.first()

    fun findByCode(code: String): IntlPhoneCountry =
        countries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: defaultSyria

    fun splitInitial(rawPhone: String): Pair<IntlPhoneCountry, String> {
        val western = DigitNormalizer.phoneChars(rawPhone.trim())
            .replace(" ", "").replace("-", "").replace("(", "").replace(")", "")
        if (western.isBlank()) return defaultSyria to ""
        val noPlus = when {
            western.startsWith("+") -> western.drop(1)
            western.startsWith("00") -> western.drop(2)
            else -> ""
        }
        if (noPlus.isNotBlank()) {
            val matched = countries.sortedByDescending { it.dialCode.length }
                .firstOrNull { noPlus.startsWith(it.dialCode.drop(1)) }
            if (matched != null) {
                return matched to noPlus.drop(matched.dialCode.drop(1).length)
            }
        }
        return defaultSyria to western.filter { it.isDigit() }
    }

    fun sanitizeTyping(
        rawTyped: String,
        currentCountry: IntlPhoneCountry
    ): Pair<IntlPhoneCountry, String> {
        val compact = DigitNormalizer.phoneChars(rawTyped)
            .replace(" ", "").replace("-", "").replace("(", "").replace(")", "")
        var activeCountry = currentCountry
        var work = compact

        if (work.startsWith("+") || work.startsWith("00")) {
            val noPlus = if (work.startsWith("+")) work.drop(1) else work.drop(2)
            val matched = countries.sortedByDescending { it.dialCode.length }
                .firstOrNull { noPlus.startsWith(it.dialCode.drop(1)) }
            if (matched != null) {
                activeCountry = matched
                work = noPlus.drop(matched.dialCode.drop(1).length)
            }
        }

        val digitsOnly = work.filter { it.isDigit() }
        val allowedCap = if (digitsOnly.startsWith("0")) activeCountry.maxLen + 1 else activeCountry.maxLen
        val capped = if (digitsOnly.length > allowedCap) digitsOnly.take(allowedCap) else digitsOnly
        return activeCountry to capped
    }

    fun validateAndFormat(
        rawInput: String,
        country: IntlPhoneCountry,
        required: Boolean = true
    ): PhoneValidationResult {
        val compact = DigitNormalizer.phoneChars(rawInput.trim())
            .replace(" ", "").replace("-", "").replace("(", "").replace(")", "")
        if (compact.isBlank()) {
            return if (required) {
                PhoneValidationResult(
                    isValid = false,
                    isEmpty = true,
                    e164 = "",
                    normalizedLocal = "",
                    errorMessage = "يرجى إدخال رقم الهاتف (مثال: 0962685312 أو ${country.example})."
                )
            } else {
                PhoneValidationResult(true, true, "", "", "")
            }
        }
        if (!compact.all { it.isDigit() || it == '+' }) {
            return PhoneValidationResult(false, false, "", "", "رقم الهاتف غير صالح، استخدم الأرقام فقط.")
        }
        var digits = compact.removePrefix("+")
        if (digits.startsWith("00")) digits = digits.drop(2)
        val dialDigits = country.dialCode.drop(1)
        if (digits.startsWith(dialDigits) && digits.length > country.maxLen) {
            digits = digits.drop(dialDigits.length)
        }
        while (digits.startsWith("0") && digits.length > 1) {
            digits = digits.drop(1)
        }
        if (digits.isBlank() || digits == "0") {
            return PhoneValidationResult(
                false, false, "", "",
                "أدخل الأرقام بعد النداء ${country.dialCode} (مثال: ${country.example})."
            )
        }
        if (digits.length < country.minLen) {
            return PhoneValidationResult(
                false, false, "", digits,
                "رقم الهاتف قصير جداً (${digits.length}/${country.minLen} أرقام بعد ${country.dialCode})."
            )
        }
        if (digits.length > country.maxLen) {
            return PhoneValidationResult(
                false, false, "", digits,
                "رقم الهاتف طويل جداً وتجاوز الحد المسموح (${country.maxLen} أرقام بعد ${country.dialCode})."
            )
        }
        if (country.startsWith.isNotEmpty() && country.startsWith.none { digits.startsWith(it) }) {
            val starts = country.startsWith.joinToString(" أو ")
            return PhoneValidationResult(
                false, false, "", digits,
                "رقم غير صالح لدولة ${country.nameAr}: يجب أن يبدأ بـ $starts (مثال: ${country.example})."
            )
        }
        if (digits.toSet().size <= 1) {
            return PhoneValidationResult(false, false, "", digits, "رقم غير صالح، يرجى إدخال رقم حقيقي صحيح.")
        }
        val formatted = "${country.dialCode}$digits"
        return PhoneValidationResult(true, false, formatted, digits, "")
    }
}

@Composable
fun SyriaGreenFlagIcon(modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier
            .size(width = 24.dp, height = 16.dp)
            .clip(RoundedCornerShape(3.dp))
            .border(0.6.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(3.dp))
    ) {
        val w = size.width
        val h = size.height
        val bandH = h / 3f
        // Top Green Stripe (Syrian Independence / Green Flag)
        drawRect(color = Color(0xFF007A3D), topLeft = Offset.Zero, size = Size(w, bandH))
        // Middle White Stripe
        drawRect(color = Color.White, topLeft = Offset(0f, bandH), size = Size(w, bandH))
        // Bottom Black Stripe
        drawRect(color = Color(0xFF111827), topLeft = Offset(0f, bandH * 2f), size = Size(w, bandH + 1f))

        // Three Crimson Five-Pointed Stars centered in the white stripe
        val starCy = bandH + bandH / 2f
        val starR = bandH * 0.38f
        val centers = listOf(w * 0.24f, w * 0.50f, w * 0.76f)
        centers.forEach { cx ->
            val path = Path()
            for (i in 0 until 10) {
                val angle = -PI / 2.0 + i * (PI / 5.0)
                val r = if (i % 2 == 0) starR else starR * 0.42f
                val px = cx + (r * cos(angle)).toFloat()
                val py = starCy + (r * sin(angle)).toFloat()
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            drawPath(path = path, color = Color(0xFFCE1126))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RaqInternationalPhoneInput(
    localDigits: String,
    selectedCountry: IntlPhoneCountry,
    onLocalDigitsChange: (String) -> Unit,
    onCountryChange: (IntlPhoneCountry) -> Unit,
    required: Boolean = true,
    showValidationWhenEmpty: Boolean = false,
    containerColor: Color = RaqCardElevated,
    modifier: Modifier = Modifier
) {
    var showPickerSheet by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var touched by remember { mutableStateOf(false) }

    val validation = remember(localDigits, selectedCountry, required) {
        InternationalPhoneHelper.validateAndFormat(localDigits, selectedCountry, required)
    }

    val borderCol = when {
        !validation.isEmpty && validation.isValid -> RaqEmerald.copy(alpha = 0.75f)
        (!validation.isEmpty || (showValidationWhenEmpty && touched)) && !validation.isValid -> RaqCoralRed.copy(alpha = 0.75f)
        selectedCountry.isSyria -> RaqEmerald.copy(alpha = 0.5f)
        else -> RaqBorderSubtle
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Country Selector Capsule (Syria Green Flag Highlighted)
                Surface(
                    modifier = Modifier
                        .height(54.dp)
                        .clip(RoundedCornerShape(RaqRadius.md))
                        .bounceClick { showPickerSheet = true },
                    shape = RoundedCornerShape(RaqRadius.md),
                    color = if (selectedCountry.isSyria) RaqEmerald.copy(alpha = 0.12f) else containerColor,
                    border = BorderStroke(
                        width = if (selectedCountry.isSyria) 1.2.dp else 0.9.dp,
                        color = if (selectedCountry.isSyria) RaqEmerald.copy(alpha = 0.55f) else RaqBorderSubtle
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (selectedCountry.isSyria) {
                            SyriaGreenFlagIcon()
                        } else {
                            Text(selectedCountry.flagEmoji, fontSize = 16.sp)
                        }
                        Text(
                            text = selectedCountry.dialCode,
                            color = if (selectedCountry.isSyria) RaqEmerald else RaqTextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = "تغيير الدولة",
                            tint = RaqTextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Digits Input Field
                TextField(
                    value = localDigits,
                    onValueChange = { typed ->
                        touched = true
                        val (newCountry, cleanDigits) = InternationalPhoneHelper.sanitizeTyping(typed, selectedCountry)
                        if (newCountry.code != selectedCountry.code) {
                            onCountryChange(newCountry)
                        }
                        onLocalDigitsChange(cleanDigits)
                    },
                    placeholder = {
                        Text(
                            text = selectedCountry.example,
                            color = RaqTextMuted,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    shape = RoundedCornerShape(RaqRadius.md),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = containerColor,
                        unfocusedContainerColor = containerColor,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = RaqTextPrimary,
                        unfocusedTextColor = RaqTextPrimary,
                        cursorColor = RaqGold
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, borderCol, RoundedCornerShape(RaqRadius.md))
                )
            }
        }

        // Dynamic Guidance / Strict Validation Status Line
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            when {
                !validation.isEmpty && validation.isValid -> {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(14.dp))
                    Text(
                        text = "رقم الهاتف صحيح ✓",
                        color = RaqEmerald,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                (!validation.isEmpty || (showValidationWhenEmpty && touched)) && !validation.isValid -> {
                    Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = RaqCoralRed, modifier = Modifier.size(14.dp))
                    Text(
                        text = validation.errorMessage,
                        color = RaqCoralRed,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                else -> {
                    Icon(Icons.Filled.Info, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(13.dp))
                    Text(
                        text = "أدخل رقم هاتفك مثل: 0962685312 أو 962685312",
                        color = RaqTextMuted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }
        }
    }

    if (showPickerSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPickerSheet = false },
            containerColor = RaqDeepNavy
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("اختر الدولة ورمز النداء", style = MaterialTheme.typography.titleLarge, color = RaqTextPrimary)
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("ابحث باسم الدولة أو النداء (مثل سوريا أو 963)...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = RaqGold) },
                    singleLine = true,
                    shape = RoundedCornerShape(RaqRadius.md),
                    modifier = Modifier.fillMaxWidth()
                )
                val q = DigitNormalizer.phoneChars(searchQuery.trim()).lowercase()
                val filtered = remember(q) {
                    if (q.isBlank()) InternationalPhoneHelper.countries
                    else InternationalPhoneHelper.countries.filter {
                        it.nameAr.contains(q) || it.dialCode.contains(q) || it.code.lowercase().contains(q)
                    }
                }
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.code }) { country ->
                        val isChosen = country.code == selectedCountry.code
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(RaqRadius.md))
                                .bounceClick {
                                    onCountryChange(country)
                                    val (_, clean) = InternationalPhoneHelper.sanitizeTyping(localDigits, country)
                                    onLocalDigitsChange(clean)
                                    showPickerSheet = false
                                    searchQuery = ""
                                },
                            shape = RoundedCornerShape(RaqRadius.md),
                            color = when {
                                country.isSyria -> RaqEmerald.copy(alpha = 0.14f).compositeOver(RaqCardSurface)
                                isChosen -> RaqGold.copy(alpha = 0.14f).compositeOver(RaqCardSurface)
                                else -> RaqCardSurface
                            },
                            border = BorderStroke(
                                width = if (country.isSyria || isChosen) 1.3.dp else 0.7.dp,
                                color = if (country.isSyria) RaqEmerald.copy(alpha = 0.55f) else if (isChosen) RaqGold else RaqBorderSubtle
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (country.isSyria) SyriaGreenFlagIcon() else Text(country.flagEmoji, fontSize = 18.sp)
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(country.nameAr, color = RaqTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                            if (country.isSyria) StatusChipBadge("الافتراضي", RaqEmerald)
                                        }
                                        Text("مثال: ${country.example}", color = RaqTextMuted, fontSize = 11.sp)
                                    }
                                }
                                Text(
                                    text = country.dialCode,
                                    color = if (country.isSyria) RaqEmerald else RaqCyan,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SocialBrandVectorIcon(
    link: SocialLinkModel,
    size: Dp = 20.dp
) {
    val raw = "${link.iconClass} ${link.name} ${link.url}".lowercase()
    when {
        raw.contains("whatsapp") || raw.contains("واتس") || raw.contains("wa.me") -> {
            Canvas(modifier = Modifier.size(size)) {
                val r = this.size.minDimension * 0.44f
                drawCircle(color = Color(0xFF25D366), radius = r, center = center)
                val phonePath = Path().apply {
                    moveTo(center.x - r * 0.35f, center.y - r * 0.25f)
                    quadraticBezierTo(center.x - r * 0.42f, center.y + r * 0.22f, center.x + r * 0.28f, center.y + r * 0.35f)
                }
                drawPath(phonePath, color = Color.White, style = Stroke(width = r * 0.26f, cap = StrokeCap.Round))
            }
        }
        raw.contains("telegram") || raw.contains("تلي") || raw.contains("تلغ") || raw.contains("t.me") -> {
            Canvas(modifier = Modifier.size(size)) {
                val r = this.size.minDimension * 0.45f
                drawCircle(color = Color(0xFF229ED9), radius = r, center = center)
                val plane = Path().apply {
                    moveTo(center.x - r * 0.45f, center.y + r * 0.02f)
                    lineTo(center.x + r * 0.42f, center.y - r * 0.35f)
                    lineTo(center.x + r * 0.22f, center.y + r * 0.42f)
                    lineTo(center.x - r * 0.05f, center.y + r * 0.16f)
                    close()
                }
                drawPath(plane, color = Color.White)
            }
        }
        raw.contains("facebook") || raw.contains("فيس") || raw.contains("fb.com") -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(Color(0xFF1877F2)),
                contentAlignment = Alignment.Center
            ) {
                Text("f", color = Color.White, fontWeight = FontWeight.Black, fontSize = 13.sp)
            }
        }
        raw.contains("instagram") || raw.contains("انست") || raw.contains("إنست") -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFFF58529), Color(0xFFDD2A7B), Color(0xFF8134AF))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(size * 0.56f)) {
                    drawCircle(color = Color.White, radius = this.size.minDimension * 0.32f, style = Stroke(width = 3f))
                }
            }
        }
        raw.contains("twitter") || raw.contains("x-twitter") || raw.contains("x.com") -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(Color(0xFF1E293B)),
                contentAlignment = Alignment.Center
            ) {
                Text("𝕏", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
        raw.contains("tiktok") || raw.contains("تيك") -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(Color(0xFF0F172A)),
                contentAlignment = Alignment.Center
            ) {
                Text("♪", color = Color(0xFF25F4EE), fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
            }
        }
        else -> {
            Icon(Icons.Filled.Public, contentDescription = link.name, tint = RaqCyan, modifier = Modifier.size(size))
        }
    }
}

/**
 * Unified, sleek Apple-inspired bottom footer bar used on both HomeScreen & AccountHubScreen.
 * Shows ONLY Center Address with prominent Google Maps pin button, synced social media icons,
 * direct "تواصل معنا" CTA, optional legal links, and clean copyright line.
 */
@Composable
fun RaqamiyatOfficialFooterBar(
    legal: LegalPagesModel,
    socialLinks: List<SocialLinkModel>,
    showLegalPills: Boolean = true,
    showVersion: Boolean = false,
    versionName: String = "1.0.0",
    onOpenMap: () -> Unit,
    onOpenContact: () -> Unit,
    onOpenLegalDoc: (String) -> Unit
) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = RaqCardSurface,
        border = BorderStroke(
            1.dp,
            Brush.linearGradient(
                listOf(
                    RaqGold.copy(alpha = 0.45f),
                    RaqEmerald.copy(alpha = 0.35f),
                    RaqCardStroke
                )
            )
        ),
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            RaqCardSurface,
                            RaqObsidian.copy(alpha = 0.85f)
                        )
                    )
                )
                .padding(horizontal = 18.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Centered Brand Identity Pill
            Surface(
                shape = RoundedCornerShape(RaqRadius.pill),
                color = RaqObsidian.copy(alpha = 0.55f),
                border = BorderStroke(0.8.dp, RaqGold.copy(alpha = 0.32f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    PulsingLiveDot(color = RaqEmerald, size = 6.dp)
                    Text(
                        text = legal.storeName.ifBlank { "رقميات | RAQAMIYAT" },
                        color = RaqTextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp
                    )
                }
            }

            // 1. Center Address + Clickable Google Maps Pin Card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = RaqObsidian.copy(alpha = 0.62f),
                border = BorderStroke(0.9.dp, RaqEmerald.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .bounceClick { onOpenMap() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = RaqEmerald.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, RaqEmerald.copy(alpha = 0.5f)),
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.LocationOn, contentDescription = "موقع المركز على الخريطة", tint = RaqEmerald, modifier = Modifier.size(22.dp))
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("مركز رقميات الرئيسي", color = RaqEmerald, fontWeight = FontWeight.ExtraBold, fontSize = 11.5.sp)
                        Text(
                            text = legal.centerAddress.ifBlank { "حلب — الأنصاري الشرقي — جانب حلويات الأفراح" },
                            color = RaqTextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(RaqRadius.pill),
                        color = RaqEmerald.copy(alpha = 0.14f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("الخريطة", color = RaqEmerald, fontWeight = FontWeight.Bold, fontSize = 10.5.sp)
                            Icon(Icons.Filled.OpenInNew, contentDescription = null, tint = RaqEmerald, modifier = Modifier.size(13.dp))
                        }
                    }
                }
            }

            // 2. Social Media Icons Row + Direct "تواصل معنا" CTA
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (socialLinks.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(socialLinks, key = { "footer_soc_${it.id}" }) { link ->
                            Surface(
                                shape = CircleShape,
                                color = RaqObsidian.copy(alpha = 0.78f),
                                border = BorderStroke(0.9.dp, RaqBorderSubtle),
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .bounceClick {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url)))
                                        }
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    SocialBrandVectorIcon(link = link, size = 22.dp)
                                }
                            }
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(RaqRadius.pill),
                    color = RaqGold.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, RaqGold.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(RaqRadius.pill))
                        .bounceClick { onOpenContact() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Filled.SupportAgent, contentDescription = null, tint = RaqGold, modifier = Modifier.size(16.dp))
                        Text("تواصل معنا", color = RaqGold, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                    }
                }
            }

            // 3. Quick Synced Legal Pills
            if (showLegalPills) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val docs = listOf(
                        "about" to "من نحن",
                        "privacy" to "الخصوصية",
                        "terms" to "الشروط والأحكام",
                        "delivery" to "الشحن والتوصيل",
                        "refund" to "الاستبدال والضمان"
                    )
                    items(docs, key = { "ft_leg_${it.first}" }) { (docKey, docTitle) ->
                        Surface(
                            shape = RoundedCornerShape(RaqRadius.pill),
                            color = RaqObsidian.copy(alpha = 0.68f),
                            border = BorderStroke(0.75.dp, RaqBorderSubtle),
                            modifier = Modifier
                                .clip(RoundedCornerShape(RaqRadius.pill))
                                .bounceClick { onOpenLegalDoc(docKey) }
                        ) {
                            Text(
                                text = docTitle,
                                color = RaqTextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                RaqGold.copy(alpha = 0.45f),
                                RaqEmerald.copy(alpha = 0.35f),
                                Color.Transparent
                            )
                        )
                    )
            )

            // 4. Centered Official Bottom Copyright Strip
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "جميع الحقوق محفوظة © 2026 لمؤسسة رامي قصاص بن ماهر — س.ت حلب ${legal.crNumber}",
                    color = RaqTextSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                if (showVersion) {
                    Surface(
                        shape = RoundedCornerShape(RaqRadius.pill),
                        color = RaqObsidian.copy(alpha = 0.55f),
                        border = BorderStroke(0.6.dp, RaqBorderSubtle)
                    ) {
                        Text(
                            text = "إصدار التطبيق $versionName",
                            color = RaqTextMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}
