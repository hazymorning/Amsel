# Releasing

1. Run `scripts/check.sh` before the pull request: CI's checks as CI runs them, the live tests
   against both Music Assistant servers in Docker too. CI then passes the first time; a failed run
   sends a mail.
2. Write `release/NOTES.md`: a heading with the release's name, short (two or three words), from a
   bird's life, its own and with some character ("Nesting luck"), then under `## New`, `## Better`
   and `## Fixed` (only those with something in them, in that order) at most three lines each: what
   changed in the app, said in general, one short sentence of ten words at most, never to the reader
   ("you") and without details (no colon, no list of what is meant). `scripts/release/check-notes.sh`
   checks this, in `scripts/check.sh lint` and before the Release workflow drafts. 1.10's, for one:

   ```
   # First flight

   ## New

   - More choices for what Home shows.
   - Playing without asking first, as an option in Settings.

   ## Better

   - Easier editing of Home.
   ```
3. Set `release/VERSION` to the new version, through the pull request, so it reaches `main`.
   Versions count from `v1.0`: each release the next, `v1.1`, `v1.2`; the first number goes up only
   on purpose. Until 1.0 they followed the calendar (`v2026.11.57`); the update check puts
   those before every version since.
4. The Release workflow builds the signed APK (the pull request's CI tested that code) and drafts
   the release here, https://github.com/hazymorning/Amsel, as "Nesting luck • 1.1", with the notes
   as written and the APK as its one file. A name an earlier release already has stops it, and fails
   the pull request's CI before that (`scripts/release/check-name.sh`). Until it is published, each
   change to `release/VERSION` or `release/NOTES.md` on `main` drafts it anew from `main`, as Actions →
   Release → Run workflow does; a published release stays as it is.
5. Install the draft's APK and try it, then publish the draft (Edit, Publish release) as the
   latest release, which tags it. Until then the update check and Obtainium do not see it.
6. Once the draft is up, the workflow's `caches` job runs CI's checks on main once more, only to
   fill the Gradle cache that pull requests start from (they can read main's caches and no others):
   a pull request then downloads next to nothing and builds and tests again only what it changed. A
   failure there fails nothing.

Amsel's source is public here, under the GNU General Public License, version 3 (`LICENSE`); the
app's update check and Obtainium read the releases.

Cleanup (https://github.com/hazymorning/Amsel/actions/workflows/cleanup.yml, Run workflow) keeps
the newest published release and deletes the older ones with their tags (`keep` 0 clears them
all, for a release published anew under its name; drafts stay), every tag no release keeps,
every branch but `main` (a branch with an open pull request stays), the Actions caches, and every
workflow run but the newest of each workflow.

## The signing key

Two repository secrets (https://github.com/hazymorning/Amsel/settings/secrets/actions) sign every
release: `AMSEL_SIGNING_PASSWORD`, a long password from a password manager, and
`AMSEL_SIGNING_KEY`, the release key (PKCS12, RSA 4096, alias `amsel`) encrypted with that password
(AES-256-CBC, PBKDF2 with 600,000 iterations), in base64. keytool accepts only ASCII, so the
keystore's own password is the SHA-256 hex of the secret. The release run decrypts the key on the
runner, signs, and deletes the decrypted copy. Releases come from `main` only, by hand too.

GitHub never shows a secret again: keep both in the password manager. Losing either means users
must uninstall to get later updates, as 2026.11.31 asked once: the key of the private repository's
releases could not move, its password being lost.
