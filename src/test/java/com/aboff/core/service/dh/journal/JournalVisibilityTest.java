package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalCharacterResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalTextPictureResponse;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.entity.dh.JournalGrant;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPart;
import com.aboff.core.model.entity.dh.JournalPicture;
import com.aboff.core.model.entity.dh.JournalPin;
import com.aboff.core.model.entity.dh.JournalShowing;
import com.aboff.core.model.entity.dh.JournalState;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.JournalPinSign;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.service.dh.journal.JournalCharacterRepository.CharacterRow;
import com.aboff.core.service.dh.journal.JournalCharacterRepository.NameRow;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.aboff.core.model.enums.JournalAudienceKind.ALL;
import static com.aboff.core.model.enums.JournalAudienceKind.GM;
import static com.aboff.core.model.enums.JournalAudienceKind.SOME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
    private JournalAccess journalAccess;

    @Mock
    private JournalPageRepository pageRepository;

    @Mock
    private JournalPartRepository partRepository;

    @Mock
    private JournalPinRepository pinRepository;

    @Mock
    private JournalGrantRepository grantRepository;

    @Mock
    private JournalCharacterRepository characterRepository;

    @Mock
    private JournalStateRepository stateRepository;

    @Mock
    private JournalShowingRepository showingRepository;

    @Mock
    private JournalPictureRepository pictureRepository;

    @Mock
    private CampaignRepository campaignRepository;

    @Spy
    private Clock clock = Clock.fixed(TUESDAY.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

    @InjectMocks
    private JournalVisibility visibility;

    private final Campaign campaign = Campaign.builder().id(CAMPAIGN).fear(7).build();
    private final JournalState state = new JournalState();

    private final List<JournalPage> pages = new ArrayList<>();
    private final List<JournalPart> parts = new ArrayList<>();
    private final List<JournalPin> pins = new ArrayList<>();
    private final List<JournalGrant> grants = new ArrayList<>();
    private final List<JournalPicture> pictures = new ArrayList<>();

    @BeforeEach
    void setUp() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        when(campaignRepository.getReferenceById(CAMPAIGN)).thenReturn(campaign);
        when(stateRepository.findById(CAMPAIGN)).thenReturn(Optional.of(state));
        when(pageRepository.findAllOfCampaign(CAMPAIGN)).thenReturn(pages);
        when(partRepository.findAllOfCampaign(CAMPAIGN)).thenReturn(parts);
        when(pinRepository.findAllOfCampaign(CAMPAIGN)).thenReturn(pins);
        when(pictureRepository.findAllOfCampaign(CAMPAIGN)).thenReturn(pictures);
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

    /** Only a game master's answers say who really reads something. */
    @Test
    void onlyAGameMastersPagesKnowThePlayers() {
        page("open", ALL);
        when(journalAccess.playersOf(CAMPAIGN)).thenReturn(List.of(User.builder().id(KIM).build()));

        assertThat(visibility.of(GAME_MASTER).page("open").orElseThrow().playerIds()).containsExactly(KIM);
        assertThat(visibility.of(new JournalViewer(CAMPAIGN, SAM, false)).page("open").orElseThrow().playerIds()).isEmpty();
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

    // ==================== 5. Pictures ====================

    @Test
    void aPlayerSeesThePicturesOfThePagesAndTextsTheySee() {
        page("open", ALL).setPicture(picture("pageqqqqqqqq"));
        part("open", "a", ALL).setBody("![x](picture:partqqqqqqqq)");
        part("open", "b", SOME, SAM).setBody("![x](picture:samqqqqqqqqq)");
        part("open", "c", GM).setBody("![x](picture:hiddenqqqqqq)");
        session("s", 6);
        line("s", "d", ALL).setBody("![x](picture:thatqqqqqqqq)");
        page("hidden", GM).setPicture(picture("backqqqqqqqq"));
        part("hidden", "e", ALL).setBody("![x](picture:hiddenqqqqqq)");
        for (String id : List.of("partqqqqqqqq", "samqqqqqqqqq", "hiddenqqqqqq", "thatqqqqqqqq", "unusedqqqqqq")) {
            picture(id);
        }

        assertThat(visibility.of(SAM_READS).pictureIds())
                .containsExactlyInAnyOrder("pageqqqqqqqq", "partqqqqqqqq", "samqqqqqqqqq", "thatqqqqqqqq");
        assertThat(visibility.forTable(visibility.of(SAM_READS)).pictureIds())
                .containsExactlyInAnyOrder("pageqqqqqqqq", "partqqqqqqqq", "thatqqqqqqqq");
        assertThat(visibility.of(GAME_MASTER).pictureIds()).hasSize(7);
    }

    /** The others can't show one. If naming it there gave it away, a title could do so by mistake. */
    @Test
    void aPictureNamedOutsideOfATextIsNotShown() {
        picture("namedqqqqqqq").setTitle("![x](picture:namedqqqqqqq)");
        JournalPage page = page("open", ALL);
        page.setTitle("A ![x](picture:namedqqqqqqq)");
        page.setSummary("picture:namedqqqqqqq");
        page.setPicture(picture("pageqqqqqqqq"));
        page.getPicture().setTitle("[x](page:hidden)");
        part("open", "a", ALL).setHeading("picture:namedqqqqqqq");

        VisibleJournal journal = visibility.of(SAM_READS);

        assertThat(journal.pictureIds()).containsExactly("pageqqqqqqqq");
        assertThat(journal.toString()).doesNotContain("namedqqqqqqq");
        assertThat(journal.page("open").orElseThrow().picture().title()).isNull();
    }

    @Test
    void aPictureThatIsNotInTheCampaignIsLeftOut() {
        page("open", ALL);
        part("open", "a", ALL).setBody("One ![x](picture:anywhereqqqq) two");

        assertThat(visibility.of(SAM_READS).page("open").orElseThrow().parts().getFirst().text()).isEqualTo("One  two");
        assertThat(visibility.of(SAM_READS).pictureIds()).isEmpty();
    }

    @Test
    void thePicturesOfTextsAreListedOnceInTheOrderOfTheTexts() {
        for (String id : List.of("zzzzzzzzzzzz", "aaaaaaaaaaaa", "mmmmmmmmmmmm", "hiddenqqqqqq", "headqqqqqqqq")) {
            picture(id);
        }
        page("open", ALL);
        part("open", "a", ALL).setBody("![x](picture:zzzzzzzzzzzz) ![x](picture:aaaaaaaaaaaa) ![x](picture:deadqqqqqqqq)");
        part("open", "b", GM).setBody("![x](picture:hiddenqqqqqq)");
        JournalPart last = part("open", "c", ALL);
        last.setHeading("picture:headqqqqqqqq");
        last.setBody("![x](picture:aaaaaaaaaaaa) ![x](picture:mmmmmmmmmmmm) ![x](picture:zzzzzzzzzzzz)");

        VisibleJournal journal = visibility.of(SAM_READS);

        assertThat(journal.picturesIn(journal.page("open").orElseThrow().texts()))
                .extracting(JournalTextPictureResponse::id)
                .containsExactly("zzzzzzzzzzzz", "aaaaaaaaaaaa", "mmmmmmmmmmmm");
    }

    // ==================== Maps ====================

    @Test
    void pinsFollowTheSameRuleAsParts() {
        for (String map : List.of("map", "taken-back")) {
            page(map, ALL).setKind(JournalPageKind.MAP);
            pin(map, "everyone", ALL);
            pin(map, "sam", SOME, SAM);
            pin(map, "kim", SOME, KIM);
            pin(map, "hidden", GM);
        }
        pages.getLast().setAudience(GM);

        assertThat(pinIds(visibility.of(GAME_MASTER))).containsExactly("everyone", "sam", "kim", "hidden");
        assertThat(pinIds(visibility.of(SAM_READS))).containsExactly("everyone", "sam");
        assertThat(pinIds(visibility.forTable(visibility.of(SAM_READS)))).containsExactly("everyone");
        assertThat(visibility.of(SAM_READS).mapIds()).containsExactly("map");
        assertThat(visibility.of(GAME_MASTER).mapIds()).containsExactlyInAnyOrder("map", "taken-back");
    }

    @Test
    void aPinLeadsOnlyWhereTheReaderMayGo() {
        page("map", ALL);
        pin("map", "a", ALL).setLinkPage(page("open", ALL));
        pin("map", "b", ALL).setLinkPage(page("sam", SOME, SAM));
        pin("map", "c", ALL).setLinkPage(page("hidden", GM));
        pins.getLast().setLabel("[him](page:hidden)");

        assertThat(links(visibility.of(GAME_MASTER))).containsExactly("open", "sam", "hidden");
        assertThat(links(visibility.of(SAM_READS))).containsExactly("open", "sam", null);
        assertThat(links(visibility.forTable(visibility.of(SAM_READS)))).containsExactly("open", null, null);
        assertThat(visibility.of(SAM_READS).page("map").orElseThrow().pins().getLast().label()).isEqualTo("him");
    }

    @Test
    void aPageIsMentionedByAMapOnlyIfTheReaderSeesThePin() {
        JournalPage inn = page("inn", ALL);
        page("map", ALL);
        pin("map", "a", GM).setLinkPage(inn);

        assertThat(visibility.of(SAM_READS).pagesMentioning("inn")).isEmpty();
        assertThat(visibility.of(GAME_MASTER).pagesMentioning("inn")).extracting(VisiblePage::id).containsExactly("map");

        pins.getFirst().setAudience(ALL);
        assertThat(visibility.of(SAM_READS).pagesMentioning("inn")).extracting(VisiblePage::id).containsExactly("map");
    }

    /** The quick check has to agree with the journal. */
    @Test
    void aMapIsVisibleToWhoeverHasItsPage() {
        when(pageRepository.findOfCampaign(eq(CAMPAIGN), any())).thenAnswer(call -> pages.stream()
                .filter(page -> page.getId().equals(call.getArgument(1))).findFirst());
        when(grantRepository.findOfTarget(any())).thenAnswer(call -> grants.stream()
                .filter(grant -> grant.getTargetId().equals(call.getArgument(0))).toList());
        page("everyone", ALL);
        page("sam", SOME, SAM);
        page("kim", SOME, KIM);
        page("taken-back", GM, SAM);
        page("no-map", ALL);
        pages.stream().limit(4).forEach(page -> page.setKind(JournalPageKind.MAP));

        for (JournalViewer viewer : List.of(GAME_MASTER, SAM_READS, new JournalViewer(CAMPAIGN, KIM, false))) {
            for (String id : List.of("everyone", "sam", "kim", "taken-back", "no-map", "unknown")) {
                assertThat(visibility.isMapVisible(viewer, id)).as("%s for %s", id, viewer)
                        .isEqualTo(visibility.of(viewer).mapIds().contains(id));
            }
        }
        assertThat(visibility.isMapVisible(SAM_READS, "sam")).isTrue();
        assertThat(visibility.isMapVisible(SAM_READS, "taken-back")).isFalse();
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

    // ==================== While the group plays ====================

    @Test
    void linesFollowTheSameRuleAsParts() {
        session("s", 6);
        line("s", "everyone", ALL);
        line("s", "sam", SOME, SAM);
        line("s", "kim", SOME, KIM);
        line("s", "hidden", GM);
        part("s", "part", ALL);

        assertThat(lineIds(visibility.of(GAME_MASTER))).containsExactly("everyone", "sam", "kim", "hidden");
        assertThat(lineIds(visibility.of(SAM_READS))).containsExactly("everyone", "sam");
        assertThat(lineIds(visibility.forTable(visibility.of(SAM_READS)))).containsExactly("everyone");
        assertThat(partIds(visibility.of(SAM_READS), "s")).containsExactly("part");
    }

    @Test
    void aLineLosesItsHiddenLinksLikeAPart() {
        page("hidden", GM);
        session("s", 6);
        line("s", "a", ALL).setBody("Ask [him](page:hidden)");

        assertThat(visibility.of(SAM_READS).page("s").orElseThrow().lines().getFirst().part().text()).isEqualTo("Ask him");
    }

    @Test
    void aLineIsLiveForHalfAMinuteAfterItsLastChange() {
        session("s", 6);
        state.setLiveLine(line("s", "live", ALL));
        line("s", "other", ALL);

        state.setLiveAt(TUESDAY.minusSeconds(29));
        assertThat(visibility.of(SAM_READS).page("s").orElseThrow().lines())
                .extracting(VisibleLine::isLive).containsExactly(true, false);

        state.setLiveAt(TUESDAY.minusSeconds(30));
        assertThat(visibility.of(SAM_READS).page("s").orElseThrow().lines())
                .extracting(VisibleLine::isLive).containsExactly(false, false);
    }

    @Test
    void aPlayerSeesAnEmptyLineOnlyWhileItIsLive() {
        session("s", 6);
        JournalPart line = line("s", "live", ALL);
        line.setBody("");
        state.setLiveLine(line);

        state.setLiveAt(TUESDAY);
        assertThat(lineIds(visibility.of(SAM_READS))).containsExactly("live");

        state.setLiveAt(TUESDAY.minusMinutes(1));
        assertThat(lineIds(visibility.of(SAM_READS))).isEmpty();
        assertThat(lineIds(visibility.of(GAME_MASTER))).containsExactly("live");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {TransactionDefinition.ISOLATION_READ_COMMITTED})
    void aTransactionThatOnlyReadsHasToReadAtOnePointInTime(Integer isolation) {
        beginToRead(isolation);

        assertReadingIsRefused();
    }

    @Test
    void withoutATransactionNothingIsRead() {
        TransactionSynchronizationManager.setActualTransactionActive(false);

        assertReadingIsRefused();
    }

    @Test
    void atOnePointInTimeTheJournalCanBeRead() {
        beginToRead(ReadsJournal.class.getAnnotation(Transactional.class).isolation().value());

        assertThat(visibility.of(SAM_READS).pages()).isEmpty();
    }

    private void assertReadingIsRefused() {
        assertThatThrownBy(() -> visibility.of(SAM_READS)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> visibility.isMapVisible(SAM_READS, "map")).isInstanceOf(IllegalStateException.class);
    }

    private void beginToRead(Integer isolation) {
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(true);
        TransactionSynchronizationManager.setCurrentTransactionIsolationLevel(isolation);
    }

    @AfterEach
    void leaveNoTransaction() {
        TransactionSynchronizationManager.clear();
    }

    @Test
    void whatRunsAndLiesOnTheTableIsKnownToThoseWhoSeeThePage() {
        session("s", 6);
        state.setRunningPage(pages.getFirst());
        state.setShownPage(page("shown", ALL));
        state.setShownAt(MONDAY);

        for (JournalViewer viewer : List.of(GAME_MASTER, SAM_READS)) {
            VisibleJournal journal = visibility.of(viewer);
            assertThat(journal.runningSession()).map(VisiblePage::id).contains("s");
            assertThat(journal.table()).isEqualTo(new VisibleTable("shown", MONDAY));
        }
    }

    /** It never gets there. If it did, nobody may learn of it. */
    @Test
    void aPageThatIsNotForEveryoneIsNeverOnTheTable() {
        state.setShownPage(page("shown", SOME, SAM));
        state.setShownAt(MONDAY);

        assertThat(visibility.of(new JournalViewer(CAMPAIGN, KIM, false)).table()).isNull();
        assertThat(visibility.forTable(visibility.of(SAM_READS)).table()).isNull();
    }

    @Test
    void inAnEndedCampaignNothingGoesOn() {
        session("s", 6);
        state.setRunningPage(pages.getFirst());
        state.setLiveLine(line("s", "live", ALL));
        state.setLiveAt(TUESDAY);
        state.setShownPage(page("shown", ALL));
        state.setShownAt(MONDAY);
        campaign.endCampaign();

        for (JournalViewer viewer : List.of(GAME_MASTER, SAM_READS)) {
            VisibleJournal journal = visibility.of(viewer);
            assertThat(journal.table()).isNull();
            assertThat(journal.runningSession()).isEmpty();
            assertThat(journal.page("s").orElseThrow().lines().getFirst().isLive()).isFalse();
        }
    }

    @Test
    void aPlayerSeesTheFearOnlyIfItIsShared() {
        assertThat(visibility.of(GAME_MASTER).fear()).isEqualTo(new VisibleFear(7, false));
        assertThat(visibility.of(SAM_READS).fear()).isNull();

        campaign.setFearShared(true);

        assertThat(visibility.of(SAM_READS).fear()).isEqualTo(new VisibleFear(7, true));
        assertThat(visibility.forTable(visibility.of(SAM_READS)).fear()).isEqualTo(new VisibleFear(7, true));
    }

    @Test
    void onlyAGameMasterLearnsWhatWasShownInASession() {
        session("s", 6);
        JournalShowing showing = new JournalShowing(pages.getFirst(), page("shown", ALL), MONDAY);
        when(showingRepository.findAllOfCampaign(CAMPAIGN)).thenReturn(List.of(showing));

        assertThat(visibility.of(GAME_MASTER).page("s").orElseThrow().shown()).containsExactly("shown");
        assertThat(visibility.of(SAM_READS).page("s").orElseThrow().shown()).isEmpty();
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

    private JournalPin pin(String pageId, String id, JournalAudienceKind audience, Long... grantedTo) {
        JournalPage page = pages.stream().filter(each -> each.getId().equals(pageId)).findFirst().orElseThrow();
        JournalPin pin = JournalPin.builder().id(id).page(page).sign(JournalPinSign.STAR).audience(audience).build();
        pins.add(pin);
        for (Long userId : grantedTo) {
            grants.add(JournalGrant.builder().pin(pin).user(User.builder().id(userId).build()).build());
        }
        return pin;
    }

    private static List<String> pinIds(VisibleJournal journal) {
        return journal.page("map").orElseThrow().pins().stream().map(VisiblePin::id).toList();
    }

    private static List<String> links(VisibleJournal journal) {
        return journal.page("map").orElseThrow().pins().stream().map(VisiblePin::linkPageId).toList();
    }

    private JournalPart line(String pageId, String id, JournalAudienceKind audience, Long... grantedTo) {
        return JournalFixture.asLine(part(pageId, id, audience, grantedTo));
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

    private static List<String> lineIds(VisibleJournal journal) {
        return journal.page("s").orElseThrow().lines().stream().map(line -> line.part().id()).toList();
    }

    private static List<String> partIds(VisibleJournal journal, String pageId) {
        return journal.page(pageId).orElseThrow().parts().stream().map(VisiblePart::id).toList();
    }

    private JournalPicture picture(String id) {
        JournalPicture picture = JournalPicture.builder().id(id).title("").width(800).height(600).build();
        pictures.add(picture);
        return picture;
    }
}
