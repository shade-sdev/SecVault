import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Files

fun gradleProperty(name: String): String = providers.gradleProperty(name).get()

val composeVersion = gradleProperty("compose.version")

val voyagerVersion = gradleProperty("voyagerVersion")
val exposedVersion = gradleProperty("exposedVersion")
val koinVersion = gradleProperty("koinVersion")
val sqliteVersion = gradleProperty("sqliteVersion")
val flywayVersion = gradleProperty("flywayVersion")
val hikariVersion = gradleProperty("hikariVersion")
val sl4jVersion = gradleProperty("sl4jVersion")
val logbackVersion = gradleProperty("logbackVersion")
val coroutineVersion = gradleProperty("coroutineVersion")
val jacksonVersion = gradleProperty("jacksonVersion")
val oneTimeVersion = gradleProperty("oneTimeVersion")
val toastVersion = gradleProperty("toastVersion")
val richEditorVersion = gradleProperty("richEditorVersion")
val googleApiClient = gradleProperty("googleApiClient")
val googleOAuthClient = gradleProperty("googleOAuthClient")
val googleDriveApi = gradleProperty("googleDriveApi")
val googleAuthLibrary = gradleProperty("googleAuthLibrary")
val apachePoiApi = gradleProperty("apachePoiApi")
val jnaVersion = gradleProperty("jnaVersion")
val bouncyCastleVersion = gradleProperty("bouncyCastleVersion")
val kotpassVersion = gradleProperty("kotpassVersion")
val materialIconsVersion = gradleProperty("materialIconsVersion")
val log4jVersion = gradleProperty("log4jVersion")
val libpam4jVersion = gradleProperty("libpam4jVersion")
val okioVersion = gradleProperty("okioVersion")
val guavaVersion = gradleProperty("guavaVersion")
val junitVersion = gradleProperty("junitVersion")

val applicationName = gradleProperty("applicationName")
val applicationVersion = gradleProperty("applicationVersion")
val outputDir = layout.buildDirectory.dir("compose/binaries/main/app/SecVault")
val updaterResources = layout.buildDirectory.dir("updater-resources")

plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

group = "shade.dev.local"
version = "$applicationVersion-SNAPSHOT"

repositories {
    mavenCentral()
    google()
}

