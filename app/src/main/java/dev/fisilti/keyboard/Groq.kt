package dev.fisilti.keyboard

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.concurrent.TimeUnit

class SttException(message: String) : Exception(message)

object Groq {
    private const val URL = "https://api.groq.com/openai/v1/audio/transcriptions"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private val turkish = Locale.forLanguageTag("tr")

    private val hallucinations = listOf(
        "Altyazı M.K.",
        "İzlediğiniz için teşekkür ederim.",
        "İzlediğiniz için teşekkürler.",
    ).map(::normalize)

    private fun normalize(text: String) = text.lowercase(turkish).filter { it.isLetter() }

    fun isHallucination(text: String): Boolean {
        var rest = normalize(text)
        if (rest.isEmpty()) return false
        hallucinations.forEach { rest = rest.replace(it, "") }
        return rest.isEmpty()
    }

    fun transcribe(file: File, apiKey: String, language: String, prompt: String): String {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("model", "whisper-large-v3-turbo")
            .addFormDataPart("response_format", "json")
            .addFormDataPart("file", file.name, file.asRequestBody("audio/mp4".toMediaType()))
            .apply {
                if (language.isNotEmpty()) addFormDataPart("language", language)
                if (prompt.isNotBlank()) addFormDataPart("prompt", prompt.trim())
            }
            .build()
        val request = Request.Builder()
            .url(URL)
            .header("Authorization", "Bearer $apiKey")
            .post(body)
            .build()
        val (code, text) = try {
            client.newCall(request).execute().use { it.code to it.body.string() }
        } catch (e: SocketTimeoutException) {
            throw SttException("Request timed out")
        } catch (e: IOException) {
            throw SttException("No network connection")
        }
        when {
            code == 401 -> throw SttException("Invalid Groq API key")
            code == 429 -> throw SttException("Groq rate limit reached (429). Try again later.")
            code !in 200..299 -> {
                val detail = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrNull()
                throw SttException("Groq error $code" + (detail?.let { ": $it" } ?: ""))
            }
        }
        return JSONObject(text).getString("text").trim()
    }
}
