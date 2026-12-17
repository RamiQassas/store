package com.raqamiyat.app.data

import android.webkit.CookieManager
import com.raqamiyat.app.model.*
import com.raqamiyat.app.security.SecureSessionStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Official HTTPS Repository & API Service for Raqamiyat Native Android App.
 * Connects exclusively to https://raqamiyatapp.com with automatic Cookie + Encrypted Token sync
 * and Idempotency-Key protection on financial endpoints.
 */
class RaqamiyatApiService(private val storage: SecureSessionStorage) {

    companion object {
        const val BASE_URL = "https://raqamiyatapp.com"
        private const val USER_AGENT = "RaqamiyatNativeAndroid/1.0.0 (Kotlin; JetpackCompose)"

        fun resolveMediaUrl(raw: String?): String {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.isBlank() || cleaned.equals("null", ignoreCase = true)) return ""
            return when {
                cleaned.startsWith("https://", ignoreCase = true) -> cleaned
                cleaned.startsWith("http://", ignoreCase = true) -> "https://" + cleaned.removePrefix("http://")
                cleaned.startsWith("//") -> "https:$cleaned"
                cleaned.startsWith("/") -> "$BASE_URL$cleaned"
                else -> "$BASE_URL/$cleaned"
            }
        }
    }

    data class ApiResult(
        val httpCode: Int,
        val json: JSONObject,
        val rawText: String
    ) {
        val isOk: Boolean get() = httpCode in 200..299 && json.optString("status") != "error"
        val errorMessage: String
            get() = json.optString("message").ifBlank {
                json.optString("error").ifBlank { "تعذر إتمام العملية، يرجى التحقق من الاتصال والمحاولة مجدداً." }
            }
    }

    suspend fun requestJson(
        path: String,
        method: String = "GET",
        bodyJson: JSONObject? = null,
        idempotencyKey: String? = null,
        timeoutMs: Int = 25000
    ): ApiResult = withContext(Dispatchers.IO) {
        executeRequestOnce(path, method, bodyJson, idempotencyKey, timeoutMs, forceClose = false)
            ?: executeRequestOnce(path, method, bodyJson, idempotencyKey, timeoutMs, forceClose = true)
            ?: ApiResult(
                httpCode = 0,
                json = JSONObject()
                    .put("status", "error")
                    .put("message", "تعذر الاتصال بالخادم، يرجى التحقق من اتصال الإنترنت والمحاولة مجدداً."),
                rawText = ""
            )
    }

    private fun executeRequestOnce(
        path: String,
        method: String,
        bodyJson: JSONObject?,
        idempotencyKey: String?,
        timeoutMs: Int,
        forceClose: Boolean
    ): ApiResult? {
        val fullUrl = if (path.startsWith("http")) path else "$BASE_URL$path"
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
                setRequestProperty("X-Requested-With", "XMLHttpRequest")
                if (forceClose) {
                    setRequestProperty("Connection", "close")
                }
                val token = storage.getAuthToken()
                if (token.isNotBlank()) {
                    setRequestProperty("X-App-Auth-Token", token)
                }
                if (!idempotencyKey.isNullOrBlank()) {
                    setRequestProperty("X-Idempotency-Key", idempotencyKey)
                }
                try {
                    val cookie = CookieManager.getInstance().getCookie(BASE_URL)
                    if (!cookie.isNullOrBlank()) {
                        setRequestProperty("Cookie", cookie)
                    }
                } catch (_: Throwable) {
                }
            }

            if (method == "POST" && bodyJson != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(bodyJson.toString())
                    writer.flush()
                }
            } else {
                conn.connect()
            }

            val code = conn.responseCode
            try {
                val setCookies = conn.headerFields["Set-Cookie"]
                if (!setCookies.isNullOrEmpty()) {
                    val cm = CookieManager.getInstance()
                    for (sc in setCookies) {
                        cm.setCookie(BASE_URL, sc)
                    }
                    cm.flush()
                }
            } catch (_: Throwable) {
            }

            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val parsed = try {
                JSONObject(raw)
            } catch (_: Throwable) {
                JSONObject().put("status", "error").put("message", "تعذر قراءة استجابة الخادم ($code)")
            }

            val refreshedToken = parsed.optString("app_auth_token").trim()
            if (refreshedToken.isNotEmpty()) {
                storage.saveAuthToken(refreshedToken)
            }

            ApiResult(code, parsed, raw)
        } catch (e: java.io.EOFException) {
            if (!forceClose) null else ApiResult(
                0,
                JSONObject().put("status", "error").put("message", "انقطع الاتصال مؤقتاً، يرجى المحاولة مرة أخرى."),
                ""
            )
        } catch (e: java.net.ProtocolException) {
            if (!forceClose) null else ApiResult(
                0,
                JSONObject().put("status", "error").put("message", "حدث خطأ في اتصال الشبكة، يرجى المحاولة مجدداً."),
                ""
            )
        } catch (e: java.net.SocketTimeoutException) {
            ApiResult(
                0,
                JSONObject().put("status", "error").put("message", "انتهت مهلة الاتصال بالخادم، يرجى التحقق من سرعة الإنترنت والمحاولة مجدداً."),
                ""
            )
        } catch (e: java.net.UnknownHostException) {
            ApiResult(
                0,
                JSONObject().put("status", "error").put("message", "لا يوجد اتصال بالإنترنت حالياً، يرجى التحقق من الشبكة."),
                ""
            )
        } catch (_: Throwable) {
            ApiResult(
                0,
                JSONObject().put("status", "error").put("message", "تعذر الاتصال بالخادم حالياً، يرجى المحاولة بعد لحظات."),
                ""
            )
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    fun parseHomeFeedJson(root: JSONObject): HomeFeedData {
        val sypRate = root.optDouble("syp_buy_rate", root.optDouble("syp_rate", 15000.0)).let {
            if (it > 10.0) it else 15000.0
        }
        storage.setSypRate(sypRate)

        val banners = buildList {
            val arr = root.optJSONArray("banners") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val b = arr.optJSONObject(i) ?: continue
                add(
                    BannerModel(
                        id = b.optString("id", "b_$i"),
                        tag = b.optString("tag", "رقميات"),
                        title = b.optString("title"),
                        subtitle = b.optString("subtitle"),
                        actionType = b.optString("action_type", "catalog"),
                        actionTarget = b.optString("action_target", ""),
                        ctaLabel = b.optString("cta_label", ""),
                        imageUrl = resolveMediaUrl(b.optString("image_url", ""))
                    )
                )
            }
        }

        val categories = buildList {
            val arr = root.optJSONArray("categories") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                add(
                    CategoryModel(
                        id = c.optString("id"),
                        name = c.optString("name"),
                        imageUrl = resolveMediaUrl(c.optString("image").ifBlank { c.optString("image_url") }),
                        isFeatured = c.optBoolean("is_featured", false),
                        productCount = c.optInt("product_count", 0)
                    )
                )
            }
        }

        fun parseProductsArray(key: String): List<ProductModel> {
            val arr = root.optJSONArray(key) ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val p = arr.optJSONObject(i) ?: continue
                    add(parseProductJson(p, sypRate))
                }
            }
        }

        val allProducts = parseProductsArray("all_products").ifEmpty { parseProductsArray("products") }
        val featured = parseProductsArray("featured_products").ifEmpty { allProducts.filter { it.isFeatured }.take(8) }
        val offers = parseProductsArray("offer_products").ifEmpty { allProducts.filter { it.isSale }.take(8) }
        val bestSellers = parseProductsArray("best_sellers").ifEmpty { allProducts.take(8) }
        val digital = parseProductsArray("digital_products").ifEmpty { allProducts.filter { it.productType == "digital" }.take(12) }
        val latest = parseProductsArray("latest_products").ifEmpty { allProducts.take(12) }
        val gateways = parseGatewaysArray(root.optJSONArray("gateways"))
        val shippingGovernorates = parseShippingGovernoratesArray(root.optJSONArray("shipping_governorates"), sypRate)

        val quickUsd = buildList {
            val arr = root.optJSONArray("quick_amounts_usd") ?: root.optJSONObject("quick_amounts")?.optJSONArray("USD")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }
        val quickSyp = buildList {
            val arr = root.optJSONArray("quick_amounts_syp") ?: root.optJSONObject("quick_amounts")?.optJSONArray("SYP")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }

        val legalMetaObj = root.optJSONObject("legal_meta")
        val socialLinks = parseSocialLinksArray(root.optJSONArray("social_links") ?: legalMetaObj?.optJSONArray("social_links"))
        val platformReviews = parsePlatformReviewsArray(root.optJSONArray("platform_reviews"))
        val parsedLegalMeta = parseLegalPagesJson(legalMetaObj ?: JSONObject(), socialLinks)

        return HomeFeedData(
            sypRate = sypRate,
            banners = banners,
            categories = categories,
            featuredProducts = featured,
            offerProducts = offers,
            bestSellers = bestSellers,
            digitalProducts = digital,
            latestProducts = latest,
            allProducts = allProducts,
            gateways = gateways,
            shippingGovernorates = shippingGovernorates,
            quickAmountsUsd = quickUsd,
            quickAmountsSyp = quickSyp,
            socialLinks = socialLinks,
            platformReviews = platformReviews,
            legalMeta = parsedLegalMeta
        )
    }

    fun parseSocialLinksArray(arr: JSONArray?): List<SocialLinkModel> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                val name = obj.optString("name").trim()
                if (url.isNotEmpty() && name.isNotEmpty()) {
                    add(
                        SocialLinkModel(
                            id = obj.optString("id", "s_$i"),
                            name = name,
                            url = url,
                            iconClass = obj.optString("icon_class")
                        )
                    )
                }
            }
        }
    }

    fun parsePlatformReviewsArray(arr: JSONArray?): List<PlatformReviewModel> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(
                    PlatformReviewModel(
                        id = obj.optString("id", "pr_$i"),
                        authorName = obj.optString("author_name", "عميل رقميات"),
                        rating = obj.optInt("rating", 5).coerceIn(1, 5),
                        text = obj.optString("text"),
                        adminReply = obj.optString("admin_reply"),
                        createdAt = obj.optString("created_at")
                    )
                )
            }
        }
    }

    fun parseLegalPagesJson(j: JSONObject, fallbackSocial: List<SocialLinkModel> = emptyList()): LegalPagesModel {
        val social = parseSocialLinksArray(j.optJSONArray("social_links")).ifEmpty { fallbackSocial }
        return LegalPagesModel(
            storeName = j.optString("store_name", "منصة رقميات | RAQAMIYAT"),
            legalEntity = j.optString("legal_entity", "مؤسسة رامي قصاص بن ماهر"),
            crNumber = j.optString("cr_number", "98580"),
            crCity = j.optString("cr_city", "س.ت حلب 98580"),
            centerAddress = j.optString("center_address", "حلب — الأنصاري الشرقي — جانب حلويات الأفراح"),
            mailingAddress = j.optString("mailing_address", "حلب — الفرقان — مكتب المرن رقم 20 ضمن منطقة A"),
            mapUrl = j.optString("map_url", "https://maps.app.goo.gl/DhoKs6niQfkYPmKb9"),
            officialUrl = j.optString("official_url", "https://raqamiyatapp.com"),
            supportEmail = j.optString("support_email", "raqamiyatapp@gmail.com"),
            aboutUs = j.optString("about_us"),
            privacyPolicy = j.optString("privacy_policy"),
            termsOfService = j.optString("terms_of_service"),
            deliveryPolicy = j.optString("delivery_policy"),
            refundPolicy = j.optString("refund_policy"),
            socialLinks = social
        )
    }

    fun parseShippingGovernoratesArray(arr: JSONArray?, sypRate: Double = 15000.0): List<GovernorateShippingModel> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val g = arr.optJSONObject(i) ?: continue
                val areasArr = g.optJSONArray("areas") ?: JSONArray()
                val areas = buildList {
                    for (j in 0 until areasArr.length()) {
                        val a = areasArr.optString(j).trim()
                        if (a.isNotEmpty()) add(a)
                    }
                }
                val feeUsd = g.optDouble("fee_usd", 0.0)
                val detailsArr = g.optJSONArray("area_details")
                val areaDetails = buildList {
                    if (detailsArr != null) {
                        for (k in 0 until detailsArr.length()) {
                            val d = detailsArr.optJSONObject(k) ?: continue
                            val nm = d.optString("name").trim()
                            if (nm.isEmpty()) continue
                            val hasCustom = d.optBoolean("has_custom_fee", false)
                            val customVal = if (d.has("custom_fee_usd") && !d.isNull("custom_fee_usd")) d.optDouble("custom_fee_usd", 0.0) else null
                            val effUsd = d.optDouble("effective_fee_usd", feeUsd)
                            add(
                                AreaShippingModel(
                                    name = nm,
                                    pricingMode = d.optString("pricing_mode", if (hasCustom) "fixed" else "inherit"),
                                    hasCustomFee = hasCustom,
                                    govFeeUsd = d.optDouble("gov_fee_usd", feeUsd),
                                    extraFeeUsd = d.optDouble("extra_fee_usd", 0.0),
                                    customFeeUsd = customVal,
                                    effectiveFeeUsd = effUsd,
                                    effectiveFeeSyp = d.optDouble("effective_fee_syp", effUsd * sypRate),
                                    isFree = d.optBoolean("is_free", effUsd == 0.0)
                                )
                            )
                        }
                    }
                }
                add(
                    GovernorateShippingModel(
                        code = g.optString("code"),
                        name = g.optString("name"),
                        feeUsd = feeUsd,
                        feeSyp = g.optDouble("fee_syp", feeUsd * sypRate),
                        isFree = g.optBoolean("is_free", feeUsd == 0.0),
                        isAleppo = g.optBoolean("is_aleppo", g.optString("code") == "aleppo"),
                        sameDay = g.optBoolean("same_day", g.optString("code") == "aleppo"),
                        eta = g.optString("eta", "24 - 48 ساعة"),
                        enabled = g.optBoolean("enabled", true),
                        areas = areas,
                        areaDetails = areaDetails
                    )
                )
            }
        }
    }

    private fun parseProductJson(p: JSONObject, sypRate: Double): ProductModel {
        val variants = buildList {
            val vArr = p.optJSONArray("variants") ?: JSONArray()
            for (j in 0 until vArr.length()) {
                val v = vArr.optJSONObject(j) ?: continue
                val vp = v.optDouble("price", 0.0)
                add(
                    VariantModel(
                        id = v.optString("id"),
                        name = v.optString("name"),
                        sku = v.optString("sku"),
                        priceUsd = vp,
                        priceSyp = v.optDouble("price_syp", vp * sypRate)
                    )
                )
            }
        }

        val fields = buildList {
            val fArr = p.optJSONArray("form_fields") ?: JSONArray()
            for (j in 0 until fArr.length()) {
                val f = fArr.optJSONObject(j) ?: continue
                val opts = buildList {
                    val oArr = f.optJSONArray("options") ?: JSONArray()
                    for (k in 0 until oArr.length()) {
                        add(oArr.optString(k))
                    }
                }
                add(
                    FormFieldModel(
                        name = f.optString("name", "note"),
                        label = f.optString("label", "بيانات إضافية"),
                        type = f.optString("type", "text"),
                        placeholder = f.optString("placeholder", ""),
                        required = f.optBoolean("required", false),
                        options = opts
                    )
                )
            }
        }

        val baseUsd = p.optDouble("price", variants.firstOrNull()?.priceUsd ?: 0.0)
        return ProductModel(
            id = p.optString("id"),
            name = p.optString("name"),
            code = p.optString("code"),
            description = p.optString("description"),
            instructions = p.optString("instructions"),
            categoryId = p.optString("category_id"),
            categoryName = p.optString("category_name", "متجر رقميات"),
            imageUrl = resolveMediaUrl(
                p.optString("image").ifBlank {
                    p.optString("image_url").ifBlank { p.optString("thumbnail") }
                }
            ),
            priceUsd = baseUsd,
            priceSyp = p.optDouble("price_syp", baseUsd * sypRate),
            productType = p.optString("product_type", "digital"),
            isFeatured = p.optBoolean("is_featured", false),
            isSale = p.optBoolean("is_sale", false),
            isOutOfStock = p.optBoolean("is_out_of_stock", false),
            deliveryTimeDisplay = p.optString("delivery_time_display", "شحن وتوصيل سريع"),
            avgRating = p.optDouble("avg_rating", 0.0),
            reviewsCount = p.optInt("reviews_count", 0),
            formFields = fields,
            variants = variants
        )
    }

    fun parseGatewaysArray(arr: JSONArray?): List<GatewayModel> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val g = arr.optJSONObject(i) ?: continue
                val curArr = g.optJSONArray("currencies") ?: JSONArray()
                var hasUsd = false
                var hasSyp = false
                for (c in 0 until curArr.length()) {
                    val code = curArr.optString(c).uppercase()
                    if (code == "USD") hasUsd = true
                    if (code == "SYP") hasSyp = true
                }
                if (!hasUsd && !hasSyp) {
                    hasUsd = g.optBoolean("supports_usd", true)
                    hasSyp = g.optBoolean("supports_syp", true)
                }
                val rawType = g.optString("type", "gateway").lowercase()
                val normalizedType = if (rawType == "gateway" || rawType == "api_gateway") "api_gateway" else rawType
                var acctId = g.optString("account_number", g.optString("wallet_address", ""))
                if (acctId.isBlank()) {
                    val staticRows = g.optJSONArray("static_rows")
                    if (staticRows != null && staticRows.length() > 0) {
                        acctId = staticRows.optJSONObject(0)?.optString("value", "").orEmpty()
                    }
                }
                val providerCode = g.optString("provider", g.optString("code", ""))
                val rawLogo = g.optString("logo_url").ifBlank {
                    g.optString("icon_url").ifBlank {
                        if (providerCode.isNotBlank()) "/api/app/gateway-logo/$providerCode/" else ""
                    }
                }
                add(
                    GatewayModel(
                        provider = providerCode,
                        name = g.optString("name"),
                        subtitle = g.optString("subtitle", g.optString("description", "")),
                        logoUrl = resolveMediaUrl(rawLogo),
                        type = normalizedType,
                        supportsUsd = hasUsd,
                        supportsSyp = hasSyp,
                        isComingSoon = g.optBoolean("is_coming_soon", false),
                        isMaintenanceMode = g.optBoolean("is_maintenance_mode", false),
                        minDepositUsd = if (g.has("min_usd")) g.optDouble("min_usd", 0.0) else g.optDouble("min_deposit_usd", 0.0),
                        maxDepositUsd = if (g.has("max_usd")) g.optDouble("max_usd", 0.0) else g.optDouble("max_deposit_usd", 0.0),
                        depositFeePercent = if (g.has("fee_percent")) g.optDouble("fee_percent", 0.0) else g.optDouble("deposit_fee_percent", 0.0),
                        manualInstructions = g.optString("instructions", ""),
                        accountIdentifier = acctId
                    )
                )
            }
        }
    }

    fun parseWalletJson(root: JSONObject): WalletState {
        val rate = root.optDouble("syp_buy_rate", root.optDouble("syp_rate", storage.getSypRate()))
        if (rate > 10.0) storage.setSypRate(rate)
        val phones = buildList {
            val pArr = root.optJSONArray("saved_mtn_phones") ?: JSONArray()
            for (i in 0 until pArr.length()) {
                val ph = pArr.optString(i).trim()
                if (ph.isNotEmpty()) add(ph)
            }
        }
        val syriatelPhones = buildList {
            val pArr = root.optJSONArray("saved_syriatel_phones") ?: JSONArray()
            for (i in 0 until pArr.length()) {
                val ph = pArr.optString(i).trim()
                if (ph.isNotEmpty()) add(ph)
            }
        }
        val txs = buildList {
            val tArr = root.optJSONArray("recent_transactions") ?: JSONArray()
            for (i in 0 until tArr.length()) {
                val t = tArr.optJSONObject(i) ?: continue
                val rawAmt = t.optDouble("amount", 0.0)
                val rawCurr = t.optString("currency", "USD")
                val amtSyp = when {
                    t.has("amount_syp") -> t.optDouble("amount_syp", rawAmt)
                    rawCurr.equals("USD", ignoreCase = true) -> rawAmt * rate
                    else -> rawAmt
                }
                add(
                    WalletTransactionModel(
                        id = t.optString("id"),
                        methodName = t.optString("title").ifBlank { t.optString("method_name", "شحن رصيد") },
                        amount = amtSyp,
                        amountSyp = amtSyp,
                        currency = "SYP",
                        status = t.optString("status", "pending"),
                        statusAr = t.optString("status_ar", "قيد المراجعة"),
                        createdAt = t.optString("created_at")
                    )
                )
            }
        }
        val resolvedBalanceUsd = when {
            root.has("available_balance_usd") -> root.optDouble("available_balance_usd", 0.0)
            root.has("balance_usd") -> root.optDouble("balance_usd", 0.0)
            root.has("balance") -> root.optDouble("balance", 0.0)
            else -> 0.0
        }
        val resolvedBalanceSyp = when {
            root.has("available_balance_syp") -> root.optDouble("available_balance_syp", 0.0)
            root.has("balance_syp") -> root.optDouble("balance_syp", 0.0)
            else -> resolvedBalanceUsd * rate
        }
        val quickUsd = buildList {
            val qArr = root.optJSONArray("quick_amounts_usd")
                ?: root.optJSONObject("quick_amounts")?.optJSONArray("USD")
            if (qArr != null) {
                for (i in 0 until qArr.length()) {
                    val v = qArr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }.ifEmpty { listOf("5", "10", "20", "50", "100", "250", "500") }

        val quickSyp = buildList {
            val qArr = root.optJSONArray("quick_amounts_syp")
                ?: root.optJSONObject("quick_amounts")?.optJSONArray("SYP")
            if (qArr != null) {
                for (i in 0 until qArr.length()) {
                    val v = qArr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }.ifEmpty { listOf("10000", "25000", "50000", "100000", "250000", "500000") }

        return WalletState(
            isAuthenticated = root.optBoolean("is_authenticated", false),
            balanceUsd = resolvedBalanceUsd,
            balanceSyp = resolvedBalanceSyp,
            walletCurrency = "SYP",
            sypRate = rate,
            gateways = parseGatewaysArray(root.optJSONArray("gateways")),
            quickAmountsUsd = quickUsd,
            quickAmountsSyp = quickSyp,
            savedMtnPhones = phones,
            savedSyriatelPhones = syriatelPhones,
            recentTransactions = txs
        )
    }

    fun parseOrdersListJson(root: JSONObject): List<OrderSummaryModel> {
        val arr = root.optJSONArray("orders") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val ffMap = mutableMapOf<String, String>()
                val ffObj = o.optJSONObject("fulfillment")
                if (ffObj != null) {
                    val keys = ffObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        ffMap[k] = ffObj.optString(k)
                    }
                }
                add(
                    OrderSummaryModel(
                        id = o.optString("id"),
                        number = o.optString("number"),
                        title = o.optString("title", "طلب رقميات"),
                        imageUrl = o.optString("image_url"),
                        status = o.optString("status"),
                        statusAr = o.optString("status_ar", o.optString("status")),
                        isPaid = o.optBoolean("is_paid", false),
                        paymentMethodAr = o.optString("payment_method_ar", "محفظة رقميات"),
                        totalUsd = o.optDouble("total_usd", 0.0),
                        totalSyp = o.optDouble("total_syp", 0.0),
                        createdAt = o.optString("created_at"),
                        hasPhysicalProducts = o.optBoolean("has_physical_products", false),
                        shippingSummary = o.optString("shipping_summary"),
                        shippingMapUrl = o.optString("shipping_map_url"),
                        fulfillment = ffMap,
                        canCancel = o.optBoolean("can_cancel", false)
                    )
                )
            }
        }
    }

    fun parseOrderDetailJson(root: JSONObject): OrderDetailModel? {
        val o = root.optJSONObject("order") ?: return null
        val items = buildList {
            val arr = o.optJSONArray("items") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val it = arr.optJSONObject(i) ?: continue
                add(
                    OrderLineItem(
                        id = it.optString("id"),
                        productId = it.optString("product_id"),
                        productName = it.optString("product_name"),
                        variantName = it.optString("variant_name"),
                        imageUrl = it.optString("image_url"),
                        quantity = it.optInt("quantity", 1),
                        unitPriceUsd = it.optDouble("unit_price_usd", 0.0),
                        subtotalUsd = it.optDouble("subtotal_usd", 0.0),
                        subtotalSyp = it.optDouble("subtotal_syp", 0.0)
                    )
                )
            }
        }
        val ffMap = mutableMapOf<String, String>()
        o.optJSONObject("fulfillment")?.let { ff ->
            val keys = ff.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                ffMap[k] = ff.optString(k)
            }
        }
        val custInputs = buildList {
            val arr = o.optJSONArray("customer_inputs") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val pair = arr.optJSONArray(i)
                if (pair != null && pair.length() >= 2) {
                    add(pair.optString(0) to pair.optString(1))
                } else {
                    val obj = arr.optJSONObject(i)
                    if (obj != null) {
                        add(obj.optString("label", "البيانات") to obj.optString("value", ""))
                    }
                }
            }
        }
        val logs = buildList {
            val arr = o.optJSONArray("logs") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val lg = arr.optJSONObject(i) ?: continue
                add(
                    OrderLogEntry(
                        status = lg.optString("status"),
                        note = lg.optString("note"),
                        createdAt = lg.optString("created_at")
                    )
                )
            }
        }
        val shipObj = o.optJSONObject("shipping_info")
        val shipInfo = if (shipObj != null) {
            OrderShippingInfo(
                name = shipObj.optString("name"),
                delegateName = shipObj.optString("delegate_name"),
                phone = shipObj.optString("phone"),
                altPhone = shipObj.optString("alt_phone"),
                address = shipObj.optString("address"),
                governorate = shipObj.optString("governorate"),
                area = shipObj.optString("area"),
                street = shipObj.optString("street"),
                building = shipObj.optString("building"),
                floor = shipObj.optString("floor"),
                notes = shipObj.optString("notes"),
                eta = shipObj.optString("eta"),
                feeUsd = shipObj.optDouble("fee_usd", 0.0),
                feeSyp = shipObj.optDouble("fee_syp", 0.0),
                isFree = shipObj.optBoolean("is_free", true),
                googleMapsUrl = shipObj.optString("google_maps_url")
            )
        } else null

        return OrderDetailModel(
            id = o.optString("id"),
            number = o.optString("number"),
            status = o.optString("status"),
            statusAr = o.optString("status_ar"),
            isPaid = o.optBoolean("is_paid", false),
            hasPhysicalProducts = o.optBoolean("has_physical_products", false),
            paymentMethodAr = o.optString("payment_method_ar"),
            subtotalUsd = o.optDouble("subtotal_usd", 0.0),
            discountUsd = o.optDouble("discount_usd", 0.0),
            totalUsd = o.optDouble("total_usd", 0.0),
            totalSyp = o.optDouble("total_syp", 0.0),
            shippingInfo = shipInfo,
            createdAt = o.optString("created_at"),
            items = items,
            fulfillment = ffMap,
            customerInputs = custInputs,
            logs = logs,
            canCancel = o.optBoolean("can_cancel", false),
            refundRequested = o.optBoolean("refund_requested", false),
            canRequestRefund = o.optBoolean("can_request_refund", false)
        )
    }

    fun parseProfileJson(root: JSONObject): UserProfileModel {
        val p = root.optJSONObject("profile") ?: JSONObject()
        val roleLower = p.optString("role", "customer").lowercase()
        val isAdminFlag = p.optBoolean("is_admin", false) ||
            root.optBoolean("is_admin", false) ||
            p.optBoolean("is_superuser", false) ||
            p.optBoolean("is_staff", false) ||
            roleLower in listOf("super_admin", "admin", "moderator", "finance", "support")
        return UserProfileModel(
            uid = p.optString("uid"),
            username = p.optString("username"),
            email = p.optString("email"),
            firstName = p.optString("first_name"),
            lastName = p.optString("last_name"),
            fullName = p.optString("full_name"),
            phone = p.optString("phone"),
            tierAr = p.optString("tier_ar", "عميل"),
            emailVerified = p.optBoolean("email_verified", false),
            kycStatus = p.optString("kyc_status", "none"),
            twoFactorEnabled = p.optBoolean("two_factor_enabled", false),
            isAdmin = isAdminFlag,
            ordersTotal = p.optInt("orders_total", 0),
            ordersCompleted = p.optInt("orders_completed", 0),
            joinedAt = p.optString("joined_at")
        )
    }

    fun newIdempotencyKey(prefix: String): String = "${prefix}_${UUID.randomUUID()}"
}
