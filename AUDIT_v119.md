# Sonora v1.1.8 stability audit — AUDIT_v119

**Scope:** read-only static audit of `~/workspace/sonora` at git `052cf89` (v1.1.8 / versionCode 10). No app code was changed and no build was run. The user-reported background-resume playback failure was investigated first. Line references below are to the audited tree.

**Severity key:** P0 = breaks playback or a core flow; P1 = visible glitch, wrong/stale state, data inconsistency, or meaningful ANR/memory risk; P2 = minor robustness or polish defect.

---

## Executive verdict

The reported symptom has a precise code-level mechanism: **Sonora can retain a released/dead `MediaController` indefinitely and treats its non-null reference as proof of connection.** When Android destroys the `PlaybackService` component while the app process and its process-wide `AppContainer` survive, Media3 releases the controller internally, but Sonora never learns about the disconnect, never clears its field, and never reconnects on resume. The next play tap therefore writes optimistic UI state and issues void player calls into a dead controller. A force-stop/full process restart creates a fresh container and controller, which is why playback works again.

This is the first fix the stability build should make. The v1.1.7 `availableCommands` gate does **not** protect against this case: after disconnect, Media3's controller can still report its last command set while `isConnected()` is false.

---

# P0 — Playback/session lifecycle

## P0-1. Zombie `MediaController` after background service destruction — the headline bug

### Precise mechanism

1. **The controller is process-scoped and is created once.**
   - `AppContainer` is a process-wide singleton in `MainActivity.kt:86-110`.
   - It constructs one `PlayerController` (`MainActivity.kt:100`).
   - `SonoraRoot` calls `controller.connect()` once from `LaunchedEffect(Unit)` (`MainActivity.kt:208-238`, especially line 232).

2. **The service component can be destroyed while that process/controller object survives.**
   - The manifest does **not** put `PlaybackService` in a separate process (`AndroidManifest.xml:39-47`), so this is not literally a separate-process kill. It is a service-component destruction while the cached app process remains alive.
   - One explicit in-app path is `PlaybackService.onTaskRemoved()` (`PlaybackService.kt:464-488`): when the task is removed and `player.playWhenReady` is false, it calls `stopSelf()`.
   - `PlaybackService.onDestroy()` then releases the raw player and media session (`PlaybackService.kt:516-524`).
   - The same stale-controller state can follow any system/OEM destruction of the stopped service while the app process remains cached; no code path in Sonora distinguishes the trigger because Sonora has no disconnect handling at all.

3. **Media3 disconnect releases the controller, but Sonora keeps the released object.**
   - Sonora registers only a `Player.Listener` on the controller: `c.addListener(playerListener)` in `PlayerController.connect()` (`PlayerController.kt:160-195`).
   - There is no `MediaController.Listener`, no `onDisconnected` handling, and no `controller.isConnected()` check anywhere in the app source.
   - Inspection of the shipped Media3 1.11.1 jar confirms the relevant behaviour in `MediaControllerImplBase`:
     - `isConnected()` is simply `iSession != null`.
     - Its internal `release()` sets `iSession = null`, clears the connected token, and releases its listener set.
     - That release path does **not** clear `playerInfo` or `intersectedPlayerCommands`.
     - `getAvailableCommands()` returns `intersectedPlayerCommands` directly.
   - Therefore, after service disconnect, the Java/Kotlin object referenced by Sonora's `controller` field can be internally released while `availableCommands` still returns the last accepted 34-command set and player getters still expose frozen state.

4. **Sonora's connection guard mistakes the zombie reference for a live connection.**
   - `PlayerController.connect()` begins (`PlayerController.kt:160-167`):
     - return if `released`;
     - return if `controller != null || controllerFuture != null`;
     - otherwise build a controller.
   - Once the first connection succeeds, `controller` stays non-null forever unless Sonora itself calls `PlayerController.release()`. A Media3-side disconnect never nulls Sonora's field.
   - `requestServiceStart()` has the same one-shot problem: `serviceStartRequested` is set true once (`PlayerController.kt:132-158`) and is never reset on disconnect, so a later manual reconnect attempt would not explicitly restart the service either.

5. **Resume does not revalidate anything.**
   - The lifecycle observer in `MainActivity.kt:283-290` handles only:
     - `ON_PAUSE` → `persistQueue()`;
     - `ON_RESUME` → `bump()`.
   - `ON_RESUME` does not call `connect()`, does not inspect `isConnected()`, does not reconcile the controller timeline with the app queue, and does not reset `_isPlaying`.

