package com.raqamiyat.app.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.raqamiyat.app.RaqamiyatLocalStore
import com.raqamiyat.app.model.CartEntry
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * AES256-GCM Encrypted Session, One-Time Onboarding, Favorites, Cart & Offline Cache Manager.
 * Dual-persists non-sensitive one-time flags (like onboarding completion) in plain preferences
 * as well so Keystore resets or Android cloud backup restores never cause onboarding loops.
 */
class SecureSessionStorage(context: Context) {

    private val appContext = context.applicationContext
    private val legacyStore = RaqamiyatLocalStore(appContext)
    private val plainPrefs: SharedPreferences =
        appContext.getSharedPreferences("raqamiyat_app_prefs", Context.MODE_PRIVATE)

    private val securePrefs: SharedPreferences by lazy {
        try {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                "raqamiyat_secure_vault_v4",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Throwable) {
            appContext.getSharedPreferences("raqamiyat_fallback_prefs_v4", Context.MODE_PRIVATE)
        }
    }

    /**
     * Returns true if onboarding was ever completed OR if the user already has a valid auth token.
     * Checked across both plainPrefs and securePrefs so it strictly shows ONLY ONCE per install.
     */
    fun hasCompletedOnboarding(): Boolean {
        if (plainPrefs.getBoolean(KEY_ONBOARDING_DONE, false)) return true
        val encDone = try {
            securePrefs.getBoolean(KEY_ONBOARDING_DONE, false)
        } catch (_: Throwable) {
            false
        }
        if (encDone) {
            plainPrefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
            return true
        }
        if (getAuthToken().isNotBlank()) {
            setOnboardingCompleted(true)
            return true
        }
        return false
    }

    fun setOnboardingCompleted(done: Boolean = true) {
        try {
            plainPrefs.edit().putBoolean(KEY_ONBOARDING_DONE, done).commit()
        } catch (_: Throwable) {
            plainPrefs.edit().putBoolean(KEY_ONBOARDING_DONE, done).apply()
        }
        try {
            securePrefs.edit().putBoolean(KEY_ONBOARDING_DONE, done).apply()
        } catch (_: Throwable) {
        }
    }

    fun getAuthToken(): String {
        val enc = try {
            securePrefs.getString(KEY_AUTH_TOKEN, "")?.trim().orEmpty()
        } catch (_: Throwable) {
            ""
        }
        if (enc.isNotEmpty()) return enc
        val legacy = legacyStore.appAuthToken?.trim().orEmpty()
        if (legacy.isNotEmpty()) {
            saveAuthToken(legacy)
        }
        return legacy
    }

    fun saveAuthToken(token: String) {
        val clean = token.trim()
        try {
            securePrefs.edit().putString(KEY_AUTH_TOKEN, clean).apply()
        } catch (_: Throwable) {
        }
        legacyStore.saveAppAuthToken(clean)
    }

    fun clearSession() {
        try {
            securePrefs.edit()
                .remove(KEY_AUTH_TOKEN)
                .remove(KEY_CACHED_NAME)
                .remove(KEY_CACHED_EMAIL)
                .remove(KEY_PENDING_GOOGLE_TID)
                .putFloat(KEY_CACHED_BAL_USD, 0f)
                .apply()
        } catch (_: Throwable) {
        }
        plainPrefs.edit().remove(KEY_PENDING_GOOGLE_TID).apply()
        legacyStore.saveAppAuthToken("")
    }

    fun savePendingGoogleTid(tid: String) {
        val clean = tid.trim()
        plainPrefs.edit().putString(KEY_PENDING_GOOGLE_TID, clean).apply()
        try {
            securePrefs.edit().putString(KEY_PENDING_GOOGLE_TID, clean).apply()
        } catch (_: Throwable) {
        }
    }

    fun getPendingGoogleTid(): String {
        val p = plainPrefs.getString(KEY_PENDING_GOOGLE_TID, "")?.trim().orEmpty()
        if (p.isNotEmpty()) return p
        return try {
            securePrefs.getString(KEY_PENDING_GOOGLE_TID, "")?.trim().orEmpty()
        } catch (_: Throwable) {
            ""
        }
    }

    fun clearPendingGoogleTid() {
        plainPrefs.edit().remove(KEY_PENDING_GOOGLE_TID).apply()
        try {
            securePrefs.edit().remove(KEY_PENDING_GOOGLE_TID).apply()
        } catch (_: Throwable) {
        }
    }

    fun getThemeMode(): String {
        return plainPrefs.getString(KEY_THEME_MODE, "dark")?.trim().orEmpty().ifBlank { "dark" }
    }

