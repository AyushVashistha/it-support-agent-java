package com.acme.itsupport.ai;

import com.acme.itsupport.config.AppConfig;
import dev.langchain4j.model.chat.Capability;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;

import java.time.Duration;

/** Creates the OpenAI chat model from configuration (with retry and timeout). */
public final class OpenAiModelFactory {

    private OpenAiModelFactory() {
    }

    public static ChatModel create(AppConfig config) {
        if (!config.hasOpenAiKey()) {
            throw new IllegalStateException("OPENAI_API_KEY is not set. Copy .env.example to .env and add your key.");
        }
        return OpenAiChatModel.builder()
                .apiKey(config.openAiApiKey())
                .baseUrl(config.get("OPENAI_BASE_URL"))
                .modelName(config.get("OPENAI_MODEL"))
                .temperature(config.getDouble("LLM_TEMPERATURE"))
                .maxRetries(config.getInt("LLM_MAX_RETRIES"))
                .timeout(Duration.ofSeconds(config.getInt("LLM_TIMEOUT_SECONDS")))
                .supportedCapabilities(Capability.RESPONSE_FORMAT_JSON_SCHEMA)
                .build();
    }
}
