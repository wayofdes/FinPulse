package ru.finpulse.network

import android.content.Context
import android.net.*
import android.security.keystore.*
import android.util.Base64
import java.security.KeyStore
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.json.Json
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import ru.finpulse.model.Batch

interface SyncApiService {
    @POST("login") suspend fun login(@Body credentials: Map<String, String>): Map<String, String>

    @POST("sync") suspend fun sync(@Body changes: Batch): Batch
}

class AuthInterceptor(private val token: String) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        return chain.proceed(
            if (token.isBlank()) request
            else request.newBuilder().header("Authorization", "Bearer $token").build()
        )
    }
}

class NetworkMonitor(context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)

    fun connected() =
        cm.getNetworkCapabilities(cm.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}

fun service(url: String, token: String = ""): SyncApiService {
    require(url.startsWith("https://")) { "Нужен адрес HTTPS" }
    return Retrofit.Builder()
        .baseUrl(url.trimEnd('/') + "/")
        .client(
            OkHttpClient.Builder()
                .addInterceptor(AuthInterceptor(token))
                .followRedirects(false)
                .build()
        )
        .addConverterFactory(
            Json { encodeDefaults = true }.asConverterFactory("application/json".toMediaType())
        )
        .build()
        .create(SyncApiService::class.java)
}

class Vault(context: Context) {
    private val prefs = context.getSharedPreferences("auth", 0)
    private val alias = "finpulse_token"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(alias, null) as? SecretKey
            ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
                init(
                    KeyGenParameterSpec.Builder(
                            alias,
                            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                        )
                        .setBlockModes("GCM")
                        .setEncryptionPaddings("NoPadding")
                        .build()
                )
                generateKey()
            }
    }

    fun save(url: String, token: String, user: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(url.toByteArray())
        prefs
            .edit()
            .putString("url", url)
            .putString("user", user)
            .putString(
                "data",
                Base64.encodeToString(
                    cipher.iv + cipher.doFinal(token.toByteArray()),
                    Base64.NO_WRAP,
                ),
            )
            .commit()
    }

    fun user() = prefs.getString("user", "").orEmpty()

    fun logout() {
        prefs.edit().remove("data").remove("user").commit()
    }

    fun client(): SyncApiService? {
        val bytes = Base64.decode(prefs.getString("data", null) ?: return null, Base64.NO_WRAP)
        val url = prefs.getString("url", "")!!
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(url.toByteArray())
        return service(url, String(cipher.doFinal(bytes, 12, bytes.size - 12)))
    }
}