    fun setThemeMode(mode: String) {
        val clean = if (mode.equals("light", ignoreCase = true)) "light" else "dark"
        plainPrefs.edit().putString(KEY_THEME_MODE, clean).apply()
    }

    fun getPreferredCurrency(): String {
        return "SYP"
    }

    fun setPreferredCurrency(currency: String) {
        val clean = "SYP"
        try {
            securePrefs.edit().putString(KEY_CURRENCY, clean).apply()
        } catch (_: Throwable) {
        }
        legacyStore.preferredCurrency = clean
    }

    fun getSypRate(): Double {
        val r = try {
            securePrefs.getFloat(KEY_SYP_RATE, 15000f).toDouble()
        } catch (_: Throwable) {
            legacyStore.sypRate
        }
        return if (r > 10.0) r else 15000.0
    }

    fun setSypRate(rate: Double) {
        if (rate > 10.0) {
            try {
                securePrefs.edit().putFloat(KEY_SYP_RATE, rate.toFloat()).apply()
            } catch (_: Throwable) {
            }
            legacyStore.sypRate = rate
        }
    }

    fun saveQuickUserSnapshot(name: String, email: String, balanceUsd: Double) {
        try {
            securePrefs.edit()
                .putString(KEY_CACHED_NAME, name)
                .putString(KEY_CACHED_EMAIL, email)
                .putFloat(KEY_CACHED_BAL_USD, balanceUsd.toFloat())
                .apply()
        } catch (_: Throwable) {
        }
    }

    fun getCachedUserName(): String = try {
        securePrefs.getString(KEY_CACHED_NAME, "").orEmpty()
    } catch (_: Throwable) {
        ""
    }

    fun getCachedUserEmail(): String = try {
        securePrefs.getString(KEY_CACHED_EMAIL, "").orEmpty()
    } catch (_: Throwable) {
        ""
    }

    fun getCachedBalanceUsd(): Double = try {
        securePrefs.getFloat(KEY_CACHED_BAL_USD, 0f).toDouble()
    } catch (_: Throwable) {
        0.0
    }

    fun getFavoriteIds(): Set<String> = try {
        securePrefs.getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet()
    } catch (_: Throwable) {
        emptySet()
    }

    fun saveFavoriteIds(ids: Set<String>) {
        try {
            securePrefs.edit().putStringSet(KEY_FAVORITES, HashSet(ids)).apply()
        } catch (_: Throwable) {
        }
    }

