# deck-backend — how the layers are arranged

Four packages: one per game, and one for what all of them use. Only
`DeckApplication` sits at `bg.deck` itself — Spring finds beans and
entities from the application class's package down, so it has to be above
all four.

- `bg.deck.santase` — `controller`, `service`, `repository`, `model` (`dto`,
  `request`, `response`, `event`), `bot` (the computer opponent:
  `SantaseBotBrain` plays the open deck by rule and hands the last part to
  `SantaseBotEndgame`, an exact search over the cards it has not seen;
  `SantaseBotPlayer` plays the seat at a person's pace on `SantaseTurnMoved`,
  `SantaseBotMoves` does one action per transaction through `SantaseService`'s
  `…For(game, seat)` methods, `SantaseBotMemory` counts the cards shown —
  played, or shown from a hand (`SantaseCardShown`) — because the computer never
  reads the opponent's hand or the deck, only how many cards are in them
  (`SantaseBotFairnessTest`), `SantaseBotGames` starts the game; a seat's
  `bot` column marks it), `enums`, `exception`, `util`: its tables in schema
  `santase` (`SantaseGame`, `SantaseSeat`, `SantaseGameState`, the records),
  its table (`SantaseTableService`), its seats (`SantaseSeatService`), its
  rules (`SantaseDealService`), its turn clock (`SantaseTurnTimer`) and its
  own errors.
- `bg.deck.tabla` — `controller`, `service`, `repository`, `model` (`dto`,
  `request`, `response`, `event`), `engine` (the backgammon rules), `bot`
  (the computer opponent: `TablaBotBrain` chooses a roll's play from the
  engine's legal moves, `TablaBotPlayer` plays the seat at a person's pace on
  `TablaTurnMoved`, `TablaBotMoves` does one action per transaction through
  `TablaService`'s `…For(game, seat)` methods, `TablaBotGames` starts a
  friendly game against it; a seat's `bot` column marks it), `enums`,
  `exception`: its tables in schema `tabla` (`TablaGame`, `TablaSeat`,
  `TablaGameState`, the records), its table and lifecycle
  (`TablaUtilService`), its seats (`TablaSeatService`) and its turn clock
  (`TablaTurnTimer`).
- `bg.deck.belot` — a package apart, with its own `controller`, `service`,
  `repository`, `model`, `config`, `engine` and `enums` (every belot enum,
  from the card's `Suit` to the deal's `BelotDealStatus`), and `bot` (the
  computer at the table: `BelotBotPlayer` plays a computer's seat at a
  person's pace on `BelotTurnClock`, `BelotBotMoves` does one action per
  transaction through `BelotService`'s `cutFor / bidFor / playFor`,
  `BelotBotBidding` and `BelotBotPlay` are its rules, `BelotBotReading` what it
  takes from announcements and from a partner's thrown cards, `BelotBotEndgame`
  plays out the last four tricks over the ways the unseen cards may lie, and
  `BelotBotView` is all it sees — its own hand, the bidding, the tricks, and
  what was announced as the table heard it (`BelotBotSaid`: the kind, never
  the cards); `BelotBotStandIn` is the same eyes and choice of card as
  static calls, so a person whose time ran out has their card played as the
  computer would play it (`BelotService.actOn`) without the service
  depending on the computer's beans — their bid is still a pass; a
  seat's `bot` column marks it; practice is friendly, a waiting table filled
  with computers is ranked, each counting as `RankingConstants.BOT_RATING`).
- `bg.deck.common`: `controller`, `service`, `scheduler`, `repository`,
  `model`, `security`, `config`, `constant`, `enums`, `exception`, `util` —
  accounts, auth, email, availability, the websocket transport, and what the
  games share as code, never as a table: the timing every turn clock uses
  (`DeadlineTimer`, `TurnClock`), the hold on a new game until its players
  are at the table (`StartGate`, in memory), the rating (`Elo`, `RankLadder`,
  `BasePlayerStats`), the profile's question to each game
  (`GameRecordProvider`), the admin page's (`GameAdminView`) and the friends
  list's (`PlayingProvider` — is this player at a table — and
  `ChallengeStarter` — seat two friends at a friendly game). A game
  package may use `common`; **`common` imports no game package**, and
  `CommonStandsAloneTest` fails if it does. What common needs from a game it
  gets through an interface the game implements (`GameRecordProvider`,
  `GameAdminView`), an exception base class (`GameRuleException`), or an
  event the game listens to (`SessionDisconnectEvent`, `UserDeleted`).

