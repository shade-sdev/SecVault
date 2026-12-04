import org.jetbrains.compose.desktop.application.dsl.TargetFormat

val voyagerVersion: String by project
val exposedVersion: String by project
val koinVersion: String by project
val sqliteVersion: String by project
val flywayVersion: String by project
val hikariVersion: String by project
val sl4jVersion: String by project
val logbackVersion: String by project
val coroutineVersion: String by project
val jacksonVersion: String by project
val oneTimeVersion: String by project
val toastVersion: String by project
val richEditorVersion: String by project
val googleApiClient: String by project
val googleOAuthClient: String by project
val googleDriveApi: String by project
val googleAuthLibrary: String by project
val apachePoiApi: String by project
val jnaVersion: String by project
val bouncyCastleVersion: String by project
val kotpassVersion: String by project

val applicationName: String by project
val applicationVersion: String by project
val outputDir = layout.buildDirectory.dir("compose/binaries/main/app/SecVault")

plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

group = "shade.dev.local"
version = "0.6.1-SNAPSHOT"

repositories {
    mavenCentral()
    maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
    google()
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.materialIconsExtended)
    implementation(compose.material3)

    implementation("cafe.adriel.voyager:voyager-navigator:$voyagerVersion")
    implementation("cafe.adriel.voyager:voyager-transitions:$voyagerVersion")
    implementation("cafe.adriel.voyager:voyager-screenmodel:$voyagerVersion")
    implementation("cafe.adriel.voyager", "voyager-koin", voyagerVersion)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:$coroutineVersion")

    implementation("io.insert-koin:koin-core:$koinVersion")
    implementation("io.insert-koin:koin-compose:$koinVersion")
    implementation("io.insert-koin:koin-logger-slf4j:$koinVersion")

    implementation("org.flywaydb", "flyway-core", flywayVersion)
    implementation("org.xerial", "sqlite-jdbc", sqliteVersion)
    implementation("com.zaxxer", "HikariCP", hikariVersion)

    implementation("org.jetbrains.exposed", "exposed-core", exposedVersion)
    implementation("org.jetbrains.exposed", "exposed-dao", exposedVersion)
    implementation("org.jetbrains.exposed", "exposed-jdbc", exposedVersion)
    implementation("org.jetbrains.exposed", "exposed-java-time", exposedVersion)

    implementation("com.fasterxml.jackson.core", "jackson-databind", jacksonVersion)
    implementation("com.fasterxml.jackson.module", "jackson-module-kotlin", jacksonVersion)
    implementation("com.fasterxml.jackson.dataformat", "jackson-dataformat-yaml", jacksonVersion)

    implementation("com.atlassian", "onetime", oneTimeVersion)

    implementation("com.google.api-client", "google-api-client", googleApiClient)
    implementation("com.google.oauth-client", "google-oauth-client-jetty", googleOAuthClient)
    implementation("com.google.apis", "google-api-services-drive", googleDriveApi)
    implementation("com.google.auth", "google-auth-library-oauth2-http", googleAuthLibrary)

    implementation("io.github.dokar3", "sonner", toastVersion)
    implementation("com.mohamedrejeb.richeditor", "richeditor-compose", richEditorVersion)

    implementation("org.apache.poi", "poi-ooxml", apachePoiApi)

    implementation("org.slf4j", "slf4j-api", sl4jVersion)
    implementation("ch.qos.logback", "logback-classic", logbackVersion)

    implementation("net.java.dev.jna", "jna", jnaVersion)
    implementation("net.java.dev.jna", "jna-platform", jnaVersion)
    // Account sign-in on macOS and Linux (PAM); Windows uses LogonUser through JNA.
    implementation("org.kohsuke", "libpam4j", "1.11")

    // Argon2id key derivation.
    implementation("org.bouncycastle", "bcprov-jdk18on", bouncyCastleVersion)
    // KeePass (KDBX 3.1/4.x) files, for import/export compatible with KeePassXC.
    implementation("app.keemobile", "kotpass", kotpassVersion)
    implementation("com.squareup.okio", "okio", "3.9.0")

    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter", "junit-jupiter", "5.10.2")
    testRuntimeOnly("org.junit.platform", "junit-platform-launcher")
}

