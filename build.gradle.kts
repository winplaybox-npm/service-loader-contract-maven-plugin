plugins {
    `java-library`
    `maven-publish`
    signing
}

description = "One-sentence description of the package."

val stagingRepo = layout.buildDirectory.dir("staging-deploy")

dependencies {
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
}


extensions.configure<JavaPluginExtension> {
    withSourcesJar()
    withJavadocJar()
}
tasks.withType<JavaCompile>().configureEach {
    options.release = 17
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}
tasks.withType<Javadoc>().configureEach {
    (options as StandardJavadocDocletOptions).addStringOption("Xdoclint:all,-missing", "-quiet")
}
tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
tasks.withType<Jar>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

extensions.configure<PublishingExtension> {
    publications.create<MavenPublication>("maven") {
        from(components["java"])
        pom {
            name = project.name
            description = provider { project.description }
            url = "https://github.com/winplaybox-npm/my-package"
            licenses {
                license {
                    name = "MIT"
                    url = "https://opensource.org/license/mit"
                }
            }
            developers {
                developer {
                    id = "winplaybox"
                    name = "Winplaybox"
                    url = "https://github.com/winplaybox-npm"
                }
            }
            scm {
                url = "https://github.com/winplaybox-npm/my-package"
                connection = "scm:git:https://github.com/winplaybox-npm/my-package.git"
                developerConnection = "scm:git:ssh://git@github.com/winplaybox-npm/my-package.git"
            }
        }
    }
    repositories {
        maven {
            name = "staging"
            url = uri(stagingRepo)
        }
    }
}
extensions.configure<SigningExtension> {
    val key = providers.environmentVariable("SIGNING_KEY").orNull
    if (key != null) {
        useInMemoryPgpKeys(key, providers.environmentVariable("SIGNING_PASSWORD").orNull)
        sign(extensions.getByType<PublishingExtension>().publications)
    }
}
