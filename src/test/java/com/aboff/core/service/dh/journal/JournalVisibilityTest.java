package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalCharacterResponse;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.entity.dh.JournalGrant;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPart;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.service.dh.journal.JournalCharacterRepository.CharacterRow;
import com.aboff.core.service.dh.journal.JournalCharacterRepository.NameRow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static com.aboff.core.model.enums.JournalAudienceKind.ALL;
import static com.aboff.core.model.enums.JournalAudienceKind.GM;
import static com.aboff.core.model.enums.JournalAudienceKind.SOME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * The rule of who sees what, line by line.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JournalVisibilityTest {

    private static final Long CAMPAIGN = 1L;
    private static final Long SAM = 7L;
    private static final Long KIM = 8L;
    private static final JournalViewer GAME_MASTER = new JournalViewer(CAMPAIGN, 5L, true);
    private static final JournalViewer SAM_READS = new JournalViewer(CAMPAIGN, SAM, false);

    private static final LocalDateTime MONDAY = LocalDateTime.of(2026, 12, 21, 20, 0);
    private static final LocalDateTime TUESDAY = MONDAY.plusDays(1);

    @Mock
    private JournalPageRepository pageRepository;

    @Mock
    private JournalPartRepository partRepository;

    @Mock
    private JournalGrantRepository grantRepository;

    @Mock
    private JournalCharacterRepository characterRepository;

    @InjectMocks
    private JournalVisibility visibility;

    private final List<JournalPage> pages = new ArrayList<>();
    private final List<JournalPart> parts = new ArrayList<>();
    private final List<JournalGrant> grants = new ArrayList<>();

    @BeforeEach
    void setUp() {
        when(pageRepository.findAllOfCampaign(CAMPAIGN)).thenReturn(pages);
        when(partRepository.findAllOfCampaign(CAMPAIGN)).thenReturn(parts);
        when(grantRepository.findAllOfCampaign(CAMPAIGN)).thenReturn(grants);
        when(grantRepository.findOfPlayer(eq(CAMPAIGN), any())).thenAnswer(call -> grants.stream()
                .filter(grant -> grant.getUser().getId().equals(call.getArgument(1)))
                .toList());
    }

    // ==================== 1. Those who run the campaign ====================

    @Test
    void aGameMasterSeesEverything() {
        page("hidden", GM);
        part("hidden", "a", GM);
        part("hidden", "b", SOME, SAM, KIM);

        VisibleJournal journal = visibility.of(GAME_MASTER);

        assertThat(partIds(journal, "hidden")).containsExactly("a", "b");
        assertThat(journal.page("hidden").orElseThrow().parts().getLast().audience().userIds())
                .containsExactlyInAnyOrder(SAM, KIM);
    }

    @Test
    void aGameMasterReadsTextAsTyped() {
        page("hidden", GM);
        page("open", ALL).setSummary("[words](page:nowhere)");

        assertThat(visibility.of(GAME_MASTER).page("open").orElseThrow().summary()).isEqualTo("[words](page:nowhere)");
    }

    @Test
    void onlyAGameMasterLearnsOfNpcsAndVersions() {
        CharacterSheet sheet = CharacterSheet.builder().id(44L).build();
        page("silas", ALL).setCharacterSheet(sheet);
        pages.getFirst().setKind(JournalPageKind.PERSON);
        when(characterRepository.findNpcs(CAMPAIGN)).thenReturn(List.of(new NameRow(44L, "The smith")));

        VisibleJournal forGameMaster = visibility.of(GAME_MASTER);
        assertThat(forGameMaster.npcs()).hasSize(1);
        assertThat(forGameMaster.page("silas").orElseThrow().npc().name()).isEqualTo("The smith");
        assertThat(forGameMaster.page("silas").orElseThrow().version()).isZero();

        for (VisibleJournal journal : List.of(visibility.of(SAM_READS), visibility.forTable(forGameMaster))) {
            assertThat(journal.npcs()).isEmpty();
            assertThat(journal.page("silas").orElseThrow().npc()).isNull();
            assertThat(journal.page("silas").orElseThrow().version()).isNull();
        }
    }

    // ==================== 2. A player and a page ====================

    @Test
    void aPlayerSeesPagesForEveryoneAndPagesForThem() {
        page("everyone", ALL);
        page("sam", SOME, SAM);
        page("kim", SOME, KIM);
        page("nobody", SOME);
        page("gm", GM);

        assertThat(pageIds(visibility.of(SAM_READS))).containsExactlyInAnyOrder("everyone", "sam");
    }

    @Test
    void aGrantCountsOnlyWhileThePageIsForSome() {
        page("taken-back", GM, SAM);

        assertThat(visibility.of(SAM_READS).pages()).isEmpty();
    }

    // ==================== 3. A player and something on a page ====================

    @Test
    void aPlayerSeesPartsForEveryoneAndPartsForThemOnAPageTheySee() {
        page("open", ALL);
        part("open", "everyone", ALL);
        part("open", "sam", SOME, SAM);
        part("open", "kim", SOME, KIM);
        part("open", "gm", GM);

        assertThat(partIds(visibility.of(SAM_READS), "open")).containsExactly("everyone", "sam");
    }

    @Test
    void aPageForThemIsEnoughForAPartForEveryone() {
        page("sam", SOME, SAM);
        part("sam", "everyone", ALL);

        assertThat(partIds(visibility.of(SAM_READS), "sam")).containsExactly("everyone");
    }

    @Test
    void takingBackAPageClosesEverythingOnIt() {
        page("taken-back", GM);
        part("taken-back", "everyone", ALL);
        part("taken-back", "sam", SOME, SAM);

        assertThat(visibility.of(SAM_READS).pages()).isEmpty();
    }

    // ==================== 4. The table ====================

    @Test
    void theTableShowsOnlyWhatIsForEveryone() {
        page("everyone", ALL);
        part("everyone", "a", ALL).setBody("[words](page:sam)");
        part("everyone", "b", SOME, SAM);
        page("sam", SOME, SAM);
        part("sam", "c", ALL);

        VisibleJournal table = visibility.forTable(visibility.of(SAM_READS));

        assertThat(pageIds(table)).containsExactly("everyone");
        assertThat(table.page("everyone").orElseThrow().parts())
                .extracting(VisiblePart::id, VisiblePart::text)
                .containsExactly(tuple("a", "words"));
        assertThat(table).isEqualTo(visibility.forTable(visibility.of(GAME_MASTER)));
    }

    // ==================== What goes with it ====================

    @Test
    void everyTextLosesItsLinksToHiddenPages() {
        JournalPage open = page("open", ALL);
        open.setTitle("[title](page:hidden)");
        open.setSummary("[summary](page:hidden)");
        JournalPart part = part("open", "a", ALL);
        part.setHeading("[heading](page:hidden)");
        part.setBody("[text](page:hidden)");
        page("hidden", GM);

        VisiblePage page = visibility.of(SAM_READS).page("open").orElseThrow();

        assertThat(page.title()).isEqualTo("title");
        assertThat(page.summary()).isEqualTo("summary");
        assertThat(page.parts().getFirst().heading()).isEqualTo("heading");
        assertThat(page.parts().getFirst().text()).isEqualTo("text");
    }

    @Test
    void noOtherPlayerIsNamedInAPlayersJournal() {
        page("both", SOME, SAM, KIM);
        part("both", "a", SOME, SAM, KIM);

        VisiblePage page = visibility.of(SAM_READS).page("both").orElseThrow();

        assertThat(page.audience().userIds()).containsExactly(SAM);
        assertThat(page.parts().getFirst().audience().userIds()).containsExactly(SAM);
    }

    @Test
    void sessionsComeFirstNewestOnTopThenAllOthersByTitle() {
        page("b", ALL).setTitle("bridge");
        page("a", ALL).setTitle("Anchor");
        page("c", ALL).setTitle("Cave");
        session("unnumbered", null);
        session("second", 2);
        session("tenth", 10);

        assertThat(pageIds(visibility.of(SAM_READS)))
                .containsExactly("tenth", "second", "unnumbered", "a", "b", "c");
    }

    @Test
    void whatIsForEveryoneWasGivenWhenItsAudienceChanged() {
        page("open", ALL).setAudienceAt(MONDAY);
        part("open", "a", ALL).setAudienceAt(TUESDAY);

        VisiblePage page = visibility.of(SAM_READS).page("open").orElseThrow();

        assertThat(page.givenAt()).isEqualTo(MONDAY);
        assertThat(page.parts().getFirst().givenAt()).isEqualTo(TUESDAY);
    }

    @Test
    void whoHasAGrantWasGivenItThen() {
        for (JournalAudienceKind kind : List.of(SOME, ALL)) {
            page(kind.name(), kind, KIM, SAM).setAudienceAt(TUESDAY);
            grants.get(grants.size() - 2).setGrantedAt(TUESDAY);
            grants.getLast().setGrantedAt(MONDAY);

            assertThat(visibility.of(SAM_READS).page(kind.name()).orElseThrow().givenAt()).isEqualTo(MONDAY);
        }
    }

    // ==================== Characters ====================

    @Test
    void aCharactersPageHasTheNameOfTheCharacter() {
        character(12L, "Maren");
        characterPage("maren", ALL, 12L);

        VisiblePage page = visibility.of(SAM_READS).page("maren").orElseThrow();

        assertThat(page.title()).isEqualTo("Maren");
        assertThat(page.character()).isEqualTo(new JournalCharacterResponse(
                12L, "Maren", "Drakona / Elf", "Wildborne", "Ranger", 3, null));
    }

    @Test
    void aCharacterWhoLeftIsNoLongerTiedToThePage() {
        characterPage("maren", ALL, 12L);

        VisiblePage page = visibility.of(SAM_READS).page("maren").orElseThrow();

        assertThat(page.title()).isEqualTo("maren");
        assertThat(page.character()).isNull();
    }

    @Test
    void charactersNameTheirPageOnlyIfTheViewerSeesIt() {
        character(12L, "Maren");
        characterPage("maren", GM, 12L);

        assertThat(visibility.of(SAM_READS).characters())
                .extracting(JournalCharacterResponse::pageId).containsOnlyNulls();
        assertThat(visibility.of(GAME_MASTER).characters())
                .extracting(JournalCharacterResponse::pageId).containsExactly("maren");
    }

    @Test
    void theSheetOfAPersonIsNotACharacter() {
        character(12L, "Maren");
        JournalPage page = characterPage("silas", ALL, 12L);
        page.setKind(JournalPageKind.PERSON);

        VisibleJournal journal = visibility.of(SAM_READS);

        assertThat(journal.page("silas").orElseThrow().character()).isNull();
        assertThat(journal.characters().getFirst().pageId()).isNull();
    }

    // ==================== helpers ====================

    private JournalPage page(String id, JournalAudienceKind audience, Long... grantedTo) {
        JournalPage page = JournalPage.builder()
                .id(id).kind(JournalPageKind.PLACE).title(id).audience(audience).build();
        pages.add(page);
        for (Long userId : grantedTo) {
            grants.add(JournalGrant.builder().page(page).user(User.builder().id(userId).build()).build());
        }
        return page;
    }

    private void session(String id, Integer number) {
        JournalPage page = page(id, ALL);
        page.setKind(JournalPageKind.SESSION);
        page.setSessionNumber(number);
    }

    private JournalPage characterPage(String id, JournalAudienceKind audience, Long sheetId) {
        JournalPage page = page(id, audience);
        page.setKind(JournalPageKind.CHARACTER);
        page.setCharacterSheet(CharacterSheet.builder().id(sheetId).build());
        return page;
    }

    private JournalPart part(String pageId, String id, JournalAudienceKind audience, Long... grantedTo) {
        JournalPage page = pages.stream().filter(each -> each.getId().equals(pageId)).findFirst().orElseThrow();
        JournalPart part = JournalPart.builder().id(id).page(page).body("text").audience(audience).build();
        parts.add(part);
        for (Long userId : grantedTo) {
            grants.add(JournalGrant.builder().part(part).user(User.builder().id(userId).build()).build());
        }
        return part;
    }

    private void character(Long sheetId, String name) {
        when(characterRepository.findCharacters(CAMPAIGN)).thenReturn(List.of(new CharacterRow(sheetId, name, 3)));
        when(characterRepository.findAncestries(CAMPAIGN))
                .thenReturn(List.of(new NameRow(sheetId, "Drakona"), new NameRow(sheetId, "Elf")));
        when(characterRepository.findCommunities(CAMPAIGN)).thenReturn(List.of(new NameRow(sheetId, "Wildborne")));
        when(characterRepository.findClasses(CAMPAIGN)).thenReturn(List.of(new NameRow(sheetId, "Ranger")));
    }

    private static List<String> pageIds(VisibleJournal journal) {
        return journal.pages().stream().map(VisiblePage::id).toList();
    }

    private static List<String> partIds(VisibleJournal journal, String pageId) {
        return journal.page(pageId).orElseThrow().parts().stream().map(VisiblePart::id).toList();
    }
}
