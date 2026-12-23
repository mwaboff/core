package com.aboff.core.controller.dh;

import com.aboff.core.model.dto.dh.CardTokensDto;
import com.aboff.core.model.dto.dh.request.UpdateCharacterSheetRequest;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.entity.dh.CharacterSheetCardTokens;
import com.aboff.core.model.entity.dh.CharacterSheetDomainCard;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.DomainCard;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.enums.DomainCardType;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.CharacterSheetCardTokensRepository;
import com.aboff.core.repository.dh.CharacterSheetDomainCardRepository;
import com.aboff.core.repository.dh.CharacterSheetRepository;
import com.aboff.core.repository.dh.DomainCardRepository;
import com.aboff.core.repository.dh.DomainRepository;
import com.aboff.core.repository.dh.ExpansionRepository;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.dh.CharacterSheetService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Checks that a character sheet save is all or nothing, and that two saves of one sheet take
 * turns.
 * <p>
 * Not {@code @Transactional}: a transaction around the test would hide both, so the data is
 * removed by hand.
 * </p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
class CharacterSheetSaveTransactionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CharacterSheetService characterSheetService;

    @Autowired
    private CharacterSheetRepository characterSheetRepository;

    @Autowired
    private CharacterSheetDomainCardRepository characterSheetDomainCardRepository;

    @Autowired
    private CharacterSheetCardTokensRepository cardTokensRepository;

    @Autowired
    private DomainCardRepository domainCardRepository;

    @Autowired
    private DomainRepository domainRepository;

    @Autowired
    private ExpansionRepository expansionRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TransactionTemplate transaction;

    private User player;
    private Expansion expansion;
    private Domain domain;
    private DomainCard card;
    private CharacterSheet sheet;
    private CharacterSheetDomainCard heldCard;

    @BeforeEach
    void setUp() {
        player = userRepository.save(User.builder()
                .username("saver").email("saver@example.com").role(Role.USER).build());
        expansion = expansionRepository.save(Expansion.builder().name("Save Test Book").isPublished(true).build());
        domain = domainRepository.save(
                Domain.builder().name("Save Test").expansion(expansion).isOfficial(false).build());
        card = domainCardRepository.save(DomainCard.builder()
                .name("Example Card").expansion(expansion).isOfficial(false).associatedDomain(domain)
                .level(1).recallCost(0).type(DomainCardType.SPELL).build());
        sheet = characterSheetRepository.save(CharacterSheet.builder()
                .name("Example").majorDamageThreshold(3).severeDamageThreshold(6).owner(player).build());
        heldCard = characterSheetDomainCardRepository.save(CharacterSheetDomainCard.builder()
                .characterSheet(sheet).domainCard(card).equipped(true).build());
    }

    @AfterEach
    void tearDown() {
        cardTokensRepository.deleteAll();
        characterSheetDomainCardRepository.deleteById(heldCard.getId());
        characterSheetRepository.deleteById(sheet.getId());
        domainCardRepository.deleteById(card.getId());
        domainRepository.deleteById(domain.getId());
        expansionRepository.deleteById(expansion.getId());
        userRepository.deleteById(player.getId());
    }

    @Test
    void aRejectedEntryUndoesTheWholeSave() throws Exception {
        long notHeld = card.getId() + 1;

        mockMvc.perform(put("/api/dh/character-sheets/{id}", sheet.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"hopeMarked": 2,
                                 "cardTokens": [{"cardId": %d, "tokens": 3}, {"cardId": %d, "tokens": 3}]}"""
                                .formatted(card.getId(), notHeld))
                        .with(user(new CustomUserDetails(player))))
                .andExpect(status().isNotFound());

        assertThat(characterSheetRepository.findById(sheet.getId()).orElseThrow().getHopeMarked()).isZero();
        assertThat(cardTokensRepository.count()).isZero();
    }

    @Test
    void twoFirstSavesAtOnceTakeTurnsAndLeaveOneEntry() throws Exception {
        CompletableFuture<Void> second = transaction.execute(status -> {
            saveTokens(1);
            CompletableFuture<Void> running = CompletableFuture.runAsync(() -> saveTokens(2));
            // Long enough for the second save to finish if nothing makes it wait.
            assertThat(running).failsWithin(Duration.ofMillis(500)).withThrowableOfType(TimeoutException.class);
            return running;
        });
        second.get(10, TimeUnit.SECONDS);

        assertThat(cardTokensRepository.findAll()).extracting(CharacterSheetCardTokens::getTokens).containsExactly(2);
    }

    private void saveTokens(int tokens) {
        characterSheetService.updateCharacterSheet(sheet.getId(),
                UpdateCharacterSheetRequest.builder()
                        .cardTokens(List.of(new CardTokensDto(card.getId(), tokens))).build(),
                new TestingAuthenticationToken(new CustomUserDetails(player), null));
    }
}
