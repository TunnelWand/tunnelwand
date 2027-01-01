// The dependency rule of the hexagon, enforced. `./gradlew checkArchitecture`
// (also part of every module's testDebugUnitTest and check) fails when a module
// depends on something further out than itself.

val inside = setOf(":core:domain", ":core:model", ":core:common")
val outboundAdapters = setOf(":core:data", ":core:network", ":core:database", ":core:datastore")
val sharedUi = setOf(":core:ui", ":core:designsystem")
val appModules = setOf(":app", ":app-files")

/** The project modules [path] may depend on; null means anything (composition roots). */
fun allowedFor(path: String): Set<String>? = when {
    path in appModules -> null
    path in inside -> inside
    path.startsWith(":feature:") -> inside + sharedUi
    path in sharedUi -> inside + sharedUi
    path in outboundAdapters -> inside + outboundAdapters
    else -> emptySet()
}

// Libraries that would drag a platform or a transport inside the hexagon.
val frameworkGroups = listOf("androidx.", "com.android", "com.squareup.", "com.google.", "io.coil-kt")

gradle.projectsEvaluated {
    val violations = mutableListOf<String>()
    rootProject.subprojects.filter { it.buildFile.exists() }.forEach { module ->
        val allowed = allowedFor(module.path)
        val shipped = module.configurations.filter {
            // Production scopes only; tests may reach further.
            it.name.matches(Regex("(debug|release)?([Aa]pi|[Ii]mplementation|[Cc]ompileOnly|[Rr]untimeOnly)"))
        }
        shipped.flatMap { it.dependencies }.forEach { dependency ->
            if (dependency is ProjectDependency) {
                val target = dependency.path
                if (allowed != null && target != module.path && target !in allowed) {
                    violations += "${module.path} must not depend on $target"
                }
            } else if (module.path in inside) {
                val group = dependency.group.orEmpty()
                if (frameworkGroups.any { group.startsWith(it) }) {
                    violations += "${module.path} must stay framework free, but uses $group:${dependency.name}"
                }
            }
        }
        if (module.path in inside && module.plugins.hasPlugin("com.android.library")) {
            violations += "${module.path} must be a pure Kotlin module, not an Android library"
        }
    }

    val report = violations.distinct().sorted()
    val check = rootProject.tasks.register("checkArchitecture") {
        group = "verification"
        description = "Fails when a module breaks the hexagonal dependency rule."
        doLast {
            if (report.isNotEmpty()) {
                throw GradleException("Architecture violations:\n" + report.joinToString("\n") { "  - $it" })
            }
        }
    }
    rootProject.subprojects.forEach { module ->
        module.tasks.matching { it.name == "testDebugUnitTest" || it.name == "check" }
            .configureEach { dependsOn(check) }
    }
}
