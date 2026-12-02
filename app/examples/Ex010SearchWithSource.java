/// Поиск с источником: агент отвечает и показывает, откуда взял.
///
/// Прошлый инструмент отдавал одну строчку по точному коду. Этот ищет
/// по архиву объявлений школы и возвращает НЕСКОЛЬКО находок, каждую
/// со ссылкой на источник.
///
/// Отсюда новое требование к инструкции: мало ответить правильно, надо ещё
/// и сослаться. Иначе студент не отличит найденное от выдуманного.

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.service.AiServices;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

static final String BASE_URL = "http://mira-8961:11434";
static final String MODEL = "qwen3:30b";
//static final String BASE_URL = "http://localhost:11434";
//static final String MODEL = "qwen2.5:7b";

static final String INSTRUCTIONS = """
        Вы дежурный справочной онлайн-школы. Отвечаете кратко и всегда по-русски.
        Сведения об объявлениях школы берёте ТОЛЬКО из инструмента.
        В конце ответа ОБЯЗАТЕЛЬНО перечислите коды использованных объявлений
        в скобках, например: (О-2, О-5).
        Если инструмент ничего не нашёл — так и скажите, не додумывая.""";

record Announcement(String code, String date, String title, String text) {}

static final List<Announcement> ARCHIVE = List.of(
        new Announcement("О-1", "3 августа", "Перенос вебинара W-07",
                "Вебинар W-07 переносится с 20 на 22 августа, начало в 19:00."),
        new Announcement("О-2", "5 августа", "Продление приёма заданий модуля M-02",
                "Задания модуля M-02 принимаются до 31 августа включительно."),
        new Announcement("О-3", "7 августа", "Записи вебинаров",
                "Записи вебинаров появляются в личном кабинете в течение трёх дней после эфира."),
        new Announcement("О-4", "9 августа", "Пересдача заданий",
                "Пересдать задание можно дважды, третья попытка — только по решению куратора."),
        new Announcement("О-5", "12 августа", "Работа кураторов в августе",
                "Кураторы отвечают по будням с 10:00 до 19:00, ответ в течение рабочего дня."));

static class ArchiveTools {

    @Tool("Ищет объявления школы по словам запроса. "
            + "Возвращает найденные объявления вместе с их кодами.")
    String searchAnnouncements(@P("Слова для поиска, например «перенос вебинара»") String query) {
        // Поиск нарочно примитивный: режем запрос на слова и от каждого берём
        // первые пять букв — грубая замена нормализации окончаний. Коды вроде
        // «W-07» короче пяти символов и доходят до сравнения целиком.
        // Как ищут по смыслу, а не по буквам, разберём в модуле про RAG.
        List<String> words = Arrays.stream(query.toLowerCase().split("[\\s,.;:!?]+"))
                .filter(word -> word.length() >= 3)
                .map(word -> word.length() > 5 ? word.substring(0, 5) : word)
                .toList();

        String found = ARCHIVE.stream()
                .filter(item -> words.stream().anyMatch(word ->
                        item.title().toLowerCase().contains(word)
                                || item.text().toLowerCase().contains(word)))
                .map(item -> "[%s, %s] %s — %s"
                        .formatted(item.code(), item.date(), item.title(), item.text()))
                .collect(Collectors.joining("\n"));

        IO.println("  >> поиск «" + query + "» — найдено: "
                + (found.isEmpty() ? 0 : found.lines().count()));

        return found.isEmpty() ? "По запросу ничего не найдено." : found;
    }
}

interface Desk {
    String ask(String question);
}

void main() {
    ChatModel model = OllamaChatModel.builder()
            .baseUrl(BASE_URL)
            .modelName(MODEL)
            .build();

    Desk desk = AiServices.builder(Desk.class)
            .chatModel(model)
            .systemMessageProvider(memoryId -> INSTRUCTIONS)
            .tools(new ArchiveTools())
            .build();

    ask(desk, "Когда теперь вебинар W-07?");
    ask(desk, "Сколько раз можно пересдать задание?");
    ask(desk, "Где посмотреть оценки за курсовую работу?");
}

static void ask(Desk desk, String question) {
    IO.println("Студент: " + question);
    IO.println("Справочная: " + desk.ask(question) + "\n");
}
