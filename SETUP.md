# Duggu's Journal: setup

There are two apps, built from this one codebase and signed with the same key:

| App | Phone | What it does |
|---|---|---|
| **Duggu's Journal** (`app.blockway.journal`) | Reeyansh's | The game: trips, the crafting table, quests, journal, screen time, the 8 pm email. He logs in once with a username and password. He has no settings to change. |
| **Journal Master** (`app.blockway.journal.master`) | A parent's | Controls his app: his login, the email addresses and Gmail app password, homework, boosts, subject names, the screen-time target, restoring progress, and which app version he gets. Shows his day. Locked with a PIN. |

Neither APK contains any email address, password or PIN, so both can sit in the public release repo.

## How the two apps talk

Everything goes through this GitHub repo, on `main`:

| File | Written by | Read by |
|---|---|---|
| `family/settings.json` | Journal Master (Send) | His app |
| `family/progress.json` | His app | Journal Master (Today tab) |
| `version.json` + `DuggusJournal-<version>.apk` | Journal Master (Release) | His app's Update card |
| `pending.json` | `publish.sh` | Journal Master (Releases tab) |
| `master.json` + `JournalMaster.apk` | `publish.sh` | Journal Master's own updates |

**The family files are encrypted.** Both family files are AES-256-GCM encrypted with a key made from his username and password (PBKDF2-SHA256, 400,000 rounds). The public repo only ever holds scrambled data. The password Journal Master suggests (four words and two digits) is long on purpose, because it is what protects the Gmail app password.

**Writing to the repo needs a GitHub token.** Journal Master needs a fine-grained token: repository access to this repo only, with **Contents: Read and write**. If "Progress from his phone" is on, his app gets the same token, encrypted, so it can send his progress back.

**Updates wait for him to tap Update.** When a parent presses Send, his app shows an **Updates from your parents** card. Nothing changes until he taps **Update**. New app versions show on the same card, once a parent has tapped **Release** in Journal Master.

## Setting up (once)

**On the parent's phone:**
1. Install `JournalMaster.apk`. Choose a 4-digit PIN.
2. **Releases tab:** paste the GitHub token, then tap **Save and check**.
3. **His app tab:**
   - Fill in his first name and a username, then tap **Make a new password**.
   - Fill in the parent email addresses, the journal's Gmail address and its 16-letter app password.
4. Tap **Send to his phone**.

**On Reeyansh's phone:**
1. Install `DuggusJournal-<version>.apk`.
2. He reads how to play, then logs in with his username and password.
3. He turns on the three switches: Usage access, Your journey (Accessibility), and Battery: No restrictions with Autostart.

## Publishing a new version

1. Raise `versionCode` and `versionName` for that app (the `kid` or `master` flavor) in `app/build.gradle.kts`.
2. Run `./publish.sh <release-repo-checkout> kid "what's new"`, or use `master` for Journal Master.
3. Push the release repo.

**A new kid version waits** in `pending.json` until a parent taps **Release to him** in Journal Master. Use `--now` only when there is no Journal Master to approve it.

Every update must be signed with the same key (`release.jks` and `keystore.properties`, never committed). If the key is lost, neither app can be updated without being reinstalled.

## Trouble

- **"That username or password isn't right":** check them in the His app tab. Usernames ignore capitals; passwords don't.
- **"Your app isn't set up yet":** press **Send to his phone** in Journal Master.
- **Changed his password:** his app asks him to log in again the next time it checks. His progress stays.
- **Today tab says nothing came from his phone:** check that "Progress from his phone" is on and sent. His app sends after he logs in, every half hour while he uses it, and after each evening email.
- **Usage access is greyed out** (some Android Go phones): `adb shell appops set app.blockway.journal GET_USAGE_STATS allow`
