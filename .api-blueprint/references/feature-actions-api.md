# Feature Actions API Reference

Base URL: `http://localhost:8080`

## Overview

A feature's **actions** say what it lets a character do, in a form a client can turn into buttons.
Each action is an ordered list of **steps**: spend a resource, make a roll, deal damage, change a
stat. Only features of type `DOMAIN` can have actions.

**Authentication:** All endpoints require a valid JWT token in an `AUTH_TOKEN` HttpOnly cookie.

## Reading Actions

Add `actions` to `?expand=` on any endpoint that returns full features, for example
`GET /api/dh/cards/domain/{id}?expand=features,actions`. Each feature then has an `actions` list in
display order, empty if it has none. Null fields are left out.

```json
{
  "id": 41,
  "actionType": "ACTIVE",
  "label": "Strike",
  "resetCadence": "LONG_REST",
  "usesMax": 1,
  "consumesUseOn": "SUCCESS",
  "requiresGm": false,
  "vaultOnUse": false,
  "synergyGate": { "domainId": 2, "domain": "Example Domain", "minCount": 4 },
  "steps": [
    {
      "id": 90,
      "stepType": "SPEND_RESOURCE",
      "rendersChip": true,
      "repeatable": false,
      "resource": "HOPE",
      "amount": 2,
      "payer": "SELF",
      "isTemporary": false,
      "choiceAllowRepeats": true
    },
    {
      "id": 91,
      "stepType": "DAMAGE",
      "rendersChip": true,
      "repeatable": false,
      "payer": "TARGET",
      "roller": "SELF",
      "damage": { "diceCount": 2, "diceType": "D8", "modifier": 3, "damageType": "MAGIC" },
      "isTemporary": false,
      "choiceAllowRepeats": true
    }
  ]
}
```

An action keeps its `id` when it is edited. Step IDs change whenever the action is written.

### Action Fields

| Field | Type | Description |
|-------|------|-------------|
| id | Long | The action's ID |
| actionType | enum | `ACTIVE`, `PASSIVE`, `TOGGLE`, `REACTION`, `ONE_TIME_CHOICE` |
| label | string | Button text, when the first step's own is not enough (max 100) |
| resetCadence | enum | When uses come back: `ANY_REST`, `LONG_REST`, `SHORT_REST`, `SESSION`, `SCENE`, `GM_TURN`, `PERMANENT` |
| usesMax | int | Uses per cadence. With neither this nor `usesMaxExpression`, use is unlimited |
| usesMaxExpression | string | A use limit that is not a fixed number |
| consumesUseOn | enum | `SUCCESS` or `FAILURE` if only that outcome spends a use |
| endsOn | enum | `ANY_REST`, `LONG_REST` or `SESSION`: the rest or new session that switches the effect off and clears the tokens the action placed. Absent if none of them does |
| requiresGm | boolean | The GM resolves the action at the table |
| vaultOnUse | boolean | Using the action vaults the card permanently |
| synergyGate | object | The loadout must hold `minCount` cards of `domain` |
| steps | object[] | The action's steps, in order |

### Step Fields

