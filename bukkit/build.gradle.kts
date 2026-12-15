import net.minecrell.pluginyml.bukkit.BukkitPluginDescription.Permission
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import versioning.BuildConfig
import java.util.jar.JarFile

plugins {
    `maven-publish`
    grim.`base-conventions`
    grim.`shadow-conventions`
    id("de.eldoria.plugin-yml.bukkit") version "0.8.0"
    id("xyz.jpenilla.run-paper") version "3.0.0-beta.1"
}

repositories {
    val localOverride = if (BuildConfig.mavenLocalOverride) mavenLocal() else null

    // Exclusive Repositories (One HTTP request per dep)
    exclusive("https://repo.papermc.io/repository/maven-public/", { name = "papermc" }) {
        includeGroup("io.papermc.paper")
        includeGroup("net.md-5")
    }

    exclusive("https://libraries.minecraft.net", { mavenContent { releasesOnly() } }) {
        includeModule("com.mojang", "brigadier")
    }

    exclusive("https://repo.extendedclip.com/content/repositories/placeholderapi/") {
        includeGroup("me.clip")
    }

    val grimPublicReleases = maven("https://maven.grim.ac/public/releases") {
        mavenContent { releasesOnly() }
    }
    val grimPublicSnapshots = maven("https://maven.grim.ac/public/snapshots") {
        mavenContent { snapshotsOnly() }
    }
    val grimLegacySnapshots = maven("https://repo.grim.ac/snapshots")
    exclusiveContent {
        forRepositories(*listOfNotNull(localOverride, grimPublicReleases, grimPublicSnapshots, grimLegacySnapshots).toTypedArray())
        filter {
            includeGroup("ac.grim.grimac")
            includeGroup("com.github.retrooper")
        }
    }

    exclusive("https://nexus.scarsz.me/content/repositories/releases", { mavenContent { releasesOnly() } }) {
        includeGroup("github.scarsz")
    }

    mavenCentral()
}


// PacketEvents' installable plugin supplies these Adventure modules. The Maven
// Spigot artifact is thin, so read the matching libraries rather than its jar.
val liteAdventureProvider by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}

val liteAdventureProviderClasses by lazy {
    liteAdventureProvider.files.flatMapTo(mutableSetOf<String>()) { file ->
        JarFile(file).use { jar ->
            jar.entries().asSequence()
                .map { it.name }
                .filter { name ->
                    name.endsWith(".class") &&
                        // PacketEvents relocates its serializer classes, including API interfaces.
                        !name.startsWith("net/kyori/adventure/text/serializer/") &&
                        (name.startsWith("net/kyori/adventure/") || name.startsWith("net/kyori/examination/"))
                }
                .toList()
        }
    }
}

dependencies {
    if (!BuildConfig.shadePE) {
        val catalog = project.extensions.getByType<VersionCatalogsExtension>().named("libs")
        val adventureVersion = catalog.findVersion("adventure").get().requiredVersion
        for (module in listOf("adventure-api", "adventure-key", "adventure-nbt")) {
            add(liteAdventureProvider.name, "net.kyori:$module:$adventureVersion")
        }
    }

    compileOnly(libs.paper.api)
    compileOnly(libs.placeholderapi)
    compileOnly(libs.luckperms)

    if (BuildConfig.shadePE) {
        implementation(libs.packetevents.spigot)
    } else {
        compileOnly(libs.packetevents.spigot)
    }
    implementation(libs.cloud.paper)
    implementation(libs.adventure.platform.bukkit)
    implementation(libs.grim.bukkit.internal)

    implementation(project(":common"))
    shadow(project(":common"))
}

bukkit {
    name = "GrimAC"
    author = "GrimAC"
    main = "ac.grim.grimac.platform.bukkit.GrimACBukkitLoaderPlugin"
    website = "https://grim.ac/"
    apiVersion = "1.13"
    foliaSupported = true

    if (!BuildConfig.shadePE) {
        depend = listOf("packetevents")
    }

    softDepend = listOf(
        "ProtocolLib",
        "ProtocolSupport",
        "Essentials",
        "ViaVersion",
        "ViaBackwards",
        "ViaRewind",
        "Geyser-Spigot",
        "floodgate",
        "FastLogin",
        "PlaceholderAPI",
        "LuckPerms",
        // Driver holder mods — softdepend so each backend's driver class
        // resolves through the linked classloader.
        "sqlite-jdbc",
        "mysql-jdbc",
        "postgresql-jdbc",
        "mongodb-driver",
        "jedis",
    )

    permissions {
        register("grim.alerts") {
            description = "Receive alerts for violations"
            default = Permission.Default.OP
        }

        register("grim.alerts.enable-on-join") {
            description = "Enable alerts on join"
            default = Permission.Default.OP
        }

        register("grim.performance") {
            description = "Check performance metrics"
            default = Permission.Default.OP
        }

        register("grim.profile") {
            description = "Check user profile"
            default = Permission.Default.OP
        }

        register("grim.brand") {
            description = "Show client brands on join"
            default = Permission.Default.OP
        }

        register("grim.brand.enable-on-join") {
            description = "Enable showing client brands on join"
            default = Permission.Default.OP
        }

        register("grim.sendalert") {
            description = "Send cheater alert"
            default = Permission.Default.OP
        }

        register("grim.nosetback") {
            description = "Disable setback"
            default = Permission.Default.FALSE
        }

        register("grim.nomodifypacket") {
            description = "Disable modifying packets"
            default = Permission.Default.FALSE
        }

        register("grim.disabled") {
            description = "Disable Grim checks while keeping player state tracked"
            default = Permission.Default.FALSE
        }

        register("grim.exempt") {
            description = "Exempt from all checks"
            default = Permission.Default.FALSE
        }

        register("grim.verbose") {
            description = "Receive verbose alerts for violations"
            default = Permission.Default.OP
        }

        register("grim.verbose.enable-on-join") {
            description =
                "Enable verbose alerts on join"
            default = Permission.Default.FALSE
        }

        register("grim.list") {
            description =
                "Shows lists of specific data"
            default = Permission.Default.FALSE
        }

    }
}

