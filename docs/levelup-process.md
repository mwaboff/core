# Character Level-Up Process

Complete reference for the Daggerheart character leveling system. This document covers the tier/level structure, step-by-step level-up flow, all advancement types and limits, domain card management, and undo mechanics. Written for use by agents planning frontend implementation.

---

## Tier and Level Structure

Characters progress through levels 1-10 across 4 tiers:

| Level | Tier | Notes |
|-------|------|-------|
| 1 | 1 | Starting tier (no level-up from here triggers tier achievements for Tier 1) |
| 2 | 2 | Tier transition -- tier achievements apply |
| 3 | 2 | |
| 4 | 2 | |
| 5 | 3 | Tier transition -- tier achievements apply, marked traits cleared |
| 6 | 3 | |
| 7 | 3 | |
| 8 | 4 | Tier transition -- tier achievements apply, marked traits cleared |
| 9 | 4 | |
| 10 | 4 | Maximum level |

**Tier transitions** occur when leveling up to levels 2, 5, and 8. These trigger additional tier achievement steps before the standard advancement choices.

---

## Level-Up Flow (Step by Step)

Every level-up follows these steps in order:

### Step 1 -- Tier Achievements (Tier Transitions Only)

Only applies when entering a new tier (leveling to level 2, 5, or 8):

1. **Create a new Experience** with a +2 modifier. The player provides a description for this experience (the `newExperienceDescription` field in the request).
2. **Increment proficiency** by 1.
3. **Clear all marked traits** (levels 5 and 8 only). At levels 5 and 8, all six trait `marked` flags are reset to `false`. This does NOT happen at level 2 (entering Tier 2).

### Step 2 -- Choose Advancements

A level-up fills exactly 2 advancement slots. Most advancements fill one slot. `BOOST_PROFICIENCY` and `MULTICLASS` fill both, so choosing one of them is the whole step. See the "Advancement Types" section below for all options, their effects, and limits.

### Step 3 -- Damage Thresholds

Both damage thresholds are incremented automatically:
- `majorDamageThreshold` += 1
- `severeDamageThreshold` += 1

### Step 4 -- New Domain Card

The player chooses one new domain card to add to their collection:
- The card must be from a domain accessible to the character (determined by their subclass paths).
- The card's level must be within the cap for its domain (see "Domain Card Level Caps").
- The character must not already own the card.
- The player can optionally equip the new card (if equipped count is under 5, or if they also unequip another card).

### Optional -- Domain Card Trade

The player may trade at most one owned card for one new card of the same level or lower. See "Trading Rules".

### Final -- Level Increment

After all steps complete, the character's level is incremented by 1.

---

## Advancement Types

### Base Advancements (Available from Tier 2)

#### BOOST_TRAITS
- **Effect:** +1 modifier to two traits, mark both traits.
- **Required fields:** `traits` (exactly 2 Trait values, both must currently be unmarked -- except during tier transitions at levels 5 and 8, where previously marked traits may be re-selected since marks are cleared before the boost is applied)
- **Per-tier limit:** 3

#### GAIN_HP
- **Effect:** +1 to `hitPointMax`.
- **Required fields:** None (type only)
- **Per-tier limit:** 2

#### GAIN_STRESS
- **Effect:** +1 to `stressMax`.
- **Required fields:** None (type only)
- **Per-tier limit:** 2

#### BOOST_EXPERIENCES
- **Effect:** +1 modifier to two existing experiences.
- **Required fields:** `experienceIds` (exactly 2 different experience IDs belonging to the character)
- **Per-tier limit:** 1

#### GAIN_DOMAIN_CARD
- **Effect:** Gain an additional domain card from an accessible domain.
- **Required fields:** `domainCardId`, optionally `equipDomainCard`
- **Per-tier limit:** 1

#### BOOST_EVASION
- **Effect:** +1 to `evasion`.
- **Required fields:** None (type only)
- **Per-tier limit:** 1

