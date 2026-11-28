package io.loadify.core.algo.url

/**
 * URL variant normalisation as a data table: host -> rule. Unknown hosts are never
 * rejected; they pass through with only global tracking parameters removed.
 *
 * Lookup is a single hash-map probe on the "bare" host, then an O(segments) path match, so
 * [rewrite] is O(L) in the URL length.
 */
object HostRules {
    private const val UTM_PREFIX = "utm_"
    private const val MAX_DEPTH = 2

    /** Tracking parameters dropped for every host. `ref`, `s`, `t` are host-specific (they mean things elsewhere). */
    private val GLOBAL_TRACKING = setOf(
        "fbclid", "gclid", "dclid", "gbraid", "wbraid", "msclkid", "mc_cid", "mc_eid",
        "igsh", "igshid", "_ga", "yclid", "ttclid",
    )

    /** Short/share hosts whose only job is to redirect (followed before probing). */
    private val SHORTENERS = setOf(
        "bit.ly", "tinyurl.com", "t.co", "goo.gl", "ow.ly", "buff.ly", "is.gd", "rb.gy", "cutt.ly",
        "shorturl.at", "tiny.cc", "lnkd.in", "pin.it", "redd.it", "on.soundcloud.com", "fb.watch",
        "vm.tiktok.com", "vt.tiktok.com",
    )

    private val YT_ID = Regex("[A-Za-z0-9_-]{6,64}")
    private val YT_ID_PATH_PREFIXES = setOf("shorts", "live", "embed", "v", "e")
    private val YT_CHANNEL_PREFIXES = setOf("channel", "c", "user")
    private val IG_TYPES = setOf("reel", "reels", "p", "tv")

    private class Rule(val dropParams: Set<String>, val apply: (WebUrl) -> LinkTarget?)

    private val youtubeRule = Rule(setOf("si", "feature", "pp", "ab_channel", "t", "app", "index"), ::youtube)
    private val instagramRule = Rule(setOf("img_index", "hl"), ::instagram)
    private val tiktokRule = Rule(
        setOf(
            "_r", "_t", "is_from_webapp", "sender_device", "is_copy_url", "web_id", "share_app_id",
            "share_link_id", "share_item_id", "social_share_type", "tt_from", "u_code", "user_id", "lang",
        ),
        ::tiktok,
    )
    private val facebookRule = Rule(
        setOf("mibextid", "rdid", "share_url", "sfnsn", "ref", "__tn__", "__cft__"),
        ::facebook,
    )
    private val xTwitterRule = Rule(setOf("s", "t", "ref_src", "ref_url"), ::xTwitter)
    private val redditRule = Rule(setOf("share_id", "rdt", "ref", "ref_source"), ::reddit)
    private val googleAmpRule = Rule(emptySet(), ::googleAmp)

    private val RULES: Map<String, Rule> = buildMap {
        listOf("youtube.com", "youtu.be", "music.youtube.com", "youtube-nocookie.com").forEach { put(it, youtubeRule) }
        listOf("instagram.com", "instagr.am").forEach { put(it, instagramRule) }
        put("tiktok.com", tiktokRule)
        listOf("facebook.com", "fb.com").forEach { put(it, facebookRule) }
        listOf("x.com", "twitter.com").forEach { put(it, xTwitterRule) }
        listOf("reddit.com", "old.reddit.com", "new.reddit.com").forEach { put(it, redditRule) }
        put("google.com", googleAmpRule)
    }

    /** Applies the rule table to [url]. Never throws. O(L). */
    fun rewrite(url: WebUrl): LinkTarget = rewrite(url, depth = 0)

    /** Host without a leading `www.`, `m.` or `mobile.` (applied once). O(1). */
    fun bareHost(host: String): String {
        for (prefix in BARE_PREFIXES) {
            if (host.startsWith(prefix) && host.length > prefix.length) return host.substring(prefix.length)
        }
        return host
    }

    private val BARE_PREFIXES = listOf("www.", "m.", "mobile.")

    private fun rewrite(url: WebUrl, depth: Int): LinkTarget {
        val bare = bareHost(url.host)
        if (bare in SHORTENERS) return LinkTarget(stripParams(url, emptySet()), LinkKind.REDIRECT)
        val rule = RULES[bare]
        val cleaned = stripParams(url, rule?.dropParams.orEmpty())
        val target = rule?.apply?.invoke(cleaned) ?: return LinkTarget(cleaned, LinkKind.UNKNOWN)
        // AMP unwrapping yields a brand-new URL that deserves its own rule pass (bounded depth).
        return if (target.kind == LinkKind.UNKNOWN && target.probeUrl.host != url.host && depth < MAX_DEPTH) {
            rewrite(target.probeUrl, depth + 1)
        } else {
            target
        }
    }

    private fun stripParams(url: WebUrl, hostSpecific: Set<String>): WebUrl {
        val kept = url.query.filterNot { p ->
            val name = p.name.lowercase()
            name.startsWith(UTM_PREFIX) || name in GLOBAL_TRACKING || name in hostSpecific
        }
        return if (kept.size == url.query.size) url else url.copy(query = kept)
    }

    private fun https(host: String, path: String, vararg params: Pair<String, String>): WebUrl = WebUrl(
        scheme = "https",
        host = host,
        port = null,
        path = path,
        query = params.map { QueryParam(it.first, it.second) },
        fragment = null,
    )

