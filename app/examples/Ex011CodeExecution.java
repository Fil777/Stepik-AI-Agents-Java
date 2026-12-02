/// Агент исполняет код: считать умеет не модель, а Python.
///
/// Языковая модель предсказывает текст, а не вычисляет. Спросите её про
/// двенадцатое число Фибоначчи — она ответит уверенно и, скорее всего, неверно.
///
/// Приём другой: пусть модель напишет программу, а считает пусть машина.
/// Инструмент здесь универсальный — он исполняет любой присланный код,
/// и вот с этого места начинаются вопросы безопасности.

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.service.AiServices;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

static final String BASE_URL = "http://mira-8961:11434";
static final String MODEL = "qwen3:30b";

static final String INSTRUCTIONS = """
        Вы вычислитель. На вопросы про числа НИКОГДА не отвечаете по памяти:
        пишете код на Python, исполняете его инструментом runPython
        и отвечаете строго по тому, что он напечатал.
        Код должен печатать результат через print. Отвечаете по-русски.""";

static class SandboxTools {

    @Tool("Исполняет код на Python и возвращает то, что код напечатал.")
    String runPython(@P("Код на Python. Результат печатать через print.") String code) {
        IO.println("  >> прислан код:\n" + code.indent(6).stripTrailing());
        try {
            var python = new ProcessBuilder("python3", "-c", code)
                    .redirectErrorStream(true)
                    .start();

            // Без предела по времени бесконечный цикл в присланном коде
            // повесит программу насмерть.
            if (!python.waitFor(20, TimeUnit.SECONDS)) {
                python.destroyForcibly();
                return "Ошибка: код исполнялся дольше 20 секунд и был остановлен.";
            }

            String output = new String(python.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return output.isBlank() ? "Код ничего не напечатал." : output;
        } catch (IOException | InterruptedException failure) {
            return "Ошибка запуска: " + failure.getMessage();
        }
    }
}

interface Cruncher {
    String ask(String task);
}

void main() {
    ChatModel model = OllamaChatModel.builder()
            .baseUrl(BASE_URL)
            .modelName(MODEL)
            .build();

    Cruncher cruncher = AiServices.builder(Cruncher.class)
            .chatModel(model)
            .systemMessageProvider(memoryId -> INSTRUCTIONS)
            .tools(new SandboxTools())
            .build();

    ask(cruncher, "Посчитай двенадцатое число Фибоначчи и скажи, простое оно или составное.");
}

static void ask(Cruncher cruncher, String task) {
    IO.println("Задача: " + task + "\n");
    IO.println("Вычислитель: " + cruncher.ask(task) + "\n");
}
