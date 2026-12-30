# Architecture

| Module | Holds |
| --- | --- |
| `:api` | Pure Kotlin/JVM: `MaClient` (the connection loop, `ConnectionState`), `MaSocket` (one WebSocket), `MaApi` (commands), `MaAuth` (probe, sign-in), `SpeakerAccess`, `ServerAddress`, `ImageUrls`, `localCleartext()` |
| `:data` | `DataGraph`, which builds `Session` (with `SocketController` and `SessionStore`), `SyncController`, `PrefsStore` (DataStore), `ServerDiscovery`, `LibraryRepository` (the Room index), `SpeakerRepository`, `SpeakerAccessController` (with `HomeNetworkDetector` and `GroupMembership`), `HomeRepository`, `ExtrasRepository`, `PageCache` and the downloads (`DownloadRepository`, `AbsClient`); `KeystoreTokenCipher` |
| `:playback` | `DataPlaybackGraph`, which builds `PhoneSpeaker`, `LocalPlayback` (ExoPlayer for downloads), `PlayDispatcher`, `SeekDispatcher` and `MaSpeakerCommands`; `PlaybackService` (one Media3 `MediaLibraryService`), `RemotePlayer`, `ExternalRequestHandler`, `BrowseTree` (Android Auto), `DownloadService` |
| `:app` | `AmselApp`, `AppGraph`, `MainActivity`, screens and ViewModels, app-wide controllers (`app/`), widgets (`widget/`, `WidgetController`) |
| `:sendspin` | The official app's Sendspin module, vendored unchanged (`sendspin/VENDORED.md`); only `:playback` uses it and its Ktor client |

`:app` → `:playback` → `:data` → `:api`. `AmselApp` builds one `AppGraph` per process: the app
scope, the one `OkHttpClient`, `DataGraph`, and `DataPlaybackGraph` as `PlaybackGraph.instance`
before Android can create `PlaybackService`. What runs for the app's life starts in `AppGraph.start`
and `DataGraph.start`: the hints and the update check once the app is in front, the sleep timer then
or with `PlaybackService`. Server behaviour and its evidence: `docs/API-NOTES.md`.

## Windows

Layouts follow the window, not the device: `ui/theme/WindowSize.kt` reads
`LocalWindowInfo.containerDpSize` (the rail from 600 dp wide, short under 480 dp, side by side when
wider than high) and `LocalPageWidth` (the window less the rail) sizes tiles and pages. `MainActivity`
keeps itself through turns, folds and resizes (`configChanges`), so Compose only lays out anew.

## Data flow

- **Reading.** `SyncController` reloads players and queues into `SpeakerRepository` and syncs the
  library index at each connect; events keep both current. Screens collect the repositories' flows.
  What the phone holds paints first and the server's answer replaces it: the index, `PageCache` (a
  page's item and first 100 rows, per server), Home's snapshot (`files/home.json`), covers in Coil's
  cache.
- **Commands** go through `MaSpeakerCommands`, `PlayDispatcher` and `SeekDispatcher`: one play and
  one seek at a time per speaker. A tap shows at once until the speaker reports it; what fails comes
  out of `PlaybackGraph.failures`, for the app's message, the car and the widgets alike.
- **Media session.** One `MediaLibrarySession` for the life of `PlaybackService` serves the app,
  notification, lock screen, Bluetooth, Android Auto and widgets. Its player, swapped with
  `session.player`, is a `RemotePlayer` for `DataPlaybackGraph.sessionTarget`: the chosen speaker,
  or This phone while its music goes on and the chosen speaker shows nothing. A remote speaker is
  `PLAYBACK_TYPE_REMOTE`, so volume keys move it; the timeline is the queue's current and next item.
- **This phone.** `PhoneSpeaker` is a `LocalOutput` under the same `RemotePlayer`: commands go to
  the server, audio comes over Sendspin, as Opus where data costs (under a VPN the network beneath
  decides); while it is connected a change waits 5 s, for a Wi-Fi that comes and goes. A download
  plays from its files in `LocalPlayback`'s ExoPlayer, swapped into the session, and needs no socket.
  While one is loaded, paused too, it is what the session and Now Playing show, so whatever else is
  to play on the phone stops it first.
- **Full storage.** What the user asked to keep says so, with Retry, when it cannot be saved. The
  rest, the library index too, goes through `unlessStorageFull` and stays as it was.
