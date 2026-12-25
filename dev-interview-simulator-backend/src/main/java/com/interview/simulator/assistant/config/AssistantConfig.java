package com.interview.simulator.assistant.config;

import com.interview.simulator.assistant.chat.AssistantChatGateway;
import com.interview.simulator.assistant.chat.ChatChainParser;
import com.interview.simulator.assistant.chat.ChatChainStepSpec;
import com.interview.simulator.assistant.chat.ChatClientStep;
import com.interview.simulator.assistant.chat.ChatProvider;
import com.interview.simulator.assistant.chat.ChatStep;
import com.interview.simulator.assistant.rag.EmbeddingDescriptor;
import com.interview.simulator.assistant.rag.RagProperties;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.client.reactive.JdkClientHttpConnector;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.WebClient;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;

@Configuration
@EnableScheduling
@EnableConfigurationProperties({
        RagProperties.class,
        AssistantChatProperties.class,
        AssistantEmbeddingProperties.class})
public class AssistantConfig {

    private static final Logger log = LoggerFactory.getLogger(AssistantConfig.class);
    private static final String GROQ_BASE_URL = "https://api.groq.com/openai";
    private static final String GROQ_CHAT_PATH = "/v1/chat/completions";
    private static final String GEMINI_OPENAI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/openai";
    private static final String GEMINI_CHAT_PATH = "/chat/completions";
    private static final String GEMINI_EMBEDDINGS_PATH = "/embeddings";
    private static final String TUNNEL_SECRET_HEADER = "X-Tunnel-Secret";
    private static final int CONNECT_TIMEOUT_MILLIS = 5000;
    private static final Set<String> LOCAL_TUNNEL_HOSTS =
            Set.of("localhost", "127.0.0.1", "host.docker.internal");

    @Bean
    public ChatMemory assistantChatMemory(
            ChatMemoryRepository chatMemoryRepository,
            @Value("${app.assistant.memory.window:10}") int window) {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(chatMemoryRepository)
                .maxMessages(window)
                .build();
    }

    @Bean
    public EmbeddingDescriptor assistantEmbeddingDescriptor(
            AssistantEmbeddingProperties properties,
            @Value("${app.generation.gemini.api-key:}") String geminiApiKey,
            @Value("${spring.ai.ollama.embedding.model:bge-m3-cpu}") String ollamaModel) {
        AssistantEmbeddingResolver.Selection selection = AssistantEmbeddingResolver.resolve(
                properties.getProvider(), geminiApiKey, ollamaModel, properties.getGeminiModel());
        return new EmbeddingDescriptor(selection.provider(), selection.model());
    }

    @Bean
    public EmbeddingModel assistantEmbeddingModel(
            EmbeddingDescriptor descriptor,
            AssistantChatProperties chatProperties,
            @Value("${spring.ai.ollama.base-url:http://localhost:11434}") String ollamaBaseUrl,
            @Value("${assistant.ollama.tunnel-secret:}") String tunnelSecret,
            @Value("${app.generation.gemini.api-key:}") String geminiApiKey,
            RestClient.Builder restClientBuilder) {
        if (ChatProvider.OLLAMA.key().equals(descriptor.provider())) {
            OllamaApi ollamaApi = ollamaApi(
                    ollamaBaseUrl, tunnelSecret, chatProperties.getTimeouts().getOllama(), restClientBuilder);
            return OllamaEmbeddingModel.builder()
                    .ollamaApi(ollamaApi)
                    .defaultOptions(OllamaOptions.builder().model(descriptor.model()).build())
                    .build();
        }
        OpenAiApi geminiApi = OpenAiApi.builder()
                .baseUrl(GEMINI_OPENAI_BASE_URL)
                .completionsPath(GEMINI_CHAT_PATH)
                .embeddingsPath(GEMINI_EMBEDDINGS_PATH)
                .apiKey(geminiApiKey)
                .restClientBuilder(providerRestClientBuilder(chatProperties.getTimeouts().getGemini()))
                .build();
        return new OpenAiEmbeddingModel(
                geminiApi,
                MetadataMode.EMBED,
                OpenAiEmbeddingOptions.builder().model(descriptor.model()).build(),
                noRetry());
    }

    @Bean
    public ProviderSemaphores assistantProviderSemaphores(AssistantChatProperties properties) {
        return new ProviderSemaphores(semaphores(properties.getConcurrency()));
    }