### Tier 3+ Advancements (Available from Tier 3)

#### UPGRADE_SUBCLASS
- **Effect:** Take the next-level subclass card in a path the character already has (e.g., Foundation to Specialization, Specialization to Mastery).
- **Required fields:** `subclassCardId` (the upgraded card)
- **Per-tier limit:** 1 (see "Subclass Upgrades and Multiclassing")

#### BOOST_PROFICIENCY
- **Effect:** +1 to `proficiency`.
- **Cost:** Both slots.
- **Required fields:** None (type only)
- **Per-tier limit:** 1

#### MULTICLASS
- **Effect:** Choose an additional class by selecting a subclass path from a class the character doesn't already have, and take its Foundation-level card.
- **Cost:** Both slots.
- **Required fields:** `subclassCardId` (the foundation card), `multiclassDomainId` (one domain of the new class the character cannot already access)
- **Limit:** Once per character

---

## Advancement Limits Per Tier

| Advancement | Tier 2 | Tier 3 | Tier 4 |
|-------------|--------|--------|--------|
| BOOST_TRAITS | 3 | 3 | 3 |
| GAIN_HP | 2 | 2 | 2 |
| GAIN_STRESS | 2 | 2 | 2 |
| BOOST_EXPERIENCES | 1 | 1 | 1 |
| GAIN_DOMAIN_CARD | 1 | 1 | 1 |
| BOOST_EVASION | 1 | 1 | 1 |
| UPGRADE_SUBCLASS | -- | 1 | 1 |
| BOOST_PROFICIENCY | -- | 1 | 1 |
| MULTICLASS | -- | 1 | 1 |

`--` = Not available in this tier.

Picks left unused in an earlier tier stay available. For example, a character who never took BOOST_EVASION has 2 picks of it in Tier 3. The exception is UPGRADE_COMBO_DIE, which is once per tier with no carry-over.

---

## Subclass Upgrades and Multiclassing

- A character can multiclass once ever. This is judged by whether the sheet still holds a card of a class gained by multiclassing, even if the level has since been lowered by hand. Doing so takes away one unused subclass upgrade.
- Each subclass upgrade takes away one tier's multiclass option.
- A character who upgraded once in Tier 3 can still multiclass in Tier 4. One who upgraded twice cannot.
- In Tier 4 a character with both upgrades left may take specialization and mastery in one level-up, in that order.

---

## Domain Card System

### Equipped vs Vault

Domain cards are divided into two categories:
- **Equipped** (maximum 5): These are the character's active domain cards available for use during play.
- **Vault** (unlimited): These are stored domain cards not currently equipped but owned by the character.

The response always includes:
- `equippedDomainCardIds` -- IDs of equipped cards
- `vaultDomainCardIds` -- IDs of vault cards
- `domainCardIds` -- Union of both (for backward compatibility)

### Domain Card Level Caps

A domain card's level can never exceed the character's new level. Two rules lower that cap:

- **Multiclass domain:** at most half the new level, rounded up.
- **GAIN_DOMAIN_CARD:** the tier whose slot is used also caps the card: level 4 for a Tier 2 slot, level 7 for a Tier 3 slot, no extra cap for a Tier 4 slot. Past picks are assumed to have used the lowest slot that fits their card, and a new pick uses the highest open slot.

### Accessible Domains

A character can only acquire domain cards from domains that are accessible to them. The original class gives access to all of its domains. Multiclassing adds only the one domain chosen at the time, and it counts immediately for cards taken in the same level-up. Multiclasses recorded before that choice was stored give access to every domain of the new class, at the same half-level cap.

### Trading Rules

During a level-up the player can make one trade:
- Exactly one owned card is exchanged for one new card.
- The new card's level must be equal to or lower than the traded-out card's level.
- The new card must be from an accessible domain, within that domain's level cap, and not already owned or chosen elsewhere in the same level-up.
- The player can equip the new card; the total equipped count must not exceed 5 after all operations.

---

## Undo / Level-Down Mechanics

