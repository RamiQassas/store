package com.raqamiyat.app.model

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong

enum class BottomNavTab(val labelAr: String) {
    HOME("الرئيسية"),
    CATEGORIES("التصنيفات"),
    WALLET("المحفظة"),
    ORDERS("طلباتي"),
    ACCOUNT("حسابي")
}

enum class ProductSortOption(val labelAr: String) {
    FEATURED("الأكثر تميزاً"),
    NEWEST("الأحدث وصولاً"),
    PRICE_LOW_HIGH("السعر: الأقل أولاً"),
    PRICE_HIGH_LOW("السعر: الأعلى أولاً")
}

data class BannerModel(
    val id: String,
    val tag: String,
    val title: String,
    val subtitle: String,
    val actionType: String,
    val actionTarget: String,
    val ctaLabel: String = "",
    val imageUrl: String = ""
)

data class CategoryModel(
    val id: String,
    val name: String,
    val imageUrl: String,
    val isFeatured: Boolean,
    val productCount: Int
)

data class VariantModel(
    val id: String,
    val name: String,
    val sku: String,
    val priceUsd: Double,
    val priceSyp: Double
)

data class FormFieldModel(
    val name: String,
    val label: String,
    val type: String,
    val placeholder: String,
    val required: Boolean,
    val options: List<String> = emptyList()
)

data class ProductModel(
    val id: String,
    val name: String,
    val code: String,
    val description: String,
    val instructions: String,
    val categoryId: String,
    val categoryName: String,
    val imageUrl: String,
    val priceUsd: Double,
    val priceSyp: Double,
    val productType: String,
    val isFeatured: Boolean,
    val isSale: Boolean,
    val isOutOfStock: Boolean,
    val deliveryTimeDisplay: String,
    val avgRating: Double = 0.0,
    val reviewsCount: Int = 0,
    val formFields: List<FormFieldModel> = emptyList(),
    val variants: List<VariantModel> = emptyList()
)

data class SocialLinkModel(
    val id: String,
    val name: String,
    val url: String,
    val iconClass: String = ""
)

data class PlatformReviewModel(
    val id: String,
    val authorName: String,
    val rating: Int,
    val text: String,
    val adminReply: String = "",
    val createdAt: String = ""
)

data class ProductReviewModel(
    val id: String,
    val authorName: String,
    val rating: Int,
    val comment: String,
    val adminNote: String = "",
    val createdAt: String = "",
    val moderationStatus: String = "approved"
)

data class ProductReviewsBundle(
    val avgRating: Double = 0.0,
    val reviewsCount: Int = 0,
    val canReview: Boolean = false,
    val userReview: ProductReviewModel? = null,
    val reviews: List<ProductReviewModel> = emptyList()
)

data class AreaShippingModel(
    val name: String,
    val pricingMode: String = "inherit", // inherit | addon | fixed
    val hasCustomFee: Boolean = false,
    val govFeeUsd: Double = 0.0,
    val extraFeeUsd: Double = 0.0,
    val customFeeUsd: Double? = null,
    val effectiveFeeUsd: Double = 0.0,
    val effectiveFeeSyp: Double = 0.0,
    val isFree: Boolean = false
)

data class AreaPricingBreakdown(
    val effectiveFeeUsd: Double,
    val isFree: Boolean,
    val isAreaOverride: Boolean,
    val pricingMode: String,
    val govFeeUsd: Double,
    val extraFeeUsd: Double
)

