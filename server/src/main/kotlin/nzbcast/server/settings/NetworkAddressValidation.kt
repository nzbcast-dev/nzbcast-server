package nzbcast.server.settings

import java.net.URI

internal fun String.isValidHttpUrl(): Boolean {
    if (isEmpty() || any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7f }) return false
    val lower = lowercase()
    if (!lower.startsWith(HTTP_SCHEME_PREFIX) && !lower.startsWith(HTTPS_SCHEME_PREFIX)) return false
    val uri = runCatching { URI(this) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    if (scheme != HTTP_SCHEME && scheme != HTTPS_SCHEME) return false
    val rawHost = uri.host?.takeIf { it.isNotBlank() } ?: return false
    val host = if (rawHost.startsWith('[') && rawHost.endsWith(']')) {
        val bare = rawHost.substring(
            1,
            rawHost.length - 1,
        )
        if (':' !in bare) return false
        bare
    } else {
        rawHost
    }
    if (!host.isValidHostOrIp()) return false
    if (uri.port != -1 && uri.port !in MIN_PORT..MAX_PORT) return false
    return true
}

internal fun String.isValidHostOrIp(): Boolean {
    if (isEmpty() || length > MAX_HOSTNAME_LENGTH) return false
    if (any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7f }) return false
    if ("://" in this || '/' in this || '?' in this || '#' in this || '@' in this) return false
    if ('[' in this || ']' in this) return false
    if (':' in this) return isValidBareIpv6()
    if (all { it.isDigit() || it == '.' } && '.' in this) return isValidIpv4()
    return isValidHostname()
}

private fun String.isValidIpv4(): Boolean {
    val parts = split('.')
    if (parts.size != IPV4_OCTET_COUNT) return false
    return parts.all { part ->
        part.isNotEmpty() &&
            part.length <= MAX_IPV4_OCTET_DIGITS &&
            part.all { it.isDigit() } &&
            (part.toIntOrNull() in 0..MAX_IPV4_OCTET)
    }
}

private fun String.isValidBareIpv6(): Boolean {
    val zoneIndex = indexOf('%')
    val address = if (zoneIndex >= 0) {
        val zone = substring(zoneIndex + 1)
        if (zone.isEmpty() || !IPV6_ZONE.matches(zone)) return false
        substring(
            0,
            zoneIndex,
        )
    } else {
        this
    }
    if (address.isEmpty()) return false
    if (address.startsWith(':') && !address.startsWith("::")) return false
    if (address.endsWith(':') && !address.endsWith("::")) return false

    val halves = address.split("::")
    if (halves.size > 2) return false
    val hasCompression = halves.size == 2
    val left = if (halves[0].isEmpty()) emptyList() else halves[0].split(':')
    val right = if (halves.size == 2 && halves[1].isNotEmpty()) halves[1].split(':') else emptyList()

    val tailGroups = if (right.isNotEmpty()) right else left
    val hasEmbeddedIpv4 = tailGroups.lastOrNull()?.contains('.') == true
    val hexGroups = if (hasEmbeddedIpv4) {
        if (!tailGroups.last().isValidIpv4()) return false
        if (right.isNotEmpty()) left + right.dropLast(1) else left.dropLast(1)
    } else {
        left + right
    }

    if (hexGroups.any { !IPV6_HEXTET.matches(it) }) return false
    val totalGroups = hexGroups.size + if (hasEmbeddedIpv4) IPV4_GROUP_COUNT else 0
    return if (hasCompression) totalGroups < IPV6_TOTAL_GROUPS else totalGroups == IPV6_TOTAL_GROUPS
}

private fun String.isValidHostname(): Boolean {
    if (startsWith('.') || endsWith('.')) return false
    if (all { it.isDigit() }) return false
    return split('.').all { label ->
        label.length in 1..MAX_HOSTNAME_LABEL_LENGTH && HOSTNAME_LABEL.matches(label)
    }
}

private const val MAX_HOSTNAME_LENGTH = 253
private const val MAX_HOSTNAME_LABEL_LENGTH = 63
private const val IPV4_OCTET_COUNT = 4
private const val MAX_IPV4_OCTET_DIGITS = 3
private const val MAX_IPV4_OCTET = 255
private const val IPV6_TOTAL_GROUPS = 8
private const val IPV4_GROUP_COUNT = 2
private const val HTTP_SCHEME = "http"
private const val HTTPS_SCHEME = "https"
private const val HTTP_SCHEME_PREFIX = "http://"
private const val HTTPS_SCHEME_PREFIX = "https://"

private val IPV6_HEXTET = Regex("""[0-9a-fA-F]{1,4}""")
private val IPV6_ZONE = Regex("""[0-9a-zA-Z._-]+""")
private val HOSTNAME_LABEL = Regex("""[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?""")
