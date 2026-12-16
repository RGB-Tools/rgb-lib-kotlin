# RGB Lib Kotlin bindings

This project builds an Android library, `rgb-lib-android`, for the [rgb-lib]
Rust library, which is included as a git submodule. The bindings are created by
the [rgb-lib-uniffi] project, which is located inside the rgb-lib submodule.

## Usage

To use the Kotlin library add the following to your project gradle dependencies:

```groovy
repositories {
    mavenCentral()
}

dependencies {
    implementation 'org.rgbtools:rgb-lib-android:<version>'
}
```

## Contributing

Clone the project, including submodules:

```bash
git clone git@github.com:rgb-tools-devs/rgb-lib-kotlin.git --recurse-submodules
```

When fetching updates, remember to update the submodule as well:

```bash
git submodule update --init
```

### Build

#### In docker

Build the docker image (if your user or group IDs are not `1000`, adjust the
environment variables `MYUID` and `MYGID` in the `compose.yaml` file
accordingly):

```bash
docker compose run --build --rm builder
```

Other gradle tasks can be run by passing them as arguments, e.g. to also
compile the library and the test APK:

```bash
docker compose run --rm builder :android:assembleRelease :android:assembleDebugAndroidTest
```

Notes:

- image build takes a long time and uses a lot of disk space
- the local directory will be mounted into the container at runtime
- the `gradle_cache` local directory will be mounted into the container to
  cache gradle downloads

#### Local

Setup the following environment variables:

- `ANDROID_SDK_ROOT` (e.g. `export ANDROID_SDK_ROOT=$HOME/Android/Sdk`)
- `ANDROID_NDK_ROOT` (`export ANDROID_NDK_ROOT=$ANDROID_SDK_ROOT/ndk/25.<NDK_VERSION>`)

Note: NDK version 25.2.x can be installed via android studio (SDK Manager) or
command-line tools (sdkmanager).

The Rust toolchain, with the required Android targets, is defined in the
`rust-toolchain.toml` file, which is also used by the docker build and CI.
Install it with:

```bash
rustup toolchain install
```

Build the Android library:

```bash
./gradlew :android:buildAndroidLib
```

### Test

The `SmokeTest` class contains a smoke test for the bindings, which exercises
the API with operations requiring no external service (indexer, proxy, ...).
Its purpose is to catch an rgb-lib update breaking the bindings: a native
library that doesn't load, a changed or removed API, a broken type or error
conversion. Anything requiring a regtest environment is covered by the rgb-lib
test suite instead.

Since the bindings need the Android runtime, the test runs on a device or
emulator. With one connected (`adb devices` lists it), run:

```bash
./gradlew :android:connectedDebugAndroidTest
```

If the library has been built in docker, the test can also be run from the host
on an already running emulator, without a local JDK:

```bash
# the debug signing key is regenerated on each docker run, so a previously
# installed test APK needs to be removed first
adb uninstall org.rgbtools.test
adb install android/build/outputs/apk/androidTest/debug/android-debug-androidTest.apk
adb shell am instrument -w org.rgbtools.test/androidx.test.runner.AndroidJUnitRunner
```

The test is run in CI on each push and pull request, on two API levels, by the
`Build` workflow.

### Page alignment

Check the build library page alignment:

```bash
for LIB in $(find rgb-lib/bindings/uniffi/target/ -wholename '*release/librgblibuniffi.so'); do ls -l "$LIB"; readelf -l "$LIB" |grep -A1 LOAD; done
```

The last column of each LOAD row is the alignment:
- 0x1000 => pages align to 4KB
- 0x4000 => pages align to 16KB

### Publish

Make sure you have OpenJDK 21 available. Running `java --version` should return
`openjdk 21.0.10` or a newer 21.x version. If this is not the case, you can
download [OpenJDK 21], unpack it to a directory of your choice (e.g.
`$HOME/jdk`) and then set the following environment variables accordingly:

- `JAVA_HOME` (e.g. `export JAVA_HOME=$HOME/jdk/jdk-21.0.2`)
- `PATH` (`export PATH=$JAVA_HOME/bin:$PATH`)

Setup the following android environment variables:

- `ANDROID_SDK_ROOT` (e.g. `export ANDROID_SDK_ROOT="$HOME/Android/Sdk"`)
- `ANDROID_HOME` (`export ANDROID_HOME="$ANDROID_SDK_ROOT"`)
- `ANDROID_NDK_ROOT` (`export ANDROID_NDK_ROOT=$ANDROID_SDK_ROOT/ndk/25.2.<NDK_VERSION>`)

Publishing doesn't build the native libraries and the bindings file, but
packages the ones produced by the last `:android:buildAndroidLib` run (see the
[Build](#build) section), so run it first. The publishing tasks fail if the
native libraries are missing or have not been built with the Rust version
defined in the `rust-toolchain.toml` file.

#### To local Maven repository

Publish the library to your local Maven repository:

```bash
./gradlew :android:publishToMavenLocal
```

#### To Maven Central repository (project maintainers only)

Create a `~/.jreleaser/config.yml` file with the publishing and signing information:

```yaml
JRELEASER_GITHUB_OWNER: RGB-Tools
JRELEASER_GITHUB_NAME: rgb-lib-kotlin
JRELEASER_GITHUB_TOKEN: fake-token-not-used

JRELEASER_MAVENCENTRAL_USERNAME: "<your-publisher-portal-username>"
JRELEASER_MAVENCENTRAL_PASSWORD: "<your-publisher-portal-password>"
```

Test your configuration by running:
```shell
./gradlew jreleaserConfig
```

Build the artifacts by running:
```shell
./gradlew :android:publish
```

Set your GPG password to the apprpriate environment variable by running:
```shell
read -rsp "GPG password: " JRELEASER_GPG_PASSPHRASE
```

Test the publishing by running:
```shell
./gradlew jreleaserDeploy --dryrun -Pjreleaser.gpg.keyName="<your_key_id>" -Pjreleaser.gpg.passphrase="$JRELEASER_GPG_PASSPHRASE"
```

Publish by running:
```shell
./gradlew jreleaserDeploy -Pjreleaser.gpg.keyName="<your_key_id>" -Pjreleaser.gpg.passphrase="$JRELEASER_GPG_PASSPHRASE"
```

The publishing process tries to wait for the deployment to become available
(`Attempt 1 of 101`). It is safe to stop the command at this point, as no other
operation is done by the command after this and it just waits for the
deployment to be complete. The successful publishing of the pacakge can be
checked on [maven].

[rgb-lib]: https://github.com/RGB-Tools/rgb-lib
[rgb-lib-uniffi]: https://github.com/RGB-Tools/rgb-lib/tree/master/bindings/uniffi
[OpenJDK 21]: (https://jdk.java.net/archive/)
[maven]: https://repo1.maven.org/maven2/org/rgbtools/rgb-lib-android/