| Field | Type | Description |
|-------|------|-------------|
| id | Long | The step's ID |
| stepType | enum | See [Required Step Fields](#required-step-fields) |
| rendersChip | boolean | The step is a button. False makes it an informational tag |
| repeatable | boolean | The button can be pressed more than once per use of the action |
| resource | string | The pool that is spent, gained or cleared |
| amount | int | How much of it |
| amountExpression | string | An amount the player works out and enters |
| payer | enum | Who bears the effect: `SELF`, `TARGET`, `ALLY`, `EACH_CREATURE_IN_AREA`, `GM` |
| roller | enum | Who rolls; same values as `payer` |
| rollType | enum | `SPELLCAST`, `ATTACK`, `TRAIT`, `REACTION`, `FLAT` |
| trait | enum | The trait rolled |
| difficulty | int | The roll's printed difficulty |
| damage | object | `diceCount` or `diceCountExpression`, `diceType`, `modifier` or `modifierExpression`, `damageType`. With no dice count of either kind, the count is the character's Proficiency |
| damageScale | enum | `FULL` or `HALF` |
| aggregation | enum | `SUM` or `MAX`; how the dice combine |
| conditionApplied | string | The condition applied (max 50) |
| isTemporary | boolean | The condition or change is temporary |
| substitutesFor | string | The cost this step replaces |
| range | enum | `MELEE`, `VERY_CLOSE`, `CLOSE`, `FAR`, `VERY_FAR` |
| modifier | object | `target`, `operation`, `value` or `valueSource`, and an optional `condition` of `stat`, `comparator` and `value` |
| choiceGroup | string | The menu this step is an option of (max 100) |
| choiceOption | string | Which option of it; steps can share one (max 100) |
| choicePicks | int | How many options to pick |
| choicePicksExpression | string | A pick count the player works out and enters |
| choiceAllowRepeats | boolean | An option can be picked more than once |
| materials | object[] | `resource`, `amount` and `text` of each material of a `CRAFT` step |

`modifier.valueSource` names a number the client reads from the sheet:

| Value | Meaning |
|-------|---------|
| `HALF_AGILITY` | Half the character's Agility, rounded up |
| `SPELLCAST_TRAIT` | The character's Spellcast trait |
| `PROFICIENCY` | The character's Proficiency |
| `STRESS_MARKED` | How much Stress the character has marked |

---

## Endpoints

### GET /api/dh/features/{featureId}/actions

Retrieves a feature's actions for editing: the fields above, plus four that only admins see,
`trigger`, `expiresOn` and `notes` on an action and `text` on a step.

**Authorization:** ADMIN or OWNER role required

**Response:** `200 OK`

```json
{
  "actions": [
    {
      "id": 41,
      "actionType": "TOGGLE",
      "expiresOn": "The printed text of what ends it.",
      "endsOn": "LONG_REST",
      "requiresGm": false,
      "vaultOnUse": false,
      "notes": "Anything the fields cannot express.",
      "steps": [
        {
          "id": 92,
          "stepType": "MODIFY_STAT",
          "rendersChip": false,
          "repeatable": false,
          "payer": "SELF",
          "isTemporary": false,
          "modifier": { "target": "EVASION", "operation": "ADD", "valueSource": "HALF_AGILITY" },
          "choiceAllowRepeats": true
        }
      ]
    }
  ]
}
```

**Error Responses:**
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- User does not have ADMIN or OWNER role
- `404 Not Found` -- Feature does not exist or is deleted

---

### PUT /api/dh/features/{featureId}/actions

Replaces a feature's whole list of actions. The `GET` response can be edited and sent back.

**Authorization:** ADMIN or OWNER role required

**Request Body:**

```json
{
  "actions": [
    {
      "id": 41,
      "actionType": "TOGGLE",
      "synergyGate": { "domain": "Example Domain", "minCount": 4 },
      "steps": [
        {
          "stepType": "MODIFY_STAT",
          "rendersChip": false,
          "payer": "SELF",
          "modifier": { "target": "EVASION", "operation": "ADD", "value": 1 }
        }
      ]
    },
    {
      "actionType": "PASSIVE",
      "steps": [{ "stepType": "NARRATIVE", "rendersChip": false, "text": "What it does." }]
    }
  ]
}
```

- `actions` is required and is in display order.
- An action sent with its `id` keeps it, along with what characters have saved for it. One without
  an `id` is added. **One that is left out is deleted**, so an empty list deletes every action.
- A field that is left out is cleared.
- Steps are always replaced, so their IDs are ignored.
- See [Required Step Fields](#required-step-fields) for what each step needs.

**Response:** `200 OK` -- the saved list, as `GET` returns it

**Error Responses:**
- `400 Bad Request` with `fieldErrors` -- a field is missing, breaks a rule, holds a value it cannot
  take, or names an unknown domain:

```json
{
  "status": 400,
  "error": "Validation Failed",
  "fieldErrors": {
    "actions[0].steps[1].resource": "resource is required on a SPEND_RESOURCE step",
    "actions[0].steps[1].amountExclusive": "amount and amountExpression are mutually exclusive"
  },
  "path": "/api/dh/features/7/actions",
  "timestamp": "2026-12-22T10:30:00"
}
```

  Each name is the path of a field in the request. A rule about more than one field, or about which
  values a field allows, adds `Exclusive`, `Capped` or `Allowed` to the field it belongs beside:
  `usesMaxExclusive`, `resetCadenceCapped`, `consumesUseOnCapped`, `endsOnAllowed`,
  `amountExclusive`, `choicePicksExclusive`, `rangeAllowed`, `damage.diceCountExclusive`,
  `damage.modifierExclusive` and `modifier.valueExclusive`. Broken JSON is reported under the field
  where it breaks, or `body`. That, a value of the wrong type and an unknown domain are each
  reported alone, so fixing one can reveal other errors.
- `400 Bad Request` with `message` -- an `id` is not on this feature or is listed twice, or the
  feature's type is not `DOMAIN`
- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- User does not have ADMIN or OWNER role
- `404 Not Found` -- Feature does not exist or is deleted

---

### POST /api/dh/feature-actions/import

Replaces the actions of existing domain cards. Creates no cards or features.

**Authorization:** ADMIN or OWNER role required

**Query Parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| dryRun | boolean | Required. True reports what would happen and writes nothing |

**Request Body:**

```json
{
  "batchId": "EXAMPLE-01",
  "cards": [
    {
      "name": "Example Card",
      "features": [
        {
          "description": "The feature's full text.",
          "actions": [
            {
              "actionType": "TOGGLE",
              "expiresOn": "The printed text of what ends it.",
              "endsOn": "LONG_REST",
              "notes": "Anything the fields cannot express.",
              "steps": [
                {
                  "stepType": "MODIFY_STAT",
                  "rendersChip": false,
                  "payer": "SELF",
                  "modifier": { "target": "EVASION", "operation": "ADD", "valueSource": "HALF_AGILITY" },
                  "text": "Anything the fields cannot express."
                }
              ]
            }
          ]
        }
      ]
    }
  ]
}
```

- A card is found by name, ignoring case and apostrophe style. A feature is found by its
  description, ignoring differences in whitespace and in the style of quotes, dashes and bullets.
- `actions` is the feature's complete list, in display order. An empty list removes every action.
- Actions and steps take the fields above, plus four that only admins see: `trigger`, `expiresOn`
  and `notes` on an action and `text` on a step. `synergyGate` is sent as
  `{ "domain": "Example Domain", "minCount": 4 }`, with the name in any case. If two domains differ
  only in case, the exact name is needed. This is the same for an admin edit.
- Unknown fields are ignored, and so is an action's `id`.
- **Importing overwrites admin edits** to the features it lists.

An existing action keeps its ID, and what characters have saved for it, if its `actionType`,
`label`, `resetCadence`, use limit and step types (in order) match exactly one action in the
request and no other existing action does. Otherwise it is deleted and a new one is added.

**Response:** `200 OK`, even if cards failed

```json
{
  "batchId": "EXAMPLE-01",
  "dryRun": true,
  "cardsInBatch": 2,
  "cardsMatched": 1,
  "cardsFailed": 1,
  "featuresWritten": 1,
  "actionsKept": 1,
  "actionsAdded": 0,
  "actionsRemoved": 0,
  "matchedCardNames": ["Example Card"],
  "failures": [
    { "cardName": "Another Card", "reason": "no active domain card in the database matches this name" }
  ]
}
```

A card fails if it or one of its features does not match exactly one row, is listed twice, or names
an unknown domain. A failed card writes nothing and does not stop the others.

### Required Step Fields

Every step needs `stepType` and `rendersChip`. Beyond those:

| Step Type | Required |
|-----------|----------|
| `SPEND_RESOURCE`, `GAIN_RESOURCE`, `CLEAR_RESOURCE` | `resource`, `payer`, and `amount` or `amountExpression` |
| `ROLL` | `roller`, `rollType`; also `trait` for `TRAIT` and `damage` for `FLAT` |
| `DAMAGE` | `payer`, `roller`, `damage` |
| `APPLY_CONDITION` | `payer`, `conditionApplied` |
| `MODIFY_STAT` | `payer`, `modifier` |
| `CRAFT` | `materials` |
| `NARRATIVE`, `SUMMON`, `GRANT_SPOTLIGHT`, `PLAYER_CHOICE`, `NEGATE_EFFECT`, `RECLASSIFY_OUTCOME` | `text` |

Also:

- Every action needs at least one step.
- Each of these pairs allows only one of the two: `usesMax` and `usesMaxExpression`, `amount` and
  `amountExpression`, `damage.diceCount` and `damage.diceCountExpression`, `damage.modifier` and
  `damage.modifierExpression`, `choicePicks` and `choicePicksExpression`.
- `modifier` needs exactly one of `value` and `valueSource`.
- `resetCadence` and a use limit (`usesMax` or `usesMaxExpression`) go together: send both or
  neither. A use that never comes back is `PERMANENT`.
- `consumesUseOn` needs a use limit.
- Blank text counts as missing, and lists cannot contain null.
- `endsOn` accepts only the three values above, not every `resetCadence`.
- `usesMax`, `amount`, `damage.diceCount`, `choicePicks`, `synergyGate.minCount` and a material's
  `amount` must be at least 1.

**Error Responses:**
- `400 Bad Request` -- Missing `dryRun`, unreadable JSON or an invalid body. Nothing is written for
  any card. `fieldErrors` names each problem:

```json
{
  "status": 400,
  "error": "Validation Failed",
  "fieldErrors": {
    "cards[0].features[0].actions[0].steps[1].resource": "resource is required on a SPEND_RESOURCE step",
    "cards[0].features[0].actions[0].steps[1].amountExclusive": "amount and amountExpression are mutually exclusive"
  }
}
```

- `401 Unauthorized` -- Missing or invalid JWT token
- `403 Forbidden` -- User does not have ADMIN or OWNER role
