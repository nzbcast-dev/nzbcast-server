package nzbcast.server.sources

private val LEADING_BRACKET = Regex("""^\s*\[([^\]\r\n]+)]""")
private val TRAILING_EXTENSION = Regex("""(?i)\.(mkv|mp4|avi|ts|m4v|webm|nzb)$""")
private val TRAILING_BRACKETED = Regex("""\s*(\[[^\]\r\n]*]|\([^)\r\n]*\))\s*$""")
private val TRAILING_UPLOADER_SUFFIX = Regex(
    """(?i)(?<=\S)-(xpost|postbot|obfuscated|scrambled|asrequested|nzbgeek|rp)$""",
)
private val TRAILING_HYPHEN_GROUP = Regex("""(?<=\S)-([A-Za-z0-9]{2,24})$""")
private val HEX_HASH = Regex("""(?i)^[0-9a-f]{8,}$""")
private val RESOLUTION_TAG = Regex("""(?i)^(\d{3,4}[pi]|[248]k|uhd)$""")
private val BIT_DEPTH_TAG = Regex("""(?i)^\d{1,2}bit$""")
private val DIGITS_ONLY = Regex("""^\d+$""")
private val METADATA_DELIMITERS = Regex("""[\s._/+-]+""")
private val HAS_LETTER = Regex("""[A-Za-z]""")

private val IGNORED_BRACKET_TAGS = setOf(
    "hevc",
    "avc",
    "av1",
    "x264",
    "x265",
    "h264",
    "h265",
    "aac",
    "ac3",
    "eac3",
    "dts",
    "flac",
    "dd",
    "ddp",
    "ma",
    "atmos",
    "hdr",
    "hdr10",
    "sdr",
    "dv",
    "web",
    "webrip",
    "web-dl",
    "webdl",
    "dl",
    "blu",
    "ray",
    "rip",
    "hd",
    "sd",
    "bluray",
    "blu-ray",
    "bdrip",
    "dvdrip",
    "hdtv",
    "remux",
    "proper",
    "repack",
    "new",
    "req",
    "multi",
    "dual",
    "dual-audio",
    "audio",
    "dub",
    "dubbed",
    "sub",
    "subs",
    "raw",
    "raws",
    "eng",
    "jpn",
    "jap",
    "fre",
    "fra",
    "ger",
    "deu",
    "spa",
    "ita",
    "por",
    "rus",
    "kor",
    "chi",
    "zho",
)

private val IGNORED_HYPHEN_SUFFIXES = setOf(
    "dl",
    "ray",
    "rip",
    "hd",
    "sd",
    "web",
    "webrip",
    "webdl",
    "bluray",
    "bdrip",
    "hdtv",
    "x264",
    "x265",
    "h264",
    "h265",
    "hevc",
    "avc",
    "av1",
    "aac",
    "ac3",
    "eac3",
    "dts",
    "flac",
    "dd",
    "ddp",
    "ma",
    "atmos",
    "hdr",
    "hdr10",
    "sdr",
    "dv",
    "proper",
    "repack",
    "remux",
    "sub",
    "subs",
    "dub",
    "dubbed",
    "audio",
    "raw",
    "raws",
    "multi",
    "dual",
    "eng",
    "jpn",
    "fre",
    "ger",
    "spa",
    "ita",
)

/**
 * Parses a normalized lowercase release group from [releaseName]: either a leading fansub tag (`[SubsPlease]`) or a
 * trailing scene/P2P suffix (`-NTb`). Returns null for groupless or obfuscated names.
 */
internal fun parseReleaseGroup(releaseName: String): String? {
    val trimmed = releaseName.trim()
    if (trimmed.isEmpty()) return null
    leadingBracketGroup(trimmed)?.let { return it }
    return trailingHyphenGroup(trimmed)
}

private fun leadingBracketGroup(releaseName: String): String? {
    var rest = releaseName
    while (true) {
        val match = LEADING_BRACKET.find(rest) ?: return null
        val candidate = match.groupValues[1].trim()
        rest = rest.substring(match.range.last + 1)
        if (isValidBracketGroup(candidate)) return candidate.lowercase()
    }
}

private fun isValidBracketGroup(candidate: String): Boolean {
    if (candidate.length < 2) return false
    if (!HAS_LETTER.containsMatchIn(candidate)) return false
    val lower = candidate.lowercase()
    if (isMetadataToken(lower)) return false
    val tokens = lower.split(METADATA_DELIMITERS).filter { it.isNotEmpty() }
    if (tokens.isNotEmpty() && tokens.all(::isMetadataToken)) return false
    return true
}

private fun isMetadataToken(token: String): Boolean = token in IGNORED_BRACKET_TAGS ||
    HEX_HASH.matches(token) ||
    RESOLUTION_TAG.matches(token) ||
    BIT_DEPTH_TAG.matches(token) ||
    DIGITS_ONLY.matches(token)

private fun trailingHyphenGroup(releaseName: String): String? {
    var cleaned = releaseName
    while (true) {
        val next = cleaned
            .replace(TRAILING_EXTENSION, "")
            .replace(TRAILING_BRACKETED, "")
            .replace(TRAILING_UPLOADER_SUFFIX, "")
            .trimEnd(' ', '.', '_')
        if (next == cleaned) break
        cleaned = next
    }
    val match = TRAILING_HYPHEN_GROUP.find(cleaned) ?: return null
    val prefix = cleaned.substring(0, match.range.first)
    if (prefix.none { it == '.' || it == ' ' || it == '_' || it == ']' || it == ')' }) return null
    val candidate = match.groupValues[1]
    if (!HAS_LETTER.containsMatchIn(candidate)) return null
    val lower = candidate.lowercase()
    if (lower in IGNORED_HYPHEN_SUFFIXES) return null
    if (HEX_HASH.matches(lower)) return null
    if (RESOLUTION_TAG.matches(lower)) return null
    if (BIT_DEPTH_TAG.matches(lower)) return null
    return lower
}
