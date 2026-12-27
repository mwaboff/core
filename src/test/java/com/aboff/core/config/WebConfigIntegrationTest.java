package com.aboff.core.config;

import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.security.TestBrowser;
import com.jayway.jsonpath.JsonPath;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.aboff.core.service.dh.journal.TestPictures.jpegOfSize;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests on the running server how long a request keeps its database session. In a test with a
 * transaction around it every request would share that one session. Has its own database, because
 * requests to a running server are not rolled back.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(locations = "classpath:application-test.properties",
        properties = {"spring.datasource.url=jdbc:h2:mem:webconfig;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
                "spring.datasource.hikari.maximum-pool-size=2", "spring.datasource.hikari.connection-timeout=2000"})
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

        /** Stands at the address of the live connection, but answers only with this parameter. */
        @GetMapping(value = "/api/live", params = "campaignId")
        int countPlayersLive(@RequestParam Long campaignId) {
            return countPlayers(campaignId);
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

    /** It stays open for half an hour, so nothing its request reads may keep a database connection. */
    @Test
    void theLiveConnectionKeepsNoSession() {
        assertThat(browser.get("/api/live?campaignId=" + campaign.getId()).statusCode()).isEqualTo(500);
    }

    /** More phones with a slow network than there are database connections. */
    @Test
    void slowDownloadsOfPicturesLeaveTheDatabaseToOthers() throws Exception {
        String pictureId = JsonPath.read(upload(jpegOfSize(4_000_000)).body(), "$.id");
        List<Socket> downloads = new ArrayList<>();
        try {
            for (int i = 0; i < 6; i++) {
                downloads.add(startDownload(pictureId));
            }

            assertThat(browser.get("/api/dh/campaigns/mine").statusCode()).isEqualTo(200);
            assertThat(browser.get("/api/test/%d/players".formatted(campaign.getId())).body()).isEqualTo("1");
        } finally {
            for (Socket download : downloads) {
                download.close();
            }
        }
    }

    /** The server stops reading a form that is too long; the browser still has to learn why. */
    @Test
    void aFormThatIsTooLongIsRefusedAsATooLargePicture() {
        for (int size : new int[] {4 * 1024 * 1024 + 1, 7_000_000}) {
            HttpResponse<String> answer = upload(jpegOfSize(size));

            assertThat(answer.statusCode()).isEqualTo(413);
            assertThat(JsonPath.<String>read(answer.body(), "$.error")).isEqualTo("Picture Too Large");
        }
    }

    private HttpResponse<String> upload(byte[] large) {
        ByteArrayOutputStream form = new ByteArrayOutputStream();
        for (String name : List.of("large", "small")) {
            form.writeBytes("--limit\r\nContent-Disposition: form-data; name=\"%s\"; filename=\"x\"\r\n\r\n"
                    .formatted(name).getBytes());
            form.writeBytes(name.equals("large") ? large : jpegOfSize(1000));
            form.writeBytes("\r\n".getBytes());
        }
        form.writeBytes("--limit--\r\n".getBytes());
        return browser.post("/api/dh/campaigns/%d/journal/gm/pictures".formatted(campaign.getId()),
                "multipart/form-data; boundary=limit", form.toByteArray());
    }

    /** Reads the first bytes of a picture and then no more, so that the server can't finish. */
    private Socket startDownload(String pictureId) throws IOException {
        Socket socket = new Socket();
        socket.setReceiveBufferSize(1000);
        socket.connect(new InetSocketAddress("localhost", port));
        socket.getOutputStream().write("""
                GET /api/dh/campaigns/%d/journal/pictures/%s HTTP/1.1\r
                Host: localhost\r
                Cookie: AUTH_TOKEN=%s\r
                \r
                """.formatted(campaign.getId(), pictureId, browser.cookie("AUTH_TOKEN")).getBytes());
        assertThat(new String(socket.getInputStream().readNBytes(12))).isEqualTo("HTTP/1.1 200");
        return socket;
    }
}
