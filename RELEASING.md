# Releasing Philips Tableaux EPD

## 1. Create the GitHub repository

For the first release, create an empty public repository at `aaptho/philips-tableaux-epd`. Leave the GitHub README and license initialization unchecked. From a standalone directory containing the library source, initialize Git and review the files to be published.

```sh
git init -b main
git add .
git diff --cached --stat
git diff --cached
```

The repository should contain the Android library, tests, build wrapper, and documentation. Confirm the client-side AIDL declarations can be redistributed. They describe the subset of Binder calls used by the client. Keep firmware APKs, decompiled vendor files, and credentials outside the public repository and publication.

```sh
git commit -m "Add Philips Tableaux EPD client"
git remote add origin git@github.com:aaptho/philips-tableaux-epd.git
git push -u origin main
```

## 2. Set up the Central namespace and signing

1. Sign in to [Central Portal](https://central.sonatype.com/) with GitHub. Check **Namespaces** for verified ownership of `io.github.aaptho`. If verification is requested, create the temporary public GitHub repository named by the Portal and complete the verification. [Namespace instructions](https://central.sonatype.org/register/namespace/)
2. Generate a publish token under your account menu. The token provides a separate username and password for Gradle. [Token instructions](https://central.sonatype.org/publish/generate-portal-token/)
3. Use a PGP signing key you control. Run `gpg --full-generate-key` if you need a key and `gpg --list-secret-keys --keyid-format long` to find its fingerprint. Publish the public key with `gpg --keyserver keyserver.ubuntu.com --send-keys YOUR_KEY_FINGERPRINT`. [Signing instructions](https://central.sonatype.org/publish/requirements/gpg/)

Start a Bash session from the release checkout. Enter the Portal token and signing details at the prompts so secrets stay out of your shell history and repository.

```bash
read -r -p "Central token username: " ORG_GRADLE_PROJECT_mavenCentralUsername
read -r -s -p "Central token password: " ORG_GRADLE_PROJECT_mavenCentralPassword
printf '\n'
read -r -p "Signing key fingerprint: " TABLEAUX_SIGNING_KEY
ORG_GRADLE_PROJECT_signingInMemoryKey="$(gpg --armor --export-secret-keys "$TABLEAUX_SIGNING_KEY")"
read -r -s -p "Signing key passphrase (Enter if none): " ORG_GRADLE_PROJECT_signingInMemoryKeyPassword
printf '\n'
export ORG_GRADLE_PROJECT_mavenCentralUsername ORG_GRADLE_PROJECT_mavenCentralPassword
export ORG_GRADLE_PROJECT_signingInMemoryKey ORG_GRADLE_PROJECT_signingInMemoryKeyPassword
```

## 3. Validate the release

Use JDK 21 and Android SDK 37.0, then run the checks in the public repository.

```sh
./gradlew testDebugUnitTest lintRelease assembleRelease dokkaGeneratePublicationHtml
verification_repo="$(mktemp -d)"
./gradlew -Dmaven.repo.local="$verification_repo" publishToMavenLocal
ls "$verification_repo/io/github/aaptho/philips-tableaux-epd/0.1.0"
```

Check the POM, AAR, sources JAR, and documentation JAR. In a separate Android project's repository list, temporarily add `maven { url = uri("/path/to/verification_repo") }` using the value of `verification_repo`. Build that project against the dependency in the [README](README.md).

On the target 25BDL4050I, record the firmware version. Bind to the service, send a test image from a path the firmware can read, and confirm the panel updates. Then verify timed shutdown and RTC wake. Repeat this check when changing Binder calls or supported firmware.

## 4. Upload and publish 0.1.0

From the exact public commit you intend to release, run:

```sh
./gradlew --no-daemon publishToMavenCentral
```

Open **Deployments** in the Central Portal, review the validation results, and click **Publish**. When `io.github.aaptho:philips-tableaux-epd:0.1.0` resolves from Maven Central in a clean consumer, tag the same source commit and push the tag.

```sh
git tag -a v0.1.0 -m "Philips Tableaux EPD 0.1.0"
git push origin v0.1.0
```

Exit the Bash session containing the release credentials. Use a new version for each subsequent Central release. [Manual publishing workflow](https://vanniktech.github.io/gradle-maven-publish-plugin/central/#uploading-with-manual-publishing)