publishing.publications.create<MavenPublication>("maven") {
    artifact(tasks["shadowJar"])
}

tasks {
    // 1.8.8 - 1.16.5   = Java 8
    // 1.17             = Java 16
    // 1.18 - 1.20.4    = Java 17
    // 1.20.5 - 1.21.11 = Java 21
    // 26.1+            = Java 25
    val version = "26.2"
    val javaVersion = JavaLanguageVersion.of(25)

    val jvmArgsExternal = listOf(
        "-Dcom.mojang.eula.agree=true",
        "-Dpaper.explicit-flush=true",
        "-DPaper.IgnoreJavaVersion=true"
    )

    runServer {
        minecraftVersion(version)
        runDirectory = projectDir.resolve("run/$version")

        val javaToolchains = project.extensions.getByType<JavaToolchainService>()
        javaLauncher = javaToolchains.launcherFor {
            vendor = JvmVendorSpec.JETBRAINS
            languageVersion = javaVersion
        }

        jvmArgs = jvmArgsExternal
    }

    shadowJar {
        exclude("META-INF/services/javax.annotation.processing.Processor")

        // Public API classes may be used only by other plugins.
        minimize {
            exclude(dependency("ac.grim.grimac:GrimAPI:.*"))
        }

        if (!BuildConfig.shadePE) {
            // Keep one identity for Component, Key, NBT and their examination
            // types. Grim still packages its own MiniMessage and serializers.
            inputs.files(liteAdventureProvider)
                .withPropertyName("liteAdventureProvider")
                .withNormalizer(ClasspathNormalizer::class)
            exclude { it.path in liteAdventureProviderClasses }
        }

        manifest {
            attributes["paperweight-mappings-namespace"] = "mojang"
        }
    }
}

// A compile or unit test cannot catch services that Shadow removes from the final plugin.
val verifyShadedServices by tasks.registering {
    group = "verification"
    description = "Check that the packaged plugin contains the providers it advertises."
    val pluginJar = tasks.shadowJar.flatMap { it.archiveFile }
    inputs.file(pluginJar)
    doLast {
        JarFile(pluginJar.get().asFile).use { jar ->
            val descriptors = jar.entries().asSequence()
                .filter { !it.isDirectory && it.name.startsWith("META-INF/services/") }
            for (descriptor in descriptors) {
                jar.getInputStream(descriptor).bufferedReader().useLines { lines ->
                    for (line in lines) {
                        val provider = line.substringBefore('#').trim()
                        if (provider.isEmpty()) continue
                        check(jar.getJarEntry(provider.replace('.', '/') + ".class") != null) {
                            "${descriptor.name} names a missing provider: $provider"
                        }
                    }
                }
            }
        }
    }
}


// Other plugins link against API classes even if Grim does not call them itself.
val verifyPackagedApi by tasks.registering {
    group = "verification"
    description = "Check that the Bukkit JAR retains its resolved public API classes."
    val apiArtifacts = configurations.runtimeClasspath.map { configuration ->
        configuration.incoming.artifactView {
            componentFilter { component ->
                component is ModuleComponentIdentifier &&
                    component.group == "ac.grim.grimac" && component.module == "GrimAPI"
            }
        }.files
    }
    val pluginJar = tasks.shadowJar.flatMap { it.archiveFile }
    inputs.files(apiArtifacts).withPropertyName("grimApi").withNormalizer(ClasspathNormalizer::class)
    inputs.file(pluginJar)
    doLast {
        val api = apiArtifacts.get().singleFile
        val required = JarFile(api).use { reference ->
            reference.entries().asSequence().map { it.name }
                .filter { it.startsWith("ac/grim/grimac/api/") && it.endsWith(".class") }
                .toList()
        }
        check(required.isNotEmpty()) { "Resolved GrimAPI JAR contains no public API classes" }
        JarFile(pluginJar.get().asFile).use { plugin ->
            val missing = required.filter { plugin.getJarEntry(it) == null }
            check(missing.isEmpty()) { "Bukkit JAR is missing GrimAPI classes:\n" + missing.joinToString("\n") }
        }
    }
}

tasks.check {
    dependsOn(verifyShadedServices, verifyPackagedApi)
}
