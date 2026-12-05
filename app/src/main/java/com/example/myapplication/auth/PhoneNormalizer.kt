package com.example.myapplication.auth

object PhoneNormalizer {

    private val VALID_ID_PHONE_REGEX = Regex("""^\+62\d{8,13}$""")
    private val STRIP_CHARS_REGEX = Regex("""[\s\-()]""")

    fun normalize(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().replace(STRIP_CHARS_REGEX, "")
        val normalized = when {
            cleaned.startsWith("+62") -> cleaned
            cleaned.startsWith("62") -> "+$cleaned"
            cleaned.startsWith("08") -> "+62${cleaned.substring(1)}"
            else -> return null
        }
        return normalized.takeIf { VALID_ID_PHONE_REGEX.matches(it) }
    }

    fun isValid(raw: String?): Boolean = normalize(raw) != null
}