data class GovernorateShippingModel(
    val code: String,
    val name: String,
    val feeUsd: Double,
    val feeSyp: Double,
    val isFree: Boolean,
    val isAleppo: Boolean,
    val sameDay: Boolean,
    val eta: String,
    val enabled: Boolean = true,
    val areas: List<String> = emptyList(),
    val areaDetails: List<AreaShippingModel> = emptyList()
) {
    fun resolveDetailedShipping(areaName: String): AreaPricingBreakdown {
        val govBase = if (isFree || feeUsd <= 0.0) 0.0 else feeUsd
        val clean = areaName.trim()
        if (clean.isNotEmpty()) {
            val match = areaDetails.firstOrNull { it.name.trim() == clean }
            if (match != null && match.hasCustomFee) {
                val eff = if (match.isFree || match.effectiveFeeUsd <= 0.0) 0.0 else match.effectiveFeeUsd
                return AreaPricingBreakdown(
                    effectiveFeeUsd = eff,
                    isFree = (eff == 0.0),
                    isAreaOverride = true,
                    pricingMode = match.pricingMode,
                    govFeeUsd = govBase,
                    extraFeeUsd = match.extraFeeUsd
                )
            }
        }
        return AreaPricingBreakdown(
            effectiveFeeUsd = govBase,
            isFree = (govBase == 0.0),
            isAreaOverride = false,
            pricingMode = "inherit",
            govFeeUsd = govBase,
            extraFeeUsd = 0.0
        )
    }

    fun resolveShippingForArea(areaName: String): Triple<Double, Boolean, Boolean> {
        val b = resolveDetailedShipping(areaName)
        return Triple(b.effectiveFeeUsd, b.isFree, b.isAreaOverride)
    }
}

data class DeliveryAddressInput(
    val governorateCode: String = "aleppo",
    val governorateName: String = "حلب",
    val area: String = "",
    val isManualArea: Boolean = false,
    val recipientName: String = "",
    val delegateName: String = "",
    val recipientPhone: String = "",
    val altPhone: String = "",
    val street: String = "",
    val building: String = "",
    val floor: String = "",
    val notes: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val googleMapsUrl: String = ""
)

data class ActionFeedbackState(
    val visible: Boolean = false,
    val isLoading: Boolean = false,
    val isSuccess: Boolean = false,
    val title: String = "",
    val subtitle: String = ""
)

data class OrderShippingInfo(
    val name: String = "",
    val delegateName: String = "",
    val phone: String = "",
    val altPhone: String = "",
    val address: String = "",
    val governorate: String = "",
    val area: String = "",
    val street: String = "",
    val building: String = "",
    val floor: String = "",
    val notes: String = "",
    val eta: String = "",
    val feeUsd: Double = 0.0,
    val feeSyp: Double = 0.0,
    val isFree: Boolean = false,
    val googleMapsUrl: String = ""
)

data class HomeFeedData(
    val sypRate: Double,
    val banners: List<BannerModel>,
    val categories: List<CategoryModel>,
    val featuredProducts: List<ProductModel>,
    val offerProducts: List<ProductModel>,
    val bestSellers: List<ProductModel>,
    val digitalProducts: List<ProductModel>,
    val latestProducts: List<ProductModel>,
    val allProducts: List<ProductModel>,
    val gateways: List<GatewayModel>,
    val shippingGovernorates: List<GovernorateShippingModel> = emptyList(),
    val quickAmountsUsd: List<String> = emptyList(),
    val quickAmountsSyp: List<String> = emptyList(),
    val socialLinks: List<SocialLinkModel> = emptyList(),
    val platformReviews: List<PlatformReviewModel> = emptyList(),
    val legalMeta: LegalPagesModel = LegalPagesModel()
)

data class CartEntry(
    val productId: String,
    val productName: String,
    val variantId: String,
    val variantName: String,
    val imageUrl: String,
    val unitPriceUsd: Double,
    val quantity: Int,
    val customInput: String = ""
) {
    val lineKey: String get() = "$productId::$variantId::${customInput.trim()}"
    val lineSubtotalUsd: Double get() = unitPriceUsd * quantity
}

data class CouponState(
    val code: String = "",
    val isValid: Boolean = false,
    val discountUsd: Double = 0.0,
    val finalTotalUsd: Double = 0.0,
    val message: String = "",
    val isChecking: Boolean = false
)

