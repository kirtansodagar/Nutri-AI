package com.example.data.security

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * An OkHttp Interceptor that secures the outgoing request and response flow:
 * 1. Checks for API key parameters and validates them *before* any request is dispatched over the network.
 * 2. Catches network/API exceptions and sanitizes any sensitive keys out of exception messages/traces.
 * 3. Detects HTTP 401 Unauthorized errors and maps them to clean [SafeAuthenticationException] instances.
 */
class SafeSecretKeyInterceptor : Interceptor {

    @Throws(IOException::class)
    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        val url = originalRequest.url

        val authHeader = originalRequest.header("Authorization")
        val apiKey = if (authHeader != null && authHeader.startsWith("Bearer ", ignoreCase = true)) {
            authHeader.substringAfter("Bearer ").trim()
        } else {
            url.queryParameter("key")
        }

        val isProxyRequest = url.encodedPath.contains("groq-proxy") || url.host.contains("supabase.co")

        // 1. Perform pre-flight API key check BEFORE dispatching the request to the network.
        try {
            if (apiKey != null && !isProxyRequest) {
                SecretKeysManager.validateApiKeyPreCheck(apiKey)
            }
        } catch (e: Exception) {
            // Re-throw validation errors directly as secure IllegalArgumentExceptions/IOExceptions, with sanitized messages.
            val sanitizedMsg = SecretKeysManager.sanitizeMessage(e.message ?: "API Key pre-check failed.")
            throw IOException(sanitizedMsg, e)
        }

        val response: Response
        try {
            // Proceed with the request
            response = chain.proceed(originalRequest)
        } catch (e: Exception) {
            // 2. Sanitize network-level exception messages to ensure no raw key leaks in failure logs
            val sanitizedMsg = SecretKeysManager.sanitizeMessage(e.localizedMessage ?: e.message ?: "Connection error")
            throw IOException(sanitizedMsg, e)
        }

        // 3. Handle security/authorization response statuses cleanly
        if (!response.isSuccessful && response.code == 401) {
            val errorBody = response.body?.string() ?: ""
            val sanitizedErrorBody = SecretKeysManager.sanitizeMessage(errorBody)
            
            // Log a sanitized message
            android.util.Log.e(
                "SafeKeyInterceptor",
                "Authentication failure (401) intercepted. Sanitized response: $sanitizedErrorBody"
            )

            // Close the original response body to avoid leaks
            response.close()

            throw SafeAuthenticationException(
                "Unauthorized (401): The Groq API key used is invalid, expired, or unauthorized. " +
                "Please verify your API key configuration in AI Studio or user profile settings."
            )
        }

        return response
    }
}