- **Session end** (sign-out, a refused token, a server set up anew) clears speakers, index, Home,
  pages, downloads, the Audiobookshelf sign-in, recent searches, bookmarks, widgets and covers;
  signing out the log too, which else shows why a session ended.
- **Other hosts.** Audiobookshelf's API for downloads (`AbsClient`); GitHub's `releases/latest`
  for updates (`UpdateController` installs only an APK with Amsel's package name and signing key,
  through a `PackageInstaller` session whose answer `UpdateResultReceiver` takes).

## Whom the speakers obey

No speaker in the home may start because someone is on the road. Two rules see to it, each on its
own:

- **Who asks.** A speaker obeys only Amsel itself: its screens, its widgets and its media card,
  which System UI shows (`ExternalControllerDetector`). What a car, a headset, a watch, the
  assistant or another app asks for is This phone's (`ExternalRequestHandler`), wherever the phone
  is and whatever the settings: a car presses play by itself each time it connects, in the driveway
  too. Media keys look alike, so those of Amsel's own buttons carry a mark made up anew in each
  process (`OwnPress`). Only the volume, which starts nothing, may come from anywhere.
- **From where.** Every command to the server goes out through `MaClient`, which asks `SpeakerAccess`
  first; a command it does not know counts as one for every speaker. `SpeakerAccessController` lets
  them through at home, and from anywhere once the person allows it (`Prefs.speakersFromAway`, off
  at first). This phone obeys everywhere, but on the road it first leaves a group with speakers at
  home, as they would play along. What was asked for at home and is due later, the end of a sleep
  timer, still goes through.

At home means on a Wi-Fi or a cable on which the phone met the server (`HomeNetworkDetector`): the
connection runs between two addresses of that network, past no router; where a VPN hides that, the
server announces itself there by mDNS. It is worked out again for each network joined and never
stored; where it is open, a command for a speaker waits up to 4 s for the announcement. A home that
is not recognised, such as one with the server on a network of its own, takes the switch, which Play
on shows then as well.

Away from home the app offers This phone alone (`DataPlaybackGraph.target`,
`PlaybackState.speakers`), and the speaker chosen before stays stored for the return, unless the
phone plays something by itself meanwhile. The screens follow at once, as the commands do. In the
background a speaker's media card outlasts a gap in the Wi-Fi of up to 20 s, as it could not come
back there.

## App

- **Shell.** `AppRoot` shows Setup or the app. `AppShell` lays the dock, the messages and Now
  Playing over the pages; each tab has its own stack (`TabStacks`), `RouteContent` maps a route to
  its screen, and every sheet is an `AppSheet`.
- **What plays.** `PlaybackState` holds it for the screens, with `OptimisticTransportState` over it
  until the speaker reports. `PlaybackController` sends through `SessionConnection`, the app's one
  controller of the media session. What cannot be sent or saved says so through
  `MessageController`, with Retry.
- **Pages** of an item load through `PageLoader`: first what the phone holds, then the server's answer,
  and again after a reconnect or a change.
- **Log.** What the modules and Sendspin tell Kermit (`Logger.withTag`), from info up, `LogStore`
  keeps in `files/log`, the newest half megabyte: errors and crashes with their trace, what repeats
  only counted. It never holds the server's address, tokens, ids or a headphone's name:
  `withoutPrivateParts` takes them out of every line, an error's own words too. It leaves the phone
  only when the person shares or saves it (`ReportController`). The release keeps the code's names,
  so a trace reads as it is written; its line numbers: `docs/RELEASING.md`.
- **Widgets.** `WidgetController` draws each placed widget (`PlacedWidgets`) from what its speaker
  shows (`WidgetContents`): `WidgetFit` picks the form by the size, `WidgetRenderer` makes the
  pictures, `WidgetViews` the `RemoteViews`. Taps come as broadcasts to `WidgetTapReceiver`.

## Connection lifecycle

