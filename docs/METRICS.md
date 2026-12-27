# Product measures

What we count to learn whether SquadUp helps people keep going. App opens, time in the app and number of reactions are left out on purpose: they don't show that a habit changed. None of these measures proves that a feature caused anything.

## Events

Stored in `product_event`: user id, event name, an optional habit or squad id, and the time. Never habit titles, notes, reasons or other text.

| Event | Recorded when |
| --- | --- |
| `USER_REGISTERED` | An account is created |
| `HABIT_CREATED`, `HABIT_PLAN_UPDATED`, `HABIT_PAUSED`, `HABIT_RESUMED`, `HABIT_STOPPED`, `HABIT_DELETED` | The change is saved |
| `HABIT_CHECKED_IN`, `MINIMUM_ACTION_COMPLETED` | A full session or a small version is saved |
| `HABIT_SKIPPED`, `HABIT_RESCHEDULED` | A planned day is skipped or moved |
| `RECOVERY_STARTED` | Someone picks an answer to "What got in the way?" |
| `RECOVERY_COMPLETED` | A past missed day gets an answer or a new date |
| `WEEKLY_REFLECTION_VIEWED`, `WEEKLY_REFLECTION_COMPLETED` | The review is opened, saved |
| `SQUAD_JOINED`, `SQUAD_LEFT`, `ENCOURAGEMENT_SENT` | The change is saved |
| `REMINDER_CREATED` | A reminder appears in the app |
| `REMINDER_PUSHED` | A push service accepted it. It doesn't mean anyone saw it |
| `NOTIFICATION_OPENED` | Someone opens one from the notifications page or a pop-up |
| `NOTIFICATIONS_ENABLED`, `NOTIFICATIONS_DISABLED` | A category is switched on or off |

`RECOVERY_STARTED`, `WEEKLY_REFLECTION_VIEWED` and `NOTIFICATION_OPENED` come from the browser, so a few may be lost. The backend records the rest with the change itself.

## Measures

"Active" means recording a full session or a small version. PostgreSQL.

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
