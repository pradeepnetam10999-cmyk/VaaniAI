package com.vaaniai.assistant.data

sealed class AssistantCommand {
    data class OpenApp(val appQuery: String) : AssistantCommand()
    data class TypeText(val text: String, val sendAfter: Boolean = false) : AssistantCommand()
    data class TapText(val target: String) : AssistantCommand()
    data class WebSearch(val query: String) : AssistantCommand()
    data object TranslateScreenOverlay : AssistantCommand()
    data object TranslateScreenOcr : AssistantCommand()
    data object HideOverlay : AssistantCommand()
    data object ReadAndExplainScreen : AssistantCommand()
    data object ReadScreenAloud : AssistantCommand()
    data object StopSpeaking : AssistantCommand()
    data object ScrollDown : AssistantCommand()
    data object ScrollUp : AssistantCommand()
    data object GoBack : AssistantCommand()
    data object GoHome : AssistantCommand()
    data object OpenRecents : AssistantCommand()
    data object OpenNotifications : AssistantCommand()
    data class ToggleFlashlight(val turnOn: Boolean) : AssistantCommand()
    data object TellTimeDate : AssistantCommand()
    data class Calculate(val expression: String) : AssistantCommand()
    data object SleepMode : AssistantCommand()
    data object WakeMode : AssistantCommand()
    data object Help : AssistantCommand()
    data class ThinkAndReply(val query: String) : AssistantCommand()
}

data class CommandLogItem(
    val userInput: String,
    val reply: String,
    val timestamp: Long = System.currentTimeMillis()
)
