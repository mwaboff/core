package com.aboff.core.service.dh;

import com.aboff.core.model.dto.dh.request.FeatureActionImportRequest;
import com.aboff.core.model.dto.dh.request.FeatureActionInput;
import com.aboff.core.model.dto.dh.request.FeatureActionStepInput;
import com.aboff.core.model.dto.dh.response.FeatureActionImportResponse;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.DomainCard;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.enums.DomainCardType;
import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.FeatureStepType;
import com.aboff.core.model.enums.FeatureType;
import com.aboff.core.repository.dh.DomainCardRepository;
import com.aboff.core.repository.dh.DomainRepository;
import com.aboff.core.repository.dh.ExpansionRepository;
import com.aboff.core.repository.dh.FeatureActionRepository;
import com.aboff.core.repository.dh.FeatureRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that two writes to one feature's actions at the same moment take turns. Without that,
 * neither sees the other's actions and both sets are kept.
 * <p>
 * Not {@code @Transactional}: each write needs a transaction of its own that really commits, so
 * the data is removed by hand.
 * </p>
 */
@SpringBootTest
@TestPropertySource(locations = "classpath:application-test.properties")
class FeatureActionConcurrentWriteIntegrationTest {

    @Autowired
    private FeatureActionImportService importService;

    @Autowired
    private FeatureActionWriter writer;

    @Autowired
    private FeatureActionRepository featureActionRepository;

    @Autowired
    private FeatureRepository featureRepository;

    @Autowired
    private DomainCardRepository domainCardRepository;

    @Autowired
    private DomainRepository domainRepository;

    @Autowired
    private ExpansionRepository expansionRepository;

    @Autowired
    private TransactionTemplate transaction;

    private Expansion expansion;
    private Domain domain;
    private Feature feature;
    private DomainCard card;

    @BeforeEach
    void setUp() {
        expansion = expansionRepository.save(
                Expansion.builder().name("Concurrent Test Book").isPublished(true).build());
        domain = domainRepository.save(
                Domain.builder().name("Concurrent").expansion(expansion).isOfficial(true).build());
        feature = featureRepository.save(Feature.builder()
                .description("Example text.").featureType(FeatureType.DOMAIN).isOfficial(true).build());
        card = domainCardRepository.save(DomainCard.builder()
                .name("Lantern Of Glass").expansion(expansion).isOfficial(true).associatedDomain(domain)
                .level(1).recallCost(1).type(DomainCardType.SPELL).features(Set.of(feature)).build());
    }

    @AfterEach
    void tearDown() {
        domainCardRepository.deleteById(card.getId());
        featureRepository.deleteById(feature.getId());
        domainRepository.deleteById(domain.getId());
        expansionRepository.deleteById(expansion.getId());
    }

    @Test
    void twoImports_DoNotDoubleTheActions() throws Exception {
        FeatureActionImportResponse second = runWhileFirstIsUncommitted(this::importCard, this::importCard);

        assertThat(second.getActionsKept()).isEqualTo(1);
        assertThat(featureActionRepository.count()).isEqualTo(1);
    }

    @Test
    void twoSaves_DoNotDoubleTheActions() throws Exception {
        runWhileFirstIsUncommitted(this::save, this::save);

        assertThat(featureActionRepository.count()).isEqualTo(1);
    }

    @Test
    void importDuringASave_DoesNotDoubleTheActions() throws Exception {
        runWhileFirstIsUncommitted(this::save, this::importCard);

        assertThat(featureActionRepository.count()).isEqualTo(1);
    }

    private <T> T runWhileFirstIsUncommitted(Supplier<?> first, Supplier<T> second) throws Exception {
        CompletableFuture<T> secondResult = transaction.execute(status -> {
            first.get();
            CompletableFuture<T> running = CompletableFuture.supplyAsync(second);
            // Long enough for the second write to finish if nothing makes it wait.
            assertThat(running.copy().completeOnTimeout(null, 500, TimeUnit.MILLISECONDS).join())
                    .as("the second write should wait for the first").isNull();
            return running;
        });
        return secondResult.get(10, TimeUnit.SECONDS);
    }

    private FeatureActionImportResponse importCard() {
        return importService.importActions(FeatureActionImportRequest.builder()
                .cards(List.of(FeatureActionImportRequest.Card.builder()
                        .name("Lantern of Glass")
                        .features(List.of(FeatureActionImportRequest.CardFeature.builder()
                                .description("Example text.").actions(List.of(action())).build()))
                        .build()))
                .build(), false);
    }

    /** What an admin's save does: load the feature, then replace its actions. */
    private Boolean save() {
        return transaction.execute(status -> {
            writer.replaceActions(featureRepository.findById(feature.getId()).orElseThrow(), List.of(action()));
            return true;
        });
    }

    private static FeatureActionInput action() {
        return FeatureActionInput.builder()
                .actionType(FeatureActionType.ACTIVE)
                .steps(List.of(FeatureActionStepInput.builder()
                        .stepType(FeatureStepType.NARRATIVE).rendersChip(false).text("Example.").build()))
                .build();
    }
}
