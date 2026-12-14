# Parking lot

Ideas that failed the feature test in `AGENTS.md` (rule 3), kept here so they
stop coming back. Each line: the idea, the date, and which part of the test it failed.
Post-beta candidates (lyrics) live here until they pass the test.

| Idea | Date | Failed because |
| --- | --- | --- |
| Lyrics | 2026-11-01 | Post-beta; must pass the feature test first |
| WebRTC remote access | 2026-11-01 | Out of scope for v1; VPN or HTTPS reverse proxy instead |
| Playback speed for books and episodes | 2026-11-02 | Not used weekly by most; a speed set in the web UI is followed |
| A series view for books | 2026-11-02 | Not used weekly; the server's autoplay already goes on to the next book of a series |
| Podcast transcripts | 2026-11-02 | Not used weekly; 2.11 only |
| Download from Home's and the Library's tiles | 2026-11-08 | Their items come from the index, which does not know where an item is from; a book's page and a podcast's episodes offer it |
| Signing in to Audiobookshelf with OpenID | 2026-11-08 | Not needed for the household; username and password, as Lissen started |
| Downloading a podcast's new episodes by themselves | 2026-11-08 | Not asked for; one tap per episode works untold |
| Streaming a book or an episode straight from Audiobookshelf on This phone, without a download (seeks at once, as in Lissen and Absorb) | 2026-11-10 | A second playback path beside Music Assistant's, which then knows nothing of what the phone plays (Up next, Play on, its own progress); needs trying on a phone first. A download already plays from the phone this way. To build: `LocalPlayback` with an HTTP source on the app's OkHttp client and Audiobookshelf's token, a manifest planned without downloading (`DownloadTask.plan`), progress as for downloads |
| Pinning an endless mix to Home, a mix of a genre, a page that shows a mix's songs before it plays | 2026-11-12 | Not asked for; one tap plays, and the web UI has the page |
| The DJ for a guest, and for a book, an episode or a station | 2026-11-12 | A guest may not read the hosts' names; the plugin talks between songs and nothing else was tried |
| See all, paging or a choice of source for similar songs and artists | 2026-11-12 | The server sends 25 at most; no second screen for them |
| A tap on the blackbird at the foot of Settings that makes it cock its head | 2026-11-12 | Not asked for; a picture needs no answer, and it would be a stop for TalkBack that says nothing |
| Home Assistant actions on a widget's buttons (a webhook or a service call) | 2026-11-19 | Needs setting up in Home Assistant for each button, and its app already has action and media widgets that stand beside Amsel's |
| A sideways swipe on a widget between its cover and its buttons | 2026-11-19 | Not possible: the home screen takes sideways swipes to page (developer guide, Launcher3); a widget sees taps and vertical swipes, and a StackView's flick shows a stack of cards. A tap to switch would hide what a tap on the widget does now, open Now Playing |
| Widgets live while nothing plays through Amsel | 2026-11-23 | Takes a permanent notification nobody asked for, or notification access (Home Assistant's two ways), or push from the server, which Music Assistant has not; a look every 30 minutes comes close |
| A book rewinds a few seconds when it plays again after a long pause (as Absorb does) | 2026-12-14 | Each resume would be a seek, and up to 2.11.0b7 a pause soon after a seek saves a place too far ahead (API-NOTES, "A pause after a seek"); the 15 s swipe and Undo after a long jump cover most of it |
| Every play of a book starts at its newest known place, queue or server, whichever button | 2026-12-14 | Before schema 127 the server does not say whose a queue is, so a play could take another listener's place; the two causes of a stale place (Play on, a pause after a seek) are fixed instead |
| After the sleep timer, an offer to go back to where it was set | 2026-12-14 | Not asked for; needs trying in the household first |
