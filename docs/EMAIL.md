# Emails

How SquadUp sends emails, how to set that up, and what to do when something goes wrong. Until the setup below is done, SquadUp works as usual and sends nothing.

SquadUp sends two sorts of emails: about someone's **account**, and about something that **happened** (an event, a week, an achievement). There are no newsletters, and no page from which an admin can write to many people.

## Setup

### 1. Create a Resend account

Sign up at [resend.com](https://resend.com) and switch on two-step sign-in. The free plan allowed 100 emails a day and 3,000 a month when this was written. Look up the current limits before an event: every welcome, reminder and event email counts.

### 2. Verify the domain

In Resend, open **Domains** and add `squaduphabit.com`, the root domain, because emails come from `info@squaduphabit.com`. Leave **Click tracking** and **Open tracking** off: they send readers through another address first, and links for new passwords shouldn't go that way.

### 3. Add the DNS records at Hostinger

Resend shows the records. In Hostinger, open **Domains → squaduphabit.com → DNS / Nameservers** and add them. **Add only. Don't change or delete a record that is already there:** your mailbox depends on them.

| Resend's record | Name | What it does | Your Hostinger mailbox |
|---|---|---|---|
| `TXT` | `resend._domainkey` | DKIM: signs what Resend sends | Has its own DKIM records under other names. Both can exist |
| `MX` | `send` | Takes back bounces | Uses the `MX` records named `@`. Leave those as they are |
| `TXT` | `send` | SPF for Resend | Uses the SPF record named `@`. Leave it. It doesn't need Resend added, and there must never be two at `@` |
| `TXT` | `_dmarc` | Says what to do with emails that pretend to be you | Often there already: then leave it. If not, start with `v=DMARC1; p=none;` |

- Copy names and values from Resend, not from here. Hostinger adds the domain by itself, so type `send`, not `send.squaduphabit.com`.
- Don't switch on "Receiving" in Resend. It would ask for an `MX` record at `@`, which would take your mailbox's incoming email away.
- Wait until Resend says **Verified**. It can take minutes, or up to two days.
- Afterwards, send an email to `info@squaduphabit.com` from another account, and answer it. Both have to arrive as before.

### 4. Create the API key

**API Keys → Create**, with **Sending access** and only for `squaduphabit.com`. Resend shows it once. Put it straight into Render, never in Git, the website, a chat or `.env.example`. If it was ever anywhere else, delete it in Resend and make a new one.

### 5. Set up the webhook

**Webhooks → Add**, with the address `https://habitify-yz0c.onrender.com/api/v1/email/open/webhook/resend` and these events:

`email.sent`, `email.delivered`, `email.delivery_delayed`, `email.bounced`, `email.complained`, `email.failed`

Its signing secret (`whsec_...`) goes into `EMAIL_WEBHOOK_SECRET`. Without the webhook, SquadUp doesn't know what arrived, and keeps writing to addresses that bounce.

### 6. Set the environment variables

On Render: the backend's **Environment** page. On your own computer: `.env`, which Git ignores.

| Variable | Needed | Value |
|---|---|---|
| `EMAIL_PROVIDER_API_KEY` | Yes | From step 4 |
| `EMAIL_FROM_ADDRESS` | Yes | `info@squaduphabit.com` |
| `EMAIL_FROM_NAME` | No | `SquadUp` |
| `EMAIL_REPLY_TO` | Recommended | An inbox someone reads, such as `info@squaduphabit.com` |
| `EMAIL_SUPPORT_ADDRESS` | Recommended | Shown at the bottom of emails |
| `EMAIL_WEBHOOK_SECRET` | Recommended | From step 5 |
| `EMAIL_MAILING_ADDRESS` | For achievements and squad emails | A postal address that reaches you, see "The law" |
| `FRONTEND_URL` | Yes | The website's address. Links in emails start with it |
| `ADMIN_USERNAMES` | For the admin page | Create the account first, then add its name |

When it starts, the server logs which of these are missing or can't be right, by name and never by value. It starts anyway.

### 7. Test that emails arrive

1. Open **Settings → Admin → Open emails**. The overview lists what is still missing.
2. Under **Send a test**, pick *Welcome* and send it to a Gmail address, then to an Outlook one. Every other kind can be tried the same way. The numbers in tests are made up.
3. Check that it arrived outside of spam, looks right on a phone, and that a reply reaches you.
4. In Gmail, **Show original** should say PASS for SPF, DKIM and DMARC.
5. Under **Emails**, the test should go from *Accepted* to *Delivered*. If it stays *Accepted*, check the webhook.
6. Sign up with a new account and go through the real thing: welcome, confirming the address, a forgotten password.

Until this has worked, don't count on emails arriving.

### 8. When something goes wrong

**Settings → Admin → Open emails → Emails** has every email with its state and the reason for a problem. Addresses are mostly hidden, and what an email said isn't shown.

| State | Meaning | What to do |
|---|---|---|
| Waiting | Not due yet, or waiting for another try | Nothing |
| Accepted | Resend has it. That isn't *delivered* | If it stays like this for everything, check the webhook |
| Delivered | The reader's mail server took it. It can still be in spam | |
| Bounced | The reader's mail server refused it | Nothing more is sent there if it was for good |
| Reported | Marked as spam | Only account emails are still sent there |
| Failed | Refused by Resend, or six tries without an answer | The reason is next to it. **Try again** is there when that can help |
| Withdrawn | No longer wanted when it was due | |
| Held back | Something in step 6 is missing | Set it. Held back emails aren't sent afterwards, new ones are |

- No answer from Resend: tried again after 1, 5 and 30 minutes, then 2 and 6 hours.
- A wrong key, a domain that isn't verified, or a used-up limit: everything waits 15 minutes at a time, and the overview says why.
- An email that is too late to be useful isn't sent: a reminder after 2 hours, a link for a new password after one, event news after 20.
- "Refused, because the signature wasn't right" in the overview: `EMAIL_WEBHOOK_SECRET` isn't the secret of that webhook.
- Resend's own **Emails** and **Webhooks** pages show their side.
- On Render's free plan the server sleeps, and nothing is sent until it wakes up.

To write to a suppressed address again, and only if its owner asks: `DELETE FROM email_suppression WHERE email = 'their address in lower case';`, and take it off Resend's **Suppressions**.

### 9. Preferences and unsubscribing

People decide in **Settings → Emails**. The server checks the choice when an email is made and again when it goes out.

| Choice | Starts as | Emails |
|---|---|---|
| Account and security | Always on | Welcome, confirm your address, new password, security notices |
| Habit reminders | Off | At their time, when something planned isn't done. Their quiet hours count |
| Weekly progress | Off | Monday mornings, or after each week of an event |
| HUSS MODE and other events | On, for people who join one | Joined, starts tomorrow, started, results |
| Achievements and character | Off | New stage, halfway, almost there, finished, achievements |
| Squad goals | Off | The morning after the squad reached its weekly goal |

- Every optional email has a link to these choices that works without signing in, and mail programs show their own unsubscribe button. Both work at once, also for emails that are waiting.
- "I never signed up" on that page stops everything to an address.
- Each yes and no is kept in `email_consent`: who, which choice, when, where, the words they saw, and when they took it back. Keep these for three years after the last email.
- The admin page's **Automatic** tab switches a kind off for everyone, except emails about passwords, confirming an address and security.

To test it: switch on *Squad goals*, open the link at the bottom of a test email, switch it off there, and look in Settings.

## The law

SquadUp's emails follow Canada's anti-spam law (CASL, [S.C. 2010, c. 23](https://laws-lois.justice.gc.ca/eng/acts/E-1.6/)) and the [CRTC's regulations](https://laws-lois.justice.gc.ca/eng/regulations/SOR-2012-36/). **This is how the software was built, not legal advice. Have someone who knows the law check it before you grow.**

An email is commercial if one of its purposes is to encourage taking part in a commercial activity (section 1(2)). Being automatic doesn't exempt it. For some emails, such as facts about a membership someone has, section 6(6) waives the *consent*, but not the rest: who sent it, a postal address, and a way to unsubscribe.

| Emails | Treated as | Why |
|---|---|---|
| Account and security | Not commercial | They only help someone use or protect the account they made. They contain no offers, and must stay that way |
| Reminders, weekly progress | Not commercial, but only on request | Someone asks for them, and they contain only their own plans and results |
| Events | Not commercial, can be switched off | Facts about something they joined: that they're in, when it starts, how it ended. They don't invite anyone to an event |
| Achievements, squad | **Commercial** | They cheer people on to come back. That could be seen as promotion, so they get the strict treatment |

The strict treatment means: only after someone ticked an empty box or moved a switch themselves, only to an address its owner confirmed, and only with your name, postal address and an unsubscribe link. Without `EMAIL_MAILING_ADDRESS` they're held back with the reason in the admin page, and nobody is asked to agree, because the request itself has to show that address.

- **The address has to be real** and stay valid for 60 days after an email. A PO box or a rented mailbox is fine.
- **Setting it is recommended even if you don't need those two.** It then appears in every email. If one of the other kinds was seen as commercial after all, that part would be right.
- If SquadUp starts selling something, or you add an offer or advert to any email, this table has to be looked at again.
- A privacy notice should say that emails go out through Resend, which is in the United States.

## For developers

The code is in `service/email/`. Controllers don't know about emails: services publish what happened (`AccountCreated`, `AccountChanged`, `EventJoined`, `SquadGoalReached`), and `EmailTriggers` listens once it's saved.

| Class | Does |
|---|---|
| `EmailTriggers`, `EmailJobs` | When: after something happened, or by the clock |
| `EmailPlanner` | Who is due what, in their own time zone |
| `AutomaticEmails`, `EmailRenderer` | The words, and their HTML and plain text |
| `EmailService` | Checks choices and setup, and puts it in `email_message` |
| `EmailDispatcher` | Sends what is due, tries again, gives up |
| `EmailProvider`, `ResendProvider` | The only code that knows Resend |
| `EmailWebhooks` | Takes in reports, each once |
| `EmailPreferences` | Choices, consent, addresses nothing goes to |
| `AccountLinks`, `AccountAccess` | Links that confirm an address or set a password |
| `EmailAdmin` | The admin page |

- Nothing is sent twice: each email has a `dedupe_key` that the database allows once, and every try carries the same id, which Resend recognises for 24 hours.
- What an email said is deleted once it's out or has expired. Links for passwords and confirming are only kept as a hash, work once, for an hour and for three days. What makes them work is behind a `#`, so it never gets into a server's log.
- The answer to "forgot password" is the same whether or not there's an account. A new password ends the sessions on other devices.
- Tests never reach Resend: they start a stand-in on localhost.
- To use another provider, implement `EmailProvider` and choose it with `EMAIL_PROVIDER`.
- `email_campaign`, `email_template` and `email_preference.marketing` are left from the newsletters that were taken out. Nothing uses them. They were kept so that no data was lost.