    @Bean
    @Primary
    public AssistantChatGateway assistantChatGateway(
            AssistantChatProperties properties,
            ProviderSemaphores providerSemaphores,
            @Value("${app.generation.gemini.api-key:}") String geminiApiKey,
            @Value("${spring.ai.ollama.base-url:http://localhost:11434}") String ollamaBaseUrl,
            @Value("${assistant.ollama.tunnel-secret:}") String tunnelSecret,
            @Value("${spring.ai.ollama.chat.options.model:qwen3:4b-instruct}") String ollamaModel,
            @Value("${spring.ai.ollama.chat.options.temperature:0.3}") double temperature,
            @Value("${spring.ai.ollama.chat.options.num-predict:300}") int maxTokens,
            @Value("${spring.ai.ollama.chat.options.num-ctx:4096}") int numCtx,
            @Value("${spring.ai.ollama.chat.options.keep-alive:30m}") String keepAlive,
            RestClient.Builder restClientBuilder) {
        List<String> groqApiKeys = groqApiKeys(properties.getGroq().getApiKeys());
        List<ChatChainStepSpec> specs = ChatChainParser.parse(properties.getChain(), groqApiKeys, geminiApiKey);
        List<ChatStep> steps = buildSteps(specs, properties.getTimeouts(), groqApiKeys, geminiApiKey,
                ollamaBaseUrl, tunnelSecret, restClientBuilder, temperature, maxTokens, numCtx, keepAlive,
                ollamaModel, null, null, false);
        return new AssistantChatGateway(steps, providerSemaphores.byProvider(),
                streamTimeouts(properties.getTimeouts()),
                properties.getSemaphoreWait(), properties.getDefaultCooldown(), Clock.systemUTC());
    }

    @Bean
    @Qualifier("assistantDebriefChatGateway")
    public AssistantChatGateway assistantDebriefChatGateway(
            AssistantChatProperties properties,
            ProviderSemaphores providerSemaphores,
            @Value("${assistant.debrief.chain:groq:openai/gpt-oss-120b}") String debriefChain,
            @Value("${app.generation.gemini.api-key:}") String geminiApiKey,
            @Value("${spring.ai.ollama.base-url:http://localhost:11434}") String ollamaBaseUrl,
            @Value("${assistant.ollama.tunnel-secret:}") String tunnelSecret,
            @Value("${spring.ai.ollama.chat.options.model:qwen3:4b-instruct}") String ollamaModel,
            @Value("${spring.ai.ollama.chat.options.temperature:0.3}") double temperature,
            @Value("${spring.ai.ollama.chat.options.num-predict:300}") int maxTokens,
            @Value("${spring.ai.ollama.chat.options.num-ctx:4096}") int numCtx,
            @Value("${spring.ai.ollama.chat.options.keep-alive:30m}") String keepAlive,
            @Value("${assistant.debrief.max-tokens:1200}") int debriefMaxCompletionTokens,
            @Value("${assistant.debrief.reasoning-effort:low}") String debriefReasoningEffort,
            @Value("${assistant.debrief.temperature:0.8}") double debriefTemperature,
            RestClient.Builder restClientBuilder) {
        List<String> groqApiKeys = groqApiKeys(properties.getGroq().getApiKeys());
        List<ChatChainStepSpec> specs;
        try {
            specs = ChatChainParser.parse(debriefChain, groqApiKeys, geminiApiKey);
        } catch (IllegalStateException exception) {
            log.warn("Débrief assistant indisponible : {}", exception.getMessage());
            specs = List.of();
        }
        List<ChatStep> steps = buildSteps(specs, properties.getTimeouts(), groqApiKeys, geminiApiKey,
                ollamaBaseUrl, tunnelSecret, restClientBuilder, debriefTemperature, maxTokens, numCtx, keepAlive,
                ollamaModel, debriefMaxCompletionTokens, debriefReasoningEffort, true);
        return new AssistantChatGateway(steps, providerSemaphores.byProvider(),
                streamTimeouts(properties.getTimeouts()),
                properties.getSemaphoreWait(), properties.getDefaultCooldown(), Clock.systemUTC());
    }

