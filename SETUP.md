# Duggu's Journal: setup

Duggu's Journal is a study journal that plays like a game. It runs only on his phone and has no accounts, ads or analytics. It connects to two places, both over encrypted connections:

- **Gmail**, to send the evening email.
- **The family's GitHub release repo**, to download updates. It only reads files there; nothing about him is uploaded.

## Two kinds of build

| Build | Who gets it | What it contains |
|---|---|---|
| **First-install APK** | Sent privately to him | The family settings from `preset.properties`: the sign-ins (PINs stored as salted hashes), the parent address, the sending Gmail address and, optionally, its app password. |
| **Public update APK** | The release repo | No family settings. Settings already on his phone stay through updates. |

`preset.properties` and the signing key are never committed.

## What he does on his phone (about 5 minutes)

1. **Install the APK.** Tap the file. If asked, allow **Install unknown apps**. If Play Protect warns, tap **More details**, then **Install anyway**.
2. **How to play.** A fun welcome explains the game and wishes him the top score.
3. **Three switches.**
   - **Usage access**, so the app can show screen time.
   - **Your journey** (Accessibility), so the email can list the YouTube videos he watches and the websites he opens. Android only lets him turn this on himself; it can't be done silently. If he later switches it off, the email says so.
   - **Battery: No restrictions**, plus **Autostart**, so the 8 pm email goes out.
4. **Who's playing?** He taps his profile and types his PIN. He stays signed in after that.

## Sign-ins

The family build has one **player** sign-in for him and **grown-up** sign-ins for the parents. Each has a 4-digit PIN, stored only as a salted hash.

- A grown-up opens the grown-ups area from the lock icon at camp: tap your profile, then type your PIN.
- To change a PIN, edit `preset.properties` and send a new build.

## Email

The log goes from a sending Gmail account to the parent address, both set in `preset.properties`.

- **App password included:** if `appPassword` is filled in, sending works straight after install, and the parent gets a "set up" email when he first signs in.
- **App password left empty:** camp shows a **Connect email** card where he pastes the 16-letter code you send him.

Delete the app password in that Google account to stop sending at any time.

## How it works for him

- **Camp** shows his five companions, one per subject. They grow as he studies and never lose levels.
- **Trips** are focus timers of 10, 15 or 20 minutes. Leaving the app pauses the trip; turning the screen off doesn't.
- After a trip comes the **crafting table**. He first writes what he remembers, without looking at his book. Then he rates how well he understands it. Every rating earns the same ore, so he has no reason to fake it.
- Topics rated low come back as **recall quests**: 1, 2, 3 or 7 days later, depending on the rating.
- He can earn at most **8 ore a day**. **Boosts** from the grown-ups area are extra and don't count toward that limit.
- **Journal**: mood, the coolest thing he learned, the hardest part, and what distracted him.
- **Screen time**: where his phone time went, against the agreed target (2 h by default).

## The evening email

The email includes:
- his trips, what he wrote and how he rated them;
- a highlighted box for anything he's lost on;
- homework, his journal and screen time by app;
- a weekly summary on Sundays, plus a backup file of his progress.

If the phone is off at 8 pm, the email goes out the next time it's online. Keep the Sunday backups: uninstalling deletes his data, and **Restore from a backup file** in the grown-ups area brings it back.

## Updates

Updates work like Spent: the release repo holds `DuggusJournal.apk` and `version.json` on `main`. When he opens the app, it checks for a newer version.

- **The first update:** a blue **Update now** card appears. He allows "Allow from this source" once, then confirms the update in Android's screen.
- **After that:** on Android 12 and later, updates install on their own when he opens the app. They never install during a trip.

**To publish:**
1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Run `./publish.sh <release-repo-checkout> "what's new"`.
3. Push the release repo.

The script builds without `preset.properties`. It refuses to publish if it finds an email address in the APK.

Every update must be signed with the same key (`release.jks` and `keystore.properties`). Keep them private and safe. If they're lost, the app can't update without being reinstalled.

## Trouble

- **The test email fails.** Check that the app password is the 16 letters and that 2-Step Verification is on. Then try again from camp with the **Connect email** card. If it still fails, create a new app password and send it to him.
- **Usage access is greyed out.** Some Android Go phones block it. From a computer with ADB, run:
  `adb shell appops set app.blockway.journal GET_USAGE_STATS allow`
- **The email comes late.** Check Battery: No restrictions and Autostart. The email still goes out when he next opens the app.
