package com.raqamiyat.app.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.webkit.CookieManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.raqamiyat.app.BuildConfig
import com.raqamiyat.app.data.RaqamiyatApiService
import com.raqamiyat.app.model.*
import com.raqamiyat.app.security.SecureSessionStorage
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class RaqamiyatUiState(
    val showOnboarding: Boolean = false,
    val themeMode: String = "dark",
    val activeTab: BottomNavTab = BottomNavTab.HOME,
    val preferredCurrency: String = "USD",
    val sypRate: Double = 15000.0,
    val isOnline: Boolean = true,
    val isHomeLoading: Boolean = true,
    val homeError: String = "",
    val homeFeed: HomeFeedData? = null,
    val favoriteIds: Set<String> = emptySet(),
    val selectedCategoryId: String = "",
    val showSearchScreen: Boolean = false,
    val searchQuery: String = "",
    val searchFilterType: String = "all", // all, digital, offers, favorites, in_stock
    val searchCategoryId: String = "",
    val sortOption: ProductSortOption = ProductSortOption.FEATURED,
    val selectedProduct: ProductModel? = null,
    val cartItems: List<CartEntry> = emptyList(),
    val showCartScreen: Boolean = false,
    val couponState: CouponState = CouponState(),
    val directCouponState: CouponState = CouponState(),
    val savedDeliveryPrefs: DeliveryAddressInput = DeliveryAddressInput(governorateCode = "aleppo", governorateName = "حلب", area = "الفرقان"),
    val preferredCheckoutMethod: String = "wallet",
    val isCheckoutBusy: Boolean = false,
    val showWalletScreen: Boolean = false,
    val walletState: WalletState = WalletState(),
    val isWalletBusy: Boolean = false,
    val pendingMtnState: PendingMtnPaymentState? = null,
    val pendingSyriatelState: PendingSyriatelPaymentState? = null,
    val pendingShamCashDepositId: String = "",
    val pendingShamCashOrderId: String = "",
    val orders: List<OrderSummaryModel> = emptyList(),
    val isOrdersLoading: Boolean = false,
    val selectedOrderDetail: OrderDetailModel? = null,
    val isOrderDetailLoading: Boolean = false,
    val isOrderActionBusy: Boolean = false,
    val isAuthenticated: Boolean = false,
    val userProfile: UserProfileModel = UserProfileModel(),
    val showAuthScreen: Boolean = false,
    val authMode: String = "login", // login, register, forgot
    val pendingOtpState: PendingOtpVerificationState? = null,
    val deepLinkOtpCode: String = "",
    val pendingPasswordResetState: PendingPasswordResetState? = null,
    val isAuthBusy: Boolean = false,
    val authErrorMessage: String = "",
    val actionFeedback: ActionFeedbackState = ActionFeedbackState(),
    val shippingGovernorates: List<GovernorateShippingModel> = emptyList(),
    val showEditProfileDialog: Boolean = false,
    val showChangePasswordDialog: Boolean = false,
    val notifications: List<AppNotificationModel> = emptyList(),
    val showNotificationsScreen: Boolean = false,
    val showSupportChat: Boolean = false,
    val supportMessages: List<SupportChatMessageModel> = emptyList(),
    val isSupportChatBusy: Boolean = false,
    val legalPages: LegalPagesModel = LegalPagesModel(),
    val activeLegalDoc: String? = null, // about, privacy, terms, delivery, refund, contact
    val selectedProductReviews: ProductReviewsBundle? = null,
    val isProductReviewsLoading: Boolean = false,
    val isReviewSubmitBusy: Boolean = false,
    val showPlatformReviewDialog: Boolean = false,
    val fallbackWebUrl: String? = null,
    val fallbackWebTitle: String = "",
    val availableUpdate: AppVersionInfo? = null,
    val isCheckingUpdate: Boolean = false,
    val updateDownloadState: UpdateDownloadState = UpdateDownloadState(),
    val toastMessage: String? = null
) {
    val totalCartCount: Int get() = cartItems.sumOf { it.quantity }
    val cartSubtotalUsd: Double get() = cartItems.sumOf { it.lineSubtotalUsd }
    val cartNetTotalUsd: Double
        get() = if (couponState.isValid) {
            (cartSubtotalUsd - couponState.discountUsd).coerceAtLeast(0.0)
        } else {
            cartSubtotalUsd
        }
}

sealed interface UiEffect {
    data class LaunchShamCashUri(val uri: String) : UiEffect
    data class LaunchGoogleSso(val url: String) : UiEffect
    data object LaunchAdminCameraStudio : UiEffect
    data class CopyText(val label: String, val value: String) : UiEffect
    data class StartApkSelfUpdate(
        val apkUrl: String,
        val fallbackApkUrl: String,
        val versionName: String
    ) : UiEffect
    data class LaunchDownloadedApk(val apkPath: String) : UiEffect
}

class RaqamiyatViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val storage = SecureSessionStorage(appContext)
    private val api = RaqamiyatApiService(storage)

    private val _uiState = MutableStateFlow(
        RaqamiyatUiState(
            showOnboarding = !storage.hasCompletedOnboarding(),
            themeMode = storage.getThemeMode(),
            preferredCurrency = storage.getPreferredCurrency(),
            sypRate = storage.getSypRate(),
            favoriteIds = storage.getFavoriteIds(),
            cartItems = storage.getCartEntries(),
            savedDeliveryPrefs = storage.getDeliveryPreferences() ?: DeliveryAddressInput(governorateCode = "aleppo", governorateName = "حلب", area = "الفرقان"),
            preferredCheckoutMethod = storage.getPreferredCheckoutPayment(),
            isAuthenticated = storage.getAuthToken().isNotBlank(),
            userProfile = UserProfileModel(
                fullName = storage.getCachedUserName(),
                email = storage.getCachedUserEmail()
            ),
            walletState = WalletState(
                isAuthenticated = storage.getAuthToken().isNotBlank(),
                balanceUsd = storage.getCachedBalanceUsd(),
                sypRate = storage.getSypRate(),
                savedMtnPhones = storage.getRecentMtnPhones(),
                savedSyriatelPhones = storage.getRecentSyriatelPhones()
            )
        )
    )
    val uiState: StateFlow<RaqamiyatUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects: SharedFlow<UiEffect> = _effects.asSharedFlow()

    private val safeCoroutineHandler = CoroutineExceptionHandler { _, _ ->
        _uiState.update {
            it.copy(
                isAuthBusy = false,
                isCheckoutBusy = false,
                isWalletBusy = false,
                isOrdersLoading = false,
                isOrderDetailLoading = false,
                isOrderActionBusy = false,
                isHomeLoading = false
            )
        }
    }

    private fun safeLaunch(block: suspend CoroutineScope.() -> Unit) =
        viewModelScope.launch(safeCoroutineHandler, block = block)

    init {
        loadCachedFeedInstant()
        refreshAll(silent = false)
        checkAppUpdate()
        fetchLegalPages()
    }

    private fun checkNetworkOnline(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    private fun loadCachedFeedInstant() {
        val raw = storage.readCacheJson("home_feed_cache_v6.json")
        if (raw.isNotBlank()) {
            try {
                val parsed = api.parseHomeFeedJson(JSONObject(raw))
                _uiState.update {
                    it.copy(
                        homeFeed = parsed,
                        sypRate = parsed.sypRate,
                        walletState = if (it.walletState.gateways.isEmpty() && parsed.gateways.isNotEmpty()) {
                            it.walletState.copy(gateways = parsed.gateways, sypRate = parsed.sypRate)
                        } else {
                            it.walletState
                        },
                        isHomeLoading = false
                    )
                }
            } catch (_: Throwable) {
            }
        }
        val rawWallet = storage.readCacheJson("wallet_cache_v6.json")
        if (rawWallet.isNotBlank()) {
            try {
                val cachedW = api.parseWalletJson(JSONObject(rawWallet))
                _uiState.update {
                    it.copy(
                        walletState = it.walletState.copy(
                            gateways = cachedW.gateways,
                            sypRate = cachedW.sypRate,
                            savedMtnPhones = (storage.getRecentMtnPhones() + cachedW.savedMtnPhones).distinct().take(3),
                            savedSyriatelPhones = (storage.getRecentSyriatelPhones() + cachedW.savedSyriatelPhones).distinct().take(3)
                        ),
                        sypRate = cachedW.sypRate
                    )
                }
            } catch (_: Throwable) {
            }
        }
    }

    @Volatile
    private var lastToastText: String = ""
    @Volatile
    private var lastToastTimeMs: Long = 0L

    fun showToast(msg: String) {
        val clean = msg.trim()
        if (clean.isBlank()) return
        val now = System.currentTimeMillis()
        if (clean == lastToastText && (now - lastToastTimeMs) < 2200L) return
        lastToastText = clean
        lastToastTimeMs = now
        _uiState.update { it.copy(toastMessage = clean) }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun clearAuthError() {
        if (_uiState.value.authErrorMessage.isNotEmpty()) {
            _uiState.update { it.copy(authErrorMessage = "") }
        }
    }

    fun dismissActionFeedback() {
        _uiState.update { it.copy(actionFeedback = ActionFeedbackState()) }
    }

    private fun showLoadingFeedback(title: String, subtitle: String = "يرجى الانتظار لحظة...") {
        _uiState.update {
            it.copy(
                actionFeedback = ActionFeedbackState(
                    visible = true,
                    isLoading = true,
                    isSuccess = false,
                    title = title,
                    subtitle = subtitle
                )
            )
        }
    }

    private fun finishFeedback(isSuccess: Boolean, title: String, subtitle: String = "", autoDismissMs: Long = 1900L) {
        _uiState.update {
            it.copy(
                actionFeedback = ActionFeedbackState(
                    visible = true,
                    isLoading = false,
                    isSuccess = isSuccess,
                    title = title,
                    subtitle = subtitle
                )
            )
        }
        safeLaunch {
            delay(autoDismissMs)
            _uiState.update { st ->
                if (!st.actionFeedback.isLoading && st.actionFeedback.title == title) {
                    st.copy(actionFeedback = ActionFeedbackState())
                } else st
            }
        }
    }

    // ─── Onboarding ─────────────────────────────────────────────────────
    fun completeOnboarding(selectedCurrency: String, openAuthAfter: Boolean = false, authMode: String = "login") {
        storage.setPreferredCurrency(selectedCurrency)
        storage.setOnboardingCompleted(true)
        _uiState.update {
            it.copy(
                showOnboarding = false,
                preferredCurrency = storage.getPreferredCurrency(),
                showAuthScreen = openAuthAfter,
                authMode = authMode
            )
        }
    }

    fun completeOnboardingWithGoogle(selectedCurrency: String) {
        storage.setPreferredCurrency(selectedCurrency)
        storage.setOnboardingCompleted(true)
        _uiState.update {
            it.copy(
                showOnboarding = false,
                preferredCurrency = storage.getPreferredCurrency()
            )
        }
        launchGoogleLogin()
    }

    fun reopenOnboardingGuide() {
        _uiState.update { it.copy(showOnboarding = true) }
    }

    // ─── Navigation & Currency ──────────────────────────────────────────
    fun selectTab(tab: BottomNavTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                showSearchScreen = false,
                selectedProduct = null,
                selectedOrderDetail = null,
                showCartScreen = false,
                showWalletScreen = false,
                showNotificationsScreen = false,
                activeLegalDoc = null
            )
        }
        when (tab) {
            BottomNavTab.WALLET -> refreshWallet()
            BottomNavTab.ORDERS -> if (_uiState.value.isAuthenticated) refreshOrders()
            BottomNavTab.ACCOUNT -> if (_uiState.value.isAuthenticated) {
                refreshSessionAndProfile()
                refreshWallet()
            }
            else -> {}
        }
    }

    fun toggleCurrency() {
        setCurrency("SYP")
    }

    fun setThemeMode(mode: String) {
        storage.setThemeMode(mode)
        val saved = storage.getThemeMode()
        _uiState.update { it.copy(themeMode = saved) }
        val label = if (saved == "light") "الوضع النهاري ☀️" else "الوضع الداكن 🌙"
        showToast("تم تفعيل $label")
    }

    fun cycleThemeMode() {
        val next = if (_uiState.value.themeMode == "dark") "light" else "dark"
        setThemeMode(next)
    }

    fun setCurrency(currency: String) {
        storage.setPreferredCurrency("SYP")
        _uiState.update { it.copy(preferredCurrency = "SYP") }
    }

    /**
     * Handles Android system Back cleanly across nested overlays before exiting the app.
     * Returns true if consumed internally, false if at root Home tab.
     */
    fun handleSystemBack(): Boolean {
        val s = _uiState.value
        return when {
            s.showEditProfileDialog -> {
                _uiState.update { it.copy(showEditProfileDialog = false) }
                true
            }
            s.showChangePasswordDialog -> {
                _uiState.update { it.copy(showChangePasswordDialog = false) }
                true
            }
            s.pendingMtnState != null -> {
                _uiState.update { it.copy(pendingMtnState = null) }
                true
            }
            s.pendingSyriatelState != null -> {
                _uiState.update { it.copy(pendingSyriatelState = null) }
                true
            }
            s.fallbackWebUrl != null -> {
                _uiState.update { it.copy(fallbackWebUrl = null, fallbackWebTitle = "") }
                true
            }
            s.pendingPasswordResetState != null -> {
                _uiState.update { it.copy(pendingPasswordResetState = null) }
                true
            }
            s.pendingOtpState != null -> {
                _uiState.update { it.copy(pendingOtpState = null) }
                true
            }
            s.showPlatformReviewDialog -> {
                _uiState.update { it.copy(showPlatformReviewDialog = false) }
                true
            }
            s.showAuthScreen -> {
                _uiState.update { it.copy(showAuthScreen = false) }
                true
            }
            s.activeLegalDoc != null -> {
                _uiState.update { it.copy(activeLegalDoc = null) }
                true
            }
            s.showNotificationsScreen -> {
                _uiState.update { it.copy(showNotificationsScreen = false) }
                true
            }
            s.showSupportChat -> {
                _uiState.update { it.copy(showSupportChat = false) }
                true
            }
            s.selectedOrderDetail != null -> {
                _uiState.update { it.copy(selectedOrderDetail = null) }
                true
            }
            s.showCartScreen -> {
                _uiState.update { it.copy(showCartScreen = false) }
                true
            }
            s.showWalletScreen -> {
                _uiState.update { it.copy(showWalletScreen = false) }
                true
            }
            s.selectedProduct != null -> {
                _uiState.update { it.copy(selectedProduct = null) }
                true
            }
            s.showSearchScreen -> {
                _uiState.update { it.copy(showSearchScreen = false) }
                true
            }
            s.activeTab != BottomNavTab.HOME -> {
                _uiState.update { it.copy(activeTab = BottomNavTab.HOME) }
                true
            }
            else -> false
        }
    }

    // ─── Live Feed, Wallet, Session, Notifications ──────────────────────
    fun refreshAll(silent: Boolean = false) {
        val online = checkNetworkOnline()
        _uiState.update {
            it.copy(
                isOnline = online,
                isHomeLoading = if (!silent && it.homeFeed == null) true else it.isHomeLoading,
                homeError = ""
            )
        }
        if (!online) {
            _uiState.update {
                it.copy(
                    isHomeLoading = false,
                    homeError = if (it.homeFeed == null) "لا يوجد اتصال بالإنترنت حالياً." else ""
                )
            }
            return
        }

        checkAppUpdate()

        safeLaunch {
            val res = api.requestJson("/api/app/home/")
            if (res.isOk) {
                storage.saveCacheJson("home_feed_cache_v6.json", res.rawText)
                val parsed = api.parseHomeFeedJson(res.json)
                _uiState.update {
                    val defCat = it.selectedCategoryId.ifBlank { parsed.categories.firstOrNull()?.id.orEmpty() }
                    it.copy(
                        isOnline = true,
                        isHomeLoading = false,
                        homeError = "",
                        homeFeed = parsed,
                        sypRate = parsed.sypRate,
                        shippingGovernorates = parsed.shippingGovernorates.ifEmpty { it.shippingGovernorates },
                        walletState = it.walletState.copy(
                            gateways = parsed.gateways,
                            sypRate = parsed.sypRate,
                            quickAmountsUsd = parsed.quickAmountsUsd.ifEmpty { it.walletState.quickAmountsUsd },
                            quickAmountsSyp = parsed.quickAmountsSyp.ifEmpty { it.walletState.quickAmountsSyp }
                        ),
                        selectedCategoryId = defCat
                    )
                }
            } else {
                // Fallback to offline-catalog endpoint if needed
                val fallback = api.requestJson("/api/offline-catalog/")
                if (fallback.httpCode == 200) {
                    val parsed = api.parseHomeFeedJson(fallback.json)
                    _uiState.update {
                        it.copy(isHomeLoading = false, homeFeed = parsed, sypRate = parsed.sypRate)
                    }
                } else {
                    _uiState.update {
                        it.copy(isHomeLoading = false, homeError = res.errorMessage)
                    }
                }
            }
        }

        refreshWallet()
        refreshSessionAndProfile()
        refreshNotifications()
        if (_uiState.value.isAuthenticated) {
            refreshOrders()
        }
    }

    fun refreshSessionAndProfile() {
        safeLaunch {
            val res = api.requestJson("/api/app/profile/")
            if (res.isOk && res.json.optBoolean("is_authenticated", false)) {
                val prof = api.parseProfileJson(res.json)
                val balUsd = when {
                    res.json.has("available_balance_usd") -> res.json.optDouble("available_balance_usd", _uiState.value.walletState.balanceUsd)
                    res.json.has("balance_usd") -> res.json.optDouble("balance_usd", _uiState.value.walletState.balanceUsd)
                    res.json.has("balance") -> res.json.optDouble("balance", _uiState.value.walletState.balanceUsd)
                    else -> _uiState.value.walletState.balanceUsd
                }
                val balSyp = when {
                    res.json.has("available_balance_syp") -> res.json.optDouble("available_balance_syp", balUsd * _uiState.value.sypRate)
                    res.json.has("balance_syp") -> res.json.optDouble("balance_syp", balUsd * _uiState.value.sypRate)
                    else -> balUsd * _uiState.value.sypRate
                }
                storage.saveQuickUserSnapshot(prof.fullName, prof.email, balUsd)
                _uiState.update {
                    it.copy(
                        isAuthenticated = true,
                        userProfile = prof,
                        walletState = it.walletState.copy(
                            isAuthenticated = true,
                            balanceUsd = balUsd,
                            balanceSyp = balSyp
                        )
                    )
                }
            } else if (res.httpCode == 401) {
                // Check session cookie endpoint in case user logged in via SSO
                val sess = api.requestJson("/api/app/session/")
                if (sess.httpCode == 200 && sess.json.optBoolean("is_authenticated", false)) {
                    val profRes = api.requestJson("/api/app/profile/")
                    if (profRes.isOk) {
                        val prof = api.parseProfileJson(profRes.json)
                        _uiState.update { it.copy(isAuthenticated = true, userProfile = prof) }
                    }
                } else {
                    storage.clearSession()
                    _uiState.update {
                        it.copy(
                            isAuthenticated = false,
                            userProfile = UserProfileModel()
                        )
                    }
                }
            }
        }
    }

    fun refreshWallet() {
        safeLaunch {
            val res = api.requestJson("/api/app/wallet/")
            if (res.httpCode == 200) {
                storage.saveCacheJson("wallet_cache_v6.json", res.rawText)
                val w = api.parseWalletJson(res.json)
                if (w.isAuthenticated) {
                    storage.saveQuickUserSnapshot(
                        _uiState.value.userProfile.fullName,
                        _uiState.value.userProfile.email,
                        w.balanceUsd
                    )
                }
                val mergedWallet = w.copy(
                    savedMtnPhones = (storage.getRecentMtnPhones() + w.savedMtnPhones).distinct().take(3),
                    savedSyriatelPhones = (storage.getRecentSyriatelPhones() + w.savedSyriatelPhones).distinct().take(3)
                )
                _uiState.update {
                    it.copy(
                        walletState = mergedWallet,
                        homeFeed = it.homeFeed?.copy(gateways = w.gateways),
                        sypRate = w.sypRate,
                        isAuthenticated = w.isAuthenticated || it.isAuthenticated
                    )
                }
            }
        }
    }

    fun refreshNotifications() {
        safeLaunch {
            val res = api.requestJson("/api/app/notifications/")
            if (res.httpCode == 200) {
                val arr = res.json.optJSONArray("notifications") ?: JSONArray()
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        add(
                            AppNotificationModel(
                                id = o.optString("id", "n_$i"),
                                category = o.optString("category", "promo"),
                                title = o.optString("title"),
                                body = o.optString("body"),
                                actionUrl = o.optString("action_url"),
                                createdAt = o.optString("created_at")
                            )
                        )
                    }
                }
                _uiState.update { it.copy(notifications = list) }
            }
        }
    }

    fun markNotificationsRead() {
        safeLaunch {
            api.requestJson("/api/app/notifications/mark-read/", method = "POST", bodyJson = JSONObject())
        }
    }

    private fun fetchLegalPages() {
        safeLaunch {
            val res = api.requestJson("/api/app/legal/")
            if (res.isOk) {
                val parsed = api.parseLegalPagesJson(res.json, _uiState.value.homeFeed?.socialLinks.orEmpty())
                _uiState.update { it.copy(legalPages = parsed) }
            }
        }
    }

    fun checkAppUpdate(manual: Boolean = false) {
        if (manual && _uiState.value.isCheckingUpdate) return
        if (manual) {
            _uiState.update {
                it.copy(
                    isCheckingUpdate = true,
                    updateDownloadState = it.updateDownloadState.copy(errorText = "")
                )
            }
        }
        safeLaunch {
            val res = api.requestJson("/api/app/version/")
            if (res.httpCode == 200) {
                val remoteCode = res.json.optInt("version_code", 0)
                if (remoteCode > BuildConfig.VERSION_CODE) {
                    val verName = res.json.optString("version_name", "1.0.0").ifBlank { "1.0.0" }
                    val notes = res.json.optString("release_notes")
                    val upd = AppVersionInfo(
                        versionCode = remoteCode,
                        versionName = verName,
                        apkUrl = res.json.optString("apk_url"),
                        localApkUrl = res.json.optString("local_apk_url"),
                        downloadPageUrl = res.json.optString("download_page_url", "https://raqamiyatapp.com/download/app/"),
                        releaseNotes = notes,
                        forceUpdate = true
                    )
                    _uiState.update {
                        it.copy(
                            availableUpdate = upd,
                            isCheckingUpdate = false,
                            updateDownloadState = it.updateDownloadState.copy(errorText = "")
                        )
                    }
                    runCatching {
                        com.raqamiyat.app.AppNotificationSync(appContext)
                            .notifyUpdateAvailableIfNeeded(remoteCode, verName, notes)
                    }
                    if (manual) {
                        showToast("التحديث إلى الإصدار الجديد ($verName) مطلوب للمتابعة.")
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            availableUpdate = null,
                            isCheckingUpdate = false,
                            updateDownloadState = UpdateDownloadState()
                        )
                    }
                    if (manual) {
                        showToast("تطبيقك محدّث إلى آخر إصدار ✓")
                    }
                }
            } else {
                _uiState.update { it.copy(isCheckingUpdate = false) }
                if (manual) {
                    showToast("تعذر التحقق من التحديثات حالياً، تأكد من اتصال الإنترنت.")
                }
            }
        }
    }

    fun triggerApkSelfUpdate() {
        val st = _uiState.value.updateDownloadState
        if (st.isDownloading) return
        if (st.isReadyToInstall && st.downloadedApkPath.isNotBlank()) {
            _effects.tryEmit(UiEffect.LaunchDownloadedApk(st.downloadedApkPath))
            return
        }
        val upd = _uiState.value.availableUpdate ?: return
        val primary = upd.localApkUrl.ifBlank { upd.apkUrl }
        val fallback = upd.apkUrl.ifBlank { upd.localApkUrl }
        if (primary.isNotBlank()) {
            _uiState.update {
                it.copy(
                    updateDownloadState = UpdateDownloadState(
                        isDownloading = true,
                        progressPercent = 1,
                        statusText = "جاري الاتصال بخادم رقميات..."
                    )
                )
            }
            _effects.tryEmit(UiEffect.StartApkSelfUpdate(primary, fallback, upd.versionName))
        }
    }

    fun onApkDownloadProgress(state: UpdateDownloadState) {
        _uiState.update {
            it.copy(updateDownloadState = state.copy(isDownloading = true, errorText = ""))
        }
    }

    fun onApkDownloadReadyForInstall(apkPath: String, fileSize: Long) {
        _uiState.update {
            it.copy(
                updateDownloadState = UpdateDownloadState(
                    isDownloading = false,
                    isReadyToInstall = true,
                    progressPercent = 100,
                    downloadedBytes = fileSize,
                    totalBytes = fileSize,
                    speedBytesPerSec = 0L,
                    etaSeconds = 0L,
                    statusText = "اكتمل التحميل — جاهز للتثبيت الآن",
                    errorText = "",
                    downloadedApkPath = apkPath
                )
            )
        }
    }

    fun onApkDownloadError(message: String) {
        _uiState.update {
            it.copy(
                updateDownloadState = UpdateDownloadState(
                    isDownloading = false,
                    isReadyToInstall = false,
                    progressPercent = 0,
                    statusText = "",
                    errorText = message
                )
            )
        }
    }

    // ─── Products, Categories, Search, Filter, Sort & Favorites ─────────
    fun openProduct(product: ProductModel) {
        _uiState.update { it.copy(selectedProduct = product, selectedProductReviews = null) }
        fetchProductReviews(product.id)
    }

    fun openProductById(productId: String) {
        val found = _uiState.value.homeFeed?.allProducts?.firstOrNull { it.id == productId }
        if (found != null) {
            openProduct(found)
        } else {
            safeLaunch {
                val res = api.requestJson("/api/app/home/")
                if (res.isOk) {
                    val parsed = api.parseHomeFeedJson(res.json)
                    val p = parsed.allProducts.firstOrNull { it.id == productId }
                    _uiState.update { it.copy(homeFeed = parsed, selectedProduct = p, selectedProductReviews = null) }
                    if (p != null) fetchProductReviews(p.id)
                }
            }
        }
    }

    fun closeProductDetail() {
        _uiState.update { it.copy(selectedProduct = null, selectedProductReviews = null) }
    }

    fun fetchProductReviews(productId: String) {
        _uiState.update { it.copy(isProductReviewsLoading = true) }
        safeLaunch {
            val res = api.requestJson("/api/app/products/$productId/reviews/")
            if (res.isOk) {
                val j = res.json
                val listArr = j.optJSONArray("reviews") ?: JSONArray()
                val reviews = buildList {
                    for (i in 0 until listArr.length()) {
                        val r = listArr.optJSONObject(i) ?: continue
                        add(
                            ProductReviewModel(
                                id = r.optString("id", "rv_$i"),
                                authorName = r.optString("author_name", "عميل رقميات"),
                                rating = r.optInt("rating", 5).coerceIn(1, 5),
                                comment = r.optString("comment"),
                                adminNote = r.optString("admin_note"),
                                createdAt = r.optString("created_at")
                            )
                        )
                    }
                }
                val uObj = j.optJSONObject("user_review")
                val userRev = if (uObj != null) {
                    ProductReviewModel(
                        id = uObj.optString("id"),
                        authorName = "تقييمك",
                        rating = uObj.optInt("rating", 5).coerceIn(1, 5),
                        comment = uObj.optString("comment"),
                        moderationStatus = uObj.optString("moderation_status", "pending")
                    )
                } else null
                _uiState.update {
                    it.copy(
                        isProductReviewsLoading = false,
                        selectedProductReviews = ProductReviewsBundle(
                            avgRating = j.optDouble("avg_rating", 0.0),
                            reviewsCount = j.optInt("reviews_count", reviews.size),
                            canReview = j.optBoolean("can_review", false),
                            userReview = userRev,
                            reviews = reviews
                        )
                    )
                }
            } else {
                _uiState.update { it.copy(isProductReviewsLoading = false) }
            }
        }
    }

    fun submitProductReview(productId: String, rating: Int, comment: String) {
        val clean = comment.trim()
        if (clean.length < 5) {
            showToast("يرجى كتابة وصف لتجربتك مع المنتج (5 أحرف على الأقل).")
            return
        }
        _uiState.update { it.copy(isReviewSubmitBusy = true) }
        safeLaunch {
            val payload = JSONObject().put("rating", rating.coerceIn(1, 5)).put("comment", clean)
            val res = api.requestJson("/api/app/products/$productId/reviews/", method = "POST", bodyJson = payload)
            _uiState.update { it.copy(isReviewSubmitBusy = false) }
            if (res.isOk) {
                showToast(res.json.optString("message", "تم إرسال تقييمك للمراجعة بنجاح."))
                fetchProductReviews(productId)
            } else {
                showToast(res.json.optString("message", "تعذر إرسال التقييم حالياً."))
            }
        }
    }

    fun openPlatformReviewDialog(show: Boolean) {
        if (show && !_uiState.value.isAuthenticated) {
            showToast("يرجى تسجيل الدخول لإضافة تقييمك للمنصة.")
            openAuthScreen("login")
            return
        }
        _uiState.update { it.copy(showPlatformReviewDialog = show) }
    }

    fun submitPlatformReview(rating: Int, text: String, displayNamePublicly: Boolean) {
        val clean = text.trim()
        if (clean.length < 5) {
            showToast("يرجى كتابة رأيك حول المنصة (5 أحرف على الأقل).")
            return
        }
        _uiState.update { it.copy(isReviewSubmitBusy = true) }
        safeLaunch {
            val payload = JSONObject()
                .put("rating", rating.coerceIn(1, 5))
                .put("text", clean)
                .put("display_name_publicly", displayNamePublicly)
            val res = api.requestJson("/api/app/testimonials/", method = "POST", bodyJson = payload)
            _uiState.update { it.copy(isReviewSubmitBusy = false) }
            if (res.isOk) {
                _uiState.update { it.copy(showPlatformReviewDialog = false) }
                showToast(res.json.optString("message", "شكراً لتقييمك منصة رقميات!"))
            } else {
                showToast(res.json.optString("message", "تعذر إرسال التقييم حالياً."))
            }
        }
    }

    fun selectCategoryInTab(categoryId: String) {
        _uiState.update {
            it.copy(
                activeTab = BottomNavTab.CATEGORIES,
                showSearchScreen = false,
                selectedCategoryId = categoryId,
                selectedProduct = null
            )
        }
    }

    fun openSearchWithFilter(filterType: String = "all", query: String = "", categoryId: String = "") {
        _uiState.update {
            it.copy(
                showSearchScreen = true,
                searchFilterType = filterType,
                searchQuery = query,
                searchCategoryId = categoryId,
                selectedProduct = null,
                showCartScreen = false,
                showWalletScreen = false
            )
        }
    }

    fun closeSearchScreen() {
        _uiState.update { it.copy(showSearchScreen = false) }
    }

    fun updateSearchQuery(q: String) {
        _uiState.update { it.copy(searchQuery = q) }
    }

    fun updateSearchFilter(filterType: String) {
        _uiState.update { it.copy(searchFilterType = filterType) }
    }

    fun updateSearchCategory(catId: String) {
        _uiState.update { it.copy(searchCategoryId = catId) }
    }

    fun updateSortOption(option: ProductSortOption) {
        _uiState.update { it.copy(sortOption = option) }
    }

    fun toggleFavorite(productId: String) {
        val current = _uiState.value.favoriteIds.toMutableSet()
        val added = if (current.contains(productId)) {
            current.remove(productId)
            false
        } else {
            current.add(productId)
            true
        }
        storage.saveFavoriteIds(current)
        _uiState.update { it.copy(favoriteIds = current) }
        showToast(if (added) "تمت الإضافة إلى المفضلة ❤️" else "تمت الإزالة من المفضلة")
    }

    fun handleBannerClick(banner: BannerModel) {
        when (banner.actionType) {
            "wallet" -> openWalletScreen()
            "orders" -> selectTab(BottomNavTab.ORDERS)
            "categories" -> selectTab(BottomNavTab.CATEGORIES)
            "support" -> openSupportChat()
            "product" -> if (banner.actionTarget.isNotBlank()) openProductById(banner.actionTarget) else openSearchWithFilter("all")
            "offers" -> openSearchWithFilter("offers")
            "web" -> if (banner.actionTarget.isNotBlank()) openFallbackWebPage(banner.actionTarget, banner.title) else openSearchWithFilter("all")
            else -> {
                val filter = when (banner.actionTarget) {
                    "digital" -> "digital"
                    "offers" -> "offers"
                    "in_stock" -> "in_stock"
                    else -> "all"
                }
                openSearchWithFilter(filterType = filter)
            }
        }
    }

    // ─── Native Cart & Server Coupon Validation ─────────────────────────
    fun addToCart(
        product: ProductModel,
        variant: VariantModel?,
        quantity: Int = 1,
        customInput: String = "",
        openCartImmediately: Boolean = false
    ) {
        if (product.isOutOfStock) {
            showToast("هذا المنتج غير متوفر في المخزون حالياً.")
            return
        }
        val vId = variant?.id ?: product.variants.firstOrNull()?.id ?: "default"
        val vName = variant?.name ?: product.variants.firstOrNull()?.name.orEmpty()
        val uPrice = variant?.priceUsd ?: product.priceUsd
        val newEntry = CartEntry(
            productId = product.id,
            productName = product.name,
            variantId = vId,
            variantName = vName,
            imageUrl = product.imageUrl,
            unitPriceUsd = uPrice,
            quantity = quantity.coerceAtLeast(1),
            customInput = customInput.trim()
        )
        val updated = _uiState.value.cartItems.toMutableList()
        val existingIdx = updated.indexOfFirst { it.lineKey == newEntry.lineKey }
        if (existingIdx >= 0) {
            val old = updated[existingIdx]
            updated[existingIdx] = old.copy(quantity = (old.quantity + newEntry.quantity).coerceAtMost(50))
        } else {
            updated.add(newEntry)
        }
        storage.saveCartEntries(updated)
        _uiState.update {
            it.copy(
                cartItems = updated,
                couponState = CouponState(), // reset coupon if items changed so user re-validates exact total
                showCartScreen = openCartImmediately || it.showCartScreen
            )
        }
        if (!openCartImmediately) {
            showToast("تمت إضافة \"${product.name}\" إلى السلة 🛒")
        }
    }

    fun updateCartItemQuantity(lineKey: String, delta: Int) {
        val updated = _uiState.value.cartItems.mapNotNull {
            if (it.lineKey != lineKey) it
            else {
                val nq = it.quantity + delta
                if (nq <= 0) null else it.copy(quantity = nq.coerceAtMost(50))
            }
        }
        storage.saveCartEntries(updated)
        _uiState.update { it.copy(cartItems = updated, couponState = CouponState()) }
    }

    fun removeCartItem(lineKey: String) {
        val updated = _uiState.value.cartItems.filterNot { it.lineKey == lineKey }
        storage.saveCartEntries(updated)
        _uiState.update { it.copy(cartItems = updated, couponState = CouponState()) }
    }

    fun clearCart() {
        storage.saveCartEntries(emptyList())
        _uiState.update { it.copy(cartItems = emptyList(), couponState = CouponState()) }
    }

    fun openCartScreen(open: Boolean = true) {
        _uiState.update { it.copy(showCartScreen = open) }
        if (open) refreshWallet()
    }

    fun applyCouponCode(rawCode: String) {
        val code = rawCode.trim()
        if (code.isEmpty()) {
            showToast("يرجى كتابة كود الخصم أولاً.")
            return
        }
        if (!_uiState.value.isAuthenticated) {
            showToast("يرجى تسجيل الدخول أولاً لتطبيق كوبون الخصم.")
            openAuthScreen("login")
            return
        }
        val items = _uiState.value.cartItems
        if (items.isEmpty()) {
            showToast("السلة فارغة.")
            return
        }
        _uiState.update { it.copy(couponState = it.couponState.copy(code = code, isChecking = true, message = "")) }
        safeLaunch {
            val cartArr = JSONArray()
            for (ci in items) {
                cartArr.put(
                    JSONObject()
                        .put("product_id", ci.productId)
                        .put("variant_id", ci.variantId)
                        .put("quantity", ci.quantity)
                )
            }
            val body = JSONObject()
                .put("code", code)
                .put("cart_items", cartArr)
            val res = api.requestJson("/api/app/coupons/validate/", method = "POST", bodyJson = body)
            if (res.httpCode == 200 && res.json.optBoolean("valid", false)) {
                _uiState.update {
                    it.copy(
                        couponState = CouponState(
                            code = res.json.optString("code", code),
                            isValid = true,
                            discountUsd = res.json.optDouble("discount_usd", 0.0),
                            finalTotalUsd = res.json.optDouble("final_total_usd", it.cartSubtotalUsd),
                            message = res.json.optString("message", "تم تطبيق الخصم بنجاح!"),
                            isChecking = false
                        )
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        couponState = CouponState(
                            code = code,
                            isValid = false,
                            message = res.errorMessage,
                            isChecking = false
                        )
                    )
                }
            }
        }
    }

    fun clearCoupon() {
        _uiState.update { it.copy(couponState = CouponState()) }
    }

    fun applyDirectCouponCode(productId: String, variantId: String, quantity: Int, rawCode: String) {
        val code = rawCode.trim()
        if (code.isEmpty()) {
            showToast("يرجى كتابة كود الخصم أولاً.")
            return
        }
        if (!_uiState.value.isAuthenticated) {
            showToast("يرجى تسجيل الدخول أولاً لتطبيق كوبون الخصم.")
            openAuthScreen("login")
            return
        }
        _uiState.update { it.copy(directCouponState = it.directCouponState.copy(code = code, isChecking = true, message = "")) }
        safeLaunch {
            val cartArr = JSONArray().put(
                JSONObject()
                    .put("product_id", productId)
                    .put("variant_id", variantId)
                    .put("quantity", quantity.coerceAtLeast(1))
            )
            val body = JSONObject()
                .put("code", code)
                .put("cart_items", cartArr)
            val res = api.requestJson("/api/app/coupons/validate/", method = "POST", bodyJson = body)
            if (res.httpCode == 200 && res.json.optBoolean("valid", false)) {
                _uiState.update {
                    it.copy(
                        directCouponState = CouponState(
                            code = res.json.optString("code", code),
                            isValid = true,
                            discountUsd = res.json.optDouble("discount_usd", 0.0),
                            finalTotalUsd = res.json.optDouble("final_total_usd", 0.0),
                            message = res.json.optString("message", "تم تطبيق الخصم بنجاح!"),
                            isChecking = false
                        )
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        directCouponState = CouponState(
                            code = code,
                            isValid = false,
                            message = res.errorMessage,
                            isChecking = false
                        )
                    )
                }
            }
        }
    }

    fun clearDirectCoupon() {
        _uiState.update { it.copy(directCouponState = CouponState()) }
    }

    fun saveCheckoutPreferences(delivery: DeliveryAddressInput, paymentMethod: String) {
        storage.saveDeliveryPreferences(delivery)
        storage.savePreferredCheckoutPayment(paymentMethod)
        _uiState.update {
            it.copy(
                savedDeliveryPrefs = delivery,
                preferredCheckoutMethod = paymentMethod.ifBlank { "wallet" }
            )
        }
    }

    // ─── Direct Product Checkout & Multi-Item Cart Checkout ─────────────
    private fun appendShippingToOrderJson(body: JSONObject, delivery: DeliveryAddressInput?) {
        if (delivery == null) return
        if (delivery.recipientName.isNotBlank()) body.put("shipping_name", delivery.recipientName.trim())
        if (delivery.delegateName.isNotBlank()) body.put("shipping_delegate_name", delivery.delegateName.trim())
        if (delivery.recipientPhone.isNotBlank()) body.put("shipping_phone", delivery.recipientPhone.trim())
        if (delivery.altPhone.isNotBlank()) body.put("shipping_alt_phone", delivery.altPhone.trim())
        if (delivery.governorateName.isNotBlank()) body.put("shipping_governorate", delivery.governorateName.trim())
        if (delivery.area.isNotBlank()) body.put("shipping_area", delivery.area.trim())
        if (delivery.street.isNotBlank()) body.put("shipping_street", delivery.street.trim())
        if (delivery.building.isNotBlank()) body.put("shipping_building", delivery.building.trim())
        if (delivery.floor.isNotBlank()) body.put("shipping_floor", delivery.floor.trim())
        if (delivery.notes.isNotBlank()) body.put("shipping_notes", delivery.notes.trim())
        if (delivery.latitude != null && delivery.longitude != null) {
            body.put("shipping_lat", String.format(Locale.US, "%.6f", delivery.latitude))
            body.put("shipping_lng", String.format(Locale.US, "%.6f", delivery.longitude))
        }
        if (delivery.googleMapsUrl.isNotBlank()) body.put("shipping_map_url", delivery.googleMapsUrl.trim())
    }

    fun refreshShippingRates() {
        safeLaunch {
            val res = api.requestJson("/api/app/shipping-rates/")
            if (res.isOk) {
                val sypR = res.json.optDouble("syp_rate", _uiState.value.sypRate)
                val govs = api.parseShippingGovernoratesArray(res.json.optJSONArray("governorates"), sypR)
                if (govs.isNotEmpty()) {
                    _uiState.update { it.copy(shippingGovernorates = govs) }
                }
            }
        }
    }

    fun executeDirectProductOrder(
        product: ProductModel,
        variant: VariantModel?,
        quantity: Int,
        formInputs: Map<String, String>,
        paymentMethod: String,
        gatewayCurrency: String,
        couponCode: String = "",
        delivery: DeliveryAddressInput? = null
    ) {
        if (!checkNetworkOnline()) {
            finishFeedback(false, "لا يوجد اتصال بالإنترنت", "عملية الشراء تحتاج إلى اتصال فعال لحماية حسابك.")
            return
        }
        if (!_uiState.value.isAuthenticated) {
            showToast("يرجى تسجيل الدخول أولاً لإتمام الشراء.")
            openAuthScreen("login")
            return
        }
        if (delivery == null || delivery.governorateName.isBlank() || delivery.area.isBlank() || delivery.googleMapsUrl.isBlank()) {
            finishFeedback(
                false,
                "تحديد الموقع إجباري",
                "يرجى اختيار المحافظة والمنطقة ومشاركة موقعك على خرائط Google لإتمام التوصيل.",
                autoDismissMs = 2600L
            )
            return
        }
        saveCheckoutPreferences(delivery, paymentMethod)
        if (_uiState.value.isCheckoutBusy) return

        val resolvedCoupon = if (couponCode.isNotBlank()) {
            couponCode.trim()
        } else if (_uiState.value.directCouponState.isValid) {
            _uiState.value.directCouponState.code.trim()
        } else {
            ""
        }
        val body = JSONObject().apply {
            put("product_id", product.id)
            put("variant_id", variant?.id ?: product.variants.firstOrNull()?.id ?: "default")
            put("quantity", quantity.coerceAtLeast(1))
            put("payment_method", paymentMethod)
            put("currency_code", gatewayCurrency)
            if (resolvedCoupon.isNotBlank()) put("coupon_code", resolvedCoupon)
            val inputsJson = JSONObject()
            formInputs.forEach { (k, v) -> if (v.isNotBlank()) inputsJson.put(k, v.trim()) }
            put("customer_inputs", inputsJson)
            val firstVal = formInputs.values.firstOrNull { it.isNotBlank() }.orEmpty()
            if (firstVal.isNotEmpty()) put("custom_input", firstVal)
            appendShippingToOrderJson(this, delivery)
        }
        submitOrderPayload(body, clearCartOnSuccess = false)
    }

    fun executeCartCheckout(
        paymentMethod: String,
        gatewayCurrency: String,
        delivery: DeliveryAddressInput? = null
    ) {
        if (!checkNetworkOnline()) {
            finishFeedback(false, "لا يوجد اتصال بالإنترنت", "عملية الدفع تحتاج إلى اتصال فعال بالإنترنت لحماية حسابك.")
            return
        }
        if (!_uiState.value.isAuthenticated) {
            showToast("يرجى تسجيل الدخول أولاً لإتمام طلب السلة.")
            openAuthScreen("login")
            return
        }
        val items = _uiState.value.cartItems
        if (items.isEmpty() || _uiState.value.isCheckoutBusy) return
        if (delivery == null || delivery.governorateName.isBlank() || delivery.area.isBlank() || delivery.googleMapsUrl.isBlank()) {
            finishFeedback(
                false,
                "تحديد الموقع إجباري",
                "يرجى اختيار المحافظة والمنطقة ومشاركة موقعك على خرائط Google لإتمام التوصيل.",
                autoDismissMs = 2600L
            )
            return
        }
        saveCheckoutPreferences(delivery, paymentMethod)

        val cartArr = JSONArray()
        for (ci in items) {
            cartArr.put(
                JSONObject().apply {
                    put("product_id", ci.productId)
                    put("variant_id", ci.variantId)
                    put("quantity", ci.quantity)
                    if (ci.customInput.isNotBlank()) put("custom_input", ci.customInput)
                }
            )
        }
        val body = JSONObject().apply {
            put("cart_items", cartArr)
            put("payment_method", paymentMethod)
            put("currency_code", gatewayCurrency)
            if (_uiState.value.couponState.isValid) {
                put("coupon_code", _uiState.value.couponState.code)
            }
            appendShippingToOrderJson(this, delivery)
        }
        submitOrderPayload(body, clearCartOnSuccess = true)
    }

    private fun submitOrderPayload(body: JSONObject, clearCartOnSuccess: Boolean) {
        val idem = api.newIdempotencyKey("ord")
        body.put("idempotency_key", idem)
        _uiState.update { it.copy(isCheckoutBusy = true) }
        showLoadingFeedback("جاري تنفيذ طلبك...", "التحقق من المخزون وبيانات الدفع والتوصيل")

        safeLaunch {
            val res = api.requestJson(
                path = "/api/app/orders/create/",
                method = "POST",
                bodyJson = body,
                idempotencyKey = idem
            )
            _uiState.update { it.copy(isCheckoutBusy = false) }

            if (!res.isOk) {
                if (res.json.optBoolean("requires_auth", false)) {
                    dismissActionFeedback()
                    openAuthScreen("login")
                    showToast(res.errorMessage)
                    return@safeLaunch
                }
                finishFeedback(false, "تعذر إتمام الطلب", res.errorMessage, autoDismissMs = 2800L)
                return@safeLaunch
            }

            if (clearCartOnSuccess) {
                clearCart()
            }

            val mode = res.json.optString("payment_mode", "wallet")
            val providerName = res.json.optString("provider", "")
            val orderId = res.json.optString("order_id")
            when {
                mode == "wallet" -> {
                    val okMsg = res.json.optString("message", "تم تأكيد طلبك بنجاح!")
                    finishFeedback(true, "تم تأكيد الطلب بنجاح", okMsg, autoDismissMs = 1900L)
                    _uiState.update {
                        it.copy(
                            selectedProduct = null,
                            showCartScreen = false,
                            activeTab = BottomNavTab.ORDERS
                        )
                    }
                    refreshWallet()
                    refreshOrders()
                    if (orderId.isNotBlank()) openOrderDetail(orderId)
                }
                mode == "shamcash_app" || providerName.contains("sham", ignoreCase = true) -> {
                    dismissActionFeedback()
                    val payUri = res.json.optString("payment_url")
                    val depId = res.json.optString("deposit_id")
                    _uiState.update {
                        it.copy(
                            pendingShamCashDepositId = depId,
                            pendingShamCashOrderId = orderId,
                            selectedProduct = null,
                            showCartScreen = false
                        )
                    }
                    if (payUri.isNotBlank()) {
                        _effects.tryEmit(UiEffect.LaunchShamCashUri(payUri))
                    }
                }
                mode == "mtn_native_otp" || mode == "mtn_native" || providerName.contains("mtn", ignoreCase = true) -> {
                    dismissActionFeedback()
                    val invNo = res.json.optLong("mtn_invoice_number", 0L)
                    val sypAmt = if (res.json.has("syp_amount")) res.json.optDouble("syp_amount", 0.0) else res.json.optDouble("amount_syp", 0.0)
                    _uiState.update {
                        it.copy(
                            pendingMtnState = PendingMtnPaymentState(
                                invoiceNumber = invNo,
                                depositId = res.json.optString("deposit_id"),
                                orderId = orderId,
                                amountDisplay = CurrencyFormatter.formatSypDirect(sypAmt),
                                phone = DigitNormalizer.syrianLocal10(it.walletState.savedMtnPhones.firstOrNull().orEmpty())
                            ),
                            selectedProduct = null,
                            showCartScreen = false
                        )
                    }
                }
                mode == "syriatel_native" || providerName.contains("syriatel", ignoreCase = true) -> {
                    dismissActionFeedback()
                    val txId = res.json.optString("transaction_id")
                    val sypAmt = res.json.optDouble("syp_amount", 0.0)
                    _uiState.update {
                        it.copy(
                            pendingSyriatelState = PendingSyriatelPaymentState(
                                transactionId = txId,
                                depositId = res.json.optString("deposit_id"),
                                orderId = orderId,
                                amountDisplay = CurrencyFormatter.formatSypDirect(sypAmt),
                                phone = DigitNormalizer.syrianLocal10(it.walletState.savedSyriatelPhones.firstOrNull().orEmpty())
                            ),
                            selectedProduct = null,
                            showCartScreen = false
                        )
                    }
                }
                else -> {
                    dismissActionFeedback()
                    val extUrl = res.json.optString("payment_url")
                    if (extUrl.isNotBlank()) {
                        _uiState.update {
                            it.copy(
                                selectedProduct = null,
                                showCartScreen = false,
                                fallbackWebUrl = extUrl,
                                fallbackWebTitle = "إتمام الدفع الإلكتروني"
                            )
                        }
                    }
                }
            }
        }
    }

    // ─── Wallet Hub, Deposits, MTN OTP, ShamCash Return & Cards ─────────
    fun openWalletScreen(open: Boolean = true) {
        if (open) {
            _uiState.update {
                it.copy(
                    activeTab = BottomNavTab.WALLET,
                    showWalletScreen = false,
                    showSearchScreen = false,
                    showCartScreen = false,
                    selectedProduct = null
                )
            }
            refreshWallet()
        } else {
            _uiState.update {
                it.copy(
                    showWalletScreen = false,
                    activeTab = BottomNavTab.HOME
                )
            }
        }
    }

    fun initiateWalletDeposit(
        gateway: GatewayModel,
        amount: Double,
        currency: String,
        manualTxRef: String = ""
    ) {
        if (!checkNetworkOnline()) {
            showToast("⚠️ عملية شحن الرصيد تحتاج إلى اتصال فعال بالإنترنت.")
            return
        }
        if (!_uiState.value.isAuthenticated) {
            showToast("يرجى تسجيل الدخول أولاً لشحن محفظتك.")
            openAuthScreen("login")
            return
        }
        if (gateway.isBlocked) {
            showToast(if (gateway.isMaintenanceMode) "هذه البوابة قيد الصيانة مؤقتاً." else "هذه البوابة ستتوفر قريباً.")
            return
        }
        if (amount <= 0.0 || _uiState.value.isWalletBusy) {
            showToast("يرجى إدخال مبلغ صحيح.")
            return
        }

        val idem = api.newIdempotencyKey("dep")
        val body = JSONObject().apply {
            put("provider", gateway.provider)
            put("amount", amount)
            put("currency", currency)
            put("currency_code", currency)
            put("idempotency_key", idem)
            if (manualTxRef.isNotBlank()) {
                put("transaction_id", manualTxRef.trim())
                put("reference_number", manualTxRef.trim())
            }
        }

        _uiState.update { it.copy(isWalletBusy = true) }
        safeLaunch {
            val res = api.requestJson(
                path = "/api/app/payments/deposit/",
                method = "POST",
                bodyJson = body,
                idempotencyKey = idem
            )
            _uiState.update { it.copy(isWalletBusy = false) }
            if (!res.isOk) {
                finishFeedback(false, "تعذر بدء الشحن", res.errorMessage, autoDismissMs = 2600L)
                return@safeLaunch
            }

            val mode = res.json.optString("payment_mode").ifBlank { res.json.optString("mode") }
            val depId = res.json.optString("deposit_id")
            when {
                mode == "shamcash_app" || gateway.provider.contains("sham", ignoreCase = true) -> {
                    val uri = res.json.optString("payment_url")
                    _uiState.update { it.copy(pendingShamCashDepositId = depId, pendingShamCashOrderId = "") }
                    if (uri.isNotBlank()) {
                        _effects.tryEmit(UiEffect.LaunchShamCashUri(uri))
                    }
                }
                mode == "mtn_native_otp" || mode == "mtn_native" || gateway.provider.contains("mtn", ignoreCase = true) -> {
                    val invNo = res.json.optLong("mtn_invoice_number", 0L)
                    val disp = if (currency == "SYP") CurrencyFormatter.formatSypDirect(amount) else String.format("$%.2f", amount)
                    _uiState.update {
                        it.copy(
                            pendingMtnState = PendingMtnPaymentState(
                                invoiceNumber = invNo,
                                depositId = depId,
                                amountDisplay = disp,
                                phone = DigitNormalizer.syrianLocal10(it.walletState.savedMtnPhones.firstOrNull().orEmpty())
                            )
                        )
                    }
                }
                mode == "syriatel_native" || gateway.provider.contains("syriatel", ignoreCase = true) -> {
                    val txId = res.json.optString("transaction_id").ifBlank { res.json.optString("bill_no") }
                    val sypAmt = res.json.optDouble("syp_amount", amount)
                    val disp = CurrencyFormatter.formatSypDirect(sypAmt)
                    _uiState.update {
                        it.copy(
                            pendingSyriatelState = PendingSyriatelPaymentState(
                                transactionId = txId,
                                depositId = depId,
                                amountDisplay = disp,
                                phone = DigitNormalizer.syrianLocal10(it.walletState.savedSyriatelPhones.firstOrNull().orEmpty())
                            )
                        )
                    }
                }
                res.json.optString("payment_url").isNotBlank() -> {
                    _uiState.update {
                        it.copy(
                            fallbackWebUrl = res.json.optString("payment_url"),
                            fallbackWebTitle = gateway.name
                        )
                    }
                }
                else -> {
                    finishFeedback(true, "تم إرسال طلب الشحن بنجاح", res.json.optString("message", "جاري مراجعة وتأكيد العملية!"), autoDismissMs = 2000L)
                    refreshWallet()
                }
            }
        }
    }

    fun submitMtnPhone(phone: String) {
        val mtn = _uiState.value.pendingMtnState ?: return
        val check = DigitNormalizer.validateMtnPhone(phone)
        if (!check.isValid) {
            _uiState.update { it.copy(pendingMtnState = mtn.copy(phone = check.cleanPhone, errorMessage = check.errorMessage)) }
            return
        }
        val cleanPhone = check.cleanPhone
        storage.addRecentMtnPhone(cleanPhone)
        _uiState.update {
            val updatedSaved = (listOf(cleanPhone) + it.walletState.savedMtnPhones).distinct().take(3)
            it.copy(
                pendingMtnState = mtn.copy(phone = cleanPhone, isBusy = true, errorMessage = ""),
                walletState = it.walletState.copy(savedMtnPhones = updatedSaved)
            )
        }
        safeLaunch {
            val body = JSONObject()
                .put("invoice_number", mtn.invoiceNumber)
                .put("phone", cleanPhone)
            val res = api.requestJson("/api/app/payments/mtn/initiate/", method = "POST", bodyJson = body)
            if (res.isOk) {
                val opNo = res.json.optString("operation_number")
                val remSec = res.json.optInt("remaining_seconds", mtn.remainingSeconds).coerceAtLeast(30)
                _uiState.update {
                    val updatedSaved = (listOf(cleanPhone) + it.walletState.savedMtnPhones).distinct().take(3)
                    it.copy(
                        pendingMtnState = mtn.copy(
                            phone = cleanPhone,
                            operationNumber = opNo,
                            remainingSeconds = remSec,
                            step = 2,
                            isBusy = false,
                            errorMessage = ""
                        ),
                        walletState = it.walletState.copy(savedMtnPhones = updatedSaved)
                    )
                }
            } else {
                _uiState.update {
                    it.copy(pendingMtnState = mtn.copy(phone = cleanPhone, isBusy = false, errorMessage = res.errorMessage))
                }
            }
        }
    }

    fun editMtnPhoneStep() {
        val mtn = _uiState.value.pendingMtnState ?: return
        if (mtn.isBusy) return
        _uiState.update {
            it.copy(pendingMtnState = mtn.copy(step = 1, errorMessage = ""))
        }
    }

    fun confirmMtnOtp(otpCode: String) {
        val mtn = _uiState.value.pendingMtnState ?: return
        val cleanCode = DigitNormalizer.digitsOnly(otpCode.trim(), 6)
        if (cleanCode.length != 6) {
            _uiState.update { it.copy(pendingMtnState = mtn.copy(errorMessage = "يرجى إدخال رمز التحقق المكون من 6 أرقام.")) }
            return
        }
        _uiState.update { it.copy(pendingMtnState = mtn.copy(isBusy = true, errorMessage = "")) }
        safeLaunch {
            val body = JSONObject()
                .put("invoice_number", mtn.invoiceNumber)
                .put("phone", mtn.phone)
                .put("code", cleanCode)
                .put("operation_number", mtn.operationNumber)
            val res = api.requestJson("/api/app/payments/mtn/confirm/", method = "POST", bodyJson = body)
            if (res.isOk) {
                val targetOrderId = mtn.orderId.ifBlank { res.json.optString("order_id") }
                _uiState.update { it.copy(pendingMtnState = null) }
                finishFeedback(true, "تم الدفع بنجاح", res.json.optString("message", "تم تأكيد الدفع عبر كاش موبايل بنجاح!"), autoDismissMs = 2000L)
                refreshWallet()
                refreshOrders()
                if (targetOrderId.isNotBlank()) {
                    _uiState.update { it.copy(showWalletScreen = false, activeTab = BottomNavTab.ORDERS) }
                    openOrderDetail(targetOrderId)
                }
            } else {
                _uiState.update {
                    it.copy(pendingMtnState = mtn.copy(isBusy = false, errorMessage = res.errorMessage))
                }
            }
        }
    }

    fun dismissMtnSheet() {
        _uiState.update { it.copy(pendingMtnState = null) }
    }

    fun submitSyriatelPhone(phone: String) {
        val syr = _uiState.value.pendingSyriatelState ?: return
        val check = DigitNormalizer.validateSyriatelPhone(phone)
        if (!check.isValid) {
            _uiState.update {
                it.copy(pendingSyriatelState = syr.copy(phone = check.cleanPhone, errorMessage = check.errorMessage))
            }
            return
        }
        val cleanPhone = check.cleanPhone
        storage.addRecentSyriatelPhone(cleanPhone)
        _uiState.update {
            val updatedSaved = (listOf(cleanPhone) + it.walletState.savedSyriatelPhones).distinct().take(3)
            it.copy(
                pendingSyriatelState = syr.copy(phone = cleanPhone, isBusy = true, errorMessage = "", infoMessage = ""),
                walletState = it.walletState.copy(savedSyriatelPhones = updatedSaved)
            )
        }
        safeLaunch {
            val body = JSONObject()
                .put("transaction_id", syr.transactionId)
                .put("phone", cleanPhone)
            val res = api.requestJson("/api/app/payments/syriatel/request/", method = "POST", bodyJson = body)
            if (res.isOk) {
                val updatedTxId = res.json.optString("transaction_id").ifBlank { syr.transactionId }
                val remSec = res.json.optInt("remaining_seconds", syr.remainingSeconds).coerceAtLeast(30)
                _uiState.update {
                    val updatedSaved = (listOf(cleanPhone) + it.walletState.savedSyriatelPhones).distinct().take(3)
                    it.copy(
                        pendingSyriatelState = syr.copy(
                            transactionId = updatedTxId,
                            phone = cleanPhone,
                            remainingSeconds = remSec,
                            otpTriesRemaining = 3,
                            resendNonce = syr.resendNonce + 1,
                            step = 2,
                            isBusy = false,
                            errorMessage = "",
                            infoMessage = res.json.optString("message", "تم إرسال رمز التحقق برسالة SMS إلى رقم هاتفك.")
                        ),
                        walletState = it.walletState.copy(savedSyriatelPhones = updatedSaved)
                    )
                }
            } else {
                _uiState.update {
                    it.copy(pendingSyriatelState = syr.copy(phone = cleanPhone, isBusy = false, errorMessage = res.errorMessage))
                }
            }
        }
    }

    fun editSyriatelPhoneStep() {
        val syr = _uiState.value.pendingSyriatelState ?: return
        if (syr.isBusy) return
        _uiState.update {
            it.copy(pendingSyriatelState = syr.copy(step = 1, errorMessage = "", infoMessage = ""))
        }
    }

    fun confirmSyriatelOtp(otpCode: String) {
        val syr = _uiState.value.pendingSyriatelState ?: return
        val cleanCode = DigitNormalizer.digitsOnly(otpCode.trim(), 8)
        if (cleanCode.length !in 4..8) {
            _uiState.update {
                it.copy(pendingSyriatelState = syr.copy(errorMessage = "يرجى إدخال رمز التحقق المرسل عبر SMS (4 إلى 8 أرقام)."))
            }
            return
        }
        _uiState.update { it.copy(pendingSyriatelState = syr.copy(isBusy = true, errorMessage = "")) }
        safeLaunch {
            val body = JSONObject()
                .put("transaction_id", syr.transactionId)
                .put("OTP", cleanCode)
            val res = api.requestJson("/api/app/payments/syriatel/confirm/", method = "POST", bodyJson = body)
            if (res.isOk) {
                val targetOrderId = syr.orderId.ifBlank { res.json.optString("order_id") }
                _uiState.update { it.copy(pendingSyriatelState = null) }
                finishFeedback(true, "تم الدفع عبر سيريتل كاش", res.json.optString("message", "تم تأكيد الدفع عبر سيريتل كاش بنجاح!"), autoDismissMs = 2000L)
                refreshWallet()
                refreshOrders()
                if (targetOrderId.isNotBlank()) {
                    _uiState.update { it.copy(showWalletScreen = false, activeTab = BottomNavTab.ORDERS) }
                    openOrderDetail(targetOrderId)
                }
            } else {
                val triesLeft = if (res.json.has("otp_tries_remaining")) {
                    res.json.optInt("otp_tries_remaining", syr.otpTriesRemaining)
                } else {
                    syr.otpTriesRemaining
                }
                _uiState.update {
                    it.copy(
                        pendingSyriatelState = syr.copy(
                            isBusy = false,
                            otpTriesRemaining = triesLeft.coerceAtLeast(0),
                            errorMessage = res.errorMessage
                        )
                    )
                }
            }
        }
    }

    fun resendSyriatelOtp() {
        val syr = _uiState.value.pendingSyriatelState ?: return
        _uiState.update { it.copy(pendingSyriatelState = syr.copy(isBusy = true, errorMessage = "")) }
        safeLaunch {
            val body = JSONObject().put("transaction_id", syr.transactionId)
            val res = api.requestJson("/api/app/payments/syriatel/resend-otp/", method = "POST", bodyJson = body)
            if (res.isOk) {
                val remSec = res.json.optInt("remaining_seconds", syr.remainingSeconds).coerceAtLeast(30)
                _uiState.update {
                    it.copy(
                        pendingSyriatelState = syr.copy(
                            isBusy = false,
                            remainingSeconds = remSec,
                            resendNonce = syr.resendNonce + 1,
                            errorMessage = "",
                            infoMessage = res.json.optString("message", "تمت إعادة إرسال رمز التحقق بنجاح.")
                        )
                    )
                }
            } else {
                _uiState.update {
                    it.copy(pendingSyriatelState = syr.copy(isBusy = false, errorMessage = res.errorMessage))
                }
            }
        }
    }

    fun dismissSyriatelSheet() {
        _uiState.update { it.copy(pendingSyriatelState = null) }
    }

    fun redeemRechargeCard(pinCode: String) {
        val clean = DigitNormalizer.toAsciiDigits(pinCode).trim()
        if (clean.length < 6) {
            showToast("يرجى إدخال كود بطاقة شحن رقميات بشكل صحيح.")
            return
        }
        if (!_uiState.value.isAuthenticated) {
            openAuthScreen("login")
            return
        }
        _uiState.update { it.copy(isWalletBusy = true) }
        safeLaunch {
            val res = api.requestJson(
                path = "/api/app/wallet/redeem-card/",
                method = "POST",
                bodyJson = JSONObject().put("code", clean),
                idempotencyKey = api.newIdempotencyKey("card")
            )
            _uiState.update { it.copy(isWalletBusy = false) }
            showToast(if (res.isOk) res.json.optString("message", "تم شحن البطاقة بنجاح!") else res.errorMessage)
            if (res.isOk) refreshWallet()
        }
    }

    fun verifyPendingShamCashOnResume() {
        val depId = _uiState.value.pendingShamCashDepositId
        val ordId = _uiState.value.pendingShamCashOrderId
        if (depId.isBlank() && ordId.isBlank()) return

        safeLaunch {
            repeat(4) { attempt ->
                if (depId.isNotBlank()) {
                    val res = api.requestJson("/api/app/payments/deposit/$depId/status/")
                    if (res.httpCode == 200) {
                        val st = res.json.optString("deposit_status")
                        if (st == "approved" || st == "completed") {
                            _uiState.update { it.copy(pendingShamCashDepositId = "", pendingShamCashOrderId = "") }
                            finishFeedback(true, "تم الدفع عبر شام كاش", "تم التحقق من العملية وتأكيدها بنجاح!", autoDismissMs = 2000L)
                            refreshWallet()
                            refreshOrders()
                            val resolvedOrder = ordId.ifBlank { res.json.optString("order_id") }
                            if (resolvedOrder.isNotBlank()) {
                                _uiState.update { it.copy(showWalletScreen = false, activeTab = BottomNavTab.ORDERS) }
                                openOrderDetail(resolvedOrder)
                            }
                            return@safeLaunch
                        } else if (st == "rejected" || st == "cancelled") {
                            _uiState.update { it.copy(pendingShamCashDepositId = "", pendingShamCashOrderId = "") }
                            finishFeedback(false, "لم يكتمل الدفع", "لم يتم تأكيد عملية الدفع عبر شام كاش.", autoDismissMs = 2400L)
                            return@safeLaunch
                        }
                    }
                } else if (ordId.isNotBlank()) {
                    api.requestJson(
                        path = "/api/app/orders/$ordId/action/",
                        method = "POST",
                        bodyJson = JSONObject().put("action", "sync")
                    )
                    val ordRes = api.requestJson("/api/app/orders/$ordId/")
                    val ordObj = ordRes.json.optJSONObject("order")
                    if (ordRes.httpCode == 200 && ordObj != null) {
                        val isPaid = ordObj.optBoolean("is_paid", false)
                        val ordStatus = ordObj.optString("status")
                        if (isPaid || ordStatus == "completed" || ordStatus == "processing") {
                            _uiState.update { it.copy(pendingShamCashDepositId = "", pendingShamCashOrderId = "") }
                            finishFeedback(true, "تم تأكيد الطلب عبر شام كاش", "سيتم متابعة تجهيز وتوصيل طلبك فوراً.", autoDismissMs = 2000L)
                            refreshWallet()
                            refreshOrders()
                            _uiState.update { it.copy(showWalletScreen = false, activeTab = BottomNavTab.ORDERS) }
                            openOrderDetail(ordId)
                            return@safeLaunch
                        } else if (ordStatus == "cancelled" || ordStatus == "failed") {
                            _uiState.update { it.copy(pendingShamCashDepositId = "", pendingShamCashOrderId = "") }
                            finishFeedback(false, "تم إلغاء العملية", "لم تكتمل عملية الدفع عبر شام كاش.", autoDismissMs = 2400L)
                            return@safeLaunch
                        }
                    }
                }
                if (attempt < 3) delay(2200)
            }
        }
    }

    // ─── Orders & Native Order Detail (Sync, Cancel, Refund Request) ────
    fun refreshOrders() {
        if (!_uiState.value.isAuthenticated) return
        _uiState.update { it.copy(isOrdersLoading = true) }
        safeLaunch {
            val res = api.requestJson("/api/app/orders/")
            _uiState.update {
                it.copy(
                    isOrdersLoading = false,
                    orders = if (res.isOk) api.parseOrdersListJson(res.json) else it.orders
                )
            }
        }
    }

    fun openOrderDetail(orderId: String) {
        _uiState.update { it.copy(isOrderDetailLoading = true) }
        safeLaunch {
            val res = api.requestJson("/api/app/orders/$orderId/")
            val detail = if (res.isOk) api.parseOrderDetailJson(res.json) else null
            _uiState.update {
                it.copy(
                    isOrderDetailLoading = false,
                    selectedOrderDetail = detail
                )
            }
            if (detail == null) {
                showToast(res.errorMessage)
            }
        }
    }

    fun closeOrderDetail() {
        _uiState.update { it.copy(selectedOrderDetail = null) }
    }

    fun performOrderAction(orderId: String, action: String, refundReason: String = "") {
        if (_uiState.value.isOrderActionBusy) return
        _uiState.update { it.copy(isOrderActionBusy = true) }
        safeLaunch {
            val body = JSONObject().put("action", action)
            if (refundReason.isNotBlank()) body.put("reason", refundReason.trim())
            val res = api.requestJson("/api/app/orders/$orderId/action/", method = "POST", bodyJson = body)
            _uiState.update { it.copy(isOrderActionBusy = false) }
            showToast(if (res.isOk) res.json.optString("message", "تم تنفيذ الإجراء بنجاح.") else res.errorMessage)
            if (res.isOk) {
                openOrderDetail(orderId)
                refreshOrders()
                refreshWallet()
            }
        }
    }

    // ─── Native Authentication, Registration, OTP, Forgot PW & Profile ──
    fun openAuthScreen(mode: String = "login") {
        _uiState.update {
            it.copy(
                showAuthScreen = true,
                authMode = mode,
                authErrorMessage = "",
                pendingOtpState = null,
                pendingPasswordResetState = null
            )
        }
    }

    fun closeAuthScreen() {
        _uiState.update {
            it.copy(
                showAuthScreen = false,
                authErrorMessage = "",
                pendingOtpState = null,
                pendingPasswordResetState = null
            )
        }
    }

    fun cancelEmailOtp() {
        _uiState.update { it.copy(pendingOtpState = null, deepLinkOtpCode = "", authErrorMessage = "") }
    }

    fun cancelPasswordResetOtp() {
        _uiState.update { it.copy(pendingPasswordResetState = null, deepLinkOtpCode = "", authErrorMessage = "") }
    }

    fun consumeDeepLinkOtpCode() {
        _uiState.update { it.copy(deepLinkOtpCode = "") }
    }

    fun loginNative(identifier: String, password: String) {
        if (_uiState.value.isAuthBusy) return
        if (identifier.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(authErrorMessage = "يرجى إدخال البريد الإلكتروني أو الهاتف مع كلمة المرور.") }
            return
        }
        _uiState.update { it.copy(isAuthBusy = true, authErrorMessage = "") }
        safeLaunch {
            val body = JSONObject()
                .put("identifier", identifier.trim())
                .put("username", identifier.trim())
                .put("password", password)
            val res = api.requestJson("/api/app/auth/login/", method = "POST", bodyJson = body)
            _uiState.update { it.copy(isAuthBusy = false) }
            if (!res.isOk) {
                _uiState.update { it.copy(authErrorMessage = res.errorMessage) }
                return@safeLaunch
            }
            if (res.json.optBoolean("requires_otp", false)) {
                val msg = res.json.optString("message", "تم إرسال رمز التحقق إلى بريدك الإلكتروني.")
                _uiState.update {
                    it.copy(
                        showAuthScreen = true,
                        authErrorMessage = "",
                        pendingPasswordResetState = null,
                        pendingOtpState = PendingOtpVerificationState(
                            pendingUid = res.json.optString("pending_uid"),
                            email = res.json.optString("email", identifier.trim()),
                            purpose = res.json.optString("purpose", "login").lowercase(),
                            infoMessage = msg
                        )
                    )
                }
            } else if (res.json.optBoolean("is_authenticated", false)) {
                val tok = res.json.optString("app_auth_token")
                if (tok.isNotBlank()) storage.saveAuthToken(tok)
                onAuthenticatedSuccess(res.json.optString("message", "أهلاً بك مجدداً في رقميات! ✨"))
            } else {
                _uiState.update { it.copy(authErrorMessage = res.errorMessage) }
            }
        }
    }

    fun registerNative(
        firstName: String,
        lastName: String,
        email: String,
        phone: String,
        password: String,
        confirmPassword: String,
        phoneCountryCode: String = "SY"
    ) {
        if (_uiState.value.isAuthBusy) return
        val trimFirst = firstName.trim()
        val trimLast = lastName.trim()
        if (trimFirst.length < 2) {
            _uiState.update { it.copy(authErrorMessage = "الاسم الأول إلزامي (حرفان على الأقل).") }
            return
        }
        if (trimLast.length < 2) {
            _uiState.update { it.copy(authErrorMessage = "الاسم الأخير / الكنية إلزامي (حرفان على الأقل).") }
            return
        }
        if (email.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(authErrorMessage = "يرجى إدخال البريد الإلكتروني وكلمة المرور.") }
            return
        }
        val country = com.raqamiyat.app.ui.components.InternationalPhoneHelper.findByCode(phoneCountryCode)
        val phoneRes = com.raqamiyat.app.ui.components.InternationalPhoneHelper.validateAndFormat(
            rawInput = phone,
            country = country,
            required = true
        )
        if (!phoneRes.isValid) {
            _uiState.update { it.copy(authErrorMessage = phoneRes.errorMessage) }
            return
        }
        if (password.length < 8) {
            _uiState.update { it.copy(authErrorMessage = "كلمة المرور يجب أن تتكون من 8 خانات على الأقل لحماية حسابك.") }
            return
        }
        if (password != confirmPassword) {
            _uiState.update { it.copy(authErrorMessage = "تأكيد كلمة المرور غير متطابق.") }
            return
        }
        val cleanPhone = phoneRes.e164
        _uiState.update { it.copy(isAuthBusy = true, authErrorMessage = "") }
        showLoadingFeedback("جاري تجهيز حسابك الجديد...", "إنشاء محفظتك الآمنة وإرسال رمز التفعيل")
        safeLaunch {
            val body = JSONObject().apply {
                put("first_name", trimFirst)
                put("last_name", trimLast)
                put("email", email.trim().lowercase())
                put("phone_country", country.code)
                put("phone", cleanPhone)
                put("password", password)
                put("confirm_password", confirmPassword)
                put("preferred_currency", _uiState.value.preferredCurrency)
            }
            val res = api.requestJson("/api/app/auth/register/", method = "POST", bodyJson = body)
            _uiState.update { it.copy(isAuthBusy = false) }
            if (!res.isOk) {
                finishFeedback(false, "تعذر إنشاء الحساب", res.errorMessage, autoDismissMs = 2200L)
                _uiState.update { it.copy(authErrorMessage = res.errorMessage) }
                return@safeLaunch
            }
            if (res.json.optBoolean("requires_otp", true)) {
                val msg = res.json.optString("message", "تم إرسال رمز التحقق (6 أرقام) إلى بريدك الإلكتروني.")
                finishFeedback(true, "تم إرسال رمز التفعيل", "افحص بريدك الإلكتروني لإكمال التفعيل", autoDismissMs = 1500L)
                _uiState.update {
                    it.copy(
                        showAuthScreen = true,
                        authErrorMessage = "",
                        pendingPasswordResetState = null,
                        pendingOtpState = PendingOtpVerificationState(
                            pendingUid = res.json.optString("pending_uid"),
                            email = res.json.optString("email", email.trim().lowercase()),
                            purpose = res.json.optString("purpose", "registration").lowercase(),
                            infoMessage = msg
                        )
                    )
                }
            } else {
                val tok = res.json.optString("app_auth_token")
                if (tok.isNotBlank()) storage.saveAuthToken(tok)
                finishFeedback(true, "أهلاً بك في رقميات", "تم إنشاء وتفعيل حسابك بنجاح!", autoDismissMs = 1800L)
                onAuthenticatedSuccess(res.json.optString("message", "تم إنشاء حسابك بنجاح! 🎉"))
            }
        }
    }

    fun verifyEmailOtp(code: String) {
        if (_uiState.value.isAuthBusy) return
        val otp = _uiState.value.pendingOtpState ?: return
        val cleanCode = DigitNormalizer.digitsOnly(code.trim(), 6)
        if (cleanCode.length != 6) {
            _uiState.update { it.copy(authErrorMessage = "يرجى إدخال رمز التحقق المكون من 6 أرقام المرسل إلى بريدك الإلكتروني.") }
            return
        }
        val initialIsLogin = otp.purpose.equals("login", ignoreCase = true)
        _uiState.update { it.copy(isAuthBusy = true, authErrorMessage = "") }
        showLoadingFeedback(
            title = if (initialIsLogin) "جاري تأكيد تسجيل دخولك..." else "جاري تفعيل حسابك...",
            subtitle = if (initialIsLogin) "التحقق من الرمز وفتح جلستك الآمنة" else "التحقق من الرمز وتجهيز ملفك الشخصي"
        )
        safeLaunch {
            val body = JSONObject()
                .put("pending_uid", otp.pendingUid)
                .put("email", otp.email)
                .put("purpose", otp.purpose.lowercase())
                .put("action", "verify")
                .put("code", cleanCode)
            val res = api.requestJson("/api/app/auth/verify-otp/", method = "POST", bodyJson = body)
            _uiState.update { it.copy(isAuthBusy = false) }
            if (res.isOk) {
                val tok = res.json.optString("app_auth_token")
                if (tok.isNotBlank()) storage.saveAuthToken(tok)
                val serverPurpose = res.json.optString("purpose", otp.purpose).lowercase()
                val isLoginVerified = serverPurpose == "login"
                val successTitle = if (isLoginVerified) "تم تسجيل الدخول بنجاح!" else "تم تفعيل الحساب بنجاح!"
                val successSub = if (isLoginVerified) "أهلاً بعودتك إلى متجر رقميات — تسوّقاً ممتعاً" else "أهلاً بك في متجر رقميات — حسابك جاهز للتسوق"
                val defaultToast = if (isLoginVerified) "تم تسجيل الدخول بنجاح! ✨" else "تم تفعيل حسابك بنجاح! 🎉"
                finishFeedback(true, successTitle, successSub, autoDismissMs = 1900L)
                onAuthenticatedSuccess(res.json.optString("message", defaultToast))
            } else {
                finishFeedback(false, "رمز التحقق غير صحيح", res.errorMessage, autoDismissMs = 2200L)
                _uiState.update { it.copy(authErrorMessage = res.errorMessage) }
            }
        }
    }

    fun resendEmailOtp() {
        val otp = _uiState.value.pendingOtpState ?: return
        _uiState.update { it.copy(isAuthBusy = true) }
        safeLaunch {
            val body = JSONObject()
                .put("pending_uid", otp.pendingUid)
                .put("email", otp.email)
                .put("purpose", otp.purpose.lowercase())
                .put("action", "resend")
            val res = api.requestJson("/api/app/auth/verify-otp/", method = "POST", bodyJson = body)
            _uiState.update { it.copy(isAuthBusy = false) }
            if (res.isOk) {
                val msg = res.json.optString("message", "تمت إعادة إرسال رمز التحقق إلى بريدك الإلكتروني.")
                _uiState.update {
                    it.copy(pendingOtpState = it.pendingOtpState?.copy(infoMessage = msg))
                }
                showToast(msg)
            } else {
                showToast(res.errorMessage)
            }
        }
    }

    fun requestPasswordReset(email: String) {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            showToast("يرجى إدخال البريد الإلكتروني المسجل بشكل صحيح.")
            return
        }
        _uiState.update { it.copy(isAuthBusy = true) }
        safeLaunch {
            val res = api.requestJson(
                "/api/app/auth/forgot-password/",
                method = "POST",
                bodyJson = JSONObject().put("email", cleanEmail)
            )
            _uiState.update { it.copy(isAuthBusy = false) }
            if (!res.isOk) {
                showToast(res.errorMessage)
                return@safeLaunch
            }
            val msg = res.json.optString("message", "تم إرسال رمز استعادة كلمة المرور إلى بريدك الإلكتروني.")
            if (res.json.optBoolean("requires_reset_otp", true)) {
                _uiState.update {
                    it.copy(
                        showAuthScreen = true,
                        pendingOtpState = null,
                        pendingPasswordResetState = PendingPasswordResetState(
                            pendingUid = res.json.optString("pending_uid"),
                            email = res.json.optString("email", cleanEmail),
                            infoMessage = msg
                        )
                    )
                }
                showToast(msg)
            } else {
                showToast(msg)
                _uiState.update { it.copy(authMode = "login") }
            }
        }
    }

    fun confirmPasswordReset(code: String, newPw: String, confirmPw: String) {
        val rst = _uiState.value.pendingPasswordResetState ?: return
        val cleanCode = DigitNormalizer.digitsOnly(code.trim(), 6)
        if (cleanCode.length != 6) {
            showToast("يرجى إدخال رمز الاستعادة المكون من 6 أرقام المرسل لبريدك.")
            return
        }
        if (newPw.length < 8) {
            showToast("كلمة المرور الجديدة يجب أن تتكون من 8 خانات على الأقل.")
            return
        }
        if (newPw != confirmPw) {
            showToast("تأكيد كلمة المرور الجديدة غير متطابق.")
            return
        }
        _uiState.update { it.copy(isAuthBusy = true) }
        safeLaunch {
            val body = JSONObject()
                .put("pending_uid", rst.pendingUid)
                .put("email", rst.email)
                .put("action", "reset")
                .put("code", cleanCode)
                .put("new_password", newPw)
                .put("confirm_password", confirmPw)
            val res = api.requestJson("/api/app/auth/reset-password/", method = "POST", bodyJson = body)
            _uiState.update { it.copy(isAuthBusy = false) }
            if (res.isOk) {
                val tok = res.json.optString("app_auth_token")
                if (tok.isNotBlank()) storage.saveAuthToken(tok)
                onAuthenticatedSuccess(res.json.optString("message", "تم تعيين كلمة المرور الجديدة وتسجيل دخولك بنجاح! 🎉"))
            } else {
                showToast(res.errorMessage)
            }
        }
    }

    fun resendPasswordResetOtp() {
        val rst = _uiState.value.pendingPasswordResetState ?: return
        _uiState.update { it.copy(isAuthBusy = true) }
        safeLaunch {
            val body = JSONObject()
                .put("pending_uid", rst.pendingUid)
                .put("email", rst.email)
                .put("action", "resend")
            val res = api.requestJson("/api/app/auth/reset-password/", method = "POST", bodyJson = body)
            _uiState.update { it.copy(isAuthBusy = false) }
            if (res.isOk) {
                val msg = res.json.optString("message", "تمت إعادة إرسال رمز الاستعادة إلى بريدك الإلكتروني.")
                _uiState.update {
                    it.copy(pendingPasswordResetState = it.pendingPasswordResetState?.copy(infoMessage = msg))
                }
                showToast(msg)
            } else {
                showToast(res.errorMessage)
            }
        }
    }

    private var pendingGoogleSso: Boolean = false

    fun launchGoogleLogin() {
        val appTid = java.util.UUID.randomUUID().toString()
        pendingGoogleSso = true
        storage.savePendingGoogleTid(appTid)
        _effects.tryEmit(
            UiEffect.LaunchGoogleSso("${RaqamiyatApiService.BASE_URL}/auth/app-sso-handoff/?start=google&app_tid=$appTid")
        )
    }

    fun checkPendingGoogleSsoOnResume() {
        val savedTid = storage.getPendingGoogleTid()
        if ((!pendingGoogleSso && savedTid.isBlank()) || _uiState.value.isAuthenticated) return
        safeLaunch {
            repeat(4) { attempt ->
                val encodedTid = if (savedTid.isNotBlank()) {
                    java.net.URLEncoder.encode(savedTid, "UTF-8")
                } else {
                    ""
                }
                val path = if (encodedTid.isNotBlank()) {
                    "/api/app/session/?app_tid=$encodedTid&app_poll=1"
                } else {
                    "/api/app/session/?app_poll=1"
                }
                val res = api.requestJson(path)
                if (res.httpCode == 200 && res.json.optBoolean("is_authenticated", false)) {
                    val tok = res.json.optString("app_auth_token")
                    if (tok.isNotBlank()) storage.saveAuthToken(tok)
                    pendingGoogleSso = false
                    storage.clearPendingGoogleTid()
                    onAuthenticatedSuccess("تم تسجيل الدخول عبر حساب Google بنجاح! ✨")
                    return@safeLaunch
                }
                if (attempt < 3) delay(900)
            }
        }
    }

    private fun onAuthenticatedSuccess(welcomeMsg: String) {
        pendingGoogleSso = false
        storage.clearPendingGoogleTid()
        storage.setOnboardingCompleted(true)
        _uiState.update {
            it.copy(
                isAuthenticated = true,
                showOnboarding = false,
                showAuthScreen = false,
                pendingOtpState = null,
                pendingPasswordResetState = null
            )
        }
        showToast(welcomeMsg)
        refreshSessionAndProfile()
        refreshWallet()
        refreshOrders()
        refreshNotifications()
    }

    fun updatePersonalProfile(
        firstName: String,
        lastName: String,
        phone: String,
        phoneCountryCode: String = "SY"
    ) {
        val trimFirst = firstName.trim()
        val trimLast = lastName.trim()
        if (trimFirst.length < 2 || trimLast.length < 2) {
            showToast("الاسم الأول والاسم الأخير (الكنية) إلزاميان.")
            return
        }
        val country = com.raqamiyat.app.ui.components.InternationalPhoneHelper.findByCode(phoneCountryCode)
        val phoneRes = com.raqamiyat.app.ui.components.InternationalPhoneHelper.validateAndFormat(
            rawInput = phone,
            country = country,
            required = false
        )
        if (!phoneRes.isValid) {
            showToast(phoneRes.errorMessage)
            return
        }
        _uiState.update { it.copy(isAuthBusy = true) }
        safeLaunch {
            val body = JSONObject()
                .put("first_name", trimFirst)
                .put("last_name", trimLast)
                .put("phone_country", country.code)
                .put("phone", phoneRes.e164)
            val res = api.requestJson("/api/app/profile/", method = "POST", bodyJson = body)
            _uiState.update { it.copy(isAuthBusy = false, showEditProfileDialog = false) }
            if (res.isOk) {
                val prof = api.parseProfileJson(res.json)
                _uiState.update { it.copy(userProfile = prof) }
                showToast("تم حفظ بيانات ملفك الشخصي بنجاح ✅")
            } else {
                showToast(res.errorMessage)
            }
        }
    }

    fun changePasswordNative(currentPw: String, newPw: String, confirmPw: String) {
        if (newPw.length < 8) {
            showToast("كلمة المرور الجديدة يجب أن تكون 8 خانات على الأقل.")
            return
        }
        if (newPw != confirmPw) {
            showToast("تأكيد كلمة المرور غير متطابق.")
            return
        }
        _uiState.update { it.copy(isAuthBusy = true) }
        safeLaunch {
            val body = JSONObject()
                .put("current_password", currentPw)
                .put("new_password", newPw)
                .put("confirm_password", confirmPw)
            val res = api.requestJson("/api/app/profile/change-password/", method = "POST", bodyJson = body)
            _uiState.update { it.copy(isAuthBusy = false, showChangePasswordDialog = if (res.isOk) false else true) }
            showToast(if (res.isOk) res.json.optString("message", "تم تغيير كلمة المرور بنجاح!") else res.errorMessage)
        }
    }

    fun logoutNative() {
        safeLaunch {
            api.requestJson("/api/app/auth/logout/", method = "POST", bodyJson = JSONObject())
            try {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
            } catch (_: Exception) {
            }
            storage.clearSession()
            _uiState.update {
                it.copy(
                    isAuthenticated = false,
                    userProfile = UserProfileModel(),
                    orders = emptyList(),
                    selectedOrderDetail = null,
                    walletState = it.walletState.copy(isAuthenticated = false, balanceUsd = 0.0, balanceSyp = 0.0)
                )
            }
            showToast("تم تسجيل الخروج بنجاح.")
        }
    }

    fun setEditProfileDialog(open: Boolean) {
        _uiState.update { it.copy(showEditProfileDialog = open) }
    }

    fun setChangePasswordDialog(open: Boolean) {
        _uiState.update { it.copy(showChangePasswordDialog = open) }
    }

    fun setNotificationsScreen(open: Boolean) {
        _uiState.update { it.copy(showNotificationsScreen = open) }
        if (open) {
            refreshNotifications()
            markNotificationsRead()
        }
    }

    fun openNotificationTarget(notif: AppNotificationModel) {
        val url = notif.actionUrl.trim()
        _uiState.update { it.copy(showNotificationsScreen = false) }
        when {
            url.contains("/orders/") -> {
                val uuidRegex = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
                val match = uuidRegex.find(url)?.value
                selectTab(BottomNavTab.ORDERS)
                if (match != null) openOrderDetail(match)
            }
            url.contains("/wallet") || url.contains("/deposits") -> openWalletScreen(true)
            url.contains("/catalog/") -> {
                val slug = url.substringAfter("/catalog/").trim('/').substringBefore('/')
                if (slug.isNotBlank()) openProductById(slug)
            }
        }
    }

    fun setLegalDoc(docType: String?) {
        _uiState.update { it.copy(activeLegalDoc = docType) }
        if (docType != null) {
            fetchLegalPages()
        }
    }

    fun openSupportChat() {
        _uiState.update { it.copy(showSupportChat = true, activeLegalDoc = null) }
        refreshSupportChat(silent = false)
    }

    fun closeSupportChat() {
        _uiState.update { it.copy(showSupportChat = false) }
    }

    fun refreshSupportChat(silent: Boolean = false) {
        if (!silent) _uiState.update { it.copy(isSupportChatBusy = true) }
        safeLaunch {
            val res = api.requestJson("/api/app/support/chat/")
            if (!silent) _uiState.update { it.copy(isSupportChatBusy = false) }
            if (res.httpCode == 200) {
                val arr = res.json.optJSONArray("messages") ?: JSONArray()
                val msgs = buildList {
                    for (i in 0 until arr.length()) {
                        val m = arr.optJSONObject(i) ?: continue
                        add(
                            SupportChatMessageModel(
                                id = m.optString("id", "m_$i"),
                                text = m.optString("text"),
                                isStaff = m.optBoolean("is_staff", false),
                                senderName = m.optString("sender_name"),
                                createdAt = m.optString("created_at")
                            )
                        )
                    }
                }
                _uiState.update { it.copy(supportMessages = msgs) }
            }
        }
    }

    fun sendSupportMessage(text: String) {
        val clean = text.trim()
        if (clean.isBlank() || _uiState.value.isSupportChatBusy) return
        if (!_uiState.value.isAuthenticated) {
            showToast("يرجى تسجيل الدخول أولاً لبدء الدردشة المباشرة مع الدعم.")
            openAuthScreen("login")
            return
        }
        _uiState.update { it.copy(isSupportChatBusy = true) }
        safeLaunch {
            val res = api.requestJson(
                path = "/api/app/support/chat/",
                method = "POST",
                bodyJson = JSONObject().put("text", clean)
            )
            _uiState.update { it.copy(isSupportChatBusy = false) }
            if (res.isOk) {
                val arr = res.json.optJSONArray("messages") ?: JSONArray()
                val msgs = buildList {
                    for (i in 0 until arr.length()) {
                        val m = arr.optJSONObject(i) ?: continue
                        add(
                            SupportChatMessageModel(
                                id = m.optString("id", "m_$i"),
                                text = m.optString("text"),
                                isStaff = m.optBoolean("is_staff", false),
                                senderName = m.optString("sender_name"),
                                createdAt = m.optString("created_at")
                            )
                        )
                    }
                }
                _uiState.update { it.copy(supportMessages = msgs) }
            } else {
                showToast(res.errorMessage)
            }
        }
    }

    fun openFallbackWebPage(url: String, title: String) {
        _uiState.update { it.copy(fallbackWebUrl = url, fallbackWebTitle = title) }
    }

    fun closeFallbackWebPage() {
        _uiState.update { it.copy(fallbackWebUrl = null, fallbackWebTitle = "") }
        refreshWallet()
        refreshOrders()
    }

    fun copyToClipboard(label: String, text: String) {
        _effects.tryEmit(UiEffect.CopyText(label, text))
        showToast("تم نسخ $label إلى الحافظة 📋")
    }

    fun launchAdminCameraStudio() {
        _effects.tryEmit(UiEffect.LaunchAdminCameraStudio)
    }

    fun openAdminControlPanel() {
        openFallbackWebPage("${RaqamiyatApiService.BASE_URL}/control/", "لوحة تحكم الإدارة")
    }

    // ─── Deep Link & App Link Router ────────────────────────────────────
    fun handleIncomingDeepLink(rawUri: String) {
        if (rawUri.isBlank()) return
        when {
            rawUri.startsWith("raqamiyat://auth") -> {
                pendingGoogleSso = false
                storage.clearPendingGoogleTid()
                val tokenParam = android.net.Uri.parse(rawUri).getQueryParameter("token")
                if (!tokenParam.isNullOrBlank()) {
                    safeLaunch {
                        val encTok = java.net.URLEncoder.encode(tokenParam, "UTF-8")
                        val exchRes = api.requestJson("/auth/app-sso-exchange/?token=$encTok&format=json")
                        val tok1 = exchRes.json.optString("app_auth_token")
                        if (tok1.isNotBlank()) {
                            storage.saveAuthToken(tok1)
                        } else {
                            val sessRes = api.requestJson("/api/app/session/?token=$encTok")
                            val tok2 = sessRes.json.optString("app_auth_token")
                            if (tok2.isNotBlank()) storage.saveAuthToken(tok2)
                        }
                        onAuthenticatedSuccess("تم تسجيل الدخول عبر حساب Google بنجاح! ✨")
                    }
                } else {
                    checkPendingGoogleSsoOnResume()
                }
            }
            rawUri.contains("/payments/shamcash/redirect") ||
                rawUri.contains("/payments/status") ||
                rawUri.contains("/dashboard/deposits") ||
                rawUri.contains("/dashboard/wallet") -> {
                verifyPendingShamCashOnResume()
                refreshWallet()
                refreshOrders()
                showToast("جاري التحقق من حالة عملية الدفع...")
            }
            rawUri.contains("/catalog/") -> {
                val idPart = rawUri.substringAfter("/catalog/").trim('/').substringBefore('?').substringBefore('/')
                if (idPart.isNotBlank()) openProductById(idPart)
            }
            rawUri.contains("/dashboard/orders/") -> {
                val idPart = rawUri.substringAfter("/dashboard/orders/").trim('/').substringBefore('/')
                selectTab(BottomNavTab.ORDERS)
                if (idPart.length >= 32) openOrderDetail(idPart)
            }
            rawUri.startsWith("raqamiyat://otp") -> {
                val codeParam = DigitNormalizer.digitsOnly(
                    android.net.Uri.parse(rawUri).getQueryParameter("code").orEmpty(),
                    6
                )
                if (codeParam.length == 6) {
                    _uiState.update { it.copy(deepLinkOtpCode = codeParam) }
                    showToast("تم تعبئة رمز التحقق تلقائياً ✓")
                }
            }
            rawUri.startsWith("raqamiyat://wallet") -> openWalletScreen(true)
            rawUri.startsWith("raqamiyat://order") -> {
                val oid = android.net.Uri.parse(rawUri).getQueryParameter("id").orEmpty()
                selectTab(BottomNavTab.ORDERS)
                if (oid.isNotBlank()) openOrderDetail(oid)
            }
            rawUri.startsWith("raqamiyat://product") -> {
                val pid = android.net.Uri.parse(rawUri).getQueryParameter("id").orEmpty()
                if (pid.isNotBlank()) openProductById(pid)
            }
        }
    }
}
