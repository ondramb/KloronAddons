import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("net.fabricmc.fabric-loom")
    kotlin("jvm")
}

group = property("maven_group") as String
version = property("mod_version") as String
base { archivesName.set(property("mod_name") as String) }

repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/")
    // REI's API only (not shipped): keeps REI's item list off our panels and their buttons
    maven("https://maven.shedaniel.me/")
}

dependencies {
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")
    implementation("net.fabricmc:fabric-language-kotlin:${property("fabric_kotlin_version")}")
    compileOnly("me.shedaniel:RoughlyEnoughItems-api-fabric:26.3.824") { isTransitive = false }
    compileOnly("me.shedaniel.cloth:basic-math:0.6.1")
}

loom {
    accessWidenerPath.set(file("src/main/resources/kloronaddons.accesswidener"))
    runs.named("server") { generateRunConfig.set(false) }
    runs.named("client") {
        // offline test client: fakes "on SkyBlock" and checks every mixin at start-up
        vmArgs("-Dkloron.dev=true", "-Dkloron.audit=true")
    }
}

tasks {
    processResources {
        val props = mapOf(
            "version" to project.version,
            "minecraft_version" to project.property("minecraft_version"),
            "loader_version" to project.property("loader_version"),
            "fabric_kotlin_version" to project.property("fabric_kotlin_version"),
        )
        inputs.properties(props)
        filesMatching("fabric.mod.json") { expand(props) }
    }
    withType<JavaCompile>().configureEach {
        options.release.set(25)
        options.encoding = "UTF-8"
    }
    withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_25) }
    }
}

java {
    toolchain { languageVersion.set(JavaLanguageVersion.of(25)) }
}
