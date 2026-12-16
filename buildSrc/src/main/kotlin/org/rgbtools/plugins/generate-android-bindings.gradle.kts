package org.rgbtools.plugins

import org.gradle.api.publish.maven.tasks.AbstractPublishToMaven
import org.gradle.kotlin.dsl.register

val llvmArchPath = when (operatingSystem) {
    OS.MAC   -> "darwin-x86_64"
    OS.LINUX -> "linux-x86_64"
    OS.OTHER -> throw Error("Cannot build Android library from current architecture")
}

val androidPath = "${project.projectDir}/../android"
val rgbLibUniffiPath = "${project.projectDir}/../rgb-lib/bindings/uniffi"
val uniffiConfigPath = "${project.projectDir}/../uniffi-config.toml"
val rustToolchainPath = "${project.projectDir}/../rust-toolchain.toml"

val jniLibsDir = "$androidPath/src/main/jniLibs/"

val androidNdkRoot = System.getenv("ANDROID_NDK_ROOT")

val cargoBuildCommonArgs: MutableList<String> = mutableListOf("build", "--release", "--target")

// clean up the previously built native libs, so that stale ones don't end up
// in the library if the current build doesn't produce all of them
val prepareBuild by tasks.register<Delete>("prepareBuild") {
    delete(jniLibsDir)
}

// arm64-v8a is the most popular hardware architecture for Android
val buildAndroidAarch64Binary by tasks.register<Exec>("buildAndroidAarch64Binary") {

    workingDir(rgbLibUniffiPath)
    val cargoArgs = cargoBuildCommonArgs + mutableListOf("aarch64-linux-android")

    executable("cargo")
    args(cargoArgs)

    // if ANDROID_NDK_ROOT is not set then set it to github actions default
    if (System.getenv("ANDROID_NDK_ROOT") == null) {
        environment(
            Pair("ANDROID_NDK_ROOT", "${System.getenv("ANDROID_SDK_ROOT")}/ndk-bundle")
        )
    }

    environment(
        // add build toolchain to PATH
        Pair("PATH", "${System.getenv("PATH")}:${System.getenv("ANDROID_NDK_ROOT")}/toolchains/llvm/prebuilt/$llvmArchPath/bin"),

        Pair("CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER", "aarch64-linux-android21-clang"),
        Pair("CC", "aarch64-linux-android21-clang"),
        Pair("AR_aarch64_linux_android", "llvm-ar"),
        Pair("RANLIB_aarch64_linux_android", "llvm-ranlib"),

        // support 16KB pages
        Pair("RUSTFLAGS", "-C link-arg=-Wl,-z,max-page-size=16384"),
    )

    doLast {
        println("Native library for rgb-lib-android on aarch64 built successfully")
    }
}

// the x86_64 version of the library is mostly used by emulators
val buildAndroidX86_64Binary by tasks.register<Exec>("buildAndroidX86_64Binary") {

    workingDir(rgbLibUniffiPath)
    val cargoArgs = cargoBuildCommonArgs + mutableListOf("x86_64-linux-android")

    executable("cargo")
    args(cargoArgs)

    // if ANDROID_NDK_ROOT is not set then set it to github actions default
    if (System.getenv("ANDROID_NDK_ROOT") == null) {
        environment(
            Pair("ANDROID_NDK_ROOT", "${System.getenv("ANDROID_SDK_ROOT")}/ndk-bundle")
        )
    }

    environment(
        // add build toolchain to PATH
        Pair("PATH", "${System.getenv("PATH")}:${System.getenv("ANDROID_NDK_ROOT")}/toolchains/llvm/prebuilt/$llvmArchPath/bin"),

        Pair("CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER", "x86_64-linux-android21-clang"),
        Pair("CC", "x86_64-linux-android21-clang"),
        Pair("AR_x86_64_linux_android", "llvm-ar"),
        Pair("RANLIB_x86_64_linux_android", "llvm-ranlib"),

        // support 16KB pages
        Pair("RUSTFLAGS", "-C link-arg=-Wl,-z,max-page-size=16384"),
    )

    doLast {
        println("Native library for rgb-lib-android on x86_64 built successfully")
    }
}

