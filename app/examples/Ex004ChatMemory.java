/// Память диалога: агент начинает понимать слово «он».
///
/// В прошлых примерах каждый вопрос был сам по себе: агент не помнил предыдущий.
/// Здесь появляется память — и вместе с ней возможность спрашивать
/// «а если позже?», не повторяя, о чём вообще речь.

import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.service.AiServices;

static final String BASE_URL = "http://mira-8961:11434";
static final String MODEL = "qwen3:30b";

static final String INSTRUCTIONS = """
        Вы куратор онлайн-школы. Отвечаете студентам кратко,
        по делу и всегда по-русски.""";

interface Curator {
    String ask(String question);
}

void main() {
    ChatModel model = OllamaChatModel.builder()
            .baseUrl(BASE_URL)
            .modelName(MODEL)
            .build();

    Curator curator = AiServices.builder(Curator.class)
            .chatModel(model)
            .systemMessageProvider(memoryId -> INSTRUCTIONS)
            .chatMemory(MessageWindowChatMemory.withMaxMessages(20))
            .build();

    IO.println("Куратор на связи. Пустая строка — выход.\n");

    while (true) {
        String question = IO.readln();
        if (question == null || question.isBlank()) {
            break;
        }
        try {
            String answer = curator.ask(question);
            IO.println("\n\nСтудент: " + question + "\nКуратор: " + answer + "\n");
        } catch (RuntimeException failure) {
            // Сеть, ключ, лимиты — всё прилетает сюда. Разбор ошибок в лекции.
            IO.println("Ошибка: " + failure.getMessage() + "\n");
        }
    }
}