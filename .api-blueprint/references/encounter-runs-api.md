# Encounter Runs API Reference

Base URL: `http://localhost:8080`

## Overview

An encounter run is the server-side live state for *playing* a fight, distinct from the saved `Encounter` it was started from. Starting a run snapshots the encounter's adversary instances into a run-owned copy, so editing the saved encounter mid-fight cannot corrupt a run already in progress. All live combat state -- marked HP/Stress, defeated, GM notes -- lives on those snapshot rows, never on the catalog `Adversary`, which two instances of the same adversary share.

**Campaign-free by design.** `campaignId` is nullable throughout. A campaign is an optional tag that widens who else can see and mutate a run (its game masters) -- it is never required to start or play one. A user who belongs to no campaign at all can start and run a standalone fight from end to end.

**Runs are deliberately top-level** (`/api/dh/encounter-runs/...`), not nested under campaigns -- a nested path would imply a campaign is required. Only starting a run is nested under its source encounter (`POST /api/dh/encounters/{id}/runs`), since that is the one action that always has an encounter as its subject.

**One active run per encounter.** An encounter has at most one active run in a campaign, and at most one per user outside campaigns. Starting it again returns that run, with its marks, instead of making a second one. Different encounters are never limited: a campaign can have several active at once. Data from before this rule may still hold two active runs for one encounter; a start then returns the newest, and both stay in the list.

**Hard delete.** Unlike `Encounter`, a run has no `deletedAt` -- discarding a run permanently removes it, matching `Countdown`'s treatment of ephemeral GM/session state rather than durable content.

**Authentication:** All endpoints require a valid JWT token in an `AUTH_TOKEN` HttpOnly cookie.

**Access Control:** A single rule, with no "GM mode" branch:
> A run is visible and mutable to the user who started it (`startedBy`), plus -- only when `campaignId` is set -- that campaign's game masters (delegated to `CampaignService.hasGameMasterAccess`), plus any MODERATOR/ADMIN/OWNER regardless of campaign tag.

For a standalone run (`campaignId` null) this collapses to owner-or-moderator-only, which is exactly what lets a user with no campaign at all start and play a run.

**Note:** Covered by `EncounterRunServiceTest` (unit) and `EncounterRunControllerIntegrationTest` (integration).

---

## Endpoints

### POST /api/dh/encounters/{encounterId}/runs

Starts a run of an encounter, or returns the active run it already has. **Omitting `campaignId` starts a standalone, campaign-free run.** The first of these that applies is returned:

| Request | 1. | 2. | 3. |
|---|---|---|---|
| With `campaignId` | The encounter's active run in that campaign, whoever started it | The caller's own active standalone run of the encounter, which now joins the campaign | A new run tagged to the campaign |
| Without `campaignId` | The caller's own active standalone run of the encounter | A new standalone run | |

A new run is a snapshot of the encounter's current adversary instances, its environment, its party size and its extra-damage adjustment (`adjustmentBonusDamage`). Editing the encounter afterwards changes none of them. Two starts at the same moment return the same run.

**Authorization:** Any user who can view the source encounter (delegated to `EncounterService.validateViewPermission` -- official/public encounters are open to anyone, private ones require the creator or MODERATOR+). With `campaignId`, also game master-level access to that campaign.

**Path Parameters:**

| Parameter   | Type | Description        |
|-------------|------|---------------------|
| encounterId | Long | The encounter to run|

**Request Body (optional; an absent or empty body starts a standalone run):**

```json
{
  "campaignId": null
}
```

| Field      | Type | Required | Description                                          |
|------------|------|----------|-------------------------------------------------------|
| campaignId | Long | No       | The campaign to run it in; must reference an active, non-ended campaign that the caller is a game master of |

**Response:** `201 Created`, also when an already active run is returned

