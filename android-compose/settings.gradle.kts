pluginManagement {
    repositories {
        maven { url = uri("localrepo") }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven { url = uri("localrepo") }
        google()
        mavenCentral()
    }
}
rootProject.name = "GlassPoc"
include(":app")
