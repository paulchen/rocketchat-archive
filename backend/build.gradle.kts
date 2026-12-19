import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import java.nio.file.Files

val ktorVersion = "3.6.0"
val log4jVersion = "2.26.1"
val jacksonVersion = "2.22.3"
val kotlinVersion = "2.4.21"

plugins {
    kotlin("jvm") version "2.4.21"
    application
    id("org.openapi.generator") version "7.28.0"
    id("io.github.ben-manes.versions") version "0.66.0"
}

tasks.named<com.github.benmanes.gradle.versions.updates.DependencyUpdatesTask>("dependencyUpdates").configure {
    gradleReleaseChannel = "current"
}

tasks.withType<com.github.benmanes.gradle.versions.updates.DependencyUpdatesTask> {
    rejectVersionIf {
        candidate.version.lowercase().contains("alpha") ||
                candidate.version.lowercase().contains("beta") ||
                candidate.version.lowercase().contains("rc")
    }
}

group = "at.rueckgr.rocketchat"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
}

val botSpec = layout.projectDirectory.file("src/main/openapi/bot-api.yaml")
val botStubs = layout.buildDirectory.dir("generated/openapi/bot")

openApiValidate {
    inputSpec.set(botSpec.asFile.absolutePath)
}

openApiGenerate {
    generatorName.set("kotlin-server")
    library.set("ktor")
    typeMappings.put("string+date-time", "java.time.OffsetDateTime")
    inputSpec.set(botSpec.asFile.absolutePath)
    outputDir.set(botStubs)
    packageName.set("at.rueckgr.rocketchat.archive.bot.generated")
    configOptions.set(mapOf("delegatePattern" to "true", "featureResources" to "false"))
    cleanupOutput.set(true)
}

kotlin.sourceSets.main {
    kotlin.srcDir(botStubs.map { it.dir("src/main/kotlin") })
}

tasks.openApiGenerate { dependsOn(tasks.openApiValidate) }
tasks.compileKotlin { dependsOn(tasks.openApiGenerate) }

sourceSets {
    main {
        resources {
            srcDirs("build/generated/resources")
        }
    }
}

dependencies {
    implementation("com.fasterxml.jackson.core:jackson-databind:$jacksonVersion")
    compileOnly("io.ktor:ktor-server-auth:$ktorVersion")
    implementation("io.ktor:ktor-server-status-pages:$ktorVersion")
    implementation("io.ktor:ktor-server-netty:$ktorVersion")
    implementation("io.ktor:ktor-server-content-negotiation:$ktorVersion")
    implementation("io.ktor:ktor-serialization-gson:$ktorVersion")
    implementation("io.ktor:ktor-serialization-jackson:$ktorVersion")
    implementation("io.ktor:ktor-client-cio:$ktorVersion")
    implementation("io.ktor:ktor-client-auth:$ktorVersion")
    implementation("org.apache.logging.log4j:log4j-api:$log4jVersion")
    implementation("org.apache.logging.log4j:log4j-core:$log4jVersion")
    implementation("org.slf4j:slf4j-api:2.0.20")
    implementation("org.apache.logging.log4j:log4j-slf4j2-impl:$log4jVersion")
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310:$jacksonVersion")
    implementation("org.apache.commons:commons-lang3:3.21.0")
    implementation("org.apache.commons:commons-text:1.15.0")
    implementation("org.mongodb:mongodb-driver-kotlin-sync:5.13.0")

    testImplementation("org.jetbrains.kotlin:kotlin-test:$kotlinVersion")
}

tasks.test {
    useTestNG()
}

tasks.withType<KotlinCompile> {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_25
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}
application {
    mainClass.set("at.rueckgr.rocketchat.archive.MainKt")
    applicationDefaultJvmArgs = listOf(
        "--add-opens", "java.base/jdk.internal.misc=ALL-UNNAMED",
        "--add-opens", "java.base/java.nio=ALL-UNNAMED",
        "-Dio.netty.tryReflectionSetAccessible=true",
        "-agentlib:jdwp=transport=dt_socket,server=y,address=*:5005,suspend=n",
    )
}

distributions {
    main {
        version = "latest"
    }
}

tasks.register("createVersionFile") {
    doLast {
        val file = file("build/generated/resources/git-revision")
        Files.createDirectories(file.parentFile.toPath())
        Files.deleteIfExists(file.toPath())

        file.appendText(String.format("revision = %s\n", runGit("git", "rev-parse", "--short", "HEAD")))
        file.appendText(String.format("commitMessage = %s\n", runGit("git", "log", "-1", "--pretty=%B")))
    }
}

fun runGit(vararg args: String) =
    project
        .providers.exec {
            commandLine(*args)
        }
        .standardOutput.asText.get()
        .split("\n")[0].trim()

tasks.processResources {
    dependsOn("createVersionFile")
}
