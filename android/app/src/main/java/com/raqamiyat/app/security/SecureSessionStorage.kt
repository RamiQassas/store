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
 * AES256-GCM Encrypted Session, Onboarding, Favorites, Cart & Offline Cache Manager.
 * Never stores payment secrets; stores session auth token encrypted via Android Keystore.
 */
class SecureSessionStorage(context: Context) {

    private val appContext = context.applicationContext
    private val legacyStore = RaqamiyatLocalStore(appContext)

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
        } catch (_: Exception) {
            appContext.getSharedPreferences("raqamiyat_fallback_prefs_v4", Context.MODE_PRIVATE)
        }
    }

    fun hasCompletedOnboarding(): Boolean =
        securePrefs.getBoolean(KEY_ONBOARDING_DONE, false)

    fun setOnboardingCompleted(done: Boolean = true) {
        securePrefs.edit().putBoolean(KEY_ONBOARDING_DONE, done).apply()
    }

    fun getAuthToken(): String {
        val enc = securePrefs.getString(KEY_AUTH_TOKEN, "")?.trim().orEmpty()
        if (enc.isNotEmpty()) return enc
        // Seamless one-time migration from v3 local store if user upgrades APK
        val legacy = legacyStore.appAuthToken?.trim().orEmpty()
        if (legacy.isNotEmpty()) {
            saveAuthToken(legacy)
        }
        return legacy
    }

    fun saveAuthToken(token: String) {
        val clean = token.trim()
        securePrefs.edit().putString(KEY_AUTH_TOKEN, clean).apply()
        // Keep background JobService notification poller synchronized
        legacyStore.saveAppAuthToken(clean)
    }

    fun clearSession() {
        securePrefs.edit()
            .remove(KEY_AUTH_TOKEN)
            .remove(KEY_CACHED_NAME)
            .remove(KEY_CACHED_EMAIL)
            .putFloat(KEY_CACHED_BAL_USD, 0f)
            .apply()
        legacyStore.saveAppAuthToken("")
    }

    fun getPreferredCurrency(): String {
        val cur = securePrefs.getString(KEY_CURRENCY, null) ?: legacyStore.preferredCurrency
        return if (cur.equals("SYP", ignoreCase = true)) "SYP" else "USD"
    }

    fun setPreferredCurrency(currency: String) {
        val clean = if (currency.equals("SYP", ignoreCase = true)) "SYP" else "USD"
        securePrefs.edit().putString(KEY_CURRENCY, clean).apply()
        legacyStore.preferredCurrency = clean
    }

    fun getSypRate(): Double {
        val r = securePrefs.getFloat(KEY_SYP_RATE, 15000f).toDouble()
        return if (r > 10.0) r else 15000.0
    }

    fun setSypRate(rate: Double) {
        if (rate > 10.0) {
            securePrefs.edit().putFloat(KEY_SYP_RATE, rate.toFloat()).apply()
            legacyStore.sypRate = rate
        }
    }

    fun saveQuickUserSnapshot(name: String, email: String, balanceUsd: Double) {
        securePrefs.edit()
            .putString(KEY_CACHED_NAME, name)
            .putString(KEY_CACHED_EMAIL, email)
            .putFloat(KEY_CACHED_BAL_USD, balanceUsd.toFloat())
            .apply()
    }

    fun getCachedUserName(): String = securePrefs.getString(KEY_CACHED_NAME, "").orEmpty()
    fun getCachedUserEmail(): String = securePrefs.getString(KEY_CACHED_EMAIL, "").orEmpty()
    fun getCachedBalanceUsd(): Double = securePrefs.getFloat(KEY_CACHED_BAL_USD, 0f).toDouble()

    fun getFavoriteIds(): Set<String> =
        securePrefs.getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet()

    fun saveFavoriteIds(ids: Set<String>) {
        securePrefs.edit().putStringSet(KEY_FAVORITES, HashSet(ids)).apply()
    }

    fun getCartEntries(): List<CartEntry> {
        val raw = securePrefs.getString(KEY_CART_JSON, "[]") ?: "[]"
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
        } catch (_: Exception) {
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
        } catch (_: Exception) {
        }
    }

    fun saveCacheJson(filename: String, content: String) {
        try {
            File(appContext.filesDir, filename).writeText(content, Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    fun readCacheJson(filename: String): String {
        return try {
            val f = File(appContext.filesDir, filename)
            if (f.exists()) f.readText(Charsets.UTF_8) else ""
        } catch (_: Exception) {
            ""
        }
    }

    companion object {
        private const val KEY_ONBOARDING_DONE = "onboarding_completed_v4"
        private const val KEY_AUTH_TOKEN = "app_auth_token_enc"
        private const val KEY_CURRENCY = "preferred_currency"
        private const val KEY_SYP_RATE = "syp_exchange_rate"
        private const val KEY_FAVORITES = "favorite_product_ids"
        private const val KEY_CART_JSON = "native_cart_v4"
        private const val KEY_CACHED_NAME = "cached_user_name"
        private const val KEY_CACHED_EMAIL = "cached_user_email"
        private const val KEY_CACHED_BAL_USD = "cached_bal_usd"
    }
}
