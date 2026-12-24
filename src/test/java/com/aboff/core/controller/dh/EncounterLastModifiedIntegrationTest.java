package com.aboff.core.controller.dh;

import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Adversary;
import com.aboff.core.model.entity.dh.Encounter;
import com.aboff.core.model.entity.dh.EncounterAdversary;
import com.aboff.core.model.entity.dh.Environment;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.enums.AdversaryType;
import com.aboff.core.model.enums.EnvironmentType;
import com.aboff.core.model.enums.Role;
import com.aboff.core.security.CustomUserDetails;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Checks that an encounter's {@code lastModifiedAt} moves with every change a new fight would show,
 * and with nothing else. The GM screen compares it with the time a fight started.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class EncounterLastModifiedIntegrationTest {

    private static final LocalDateTime LONG_AGO = LocalDateTime.of(2020, 1, 1, 0, 0);

    /** The adversaries the encounter starts with, as a request lists them. */
    private static final String AS_IT_IS = "[{\"adversaryId\": %1$d, \"label\": \"Nib\"}, {\"adversaryId\": %2$d}]";

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @PersistenceContext
    private EntityManager entityManager;

    private User gameMaster;
    private Adversary first;
    private Adversary second;
    private Environment environment;
    private Encounter encounter;

    @BeforeEach
    void setUp() {
        gameMaster = persist(User.builder().username("gm").email("gm@example.com").role(Role.USER).build());
        Expansion expansion = persist(Expansion.builder().name("Encounter Time Test").isPublished(true).build());
        first = persist(adversary("First", expansion));
        second = persist(adversary("Second", expansion));
        environment = persist(Environment.builder().name("Example").expansion(expansion).createdBy(gameMaster)
                .tier(1).environmentType(EnvironmentType.EXPLORATION).difficulty(10)
                .isOfficial(false).isPublic(false).build());
        encounter = persist(Encounter.builder().name("Example").tier(1).partySize(4).createdBy(gameMaster)
                .isOfficial(false).isPublic(false).build());
        addInstance(first, "Nib", 0);
        addInstance(second, null, 1);
    }

    // ==================== changes ====================

    @ParameterizedTest
    @ValueSource(strings = {
            // added, removed, counted
            "[{\"adversaryId\": %1$d, \"label\": \"Nib\"}, {\"adversaryId\": %2$d}, {\"adversaryId\": %2$d}]",
            "[{\"adversaryId\": %1$d, \"label\": \"Nib\"}]",
            "[]",
            // another order, label or tier, and another adversary
            "[{\"adversaryId\": %2$d}, {\"adversaryId\": %1$d, \"label\": \"Nib\"}]",
            "[{\"adversaryId\": %1$d, \"label\": \"Tuck\"}, {\"adversaryId\": %2$d}]",
            "[{\"adversaryId\": %1$d}, {\"adversaryId\": %2$d}]",
            "[{\"adversaryId\": %1$d, \"label\": \"Nib\", \"tierOverride\": 2}, {\"adversaryId\": %2$d}]",
            "[{\"adversaryId\": %1$d, \"label\": \"Nib\"}, {\"adversaryId\": %1$d}]"
    })
    void changedAdversaries(String adversaries) throws Exception {
        expectMovesAfter(updateAdversaries(adversaries));
    }

    @Test
    void adversaryIds() throws Exception {
        expectMovesAfter(update("{\"adversaryIds\": [%d]}".formatted(first.getId())));
    }

    @Test
    void addedAdversary() throws Exception {
        expectMovesAfter(post("/api/dh/encounters/{id}/adversaries", encounter.getId())
                .param("adversaryId", first.getId().toString()));
    }

    @Test
    void removedAdversary() throws Exception {
        Long instanceId = encounter.getEncounterAdversaries().getFirst().getId();

        expectMovesAfter(delete("/api/dh/encounters/{id}/adversaries/{instanceId}", encounter.getId(), instanceId));
    }

    @Test
    void environment() throws Exception {
        expectMovesAfter(update("{\"environmentId\": %d}".formatted(environment.getId())));
    }

    @Test
    void name() throws Exception {
        expectMovesAfter(update("{\"name\": \"Another\"}"));
    }

    // ==================== no change ====================

    @Test
    void savedAsItIs_LeavesTheTimeAndTheInstances() throws Exception {
        List<Long> instanceIds = instanceIds();

        expectStaysAfter(update("{\"name\": \"Example\", \"description\": \"\", \"tier\": 1, \"partySize\": 4, \"adversaries\": "
                + AS_IT_IS.formatted(first.getId(), second.getId()) + "}"));

        assertThat(instanceIds()).isEqualTo(instanceIds);
    }

    @Test
    void fight() throws Exception {
        resetTime();
        String run = perform(post("/api/dh/encounters/{id}/runs", encounter.getId()).content("{}"));
        long runId = objectMapper.readTree(run).get("id").asLong();
        long instanceId = objectMapper.readTree(run).get("adversaries").get(0).get("id").asLong();

        perform(patch("/api/dh/encounter-runs/{runId}/adversaries/{instanceId}", runId, instanceId)
                .content("{\"hitPointsMarked\": 1}"));
        perform(post("/api/dh/encounter-runs/{runId}/adversaries", runId)
                .content("{\"adversaryId\": %d}".formatted(first.getId())));
        perform(post("/api/dh/encounter-runs/{runId}/reset", runId));
        perform(post("/api/dh/encounter-runs/{runId}/complete", runId));
        perform(post("/api/dh/encounter-runs/{runId}/reopen", runId));

        assertThat(savedTime()).isEqualTo(LONG_AGO);
    }

    @Test
    void editedAdversary() {
        resetTime();

        entityManager.find(Adversary.class, first.getId()).setName("Another");

        assertThat(savedTime()).isEqualTo(LONG_AGO);
    }

    // ==================== helpers ====================

    private Adversary adversary(String name, Expansion expansion) {
        return Adversary.builder().name(name).expansion(expansion).createdBy(gameMaster)
                .adversaryType(AdversaryType.STANDARD).tier(1).difficulty(11).hitPointMax(6).stressMax(3).build();
    }

    private void addInstance(Adversary adversary, String label, int displayOrder) {
        encounter.getEncounterAdversaries().add(persist(EncounterAdversary.builder()
                .encounter(encounter).adversary(adversary).label(label).displayOrder(displayOrder).build()));
    }

    private <T> T persist(T entity) {
        entityManager.persist(entity);
        return entity;
    }

    private MockHttpServletRequestBuilder update(String body) {
        return put("/api/dh/encounters/{id}", encounter.getId()).content(body);
    }

    private MockHttpServletRequestBuilder updateAdversaries(String adversaries) {
        return update("{\"adversaries\": " + adversaries.formatted(first.getId(), second.getId()) + "}");
    }

    private String perform(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON)
                        .with(user(new CustomUserDetails(gameMaster))))
                .andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString();
    }

    private void resetTime() {
        entityManager.flush();
        entityManager.createQuery("UPDATE Encounter e SET e.lastModifiedAt = :longAgo WHERE e.id = :id")
                .setParameter("longAgo", LONG_AGO).setParameter("id", encounter.getId()).executeUpdate();
        entityManager.clear();
    }

    private LocalDateTime savedTime() {
        entityManager.flush();
        entityManager.clear();
        return entityManager.find(Encounter.class, encounter.getId()).getLastModifiedAt();
    }

    private List<Long> instanceIds() {
        entityManager.flush();
        entityManager.clear();
        return entityManager.find(Encounter.class, encounter.getId()).getEncounterAdversaries().stream()
                .map(EncounterAdversary::getId).sorted().toList();
    }

    /** The answer, when there is one, must carry the same time as the next read. */
    private void expectMovesAfter(MockHttpServletRequestBuilder request) throws Exception {
        resetTime();

        String answer = perform(request);

        LocalDateTime saved = savedTime();
        assertThat(saved).isAfter(LONG_AGO);
        if (!answer.isEmpty()) {
            assertThat(LocalDateTime.parse(objectMapper.readTree(answer).get("lastModifiedAt").asText()))
                    .isEqualTo(saved);
        }
    }

    private void expectStaysAfter(MockHttpServletRequestBuilder request) throws Exception {
        resetTime();

        perform(request);

        assertThat(savedTime()).isEqualTo(LONG_AGO);
    }
}