dependencies {
    // One artifact with the native binaries for every desktop OS; packaging drops the ones a build doesn't target.
    implementation("org.jetbrains.compose.desktop:desktop:$composeVersion")
    implementation("org.jetbrains.compose.material3:material3:$composeVersion")
    // The extended icon set stopped at 1.7.3 (its final release); it still works with newer Compose.
    implementation("org.jetbrains.compose.material:material-icons-extended:$materialIconsVersion")

    implementation("cafe.adriel.voyager:voyager-navigator:$voyagerVersion")
    implementation("cafe.adriel.voyager:voyager-transitions:$voyagerVersion")
    implementation("cafe.adriel.voyager:voyager-screenmodel:$voyagerVersion")
    implementation("cafe.adriel.voyager:voyager-koin:$voyagerVersion")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:$coroutineVersion")

    implementation("io.insert-koin:koin-core:$koinVersion")
    implementation("io.insert-koin:koin-compose:$koinVersion")
    implementation("io.insert-koin:koin-logger-slf4j:$koinVersion")

    implementation("org.flywaydb:flyway-core:$flywayVersion")
    implementation("org.xerial:sqlite-jdbc:$sqliteVersion")
    implementation("com.zaxxer:HikariCP:$hikariVersion")

    implementation("org.jetbrains.exposed:exposed-core:$exposedVersion")
    implementation("org.jetbrains.exposed:exposed-dao:$exposedVersion")
    implementation("org.jetbrains.exposed:exposed-jdbc:$exposedVersion")
    implementation("org.jetbrains.exposed:exposed-java-time:$exposedVersion")

    implementation("com.fasterxml.jackson.core:jackson-databind:$jacksonVersion")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin:$jacksonVersion")
    implementation("com.fasterxml.jackson.dataformat:jackson-dataformat-yaml:$jacksonVersion")

    implementation("com.atlassian:onetime:$oneTimeVersion")

    implementation("com.google.api-client:google-api-client:$googleApiClient")
    implementation("com.google.oauth-client:google-oauth-client-jetty:$googleOAuthClient")
    implementation("com.google.apis:google-api-services-drive:$googleDriveApi")
    implementation("com.google.auth:google-auth-library-oauth2-http:$googleAuthLibrary")

    implementation("io.github.dokar3:sonner:$toastVersion")
    implementation("com.mohamedrejeb.richeditor:richeditor-compose:$richEditorVersion")

    implementation("org.apache.poi:poi-ooxml:$apachePoiApi")
    // POI logs through the Log4j API; send that to SLF4J/Logback like the rest of the app. Without a bridge,
    // Log4j prints "could not find a logging provider" on first use. Keep in step with the log4j-api POI brings in.
    runtimeOnly("org.apache.logging.log4j:log4j-to-slf4j:$log4jVersion")

    implementation("org.slf4j:slf4j-api:$sl4jVersion")
    implementation("ch.qos.logback:logback-classic:$logbackVersion")

    implementation("net.java.dev.jna:jna:$jnaVersion")
    implementation("net.java.dev.jna:jna-platform:$jnaVersion")
    // Account sign-in on macOS and Linux (PAM); Windows uses LogonUser through JNA.
    implementation("org.kohsuke:libpam4j:$libpam4jVersion")

    // Argon2id key derivation.
    implementation("org.bouncycastle:bcprov-jdk18on:$bouncyCastleVersion")
    // KeePass (KDBX 3.1/4.x) files, for import/export compatible with KeePassXC.
    implementation("app.keemobile:kotpass:$kotpassVersion")
    implementation("com.squareup.okio:okio:$okioVersion")

    constraints {
        // Guava comes in through the Google API, auth and HTTP libraries. 33.7.2 and older are open to hash
        // flooding in HashBiMap/LinkedHashMultimap (CVE-2026-118042); drop this once they require 33.8.0+ themselves.
        implementation("com.google.guava:guava:$guavaVersion") {
            because("CVE-2026-118042: hash flooding in Guava before 33.8.0")
        }
    }

    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:$junitVersion")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The packaged app runs with the prod profile (jvmArgs below), which reads application-prod.yaml next to the exe.
// `gradlew run` (and IntelliJ's Gradle "run") is a dev run: use the dev profile and dev.db instead.
tasks.withType<JavaExec>().matching { it.name == "run" }.configureEach {
    doFirst {
        jvmArgs = jvmArgs.orEmpty().filterNot { it.startsWith("-Dapp.profile=") } + "-Dapp.profile=dev"
    }
}

// Copies the published Windows updater into the app resources (app/resources/SecVaultUpdater.exe in the packaged
// app). Without a published updater (a dev checkout) the app is packaged without one.
val stageUpdater = tasks.register<Sync>("stageUpdater") {
    from(file("${projectDir.parent}/SecVaultUpdater/SecVaultUpdater/bin/Release/net9.0/win-x64/publish/SecVaultUpdater.exe"))
    into(updaterResources.map { it.dir("windows") })
}
tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(stageUpdater) }