// The packaged app runs with the prod profile (jvmArgs below), which reads application-prod.yaml next to the exe.
// `gradlew run` (and IntelliJ's Gradle "run") is a dev run: use the dev profile and dev.db instead.
tasks.withType<JavaExec>().matching { it.name == "run" }.configureEach {
    doFirst {
        jvmArgs = jvmArgs.orEmpty().filterNot { it.startsWith("-Dapp.profile=") } + "-Dapp.profile=dev"
    }
}

tasks.test {
    useJUnitPlatform()
    // Keep tests away from the real ~/.secvault folder.
    val testHome = layout.buildDirectory.dir("test-home").get().asFile
    systemProperty("user.home", testHome.absolutePath)
    systemProperty("LOG_LEVEL", "WARN")
    doFirst { testHome.mkdirs() }
}

compose.desktop {
    application {
        mainClass = "MainKt"
        jvmArgs += listOf("-Dapp.profile=prod")

        nativeDistributions {
            includeAllModules = true
            // AppImage is the Windows release (a folder zipped by CI). Dmg is built on macOS and Deb on Linux.
            targetFormats(TargetFormat.AppImage, TargetFormat.Dmg, TargetFormat.Deb)

            packageName = applicationName
            packageVersion = applicationVersion

            description = "A secure vault application for managing encrypted data."
            vendor = "Shade Dev"
            copyright = "© 2025 Shade Dev. All rights reserved."

            windows {
                menuGroup = applicationName
                shortcut = true
                perUserInstall = false
                iconFile.set(project.file("src/main/resources/assets/icon.ico"))
            }

            macOS {
                dockName = applicationName
                bundleID = "dev.shade.secvault"
                // macOS bundle versions can't start with 0, so 0.6.1 is stamped as 1.6.1 inside the .app only.
                val (major, rest) = applicationVersion.split(".", limit = 2).let { it[0].toInt() to it.getOrElse(1) { "0" } }
                packageVersion = if (major == 0) "1.$rest" else applicationVersion
            }

            linux {
                packageName = applicationName.lowercase()
                menuGroup = "Utility"
                shortcut = true
                iconFile.set(project.file("src/main/resources/assets/icon.png"))
            }
        }
    }
}

tasks.register("releaseAppImage") {
    group = "production"
    description = "Prepares binaries for release"

    val jsonFile = outputDir.map { it.file("app.json") }

    val yamlFile = outputDir.map { it.file("application-prod.yaml") }
    val resourceFile = project.file("src/main/resources/application-prod.yaml")

    val exeSource = file("${projectDir.parent}/SecVaultUpdater/SecVaultUpdater/bin/Release/net9.0/win-x64/publish/SecVaultUpdater.exe")
    // Shipped under a staging name: an installed updater can't overwrite its own running .exe, so SecVault
    // swaps this file into place as SecVaultUpdater.exe on its next start (see core.UpdaterBootstrap).
    val exeDestination = outputDir.map { it.file("SecVaultUpdater.new.exe") }

    doLast {
        jsonFile.get().asFile.parentFile.mkdirs()
        jsonFile.get().asFile.writeText(
            """
            {
                "name": "$applicationName",
                "version": "$applicationVersion"
            }
        """.trimIndent()
        )
        println("Generated app.json: ${jsonFile.get().asFile.absolutePath}")

        if (resourceFile.exists()) {
            yamlFile.get().asFile.writeText(resourceFile.readText())
            println("Copied application-prod.yaml: ${yamlFile.get().asFile.absolutePath}")
        } else {
            println("Warning: application-prod.yaml not found at ${resourceFile.absolutePath}")
        }

        if (!exeSource.exists()) {
            throw GradleException("SecVaultUpdater.exe not found at ${exeSource.absolutePath}. Run `dotnet publish -c Release` in SecVaultUpdater/SecVaultUpdater first.")
        }
        exeSource.copyTo(exeDestination.get().asFile, overwrite = true)
        // Never ship the live name: an older updater would fail trying to overwrite itself mid-install.
        exeDestination.get().asFile.resolveSibling("SecVaultUpdater.exe").delete()
        println("Copied updater as ${exeDestination.get().asFile.absolutePath}")

    }
}

tasks.named("releaseAppImage") {
    dependsOn(tasks.matching { it.name.startsWith("packageAppImage") })
}