plugins {
    java
    distribution
}

dependencies {
    // Dépendances core minimales
    implementation(project(":org.modelsphere.jack"))
    implementation(project(":org.modelsphere.sms"))
    implementation(project(":org.modelsphere.guide"))
}

// ─────────────────────────────────────────────────────────────
// Tâche : Collecter automatiquement TOUTES les dépendances runtime
// ─────────────────────────────────────────────────────────────
val copyRuntimeLibs by tasks.registering(Copy::class) {
    val distLib = layout.buildDirectory.dir("distribution/OpenModelSphere-3.2/lib")

    // Gradle résout toutes les dépendances transitives automatiquement
    from(configurations.runtimeClasspath)
    into(distLib)
}

// ─────────────────────────────────────────────────────────────
// Tâche : Créer modelsphere.jar (classes uniquement)
// ─────────────────────────────────────────────────────────────
val jarApp by tasks.registering(Jar::class) {
    archiveBaseName.set("modelsphere")
    archiveVersion.set("")
    destinationDirectory.set(layout.buildDirectory.dir("distribution/OpenModelSphere-3.2"))

    from(project(":org.modelsphere.jack").sourceSets.main.get().output)
    from(project(":org.modelsphere.sms").sourceSets.main.get().output)
    from(project(":org.modelsphere.guide").sourceSets.main.get().output)

    manifest {
        attributes(
            "Main-Class" to "org.modelsphere.sms.Application",
            "Built-By" to System.getProperty("user.name"),
            "Version" to "3.2.0"
        )
    }

    dependsOn(
        ":org.modelsphere.jack:build",
        ":org.modelsphere.sms:build",
        ":org.modelsphere.guide:build"
    )
}

// ─────────────────────────────────────────────────────────────
// Tâche : Créer resources.zip
// ─────────────────────────────────────────────────────────────
val zipResources by tasks.registering(Zip::class) {
    archiveFileName.set("resources.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distribution/OpenModelSphere-3.2"))

    from(project(":org.modelsphere.jack").sourceSets.main.get().resources)
    from(project(":org.modelsphere.sms").sourceSets.main.get().resources)
    include("**/*.gif", "**/*.jpg", "**/*.png", "**/*.txt", "**/*.properties", "**/*.dic")
}

// ─────────────────────────────────────────────────────────────
// Tâche : Copier les plugins vers la distribution
// ─────────────────────────────────────────────────────────────
val copyPlugins by tasks.registering(Copy::class) {
    description = "Copie les plugins vers le dossier de distribution"
    group = "distribution"

    val pluginsDir = layout.buildDirectory.dir("distribution/OpenModelSphere-3.2/plugins")
    val ansiForwardProject = project(":org.modelsphere.plugins.ansi_forward")
    val ansiToolkitProject = project(":org.modelsphere.plugins.ansi_forward_toolkit")

    // La tache "dist" de chaque plugin remplit org.modelsphere.sms/plugins/ (dossier genere, non versionne)
    dependsOn(
        rootProject.subprojects
            .filter { ".plugins" in it.name && it.buildFile.exists() || it.name == "repository_functions" }
            .map { "${it.path}:dist" }
    )
    dependsOn(
        ":org.modelsphere.plugins.ansi_forward:jar",
        ":org.modelsphere.plugins.ansi_forward_toolkit:jar"
    )

    // SOURCE : org.modelsphere.sms/plugins/ (contient repository_functions.jar)
    from("${rootProject.projectDir}/org.modelsphere.sms/plugins/") {
        include("*.jar")
        exclude("*.zip", "*.bak", "*.tmp")
    }

    // These legacy XML plugins must be directories containing plugin.xml and lib/plugin.jar.
    from(ansiForwardProject.file("src/plugin.xml")) {
        into("org.modelsphere.plugins.ansi_forward")
    }
    from(ansiForwardProject.file("src")) {
        include("locale*.properties", "license.html")
        into("org.modelsphere.plugins.ansi_forward")
    }
    from(ansiForwardProject.tasks.named<Jar>("jar").flatMap { it.archiveFile }) {
        into("org.modelsphere.plugins.ansi_forward/lib")
        rename { "plugin.jar" }
    }
    from(ansiToolkitProject.file("src/plugin.xml")) {
        into("org.modelsphere.plugins.ansi_forward_toolkit")
    }
    from(ansiToolkitProject.file("src")) {
        include("locale*.properties", "license.html")
        into("org.modelsphere.plugins.ansi_forward_toolkit")
    }
    from(ansiToolkitProject.tasks.named<Jar>("jar").flatMap { it.archiveFile }) {
        into("org.modelsphere.plugins.ansi_forward_toolkit/lib")
        rename { "plugin.jar" }
    }

    into(pluginsDir)

    doLast {
        val jarCount = pluginsDir.get().asFile.listFiles { f -> f.name.endsWith(".jar") }?.size ?: 0
        logger.lifecycle("$jarCount plugin(s) copié(s)")

        // Vérification explicite du fichier critique
        val repoJar = file("${pluginsDir.get().asFile}/repository_functions.jar")
        if (repoJar.exists()) {
            logger.lifecycle("repository_functions.jar présent")
        } else {
            logger.lifecycle("repository_functions.jar MANQUANT")
        }
    }
}

