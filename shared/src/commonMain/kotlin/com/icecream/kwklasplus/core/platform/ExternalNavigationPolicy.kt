package com.icecream.kwklasplus.core.platform

import io.ktor.http.decodeURLQueryComponent

sealed interface ExternalNavigationResolution {
    data class Allowed(val destination: ExternalDestination) : ExternalNavigationResolution
    data object Rejected : ExternalNavigationResolution
}

class ExternalNavigationPolicy(
    private val allowAndroidLinks: Boolean = false,
    private val maximumLength: Int = 2_048,
) {
    fun resolve(rawValue: String): ExternalNavigationResolution {
        if (rawValue.isEmpty() || rawValue.length > maximumLength) {
            return ExternalNavigationResolution.Rejected
        }
        if (rawValue != rawValue.trim() || rawValue.any { it.isISOControl() }) {
            return ExternalNavigationResolution.Rejected
        }

        val separator = rawValue.indexOf(':')
        if (separator <= 0) return ExternalNavigationResolution.Rejected
        val scheme = rawValue.substring(0, separator).lowercase()
        val value = rawValue.substring(separator + 1)

        return when (scheme) {
            "http", "https" -> resolveWeb(rawValue, value)
            "mailto" -> resolveEmail(value)
            "tel" -> resolveTelephone(value)
            "sms" -> if (allowAndroidLinks && Regex("[+]?[0-9]+(-[0-9]+)*").matches(value)) {
                ExternalNavigationResolution.Allowed(ExternalDestination.Sms(value))
            } else ExternalNavigationResolution.Rejected
            "geo" -> if (allowAndroidLinks && validLocation(value)) {
                ExternalNavigationResolution.Allowed(ExternalDestination.Geo(value))
            } else ExternalNavigationResolution.Rejected
            else -> ExternalNavigationResolution.Rejected
        }
    }

    private fun validLocation(value: String): Boolean {
        val coordinates = value.substringBefore('?')
        if (!Regex("-?[0-9]{1,2}([.][0-9]+)?,-?[0-9]{1,3}([.][0-9]+)?").matches(coordinates)) return false
        if (coordinates.substringBefore(',').toDouble() !in -90.0..90.0 ||
            coordinates.substringAfter(',').toDouble() !in -180.0..180.0) return false
        if ('?' !in value) return true
        val query = value.substringAfter('?')
        if (!query.startsWith("q=")) return false
        val decoded = runCatching { query.drop(2).decodeURLQueryComponent(plusIsSpace = true) }.getOrNull() ?: return false
        return decoded.isNotBlank() && decoded.all { it.isLetterOrDigit() || it in " .,+-()_" }
    }

    private fun resolveWeb(
        rawValue: String,
        schemeSpecificPart: String,
    ): ExternalNavigationResolution {
        if (com.icecream.kwklasplus.core.demo.DemoSession.active && com.icecream.kwklasplus.core.demo.DemoWebScripts.isSchoolUrl(rawValue)) return ExternalNavigationResolution.Rejected
        if (!schemeSpecificPart.startsWith("//")) return ExternalNavigationResolution.Rejected
        val authority = schemeSpecificPart.drop(2).substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty() || authority.contains('@') || '\\' in authority || authority.any(Char::isWhitespace)) return ExternalNavigationResolution.Rejected
        return ExternalNavigationResolution.Allowed(ExternalDestination.Web(rawValue))
    }

    private fun resolveEmail(address: String): ExternalNavigationResolution {
        if (address.isEmpty() || address.contains('?') || address.count { it == '@' } != 1) {
            return ExternalNavigationResolution.Rejected
        }
        return ExternalNavigationResolution.Allowed(ExternalDestination.Email(address))
    }

    private fun resolveTelephone(number: String): ExternalNavigationResolution {
        val allowedCharacters = "+0123456789-(). "
        if (number.isEmpty() || number.any { it !in allowedCharacters }) {
            return ExternalNavigationResolution.Rejected
        }
        return ExternalNavigationResolution.Allowed(ExternalDestination.Telephone(number))
    }
}