6. **The v1.1.7 gate can pass a zombie controller.**
   - `playQueue()` logs `connected=${controller != null}` (`PlayerController.kt:254-264`). That is object existence, not session health.
   - Its pre-flight check (`PlayerController.kt:266-290`) checks only `live.availableCommands`. As established above, a released Media3 controller can retain that command set. It never checks `live.isConnected()`.
   - If the gate passes, `playQueue()` first writes `_queue` and `_currentIndex` (`PlayerController.kt:291-300`), then calls the void methods `setMediaItem(s)`, `setPlaybackSpeed`, `prepare`, and `play` (`PlayerController.kt:301-319`). Against a released controller these calls do not create a new session or reach a service player; the surrounding `try/catch` only catches synchronous exceptions and does not turn an asynchronous/no-op disconnect into recovery.

7. **The watchdog is diagnostic only and can miss the zombie state.**
   - The 2.5-second watchdog (`PlayerController.kt:328-346`) only writes a DiagLog line. It does not reconnect, does not retry the tap, and does not show a user message.
   - It fires only when the controller still reports `STATE_IDLE` **and** `mediaItemCount == 0`. A disconnected controller retains frozen `playerInfo`; if the previous session had a non-empty timeline or a READY/BUFFERING state, the watchdog condition is false and it does not even log the suspected rejection.

8. **UI state can remain actively misleading.**
   - `_isPlaying` is updated only from `playerListener.onIsPlayingChanged` (`PlayerController.kt:710-713`). Disconnect does not reset it.
   - If the service dies while playback was active, `_isPlaying` can remain true: the mini-player/Now Playing UI can keep showing pause state and animated playing indicators while no service player exists.
   - If it dies while paused, `_isPlaying` remains false but the queue/current-track UI remains populated from Sonora's own flows. `togglePlayPause()` (`PlayerController.kt:507-510`) reads the stale controller's `isPlaying` and calls `play()` on the same dead object.
   - `currentPositionMs()`, `durationMs()`, and `bufferedPositionMs()` (`PlayerController.kt:613-615`) similarly read frozen controller state when a zombie exists.

9. **A full restart cures it for an incidental reason.**
   - Force-stopping/fully killing the app destroys the process-wide `AppContainer`, `PlayerController`, `controller`, and `serviceStartRequested` latch.
   - The next launch constructs all of them again and performs a real bind/start. The cure is process replacement, not any recovery logic in the app.

### Service-side facts checked

- `PlaybackService.onStartCommand()` (`PlaybackService.kt:434-439`) delegates to `MediaSessionService`; the Media3 implementation returns `START_STICKY` (constant 1) for the null-intent restart case. Stickiness does not preserve the player queue: a recreated service builds a new empty `ExoPlayer` in `onCreate()`.
- The session token is not the problem: `PlayerController.connect()` builds a fresh `SessionToken` from the stable `ComponentName` for `PlaybackService`, and `PlaybackService.onGetSession()` (`PlaybackService.kt:402-414`) returns the service's sole `mediaSession`. No stale/random token is stored.
- Queue state does not live in the service. It lives in `PlayerController` flows plus the persisted DB payload. A service-only restart therefore leaves an empty service player even before the zombie-controller issue is considered.
- `PlaybackService.onCreate()` builds a new session/player but does not restore or reconcile any prior timeline. Reconnection logic must explicitly resync the app queue or clear it.

### Concrete fix shape

