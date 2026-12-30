package com.example.mikasa.data

sealed class VoiceCommand {
    data object OpenSettings : VoiceCommand()
    data object OpenChat : VoiceCommand()
    data object GoBack : VoiceCommand()
    data object GoHome : VoiceCommand()
    data object OpenRecents : VoiceCommand()
    data object OpenNotifications : VoiceCommand()
    data object StartCall : VoiceCommand()
    data object EndCall : VoiceCommand()
    data object ClearChat : VoiceCommand()
    data class SetMode(val mode: AgentMode) : VoiceCommand()
    data object Inspect : VoiceCommand()
    data object StopInspect : VoiceCommand()
    data object ShowMap : VoiceCommand()
    data object Repeat : VoiceCommand()
    data class Scroll(val direction: String) : VoiceCommand() // "up" | "down" | "left" | "right"
    data class Swipe(val direction: String) : VoiceCommand() // "up" | "down" | "left" | "right"
    data class TapTarget(val label: String) : VoiceCommand()
    data class GenerateImage(val prompt: String) : VoiceCommand()
    data class GenerateVideo(val prompt: String) : VoiceCommand()
}

object CommandMatcher {
    private val exactRules: List<Pair<Regex, VoiceCommand>> = listOf(
        Regex("^(open\\s+)?settings$|^सेटिंग$") to VoiceCommand.OpenSettings,
        Regex("^(go\\s+)?back$|^वापस$") to VoiceCommand.GoBack,
        Regex("^(go\\s+)?home$|^होम$") to VoiceCommand.GoHome,
        Regex("^(open\\s+)?(recents|recent apps|app switcher)$") to VoiceCommand.OpenRecents,
        Regex("^(open\\s+|show\\s+)?notifications?$|^नोटिफिकेशन$") to VoiceCommand.OpenNotifications,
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
        Regex("^scroll down$|^नीचे स्क्रॉल$") to VoiceCommand.Scroll("down"),
        Regex("^scroll up$|^ऊपर स्क्रॉल$") to VoiceCommand.Scroll("up"),
        Regex("^scroll left$") to VoiceCommand.Scroll("left"),
        Regex("^scroll right$") to VoiceCommand.Scroll("right"),
        Regex("^swipe left$|^बाएं स्वाइप$") to VoiceCommand.Swipe("left"),
        Regex("^swipe right$|^दाएं स्वाइप$") to VoiceCommand.Swipe("right"),
        Regex("^swipe up$|^ऊपर स्वाइप$") to VoiceCommand.Swipe("up"),
        Regex("^swipe down$|^नीचे स्वाइप$") to VoiceCommand.Swipe("down"),
        Regex("^chat$") to VoiceCommand.OpenChat,
    )

    private val tapRegex = Regex("^(?:tap|click|press|open)(?:\\s+on)?\\s+(.+)$")
    private val hindiTapRegex = Regex("^(.+?)\\s+पर\\s+(?:टैप|क्लिक)(?:\\s+करो)?$")
    private val genImageRegex = Regex("^(?:generate|create|draw|make)(?:\\s+an?)?\\s+image(?:\\s+of)?\\s+(.+)$")
    private val genVideoRegex = Regex("^(?:generate|create|make)(?:\\s+a)?\\s+video(?:\\s+of)?\\s+(.+)$")

    fun match(raw: String): VoiceCommand? {
        val cleaned = raw
            .trim()
            .replace(Regex("\\s+"), " ")
        val lower = cleaned
            .lowercase()
            .replace(Regex("[?.!,]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (lower.isEmpty()) return null

        // Check media generation commands first (can have longer prompts)
        genImageRegex.find(cleaned.lowercase())?.let { m ->
            val prompt = cleaned.substring(m.groups[1]!!.range).trim()
            if (prompt.isNotEmpty()) return VoiceCommand.GenerateImage(prompt)
        }
        genVideoRegex.find(cleaned.lowercase())?.let { m ->
            val prompt = cleaned.substring(m.groups[1]!!.range).trim()
            if (prompt.isNotEmpty()) return VoiceCommand.GenerateVideo(prompt)
        }

        // Exact short navigation/action commands
        exactRules.firstOrNull { (regex, _) -> regex.matches(lower) }?.let { return it.second }

        // Dynamic tap commands across any app
        if (lower.split(" ").size <= 7) {
            tapRegex.find(lower)?.let { m ->
                val target = m.groupValues[1].trim()
                if (target.isNotEmpty() && target != "settings" && target != "notifications" && target != "recents") {
                    return VoiceCommand.TapTarget(target)
                }
            }
            hindiTapRegex.find(lower)?.let { m ->
                val target = m.groupValues[1].trim()
                if (target.isNotEmpty()) return VoiceCommand.TapTarget(target)
            }
        }
        return null
    }
}