The system supports undoing level-ups via the `DELETE /api/dh/character-sheets/{id}/level-up` endpoint.

### How Undo Works

1. The system finds the newest advancement log entry whose `toLevel` is the character's current level.
2. If there is none, the undo is refused.
3. It deserializes the JSON snapshot stored in the log entry.
4. All changes from that level-up are reversed:
   - Character level is decremented.
   - Damage thresholds are restored from the snapshot.
   - Each advancement is reversed (e.g., HP decremented, traits unmarked and decremented, experience modifiers restored, gained cards removed).
   - If it was a tier transition: the created experience is deleted, proficiency is decremented, trait marked states are restored from the snapshot.
   - The domain card trade is reversed: traded-in cards are removed, traded-out cards are re-added with their previous equipped state, or in the vault if 5 cards are already equipped.
   - The new domain card from Step 4 is removed.
5. The advancement log entry is deleted, along with any older entries for the same level (left behind when a level was lowered by hand and gained again). An older entry stays if it is the record of a multiclass the character still has.
6. The character sheet is saved.

### Repeated Undo

The undo endpoint can be called multiple times in sequence to undo multiple level-ups:
- Example: Level 7 -> 6 -> 5 -> 4 (three successive calls)
- Each call reverses the newest log entry for the current level.
- The only constraint is that the current level must have a log entry (the character cannot be undone below their original starting level).

### What Gets Stored for Undo

Each level-up creates a `CharacterAdvancementLog` entry containing a JSON blob with:
- The advancements chosen (type and parameters)
- Tier achievement details (experience ID created, whether proficiency was incremented, whether traits were cleared, and the previous trait marked states)
- Previous damage thresholds
- The new domain card added and its equipped state
- Full trade details (which cards went out, which came in, and their equipped states)
- Previous values for all modified stats (proficiency, evasion, HP max, stress max, experience modifiers)

---

## API Endpoints

### GET /api/dh/character-sheets/{id}/level-up-options

Returns available advancement options for the character's next level-up.

**Authorization:** Any authenticated user (character owner or MODERATOR+).

**Response:** `LevelUpOptionsResponse`

```json
{
  "currentLevel": 5,
  "nextLevel": 6,
  "currentTier": 3,
  "nextTier": 3,
  "tierTransition": false,
  "availableAdvancements": [
    {
      "type": "BOOST_TRAITS",
      "description": "Gain +1 to two unmarked traits and mark them",
      "cost": 1,
      "limitPerTier": 3,
      "usedInTier": 0,
      "remaining": 5,
      "mutuallyExclusiveWith": [],
      "unavailableReason": null
    },
    {
      "type": "GAIN_HP",
      "description": "Gain one Hit Point slot",
      "cost": 1,
      "limitPerTier": 2,
      "usedInTier": 0,
      "remaining": 4,
      "mutuallyExclusiveWith": [],
      "unavailableReason": null
    },
    {
      "type": "GAIN_STRESS",
      "description": "Gain one Stress slot",
      "cost": 1,
      "limitPerTier": 2,
      "usedInTier": 0,
      "remaining": 3,
      "mutuallyExclusiveWith": [],
      "unavailableReason": null
    },
    {
      "type": "BOOST_EXPERIENCES",
      "description": "Gain +1 to two different Experiences",
      "cost": 1,
      "limitPerTier": 1,
      "usedInTier": 0,
      "remaining": 2,
      "mutuallyExclusiveWith": [],
      "unavailableReason": null
    },
    {
      "type": "GAIN_DOMAIN_CARD",
      "description": "Take an extra domain card",
      "cost": 1,
      "limitPerTier": 1,
      "usedInTier": 0,
      "remaining": 1,
      "mutuallyExclusiveWith": [],
      "unavailableReason": null
    },
    {
      "type": "BOOST_EVASION",
      "description": "Gain +1 to Evasion",
      "cost": 1,
      "limitPerTier": 1,
      "usedInTier": 0,
      "remaining": 1,
      "mutuallyExclusiveWith": [],
      "unavailableReason": null
    },
    {
      "type": "UPGRADE_SUBCLASS",
      "description": "Take the next card of your subclass",
      "cost": 1,
      "limitPerTier": 1,
      "usedInTier": 1,
      "remaining": 0,
      "mutuallyExclusiveWith": [
        "MULTICLASS"
      ],
      "unavailableReason": "All slots for this option are used"
    },
    {
      "type": "BOOST_PROFICIENCY",
      "description": "Gain +1 to Proficiency",
      "cost": 2,
      "limitPerTier": 1,
      "usedInTier": 0,
      "remaining": 1,
      "mutuallyExclusiveWith": [],
      "unavailableReason": null
    },
    {
      "type": "MULTICLASS",
      "description": "Add a second class and one of its domains",
      "cost": 2,
      "limitPerTier": 1,
      "usedInTier": 0,
      "remaining": 0,
      "mutuallyExclusiveWith": [
        "UPGRADE_SUBCLASS"
      ],
      "unavailableReason": "Upgrading your subclass used this option"
    }
  ],
  "domainCardLevelCap": 6,
  "gainDomainCardLevelCap": 6,
  "gainDomainCardLevelCaps": [6],
  "accessibleDomainIds": [
    1,
    3
  ],
  "domainAccess": [
    {
      "domainId": 1,
      "maxLevel": 6
    },
    {
      "domainId": 3,
      "maxLevel": 6
    }
  ],
  "equippedDomainCardCount": 4,
  "maxEquippedDomainCards": 5
}
```