    private fun youtubeWatch(id: String, list: String?, preferAudio: Boolean): LinkTarget? {
        if (!YT_ID.matches(id)) return null
        return LinkTarget(
            probeUrl = https("www.youtube.com", "/watch", "v" to id),
            kind = LinkKind.SINGLE,
            playlistUrl = list?.takeIf { it.isNotBlank() }
                ?.let { https("www.youtube.com", "/playlist", "list" to it) },
            preferAudio = preferAudio,
        )
    }

    private fun youtube(u: WebUrl): LinkTarget? {
        val audio = u.host == "music.youtube.com"
        val segs = u.pathSegments
        val first = segs.firstOrNull() ?: return null
        val list = u.param("list")
        return when {
            bareHost(u.host) == "youtu.be" -> youtubeWatch(first, list, audio)

            first in YT_ID_PATH_PREFIXES && segs.matches(ANY, ANY) -> youtubeWatch(segs[1], list, audio)

            first == "watch" -> u.param("v")?.let { youtubeWatch(it, list, audio) }

            first == "playlist" && list != null ->
                LinkTarget(
                    https("www.youtube.com", "/playlist", "list" to list),
                    LinkKind.PLAYLIST,
                    preferAudio = audio,
                )

            first.startsWith("@") || (first in YT_CHANNEL_PREFIXES && segs.matches(ANY, ANY)) ->
                LinkTarget(https("www.youtube.com", u.path), LinkKind.PLAYLIST)

            segs.matches("clip", ANY) -> LinkTarget(https("www.youtube.com", u.path), LinkKind.SINGLE)

            else -> null
        }
    }

    /** Wildcard for [matches]: any single path segment. */
    private const val ANY = "*"

    /**
     * True when the leading segments equal [pattern] ([ANY] matches one segment). Replaces
     * index arithmetic so rules read like the URL shapes they describe. O(|pattern|).
     */
    private fun List<String>.matches(vararg pattern: String): Boolean =
        size >= pattern.size && pattern.indices.all { pattern[it] == ANY || pattern[it] == this[it] }

    private fun instagram(u: WebUrl): LinkTarget? {
        val segs = u.pathSegments
        fun post(type: String, code: String) = LinkTarget(
            https("www.instagram.com", "/${if (type == "reels") "reel" else type}/$code/"),
            LinkKind.SINGLE,
        )
        val type = segs.firstOrNull()
        val userType = segs.getOrNull(1)
        return when {
            segs.matches("share") -> LinkTarget(u, LinkKind.REDIRECT)
            type in IG_TYPES && segs.matches(ANY, ANY) -> post(segs[0], segs[1])
            userType in IG_TYPES && segs.matches(ANY, ANY, ANY) -> post(segs[1], segs[2])
            segs.matches("stories", ANY, ANY) -> LinkTarget(https("www.instagram.com", u.path), LinkKind.SINGLE)
            else -> null
        }
    }

    private fun tiktok(u: WebUrl): LinkTarget? {
        val segs = u.pathSegments
        val isUser = segs.firstOrNull()?.startsWith("@") == true
        return when {
            segs.matches("t") -> LinkTarget(u, LinkKind.REDIRECT)

            isUser && segs.matches(ANY, "video", ANY) ->
                LinkTarget(https("www.tiktok.com", "/${segs[0]}/video/${segs[2]}"), LinkKind.SINGLE)

            isUser && segs.size == 1 -> LinkTarget(https("www.tiktok.com", u.path), LinkKind.PLAYLIST)

            else -> null
        }
    }

    private fun facebook(u: WebUrl): LinkTarget? {
        val segs = u.pathSegments
        if (segs.isEmpty()) return null
        val canonical = u.copy(scheme = "https", host = "www.facebook.com", port = null, fragment = null)
        return when {
            segs.matches("share") -> LinkTarget(u, LinkKind.REDIRECT)
            segs.matches("reel", ANY) -> LinkTarget(canonical, LinkKind.SINGLE)
            segs.matches("watch") && u.param("v") != null -> LinkTarget(canonical, LinkKind.SINGLE)
            segs.matches(ANY, "videos", ANY) -> LinkTarget(canonical, LinkKind.SINGLE)
            else -> LinkTarget(canonical, LinkKind.UNKNOWN)
        }
    }

    private fun xTwitter(u: WebUrl): LinkTarget {
        val canonical = u.copy(scheme = "https", host = "x.com", port = null, fragment = null)
        val isStatus = u.pathSegments.matches(ANY, "status", ANY)
        return LinkTarget(canonical, if (isStatus) LinkKind.SINGLE else LinkKind.UNKNOWN)
    }

    private fun reddit(u: WebUrl): LinkTarget {
        val segs = u.pathSegments
        if (segs.matches("r", ANY, "s", ANY)) return LinkTarget(u, LinkKind.REDIRECT)
        val canonical = u.copy(scheme = "https", host = "www.reddit.com", port = null, fragment = null)
        val isPost = segs.matches("r", ANY, "comments", ANY)
        return LinkTarget(canonical, if (isPost) LinkKind.SINGLE else LinkKind.UNKNOWN)
    }

    private fun googleAmp(u: WebUrl): LinkTarget? {
        val prefix = "/amp/s/"
        if (!u.path.startsWith(prefix)) return null
        val inner = WebUrl.parse("https://" + u.path.removePrefix(prefix)) ?: return null
        return LinkTarget(inner.copy(query = u.query), LinkKind.UNKNOWN)
    }
}
