package life.os.mobile.jarvis

enum class JarvisConnection {
    Disconnected,
    Preview,
}

data class JarvisMessage(
    val id: String,
    val role: String,
    val content: String,
    val kind: String = "text",
    val preview: Boolean = false,
)

data class JarvisReply(
    val content: String,
    val kind: String,
    val preview: Boolean,
    val connection: JarvisConnection,
)

interface JarvisGateway {
    val connection: JarvisConnection
    suspend fun reply(prompt: String): JarvisReply
}

class DisconnectedJarvisGateway : JarvisGateway {
    override val connection = JarvisConnection.Disconnected

    override suspend fun reply(prompt: String): JarvisReply = JarvisReply(
        content = "JARVIS AI is not connected. This screen is ready for the later AI integration. No model was called, and no answer was generated from your LIFE OS records.",
        kind = "status",
        preview = false,
        connection = connection,
    )
}

class PreviewJarvisGateway : JarvisGateway {
    override val connection = JarvisConnection.Preview

    override suspend fun reply(prompt: String): JarvisReply {
        val structured = prompt.contains("code", ignoreCase = true) || prompt.contains("plan", ignoreCase = true)
        val body = if (structured) {
            "Preview only. No model was called.\n\n```text\nRequested: $prompt\nStatus: interface demonstration\n```"
        } else {
            "Preview only. No model was called.\n\nYou typed: $prompt"
        }
        return JarvisReply(body, if (structured) "structured" else "text", preview = true, connection = connection)
    }
}

object JarvisPrompts {
    val suggested = listOf(
        "Show today’s plan",
        "Summarize this month’s spending",
        "What EMI is due soon?",
        "How are my savings goals?",
    )
}