    private Map<ChatProvider, Duration> streamTimeouts(AssistantChatProperties.Timeouts timeouts) {
        Map<ChatProvider, Duration> streamTimeouts = new EnumMap<>(ChatProvider.class);
        streamTimeouts.put(ChatProvider.GROQ, timeouts.getGroq());
        streamTimeouts.put(ChatProvider.GEMINI, timeouts.getGemini());
        streamTimeouts.put(ChatProvider.OLLAMA, timeouts.getOllama());
        return streamTimeouts;
    }

    static List<String> groqApiKeys(List<String> configured) {
        if (configured == null || configured.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String key : configured) {
            if (key != null && !key.isBlank()) {
                unique.add(key.trim());
            }
        }
        return List.copyOf(unique);
    }

    private List<ChatStep> buildSteps(
            List<ChatChainStepSpec> specs,
            AssistantChatProperties.Timeouts timeouts,
            List<String> groqApiKeys,
            String geminiApiKey,
            String ollamaBaseUrl,
            String tunnelSecret,
            RestClient.Builder restClientBuilder,
            double temperature,
            int maxTokens,
            int numCtx,
            String keepAlive,
            String ollamaModel,
            Integer maxCompletionTokens,
            String reasoningEffort,
            boolean failOnTruncation) {
        List<ChatStep> steps = new ArrayList<>();
        OllamaApi ollamaApi = null;
        List<OpenAiApi> groqApis = new ArrayList<>();
        for (int index = 0; index < groqApiKeys.size(); index++) {
            groqApis.add(null);
        }
        OpenAiApi geminiApi = null;
        for (ChatChainStepSpec spec : specs) {
            if (spec.provider() == ChatProvider.OLLAMA) {
                if (ollamaApi == null) {
                    ollamaApi = ollamaApi(ollamaBaseUrl, tunnelSecret, timeouts.getOllama(), restClientBuilder);
                }
                ChatModel model = ollamaChatModel(
                        ollamaApi, ollamaModel, temperature, maxTokens, numCtx, keepAlive);
                steps.add(new ChatClientStep(spec.provider(), spec.label(), spec.label(),
                        ChatClient.builder(model).build(), failOnTruncation));
            } else if (spec.provider() == ChatProvider.GROQ) {
                for (int index = 0; index < groqApiKeys.size(); index++) {
                    if (groqApis.get(index) == null) {
                        groqApis.set(index, openAiApi(
                                GROQ_BASE_URL, GROQ_CHAT_PATH, groqApiKeys.get(index), timeouts.getGroq()));
                    }
                    ChatModel model = openAiChatModel(
                            groqApis.get(index), spec.model(), temperature, maxTokens,
                            maxCompletionTokens, reasoningEffort);
                    String label = groqApiKeys.size() == 1
                            ? spec.label()
                            : spec.label() + "#" + (index + 1);
                    steps.add(new ChatClientStep(spec.provider(), label, spec.label(),
                            ChatClient.builder(model).build(), failOnTruncation));
                }
            } else {
                if (geminiApi == null) {
                    geminiApi = openAiApi(GEMINI_OPENAI_BASE_URL, GEMINI_CHAT_PATH, geminiApiKey,
                            timeouts.getGemini());
                }
                ChatModel model = openAiChatModel(geminiApi, spec.model(), temperature, maxTokens);
                steps.add(new ChatClientStep(spec.provider(), spec.label(), spec.label(),
                        ChatClient.builder(model).build(), failOnTruncation));
            }
        }
        return steps;
    }

    private Map<ChatProvider, Semaphore> semaphores(AssistantChatProperties.Concurrency concurrency) {
        Map<ChatProvider, Semaphore> semaphores = new EnumMap<>(ChatProvider.class);
        semaphores.put(ChatProvider.GROQ, new Semaphore(concurrency.getGroq()));
        semaphores.put(ChatProvider.GEMINI, new Semaphore(concurrency.getGemini()));
        semaphores.put(ChatProvider.OLLAMA, new Semaphore(concurrency.getOllama()));
        return semaphores;
    }

    private OllamaApi ollamaApi(
            String baseUrl, String tunnelSecret, Duration readTimeout, RestClient.Builder restClientBuilder) {
        requireSecureTunnel(baseUrl, tunnelSecret);
        if (tunnelSecret != null && !tunnelSecret.isBlank()) {
            restClientBuilder.defaultHeader(TUNNEL_SECRET_HEADER, tunnelSecret);
        }
        restClientBuilder.requestFactory(requestFactory(readTimeout));
        return OllamaApi.builder()
                .baseUrl(baseUrl)
                .restClientBuilder(restClientBuilder)
                .webClientBuilder(ollamaWebClientBuilder(tunnelSecret, readTimeout))
                .build();
    }

