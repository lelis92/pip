package com.arbos.pip

import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * A stand-in for Google's sign-in, for debug builds only, talking to the fake Google on the computer (tools/fake_google.py)
 * through adb reverse on 127.0.0.1. It never reaches Google. Release builds cannot use it: Connected checks DEBUG and loopback.
 */
class DevAuth(private val base: String) : GoogleAuth {
  private val http = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()
  private suspend fun get(path: String): JSONObject? = withContext(Dispatchers.IO) { runCatching { http.newCall(Request.Builder().url(base + path).post(ByteArray(0).toRequestBody()).build()).execute().use { JSONObject(it.body.string()) } }.getOrNull() }
  override suspend fun authorize(email: String?, scopes: List<String>, ask: Boolean): Grant {
    val o = get("/fake/authorize?email=${enc(email ?: "")}&scopes=${enc(scopes.joinToString(" "))}&ask=${if (ask) 1 else 0}&front=${if (Brain.front) 1 else 0}") ?: return Grant.Offline
    return when (o.optString("result")) {
      "ok" -> Grant.Ok(o.getString("token"), o.optString("email").ifEmpty { null }, o.getJSONArray("granted").let { a -> List(a.length()) { a.getString(it) }.toSet() })
      "refused" -> Grant.Refused; "away" -> Grant.Away; "offline" -> Grant.Offline
      else -> Grant.Broken(o.optString("why", "needs them again")) } }
  override suspend fun forget(token: String) { get("/fake/forget?token=${enc(token)}") }
  override suspend fun revoke(email: String, scopes: List<String>) = get("/fake/revoke?email=${enc(email)}&scopes=${enc(scopes.joinToString(" "))}")?.optBoolean("ok") == true
}
