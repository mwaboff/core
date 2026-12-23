# Character Sheets API

Base path: `/api/dh/character-sheets`
Authentication: JWT via `AUTH_TOKEN` HttpOnly cookie (all endpoints require authentication)

---

## Endpoints

### List All Character Sheets

```
GET /api/dh/character-sheets
```

**Authorization:** All authenticated users. Regular users are automatically scoped to only see their own character sheets (the `ownerId` parameter is forced to the current user's ID). MODERATOR, ADMIN, and OWNER roles can view all character sheets and filter by any owner.

**Query Parameters:**

| Parameter  | Type    | Required | Default | Description                                      |
|------------|---------|----------|---------|--------------------------------------------------|
| `page`     | integer | No       | `0`     | Zero-based page number                           |
| `size`     | integer | No       | `20`    | Items per page (max: 100, clamped server-side)   |
| `ownerId`  | long    | No       | --      | Filter by owner user ID                          |
| `name`     | string  | No       | --      | Filter by name (case-insensitive partial match)  |
| `minLevel` | integer | No       | --      | Filter by minimum character level (inclusive)     |
| `maxLevel` | integer | No       | --      | Filter by maximum character level (inclusive)     |
| `expand`   | string  | No       | --      | Comma-separated list of relationships to expand   |

**Response:** `200 OK` with `PagedResponse<CharacterSheetResponse>`

**Example Request:**

```bash
curl -b "AUTH_TOKEN=<token>" \
  "http://localhost:8080/api/dh/character-sheets?page=0&size=2&name=Ara&minLevel=4&maxLevel=6&expand=owner"
```

**Example Response:**

```json
{
  "content": [
    {
      "id": 1,
      "name": "Aragorn",
      "pronouns": "he/him",
      "level": 5,
      "proficiency": 2,
      "evasion": 10,
      "armorMax": 5,
      "armorMarked": 0,
      "majorDamageThreshold": 3,
      "severeDamageThreshold": 6,
      "agilityModifier": 0,
      "agilityMarked": false,
      "strengthModifier": 0,
      "strengthMarked": false,
      "finesseModifier": 0,
      "finesseMarked": false,
      "instinctModifier": 0,
      "instinctMarked": false,
      "presenceModifier": 0,
      "presenceMarked": false,
      "knowledgeModifier": 0,
      "knowledgeMarked": false,
      "hitPointMax": 10,
      "hitPointMarked": 0,
      "stressMax": 6,
      "stressMarked": 0,
      "hopeMax": 3,
      "hopeMarked": 0,
      "gold": 50,
      "ownerId": 1,
      "ownerName": "player1",
      "owner": {
        "id": 1,
        "username": "player1",
        "role": "USER",
        "email": "player1@example.com"
      },
      "communityCardIds": [],
      "ancestryCardIds": [],
      "subclassCardIds": [],
      "domainCardIds": [],
      "equippedDomainCardIds": [],
      "vaultDomainCardIds": [],
      "inventoryWeapons": [],
      "inventoryArmors": [],
      "inventoryItems": [],
      "experienceIds": [],
      "createdAt": "2026-03-13T12:00:00",
      "lastModifiedAt": "2026-03-13T12:00:00"
    }
  ],
  "totalElements": 1,
  "totalPages": 1,
  "currentPage": 0,
  "pageSize": 2
}
```

---

### Get Character Sheet by ID

```
GET /api/dh/character-sheets/{id}
```

**Authorization:** Any authenticated user.

**Path Parameters:**

| Parameter | Type | Required | Description          |
|-----------|------|----------|----------------------|
| `id`      | long | Yes      | Character sheet ID   |

**Query Parameters:**

| Parameter | Type   | Required | Description                                     |
|-----------|--------|----------|-------------------------------------------------|
| `expand`  | string | No       | Comma-separated list of relationships to expand  |

**Response:** `200 OK` with `CharacterSheetResponse`

**Example Request:**

```bash
curl -b "AUTH_TOKEN=<token>" \
  "http://localhost:8080/api/dh/character-sheets/1?expand=owner,experiences"
```

**Example Response (with expand=owner,experiences):**

```json
{
  "id": 1,
  "name": "Aragorn",
  "pronouns": "he/him",
  "level": 5,
  "proficiency": 2,
  "evasion": 10,
  "armorMax": 5,
  "armorMarked": 0,
  "majorDamageThreshold": 3,
  "severeDamageThreshold": 6,
  "agilityModifier": 0,
  "agilityMarked": false,
  "strengthModifier": 0,
  "strengthMarked": false,
  "finesseModifier": 0,
  "finesseMarked": false,
  "instinctModifier": 0,
  "instinctMarked": false,
  "presenceModifier": 0,
  "presenceMarked": false,
  "knowledgeModifier": 0,
  "knowledgeMarked": false,
  "hitPointMax": 10,
  "hitPointMarked": 0,
  "stressMax": 6,
  "stressMarked": 0,
  "hopeMax": 3,
  "hopeMarked": 0,
  "gold": 50,
  "ownerId": 1,
  "ownerName": "player1",
  "owner": {
    "id": 1,
    "username": "player1",
    "role": "USER",
    "email": "player1@example.com",
    "avatarUrl": null,
    "timezone": null,
    "createdAt": "2026-03-13T12:00:00",
    "lastModifiedAt": "2026-03-13T12:00:00"
  },
  "communityCardIds": [],
  "ancestryCardIds": [],
  "subclassCardIds": [],
  "domainCardIds": [],
  "equippedDomainCardIds": [],
  "vaultDomainCardIds": [],
  "inventoryWeapons": [],
  "inventoryArmors": [],
  "inventoryItems": [],
  "experienceIds": [10],
  "experiences": [
    {
      "id": 10,
      "characterSheetId": 1,
      "createdById": 1,
      "description": "Survived dragon attack",
      "modifier": 2,
      "createdAt": "2026-03-13T12:30:00",
      "lastModifiedAt": "2026-03-13T12:30:00"
    }
  ],
  "createdAt": "2026-03-13T12:00:00",
  "lastModifiedAt": "2026-03-13T12:00:00"
}
```

---

### Create Character Sheet

```
POST /api/dh/character-sheets
```

**Authorization:** Any authenticated user. The authenticated user becomes the owner.

**Request Body:** `CreateCharacterSheetRequest` (JSON)

**Response:** `201 Created` with `CharacterSheetResponse`

**Example Request:**

```bash
curl -X POST -b "AUTH_TOKEN=<token>" \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Strider",
    "pronouns": "he/him",
    "level": 3,
    "evasion": 10,
    "armorMax": 5,
    "armorMarked": 0,
    "majorDamageThreshold": 3,
    "severeDamageThreshold": 6,
    "agilityModifier": 2,
    "agilityMarked": false,
    "strengthModifier": 3,
    "strengthMarked": false,
    "finesseModifier": 1,
    "finesseMarked": false,
    "instinctModifier": 2,
    "instinctMarked": false,
    "presenceModifier": 2,
    "presenceMarked": false,
    "knowledgeModifier": 0,
    "knowledgeMarked": false,
    "hitPointMax": 10,
    "hitPointMarked": 0,
    "stressMax": 6,
    "stressMarked": 0,
    "hopeMax": 3,
    "hopeMarked": 0,
    "gold": 50,
    "communityCardIds": [1],
    "ancestryCardIds": [2],
    "subclassCardIds": [3, 4],
    "equippedDomainCardIds": [8],
    "vaultDomainCardIds": [9],
    "inventoryWeapons": [
      {"weaponId": 5, "equipped": true, "slot": "PRIMARY"}
    ],
    "inventoryArmors": [
      {"armorId": 6, "equipped": true}
    ],
    "inventoryItems": [
      {"lootId": 7}
    ]
  }' \
  "http://localhost:8080/api/dh/character-sheets"
```

**Example Response:**

```json
{
  "id": 2,
  "name": "Strider",
  "pronouns": "he/him",
  "level": 3,
  "proficiency": 1,
  "evasion": 10,
  "armorMax": 5,
  "armorMarked": 0,
  "majorDamageThreshold": 3,
  "severeDamageThreshold": 6,
  "agilityModifier": 2,
  "agilityMarked": false,
  "strengthModifier": 3,
  "strengthMarked": false,
  "finesseModifier": 1,
  "finesseMarked": false,
  "instinctModifier": 2,
  "instinctMarked": false,
  "presenceModifier": 2,
  "presenceMarked": false,
  "knowledgeModifier": 0,
  "knowledgeMarked": false,
  "hitPointMax": 10,
  "hitPointMarked": 0,
  "stressMax": 6,
  "stressMarked": 0,
  "hopeMax": 3,
  "hopeMarked": 0,
  "gold": 50,
  "ownerId": 1,
  "ownerName": "player1",
  "communityCardIds": [1],
  "ancestryCardIds": [2],
  "subclassCardIds": [3, 4],
  "domainCardIds": [8, 9],
  "equippedDomainCardIds": [8],
  "vaultDomainCardIds": [9],
  "inventoryWeapons": [
    {"id": 100, "weaponId": 5, "equipped": true, "slot": "PRIMARY"}
  ],
  "inventoryArmors": [
    {"id": 200, "armorId": 6, "equipped": true}
  ],
  "inventoryItems": [
    {"id": 300, "lootId": 7}
  ],
  "experienceIds": [],
  "createdAt": "2026-03-13T14:00:00",
  "lastModifiedAt": "2026-03-13T14:00:00"
}
```

---

### Update Character Sheet

```
PUT /api/dh/character-sheets/{id}
```

**Authorization:** Character sheet owner OR MODERATOR/ADMIN/OWNER role.

Supports **partial updates** -- only non-null fields in the request body are updated. Omitted fields remain unchanged. Collection fields (card IDs, inventory arrays) replace the entire collection when provided; omit them to leave unchanged.

**Path Parameters:**

| Parameter | Type | Required | Description          |
|-----------|------|----------|----------------------|
| `id`      | long | Yes      | Character sheet ID   |

**Request Body:** `UpdateCharacterSheetRequest` (JSON, all fields optional)

**Response:** `200 OK` with `CharacterSheetResponse`

**Example Request (partial update):**

```bash
curl -X PUT -b "AUTH_TOKEN=<token>" \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Aragorn II",
    "level": 6,
    "evasion": 12,
    "agilityModifier": 3,
    "hitPointMax": 12,
    "gold": 100
  }' \
  "http://localhost:8080/api/dh/character-sheets/1"
```

**Example Response:**

```json
{
  "id": 1,
  "name": "Aragorn II",
  "pronouns": "he/him",
  "level": 6,
  "proficiency": 2,
  "evasion": 12,
  "armorMax": 5,
  "armorMarked": 0,
  "majorDamageThreshold": 3,
  "severeDamageThreshold": 6,
  "agilityModifier": 3,
  "agilityMarked": false,
  "strengthModifier": 0,
  "strengthMarked": false,
  "finesseModifier": 0,
  "finesseMarked": false,
  "instinctModifier": 0,
  "instinctMarked": false,
  "presenceModifier": 0,
  "presenceMarked": false,
  "knowledgeModifier": 0,
  "knowledgeMarked": false,
  "hitPointMax": 12,
  "hitPointMarked": 0,
  "stressMax": 6,
  "stressMarked": 0,
  "hopeMax": 3,
  "hopeMarked": 0,
  "gold": 100,
  "ownerId": 1,
  "ownerName": "player1",
  "communityCardIds": [],
  "ancestryCardIds": [],
  "subclassCardIds": [],
  "domainCardIds": [],
  "equippedDomainCardIds": [],
  "vaultDomainCardIds": [],
  "inventoryWeapons": [],
  "inventoryArmors": [],
  "inventoryItems": [],
  "experienceIds": [],
  "createdAt": "2026-03-13T12:00:00",
  "lastModifiedAt": "2026-03-13T15:00:00"
}
```

---

### Delete Character Sheet

```
DELETE /api/dh/character-sheets/{id}
```

**Authorization:** Character sheet owner OR MODERATOR/ADMIN/OWNER role.

Performs a **soft delete** -- sets `deletedAt` timestamp. The character sheet is excluded from active queries but remains in the database. Associated experiences are preserved (they remain in the database and reference the soft-deleted sheet).

**Path Parameters:**

| Parameter | Type | Required | Description          |
|-----------|------|----------|----------------------|
| `id`      | long | Yes      | Character sheet ID   |

**Response:** `204 No Content` (empty body)

**Example Request:**

```bash
curl -X DELETE -b "AUTH_TOKEN=<token>" \
  "http://localhost:8080/api/dh/character-sheets/1"
```

---

### Get Level-Up Options

```
GET /api/dh/character-sheets/{id}/level-up-options
```

**Authorization:** Any authenticated user (character sheet owner or MODERATOR/ADMIN/OWNER role).

Returns the available advancement options for the character's next level-up, including what each advancement costs, how many picks are left (unused picks from earlier tiers carry over), the highest domain card level allowed per domain, and tier transition information.

Advancements with no picks left stay in the list with `remaining: 0` and an `unavailableReason`. Two are left out entirely when they do not apply: `FEATURE_DOMAIN_CARD` is never returned (the client injects it), and `UPGRADE_COMBO_DIE` is returned only for characters that have the Combo Die — that is, characters with a class whose class features include one named "Combo Strike" (the Brawler's, matched case-insensitively so homebrew classes reprinting it qualify).

**Path Parameters:**

| Parameter | Type | Required | Description          |
|-----------|------|----------|----------------------|
| `id`      | long | Yes      | Character sheet ID   |

**Response:** `200 OK` with `LevelUpOptionsResponse`

**Example Request:**

```bash
curl -b "AUTH_TOKEN=<token>" \
  "http://localhost:8080/api/dh/character-sheets/1/level-up-options"
```

**Example Response:**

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

**Error Status Codes:**

| Status | Condition                                                  |
|--------|------------------------------------------------------------|
| `400`  | Character is already at max level (10)                     |
| `401`  | Missing or invalid authentication token                    |
| `403`  | Not the character owner and not MODERATOR+                 |
| `404`  | Character sheet not found or soft-deleted                  |

---

### Perform Level-Up

```
POST /api/dh/character-sheets/{id}/level-up
```

**Authorization:** Character sheet owner OR MODERATOR/ADMIN/OWNER role.

Performs a level-up on the character, applying tier achievements (if transitioning tiers), the chosen advancements (exactly two slots' worth), damage threshold increases, a new domain card, and at most one optional domain card trade. All changes are applied atomically.

**Path Parameters:**

| Parameter | Type | Required | Description          |
|-----------|------|----------|----------------------|
| `id`      | long | Yes      | Character sheet ID   |

**Request Body:** `LevelUpRequest` (JSON)

**Response:** `200 OK` with `LevelUpResponse`

**Example Request:**

```bash
curl -X POST -b "AUTH_TOKEN=<token>" \
  -H "Content-Type: application/json" \
  -d '{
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
  }' \
  "http://localhost:8080/api/dh/character-sheets/1/level-up"
```

**Example Response:**

```json
{
  "characterSheet": {
    "id": 1,
    "name": "Aragorn",
    "level": 5,
    "proficiency": 2,
    "evasion": 10,
    "hitPointMax": 11,
    "stressMax": 6,
    "majorDamageThreshold": 4,
    "severeDamageThreshold": 7,
    "agilityModifier": 1,
    "agilityMarked": true,
    "strengthModifier": 1,
    "strengthMarked": true,
    "equippedDomainCardIds": [9, 10, 11, 12, 15],
    "vaultDomainCardIds": [8],
    "domainCardIds": [8, 9, 10, 11, 12, 15],
    "...": "other fields"
  },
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

**Example Request (Tier Transition with `boostNewExperience`):**

When leveling into a new tier (levels 2, 5, 8), a new experience is created. Setting `boostNewExperience` to `true` allows you to automatically boost the newly created experience along with one existing experience, instead of specifying two existing experience IDs.

```bash
curl -X POST -b "AUTH_TOKEN=<token>" \
  -H "Content-Type: application/json" \
  -d '{
    "advancements": [
      {
        "type": "BOOST_EXPERIENCES",
        "experienceIds": [1],
        "boostNewExperience": true
      },
      {
        "type": "GAIN_HP"
      }
    ],
    "newExperienceDescription": "Survived the dragon attack"
  }' \
  "http://localhost:8080/api/dh/character-sheets/1/level-up"
```

**Error Status Codes:**

| Status | Condition                                                              |
|--------|------------------------------------------------------------------------|
| `400`  | Character is already at max level (10)                                 |
| `400`  | Validation failure (player advancements do not fill exactly 2 slots, invalid types, etc.) |
| `400`  | Advancement type not available in target tier                          |
| `400`  | Advancement requested more often than its `remaining` picks, including a second multiclass |
| `400`  | UPGRADE_SUBCLASS: card is not the next one in a path the character has, or its mastery is already held |
| `400`  | Duplicate BOOST_TRAITS with overlapping traits across choices          |
| `400`  | MULTICLASS: `multiclassDomainId` missing, not a domain of the new class, or already accessible |
| `400`  | BOOST_TRAITS: traits already marked (except at levels 5/8 tier transitions) or wrong count |
| `400`  | BOOST_EXPERIENCES: experience IDs invalid, repeated within one choice, or wrong count |
| `400`  | Domain card not from an accessible domain, above its level cap, already owned, or chosen twice in the request |
| `400`  | More than 5 domain cards equipped once the whole request is applied                              |
| `400`  | Trade validation failure (more than one trade or card, card not owned, new card of a higher level) |
| `400`  | Missing `newExperienceDescription` at tier transition                  |
| `401`  | Missing or invalid authentication token                                |
| `403`  | Not the character owner and not MODERATOR+                             |
| `404`  | Character sheet not found or soft-deleted                              |
| `404`  | Referenced domain card, subclass card, or experience not found         |

---

### Undo Level-Up

```
DELETE /api/dh/character-sheets/{id}/level-up
```

**Authorization:** Character sheet owner OR MODERATOR/ADMIN/OWNER role.

Undoes the level-up that brought the character to its current level, reversing all changes including tier achievements, advancements, damage thresholds, domain card additions, and domain card trades. Can be called repeatedly to undo multiple level-ups (e.g., level 7 to 6 to 5 to 4). If the level was lowered by hand, logs for higher levels are ignored, both here and when counting used advancements; if a level was reached more than once, only its newest level-up counts. A card that would be equipped again stays in the vault when 5 cards are already equipped.

**Path Parameters:**

| Parameter | Type | Required | Description          |
|-----------|------|----------|----------------------|
| `id`      | long | Yes      | Character sheet ID   |

**Response:** `200 OK` with `CharacterSheetResponse` (the character sheet after undoing the level-up)

**Example Request:**

```bash
curl -X DELETE -b "AUTH_TOKEN=<token>" \
  "http://localhost:8080/api/dh/character-sheets/1/level-up"
```

**Error Status Codes:**

| Status | Condition                                                  |
|--------|------------------------------------------------------------|
| `400`  | No level-up to the current level is recorded               |
| `401`  | Missing or invalid authentication token                    |
| `403`  | Not the character owner and not MODERATOR+                 |
| `404`  | Character sheet not found or soft-deleted                  |

---

### Get Character Sheet Notes

```
GET /api/dh/character-sheets/{id}/notes
```

**Authorization:** Character sheet owner OR MODERATOR/ADMIN/OWNER role -- the same rule enforced by `PATCH .../notes` below. Notes are a private field; unlike the rest of the character sheet, they are not visible to other viewers.

Returns a slim response containing only the character sheet ID, current notes, and the last modified timestamp. Useful for fetching notes without loading the full character sheet.

**Path Parameters:**

| Parameter | Type | Required | Description          |
|-----------|------|----------|----------------------|
| `id`      | long | Yes      | Character sheet ID   |

**Response:** `200 OK` with `CharacterSheetNotesResponse`

**Example Request:**

```bash
curl -b "AUTH_TOKEN=<token>" \
  "http://localhost:8080/api/dh/character-sheets/1/notes"
```

**Example Response:**

```json
{
  "id": 1,
  "notes": "## Session 3 Notes\n\nAragorn secured the artifact from the Shadow King's vault. Must return to Rivendell before the next moon.",
  "lastModifiedAt": "2026-03-13T15:30:00"
}
```

**Error Status Codes:**

| Status | Condition                                    |
|--------|-----------------------------------------------|
| `401`  | Missing or invalid authentication token       |
| `403`  | Not the character owner and not MODERATOR+    |
| `404`  | Character sheet not found or soft-deleted     |

---

### Update Character Sheet Notes

```
PATCH /api/dh/character-sheets/{id}/notes
```

**Authorization:** Character sheet owner OR MODERATOR/ADMIN/OWNER role.

Replaces the character sheet's notes field with the provided value. The server sanitizes the content before persisting:

- **URI schemes:** Markdown links, images, autolinks, and reference definitions whose URL begins with `javascript:`, `data:`, `vbscript:`, or `file:` have the scheme rewritten to `unsafe:` (e.g. `[click](javascript:alert(1))` becomes `[click](unsafe:alert(1))`).
- **Inline HTML allowlist:** All inline HTML is stripped except the following void/inline elements (with no attributes): `b`, `i`, `em`, `strong`, `u`, `s`, `del`, `ins`, `code`, `kbd`, `samp`, `var`, `mark`, `sub`, `sup`, `small`, `br`, `p`. Tags not in this list — including `<a>`, `<img>`, `<script>`, `<iframe>`, `<svg>`, `<math>`, `<div>`, `<table>`, and `<form>` — are stripped along with all attributes.
- **Caveat:** Bare `<` characters outside backtick spans (e.g. `5 < 10`) may have the trailing text consumed by HTML parsing. Wrap comparisons and inline math in backticks (`` `5 < 10` ``) to avoid truncation.

An empty string (`""`) is accepted and clears the notes. A `null` value is rejected with `400 Bad Request`.

**Path Parameters:**

| Parameter | Type | Required | Description          |
|-----------|------|----------|----------------------|
| `id`      | long | Yes      | Character sheet ID   |

**Request Body:** `UpdateCharacterSheetNotesRequest` (JSON)

**Response:** `200 OK` with `CharacterSheetResponse` (full character sheet, with sanitized `notes` field)

**Example Requests:**

Set notes:

```bash
curl -X PATCH -b "AUTH_TOKEN=<token>" \
  -H "Content-Type: application/json" \
  -d '{
    "notes": "## Session 3 Notes\n\nAragorn secured the artifact from the Shadow King'\''s vault."
  }' \
  "http://localhost:8080/api/dh/character-sheets/1/notes"
```

Clear notes (empty string):

```bash
curl -X PATCH -b "AUTH_TOKEN=<token>" \
  -H "Content-Type: application/json" \
  -d '{"notes": ""}' \
  "http://localhost:8080/api/dh/character-sheets/1/notes"
```

XSS attempt — `<script>` tag stripped by server:

```bash
curl -X PATCH -b "AUTH_TOKEN=<token>" \
  -H "Content-Type: application/json" \
  -d '{"notes": "Safe text <script>alert(1)</script> more text"}' \
  "http://localhost:8080/api/dh/character-sheets/1/notes"
```

Response `notes` field will contain: `"Safe text  more text"` (script tag removed).

`javascript:` URI neutralized:

```bash
curl -X PATCH -b "AUTH_TOKEN=<token>" \
  -H "Content-Type: application/json" \
  -d '{"notes": "[click here](javascript:alert(1))"}' \
  "http://localhost:8080/api/dh/character-sheets/1/notes"
```

Response `notes` field will contain: `"[click here](unsafe:alert(1))"` (scheme rewritten).

Oversize payload (exceeds 10,000 chars) — rejected with `400 Bad Request`:

```bash
curl -X PATCH -b "AUTH_TOKEN=<token>" \
  -H "Content-Type: application/json" \
  -d '{"notes": "<string exceeding 10000 characters>"}' \
  "http://localhost:8080/api/dh/character-sheets/1/notes"
```

Null value — rejected with `400 Bad Request`:

```bash
curl -X PATCH -b "AUTH_TOKEN=<token>" \
  -H "Content-Type: application/json" \
  -d '{"notes": null}' \
  "http://localhost:8080/api/dh/character-sheets/1/notes"
```

**Error Status Codes:**

| Status | Condition                                                         |
|--------|-------------------------------------------------------------------|
| `400`  | `notes` is null                                                   |
| `400`  | `notes` exceeds 10,000 characters                                 |
| `401`  | Missing or invalid authentication token                           |
| `403`  | Not the character sheet owner and not MODERATOR+                  |
| `404`  | Character sheet not found or soft-deleted                         |

---

## Expansion Support

The `expand` query parameter accepts a comma-separated list of relationship names. When a relationship is expanded, the full object is included in the response alongside the ID field (which is always present).

Expand options come in two categories: **item/card expansion** (top-level, brings related objects into the character sheet response) and **nested expansion** (applied within the already-expanded item or card objects).

### Item / Card Expand Options

| Value                  | Description                                  | Adds Field                  | Type                        |
|------------------------|----------------------------------------------|-----------------------------|-----------------------------|
| `owner`                | Full user profile of the character owner      | `owner`                     | `UserResponse`              |
| `experiences`          | All experiences for this character            | `experiences`               | `ExperienceResponse[]`      |
| `communityCards`       | All assigned community cards                 | `communityCards`            | `CommunityCardResponse[]`   |
| `ancestryCards`        | All assigned ancestry cards                  | `ancestryCards`             | `AncestryCardResponse[]`    |
| `subclassCards`        | All assigned subclass cards                  | `subclassCards`             | `SubclassCardResponse[]`    |
| `class`                | Full class objects for **every** class the character has (derived from all subclass cards) | `classes` (plus deprecated `class` = first entry) | `ClassResponse[]` |
| `domainCards`          | All assigned domain cards (equipped + vault) | `domainCards`               | `DomainCardResponse[]`      |
| `equippedDomainCards`  | Equipped domain cards only (max 5)           | `equippedDomainCards`       | `DomainCardResponse[]`      |
| `vaultDomainCards`     | Vault (unequipped) domain cards              | `vaultDomainCards`          | `DomainCardResponse[]`      |
| `inventoryWeapons`     | Expands nested `weapon` objects within inventory weapon entries | `inventoryWeapons[].weapon` | `WeaponResponse`   |
| `inventoryArmors`      | Expands nested `armor` objects within inventory armor entries   | `inventoryArmors[].armor`   | `ArmorResponse`    |
| `inventoryItems`       | Expands nested `loot` objects within inventory loot entries     | `inventoryItems[].loot`     | `LootResponse`     |
| `transformationCard`   | Full transformation card object (if attached)                | `transformationCard`        | `TransformationCardResponse`|
| `knownMartialStances`  | All known martial stances                                    | `knownMartialStances`       | `MartialStanceResponse[]`   |
| `activeMartialStance`  | Full object for the currently active stance (if any)         | `activeMartialStance`       | `MartialStanceResponse`     |

### Nested Expand Options

These options apply **within** expanded weapons, armor, cards, and loot items. They have no effect unless at least one item/card expand option is also present.

| Value       | Description                                                                                   | Applies To                                                                    |
|-------------|-----------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------|
| `features`  | Replaces `featureIds` arrays with full `FeatureResponse` objects on expanded items and cards  | Weapons, Armor, Loot, AncestryCard, CommunityCard, SubclassCard, DomainCard  |
| `costTags`  | Replaces `costTagIds` arrays with full `CardCostTagResponse` objects on expanded cards and features | Cards (directly), Features (when `features` is also expanded)          |
| `modifiers` | Replaces `modifierIds` arrays with full `FeatureModifierResponse` objects on expanded features | Features (requires `features` to also be expanded)                           |
| `expansion` | Replaces `expansionId` with a full `ExpansionResponse` object on expanded items, cards, and features | Weapons, Armor, Loot, Cards, Features (when `features` is also expanded) |
| `actions`   | Adds each feature's `actions` (see `feature-actions-api.md`), and the sheet's own `featureActionStates` and `cardTokens` | Features (requires `features` to also be expanded); the two sheet lists need only `actions` |

### Combining Expand Options

Nested options compose freely with any item/card expand options. Examples:

| Query String                                        | Effect                                                                              |
|-----------------------------------------------------|-------------------------------------------------------------------------------------|
| `?expand=inventoryWeapons,features`                 | Returns inventory weapon entries with nested weapon objects including their features |
| `?expand=domainCards,features,costTags`             | Returns domain cards with full feature objects, each feature with full cost tags    |
| `?expand=inventoryWeapons,features,modifiers`       | Returns inventory weapons with full features, each feature with full modifiers      |
| `?expand=ancestryCards,features,expansion`          | Returns ancestry cards with full features, and each item/card's expansion populated |
| `?expand=domainCards,features,costTags,modifiers`   | Returns domain cards with features, their cost tags, and their modifiers all expanded |
| `?expand=owner,experiences,inventoryWeapons,inventoryArmors` | Returns owner, experiences, and inventory weapon/armor details |
| `?expand=companions`                                         | Returns a `companions` array with one full `CompanionResponse` per active companion. Supports nested expand keys understood by `references/companions-api.md` (e.g. `?expand=companions,experiences` also expands each companion's experiences). |
| `?expand=class`                                             | Returns a `classes` array with one full class object per class, each with ID lists for features, domains, and questions |
| `?expand=class,hopeFeatures,classFeatures`                  | Returns every class object with full hope and class feature objects |

Multiclassed characters have more than one class. `classIds` / `classNames` are always present and list every class in acquisition order (the original class first, then each multiclass in the order it was chosen at level-up); `?expand=class` returns the matching `classes` array in that same order. The singular `classId` / `className` / `class` fields remain for backward compatibility and always hold the first entry of the corresponding list — for a multiclassed character that is the original class.

Null fields are omitted from JSON responses (uses `@JsonInclude(NON_NULL)`). Inventory arrays (`inventoryWeapons`, `inventoryArmors`, `inventoryItems`) are always included in the response with linking entity data (IDs, equipped status, slot). The `expand` parameter controls whether the nested `weapon`/`armor`/`loot` objects within each entry are populated.

---

## Error Responses

All error responses use a standard format:

### Standard Error

```json
{
  "status": 404,
  "error": "Entity Not Found",
  "message": "CharacterSheet not found with id: 99999",
  "path": "/api/dh/character-sheets/99999",
  "timestamp": "2026-03-13T12:00:00"
}
```

### Validation Error

```json
{
  "status": 400,
  "error": "Validation Failed",
  "fieldErrors": {
    "name": "Character name is required",
    "evasion": "Evasion is required",
    "level": "Level is required"
  },
  "path": "/api/dh/character-sheets",
  "timestamp": "2026-03-13T12:00:00"
}
```

### Error Status Codes

| Status | Condition                                                              |
|--------|------------------------------------------------------------------------|
| `400`  | Validation failure (missing required fields, out-of-range values)      |
| `400`  | Constraint violation (e.g., severeDamageThreshold < majorDamageThreshold) |
| `401`  | Missing or invalid authentication token                                |
| `403`  | Insufficient permissions (non-owner on update/delete, non-moderator on list all) |
| `404`  | Character sheet not found or soft-deleted                              |
| `404`  | Referenced entity not found (weapon, armor, card, loot ID)             |
| `500`  | Unexpected server error                                                |

---

## Models

### CreateCharacterSheetRequest

All fields marked **required** must be present. Equipment and collection IDs are optional.

| Field                    | Type      | Required | Validation                                    |
|--------------------------|-----------|----------|-----------------------------------------------|
| `name`                   | string    | Yes      | Not blank, max 200 chars                      |
| `pronouns`               | string    | No       | Max 100 chars                                 |
| `level`                  | integer   | Yes      | 1-10                                          |
| `proficiency`            | integer   | No       | >= 1, defaults to 1                           |
| `evasion`                | integer   | Yes      | >= 0                                          |
| `armorMax`               | integer   | Yes      | >= 0                                          |
| `armorMarked`            | integer   | Yes      | >= 0 (may exceed `armorMax`; see Marked vs. Max below) |
| `majorDamageThreshold`   | integer   | Yes      | > 0                                           |
| `severeDamageThreshold`  | integer   | Yes      | > 0, must be >= majorDamageThreshold          |
| `agilityModifier`        | integer   | Yes      | --                                            |
| `agilityMarked`          | boolean   | Yes      | --                                            |
| `strengthModifier`       | integer   | Yes      | --                                            |
| `strengthMarked`         | boolean   | Yes      | --                                            |
| `finesseModifier`        | integer   | Yes      | --                                            |
| `finesseMarked`          | boolean   | Yes      | --                                            |
| `instinctModifier`       | integer   | Yes      | --                                            |
| `instinctMarked`         | boolean   | Yes      | --                                            |
| `presenceModifier`       | integer   | Yes      | --                                            |
| `presenceMarked`         | boolean   | Yes      | --                                            |
| `knowledgeModifier`      | integer   | Yes      | --                                            |
| `knowledgeMarked`        | boolean   | Yes      | --                                            |
| `hitPointMax`            | integer   | Yes      | > 0                                           |
| `hitPointMarked`         | integer   | Yes      | >= 0 (may exceed `hitPointMax`; see Marked vs. Max below) |
| `stressMax`              | integer   | Yes      | > 0                                           |
| `stressMarked`           | integer   | Yes      | >= 0 (may exceed `stressMax`; see Marked vs. Max below) |
| `hopeMax`                | integer   | Yes      | > 0                                           |
| `hopeMarked`             | integer   | Yes      | >= 0 (may exceed `hopeMax`; see Marked vs. Max below) |
| `gold`                   | integer   | Yes      | >= 0                                          |
| `communityCardIds`       | long[]    | No       | Each must reference existing CommunityCard    |
| `ancestryCardIds`        | long[]    | No       | Each must reference existing AncestryCard     |
| `subclassCardIds`        | long[]    | No       | Each must reference existing SubclassCard     |
| `equippedDomainCardIds`  | long[]    | No       | Must be provided with `vaultDomainCardIds`. Each must reference existing DomainCard. No duplicates within or across lists. |
| `vaultDomainCardIds`     | long[]    | No       | Must be provided with `equippedDomainCardIds`. Each must reference existing DomainCard. No duplicates within or across lists. |
| `inventoryWeapons`       | InventoryWeaponRequest[] | No | Array of inventory weapon entries. See InventoryWeaponRequest below. |
| `inventoryArmors`        | InventoryArmorRequest[]  | No | Array of inventory armor entries. See InventoryArmorRequest below.   |
| `inventoryItems`         | InventoryLootRequest[]   | No | Array of inventory loot entries. See InventoryLootRequest below.     |

**Domain cards** use `equippedDomainCardIds` and `vaultDomainCardIds` instead of a single `domainCardIds` field. Both must be provided together. A card ID must not appear in both lists or be duplicated within a list. The equipped list determines which domain cards are actively equipped (max 5), and the vault list holds unequipped domain cards.

#### InventoryWeaponRequest

| Field     | Type    | Required | Validation                                                                     |
|-----------|---------|----------|--------------------------------------------------------------------------------|
| `weaponId`| long    | Yes      | Must reference existing Weapon                                                 |
| `equipped`| boolean | No       | Default `false`. If `true`, `slot` must be provided                            |
| `slot`    | string  | No       | `"PRIMARY"` or `"SECONDARY"`. Required when `equipped` is `true`. Max one weapon per slot. |

#### InventoryArmorRequest

| Field     | Type    | Required | Validation                     |
|-----------|---------|----------|--------------------------------|
| `armorId` | long    | Yes      | Must reference existing Armor  |
| `equipped`| boolean | No       | Default `false`                |

#### InventoryLootRequest

| Field    | Type | Required | Validation                    |
|----------|------|----------|-------------------------------|
| `lootId` | long | Yes      | Must reference existing Loot  |

### UpdateCharacterSheetRequest

All fields are optional. Only non-null fields are applied. Same validation rules as create but no required fields.

**Marked/Max clamping:** If an update request sets a `*_max` field (`armorMax`, `hitPointMax`, `stressMax`, `hopeMax`) to a value lower than the current stored `*_marked`, the service clamps `*_marked` down to the new max. Otherwise `*_marked` is applied exactly as submitted — including values above `*_max` (e.g. produced by equipped items raising the effective cap). See "Marked vs. Max" under Database Constraints.

Collection fields (`communityCardIds`, `ancestryCardIds`, `subclassCardIds`, `inventoryWeapons`, `inventoryArmors`, `inventoryItems`) replace the entire collection when provided. Omit to leave the collection unchanged.

**Domain cards** use `equippedDomainCardIds` and `vaultDomainCardIds` (same rules as create). Both must be provided together to update domain cards.

**Card state** (uses spent, actions switched on, one-time choices, tokens) is sent in `featureActionStates` and `cardTokens`; see [Card state](#card-state).

**Notes field:** `UpdateCharacterSheetRequest` does NOT include a `notes` field. To create or update character notes, use the dedicated `PATCH /api/dh/character-sheets/{id}/notes` endpoint.

#### Hope & Fear fields (Update)

All optional; only non-null fields are applied. These fields exist on every character sheet regardless of class — the value is `0`/`false`/`null` and harmless for characters without the relevant class/subclass.

| Field                       | Type    | Validation                                                                 |
|-----------------------------|---------|-----------------------------------------------------------------------------|
| `focusMax`                  | integer | >= 0. Lowering it clamps `focusMarked` down to the new max (same pattern as `armorMax`/`hitPointMax`/etc). |
| `focusMarked`                | integer | >= 0. Actively clamped server-side to `0..focusMax` (unlike HP/Stress/Hope, where `marked` may legitimately exceed `max`). |
| `favor`                      | integer | >= 0. Warlock resource.                                                     |
| `prayerDice`                | object[] | Seraph's Prayer Dice for the current session, in roll order. Each entry is `{ "value": 1-4, "spent": boolean }`; at most 16 entries. `null` leaves the dice unchanged; `[]` clears them. Rolling happens client-side — the server only stores the result. |
| `transformationCardId`      | long    | Must reference an existing TransformationCard. Ignored if `clearTransformationCard` is `true`. |
| _(no `transformationEnabled`)_ | --   | **Not settable here.** Transformations are GM-granted via `PUT /api/dh/campaigns/{campaignId}/character-sheets/{sheetId}/transformation`. If the sheet's `transformationEnabled` is `false`, any request that would **change** transformation state fails with `400 Bad Request` ("Transformations are not enabled for this character. Ask your GM to enable them."): `clearTransformationCard: true` always, and `transformationCardId`/`transformationTokens`/`wolfFormActive` when the value differs from what the sheet already holds. Restating a current value (e.g. `wolfFormActive: false` on a character that has never transformed) changes nothing and is accepted, so a multi-field body such as a rest is not rejected over a field it never moved. |
| `clearTransformationCard`   | boolean | Detaches the transformation card and resets `transformationCardId`, `transformationTokens`, and `wolfFormActive` together. Needed because a plain `null` `transformationCardId` means "leave unchanged," not "clear" (partial-update convention; see `clearDifficulty` on `UpdateEnvironmentRequest` for the same pattern). |
| `transformationTokens`      | integer | >= 0. Clamped server-side to `0..6` (Vampire "Feed" token cap).             |
| `wolfFormActive`            | boolean | Werewolf transformation's "Wolf Form" toggle. Deliberately specific to Werewolf — always `false` for other transformations. |
| `knownMartialStanceIds`     | long[]  | Each must reference an existing MartialStance. Replaces the entire known-stances set. Each known stance's `tier` must be <= the character's tier (derived from `level`). `null` leaves unchanged; `[]` clears all known stances. |
| `activeMartialStanceId`     | long    | Must reference a MartialStance already present in the (possibly just-updated) known-stances set. Ignored if `clearActiveMartialStance` is `true`. |
| `clearActiveMartialStance`  | boolean | Drops the active stance back to none. Same "explicit clear flag" pattern as `clearTransformationCard`. |

**Not exposed here: `comboDie`.** The Brawler's Combo Die is only ever stepped up via the `UPGRADE_COMBO_DIE` level-up advancement (see `POST /api/dh/character-sheets/{id}/level-up`) — it cannot be set through this endpoint. It is still readable on `CharacterSheetResponse`.

#### Card state

What the player records on the domain cards they hold, saved in the same transaction as every other field of the request:

```json
{
  "hopeMarked": 1,
  "featureActionStates": [
    { "cardId": 130, "actionId": 41, "used": 1, "active": true },
    { "cardId": 131, "actionId": 52, "chosenOptions": ["example_option"], "experienceIds": [10, 11] }
  ],
  "cardTokens": [{ "cardId": 130, "tokens": 3 }]
}
```

| Field                            | Type    | Validation                                                            |
|----------------------------------|---------|-----------------------------------------------------------------------|
| `featureActionStates[].cardId`   | long    | Required. A domain card the character holds, in the loadout or vault  |
| `featureActionStates[].actionId` | long    | Required. An action on one of that card's features                    |
| `featureActionStates[].used`     | integer | Uses spent, from 0 to the action's `usesMax`. Only for an action with a use limit |
| `featureActionStates[].active`   | boolean | Only for a `TOGGLE` action. `true` only while the card is in the loadout |
| `featureActionStates[].chosenOptions` | string[] | Only for a `ONE_TIME_CHOICE` action. Each is a `choiceOption` of its steps, as many as its `choicePicks` (1 if absent), repeated only if `choiceAllowRepeats`. `[]` clears it |
| `featureActionStates[].experienceIds` | long[] | Only for a `ONE_TIME_CHOICE` action. Different Experiences on this sheet that the chosen options apply to. `[]` clears it |
| `cardTokens[].cardId`            | long    | Required. A domain card the character holds, in the loadout or vault  |
| `cardTokens[].tokens`            | integer | Required. 0 to 99                                                     |

- Values are absolute, not changes. Entries that are not sent stay as they are, and so does any of `used`, `active`, `chosenOptions` and `experienceIds` that an entry leaves out.
- If the request also changes the loadout, that is applied first, and the entries are checked against the new loadout.
- **A card that leaves the loadout is switched off by the server**, whether it was vaulted, removed, or moved by a level-up or its undo. Its uses, choices and tokens are kept, and come back if a removed card returns.
- A one-time choice changes nothing else on the sheet. The client works out its bonus for as long as the character holds the card, vaulted or not, so undoing a level-up removes the bonus with the card.
- An Experience that is deleted drops out of `experienceIds`. The rest of the choice stays. The server doesn't check that the number of Experiences fits the chosen options.
- Deleting an action deletes what is saved for it. Tokens belong to the card and stay.
- `404` if the character does not hold the card, the action is not on it, or an Experience is not on the sheet. `400` for any other invalid value. Nothing in the request is saved.

The response to this request does not include the two lists. Read them with `GET /api/dh/character-sheets/{id}?expand=actions`.

### UpdateCharacterSheetNotesRequest

Request body for `PATCH /api/dh/character-sheets/{id}/notes`.

| Field   | Type   | Required | Validation                                         |
|---------|--------|----------|----------------------------------------------------|
| `notes` | string | Yes      | Not null (`@NotNull`). Empty string accepted (clears notes). Max 10,000 chars (`@Size(max=10000)`). |

### CharacterSheetNotesResponse

Returned by `GET /api/dh/character-sheets/{id}/notes`.

| Field            | Type     | Always Present | Notes                                      |
|------------------|----------|----------------|--------------------------------------------|
| `id`             | long     | Yes            | Character sheet ID                         |
| `notes`          | string   | No             | Current notes value. Omitted if null.      |
| `lastModifiedAt` | datetime | Yes            | ISO 8601 format. Reflects the last time the character sheet was modified (any field, not only notes). |

### CharacterSheetResponse

| Field                    | Type                      | Always Present | Notes                                      |
|--------------------------|---------------------------|----------------|--------------------------------------------|
| `id`                     | long                      | Yes            | --                                         |
| `name`                   | string                    | Yes            | --                                         |
| `pronouns`               | string                    | No             | Omitted if null                            |
| `level`                  | integer                   | Yes            | --                                         |
| `proficiency`            | integer                   | Yes            | Character's proficiency bonus (starts at 1) |
| `evasion`                | integer                   | Yes            | --                                         |
| `armorMax`               | integer                   | Yes            | --                                         |
| `armorMarked`            | integer                   | Yes            | --                                         |
| `majorDamageThreshold`   | integer                   | Yes            | --                                         |
| `severeDamageThreshold`  | integer                   | Yes            | --                                         |
| `agilityModifier`        | integer                   | Yes            | --                                         |
| `agilityMarked`          | boolean                   | Yes            | --                                         |
| `strengthModifier`       | integer                   | Yes            | --                                         |
| `strengthMarked`         | boolean                   | Yes            | --                                         |
| `finesseModifier`        | integer                   | Yes            | --                                         |
| `finesseMarked`          | boolean                   | Yes            | --                                         |
| `instinctModifier`       | integer                   | Yes            | --                                         |
| `instinctMarked`         | boolean                   | Yes            | --                                         |
| `presenceModifier`       | integer                   | Yes            | --                                         |
| `presenceMarked`         | boolean                   | Yes            | --                                         |
| `knowledgeModifier`      | integer                   | Yes            | --                                         |
| `knowledgeMarked`        | boolean                   | Yes            | --                                         |
| `hitPointMax`            | integer                   | Yes            | --                                         |
| `hitPointMarked`         | integer                   | Yes            | --                                         |
| `stressMax`              | integer                   | Yes            | --                                         |
| `stressMarked`           | integer                   | Yes            | --                                         |
| `hopeMax`                | integer                   | Yes            | --                                         |
| `hopeMarked`             | integer                   | Yes            | --                                         |
| `gold`                   | integer                   | Yes            | --                                         |
| `focusMarked`            | integer                   | Yes            | Martial Artist's Focus resource. `0` (harmless) for other classes. |
| `focusMax`               | integer                   | Yes            | --                                         |
| `favor`                  | integer                   | Yes            | Warlock resource. `0` for other classes.   |
| `prayerDice`             | object[]                  | Yes            | Seraph's Prayer Dice for the current session, in roll order — each `{ "value": 1-4, "spent": boolean }`. Empty array for characters who have not rolled any, which is every non-Seraph. |
| `comboDie`               | string                    | No             | Brawler's Combo Die size (`"D4"`...`"D20"`). Omitted (`null`) until the character has one. Read-only here — see `UPGRADE_COMBO_DIE` level-up advancement. |
| `transformationEnabled`  | boolean                   | Yes            | Whether a GM has granted this character access to transformations. `false` by default — the transformation panel stays hidden and transformation fields are read-only on this endpoint until a GM enables it. |
| `transformationCardId`   | long                      | No             | ID of the attached transformation card. Omitted if none.|
| `transformationCard`     | TransformationCardResponse| No             | Only with `?expand=transformationCard`. See `references/transformation-cards-api.md`. |
| `transformationTokens`   | integer                   | No             | Vampire "Feed" token count (0-6). Omitted (`null`) unless the attached transformation uses a token pool. |
| `wolfFormActive`         | boolean                   | Yes            | Werewolf transformation's "Wolf Form" toggle. `false` for every other transformation. |
| `knownMartialStanceIds`  | long[]                    | Yes            | IDs of martial stances the character knows. Empty array if none. |
| `knownMartialStances`    | MartialStanceResponse[]   | No             | Only with `?expand=knownMartialStances`. See `references/martial-stances-api.md`. |
| `activeMartialStanceId`  | long                      | No             | ID of the currently active stance. Omitted if none.|
| `activeMartialStance`    | MartialStanceResponse     | No             | Only with `?expand=activeMartialStance`.   |
| `ownerId`                | long                      | Yes            | --                                         |
| `ownerName`              | string                    | Yes            | Username of the owner                      |
| `owner`                  | UserResponse              | No             | Only with `?expand=owner`. `email`/`timezone`/`lastModifiedAt` are redacted (omitted) unless the viewer is the owner themself or MODERATOR+, same as `GET /api/users/{id}`. `username`/`avatarUrl` stay visible either way -- needed to show whose sheet it is. |
| `communityCardIds`       | long[]                    | Yes            | --                                         |
| `communityCards`         | CommunityCardResponse[]   | No             | Only with `?expand=communityCards`         |
| `ancestryCardIds`        | long[]                    | Yes            | --                                         |
| `ancestryCards`          | AncestryCardResponse[]    | No             | Only with `?expand=ancestryCards`          |
| `classIds`               | long[]                    | Yes            | IDs of **all** the character's classes, derived from subclass cards, deduplicated and in acquisition order — original class first, then each multiclass in the order it was selected during level-ups (falls back to class ID ascending when the advancement log is missing or unreadable). Empty array if no subclass cards. A multiclassed character has more than one entry |
| `classNames`             | string[]                  | Yes            | Names of all the character's classes, in the same order as `classIds`. Empty array if no subclass cards |
| `classes`                | ClassResponse[]           | No             | Only with `?expand=class`. Full class object for **every** class, in the same order as `classIds`. Supports nested expand keys (e.g. `hopeFeatures`, `classFeatures`, `expansion`) |
| `classId`                | long                      | No             | **Deprecated** — use `classIds`. First entry of `classIds`; null if no subclass cards |
| `className`              | string                    | No             | **Deprecated** — use `classNames`. First entry of `classNames`; null if no subclass cards |
| `class`                  | ClassResponse             | No             | **Deprecated** — use `classes`. Only with `?expand=class`. First entry of `classes` |
| `subclassCardIds`        | long[]                    | Yes            | --                                         |
| `subclassCards`          | SubclassCardResponse[]    | No             | Only with `?expand=subclassCards`          |
| `domainCardIds`          | long[]                    | Yes            | Union of equipped + vault (backward compat) |
| `domainCards`            | DomainCardResponse[]      | No             | Only with `?expand=domainCards`            |
| `equippedDomainCardIds`  | long[]                    | Yes            | IDs of equipped domain cards (max 5)       |
| `equippedDomainCards`    | DomainCardResponse[]      | No             | Only with `?expand=equippedDomainCards`    |
| `vaultDomainCardIds`     | long[]                    | Yes            | IDs of vault (unequipped) domain cards     |
| `vaultDomainCards`       | DomainCardResponse[]      | No             | Only with `?expand=vaultDomainCards`       |
| `featureActionStates`    | object[]                  | No             | Only with `?expand=actions`. `cardId`, `actionId`, `used`, `active`, `chosenOptions` and `experienceIds` for the domain cards held, vault included. No entry means no uses spent, switched off and nothing chosen |
| `cardTokens`             | object[]                  | No             | Only with `?expand=actions`. `cardId` and `tokens` for the domain cards held, vault included. No entry means none |
| `inventoryWeapons`       | InventoryWeaponResponse[] | Yes            | Always included. Nested `weapon` expanded with `?expand=inventoryWeapons` |
| `inventoryArmors`        | InventoryArmorResponse[]  | Yes            | Always included. Nested `armor` expanded with `?expand=inventoryArmors`   |
| `inventoryItems`         | InventoryLootResponse[]   | Yes            | Always included. Nested `loot` expanded with `?expand=inventoryItems`     |
| `experienceIds`          | long[]                    | Yes            | --                                         |
| `experiences`            | ExperienceResponse[]      | No             | Only with `?expand=experiences`            |
| `companionsEnabled`      | boolean                   | Yes            | Whether a GM has granted this character access to **creating new** companions. `false` by default. Unlike `transformationEnabled`, this never hides a companion that already exists — see `references/companions-api.md`. |
| `companionGrantedHopeSlots` | integer                | Yes            | Bonus Hope slots granted by this character's active companions' "Light in the Dark" Training picks. Derived fresh on every read, never stored; `0` if none. |
| `companions`             | CompanionResponse[]       | No             | Only with `?expand=companions`. Active (non-soft-deleted) companions only. See `references/companions-api.md`. |
| `notes`                  | string                    | No             | Free-text markdown notes about the character. Server sanitizes embedded HTML and neutralizes dangerous URI schemes. **Private field**: omitted for a viewer who is neither the owner nor MODERATOR+, in addition to being omitted whenever the stored value is null. Max 10,000 chars. |
| `createdAt`              | datetime                  | Yes            | ISO 8601 format                            |
| `lastModifiedAt`         | datetime                  | Yes            | ISO 8601 format                            |
| `deletedAt`              | datetime                  | No             | Omitted if null (not soft-deleted)         |

#### InventoryWeaponResponse

| Field      | Type           | Always Present | Notes                                          |
|------------|----------------|----------------|-------------------------------------------------|
| `id`       | long           | Yes            | Linking entity ID                               |
| `weaponId` | long           | Yes            | Referenced weapon ID                            |
| `equipped` | boolean        | Yes            | Whether this weapon is equipped                 |
| `slot`     | string         | No             | `"PRIMARY"` or `"SECONDARY"`. Omitted if null   |
| `weapon`   | WeaponResponse | No             | Only with `?expand=inventoryWeapons`            |

#### InventoryArmorResponse

| Field      | Type          | Always Present | Notes                                          |
|------------|---------------|----------------|-------------------------------------------------|
| `id`       | long          | Yes            | Linking entity ID                               |
| `armorId`  | long          | Yes            | Referenced armor ID                             |
| `equipped` | boolean       | Yes            | Whether this armor is equipped                  |
| `armor`    | ArmorResponse | No             | Only with `?expand=inventoryArmors`             |

#### InventoryLootResponse

| Field    | Type         | Always Present | Notes                                          |
|----------|--------------|----------------|-------------------------------------------------|
| `id`     | long         | Yes            | Linking entity ID                               |
| `lootId` | long         | Yes            | Referenced loot ID                              |
| `loot`   | LootResponse | No             | Only with `?expand=inventoryItems`              |

### PagedResponse\<T\>

| Field           | Type    | Description                              |
|-----------------|---------|------------------------------------------|
| `content`       | T[]     | Items for the current page               |
| `totalElements` | long    | Total items across all pages             |
| `totalPages`    | integer | Total number of pages                    |
| `currentPage`   | integer | Current page number (zero-based)         |
| `pageSize`      | integer | Number of items per page                 |

### LevelUpRequest

Request body for the `POST /api/dh/character-sheets/{id}/level-up` endpoint.

| Field                      | Type                       | Required | Validation / Notes                                                     |
|----------------------------|----------------------------|----------|------------------------------------------------------------------------|
| `advancements`             | AdvancementChoice[]        | Yes      | At least 1 item (`@Size(min=1)`). The `cost` of the player-chosen entries (any type other than `FEATURE_DOMAIN_CARD`) must add up to exactly 2: a single entry for `BOOST_PROFICIENCY` or `MULTICLASS`, otherwise two entries. Applied in list order, so a specialization must come before its mastery. Additional `FEATURE_DOMAIN_CARD` entries may be appended when a subclass feature's `BONUS_DOMAIN_CARD_SELECTIONS` modifier grants bonus cards. |
| `newExperienceDescription` | string                     | Cond.    | Required at tier transitions (levels 2, 5, 8). Description for the new experience created during tier achievement. |
| `newDomainCardId`          | long                       | Yes      | ID of the domain card to add in Step 4. Must be from an accessible domain, within that domain's `domainAccess.maxLevel`, and not already owned. Domains gained by a `MULTICLASS` in the same request count. |
| `equipNewDomainCard`       | boolean                    | No       | Default `false`. Whether to equip the new domain card (equipped count must not exceed 5). |
| `unequipDomainCardId`      | long                       | No       | ID of a currently equipped domain card to unequip, to make room when at 5 equipped. |
| `trades`                   | DomainCardTradeRequest[]   | No       | Optional domain card trade. At most 1 entry.                           |
| `companionTrainings`       | CompanionTrainingChoice[]  | Cond.    | Training picks for eligible companions. Every eligible companion (active, `advancesOnLevelUp`, existed before this level-up) must have exactly as many entries here as its `picksAvailable` (see `CompanionLevelUpOptionsResponse`) — 1, plus a Beastbound Specialization/Mastery bonus if taken this same level-up. |
| `companionExperiences`     | CompanionExperienceGrant[] | Cond.    | The automatic Experience each eligible companion gains on a tier transition. Only consulted when this level-up crosses a tier boundary; silently ignored otherwise. Exactly one entry required per eligible companion on a tier transition. |
| `newCompanionId`           | long                       | No       | ID of a companion this level-up granted, set by the frontend's two-phase submit (create the companion via `POST /api/dh/companions` first, or reference an existing soft-deleted one to restore). Only valid when one of `advancements` is a `MULTICLASS` choice whose target subclass card's foundation carries the "Companion" feature. Covers both a fresh companion (`origin = MANUAL`, promoted to `SUBCLASS_FEATURE`) and a soft-deleted one being restored (`origin` already `SUBCLASS_FEATURE`, matching `originSubclassCardId`). |

### CompanionTrainingChoice

One companion Training pick, included in `LevelUpRequest.companionTrainings`.

| Field                | Type                     | Required                        | Notes |
|-----------------------|--------------------------|----------------------------------|-------|
| `companionId`         | long                      | Yes                              | The companion this pick applies to. Must be eligible. |
| `option`              | CompanionTrainingOption   | Yes                              | See `CompanionTrainingOption` in `companions-api.md`. |
| `viciousAxis`         | ViciousAxis               | Required iff `option == VICIOUS` | `DAMAGE_DIE` or `RANGE`, and that axis must not already be at its ladder cap. |
| `targetExperienceId`  | long                      | Required iff `option == INTELLIGENT` | Must belong to the target companion, and be an Experience that existed before this level-up (a companion's own brand-new tier Experience cannot be targeted in the same level-up). |

Cap enforcement (`CompanionTrainingValidator.validatePick`, shared with the manual `POST /api/dh/companions/{id}/trainings` endpoint) is per-companion-lifetime, not per-tier, and accounts for every pick already made in the same request.

### CompanionExperienceGrant

The automatic Experience grant for one companion on a tier transition, included in `LevelUpRequest.companionExperiences`.

| Field         | Type   | Required | Notes |
|----------------|--------|----------|-------|
| `companionId` | long   | Yes      | The companion gaining the new Experience. Must be eligible. |
| `description` | string | Yes      | Not blank. Rejected if the companion already has 5 Experiences (the printed cap). |

### AdvancementChoice

One of the advancement choices included in a `LevelUpRequest`.

| Field                       | Type    | Required     | Validation / Notes                                                              |
|-----------------------------|---------|--------------|---------------------------------------------------------------------------------|
| `type`                      | AdvancementType | Yes  | The advancement type to apply. Must be available in the target tier.             |
| `traits`                    | Trait[] | BOOST_TRAITS | Exactly 2 different traits. Must be unmarked, except during tier transitions at levels 5 and 8 where marks are cleared. |
| `experienceIds`             | long[]  | BOOST_EXPERIENCES | Exactly 2 different experience IDs belonging to the character.             |
| `boostNewExperience`        | boolean | No           | `false`. When `true`, automatically includes the newly created tier transition experience as the second boost target. Only valid during tier transitions with BOOST_EXPERIENCES. |
| `domainCardId`              | long    | GAIN_DOMAIN_CARD / FEATURE_DOMAIN_CARD | ID of a domain card not already owned, within its domain's `maxLevel`. For GAIN_DOMAIN_CARD also within the open slot's cap (`gainDomainCardLevelCaps`; two such choices in one request must fit the first two caps, in either order). |
| `equipDomainCard`           | boolean | No           | Default `false`. For GAIN_DOMAIN_CARD and FEATURE_DOMAIN_CARD: whether to equip the gained card.        |
| `subclassCardId`            | long    | UPGRADE_SUBCLASS / MULTICLASS | For UPGRADE_SUBCLASS: ID of the next-level subclass card in a path the character already has. For MULTICLASS: ID of a FOUNDATION-level subclass card from a class the character doesn't already have. |
| `multiclassDomainId`        | long    | MULTICLASS   | The one domain to gain from the new class. Must belong to that class and not already be accessible. |

**Field usage by AdvancementType:**

| AdvancementType     | Required Fields                                           |
|---------------------|-----------------------------------------------------------|
| `BOOST_TRAITS`      | `traits` (2 Trait values)                                 |
| `GAIN_HP`           | None (type only)                                          |
| `GAIN_STRESS`       | None (type only)                                          |
| `BOOST_EXPERIENCES` | `experienceIds` (2 experience IDs), optionally `boostNewExperience`. When `boostNewExperience` is `true`, only 1 `experienceId` is required. |
| `GAIN_DOMAIN_CARD`  | `domainCardId`, optionally `equipDomainCard`              |
| `BOOST_EVASION`     | None (type only)                                          |
| `UPGRADE_SUBCLASS`  | `subclassCardId`                                          |
| `BOOST_PROFICIENCY` | None (type only). Fills both slots.                       |
| `MULTICLASS`        | `subclassCardId` (must be a FOUNDATION-level card), `multiclassDomainId`. Fills both slots. |
| `FEATURE_DOMAIN_CARD` | `domainCardId`, optionally `equipDomainCard` (fills no slot and does not count towards the `GAIN_DOMAIN_CARD` limit; not returned by `getLevelUpOptions` — injected by the client when a subclass feature has a `BONUS_DOMAIN_CARD_SELECTIONS` modifier) |
| `UPGRADE_COMBO_DIE` | None (type only). Brawler resource. Requires the character to have a class with a class feature named "Combo Strike" — rejected with a 400 otherwise, and omitted from `getLevelUpOptions` for such characters. Steps `comboDie` up exactly one die size (`D4`→`D6`→`D8`→`D10`→`D12`→`D20`, defaulting from unset to `D4` first). Once per tier (min tier 1). Rejected with a 400 if the die is already at `D20`. This is the **only** way to set `comboDie` — it is not writable via `PUT /api/dh/character-sheets/{id}`. |

### DomainCardTradeRequest

Trades one owned domain card for one new card during level-up. Only one trade is allowed per level-up.

| Field                  | Type   | Required | Validation / Notes                                                          |
|------------------------|--------|----------|-----------------------------------------------------------------------------|
| `tradeOutCardIds`        | long[] | Yes    | Exactly 1 ID: the owned domain card to give up.     |
| `tradeInCardIds`         | long[] | Yes    | Exactly 1 ID: the domain card to receive. Its level must not exceed the traded-out card's level or its domain's `maxLevel`, and it must not already be owned. |
| `equipTradedInCardIds`   | long[] | No     | Subset of `tradeInCardIds` to equip. Total equipped count must not exceed 5 after all operations. |

### LevelUpOptionsResponse

Returned by `GET /api/dh/character-sheets/{id}/level-up-options`.

| Field                    | Type                      | Description                                                         |
|--------------------------|---------------------------|---------------------------------------------------------------------|
| `currentLevel`           | integer                   | Character's current level                                           |
| `nextLevel`              | integer                   | Level the character will reach after level-up                       |
| `currentTier`            | integer                   | Tier for the current level                                          |
| `nextTier`               | integer                   | Tier for the next level                                             |
| `tierTransition`         | boolean                   | `true` if leveling up crosses a tier boundary (levels 2, 5, 8)     |
| `availableAdvancements`  | AvailableAdvancement[]    | List of advancement types available for the next level-up. Excludes `FEATURE_DOMAIN_CARD` always, and `UPGRADE_COMBO_DIE` unless the character has the "Combo Strike" class feature. |
| `domainCardLevelCap`     | integer                   | Highest domain card level allowed; always equal to `nextLevel`.     |
| `gainDomainCardLevelCap` | integer (nullable)        | Highest card level for the next `GAIN_DOMAIN_CARD` pick. Tier 2 slots take cards up to level 4, tier 3 slots up to level 7, tier 4 slots any level, never above `nextLevel`. `null` when no slot is open. |
| `gainDomainCardLevelCaps`| integer[]                 | One cap per remaining `GAIN_DOMAIN_CARD` pick, highest open slot first; the first entry equals `gainDomainCardLevelCap`. Empty when no slot is open. |
| `accessibleDomainIds`    | long[]                    | IDs of domains accessible to the character (determined by subclass paths) |
| `domainAccess`           | DomainAccess[]            | `{ domainId, maxLevel }` for each accessible domain. `maxLevel` is `nextLevel`, or half of it rounded up for a domain gained by multiclassing. |
| `equippedDomainCardCount`| integer                   | Number of currently equipped domain cards                           |
| `maxEquippedDomainCards` | integer                   | Maximum equipped domain cards (always 5)                            |
| `companionTraining`      | CompanionLevelUpOptionsResponse[] | Training options for every eligible companion. Empty if the character has no eligible companions. |
| `restorableCompanions`   | CompanionResponse[]       | Soft-deleted, `origin = SUBCLASS_FEATURE` companions on this sheet that could be restored if the granting subclass path is re-taken via a `MULTICLASS` advancement this level-up. The frontend matches these against whichever subclass card the player picks -- the backend does not enumerate available multiclass targets anywhere. See `CompanionResponse` in `companions-api.md`. |

#### AvailableAdvancement (nested in LevelUpOptionsResponse)

| Field                  | Type                | Description                                                        |
|------------------------|---------------------|--------------------------------------------------------------------|
| `type`                 | AdvancementType     | The advancement type                                               |
| `description`          | string              | Short player-facing description                                    |
| `cost`                 | integer             | Slots this option fills: 2 for `BOOST_PROFICIENCY` and `MULTICLASS`, otherwise 1 |
| `limitPerTier`         | integer             | How many picks each tier adds                                      |
| `usedInTier`           | integer             | Picks already made during the target tier                          |
| `remaining`            | integer             | How many more times this can be picked, including picks left over from earlier tiers. `UPGRADE_COMBO_DIE` does not carry over. |
| `mutuallyExclusiveWith`| AdvancementType[]   | Types whose use takes away one tier's option of this one. Empty array if none. |
| `unavailableReason`    | string (nullable)   | Player-facing reason, set only when `remaining` is 0               |

#### CompanionLevelUpOptionsResponse (nested in LevelUpOptionsResponse)

One entry per companion eligible to advance this level-up (active, `advancesOnLevelUp`, existed before this level-up).

| Field              | Type                              | Description |
|---------------------|------------------------------------|--------------|
| `companionId`       | long                                | The companion's id |
| `name`               | string                              | The companion's name |
| `currentStats`       | CompanionResponse                   | The companion's current derived and base stats (see `companions-api.md`). `experiences` is always included here: its IDs are the valid `targetExperienceId` values for the `INTELLIGENT` option |
| `availableOptions`   | AvailableCompanionTrainingOption[]  | Every `CompanionTrainingOption` and how many times it can still be selected |
| `picksAvailable`     | integer                             | **Always `1` here.** This endpoint runs before the player has chosen their advancements for the level-up, so the `+1`/`+2` bonus from taking a Beastbound Specialization/Mastery card this same level-up cannot be known yet. The frontend recomputes this reactively once the Advancements step is filled in; `POST .../level-up`'s validation is the authoritative check on submit. |

#### AvailableCompanionTrainingOption (nested in CompanionLevelUpOptionsResponse)

| Field         | Type                     | Description |
|----------------|---------------------------|--------------|
| `option`       | CompanionTrainingOption   | The Training option |
| `remaining`    | integer                    | How many more times this option can still be selected by this companion |

### LevelUpResponse

Returned by `POST /api/dh/character-sheets/{id}/level-up`.

| Field              | Type                    | Description                                                       |
|--------------------|-------------------------|-------------------------------------------------------------------|
| `characterSheet`   | CharacterSheetResponse  | The updated character sheet after all level-up changes are applied |
| `advancementLogId` | long                    | ID of the created advancement log entry (used internally for undo)|
| `appliedChanges`   | string[]                | Human-readable summary of all changes applied during the level-up |

---

## Expanded Nested Types

### UserResponse

Returned when expanding `owner`.

| Field               | Type     | Notes                            |
|---------------------|----------|----------------------------------|
| `id`                | long     | --                               |
| `username`          | string   | --                               |
| `role`              | string   | `USER`, `MODERATOR`, `ADMIN`, `OWNER` |
| `email`             | string   | --                               |
| `avatarUrl`         | string   | Omitted if null                  |
| `timezone`          | string   | Omitted if null                  |
| `createdAt`         | datetime | --                               |
| `lastModifiedAt`    | datetime | --                               |

### ExperienceResponse

Returned when expanding `experiences`.

| Field              | Type     | Notes                            |
|--------------------|----------|----------------------------------|
| `id`               | long     | --                               |
| `characterSheetId` | long     | --                               |
| `createdById`      | long     | --                               |
| `description`      | string   | e.g., "Survived dragon attack"   |
| `modifier`         | integer  | Typically +2                     |
| `createdAt`        | datetime | --                               |
| `lastModifiedAt`   | datetime | --                               |

### WeaponResponse

Returned within `InventoryWeaponResponse` when expanding `inventoryWeapons`. All fields are populated when the weapon is expanded from a character sheet.

Add `?expand=features` to also expand feature objects within the weapon. Add `?expand=expansion` to expand the expansion object. Add `?expand=features,modifiers` to also expand modifiers within each feature.

| Field              | Type                        | Notes                                                         |
|--------------------|-----------------------------|---------------------------------------------------------------|
| `id`               | long                        | --                                                            |
| `name`             | string                      | --                                                            |
| `expansionId`      | long                        | Omitted if null                                               |
| `expansion`        | ExpansionResponse           | Only with `?expand=expansion`; omitted otherwise              |
| `tier`             | integer                     | 1-4                                                           |
| `isOfficial`       | boolean                     | --                                                            |
| `isPrimary`        | boolean                     | --                                                            |
| `trait`            | Trait enum                  | Attack trait                                                  |
| `range`            | Range enum                  | --                                                            |
| `burden`           | Burden enum                 | --                                                            |
| `damage`           | DamageRollResponse          | --                                                            |
| `featureIds`       | long[]                      | Always present                                                |
| `features`         | FeatureResponse[]           | Only with `?expand=features`; omitted otherwise               |
| `originalWeaponId` | long                        | Omitted if null                                               |
| `createdAt`        | datetime                    | --                                                            |
| `lastModifiedAt`   | datetime                    | --                                                            |
| `deletedAt`        | datetime                    | Omitted if null                                               |

#### DamageRollResponse (nested in WeaponResponse)

| Field        | Type           | Notes                           |
|--------------|----------------|---------------------------------|
| `diceCount`  | integer        | Number of dice to roll          |
| `diceType`   | DiceType enum  | --                              |
| `modifier`   | integer        | Added to roll result            |
| `damageType` | DamageType enum| --                              |
| `notation`   | string         | e.g., "2d10+3 phy"             |

### ArmorResponse

Returned within `InventoryArmorResponse` when expanding `inventoryArmors`. All fields are populated when the armor is expanded from a character sheet.

Add `?expand=features` to also expand feature objects within the armor. Add `?expand=expansion` to expand the expansion object. Add `?expand=features,modifiers` to also expand modifiers within each feature.

| Field                | Type              | Notes                                                         |
|----------------------|-------------------|---------------------------------------------------------------|
| `id`                 | long              | --                                                            |
| `name`               | string            | --                                                            |
| `expansionId`        | long              | Omitted if null                                               |
| `expansion`          | ExpansionResponse | Only with `?expand=expansion`; omitted otherwise              |
| `tier`               | integer           | 1-4                                                           |
| `isOfficial`         | boolean           | --                                                            |
| `baseMajorThreshold` | integer           | --                                                            |
| `baseSevereThreshold`| integer           | --                                                            |
| `baseScore`          | integer           | --                                                            |
| `featureIds`         | long[]            | Always present                                                |
| `features`           | FeatureResponse[] | Only with `?expand=features`; omitted otherwise               |
| `originalArmorId`    | long              | Omitted if null                                               |
| `createdAt`          | datetime          | --                                                            |
| `lastModifiedAt`     | datetime          | --                                                            |
| `deletedAt`          | datetime          | Omitted if null                                               |

### CommunityCardResponse

Returned when expanding `communityCards`. All fields are populated when the card is expanded from a character sheet.

Add `?expand=features` to also expand feature objects on the card. Add `?expand=costTags` to expand cost tag objects directly on the card (and within features if `features` is also expanded). Add `?expand=expansion` to expand the expansion object.

| Field               | Type                    | Notes                                                         |
|---------------------|-------------------------|---------------------------------------------------------------|
| `id`                | long                    | --                                                            |
| `name`              | string                  | --                                                            |
| `description`       | string                  | --                                                            |
| `cardType`          | CardType enum           | Always `COMMUNITY`                                            |
| `expansionId`       | long                    | Omitted if null                                               |
| `expansion`         | ExpansionResponse       | Only with `?expand=expansion`; omitted otherwise              |
| `isOfficial`        | boolean                 | --                                                            |
| `backgroundImageUrl`| string                  | Omitted if null                                               |
| `featureIds`        | long[]                  | Always present                                                |
| `features`          | FeatureResponse[]       | Only with `?expand=features`; omitted otherwise               |
| `costTagIds`        | long[]                  | Always present                                                |
| `costTags`          | CardCostTagResponse[]   | Only with `?expand=costTags`; omitted otherwise               |
| `createdAt`         | datetime                | --                                                            |
| `lastModifiedAt`    | datetime                | --                                                            |
| `deletedAt`         | datetime                | Omitted if null                                               |

### AncestryCardResponse

Returned when expanding `ancestryCards`. All fields are populated when the card is expanded from a character sheet.

Add `?expand=features` to also expand feature objects on the card. Add `?expand=costTags` to expand cost tag objects directly on the card (and within features if `features` is also expanded). Add `?expand=expansion` to expand the expansion object.

| Field               | Type                    | Notes                                                         |
|---------------------|-------------------------|---------------------------------------------------------------|
| `id`                | long                    | --                                                            |
| `name`              | string                  | --                                                            |
| `description`       | string                  | --                                                            |
| `cardType`          | CardType enum           | Always `ANCESTRY`                                             |
| `expansionId`       | long                    | Omitted if null                                               |
| `expansion`         | ExpansionResponse       | Only with `?expand=expansion`; omitted otherwise              |
| `isOfficial`        | boolean                 | --                                                            |
| `backgroundImageUrl`| string                  | Omitted if null                                               |
| `featureIds`        | long[]                  | Always present                                                |
| `features`          | FeatureResponse[]       | Only with `?expand=features`; omitted otherwise               |
| `costTagIds`        | long[]                  | Always present                                                |
| `costTags`          | CardCostTagResponse[]   | Only with `?expand=costTags`; omitted otherwise               |
| `createdAt`         | datetime                | --                                                            |
| `lastModifiedAt`    | datetime                | --                                                            |
| `deletedAt`         | datetime                | Omitted if null                                               |

### SubclassCardResponse

Returned when expanding `subclassCards`. All fields are populated when the card is expanded from a character sheet.

Add `?expand=features` to also expand feature objects on the card. Add `?expand=costTags` to expand cost tag objects directly on the card (and within features if `features` is also expanded). Add `?expand=expansion` to expand the expansion object.

| Field                | Type                    | Notes                                                         |
|----------------------|-------------------------|---------------------------------------------------------------|
| `id`                 | long                    | --                                                            |
| `name`               | string                  | --                                                            |
| `description`        | string                  | --                                                            |
| `cardType`           | CardType enum           | Always `SUBCLASS`                                             |
| `expansionId`        | long                    | Omitted if null                                               |
| `expansion`          | ExpansionResponse       | Only with `?expand=expansion`; omitted otherwise              |
| `expansionName`      | string                  | --                                                            |
| `isOfficial`         | boolean                 | --                                                            |
| `backgroundImageUrl` | string                  | Omitted if null                                               |
| `featureIds`         | long[]                  | Always present                                                |
| `features`           | FeatureResponse[]       | Only with `?expand=features`; omitted otherwise               |
| `costTagIds`         | long[]                  | Always present                                                |
| `costTags`           | CardCostTagResponse[]   | Only with `?expand=costTags`; omitted otherwise               |
| `associatedClassId`  | long                    | --                                                            |
| `associatedClassName`| string                  | --                                                            |
| `subclassPathId`     | long                    | --                                                            |
| `subclassPathName`   | string                  | --                                                            |
| `domainNames`        | string[]                | --                                                            |
| `domainIds`          | long[]                  | --                                                            |
| `spellcastingTrait`  | TraitInfo               | Null if no spellcasting                                       |
| `level`              | SubclassLevel enum      | --                                                            |
| `createdAt`          | datetime                | --                                                            |
| `lastModifiedAt`     | datetime                | --                                                            |
| `deletedAt`          | datetime                | Omitted if null                                               |

### LootResponse

Returned when expanding `inventoryItems`. All fields are populated when the loot item is expanded from a character sheet.

Add `?expand=features` to also expand feature objects within the loot item. Add `?expand=expansion` to expand the expansion object. Add `?expand=features,modifiers` to also expand modifiers within each feature.

| Field            | Type              | Notes                                                         |
|------------------|-------------------|---------------------------------------------------------------|
| `id`             | long              | --                                                            |
| `name`           | string            | --                                                            |
| `expansionId`    | long              | Omitted if null                                               |
| `expansion`      | ExpansionResponse | Only with `?expand=expansion`; omitted otherwise              |
| `tier`           | integer           | 1-4                                                           |
| `isOfficial`     | boolean           | --                                                            |
| `isConsumable`   | boolean           | --                                                            |
| `description`    | string            | --                                                            |
| `featureIds`     | long[]            | Always present                                                |
| `features`       | FeatureResponse[] | Only with `?expand=features`; omitted otherwise               |
| `originalLootId` | long              | Omitted if null                                               |
| `createdAt`      | datetime          | --                                                            |
| `lastModifiedAt` | datetime          | --                                                            |
| `deletedAt`      | datetime          | Omitted if null                                               |

### DomainCardResponse

Returned when expanding `domainCards`. All fields are populated when the card is expanded from a character sheet.

Add `?expand=features` to also expand feature objects on the card. Add `?expand=costTags` to expand cost tag objects directly on the card (and within features if `features` is also expanded). Add `?expand=expansion` to expand the expansion object.

| Field                | Type                    | Notes                                                         |
|----------------------|-------------------------|---------------------------------------------------------------|
| `id`                 | long                    | --                                                            |
| `name`               | string                  | --                                                            |
| `description`        | string                  | --                                                            |
| `cardType`           | CardType enum           | Always `DOMAIN`                                               |
| `expansionId`        | long                    | Omitted if null                                               |
| `expansion`          | ExpansionResponse       | Only with `?expand=expansion`; omitted otherwise              |
| `isOfficial`         | boolean                 | --                                                            |
| `backgroundImageUrl` | string                  | Omitted if null                                               |
| `featureIds`         | long[]                  | Always present                                                |
| `features`           | FeatureResponse[]       | Only with `?expand=features`; omitted otherwise               |
| `costTagIds`         | long[]                  | Always present                                                |
| `costTags`           | CardCostTagResponse[]   | Only with `?expand=costTags`; omitted otherwise               |
| `associatedDomainId` | long                    | --                                                            |
| `level`              | integer                 | Level requirement for the card                                |
| `recallCost`         | integer                 | Cost to recall/use this card (>= 0)                           |
| `type`               | DomainCardType enum     | `SPELL`, `GRIMOIRE`, `ABILITY`, `TRANSFORMATION`, or `WILD`   |
| `createdAt`          | datetime                | --                                                            |
| `lastModifiedAt`     | datetime                | --                                                            |
| `deletedAt`          | datetime                | Omitted if null                                               |

### FeatureResponse

Returned within expanded items and cards when `?expand=features` is used. Includes the full feature definition. Nested cost tags and modifiers can be further expanded with `?expand=costTags` and `?expand=modifiers` respectively.

| Field            | Type                        | Notes                                                         |
|------------------|-----------------------------|---------------------------------------------------------------|
| `id`             | long                        | --                                                            |
| `name`           | string                      | Omitted if null                                               |
| `description`    | string                      | Omitted if null                                               |
| `featureType`    | FeatureType enum            | e.g., `HOPE`, `ANCESTRY`, `CLASS`, `DOMAIN`, `ITEM`, etc.    |
| `expansionId`    | long                        | --                                                            |
| `expansion`      | ExpansionResponse           | Only with `?expand=expansion`; omitted otherwise              |
| `costTagIds`     | long[]                      | Always present                                                |
| `costTags`       | CardCostTagResponse[]       | Only with `?expand=costTags`; omitted otherwise               |
| `modifierIds`    | long[]                      | Always present                                                |
| `modifiers`      | FeatureModifierResponse[]   | Only with `?expand=modifiers`; omitted otherwise              |
| `createdAt`      | datetime                    | --                                                            |
| `lastModifiedAt` | datetime                    | --                                                            |
| `deletedAt`      | datetime                    | Omitted if null                                               |

### CardCostTagResponse

Returned within expanded cards and features when `?expand=costTags` is used.

| Field            | Type                | Notes                                                         |
|------------------|---------------------|---------------------------------------------------------------|
| `id`             | long                | --                                                            |
| `label`          | string              | Display label, e.g., `"3 Hope"`, `"1/session"`, `"Close range"` |
| `category`       | CostTagCategory enum| `COST`, `LIMITATION`, or `TIMING`                             |
| `createdAt`      | datetime            | --                                                            |
| `lastModifiedAt` | datetime            | --                                                            |
| `deletedAt`      | datetime            | Omitted if null                                               |

### FeatureModifierResponse

Returned within expanded features when `?expand=modifiers` is used (requires `?expand=features` to also be present).

| Field            | Type                    | Notes                                                         |
|------------------|-------------------------|---------------------------------------------------------------|
| `id`             | long                    | --                                                            |
| `target`         | ModifierTarget enum     | The character attribute this modifier affects                 |
| `operation`      | ModifierOperation enum  | `ADD`, `SET`, or `MULTIPLY`                                   |
| `value`          | integer                 | The numeric value used in the operation                       |
| `createdAt`      | datetime                | --                                                            |
| `lastModifiedAt` | datetime                | --                                                            |

### ExpansionResponse

Returned within expanded items, cards, and features when `?expand=expansion` is used.

| Field            | Type     | Notes |
|------------------|----------|-------|
| `id`             | long     | --    |
| `name`           | string   | --    |
| `isPublished`    | boolean  | --    |
| `createdAt`      | datetime | --    |
| `lastModifiedAt` | datetime | --    |

### ErrorResponse

| Field       | Type     | Description                    |
|-------------|----------|--------------------------------|
| `status`    | integer  | HTTP status code               |
| `error`     | string   | Error category                 |
| `message`   | string   | Human-readable message         |
| `path`      | string   | Request path                   |
| `timestamp` | datetime | When the error occurred         |

### ValidationErrorResponse

| Field         | Type              | Description                    |
|---------------|-------------------|--------------------------------|
| `status`      | integer           | Always `400`                   |
| `error`       | string            | Always `"Validation Failed"`   |
| `fieldErrors` | map<string,string>| Field name to error message    |
| `path`        | string            | Request path                   |
| `timestamp`   | datetime          | When the error occurred         |

---

## Enums

### Trait

The six core character traits in Daggerheart.

| Value       | Description                                        |
|-------------|----------------------------------------------------|
| `AGILITY`   | Quick reflexes, nimbleness, and coordination       |
| `STRENGTH`  | Raw physical power and endurance                   |
| `FINESSE`   | Precision, grace, and careful execution            |
| `INSTINCT`  | Intuition, awareness, and natural understanding    |
| `PRESENCE`  | Force of personality and social influence           |
| `KNOWLEDGE` | Learning, reasoning, and mental acuity             |

### CardType

| Value       | Description           |
|-------------|-----------------------|
| `ANCESTRY`  | Ancestry card type    |
| `COMMUNITY` | Community card type   |
| `SUBCLASS`  | Subclass card type    |
| `DOMAIN`    | Domain card type      |

### SubclassLevel

| Value            | Description                        |
|------------------|------------------------------------|
| `FOUNDATION`     | Foundation level subclass          |
| `SPECIALIZATION` | Specialization level subclass      |
| `MASTERY`        | Mastery level subclass             |

### Burden

| Value        | Description                      |
|--------------|----------------------------------|
| `ONE_HANDED` | Can be wielded with one hand     |
| `TWO_HANDED` | Requires both hands              |

### Range

| Value          | Description                           |
|----------------|---------------------------------------|
| `MELEE`        | Close-quarters, under 5 feet          |
| `VERY_CLOSE`   | Extended melee, 5-10 feet             |
| `CLOSE`        | Short throwing, 10-30 feet            |
| `FAR`          | Standard ranged, 30-100 feet          |
| `VERY_FAR`     | Long-range, 100-300 feet              |
| `OUT_OF_RANGE` | Beyond normal effectiveness, 300+ feet|

### DiceType

| Value | Sides | Code  |
|-------|-------|-------|
| `D4`  | 4     | `d4`  |
| `D6`  | 6     | `d6`  |
| `D8`  | 8     | `d8`  |
| `D10` | 10    | `d10` |
| `D12` | 12    | `d12` |
| `D20` | 20    | `d20` |

### DamageType

| Value      | Code  | Description                               |
|------------|-------|-------------------------------------------|
| `PHYSICAL` | `phy` | Physical damage from weapons/melee        |
| `MAGIC`    | `mag` | Magic damage from spells/abilities        |

### Role (for access control context)

| Value       | Description                          |
|-------------|--------------------------------------|
| `OWNER`     | Highest privilege                    |
| `ADMIN`     | Administrative access                |
| `MODERATOR` | Can bypass ownership checks          |
| `USER`      | Standard authenticated user          |

### FeatureType

| Value            | Description                 |
|------------------|-----------------------------|
| `HOPE`           | Hope feature type           |
| `ANCESTRY`       | Ancestry feature type       |
| `CLASS`          | Class feature type          |
| `COMMUNITY`      | Community feature type      |
| `DOMAIN`         | Domain feature type         |
| `ITEM`           | Item feature type           |
| `SUBCLASS`       | Subclass feature type       |
| `OTHER`          | Other feature type          |
| `TRANSFORMATION` | Transformation feature type |
| `ENVIRONMENT`    | Environment feature type    |
| `CAMPAIGN_FRAME` | Campaign frame feature type |
| `BEASTFORM`      | Beastform feature type      |
| `MARTIAL_STANCE` | Martial stance feature type |
| `ADVERSARY`      | Adversary feature type      |

### DomainCardType

| Value            | Description                  |
|------------------|------------------------------|
| `SPELL`          | Spell domain card            |
| `GRIMOIRE`       | Grimoire domain card         |
| `ABILITY`        | Ability domain card          |
| `TRANSFORMATION` | Transformation domain card   |
| `WILD`           | Wild domain card             |

### CostTagCategory

| Value        | Description                                                         |
|--------------|---------------------------------------------------------------------|
| `COST`       | Resource expenditure tags (e.g., "3 Hope", "1 Stress")              |
| `LIMITATION` | Restriction or requirement tags (e.g., "Close range")               |
| `TIMING`     | Frequency or action type tags (e.g., "1/session", "Action")         |

### ModifierTarget

| Value                   | Description                                         |
|-------------------------|-----------------------------------------------------|
| `AGILITY`               | Modifies the character's Agility trait score        |
| `STRENGTH`              | Modifies the character's Strength trait score       |
| `FINESSE`               | Modifies the character's Finesse trait score        |
| `INSTINCT`              | Modifies the character's Instinct trait score       |
| `PRESENCE`              | Modifies the character's Presence trait score       |
| `KNOWLEDGE`             | Modifies the character's Knowledge trait score      |
| `EVASION`               | Modifies the character's Evasion defense value      |
| `MAJOR_DAMAGE_THRESHOLD`| Modifies the character's Major damage threshold     |
| `SEVERE_DAMAGE_THRESHOLD`| Modifies the character's Severe damage threshold   |
| `HIT_POINT_MAX`         | Modifies the character's maximum Hit Points         |
| `STRESS_MAX`            | Modifies the character's maximum Stress capacity    |
| `HOPE_MAX`              | Modifies the character's maximum Hope               |
| `ARMOR_MAX`             | Modifies the character's maximum Armor slots        |
| `GOLD`                  | Modifies the character's starting Gold              |
| `ATTACK_ROLL`           | Modifies the character's attack roll result         |
| `DAMAGE_ROLL`           | Modifies the character's damage roll result         |
| `PRIMARY_DAMAGE_ROLL`   | Modifies the character's primary damage roll result |
| `ARMOR_SCORE`           | Modifies the character's armor score                |
| `BONUS_DOMAIN_CARD_SELECTIONS` | Declarative: grants extra domain card selections at level-up / character creation. Server does not enforce counts — the client reads it and injects `FEATURE_DOMAIN_CARD` advancement entries. |
| `BONUS_EXPERIENCE_MODIFIER`    | Declarative: grants a one-time +N bonus to a player-chosen existing experience at level-up / character creation. Server does not apply the bonus — the client reads it to prompt the player and writes the bonus into the chosen experience. |

### ModifierOperation

Evaluated in this order: SET first, then MULTIPLY, then ADD.

| Value      | Description                                             |
|------------|---------------------------------------------------------|
| `ADD`      | Adds the value to the target attribute                  |
| `SET`      | Sets the target attribute to the specified value        |
| `MULTIPLY` | Multiplies the target attribute by the specified value  |

---

## Database Constraints

The `character_sheets` table enforces these constraints at the database level:

| Constraint                          | Rule                                                |
|-------------------------------------|-----------------------------------------------------|
| `check_level_positive`              | `level >= 1`                                        |
| `check_severe_gte_major`            | `severe_damage_threshold >= major_damage_threshold`  |

The service layer also enforces `severe_damage_threshold >= major_damage_threshold`, returning `400 Bad Request` on violation.

### Marked vs. Max

The stored `*_max` columns (`armor_max`, `hit_point_max`, `stress_max`, `hope_max`) represent a character's **base** maximum. Equipped items and features can raise the effective maximum at runtime (e.g. a shield granting +1 armor max). The backend therefore allows `*_marked` to exceed the corresponding `*_max` — clients (the frontend) are the source of truth for the effective cap and submit `*_marked` values accordingly. The previous DB-level `*_marked <= *_max` constraints were removed in migration `V20260414170355941`.

The only exception: when an update request explicitly sets a `*_max` field to a value lower than the current `*_marked`, the service clamps `*_marked` down to the new max. A create request, or an update that does not touch `*_max`, never alters the submitted `*_marked` value.

**Focus is the one exception to "marked may exceed max."** Unlike HP/Stress/Hope/Armor, `focusMarked` is actively clamped server-side to `0..focusMax` every time it is set directly (not only when `focusMax` is lowered). `transformationTokens` is likewise always clamped to `0..6` regardless of any max field. These two resources have no equipment-driven "effective cap above the base" concept, so the stricter clamp is safe.

### Foreign Key Behavior

| Relationship            | On Delete     |
|-------------------------|---------------|
| `owner_id` -> `users`  | CASCADE       |
| `active_primary_weapon_id` -> `weapons` | SET NULL |
| `active_secondary_weapon_id` -> `weapons` | SET NULL |
| `active_armor_id` -> `armors` | SET NULL |
| `transformation_card_id` -> `transformation_cards` | (no action; cleared via `clearTransformationCard`) |
| `active_martial_stance_id` -> `martial_stances` | (no action; cleared via `clearActiveMartialStance`) |
| All join table references | CASCADE     |

### Sorting

List results are sorted by `createdAt` descending (newest first).
