# Journal API Reference

Base URL: `http://localhost:8080`

## Overview

A campaign's journal is made of **pages**, and a page of **parts**. Those who run the campaign decide
for each page and each part who may see it. An answer holds only what its reader may see; it never
says that there is more.

Base path: `/api/dh/campaigns/{campaignId}/journal`

**Authentication:** All endpoints require a valid JWT token in an `AUTH_TOKEN` HttpOnly cookie.

### Roles

| Role | Who |
|------|-----|
| Game master | The campaign's creator and its game masters |
| Player | Everyone else in the campaign's list of players |

Nobody else has access. The role a user has on the site (MODERATOR, ADMIN, OWNER) doesn't count here.

### Who sees what

`audience` of a page or part is one of:

| Value | Meaning |
|-------|---------|
| `GM` | Only the game masters |
| `ALL` | Every player. On a part: everyone who has its page |
| `SOME` | The players named for it |

A player sees a part only if they see its page as well.

Whoever leaves the campaign or is kicked loses everything they were given by name, and doesn't get it
back by joining again.

### Errors

| Status | `error` | When |
|--------|---------|------|
| `400` | `Validation Failed` | A value isn't valid; `fieldErrors` names it |
| `401` | `Unauthorized` | Not signed in |
| `400` | `Invalid Operation` | A change in an ended campaign |
| `404` | `Entity Not Found` | Always with the message `Not found`: the campaign or page doesn't exist, or the user may not see or do this. The two can't be told apart |
| `409` | `Edit Conflict` | What the request is based on has changed since |

An ended campaign can still be read.

---

## Shared objects

### Page kinds

`SESSION`, `PERSON`, `PLACE`, `QUEST`, `HISTORY`, `CHARACTER`, `FRAME`, `OTHER`, `MAP`, `PICTURE`

### Session

```json
{ "number": 6, "date": "2026-12-20" }
```

Only on `SESSION` pages. Both fields are left out if unknown.

### Character

```json
{ "sheetId": 12, "name": "Maren", "ancestry": "Elf", "community": "Wildborne", "className": "Ranger", "level": 3 }
```

Several ancestries, communities or classes are joined with ` / `. Missing ones are left out.

### Audience

For game masters only.

```json
{ "kind": "SOME", "userIds": [7] }
```

`kind` is `GM`, `ALL` or `SOME`. `userIds` is there only with `SOME`. In a request it may name anybody in the
campaign's list of players; `SOME` without anybody is stored as `GM`.

### Revision

`revision` is a short text made from everything its reader may see. It is a new one when something of that
changes, and stays the same when only something hidden changes. The start of the journal and the status
give the same reader the same one.

### Links in texts

`text` is Markdown as typed, so escape it when showing it. A link to another page is
`[words](page:ID)`, a picture is `![words](picture:ID)`. Before a player reads a text, the server takes
out every reference to something they may not see or that doesn't exist: a link becomes its words, a
picture goes. This is for references written as above, with or without a title in quotes. With any other
spelling, such as a reference link or an encoded address, the whole paragraph is left out.

---

## Reading as a player

These endpoints are for players. A game master adds `?as={userId}` with the ID of a player of the
campaign and gets exactly that player's answer.

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `as` | Long | For game masters | The player to read as. Without it, or with somebody who isn't a player, a game master gets `400` on `as`. A player who sends it gets `404` |

Fields without a value are left out. Lists are always there.

### GET /api/dh/campaigns/{campaignId}/journal

The start of the journal: its pages without their text, the campaign's player characters, what is new and
the last session.

**Response:** `200 OK`