data class GatewayModel(
    val provider: String,
    val name: String,
    val subtitle: String,
    val logoUrl: String,
    val type: String,
    val supportsUsd: Boolean,
    val supportsSyp: Boolean,
    val isComingSoon: Boolean,
    val isMaintenanceMode: Boolean,
    val minDepositUsd: Double,
    val maxDepositUsd: Double,
    val depositFeePercent: Double,
    val manualInstructions: String = "",
    val accountIdentifier: String = ""
) {
    val isBlocked: Boolean get() = isComingSoon || isMaintenanceMode
}

data class WalletTransactionModel(
    val id: String,
    val methodName: String,
    val amount: Double,
    val amountSyp: Double = amount,
    val currency: String,
    val status: String,
    val statusAr: String,
    val createdAt: String
)

data class WalletState(
    val isAuthenticated: Boolean = false,
    val balanceUsd: Double = 0.0,
    val balanceSyp: Double = 0.0,
    val walletCurrency: String = "SYP",
    val sypRate: Double = 15000.0,
    val gateways: List<GatewayModel> = emptyList(),
    val quickAmountsUsd: List<String> = listOf("5", "10", "25", "50", "100"),
    val quickAmountsSyp: List<String> = listOf("10000", "25000", "50000", "100000"),
    val savedMtnPhones: List<String> = emptyList(),
    val savedSyriatelPhones: List<String> = emptyList(),
    val recentTransactions: List<WalletTransactionModel> = emptyList()
)

data class OrderSummaryModel(
    val id: String,
    val number: String,
    val title: String,
    val imageUrl: String,
    val status: String,
    val statusAr: String,
    val isPaid: Boolean,
    val paymentMethodAr: String,
    val totalUsd: Double,
    val totalSyp: Double,
    val createdAt: String,
    val hasPhysicalProducts: Boolean = false,
    val shippingSummary: String = "",
    val shippingMapUrl: String = "",
    val fulfillment: Map<String, String> = emptyMap(),
    val canCancel: Boolean = false
)

data class OrderLineItem(
    val id: String,
    val productId: String,
    val productName: String,
    val variantName: String,
    val imageUrl: String,
    val quantity: Int,
    val unitPriceUsd: Double,
    val subtotalUsd: Double,
    val subtotalSyp: Double
)

data class OrderLogEntry(
    val status: String,
    val note: String,
    val createdAt: String
)

data class OrderDetailModel(
    val id: String,
    val number: String,
    val status: String,
    val statusAr: String,
    val isPaid: Boolean,
    val hasPhysicalProducts: Boolean = false,
    val paymentMethodAr: String,
    val subtotalUsd: Double,
    val discountUsd: Double,
    val totalUsd: Double,
    val totalSyp: Double,
    val shippingInfo: OrderShippingInfo? = null,
    val createdAt: String,
    val items: List<OrderLineItem>,
    val fulfillment: Map<String, String>,
    val customerInputs: List<Pair<String, String>>,
    val logs: List<OrderLogEntry>,
    val canCancel: Boolean,
    val refundRequested: Boolean,
    val canRequestRefund: Boolean
)

data class UserProfileModel(
    val uid: String = "",
    val username: String = "",
    val email: String = "",
    val firstName: String = "",
    val lastName: String = "",
    val fullName: String = "",
    val phone: String = "",
    val tierAr: String = "عميل",
    val emailVerified: Boolean = false,
    val kycStatus: String = "none",
    val twoFactorEnabled: Boolean = false,
    val isAdmin: Boolean = false,
    val ordersTotal: Int = 0,
    val ordersCompleted: Int = 0,
    val joinedAt: String = ""
)

data class AppNotificationModel(
    val id: String,
    val category: String,
    val title: String,
    val body: String,
    val actionUrl: String,
    val createdAt: String = ""
)

