package core.service

import core.models.EntryIcon
import core.models.PasswordCategory

/**
 * Guesses how to organize a login from its name and website: a group, tags, an icon, a category and, when the
 * import has no URL, the site's usual address. Used when importing from managers that have none of these.
 */
object SiteClassifier {

    data class Guess(
        val group: String = "",
        val tags: List<String> = emptyList(),
        val icon: EntryIcon? = null,
        val category: PasswordCategory? = null,
        /** Usual address of a known site, e.g. "https://www.facebook.com"; empty when unknown. */
        val url: String = "",
        /** Proper spelling of a known site's name ("Instagram" for "instagram"); empty when unknown. */
        val displayName: String = "",
    )

    /**
     * @param keywords Lowercase words or phrases looked for in the name, or labels looked for in the host
     *   ("steampowered" matches store.steampowered.com).
     */
    private class Rule(
        val keywords: List<String>,
        val group: String,
        val icon: EntryIcon,
        val category: PasswordCategory? = null,
        val tags: List<String> = emptyList(),
        val domain: String = "",
        val displayName: String = "",
    )

    private fun rule(
        vararg keywords: String, group: String, icon: EntryIcon, category: PasswordCategory? = null,
        tags: List<String> = emptyList(), domain: String = "", name: String = ""
    ) = Rule(keywords.toList(), group, icon, category, tags, domain, name)

    private const val SOCIAL = "Social"
    private const val EMAIL = "Email"
    private const val GAMING = "Gaming"
    private const val SHOPPING = "Shopping"
    private const val FINANCE = "Finance"
    private const val DEV = "Development"
    private const val AI = "AI"
    private const val MEDIA = "Entertainment"
    private const val CLOUD = "Cloud storage"
    private const val ACCOUNTS = "Accounts"
    private const val WORK = "Work"
    private const val EDUCATION = "Education"
    private const val TOOLS = "Tools"
    private const val TRAVEL = "Travel"
    private const val GOVERNMENT = "Government"
    private const val NETWORK = "Network"

