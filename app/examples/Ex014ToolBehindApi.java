/// Инструмент за HTTP-адресом: агент с инструментом внутри веб-сервиса.
///
/// Два приёма, которые мы уже знаем по отдельности, соединяются без единой
/// сложности: агент из девятого урока получает инструмент из десятого.
/// Интересно здесь другое — что теперь общее у всех, кто придёт по сети.

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.service.AiServices;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

static final String BASE_URL = "http://mira-8961:11434";
static final String MODEL = "qwen3:30b";
static final int PORT = 8381;

static final String INSTRUCTIONS = """
        Вы дежурный онлайн-школы. Отвечаете студентам про вебинары.
        Наличие мест и время берёте ТОЛЬКО из инструмента и отвечаете
        строго по его данным. Кратко и всегда по-русски.""";

record ChatRequest(String message) {}

record ChatReply(String reply) {}

static final ObjectMapper JSON = new ObjectMapper();

/// Инструмент живёт столько же, сколько сервис, и его видят все запросы сразу.
/// Счётчик здесь для того, чтобы это стало заметно.
static class WebinarTools {

    static final AtomicInteger CALLS = new AtomicInteger();

    static final Map<String, String> SCHEDULE = Map.of(
            "W-07", "ЕСТЬ МЕСТА — свободно 12 из 50, начало 22 августа в 19:00.",
            "W-08", "МЕСТ НЕТ — набор закрыт, запись появится через три дня.");

    @Tool("Возвращает наличие мест и время вебинара по его коду.")
    String webinarSlots(@P("Код вебинара: «W-» и две цифры, например W-07") String code) {
        int call = CALLS.incrementAndGet();
        IO.println("  [инструмент] вызов №" + call + ": " + code);
        return SCHEDULE.getOrDefault(code, "НЕ НАЙДЕН — вебинара с таким кодом в расписании нет.");
    }
}

void main() throws Exception {
    ChatModel model = OllamaChatModel.builder()
            .baseUrl(BASE_URL)
            .modelName(MODEL)
            .build();

    // Агент и его инструмент собираются один раз: состояния, зависящего
    // от собеседника, у них нет. Счётчик вызовов — общий на весь сервис,
    // и это ровно то, чем инструмент за HTTP отличается от консольного.
    var desk = AiServices.builder(Desk.class)
            .chatModel(model)
            .systemMessageProvider(memoryId -> INSTRUCTIONS)
            .tools(new WebinarTools())
            .build();

    var server = HttpServer.create(new InetSocketAddress(PORT), 0);
    server.createContext("/api/chat", exchange -> handle(exchange, desk));
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.start();

    IO.println("Дежурный слушает http://localhost:" + PORT + "/api/chat");
    IO.println("Остановить — Ctrl+C\n");
}

interface Desk {
    String ask(String question);
}

static void handle(HttpExchange exchange, Desk desk) throws IOException {
    if (!"POST".equals(exchange.getRequestMethod())) {
        respond(exchange, 405, "{\"error\":\"нужен POST\"}");
        return;
    }
    try {
        var request = JSON.readValue(exchange.getRequestBody(), ChatRequest.class);
        IO.println("  [запрос] " + request.message());
        respond(exchange, 200, JSON.writeValueAsString(new ChatReply(desk.ask(request.message()))));
    } catch (Exception failure) {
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
