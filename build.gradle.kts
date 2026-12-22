import xyz.jpenilla.runpaper.task.RunServer

plugins {
    java
    checkstyle
    alias(libs.plugins.spotless)
    alias(libs.plugins.run.paper)
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/") {
        name = "papermc"
    }
    maven("https://repo.codemc.io/repository/maven-releases/") {
        name = "codemc"
        content { includeGroup("com.github.retrooper") }
    }
}

// Checks that only exist to test the core. Only the test servers load this plugin.
val testPlugin: SourceSet = sourceSets.create("testPlugin")

dependencies {
    compileOnly(libs.paper.api)
    compileOnly(libs.packetevents)

    "testPluginCompileOnly"(sourceSets.main.get().output)
    "testPluginCompileOnly"(libs.paper.api)
    "testPluginCompileOnly"(libs.packetevents)

    testImplementation(testPlugin.output)
    testImplementation(libs.paper.api)
    testImplementation(libs.packetevents)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testRuntimeOnly(libs.netty.handler)
}

val javaVersion = libs.versions.java.get().toInt()

java {
    toolchain.languageVersion = JavaLanguageVersion.of(javaVersion)
}

checkstyle {
    toolVersion = libs.versions.checkstyle.get()
    maxWarnings = 0
}

spotless {
    java {
        palantirJavaFormat(libs.versions.palantir.java.format.get())
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
    format("misc") {
        target("*.gradle.kts", "gradle/*.toml", "*.md", ".github/**/*.yml", "src/**/*.yml", "config/**/*.xml")
        trimTrailingWhitespace()
        endWithNewline()
    }
}

val testPluginJar = tasks.register<Jar>("testPluginJar") {
    description = "Builds the plugin with the test checks."
    group = "build"
    archiveBaseName = "VerdictTest"
    destinationDirectory = layout.buildDirectory.dir("test-plugin")
    from(testPlugin.output)
}

tasks {
    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release = javaVersion
        options.compilerArgs.addAll(listOf("-Xlint:all,-processing,-classfile", "-Werror"))
    }

    withType<ProcessResources>().configureEach {
        val properties = mapOf("version" to project.version.toString())
        inputs.properties(properties)
        filesMatching("plugin.yml") {
            expand(properties)
        }
    }

    test {
        useJUnitPlatform()
    }

    runServer {
        minecraftVersion(libs.versions.paper.server.get())
        runDirectory = layout.projectDirectory.dir("run/paper")
    }

    withType<RunServer>().configureEach {
        downloadPlugins {
            modrinth("packetevents", libs.versions.packetevents.modrinth.get())
        }
        pluginJars(testPluginJar)
    }
}

runPaper.folia.registerTask {
    minecraftVersion(libs.versions.folia.server.get())
    runDirectory = layout.projectDirectory.dir("run/folia")
}
