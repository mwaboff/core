# Journal API Reference

Base URL: `http://localhost:8080`

## Overview

A campaign's journal is made of **pages**, and a page of **parts**. The page of a session also has
**lines**, short parts written while it is played, and a map has **pins**. A page can lie on the **table**,
where all players see the same. Those who run the campaign decide
for each page, each part and each pin who may see it. An answer holds only what its reader may see; it never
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

`audience` of a page, part or pin is one of:

| Value | Meaning |
|-------|---------|
| `GM` | Only the game masters |
| `ALL` | Every player. On a part or pin: everyone who has its page |
| `SOME` | The players named for it |

A player sees a part, line or pin only if they see its page as well. On the table is only what is `ALL`, on a page
that is `ALL`: a page that no longer is leaves the table at once and doesn't come back by itself.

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
| `409` | `Readers Changed` | The page, line or pin has other [readers](#readers) than `readers` in the request says. Nothing is saved. Load the page, show who can read it, and let the author decide again |

Adding a picture has refusals of its own, see [there](#post-apidhcampaignscampaignidjournalgmpictures).

An ended campaign can still be read. Nothing goes on in it: no session runs, no line is live and the table is
empty.

---

## Shared objects

### Page kinds

`SESSION`, `PERSON`, `PLACE`, `QUEST`, `HISTORY`, `CHARACTER`, `FRAME`, `OTHER`, `MAP`, `PICTURE`

### Session

```json
{ "number": 6, "date": "2026-12-20", "running": true }
```

Only on `SESSION` pages. `number` and `date` are left out if unknown. `running`: the session is being played.
At most one is.

### Line

```json
{ "id": "m2qp7d4wk3x9", "text": "The river runs backwards.", "at": "2026-12-20T20:14:00", "live": true, "forYou": false }
```

- `at`: when it was written (UTC).
- `live`: `true` while a game master is writing it and everyone reads along, otherwise left out. At most one
  line is live, and only for 30 seconds after its last change. Its text can be empty.
- For game masters `audience`, [`readers`](#readers) and [`stamp`](#stamp) instead of `forYou`, and `step`, the number of
  its last change.

### Pin

```json
{
  "id": "n1x9m2qp7d4w", "x": 0.41, "y": 0.63, "label": "The inn", "sign": "INN", "forYou": false,
  "link": { "id": "k3x9m2qp7d4w", "kind": "PERSON", "title": "Silas", "summary": "Runs the inn", "picture": { "id": "p4d4wk3x9m2q", "width": 1600, "height": 900 } }
}
```

A pin on a `MAP` page.

- `x` and `y`: its place from the left and from the top, 0 to 1 of the picture's width and height. So it stays where
  it is when the map gets another picture.
- `label` is left out if it has none.
- `sign`: `STAR`, `TOWN`, `INN`, `FORT`, `BELL`, `BRIDGE`, `TREES`, `ANCHOR`, `MARKET`, `LAMP`, `SHIP`, `SCROLL`, `PERSON`,
  `SKULL`, `EYE`, `COIN`, `WAVE`, `FIRE` or `CHEST`.
- `link`: the page it leads to. Left out if it leads nowhere, and if the reader may not see that page: the two can't be
  told apart. On the table only pages that are `ALL` are linked.
- For game masters `audience`, [`readers`](#readers) and [`stamp`](#stamp) instead of `forYou`, and `link` has only `id`,
  `kind` and `title`.

### Picture

```json
{ "id": "p4d4wk3x9m2q", "title": "The harbor", "width": 1600, "height": 900 }
```

The `picture` of a page. It is there wherever the page is named with more than its title: in the lists, news, the last
session, hits of a search, the table and the page itself. Left out if the page has none. `title` is the game master's
name for the picture and can be empty. Only answers for game masters have it: what players read, and what a game
master reads as one of them or on the table, has `id`, `width` and `height` only.
`width` and `height` are those of the large file in pixels. The files are at
[`/journal/pictures/{pictureId}`](#get-apidhcampaignscampaignidjournalpicturespictureid).

### TableNote

```json
{ "pageId": "k3x9m2qp7d4w", "kind": "MAP", "title": "The harbor", "picture": { "id": "p4d4wk3x9m2q", "width": 1600, "height": 900 }, "since": "2026-12-20T20:30:00" }
```

What is on the table. `since` is a new time whenever the page is shown again after it was taken away. Left out if
nothing is on the table.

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

### Readers

```json
"Zk3uT0vWm1sQxY7bR9dLfA"
```

Stands for who really reads something now, not for whom it is meant. Only answers for game masters have it: a page, each
line and each pin, and an [AudienceChange](#audiencechange). Send back the one that belongs to what the author sees; if it
isn't so any more, the change is refused with `Readers Changed` and nothing is saved.

- That of a page is about the page and each of its parts, in any order. Lines and pins have their own.
- A part, line or pin is read by whoever it is for and has the page as well.
- A player who runs the campaign for a while doesn't count until they are a player again, though `audience` still names
  them.
- What only game masters read has the value `GM`, whatever the parts of a hidden page are for. So it is known for
  something new before any answer. Otherwise it is opaque; the same readers always give the same value.
- A request for what is stored already always succeeds, so it can be repeated.

### Stamp

```json
"Hc8vN2wQe4RtY6uIoP1aSd"
```

Stands for what one thing says and who it is for. Only answers for game masters have it: a page, each part, line and
pin, and everything in `now` of an [AudienceChange](#audiencechange). When something is given to players, send the
stamps that belong to what the author sees as `seen`, by the IDs of the things:

```json
{ "k3x9m2qp7d4w": "Hc8vN2wQe4RtY6uIoP1aSd", "x4wk3x9m2qp7": "b7KpLm3XzQ9sDfGhJ2kWvA" }
```

- Checked are the page and whatever a player would newly see by the change. If one of them has another stamp by now, or
  none in `seen`, the change is refused with `Edit Conflict` and nothing is given. Only the page may be missing: if no
  player newly gets it, and for a line.
- A change that gives nobody anything new isn't checked. Nothing else on the page matters, so `seen` can name everything
  the author sees.
- The stamp of a page is about its title, summary and picture, that of a part or line about its texts, that of a pin about
  all of it. Each is also about the audience, and about who of those are players now.
- A new line needs no `seen`: its text is in the same request.
- `readers` is for saving a text: who would read it. `seen` is for giving one: what would be read. With `seen`, `readers`
  isn't needed.
- It is opaque.

### Revision

`revision` is a short text made from everything its reader may see. It is a new one when something of that
changes, and stays the same when only something hidden changes. The start of the journal and the status
give the same reader the same one. The table and, for whom it is visible, the Fear are part of it. `live` isn't: it
runs out by the clock.

### Links in texts

`text` is Markdown as typed, so escape it when showing it. A link to another page is
`[words](page:ID)`, a picture is `![words](picture:ID)`. Before a player reads a text, the server takes
out every reference to something they may not see or that doesn't exist: a link becomes its words, a
picture goes. This is for references written as above, with or without a title in quotes. With any other
spelling, such as a reference link or an encoded address, the whole paragraph is left out.

A picture in a text a player may see is shown to them by that: it has no audience of its own. In titles, summaries
and headings references to pictures are always taken out.

### Pictures in texts

An answer with the texts of a page has `pictures`, so that room can be made for each before it is loaded:

```json
"pictures": [ { "id": "p4d4wk3x9m2q", "width": 1600, "height": 900 } ]
```

One entry for each picture in the `text` of the `parts` and `lines` of that answer, so after what the reader may not
see is taken out. Each once, the parts before the lines, in the order of the texts. A reference to a picture that
doesn't exist has no entry. The list is always there. It is not the `picture` of the page, and has no `title`, for
game masters either.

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
    { "id": "s5m2qp7d4wk3", "kind": "SESSION", "title": "The flood", "session": { "number": 6, "date": "2026-12-20", "running": false }, "forYou": false },
    { "id": "k3x9m2qp7d4w", "kind": "PERSON", "title": "Silas", "summary": "Runs the inn", "isNew": true, "forYou": true }
  ],
  "characters": [
    { "sheetId": 12, "name": "Maren", "ancestry": "Elf", "community": "Wildborne", "className": "Ranger", "level": 3, "pageId": "c7d4wk3x9m2q" }
  ],
  "news": [
    { "pageId": "k3x9m2qp7d4w", "partId": "x4wk3x9m2qp7", "kind": "PERSON", "title": "Silas", "heading": "A debt", "forYou": true }
  ],
  "lastTime": { "id": "s5m2qp7d4wk3", "title": "The flood", "session": { "number": 6, "date": "2026-12-20", "running": false }, "excerpt": "Maren is free and the harbor is under water…" },
  "table": { "pageId": "k3x9m2qp7d4w", "kind": "PERSON", "title": "Silas", "since": "2026-12-27T20:30:00" },
  "fear": { "value": 7, "max": 12 }
}
```

- `pages`: sessions first, the highest number on top, then all others by title.
- `characters`: every player character by name, with or without a page. `pageId` is there only if the
  reader may see the character's page.
- `isNew`: `true` if the page or something on it is new to the player, otherwise left out.
- `forYou` in `pages`: `true` if the page, or anything on it that the player has, is for some players only, the reader
  among them.
- `news`: three new things at most, each page once: first what is for some players only, then the latest. New is a
  page the player never opened, without `partId`, or a part given to them after they last opened the page. Of
  several such parts it names the newest, one for some players before all others. `forYou` is `true` if the page or
  something new on it is for some players only. So it can be `false` while it is `true` for the page in `pages`.
  Nothing is new for longer than 14 days after it was given. A line counts only if it is for some players, and while
  a session runs its page is not new if it has nothing but lines for everyone.
- `lastTime`: the session with the highest number the player may see, without the running one; left out if there
  is none. `excerpt` is the summary, or else the beginning of the text or lines as plain text.
- `table`: a TableNote. `fear`: left out unless the game master shares it.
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
  "lines": [],
  "pins": [],
  "pictures": [],
  "mentionedIn": [
    { "id": "s5m2qp7d4wk3", "kind": "SESSION", "title": "The flood" }
  ]
}
```

- `session` on `SESSION` pages, `character` on `CHARACTER` pages.
- `lines`: on `SESSION` pages, the oldest first; otherwise empty.
- `pins`: on `MAP` pages, from top to bottom; otherwise empty.
- `forYou`: `true` if the page, part, line or pin is for some players only, the reader among them.
- `mentionedIn`: the other pages the reader may see that link to this one, in a text or with a pin they may see.

### GET /api/dh/campaigns/{campaignId}/journal/search?q={words}

Searches titles, summaries, headings, texts and the labels of pins.

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `q` | String | Yes | 2 to 100 characters, else `400` on `q`. Every word has to occur; case and accents don't matter |

**Response:** `200 OK`

```json
[
  { "pageId": "k3x9m2qp7d4w", "partId": "x4wk3x9m2qp7", "kind": "PERSON", "title": "Silas", "snippet": "A debt: He owes Pell money.", "forYou": false }
]
```

- At most 20 pages, each once at its best place: titles first, then summaries, headings, texts and labels.
- Words may be spread over the title and one other place, so "silas debt" finds the part "A debt" on the
  page "Silas".
- `partId` only if the words stand in a part. For the label of a pin the hit is its map, and `snippet` the label.
- `forYou`: `true` if the page, or the part, line or pin with the words, is for some players only, the reader among them.
- `snippet` is plain text, about 120 characters around the first word. If the title has all the words, it is
  the summary, or left out.

### GET /api/dh/campaigns/{campaignId}/journal/table

The table: the page that is shown, what was written last, and the Fear. The same answer for every player.

**Response:** `200 OK`

```json
{
  "page": { "id": "k3x9m2qp7d4w", "kind": "PLACE", "title": "The harbor", "forYou": false, "parts": [], "lines": [], "pins": [], "pictures": [] },
  "lines": [ { "id": "m2qp7d4wk3x9", "text": "The river runs backwards.", "at": "2026-12-20T20:14:00", "forYou": false } ],
  "pictures": [],
  "fear": { "value": 7, "max": 12 }
}
```

- `page`: as above, with only what everyone may see and without `mentionedIn`. Left out if nothing is on the table.
- `lines`: the last three lines of the running session that are for everyone, the oldest first.
- `pictures`: the [pictures in the texts](#pictures-in-texts) of these `lines`. Those of the page's texts are in `page.pictures`.
- `fear`: left out unless the game master shares it.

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
- `table`: a TableNote, left out if nothing is on the table.

### Live: the topic journal:{campaignId}

Whoever may read the journal can listen to it on the page's [live connection](live-api.md), `GET /api/live?on=journal:12`.

| `type` | `data` | When |
|--------|--------|------|
| `changed` | `{ "revision": "q8Zt0cW3yB-5mXk2LrPf1A" }` | Right after connecting, and whenever something the reader may see has changed. `revision` is the one of the status. For characters see below |
| `line` | `{ "pageId": "k3x9m2qp7d4w", "lineId": "m2qp7d4wk3x9", "text": "The river runs ba", "live": true }` | For players only, with each change of the live line: all of its text, but only the words of links. `live` is `false` with the last one. A text that is overtaken, by the next one or by the end of the line, is left out; then `changed` follows |
| `ping` | `{ "pageId": "h2wk3x9m2qp7", "x": 0.4, "y": 0.6, "name": "Maren" }` | Somebody points at a spot on a map the reader may see, see [below](#post-apidhcampaignscampaignidjournalpagesmapidpings). Also to the one who pinged |
| `gone` | | The reader has no access any more, or the campaign was deleted |

- While a line is live, its text alone sends no `changed`, although the revision is a new one.
- A change of a character, such as a new level, sends no `changed` either, only a new title of its page does. Ask
  for the status now and then to notice it.

### POST /api/dh/campaigns/{campaignId}/journal/pages/{mapId}/pings

Points at a spot on a map. Whoever may see the map may do this, and all who may see it and listen to the journal get a
`ping`. It isn't stored: who isn't connected never hears of it.

**Request Body:** `{ "x": 0.4, "y": 0.6 }`, places as for a pin.

- `name` in the message is made here: the player's character in this campaign, their user name if they have none or
  several, and `GM` for a game master.
- More than four in a second from one user are dropped, with the same answer.

**Response:** `204 No Content`

**Errors:** `404` for a page that isn't a map or that the user may not see, `400` for a spot outside of the map and in an
ended campaign.

### PUT /api/dh/campaigns/{campaignId}/journal/pages/{pageId}/seen

Remembers that the player has opened the page, so that it is no longer new. No body. Works in an ended
campaign too. For a game master nothing happens.

**Response:** `204 No Content`

### GET /api/dh/campaigns/{campaignId}/journal/pictures/{pictureId}

A picture as a JPEG (`image/jpeg`).

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `size` | String | No | `small` for the small file, at most 400 pixels on its longer side. Otherwise the large one |

Players get it if they see a page with this picture or a text it stands in, game masters always. Otherwise `404`, as
for a picture that doesn't exist. The address takes no `as`.

A picture never changes. Browsers may keep it, but ask each time (`Cache-Control: no-cache, private` and an `ETag`):
the answer is `304 Not Modified` as long as the reader may still see it, and `404` from then on.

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
  "nextSessionNumber": 7,
  "table": { "pageId": "k3x9m2qp7d4w", "kind": "PERSON", "title": "Silas", "since": "2026-12-27T20:30:00" },
  "fear": { "value": 7, "max": 12, "shared": false }
}
```

- `pages` and `characters` as for players, in the same order, plus `audience` and, on a `PERSON` page, `npc`.
- `players`: without those who also run the campaign.
- `fear.shared`: whether players see it.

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
  "readers": "GM",
  "stamp": "Hc8vN2wQe4RtY6uIoP1aSd",
  "parts": [
    { "id": "x4wk3x9m2qp7", "heading": "A debt", "text": "He owes [Pell](page:q8d4wk3x9m2q) money.", "audience": { "kind": "ALL" }, "stamp": "b7KpLm3XzQ9sDfGhJ2kWvA" }
  ],
  "lines": [],
  "pins": [],
  "pictures": [],
  "mentionedIn": []
}
```

- `session` and `character` as for players.
- `shown`: only on `SESSION` pages, the pages that were on the table while it ran, as `id`, `kind` and `title`.
- `readers`: the [Readers](#readers) of the page and its parts.
- `stamp`: the [Stamp](#stamp) of the page itself, and of each part.

### POST /api/dh/campaigns/{campaignId}/journal/gm/pages

Makes a page that only game masters see.

**Request Body:**

```json
{
  "kind": "PERSON",
  "title": "Silas",
  "summary": "Runs the inn",
  "pictureId": "p4d4wk3x9m2q",
  "sheetId": 44,
  "parts": [ { "heading": "A debt", "text": "He owes Pell money.", "audience": { "kind": "GM" } } ]
}
```

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `kind` | String | Yes | A page kind |
| `title` | String | Yes, except for `CHARACTER` | At most 200 characters. Ignored for `CHARACTER` |
| `summary` | String | No | At most 300 characters |
| `pictureId` | String | For `MAP` and `PICTURE` | A picture of this campaign |
| `sheetId` | Long | For `CHARACTER` | `CHARACTER`: a player character of the campaign. `PERSON`: an NPC of it. One that has no page yet |
| `session` | Object | No | `SESSION` only: `number` (0 to 9999, default: the highest plus one) and `date` |
| `parts` | Array | No | At most 100. A `MAP` or `PICTURE` has none |
| `parts[].heading` | String | No | At most 200 characters |
| `parts[].text` | String | Yes | At most 50,000 characters, may be empty |
| `parts[].audience` | Object | No | Default `ALL`: everyone who gets the page |

**Response:** `201 Created` with the page as above.

**Errors:** `400` on `pages` if the campaign has 1,000 pages, on `parts` if its headings and texts have more than
2,000,000 characters.

### PUT /api/dh/campaigns/{campaignId}/journal/gm/pages/{pageId}

Replaces the contents of a page, all at once. What is left out is emptied. The page's own audience stays.

Pins aren't part of this and stay as they are.

**Request Body:** as for `POST`, and:

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `version` | Integer | Yes | The version the author started from |
| `readers` | String | No | The `readers` of the page as the author sees them. Left out: not checked |
| `kind` | String | Yes | Can change only among `PERSON`, `PLACE`, `QUEST`, `HISTORY` and `OTHER` |
| `title` | String | Yes, except with a character's `sheetId` | |
| `pictureId` | String | For `MAP` and `PICTURE` | Left out: the page has no picture any more |
| `sheetId` | Long | No | Left out: the page isn't tied to a sheet any more |
| `session.number` | Integer | No | No default here |
| `parts` | Array | Yes | All parts in order. One of the page that isn't among them is deleted. Lines aren't parts here and stay as they are |
| `parts[].id` | String | No | A part of this page; left out for a new one |
| `parts[].audience` | Object | No | Only if the author chose it. Without it an old part keeps its audience; a new one is `ALL` if the page is `GM`, otherwise `GM` |
| `parts[].likePart` | String | No | For a new part instead of `audience`: the ID of a part of this page. The new one gets the audience that part has before this save |

**Response:** `200 OK` with the page as above. `version` goes up by one if the contents changed, not for a changed
audience. The answer also has `change`, an [AudienceChange](#audiencechange) with every part whose audience this
request changed; a new part that isn't `GM` stands in `before` as `GM`. The repeat of a save changes nothing, so its
lists are empty.

**Errors:** `409` if `version` isn't the stored one, or a part named by `id` or `likePart` isn't on the page, or if the page
has other `readers` than the request says (`Readers Changed`); nothing is saved. A request that says exactly what is
stored already always succeeds, so a save can be repeated.

### DELETE /api/dh/campaigns/{campaignId}/journal/gm/pages/{pageId}

Deletes a page for good, with its parts and pins. Pins on other maps that led to it stay, without `link`. **Response:** `204 No Content`

### GET /api/dh/campaigns/{campaignId}/journal/gm/search?q={words}

Like the search for players, over everything. Each hit also has the `audience` of the part or pin with the words,
or of the page if they stand in neither. Players get `404`.

**Response:** `200 OK`

```json
[
  { "pageId": "k3x9m2qp7d4w", "partId": "x4wk3x9m2qp7", "kind": "PERSON", "title": "Silas", "snippet": "A debt: He owes Pell money.", "audience": { "kind": "SOME", "userIds": [7] } }
]
```

---

## Pins for game masters

For everybody else these addresses are a `404`.

### POST /api/dh/campaigns/{campaignId}/journal/gm/pages/{mapId}/pins

Sets a pin that only game masters see.

**Request Body:** `{ "x": 0.41, "y": 0.63, "label": "The inn", "sign": "INN", "linkPageId": "k3x9m2qp7d4w" }`

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `x`, `y` | Number | Yes | 0 to 1 |
| `label` | String | No | At most 80 characters |
| `sign` | String | No | Default `STAR` |
| `linkPageId` | String | No | A page of this campaign |

**Response:** `201 Created` with the [Pin](#pin).

**Errors:** `400` on `pins` if the map has 200, `404` for a page that isn't a map.

### PUT /api/dh/campaigns/{campaignId}/journal/gm/pins/{pinId}

Replaces a pin. What is left out is emptied; the audience stays. If two change it, the last one wins.

**Request Body:** as for `POST`, and `readers`, the [Readers](#readers) of the pin as the author sees them. Left out: not
checked. **Response:** `200 OK` with the pin.

**Errors:** `409` with `Readers Changed` for a change, if the pin has other `readers` than the request says.

### DELETE /api/dh/campaigns/{campaignId}/journal/gm/pins/{pinId}

Deletes a pin for good. **Response:** `204 No Content`

---

## Pictures for game masters

For everybody else these addresses are a `404`.

### POST /api/dh/campaigns/{campaignId}/journal/gm/pictures

Adds a picture. Only game masters see it until a page or a text uses it. The client makes both files; the server
checks them and stores them as they are.

**Request Body:** `multipart/form-data`

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `large` | File | Yes | JPEG, at most 4 MB and 4,000 pixels on its longer side |
| `small` | File | Yes | The same picture as a JPEG of at most 200 KB and 400 pixels |
| `title` | String | No | At most 200 characters, may be empty |

Names of files are ignored.

**Response:** `201 Created` with a [Picture](#picture).

**Errors:**

| Status | `error` | When |
|--------|---------|------|
| `400` | `Validation Failed` | A file is missing (named in `fieldErrors`), the title is too long, or the body isn't such a form (`body`) |
| `413` | `Picture Too Large` | A file has too many bytes |
| `415` | `Not A Picture` | A file isn't a JPEG, its header is damaged, or it has too many pixels |
| `507` | `Campaign Full` | The campaign has 200 MB or 2,000 pictures, and none that can be deleted |
| `507` | `Server Full` | All campaigns together have 2 GB, or the server's disk is too full |

No address deletes a picture. One that no page and no text uses, and that is older than 7 days, is deleted at night, or
when its campaign is full and somebody adds another one. The pictures of a deleted campaign go after 30 days.

### PUT /api/dh/campaigns/{campaignId}/journal/gm/pictures/{pictureId}

Changes the title of a picture. The files never change.

**Request Body:** `{ "title": "The harbor" }`. Required, at most 200 characters, may be empty.

**Response:** `200 OK` with a [Picture](#picture).

---

## Changing who sees what

For everybody but game masters these addresses are a `404`.

### AudienceChange

What a change did, and all that is needed to undo it.

```json
{
  "now": [
    { "type": "PAGE", "id": "k3x9m2qp7d4w", "audience": { "kind": "ALL" }, "stamp": "Hc8vN2wQe4RtY6uIoP1aSd" },
    { "type": "PART", "id": "x4wk3x9m2qp7", "audience": { "kind": "SOME", "userIds": [7] }, "stamp": "b7KpLm3XzQ9sDfGhJ2kWvA" }
  ],
  "before": [
    { "type": "PAGE", "id": "k3x9m2qp7d4w", "audience": { "kind": "SOME", "userIds": [7] } },
    { "type": "PART", "id": "x4wk3x9m2qp7", "audience": { "kind": "ALL" } }
  ],
  "state": "q0F3mM8cVd1yT6sLw2ZbKg",
  "readers": "Zk3uT0vWm1sQxY7bR9dLfA"
}
```

- `now` and `before` list exactly the things whose audience changed, in the same order. Both are empty
  if everything was as asked for already.
- `state` stands for the whole page right after the change. It is only for sending back.
- `readers`: the [Readers](#readers) of the page right after the change. Not needed for undoing.
- `stamp`: the new [Stamp](#stamp) of each thing in `now`, for what is given next. Left out for what wasn't as in the
  request's `seen` before the change: load the page to see it.

### PUT /api/dh/campaigns/{campaignId}/journal/gm/audience

Changes who a page, a part or a pin is for.

**Request Body:**

```json
{
  "type": "PART", "id": "x4wk3x9m2qp7", "audience": { "kind": "ALL" }, "openPage": true,
  "seen": { "k3x9m2qp7d4w": "Hc8vN2wQe4RtY6uIoP1aSd", "x4wk3x9m2qp7": "b7KpLm3XzQ9sDfGhJ2kWvA" }
}
```

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `type` | String | Yes | `PAGE`, `PART` or `PIN`; a line is a `PART` |
| `id` | String | Yes | The ID of the page, part or pin |
| `audience` | Audience | Yes | Who it is for from now on. `400` on `audience.userIds` for somebody who isn't in the list of players |
| `openPage` | Boolean | No | For a part or pin: whoever it is for gets the page too, if they don't have it. Default `false` |
| `seen` | Object | No | The [stamps](#stamp) of the page and the things on it as the author sees them, by their IDs. Left out: not checked, and the answer has no stamps |
| `readers` | String | No | The `readers` of the page as the author sees them. Left out: not checked. Not needed with `seen` |

- Without `openPage` the page stays as it is, so a part can be for somebody who doesn't see it yet.
- With `openPage`, the players who get the page see this part or pin and nothing else on it: all others with
  `ALL` are narrowed to those who had the page before, and the newcomers are taken off those that name
  them. `now` and `before` list those as well.
- Changing a page leaves the audiences of its parts and pins alone.

**Response:** `200 OK` with an AudienceChange.

**Errors:** `400` for a value that isn't valid or an ended campaign, `404` if the campaign's journal has
no such page, part or pin, `409` with `Edit Conflict` if a player would newly see something that isn't as in
`seen`, and with `Readers Changed` if the page has other `readers` than the request says. A request for what is so already
always succeeds; its answer has the `readers` of now.

### PUT /api/dh/campaigns/{campaignId}/journal/gm/audience/undo

Undoes a change: sets everything in it to `before`, or nothing at all.

**Request Body:** the AudienceChange as the server answered it.

**Response:** `200 OK` with the AudienceChange of undoing, which can be undone too.

**Errors:** `400` if `now` and `before` don't name the same things or the campaign has ended, `409` if

- something in it doesn't have the audience in `now` any more, or is gone,
- `before` names somebody who is no longer a player of the campaign, or
- a player would see something again, and the page or something on it has changed since, a text included.

---

## Sessions and lines

For everybody but game masters these addresses are a `404`.

### POST /api/dh/campaigns/{campaignId}/journal/gm/sessions

Makes a page for a new session, titled `Session 6`, that only game masters see, and lets it run. The session that
ran before ends.

**Request Body:** `{ "number": 6, "date": "2026-12-20" }`. Both are optional; `number` (0 to 9999) defaults to the
highest plus one. Send it, because only then the repeat of a request is recognized: if this number is running
already, the answer is that session.

**Response:** `201 Created` with the page as for `GET /gm/pages/{pageId}`.

### DELETE /api/dh/campaigns/{campaignId}/journal/gm/sessions/running

Ends the running session. Its page and lines stay. Whatever is on the table comes off it, as with
[`DELETE /journal/gm/table`](#delete-apidhcampaignscampaignidjournalgmtable). **Response:** `204 No Content`, also if none
runs; then the table stays as it is.

### POST /api/dh/campaigns/{campaignId}/journal/gm/lines

Writes a line of the running session.

**Request Body:**

```json
{ "text": "The river runs backwards.", "audience": { "kind": "ALL" }, "live": false, "key": "0b6f4c1e" }
```

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `text` | String | Yes | At most 2,000 characters. Empty only with `live` |
| `audience` | Audience | Yes | `GM` or `ALL`. With `ALL` everyone gets the session's page too and sees nothing else on it, as with `openPage` |
| `live` | Boolean | No | Everyone reads along while it is written. Only with `ALL`. A line that was live before stops being it, and is deleted if it is empty |
| `key` | String | No | A new name for each line, made by the client, at most 36 characters. If the campaign has a line with this key, nothing is written and the answer is that line |

**Response:** `201 Created`

```json
{
  "line": { "id": "m2qp7d4wk3x9", "text": "The river runs backwards.", "at": "2026-12-20T20:14:00", "step": 0, "audience": { "kind": "ALL" }, "readers": "Zk3uT0vWm1sQxY7bR9dLfA", "stamp": "b7KpLm3XzQ9sDfGhJ2kWvA" },
  "change": { "now": [], "before": [], "state": "q0F3mM8cVd1yT6sLw2ZbKg" }
}
```

`change` is an [AudienceChange](#audiencechange). A line for everyone stands in `before` as `GM`, so undoing keeps its
text for the game masters. For a repeated `key` it has this line at most, not what else the first request opened.

**Errors:** `400` `Invalid Operation` if no session runs; `400` on `text` if the session has 1,000 lines or the
journal is full.

### PUT /api/dh/campaigns/{campaignId}/journal/gm/lines/{lineId}

Changes the text of a line, of any session.

**Request Body:** `{ "text": "The river runs ba", "live": true, "step": 4 }`

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `text` | String | Yes | All of the text, at most 2,000 characters. Empty only with `live` |
| `live` | Boolean | No | `true` keeps the live line live, also after a pause. Default `false` makes it an ordinary line |
| `step` | Integer | No | Counts up with each request while a line is written. A request whose number isn't higher than the line's last one arrived late: it changes nothing. Without a number the text is always saved |
| `readers` | String | No | The [Readers](#readers) of the line as the author sees them. Left out: not checked |

Only `POST` makes a line live. If it isn't any more, because it was hidden, another line is live or the session has
ended, `live: true` saves the text and the answer has no `live`.

**Response:** `200 OK` with the line as stored.

**Errors:** `409` with `Readers Changed` for a new text, if the line has other `readers` than the request says.

### DELETE /api/dh/campaigns/{campaignId}/journal/gm/lines/{lineId}

Deletes a line for good. **Response:** `204 No Content`

---

## Table and Fear

For everybody but game masters these addresses are a `404`.

### PUT /api/dh/campaigns/{campaignId}/journal/gm/table

Puts a page on the table in place of what was there.

**Request Body:** `{ "pageId": "k3x9m2qp7d4w", "share": true }`. `share` (default `false`) makes a page that isn't `ALL`
so in the same step; its parts keep their audience. With `share` also `seen`, the [stamps](#stamp) of the page and the
things on it as the author sees them, by their IDs, or `readers`, the [Readers](#readers) of the page. Left out: not
checked.

**Response:** `200 OK` with `{ "table": TableNote, "change": AudienceChange }`. Undoing the change takes the page back
and so off the table.

**Errors:** `409` if the page isn't `ALL` and `share` isn't `true`, also if a player would newly see something
that isn't as in `seen`, and with `Readers Changed` if it isn't `ALL` and has other `readers` than the request says. Then
it is neither shared nor shown.

### DELETE /api/dh/campaigns/{campaignId}/journal/gm/table

Leaves nothing on the table. Everyone keeps the page. **Response:** `204 No Content`

### PUT /api/dh/campaigns/{campaignId}/journal/gm/fear

Shows the Fear to the players or hides it: here, on the table and in the campaign's own answers. The number is set with
`PATCH /api/dh/campaigns/{id}/fear`.

**Request Body:** `{ "shared": true }`

**Response:** `200 OK` with `{ "value": 7, "max": 12, "shared": true }`

---

## Characters

When a character is renamed or approved for the campaign, the title of its page follows. After the character
has left or was deleted, the page keeps the last name and can be renamed.
