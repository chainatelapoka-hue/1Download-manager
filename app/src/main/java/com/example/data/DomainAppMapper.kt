package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

data class DomainMappingRule(
    val pattern: String,
    val packages: List<String>
)

data class MatchedExternalApp(
    val packageName: String,
    val appLabel: String,
    val targetUrl: String
)

class DomainAppMapper(private val context: Context) {

    private val rules: List<DomainMappingRule> by lazy { loadRules() }

    private fun loadRules(): List<DomainMappingRule> {
        return runCatching {
            context.assets.open("domain_app_mapping.txt")
                .bufferedReader()
                .useLines { lines ->
                    lines.mapNotNull { raw ->
                        val line = raw.trim()
                        if (line.isEmpty() || line.startsWith("#")) return@mapNotNull null
                        val parts = line.split(Regex("\\s+"), limit = 2)
                        if (parts.size < 2) return@mapNotNull null
                        val pattern = parts[0].lowercase()
                        val packages = parts[1]
                            .split(",")
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                        if (packages.isEmpty()) null else DomainMappingRule(pattern, packages)
                    }.toList()
                }
        }.getOrDefault(emptyList())
    }

    fun findInstalledAppForUrl(url: String): MatchedExternalApp? {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
        val fullHost = uri.host?.lowercase() ?: host

        val candidatePackages = rules
            .filter { rule -> matchesPattern(rule.pattern, fullHost, host) }
            .flatMap { it.packages }
            .distinct()

        if (candidatePackages.isEmpty()) return null

        val pm = context.packageManager
        for (pkg in candidatePackages) {
            val appInfo = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getApplicationInfo(pkg, 0)
                }
            }.getOrNull()

            if (appInfo != null) {
                val label = pm.getApplicationLabel(appInfo).toString().ifBlank { pkg }
                return MatchedExternalApp(
                    packageName = pkg,
                    appLabel = label,
                    targetUrl = url
                )
            }
        }
        return null
    }

    fun launchInApp(match: MatchedExternalApp): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(match.targetUrl)).apply {
            setPackage(match.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse {
            val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse(match.targetUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(fallbackIntent)
                true
            }.getOrDefault(false)
        }
    }

    private fun matchesPattern(pattern: String, fullHost: String, bareHost: String): Boolean {
        return when {
            pattern.startsWith("*.") -> {
                val suffix = pattern.removePrefix("*.")
                fullHost == suffix || fullHost.endsWith(".$suffix") || bareHost == suffix
            }
            pattern == bareHost || pattern == fullHost -> true
            !pattern.contains(".") -> bareHost == pattern || fullHost.contains(".$pattern.")
            else -> false
        }
    }
}
