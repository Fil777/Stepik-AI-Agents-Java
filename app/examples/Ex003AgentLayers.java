/// Три слоя агента: транспорт, агент, вызов.
///
/// Тот же дежурный, но здесь важно не что он отвечает, а из чего он собран.
/// Программа спрашивает одно и то же дважды: сначала у голого транспорта,
/// потом у агента — и разница в ответах показывает, что именно добавляет
/// средний слой.

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.service.AiServices;

static final String BASE_URL = "http://mira-8961:11434";
static final String MODEL = "qwen3:30b";

static final String INSTRUCTIONS = """
        Вы специалист технической поддержки онлайн-школы.
        Отвечаете кратко, по делу и только про доступ к платформе,
        видео и задания. Всегда по-русски.""";

static final String QUESTION = "Видео к модулю M-02 не открывается, крутится загрузка.";

interface Support {
    String ask(String question);
}

void main() {
    // Слой 1 — транспорт. Знает адрес и имя модели. Про роль не знает ничего.
    ChatModel model = OllamaChatModel.builder()
            .baseUrl(BASE_URL)
            .modelName(MODEL)
            .build();

    IO.println("Вопрос: " + QUESTION + "\n");

    // Транспортом можно пользоваться и напрямую — это обычный вызов модели.
    IO.println("--- Слой 1: транспорт напрямую ---");
    IO.println(model.chat(QUESTION) + "\n");

    // Слой 2 — агент. Транспорт плюс роль. Дальше сюда добавятся память,
    // инструменты и всё остальное, чем занят курс.
    Support support = AiServices.builder(Support.class)
            .chatModel(model)
            .systemMessageProvider(memoryId -> INSTRUCTIONS)
            .build();

    // Слой 3 — вызов. Обычный вызов метода обычного интерфейса.
    IO.println("--- Слой 2+3: через агента ---");
    IO.println(support.ask(QUESTION));
}