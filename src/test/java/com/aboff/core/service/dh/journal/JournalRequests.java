package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.enums.JournalItemType;
import com.jayway.jsonpath.JsonPath;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.aboff.core.service.dh.journal.JournalFixture.signedInAs;
import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.toMap;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sends requests for the journal's integration tests. Before each one everything is written to the database
 * and forgotten, or the test would read what is still in memory.
 */
class JournalRequests {

    private final MockMvc mockMvc;
    private final JournalFixture fixture;
    private final Campaign campaign;
    private final User gameMaster;

    JournalRequests(MockMvc mockMvc, JournalFixture fixture, Campaign campaign, User gameMaster) {
        this.mockMvc = mockMvc;
        this.fixture = fixture;
        this.campaign = campaign;
        this.gameMaster = gameMaster;
    }

    ResultActions as(User person, AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        fixture.done();
        return mockMvc.perform(request.with(signedInAs(person)));
    }

    ResultActions asGameMaster(AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        return as(gameMaster, request);
    }

    ResultActions asGameMaster(AbstractMockHttpServletRequestBuilder<?> request, String json) throws Exception {
        return asGameMaster(request.contentType(MediaType.APPLICATION_JSON).content(json));
    }

    /** Changes who a page, or something on it, is for. */
    ResultActions giveTo(JournalItemType type, String id, String audienceJson) throws Exception {
        return changeAudience("{ \"type\": \"%s\", \"id\": \"%s\", \"audience\": %s }".formatted(type, id, audienceJson));
    }

    /** Changes who something on a page is for, and opens the page with it. */
    ResultActions openWith(JournalItemType type, String id, String audienceJson) throws Exception {
        return changeAudience("{ \"type\": \"%s\", \"id\": \"%s\", \"audience\": %s, \"openPage\": true }"
                .formatted(type, id, audienceJson));
    }

    /** Changes who something is for, as an author who saw these stamps. The page opens with it. */
    ResultActions giveAsSeen(Map<String, String> seen, JournalItemType type, String id, String audienceJson) throws Exception {
        return changeAudience("{ \"type\": \"%s\", \"id\": \"%s\", \"audience\": %s, \"openPage\": true, \"seen\": %s }"
                .formatted(type, id, audienceJson, asJson(seen)));
    }

    /** The stamps of a page and everything on it, as game masters get them. */
    Map<String, String> stampsOf(String pageId) throws Exception {
        return stampsIn(succeed(asGameMaster(
                get("/api/dh/campaigns/{campaignId}/journal/gm/pages/{pageId}", campaign.getId(), pageId))));
    }

    /** The stamps of only some things on a page. */
    Map<String, String> stampsOf(String pageId, String... ids) throws Exception {
        Map<String, String> stamps = stampsOf(pageId);
        stamps.keySet().retainAll(List.of(ids));
        return stamps;
    }

    private ResultActions changeAudience(String json) throws Exception {
        return asGameMaster(put("/api/dh/campaigns/{campaignId}/journal/gm/audience", campaign.getId()), json);
    }

    /** All stamps in an answer, by the IDs of what they belong to. */
    static Map<String, String> stampsIn(String answer) {
        List<Map<String, String>> stamped = JsonPath.read("[%s]".formatted(answer), "$..[?(@.stamp)]");
        return stamped.stream().collect(toMap(thing -> thing.get("id"), thing -> thing.get("stamp"), (one, same) -> same));
    }

    /** Some stamps, with those in another answer in their place. */
    static Map<String, String> withStampsIn(String answer, Map<String, String> stamps) {
        Map<String, String> latest = new HashMap<>(stamps);
        latest.putAll(stampsIn(answer));
        return latest;
    }

    static String withoutStamps(String answer) {
        return answer.replaceAll(",?\"stamp\":\"[^\"]*\"", "");
    }

    static String asJson(Map<String, String> values) {
        return values.entrySet().stream()
                .map(entry -> "\"%s\": \"%s\"".formatted(entry.getKey(), entry.getValue()))
                .collect(joining(", ", "{ ", " }"));
    }

    static String body(ResultActions answer) throws Exception {
        return answer.andReturn().getResponse().getContentAsString();
    }

    /** The body of an answer that has to be a success. */
    static String succeed(ResultActions answer) throws Exception {
        return body(answer.andExpect(status().is2xxSuccessful()));
    }
}
