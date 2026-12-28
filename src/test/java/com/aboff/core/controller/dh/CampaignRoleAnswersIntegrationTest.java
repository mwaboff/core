package com.aboff.core.controller.dh;

import com.aboff.core.model.entity.ActiveToken;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.entity.dh.CharacterSheetCondition;
import com.aboff.core.model.entity.dh.Companion;
import com.aboff.core.model.entity.dh.Condition;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.entity.dh.Experience;
import com.aboff.core.model.enums.DiceType;
import com.aboff.core.model.enums.Range;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.ActiveTokenRepository;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.repository.dh.CharacterSheetConditionRepository;
import com.aboff.core.repository.dh.CharacterSheetRepository;
import com.aboff.core.repository.dh.CompanionRepository;
import com.aboff.core.repository.dh.ConditionRepository;
import com.aboff.core.repository.dh.ExpansionRepository;
import com.aboff.core.repository.dh.ExperienceRepository;
import com.aboff.core.security.JwtTokenProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for what a campaign's answers, and the character sheets on its rosters, contain
 * for each role.
 * <p>
 * NPCs belong to the game masters. A pending sheet belongs to the game masters and its owner. A
 * player character is there for everyone.
 * </p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class CampaignRoleAnswersIntegrationTest {

    private static final String CAMPAIGN = "/api/dh/campaigns/{campaign}";
    private static final String EXPERIENCE_BODY = "{\"description\":\"Scout\",\"modifier\":2,";
    private static final long MISSING_ID = 999999L;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private ActiveTokenRepository activeTokenRepository;
    @Autowired
    private CampaignRepository campaignRepository;
    @Autowired
    private CharacterSheetRepository characterSheetRepository;
    @Autowired
    private CompanionRepository companionRepository;
    @Autowired
    private ExperienceRepository experienceRepository;
    @Autowired
    private ExpansionRepository expansionRepository;
    @Autowired
    private ConditionRepository conditionRepository;
    @Autowired
    private CharacterSheetConditionRepository characterSheetConditionRepository;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private EntityManager entityManager;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<String, String> tokens = new HashMap<>();

    private User creator;
    private User player;
    private User otherPlayer;
    private User stranger;
    private Campaign campaign;
    private CharacterSheet npc;
    private CharacterSheet playerCharacter;
    private CharacterSheet ownPending;
    private CharacterSheet otherPending;
    private CharacterSheet freeSheet;
    private Companion npcCompanion;
    private Experience npcExperience;
    private Experience npcCompanionExperience;
    private CharacterSheetCondition npcCondition;
    private Condition condition;

    @BeforeEach
    void setUp() {
        creator = createUser("creator", Role.USER);
        User gameMaster = createUser("gamemaster", Role.USER);
        player = createUser("player", Role.USER);
        otherPlayer = createUser("otherplayer", Role.USER);
        stranger = createUser("stranger", Role.USER);
        createUser("moderator", Role.MODERATOR);
        createUser("admin", Role.ADMIN);
        User npcOwner = createUser("npcowner", Role.USER);

        npc = createSheet("Innkeeper", npcOwner);
        playerCharacter = createSheet("Ranger", player);
        ownPending = createSheet("Wizard", player);
        otherPending = createSheet("Bard", otherPlayer);
        freeSheet = createSheet("Rogue", player);

        campaign = createCampaign("The Table", creator);
        campaign.getGameMasters().add(gameMaster);
        campaign.getPlayers().addAll(Set.of(player, otherPlayer));
        campaign.getNonPlayerCharacters().add(npc);
        campaign.getPlayerCharacters().add(playerCharacter);
        campaign.getPendingCharacterSheets().addAll(Set.of(ownPending, otherPending));

        npcCompanion = companionRepository.save(Companion.builder()
                .characterSheet(npc).name("Hound").attackName("Bite")
                .baseAttackRange(Range.MELEE).baseDamageDice(DiceType.D6)
                .baseEvasion(10).baseStressMax(3).stressMarked(0).build());
        npcExperience = experienceRepository.save(Experience.builder()
                .characterSheet(npc).createdBy(npcOwner).description("Old secrets").modifier(2).build());
        npcCompanionExperience = experienceRepository.save(Experience.builder()
                .companion(npcCompanion).createdBy(npcOwner).description("Tracker").modifier(2).build());
        Expansion expansion = expansionRepository.save(
                Expansion.builder().name("Core").isPublished(true).build());
        condition = conditionRepository.save(Condition.builder()
                .name("Vulnerable").description("Test").expansion(expansion).isOfficial(true).build());
        npcCondition = characterSheetConditionRepository.save(CharacterSheetCondition.builder()
                .characterSheet(npc).condition(condition).build());

        saveAndReload();
    }

    // ==================== CAMPAIGN ANSWERS ====================

    @ParameterizedTest
    @ValueSource(strings = {"creator", "gamemaster", "moderator", "admin"})
    void getCampaign_AsGameMaster_ListsEverySheet(String username) throws Exception {
        send("GET", CAMPAIGN + "?expand=all", username)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nonPlayerCharacterIds", contains(npc.getId().intValue())))
                .andExpect(jsonPath("$.nonPlayerCharacters[0].name").value("Innkeeper"))
                .andExpect(jsonPath("$.pendingCharacterSheetIds.length()").value(2))
                .andExpect(jsonPath("$.pendingCharacterSheets.length()").value(2))
                .andExpect(jsonPath("$.characterSummaries.length()").value(4));
    }

    @ParameterizedTest
    @CsvSource({
            "/api/dh/campaigns/{campaign}, $",
            "/api/dh/campaigns/mine, $.content[0]",
            "/api/users/{player}/campaigns, $.content[0]"})
    void readCampaign_AsPlayer_ListsPlayerCharactersAndOwnPendingSheet(String path, String root) throws Exception {
        String address = path.replace("{player}", player.getId().toString());
        ResultActions answer = send("GET", address + "?expand=all", "player").andExpect(status().isOk());

        assertPlayerAnswer(answer, root);
        answer.andExpect(jsonPath(root + ".nonPlayerCharacters", empty()))
                .andExpect(jsonPath(root + ".pendingCharacterSheets[*].name", contains("Wizard")))
                .andExpect(jsonPath(root + ".characterSummaries[*].name", containsInAnyOrder("Ranger", "Wizard")));
        assertThat(body(answer)).doesNotContain("Innkeeper", "Bard");
    }

    @Test
    void submitCharacterSheet_AsPlayer_AnswersForAPlayer() throws Exception {
        ResultActions answer = send("POST", CAMPAIGN + "/character-sheets/" + freeSheet.getId() + "/submit", "player")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nonPlayerCharacterIds", empty()));

        answer.andExpect(jsonPath("$.pendingCharacterSheetIds",
                containsInAnyOrder(ownPending.getId().intValue(), freeSheet.getId().intValue())));
    }

    @Test
    void removeCharacterSheet_AsItsOwner_AnswersForAPlayer() throws Exception {
        send("DELETE", CAMPAIGN + "/character-sheets/" + playerCharacter.getId(), "player")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nonPlayerCharacterIds", empty()))
                .andExpect(jsonPath("$.pendingCharacterSheetIds", contains(ownPending.getId().intValue())));
    }

    @Test
    void leaveCampaign_AsPlayer_AnswersForAPlayer() throws Exception {
        assertPlayerAnswer(send("POST", CAMPAIGN + "/leave", "player").andExpect(status().isOk()), "$");
    }

    @Test
    void changeCampaign_AsGameMaster_AnswersForAGameMaster() throws Exception {
        send("POST", CAMPAIGN + "/character-sheets/" + ownPending.getId() + "/approve", "gamemaster")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nonPlayerCharacterIds", contains(npc.getId().intValue())))
                .andExpect(jsonPath("$.pendingCharacterSheetIds", contains(otherPending.getId().intValue())));
    }

    // ==================== SHEETS BY ID ====================

    @ParameterizedTest
    @ValueSource(strings = {"npcowner", "creator", "gamemaster", "moderator", "admin"})
    void readNpc_AsOwnerOrGameMaster_Returns200(String username) throws Exception {
        for (String path : npcReadPaths()) {
            send("GET", path, username).andExpect(status().isOk());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"player", "stranger"})
    void readNpc_AsAnyoneElse_AnswersLikeAMissingId(String username) throws Exception {
        for (String path : npcReadPaths()) {
            assertAnswersLikeAMissingId("GET", path, null, username);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"player", "stranger"})
    void changeNpc_AsAnyoneElse_AnswersLikeAMissingId(String username) throws Exception {
        String sheet = "/api/dh/character-sheets/" + npc.getId();
        String companion = "/api/dh/companions/" + npcCompanion.getId();
        String experience = "/api/dh/experiences/" + npcExperience.getId();
        String companionExperience = "/api/dh/experiences/" + npcCompanionExperience.getId();
        String conditionInstance = "/api/dh/character-sheet-conditions/" + npcCondition.getId();

        assertAnswersLikeAMissingId("GET", sheet + "/notes", null, username);
        assertAnswersLikeAMissingId("GET", sheet + "/level-up-options", null, username);
        assertAnswersLikeAMissingId("PUT", sheet, "{\"name\":\"Mine\"}", username);
        assertAnswersLikeAMissingId("DELETE", sheet, null, username);
        assertAnswersLikeAMissingId("PATCH", sheet + "/notes", "{\"notes\":\"Hello\"}", username);
        assertAnswersLikeAMissingId("DELETE", sheet + "/level-up", null, username);
        assertAnswersLikeAMissingId("PUT", companion, "{\"name\":\"Mine\"}", username);
        assertAnswersLikeAMissingId("DELETE", companion, null, username);
        assertAnswersLikeAMissingId("PUT", experience, "{\"modifier\":3}", username);
        assertAnswersLikeAMissingId("DELETE", experience, null, username);
        assertAnswersLikeAMissingId("DELETE", companionExperience, null, username);
        assertAnswersLikeAMissingId("PUT", conditionInstance, "{\"magnitude\":2}", username);
        assertAnswersLikeAMissingId("DELETE", conditionInstance, null, username);
    }

    @ParameterizedTest
    @ValueSource(strings = {"player", "stranger"})
    void addToNpc_AsAnyoneElse_AnswersLikeAMissingId(String username) throws Exception {
        assertBodyAnswersLikeAMissingId("/api/dh/experiences",
                EXPERIENCE_BODY + "\"characterSheetId\":%d}", npc.getId(), username);
        assertBodyAnswersLikeAMissingId("/api/dh/experiences",
                EXPERIENCE_BODY + "\"companionId\":%d}", npcCompanion.getId(), username);
        assertBodyAnswersLikeAMissingId("/api/dh/character-sheet-conditions",
                "{\"conditionId\":" + condition.getId() + ",\"characterSheetId\":%d}", npc.getId(), username);
        assertBodyAnswersLikeAMissingId("/api/dh/companions",
                "{\"name\":\"Cat\",\"attackName\":\"Claw\",\"attackRange\":\"MELEE\",\"damageDice\":\"D6\","
                        + "\"characterSheetId\":%d}", npc.getId(), username);
    }

    @ParameterizedTest
    @ValueSource(strings = {"npcowner", "moderator", "admin"})
    void changeNpc_AsOwnerOrModerator_Succeeds(String username) throws Exception {
        for (Change change : changesToNpc()) {
            ResultActions answer = send(change.method(), change.path(), change.body(), username);
            assertThat(answer.andReturn().getResponse().getStatus()).as(change.toString()).isBetween(200, 299);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"creator", "gamemaster"})
    void changeNpc_AsGameMasterWhoDoesNotOwnIt_IsForbidden(String username) throws Exception {
        assertAllForbidden(username);
    }

    @ParameterizedTest
    @ValueSource(strings = {"stranger", "player", "gamemaster"})
    void changeSheetThatIsNoNpc_AsAnyoneElse_IsForbidden(String username) throws Exception {
        campaign.getNonPlayerCharacters().clear();
        campaign.getPlayerCharacters().add(npc);
        saveAndReload();

        assertAllForbidden(username);
    }

    @Test
    void submitNpcOfSomeoneElse_AsPlayer_AnswersLikeAMissingId() throws Exception {
        assertAnswersLikeAMissingId("POST",
                CAMPAIGN + "/character-sheets/" + npc.getId() + "/submit", null, "player");
    }

    @Test
    void addNpcOfAnotherCampaign_AsItsGameMaster_AnswersLikeAMissingId() throws Exception {
        Campaign another = createCampaign("Another Table", stranger);
        campaign.endCampaign();
        saveAndReload();

        assertAnswersLikeAMissingId("POST",
                "/api/dh/campaigns/" + another.getId() + "/npcs/" + npc.getId(), null, "stranger");
    }

    @Test
    void changeNpc_AsGameMasterWhoDoesNotOwnIt_Returns403() throws Exception {
        send("DELETE", "/api/dh/character-sheets/" + npc.getId(), "gamemaster").andExpect(status().isForbidden());
    }

    @Test
    void readNpc_OfAnEndedCampaign_StaysWithItsGameMasters() throws Exception {
        campaign.endCampaign();
        saveAndReload();

        send("GET", "/api/dh/character-sheets/" + npc.getId(), "gamemaster").andExpect(status().isOk());
        assertAnswersLikeAMissingId("GET", "/api/dh/character-sheets/" + npc.getId(), null, "player");
    }

    @Test
    void readNpc_OfADeletedCampaign_StaysWithItsGameMasters() throws Exception {
        campaign.softDelete();
        saveAndReload();

        send("GET", "/api/dh/character-sheets/" + npc.getId(), "gamemaster").andExpect(status().isOk());
        send("GET", "/api/dh/character-sheets/" + npc.getId(), "npcowner").andExpect(status().isOk());
        assertAnswersLikeAMissingId("GET", "/api/dh/character-sheets/" + npc.getId(), null, "player");
        assertAnswersLikeAMissingId("GET", "/api/dh/character-sheets/" + npc.getId(), null, "stranger");
    }

    @Test
    void addNpc_AsGameMasterWhoDoesNotOwnTheSheet_Returns403() throws Exception {
        send("POST", CAMPAIGN + "/npcs/" + freeSheet.getId(), "gamemaster").andExpect(status().isForbidden());

        assertThat(campaignRepository.findByNonPlayerCharacterId(freeSheet.getId())).isEmpty();
    }

    @Test
    void addNpc_AsModerator_Returns200() throws Exception {
        send("POST", CAMPAIGN + "/npcs/" + freeSheet.getId(), "moderator").andExpect(status().isOk());
    }

    @Test
    void readFormerNpc_PlayedInAnotherCampaign_AsAnyone_Returns200() throws Exception {
        campaign.endCampaign();
        createCampaign("Another Table", stranger).getPlayerCharacters().add(npc);
        saveAndReload();

        send("GET", "/api/dh/character-sheets/" + npc.getId(), "player").andExpect(status().isOk());
    }

    @Test
    void readFormerNpc_PendingInAnotherCampaign_AsItsGameMaster_Returns200() throws Exception {
        campaign.endCampaign();
        createCampaign("Another Table", stranger).getPendingCharacterSheets().add(npc);
        saveAndReload();

        send("GET", "/api/dh/character-sheets/" + npc.getId(), "stranger").andExpect(status().isOk());
        assertAnswersLikeAMissingId("GET", "/api/dh/character-sheets/" + npc.getId(), null, "player");
    }

    @Test
    void readNpc_FormerlyPlayedInAnotherCampaign_AsThatCampaignsGameMaster_AnswersLikeAMissingId() throws Exception {
        Campaign earlier = createCampaign("Earlier Table", stranger);
        earlier.getPlayerCharacters().add(npc);
        earlier.endCampaign();
        saveAndReload();

        assertAnswersLikeAMissingId("GET", "/api/dh/character-sheets/" + npc.getId(), null, "stranger");
    }

    @Test
    void readOtherSheets_AsStranger_Returns200() throws Exception {
        for (CharacterSheet sheet : Set.of(playerCharacter, ownPending, freeSheet)) {
            send("GET", "/api/dh/character-sheets/" + sheet.getId(), "stranger").andExpect(status().isOk());
        }
    }

    // ==================== HELPER METHODS ====================

    /** A change to a sheet or to what belongs to it, and what somebody may not do who may only see it. */
    private record Change(String method, String path, String body, String refused) {
    }

    /** Every change its owner can make, in an order in which all of them work. */
    private List<Change> changesToNpc() {
        String sheet = "/api/dh/character-sheets/" + npc.getId();
        String companion = "/api/dh/companions/" + npcCompanion.getId();
        String experience = "/api/dh/experiences/" + npcExperience.getId();
        String companionExperience = "/api/dh/experiences/" + npcCompanionExperience.getId();
        String conditionInstance = "/api/dh/character-sheet-conditions/" + npcCondition.getId();
        return List.of(
                new Change("PUT", sheet, "{\"name\":\"Mine\"}", "update this character sheet"),
                new Change("GET", sheet + "/notes", null, "view notes for this character sheet"),
                new Change("PATCH", sheet + "/notes", "{\"notes\":\"Hello\"}", "update notes this character sheet"),
                new Change("PUT", companion, "{\"name\":\"Mine\"}", "update this companion"),
                new Change("POST", companion + "/trainings", "{\"option\":\"RESILIENT\"}", "add training to this companion"),
                new Change("PUT", experience, "{\"modifier\":3}", "update this experience"),
                new Change("PUT", companionExperience, "{\"modifier\":3}", "update this experience"),
                new Change("PUT", conditionInstance, "{\"magnitude\":2}", "update this condition instance"),
                new Change("POST", "/api/dh/experiences",
                        EXPERIENCE_BODY + "\"characterSheetId\":%d}".formatted(npc.getId()),
                        "create an experience for this character sheet"),
                new Change("POST", "/api/dh/experiences",
                        EXPERIENCE_BODY + "\"companionId\":%d}".formatted(npcCompanion.getId()),
                        "create an experience for this companion"),
                new Change("POST", "/api/dh/companions",
                        "{\"name\":\"Cat\",\"attackName\":\"Claw\",\"attackRange\":\"MELEE\",\"damageDice\":\"D6\","
                                + "\"characterSheetId\":%d}".formatted(npc.getId()),
                        "create a companion for this character sheet"),
                new Change("DELETE", conditionInstance, null, "remove this condition instance"),
                new Change("POST", "/api/dh/character-sheet-conditions",
                        "{\"conditionId\":%d,\"characterSheetId\":%d}".formatted(condition.getId(), npc.getId()),
                        "attach a condition to this character sheet"),
                new Change("DELETE", companionExperience, null, "delete this experience"),
                new Change("DELETE", experience, null, "delete this experience"),
                new Change("DELETE", companion, null, "delete this companion"),
                new Change("DELETE", sheet, null, "delete this character sheet"));
    }

    private void assertAllForbidden(String username) throws Exception {
        for (Change change : changesToNpc()) {
            ResultActions answer = send(change.method(), change.path(), change.body(), username);
            assertThat(answer.andReturn().getResponse().getStatus()).as(change.toString()).isEqualTo(403);
            assertThat(objectMapper.readTree(body(answer)).get("message").asText())
                    .isEqualTo("You do not have permission to " + change.refused());
        }
    }

    private String[] npcReadPaths() {
        return new String[] {
                "/api/dh/character-sheets/" + npc.getId(),
                "/api/dh/companions?characterSheetId=" + npc.getId(),
                "/api/dh/companions/" + npcCompanion.getId(),
                "/api/dh/experiences?characterSheetId=" + npc.getId(),
                "/api/dh/experiences?companionId=" + npcCompanion.getId(),
                "/api/dh/experiences/" + npcExperience.getId(),
                "/api/dh/experiences/" + npcCompanionExperience.getId(),
                "/api/dh/character-sheet-conditions?characterSheetId=" + npc.getId(),
                "/api/dh/character-sheet-conditions/" + npcCondition.getId()};
    }

    private void assertPlayerAnswer(ResultActions answer, String root) throws Exception {
        answer.andExpect(jsonPath(root + ".nonPlayerCharacterIds", empty()))
                .andExpect(jsonPath(root + ".playerCharacterIds", contains(playerCharacter.getId().intValue())))
                .andExpect(jsonPath(root + ".pendingCharacterSheetIds", contains(ownPending.getId().intValue())))
                .andExpect(jsonPath(root + ".gmNotesVersion").doesNotExist());
    }

    /** The last number in the path is the ID that the comparison replaces with one that does not exist. */
    private void assertAnswersLikeAMissingId(String method, String path, String body, String username) throws Exception {
        String id = path.replaceAll(".*?(\\d+)\\D*$", "$1");
        String missingPath = path.replaceAll("\\d+(\\D*)$", MISSING_ID + "$1");

        JsonNode answer = notFoundAnswer(method, path, body, username);
        JsonNode missingAnswer = notFoundAnswer(method, missingPath, body, username);

        assertThat(answer.get("message").asText())
                .isEqualTo(missingAnswer.get("message").asText().replace(String.valueOf(MISSING_ID), id));
    }

    private void assertBodyAnswersLikeAMissingId(String path, String body, Long id, String username) throws Exception {
        JsonNode answer = notFoundAnswer("POST", path, body.formatted(id), username);
        JsonNode missingAnswer = notFoundAnswer("POST", path, body.formatted(MISSING_ID), username);

        assertThat(answer.get("message").asText())
                .isEqualTo(missingAnswer.get("message").asText().replace(String.valueOf(MISSING_ID), id.toString()));
    }

    private JsonNode notFoundAnswer(String method, String path, String body, String username) throws Exception {
        ResultActions answer = send(method, path, body, username);
        assertThat(answer.andReturn().getResponse().getStatus()).as("%s %s", method, path).isEqualTo(404);
        return objectMapper.readTree(body(answer));
    }

    private ResultActions send(String method, String path, String username) throws Exception {
        return send(method, path, null, username);
    }

    private ResultActions send(String method, String path, String body, String username) throws Exception {
        var builder = request(HttpMethod.valueOf(method), path.replace("{campaign}", campaign.getId().toString()))
                .cookie(new Cookie("AUTH_TOKEN", tokens.get(username)));
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(builder);
    }

    private String body(ResultActions answer) throws Exception {
        return answer.andReturn().getResponse().getContentAsString();
    }

    /** Writes everything, and lets each request load it from the database again. */
    private void saveAndReload() {
        entityManager.flush();
        entityManager.clear();
        campaign = campaignRepository.findById(campaign.getId()).orElseThrow();
    }

    private User createUser(String username, Role role) {
        User user = userRepository.save(
                User.builder().username(username).email(username + "@example.com").role(role).build());
        String token = jwtTokenProvider.generateToken(user);
        tokens.put(username, token);
        activeTokenRepository.save(ActiveToken.builder()
                .userId(user.getId())
                .tokenHash(jwtTokenProvider.hashToken(token))
                .deviceInfo("Test Device")
                .ipAddress("127.0.0.1")
                .issuedAt(LocalDateTime.now())
                .expiresAt(LocalDateTime.now().plusDays(30))
                .build());
        return user;
    }

    private Campaign createCampaign(String name, User creatorUser) {
        Campaign created = Campaign.builder().name(name).creator(creatorUser).build();
        created.getGameMasters().add(creatorUser);
        return campaignRepository.save(created);
    }

    private CharacterSheet createSheet(String name, User owner) {
        return characterSheetRepository.save(CharacterSheet.builder()
                .name(name).owner(owner).level(2).evasion(10)
                .armorMax(3).armorMarked(0).majorDamageThreshold(5).severeDamageThreshold(10)
                .agilityModifier(0).agilityMarked(false).strengthModifier(0).strengthMarked(false)
                .finesseModifier(0).finesseMarked(false).instinctModifier(0).instinctMarked(false)
                .presenceModifier(0).presenceMarked(false).knowledgeModifier(0).knowledgeMarked(false)
                .hitPointMax(6).hitPointMarked(0).stressMax(6).stressMarked(0)
                .hopeMax(6).hopeMarked(0).gold(0).build());
    }
}
