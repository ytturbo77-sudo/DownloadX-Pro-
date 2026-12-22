package com.example.core.security

import java.net.InetAddress
import java.net.URI

sealed class UrlValidationResult {
    data class Valid(val normalizedUrl: String, val host: String, val isHttps: Boolean) : UrlValidationResult()
    data class Invalid(val reason: UrlInvalidReason, val detail: String = "") : UrlValidationResult()
}

enum class UrlInvalidReason {
    EMPTY,
    BAD_SCHEME,
    MALFORMED,
    PRIVATE_OR_LOCAL_HOST,
    MISSING_HOST
}

object UrlValidator {
    private val ALLOWED_SCHEMES = setOf("http", "https")
    private val URL_EXTRACT_REGEX = Regex("""https?://[^\s<>"')\]]+""", RegexOption.IGNORE_CASE)

    fun validate(
        rawUrl: String,
        blockPrivateIps: Boolean = true,
        resolveDns: Boolean = false,
    ): UrlValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return UrlValidationResult.Invalid(UrlInvalidReason.EMPTY, "URL is empty")
        }

        val uri = try {
            URI(trimmed)
        } catch (e: Exception) {
            return UrlValidationResult.Invalid(UrlInvalidReason.MALFORMED, e.message.orEmpty())
        }

        val scheme = uri.scheme?.lowercase()
            ?: return UrlValidationResult.Invalid(UrlInvalidReason.BAD_SCHEME, "Missing scheme")
        if (scheme !in ALLOWED_SCHEMES) {
            return UrlValidationResult.Invalid(UrlInvalidReason.BAD_SCHEME, "Unsupported scheme: $scheme")
        }

        val host = uri.host?.lowercase()?.trim('[', ']')
            ?: return UrlValidationResult.Invalid(UrlInvalidReason.MISSING_HOST, "Missing host")
        if (host.isBlank()) {
            return UrlValidationResult.Invalid(UrlInvalidReason.MISSING_HOST, "Blank host")
        }

        if (blockPrivateIps && isPrivateOrLocalHostname(host)) {
            return UrlValidationResult.Invalid(UrlInvalidReason.PRIVATE_OR_LOCAL_HOST, "Blocked host: $host")
        }

        if (blockPrivateIps && resolveDns) {
            val blocked = runCatching {
                InetAddress.getAllByName(host).any { isPrivateOrLocalAddress(it) }
            }.getOrDefault(false)
            if (blocked) {
                return UrlValidationResult.Invalid(
                    UrlInvalidReason.PRIVATE_OR_LOCAL_HOST,
                    "Host resolves to private address: $host"
                )
            }
        }

        return UrlValidationResult.Valid(
            normalizedUrl = uri.toASCIIString(),
            host = host,
            isHttps = scheme == "https"
        )
    }

    /**
     * Extracts valid HTTP/HTTPS URLs from arbitrary shared text or clipboard snippets.
     */
    fun extractUrls(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        return URL_EXTRACT_REGEX.findAll(text)
            .map { it.value.trimEnd('.', ',', ';', ':', '!', '?') }
            .distinct()
            .toList()
    }

    fun isPrivateOrLocalHostname(host: String): Boolean {
        val normalized = host.lowercase().trim('[', ']')
        if (normalized == "localhost" || normalized.endsWith(".localhost") || normalized.endsWith(".local")) {
            return true
        }
        if (normalized == "0.0.0.0" || normalized == "::1" || normalized == "0:0:0:0:0:0:0:1" || normalized == "::") {
            return true
        }
        // Handle IPv4-mapped IPv6 addresses like ::ffff:127.0.0.1
        val ipv4Candidate = if (normalized.startsWith("::ffff:")) {
            normalized.removePrefix("::ffff:")
        } else {
            normalized
        }
        val ipv4Match = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").matchEntire(ipv4Candidate)
        if (ipv4Match != null) {
            val octets = ipv4Match.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
            if (octets.size == 4 && octets.all { it in 0..255 }) {
                val (a, b, _, _) = octets
                return a == 10 ||
                    a == 127 ||
                    a == 0 ||
                    (a == 169 && b == 254) ||
                    (a == 172 && b in 16..31) ||
                    (a == 192 && b == 168) ||
                    (a == 100 && b in 64..127)
            }
        }
        // Check IPv6 link-local / unique-local / hex-mapped prefixes
        if (normalized.contains(":")) {
            return normalized.startsWith("fe80:") ||
                normalized.startsWith("fc") ||
                normalized.startsWith("fd") ||
                normalized.startsWith("::ffff:")
        }
        return false
    }

    fun isPrivateOrLocalAddress(addr: InetAddress): Boolean {
        return addr.isLoopbackAddress ||
            addr.isSiteLocalAddress ||
            addr.isLinkLocalAddress ||
            addr.isAnyLocalAddress ||
            addr.isMulticastAddress
    }

    fun isDirectDownloadCandidate(url: String): Boolean {
        val clean = url.substringBefore('?').substringBefore('#').lowercase()
        val ext = clean.substringAfterLast('.', "")
        return ext in DOWNLOADABLE_EXTENSIONS
    }

    val DOWNLOADABLE_EXTENSIONS = setOf(
        "pdf", "epub", "mobi", "djvu",
        "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "csv", "txt", "rtf", "md",
        "mp4", "webm", "mkv", "mov", "avi", "m4v", "3gp",
        "mp3", "m4a", "aac", "wav", "flac", "ogg", "opus",
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "svg", "heic",
        "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz",
        "apk", "xapk", "iso", "dmg", "bin", "json", "xml"
    )
}
