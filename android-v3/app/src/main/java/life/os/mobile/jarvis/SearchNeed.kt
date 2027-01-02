package life.os.mobile.jarvis

/** Decides whether a question needs current public information. Private money questions stay local. */
object SearchNeed {
    private val privateText = Regex(
        """\b(my|mine|spent|spend|expense|salary|transaction|password|otp)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val live = Regex(
        """\b(latest|today|current|currently|news|announcement|announcements|recent|search|look up|find|happening|price|weather)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun lookup(prompt: String): String {
        val text = prompt.trim()
        if (text.isEmpty() || privateText.containsMatchIn(text)) return ""
        return if (live.containsMatchIn(text)) "web" else ""
    }
}
