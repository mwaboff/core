# Live Updates

An open page has one event stream, `GET /api/live?on=journal:12`, and hears on it that something has changed. What has changed it loads with ordinary requests. The package `service/live` does everything about connections. A new feature adds two small classes and changes nothing there; `JournalLive` and `JournalLiveView` are the example.

1. **Choose a topic:** the feature's name and the ID it is about, `new LiveTopic("journal", campaignId)`. A page can listen to ten.
2. **Implement `LiveFeature`** as a Spring bean. `look` reads what this reader may know now, in a read-only transaction, with few queries: it runs for each listener after each change. Without access it throws `EntityNotFoundException`.
3. **In the `LiveView`, `known` is what this reader would get from the ordinary address,** and nothing else. A date or a version that also moves when something else changes doesn't belong in it. It needs `equals`, so a record or a list of records is a good choice.
4. **Call `liveConnections.look(topic)` in the transaction of every change to something in `known`.** It waits for the commit by itself. Never decide there who should hear of it: whoever knows it all already isn't told.
5. **Only what is too quick to be loaded goes through `liveConnections.pass`:** `LiveMessage.latest` if just the newest counts, `LiveMessage.moment` if it is worth nothing later. `allows` in the `LiveView` decides for each reader right before it is sent; until you write it, nobody gets anything.
6. **Test with `LiveListener`:** a change the reader may see, one they may not, one they may. They hear the first and the third. `LiveIntegrationTest` shows it with a made-up feature.

If `look` or `allows` fails, the pages lose this topic, with an error in the log. Their other topics go on.
