package com.aboff.core.service.dh;

import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.SubclassCard;
import com.aboff.core.model.entity.dh.SubclassPath;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * The domains a character may take cards from at a given level, and the highest card level in each.
 * <p>
 * Domains of the character's original class allow cards up to the character's level. A domain gained
 * by multiclassing allows cards up to half that level, rounded up.
 * </p>
 */
final class DomainAccess {

    /**
     * A multiclass the character has taken.
     *
     * @param classId the class gained, or null if it can no longer be determined
     * @param domainId the domain chosen from the new class, or null if the choice was never recorded,
     *                 in which case every domain of that class the original class lacks is allowed
     */
    record Multiclass(Long classId, Long domainId) {
    }

    private final SortedMap<Long, Integer> maxLevelByDomainId;

    private DomainAccess(SortedMap<Long, Integer> maxLevelByDomainId) {
        this.maxLevelByDomainId = Collections.unmodifiableSortedMap(maxLevelByDomainId);
    }

    /**
     * Works out domain access.
     *
     * @param subclassCards every subclass card the character holds
     * @param multiclasses the multiclasses taken; a class none of them brought in counts as original
     * @param level the character level the caps apply to
     * @return the character's domain access at that level
     */
    static DomainAccess of(Collection<SubclassCard> subclassCards, List<Multiclass> multiclasses, int level) {
        Set<Long> heldClassIds = new HashSet<>();
        subclassCards.forEach(card -> heldClassIds.add(classIdOf(card)));

        Set<Long> multiclassClassIds = new HashSet<>();
        Set<Long> classIdsWithUnknownChoice = new HashSet<>();
        Set<Long> chosenDomainIds = new HashSet<>();
        for (Multiclass multiclass : multiclasses) {
            Long classId = multiclass.classId();
            if (classId == null || !heldClassIds.contains(classId)) {
                continue; // The character no longer has this class.
            }
            multiclassClassIds.add(classId);
            if (multiclass.domainId() != null) {
                chosenDomainIds.add(multiclass.domainId());
            } else {
                classIdsWithUnknownChoice.add(classId);
            }
        }

        SortedMap<Long, Integer> maxLevels = new TreeMap<>();
        int multiclassCap = (level + 1) / 2;
        chosenDomainIds.forEach(domainId -> maxLevels.put(domainId, multiclassCap));
        for (SubclassCard card : subclassCards) {
            Long classId = classIdOf(card);
            boolean original = !multiclassClassIds.contains(classId);
            if (original || classIdsWithUnknownChoice.contains(classId)) {
                int cap = original ? level : multiclassCap;
                domainIdsOf(card).forEach(domainId -> maxLevels.merge(domainId, cap, Math::max));
            }
        }
        return new DomainAccess(maxLevels);
    }

    /** Returns whether the character can take any card from a domain. */
    boolean includes(Long domainId) {
        return maxLevelByDomainId.containsKey(domainId);
    }

    /** Returns the highest card level allowed in each accessible domain, ordered by domain ID. */
    SortedMap<Long, Integer> maxLevelByDomainId() {
        return maxLevelByDomainId;
    }

    /** Returns the IDs of the domains associated with a subclass card's path. */
    static Set<Long> domainIdsOf(SubclassCard card) {
        SubclassPath path = card.getSubclassPath();
        if (path == null || path.getAssociatedDomains() == null) {
            return Set.of();
        }
        Set<Long> domainIds = new HashSet<>();
        for (Domain domain : path.getAssociatedDomains()) {
            domainIds.add(domain.getId());
        }
        return domainIds;
    }

    /** Returns the ID of the class a subclass card belongs to, or null if it has none. */
    static Long classIdOf(SubclassCard card) {
        SubclassPath path = card.getSubclassPath();
        return path == null || path.getAssociatedClass() == null ? null : path.getAssociatedClass().getId();
    }
}
