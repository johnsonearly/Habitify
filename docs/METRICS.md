# Product measures

What we count to learn whether SquadUp helps people keep going. App opens, time in the app and number of reactions are left out on purpose: they don't show that a habit changed. None of these measures proves that a feature caused anything.

## Events

Stored in `product_event`: user id, event name, an optional habit or squad id, and the time. Never habit titles, notes, reasons or other text.

| Event | Recorded when |
| --- | --- |
| `USER_REGISTERED` | An account is created |
| `HABIT_CREATED`, `HABIT_PLAN_UPDATED`, `HABIT_PAUSED`, `HABIT_RESUMED`, `HABIT_STOPPED`, `HABIT_DELETED` | The change is saved |
| `HABIT_CHECKED_IN`, `MINIMUM_ACTION_COMPLETED` | A full session or a small version is saved |
| `CHECK_IN_UNDONE` | Today's check-in is taken back. The earlier event stays, see below |
| `HABIT_SKIPPED`, `HABIT_RESCHEDULED` | A planned day is skipped or moved |
| `RECOVERY_STARTED` | Someone picks an answer to "What got in the way?" |
| `RECOVERY_COMPLETED` | A past missed day gets an answer or a new date |
| `WEEKLY_REFLECTION_VIEWED`, `WEEKLY_REFLECTION_COMPLETED` | The review is opened, saved |
| `SQUAD_JOINED`, `SQUAD_LEFT`, `ENCOURAGEMENT_SENT` | The change is saved |
| `REMINDER_CREATED` | A reminder appears in the app |
| `REMINDER_PUSHED` | A push service accepted it. It doesn't mean anyone saw it |
| `NOTIFICATION_OPENED` | Someone opens one from the notifications page or a pop-up |
| `NOTIFICATIONS_ENABLED`, `NOTIFICATIONS_DISABLED` | A category is switched on or off |
| `ONBOARDING_STARTED` | Someone with an account and no habits opens the form for a first one |
| `ONBOARDING_FOCUS_CHOSEN` | They saved that first habit, after also picking what to get better at |
| `LIVE_EVENT_SEEN` | An event was shown to someone who could join, at most once per tab |
| `LIVE_EVENT_JOINED`, `LIVE_EVENT_LEFT`, `LIVE_EVENT_COMPLETED` | The change is saved. The subject is the participation |
| `LIVE_EVENT_CARD_MADE` | A card was downloaded or handed to the phone's share sheet. It doesn't mean it was posted |

What became of emails isn't here but in `email_message`, see [EMAIL.md](EMAIL.md).

`RECOVERY_STARTED`, `WEEKLY_REFLECTION_VIEWED`, `NOTIFICATION_OPENED`, `ONBOARDING_*`, `LIVE_EVENT_SEEN` and `LIVE_EVENT_CARD_MADE` come from the browser, so a few may be lost. People without an account aren't followed: someone who plans a habit and never signs up isn't counted anywhere. The backend records the rest with the change itself.

## Measures

"Active" means recording a full session or a small version. PostgreSQL. Measures 1, 3 and 4 count events, so a check-in that was undone and not repeated still counts there; compare with `CHECK_IN_UNDONE` if that number gets large.

### 1. Activation

New users who recorded a first session within 7 days.

```sql
select date_trunc('week', r.created_at)::date as week, count(*) as registered,
       count(*) filter (where exists (
         select 1 from product_event e where e.user_id = r.user_id
           and e.type in ('HABIT_CHECKED_IN', 'MINIMUM_ACTION_COMPLETED')
           and e.created_at < r.created_at + interval '7 days')) as activated
from product_event r where r.type = 'USER_REGISTERED' group by 1 order by 1;
```

### 2. Planned sessions completed

Use `total` from `GET /api/v1/habit/weekly-review`: `completed / planned`, with `minimum` reported next to it. `HabitCalendar` decides what was planned, including changed schedules, breaks and moved sessions. Don't rebuild that in SQL.

### 3. Retention in weeks 1, 2, 4 and 8

Users who were active in that week after registering, out of those who registered long enough ago.

