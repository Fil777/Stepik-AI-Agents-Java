/// Агент за HTTP: тот же дежурный, но им пользуется не консоль, а сеть.
///
/// Веб-сервер здесь встроенный, из самого JDK: ни Spring, ни контейнера
/// приложений. Смысл урока не в сервере, а в границе — агент собирается
/// один раз при старте и живёт, пока живёт процесс.

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.service.AiServices;
import java.net.InetSocketAddress;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;

static final String BASE_URL = "http://mira-8961:11434";
static final String MODEL = "qwen3:30b";
static final int PORT = 8380;

static final String INSTRUCTIONS = """
        Вы специалист технической поддержки онлайн-школы.
        Отвечаете кратко, по делу и всегда по-русски.""";

record ChatRequest(String message) {}

record ChatReply(String reply) {}

interface Support {
    String ask(String question);
}

static final ObjectMapper JSON = new ObjectMapper();

void main() throws Exception {
    ChatModel model = OllamaChatModel.builder()
            .baseUrl(BASE_URL)
            .modelName(MODEL)
            .build();

    // Агент собирается ОДИН раз на весь процесс, а не на каждый запрос:
    // сборка прокси не бесплатна, а состояния у агента здесь никакого нет.
    Support support = AiServices.builder(Support.class)
            .chatModel(model)
            .systemMessageProvider(memoryId -> INSTRUCTIONS)
            .build();

    var server = HttpServer.create(new InetSocketAddress(PORT), 0);
    server.createContext("/api/chat", exchange -> handle(exchange, support));

    // Виртуальные потоки: обращение к модели — это ожидание сети,
    // и держать под него платформенный поток незачем.
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.start();

    IO.println("Дежурный слушает http://localhost:" + PORT + "/api/chat");
    IO.println("Остановить — Ctrl+C\n");
}

static void handle(HttpExchange exchange, Support support) throws IOException {
    if (!"POST".equals(exchange.getRequestMethod())) {
        respond(exchange, 405, "{\"error\":\"нужен POST\"}");
        return;
    }

    try {
        var request = JSON.readValue(exchange.getRequestBody(), ChatRequest.class);
        IO.println("  [запрос] " + request.message());

        String answer = support.ask(request.message());
        respond(exchange, 200, JSON.writeValueAsString(new ChatReply(answer)));
    } catch (Exception failure) {
        // Ошибка одного запроса не должна ронять сервис целиком.
        IO.println("  [ошибка] " + failure.getMessage());
        respond(exchange, 500, JSON.writeValueAsString(new ChatReply("не получилось ответить")));
    }
}

static void respond(HttpExchange exchange, int code, String body) throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
    exchange.sendResponseHeaders(code, bytes.length);
    try (var out = exchange.getResponseBody()) {
        out.write(bytes);
    }
}