    // More specific rules come first: "gmail" before "google", "aws" before "amazon".
    private val rules = listOf(
        // Email
        rule("gmail", group = EMAIL, icon = EntryIcon.EMAIL, category = PasswordCategory.EMAIL, domain = "mail.google.com", name = "Gmail"),
        rule("outlook", "hotmail", "live.com", group = EMAIL, icon = EntryIcon.EMAIL, category = PasswordCategory.EMAIL, domain = "outlook.live.com", name = "Outlook"),
        rule("yahoo", group = EMAIL, icon = EntryIcon.EMAIL, category = PasswordCategory.EMAIL, domain = "mail.yahoo.com", name = "Yahoo Mail"),
        rule("protonmail", "proton", group = EMAIL, icon = EntryIcon.EMAIL, category = PasswordCategory.EMAIL, domain = "proton.me", name = "Proton"),
        rule("gmx", "zoho mail", "aol", "tutanota", "tuta", group = EMAIL, icon = EntryIcon.EMAIL, category = PasswordCategory.EMAIL),

        // Development (before "amazon" and "google")
        rule("aws", "amazon web services", group = DEV, icon = EntryIcon.SERVER, tags = listOf("dev", "cloud"), domain = "aws.amazon.com", name = "AWS"),
        rule("github", group = DEV, icon = EntryIcon.TERMINAL, tags = listOf("dev"), domain = "github.com", name = "GitHub"),
        rule("gitlab", group = DEV, icon = EntryIcon.TERMINAL, tags = listOf("dev"), domain = "gitlab.com", name = "GitLab"),
        rule("bitbucket", "atlassian", "jira", "stackoverflow", "stack overflow", "npm", "npmjs", "docker", "jetbrains", "postman", "sentry",
            group = DEV, icon = EntryIcon.TERMINAL, tags = listOf("dev")),
        rule("azure", "google cloud", "gcp", "digitalocean", "heroku", "vercel", "netlify", "cloudflare", "firebase", "supabase", "railway",
            group = DEV, icon = EntryIcon.SERVER, tags = listOf("dev", "cloud")),

        // AI
        rule("chatgpt", "openai", group = AI, icon = EntryIcon.STAR, tags = listOf("ai"), domain = "chatgpt.com", name = "ChatGPT"),
        rule("claude", "anthropic", "gemini", "midjourney", "perplexity", "copilot", group = AI, icon = EntryIcon.STAR, tags = listOf("ai")),

        // Social and messaging
        rule("facebook", group = SOCIAL, icon = EntryIcon.CHAT, category = PasswordCategory.SOCIAL_MEDIA, domain = "www.facebook.com", name = "Facebook"),
        rule("instagram", group = SOCIAL, icon = EntryIcon.CHAT, category = PasswordCategory.SOCIAL_MEDIA, domain = "www.instagram.com", name = "Instagram"),
        rule("twitter", "x.com", group = SOCIAL, icon = EntryIcon.CHAT, category = PasswordCategory.SOCIAL_MEDIA, domain = "x.com", name = "X (Twitter)"),
        rule("tiktok", group = SOCIAL, icon = EntryIcon.CHAT, category = PasswordCategory.SOCIAL_MEDIA, domain = "www.tiktok.com", name = "TikTok"),
        rule("linkedin", group = SOCIAL, icon = EntryIcon.CHAT, category = PasswordCategory.SOCIAL_MEDIA, tags = listOf("jobs"), domain = "www.linkedin.com", name = "LinkedIn"),
        rule("reddit", group = SOCIAL, icon = EntryIcon.CHAT, category = PasswordCategory.SOCIAL_MEDIA, domain = "www.reddit.com", name = "Reddit"),
        rule("snapchat", "pinterest", "tumblr", "threads", "mastodon", "bluesky",
            group = SOCIAL, icon = EntryIcon.CHAT, category = PasswordCategory.SOCIAL_MEDIA),
        rule("discord", group = SOCIAL, icon = EntryIcon.CHAT, category = PasswordCategory.SOCIAL_MEDIA, tags = listOf("messaging"), domain = "discord.com", name = "Discord"),
        rule("whatsapp", "telegram", "messenger", "skype", "slack", "signal", "viber",
            group = SOCIAL, icon = EntryIcon.CHAT, category = PasswordCategory.SOCIAL_MEDIA, tags = listOf("messaging")),

        // Gaming
        rule("steam", "steampowered", "steamcommunity", group = GAMING, icon = EntryIcon.GAME, category = PasswordCategory.GAMING, domain = "store.steampowered.com", name = "Steam"),
        rule("epic games", "epicgames", group = GAMING, icon = EntryIcon.GAME, category = PasswordCategory.GAMING, domain = "www.epicgames.com", name = "Epic Games"),
        rule("rockstar", "rockstargames", group = GAMING, icon = EntryIcon.GAME, category = PasswordCategory.GAMING, domain = "www.rockstargames.com"),
        rule("ubisoft", "uplay", "ea games", "e.a games", "ea.com", "origin", "battle.net", "blizzard", "riot", "league of legends", "valorant",
            "xbox", "playstation", "psn", "nintendo", "gog", "roblox", "minecraft", "mojang", "garena", "twitch",
            group = GAMING, icon = EntryIcon.GAME, category = PasswordCategory.GAMING),

        // Shopping
        rule("amazon", group = SHOPPING, icon = EntryIcon.SHOP, category = PasswordCategory.E_COMMERCE, domain = "www.amazon.com", name = "Amazon"),
        rule("aliexpress", group = SHOPPING, icon = EntryIcon.SHOP, category = PasswordCategory.E_COMMERCE, domain = "www.aliexpress.com", name = "AliExpress"),
        rule("ebay", group = SHOPPING, icon = EntryIcon.SHOP, category = PasswordCategory.E_COMMERCE, domain = "www.ebay.com", name = "eBay"),
        rule("alibaba", "etsy", "walmart", "shein", "temu", "wish", "redbubble", "daraz", "jumia", "bestbuy", "ikea", "zalando", "shopify",
            group = SHOPPING, icon = EntryIcon.SHOP, category = PasswordCategory.E_COMMERCE),

        // Finance
        rule("paypal", group = FINANCE, icon = EntryIcon.MONEY, category = PasswordCategory.BANKING, tags = listOf("payments"), domain = "www.paypal.com", name = "PayPal"),
        rule("stripe", "wise", "revolut", "payoneer", "skrill", "western union", "moneygram",
            group = FINANCE, icon = EntryIcon.MONEY, category = PasswordCategory.BANKING, tags = listOf("payments")),
        rule("binance", "coinbase", "kraken", "bybit", "kucoin", "metamask", "crypto", "bitcoin", "ledger", "trezor",
            group = FINANCE, icon = EntryIcon.MONEY, category = PasswordCategory.BANKING, tags = listOf("crypto")),
        rule("visa", "mastercard", "amex", "credit card", "debit card",
            group = FINANCE, icon = EntryIcon.BANK, category = PasswordCategory.BANKING, tags = listOf("cards")),
        rule("bank", "banking", "banque", "sbm", "mcb", "absa", "hsbc", "barclays", "chase", "citibank", "wells fargo",
            "standard chartered", "santander", "bnp", "ing",
            group = FINANCE, icon = EntryIcon.BANK, category = PasswordCategory.BANKING, tags = listOf("banking")),

        // Entertainment
        rule("netflix", group = MEDIA, icon = EntryIcon.CAMERA, tags = listOf("streaming"), domain = "www.netflix.com", name = "Netflix"),
        rule("spotify", group = MEDIA, icon = EntryIcon.STAR, tags = listOf("music"), domain = "open.spotify.com", name = "Spotify"),
        rule("youtube", "disney", "hulu", "prime video", "crunchyroll", "hbo", "max.com", "paramount",
            group = MEDIA, icon = EntryIcon.CAMERA, tags = listOf("streaming")),
        rule("deezer", "soundcloud", "apple music", "tidal", group = MEDIA, icon = EntryIcon.STAR, tags = listOf("music")),

        // Cloud storage
        rule("google drive", "dropbox", "onedrive", "mega", "box.com", "pcloud", group = CLOUD, icon = EntryIcon.DISK, tags = listOf("cloud")),

        // Accounts
        rule("apple id", "appleid", "icloud", "apple", group = ACCOUNTS, icon = EntryIcon.APPLE, domain = "account.apple.com", name = "Apple ID"),
        rule("microsoft", "office 365", "microsoft 365", group = ACCOUNTS, icon = EntryIcon.ACCOUNT, domain = "account.microsoft.com"),
        rule("google", group = ACCOUNTS, icon = EntryIcon.ACCOUNT, domain = "myaccount.google.com", name = "Google"),
        rule("samsung", "xiaomi", "huawei", group = ACCOUNTS, icon = EntryIcon.PHONE),

        // Work and jobs
        rule("myjob", "indeed", "glassdoor", "upwork", "fiverr", "freelancer", group = WORK, icon = EntryIcon.IDENTITY, tags = listOf("jobs")),
        rule("zoom", "teams", "notion", "trello", "asana", "canva", "figma", "adobe", group = WORK, icon = EntryIcon.TOOL),

        // Education
        rule("acca", "accaglobal", group = EDUCATION, icon = EntryIcon.BOOK, category = PasswordCategory.EDUCATION, domain = "www.accaglobal.com", name = "ACCA"),
        rule("zlibrary", "z-library", "z library", group = EDUCATION, icon = EntryIcon.BOOK, category = PasswordCategory.EDUCATION, tags = listOf("books")),
        rule("coursera", "udemy", "edx", "khan academy", "duolingo", "moodle", "brilliant", "chegg", "quizlet", "university",
            "college", "school", "campus", group = EDUCATION, icon = EntryIcon.BOOK, category = PasswordCategory.EDUCATION),

        // Tools and remote access
        rule("parsec", "anydesk", "teamviewer", "rustdesk", "chrome remote desktop",
            group = TOOLS, icon = EntryIcon.COMPUTER, tags = listOf("remote")),

        // Travel
        rule("booking.com", "airbnb", "expedia", "uber", "bolt", "tripadvisor", group = TRAVEL, icon = EntryIcon.HOME),

        // Government
        rule("mra", "government", "govmu", group = GOVERNMENT, icon = EntryIcon.IDENTITY, tags = listOf("government")),

        // Home network
        rule("router", "wifi", "wi-fi", "modem", group = NETWORK, icon = EntryIcon.WIFI),
    )

