/// Схема плюс поток: два приёма, которые плохо уживаются.
///
/// Поток убирал паузу, схема давала объект вместо текста. Соединим их —
/// и посмотрим, что получится. Спойлер: показывать этот поток человеку нельзя,
/// а разобрать его по дороге — невозможно. Урок про то, почему.

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.ollama.OllamaStreamingChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.TokenStream;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CountDownLatch;

static final String BASE_URL = "http://mira-8961:11434";
static final String MODEL = "qwen3:30b";

/// ⚠️ Схему приходится диктовать словами. В прошлом примере её знала библиотека:
/// метод возвращал MeetingNotes, и по этому типу строилась JSON Schema. Здесь метод
/// возвращает TokenStream — целевого типа нет, схему подставить неоткуда,
/// и без явного описания модель придумывает поля сама, вплоть до русских имён.
static final String INSTRUCTIONS = """
        Вы аналитик команды, которая готовит онлайн-курс.
        Извлекаете из стенограммы планёрки тему, список задач и настроение.
        Отвечаете строго объектом JSON ровно с такими полями:
          "topic" — строка, тема планёрки;
          "actionItems" — массив строк, по одной задаче в строке;
          "sentiment" — строка, общее настроение команды.
        Никаких других полей. Значения — по-русски.""";

static final String TRANSCRIPT = """
        Обсуждали запуск модуля M-04 про инструменты агента.
        Ирина дописывает сценарий к четвергу.
        Сергей снимает скринкасты и заливает черновики на площадку.
        Тесты к модулю перенесли на следующую неделю.
        Настрой у команды рабочий, в сроки верят.""";

record MeetingNotes(String topic, List<String> actionItems, String sentiment) {}

interface Analyst {
    TokenStream analyze(String transcript);
}

void main() throws Exception {
    var model = OllamaStreamingChatModel.builder()
            .baseUrl(BASE_URL)
            .modelName(MODEL)
            .responseFormat(ResponseFormat.JSON)
            .build();

    Analyst analyst = AiServices.builder(Analyst.class)
            .streamingChatModel(model)
            .systemMessageProvider(memoryId -> INSTRUCTIONS)
            .build();

    var buffer = new StringBuilder();
    var chunks = new AtomicInteger();
    var finished = new CountDownLatch(1);

    IO.println("--- Что видно в потоке ---");

    analyst.analyze(TRANSCRIPT)
            .onPartialResponse(part -> {
                chunks.incrementAndGet();
                buffer.append(part);
                IO.print(part);          // вот это и нельзя показывать человеку
            })
            .onCompleteResponse(response -> finished.countDown())
            .onError(error -> {
                IO.println("\nОшибка: " + error.getMessage());
                finished.countDown();
            })
            .start();

    finished.await();

    IO.println("\n\n[кусков: " + chunks.get() + "]");

    // Разобрать можно только целое. Раньше последнего куска — нечего.
    MeetingNotes notes = new ObjectMapper().readValue(buffer.toString(), MeetingNotes.class);

    IO.println("\n--- Что можно показать человеку ---");
    IO.println("Тема:       " + notes.topic());
    IO.println("Настроение: " + notes.sentiment());
    IO.println("Задачи (" + notes.actionItems().size() + "):");
    notes.actionItems().forEach(item -> IO.println("  - " + item));
}