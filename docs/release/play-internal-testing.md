# Releasing to Play internal testing

`.github/workflows/android-release.yml` builds `com.tunnelwand` and uploads the bundle and R8 mapping file to the internal testing track. It runs on tags named `android-v*` and on manual dispatch.

Not yet run: it cannot be until the setup below is done.

## What a run does

1. `checkArchitecture` and `testDebugUnitTest`.
2. Writes the upload key from secrets to the runner's temp directory, runs `:app:bundleRelease`, deletes the key.
3. Checks the bundle is signed, then runs `scripts/check_r8_release.py`.
4. In a second job, which is the only one allowed to request a Google token, uploads the bundle and mapping file.

The version code is `run number × 100 + run attempt` (101 for the first run), plus the optional repository variable `ANDROID_VERSION_CODE_BASE`. Set that variable if the workflow file is ever renamed or moved to another repository, which restarts the run number: it must put the next code above the highest one Play has. Local builds keep the `versionCode` in `app/build.gradle.kts`; `-Ptunnelwand.versionCode=N` overrides it. `versionName` comes from `app/build.gradle.kts`, whatever the tag says.

## One-time setup

You need the `gcloud` and `gh` CLIs, signed in to accounts that own the Google Cloud project `tunnelwand` and administer the GitHub repository (`gh auth status` shows which account is active).

### 1. Upload the first bundle by hand

The Play API cannot create an app's first release. Skip this if Play Console already lists a bundle for `com.tunnelwand`.

```bash
cd mobile/android/tunnelwand-stream
./gradlew :app:bundleRelease      # signed with ~/.tunnelwand/signing.properties
```

In Play Console: **Testing › Internal testing › Create new release**, accept Play App Signing, upload `app/build/outputs/bundle/release/app-release.aab`, and save. The key that signs this bundle becomes the upload key, so it must be the one you give to GitHub in step 4. Add your testers on the same page.

### 2. Set up Google Cloud

```bash
gcloud auth login
DRY_RUN=1 scripts/setup-play-gcp.sh   # shows what it would do
scripts/setup-play-gcp.sh
```

It enables the Android Publisher, IAM, IAM Credentials and Security Token Service APIs, and creates:

- the service account `play-publisher@tunnelwand.iam.gserviceaccount.com`, with no project roles and no key;
- the workload identity pool `play-release` with the GitHub provider `github-android`, which accepts tokens only from `TunnelWand/tunnelwand` running `android-release.yml`;
- one binding that lets that repository act as the service account (`roles/iam.workloadIdentityUser`).

It prints the two `gh variable set` commands for `GCP_WORKLOAD_IDENTITY_PROVIDER` and `PLAY_SERVICE_ACCOUNT`. Run them.

After renaming the repository, or to release from another one, run the script again with `REPO=owner/name`. The provider is updated; remove the old repository's binding with `gcloud iam service-accounts remove-iam-policy-binding`.

### 3. Give the service account access in Play Console

**Users and permissions › Invite new users**, with the service account's email address. Under **App permissions** add only TunnelWand (`com.tunnelwand`) and tick:

- View app information and download bulk reports (read-only)
- Release apps to testing tracks

Leave every account permission and the production release permission off. A new grant can take a while to apply.

### 4. Add the signing secrets

These read your local signing file and send each value straight to GitHub; nothing is printed.

```bash
repo=TunnelWand/tunnelwand
props=~/.tunnelwand/signing.properties
value() { sed -n "s/^$1[[:space:]]*=[[:space:]]*//p" "$props" | tr -d '\r\n'; }

base64 -w0 "$(value storeFile)" | gh secret set ANDROID_UPLOAD_KEYSTORE_BASE64 --repo $repo
value storePassword | gh secret set ANDROID_KEYSTORE_PASSWORD --repo $repo
value keyAlias      | gh secret set ANDROID_KEY_ALIAS --repo $repo
value keyPassword   | gh secret set ANDROID_KEY_PASSWORD --repo $repo
gh secret list --repo $repo
```

The commands take the text of each line as it is. If a value contains a backslash, set that secret with `gh secret set NAME --repo $repo` and type it at the hidden prompt. If `storeFile` is a relative path, it is relative to `app/`.

### Settings

| Name | Kind | Value |
|---|---|---|
| `ANDROID_UPLOAD_KEYSTORE_BASE64` | secret | upload keystore, base64 |
| `ANDROID_KEYSTORE_PASSWORD` | secret | store password |
| `ANDROID_KEY_ALIAS` | secret | key alias |
| `ANDROID_KEY_PASSWORD` | secret | key password |
| `GCP_WORKLOAD_IDENTITY_PROVIDER` | variable | printed by the setup script |
| `PLAY_SERVICE_ACCOUNT` | variable | printed by the setup script |
| `PLAY_RELEASE_STATUS` | variable, optional | `draft` (default) or `completed` |
| `ANDROID_VERSION_CODE_BASE` | variable, optional | added to the version code, default 0 |

With none of the six required settings, as in a fork, the workflow does nothing. With only some, it fails and names the missing ones.

## Releasing

```bash
git tag android-v1.0.0-1 && git push origin android-v1.0.0-1
```

or **Actions › Android release › Run workflow**, which GitHub offers only once the workflow file is on the default branch.

While the app is a draft in Play Console, the API accepts only `draft` releases: after each run, open the release under Internal testing and roll it out. Once Play accepts it, set `PLAY_RELEASE_STATUS` to `completed`:

```bash
gh variable set PLAY_RELEASE_STATUS --repo TunnelWand/tunnelwand --body completed
```

Re-running an old run gives a lower version code than later runs, which Play may refuse; start a new run instead. Before making the repository public, restrict who can create `android-v*` tags (**Settings › Rules**).