```json
{
  "campaignName": "Alpha",
  "revision": "q8Zt0cW3yB-5mXk2LrPf1A",
  "pages": [
    { "id": "s5m2qp7d4wk3", "kind": "SESSION", "title": "The flood", "session": { "number": 6, "date": "2026-12-20" } },
    { "id": "k3x9m2qp7d4w", "kind": "PERSON", "title": "Silas", "summary": "Runs the inn", "isNew": true }
  ],
  "characters": [
    { "sheetId": 12, "name": "Maren", "ancestry": "Elf", "community": "Wildborne", "className": "Ranger", "level": 3, "pageId": "c7d4wk3x9m2q" }
  ],
  "news": [
    { "pageId": "k3x9m2qp7d4w", "partId": "x4wk3x9m2qp7", "kind": "PERSON", "title": "Silas", "heading": "A debt", "forYou": true }
  ],
  "lastTime": { "id": "s5m2qp7d4wk3", "title": "The flood", "session": { "number": 6, "date": "2026-12-20" }, "excerpt": "Maren is free and the harbor is under water…" }
}
```

- `pages`: sessions first, the highest number on top, then all others by title.
- `characters`: every player character by name, with or without a page. `pageId` is there only if the
  reader may see the character's page.
- `isNew`: `true` if the page or something on it is new to the player, otherwise left out.
- `news`: the three latest new things, each page once at most. New is a page the player never opened,
  without `partId`, or a part given to them after they last opened the page, with the newest such part.
  Nothing is new for longer than 14 days after it was given.
- `lastTime`: the session with the highest number the player may see, left out if there is none.
  `excerpt` is the summary, or else the beginning of the text as plain text.
- The title of a `CHARACTER` page is the character's name as long as the character is in the campaign.

### GET /api/dh/campaigns/{campaignId}/journal/pages/{pageId}

One page.

**Response:** `200 OK`

```json
{
  "id": "k3x9m2qp7d4w",
  "kind": "PERSON",
  "title": "Silas",
  "summary": "Runs the inn",
  "forYou": true,
  "parts": [
    { "id": "x4wk3x9m2qp7", "heading": "A debt", "text": "He owes [Pell](page:q8d4wk3x9m2q) money.", "forYou": false }
  ],
  "mentionedIn": [
    { "id": "s5m2qp7d4wk3", "kind": "SESSION", "title": "The flood" }
  ]
}
```

- `session` on `SESSION` pages, `character` on `CHARACTER` pages.
- `forYou`: `true` if the page or part is for some players only, the reader among them.
- `mentionedIn`: the other pages the reader may see that link to this one, in a text they may see.

### GET /api/dh/campaigns/{campaignId}/journal/search?q={words}

Searches titles, summaries, headings and texts.

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `q` | String | Yes | 2 to 100 characters, else `400` on `q`. Every word has to occur; case and accents don't matter |

**Response:** `200 OK`

```json
[
  { "pageId": "k3x9m2qp7d4w", "partId": "x4wk3x9m2qp7", "kind": "PERSON", "title": "Silas", "snippet": "A debt: He owes Pell money." }
]
```

- At most 20 pages, each once at its best place: titles first, then summaries, headings and texts.
- Words may be spread over the title and one other place, so "silas debt" finds the part "A debt" on the
  page "Silas".
- `partId` only if the words stand in a part.
- `snippet` is plain text, about 120 characters around the first word. If the title has all the words, it is
  the summary, or left out.

---

## For players and game masters

### GET /api/dh/campaigns/{campaignId}/journal/status

A small answer for asking often.

**Response:** `200 OK`

```json
{ "role": "PLAYER", "revision": "q8Zt0cW3yB-5mXk2LrPf1A", "hasNews": true }
```

- `role`: `PLAYER` or `GM`.
- `hasNews`: always `false` for a game master.

### PUT /api/dh/campaigns/{campaignId}/journal/pages/{pageId}/seen

Remembers that the player has opened the page, so that it is no longer new. No body. Works in an ended
campaign too. For a game master nothing happens.

**Response:** `204 No Content`

---

## Pages for game masters

For everybody else these addresses are a `404`.

### GET /api/dh/campaigns/{campaignId}/journal/gm

All pages without their text, and what a page can be about and for.

**Response:** `200 OK`

