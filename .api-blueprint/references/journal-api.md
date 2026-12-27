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

### Links in texts

`text` is Markdown as typed, so escape it when showing it. A link to another page is
`[words](page:ID)`, a picture is `![words](picture:ID)`. Before a player reads a text, the server takes
out every reference to something they may not see or that doesn't exist: a link becomes its words, a
picture goes. This is for references written as above, with or without a title in quotes. With any other
spelling, such as a reference link or an encoded address, the whole line is left out, or the paragraph if
the reference runs over several lines.

---

## Reading as a player

Both endpoints are for players. A game master adds `?as={userId}` with the ID of a player of the
campaign and gets exactly that player's answer.

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `as` | Long | For game masters | The player to read as. Without it, or with somebody who isn't a player, a game master gets `400` on `as`. A player who sends it gets `404` |

Fields without a value are left out. Lists are always there.

### GET /api/dh/campaigns/{campaignId}/journal

The start of the journal: its pages without their text, and the campaign's player characters.

**Response:** `200 OK`

```json
{
  "campaignName": "Alpha",
  "pages": [
    { "id": "s5m2qp7d4wk3", "kind": "SESSION", "title": "The flood", "session": { "number": 6, "date": "2026-12-20" } },
    { "id": "k3x9m2qp7d4w", "kind": "PERSON", "title": "Silas", "summary": "Runs the inn" }
  ],
  "characters": [
    { "sheetId": 12, "name": "Maren", "ancestry": "Elf", "community": "Wildborne", "className": "Ranger", "level": 3, "pageId": "c7d4wk3x9m2q" }
  ]
}
```

- `pages`: sessions first, the highest number on top, then all others by title.
- `characters`: every player character by name, with or without a page. `pageId` is there only if the
  reader may see the character's page.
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
