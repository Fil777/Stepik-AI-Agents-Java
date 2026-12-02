/// Одобрение по HTTP: человек в контуре, когда контур — веб-сервис.
///
/// В консольном примере спросить человека было легко: инструмент печатал вопрос
/// и читал ответ из той же консоли. За HTTP так не выйдет — тот, кто одобряет,
/// сидит в другом месте и придёт другим запросом.
///
/// Приём такой: исполнитель инструмента регистрирует ожидание и ЗАСЫПАЕТ.
/// Разбудит его решение, пришедшее на /api/approve. Спать при этом дёшево:
/// запрос обслуживает виртуальный поток, а не платформенный.

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.tool.ToolExecutor;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

static final String BASE_URL = "http://mira-8961:11434";
static final String MODEL = "qwen3:30b";
static final int PORT = 8382;
static final int WAIT_MINUTES = 2;

static final String INSTRUCTIONS = """
        Вы ассистент выпускающего редактора онлайн-школы. Открываете модули
        студентам по просьбе продюсера. Инструмент вызываете только если
        назван код модуля. Отвечаете кратко и всегда по-русски.
        Если публикация не состоялась — скажите об этом прямо.""";

record ChatRequest(String message) {}

record ChatReply(String reply) {}

record Decision(String id, boolean approved) {}

/// Что именно ждёт решения. Живёт ровно до ответа человека или до таймаута.
record Pending(String tool, String arguments, CompletableFuture<Boolean> answer) {}

static final Map<String, Pending> PENDING = new ConcurrentHashMap<>();
static final ObjectMapper JSON = new ObjectMapper();

/// Обёртка та же, что в консольном примере, но вместо чтения с клавиатуры —
/// ожидание чужого HTTP-запроса.
static ToolExecutor withApproval(String toolName, ToolExecutor inner) {
    return (request, memoryId) -> {
        String id = UUID.randomUUID().toString().substring(0, 8);
        var waiting = new Pending(toolName, request.arguments(), new CompletableFuture<>());
        PENDING.put(id, waiting);

        IO.println("  [контроль] ожидает решения: id=" + id
                + " " + toolName + " " + request.arguments());

        try {
            // Виртуальный поток спит, несущий — свободен.
            boolean approved = waiting.answer().get(WAIT_MINUTES, TimeUnit.MINUTES);
            IO.println("  [контроль] id=" + id + (approved ? " одобрено" : " отклонено"));
            return approved
                    ? inner.execute(request, memoryId)
                    : "ОТКАЗАНО: человек не одобрил вызов, действие не выполнено.";
        } catch (Exception timeout) {
            IO.println("  [контроль] id=" + id + " решения не дождались");
            return "ОТКАЗАНО: решение не получено вовремя, действие не выполнено.";
        } finally {
            PENDING.remove(id);
        }
    };
}

interface Editor {
    String ask(String request);
}

void main() throws Exception {
    ChatModel model = OllamaChatModel.builder().baseUrl(BASE_URL).modelName(MODEL).build();

    var publishModule = ToolSpecification.builder()
            .name("publishModule")
            .description("Публикует модуль курса для студентов по его коду. "
                    + "Вызывать только если пользователь назвал код модуля.")
            .parameters(JsonObjectSchema.builder()
                    .addStringProperty("moduleId", "Код модуля: «M-» и две цифры, например M-03")
                    .required("moduleId")
                    .build())
            .build();

    ToolExecutor publish = (request, memoryId) ->
            "ОПУБЛИКОВАН — модуль открыт студентам, разослано 312 уведомлений.";

    Editor editor = AiServices.builder(Editor.class)
            .chatModel(model)
            .systemMessageProvider(memoryId -> INSTRUCTIONS)
            .tools(Map.of(publishModule, withApproval("publishModule", publish)))
            .build();

    var server = HttpServer.create(new InetSocketAddress(PORT), 0);
    server.createContext("/api/chat", exchange -> chat(exchange, editor));
    // ⚠️ Ссылка на метод вида Класс::метод здесь невозможна: у компактного
    // исходника нет имени класса, доступного в коде. Только лямбда.
    server.createContext("/api/pending", exchange -> pending(exchange));
    server.createContext("/api/approve", exchange -> approve(exchange));
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.start();

    IO.println("Выпускающий редактор слушает http://localhost:" + PORT);
    IO.println("  POST /api/chat     {\"message\":\"…\"}");
    IO.println("  GET  /api/pending");
    IO.println("  POST /api/approve  {\"id\":\"…\",\"approved\":true}");
    IO.println("Остановить — Ctrl+C\n");
}

static void chat(HttpExchange exchange, Editor editor) throws IOException {
    try {
        var request = JSON.readValue(exchange.getRequestBody(), ChatRequest.class);
        IO.println("  [запрос] " + request.message());
        respond(exchange, 200, JSON.writeValueAsString(new ChatReply(editor.ask(request.message()))));
    } catch (Exception failure) {
        respond(exchange, 500, JSON.writeValueAsString(new ChatReply("не получилось ответить")));
    }
}

static void pending(HttpExchange exchange) throws IOException {
    var waiting = PENDING.entrySet().stream()
            .collect(Collectors.toMap(
                    Map.Entry::getKey,
                    entry -> entry.getValue().tool() + " " + entry.getValue().arguments()));
    respond(exchange, 200, JSON.writeValueAsString(waiting));
}

static void approve(HttpExchange exchange) throws IOException {
    var decision = JSON.readValue(exchange.getRequestBody(), Decision.class);
    var waiting = PENDING.get(decision.id());

    if (waiting == null) {
        // Решение опоздало или пришло дважды: ждать уже некому.
        respond(exchange, 404, "{\"error\":\"такого ожидания нет\"}");
        return;
    }
    waiting.answer().complete(decision.approved());
    respond(exchange, 200, "{\"ok\":true}");
}

static void respond(HttpExchange exchange, int code, String body) throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
    exchange.sendResponseHeaders(code, bytes.length);
    try (var out = exchange.getResponseBody()) {
        out.write(bytes);
    }
}
