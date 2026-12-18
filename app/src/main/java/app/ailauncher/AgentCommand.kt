package app.ailauncher

/**
 * Small deterministic command layer for launcher-local actions.
 * Network/LLM planning is intentionally kept separate and will be added later.
 */
sealed interface AgentCommand {
    data class OpenApp(val query: String) : AgentCommand
    data class SetTheme(val theme: LauncherThemeMode) : AgentCommand
    data object OpenSettings : AgentCommand
    data object ShowApps : AgentCommand
    data object Help : AgentCommand
    data class Unknown(val original: String) : AgentCommand
}

enum class LauncherThemeMode { SYSTEM, LIGHT, DARK }

object AgentCommandParser {
    fun parse(input: String): AgentCommand {
        val text = input.trim().lowercase()
        if (text.isBlank()) return AgentCommand.Unknown(input)

        if (text in setOf("помощь", "что ты умеешь", "команды", "help")) {
            return AgentCommand.Help
        }
        if (text.contains("настройк")) return AgentCommand.OpenSettings
        if (text.contains("все приложения") || text.contains("список приложений")) {
            return AgentCommand.ShowApps
        }
        if (text.contains("темн") || text.contains("тёмн")) return AgentCommand.SetTheme(LauncherThemeMode.DARK)
        if (text.contains("светл")) return AgentCommand.SetTheme(LauncherThemeMode.LIGHT)
        if (text.contains("системн") || text.contains("как в системе")) {
            return AgentCommand.SetTheme(LauncherThemeMode.SYSTEM)
        }

        val openPrefixes = listOf("открой ", "запусти ", "открыть ", "запустить ")
        val prefix = openPrefixes.firstOrNull { text.startsWith(it) }
        if (prefix != null) {
            val query = input.trim().drop(prefix.length).trim()
            if (query.isNotBlank()) return AgentCommand.OpenApp(query)
        }
        return AgentCommand.Unknown(input)
    }
}