    private WebClient.Builder ollamaWebClientBuilder(String tunnelSecret, Duration readTimeout) {
        WebClient.Builder builder = providerWebClientBuilder(readTimeout);
        if (tunnelSecret != null && !tunnelSecret.isBlank()) {
            builder.defaultHeader(TUNNEL_SECRET_HEADER, tunnelSecret);
        }
        return builder;
    }

    private WebClient.Builder providerWebClientBuilder(Duration readTimeout) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofMillis(CONNECT_TIMEOUT_MILLIS))
                .build();
        JdkClientHttpConnector connector = new JdkClientHttpConnector(httpClient);
        connector.setReadTimeout(readTimeout);
        return WebClient.builder().clientConnector(connector);
    }

    static void requireSecureTunnel(String baseUrl, String tunnelSecret) {
        if (tunnelSecret == null || tunnelSecret.isBlank()) {
            return;
        }
        URI uri;
        try {
            uri = URI.create(baseUrl);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("OLLAMA_BASE_URL est invalide.", exception);
        }
        String host = uri.getHost();
        if (host == null) {
            throw new IllegalStateException("OLLAMA_BASE_URL est invalide.");
        }
        if (LOCAL_TUNNEL_HOSTS.contains(host.toLowerCase(Locale.ROOT))) {
            return;
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IllegalStateException(
                    "OLLAMA_BASE_URL doit utiliser https:// lorsque OLLAMA_TUNNEL_SECRET est défini.");
        }
    }

    private OllamaChatModel ollamaChatModel(
            OllamaApi ollamaApi, String model, double temperature,
            int maxTokens, int numCtx, String keepAlive) {
        OllamaOptions options = OllamaOptions.builder()
                .model(model)
                .temperature(temperature)
                .numPredict(maxTokens)
                .numCtx(numCtx)
                .keepAlive(keepAlive)
                .build();
        return OllamaChatModel.builder()
                .ollamaApi(ollamaApi)
                .defaultOptions(options)
                .retryTemplate(noRetry())
                .build();
    }

    private OpenAiApi openAiApi(String baseUrl, String chatPath, String apiKey, Duration readTimeout) {
        return OpenAiApi.builder()
                .baseUrl(baseUrl)
                .completionsPath(chatPath)
                .embeddingsPath(GEMINI_EMBEDDINGS_PATH)
                .apiKey(apiKey)
                .restClientBuilder(providerRestClientBuilder(readTimeout))
                .webClientBuilder(providerWebClientBuilder(readTimeout))
                .build();
    }

    private OpenAiChatModel openAiChatModel(
            OpenAiApi api, String model, double temperature, int maxTokens) {
        return openAiChatModel(api, model, temperature, maxTokens, null, null);
    }

    private OpenAiChatModel openAiChatModel(
            OpenAiApi api,
            String model,
            double temperature,
            int maxTokens,
            Integer maxCompletionTokens,
            String reasoningEffort) {
        OpenAiChatOptions.Builder options = OpenAiChatOptions.builder()
                .model(model)
                .temperature(temperature);
        if (maxCompletionTokens != null) {
            options.maxCompletionTokens(maxCompletionTokens);
        } else {
            options.maxTokens(maxTokens);
        }
        if (reasoningEffort != null && !reasoningEffort.isBlank()) {
            options.reasoningEffort(reasoningEffort);
        }
        return OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(options.build())
                .retryTemplate(noRetry())
                .build();
    }

    private RestClient.Builder providerRestClientBuilder(Duration readTimeout) {
        return RestClient.builder().requestFactory(requestFactory(readTimeout));
    }

    private SimpleClientHttpRequestFactory requestFactory(Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT_MILLIS);
        factory.setReadTimeout((int) readTimeout.toMillis());
        return factory;
    }

    private RetryTemplate noRetry() {
        return RetryTemplate.builder().maxAttempts(1).build();
    }

    public record ProviderSemaphores(Map<ChatProvider, Semaphore> byProvider) {
    }
}
