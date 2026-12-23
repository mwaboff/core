package com.aboff.core.service.dh;

import com.aboff.core.model.dto.dh.request.CreateDomainCardRequest;
import com.aboff.core.model.dto.dh.request.UpdateDomainCardRequest;
import com.aboff.core.model.dto.dh.response.DomainCardResponse;
import com.aboff.core.model.dto.dh.response.ExpansionResponse;
import com.aboff.core.model.dto.dh.response.FeatureResponse;
import com.aboff.core.model.dto.response.PagedResponse;
import com.aboff.core.model.entity.dh.CardCostTag;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.DomainCard;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.enums.DomainCardType;
import com.aboff.core.repository.dh.DomainCardRepository;
import com.aboff.core.repository.dh.DomainRepository;
import com.aboff.core.repository.dh.ExpansionRepository;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.util.ContentRedaction;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aboff.core.event.EntityChangeEvent;
import com.aboff.core.model.AuditContext;
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.service.AuditLogger;
import com.aboff.core.util.ExpandUtil;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.Authentication;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Service for managing DomainCard entities.
 * Handles business logic for CRUD operations, pagination, soft deletion, and relationship expansion.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DomainCardService {

    private final DomainCardRepository domainCardRepository;
    private final ExpansionRepository expansionRepository;
    private final FeatureService featureService;
    private final CardCostTagService cardCostTagService;
    private final DomainRepository domainRepository;
    private final DomainService domainService;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditLogger auditLogger;
    private final ContentAccessService contentAccessService;

    /**
     * Retrieves a paginated list of domain cards.
     * Results are sorted by level ascending, then by name alphabetically.
     *
     * @param page Zero-based page number
     * @param size Number of items per page
     * @param includeDeleted Whether to include soft-deleted cards
     * @param expansionId Optional filter for expansion ID
     * @param isOfficial Optional filter for official status
     * @param associatedDomainIds Optional list of associated domain IDs to filter by
     * @param type Optional filter for domain card type
     * @param levels Optional list of levels to filter by
     * @param expand Comma-separated list of relationships to expand
     * @return Paginated response containing domain cards
     */
    @Transactional(readOnly = true)
    public PagedResponse<DomainCardResponse> getAllDomainCards(
            int page,
            int size,
            boolean includeDeleted,
            Long expansionId,
            Boolean isOfficial,
            List<Long> associatedDomainIds,
            DomainCardType type,
            List<Integer> levels,
            String expand) {

        includeDeleted = contentAccessService.resolveIncludeDeleted(includeDeleted);
        size = Math.min(size, 100);
        Pageable pageable = PageRequest.of(page, size,
                Sort.by("level").ascending().and(Sort.by("name").ascending()));
        Page<DomainCard> cardPage;

        if (includeDeleted) {
            cardPage = domainCardRepository.findAllWithFilters(expansionId, isOfficial, associatedDomainIds, type, levels, pageable);
        } else {
            cardPage = domainCardRepository.findByDeletedAtIsNullAndFilters(
                    expansionId, isOfficial, associatedDomainIds, type, levels, contentAccessService.includeNonSrd(), pageable);
        }

        Set<String> expandSet = ExpandUtil.parseExpand(expand);

        return PagedResponse.<DomainCardResponse>builder()
                .content(cardPage.getContent().stream()
                        .map(card -> toResponse(card, expandSet))
                        .toList())
                .totalElements(cardPage.getTotalElements())
                .totalPages(cardPage.getTotalPages())
                .currentPage(cardPage.getNumber())
                .pageSize(cardPage.getSize())
                .build();
    }

    /**
     * Retrieves a single domain card by ID.
     *
     * @param id The card ID
     * @param expand Comma-separated list of relationships to expand
     * @return DomainCardResponse containing the card details
     * @throws EntityNotFoundException if the card is not found or is deleted
     */
    @Transactional(readOnly = true)
    public DomainCardResponse getDomainCardById(Long id, String expand) {
        DomainCard card = domainCardRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new EntityNotFoundException("DomainCard not found with id: " + id));

        Set<String> expandSet = ExpandUtil.parseExpand(expand);
        return toResponse(card, expandSet);
    }

    /**
     * Creates a new domain card.
     *
     * @param request The creation request containing card details
     * @param authentication The authentication of the requesting user
     * @return DomainCardResponse containing the created card
     * @throws EntityNotFoundException if referenced entities are not found
     */
    @Transactional
    public DomainCardResponse createDomainCard(CreateDomainCardRequest request, Authentication authentication) {

        Expansion expansion = expansionRepository.findByIdAndDeletedAtIsNull(request.getExpansionId())
                .orElseThrow(() -> new EntityNotFoundException(
                        "Expansion not found with id: " + request.getExpansionId()));

        Domain associatedDomain = domainRepository.findByIdAndDeletedAtIsNull(request.getAssociatedDomainId())
                .orElseThrow(() -> new EntityNotFoundException(
                        "Domain not found with id: " + request.getAssociatedDomainId()));

        DomainCard card = DomainCard.builder()
                .name(request.getName())
                .description(request.getDescription())
                .expansion(expansion)
                .isOfficial(request.getIsOfficial())
                .srd(contentAccessService.resolveSrd(currentUser(authentication), request.getSrd()))
                .backgroundImageUrl(request.getBackgroundImageUrl())
                .associatedDomain(associatedDomain)
                .level(request.getLevel())
                .recallCost(request.getRecallCost())
                .type(request.getType())
                .build();

        // Set features if provided
        Set<Feature> resolvedFeatures = featureService.resolveFeatures(request.getFeatureIds(), request.getFeatures());
        if (resolvedFeatures != null) {
            card.setFeatures(resolvedFeatures);
        }

        // Set cost tags if provided
        Set<CardCostTag> resolvedTags = cardCostTagService.resolveCostTags(request.getCostTagIds(), request.getCostTags());
        if (resolvedTags != null) {
            card.setCostTags(resolvedTags);
        }

        DomainCard savedCard = domainCardRepository.save(card);
        eventPublisher.publishEvent(new EntityChangeEvent(this, savedCard, EntityChangeEvent.ChangeType.CREATED));
        auditLogger.log(AuditAction.CONTENT_CREATED, AuditContext.forUser(authentication).withEntityType("domain_card").build(),
                "\"" + savedCard.getName() + "\" (domain_card_id: " + savedCard.getId() + ")");

        return toResponse(savedCard, Set.of());
    }

    /**
     * Creates multiple domain cards in bulk.
     *
     * @param requests List of creation requests
     * @param authentication The authentication of the requesting user
     * @return List of created card responses
     */
    @Transactional
    public List<DomainCardResponse> createDomainCardsBulk(List<CreateDomainCardRequest> requests, Authentication authentication) {

        User user = currentUser(authentication);
        List<DomainCard> cards = requests.stream()
                .map(request -> {
                    Expansion expansion = expansionRepository.findByIdAndDeletedAtIsNull(request.getExpansionId())
                            .orElseThrow(() -> new EntityNotFoundException(
                                    "Expansion not found with id: " + request.getExpansionId()));

                    Domain associatedDomain = domainRepository.findByIdAndDeletedAtIsNull(request.getAssociatedDomainId())
                            .orElseThrow(() -> new EntityNotFoundException(
                                    "Domain not found with id: " + request.getAssociatedDomainId()));

                    DomainCard card = DomainCard.builder()
                            .name(request.getName())
                            .description(request.getDescription())
                            .expansion(expansion)
                            .isOfficial(request.getIsOfficial())
                            .srd(contentAccessService.resolveSrd(user, request.getSrd()))
                            .backgroundImageUrl(request.getBackgroundImageUrl())
                            .associatedDomain(associatedDomain)
                            .level(request.getLevel())
                            .recallCost(request.getRecallCost())
                            .type(request.getType())
                            .build();

                    Set<Feature> bulkResolvedFeatures = featureService.resolveFeatures(request.getFeatureIds(), request.getFeatures());
                    if (bulkResolvedFeatures != null) {
                        card.setFeatures(bulkResolvedFeatures);
                    }

                    Set<CardCostTag> bulkResolvedTags = cardCostTagService.resolveCostTags(request.getCostTagIds(), request.getCostTags());
                    if (bulkResolvedTags != null) {
                        card.setCostTags(bulkResolvedTags);
                    }

                    return card;
                })
                .toList();

        List<DomainCard> savedCards = domainCardRepository.saveAll(cards);
        savedCards.forEach(c -> eventPublisher.publishEvent(new EntityChangeEvent(this, c, EntityChangeEvent.ChangeType.CREATED)));
        auditLogger.log(AuditAction.CONTENT_BATCH_CREATED, AuditContext.forUser(authentication).withEntityType("domain_card").build(),
                savedCards.size() + " domain cards created");

        return savedCards.stream()
                .map(card -> toResponse(card, Set.of()))
                .toList();
    }

    /**
     * Updates an existing domain card.
     *
     * @param id The card ID to update
     * @param request The update request containing new card details
     * @param authentication The authentication of the requesting user
     * @return DomainCardResponse containing the updated card
     * @throws EntityNotFoundException if the card or referenced entities are not found
     * @throws IllegalStateException if inline features would replace a feature that has actions
     */
    @Transactional
    public DomainCardResponse updateDomainCard(Long id, UpdateDomainCardRequest request, Authentication authentication) {

        DomainCard card = domainCardRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new EntityNotFoundException("DomainCard not found with id: " + id));

        if (request.getName() != null && !request.getName().isBlank()) {
            card.setName(request.getName());
        }
        if (request.getDescription() != null) {
            card.setDescription(request.getDescription());
        }
        if (request.getExpansionId() != null) {
            Expansion expansion = expansionRepository.findByIdAndDeletedAtIsNull(request.getExpansionId())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "Expansion not found with id: " + request.getExpansionId()));
            card.setExpansion(expansion);
        }
        if (request.getIsOfficial() != null) {
            card.setIsOfficial(request.getIsOfficial());
        }
        if (request.getSrd() != null) {
            card.setSrd(contentAccessService.resolveSrd(currentUser(authentication), request.getSrd()));
        }
        if (request.getBackgroundImageUrl() != null) {
            card.setBackgroundImageUrl(request.getBackgroundImageUrl());
        }
        if (request.getAssociatedDomainId() != null) {
            Domain associatedDomain = domainRepository.findByIdAndDeletedAtIsNull(request.getAssociatedDomainId())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "Domain not found with id: " + request.getAssociatedDomainId()));
            card.setAssociatedDomain(associatedDomain);
        }
        if (request.getLevel() != null) {
            card.setLevel(request.getLevel());
        }
        if (request.getRecallCost() != null) {
            card.setRecallCost(request.getRecallCost());
        }
        if (request.getType() != null) {
            card.setType(request.getType());
        }

        // Update features
        Set<Feature> resolvedFeatures = featureService.resolveFeatures(request.getFeatureIds(), request.getFeatures());
        if (resolvedFeatures != null) {
            if (request.getFeatures() != null && !request.getFeatures().isEmpty()) {
                requireActionsKept(card, resolvedFeatures);
            }
            card.setFeatures(resolvedFeatures);
        }

        // Update cost tags
        Set<CardCostTag> resolvedTags = cardCostTagService.resolveCostTags(request.getCostTagIds(), request.getCostTags());
        if (resolvedTags != null) {
            card.setCostTags(resolvedTags);
        }

        DomainCard updatedCard = domainCardRepository.save(card);
        eventPublisher.publishEvent(new EntityChangeEvent(this, updatedCard, EntityChangeEvent.ChangeType.UPDATED));
        auditLogger.log(AuditAction.CONTENT_UPDATED, AuditContext.forUser(authentication).withEntityType("domain_card").build(),
                "domain_card_id: " + updatedCard.getId());

        return toResponse(updatedCard, Set.of());
    }

    /**
     * Rejects an update whose inline features would push a feature that has actions off the card.
     * <p>
     * Changing the text of an inline feature makes a new feature, so rewording one this way
     * would silently leave its actions behind on the old one. Deleted features are ignored:
     * a card still lists their IDs, but resolving them finds nothing, so any update that sends
     * features drops them.
     * </p>
     *
     * @param card The card, before its features are replaced
     * @param newFeatures The features the card would have
     * @throws IllegalStateException if a feature that has actions is not among them
     */
    private void requireActionsKept(DomainCard card, Set<Feature> newFeatures) {
        if (card.getFeatures() == null) {
            return;
        }
        List<Long> dropped = card.getFeatures().stream()
                .filter(feature -> !feature.isDeleted() && !newFeatures.contains(feature))
                .filter(feature -> !feature.getActions().isEmpty())
                .map(Feature::getId)
                .sorted()
                .toList();
        if (!dropped.isEmpty()) {
            throw new IllegalStateException("This update would take features " + dropped
                    + " off the card, and they have actions. To change a feature's text, use "
                    + "PUT /api/dh/features/{id}. To remove a feature, send the featureIds to keep "
                    + "without any inline features.");
        }
    }

    /**
     * Soft deletes a domain card by setting its deletedAt timestamp.
     *
     * @param id The card ID to delete
     * @param authentication The authentication of the requesting user
     * @throws EntityNotFoundException if the card is not found or is already deleted
     */
    @Transactional
    public void deleteDomainCard(Long id, Authentication authentication) {
        DomainCard card = domainCardRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new EntityNotFoundException("DomainCard not found with id: " + id));

        card.softDelete();
        domainCardRepository.save(card);
        eventPublisher.publishEvent(new EntityChangeEvent(this, card, EntityChangeEvent.ChangeType.SOFT_DELETED));
        auditLogger.log(AuditAction.CONTENT_DELETED, AuditContext.forUser(authentication).withEntityType("domain_card").build(),
                "domain_card_id: " + id);
    }

    /**
     * Restores a soft-deleted domain card.
     *
     * @param id The card ID to restore
     * @param authentication The authentication of the requesting user
     * @return DomainCardResponse containing the restored card
     * @throws EntityNotFoundException if the card is not found
     * @throws IllegalStateException if the card is not deleted
     */
    @Transactional
    public DomainCardResponse restoreDomainCard(Long id, Authentication authentication) {
        DomainCard card = domainCardRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("DomainCard not found with id: " + id));

        if (!card.isDeleted()) {
            throw new IllegalStateException("DomainCard with id " + id + " is not deleted");
        }

        card.restore();
        DomainCard restoredCard = domainCardRepository.save(card);
        eventPublisher.publishEvent(new EntityChangeEvent(this, restoredCard, EntityChangeEvent.ChangeType.RESTORED));
        auditLogger.log(AuditAction.CONTENT_RESTORED, AuditContext.forUser(authentication).withEntityType("domain_card").build(),
                "domain_card_id: " + id);

        return toResponse(restoredCard, Set.of());
    }

    /**
     * Converts a DomainCard entity to DomainCardResponse DTO.
     * <p>
     * If the caller may not view this card (gated non-SRD content outside their access), returns
     * a redacted stub instead — see {@link ContentRedaction#stub}. This is the universal funnel:
     * list endpoints, single-get, and embedded-content resolution (e.g. character sheets, search
     * {@code ?expand=}) all route through this method, so it is the one place redaction can be
     * enforced without every caller having to remember to check.
     * </p>
     *
     * @param card The card entity
     * @param expand Set of relationships to expand
     * @return DomainCardResponse DTO, or a redacted stub if the caller may not view it
     */
    public DomainCardResponse toResponse(DomainCard card, Set<String> expand) {
        if (!contentAccessService.mayView(card)) {
            DomainCardResponse stub = ContentRedaction.stub(DomainCardResponse::new, card.getId(),
                    card.getExpansion() != null ? card.getExpansion().getName() : null);
            stub.setCardType(card.getCardType());
            return stub;
        }

        DomainCardResponse.DomainCardResponseBuilder builder = DomainCardResponse.builder()
                .id(card.getId())
                .name(card.getName())
                .description(card.getDescription())
                .cardType(card.getCardType())
                .expansionId(card.getExpansion().getId())
                .expansionName(card.getExpansion() != null ? card.getExpansion().getName() : null)
                .isOfficial(card.getIsOfficial())
                .srd(card.getSrd())
                .backgroundImageUrl(card.getBackgroundImageUrl())
                .associatedDomainId(card.getAssociatedDomain().getId())
                .level(card.getLevel())
                .recallCost(card.getRecallCost())
                .type(card.getType())
                .createdAt(card.getCreatedAt())
                .lastModifiedAt(card.getLastModifiedAt())
                .deletedAt(card.getDeletedAt());

        // Always include feature IDs
        if (card.getFeatures() != null) {
            builder.featureIds(card.getFeatures().stream()
                    .map(Feature::getId)
                    .collect(Collectors.toList()));
        }

        // Expand expansion if requested
        if (ExpandUtil.shouldExpand(expand, "expansion")) {
            Expansion expansion = card.getExpansion();
            builder.expansion(ExpansionResponse.builder()
                    .id(expansion.getId())
                    .name(expansion.getName())
                    .isPublished(expansion.getIsPublished())
                    .createdAt(expansion.getCreatedAt())
                    .lastModifiedAt(expansion.getLastModifiedAt())
                    .deletedAt(expansion.getDeletedAt())
                    .build());
        }

        // Expand features if requested
        if (ExpandUtil.shouldExpand(expand, "features") && card.getFeatures() != null) {
            builder.features(card.getFeatures().stream()
                    .map(feature -> featureService.toResponse(feature, expand))
                    .collect(Collectors.toList()));
        }

        // Always include cost tag IDs
        if (card.getCostTags() != null) {
            builder.costTagIds(card.getCostTags().stream()
                    .map(CardCostTag::getId)
                    .collect(Collectors.toList()));
        }

        // Expand cost tags if requested. Routed through CardCostTagService#toResponse (not built
        // inline) so a gated non-SRD cost tag redacts to a stub here too.
        if (ExpandUtil.shouldExpand(expand, "costTags") && card.getCostTags() != null) {
            builder.costTags(card.getCostTags().stream()
                    .map(cardCostTagService::toResponse)
                    .collect(Collectors.toList()));
        }

        // Expand associated domain if requested. Routed through DomainService#toResponse (not
        // built inline) so a gated non-SRD domain redacts to a stub here too.
        if (ExpandUtil.shouldExpand(expand, "associatedDomain")) {
            builder.associatedDomain(domainService.toResponse(card.getAssociatedDomain(), Set.of()));
        }

        return builder.build();
    }

    /**
     * Extracts the authenticated user from the security context principal.
     *
     * @param authentication the current authentication
     * @return the authenticated user
     */
    private User currentUser(Authentication authentication) {
        return ((CustomUserDetails) authentication.getPrincipal()).getUser();
    }
}
