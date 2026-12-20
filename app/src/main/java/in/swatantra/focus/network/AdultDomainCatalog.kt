package `in`.swatantra.focus.network

/**
 * Deterministic, fail-closed on-device domain filter protecting Focus & Adult Shield.
 * Combines explicit adult hosts/TLDs, unfiltered DoH bypass resolvers, and user-toggled distraction APIs.
 */
object AdultDomainCatalog {

    const val ADGUARD_FAMILY_HOST = "family.adguard-dns.com"
    const val ADGUARD_FAMILY_IP_PRIMARY = "94.140.14.15"
    const val ADGUARD_FAMILY_IP_SECONDARY = "94.140.15.16"
    const val CLEANBROWSING_FAMILY_IP = "185.228.168.168"

    private val adultExactAndSuffixDomains = setOf(
        "pornhub.com", "pornhubpremium.com", "xvideos.com", "xvideos2.com", "xnxx.com",
        "xnxx2.com", "xhamster.com", "xhamster2.com", "xhamsterlive.com", "redtube.com",
        "youporn.com", "tube8.com", "spankbang.com", "eporner.com", "brazzers.com",
        "realitykings.com", "bangbros.com", "naughtyamerica.com", "onlyfans.com",
        "fansly.com", "chaturbate.com", "stripchat.com", "bongacams.com", "livejasmin.com",
        "camsoda.com", "myfreecams.com", "cam4.com", "erome.com", "rule34.xxx",
        "rule34.paheal.net", "nhentai.net", "hanime.tv", "hentaihaven.xxx", "hitomi.la",
        "e-hentai.org", "exhentai.org", "gelbooru.com", "danbooru.donmai.us", "beeg.com",
        "tnaflix.com", "drtuber.com", "txxx.com", "hclips.com", "upornia.com", "vjav.com",
        "missav.com", "missav.ws", "javhd.com", "javbus.com", "fapello.com", "coomer.su",
        "kemono.su", "simpcity.su", "motherless.com", "efukt.com", "heavy-r.com",
        "theync.com", "hqporner.com", "sxyprn.com", "daftsex.com", "ixxx.com",
        "ok.xxx", "porntrex.com", "youjizz.com", "empflix.com", "nuvid.com",
        "extremetube.com", "keezmovies.com", "sunporno.com", "4tube.com", "fux.com",
        "pornerbros.com", "pornone.com", "fuq.com", "porn.com", "sex.com", "xxx.com",
        "alohatube.com", "lobstertube.com", "gotporn.com", "thumbzilla.com", "xxnx.com"
    )

    private val adultTlds = setOf(".xxx", ".porn", ".adult", ".sex", ".sexy", ".cam")

    /**
     * Strict explicit tokens matched against individual DNS host labels only (not inside unrelated substrings
     * like "middlesex.ac.uk" or "essex.gov.uk") or exact adult domain indicators.
     */
    private val strictExplicitLabelTokens = setOf(
        "porn", "porno", "pornhub", "xvideos", "xnxx", "xhamster", "redtube", "youporn",
        "chaturbate", "stripchat", "spankbang", "brazzers", "onlyfans", "hentai", "rule34",
        "nhentai", "camgirl", "livejasmin", "bongacams", "fapello", "eporner", "youjizz",
        "porntrex", "xporn", "sexvideo", "nudes", "nsfw", "xxx"
    )

    /**
     * Unfiltered public DoH/DoT resolver endpoints blocked while Adult Shield is active
     * so browsers cannot sidestep family.adguard-dns.com using internal Chrome Secure DNS.
     */
    private val unfilteredDohBypassHosts = setOf(
        "dns.google", "dns.google.com", "8888.google",
        "cloudflare-dns.com", "1dot1dot1dot1.cloudflare-dns.com", "mozilla.cloudflare-dns.com",
        "chrome.cloudflare-dns.com", "dns.quad9.net", "dns9.quad9.net", "dns10.quad9.net",
        "dns11.quad9.net", "doh.opendns.com", "dns.nextdns.io", "doh.cleanbrowsing.org",
        "dns.adguard.com", "dns-unfiltered.adguard.com", "unfiltered.adguard-dns.com"
    )