```json
{
  "id": 1,
  "encounterId": 5,
  "encounterName": "Goblin Ambush",
  "environmentId": 9,
  "environment": {
    "id": 9,
    "name": "Collapsing Bridge",
    "tier": 1,
    "environmentType": "TRAVERSAL",
    "difficulty": 11,
    "features": [
      {"id": 31, "name": "Rotten Planks - Reaction", "description": "...", "featureType": "OTHER", "expansionId": 1}
    ]
  },
  "campaignId": null,
  "startedById": 12,
  "status": "ACTIVE",
  "partySize": 4,
  "adjustmentBonusDamage": false,
  "startedAt": "2026-08-02T21:00:00",
  "adversaries": [
    {
      "id": 1,
      "adversaryId": 7,
      "adversary": {
        "id": 7,
        "name": "Goblin Scout",
        "tier": 1,
        "adversaryType": "STANDARD",
        "difficulty": 11,
        "majorThreshold": 5,
        "severeThreshold": 10,
        "hitPointMax": 6,
        "stressMax": 3,
        "attackModifier": 1,
        "weaponName": "Shortbow",
        "attackRange": "FAR",
        "damage": {"diceCount": 1, "diceType": "D6", "modifier": 2, "damageType": "PHYSICAL", "notation": "1d6+2 phy"},
        "experienceIds": [3],
        "experiences": [
          {"id": 3, "description": "Ambush Tactics", "modifier": 2}
        ],
        "featureIds": [14],
        "features": [
          {"id": 14, "name": "Group Attack - Action", "description": "Spend a Fear to have this and up to two other Goblin Scouts attack as a group...", "featureType": "ADVERSARY", "expansionId": 1, "costTagIds": [], "modifierIds": []}
        ]
      },
      "label": "Archer A",
      "tierOverride": null,
      "hitPointsMarked": 0,
      "hitPointMax": 6,
      "stressMarked": 0,
      "stressMax": 3,
      "isDefeated": false,
      "note": null,
      "tokens": 0,
      "spotlightsTaken": 0,
      "conditions": [],
      "displayOrder": 0
    }
  ],
  "createdAt": "2026-08-02T21:00:00",
  "lastModifiedAt": "2026-08-02T21:00:00"
}
```

**Error Responses:**
- `400 Bad Request` -- `campaignId` references an ended campaign
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- `campaignId` given but caller lacks game master access to it
- `404 Not Found` -- Encounter does not exist or user cannot view it; or `campaignId` does not reference an active campaign

---

### GET /api/dh/encounter-runs/{runId}

Retrieves a single run. **Every instance's full adversary stat block is always expanded, including `features` and `experiences`** -- a GM needs the whole card (Passives, Actions, Reactions, and Experiences) to actually play the fight, so none of it is gated behind an `?expand=` parameter. The environment's stat block is included for the same reason.

**Authorization:** `startedBy`, that campaign's GMs (if tagged), or MODERATOR+

**Path Parameters:**

| Parameter | Type | Description |
|-----------|------|--------------|
| runId     | Long | The run ID   |

**Response:** `200 OK` -- shape as above (POST response)

**Error Responses:**
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- Caller lacks access to the run
- `404 Not Found` -- Run does not exist

---

### GET /api/dh/encounter-runs

Lists the runs visible to the caller, newest first. Runs of deleted encounters are left out. The stat blocks of the adversaries and the environment are **not** included here, to keep a multi-run listing lightweight.

**Authorization:**
- No `campaignId` -- any authenticated user (returns only their own runs)
- With `campaignId` -- requires game master-level access to that campaign

**Query Parameters:**

| Parameter  | Type              | Description                                                              |
|------------|-------------------|----------------------------------------------------------------------------|
| status     | ACTIVE\|COMPLETED | Optional filter                                                          |
| campaignId | Long              | Optional. **Omitting it lists the caller's own runs** (standalone page's "resume" list); providing it lists that campaign's tagged runs (the GM screen panel) |

**Response:** `200 OK`

