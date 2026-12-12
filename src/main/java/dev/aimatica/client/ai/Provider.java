package dev.aimatica.client.ai;

public enum Provider {
    OPENAI("OpenAI", Protocol.OPENAI, "https://api.openai.com/v1", "gpt-6.2-sol"),
    ANTHROPIC("Anthropic Claude", Protocol.ANTHROPIC, "https://api.anthropic.com/v1", "claude-opus-5-5"),
    GEMINI("Google Gemini", Protocol.GEMINI, "https://generativelanguage.googleapis.com/v1beta", "gemini-3.8-flash"),
    OPENROUTER("OpenRouter", Protocol.OPENAI, "https://openrouter.ai/api/v1", "openrouter/auto"),
    DEEPSEEK("DeepSeek", Protocol.OPENAI, "https://api.deepseek.com/v1", "deepseek-chat"),
    MISTRAL("Mistral", Protocol.OPENAI, "https://api.mistral.ai/v1", "mistral-large-latest"),
    OLLAMA("Ollama", Protocol.OPENAI, "http://localhost:11434/v1", "qwen3"),
    LM_STUDIO("LM Studio", Protocol.OPENAI, "http://localhost:1234/v1", "local-model"),
    CUSTOM("OpenAI-compatible", Protocol.OPENAI, "http://localhost:8000/v1", "model");

    public enum Protocol { OPENAI, ANTHROPIC, GEMINI }

    public final String title;
    public final Protocol protocol;
    public final String baseUrl;
    public final String model;

    Provider(String title, Protocol protocol, String baseUrl, String model) {
        this.title = title;
        this.protocol = protocol;
        this.baseUrl = baseUrl;
        this.model = model;
    }

    public boolean needsKey() {
        return this != OLLAMA && this != LM_STUDIO && this != CUSTOM;
    }
}
