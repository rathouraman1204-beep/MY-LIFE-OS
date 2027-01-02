package life.os.mobile.jarvis

import life.os.mobile.core.cloud.CloudSession
import life.os.mobile.core.database.AccountEntity
import life.os.mobile.core.database.JarvisMessageEntity

sealed class AiTurn {
    data class Finance(val draft: FinanceDraft) : AiTurn()
    data class Reply(val text: String) : AiTurn()
}

/** Routes a JARVIS turn. Finance stays on the phone. The model never receives database access. */
class AmaxAiService(
    private val session: CloudSession,
    private val cloud: JarvisCloudClient = JarvisCloudClient(),
) {
    fun route(prompt: String, today: String, accounts: List<AccountEntity>, history: List<JarvisMessageEntity>): AiTurn {
        FinanceSpeech.parse(prompt, today, accounts)?.let { return AiTurn.Finance(it) }
        if (CloudSession.uiTestSignedIn) {
            return AiTurn.Reply("JARVIS test mode does not call the AI service.")
        }
        val refresh = session.ensureFreshSession()
        val token = session.accessToken()
        if (token.isNullOrBlank()) return AiTurn.Reply(refresh ?: "Sign in to use JARVIS AI.")
        val lookup = SearchNeed.lookup(prompt)
        val prior = if (lookup.isEmpty()) {
            history.takeLast(8).map { it.role to it.content }
        } else {
            emptyList()
        }
        val answer = cloud.ask(token, prompt, prior, lookup)
        if (answer.error != null) return AiTurn.Reply(answer.error)
        if (answer.text.isBlank()) return AiTurn.Reply("The AI service returned an empty answer.")
        val citations = if (answer.sources.isEmpty()) "" else buildString {
            append("\n\nSources:")
            answer.sources.forEach { (title, url) -> append("\n$title\n$url") }
        }
        return AiTurn.Reply(answer.text.trim() + citations)
    }
}
