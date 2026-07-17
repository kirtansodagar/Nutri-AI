package com.example.data.security

import java.io.IOException
import java.util.regex.Pattern

/**
 * Custom exceptions to safely manage key validation errors without exposing confidential details.
 */
class EmptyApiKeyException(message: String) : IllegalArgumentException(message)
class PlaceholderApiKeyException(message: String) : IllegalArgumentException(message)
class InvalidApiKeySyntaxException(message: String) : IllegalArgumentException(message)
class SafeAuthenticationException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * SecretKeysManager handles secret keys securely:
 * 1. Pre-validates keys syntactically to prevent invalid requests from reaching the network.
 * 2. Masks keys so that only the prefix and suffix are visible in logs/UIs.
 * 3. Sanitizes arbitrary strings (such as URLs, stack traces, or response bodies) to purge potential raw keys.
 */
object SecretKeysManager {

    private const val PLACEHOLDER_KEY = "MY_GEMINI_API_KEY"
    private const val GROQ_PLACEHOLDER_KEY = "MY_GROQ_API_KEY"
    
    // Regular expression matching standard Google / Gemini API Keys (AIzaSy followed by 35 alphanumeric/underscore/dash characters)
    private val API_KEY_PATTERN = Pattern.compile("AIzaSy[A-Za-z0-9_-]{35}")

    // Regular expression matching Groq API Keys (gsk_ followed by 52 alphanumeric/underscore/dash characters)
    private val GROQ_KEY_PATTERN = Pattern.compile("gsk_[A-Za-z0-9_-]{40,60}")

    /**
     * Pre-checks the API key before dispatching any requests.
     * Throws granular exceptions if validation fails.
     */
    fun validateApiKeyPreCheck(apiKey: String?, isGroq: Boolean = true) {
        val trimmed = apiKey?.trim() ?: throw EmptyApiKeyException("API key validation failed: The key is null or empty.")
        
        if (trimmed.isEmpty()) {
            throw EmptyApiKeyException("API key validation failed: The key is empty.")
        }
        
        if (trimmed.equals(PLACEHOLDER_KEY, ignoreCase = true) || trimmed.equals(GROQ_PLACEHOLDER_KEY, ignoreCase = true)) {
            throw PlaceholderApiKeyException("API key validation failed: The key is set to a default template placeholder.")
        }

        if (trimmed.contains(" ") || trimmed.contains("\n") || trimmed.contains("\r")) {
            throw InvalidApiKeySyntaxException("API key validation failed: The key contains illegal whitespace or newline characters.")
        }

        if (isGroq) {
            if (!trimmed.startsWith("gsk_")) {
                throw InvalidApiKeySyntaxException("Groq API key validation failed: Groq keys must start with 'gsk_'.")
            }
            if (trimmed.length < 40) {
                throw InvalidApiKeySyntaxException("Groq API key validation failed: The key length (${trimmed.length}) is too short to be a valid Groq API key.")
            }
        } else {
            if (trimmed.length < 20) {
                throw InvalidApiKeySyntaxException("API key validation failed: The key length is too short to be a valid API key.")
            }
        }
    }

    /**
     * Masks the API key safely to prevent exposure in logs, debug statements, or custom UIs.
     * Example: "AIzaSyA1B2C3D4E5F6G7H8I9J0K1L2M3N4O5P" -> "AIzaSy...O5P"
     */
    fun maskKey(apiKey: String?): String {
        if (apiKey.isNullOrEmpty()) return "No Key"
        val trimmed = apiKey.trim()
        if (trimmed == PLACEHOLDER_KEY || trimmed == GROQ_PLACEHOLDER_KEY) return "Placeholder Key"
        if (trimmed.length <= 12) {
            return "...${trimmed.takeLast(4)}"
        }
        val prefix = if (trimmed.startsWith("gsk_")) trimmed.take(12) else trimmed.take(8)
        val suffix = trimmed.takeLast(4)
        return "$prefix...$suffix"
    }

    /**
     * Sanitizes any message, stack trace, or server response to ensure that if a raw API key
     * was outputted in cleartext, it gets detected and replaced by its masked counterpart.
     */
    fun sanitizeMessage(message: String?): String {
        if (message.isNullOrEmpty()) return ""
        
        var result = message

        // 1. Scan and replace standard Gemini API key formats
        val geminiMatcher = API_KEY_PATTERN.matcher(result)
        val sbGemini = StringBuffer()
        while (geminiMatcher.find()) {
            val matchedKey = geminiMatcher.group()
            val masked = maskKey(matchedKey)
            geminiMatcher.appendReplacement(sbGemini, masked)
        }
        geminiMatcher.appendTail(sbGemini)
        result = sbGemini.toString()

        // 2. Scan and replace Groq API key formats
        val groqMatcher = GROQ_KEY_PATTERN.matcher(result)
        val sbGroq = StringBuffer()
        while (groqMatcher.find()) {
            val matchedKey = groqMatcher.group()
            val masked = maskKey(matchedKey)
            groqMatcher.appendReplacement(sbGroq, masked)
        }
        groqMatcher.appendTail(sbGroq)
        result = sbGroq.toString()
        
        // Also do a simple sweep for any raw key query parameter like "?key=" or "&key="
        val queryKeyRegex = "([?&]key=)([A-Za-z0-9_-]+)".toRegex()
        result = queryKeyRegex.replace(result) { matchResult ->
            val prefix = matchResult.groups[1]?.value ?: ""
            val rawValue = matchResult.groups[2]?.value ?: ""
            prefix + maskKey(rawValue)
        }

        // Also sweep for any Authorization: Bearer gsk_... or similar formats
        val authHeaderRegex = "(Bearer\\s+)(gsk_[A-Za-z0-9_-]+)".toRegex()
        result = authHeaderRegex.replace(result) { matchResult ->
            val prefix = matchResult.groups[1]?.value ?: ""
            val rawValue = matchResult.groups[2]?.value ?: ""
            prefix + maskKey(rawValue)
        }
        
        return result
    }
}
