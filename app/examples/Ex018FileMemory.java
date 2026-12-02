/// Память в файле: то, что агент узнал, переживает перезапуск.
///
/// Карточка прошлого урока жила в поле объекта — то есть до конца программы.
/// Здесь она уезжает в файл, и «завтра» куратор помнит предпочтения студента,
/// хотя истории разговора у него нет никакой.
///
/// Обратите внимание на разделение: история — это стенограмма, она сессионная
/// и одноразовая. Факты о человеке — это профиль, он живёт дольше диалога.

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.SystemMessage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

static final String BASE_URL = "http://mira-8961:11434";
static final String MODEL = "qwen3:30b";
static final String STUDENT_ID = "S-4471";

static final ObjectMapper JSON = new ObjectMapper();

static Path memoryFile() {
    return Path.of("student-memory-" + STUDENT_ID + ".json");
}

/// Служебный агент вынимает из реплики устойчивые предпочтения — то, что
/// пригодится и через три месяца. Разовые просьбы сюда попадать не должны.
interface FactExtractor {

    @SystemMessage("""
            Вы извлекаете из реплики студента УСТОЙЧИВЫЕ предпочтения:
            как ему удобно учиться, когда он занимается, номер студенческого.
            Каждый факт — короткой фразой. Разовые просьбы про конкретный
            модуль не берите. Если устойчивых фактов нет — верните пустой список.""")
    Facts extract(String line);
}

record Facts(List<String> facts) {}

static List<String> load() {
    try {
        return Files.exists(memoryFile())
                ? new ArrayList<>(List.of(JSON.readValue(memoryFile().toFile(), String[].class)))
                : new ArrayList<>();
    } catch (IOException failure) {
        return new ArrayList<>();
    }
}

static void save(List<String> facts) {
    try {
        JSON.writerWithDefaultPrettyPrinter().writeValue(memoryFile().toFile(), facts);
    } catch (IOException failure) {
        IO.println("  [память] не удалось сохранить: " + failure.getMessage());
    }
}

interface Tutor {
    String ask(String question);
}

static String instructionsFor(List<String> facts) {
    String known = facts.isEmpty()
            ? "Про студента пока ничего не известно."
            : "Известно про студента:\n- " + String.join("\n- ", facts);

    return """
            Вы куратор онлайн-школы. Составляя план занятий, всегда учитывайте
            известные предпочтения студента. Отвечаете кратко и только по-русски.
            """ + known;
}

void main() throws IOException {
    // Урок начинается с чистого листа, чтобы прогон был воспроизводимым.
    Files.deleteIfExists(memoryFile());

    ChatModel model = OllamaChatModel.builder().baseUrl(BASE_URL).modelName(MODEL).build();
    ChatModel strict = OllamaChatModel.builder()
            .baseUrl(BASE_URL).modelName(MODEL).responseFormat(ResponseFormat.JSON).build();

    FactExtractor extractor = AiServices.create(FactExtractor.class, strict);

    IO.println(">>> Сентябрь: куратор впервые слышит про предпочтения\n");

    String first = """
            Дай план по модулю M-02. На будущее: мой студенческий S-4471,
            я всегда прошу текстовые конспекты вместо видео и занимаюсь по вечерам.""";
    IO.println("Студент: " + first);
    IO.println("Куратор: " + tutorWith(model, load()).ask(first) + "\n");

    var facts = load();
    facts.addAll(extractor.extract(first).facts());
    save(facts);
    IO.println("  [память] записано фактов: " + facts.size() + "\n");

    IO.println(">>> Декабрь: новый агент, новая история — а память на месте\n");

    String second = "Составь план по модулю M-05 на следующую неделю.";
    IO.println("Студент: " + second);
    IO.println("Куратор: " + tutorWith(model, load()).ask(second) + "\n");

    IO.println("[диагностика] содержимое " + memoryFile() + ":");
    load().forEach(fact -> IO.println("  - " + fact));
}

/// Каждый «день» — свежий агент без истории. Общее у них только одно:
/// файл, из которого собирается инструкция.
static Tutor tutorWith(ChatModel model, List<String> facts) {
    return AiServices.builder(Tutor.class)
            .chatModel(model)
            .systemMessageProvider(memoryId -> instructionsFor(facts))
            .build();
}
