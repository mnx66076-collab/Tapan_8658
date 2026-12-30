package com.example.mikasa.data

sealed class VoiceCommand {
    data object OpenSettings : VoiceCommand()
    data object OpenChat : VoiceCommand()
    data object GoBack : VoiceCommand()
    data object StartCall : VoiceCommand()
    data object EndCall : VoiceCommand()
    data object ClearChat : VoiceCommand()
    data class SetMode(val mode: AgentMode) : VoiceCommand()
    data object Inspect : VoiceCommand()
    data object StopInspect : VoiceCommand()
    data object ShowMap : VoiceCommand()
    data object Repeat : VoiceCommand()
}

object CommandMatcher {
    private val rules: List<Pair<Regex, VoiceCommand>> = listOf(
        Regex("^(open\\s+)?settings$|^सेटिंग$") to VoiceCommand.OpenSettings,
        Regex("^(go\\s+)?back$|^वापस$") to VoiceCommand.GoBack,
        Regex("^(new|clear)\\s+chat$") to VoiceCommand.ClearChat,
        Regex("^(start\\s+)?(live\\s+)?call$|^कॉल$") to VoiceCommand.StartCall,
        Regex("^(end|stop|hang up)( call)?$|^(कॉल )?बंद$") to VoiceCommand.EndCall,
        Regex("^(talk|chat) mode$") to VoiceCommand.SetMode(AgentMode.TALK),
        Regex("^code mode$") to VoiceCommand.SetMode(AgentMode.CODE),
        Regex("^(navigate|nav) mode$") to VoiceCommand.SetMode(AgentMode.NAVIGATE),
        Regex("^(inspect|select)$") to VoiceCommand.Inspect,
        Regex("^(stop inspect|stop select)$") to VoiceCommand.StopInspect,
        Regex("^(read screen|screen map|map)$") to VoiceCommand.ShowMap,
        Regex("^(repeat|read last|दोहराओ)$") to VoiceCommand.Repeat,
        Regex("^(home|chat)$") to VoiceCommand.OpenChat,
    )

    fun match(raw: String): VoiceCommand? {
        val text = raw
            .trim()
            .lowercase()
            .replace(Regex("[?.!,]"), "")
            .replace(Regex("\\s+"), " ")
        if (text.isEmpty() || text.split(" ").size > 5) return null
        return rules.firstOrNull { (regex, _) -> regex.matches(text) }?.second
    }
}