// move the native libs build by cargo from rgb-lib/bindings/uniffi/target/<architecture>/release/
// to their place in the rgb-lib-android library
// the task only copies the available binaries built using the buildAndroid<architecture>Binary tasks
val moveNativeAndroidLibs by tasks.register<Copy>("moveNativeAndroidLibs") {
    dependsOn(prepareBuild)

    into(jniLibsDir)

    into("arm64-v8a") {
        from("$rgbLibUniffiPath/target/aarch64-linux-android/release/librgblibuniffi.so")
        from("$androidNdkRoot/sources/cxx-stl/llvm-libc++/libs/arm64-v8a/libc++_shared.so")
    }

    into("x86_64") {
        from("$rgbLibUniffiPath/target/x86_64-linux-android/release/librgblibuniffi.so")
        from("$androidNdkRoot/sources/cxx-stl/llvm-libc++/libs/x86_64/libc++_shared.so")
    }

    doLast {
        println("Native binaries for Android moved to ./android/src/main/jniLibs/")
    }
}

// generate the bindings using the rgb-lib-uniffi-bindgen tool located in the rgb-lib submodule
val generateAndroidBindings by tasks.register<Exec>("generateAndroidBindings") {
    dependsOn(moveNativeAndroidLibs)

    workingDir(rgbLibUniffiPath)
    executable("cargo")
    args("run", "--bin", "rgb-lib-uniffi-bindgen", "generate", "src/rgb-lib.udl",
        "--language", "kotlin", "--out-dir", "$androidPath/src/main/kotlin",
        "--config", uniffiConfigPath)

    doLast {
        println("Android bindings file successfully created")
    }
}

// create an aggregate task which will run the required tasks to build the Android libs in order
// the task will also appear in the printout of the ./gradlew tasks task with group and description
tasks.register("buildAndroidLib") {
    group = "RgbTools"
    description = "Aggregate task to build Android library"

    dependsOn(
        prepareBuild,
        buildAndroidAarch64Binary,
        buildAndroidX86_64Binary,
        moveNativeAndroidLibs,
        generateAndroidBindings
    )
}

// return the rustc versions found in the given native lib, which rustc records
// in its .comment section as "rustc version <version> (<commit> <date>)"
fun rustcVersions(lib: File): Set<String> {
    val bytes = lib.readBytes()
    val marker = "rustc version ".toByteArray(Charsets.US_ASCII)
    val versions = mutableSetOf<String>()
    var i = 0
    search@ while (i <= bytes.size - marker.size) {
        for (j in marker.indices) {
            if (bytes[i + j] != marker[j]) {
                i++
                continue@search
            }
        }
        val start = i + marker.size
        var end = start
        while (end < bytes.size && bytes[end] != ' '.code.toByte() && bytes[end] != 0.toByte()) end++
        versions += String(bytes, start, end - start, Charsets.US_ASCII)
        i = end
    }
    return versions
}

// publishing doesn't build the native libs, it packages the ones built last:
// check they exist and have been built with the rust-toolchain.toml version
val checkNativeAndroidLibs by tasks.register("checkNativeAndroidLibs") {
    group = "RgbTools"
    description = "Check the native libs have been built with the expected Rust version"

    val toolchainFile = file(rustToolchainPath)
    val nativeLibs = listOf("arm64-v8a", "x86_64").map { file("$jniLibsDir$it/librgblibuniffi.so") }

    doLast {
        val channel = Regex("""^\s*channel\s*=\s*"([^"]+)"""", RegexOption.MULTILINE)
            .find(toolchainFile.readText())?.groupValues?.get(1)
            ?: throw GradleException("Toolchain channel not found in $toolchainFile")
        nativeLibs.forEach { lib ->
            if (!lib.exists()) {
                throw GradleException("Native lib $lib not found, run the buildAndroidLib task")
            }
            val versions = rustcVersions(lib)
            if (versions != setOf(channel)) {
                val found = versions.joinToString().ifEmpty { "unknown" }
                throw GradleException(
                    "Native lib $lib built with rustc $found instead of $channel " +
                        "(from rust-toolchain.toml), run the buildAndroidLib task"
                )
            }
        }
        println("Native libs built with rustc $channel")
    }
}

tasks.withType<AbstractPublishToMaven>().configureEach {
    dependsOn(checkNativeAndroidLibs)
}
