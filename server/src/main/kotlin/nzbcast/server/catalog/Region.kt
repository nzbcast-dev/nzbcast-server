package nzbcast.server.catalog

import java.util.Locale

/**
 * The country whose streaming services decide which titles are listed (NZBCAST_REGION): one of the regions TMDB has
 * watch providers for. [code] is ISO 3166-1, such as "US".
 */
@ConsistentCopyVisibility
data class Region private constructor(val code: String) {
    val label: String get() = Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.ENGLISH)

    companion object {
        val DEFAULT: Region = Region("US")

        /** TMDB's watch/providers/regions, by name. */
        val entries: List<Region> = (
            "AD AE AG AL AO AR AT AU AZ BA BB BE BF BG BH BM BO BR BS BY BZ CA CD CH CI CL CM CO CR CU CV CY CZ DE DK " +
                "DO DZ EC EE EG ES FI FJ FR GB GF GH GI GP GQ GR GT GY HK HN HR HU ID IE IL IN IQ IS IT JM JO JP KE " +
                "KR KW LB LC LI LT LU LV LY MA MC MD ME MG MK ML MT MU MW MX MY MZ NE NG NI NL NO NZ OM PA PE PF PG " +
                "PH PK PL PS PT PY QA RO RS RU SA SC SE SG SI SK SM SN SV TC TD TH TN TR TT TW TZ UA UG US UY VA VE " +
                "XK YE ZA ZM ZW"
            )
            .split(" ")
            .map(::Region)
            .sortedBy { it.label }

        /** Null for a code TMDB has no watch providers for. */
        fun fromCode(code: String): Region? = entries.firstOrNull {
            it.code.equals(
                other = code.trim(),
                ignoreCase = true,
            )
        }

        /** [DEFAULT] when the setting is blank or unknown. */
        fun fromSetting(value: String?): Region = value?.let(::fromCode) ?: DEFAULT
    }
}
