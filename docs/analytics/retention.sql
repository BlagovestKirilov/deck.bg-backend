-- Retention: do people who register come back and play?
--
-- Read-only. Run against the prod database (psql or DataGrip); each query
-- stands alone.
--
-- Definitions
--   day 0      the day the account was made (users.created_at), Sofia time
--   active     sat down at a game that day - santase, tabla or belot, against
--              a person or the computer (a seat row; computer seats excluded)
--   D1         active on the day after day 0      ("day-2 retention")
--   D7         active on the 7th day after day 0
--   D30        active on the 30th day after day 0
--   week 1     active on any of days 1..7         (softer, easier to move)
--
-- A cohort counts toward a day only once that day is over, so today's
-- registrations never drag D1 down. Admin accounts are left out. A deleted
-- account is gone from users and so from every number.


-- 1. One line: the last 90 days of registrations -------------------------------

WITH params AS (
    SELECT (now() AT TIME ZONE 'Europe/Sofia')::date AS today
),
activity AS (
    SELECT username, (created_at AT TIME ZONE 'Europe/Sofia')::date AS day FROM santase.seat WHERE NOT bot
    UNION
    SELECT username, (created_at AT TIME ZONE 'Europe/Sofia')::date        FROM tabla.seat   WHERE NOT bot
    UNION
    SELECT username, (created_at AT TIME ZONE 'Europe/Sofia')::date        FROM belot.seat   WHERE NOT bot
),
cohort AS (
    SELECT u.username,
           (u.created_at AT TIME ZONE 'Europe/Sofia')::date AS day0
    FROM users u
    WHERE u.role <> 'ROLE_ADMIN'
),
flags AS (
    SELECT c.day0,
           EXISTS (SELECT 1 FROM activity a WHERE a.username = c.username AND a.day = c.day0)      AS played_day0,
           EXISTS (SELECT 1 FROM activity a WHERE a.username = c.username AND a.day = c.day0 + 1)  AS d1,
           EXISTS (SELECT 1 FROM activity a WHERE a.username = c.username AND a.day = c.day0 + 7)  AS d7,
           EXISTS (SELECT 1 FROM activity a WHERE a.username = c.username AND a.day = c.day0 + 30) AS d30,
           EXISTS (SELECT 1 FROM activity a WHERE a.username = c.username
                                              AND a.day BETWEEN c.day0 + 1 AND c.day0 + 7)       AS week1
    FROM cohort c, params p
    WHERE c.day0 >= p.today - 90
)
SELECT count(*)                                                                    AS registered,
       round(100.0 * count(*) FILTER (WHERE played_day0) / nullif(count(*), 0), 1) AS played_day0_pct,
       round(100.0 * count(*) FILTER (WHERE d1    AND day0 + 1  < p.today)
             / nullif(count(*) FILTER (WHERE day0 + 1  < p.today), 0), 1)          AS d1_pct,
       round(100.0 * count(*) FILTER (WHERE d7    AND day0 + 7  < p.today)
             / nullif(count(*) FILTER (WHERE day0 + 7  < p.today), 0), 1)          AS d7_pct,
       round(100.0 * count(*) FILTER (WHERE d30   AND day0 + 30 < p.today)
             / nullif(count(*) FILTER (WHERE day0 + 30 < p.today), 0), 1)          AS d30_pct,
       round(100.0 * count(*) FILTER (WHERE week1 AND day0 + 7  < p.today)
             / nullif(count(*) FILTER (WHERE day0 + 7  < p.today), 0), 1)          AS week1_pct
FROM flags, params p
GROUP BY p.today;


-- 2. By week of registration: is it getting better? ----------------------------
-- NULL means that week's day has not come yet.

