# Live API Reference

Base URL: `http://localhost:8080`

## Overview

A page has one connection that stays open, whatever it shows. Over it the server says when to look again; the contents
come from the ordinary addresses. It works with server-sent events, for `EventSource` in a browser.

A page listens to **topics**: a feature and the ID of what it is about, written `name:number`. A name has letters, digits and hyphens.

| Topic | About | Messages besides the common ones |
|-------|-------|----------------------------------|
| `journal:{campaignId}` | The [journal](journal-api.md) of a campaign, for its players and game masters | `line`, `ping` |

**Authentication:** A valid JWT token in an `AUTH_TOKEN` HttpOnly cookie.

---

## GET /api/live

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `on` | String | Yes | 1 to 10 topics with commas between them: `on=journal:12,journal:15` |

**Response:** `200 OK`, `text/event-stream`

```
retry:3127

data:{"topic":"journal:12","type":"changed","data":{"revision":"q8Zt0cW3yB-5mXk2LrPf1A"}}

data:{"topic":"journal:15","type":"gone"}

data:{"type":"beat"}
```

Each message is one JSON object. The events have no name, so one listener for `message` hears them all.

| `type` | When |
|--------|------|
| `changed` | Right after connecting, for each topic, and whenever something the reader may know has changed. Several changes can arrive as one message. `data` depends on the feature and can be empty |
| `gone` | The reader has no access to the topic, or there is no such thing or feature. All of these look the same. Nothing more comes for this topic |
| `lost` | The server can't say anything about this topic at the moment. Nothing more comes for it on this connection. Ask the ordinary address now and then, and for the topic again with the next connection |
| `beat` | After 25 seconds of silence, without a topic. If it doesn't come, the connection is broken |
| any other | Belongs to the feature, see there |

- `gone` and `lost` end one topic. The others go on. When none is left, the server ends the connection.
- The first messages come in any order.
- Nothing is repeated after an interruption. The first `changed` of the new connection tells whether something was
  missed.
- The server ends every connection after 30 minutes, and sooner when it stops, when the user signs out on any device and
  when their place in any campaign changes. The browser then connects again by itself, after the time in `retry`, between
  one and five seconds.

**Other answers,** all without a body:

| Status | When |
|--------|------|
| `204 No Content` | The user has 10 connections already. A browser doesn't try again by itself after this |
| `400 Bad Request` | No topic, more than ten, or one that isn't written as `name:number` |
| `401 Unauthorized` | Nobody is signed in |
