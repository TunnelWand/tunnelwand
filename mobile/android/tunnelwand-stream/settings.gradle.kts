pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "TunnelWand"

include(":app")
include(":app-files")

// Core modules
include(":core:designsystem")
include(":core:network")
include(":core:database")
include(":core:model")
include(":core:common")
include(":core:data")
include(":core:domain")
include(":core:datastore")
include(":core:ui")

// Feature modules
include(":feature:onboarding")
include(":feature:auth")
include(":feature:connection")
include(":feature:files")
include(":feature:player")
include(":feature:audio")
include(":feature:home")
include(":feature:settings")
include(":feature:downloads")
include(":feature:watchtogether")
include(":feature:chat")
include(":feature:clips")
include(":feature:notifications")
include(":feature:auditlog")
include(":feature:scan")
include(":feature:documents")
