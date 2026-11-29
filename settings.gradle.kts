pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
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

rootProject.name = "shiyin"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":app")

include(":core:model")
include(":core:common")
include(":core:testing")
include(":core:database")
include(":core:network")
include(":core:datastore")
include(":core:data")
include(":core:media")
include(":core:designsystem")

include(":feature:library")
include(":feature:search")
include(":feature:profile")
include(":feature:player")
include(":feature:about")
include(":feature:auth")

// 可独立运行的 Ktor 服务端（不含 Android 依赖）
include(":server")