```json
{
  "campaignName": "Alpha",
  "revision": "b2Fh7sQe91LkVx0ZrT-uYw",
  "isEnded": false,
  "pages": [
    { "id": "k3x9m2qp7d4w", "kind": "PERSON", "title": "Silas", "summary": "Runs the inn", "npc": { "sheetId": 44, "name": "Silas" }, "audience": { "kind": "GM" } }
  ],
  "characters": [ { "sheetId": 12, "name": "Maren", "level": 3, "pageId": "c7d4wk3x9m2q" } ],
  "npcs": [ { "sheetId": 44, "name": "Silas" } ],
  "players": [ { "userId": 7, "name": "sam", "characterNames": ["Maren"] } ],
  "nextSessionNumber": 7
}
```

- `pages` and `characters` as for players, in the same order, plus `audience` and, on a `PERSON` page, `npc`.
- `players`: without those who also run the campaign.

### GET /api/dh/campaigns/{campaignId}/journal/gm/pages/{pageId}

One page with everything on it. Texts are as typed.

**Response:** `200 OK`

```json
{
  "id": "k3x9m2qp7d4w",
  "version": 3,
  "kind": "PERSON",
  "title": "Silas",
  "summary": "Runs the inn",
  "npc": { "sheetId": 44, "name": "Silas" },
  "audience": { "kind": "GM" },
  "parts": [
    { "id": "x4wk3x9m2qp7", "heading": "A debt", "text": "He owes [Pell](page:q8d4wk3x9m2q) money.", "audience": { "kind": "ALL" } }
  ],
  "mentionedIn": []
}
```

`session` and `character` as for players.

### POST /api/dh/campaigns/{campaignId}/journal/gm/pages

Makes a page that only game masters see.

**Request Body:**

```json
{
  "kind": "PERSON",
  "title": "Silas",
  "summary": "Runs the inn",
  "sheetId": 44,
  "parts": [ { "heading": "A debt", "text": "He owes Pell money.", "audience": { "kind": "GM" } } ]
}
```

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `kind` | String | Yes | A page kind. `MAP` and `PICTURE` can't be made yet |
| `title` | String | Yes, except for `CHARACTER` | At most 200 characters. Ignored for `CHARACTER` |
| `summary` | String | No | At most 300 characters |
| `sheetId` | Long | For `CHARACTER` | `CHARACTER`: a player character of the campaign. `PERSON`: an NPC of it. One that has no page yet |
| `session` | Object | No | `SESSION` only: `number` (0 to 9999, default: the highest plus one) and `date` |
| `parts` | Array | No | At most 100 |
| `parts[].heading` | String | No | At most 200 characters |
| `parts[].text` | String | Yes | At most 50,000 characters, may be empty |
| `parts[].audience` | Object | No | Default `ALL`: everyone who gets the page |

**Response:** `201 Created` with the page as above.

**Errors:** `400` on `pages` if the campaign has 1,000 pages, on `parts` if its headings and texts have more than
2,000,000 characters.

### PUT /api/dh/campaigns/{campaignId}/journal/gm/pages/{pageId}

Replaces the contents of a page, all at once. What is left out is emptied. The page's own audience stays.

**Request Body:** as for `POST`, and:

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `version` | Integer | Yes | The version the author started from |
| `kind` | String | Yes | Can change only among `PERSON`, `PLACE`, `QUEST`, `HISTORY` and `OTHER` |
| `title` | String | Yes, except with a character's `sheetId` | |
| `sheetId` | Long | No | Left out: the page isn't tied to a sheet any more |
| `session.number` | Integer | No | No default here |
| `parts` | Array | Yes | All parts in order. One of the page that isn't among them is deleted |
| `parts[].id` | String | No | A part of this page; left out for a new one |
| `parts[].audience` | Object | No | Only if the author chose it. Without it an old part keeps its audience; a new one is `ALL` if the page is `GM`, otherwise `GM` |
| `parts[].likePart` | String | No | For a new part instead of `audience`: the ID of a part of this page. The new one gets the audience that part has before this save |