```sql
select w.week, count(*) as eligible,
       count(*) filter (where exists (
         select 1 from product_event e where e.user_id = r.user_id
           and e.type in ('HABIT_CHECKED_IN', 'MINIMUM_ACTION_COMPLETED')
           and e.created_at >= r.created_at + w.week * interval '7 days'
           and e.created_at < r.created_at + (w.week + 1) * interval '7 days')) as active
from product_event r cross join (values (1), (2), (4), (8)) as w(week)
where r.type = 'USER_REGISTERED' and r.created_at < now() - (w.week + 1) * interval '7 days'
group by 1 order by 1;
```

### 4. Recovery

Answered missed days followed by a session of the same habit within 7 days. Missed days nobody answered aren't included.

```sql
select count(*) as answered,
       count(*) filter (where exists (
         select 1 from product_event e where e.subject_id = r.subject_id
           and e.type in ('HABIT_CHECKED_IN', 'MINIMUM_ACTION_COMPLETED')
           and e.created_at between r.created_at and r.created_at + interval '7 days')) as returned
from product_event r
where r.type = 'RECOVERY_COMPLETED' and r.created_at < now() - interval '7 days';
```

### 5. Weekly reviews

```sql
select date_trunc('week', created_at)::date as week,
       count(distinct user_id) filter (where type = 'WEEKLY_REFLECTION_VIEWED') as viewed,
       count(distinct user_id) filter (where type = 'WEEKLY_REFLECTION_COMPLETED') as completed
from product_event group by 1 order by 1;
```

### 6. Taking part with others

People in a squad now, and how many of them share anything. Being in a squad without sharing is a fine outcome.

```sql
select count(distinct user_id) as in_a_squad,
       count(distinct user_id) filter (where share_title or share_progress or share_milestones) as sharing
from group_member;
```

### 7. Support or pressure

Answers to "How did your squad feel this week?". Read this next to measure 6: if pressure grows, more participation isn't good news.

```sql
select week_start, squad_feeling, count(*) from weekly_reflection
where squad_feeling is not null group by 1, 2 order by 1, 2;
```

### 8. Notifications

```sql
select count(*) as chose_settings,
       count(*) filter (where habit_reminders) as reminders,
       count(*) filter (where missed_sessions) as missed_sessions,
       count(*) filter (where weekly_review) as weekly_review
from notification_preference;

select count(distinct user_id) from push_subscription;

select date_trunc('week', created_at)::date as week,
       count(*) filter (where type = 'REMINDER_CREATED') as created,
       count(*) filter (where type = 'REMINDER_PUSHED') as pushed,
       count(*) filter (where type = 'NOTIFICATION_OPENED') as opened,
       count(*) filter (where type = 'NOTIFICATIONS_DISABLED') as switched_off
from product_event group by 1 order by 1;
```

### 9. From a new account to a first check-in

The key number for onboarding: of the new accounts, how many made a habit and checked in for the first time. `minutes_to_habit` is the median from registering to the first habit. `stopped_halfway` opened the form and had no habit a day later.

```sql
with person as (
  select r.user_id, r.created_at as registered,
         (select min(created_at) from product_event e where e.user_id = r.user_id and e.type = 'ONBOARDING_STARTED') as started,
         (select min(created_at) from product_event e where e.user_id = r.user_id and e.type = 'HABIT_CREATED') as habit,
         (select min(created_at) from product_event e where e.user_id = r.user_id
             and e.type in ('HABIT_CHECKED_IN', 'MINIMUM_ACTION_COMPLETED')) as checked_in
  from product_event r where r.type = 'USER_REGISTERED')
select date_trunc('week', registered)::date as week, count(*) as registered, count(habit) as made_a_habit,
       count(checked_in) as checked_in, round(100.0 * count(checked_in) / count(*)) as percent,
       round((percentile_cont(0.5) within group (order by extract(epoch from habit - registered) / 60))::numeric, 1) as minutes_to_habit,
       round((percentile_cont(0.5) within group (order by extract(epoch from checked_in - registered) / 3600))::numeric, 1) as hours_to_check_in,
       count(*) filter (where started < now() - interval '1 day'
                          and (habit is null or habit > started + interval '1 day')) as stopped_halfway
from person group by 1 order by 1;
```

