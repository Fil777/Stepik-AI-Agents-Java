/// Первый инструмент: агент перестаёт выдумывать и идёт за данными.
///
/// До сих пор агент знал только то, что попало в модель на обучении, — а про
/// нашу школу там нет ничего. Инструмент — это обычный метод вашего класса,
/// который агент может позвать сам, когда решит, что без него не ответить.
///
/// Решает всегда модель. Наше дело — дать метод, описать его словами
/// и объяснить в инструкции, когда его звать.

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.service.AiServices;

static final String BASE_URL = "http://mira-8961:11434";
static final String MODEL = "qwen3:30b";

static final String INSTRUCTIONS = """
        Вы ассистент продюсера онлайн-курса. Помогаете следить за готовностью
        модулей, отвечаете кратко и всегда по-русски.
        Состояние модуля берёте ТОЛЬКО из инструмента и отвечаете строго
        по его ответу. Если данных нет — честно скажите об этом
        и попросите назвать код модуля.
        Никогда не придумывайте модули, их названия и состав курса.
        Не пересказывайте вызовы инструментов словами, просто дайте ответ.""";

/// Инструменты — обычные методы обычного класса. Аннотация @Tool делает метод
/// видимым для модели, а её текст становится описанием, по которому модель
/// решает, звать метод или нет.
static class CourseTools {

    @Tool("Возвращает текущее состояние модуля курса по его коду. "
            + "Вызывать только если пользователь явно назвал код модуля."
    )
    String moduleStatus(@P("Код модуля: «M-» и две цифры, например M-02") String moduleId) {
        IO.println("  >> вызван moduleStatus(" + moduleId + ")");
        return switch (moduleId) {
            case "M-01" -> "ОПУБЛИКОВАН — открыт для студентов с 20 июля, записалось 312 человек.";
            case "M-02" -> "СЦЕНАРИЙ ГОТОВ — запись назначена на четверг, монтаж не начат.";
            case "M-03" -> "В РАБОТЕ — сценарий написан наполовину, тесты не составлены.";
            default -> "НЕ НАЙДЕН — модуля с таким кодом нет в плане курса.";
        };
    }
}

interface Producer {
    String ask(String question);
}

void main() {
    ChatModel model = OllamaChatModel.builder()
            .baseUrl(BASE_URL)
            .modelName(MODEL)
            .build();

    Producer producer = AiServices.builder(Producer.class)
            .chatModel(model)
            .systemMessageProvider(memoryId -> INSTRUCTIONS)
            .tools(new CourseTools())
            .build();

    ask(producer, "В каком состоянии модуль M-02?");
    ask(producer, "А что с модулем M-42?");
    ask(producer, "Что у нас с модулем М три?");
    ask(producer, "Какие вообще модули есть в курсе?");
}

static void ask(Producer producer, String question) {
    IO.println("Продюсер: " + question);
    IO.println("Ассистент: " + producer.ask(question) + "\n");
}