    private val shortFormDistractionHosts = setOf(
        "tiktok.com", "tiktokv.com", "tiktokcdn.com", "musical.ly", "byteoversea.com",
        "ibytedtos.com", "muscdn.com"
    )

    private val fullDistractionDomainMap = mapOf(
        "com.instagram.android" to setOf("instagram.com", "i.instagram.com", "cdninstagram.com"),
        "com.zhiliaoapp.musically" to shortFormDistractionHosts,
        "com.ss.android.ugc.trill" to shortFormDistractionHosts,
        "com.snapchat.android" to setOf("snapchat.com", "sc-cdn.net", "snapkit.co"),
        "com.reddit.frontpage" to setOf("reddit.com", "redd.it", "redditmedia.com", "redditstatic.com"),
        "com.twitter.android" to setOf("twitter.com", "x.com", "twimg.com", "t.co"),
        "com.netflix.mediaclient" to setOf("netflix.com", "nflxvideo.net", "nflximg.net")
    )

    fun normalizeHost(raw: String): String {
        return raw.trim().trimEnd('.').lowercase()
    }

    fun isAdultDomain(rawHost: String): Boolean {
        val host = normalizeHost(rawHost)
        if (host.isEmpty()) return false

        for (tld in adultTlds) {
            if (host.endsWith(tld)) return true
        }
        if (matchesDomainSet(host, adultExactAndSuffixDomains)) return true

        val labels = host.split('.')
        for (label in labels) {
            if (label in strictExplicitLabelTokens) return true
        }
        return false
    }

    fun isUnfilteredDohBypass(rawHost: String): Boolean {
        val host = normalizeHost(rawHost)
        return host.isNotEmpty() && matchesDomainSet(host, unfilteredDohBypassHosts)
    }

    fun shouldSinkholeDomain(
        rawHost: String,
        adultShieldActive: Boolean,
        strictFocusActive: Boolean,
        blockedPackages: Set<String> = emptySet(),
        customBlockedHosts: Set<String> = emptySet(),
    ): Boolean {
        val host = normalizeHost(rawHost)
        if (host.isEmpty()) return false

        // Never sinkhole our own Family DNS server resolution!
        if (host == ADGUARD_FAMILY_HOST || host.endsWith(".$ADGUARD_FAMILY_HOST")) {
            return false
        }

        if (adultShieldActive) {
            if (isAdultDomain(host)) return true
            if (isUnfilteredDohBypass(host)) return true
        }

        if (matchesDomainSet(host, customBlockedHosts)) {
            return true
        }

        if (strictFocusActive) {
            for (pkg in blockedPackages) {
                val domains = fullDistractionDomainMap[pkg] ?: continue
                if (matchesDomainSet(host, domains)) return true
            }
        }
        return false
    }

    fun containsAdultUrlOrBypassPattern(rawInput: String): Boolean {
        val lower = rawInput.trim().lowercase()
        if (lower.isEmpty()) return false
        if (lower.contains("chrome://flags") || lower.contains("chrome://settings/security")) {
            return true
        }
        val cleanHostCandidate = lower
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore(':')
        if (isAdultDomain(cleanHostCandidate)) return true

        val searchTokens = lower.split(' ', '+', '%', '=', '&', '/', '.', '-', '_')
        for (token in searchTokens) {
            if (token in strictExplicitLabelTokens) return true
        }
        return false
    }

    fun containsCustomBlockedDomain(rawInput: String, customBlockedHosts: Set<String>): Boolean {
        if (customBlockedHosts.isEmpty()) return false
        val lower = rawInput.trim().lowercase()
        if (lower.isEmpty()) return false
        val cleanHostCandidate = lower
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore(':')
        return matchesDomainSet(normalizeHost(cleanHostCandidate), customBlockedHosts)
    }

    private fun matchesDomainSet(host: String, domainSet: Set<String>): Boolean {
        var cursor = host
        while (cursor.isNotEmpty()) {
            if (cursor in domainSet) return true
            val dot = cursor.indexOf('.')
            if (dot < 0 || dot + 1 >= cursor.length) break
            cursor = cursor.substring(dot + 1)
        }
        return false
    }
}
