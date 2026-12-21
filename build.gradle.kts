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
}

dependencies {
    compileOnly(libs.paper.api)

    testImplementation(libs.paper.api)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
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

tasks {
    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release = javaVersion
        options.compilerArgs.addAll(listOf("-Xlint:all,-processing,-classfile", "-Werror"))
    }

    processResources {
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
}

runPaper.folia.registerTask {
    minecraftVersion(libs.versions.folia.server.get())
    runDirectory = layout.projectDirectory.dir("run/folia")
}
