package com.example.network

import com.example.model.DohProvider
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.util.concurrent.TimeUnit

object OkHttpFactory {

    fun createClient(
        dohEnabled: Boolean,
        dohProvider: DohProvider
    ): OkHttpClient {
        val baseBuilder = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)

        val baseClient = baseBuilder.build()
        if (!dohEnabled) return baseClient

        return runCatching {
            val bootstrap = dohProvider.bootstrapIps.mapNotNull { ip ->
                runCatching { InetAddress.getByName(ip) }.getOrNull()
            }
            val doh = DnsOverHttps.Builder()
                .client(baseClient)
                .url(dohProvider.url.toHttpUrl())
                .bootstrapDnsHosts(bootstrap)
                .includeIPv6(false)
                .build()

            baseClient.newBuilder()
                .dns(doh)
                .build()
        }.getOrDefault(baseClient)
    }
}
