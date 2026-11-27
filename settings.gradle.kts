pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "eudero-gano-app"
include(":app", ":map-lib", ":health-connect")
project(":health-connect").projectDir = file("external/dongnam/android/health-connect")
