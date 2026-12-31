package com.example.data

import com.example.model.AiProvider
import com.example.model.AiThinkingLevel

/**
 * Routes AI generation requests to the selected provider (Google AI Studio or Qiniu Cloud).
 */
class AiGatewayClient(
    private val geminiClient: GeminiDirectClient,
    private val qiniuClient: QiniuChatClient = QiniuChatClient()
) {
    suspend fun generateContent(
        provider: AiProvider,
        apiKey: String,
        systemInstruction: String,
        userPrompt: String,
        thinkingLevel: AiThinkingLevel = AiThinkingLevel.MINIMAL,
        maxOutputTokens: Int = 1024,
        jsonOutput: Boolean = false
    ): GeminiGenerationResult {
        return when (provider) {
            AiProvider.GOOGLE -> geminiClient.generateContent(
                apiKey = apiKey,
                systemInstruction = systemInstruction,
                userPrompt = userPrompt,
                thinkingLevel = thinkingLevel,
                maxOutputTokens = maxOutputTokens,
                jsonOutput = jsonOutput
            )
            AiProvider.QINIU -> qiniuClient.generateContent(
                apiKey = apiKey,
                systemInstruction = systemInstruction,
                userPrompt = userPrompt,
                maxOutputTokens = maxOutputTokens,
                jsonOutput = jsonOutput
            )
        }
    }
}
