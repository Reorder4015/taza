package kz.halalcheck.data

import android.content.Context
import android.content.res.Configuration
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kz.halalcheck.ai.AiModel
import kz.halalcheck.ai.Provider
import kz.halalcheck.ai.WebSearch

/** The models a provider offers, the recommended one first. [loadedAt] is in milliseconds, 0 for the list that came with the app. */
@Serializable
data class Offer(val models: List<AiModel>, val loadedAt: Long)

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val vault = KeyVault(context)

    var language: Language
        get() = Language.of(prefs.getString("language", null))
            ?: Language.of(Locale.getDefault().language) ?: Language.EN
        set(value) = prefs.edit { putString("language", value.tag) }

    var madhab: Madhab
        get() = prefs.getString("madhab", null)?.let { saved -> Madhab.entries.firstOrNull { it.name == saved } } ?: Madhab.HANAFI
        set(value) = prefs.edit { putString("madhab", value.name) }

    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(value) = prefs.edit { putBoolean("onboarded", value) }

    /** The "check for yourself" notice was read and accepted. */
    var noticeAccepted: Boolean
        get() = prefs.getBoolean("notice_accepted", false)
        set(value) = prefs.edit { putBoolean("notice_accepted", value) }

    var provider: Provider
        get() = prefs.getString("provider", null)?.let { saved -> Provider.entries.firstOrNull { it.name == saved } } ?: Provider.recommended
        set(value) = prefs.edit { putString("provider", value.name) }

    /**
     * Each provider remembers the model the user picked. Without a pick, or once the picked one has left the list, it is
     * the recommended one, so someone who never chose moves on to newer models by themselves.
     */
    fun model(provider: Provider): AiModel {
        val offered = offered(provider).models
        return prefs.getString("model_${provider.name}", null).let { saved -> offered.firstOrNull { it.id == saved } } ?: offered.first()
    }

    /** The provider's own list, if it was ever loaded, else the one that came with the app. Never empty, best first. */
    fun offered(provider: Provider): Offer {
        val saved = prefs.getString("offer_${provider.name}", null) ?: return Offer(provider.models, 0)
        return runCatching { Json.decodeFromString<Offer>(saved) }.getOrNull()?.takeIf { it.models.isNotEmpty() } ?: Offer(provider.models, 0)
    }

    fun setOffered(provider: Provider, offer: Offer) = prefs.edit { putString("offer_${provider.name}", Json.encodeToString(offer)) }

    fun setModel(provider: Provider, model: AiModel) = prefs.edit { putString("model_${provider.name}", model.id) }

    /** The requests each model has to get in a plainer form, forgotten after a week in case the service has changed. */
    fun plainer(): Map<String, Int> = prefs.all.keys.filter { it.startsWith("plainer_") }.mapNotNull { key ->
        val (level, day) = prefs.getString(key, null)?.split(' ')?.mapNotNull(String::toLongOrNull)?.takeIf { it.size == 2 } ?: return@mapNotNull null
        (key.removePrefix("plainer_") to level.toInt()).takeIf { System.currentTimeMillis() / DAY - day in 0..6 }
    }.toMap()

    fun setPlainer(model: String, level: Int) = prefs.edit { putString("plainer_$model", "$level ${System.currentTimeMillis() / DAY}") }

    /** The provider's ways to search the web, starting with the one that worked last. After a week the usual first one gets another chance. */
    fun searches(provider: Provider): List<WebSearch> {
        val (name, day) = prefs.getString("search_${provider.name}", null)?.split(' ')?.takeIf { it.size == 2 } ?: return provider.searches
        if (System.currentTimeMillis() / DAY - (day.toLongOrNull() ?: 0) !in 0..6) return provider.searches
        return provider.searches.sortedByDescending { it.name == name }
    }

    fun setSearch(provider: Provider, search: WebSearch?) {
        if (search != null && searches(provider).first() == search) return
        prefs.edit { if (search == null) remove("search_${provider.name}") else putString("search_${provider.name}", "${search.name} ${System.currentTimeMillis() / DAY}") }
    }

    var wallpaperColors: Boolean
        get() = prefs.getBoolean("wallpaper_colors", false)
        set(value) = prefs.edit { putBoolean("wallpaper_colors", value) }

    fun hasApiKey(provider: Provider): Boolean = vault.has(provider.name)
    /** Who reads photos: the chosen provider, or another one that has a key. Without any key, nobody. */
    val aiProvider: Provider? get() = provider.takeIf(::hasApiKey) ?: Provider.entries.firstOrNull(::hasApiKey)
    fun apiKey(provider: Provider): String? = vault.get(provider.name)
    fun setApiKey(provider: Provider, key: String?) = vault.set(provider.name, key)

    private companion object {
        const val DAY = 86_400_000L
    }
}

/** API keys, encrypted with an AES key that never leaves the Android Keystore. Never log these. */
private class KeyVault(context: Context) {
    private val prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE)

    fun has(name: String) = prefs.contains(name)

    fun get(name: String): String? {
        val stored = prefs.getString(name, null) ?: return null
        return runCatching {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, bytes, 0, IV_SIZE))
            cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE).decodeToString()
        }.getOrNull() // An unreadable key (for example after a restore) counts as no key.
    }

    fun set(name: String, value: String?) {
        if (value.isNullOrBlank()) return prefs.edit { remove(name) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val bytes = cipher.iv + cipher.doFinal(value.encodeToByteArray())
        prefs.edit { putString(name, Base64.encodeToString(bytes, Base64.NO_WRAP)) }
    }

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generateKey()
        }
    }

    private companion object {
        const val ALIAS = "api_keys"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}

/** A context whose resources use the language chosen in the app. */
fun Context.localized(language: Language): Context {
    val configuration = Configuration(resources.configuration)
    configuration.setLocale(Locale.forLanguageTag(language.tag))
    return createConfigurationContext(configuration)
}
