/// Первый агент: облачная модель через OpenRouter.
///
/// Интересна не программа, а граница. Код ничего не знает о том, чья модель ему
/// отвечает: он знает адрес, ключ и имя модели — три строки. В следующем примере
/// они поменяются на локальные, а всё остальное останется дословно тем же.

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.service.AiServices;
import java.time.Duration;

// Три строки, которые знают о провайдере. Больше о нём не знает никто.
static final String BASE_URL = "https://openrouter.ai/api/v1";
static final String MODEL = "nvidia/nemotron-3.5-lightning:free";
static final String API_KEY = System.getenv("OPENROUTER_API_KEY");

// Инструкция задаёт роль на весь разговор. Главная ручка управления поведением.
static final String INSTRUCTIONS = """
        Вы дежурный онлайн-школы. Отвечаете студентам на вопросы о курсе:
        доступ к модулям, расписание вебинаров, сроки сдачи заданий.
        Отвечаете кратко и всегда по-русски.""";

// Агент в LangChain4j — это интерфейс. Реализацию библиотека соберёт сама.
interface Helper {
    String ask(String question);
}

void main() {
    if (API_KEY == null || API_KEY.isBlank()) {
        throw new IllegalStateException("Задайте переменную окружения OPENROUTER_API_KEY");
    }
    IO.println(API_KEY);

    ChatModel model = OpenAiChatModel.builder()
            .baseUrl(BASE_URL)
            .apiKey(API_KEY)
            .modelName(MODEL)
            // Бесплатная модель в облаке думает десятки секунд. Значения
            // по умолчанию на это не рассчитаны — ответ приходит позже,
            // чем библиотека готова ждать, и вы видите «request timed out».
            .timeout(Duration.ofMinutes(3))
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
            // Сеть, ключ, лимиты — всё прилетает сюда. Разбор ошибок в лекции.
            IO.println("Ошибка: " + failure.getMessage() + "\n");
        }
    }
}