### 10. Back the next day

New users who checked in again the day after their first check-in. Habits that aren't planned daily make this lower without anything being wrong, so read it next to measure 3. Days are in UTC.

```sql
with first as (
  select user_id, min(created_at)::date as day from product_event
  where type in ('HABIT_CHECKED_IN', 'MINIMUM_ACTION_COMPLETED') group by user_id)
select date_trunc('week', day)::date as week, count(*) as started,
       count(*) filter (where exists (
         select 1 from product_event e where e.user_id = first.user_id
           and e.type in ('HABIT_CHECKED_IN', 'MINIMUM_ACTION_COMPLETED')
           and e.created_at::date = first.day + 1)) as next_day
from first where day < current_date - 1 group by 1 order by 1;
```

### 11. Events

Who took part and how it went, per event. Visits, joining and the leaderboard are about the event. Days shown up, coming back after a miss and `still_active` are about habits, and those matter more. `still_active` are people who checked in during the two weeks after the event, out of those for whom that time has passed. The end is taken from the last quest anyone completed, because the dates are in the settings and not in the database.

```sql
-- Visits are only counted, without who it was. One per browser tab.
select v.event_id, v.page, sum(v.visits) as visits from event_visit v group by 1, 2 order by 1, 2;

with event_end as (
  select p.event_id, max(q.earned_on) as day from event_participation p join event_quest q on q.participation_id = p.id group by 1)
select p.event_id, p.lane, count(*) as joined, count(p.completed_on) as completed, count(p.left_on) as left_it,
       round(avg((select count(*) from event_quest q where q.participation_id = p.id and q.quest = 'SHOW_UP')), 1) as days_shown_up,
       count(*) filter (where exists (select 1 from event_quest q where q.participation_id = p.id and q.quest = 'COMEBACK')) as came_back_after_a_miss,
       count(*) filter (where e.day < current_date - 14) as two_weeks_later,
       count(*) filter (where e.day < current_date - 14 and exists (
         select 1 from product_event a where a.user_id = p.user_id
           and a.type in ('HABIT_CHECKED_IN', 'MINIMUM_ACTION_COMPLETED')
           and a.created_at::date > e.day and a.created_at::date <= e.day + 14)) as still_active
from event_participation p left join event_end e on e.event_id = p.event_id group by 1, 2 order by 1, 2;

-- Who still shows up in their first, second, third and fourth week, out of those whose week is over
select p.event_id, w.week, count(*) as people, count(*) filter (where exists (
         select 1 from event_quest q where q.participation_id = p.id and q.quest = 'SHOW_UP'
           and q.earned_on >= p.joined_on + (w.week - 1) * 7 and q.earned_on < p.joined_on + w.week * 7)) as showed_up
from event_participation p cross join generate_series(1, 4) as w(week)
where p.joined_on + w.week * 7 <= current_date group by 1, 2 order by 1, 2;

select p.event_id, q.quest, count(*) as times, count(distinct p.user_id) as people, sum(q.xp) as xp
from event_quest q join event_participation p on p.id = q.participation_id group by 1, 2 order by 1, 3 desc;

select count(distinct user_id) filter (where type = 'LIVE_EVENT_SEEN') as seen,
       count(distinct user_id) filter (where type = 'LIVE_EVENT_JOIN_STARTED') as started_joining,
       count(distinct user_id) filter (where type = 'LIVE_EVENT_JOINED') as joined,
       count(distinct user_id) filter (where type = 'AVATAR_CUSTOMISED') as dressed_their_avatar,
       count(distinct user_id) filter (where type = 'AVATAR_EVOLVED') as evolved,
       count(distinct user_id) filter (where type = 'LEADERBOARD_VIEWED') as saw_the_leaderboard,
       count(distinct user_id) filter (where type = 'LIVE_EVENT_CARD_MADE') as made_a_card
from product_event;

-- Did it help you keep your habit going?
select event_id, feedback, count(*) from event_participation where feedback is not null group by 1, 2 order by 1, 2;
```

The counts from `product_event` cover all events together. With more than one, limit them to the weeks an event ran.