```json
[
  {
    "id": 1,
    "encounterId": 5,
    "encounterName": "Goblin Ambush",
    "environmentId": 9,
    "campaignId": null,
    "startedById": 12,
    "status": "ACTIVE",
    "partySize": 4,
    "adjustmentBonusDamage": false,
    "startedAt": "2026-08-02T21:00:00",
    "adversaries": [
      {"id": 1, "adversaryId": 7, "label": "Archer A", "hitPointsMarked": 0, "hitPointMax": 6,
       "stressMarked": 0, "stressMax": 3, "isDefeated": false, "tokens": 0, "spotlightsTaken": 1,
       "conditions": [{"id": 4, "name": "Vulnerable"}], "displayOrder": 0}
    ],
    "createdAt": "2026-08-02T21:00:00",
    "lastModifiedAt": "2026-08-02T21:00:00"
  }
]
```

`encounterName` and `environmentId` are cheap scalars (no per-run query) so, unlike the stat blocks, they are **not** gated behind the single-run endpoint -- they appear on the list response too. The adversaries of every listed run are loaded in the same query, and their conditions in one more.

**Error Responses:**
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- `campaignId` given but caller lacks game master access to it
- `404 Not Found` -- `campaignId` given but does not reference an active campaign

---

### PATCH /api/dh/encounter-runs/{runId}/adversaries/{instanceId}

Updates a single adversary instance's live state within a run: marked HP/Stress, tokens, spotlights taken, defeated, and/or note. **Partial update** -- a null/omitted field is left unchanged. Every provided field is an **absolute value, never a delta** (a run has no version to check, unlike a campaign's GM notes; absolute values are how concurrent GM clicks or two open tabs resolve to last-write-wins instead of compounding). The instance's row is locked during the update, so two requests that change **different** fields of one instance at the same moment both keep their change.

**Authorization:** `startedBy`, that campaign's GMs (if tagged), or MODERATOR+

**Path Parameters:**

| Parameter  | Type | Description                        |
|------------|------|--------------------------------------|
| runId      | Long | The run ID                          |
| instanceId | Long | The run adversary instance ID       |

**Request Body:**

```json
{
  "hitPointsMarked": 4,
  "stressMarked": 2,
  "isDefeated": false,
  "note": "Flanking the party's rogue",
  "tokens": 1,
  "spotlightsTaken": 1
}
```

**Field Validation:**

