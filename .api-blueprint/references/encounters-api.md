# Encounters API Reference

Base URL: `http://localhost:8080`

## Overview

Encounters represent groups of adversaries designed for combat scenarios in the Daggerheart TTRPG system. They track adversary compositions, Battle Point budget/spend for encounter balancing, tier levels, an optional environment (scene stat block), and support the official/public/custom content management pattern. Encounters support copying (for customization), soft deletion, and visibility filtering.

**Authentication:** All endpoints require a valid JWT token in an `AUTH_TOKEN` HttpOnly cookie.

**Access Control:**
- GET endpoints: All authenticated users (filtered by visibility -- official, public, or user's own)
- POST (create/copy): All authenticated users (creator is set to current user)
- Attaching an encounter to a campaign (`campaignId` on create or PUT): also requires being a GM of that campaign, or MODERATOR+
- Putting an adversary or environment in an encounter: only one the caller can view (official, public, their own, or MODERATOR+), otherwise `404`. What an encounter already holds stays usable in it: whoever can view the encounter can run and copy it with everything in it, and a PUT may send those IDs again
- PUT/DELETE: Creator OR MODERATOR+ for non-official; OWNER only for official encounters
- POST restore: ADMIN or OWNER only (`@PreAuthorize`)

**Note:** Covered by `EncounterServiceTest` (unit) and `EncounterControllerIntegrationTest` (integration).

**Running a saved encounter** (live per-adversary HP/Stress tracking during a fight) is a separate resource -- see `encounter-runs-api.md`.

---

## Endpoints

### GET /api/dh/encounters

Retrieves a paginated list of encounters. Returns encounters that are official, public, or created by the authenticated user.

**Authorization:** Any authenticated user

**Query Parameters:**

| Parameter       | Type    | Default | Description                                           |
|----------------|---------|---------|-------------------------------------------------------|
| page           | int     | 0       | Zero-based page number                                |
| size           | int     | 20      | Items per page (max: 100)                             |
| includeDeleted | boolean | false   | Include soft-deleted encounters (MODERATOR+ only; see [Content Gating](#content-gating)) |
| creatorId      | Long    | -       | Filter by creator. Narrows within the usual official/public/own visibility rules -- it never widens them: filtering to another user's ID returns only that user's official or public encounters, not their private ones |
| campaignId     | Long    | -       | Filter by campaign ID                                 |
| tier           | Integer | -       | Filter by tier (1-4)                                  |
| isOfficial     | Boolean | -       | Filter by official status                             |
| name           | String  | -       | Filter by name (partial match, case-insensitive)      |
| expand         | string  | -       | Comma-separated relationships to expand               |

**Expand Options:** `creator`, `campaign`, `environment`, `originalEncounter`, `adversaryDetails`

**Response:** `200 OK`

```json
{
  "content": [
    {
      "id": 1,
      "name": "Goblin Ambush",
      "description": "A group of goblins attacks the party on the forest road",
      "tier": 1,
      "isOfficial": false,
      "isPublic": true,
      "campaignId": null,
      "environmentId": null,
      "originalEncounterId": null,
      "creatorId": 1,
      "adversaries": [
        {
          "id": 1,
          "adversaryId": 5,
          "displayOrder": 0
        },
        {
          "id": 2,
          "adversaryId": 5,
          "displayOrder": 1
        },
        {
          "id": 3,
          "adversaryId": 7,
          "label": "Archer A",
          "displayOrder": 2
        }
      ],
      "partySize": 4,
      "adjustmentEasier": false,
      "adjustmentTwoPlusSolos": false,
      "adjustmentBonusDamage": false,
      "adjustmentLowerTier": false,
      "adjustmentNoElites": false,
      "adjustmentHarder": false,
      "suggestedBattlePoints": 14,
      "spentBattlePoints": 12,
      "lowestTier": 1,
      "highestTier": 1,
      "adversaryTypeCounts": {"BRUISER": 1, "SKULK": 2},
      "createdAt": "2026-03-13T10:00:00",
      "lastModifiedAt": "2026-03-13T10:00:00"
    }
  ],
  "totalElements": 1,
  "totalPages": 1,
  "currentPage": 0,
  "pageSize": 20
}
```

**With `?expand=creator,adversaryDetails`:**

```json
{
  "content": [
    {
      "id": 1,
      "name": "Goblin Ambush",
      "creatorId": 1,
      "creator": {
        "id": 1,
        "username": "player1",
        ...
      },
      "adversaries": [
        {
          "id": 1,
          "adversaryId": 5,
          "adversary": {
            "id": 5,
            "name": "Goblin Scout",
            ...
          }
        }
      ],
      ...
    }
  ],
  ...
}
```

**Error Responses:**
- `401 Unauthorized` -- Missing or invalid JWT token

---

### GET /api/dh/encounters/{id}

Retrieves a single encounter by ID. Access is restricted to official, public, or user's own encounters.

**Authorization:** Any authenticated user

**Path Parameters:**

| Parameter | Type | Description        |
|-----------|------|--------------------|
| id        | Long | The encounter ID   |

**Query Parameters:**

| Parameter | Type   | Description                              |
|-----------|--------|------------------------------------------|
| expand    | string | Comma-separated relationships to expand  |

**Expand Options:** `creator`, `campaign`, `environment`, `originalEncounter`, `adversaryDetails`

**Response:** `200 OK`

```json
{
  "id": 1,
  "name": "Goblin Ambush",
  "description": "A group of goblins attacks the party on the forest road",
  "tier": 1,
  "isOfficial": false,
  "isPublic": true,
  "campaignId": null,
  "environmentId": null,
  "originalEncounterId": null,
  "creatorId": 1,
  "adversaries": [
    {
      "id": 1,
      "adversaryId": 5,
      "displayOrder": 0
    }
  ],
  "partySize": 4,
  "adjustmentEasier": false,
  "adjustmentTwoPlusSolos": false,
  "adjustmentBonusDamage": false,
  "adjustmentLowerTier": false,
  "adjustmentNoElites": false,
  "adjustmentHarder": false,
  "suggestedBattlePoints": 14,
  "spentBattlePoints": 4,
  "lowestTier": 1,
  "highestTier": 1,
  "adversaryTypeCounts": {"BRUISER": 1},
  "createdAt": "2026-03-13T10:00:00",
  "lastModifiedAt": "2026-03-13T10:00:00"
}
```

**With `?expand=environment` and a retiered instance:**

```json
{
  "id": 1,
  "environmentId": 9,
  "environment": {
    "id": 9,
    "name": "Collapsing Bridge",
    "tier": 1,
    "environmentType": "TRAVERSAL",
    "featureIds": [12, 13],
    ...
  },
  "adversaries": [
    {
      "id": 1,
      "adversaryId": 5,
      "label": "Elite Bandit",
      "tierOverride": 3,
      "retieredStatistics": {
        "tier": 3,
        "attackModifier": 3,
        "difficulty": 17,
        "majorThreshold": 20,
        "severeThreshold": 32,
        "damageDiceRange": "3d8+3 - 3d12+5"
      },
      "displayOrder": 0
    }
  ]
}
```

**Error Responses:**
- `401 Unauthorized` -- Missing or invalid JWT token
- `404 Not Found` -- Encounter does not exist or user cannot access it

---

### POST /api/dh/encounters

Creates a new encounter. The authenticated user becomes the creator.

**Authorization:** Any authenticated user

**Request Body:**

```json
{
  "name": "Goblin Ambush",
  "description": "A group of goblins attacks the party on the forest road",
  "tier": 1,
  "campaignId": null,
  "environmentId": null,
  "isPublic": false,
  "partySize": 4,
  "adjustmentHarder": true,
  "adversaries": [
    {"adversaryId": 5, "label": "Archer A"},
    {"adversaryId": 5, "label": "Archer B"},
    {"adversaryId": 7, "tierOverride": 3}
  ]
}
```

**Field Validation:**

| Field                    | Type                    | Required | Default | Constraints                                     |
|--------------------------|-------------------------|----------|---------|--------------------------------------------------|
| name                     | String                  | Yes      | -       | Not blank, max 200 characters                    |
| description              | String                  | No       | -       | -                                                 |
| tier                     | Integer                 | No       | -       | 1-4 (null if multi-tier)                         |
| campaignId               | Long                    | No       | -       | Must reference existing campaign. The caller must be a GM of it (or MODERATOR+) |
| environmentId            | Long                    | No       | -       | Must reference existing environment              |
| isPublic                 | Boolean                 | No       | false   | -                                                 |
| srd                      | Boolean                 | No       | -       | SRD-licensed content flag; silently coerced to false for non-ADMIN callers. Currently inert -- see [Content Gating](#content-gating) |
| partySize                | Integer                 | No       | -       | 1-12; manually entered, never derived from a campaign roster |
| adjustmentEasier         | Boolean                 | No       | false   | -1 Battle Point                                   |
| adjustmentBonusDamage    | Boolean                 | No       | false   | -2 Battle Points                                  |
| adjustmentLowerTier      | Boolean                 | No       | false   | +1 Battle Point                                   |
| adjustmentHarder         | Boolean                 | No       | false   | +2 Battle Points                                  |
| adversaries              | List\<AdversaryEntry\>  | No       | -       | Preferred over `adversaryIds` (see below)         |
| adversaryIds             | List\<Long\>            | No       | -       | **Deprecated** -- see below                       |

**AdversaryEntry fields:**

| Field        | Type    | Required | Constraints                        |
|--------------|---------|----------|-------------------------------------|
| adversaryId  | Long    | Yes      | Must reference existing adversary   |
| label        | String  | No       | Max 100 characters, e.g. "Archer A" |
| tierOverride | Integer | No       | 1-4; retiers this instance          |

`adjustmentTwoPlusSolos` and `adjustmentNoElites` are not request fields: the server works them out from the roster (see [Battle Points](#battle-points)). A client that still sends them gets no error and the values are ignored.

**Note on `adversaries` vs. `adversaryIds`:** Each entry represents a single adversary instance; to include 2 Goblin Scouts (adversary ID 5), add two entries with `adversaryId: 5`. `adversaries` is preferred -- it also carries a per-instance GM `label` and `tierOverride`. The bare `adversaryIds` list (`[5, 5, 7]`) is kept **only** for backward compatibility with existing clients; if both fields are provided, `adversaries` wins and `adversaryIds` is ignored. Instances get a `displayOrder` assigned in list order starting at 0.

**Response:** `201 Created`

```json
{
  "id": 1,
  "name": "Goblin Ambush",
  "description": "A group of goblins attacks the party on the forest road",
  "tier": 1,
  "isOfficial": false,
  "isPublic": false,
  "creatorId": 1,
  "adversaries": [
    {"id": 1, "adversaryId": 5, "label": "Archer A", "displayOrder": 0},
    {"id": 2, "adversaryId": 5, "label": "Archer B", "displayOrder": 1},
    {"id": 3, "adversaryId": 7, "tierOverride": 3, "retieredStatistics": {
      "tier": 3, "attackModifier": 3, "difficulty": 17,
      "majorThreshold": 20, "severeThreshold": 32, "damageDiceRange": "3d8+3 - 3d12+5"
    }, "displayOrder": 2}
  ],
  "partySize": 4,
  "adjustmentHarder": true,
  "suggestedBattlePoints": 16,
  "spentBattlePoints": 6,
  "lowestTier": 1,
  "highestTier": 3,
  "adversaryTypeCounts": {"SKULK": 2, "STANDARD": 1},
  "createdAt": "2026-03-13T10:00:00",
  "lastModifiedAt": "2026-03-13T10:00:00"
}
```

**Error Responses:**
- `400 Bad Request` -- Missing name, invalid tier, partySize outside 1-12, or a `null` in `adversaries`
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- Caller is not a GM of the campaign
- `404 Not Found` -- Referenced campaign, environment, or adversary does not exist, or the caller cannot view the environment or adversary

---

### POST /api/dh/encounters/{id}/copy

Creates a copy of an existing encounter for the authenticated user. The copy is private by default and linked to the original via `originalEncounterId`.

**Authorization:** Any authenticated user

**Path Parameters:**

| Parameter | Type | Description                    |
|-----------|------|--------------------------------|
| id        | Long | ID of the encounter to copy    |

**Response:** `201 Created` -- New encounter with `originalEncounterId` set to the source.

```json
{
  "id": 2,
  "name": "Goblin Ambush",
  "originalEncounterId": 1,
  "isOfficial": false,
  "isPublic": false,
  "creatorId": 2,
  ...
}
```

**Error Responses:**
- `401 Unauthorized` -- Missing or invalid JWT token
- `404 Not Found` -- Source encounter does not exist or user cannot access it

---

### PUT /api/dh/encounters/{id}

Updates an existing encounter. Supports partial updates.

**Authorization:**
- Official encounters: OWNER role only
- Non-official encounters: Creator OR MODERATOR+ role

**Path Parameters:**

| Parameter | Type | Description        |
|-----------|------|--------------------|
| id        | Long | The encounter ID   |

**Request Body (all fields optional):**

```json
{
  "name": "Updated Goblin Ambush",
  "description": "More goblins join the fray",
  "tier": 2,
  "campaignId": 1,
  "environmentId": 9,
  "isPublic": true,
  "partySize": 5,
  "adjustmentHarder": true,
  "adversaries": [
    {"adversaryId": 5, "label": "Archer A"},
    {"adversaryId": 5, "label": "Archer B"},
    {"adversaryId": 7},
    {"adversaryId": 7},
    {"adversaryId": 8, "tierOverride": 2}
  ]
}
```

As on create, `adjustmentTwoPlusSolos` and `adjustmentNoElites` are ignored if sent.

**Note on `adversaries` / `adversaryIds`:** If either is provided, it completely replaces the existing adversary list (same preference rule as create: `adversaries` wins if both are sent). The deprecated bare `adversaryIds` list still works for backward compatibility.

**Field Validation:**

| Field                    | Type                    | Constraints                                      |
|--------------------------|-------------------------|---------------------------------------------------|
| name                     | String                  | Max 200 characters                                |
| description              | String                  | -                                                  |
| tier                     | Integer                 | 1-4                                                |
| campaignId               | Long                    | Valid campaign ID or null. The caller must be a GM of it (or MODERATOR+). Null or omitted leaves it unchanged |
| environmentId            | Long                    | Valid environment ID or null. Null or omitted leaves it unchanged |
| clearCampaign            | Boolean                 | `true` removes the campaign; wins over `campaignId` |
| clearEnvironment         | Boolean                 | `true` removes the environment; wins over `environmentId` |
| isPublic                 | Boolean                 | -                                                  |
| partySize                | Integer                 | 1-12                                               |
| adjustmentEasier         | Boolean                 | -1 Battle Point when true                          |
| adjustmentBonusDamage    | Boolean                 | -2 Battle Points when true                         |
| adjustmentLowerTier      | Boolean                 | +1 Battle Point when true                          |
| adjustmentHarder         | Boolean                 | +2 Battle Points when true                         |
| adversaries              | List\<AdversaryEntry\>  | Replaces all if provided; see AdversaryEntry above |
| adversaryIds             | List\<Long\>            | **Deprecated**; replaces all if provided           |

**Response:** `200 OK` -- Updated `EncounterResponse`, with the new [`lastModifiedAt`](#lastmodifiedat) if the save changed something

**Error Responses:**
- `400 Bad Request` -- Invalid tier or partySize, or a `null` in `adversaries`
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- Insufficient permissions, or not a GM of the campaign being set
- `404 Not Found` -- Encounter with given ID does not exist

---

### DELETE /api/dh/encounters/{id}

Soft deletes an encounter (sets `deletedAt` timestamp). Also **hard-deletes any of the
encounter's `ACTIVE` runs** (see `encounter-runs-api.md`) in the same transaction, so a live fight
can't keep being playable against an encounter that no longer appears anywhere in the UI.
`COMPLETED` runs are left alone -- they're historical record, not resumable state. This is a
hard delete of the runs, not a soft one: restoring the encounter later (`POST .../restore`)
does not bring the discarded runs back.

**Authorization:**
- Official encounters: OWNER role only
- Non-official encounters: Creator OR MODERATOR+ role

**Response:** `204 No Content`

**Error Responses:**
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- Insufficient permissions
- `404 Not Found` -- Encounter with given ID does not exist

---

### POST /api/dh/encounters/{id}/restore

Restores a soft-deleted encounter.

**Note:** Restoring does **not** bring back any `ACTIVE` runs that existed at deletion time -- deleting an encounter hard-deletes its `ACTIVE` runs (see `DELETE /api/dh/encounters/{id}` below), and hard deletes are not reversible. The encounter itself comes back; any live fight in progress against it does not.

**Authorization:** ADMIN or OWNER role required (`@PreAuthorize`)

**Response:** `200 OK` -- Restored `EncounterResponse`

**Error Responses:**
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- User does not have ADMIN or OWNER role
- `404 Not Found` -- Encounter with given ID does not exist

---

### POST /api/dh/encounters/{id}/adversaries

Adds a single adversary instance to an encounter.

**Authorization:** Same as PUT (creator or MODERATOR+ for non-official; OWNER for official)

**Path Parameters:**

| Parameter | Type | Description        |
|-----------|------|--------------------|
| id        | Long | The encounter ID   |

**Query Parameters:**

| Parameter   | Type | Required | Description            |
|-------------|------|----------|------------------------|
| adversaryId | Long | Yes      | The adversary ID to add|

**Response:** `200 OK` -- Updated `EncounterResponse` with the new adversary included

**Error Responses:**
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- Insufficient permissions
- `404 Not Found` -- Encounter or adversary does not exist, or the caller cannot view the adversary

---

### DELETE /api/dh/encounters/{id}/adversaries/{encounterAdversaryId}

Removes a specific adversary instance from an encounter.

**Authorization:** Same as PUT (creator or MODERATOR+ for non-official; OWNER for official)

**Path Parameters:**

| Parameter            | Type | Description                              |
|----------------------|------|------------------------------------------|
| id                   | Long | The encounter ID                         |
| encounterAdversaryId | Long | The encounter adversary instance ID      |

**Response:** `204 No Content`

**Error Responses:**
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- Insufficient permissions
- `404 Not Found` -- Encounter or encounter adversary does not exist

---

## Response DTOs

### EncounterResponse

```json
{
  "id": 1,
  "name": "Goblin Ambush",
  "description": "A group of goblins attacks the party",
  "tier": 1,
  "isOfficial": false,
  "isPublic": true,
  "campaignId": null,
  "campaign": null,
  "environmentId": null,
  "environment": null,
  "originalEncounterId": null,
  "originalEncounter": null,
  "creatorId": 1,
  "creator": null,
  "adversaries": [
    {
      "id": 1,
      "adversaryId": 5,
      "adversary": null,
      "label": null,
      "tierOverride": null,
      "retieredStatistics": null,
      "displayOrder": 0
    }
  ],
  "partySize": null,
  "adjustmentEasier": false,
  "adjustmentTwoPlusSolos": false,
  "adjustmentBonusDamage": false,
  "adjustmentLowerTier": false,
  "adjustmentNoElites": false,
  "adjustmentHarder": false,
  "suggestedBattlePoints": 2,
  "spentBattlePoints": 2,
  "lowestTier": 1,
  "highestTier": 1,
  "adversaryTypeCounts": {"STANDARD": 1},
  "createdAt": "2026-03-13T10:00:00",
  "lastModifiedAt": "2026-03-13T10:00:00",
  "deletedAt": null
}
```

`null` fields are omitted from JSON output (`@JsonInclude(NON_NULL)`). `suggestedBattlePoints` and `spentBattlePoints` are always present -- see [Battle Points](#battle-points) below.

### lastModifiedAt

When the encounter was last changed. It moves when a save changes one of the encounter's own fields (including which campaign and environment it has), and when its adversaries change: one added or removed, a different order, label or `tierOverride`. A save that changes nothing leaves it, and leaves the adversary instances their IDs.

Fights never move it: starting, playing, restarting or ending one. Nor does an edit of an adversary or environment the encounter uses.

A fight takes its adversaries from the encounter when it starts or is reset, so a `lastModifiedAt` later than the run's `startedAt` means the encounter has changed since.

---

### EncounterAdversaryResponse (nested)

| Field              | Type                        | Description                                                     |
|--------------------|-----------------------------|-------------------------------------------------------------------|
| id                 | Long                        | Encounter adversary instance ID                                   |
| adversaryId        | Long                        | The adversary ID (always included)                                |
| adversary          | AdversaryResponse           | Full adversary object (only with `?expand=adversaryDetails`)      |
| label              | String                      | GM nickname for this instance, e.g. "Archer A" (null if unset)    |
| tierOverride       | Integer                     | Retier target 1-4 (null if not retiered)                          |
| retieredStatistics | RetieredStatisticsResponse  | Derived stats for the effective tier (only present when `tierOverride` is set) |
| displayOrder       | Integer                     | Display order within the encounter's adversary list               |

### RetieredStatisticsResponse (nested)

Computed on read from the static retier table (`ImprovisedTierStatistics`) -- never stored, so it can never drift from the book. Only present on an `EncounterAdversaryResponse` whose `tierOverride` is set.

| Field           | Type    | Description                                                       |
|-----------------|---------|---------------------------------------------------------------------|
| tier            | Integer | The effective tier (equal to `tierOverride`)                       |
| attackModifier  | Integer | Attack modifier for this tier                                      |
| difficulty      | Integer | Difficulty for this tier                                           |
| majorThreshold  | Integer | Major damage threshold for this tier                               |
| severeThreshold | Integer | Severe damage threshold for this tier                              |
| damageDiceRange | String  | Printed damage dice range as display text, e.g. `"3d8+3 - 3d12+5"` (the book prints a range, not a single roll) |

---

## Database Schema

**Table:** `encounters`

| Column                     | Type         | Nullable | Notes                                  |
|-----------------------------|--------------|----------|-----------------------------------------|
| id                          | BIGSERIAL    | No       | Primary key                             |
| name                        | VARCHAR(200) | No       |                                          |
| description                 | TEXT         | Yes      |                                          |
| tier                        | INTEGER      | Yes      | 1-4, null for multi-tier                |
| is_official                 | BOOLEAN      | No       | Default false; always false for encounters created through this API (see [Content Gating](#content-gating)) |
| srd                         | BOOLEAN      | No       | Default false; SRD-licensed content flag, see [Content Gating](#content-gating) |
| is_public                   | BOOLEAN      | No       | Default false                           |
| original_encounter_id       | BIGINT       | Yes      | FK to encounters (SET NULL on delete)   |
| creator_id                  | BIGINT       | No       | FK to users (CASCADE)                   |
| campaign_id                 | BIGINT       | Yes      | FK to campaigns (SET NULL on delete)    |
| environment_id              | BIGINT       | Yes      | FK to environments (SET NULL on delete) |
| party_size                  | INTEGER      | Yes      | 1-12; manually entered, drives Battle Point math |
| adjustment_easier           | BOOLEAN      | No       | Default false; -1 Battle Point          |
| adjustment_two_plus_solos   | BOOLEAN      | No       | Unused, default false (see below)       |
| adjustment_bonus_damage     | BOOLEAN      | No       | Default false; -2 Battle Points         |
| adjustment_lower_tier       | BOOLEAN      | No       | Default false; +1 Battle Point          |
| adjustment_no_elites        | BOOLEAN      | No       | Unused, default false (see below)       |
| adjustment_harder           | BOOLEAN      | No       | Default false; +2 Battle Points         |
| deleted_at                  | TIMESTAMP    | Yes      | Null = active                           |
| created_at                  | TIMESTAMP    | No       | Auto-set                                |
| last_modified_at            | TIMESTAMP    | No       | Auto-set                                |

`adjustment_two_plus_solos` and `adjustment_no_elites` stay for now because the previous version still writes them, so they go in a later release.

**Check Constraints:**
- `check_encounter_tier_valid` -- tier IS NULL OR (tier >= 1 AND tier <= 4)
- `check_encounter_party_size_valid` -- party_size IS NULL OR (party_size >= 1 AND party_size <= 12)

**Table:** `encounter_adversaries`

| Column           | Type          | Nullable | Notes                                       |
|------------------|---------------|----------|-----------------------------------------------|
| id               | BIGSERIAL     | No       | Primary key                                   |
| encounter_id     | BIGINT        | No       | FK to encounters (CASCADE)                    |
| adversary_id     | BIGINT        | No       | FK to adversaries (CASCADE)                   |
| label            | VARCHAR(100)  | Yes      | GM nickname for this instance                 |
| tier_override    | INTEGER       | Yes      | 1-4; retier target for this instance          |
| display_order    | INTEGER       | No       | Default 0                                     |
| created_at       | TIMESTAMP     | No       | Auto-set                                      |
| last_modified_at | TIMESTAMP     | No       | Auto-set                                      |

**Check Constraint:** `check_encounter_adversary_tier_override_valid` -- tier_override IS NULL OR (tier_override >= 1 AND tier_override <= 4)

**Note:** The original unique constraint on `(encounter_id, adversary_id)` was removed in migration `V20260130225724303` to allow multiple instances of the same adversary in one encounter -- one row per instance is deliberate, since per-instance label/retier/display-order (and eventually per-instance run state) all need a row of their own.

---

## Battle Points

These values are calculated server-side and returned read-only:

- **`suggestedBattlePoints`** -- the budget: `(3 * partySize) + 2`, plus the adjustments below. A null or unset `partySize` is treated as 0.
- **`spentBattlePoints`** -- what the encounter's adversary instances actually cost. Every non-Minion instance costs its `adversaryType`'s fixed Battle Point value (1 for Social/Support, 2 for Horde/Ranged/Skulk/Standard, 3 for Leader, 4 for Bruiser, 5 for Solo). **Minions are billed per group**, not individually: `ceil(minionCount / partySize)`, so a party of 4 facing 8 Minions spends 2 points, not 8. A null or non-positive `partySize` is treated as 1 for this grouping, so it never divides by zero.

| Adjustment               | Points | Decided by |
|--------------------------|--------|------------|
| adjustmentEasier         | -1     | The GM (request field) |
| adjustmentTwoPlusSolos   | -2     | The roster: two or more Solo instances |
| adjustmentBonusDamage    | -2     | The GM (request field) |
| adjustmentLowerTier      | +1     | The GM (request field) |
| adjustmentNoElites       | +1     | The roster: at least one adversary, and no Bruiser, Horde, Leader or Solo |
| adjustmentHarder         | +2     | The GM (request field) |

The two roster adjustments are worked out each time an encounter is read, and the response says what applies. A value sent in a request is ignored, even when it disagrees with the roster. This also applies to encounters saved before the server did this: when opened again they show the corrected flags and budget, which may differ from what was shown when they were saved. Nothing needs to be saved again.

### Roster summary

- **`lowestTier`, `highestTier`** -- the range of adversary tiers, using `tierOverride` where set. Omitted when there is nothing to count. The environment is not counted.
- **`adversaryTypeCounts`** -- instances per `adversaryType`, for example `{"LEADER": 1, "MINION": 4}`. `{}` for an empty roster. Types with none are absent.

Restricted adversaries (see [Content Gating](#content-gating)) are left out of the roster summary. They still count towards the Battle Points.

All of the rules are in `BattlePointCalculator` (mirrored in the frontend for instant feedback, but the server value always wins on save).

---

## Content Gating

Encounters are user-authored GM tools that *embed* official adversaries and an environment,
which is a different shape from the other four GM content types:

- **The encounter row itself** is only gated when it is both `isOfficial: true` and `srd: false`
  -- never for a user's own custom encounter, since `isOfficial` is always `false` for encounters
  created through `POST /api/dh/encounters` (there is no `isOfficial` field on
  `CreateEncounterRequest`/`UpdateEncounterRequest`, unlike the other four types). A gated
  encounter returns as a redacted stub: `id`, `expansionName` (always `null` for Encounter, which
  has no `Expansion` relation of its own), and `restricted: true`. The optional `srd` field on
  create/update exists for schema completeness and is currently inert in practice, since no
  encounter created through this API can be `isOfficial: true`.
- **Embedded adversaries** (`?expand=adversaryDetails`) and the **embedded environment**
  (`?expand=environment`) redact independently of the encounter row: a restricted adversary
  instance's `adversary` field becomes a stub (`id`, `expansionName`, `restricted: true`), and a
  restricted `environment` becomes the same shape, while everything else about the encounter
  (including its other, non-restricted adversary instances) stays fully visible. This means a
  user's own encounter is never hidden or blanked out wholesale just because it references a
  paid-expansion adversary or environment they can't otherwise browse -- only that one reference
  redacts.
- **`includeDeleted=true` now requires MODERATOR+** and is coerced to `false` below that role.
  The admin listing this unlocks (`findAllWithFilters`) bypasses SRD filtering entirely.

---

## Test Examples

### Create Encounter
```bash
curl -X POST http://localhost:8080/api/dh/encounters \
  -H "Content-Type: application/json" \
  --cookie "AUTH_TOKEN=<jwt>" \
  -d '{
    "name": "Goblin Ambush",
    "description": "A group of goblins attacks the party on the forest road",
    "tier": 1,
    "isPublic": false,
    "partySize": 4,
    "adversaries": [
      {"adversaryId": 5, "label": "Archer A"},
      {"adversaryId": 5, "label": "Archer B"},
      {"adversaryId": 7}
    ]
  }'
```

### Copy Encounter
```bash
curl -X POST http://localhost:8080/api/dh/encounters/1/copy \
  --cookie "AUTH_TOKEN=<jwt>"
```

### Get Encounters with Filters
```bash
curl "http://localhost:8080/api/dh/encounters?tier=1&isOfficial=true&name=goblin" \
  --cookie "AUTH_TOKEN=<jwt>"
```

### Get Encounter with All Expansions
```bash
curl "http://localhost:8080/api/dh/encounters/1?expand=creator,campaign,environment,adversaryDetails" \
  --cookie "AUTH_TOKEN=<jwt>"
```

### Update Encounter
```bash
curl -X PUT http://localhost:8080/api/dh/encounters/1 \
  -H "Content-Type: application/json" \
  --cookie "AUTH_TOKEN=<creator_jwt>" \
  -d '{
    "name": "Updated Goblin Ambush",
    "tier": 2,
    "isPublic": true,
    "partySize": 4,
    "adjustmentHarder": true,
    "adversaries": [
      {"adversaryId": 5, "label": "Archer A"},
      {"adversaryId": 5, "label": "Archer B"},
      {"adversaryId": 7},
      {"adversaryId": 7},
      {"adversaryId": 8, "tierOverride": 2}
    ]
  }'
```

### Add Adversary to Encounter
```bash
curl -X POST "http://localhost:8080/api/dh/encounters/1/adversaries?adversaryId=9" \
  --cookie "AUTH_TOKEN=<creator_jwt>"
```

### Remove Adversary Instance from Encounter
```bash
curl -X DELETE http://localhost:8080/api/dh/encounters/1/adversaries/3 \
  --cookie "AUTH_TOKEN=<creator_jwt>"
```

### Delete Encounter (soft delete)
```bash
curl -X DELETE http://localhost:8080/api/dh/encounters/1 \
  --cookie "AUTH_TOKEN=<creator_jwt>"
```

### Restore Encounter
```bash
curl -X POST http://localhost:8080/api/dh/encounters/1/restore \
  --cookie "AUTH_TOKEN=<admin_jwt>"
```