data class LegalPagesModel(
    val storeName: String = "منصة رقميات | RAQAMIYAT",
    val legalEntity: String = "مؤسسة رامي قصاص بن ماهر",
    val crNumber: String = "98580",
    val crCity: String = "س.ت حلب 98580",
    val centerAddress: String = "حلب — الأنصاري الشرقي — جانب حلويات الأفراح",
    val mailingAddress: String = "حلب — الفرقان — مكتب المرن رقم 20 ضمن منطقة A",
    val mapUrl: String = "https://maps.app.goo.gl/DhoKs6niQfkYPmKb9",
    val officialUrl: String = "https://raqamiyatapp.com",
    val supportEmail: String = "raqamiyatapp@gmail.com",
    val aboutUs: String = "",
    val privacyPolicy: String = "",
    val termsOfService: String = "",
    val deliveryPolicy: String = "",
    val refundPolicy: String = "",
    val socialLinks: List<SocialLinkModel> = emptyList()
)

data class SupportChatMessageModel(
    val id: String,
    val text: String,
    val isStaff: Boolean,
    val senderName: String,
    val createdAt: String
)

data class PendingMtnPaymentState(
    val invoiceNumber: Long,
    val depositId: String = "",
    val orderId: String = "",
    val amountDisplay: String = "",
    val step: Int = 1, // 1 = enter phone, 2 = enter SMS OTP
    val phone: String = "",
    val operationNumber: String = "",
    val remainingSeconds: Int = 600,
    val isBusy: Boolean = false,
    val errorMessage: String = ""
)

data class PendingSyriatelPaymentState(
    val transactionId: String,
    val depositId: String = "",
    val orderId: String = "",
    val amountDisplay: String = "",
    val step: Int = 1, // 1 = enter Syriatel MSISDN, 2 = enter OTP / resendOTP
    val phone: String = "",
    val remainingSeconds: Int = 600,
    val otpTriesRemaining: Int = 3,
    val resendNonce: Int = 0,
    val isBusy: Boolean = false,
    val errorMessage: String = "",
    val infoMessage: String = ""
)

data class CarrierPhoneCheck(
    val cleanPhone: String,
    val isValid: Boolean,
    val hasPrefixMismatch: Boolean,
    val errorMessage: String = ""
)

data class PendingOtpVerificationState(
    val pendingUid: String,
    val email: String,
    val purpose: String,
    val infoMessage: String
)

data class PendingPasswordResetState(
    val pendingUid: String,
    val email: String,
    val infoMessage: String
)

object DigitNormalizer {
    val MTN_PREFIXES = listOf("094", "095", "096")
    val SYRIATEL_PREFIXES = listOf("093", "098", "099")

    fun toAsciiDigits(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                in '٠'..'٩' -> append(('0'.code + (ch.code - '٠'.code)).toChar())
                in '۰'..'۹' -> append(('0'.code + (ch.code - '۰'.code)).toChar())
                '٫', ',' -> append('.')
                else -> append(ch)
            }
        }
    }

    fun digitsOnly(raw: String, maxLen: Int = Int.MAX_VALUE): String =
        toAsciiDigits(raw).filter { it in '0'..'9' }.take(maxLen)

    fun phoneChars(raw: String): String =
        toAsciiDigits(raw).filter { (it in '0'..'9') || it == '+' }

    /**
     * Normalizes Syrian local mobile input to max 10 digits (`09XXXXXXXX`),
     * safely converting pasted `+963` / `963` / `00963` numbers into `09XXXXXXXX`.
     */
    fun syrianLocal10(raw: String): String {
        val digits = toAsciiDigits(raw).filter { it in '0'..'9' }
        val local = when {
            digits.startsWith("00963") && digits.length >= 14 -> "0" + digits.drop(5)
            digits.startsWith("963") && digits.length >= 12 -> "0" + digits.drop(3)
            digits.startsWith("9") && digits.length == 9 -> "0$digits"
            else -> digits
        }
        return local.take(10)
    }

    fun validateCarrierPhone(
        raw: String,
        prefixes: List<String>,
        carrierLabelAr: String
    ): CarrierPhoneCheck {
        val clean = syrianLocal10(raw)
        val mismatch = when {
            clean.length >= 3 -> prefixes.none { clean.startsWith(it) }
            clean.length == 2 -> clean != "09"
            clean.length == 1 -> clean != "0"
            else -> false
        }
        val err = when {
            clean.isEmpty() ->
                "يرجى إدخال رقم $carrierLabelAr المكون من 10 أرقام."
            mismatch ->
                "هذا الرقم غير تابع لشبكة $carrierLabelAr، يرجى التحقق من الرقم."
            clean.length != 10 ->
                "يجب أن يتكون الرقم من 10 أرقام (الحالي ${clean.length} من 10)."
            else -> ""
        }
        return CarrierPhoneCheck(
            cleanPhone = clean,
            isValid = err.isEmpty() && clean.length == 10 && prefixes.any { clean.startsWith(it) },
            hasPrefixMismatch = mismatch,
            errorMessage = err
        )
    }

    fun validateMtnPhone(raw: String): CarrierPhoneCheck =
        validateCarrierPhone(raw, MTN_PREFIXES, "كاش موبايل MTN")

    fun validateSyriatelPhone(raw: String): CarrierPhoneCheck =
        validateCarrierPhone(raw, SYRIATEL_PREFIXES, "سيريتل كاش")

    fun decimalChars(raw: String): String {
        val norm = toAsciiDigits(raw)
        var hasDot = false
        return buildString {
            for (c in norm) {
                if (c in '0'..'9') {
                    append(c)
                } else if (c == '.' && !hasDot) {
                    hasDot = true
                    append(c)
                }
            }
        }
    }
}

