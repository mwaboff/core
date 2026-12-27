package com.aboff.core.config;

import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.security.TestBrowser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests on the running server how long a request keeps its database session. In a test with a
 * transaction around it every request would share that one session. Has its own database, because
 * requests to a running server are not rolled back.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(locations = "classpath:application-test.properties",
        properties = "spring.datasource.url=jdbc:h2:mem:webconfig;DB_CLOSE_DELAY=-1;MODE=PostgreSQL")
@ActiveProfiles("dev")
@Import(WebConfigIntegrationTest.LazyController.class)
class WebConfigIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    private TestBrowser browser;
    private Campaign campaign;

    /** Loads something after the transaction of its repository has ended. */
    @RestController
    static class LazyController {

        @Autowired
        private CampaignRepository campaignRepository;

        @GetMapping({"/api/test/{campaignId}/players", "/api/dh/campaigns/{campaignId}/journal/pictures/test/players"})
        int countPlayers(@PathVariable Long campaignId) {
            return campaignRepository.findActiveById(campaignId).orElseThrow().getPlayers().size();
        }
    }

    @BeforeEach
    void setUp() {
        String email = UUID.randomUUID() + "@example.com";
        browser = new TestBrowser(port);
        browser.post("/api/auth/dev-login", "{ \"email\": \"%s\" }".formatted(email));
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        campaign = campaignRepository.save(Campaign.builder()
                .name("Alpha").creator(user).gameMasters(new HashSet<>(Set.of(user))).players(new HashSet<>(Set.of(user)))
                .build());
    }

    @Test
    void anOrdinaryAnswerCanLoadLazily() {
        assertThat(browser.get("/api/test/%d/players".formatted(campaign.getId())).body()).isEqualTo("1");
    }

    @Test
    void anAnswerThatMayBeSlowKeepsNoSession() {
        assertThat(browser.get("/api/dh/campaigns/%d/journal/pictures/test/players".formatted(campaign.getId()))
                .statusCode()).isEqualTo(500);
    }
}
