package dev.turnaround;

import com.jayway.jsonpath.JsonPath;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class IncidentFlowTest {
    @Autowired MockMvc api;
    @Autowired JdbcTemplate db;

    @BeforeEach
    void clearQueue() {
        db.update("delete from incidents");
    }

    @Test
    void findsCasesByLiteralSearchAndFiltersAndReportsQueueTotals() throws Exception {
        create("Missing baggage cart", "HIGH");
        create("Cleaning completed", "LOW");
        api.perform(get("/api/incidents").param("q", "BaG").param("severity", "HIGH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].flight").value("ZX204"));
        api.perform(get("/api/incidents").param("q", "%"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        api.perform(get("/api/summary"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.urgent").value(1))
                .andExpect(jsonPath("$.awaiting").value(2));
    }

    @Test
    void rejectsInvalidInputAndSkippedWorkflowStates() throws Exception {
        api.perform(post("/api/incidents").contentType(APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.title").isString());
        String resource = create("Late equipment", "MEDIUM");
        api.perform(patch(resource + "/status").contentType(APPLICATION_JSON)
                        .content("""
                                {"status":"RESOLVED","revision":0}
                                """))
                .andExpect(status().isConflict());
        api.perform(get(resource)).andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void rejectsValuesPostgresCannotStoreAsValidationErrors() throws Exception {
        api.perform(post("/api/incidents").contentType(APPLICATION_JSON)
                        .content("""
                                {"title":"Bad\\u0000title","flight":"Z","airport":"LIS","description":"Check.","severity":"LOW"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.title").value("must not contain null characters"))
                .andExpect(jsonPath("$.fields.flight").value("must be a flight number such as ZX204"));
        api.perform(get("/api/incidents").param("q", "a\u0000b"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void createResponseMatchesThePersistedCase() throws Exception {
        var created = api.perform(post("/api/incidents").contentType(APPLICATION_JSON)
                        .content("""
                                {"title":"Stand blocked","flight":"ZX204","airport":"LIS","description":"Tow pending.","severity":"LOW"}
                                """))
                .andExpect(status().isCreated()).andReturn().getResponse();
        String createdAt = JsonPath.read(created.getContentAsString(), "$.createdAt");
        api.perform(get(created.getHeader("Location")))
                .andExpect(jsonPath("$.createdAt").value(createdAt))
                .andExpect(jsonPath("$.updatedAt").value(createdAt));
    }

    @Test
    void concurrentRequestsWithSameRevisionProduceOneWinner() throws Exception {
        String resource = create("Pushback approval pending", "HIGH");
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var task = (java.util.concurrent.Callable<Integer>) () -> {
                ready.countDown();
                if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Race did not start");
                return api.perform(patch(resource + "/status").contentType(APPLICATION_JSON)
                                .content("""
                                        {"status":"IN_PROGRESS","revision":0}
                                        """))
                        .andReturn().getResponse().getStatus();
            };
            var first = pool.submit(task);
            var second = pool.submit(task);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(new int[]{first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)})
                    .containsExactlyInAnyOrder(200, 409);
        }
        api.perform(get(resource)).andExpect(jsonPath("$.revision").value(1));
        api.perform(patch(resource + "/status").contentType(APPLICATION_JSON)
                        .content("""
                                {"status":"RESOLVED","revision":1}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RESOLVED"));
    }

    private String create(String title, String severity) throws Exception {
        return api.perform(post("/api/incidents").contentType(APPLICATION_JSON)
                        .content("""
                                {"title":"%s","flight":"zx204","airport":"lis","description":"Confirm with the shift lead.","severity":"%s"}
                                """.formatted(title, severity)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isString())
                .andReturn().getResponse().getHeader("Location");
    }
}
