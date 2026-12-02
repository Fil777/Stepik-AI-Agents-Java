/// Человек в контуре: необратимое действие только с разрешения.
///
/// Все прежние инструменты читали: состояние модуля, архив объявлений,
/// результат вычисления. Этот — меняет мир: публикация модуля видна студентам,
/// и обратно её так просто не забрать.
///
/// Готового «спроси человека» в LangChain4j нет, и это к лучшему: механика
/// видна целиком. Инструмент собирается из двух частей — описание отдельно,
/// исполнитель отдельно, — и обёртывается вокруг исполнителя ровно одна проверка.

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.tool.ToolExecutor;
import java.util.Map;

static final String BASE_URL = "http://mira-8961:11434";
static final String MODEL = "qwen3:30b";

static final String INSTRUCTIONS = """
        Вы ассистент выпускающего редактора онлайн-школы. Открываете модули
        студентам по просьбе продюсера. Инструмент вызываете только если
        назван код модуля. Отвечаете кратко и всегда по-русски.
        Если публикация не состоялась — скажите об этом прямо.""";

/// Превращает любой исполнитель инструмента в «опасный»: перед настоящим
/// вызовом спрашивает человека. Отказ — не ошибка, а штатный исход: агент
/// получает обычную строку и должен уметь её пересказать.
static ToolExecutor withApproval(String toolName, ToolExecutor inner) {
    return (request, memoryId) -> {
        IO.println("\n  [контроль] агент просит вызвать " + toolName);
        IO.println("  [контроль] с аргументами " + request.arguments());
        String answer = IO.readln("  [контроль] разрешить? [Y/N]: ");

        if (answer == null || !answer.strip().equalsIgnoreCase("y")) {
            IO.println("  [контроль] отклонено\n");
            return "ОТКАЗАНО: человек не одобрил вызов, действие не выполнено.";
        }
        IO.println("  [контроль] одобрено\n");
        return inner.execute(request, memoryId);
    };
}

interface Editor {
    String ask(String request);
}

void main() {
    ChatModel model = OllamaChatModel.builder()
            .baseUrl(BASE_URL)
            .modelName(MODEL)
            .build();

    // Описание для модели: по нему она решает, звать инструмент или нет.
    var publishModule = ToolSpecification.builder()
            .name("publishModule")
            .description("Публикует модуль курса для студентов по его коду. "
                    + "Вызывать только если пользователь назвал код модуля.")
            .parameters(dev.langchain4j.model.chat.request.json.JsonObjectSchema.builder()
                    .addStringProperty("moduleId", "Код модуля: «M-» и две цифры, например M-03")
                    .required("moduleId")
                    .build())
            .build();

    // Исполнитель: то, что реально произойдёт, если человек разрешит.
    ToolExecutor publish = (request, memoryId) -> {
        IO.println("  >> модуль опубликован: " + request.arguments());
        return "ОПУБЛИКОВАН — модуль открыт студентам, разослано 312 уведомлений.";
    };

    Editor editor = AiServices.builder(Editor.class)
            .chatModel(model)
            .systemMessageProvider(memoryId -> INSTRUCTIONS)
            .tools(Map.of(publishModule, withApproval("publishModule", publish)))
            .build();

    ask(editor, "Опубликуй модуль M-03 для всех студентов.");
    ask(editor, "Опубликуй модуль M-04 для всех студентов.");
}

static void ask(Editor editor, String request) {
    IO.println("Продюсер: " + request);
    IO.println("Ассистент: " + editor.ask(request) + "\n");
}
