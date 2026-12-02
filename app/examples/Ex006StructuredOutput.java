/// Ответ по схеме: на выходе не текст, а объект.
///
/// До сих пор агент возвращал String, и разбирать его пришлось бы руками.
/// Здесь метод интерфейса объявлен возвращающим record — и этого достаточно:
/// библиотека сама покажет модели схему и сама соберёт из ответа объект.

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.service.AiServices;
import java.util.List;

static final String BASE_URL = "http://mira-8961:11434";
static final String MODEL = "qwen3:30b";

static final String INSTRUCTIONS = """
        Вы аналитик команды, которая готовит онлайн-курс.
        Извлекаете из стенограммы планёрки тему, список задач
        и общее настроение команды. Всё — по-русски.""";

static final String TRANSCRIPT = """
        Обсуждали запуск модуля M-04 про инструменты агента.
        Ирина дописывает сценарий к четвергу.
        Сергей снимает скринкасты и заливает черновики на площадку.
        Тесты к модулю перенесли на следующую неделю.
        Настрой у команды рабочий, в сроки верят.""";

/// Схема ответа. Имена полей и типы уедут модели как JSON Schema.
record MeetingNotes(String topic, List<String> actionItems, String sentiment) {}

interface Analyst {
    MeetingNotes analyze(String transcript);
}

void main() {
    ChatModel model = OllamaChatModel.builder()
            .baseUrl(BASE_URL)
            .modelName(MODEL)
            // Без этой строки Ollama вернёт обычный текст, и разбор развалится.
            .responseFormat(ResponseFormat.JSON)
            .build();

    Analyst analyst = AiServices.builder(Analyst.class)
            .chatModel(model)
            .systemMessageProvider(memoryId -> INSTRUCTIONS)
            .build();

    IO.println("Стенограмма:\n" + TRANSCRIPT + "\n");

    MeetingNotes notes = analyst.analyze(TRANSCRIPT);

    // Дальше это обычный объект: поля, типы, автодополнение в редакторе.
    IO.println("Тема:       " + notes.topic());
    IO.println("Настроение: " + notes.sentiment());
    IO.println("Задачи (" + notes.actionItems().size() + "):");
    notes.actionItems().forEach(item -> IO.println("  - " + item));
}