data class AppVersionInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val localApkUrl: String,
    val downloadPageUrl: String = "https://raqamiyatapp.com/download/app/",
    val releaseNotes: String,
    val forceUpdate: Boolean
)

object CurrencyFormatter {
    fun formatPrimary(amountUsd: Double, preferredCurrency: String, sypRate: Double): String {
        val safeRate = if (sypRate > 1.0) sypRate else 15000.0
        val syp = (amountUsd * safeRate).roundToLong()
        return "${NumberFormat.getNumberInstance(Locale.US).format(syp)} ل.س"
    }

    fun formatSecondary(amountUsd: Double, preferredCurrency: String, sypRate: Double): String {
        return ""
    }

    fun formatUsd(amountUsd: Double, sypRate: Double = 15000.0): String {
        val safeRate = if (sypRate > 1.0) sypRate else 15000.0
        val syp = (amountUsd * safeRate).roundToLong()
        return "${NumberFormat.getNumberInstance(Locale.US).format(syp)} ل.س"
    }

    fun formatSypDirect(amountSyp: Double): String {
        val syp = amountSyp.roundToLong()
        return "${NumberFormat.getNumberInstance(Locale.US).format(syp)} ل.س"
    }

    fun formatSypFee(amountSyp: Double): String {
        val clean = amountSyp.coerceAtLeast(0.0)
        val rounded = clean.roundToLong().toDouble()
        return if (kotlin.math.abs(clean - rounded) < 0.01) {
            "${NumberFormat.getNumberInstance(Locale.US).format(clean.roundToLong())} ل.س"
        } else {
            val formatted = String.format(Locale.US, "%.2f", clean).trimEnd('0').trimEnd('.')
            "$formatted ل.س"
        }
    }
}

data class CheckoutCostBreakdown(
    val goodsUsd: Double,
    val discountUsd: Double,
    val shippingFeeUsd: Double,
    val goodsSyp: Long,
    val discountSyp: Long,
    val shippingFeeSyp: Long,
    val gatewayFeeSyp: Double,
    val finalTotalUsd: Double,
    val finalTotalSyp: Double,
    val hasDiscount: Boolean,
    val hasShippingFee: Boolean,
    val hasGatewayFee: Boolean
)