// Puts applicationVersion (gradle.properties) on the classpath as version.properties, read by core.AppVersion,
// so the app shows the version it was built as.
val generateVersionResource = tasks.register("generateVersionResource") {
    val version = applicationVersion
    val outDir = layout.buildDirectory.dir("generated/version")
    inputs.property("version", version)
    outputs.dir(outDir)
    doLast {
        val file = outDir.get().file("version.properties").asFile
        file.parentFile.mkdirs()
        file.writeText("version=$version\n")
    }
}
sourceSets.main { resources.srcDir(generateVersionResource) }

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
            // Only the Java modules SecVault uses, not the whole JDK: a much smaller runtime, so a smaller install
            // and a faster download on every update. From `gradlew suggestRuntimeModules`, plus modules only loaded
            // at run time, which that scan can't see: jdk.crypto.ec (TLS to GitHub and Google), jdk.httpserver
            // (Google sign-in's local callback), jdk.charsets (CSV/Excel in other encodings), jdk.zipfs and
            // jdk.accessibility (screen readers). If a feature fails with NoClassDefFoundError, add its module here.
            modules(
                "java.instrument", "java.management", "java.naming", "java.net.http", "java.prefs",
                "java.security.jgss", "java.sql", "java.xml.crypto", "jdk.unsupported",
                "jdk.crypto.ec", "jdk.httpserver", "jdk.charsets", "jdk.zipfs", "jdk.accessibility",
            )
            // Windows: AppImage is the update zip (a folder zipped by CI) and Exe the installer for new installs.
            // Dmg is built on macOS and Deb on Linux.
            targetFormats(TargetFormat.AppImage, TargetFormat.Exe, TargetFormat.Dmg, TargetFormat.Deb)

            // The updater goes in app/resources (see stageUpdater); SecVault copies it next to SecVault.exe on start.
            appResourcesRootDir.set(updaterResources)

            packageName = applicationName
            packageVersion = applicationVersion

            description = "A secure vault application for managing encrypted data."
            vendor = "Shade Dev"
            copyright = "© 2025 Shade Dev. All rights reserved."

            windows {
                menuGroup = applicationName
                shortcut = true
                // Per-user, in the user's AppData: no admin prompt, and the folder stays writable for the vault
                // database (kept next to SecVault.exe) and for the updater, which replaces the app's files.
                perUserInstall = true
                dirChooser = true
                // Never change: Windows uses it to upgrade the installed copy instead of installing a second one.
                upgradeUuid = "FB9B46F5-779B-4E80-9C7F-DE774E967178"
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

    // Compose puts the updater in app/resources (stageUpdater). Move it next to SecVault.exe, where the installer
    // (packageInstaller packs this folder) must install it and where shortcuts start it. SecVault.zip carries it in
    // app/resources instead (see the "Zip release" CI step), because a running updater can't replace itself.
    val bundledUpdater = outputDir.map { it.file("app/resources/SecVaultUpdater.exe") }
    val rootUpdater = outputDir.map { it.file("SecVaultUpdater.exe") }
    val stagedUpdater = updaterResources.map { it.file("windows/SecVaultUpdater.exe") }
    dependsOn(stageUpdater)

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

        // Copy from the staged updater, not Compose's copy in app/resources: when Compose considers the image up
        // to date it skips that copy, which left an older updater in the image.
        val staged = stagedUpdater.get().asFile
        val root = rootUpdater.get().asFile
        if (staged.isFile) staged.copyTo(root, overwrite = true)
        bundledUpdater.get().asFile.delete()
        if (!root.isFile) {
            throw GradleException("The app image has no updater. Run `dotnet publish -c Release` in SecVaultUpdater/SecVaultUpdater, then build again.")
        }
        root.resolveSibling("SecVaultUpdater.new.exe").delete() // leftover from builds before 0.7.6
        println("Updater: ${root.absolutePath}")
    }
}

// createDistributable, not packageAppImage: both write the same folder, but only createDistributable copies the
// app resources (the updater) into it.
tasks.named("releaseAppImage") {
    dependsOn("createDistributable")
}

// The installer must carry the updater too, or installed copies could never update.
// Compose's own packageExe can only make shortcuts to SecVault.exe, but the installed shortcuts must start
// SecVaultUpdater.exe (it installs updates, then starts SecVault). So the installer is built here with the same
// jpackage, from the release image, plus a main.wxs: the JDK's own template with two shortcuts to the updater added.
tasks.matching { it.name == "packageExe" || it.name == "packageReleaseExe" }.configureEach {
    doFirst { throw GradleException("Use `gradlew packageInstaller`: packageExe's shortcuts would start SecVault.exe instead of the updater.") }
}

