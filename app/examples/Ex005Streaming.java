/// Потоковый вывод: ответ печатается по мере рождения.
///
/// Пока модель думает, экран пустой — и на длинном ответе это ощущается
/// как зависание. Поток убирает паузу: первые слова появляются через
/// доли секунды, а не через десять.
///
/// Ответ при этом тот же самый. Меняется не он, а только то, когда
/// пользователь начинает его видеть.

import dev.langchain4j.model.ollama.OllamaStreamingChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.TokenStream;
import java.util.concurrent.CountDownLatch;

static final String BASE_URL = "http://mira-8961:11434";
static final String MODEL = "qwen3:30b";

static final String INSTRUCTIONS = """
        Вы специалист технической поддержки онлайн-школы.
        Отвечаете по делу и всегда по-русски.""";

static final String QUESTION = """
        Видео к модулю M-02 не открывается, крутится загрузка.
        Разбери по шагам, что проверить.""";

// Возвращаемый тип TokenStream — единственное отличие от обычного агента.
interface Support {
    TokenStream ask(String question);
}

void main() throws InterruptedException {
    var model = OllamaStreamingChatModel.builder()
            .baseUrl(BASE_URL)
            .modelName(MODEL)
            .build();

    Support support = AiServices.builder(Support.class)
            .streamingChatModel(model)
            .systemMessageProvider(memoryId -> INSTRUCTIONS)
            .build();

    IO.println("Студент: " + QUESTION + "\n");
    IO.print("Поддержка: ");

    long started = System.nanoTime();
    // Поток асинхронный: main дойдёт до конца раньше, чем придут токены.
    // Ждать его — забота вызывающего, здесь это делает защёлка.
    var finished = new CountDownLatch(1);

    support.ask(QUESTION)
            .onPartialResponse(IO::print)
            .onCompleteResponse(response -> {
                IO.println("\n\n[поток закончился за %.1f с]"
                        .formatted((System.nanoTime() - started) / 1e9));
                finished.countDown();
            })
            .onError(error -> {
                IO.println("\nОшибка: " + error.getMessage());
                finished.countDown();
            })
            .start();

    finished.await();
}