WITH params AS (
    SELECT (now() AT TIME ZONE 'Europe/Sofia')::date AS today
),
activity AS (
    SELECT username, (created_at AT TIME ZONE 'Europe/Sofia')::date AS day FROM santase.seat WHERE NOT bot
    UNION
    SELECT username, (created_at AT TIME ZONE 'Europe/Sofia')::date        FROM tabla.seat   WHERE NOT bot
    UNION
    SELECT username, (created_at AT TIME ZONE 'Europe/Sofia')::date        FROM belot.seat   WHERE NOT bot
),
cohort AS (
    SELECT u.username,
           (u.created_at AT TIME ZONE 'Europe/Sofia')::date AS day0
    FROM users u
    WHERE u.role <> 'ROLE_ADMIN'
),
flags AS (
    SELECT date_trunc('week', c.day0)::date AS week,
           c.day0,
           EXISTS (SELECT 1 FROM activity a WHERE a.username = c.username AND a.day = c.day0)      AS played_day0,
           EXISTS (SELECT 1 FROM activity a WHERE a.username = c.username AND a.day = c.day0 + 1)  AS d1,
           EXISTS (SELECT 1 FROM activity a WHERE a.username = c.username AND a.day = c.day0 + 7)  AS d7,
           EXISTS (SELECT 1 FROM activity a WHERE a.username = c.username
                                              AND a.day BETWEEN c.day0 + 1 AND c.day0 + 7)       AS week1
    FROM cohort c, params p
    WHERE c.day0 >= p.today - 120
)
SELECT f.week,
       count(*)                                                                    AS registered,
       round(100.0 * count(*) FILTER (WHERE played_day0) / nullif(count(*), 0), 1) AS played_day0_pct,
       round(100.0 * count(*) FILTER (WHERE d1    AND day0 + 1 < p.today)
             / nullif(count(*) FILTER (WHERE day0 + 1 < p.today), 0), 1)           AS d1_pct,
       round(100.0 * count(*) FILTER (WHERE d7    AND day0 + 7 < p.today)
             / nullif(count(*) FILTER (WHERE day0 + 7 < p.today), 0), 1)           AS d7_pct,
       round(100.0 * count(*) FILTER (WHERE week1 AND day0 + 7 < p.today)
             / nullif(count(*) FILTER (WHERE day0 + 7 < p.today), 0), 1)           AS week1_pct
FROM flags f, params p
GROUP BY f.week, p.today
ORDER BY f.week DESC;


-- 3. Guests: does a guest come back on the same device? ------------------------
-- A guest is known only while public.guest keeps them; a forgotten guest who
-- returns is a new name, so these numbers read low. A guest who registers
-- gets a new username too - that step is Umami's (guest_start -> register).

WITH params AS (
    SELECT (now() AT TIME ZONE 'Europe/Sofia')::date AS today
),
activity AS (
    SELECT DISTINCT username, (created_at AT TIME ZONE 'Europe/Sofia')::date AS day
    FROM guest_game
),
cohort AS (
    SELECT g.username,
           (g.created_at AT TIME ZONE 'Europe/Sofia')::date AS day0
    FROM guest g, params p
    WHERE g.created_at >= now() - interval '90 days'
)
SELECT count(*)                                                                    AS guests,
       round(100.0 * count(*) FILTER (WHERE EXISTS (SELECT 1 FROM activity a
                                                    WHERE a.username = c.username AND a.day = c.day0))
             / nullif(count(*), 0), 1)                                             AS played_day0_pct,
       round(100.0 * count(*) FILTER (WHERE c.day0 + 1 < p.today AND EXISTS (SELECT 1 FROM activity a
                                                    WHERE a.username = c.username AND a.day = c.day0 + 1))
             / nullif(count(*) FILTER (WHERE c.day0 + 1 < p.today), 0), 1)         AS d1_pct,
       round(100.0 * count(*) FILTER (WHERE c.day0 + 7 < p.today AND EXISTS (SELECT 1 FROM activity a
                                                    WHERE a.username = c.username AND a.day = c.day0 + 7))
             / nullif(count(*) FILTER (WHERE c.day0 + 7 < p.today), 0), 1)         AS d7_pct
FROM cohort c, params p
GROUP BY p.today;


-- 4. Daily active players, last 30 days (people only) --------------------------

WITH activity AS (
    SELECT username, (created_at AT TIME ZONE 'Europe/Sofia')::date AS day FROM santase.seat WHERE NOT bot
    UNION
    SELECT username, (created_at AT TIME ZONE 'Europe/Sofia')::date        FROM tabla.seat   WHERE NOT bot
    UNION
    SELECT username, (created_at AT TIME ZONE 'Europe/Sofia')::date        FROM belot.seat   WHERE NOT bot
)
SELECT a.day,
       count(*)                                         AS active,
       count(*) FILTER (WHERE a.username LIKE 'Гост%')  AS guests,
       count(*) FILTER (WHERE a.username NOT LIKE 'Гост%') AS accounts
FROM activity a
WHERE a.day >= (now() AT TIME ZONE 'Europe/Sofia')::date - 30
GROUP BY a.day
ORDER BY a.day DESC;
