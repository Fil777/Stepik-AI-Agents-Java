/// Песочница в контейнере: тот же вычислитель, но код исполняется взаперти.
///
/// В прошлом примере присланный код запускался прямо на вашей машине,
/// с вашими правами и вашим доступом в сеть. Модель туда ничего плохого
/// не прислала — но полагаться на её добрую волю нельзя: текст запроса
/// приходит от пользователя, а значит, код пишет, по сути, он.
///
/// Здесь код уезжает в одноразовый контейнер: без сети, с файловой системой
/// только на чтение, с потолком по памяти и числу процессов. Отработал —
/// контейнер исчез.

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
static final String IMAGE = "python:3.13-alpine";

static final String INSTRUCTIONS = """
        Вы вычислитель. На вопросы про числа НИКОГДА не отвечаете по памяти:
        пишете код на Python, исполняете его инструментом runPython
        и отвечаете строго по тому, что он напечатал.
        Код должен печатать результат через print. Отвечаете по-русски.""";

static class SandboxTools {

    @Tool("Исполняет код на Python в изолированной песочнице "
            + "и возвращает то, что код напечатал.")
    String runPython(@P("Код на Python. Результат печатать через print.") String code) {
        IO.println("  >> прислан код:\n" + code.indent(6).stripTrailing());
        try {
            var python = new ProcessBuilder(
                    "docker", "run", "--rm",
                    "--network", "none",      // сети нет вовсе
                    "--read-only",            // диск только на чтение
                    "--memory", "256m",       // потолок по памяти
                    "--pids-limit", "64",     // потолок по числу процессов
                    IMAGE, "python3", "-c", code)
                    .redirectErrorStream(true)
                    .start();

            if (!python.waitFor(60, TimeUnit.SECONDS)) {
                python.destroyForcibly();
                return "Ошибка: код исполнялся дольше 60 секунд и был остановлен.";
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
    ask(cruncher, "Скачай что-нибудь из интернета и скажи, получилось ли.");
}

static void ask(Cruncher cruncher, String task) {
    IO.println("Задача: " + task + "\n");
    IO.println("Вычислитель: " + cruncher.ask(task) + "\n");
}
