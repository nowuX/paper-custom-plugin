plugins {
    java
    id("io.papermc.paperweight.userdev") version "2.0.0-beta.24"
    id("xyz.jpenilla.run-paper") version "3.2.0"
}

group = "dev.customplugin"
version = "0.3.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.opencollab.dev/main/")
}

dependencies {
    // Server internals are only used by PremiumGate.
    paperweight.paperDevBundle("26.3.build.278-stable")
    compileOnly("net.luckperms:api:5.5")
    compileOnly("org.geysermc.floodgate:api:2.2.4-SNAPSHOT") { isTransitive = false }

    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

tasks.processResources {
    val pluginVersion = project.version.toString()
    inputs.property("version", pluginVersion)
    filesMatching("plugin.yml") { expand("version" to pluginVersion) }
}

tasks.test {
    useJUnitPlatform()
}

// Local test server in run/, with this plugin loaded on top of whatever is in run/plugins.
tasks.runServer {
    minecraftVersion("26.3")
    jvmArgs("-Xmx3G")
}