    /** The best guess for a login named [name] at [url] (either may be empty). */
    fun classify(name: String, url: String): Guess {
        val words = normalize(name)
        val host = hostOf(url)
        val match = rules.firstOrNull { rule -> rule.keywords.any { matchesName(words, it) || matchesHost(host, it) } }
        if (match != null) {
            // Only respell a name that is just the site's name ("instagram", "Paypal"), never "SBM Visa Card".
            val bare = name.trim()
            val respell = match.displayName.isNotEmpty() &&
                    (bare.equals(match.displayName, ignoreCase = true) || match.keywords.any { bare.equals(it, ignoreCase = true) })
            return Guess(
                group = match.group,
                tags = match.tags,
                icon = match.icon,
                category = match.category,
                url = match.domain.takeIf { it.isNotEmpty() }?.let { "https://$it" }.orEmpty(),
                displayName = if (respell) match.displayName else "",
            )
        }
        return when {
            host.endsWith(".edu") || Regex("""\.(ac|edu)\.[a-z]{2}$""").containsMatchIn(host) ->
                Guess(EDUCATION, icon = EntryIcon.BOOK, category = PasswordCategory.EDUCATION)
            host.endsWith(".gov") || Regex("""\.(gov|govmu)\.[a-z]{2}$""").containsMatchIn(host) || host.endsWith(".govmu.org") ->
                Guess(GOVERNMENT, tags = listOf("government"), icon = EntryIcon.IDENTITY)
            host.isNotEmpty() -> Guess(icon = EntryIcon.WEB)
            else -> Guess()
        }
    }

