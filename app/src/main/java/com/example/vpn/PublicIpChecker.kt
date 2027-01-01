package com.example.vpn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class PublicIpInfo(
    val ip: String,
    val countryCode: String,
    val countryName: String,
    val city: String,
    val isp: String,
    val checkedAtMs: Long = System.currentTimeMillis(),
)

object PublicIpChecker {
    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    suspend fun fetchPublicIp(): Result<PublicIpInfo> = withContext(Dispatchers.IO) {
        // Primary: ipwho.is (HTTPS, free, returns IP + country + city + ISP)
        try {
            val req = Request.Builder()
                .url("https://ipwho.is/?fields=success,ip,country,country_code,city,connection")
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string()
                    if (!body.isNullOrBlank()) {
                        val json = JSONObject(body)
                        if (json.optBoolean("success", false)) {
                            val cc = json.optString("country_code", "GL").uppercase()
                            val isp = json.optJSONObject("connection")?.optString("isp", "") ?: ""
                            return@withContext Result.success(
                                PublicIpInfo(
                                    ip = json.optString("ip", "—"),
                                    countryCode = cc,
                                    countryName = CountryUtils.countryNamePt(cc, json.optString("country", cc)),
                                    city = json.optString("city", ""),
                                    isp = isp,
                                )
                            )
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        // Fallback: ipify (IP only)
        try {
            val req = Request.Builder()
                .url("https://api.ipify.org?format=json")
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string()
                    if (!body.isNullOrBlank()) {
                        val ip = JSONObject(body).optString("ip", "")
                        if (ip.isNotBlank()) {
                            return@withContext Result.success(
                                PublicIpInfo(
                                    ip = ip,
                                    countryCode = "GL",
                                    countryName = "IP ativo",
                                    city = "",
                                    isp = "",
                                )
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) {
            return@withContext Result.failure(Exception(e.message ?: "Sem conexão"))
        }

        Result.failure(Exception("Não foi possível consultar o IP público"))
    }
}