Every game works by the same three rules — see **The game seams** below
before writing anything in one.

## The dashboard

**Code that exists only for the Grafana dashboard lives in a `dashboard`
package, never mixed into the others**: `bg.deck.common.dashboard`
(`DeckMetrics` — the gauges at `/actuator/prometheus` —, `ChallengeMetrics`,
`GameActivityProvider`, `DashboardConstants` for its metric names) and one per
game (`bg.deck.santase.dashboard.SantaseActivityProvider`, and tabla's and
belot's), as `GameRecordProvider` is implemented per game so `common` still
imports no game. Its names live in `DashboardConstants`, not `Constants`.

What cannot move is the counting itself: a table is read only by the service
that owns it, so the small `count…` methods (`countInProgress`,
`countActiveSince`, `onlineCount`, `searchingCount` …) stay on those services,
and the dashboard asks them like any other caller. A service never imports the
dashboard: when it has something to count that lives only in memory, it
publishes an event (`ChallengeEvent`) and the dashboard listens.

One reader outside the dashboard: `MaintenanceService` (common/service) asks
every `GameActivityProvider` how many games are still being played, for the
deploy - see **Updating with players on** below. It only reads the counts; the
rule that a service publishes rather than imports still holds for everything
else.

Actuator runs on the management port 8081 in prod, published to the server's
127.0.0.1 only; nginx never forwards it. The dashboard JSON and the Alloy
config are in `grafana/`.

## One repository, one service

**A repository is injected into exactly one class: the service that owns that
table. Everything else — other services, schedulers, controllers — goes through
that service.**

| Repository | Its service |
|---|---|
| `UserRepository` | `UserAccountService` |
| `ForgotPasswordRepository` | `ForgotPasswordService` |
| `EmailConfirmationRepository` | `EmailConfirmationService` |
| `UserDeletionRepository` | `UserDeletionService` |
| `SantaseGameRepository` | `SantaseTableService` |
| `SantaseSeatRepository` | `SantaseSeatService` |
| `SantaseGameStateRepository` | `SantaseDealService` |
| `SantasePlayerStatsRepository` | `SantaseStatsService` |
| `TablaGameRepository` | `TablaUtilService` |
| `TablaSeatRepository` | `TablaSeatService` |
| `TablaPlayerStatsRepository` | `TablaStatsService` |
| `DeletedUserRepository` | `UserUtilService` |
| `AvailableServiceRepository` | `CacheService` |
| `BelotPlayerRepository` | `BelotPlayerService` |
| `BelotGameRepository` | `BelotTableService` |
| `BelotDealRepository` | `BelotDealService` |
| `BelotPlayerStatsRepository` | `BelotStatsService` |
| `BelotMatchmakingRepository` | `BelotMatchmakingService` |
| `FriendshipRepository` | `FriendshipService` |
| `MaintenanceStopRepository` | `MaintenanceGate` |
| `GuestRepository` | `GuestService` |
| `GuestGameRepository` | `GuestPlayService` |

Check it in one line — every repository must print `1`:

```bash
grep -rc "private final ForgotPasswordRepository " --include=*.java src/main/java | grep -v ":0"
```

### Why

Before this rule, seven classes reached into nine repositories and the same
table was written from four places. Each caller carried its own copy of the
rules about that table, so the copies drifted: the "only the newest link works"
sequence existed three times, and a scheduled job read three tables it had no
other business with.

### What the owner is for

The owner is not a pass-through. Logic that belongs to the table lives in it,
so a caller cannot get it half right:

- `issueFor(user)` ends the previous link and makes a new one — one call,
  because a second live link is a second way into the account.
- `reassignToDeletedUser(user, tombstone)` lets go of a user without losing the
  row, which is the whole of `UserUtilService.deleteUser` now.
- `requireByUsername(name)` is the log-and-throw that three services had each
  written out.

If a method on the owner reads like the repository method it wraps, ask whether
the caller's surrounding lines belong in the owner instead.

### When the owner is not the obvious service

`AvailabilityService` answers who may play what, so it looks like the owner
of `available_service`. The owner is `CacheService`, and the reason is
`@Cacheable`: Spring applies it with a proxy, and a bean calling its own
cached method never goes through that proxy. A cached read has to be called
from another bean, so it cannot sit beside the code that uses it.

```
AvailabilityService  → who may play what
CacheService         → owns AvailableServiceRepository, @Cacheable read
```

So `CacheService` is where a cached read lives, and the next one belongs
there too. An `UPDATE` against the table by hand takes effect when the entry
expires, without a deploy. The one write that clears it at once is the admin
page's (`CacheService.updateService`, `@CacheEvict`): an admin who switches a
game off expects it gone on the next request.

### Adding a repository

Give it a service of its own in the same commit, and let nothing else inject
it. If two services both seem to need the table, one of them owns it and the
other asks.

### Keep the graph acyclic

An owner that everyone needs must depend on as little as possible.
`UserRepository` is owned by `UserAccountService`, which depends on nothing,
rather than by `UserService`: `UserService` already depends on every game's
`GameRecordProvider`, and a game's seat service needs accounts
(`SantaseSeatService.newSeatFor` checks the account exists), so that would
have closed a circle and the context would not start. Check before adding a
dependency between services.

## One top-level type per file

**No nested classes, records, interfaces or enums.** A type that is worth
naming is worth its own file — a nested one is invisible to anyone scanning the
package, and it cannot be found by the name they would search for.

`SchedulingProperties` used to carry a nested `Job`; it is now
`JobSchedule.java`, beside it. Bound configuration nests perfectly well across
files: `SchedulingProperties` has a `JobSchedule` component and Spring binds
`deck.scheduling.expired-links.interval` straight into it.

Check it (`src/main/java` only — see below):

```bash
grep -rn "^    \(public\|private\|protected\|static\)\?.*\(class\|record\|interface\|enum\) [A-Z]" --include=*.java src/main/java
```

Tests are the exception, and only for JUnit's own idioms: a `@Nested` class
groups cases and means nothing outside its test, and a small fake or capturing
appender belongs beside the test that needs it. Neither is a type anyone would
go looking for.

## No unused imports

**An import nothing refers to is deleted in the commit that orphaned it.**
`javac` never complains about one, so they accumulate quietly and then lie: an
import of a repository in a service that no longer touches it reads like a
dependency that is still there.

The scan, over main and tests together:

```bash
python - src <<'EOF'
import io, pathlib, re, sys
for f in sorted(pathlib.Path(sys.argv[1]).rglob('*.java')):
    s = io.open(f, encoding='utf-8').read()
    body = re.sub(r'^import .*$', '', s, flags=re.M)
    for imported in re.findall(r'^import (?:static )?([\w.]+);', s, flags=re.M):
        name = imported.split('.')[-1]
        if name != '*' and not re.search(r'\b%s\b' % re.escape(name), body):
            print(f'{f}: {imported}')
EOF
```

It counts a name mentioned anywhere outside the import block as used, including
in a javadoc `{@link}` — removing one of those breaks the build, so the scan
errs towards keeping an import rather than dropping it.

Two things that hide an unused import:

- **A stale import survives a refactor silently.** The last one found had been
  dead since the JWT filter stopped writing its own 401.
- **A scripted edit can no-op.** Most files here use CRLF; a replacement
  written with `\n` matches nothing and reports success anyway. Match the
  file's endings, then re-read to confirm the edit landed.

## Records in `config`

**A type that only carries values is a record. A type that builds beans stays a
class.**

- Records: `EmailProperties`, `SchedulingProperties`, `JobSchedule` — read once
  at startup, never written to. `JwtProperties` (in `security`) and
  `BelotProperties` (in `belot/config`) are records for the same reason,
  registered by `SecurityConfig` and `BelotConfig`. `JwtProperties` overrides
  `toString()`: a record prints every component, and its key must never
  reach a log.
- Classes: `Config`, `SchedulingConfig`, `ExecutorConfig`, `DevCorsConfig`,
  `WebSocketConfig`, `TemplateLoader`, `I18nConfig`.

The line is not taste. Spring proxies a `@Configuration` class with CGLIB,
which subclasses it, and **a record is final** — a record annotated
`@Configuration` fails at startup. So a `@ConfigurationProperties` record is
registered by the configuration that needs it, with
`@EnableConfigurationProperties(TheRecord.class)`, exactly as `Config` does for
`EmailProperties` and `SchedulingConfig` does for `SchedulingProperties`.

`TemplateLoader` is a class for the other reason: it holds no state at all, it
is behaviour, and a record with no components says nothing about it.

## The game seams

Every game is built so it can be lifted out into a service of its own later.
Belot was built that way from the start; santase and tabla were moved there
(changesets 032-040). Three rules keep that option open, and breaking any of
them closes it quietly.

1. **A game's tables live in its own schema.** Every entity carries
   `@Table(schema = "belot" | "santase" | "tabla")`. Public holds the
   accounts and nothing a game owns — `PublicSchemaTest`.
2. **No cross-schema foreign key, ever.** A game names a player by username,
   never by a `@ManyToOne User`. A seat whose account is deleted keeps its
   game under the tombstone name, `Constants.DELETED_PLAYER`.
3. **A game's code reads no other schema.** The only thing that crosses is
   the authenticated username — on a request, from the security context; on
   a deletion, in a `UserDeleted` event each game listens to.

`BelotSchemaTest`, `SantaseSchemaTest` and `TablaSchemaTest` pin each
schema's exact table list and that no key leaves it. The checks, before a
commit:

```bash
grep -rn "bg.deck.common.model.User\b" --include=*.java src/main/java/bg/deck/{belot,santase,tabla}   # empty
grep -rn "bg.deck.\(belot\|santase\|tabla\)" --include=*.java src/main/java/bg/deck/common       # empty
```

Things that look reasonable and are not:

- **Do not add a game list to common.** Each game has its own code string
  (`SantaseService.SANTASE`, `TablaService.TABLA`, `BelotService.BELOT`) for
  the availability table and the search topic, and the profile asks every
  `GameRecordProvider` there is (santase and табла; belot's record has its
  own `GET /belot/profile`, and the profile page asks both). A list in common
  is a file that has to know every game.
- **Do not share a table between games.** Two games that look alike today —
  santase and tabla both have two seats — still each get their own; that is
  what let them move apart.
- **Do not reuse one game's turn timer for another.** Each game has its own
  (`SantaseTurnTimer`, `TablaTurnTimer`) on the shared `DeadlineTimer`, and
  works on its own game. Belot has `BelotTurnTimer`, built on the same
  pattern: one timer per table, set to the deadline the table was just sent,
  firing on a virtual thread. `BelotService` publishes the clock
  (`BelotTurnClock`) from the one place every change ends — `tellEveryone` —
  and the timer sets it once that change commits. No sweep, no ShedLock row.
- **An ordered card list needs its order stored.** The santase deck and
  hands are `@OrderColumn` lists, and `Card.id` is updatable for that reason:
  taking the top card moves every card after it up one row.

A fourth thing is true of the rating, and it is a choice rather than a rule:
**a belot result moves both partners equally.** `TeamElo` rates a pair as the
average of the two in it and hands the same delta to each. Only the K factor
is per player, because that is about how settled their own rating is. Do not
add a contribution term — the reason is written out in `TeamElo` and in
`docs/belot/BUILD.md`. The one exception is a forfeit — a surrender, or
letting the time run out three times in a game
(`BelotService.MISSED_TURNS_TO_FORFEIT`): whoever gave the game away loses
twice the rating, and it is still one loss on their record, while their
partner is given the win — `BelotStatsService.record`. A table someone
never came to (`BelotForfeit.NO_SHOW`, from `StartGate`) is not a forfeit:
everyone who came is given the win — a player whose partner stayed away
too, since that was not their doing — and whoever did not come is given
nothing — `BelotStatsService.recordNoShow`.

What is shared, deliberately: `JwtAuthenticationFilter`, `SecurityConfig`, the
STOMP transport, `WebSocketService`, the scheduler and its ShedLock,
`GlobalExceptionHandler` — so the error shape a client sees is identical — and
`RankLadder`, the one rating-to-rank ladder, so a Gold badge means the same
thing on every card of the profile page. All of it is code; no table is
shared, which is what the third law is about. Santase and табла keep their
records the same way, each in its own schema (`santase.player_stats`,
`tabla.player_stats`, keyed by username, made on the first result), written
by their own stats service with `Elo` and `BasePlayerStats` from common, and
let go of on `UserDeleted`.

The old public tables santase and табла were copied out of (`game`,
`player`, `game_state`, `tabla_game_state`, `player_hand`, `game_deck`,
`user_game_stats`) are dropped by `042-drop-old-game-tables.yaml`, in the
same release that copies them, after a guard checks every game and record
arrived. Nothing rolls back past 042.

Every profile runs `ddl-auto: validate`: Liquibase alone writes the schema.
Hibernate's `update` once added `belot.deal.cut_at` as INTEGER on dev
databases while 030 made it SMALLINT everywhere else, which hid a mismatch
that would have stopped production starting (fixed by 041).

`docs/belot/RULES.md` holds the rules of the game; `docs/belot/BUILD.md` the
plan and what is still open; `docs/belot/DEPLOY.md` what belot needs on the
server — the schema, its nginx zones and the security headers the site is
missing; `docs/belot/SECURITY-REVIEW.md` belot against the OWASP Top 10:2025.

## The admin role

An account is `ROLE_USER` or `ROLE_ADMIN`, never both. An admin plays like
anyone else (game routes are `hasAnyRole(USER, ADMIN)`) and also has
`/admin/**` — `AdminController`, `AdminService`.

- **The database decides who is an admin, not the token.** `/admin/**` is
  guarded by an `AuthorizationManager` in `SecurityConfig` that asks
  `UserAccountService.isAdmin` on every request, so a role set or taken away
  by hand counts from the next request, whatever token the caller holds.
- **Nothing grants the role.** It is set with an `UPDATE` in the database
  (`docs/admin/DEPLOY.md`); there is no endpoint for it, so a stolen session
  cannot make another admin. Keep it that way.
- **Every admin write is logged** with who made it, the old value and the new.
- **What each game shows the page** comes through `GameAdminView`
  (`SantaseAdminView`, `TablaAdminView`, `BelotAdminView`), so common still
  imports no game. Reads only: looking a player up writes no record or seat.

`AdminAccessTest` pins the access rules through the real security chain.

## Updating with players on

A restart is not free: games survive it (saved, clocks re-armed on startup),
but searches, challenges, table invitations, a game's 10-second start and the
computer's card memory are in memory and are lost. So a backend deploy waits
for the server to empty:

- `MaintenanceGate` closes the site from the admin page
  (`PUT /admin/maintenance {stopped}`). It is kept in `public.maintenance_stop`
  - one row per closing, never deleted: `stopped_by`/`created_at`, and once
  over `active = false`, `opened_by`, `opened_at`, `closed_seconds` (how long
  it was closed); the site is closed while a
  row is `active` (owned by the gate, which depends on nothing else). Held in
  memory and re-read every 10 s, so it outlives the restart it was closed for
  and a change made by hand in the table counts without one: **only an admin
  opens the site again**. While closed:
  - `AvailabilityService.requireAvailable` - which every search, game against
    the computer, challenge and table invitation already calls - and
    `ChallengeService.accept` / `TableInviteService.accept` refuse:
    `MaintenanceException`, 503, `ExceptionConstants.NEW_GAMES_STOPPED`;
  - `AuthController` refuses register, forgot-password, its verify and the
    reset (`requireOpenForAccounts`, `SITE_CLOSED`), and a sign-in once
    the password is right unless the account is an admin - the one who opens
    it again;
  - `MaintenanceFilter` (in the security chain, after authorization) refuses
    every other endpoint with the same 503, unless `SiteAccessService.letsIn`
    the request: `/admin/**` for an admin (nothing else - no profile, friends
    or game), the game endpoints for a player with a game still going (any
    `PlayingProvider`), and `GET /user/profile` for anyone signed in (the game
    screen's rank-up check once the game is over). Always open, nothing else: `/health`,
    `/maintenance`, `/auth/login` (admins only, the controller's check),
    `/auth/refresh`, `/auth/confirm-email` (redirects to the site while closed,
    the link stays good), actuator, the socket handshake.
    `MaintenanceAccessTest` walks every mapped endpoint through the real chain,
    so a new one is covered without being listed.
  `SiteController` answers the client's two questions, both open: `GET /health`
  (is the server up) and `GET /maintenance` (has an admin closed the site).
- `MaintenanceService` counts what is still being played, for the admin page
  and for `/actuator/maintenance` (read only, management port), which the
  deploy workflow polls before it touches the server.

**Every change must work with the client that is already out.** The backend
deploys first and old pages stay open for hours: a field the server starts
requiring is optional until the client that sends it has been out a while; a
field added to an answer is fine, one removed or renamed is not. Liquibase
changesets are additive only - a column is dropped in a later release, once
no running code reads it.

## Languages

An account reads the site in Bulgarian or English: `users.language` (`BG`,
`EN`; 058, default `BG`), the `Language` enum, sent as `"bg"`/`"en"`. Set at
registration (`RegisterRequest.language`, optional — an older client sends
none) and by `PUT /user/language`; `GET /user/profile` carries it.

The words the server writes itself live in `src/main/resources/i18n/`:
`messages.properties` (Bulgarian, the base every missing key falls back to) and
`messages_en.properties`, read by `I18nConfig`'s `MessageSource`. The email
templates hold no words, only keys (`{{email.confirm.title}}`), filled in for
the account's language by `EmailService`; a new email text is a key in both
files, never a sentence in a template or in `Constants`.

## Everything else

The umbrella `CLAUDE.md` one directory up holds the cross-repo contract with
`santase-client`, the pipelines and the environment variables.
