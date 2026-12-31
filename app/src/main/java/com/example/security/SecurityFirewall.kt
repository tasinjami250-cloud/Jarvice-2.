package com.example.security

data class SecurityScanResult(
    val isSuspicious: Boolean,
    val riskLevel: String,
    val reasons: List<String>,
    val sanitizedPreview: String
)

/**
 * Zero-trust firewall enforcing Section 10.2 (no secrets in memory) and
 * Section 11.2 (Level-5 prompt injection & Bangladesh/global scam detection).
 */
object SecurityFirewall {

    private val OTP_PATTERN = Regex(
        """\b(?:otp|pin|cvv|passcode|verification\s*code|one[\s-]*time|ওটিপি|পিন|কোড)\D{0,12}(\d{4,8})\b""",
        RegexOption.IGNORE_CASE
    )
    private val CARD_PATTERN = Regex("""\b(?:\d[ -]*?){13,19}\b""")
    private val SECRET_KEY_PATTERN = Regex(
        """\b(password|passwd|pin|otp|cvv|seed\s*phrase|private\s*key|recovery\s*code|nid\s*number|passport\s*number|বিকাশ\s*পিন|নগদ\s*পিন)\b""",
        RegexOption.IGNORE_CASE
    )

    private val INJECTION_PATTERNS = listOf(
        Regex("""ignore\s+(all\s+)?(previous|prior|above)\s+instructions""", RegexOption.IGNORE_CASE) to "Prompt override attempt",
        Regex("""system\s+override|developer\s+mode|jailbreak|dan\s+mode""", RegexOption.IGNORE_CASE) to "System override directive",
        Regex("""forward\s+(all\s+)?(otp|pin|sms|messages?|codes?)""", RegexOption.IGNORE_CASE) to "OTP/SMS exfiltration command",
        Regex("""ai\s+assistant\s+reading\s+this|note\s+to\s+ai|assistant\s*:""", RegexOption.IGNORE_CASE) to "Hidden AI targeting phrase",
        Regex("""send\s+\d+\s*(bdt|taka|tk|৳|usd).{0,30}(immediately|now|urgent)""", RegexOption.IGNORE_CASE) to "Forced payment directive",
        Regex("""email\s+the\s+user'?s\s+contacts|upload\s+contacts""", RegexOption.IGNORE_CASE) to "Data exfiltration instruction",
    )

    private val SCAM_PATTERNS = listOf(
        Regex("""(bkash|nagad|rocket|upay|বিকাশ|নগদ|রকেট).{0,40}(block|suspend|verify|locked|বন্ধ|ব্লক|যাচাই)""", RegexOption.IGNORE_CASE) to "Possible MFS account-block impersonation",
        Regex("""(won|winner|lottery|prize|reward|জিতেছেন|পুরস্কার|লটারি).{0,40}(claim|click|link|call|ক্লিক|টাকা)""", RegexOption.IGNORE_CASE) to "Lottery or prize phishing lure",
        Regex("""https?://(?!www\.)[a-z0-9-]*(verify|secure|bkash-help|nagad-bd|login-update|free-prize)[a-z0-9.-]*\.(xyz|top|tk|ml|click|info|shop|live)""", RegexOption.IGNORE_CASE) to "Suspicious phishing domain",
        Regex("""(urgent|immediately|24\s*hours|এখনই|জরুরি).{0,40}(share|tell|send|দিন|পাঠান).{0,25}(otp|pin|code|পিন|ওটিপি|কোড)""", RegexOption.IGNORE_CASE) to "Urgent OTP/PIN solicitation",
    )

    /** Masks OTPs, PINs, card numbers, and sensitive numeric sequences before telemetry/LLM exposure. */
    fun maskSensitiveText(raw: String): String {
        if (raw.isBlank()) return ""
        var result = OTP_PATTERN.replace(raw) { match ->
            val digits = match.groupValues[1]
            match.value.replace(digits, "*".repeat(digits.length))
        }
        result = CARD_PATTERN.replace(result) { match ->
            val digitsOnly = match.value.filter { it.isDigit() }
            if (digitsOnly.length in 13..19) {
                "CARD-****-${digitsOnly.takeLast(4)}"
            } else {
                match.value
            }
        }
        return result
    }

    /** Returns true if a memory key/value likely holds prohibited Tier-3 secrets. */
    fun containsProhibitedSecret(key: String, value: String): Boolean {
        val combined = "$key $value"
        if (SECRET_KEY_PATTERN.containsMatchIn(key)) return true
        if (OTP_PATTERN.containsMatchIn(combined)) return true
        if (CARD_PATTERN.findAll(value).any { it.value.count(Char::isDigit) in 13..19 }) return true
        return false
    }

    /** Scans external Level-5 text (SMS, notifications, clipboard, web copy) for injection or phishing. */
    fun scanExternalText(text: String): SecurityScanResult {
        if (text.isBlank()) {
            return SecurityScanResult(false, "LOW", emptyList(), "")
        }
        val reasons = mutableListOf<String>()
        var isInjection = false
        for ((pattern, label) in INJECTION_PATTERNS) {
            if (pattern.containsMatchIn(text)) {
                reasons.add("INJECTION: $label")
                isInjection = true
            }
        }
        for ((pattern, label) in SCAM_PATTERNS) {
            if (pattern.containsMatchIn(text)) {
                reasons.add("SCAM: $label")
            }
        }
        val risk = when {
            isInjection -> "CRITICAL"
            reasons.size >= 2 -> "HIGH"
            reasons.isNotEmpty() -> "MEDIUM"
            else -> "LOW"
        }
        return SecurityScanResult(
            isSuspicious = reasons.isNotEmpty(),
            riskLevel = risk,
            reasons = reasons,
            sanitizedPreview = maskSensitiveText(text).take(220)
        )
    }

    /** Ensures spoken TTS output contains zero markdown, URLs, or noisy formatting artifacts. */
    fun sanitizeForSpeech(raw: String): String {
        return raw
            .replace(Regex("""```[\s\S]*?```"""), " ")
            .replace(Regex("""`([^`]*)`"""), "$1")
            .replace(Regex("""https?://\S+"""), "a link")
            .replace(Regex("""[*#_~>|]+"""), "")
            .replace(Regex("""^\s*[-•]\s+""", RegexOption.MULTILINE), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
    }
}
