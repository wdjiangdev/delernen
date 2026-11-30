package com.wdjiangdev.delernen.data.sync

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** delernen 账号 API（与网页端同一套）：https://delernen.6668800.xyz/api 。 */
object ApiClient {
    private const val BASE = "https://delernen.6668800.xyz/api"

    private fun request(
        method: String,
        path: String,
        token: String?,
        body: JSONObject?
    ): JSONObject {
        val conn = URL(BASE + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 12000
            conn.readTimeout = 20000
            conn.setRequestProperty("Accept", "application/json")
            if (token != null) conn.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val text = try {
                (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() } ?: ""
            } catch (e: Exception) {
                ""
            }
            val json = try {
                JSONObject(text)
            } catch (e: Exception) {
                JSONObject()
            }
            if (code !in 200..299) {
                throw IOException(json.optString("error").ifBlank { "请求失败（$code）" })
            }
            return json
        } finally {
            conn.disconnect()
        }
    }

    fun register(invite: String, username: String, password: String): JSONObject =
        request("POST", "/register", null, JSONObject()
            .put("invite", invite).put("username", username).put("password", password))

    fun login(username: String, password: String): JSONObject =
        request("POST", "/login", null, JSONObject()
            .put("username", username).put("password", password))

    fun logout(token: String) {
        try {
            request("POST", "/logout", token, JSONObject())
        } catch (e: Exception) {
            // 退出登录本地为准，服务端注销失败可忽略
        }
    }

    fun getData(token: String): JSONObject = request("GET", "/data", token, null)

    fun putData(token: String, payload: JSONObject): JSONObject =
        request("PUT", "/data", token, payload)
}