    /** True if [url] looks like a web address (has a host with a dot and no spaces). */
    fun looksLikeUrl(url: String): Boolean {
        val value = url.trim()
        if (value.isEmpty() || value.any { it.isWhitespace() } || '\\' in value) return false
        return hostOf(value).let { it.contains('.') && it.all { c -> c.isLetterOrDigit() || c == '.' || c == '-' } }
    }

    /** Adds https:// to a bare address such as "example.com". */
    fun withScheme(url: String): String = url.trim().let { if ("://" in it) it else "https://$it" }

    fun hostOf(url: String): String =
        if (url.isBlank()) ""
        else runCatching { java.net.URI(withScheme(url)).host.orEmpty().lowercase().removePrefix("www.") }.getOrDefault("")

    /** Lowercase words of a name, with punctuation other than "." and "-" turned into spaces. */
    private fun normalize(name: String): String =
        " " + name.lowercase().replace(Regex("""[^a-z0-9.\- ]"""), " ").replace(Regex("""\s+"""), " ").trim() + " "

    /** A keyword matches whole words of the name: "sbm" matches "SBM Visa Card" but "ing" doesn't match "Booking". */
    private fun matchesName(words: String, keyword: String): Boolean = " $keyword " in words

    /** A keyword matches a label of the host ("steam" matches steam.com, not steamcommunity) or a domain it contains. */
    private fun matchesHost(host: String, keyword: String): Boolean {
        if (host.isEmpty()) return false
        if ('.' in keyword) return host == keyword || host.endsWith(".$keyword")
        if (' ' in keyword) return false
        return host.split('.').dropLast(1).any { it == keyword }
    }
}