**Response:** `200 OK` with the page as above. `version` goes up by one if the contents changed, not for a changed
audience.

**Errors:** `409` if `version` isn't the stored one, or a part named by `id` or `likePart` isn't on the page; nothing is
saved. A request that says exactly what is stored already always succeeds, so a save can be repeated.

### DELETE /api/dh/campaigns/{campaignId}/journal/gm/pages/{pageId}

Deletes a page for good, with its parts. **Response:** `204 No Content`

### GET /api/dh/campaigns/{campaignId}/journal/gm/search?q={words}

Like the search for players, over everything. Each hit also has the `audience` of the part with the words, or
of the page if they stand in no part. Players get `404`.

**Response:** `200 OK`

```json
[
  { "pageId": "k3x9m2qp7d4w", "partId": "x4wk3x9m2qp7", "kind": "PERSON", "title": "Silas", "snippet": "A debt: He owes Pell money.", "audience": { "kind": "SOME", "userIds": [7] } }
]
```

---

## Changing who sees what

For everybody but game masters these addresses are a `404`.

### AudienceChange

What a change did, and all that is needed to undo it.

```json
{
  "now": [
    { "type": "PAGE", "id": "k3x9m2qp7d4w", "audience": { "kind": "ALL" } },
    { "type": "PART", "id": "x4wk3x9m2qp7", "audience": { "kind": "SOME", "userIds": [7] } }
  ],
  "before": [
    { "type": "PAGE", "id": "k3x9m2qp7d4w", "audience": { "kind": "SOME", "userIds": [7] } },
    { "type": "PART", "id": "x4wk3x9m2qp7", "audience": { "kind": "ALL" } }
  ],
  "state": "q0F3mM8cVd1yT6sLw2ZbKg"
}
```

- `now` and `before` list exactly the things whose audience changed, in the same order. Both are empty
  if everything was as asked for already.
- `state` stands for the whole page right after the change. It is only for sending back.

### PUT /api/dh/campaigns/{campaignId}/journal/gm/audience

Changes who a page or a part is for.

**Request Body:**

```json
{ "type": "PART", "id": "x4wk3x9m2qp7", "audience": { "kind": "ALL" }, "openPage": true }
```

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `type` | String | Yes | `PAGE` or `PART` |
| `id` | String | Yes | The ID of the page or part |
| `audience` | Audience | Yes | Who it is for from now on. `400` on `audience.userIds` for somebody who isn't in the list of players |
| `openPage` | Boolean | No | For a part: whoever it is for gets the page too, if they don't have it. Default `false` |

- Without `openPage` the page stays as it is, so a part can be for somebody who doesn't see it yet.
- With `openPage`, the players who get the page see this part and nothing else on it: other parts with
  `ALL` are narrowed to those who had the page before, and the newcomers are taken off parts that name
  them. `now` and `before` list those parts as well.
- Changing a page leaves the audiences of its parts alone.

**Response:** `200 OK` with an AudienceChange.

**Errors:** `400` for a value that isn't valid or an ended campaign, `404` if the campaign's journal has
no such page or part.

### PUT /api/dh/campaigns/{campaignId}/journal/gm/audience/undo

Undoes a change: sets everything in it to `before`, or nothing at all.

**Request Body:** the AudienceChange as the server answered it.

**Response:** `200 OK` with the AudienceChange of undoing, which can be undone too.

**Errors:** `400` if `now` and `before` don't name the same things or the campaign has ended, `409` if

- something in it doesn't have the audience in `now` any more, or is gone,
- `before` names somebody who is no longer a player of the campaign, or
- a player would see something again, and the page or a part of it has changed since, a text included.

---

## Characters

When a character is renamed or approved for the campaign, the title of its page follows. After the character
has left or was deleted, the page keeps the last name and can be renamed.