| Field           | Type    | Constraints                                                        |
|-----------------|---------|-----------------------------------------------------------------------|
| hitPointsMarked | Integer | >= 0. **Clamped** (not rejected) to the adversary's `hitPointMax` if it exceeds it |
| stressMarked    | Integer | >= 0. **Clamped** to the adversary's `stressMax` if it exceeds it     |
| isDefeated      | Boolean | -                                                                     |
| note            | String  | Max 2000 characters; stored as typed                                 |
| tokens          | Integer | >= 0 (400 if negative). **No maximum** -- unlike `hitPointsMarked`/`stressMarked` there is no ceiling to clamp against (Daggerheart Core ch. 4, "Adversary Tokens"; Hope & Fear's `Pool` can hold any number) |
| spotlightsTaken | Integer | >= 0 (400 if negative). How many times the instance was spotlighted in the current GM turn: send one more to mark, one less to unmark. **No maximum**: the server does not enforce how many spotlights an adversary may take |

**Response:** `200 OK` -- the full updated run (same shape as `GET /api/dh/encounter-runs/{runId}`)

**Error Responses:**
- `400 Bad Request` -- Negative `hitPointsMarked`/`stressMarked`; note over 2000 characters; the run is already `COMPLETED`; or the run's tagged campaign has ended
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- Caller lacks access to the run
- `404 Not Found` -- Run or instance does not exist, or the instance does not belong to the run. Also the answer for an instance ID from before a reset

---

### POST /api/dh/encounter-runs/{runId}/adversaries/{instanceId}/conditions

Puts a condition on one instance: one from the conditions catalogue, or a name of the GM's own. A condition does not stack, so one that is already on the instance under the same name, in any case, is not added again and the answer is still `200`.

**Authorization:** `startedBy`, that campaign's GMs (if tagged), or MODERATOR+

**Request Body:** exactly one of the two

```json
{"name": "Vulnerable"}
```

| Field       | Type   | Description |
|-------------|--------|-------------|
| conditionId | Long   | ID of a condition in the catalogue (`GET /api/dh/conditions`) |
| name        | String | Max 100 characters; surrounding spaces are removed |

**Response:** `200 OK` -- the full updated run

**Error Responses:**
- `400 Bad Request` -- Neither or both fields sent; `name` blank or too long; the run is completed; or its tagged campaign has ended
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- Caller lacks access to the run
- `404 Not Found` -- Run does not exist; the instance is not in it; or the condition does not exist or was deleted

---

### DELETE /api/dh/encounter-runs/{runId}/adversaries/{instanceId}/conditions/{runConditionId}

Takes a condition off one instance. `runConditionId` is the `id` from the instance's `conditions`, not the catalogue ID. If that condition is already gone, nothing changes and the answer is still `200`.

**Authorization:** `startedBy`, that campaign's GMs (if tagged), or MODERATOR+

**Response:** `200 OK` -- the full updated run

**Error Responses:**
- `400 Bad Request` -- The run is completed, or its tagged campaign has ended
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- Caller lacks access to the run
- `404 Not Found` -- Run does not exist, or the instance is not in it

---

### POST /api/dh/encounter-runs/{runId}/adversaries

Adds reinforcements to an active run. The new instances go at the end of the list, with nothing marked, and the instances already there keep their places. The saved encounter is not changed, so a reset takes the added instances out again.

**Authorization:** `startedBy`, that campaign's GMs (if tagged), or MODERATOR+. The caller must also be able to view the adversary: official, public, their own, or MODERATOR+.

**Request Body:**

```json
{
  "adversaryId": 7,
  "count": 4,
  "label": "Late arrival",
  "tierOverride": null
}
```

| Field        | Type    | Required | Description |
|--------------|---------|----------|-------------|
| adversaryId  | Long    | Yes      | The catalog adversary to add |
| count        | Integer | No       | How many instances to add, 1 to 12. Default 1. Use the run's `partySize` to add a whole group of Minions at once |
| label        | String  | No       | Max 100 characters; given to every instance added by this request |
| tierOverride | Integer | No       | Retier target, 1 to 4 |

**Response:** `200 OK` -- the full updated run (same shape as `GET /api/dh/encounter-runs/{runId}`)

**Error Responses:**
- `400 Bad Request` -- Missing `adversaryId`; `count` or `tierOverride` out of range; `label` too long; the run is completed; or its tagged campaign has ended
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- Caller lacks access to the run
- `404 Not Found` -- Run does not exist; or the adversary does not exist, was deleted, or the caller cannot view it

---

### DELETE /api/dh/encounter-runs/{runId}/adversaries/{instanceId}

Takes one instance out of an active run, along with its marks, note and conditions. The other instances keep their places. Removing the last one leaves a run with an empty `adversaries` list. The saved encounter is not changed, so a reset brings back an instance that came from it.

**Authorization:** `startedBy`, that campaign's GMs (if tagged), or MODERATOR+

**Response:** `200 OK` -- the full updated run

**Error Responses:**
- `400 Bad Request` -- The run is completed, or its tagged campaign has ended
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- Caller lacks access to the run
- `404 Not Found` -- Run does not exist, or the instance is not in it (including one already removed)

---

### POST /api/dh/encounter-runs/{runId}/end-gm-turn

Ends the GM turn: sets `spotlightsTaken` to 0 on every instance of an active run. Nothing else changes. Sending it twice does no harm.

**Authorization:** `startedBy`, that campaign's GMs (if tagged), or MODERATOR+

**Response:** `200 OK` -- the full updated run

**Error Responses:**
- `400 Bad Request` -- The run is completed, or its tagged campaign has ended
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- Caller lacks access to the run
- `404 Not Found` -- Run does not exist

---

### POST /api/dh/encounter-runs/{runId}/complete

Marks a run complete: sets `status` to `COMPLETED` and stamps `endedAt`.

**Authorization:** `startedBy`, that campaign's GMs (if tagged), or MODERATOR+

**Response:** `200 OK` -- the completed run

**Error Responses:**
- `400 Bad Request` -- The run is already completed, or its tagged campaign has ended
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- Caller lacks access to the run
- `404 Not Found` -- Run does not exist

---

### POST /api/dh/encounter-runs/{runId}/reopen

Makes a completed run active again: sets `status` to `ACTIVE` and clears `endedAt`. Marks, notes, tokens, spotlights and conditions stay as they were.

**Authorization:** `startedBy`, that campaign's GMs (if tagged), or MODERATOR+

**Response:** `200 OK` -- the reopened run

**Error Responses:**
- `400 Bad Request` -- The run is already active; its encounter already has another active run in the same place (the same campaign, or the same user's standalone runs); its encounter was deleted; or its tagged campaign has ended
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- Caller lacks access to the run
- `404 Not Found` -- Run does not exist

---

### POST /api/dh/encounter-runs/{runId}/reset

Starts an active run over **in place**. The run keeps its `id`, `startedById`, `campaignId` and `createdAt`. Its instances are replaced by a new copy of the encounter's current adversary instances, with new IDs and nothing marked, so reinforcements added during the fight are gone and instances removed from it are back. The environment, `partySize` and `adjustmentBonusDamage` are copied again too, and `startedAt` is set to now. It all happens in one transaction, so a failed reset leaves the fight as it was. This cannot be undone.

Access to the encounter is not needed, so a campaign's game masters can reset a fight that came from another game master's private encounter.

**Authorization:** `startedBy`, that campaign's GMs (if tagged), or MODERATOR+

**Response:** `200 OK` -- the reset run

**Error Responses:**
- `400 Bad Request` -- The run is completed; its encounter was deleted; or its tagged campaign has ended
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- Caller lacks access to the run
- `404 Not Found` -- Run does not exist

---

### DELETE /api/dh/encounter-runs/{runId}

Permanently discards a run (hard delete -- no `deletedAt`). Unlike the PATCH and complete endpoints, this does **not** check whether a tagged campaign has ended: discarding is cleanup, not play, matching `Countdown`'s and `Campaign#removeCharacterSheet`'s treatment of deletion as always allowed.

Also happens implicitly: deleting the source `Encounter` (`DELETE /api/dh/encounters/{id}`) hard-deletes any of *its* `ACTIVE` runs in the same transaction -- see `encounters-api.md`. This endpoint is still the only way to discard a run without deleting the whole encounter.

**Authorization:** `startedBy`, that campaign's GMs (if tagged), or MODERATOR+

**Response:** `204 No Content`

**Error Responses:**
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- Caller lacks access to the run
- `404 Not Found` -- Run does not exist

---

## Response DTOs

### EncounterRunResponse

| Field           | Type                              | Description                                                        |
|-----------------|------------------------------------|----------------------------------------------------------------------|
| id              | Long                               | Run ID                                                              |
| encounterId     | Long                               | The source encounter this run was started from                     |
| encounterName   | String                             | The source encounter's name. The only way to name a fight from another GM's private encounter. Null if the encounter is licensed content the caller may not view |
| environmentId   | Long                               | The fight's environment, null if none. Copied from the encounter when the run starts and again on reset |
| environment     | EnvironmentResponse                | Full stat block, as in `GET /api/dh/environments/{id}?expand=features`. Present on every endpoint that returns a single run, omitted on the list endpoint |
| campaignId      | Long                               | Null for a standalone run                                          |
| startedById     | Long                               | The user who started the run                                       |
| status          | ACTIVE \| COMPLETED                | -                                                                    |
| partySize       | Integer                            | The number of PCs in the fight. Copied from the encounter when the run starts and again on reset. Null if the GM never set it; it is not worked out from the campaign's characters |
| adjustmentBonusDamage | Boolean                   | Whether this fight adds extra damage to every adversary's damage roll. Copied from the encounter when the run starts and again on reset |
| startedAt       | LocalDateTime                      | -                                                                    |
| endedAt         | LocalDateTime                      | Null while `ACTIVE`                                                |
| adversaries     | List\<EncounterRunAdversaryResponse\> | The run's snapshotted, live-tracked instances, in display order |
| createdAt       | LocalDateTime                      | -                                                                    |
| lastModifiedAt  | LocalDateTime                      | -                                                                    |

`null` fields are omitted from JSON output (`@JsonInclude(NON_NULL)`).

**Stat blocks refer to the catalog.** A run copies *which* adversaries and environment it has, not their text. Editing an adversary or an environment itself therefore shows in a running fight. Deleting one does not take it out of the fight. Whoever may see the run sees both, also when they are another user's private ones; licensed content the caller may not view is reduced to a stub.

### EncounterRunAdversaryResponse (nested)

| Field              | Type                        | Description                                                                 |
|--------------------|------------------------------|--------------------------------------------------------------------------------|
| id                 | Long                        | Run adversary instance ID                                                    |
| adversaryId        | Long                        | The catalog adversary ID (always included)                                  |
| adversary          | AdversaryResponse           | Full stat block -- present on every endpoint that returns a single run (start, get, patch, complete, reopen, reset), omitted only on the list endpoint (`GET /api/dh/encounter-runs`) |
| label              | String                      | GM nickname copied from the source instance at run start                    |
| tierOverride       | Integer                     | Retier target copied from the source instance, null if not retiered         |
| retieredStatistics | RetieredStatisticsResponse  | Derived stats for the effective tier (see `encounters-api.md`); only present when `tierOverride` is set. Retiering does not change `hitPointMax`/`stressMax` |
| hitPointsMarked    | Integer                     | Live, clamped to `hitPointMax`                                              |
| hitPointMax        | Integer                     | The adversary's HP max, included directly so bounds are available without expanding `adversary` |
| stressMarked       | Integer                     | Live, clamped to `stressMax`                                                |
| stressMax          | Integer                     | The adversary's Stress max                                                  |
| isDefeated         | Boolean                     | -                                                                            |
| note               | String                      | Free-text GM note for this instance during the run                          |
| tokens             | Integer                     | Adversary Tokens placed on this instance's stat block (Daggerheart Core ch. 4). **Not clamped to any maximum.** Always included on both the single-run and list endpoints |
| spotlightsTaken    | Integer                     | How many times this instance was spotlighted in the current GM turn. Always included on both the single-run and list endpoints |
| conditions         | List\<EncounterRunConditionResponse\> | The conditions on this instance, oldest first; empty if none. Always included on both the single-run and list endpoints |
| displayOrder       | Integer                     | Copied from the source instance at run start. An added instance gets one more than the highest in the run |

### EncounterRunConditionResponse (nested)

| Field       | Type   | Description |
|-------------|--------|-------------|
| id          | Long   | Identifies the condition on this instance, to take it off again |
| conditionId | Long   | ID in the conditions catalogue, null for a name the GM typed |
| name        | String | The name to show. Null if it is licensed content the caller may not view |

The `adversary` stat block on EncounterRunAdversaryResponse is the full catalog `AdversaryResponse` -- id, name, tier, type, description, motives/tactics, difficulty, thresholds, HP/Stress max, attack modifier, weapon, range, damage, **and `features`/`experiences`** (both the ID sets and the full expanded objects, unconditionally -- there is no `?expand=` parameter on this endpoint to gate them behind). Features and experiences are batch-loaded once per distinct adversary referenced by the run, not once per instance, so a run holding several copies of the same adversary costs one query per collection, not one per copy. It never includes `hitPointMarked`/`stressMarked` from the catalog `Adversary` -- those columns exist on `Adversary` but are never written to by a run; a run's live state lives entirely in `encounter_run_adversaries`.

**Known data issue (not specific to this endpoint):** `Feature.timing` is null on every row in the database, so it is always omitted from `features[].timing`. The Action/Reaction/Passive tag instead lives as a `" - Passive"` / `" - Action"` / `" - Reaction"` suffix on `features[].name`, as printed on the card and passed through as-is -- this endpoint does not parse or correct it.

---

## Database Schema

**Table:** `encounter_runs`

| Column           | Type         | Nullable | Notes                                                    |
|-------------------|--------------|----------|-------------------------------------------------------------|
| id                | BIGSERIAL    | No       | Primary key                                                 |
| encounter_id      | BIGINT       | No       | FK to encounters (CASCADE)                                  |
| campaign_id       | BIGINT       | Yes      | FK to campaigns (SET NULL on delete) -- null for a standalone run |
| started_by_id     | BIGINT       | No       | FK to users (CASCADE)                                       |
| status            | VARCHAR(20)  | No       | `ACTIVE` \| `COMPLETED`                                     |
| environment_id    | BIGINT       | Yes      | FK to environments (SET NULL on delete); copied from the encounter at start and reset |
| party_size        | INTEGER      | Yes      | Copied from the encounter at start and reset |
| adjustment_bonus_damage | BOOLEAN | No     | Default false; copied from the encounter at start and reset |
| started_at        | TIMESTAMP    | Yes      | Set again by a reset                                          |
| ended_at          | TIMESTAMP    | Yes      | Null while `ACTIVE`                                          |
| created_at        | TIMESTAMP    | No       | Auto-set                                                     |
| last_modified_at  | TIMESTAMP    | No       | Auto-set                                                     |

**Check Constraint:** `check_encounter_run_status` -- `status IN ('ACTIVE', 'COMPLETED')`

**Indexes:**
- `idx_encounter_runs_started_by_status` on `(started_by_id, status)` -- "my active runs"
- `idx_encounter_runs_encounter_status` on `(encounter_id, status)` -- an encounter's active runs
- `idx_encounter_runs_environment` on `(environment_id)`
- `idx_encounter_runs_campaign` on `(campaign_id) WHERE campaign_id IS NOT NULL` -- the GM screen panel's campaign-scoped list (partial: most runs are standalone)

No `deleted_at` -- runs hard-delete.

**Table:** `encounter_run_adversaries`

| Column             | Type          | Nullable | Notes                                                     |
|--------------------|---------------|----------|---------------------------------------------------------------|
| id                 | BIGSERIAL     | No       | Primary key                                                    |
| encounter_run_id   | BIGINT        | No       | FK to encounter_runs (CASCADE)                                |
| adversary_id       | BIGINT        | No       | FK to adversaries -- read-only stat block reference, never written to |
| label              | VARCHAR(100)  | Yes      | Copied from the source instance at run start                  |
| tier_override      | INTEGER       | Yes      | 1-4; copied from the source instance                          |
| hit_points_marked  | INTEGER       | No       | Default 0; clamped by the service to the adversary's `hitPointMax` |
| stress_marked      | INTEGER       | No       | Default 0; clamped by the service to the adversary's `stressMax` |
| is_defeated        | BOOLEAN       | No       | Default false                                                  |
| note               | TEXT          | Yes      | Free-text GM note                                              |
| tokens             | INTEGER       | No       | Default 0; floor-only (no ceiling -- a Pool can hold any number of tokens) |
| spotlights_taken   | INTEGER       | No       | Default 0; floor-only |
| display_order      | INTEGER       | No       | Default 0; copied from the source instance                     |
| created_at         | TIMESTAMP     | No       | Auto-set                                                        |
| last_modified_at   | TIMESTAMP     | No       | Auto-set                                                        |

**Check Constraints:**
- `check_encounter_run_adversary_tier_override` -- `tier_override IS NULL OR tier_override BETWEEN 1 AND 4`
- `check_encounter_run_adversary_hit_points_marked` -- `hit_points_marked >= 0`
- `check_encounter_run_adversary_stress_marked` -- `stress_marked >= 0`
- `check_encounter_run_adversary_tokens` -- `tokens >= 0`
- `check_encounter_run_adversary_spotlights_taken` -- `spotlights_taken >= 0`

No `deleted_at` -- deleting the parent run cascades.

**Table:** `encounter_run_adversary_conditions`

| Column                     | Type         | Nullable | Notes |
|----------------------------|--------------|----------|-------|
| id                         | BIGSERIAL    | No       | Primary key |
| encounter_run_adversary_id | BIGINT       | No       | FK to encounter_run_adversaries (CASCADE) |
| condition_id               | BIGINT       | Yes      | FK to conditions (CASCADE) |
| name                       | VARCHAR(100) | Yes      | A name the GM typed |
| created_at                 | TIMESTAMP    | No       | Auto-set |
| last_modified_at           | TIMESTAMP    | No       | Auto-set |

**Check Constraint:** `check_encounter_run_adversary_condition_source` -- exactly one of `condition_id` and `name` is set

---

## Test Examples

### Start a Standalone Run
```bash
curl -X POST http://localhost:8080/api/dh/encounters/5/runs \
  -H "Content-Type: application/json" \
  --cookie "AUTH_TOKEN=<jwt>" \
  -d '{}'
```

### Start a Run Tagged to a Campaign
```bash
curl -X POST http://localhost:8080/api/dh/encounters/5/runs \
  -H "Content-Type: application/json" \
  --cookie "AUTH_TOKEN=<jwt>" \
  -d '{"campaignId": 3}'
```

### Get a Run
```bash
curl http://localhost:8080/api/dh/encounter-runs/1 \
  --cookie "AUTH_TOKEN=<jwt>"
```

### List My Own Runs
```bash
curl "http://localhost:8080/api/dh/encounter-runs?status=ACTIVE" \
  --cookie "AUTH_TOKEN=<jwt>"
```

### List a Campaign's Runs (GM screen panel)
```bash
curl "http://localhost:8080/api/dh/encounter-runs?campaignId=3" \
  --cookie "AUTH_TOKEN=<gm_jwt>"
```

### Mark Damage on an Instance
```bash
curl -X PATCH http://localhost:8080/api/dh/encounter-runs/1/adversaries/1 \
  -H "Content-Type: application/json" \
  --cookie "AUTH_TOKEN=<jwt>" \
  -d '{"hitPointsMarked": 4}'
```

### Place an Adversary Token (e.g. the `Slow` passive)
```bash
curl -X PATCH http://localhost:8080/api/dh/encounter-runs/1/adversaries/1 \
  -H "Content-Type: application/json" \
  --cookie "AUTH_TOKEN=<jwt>" \
  -d '{"tokens": 1}'
```

### Complete a Run
```bash
curl -X POST http://localhost:8080/api/dh/encounter-runs/1/complete \
  --cookie "AUTH_TOKEN=<jwt>"
```

### Reopen a Run
```bash
curl -X POST http://localhost:8080/api/dh/encounter-runs/1/reopen \
  --cookie "AUTH_TOKEN=<jwt>"
```

### Reset a Run
```bash
curl -X POST http://localhost:8080/api/dh/encounter-runs/1/reset \
  --cookie "AUTH_TOKEN=<jwt>"
```

### Discard a Run
```bash
curl -X DELETE http://localhost:8080/api/dh/encounter-runs/1 \
  --cookie "AUTH_TOKEN=<jwt>"
```
