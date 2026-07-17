package com.example.data.cloud

import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

object SupabaseStorageClient {
    private const val TAG = "SupabaseStorage"
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val imageMediaType = "image/jpeg".toMediaType()

    /**
     * Uploads image bytes to the 'food-images' Supabase Storage bucket.
     * Returns the public URL of the uploaded image if successful, otherwise null.
     */
    suspend fun uploadFoodImage(baseUrl: String, anonKey: String, imageBytes: ByteArray): String? {
        val cleanUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        val filename = "food_${UUID.randomUUID()}.jpg"
        
        // Target endpoint: /storage/v1/object/<bucket>/<path>
        val uploadUrl = "${cleanUrl}storage/v1/object/food-images/$filename"

        Log.d(TAG, "Uploading image of size ${imageBytes.size} bytes to: $uploadUrl")

        val request = Request.Builder()
            .url(uploadUrl)
            .header("apikey", anonKey)
            .header("Authorization", "Bearer $anonKey")
            .header("Content-Type", "image/jpeg")
            .post(imageBytes.toRequestBody(imageMediaType))
            .build()

        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                client.newCall(request).execute().use { response ->
                    val responseBody = response.body?.string() ?: ""
                    if (response.isSuccessful) {
                        Log.d(TAG, "Image uploaded successfully. Response: $responseBody")
                        // Return the public URL to access the image
                        "${cleanUrl}storage/v1/object/public/food-images/$filename"
                    } else {
                        Log.e(TAG, "Failed to upload image. Code: ${response.code}, Body: $responseBody")
                        null
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Exception during image upload", e)
                null
            }
        }
    }
}