fun computeCheckoutCostBreakdown(
    goodsUsd: Double,
    discountUsd: Double,
    shippingFeeUsd: Double,
    selectedGateway: GatewayModel?,
    sypRate: Double
): CheckoutCostBreakdown {
    val safeRate = if (sypRate > 1.0) sypRate else 15000.0
    val safeGoodsUsd = goodsUsd.coerceAtLeast(0.0)
    val safeDiscountUsd = discountUsd.coerceIn(0.0, safeGoodsUsd)
    val safeShippingUsd = shippingFeeUsd.coerceAtLeast(0.0)

    val goodsSyp = (safeGoodsUsd * safeRate).roundToLong()
    val discountSyp = (safeDiscountUsd * safeRate).roundToLong().coerceAtMost(goodsSyp)
    val shippingFeeSyp = (safeShippingUsd * safeRate).roundToLong()
    val baseBeforeGwSyp = (goodsSyp - discountSyp + shippingFeeSyp).coerceAtLeast(0L)

    val gwFeeSyp = when {
        selectedGateway == null -> 0.0
        selectedGateway.provider == "mtn_pay" && baseBeforeGwSyp > 0L && baseBeforeGwSyp <= 50000L -> {
            when {
                baseBeforeGwSyp <= 9 -> 0.75
                baseBeforeGwSyp <= 99 -> 1.0
                baseBeforeGwSyp <= 199 -> 1.5
                else -> 2.0
            }
        }
        selectedGateway.depositFeePercent > 0.0 && baseBeforeGwSyp > 0L -> {
            ((baseBeforeGwSyp * selectedGateway.depositFeePercent) / 100.0)
        }
        else -> 0.0
    }
    val finalTotalSyp = baseBeforeGwSyp.toDouble() + gwFeeSyp
    val finalTotalUsd = (safeGoodsUsd - safeDiscountUsd).coerceAtLeast(0.0) + safeShippingUsd + (gwFeeSyp / safeRate)

    return CheckoutCostBreakdown(
        goodsUsd = safeGoodsUsd,
        discountUsd = safeDiscountUsd,
        shippingFeeUsd = safeShippingUsd,
        goodsSyp = goodsSyp,
        discountSyp = discountSyp,
        shippingFeeSyp = shippingFeeSyp,
        gatewayFeeSyp = gwFeeSyp,
        finalTotalUsd = finalTotalUsd,
        finalTotalSyp = finalTotalSyp,
        hasDiscount = discountSyp > 0L,
        hasShippingFee = shippingFeeSyp > 0L,
        hasGatewayFee = gwFeeSyp >= 0.01
    )
}

data class UpdateDownloadState(
    val isDownloading: Boolean = false,
    val isReadyToInstall: Boolean = false,
    val progressPercent: Int = 0,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val statusText: String = "",
    val errorText: String = "",
    val downloadedApkPath: String = ""
) {
    fun formattedSizeProgress(): String {
        val doneMb = String.format(Locale.US, "%.1f", downloadedBytes / (1024.0 * 1024.0))
        return if (totalBytes > 0L) {
            val totalMb = String.format(Locale.US, "%.1f", totalBytes / (1024.0 * 1024.0))
            "$doneMb / $totalMb MB"
        } else {
            "$doneMb MB"
        }
    }

    fun formattedSpeed(): String {
        if (!isDownloading || speedBytesPerSec <= 0L) return "—"
        return if (speedBytesPerSec >= 1024L * 1024L) {
            String.format(Locale.US, "%.1f MB/s", speedBytesPerSec / (1024.0 * 1024.0))
        } else {
            val kb = (speedBytesPerSec / 1024L).coerceAtLeast(1L)
            "$kb KB/s"
        }
    }

    fun formattedEta(): String {
        if (isReadyToInstall) return "مكتمل ✓"
        if (!isDownloading) return "—"
        if (etaSeconds < 0L) return "جاري الحساب..."
        return when {
            etaSeconds < 60L -> "${etaSeconds.coerceAtLeast(1L)} ث"
            etaSeconds < 3600L -> {
                val mins = etaSeconds / 60L
                val secs = etaSeconds % 60L
                if (secs > 0L) "${mins}د ${secs}ث" else "${mins}د"
            }
            else -> "${etaSeconds / 3600L} س"
        }
    }
}