    fun getCartEntries(): List<CartEntry> {
        val raw = try {
            securePrefs.getString(KEY_CART_JSON, "[]") ?: "[]"
        } catch (_: Throwable) {
            "[]"
        }
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        CartEntry(
                            productId = o.optString("productId"),
                            productName = o.optString("productName"),
                            variantId = o.optString("variantId", "default"),
                            variantName = o.optString("variantName"),
                            imageUrl = o.optString("imageUrl"),
                            unitPriceUsd = o.optDouble("unitPriceUsd", 0.0),
                            quantity = o.optInt("quantity", 1).coerceAtLeast(1),
                            customInput = o.optString("customInput", "")
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun saveCartEntries(items: List<CartEntry>) {
        try {
            val arr = JSONArray()
            for (it in items) {
                arr.put(
                    JSONObject().apply {
                        put("productId", it.productId)
                        put("productName", it.productName)
                        put("variantId", it.variantId)
                        put("variantName", it.variantName)
                        put("imageUrl", it.imageUrl)
                        put("unitPriceUsd", it.unitPriceUsd)
                        put("quantity", it.quantity)
                        put("customInput", it.customInput)
                    }
                )
            }
            securePrefs.edit().putString(KEY_CART_JSON, arr.toString()).apply()
        } catch (_: Throwable) {
        }
    }

    fun saveCacheJson(filename: String, content: String) {
        try {
            File(appContext.filesDir, filename).writeText(content, Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }

    fun readCacheJson(filename: String): String {
        return try {
            val f = File(appContext.filesDir, filename)
            if (f.exists()) f.readText(Charsets.UTF_8) else ""
        } catch (_: Throwable) {
            ""
        }
    }

    private fun getRecentPhones(key: String): List<String> {
        return try {
            val raw = plainPrefs.getString(key, "[]") ?: "[]"
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val p = arr.optString(i).trim()
                    if (p.length == 10 && p !in this) add(p)
                }
            }.take(3)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun addRecentPhone(key: String, phone10: String) {
        val clean = phone10.trim()
        if (clean.length != 10) return
        val updated = (listOf(clean) + getRecentPhones(key)).distinct().take(3)
        val arr = JSONArray()
        updated.forEach { arr.put(it) }
        plainPrefs.edit().putString(key, arr.toString()).apply()
    }

    fun getRecentMtnPhones(): List<String> = getRecentPhones(KEY_RECENT_MTN_PHONES)
    fun addRecentMtnPhone(phone10: String) = addRecentPhone(KEY_RECENT_MTN_PHONES, phone10)
    fun getRecentSyriatelPhones(): List<String> = getRecentPhones(KEY_RECENT_SYRIATEL_PHONES)
    fun addRecentSyriatelPhone(phone10: String) = addRecentPhone(KEY_RECENT_SYRIATEL_PHONES, phone10)

    fun saveDeliveryPreferences(d: com.raqamiyat.app.model.DeliveryAddressInput) {
        try {
            val obj = JSONObject().apply {
                put("governorateCode", d.governorateCode)
                put("governorateName", d.governorateName)
                put("area", d.area)
                put("isManualArea", d.isManualArea)
                put("recipientName", d.recipientName)
                put("delegateName", d.delegateName)
                put("recipientPhone", d.recipientPhone)
                put("altPhone", d.altPhone)
                put("street", d.street)
                put("building", d.building)
                put("floor", d.floor)
                put("notes", d.notes)
                d.latitude?.let { put("latitude", it) }
                d.longitude?.let { put("longitude", it) }
                put("googleMapsUrl", d.googleMapsUrl)
            }
            plainPrefs.edit().putString(KEY_SAVED_DELIVERY_JSON, obj.toString()).apply()
        } catch (_: Throwable) {
        }
    }

    fun getDeliveryPreferences(): com.raqamiyat.app.model.DeliveryAddressInput? {
        return try {
            val raw = plainPrefs.getString(KEY_SAVED_DELIVERY_JSON, "")?.trim().orEmpty()
            if (raw.isEmpty()) return null
            val o = JSONObject(raw)
            val lat = if (o.has("latitude") && !o.isNull("latitude")) o.optDouble("latitude") else null
            val lng = if (o.has("longitude") && !o.isNull("longitude")) o.optDouble("longitude") else null
            com.raqamiyat.app.model.DeliveryAddressInput(
                governorateCode = o.optString("governorateCode", "aleppo").ifBlank { "aleppo" },
                governorateName = o.optString("governorateName", "حلب").ifBlank { "حلب" },
                area = o.optString("area", ""),
                isManualArea = o.optBoolean("isManualArea", false),
                recipientName = o.optString("recipientName", ""),
                delegateName = o.optString("delegateName", ""),
                recipientPhone = o.optString("recipientPhone", ""),
                altPhone = o.optString("altPhone", ""),
                street = o.optString("street", ""),
                building = o.optString("building", ""),
                floor = o.optString("floor", ""),
                notes = o.optString("notes", ""),
                latitude = lat,
                longitude = lng,
                googleMapsUrl = o.optString("googleMapsUrl", "")
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun savePreferredCheckoutPayment(method: String) {
        val clean = method.trim().ifBlank { "wallet" }
        plainPrefs.edit().putString(KEY_SAVED_PAYMENT_METHOD, clean).apply()
    }

    fun getPreferredCheckoutPayment(): String =
        plainPrefs.getString(KEY_SAVED_PAYMENT_METHOD, "wallet")?.trim().orEmpty().ifBlank { "wallet" }

    companion object {
        private const val KEY_ONBOARDING_DONE = "onboarding_completed_v4"
        private const val KEY_AUTH_TOKEN = "app_auth_token_enc"
        private const val KEY_PENDING_GOOGLE_TID = "pending_google_sso_tid"
        private const val KEY_THEME_MODE = "app_theme_mode_v1"
        private const val KEY_CURRENCY = "preferred_currency"
        private const val KEY_SYP_RATE = "syp_exchange_rate"
        private const val KEY_FAVORITES = "favorite_product_ids"
        private const val KEY_CART_JSON = "native_cart_v4"
        private const val KEY_CACHED_NAME = "cached_user_name"
        private const val KEY_CACHED_EMAIL = "cached_user_email"
        private const val KEY_CACHED_BAL_USD = "cached_bal_usd"
        private const val KEY_RECENT_MTN_PHONES = "recent_mtn_phones_v1"
        private const val KEY_RECENT_SYRIATEL_PHONES = "recent_syriatel_phones_v1"
        private const val KEY_SAVED_DELIVERY_JSON = "saved_delivery_prefs_v1"
        private const val KEY_SAVED_PAYMENT_METHOD = "saved_checkout_payment_v1"
    }
}
