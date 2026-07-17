package com.example.data.api

import com.squareup.moshi.JsonClass
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.Moshi
import com.example.BuildConfig
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class GroqChatRequest(
    val model: String,
    val messages: List<GroqMessage>,
    val temperature: Double = 0.2,
    val response_format: GroqResponseFormat? = null
)

@JsonClass(generateAdapter = true)
data class GroqResponseFormat(
    val type: String // "json_object"
)

data class GroqMessage(
    val role: String,
    val content: Any // Can be String or List<GroqContentPart>
)

@JsonClass(generateAdapter = true)
data class GroqContentPart(
    val type: String, // "text" or "image_url"
    val text: String? = null,
    val image_url: GroqImageUrl? = null
)

@JsonClass(generateAdapter = true)
data class GroqImageUrl(
    val url: String // "data:image/jpeg;base64,{base64}"
)

@JsonClass(generateAdapter = true)
data class GroqChatResponse(
    val choices: List<GroqChoice>?
)

@JsonClass(generateAdapter = true)
data class GroqChoice(
    val message: GroqResponseMessage?
)

@JsonClass(generateAdapter = true)
data class GroqResponseMessage(
    val role: String?,
    val content: String?
)

class GroqMessageAdapter : JsonAdapter<GroqMessage>() {
    override fun fromJson(reader: JsonReader): GroqMessage? {
        var role = ""
        var content: Any = ""
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "role" -> role = reader.nextString()
                "content" -> {
                    if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                        val list = mutableListOf<GroqContentPart>()
                        reader.beginArray()
                        while (reader.hasNext()) {
                            reader.beginObject()
                            var type = ""
                            var text: String? = null
                            var imageUrl: GroqImageUrl? = null
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "type" -> type = reader.nextString()
                                    "text" -> text = reader.nextString()
                                    "image_url" -> {
                                        reader.beginObject()
                                        var url = ""
                                        while (reader.hasNext()) {
                                            if (reader.nextName() == "url") {
                                                url = reader.nextString()
                                            } else {
                                                reader.skipValue()
                                            }
                                        }
                                        reader.endObject()
                                        imageUrl = GroqImageUrl(url)
                                    }
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()
                            list.add(GroqContentPart(type, text, imageUrl))
                        }
                        reader.endArray()
                        content = list
                    } else {
                        content = reader.nextString()
                    }
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return GroqMessage(role, content)
    }

    override fun toJson(writer: JsonWriter, value: GroqMessage?) {
        if (value == null) {
            writer.nullValue()
            return
        }
        writer.beginObject()
        writer.name("role").value(value.role)
        writer.name("content")
        val content = value.content
        if (content is String) {
            writer.value(content)
        } else if (content is List<*>) {
            writer.beginArray()
            for (item in content) {
                if (item is GroqContentPart) {
                    writer.beginObject()
                    writer.name("type").value(item.type)
                    if (item.text != null) {
                        writer.name("text").value(item.text)
                    }
                    if (item.image_url != null) {
                        writer.name("image_url")
                        writer.beginObject()
                        writer.name("url").value(item.image_url.url)
                        writer.endObject()
                    }
                    writer.endObject()
                }
            }
            writer.endArray()
        } else {
            writer.nullValue()
        }
        writer.endObject()
    }
}

interface GroqApiService {
    @POST("groq-proxy")
    suspend fun chatCompletion(
        @Header("Authorization") authorization: String, // "Bearer <SUPABASE_ANON_KEY>"
        @Body request: GroqChatRequest
    ): GroqChatResponse
}

object GroqRetrofitClient {
    private val baseUrl: String
        get() = "${BuildConfig.SUPABASE_URL}/functions/v1/"

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .addInterceptor(com.example.data.security.SafeSecretKeyInterceptor())
        .build()

    private val moshi = Moshi.Builder()
        .add(GroqMessage::class.java, GroqMessageAdapter())
        .build()

    val service: GroqApiService by lazy {
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GroqApiService::class.java)
    }
}