tasks.register<Exec>("packageInstaller") {
    group = "production"
    description = "Builds the Windows installer (build/installer/SecVault-<version>.exe) with shortcuts to the updater"
    dependsOn("releaseAppImage", "unzipWix")

    val image = outputDir.map { it.asFile }
    val wixDir = layout.buildDirectory.dir("wix311").map { it.asFile }
    val resourceDir = layout.buildDirectory.dir("installer-resources").map { it.asFile }
    val dest = layout.buildDirectory.dir("installer").map { it.asFile }
    val icon = file("src/main/resources/assets/icon.ico")
    val javaHome = File(System.getProperty("java.home"))
    val version = applicationVersion
    val name = applicationName

    doFirst {
        val updater = File(image.get(), "SecVaultUpdater.exe")
        if (!updater.isFile) throw GradleException("The app image has no SecVaultUpdater.exe next to SecVault.exe.")

        // The template of the jpackage that runs below (it differs between JDK versions).
        val jrt = FileSystems.getFileSystem(URI.create("jrt:/"))
        val template = Files.readString(jrt.getPath("/modules/jdk.jpackage/jdk/jpackage/internal/resources/main.wxs"))
        val iconPath = icon.absolutePath.replace("&", "&amp;")
        val shortcuts = """
    <!-- SecVault: shortcuts start the updater, which installs any update and then starts SecVault. -->
    <DirectoryRef Id="TARGETDIR">
      <Directory Id="DesktopFolder"/>
      <Directory Id="ProgramMenuFolder">
        <Directory Id="SvMenuFolder" Name="$name"/>
      </Directory>
    </DirectoryRef>
    <Icon Id="SvShortcutIcon.ico" SourceFile="$iconPath"/>
    <ComponentGroup Id="SvUpdaterShortcuts">
      <Component Id="SvDesktopShortcut" Directory="DesktopFolder" Guid="{F81771A9-A435-4B55-A5E7-3BAB802401CE}">
        <Shortcut Id="SvDesktopShortcut" Name="$name" Target="[INSTALLDIR]SecVaultUpdater.exe" WorkingDirectory="INSTALLDIR" Icon="SvShortcutIcon.ico"/>
        <RegistryValue Root="HKCU" Key="Software\Shade Dev\$name" Name="DesktopShortcut" Type="integer" Value="1" KeyPath="yes"/>
      </Component>
      <Component Id="SvMenuShortcut" Directory="SvMenuFolder" Guid="{175EA789-BD4E-4804-873F-5F22F0905A34}">
        <Shortcut Id="SvMenuShortcut" Name="$name" Target="[INSTALLDIR]SecVaultUpdater.exe" WorkingDirectory="INSTALLDIR" Icon="SvShortcutIcon.ico"/>
        <RemoveFolder Id="SvRemoveMenuFolder" On="uninstall"/>
        <RegistryValue Root="HKCU" Key="Software\Shade Dev\$name" Name="MenuShortcut" Type="integer" Value="1" KeyPath="yes"/>
      </Component>
    </ComponentGroup>
"""
        val filesRef = "<ComponentGroupRef Id=\"Files\"/>"
        check(filesRef in template && "</Product>" in template) { "Unexpected jpackage main.wxs template; update packageInstaller." }
        val mainWxs = template
            .replace(filesRef, "$filesRef\n      <ComponentGroupRef Id=\"SvUpdaterShortcuts\"/>")
            .replace("</Product>", "$shortcuts  </Product>")
        resourceDir.get().apply { deleteRecursively(); mkdirs() }.resolve("main.wxs").writeText(mainWxs)
        dest.get().apply { deleteRecursively(); mkdirs() }

        environment("PATH", wixDir.get().absolutePath + File.pathSeparator + System.getenv("PATH"))
        commandLine(
            File(javaHome, "bin/jpackage.exe").absolutePath,
            "--type", "exe",
            "--app-image", image.get().absolutePath,
            "--dest", dest.get().absolutePath,
            "--name", name,
            "--app-version", version,
            "--vendor", "Shade Dev",
            "--description", "A secure vault application for managing encrypted data.",
            "--copyright", "© 2025 Shade Dev. All rights reserved.",
            "--icon", icon.absolutePath,
            "--resource-dir", resourceDir.get().absolutePath,
            // Per-user, in the user's AppData: no admin prompt, and the folder stays writable for the vault
            // database (next to SecVault.exe) and for the updater, which replaces the app's files.
            "--win-per-user-install",
            "--win-dir-chooser",
            // Never change: Windows uses it to upgrade the installed copy instead of installing a second one.
            "--win-upgrade-uuid", "FB9B46F5-779B-4E80-9C7F-DE774E967178",
        )
    }
}

// Renders src/main/resources/assets/icon.svg into icon.png, icon.ico and the updater's icon.ico.
tasks.register<JavaExec>("generateIcons") {
    group = "production"
    description = "Renders the app icon SVG into PNG and ICO files"
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("tools.IconGeneratorKt")
    args(
        file("src/main/resources/assets/icon.svg").absolutePath,
        file("src/main/resources/assets/icon.png").absolutePath,
        file("src/main/resources/assets/icon.ico").absolutePath,
        file("${projectDir.parent}/SecVaultUpdater/SecVaultUpdater/Assets/icon.ico").absolutePath,
    )
}
