/// Тот же агент, но модель работает на вашей машине.
///
/// Сравните файл с предыдущим примером: изменились три строки про провайдера
/// и класс модели. Инструкция, интерфейс агента и цикл вопрос-ответ —
/// не тронуты ни одним символом.

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.service.AiServices;

// Те же три строки. Ключ Ollama не спрашивает: модель уже у вас.
static final String BASE_URL = "http://localhost:11434";
static final String MODEL = "qwen2.5:7b";

static final String INSTRUCTIONS = """
Вы дежурный онлайн-школы. Отвечаете студентам на вопросы о курсе:
доступ к модулям, расписание вебинаров, сроки сдачи заданий.
Отвечаете кратко и всегда по-русски.""";

interface Helper {
    String ask(String question);
}

void main() {
    ChatModel model = OllamaChatModel.builder()
            .baseUrl(BASE_URL)
            .modelName(MODEL)
            .build();

    Helper helper = AiServices.builder(Helper.class)
            .chatModel(model)
            .systemMessageProvider(memoryId -> INSTRUCTIONS)
            .build();

    IO.println("Дежурный онлайн-школы на связи. Пустая строка — выход.\n");

    while (true) {
        String question = IO.readln("Вопрос: ");
        if (question == null || question.isBlank()) {
            break;
        }
        try {
            IO.println("Ответ: " + helper.ask(question) + "\n");
        } catch (RuntimeException failure) {
            IO.println("Ошибка: " + failure.getMessage() + "\n");
        }
    }
}