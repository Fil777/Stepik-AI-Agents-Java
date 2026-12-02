/// Сессия: у каждого собеседника своя память.
///
/// В модуле 2 память была одна на весь агент. Для консольной программы
/// с одним студентом это сходило с рук, для сервиса — нет.
///
/// Здесь у метода появляется второй параметр — идентификатор диалога.
/// По нему библиотека находит нужную историю: один агент, много памятей.

import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.UserMessage;

static final String BASE_URL = "http://mira-8961:11434";
static final String MODEL = "qwen2.5:7b";

static final String INSTRUCTIONS = """
        Вы куратор онлайн-школы, принимаете работы студентов. 
        Отвечаете коротко, всегда по-русски, никаких ответов с китайскими иероглифами. 
        Вы запоминаете, что именно студент сдал, 
        а если в истории ничего нет, так и ответьте, ничего не додумывая.""";

/// @MemoryId помечает параметр, по которому выбирается история.
/// @UserMessage — тот, который поедет модели как вопрос.
interface Tutor {
    String ask(@MemoryId String studentId, @UserMessage String question);
}

void main() {
    ChatModel model = OllamaChatModel.builder()
            .baseUrl(BASE_URL)
            .modelName(MODEL)
            .build();

    Tutor tutor = AiServices.builder(Tutor.class)
            .chatModel(model)
            .systemMessageProvider(memoryId -> INSTRUCTIONS)
            // Не один объект памяти, а фабрика: на каждый новый идентификатор
            // библиотека попросит у неё свежую историю.
            .chatMemoryProvider(memoryId -> MessageWindowChatMemory.withMaxMessages(20))
            .build();

    ask(tutor, "S-4471", "Сдаю проект по модулю M-02 и конспект по модулю M-03.");
    ask(tutor, "S-4471", "Напомните, что я вам сдавал?");

    IO.println("--- тот же вопрос, но другой студент ---\n");
    ask(tutor, "S-9002", "Напомните, что я вам сдавал?");
}

static void ask(Tutor tutor, String studentId, String question) {
    IO.println("Студент " + studentId + ": " + question);
    IO.println("Куратор: " + tutor.ask(studentId, question) + "\n");
}
