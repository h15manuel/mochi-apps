pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "MochiPlay"
// Las dependencias van en un solo sentido: app -> motor -> nucleo.
// «diseno» es la base para otras apps: sale de esta (diseno/arma.py) y aquí solo se comprueba que compile.
include(":nucleo", ":motor", ":app", ":diseno")
