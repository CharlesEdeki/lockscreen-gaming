pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "lockscreen-gaming"
include(":app", ":core:engine", ":feature:lockscreen")
// One module per game.
include(":games:stack", ":games:hop", ":games:dash", ":games:starfighter", ":games:circuit", ":games:tally", ":games:putt", ":games:snake", ":games:bricks", ":games:dodge")