### POST /api/dh/character-sheets/{id}/level-up

Performs a level-up with the given choices.

**Authorization:** Character owner or MODERATOR+.

**Request:** `LevelUpRequest`

```json
{
  "advancements": [
    {
      "type": "BOOST_TRAITS",
      "traits": ["AGILITY", "STRENGTH"]
    },
    {
      "type": "GAIN_HP"
    }
  ],
  "newExperienceDescription": "Defeated the Shadow King",
  "newDomainCardId": 15,
  "equipNewDomainCard": true,
  "unequipDomainCardId": 8,
  "trades": [
    {
      "tradeOutCardIds": [3],
      "tradeInCardIds": [12],
      "equipTradedInCardIds": []
    }
  ]
}
```

**Response:** `LevelUpResponse`

```json
{
  "characterSheet": { "id": 1, "level": 5, "proficiency": 2, "..." : "full CharacterSheetResponse" },
  "advancementLogId": 4,
  "appliedChanges": [
    "Tier transition: created experience 'Defeated the Shadow King' (+2), proficiency +1, cleared marked traits",
    "Applied BOOST_TRAITS: +1 AGILITY (marked), +1 STRENGTH (marked)",
    "Applied GAIN_HP: +1 hit point max (now 11)",
    "Damage thresholds: +1 major (now 4), +1 severe (now 7)",
    "Added domain card 15 (equipped)",
    "Trade: removed [3], added [12]"
  ]
}
```

**Request field reference:**

| Field | Type | Required | Notes |
|-------|------|----------|-------|
| `advancements` | AdvancementChoice[] | Yes | Must fill exactly 2 slots |
| `newExperienceDescription` | string | At tier transitions | Description for the tier achievement experience |
| `newDomainCardId` | long | Yes | Domain card to add in Step 4 |
| `equipNewDomainCard` | boolean | No | Default false |
| `unequipDomainCardId` | long | No | Unequip a card to make room |
| `trades` | DomainCardTradeRequest[] | No | At most 1 one-for-one trade |

### DELETE /api/dh/character-sheets/{id}/level-up

Undoes the most recent level-up.

**Authorization:** Character owner or MODERATOR+.

**Response:** `CharacterSheetResponse` (the character sheet after the undo)

Can be called repeatedly to undo multiple levels. Returns 400 if no level-up to the current level is recorded.
