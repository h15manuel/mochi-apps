pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "MochiPlay"
// Las dependencias van en un solo sentido: app -> motor -> nucleo.
include(":nucleo", ":motor", ":app")