`Session` holds one socket. `SocketController` keeps it open while the app is in front
(`ProcessLifecycleOwner`), This phone is audible or paused by a call, or, until `Session.stale`, the
session's speaker plays or is starting, or This phone, chosen, holds paused music. It closes 60 s
after none of these holds. `Session.wake()` opens it for the notification, a headset, the car and
widget taps, and it closes 60 s after the last of them. Commands wait up to 10 s for a connection. A
lost socket retries after 1, 2, 4, 8 and 16 s, then every 30 s; a command, a new network, the app in
front again, the screen coming on or Retry try at once. After a gap in mobile coverage, above all
under a VPN, a dead connection still looks alive: one quiet for 3 s is asked for the time before a
command goes out, and at once on each of these occasions, and replaced when it is silent for 3 s.
After two minutes without a connection `Session.stale` turns true: speakers show paused where they
were and no longer keep the socket, which closes 60 s later and This phone's Sendspin with it.
Opening the socket replaces a long-lived token with under 30 days left. While the socket is closed,
`WidgetRefreshJobService` runs every 30 min (with a network, battery not low) and reads the speakers
over a socket of its own (`Session.readOnOwnSocket`).

## Build

- `:app`, `:data` and `:playback` share `amsel.android` (`build-logic`): the SDK levels, Java 17 and
  Android's lint, where a warning fails the build. That a dependency has a newer version is only a
  hint: a commit that passed must not start to fail. `:sendspin` is upstream's: not linted, its
  compiler warnings not Amsel's.
- `:app:checkBudgets` checks the release APK's size, its permissions and its dependencies against
  `docs/dependencies.txt`.
- Left out of the APK: translations but English and German, so none mixes in a third language;
  OkHttp's public suffix list, read only for cookies, which no client here keeps; BouncyCastle's data
  files, as X25519 needs only its arithmetic; Kotlin's builtins and GraalVM's configuration, which
  nothing here reads; the library of a DataStore shared between processes; second copies of the
  licences in `assets/licences`; and the git revision and the encrypted dependency list, which only
  Google Play reads.
- Tests get Robolectric's Android through Gradle and run offline: its own download of 200 MB lands
  where no CI cache keeps it. A Robolectric that wants another Android fails naming it
  (`gradle/libs.versions.toml`). Screenshots are drawn in hardware mode, so the covers' shadows are
  as on a phone; `-Plook=de-w360dp` records another look (`ScreenshotTest`).
- CI runs every part of `scripts/check.sh` as a job of its own, on pull requests only: the squash
  merge puts the tested tree on `main`. A pull request can read `main`'s Gradle cache and no other,
  so Release's `caches` job fills it.

## Widget style sheet

The person's style sheet for the widgets (`files/widget/style.css`) is read by `WidgetCss`, never by
a WebView: a small part of CSS into colour roles (`InkRole`), corners and the blackbird, which
`WidgetInk` and `WidgetDrawing` draw with. It is only read: nothing in it is fetched (`@import`,
`url()`) or run. Reading is linear in its length, capped at 10,000 characters: `CssCascade` works
each custom property out once, at most 32 deep and none on a circle of `var()`; fallbacks nest at
most 8 deep and a value grows to at most 256 characters. What it leaves out is told by line on its
page. The phone's colours come before the sheet's own as custom properties on `:root` (`SystemTokens`,
Material's roles as `--sys-…`, dynamic from Android 12); a sheet that names them is read again when
they change, which Android tells as a configuration change.

## Token and plain http

- Only a long-lived token is kept, sealed with an AES-GCM Keystore key (`KeystoreTokenCipher`),
  with its `server_id`; Audiobookshelf's refresh token likewise. Backups are off.
- Token and password go only to a server whose first frame names that `server_id` (at Setup, the
  probed one); nothing before that frame counts. Another id twice on the checked network signs out;
  anywhere else it means offline.
- Android allows cleartext to all hosts or none, so the network security config allows it, and
  every client made from `AppGraph.http` (Coil, Sendspin's Ktor engine, `AbsClient`) enforces this:
  `localCleartext()` connects plain http only to a loopback, link-local, private, 100.64.0.0/10 or
  fc00::/7 address, never through a proxy; `plainHttpOnlyWhen()` refuses it on mobile data without
  a VPN. Redirects between https and http are not followed; TLS trusts system CAs only.
- A typed address without a scheme gets plain http only when its host is local by its form
  (`isLanHost`), otherwise https; an untrusted certificate never falls back to http. The Home
  Assistant sign-in page loads plain http only from such a host.
- `CheckedNetwork` keeps the network where the server last answered as itself, until the phone
  restarts. Sendspin, whose first frame is the token, joins only beside a connected control socket
  and, over plain http, only there (`joinWaitsFor`); only there is Audiobookshelf reached
  (`Session.reachesHome`). Under a VPN the socket outlives a change of the network beneath, so the
  server is then asked again every 2 s until it answers.
