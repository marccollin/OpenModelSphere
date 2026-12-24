plugins {
    java
    `java-library`
}

allprojects {
    group = "org.modelsphere"
    version = "3.2.0"

    repositories {
        mavenCentral()
        flatDir {
            dirs(rootProject.file("lib"), rootProject.file("OMS_binaries"))
        }
    }

    //CONFIGURATION ENCODING
    tasks.withType<JavaCompile> {
        options.encoding = "UTF-8"
        options.release = 21
        //options.encoding = "ISO-8859-1"
        options.compilerArgs.add("-Xlint:unchecked")
    }

    tasks.withType<Javadoc> {
        options.encoding = "UTF-8"
        //options.encoding = "ISO-8859-1"
    }
}

subprojects {
    apply(plugin = "java")

    java {
        toolchain {
            languageVersion = JavaLanguageVersion.of(21)
        }
    }

    tasks.named("clean") {
        doLast {
            delete(file("bin"), file("build"))
        }
    }

    // Tests: each module can have a "test" folder next to "src"
    sourceSets.named("test") {
        java.setSrcDirs(listOf("test"))
    }

    dependencies {
        "testImplementation"(platform(rootProject.libs.junit.bom))
        "testImplementation"(rootProject.libs.junit.jupiter)
        "testRuntimeOnly"(rootProject.libs.junit.launcher)
    }

    tasks.named<Test>("test") {
        useJUnitPlatform()
        maxHeapSize = "1g"
        jvmArgs("-Xss16m", "-Djava.awt.headless=true", "-Duser.language=en", "-Duser.country=US")

        // The application writes files in user.dir and user.home: keep them out of the project
        val sandbox = layout.buildDirectory.dir("test-sandbox").get().asFile
        workingDir = sandbox
        systemProperty("user.home", sandbox)
        doFirst {
            sandbox.deleteRecursively()
            sandbox.mkdirs()
        }
    }
}

// Fails when a source file contains U+FFFD (the character left by a bad encoding conversion)
val checkSourceEncoding by tasks.registering {
    description = "Checks that source files are valid UTF-8 without damaged characters"
    group = "verification"

    val sources = fileTree(rootDir) {
        include("**/*.java", "**/*.kts")
        exclude("**/build/**", "**/lib/**", ".gradle/**")
    }
    inputs.files(sources).withPathSensitivity(PathSensitivity.RELATIVE)
    val root = rootDir

    doLast {
        val problems = mutableListOf<String>()
        sources.forEach { file ->
            // Invalid UTF-8 bytes are also decoded as U+FFFD
            file.readText(Charsets.UTF_8).lineSequence().forEachIndexed { index, line ->
                if ('\uFFFD' in line) problems += "${file.relativeTo(root)}:${index + 1}: ${line.trim()}"
            }
        }
        if (problems.isNotEmpty())
            throw GradleException("Damaged characters found:\n" + problems.joinToString("\n"))
    }
}

tasks.named("check") { dependsOn(checkSourceEncoding) }