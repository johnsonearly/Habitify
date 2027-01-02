# Events

How an event such as HUSS MODE works and how its leaderboard is fair. The settings are in `application.properties` (`live-events.list.*`), the rules in `service/EventProgress.java` and `service/LiveEventService.java`.

## Dates

- The settings are the first day, the number of days (2 to 62) and how long before the start people can join. On Render: `HUSS_MODE_STARTS`, `HUSS_MODE_DAYS` and `HUSS_MODE_REGISTRATION_DAYS`. A change needs a restart.
- A day starts and ends at midnight where each person is (`X-Timezone`).
- `UPCOMING`, then `REGISTRATION` (joining is open), `ACTIVE`, `ENDED` (everyone sees the results for 7 days) and `EXPIRED` (only people who took part still see it, for good).
- Raising the number of days extends an event that is on. Everyone keeps their days, XP, avatar and goal. Don't change the first day once people have joined.
- New people can join as long as at least 7 days are left (`join-days-left`).

## Taking part

- Joining is always a choice. People pick 1 to 3 of their own habits, a lane, and whether others see their first name. Only those habits count, and at least two planned days have to be left.
- Habits and lane can change until the end of the day someone joined, as long as no quest is done. After that they are fixed. Someone whose habits have all stopped can bring another one.
- The website leads people there through a few scenes: lane, habit, size, days, character. What they choose waits in the browser until they have an account. It ends in the usual habit and the usual joining, so there are no rules of its own.
- Leaving keeps all XP. Coming back before the end carries on with the same lane, days and misses, so leaving doesn't clean up a score.

## Goal and avatar

- The goal is about 80% of the days someone can show up when they join. For 30 daily days that is 24. Joining late gives a smaller goal.
- People choose a male or female look, skin and hair; every style of hair and clothes fits both. The avatar grows with the days someone showed up, as a share of their goal: 0% Rookie, 10% Getting started, 35% Grinder, 65% Locked in, 100% Legend. With a goal of 24 that is 0, 3, 9, 16 and 24 days.
- A missed day never takes a stage, an item or XP away. Undoing today's check-in takes back what that check-in brought.
- Items come with a stage or with an achievement (`AvatarItem`). What is unlocked is worked out from the saved quests each time, so a client can't claim anything.

## Quests

| Quest | How often | What it takes |
|---|---|---|
| `SHOW_UP` | day | One of their habits, small version included |
| `ALL_IN` | day | Everything planned today, in full |
| `COMEBACK` | day | A habit picked back up after a missed day |
| `GOOD_WEEK` | week | Showing up on most of the days planned that week |
| `REFLECT` | week | Saving the weekly reflection |
| `FIRST_FIVE` | once | The first 5 days |
| `HALFWAY` | once | Half of the goal |
| `FINISH` | once | The goal |

Weeks are the event's own, counted from its first day. Only whole weeks have weekly quests, so 30 days have four. Opening, clicking and refreshing never bring XP.

## The score

**Score = sessions done ÷ sessions that were planned and whose time has come × 100**, over the habits someone plays with.

- One habit three times a week and three habits every day can both reach 100%. More habits don't give a better score.
- A small version counts as done.
- Days before joining, days still to come and days without a plan don't count.
- Today counts as soon as it's done. A miss counts once that day is over everywhere on earth, so that everybody sees the same ranking.
- A session counts by the plan as it was when the day began. Changing the plan, pausing or stopping a habit works from the next day on, so a miss can't be planned away afterwards.
- A session moved to another day counts once, for the day it was planned. A skipped session counts, and isn't done.
- Deleting a habit freezes what it counted up to and including that day.

## The ranking

- Per lane, and only people who take part can see it.
- Someone is ranked after 4 counted sessions (fewer if they planned fewer). Later on, half the pace they planned when they joined is needed as well, so nobody wins by stopping after a good start.
- The same score is the same rank. Within it, the earlier joining date comes first, and then the id, so the order is always the same.
- Results are final once the last day is over everywhere on earth.
- Others see an avatar, a stage, a score, event XP, event achievements, and a first name only if its owner chose that. Otherwise it's "Player" and a number. Habits, usernames and email addresses are never in the answer. Someone who blocked or was blocked always gets the number.
- Each request works out the whole lane and answers with one page. That is fine for thousands of people. For a much larger event, store the score.

## A next event

Copy the group of settings under another id, with a theme the website knows (`src/components/event/themes.ts` in the frontend). Leave quests out that it shouldn't have. No new code or tables are needed.

## Emails

People who take part can get at most one email a day about it, and switch them off. Which ones and when: [EMAIL.md](EMAIL.md).
