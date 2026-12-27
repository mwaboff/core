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

### Errors

| Status | `error` | When |
|--------|---------|------|
| `400` | `Validation Failed` | A value isn't valid; `fieldErrors` names it |
| `401` | `Unauthorized` | Not signed in |
| `404` | `Entity Not Found` | Always with the message `Not found`: the campaign or page doesn't exist, or the user may not see it. The two can't be told apart |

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

```json
{ "kind": "SOME", "userIds": [7] }
```

Only in answers for game masters. `userIds` only with `SOME`.

### Revision

`revision` is a short text made from everything its reader may see. It is a new one when something of that
changes, and stays the same when only something hidden changes. The start of the journal and the status
give a player the same one.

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

## For game masters

### GET /api/dh/campaigns/{campaignId}/journal/gm/search?q={words}

Like the search for players, over everything. Each hit also has the `audience` of the part with the words, or
of the page if they stand in no part. Players get `404`.

**Response:** `200 OK`

```json
[
  { "pageId": "k3x9m2qp7d4w", "partId": "x4wk3x9m2qp7", "kind": "PERSON", "title": "Silas", "snippet": "A debt: He owes Pell money.", "audience": { "kind": "SOME", "userIds": [7] } }
]
```