// ─────────────────────────────────────────────────────────────
// Tâche principale : assembler la distribution
// ─────────────────────────────────────────────────────────────
val distRelease by tasks.registering(Zip::class) {
    archiveBaseName.set("OpenModelSphere")
    archiveVersion.set("3.2.0")
    archiveExtension.set("zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))

    from(layout.buildDirectory.dir("distribution/OpenModelSphere-3.2"))

    dependsOn(jarApp, zipResources, copyRuntimeLibs, copyPlugins)

    doLast {
        logger.lifecycle("Distribution créée: ${archiveFile.get().asFile.absolutePath}")
    }
}

tasks.assemble { dependsOn(distRelease) }

tasks.named("clean") {
    doLast { delete(layout.buildDirectory) }
}

tasks.register<JavaExec>("run") {
    description = "Lance OpenModelSphere en mode développement"
    group = "application"

    mainClass.set("org.modelsphere.sms.Application")

    // Working directory = dossier de distribution (comme Ant)
    workingDir = layout.buildDirectory.dir("distribution/OpenModelSphere-3.2").get().asFile

    // Classpath de base (sans les plugins : chargés dynamiquement via pluginpath)
    classpath = files(
        project(":org.modelsphere.jack").sourceSets.main.get().output,
        project(":org.modelsphere.sms").sourceSets.main.get().output,
        project(":org.modelsphere.guide").sourceSets.main.get().output,
        project(":org.modelsphere.jack").sourceSets.main.get().resources,
        project(":org.modelsphere.sms").sourceSets.main.get().resources,
        project(":org.modelsphere.guide").sourceSets.main.get().resources,
        configurations.runtimeClasspath
    )

    // JVM arguments
    jvmArgs = listOf(
        "-ms32m",
        "-mx1024m",
        "-ss16m",
        "-Dfile.encoding=UTF-8",
        "-Dsun.jnu.encoding=Cp1252",
        "-Dpluginpath=plugins",  // Chemin relatif : l'app résout ./plugins

        // Flags Java 11+ pour la réflexion (requis pour charger des plugins dynamiquement)
        "--add-opens=java.base/java.lang=ALL-UNNAMED",
        "--add-opens=java.base/java.lang.reflect=ALL-UNNAMED",
        "--add-opens=java.base/java.io=ALL-UNNAMED",
        "--add-opens=java.base/java.util=ALL-UNNAMED",
        "--add-opens=java.base/java.util.jar=ALL-UNNAMED",
        "--add-opens=java.desktop/java.awt=ALL-UNNAMED",
        "--add-opens=java.desktop/javax.swing=ALL-UNNAMED",
        "--add-exports=java.desktop/sun.awt.shell=ALL-UNNAMED"
    )

    // Dépendances de build
    dependsOn(
        copyTargets,   // fichiers .typ
        copyPlugins,   // plugins JAR (depuis OMS_binaries)
        copyRuntimeLibs, //dépendances
        ":org.modelsphere.jack:build",
        ":org.modelsphere.sms:build",
        ":org.modelsphere.guide:build"
    )
}

// ─────────────────────────────────────────────────────────────
// Tâche : Copier les fichiers .typ (équivalent de copyTargetFiles dans Ant)
// ─────────────────────────────────────────────────────────────
val copyTargets by tasks.registering(Sync::class) {
    description = "Copie les fichiers .typ vers le dossier de distribution"
    group = "distribution"

    // Source : privilégier OMS_binaries (plus complet) sinon org.modelsphere.sms
    val sourceTargets = file("${rootProject.projectDir}/OMS_binaries/targets")
        .takeIf { it.exists() }
        ?: file("${rootProject.projectDir}/org.modelsphere.sms/targets")

    from(sourceTargets)
    into(layout.buildDirectory.dir("distribution/OpenModelSphere-3.2/targets"))
    include("*.typ")
}

// ─────────────────────────────────────────────────────────────
// Intégrer copyTargets dans le flux de build
// ─────────────────────────────────────────────────────────────
tasks.named("jarApp") {
    dependsOn(copyTargets)
}

// ─────────────────────────────────────────────────────────────
// Tests de l'application complete (tache uiTest)
// Demande un ecran, reel ou virtuel (Xvfb) : ne fait pas partie de "check"
// ─────────────────────────────────────────────────────────────
val uiTestSources = sourceSets.create("uiTest") {
    java.setSrcDirs(listOf("uiTest"))
}
configurations[uiTestSources.implementationConfigurationName].extendsFrom(configurations.testImplementation.get(), configurations.implementation.get())
configurations[uiTestSources.runtimeOnlyConfigurationName].extendsFrom(configurations.testRuntimeOnly.get())

// Copie de travail : l'application ecrit dans son dossier de demarrage
val prepareUiTest by tasks.registering(Sync::class) {
    dependsOn(copyPlugins, copyTargets)
    from(layout.buildDirectory.dir("distribution/OpenModelSphere-3.2/plugins")) { into("plugins") }
    from(layout.buildDirectory.dir("distribution/OpenModelSphere-3.2/targets")) { into("targets") }
    from("examples") { into("examples") }
    into(layout.buildDirectory.dir("uiTest/app"))
}

tasks.register<Test>("uiTest") {
    description = "Demarre l'application et teste les plugins, les modeles d'exemple et les diagrammes"
    group = "verification"
    dependsOn(prepareUiTest)
    testClassesDirs = uiTestSources.output.classesDirs
    classpath = uiTestSources.runtimeClasspath
    useJUnitPlatform()

    val app = layout.buildDirectory.dir("uiTest/app").get().asFile
    val home = layout.buildDirectory.dir("uiTest/home").get().asFile
    workingDir = app
    maxHeapSize = "1g"
    systemProperty("user.home", home)
    systemProperty("user.language", "en")
    systemProperty("user.country", "US")
    jvmArgs(
        "-Xss16m",
        "--add-opens=java.base/java.lang=ALL-UNNAMED",
        "--add-opens=java.base/java.lang.reflect=ALL-UNNAMED",
        "--add-opens=java.base/java.io=ALL-UNNAMED",
        "--add-opens=java.base/java.util=ALL-UNNAMED",
        "--add-opens=java.base/java.util.jar=ALL-UNNAMED",
        "--add-opens=java.desktop/java.awt=ALL-UNNAMED",
        "--add-opens=java.desktop/javax.swing=ALL-UNNAMED",
        "--add-exports=java.desktop/sun.awt.shell=ALL-UNNAMED"
    )
    outputs.upToDateWhen { false }
    doFirst {
        home.deleteRecursively()
        home.mkdirs()
    }
}
