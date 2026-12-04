package dev.daloni.aqw.provider

object Redactor {
    private val sensitiveHeaders = Regex("(?im)\\b(authorization|cookie|chatgpt-account-id)\\s*:[^\\r\\n]*")
    private val tokenFields = Regex("""(?i)("(?:access|refresh|id)_?token"\s*:\s*)"(?:\\.|[^"\\])*"""")
    private val bearer = Regex("(?i)\\bBearer\\s+[A-Za-z0-9._~+/-]+=*")
    private val tokens = Regex("\\b(?:sk-ant-[\\w-]+|rt_[\\w-]+|eyJ[\\w-]+\\.[\\w-]+\\.[\\w-]*)")

    fun redact(text: String): String {
        val headersRedacted = sensitiveHeaders.replace(text) { match -> "${match.groupValues[1]}: [REDACTED]" }
        val fieldsRedacted = tokenFields.replace(headersRedacted) { match -> "${match.groupValues[1]}\"[REDACTED]\"" }
        return tokens.replace(bearer.replace(fieldsRedacted, "[REDACTED]"), "[REDACTED]")
    }
}
