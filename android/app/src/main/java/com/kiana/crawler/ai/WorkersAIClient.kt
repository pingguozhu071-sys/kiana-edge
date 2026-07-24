package com.kiana.crawler.ai

import android.util.Log
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Cloudflare Workers AI REST client
 *
 * Communicates with the Kiana Edge Worker for:
 * - Text summarization (BART Large CNN)
 * - Embedding generation (BGE Base EN)
 * - Content classification (Llama 3.3 70B)
 * - Quality scoring (Llama 3.3 70B)
 * - Semantic search (Vectorize)
 */
class WorkersAIClient {

    companion object { private const val TAG = "WorkersAIClient" }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private var workerUrl: String = ""
    private var apiToken: String = ""

    fun configure(url: String, token: String) {
        workerUrl = url.trimEnd('/')
        apiToken = token
        Log.i(TAG, "Workers AI client configured: $workerUrl")
    }

    fun isConfigured(): Boolean = workerUrl.isNotEmpty() && apiToken.isNotEmpty()

    /**
     * Summarize text using BART Large CNN
     */
    fun summarize(text: String): String? {
        if (!isConfigured() || text.length < 100) return null

        return try {
            val json = JSONObject().apply {
                put("text", text.take(8000))
                put("maxLength", 256)
            }

            val response = post("$workerUrl/api/ai/summarize", json)
            response?.optString("summary")
        } catch (e: Exception) {
            Log.e(TAG, "Summarize failed", e)
            null
        }
    }

    /**
     * Generate embeddings for RAG / semantic search
     */
    fun generateEmbedding(text: String, metadata: Map<String, String>): Boolean {
        if (!isConfigured() || text.isEmpty()) return false

        return try {
            val json = JSONObject().apply {
                put("text", text.take(5000))
                put("storeInVectorize", true)
                put("metadata", JSONObject(metadata))
            }

            val response = post("$workerUrl/api/ai/embed", json)
            response != null
        } catch (e: Exception) {
            Log.e(TAG, "Embedding failed", e)
            false
        }
    }

    /**
     * Score content quality
     */
    fun scoreQuality(text: String, title: String): JSONObject? {
        if (!isConfigured() || text.length < 50) return null

        return try {
            val json = JSONObject().apply {
                put("text", text.take(2000))
                put("title", title)
            }

            post("$workerUrl/api/ai/quality", json)
        } catch (e: Exception) {
            Log.e(TAG, "Quality scoring failed", e)
            null
        }
    }

    /**
     * Semantic search via Vectorize
     */
    fun semanticSearch(query: String, topK: Int = 10): List<SearchResult>? {
        if (!isConfigured()) return null

        return try {
            val json = JSONObject().apply {
                put("query", query)
                put("topK", topK)
            }

            val response = post("$workerUrl/api/search", json) ?: return null
            val matches = response.optJSONArray("matches") ?: return null

            (0 until matches.length()).map { i ->
                val match = matches.getJSONObject(i)
                val metadata = match.optJSONObject("metadata") ?: JSONObject()
                SearchResult(
                    url = metadata.optString("url"),
                    title = metadata.optString("title"),
                    score = match.optDouble("score"),
                    text = metadata.optString("text", ""),
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Semantic search failed", e)
            null
        }
    }

    /**
     * Classify content type
     */
    fun classify(text: String, title: String): String? {
        if (!isConfigured()) return null

        return try {
            val json = JSONObject().apply {
                put("text", text.take(500))
                put("title", title)
            }

            val response = post("$workerUrl/api/ai/classify", json)
            response?.optString("category")
        } catch (e: Exception) {
            Log.e(TAG, "Classification failed", e)
            null
        }
    }

    /**
     * Chat with LLM
     */
    fun chat(messages: List<Pair<String, String>>, model: String? = null): String? {
        if (!isConfigured()) return null

        return try {
            val messagesArray = JSONArray()
            messages.forEach { (role, content) ->
                messagesArray.put(JSONObject().apply {
                    put("role", role)
                    put("content", content)
                })
            }

            val json = JSONObject().apply {
                put("messages", messagesArray)
                if (model != null) put("model", model)
                put("maxTokens", 1024)
            }

            val response = post("$workerUrl/api/ai/chat", json)
            response?.optString("response")
        } catch (e: Exception) {
            Log.e(TAG, "Chat failed", e)
            null
        }
    }

    // ================================================================
    // HTTP helpers
    // ================================================================

    private fun post(url: String, body: JSONObject): JSONObject? {
        val requestBody = body.toString()
            .toRequestBody("application/json".toMediaTypeOrNull())

        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $apiToken")
            .addHeader("Content-Type", "application/json")
            .post(requestBody)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.e(TAG, "Request failed: ${response.code} ${response.message}")
                return null
            }

            val responseBody = response.body?.string() ?: return null
            return JSONObject(responseBody)
        }
    }

    /**
     * Get auth token from the gateway
     */
    fun authenticate(deviceId: String): String? {
        if (workerUrl.isEmpty()) return null

        return try {
            val json = JSONObject().apply {
                put("deviceId", deviceId)
            }

            val requestBody = json.toString()
                .toRequestBody("application/json".toMediaTypeOrNull())

            val request = Request.Builder()
                .url("$workerUrl/api/auth/login")
                .post(requestBody)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                JSONObject(body).optString("token").takeIf { it.isNotEmpty() }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Authentication failed", e)
            null
        }
    }
}
