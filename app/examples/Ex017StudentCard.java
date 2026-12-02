/// Свой компонент памяти: карточка студента вместо стенограммы.
///
/// История диалога помнит всё подряд и растёт без конца. Но куратору не нужна
/// стенограмма — ему нужны два факта: как зовут студента и что ему интересно.
///
/// Здесь появляется второй агент — служебный. Он не разговаривает с человеком,
/// а вытаскивает факты из его реплик по схеме. Карточка живёт отдельно
/// от истории и подмешивается в инструкцию перед каждым ходом.

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.SystemMessage;

static final String BASE_URL = "http://mira-8961:11434";
static final String MODEL = "qwen3:30b";

/// Карточка. Пустое поле означает «пока не знаем».
record StudentCard(String name, String topic) {

    boolean complete() {
        return filled(name) && filled(topic);
    }

    static boolean filled(String value) {
        return value != null && !value.isBlank() && !"null".equalsIgnoreCase(value.strip());
    }

    /// Новые сведения дополняют старые, но не затирают их пустотой:
    /// служебный агент видит только последнюю реплику и про остальное
    /// честно возвращает пусто.
    StudentCard merge(StudentCard fresh) {
        return new StudentCard(
                filled(fresh.name()) ? fresh.name() : name,
                filled(fresh.topic()) ? fresh.topic() : topic);
    }
}

/// Служебный агент. С человеком не разговаривает — только извлекает факты.
interface CardExtractor {

    @SystemMessage("""
            Вы извлекаете сведения о студенте из его реплики.
            name — как студента зовут, topic — какая тема ему интересна.
            Чего в реплике нет — оставляйте пустой строкой.
            Ничего не додумывайте.""")
    StudentCard extract(String line);
}

interface Tutor {
    String ask(String question);
}

/// Карточка живёт отдельно от агента — здесь, в обычном поле. Агент её
/// не хранит и о ней не знает: он каждый раз получает готовую инструкцию.
static StudentCard card = new StudentCard(null, null);
static Integer iteration =0;

/// Инструкция пересобирается перед каждым ходом под то, что уже известно.
static String instructionsFor(StudentCard card) {
    var briefing = new StringBuilder("""
            Вы куратор онлайн-школы, помогаете студентам выбрать материалы.
            Отвечаете кратко, всегда по-русски, ничего не выдумываете.
            """);

    briefing.append(StudentCard.filled(card.name())
            ? "Студента зовут " + card.name() + ".\n"
            : "Имя студента неизвестно: спросите его и не советуйте материалы, пока не узнаете.\n");

    briefing.append(StudentCard.filled(card.topic())
            ? "Студенту интересна тема «" + card.topic() + "», подстраивайте советы под неё.\n"
            : "Тема студента неизвестна: спросите её и не советуйте материалы, пока не узнаете.\n");

    return briefing.toString();
}

void main() {
    ChatModel model = OllamaChatModel.builder()
            .baseUrl(BASE_URL)
            .modelName(MODEL)
            .build();

    ChatModel strict = OllamaChatModel.builder()
            .baseUrl(BASE_URL)
            .modelName(MODEL)
            .responseFormat(ResponseFormat.JSON)
            .build();

    CardExtractor extractor = AiServices.create(CardExtractor.class, strict);

    // Слой «до»: инструкция собирается под текущее содержимое карточки.
    Tutor tutor = AiServices.builder(Tutor.class)
            .chatModel(model)
            .systemMessageProvider(memoryId -> instructionsFor(card))
            .build();

    for (String question : new String[] {
            "Посоветуй, что мне изучать дальше.",
            "Меня зовут Сергей, интересуюсь разработкой ИИ-агентов.",
            "Так что мне изучать дальше?",
            "На самом деле, я - Андрей. С какой задачи лучше начать?"}) {

        iteration++;
        printCard("   до");
        IO.println("Студент: " + question);
        IO.println("Куратор: " + tutor.ask(question) + "\n");

        // Слой «после»: из реплики студента вынимаются факты.
        if (!card.complete()) {
            card = card.merge(extractor.extract(question));
        }
        printCard("после");
    }
}

static String show(String value) {
    return StudentCard.filled(value) ? value : "—";
}

static void printCard(String phase){
    IO.println("  [шаг " + iteration + " карточка '"+ phase +"' ] имя: " + show(card.name())
            + " | тема: " + show(card.topic()) + "\n");
}