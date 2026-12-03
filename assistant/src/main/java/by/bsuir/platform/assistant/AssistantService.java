package by.bsuir.platform.assistant;

import by.bsuir.platform.contracts.Api;
import by.bsuir.platform.contracts.BusEvent;
import by.bsuir.platform.contracts.Failures;
import by.bsuir.platform.contracts.Topics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;

@Service
public class AssistantService implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);
    private final JdbcTemplate jdbc;
    private final AssistantOutbox outbox;
    private final RestClient identity;
    private final String internalToken;

    public AssistantService(@Qualifier("assistantJdbc") JdbcTemplate jdbc,
                            AssistantOutbox outbox,
                            @Value("${auth.service.url:http://127.0.0.1:8081}") String identityUrl,
                            @Value("${platform.internal.token}") String internalToken) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.identity = RestClient.builder().baseUrl(identityUrl).build();
        this.internalToken = internalToken;
    }

    public Api.DialogView ask(long userId, Long dialogId, String guestText, String answer, boolean escalated) {
        long id;
        if (dialogId == null) {
            id = next("assistant.dialogs");
            jdbc.update("insert into assistant.dialogs (id, user_id, status) values (?, ?, ?)",
                    id, userId, escalated ? "ESCALATED" : "OPEN");
        } else {
            Integer own = jdbc.queryForObject(
                    "select count(*) from assistant.dialogs where id = ? and user_id = ?",
                    Integer.class, dialogId, userId
            );
            if (own == null || own == 0) {
                throw new Failures.NotFoundException("Диалог не найден");
            }
            id = dialogId;
            if (escalated) {
                jdbc.update("update assistant.dialogs set status = 'ESCALATED' where id = ?", id);
            }
        }
        add(id, "GUEST", guestText);
        add(id, "ASSISTANT", answer);
        Api.DialogView dialog = load(id);
        if (escalated) {
            publishEscalation(dialog.id());
        }
        return dialog;
    }

    private void publishEscalation(long dialogId) {
        List<Long> staff = staffIds();
        if (staff.isEmpty()) {
            log.warn("Эскалация диалога {} не отправлена: сотрудники не найдены", dialogId);
            return;
        }
        for (Long workerId : staff) {
            outbox.enqueue(Topics.ASSISTANT_ESCALATED, BusEvent.of(
                    BusEvent.ASSISTANT_ESCALATED, null, workerId, null, null, null, null, null, dialogId
            ));
        }
        outbox.flush();
        log.info("Эскалация диалога {} отправлена сотрудникам {}", dialogId, staff);
    }

    private List<Long> staffIds() {
        try {
            Long[] ids = identity.get().uri("/auth/staff")
                    .header("X-Internal-Token", internalToken)
                    .retrieve()
                    .body(Long[].class);
            return ids == null ? List.of() : List.of(ids);
        } catch (RestClientException ex) {
            log.warn("Список сотрудников недоступен: {}", ex.toString());
            return List.of();
        }
    }

    private Api.DialogView load(long id) {
        String status = jdbc.queryForObject("select status from assistant.dialogs where id = ?", String.class, id);
        List<Api.MessageView> messages = jdbc.query(
                "select id, author, body from assistant.messages where dialog_id = ? order by id",
                (rs, n) -> new Api.MessageView(rs.getLong("id"), rs.getString("author"), rs.getString("body")),
                id
        );
        return new Api.DialogView(id, status, messages);
    }

    private void add(long dialogId, String author, String body) {
        jdbc.update("insert into assistant.messages (id, dialog_id, author, body) values (?, ?, ?, ?)",
                next("assistant.messages"), dialogId, author, body);
    }

    private long next(String table) {
        Long id = jdbc.queryForObject("select coalesce(max(id), 0) + 1 from " + table, Long.class);
        return id == null ? 1 : id;
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer count = jdbc.queryForObject("select count(*) from assistant.dialogs", Integer.class);
        log.info("Assistant: своя схема assistant, диалогов {}", count);
    }
}