1. **Add a real disconnect path.**
   - Register a `MediaController.Listener` (or the builder's listener mechanism) and implement `onDisconnected`.
   - On disconnect, if the disconnecting instance is the current field: remove the old player listener, release the old future/controller safely, set `controller = null` and `controllerFuture = null`, reset `serviceStartRequested = false`, reset `_isPlaying.value = false`, log controller identity + `isConnected=false`, and schedule/perform reconnect if the UI lifecycle is active.

2. **Centralise `ensureConnected(reason)`.**
   - Health is `controller != null && controller.isConnected()`, not `controller != null`.
   - If the field is non-null but `isConnected()` is false, treat it as a zombie and rebuild it; do not let the `connect()` early return suppress recovery.
   - Call `ensureConnected` from `ON_START`/`ON_RESUME`, before `playQueue`, `playAt`, `togglePlayPause`, `next`, `previous`, queue mutations, and restore.
   - Add a connection timeout: if neither success nor failure arrives within a bounded interval, release that future and retry with capped backoff. The current future can otherwise remain non-null indefinitely.

3. **Make the watchdog recover, not merely log.**
   - Store the latest intended playback action as a generation-tagged pending request: queue snapshot, start index, and whether it should play or remain paused.
   - After a play tap, validate all of: `isConnected()`, playback state, timeline media IDs, current index, and `playWhenReady`.
   - On mismatch: force one reconnect, replay the pending request exactly once on the new controller, and show a plain “Playback reconnected — retrying your song” message. Cap recovery attempts so two taps cannot create a reconnect loop.

4. **Reconcile after every reconnect.**
   - `onConnected` currently only flushes `pendingPlay` (`MainActivity.kt:229-231`; `PlayerController.kt:804-811`).
   - After reconnect, compare the service timeline IDs/index with `_queue`/`_currentIndex`. If the service timeline is empty/different and no fresh tap is pending, restore the app queue **paused** at the saved index/position. If resync is impossible, clear the stale playing affordance instead of pretending the old session still exists.
   - Reapply speed/shuffle/repeat and call `pushTimelineMode()` after reconnect; today `pushTimelineMode()` is called only from `playQueue()` and `restoreQueue()` (`PlayerController.kt:291-299`, `350-365`).

5. **Regression coverage for the fix build.**
   - Background while paused → swipe task away / stop the service → reopen in the same process → tap a song: it must reconnect and play without force-stop.
   - Background while playing → destroy service → reopen: `_isPlaying` must not remain true for a dead session.
   - Kill only the service, then use mini-player play, queue Next/Previous, and notification commands.
   - Force a slow service start and verify the pending tap is replayed once, not zero or multiple times.

## P0-2. `PlayerController.release()` is irreversible while its owner can survive it

### Mechanism and evidence

- `MainActivity.onDestroy()` (`MainActivity.kt:121-128`) calls `AppContainer.get(this).controller.release()` whenever `isFinishing` is true.
- `AppContainer` is a static process singleton (`MainActivity.kt:104-110`). Android can destroy/finish an activity without immediately killing the process; a later launch in the same process can receive the same container.
- `PlayerController.release()` (`PlayerController.kt:230-236`) sets its own terminal `released = true`, releases the future, and nulls `controller`/`controllerFuture`.
- `connect()` returns immediately when `released` is true (`PlayerController.kt:160-162`). There is no reset path.

### Effect

A finished activity can leave behind a permanently disabled controller inside a surviving process singleton. This is a second, independent route to “restart fixes playback.”

### Fix shape

Do not pair a process-singleton controller with a terminal release flag. Either:

- invalidate/remove the `AppContainer` instance when its controller is released; or
- make controller ownership lifecycle-scoped and construct a fresh controller for a fresh owner; or
- make `release()` a reversible disconnect that clears `released` when a new UI owner explicitly connects.

Also cancel the controller scope/crossfade job on release (see P2-4).

## P0-3. Playback state is optimistic and is never rolled back when commands do not land

### Mechanism and evidence

- `playQueue()` assigns `_queue` and `_currentIndex` before issuing player commands (`PlayerController.kt:291-304`).
- `restoreQueue()` does the same (`PlayerController.kt:350-365`) and has no failure detection at all.
- Several queue/transport functions update Sonora's flows first and then call the possibly-null/dead controller with `?.` (for example `addToQueue`, `playNext`, `moveItem`, `removeAt` at `PlayerController.kt:384-503`). The UI therefore reflects the intended queue even when the service timeline was not changed.
- The only post-command validation is the narrow, log-only watchdog described in P0-1.

### Effect

The app can display a selected current track, queue order, or playing/paused affordance that does not match the session player's actual timeline. This is why the failure presents as a “light glitch” rather than a clear error.

### Fix shape

Use the recovery/reconciliation model from P0-1: after commands are issued, verify timeline IDs and index; on mismatch, reconnect/resync once and only then commit the UI state, or roll back to the last verified player state and show an actionable error.

---

# P1 — Visible glitches, stale playback data, and data/state inconsistency

## P1-1. Stale Saavn stream-URL refresh covers only a few entry points

### Evidence

`MusicRepository.refreshStreamTrack()` refreshes only Saavn tracks (`MusicRepository.kt:381-405`). Its call sites are narrow:

- A new queue from `MainActivity.onPlay`: only the tapped/start track is refreshed (`MainActivity.kt:322-342`).
- Search play: only the tapped track is refreshed before the context queue is built (`MainActivity.kt:346-371`).
- Persisted queue restore: only the resume track is refreshed (`MainActivity.kt:255-275`).

The following paths construct `MediaItem`s directly from the stored `track.mediaUri` with no refresh:

- every non-start track in a multi-item `playQueue()` (`PlayerController.kt:301-305`);
- `restoreQueue()` for every track except the specially handled resume element (`PlayerController.kt:350-365`);
- existing-queue `playAt()` (`PlayerController.kt:368-382`);
- single-mode `next()`/`advanceSingle()`, `previous()`, and `forcePreviousItem()` (`PlayerController.kt:512-605`);
- removing the current item and loading its replacement (`PlayerController.kt:471-503`);
- context-swap additions (`PlayerController.kt:416-465`).

`PlayerController.onPlayerError()` (`PlayerController.kt:780-802`) does not attempt a one-time URL refresh/retry for the failed track; it immediately skips (single mode) or seeks to the next item (multi-item mode).

### Effect

A queue can start successfully and fail later when an older signed Saavn URL is reached. A restored queue is especially exposed: only the first/resume song was repaired, while the rest of the timeline retains URLs captured when the queue was persisted.

Downloaded tracks are protected because `mediaItem()` first asks `cachedUriFor` (`PlayerController.kt:240-252`), but streamed Saavn tracks are not.

### Fix shape

- Centralise media-item preparation in an asynchronous resolver used by every queue mutation/advance path, not only UI `onPlay`.
- Refresh the next single-mode track before transition and refresh all tracks when constructing a multi-item timeline.
- On a Saavn playback error, refresh that track once, replace its media item at the same index, prepare/play, and only skip if the refreshed attempt also fails. Track attempted IDs to prevent an error loop.

## P1-2. “Clear queue” is not persisted, so the cleared queue can resurrect

### Evidence

- `PlayerController.clearQueue()` clears its flows, stops/clears the controller, and invokes `onQueueChanged` (`PlayerController.kt:496-503`).
- `MainActivity.persistQueue()` returns immediately when the queue is empty (`MainActivity.kt:191-202`).
- `LocalStore.clearQueue()` exists (`LocalStore.kt:227-229`) but has no call site in the app.
- Queue restore reads the old DB payload on a later cold start (`MainActivity.kt:243-282`).

### Effect

The user can clear the queue, later fully restart the app, and see the supposedly cleared queue restored.

### Fix shape

When the in-memory queue becomes empty because of an explicit clear, delete the persisted `queue_state` row in the same operation. Distinguish “nothing to persist yet” from “user cleared the queue.”

## P1-3. Persisted queue restore is gated and timed in ways that can silently lose it

### Evidence and mechanisms

1. **Restore requires local tracks.**
   - The restore effect is `LaunchedEffect(allTracks)` and runs only when `allTracks.isNotEmpty()` (`MainActivity.kt:243-250`).
   - A streaming-only user, a denied-permission case, or an empty/failed MediaStore scan can leave `allTracks` empty even though remote track payloads needed for restore are in SQLite.

2. **The controller wait is finite and is not retriggered by connection.**
   - After setting `restored = true`, the code launches a loop of 20 attempts × 250 ms (`MainActivity.kt:267-278`). `restoreQueue()` silently returns if `controller == null` (`PlayerController.kt:350-352`).
   - If the controller connects after roughly five seconds, nothing calls restore again. `onConnected` flushes only `pendingPlay`, not the persisted queue.

3. **Saved index is applied after missing tracks are dropped.**
   - `parseQueue()` coerces the saved index against the original ID list (`SonoraLogic.kt:152-162`).
   - `MainActivity` then maps IDs through `mapNotNull`, dropping missing local/payload tracks (`MainActivity.kt:250-254`), but continues to use the original `saved.currentIndex` against the shortened list.
   - The resume-track refresh also targets that post-drop index (`MainActivity.kt:255-266`). If an earlier track disappeared, restore can select/refresh the wrong song; if the index is now out of range, `restoreQueue()` clamps to the last track (`PlayerController.kt:350-358`).

### Fix shape

- Drive restore from a state machine keyed by **both** “payload loaded” and “controller connected,” not by local scan completion.
- Keep restore pending until `onConnected` fires; remove the fixed five-second abandonment window.
- Resolve IDs first, then remap the saved index by track ID: find the saved current ID in the resolved list; if it is gone, choose the nearest surviving successor/predecessor deliberately and log the change.
- Allow payload-only restore when there are no local tracks.

## P1-4. Search keeps stale results interactive and blocking HTTP work is not truly cancelled

### Evidence and mechanisms

1. **Stale results remain on screen for a new query/chip.**
   - `SearchScreen` stores results in `remoteResults` (`SearchScreen.kt:63-90`) and does not clear it when `query` or `chip` changes. It only sets `searching = true`, waits 400 ms, and later replaces the value.
   - The derived `tracks`, `albumCards`, and `artists` read the old `remoteResults` while the new request is in flight (`SearchScreen.kt:96-113`).
   - Those stale rows remain tappable. A song tap calls `ui.onSearchPlay(track, query)` with the **new** query text and an **old** track (`SearchScreen.kt:318-337`), so the context queue can be built for the wrong search.

2. **Coroutine cancellation does not cancel the underlying HTTP call.**
   - Source requests use the synchronous `Http.get` / `Http.getWithCode` API (`MusicSource.kt:42-76`) inside `withContext(Dispatchers.IO)`. No OkHttp `Call` handle is registered for coroutine cancellation.
   - Changing the query cancels the `LaunchedEffect` coroutine, but an already-running blocking call can continue until its timeout. Saavn failover can continue across mirrors and can update shared `workingMirror`, persisted `settings.saavnMirror`, and shared `lastError` after the search that started it has been superseded (`SaavnSource.kt:71-101`).
   - Archive search holds `cacheMutex` around the whole network pass (`ArchiveSource.kt:57-65`). A superseded call that continues running can therefore delay a newer Archive search behind the mutex.

3. **Per-source status is read from shared mutable state.**
   - Sources expose a single shared `lastError` field (for example `SaavnSource.kt:34-35`, `ArchiveSource.kt:36-37`, `AudiusSource.kt:24-25`).
   - `MusicRepository.statusFor()` reads that shared field after concurrent work (`MusicRepository.kt:69-84`). Concurrent Home search, main Search, trending, and context-queue calls can overwrite one another's error state, so a status line may describe a different request.

### Fix shape

- Clear or generation-tag results at the start of every query/chip change; render stale rows non-interactive or hide them while a new generation is loading.
- Pass the query generation into result assignment and ignore completions from older generations.
- Make HTTP cancellable: register the OkHttp `Call` and cancel it from the coroutine cancellation handler, or move to suspending calls. Return per-request status/error values instead of shared `lastError` fields.
- Do not hold Archive's cache mutex across an entire multi-stage network search; lock only cache reads/writes or use a single-flight map keyed by query.

## P1-5. Settings can delete the live stream-cache directory from under an open `SimpleCache`

### Evidence

- `PlaybackService.streamDataSourceFactory()` obtains a process-wide `SimpleCache` (`PlaybackService.kt:339-344`), held in the static `streamCache` field (`PlaybackService.kt:526-551`). `onDestroy()` releases the player/session but does not release/close that cache.
- Settings’ “Clear audio cache” action calls `ui.cache.clearAll()` and then directly runs `File(context.cacheDir, "stream_cache").deleteRecursively()` (`SettingsScreen.kt:509-518`).

### Effect

The UI can recursively delete files belonging to a cache that the playback service still has open and may be using for the current stream. That risks cache-index/file mismatch, sudden playback errors, and a cache that only recovers after process restart.

By contrast, the clear-on-close path in `PlaybackService.clearCachesOnClose()` uses `clearSharedStreamCache()` and the Cache API (`PlaybackService.kt:490-510`, `526-540`); that part is the safer design.

### Fix shape

Route every stream-cache clear through one owner. Either use `PlaybackService.clearSharedStreamCache()` everywhere, or stop playback and release the `SimpleCache` before deleting its directory. Never `deleteRecursively()` an open cache directory from Settings.

## P1-6. Gapless/crossfade changes do not rebuild the existing playback mode

### Evidence

- Settings changes only write preferences for Gapless and Crossfade (`SettingsScreen.kt:327-346`).
- `PlayerController.singleMode` is recomputed only in `playQueue()` and `restoreQueue()` (`PlayerController.kt:102-110`, `291-299`, `350-365`).
- `pushTimelineMode()`—which updates the notification’s single-item nav buttons—is likewise called only from those two functions.
- The crossfade loop reads `settings.crossfadeSec` live (`PlayerController.kt:644-675`), so part of the behaviour can change immediately while the timeline shape and notification layout remain in the old mode.

### Effect

Toggling Gapless or Crossfade with an existing queue does not consistently switch the current queue between multi-item and single-item operation until a new queue is started or restored. The UI gives no “applies to the next queue” qualification.

### Fix shape

Add a controller `applyGaplessCrossfadeChanged()` operation that rebuilds/resyncs the current timeline at the current track/position in the new mode and reapplies the notification layout, or explicitly label the settings “Applies to the next queue” and defer all parts of the behaviour consistently.

## P1-7. Notification navigation bridge is not re-established after a service restart

### Evidence

- `NotificationNavBridge.onNext` / `onPrevious` are process-global nullable callbacks assigned only in `PlayerController.init` (`PlayerController.kt:112-120`).
- `PlaybackService.onCreate()` assigns `NotificationNavBridge.singleItemSink` to the new session (`PlaybackService.kt:185-195`), but no reconnect path calls `PlayerController.pushTimelineMode()`; that function is private and is invoked only during `playQueue()` / `restoreQueue()`.
- `SessionCallback.onCustomCommand()` returns `RESULT_SUCCESS` even when the custom action is unknown or the bridge callback is null (`PlaybackService.kt:310-337`).

### Effect

- If a service is recreated in single-item mode, its custom Previous/Next layout can remain absent until the next play/restore.
- If the system starts the service before a `PlayerController` has been constructed in that process, the bridge callbacks are null and notification Next/Previous can silently do nothing while still reporting success to the session.

### Fix shape

Reapply the timeline layout immediately after session creation and after every reconnect, using the controller's current mode. Make the bridge state explicit and log/return an error when a nav command arrives with no handler instead of unconditional success.

## P1-8. Main-thread SQLite/file work in playback and composition can present as “light glitch”

### Evidence and mechanisms

1. **Queue persistence performs synchronous DB work on the caller thread.**
   - `MainActivity.persistQueue()` (`MainActivity.kt:191-202`) calls `store.saveQueue(...)` and then `store.saveTrackPayload(it)` for **every** queue track.
   - It is invoked from `onTrackStarted`, `onQueueChanged`, an every-five-seconds loop while playing, and `ON_PAUSE` (`MainActivity.kt:208-240`, `283-290`). These are UI/main-lifecycle paths; `LocalStore` methods use synchronous SQLite calls throughout (`LocalStore.kt:55-70`, `217-225`).

2. **Every media item performs an unbounded cached-track lookup.**
   - `PlayerController.mediaItem()` calls `cachedUriFor` for each track (`PlayerController.kt:240-252`).
   - That reaches `CacheManager.cachedUri()` / `isCached()` (`CacheManager.kt:58-68`), which calls `LocalStore.cachedTrack(trackId)`.
   - `LocalStore.cachedTrack()` is implemented as `cachedTracks().firstOrNull { ... }` (`LocalStore.kt:331-332`), and `cachedTracks()` queries and materialises **all** cached-track rows (`LocalStore.kt:318-329`). Building an N-track queue can therefore perform N full table scans plus file-existence checks on the main thread.

3. **Store reads and file walks occur inside Compose `remember` blocks.**
   - Home computes playlists, every playlist’s track IDs/covers, recent items, most-played items, and favourites through synchronous store calls during composition (`HomeScreen.kt:68-105`).
   - The Add-to-Playlist dialog computes every playlist cover by querying its track IDs and resolving tracks during composition (`Sheets.kt:190-230`).
   - Library’s Offline tab calls `ui.cache.totalSizeBytes()` during composition (`LibraryScreen.kt:415-445`), which walks the offline-cache directory (`CacheManager.kt:184-188`). Settings similarly walks `cacheDir` / `stream_cache` in `remember` blocks (`SettingsScreen.kt:498-530`).

### Effect

Large queues, many playlists, or many downloads can cause frame drops, delayed taps, and occasional ANR pressure—especially when several of these paths run during a track transition or resume.

### Fix shape

- Move persistence and storage accounting to `Dispatchers.IO`, debounce queue-position saves, and persist only changed track payloads.
- Add a targeted `cachedTrack` SQL query (`WHERE track_id=? LIMIT 1`) and cache the downloaded-track map in memory.
- Precompute Home/dialog/Library data in view-state producers off the main thread rather than querying stores inside composition.

## P1-9. Artwork cache is bounded by image count, not bytes, and decodes full-size images

### Evidence

- `ArtworkCache` is `LruCache<String, Bitmap>(48)` with the default size accounting (`Components.kt:60-66`): the limit is 48 **entries**, not a byte budget.
- `rememberArtwork()` decodes the full stream with `BitmapFactory.decodeStream` and no bounds/downsampling (`Components.kt:71-95`), for both remote artwork and content-provider artwork.

### Effect

Forty-eight large album images can consume far more memory than the UI needs for 40–200 dp thumbnails. On a memory-constrained phone this can cause GC pressure, image flicker, process eviction, and the kind of intermittent “glitch” that disappears after restart.

### Fix shape

Override `sizeOf` to account bitmap bytes and set a byte budget (for example a fixed MB cap or a fraction of heap). Decode with bounds and downsample to the largest UI size actually required; keep a separate small full-size path only for Now Playing if needed.

---

# P2 — Minor defects and robustness items

## P2-1. Playlist delete/create operations are not transactional

### Evidence

- `LocalStore.deletePlaylist()` performs two independent deletes—first `playlist_tracks`, then `playlists`—without a transaction (`LocalStore.kt:145-148`).
- The Add-to-Playlist create flow calls `createPlaylist()` and then `addToPlaylist()` as separate store operations (`Sheets.kt:246-260`). Queue “Save as playlist” does the same for every queue track (`Sheets.kt:505-525`).

### Effect

A process death or SQLite failure between operations can leave an empty playlist or orphaned `playlist_tracks` rows. The normal Home/Library reads both use the same store and version bump mechanism, so ordinary create/delete consistency is otherwise sound.

### Fix shape

Wrap delete in one transaction. Wrap create-plus-initial-add in one store method/transaction so the user-visible operation is atomic.

## P2-2. Add-to-Playlist dialog has no submit lock and its state does not survive recreation

### Evidence

- In `AddToPlaylistDialog`, `addTo()` writes to the store immediately and then sets `addedTo` to trigger a 900 ms confirmation (`Sheets.kt:176-197`). Playlist rows remain ordinary click targets until state recomposes (`Sheets.kt:270-305`).
- Duplicate **rows** are prevented by the `(playlist_id, track_id)` primary key and `CONFLICT_IGNORE` (`LocalStore.kt:24-27`, `159-169`), so this cannot duplicate the same track inside one playlist.
- The Create button is enabled solely by a non-blank name (`Sheets.kt:246-265`); there is no `submitting` guard. A very fast double-submit can create two distinct playlists with the same name and add the track to the newest one.
- Dialog visibility and form state are held in `remember` in `NowPlayingScreen` (`NowPlayingScreen.kt:166-180`) and `TrackOptionsSheet` (`Sheets.kt:100-125`), not saved state. Rotation/process death dismisses the dialog and loses an unsubmitted name. A completed add is already in SQLite, so recreation does not duplicate it.

### Fix shape

Add an in-flight/submitted guard that disables rows and Create after the first accepted tap. If preserving the form matters, move dialog visibility/name to `rememberSaveable` or a view-model state holder.

## P2-3. Process-death UI state is reset outside the queue

### Evidence

The root navigation/detail/sheet states in `MainActivity.kt:296-312`, Search’s query/chip/category in `SearchScreen.kt:63-70`, Home’s local-search/trending booleans in `HomeScreen.kt:54-67`, and Library’s tab/filter/sort state in `LibraryScreen.kt:54-72` are held with `remember`, not saved-state mechanisms.

### Effect

After process death, the persisted queue can return, but the user lands back on the default Home surface without their previous tab, detail page, search, filter, or open dialog. This is state loss, not data corruption.

### Fix shape

Use `rememberSaveable`/saved-state handles for lightweight navigation and query/filter state if preserving the user's place is a stability requirement.

## P2-4. Controller release leaves the crossfade polling loop running

### Evidence

- `startCrossfadeLoop()` launches an infinite `while (true)` loop with a 200 ms delay (`PlayerController.kt:644-675`).
- `release()` cancels only `sleepJob`, releases the controller future, and nulls fields (`PlayerController.kt:230-236`). It does not cancel `scope`, remove the player listener explicitly, reset playback flows, or stop the crossfade loop. After release, the loop continues waking every 200 ms and checking a null controller.

### Effect

A finished activity can leave periodic main-scope work alive in a surviving process. It is small, but it is a real lifecycle leak and compounds P0-2.

### Fix shape

Keep a `crossfadeJob` handle and cancel it plus the controller scope in `release()`. Guard `startCrossfadeLoop()` so a reconnect cannot start duplicates.

## P2-5. Connection start has no timeout and the explicit-start latch can suppress later attempts

### Evidence

- `connect()` stores `controllerFuture` and relies on its listener for success/failure (`PlayerController.kt:160-224`). There is no timeout job. If a handshake neither completes nor fails, the non-null future blocks all subsequent `connect()` calls.
- `requestServiceStart()` sets `serviceStartRequested = true` before attempting the start and never clears it if `startForegroundService` throws (`PlayerController.kt:132-158`). Later connects in the same controller lifetime will not retry the explicit start.

### Fix shape

Add a bounded connect timeout that releases a stuck future and retries. Set the explicit-start latch only after a successful start request, or clear it on failure/disconnect.

## P2-6. Sleep-timer wiring is dormant, not a live crash path

One-line verdict: **sound in v1.1.8** — `showSleep` is declared and the sheet/back-handler remain wired in `MainActivity.kt:303, 388, 631-650`, but no remaining UI action sets `showSleep = true`; the `PlayerController` sleep methods have no other call site, so nothing found can trigger or crash the dormant timer in normal use. It should still be removed or deliberately re-exposed in a later cleanup so dead state cannot drift.

## P2-7. Clear-cache-on-close can race service shutdown

### Evidence

- `PlaybackService.onTaskRemoved()` starts cache clearing and may immediately call `stopSelf()` when playback is not live (`PlaybackService.kt:464-488`).
- `clearCachesOnClose()` performs the work on a raw new `Thread` (`PlaybackService.kt:490-510`). Service/process teardown is not tied to that thread's completion.

### Effect

With the toggle on, a swipe-away can occasionally end the process before the cleanup thread finishes, leaving some cache behind. User content is not at risk: the code clears only `cacheDir` / stream-cache resources and does not touch `filesDir/offline_cache`, playlists, favourites, settings, or queue state.

### Fix shape

Perform the cleanup in a lifecycle-owned coroutine/job that the service awaits before `stopSelf`, or schedule it with a mechanism that survives service teardown. Keep the current Cache API path rather than deleting the directory directly.

## P2-8. A download interrupted by process death leaves a stale “downloading” record

### Evidence

- `CacheManager.enqueue()` persists `STATUS_DOWNLOADING` before starting the coroutine download (`CacheManager.kt:84-105`).
- Completion/failure updates the record only from the in-process `download()` `try/catch/finally` (`CacheManager.kt:108-175`). If the whole process dies, no failure/completion update runs.
- The Offline tab renders persisted `STATUS_DOWNLOADING` records as active downloads (`LibraryScreen.kt:415-470`), even though `CacheManager.activeCalls` is empty after restart.

### Effect

After process death, a track can appear to be downloading indefinitely until the user manually starts it again or removes it. Any `.part` file is likewise left for later cleanup.

### Fix shape

On app start, reconcile persisted `DOWNLOADING` records that have no active call: mark them failed/interrupted and remove stale `.part` files, or automatically resume them deliberately.

---

# Areas checked and found sound

- **v1.1.7 session-command fix:** `PlaybackService.SessionCallback.onConnect()` now builds the accepted result from the full default player commands and adds nav commands only to session commands (`PlaybackService.kt:254-307`). No recurrence of the empty-command mechanism was found in the audited code.
- **Session token construction:** no stale token object is persisted; the token is rebuilt from the stable service `ComponentName` on each fresh `connect()` (`PlayerController.kt:160-167`).
- **Clear-on-close user-data boundary:** the service cleanup targets cache locations and explicitly avoids offline downloads/user data (`PlaybackService.kt:464-510`). The dangerous direct-directory deletion is the separate Settings action covered in P1-5.
- **Playlist duplicate rows:** the same track cannot be inserted twice into the same playlist because of the composite primary key plus `CONFLICT_IGNORE` (`LocalStore.kt:24-27`, `159-169`).
- **Home/Library playlist consistency in normal operation:** Home, Library, detail, and Add-to-Playlist all read/write the same `LocalStore`, and the mutations inspected call `ui.onChanged()` to bump the shared version (`HomeScreen.kt:68-80`, `331-355`; `LibraryScreen.kt:54-72`; `Sheets.kt:176-197`).

# Not swept

- DSP/audio-processor maths, EQ persistence interactions, and the full Equalizer screen: **not swept**.
- Lyrics repository and any lyrics UI paths: **not swept**.
- Backup export/import integrity and restore conflicts: **not swept**.
- Detailed source DTO/catalog mapping beyond URL refresh, concurrency, and error-state handling: **not swept**.
- Accessibility, localisation, and OEM/device reproduction testing: **not swept** (this was a static code audit).

---

## Recommended fix order for the stability build

1. **P0-1/P0-2/P0-3:** disconnect detection, reversible controller ownership, resume validation, actionable watchdog, and queue/session reconciliation.
2. **P1-1:** central stream-URL refresh and one-time refresh-retry on playback error.
3. **P1-2/P1-3:** persisted-queue correctness (clear, restore gating, index remapping).
4. **P1-5:** stop Settings deleting the open stream-cache directory.
5. **P1-4:** search generation/cancellation correctness.
6. **P1-8/P1-9:** main-thread persistence/DB access and artwork memory bounds.
7. Remaining P1/P2 items in the order listed above.
