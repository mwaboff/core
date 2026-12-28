package com.aboff.core.controller.dh;

import com.aboff.core.model.dto.dh.request.UpdateCampaignFearRequest;
import com.aboff.core.model.dto.dh.request.UpdateCampaignGmNotesRequest;
import com.aboff.core.model.entity.ActiveToken;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.ActiveTokenRepository;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.security.JwtTokenProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for the GM Screen endpoints on CampaignController:
 * {@code PATCH /api/dh/campaigns/{id}/fear} and {@code PATCH /api/dh/campaigns/{id}/gm-notes}.
 * <p>
 * Also covers who gets these two in an answer: {@code gmNotes} must never reach a player through any
 * campaign read endpoint, and {@code fear} only while the game master shares it.
 * </p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class CampaignGmScreenIntegrationTest {

    private static final String FEAR_PATH = "/api/dh/campaigns/{id}/fear";
    private static final String GM_NOTES_PATH = "/api/dh/campaigns/{id}/gm-notes";

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ActiveTokenRepository activeTokenRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User creator;
    private User gm2;
    private User player1;
    private User outsider;
    private User moderator;
    private String creatorToken;
    private String gm2Token;
    private String player1Token;
    private String outsiderToken;
    private String moderatorToken;
    private Campaign testCampaign;

    @BeforeEach
    void setUp() {
        creator = createUserWithRole("gmscreen-creator", "gmscreen-creator@example.com", Role.USER);
        gm2 = createUserWithRole("gmscreen-gm2", "gmscreen-gm2@example.com", Role.USER);
        player1 = createUserWithRole("gmscreen-player1", "gmscreen-player1@example.com", Role.USER);
        outsider = createUserWithRole("gmscreen-outsider", "gmscreen-outsider@example.com", Role.USER);
        moderator = createUserWithRole("gmscreen-moderator", "gmscreen-moderator@example.com", Role.MODERATOR);

        creatorToken = jwtTokenProvider.generateToken(creator);
        gm2Token = jwtTokenProvider.generateToken(gm2);
        player1Token = jwtTokenProvider.generateToken(player1);
        outsiderToken = jwtTokenProvider.generateToken(outsider);
        moderatorToken = jwtTokenProvider.generateToken(moderator);

        storeTokenInDatabase(creator.getId(), creatorToken);
        storeTokenInDatabase(gm2.getId(), gm2Token);
        storeTokenInDatabase(player1.getId(), player1Token);
        storeTokenInDatabase(outsider.getId(), outsiderToken);
        storeTokenInDatabase(moderator.getId(), moderatorToken);

        testCampaign = createCampaign("GM Screen Campaign", "For GM screen tests", creator);
        addGameMaster(testCampaign, gm2);
        addPlayer(testCampaign, player1);
    }

    // ==================== PATCH FEAR — AUTHORIZATION ====================

    @Test
    void updateFear_AsCreator_Returns200AndPersists() throws Exception {
        mockMvc.perform(patchFear(testCampaign.getId(), 5, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fear").value(5));

        assertThat(campaignRepository.findById(testCampaign.getId()).orElseThrow().getFear()).isEqualTo(5);
    }

    @Test
    void updateFear_AsGameMaster_Returns200() throws Exception {
        mockMvc.perform(patchFear(testCampaign.getId(), 3, gm2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fear").value(3));
    }

    @Test
    void updateFear_AsModerator_Returns200() throws Exception {
        mockMvc.perform(patchFear(testCampaign.getId(), 7, moderatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fear").value(7));
    }

    @Test
    void updateFear_AsPlayer_Returns403() throws Exception {
        mockMvc.perform(patchFear(testCampaign.getId(), 4, player1Token))
                .andExpect(status().isForbidden());
    }

    @Test
    void updateFear_AsNonParticipant_Returns403() throws Exception {
        mockMvc.perform(patchFear(testCampaign.getId(), 4, outsiderToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void updateFear_Unauthenticated_Returns401() throws Exception {
        mockMvc.perform(patch(FEAR_PATH, testCampaign.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fearBody(4)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void updateFear_UnknownCampaign_Returns404() throws Exception {
        mockMvc.perform(patchFear(999999L, 4, creatorToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void updateFear_EndedCampaign_Returns400() throws Exception {
        endCampaign(testCampaign);

        mockMvc.perform(patchFear(testCampaign.getId(), 4, creatorToken))
                .andExpect(status().isBadRequest());
    }

    // ==================== PATCH FEAR — VALIDATION ====================

    @Test
    void updateFear_BelowMinimum_Returns400() throws Exception {
        mockMvc.perform(patchFear(testCampaign.getId(), -1, creatorToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateFear_AboveMaximum_Returns400() throws Exception {
        mockMvc.perform(patchFear(testCampaign.getId(), 13, creatorToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateFear_AtBoundaries_Returns200() throws Exception {
        mockMvc.perform(patchFear(testCampaign.getId(), 0, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fear").value(0));

        mockMvc.perform(patchFear(testCampaign.getId(), 12, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fear").value(12));
    }

    @Test
    void updateFear_MissingField_Returns400() throws Exception {
        mockMvc.perform(patch(FEAR_PATH, testCampaign.getId())
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    // ==================== PATCH GM NOTES — AUTHORIZATION ====================

    @Test
    void updateGmNotes_AsCreator_Returns200AndPersists() throws Exception {
        mockMvc.perform(patchGmNotes(testCampaign.getId(), "Session 1 prep", creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gmNotes").value("Session 1 prep"));

        assertThat(campaignRepository.findById(testCampaign.getId()).orElseThrow().getGmNotes())
                .isEqualTo("Session 1 prep");
    }

    @Test
    void updateGmNotes_AsGameMaster_Returns200() throws Exception {
        mockMvc.perform(patchGmNotes(testCampaign.getId(), "GM2 was here", gm2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gmNotes").value("GM2 was here"));
    }

    @Test
    void updateGmNotes_AsModerator_Returns200() throws Exception {
        mockMvc.perform(patchGmNotes(testCampaign.getId(), "Moderated", moderatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gmNotes").value("Moderated"));
    }

    @Test
    void updateGmNotes_AsPlayer_Returns403() throws Exception {
        mockMvc.perform(patchGmNotes(testCampaign.getId(), "sneaky", player1Token))
                .andExpect(status().isForbidden());
    }

    @Test
    void updateGmNotes_AsNonParticipant_Returns403() throws Exception {
        mockMvc.perform(patchGmNotes(testCampaign.getId(), "sneaky", outsiderToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void updateGmNotes_Unauthenticated_Returns401() throws Exception {
        mockMvc.perform(patch(GM_NOTES_PATH, testCampaign.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(gmNotesBody("anon")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void updateGmNotes_UnknownCampaign_Returns404() throws Exception {
        mockMvc.perform(patchGmNotes(999999L, "notes", creatorToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void updateGmNotes_EndedCampaign_Returns400() throws Exception {
        endCampaign(testCampaign);

        mockMvc.perform(patchGmNotes(testCampaign.getId(), "notes", creatorToken))
                .andExpect(status().isBadRequest());
    }

    // ==================== PATCH GM NOTES — VALIDATION & STORAGE ====================

    @Test
    void updateGmNotes_NullNotes_Returns400() throws Exception {
        mockMvc.perform(patch(GM_NOTES_PATH, testCampaign.getId())
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gmNotes\":null}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateGmNotes_AtMaxLength_Returns200() throws Exception {
        String notes = "a".repeat(50000);

        mockMvc.perform(patchGmNotes(testCampaign.getId(), notes, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gmNotes").value(notes));
    }

    @Test
    void updateGmNotes_ExceedsMaxLength_Returns400() throws Exception {
        mockMvc.perform(patchGmNotes(testCampaign.getId(), "a".repeat(50001), creatorToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateGmNotes_EmptyString_ClearsNotes() throws Exception {
        mockMvc.perform(patchGmNotes(testCampaign.getId(), "something", creatorToken))
                .andExpect(status().isOk());

        mockMvc.perform(patchGmNotes(testCampaign.getId(), "", creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gmNotes").value(""));

        assertThat(campaignRepository.findById(testCampaign.getId()).orElseThrow().getGmNotes()).isEmpty();
    }

    @Test
    void updateGmNotes_SpecialCharacters_ComeBackAsTyped() throws Exception {
        String typed = "HP < 5 & <secret door> &lt;b&gt;";

        mockMvc.perform(patchGmNotes(testCampaign.getId(), typed, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gmNotes").value(typed));

        assertThat(campaignRepository.findById(testCampaign.getId()).orElseThrow().getGmNotes()).isEqualTo(typed);
    }

    // ==================== PATCH GM NOTES — VERSION ====================

    @Test
    void updateGmNotes_FromCurrentVersion_SavesAndRaisesVersion() throws Exception {
        mockMvc.perform(patchGmNotes(testCampaign.getId(), "first", 0, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gmNotesVersion").value(1));

        mockMvc.perform(patchGmNotes(testCampaign.getId(), "second", 1, gm2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gmNotes").value("second"))
                .andExpect(jsonPath("$.gmNotesVersion").value(2));
    }

    @Test
    void updateGmNotes_SecondGmFromTheSameVersion_Returns409AndChangesNothing() throws Exception {
        mockMvc.perform(patchGmNotes(testCampaign.getId(), "from the creator", 0, creatorToken))
                .andExpect(status().isOk());

        mockMvc.perform(patchGmNotes(testCampaign.getId(), "from the second GM", 0, gm2Token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Edit Conflict"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.path").value("/api/dh/campaigns/" + testCampaign.getId() + "/gm-notes"));

        // What a client reads next, to show the other text.
        mockMvc.perform(get("/api/dh/campaigns/{id}", testCampaign.getId())
                        .cookie(new Cookie("AUTH_TOKEN", gm2Token)))
                .andExpect(jsonPath("$.gmNotes").value("from the creator"))
                .andExpect(jsonPath("$.gmNotesVersion").value(1));
    }

    @Test
    void updateGmNotes_RetryOfTheStoredText_SucceedsWithoutRaisingVersion() throws Exception {
        // Tidying changes this text, so the retry never equals the stored notes letter for letter.
        String typed = "HP < 5 &\r\n<secret\u0007 door>";
        mockMvc.perform(patchGmNotes(testCampaign.getId(), typed, 0, creatorToken))
                .andExpect(status().isOk());

        mockMvc.perform(patchGmNotes(testCampaign.getId(), typed, 0, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gmNotesVersion").value(1));
    }

    @Test
    void updateGmNotes_WithoutVersion_OverwritesAndRaisesVersion() throws Exception {
        mockMvc.perform(patchGmNotes(testCampaign.getId(), "first", 0, creatorToken))
                .andExpect(status().isOk());

        mockMvc.perform(patchGmNotes(testCampaign.getId(), "no version", gm2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gmNotes").value("no version"))
                .andExpect(jsonPath("$.gmNotesVersion").value(2));

        mockMvc.perform(patchGmNotes(testCampaign.getId(), "too late", 1, creatorToken))
                .andExpect(status().isConflict());
    }

    @Test
    void updateGmNotes_StaleVersionAsPlayer_Returns403() throws Exception {
        seedGmScreenState();

        mockMvc.perform(patchGmNotes(testCampaign.getId(), "sneaky", 99, player1Token))
                .andExpect(status().isForbidden());
    }

    @Test
    void updateFear_LeavesGmNotesVersionAlone() throws Exception {
        seedGmScreenState();

        mockMvc.perform(patchFear(testCampaign.getId(), 9, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gmNotesVersion").value(4));
    }

    // ==================== VISIBILITY: GET BY ID ====================

    @Test
    void getCampaignById_AsGameMaster_IncludesGmNotesAndFear() throws Exception {
        seedGmScreenState();

        mockMvc.perform(get("/api/dh/campaigns/{id}", testCampaign.getId())
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gmNotes").value("Secret prep"))
                .andExpect(jsonPath("$.gmNotesVersion").value(4))
                .andExpect(jsonPath("$.fear").value(6));
    }

    @Test
    void getCampaignById_AsPlayer_OmitsGmNotesAndFear() throws Exception {
        seedGmScreenState();

        mockMvc.perform(get("/api/dh/campaigns/{id}", testCampaign.getId())
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gmNotes").doesNotExist())
                .andExpect(jsonPath("$.gmNotesVersion").doesNotExist())
                .andExpect(jsonPath("$.fear").doesNotExist());
    }

    @Test
    void getCampaignById_AsPlayer_IncludesSharedFear() throws Exception {
        seedGmScreenState();
        campaignRepository.findById(testCampaign.getId()).orElseThrow().setFearShared(true);

        mockMvc.perform(get("/api/dh/campaigns/{id}", testCampaign.getId())
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gmNotes").doesNotExist())
                .andExpect(jsonPath("$.fear").value(6));
    }

    // ==================== VISIBILITY: GET /mine ====================

    @Test
    void getMyCampaigns_AsGameMaster_IncludesGmNotes() throws Exception {
        seedGmScreenState();

        mockMvc.perform(get("/api/dh/campaigns/mine")
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].gmNotes").value("Secret prep"))
                .andExpect(jsonPath("$.content[0].gmNotesVersion").value(4))
                .andExpect(jsonPath("$.content[0].fear").value(6));
    }

    @Test
    void getMyCampaigns_AsPlayer_OmitsGmNotesAndFear() throws Exception {
        seedGmScreenState();

        mockMvc.perform(get("/api/dh/campaigns/mine")
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].gmNotes").doesNotExist())
                .andExpect(jsonPath("$.content[0].gmNotesVersion").doesNotExist())
                .andExpect(jsonPath("$.content[0].fear").doesNotExist());
    }

    // ==================== VISIBILITY: MOD+ LIST ENDPOINT ====================

    @Test
    void getAllCampaigns_AsModerator_IncludesGmNotesAndFear() throws Exception {
        seedGmScreenState();

        mockMvc.perform(get("/api/dh/campaigns")
                        .param("creatorId", creator.getId().toString())
                        .cookie(new Cookie("AUTH_TOKEN", moderatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].gmNotes").value("Secret prep"))
                .andExpect(jsonPath("$.content[0].gmNotesVersion").value(4))
                .andExpect(jsonPath("$.content[0].fear").value(6));
    }

    @Test
    void newCampaign_DefaultsFearToZeroAndHasNoGmNotes() throws Exception {
        mockMvc.perform(get("/api/dh/campaigns/{id}", testCampaign.getId())
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fear").value(0))
                .andExpect(jsonPath("$.gmNotes").doesNotExist())
                .andExpect(jsonPath("$.gmNotesVersion").value(0));
    }

    // ==================== HELPER METHODS ====================

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder patchFear(
            Long campaignId, Integer fear, String token) throws Exception {
        return patch(FEAR_PATH, campaignId)
                .cookie(new Cookie("AUTH_TOKEN", token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(fearBody(fear));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder patchGmNotes(
            Long campaignId, String notes, String token) throws Exception {
        return patchGmNotes(campaignId, notes, null, token);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder patchGmNotes(
            Long campaignId, String notes, Integer version, String token) throws Exception {
        return patch(GM_NOTES_PATH, campaignId)
                .cookie(new Cookie("AUTH_TOKEN", token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(UpdateCampaignGmNotesRequest.builder()
                        .gmNotes(notes).gmNotesVersion(version).build()));
    }

    private String fearBody(Integer fear) throws Exception {
        return objectMapper.writeValueAsString(UpdateCampaignFearRequest.builder().fear(fear).build());
    }

    private String gmNotesBody(String notes) throws Exception {
        return objectMapper.writeValueAsString(UpdateCampaignGmNotesRequest.builder().gmNotes(notes).build());
    }

    /**
     * Sets a known Fear value, GM notes and notes version directly on the persisted campaign so
     * visibility assertions do not depend on the PATCH endpoints.
     */
    private void seedGmScreenState() {
        Campaign campaign = campaignRepository.findById(testCampaign.getId()).orElseThrow();
        campaign.setFear(6);
        campaign.setGmNotes("Secret prep");
        campaign.setGmNotesVersion(4);
        campaignRepository.save(campaign);
    }

    private User createUserWithRole(String username, String email, Role role) {
        User user = User.builder()
                .username(username)
                .email(email)
                .role(role)
                .build();
        return userRepository.save(user);
    }

    private void storeTokenInDatabase(Long userId, String token) {
        String tokenHash = jwtTokenProvider.hashToken(token);
        ActiveToken activeToken = ActiveToken.builder()
                .userId(userId)
                .tokenHash(tokenHash)
                .deviceInfo("Test Device")
                .ipAddress("127.0.0.1")
                .issuedAt(LocalDateTime.now())
                .expiresAt(LocalDateTime.now().plusDays(30))
                .build();
        activeTokenRepository.save(activeToken);
    }

    private Campaign createCampaign(String name, String description, User creatorUser) {
        Campaign campaign = Campaign.builder()
                .name(name)
                .description(description)
                .creator(creatorUser)
                .gameMasters(new HashSet<>())
                .players(new HashSet<>())
                .pendingCharacterSheets(new HashSet<>())
                .playerCharacters(new HashSet<>())
                .nonPlayerCharacters(new HashSet<>())
                .build();
        campaign.getGameMasters().add(creatorUser);
        return campaignRepository.save(campaign);
    }

    private void addGameMaster(Campaign campaign, User gm) {
        campaign.getGameMasters().add(gm);
        campaignRepository.save(campaign);
    }

    private void addPlayer(Campaign campaign, User player) {
        campaign.getPlayers().add(player);
        campaignRepository.save(campaign);
    }

    private void endCampaign(Campaign campaign) {
        campaign.endCampaign();
        campaignRepository.save(campaign);
    }
}
