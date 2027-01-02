import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    java
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spotless)
    alias(libs.plugins.jooq.codegen)
}

group = "com.checkout"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17)
    }
}

dependencies {
    implementation(platform(SpringBootPlugin.BOM_COORDINATES))
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-restclient")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-jooq")
    runtimeOnly("io.micrometer:micrometer-registry-prometheus")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")
    implementation(libs.springdoc.ui)
    implementation(libs.java.uuid.generator)
    jooqCodegen(libs.jooq.meta.extensions)

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation(libs.archunit)
    testImplementation(libs.wiremock)
    testImplementation(platform(libs.cucumber.bom))
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("io.cucumber:cucumber-java")
    testImplementation("io.cucumber:cucumber-spring")
    testImplementation("org.junit.platform:junit-platform-suite")
    testRuntimeOnly("io.cucumber:cucumber-junit-platform-engine")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// Spring Boot would choose a jOOQ that needs Java 21.
configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jooq") useVersion(libs.versions.jooq.get())
    }
}

// Generates a class for each table from the migrations, so no database is needed to build.
jooq {
    configuration {
        generator {
            database {
                name = "org.jooq.meta.extensions.ddl.DDLDatabase"
                properties {
                    property {
                        key = "scripts"
                        value = "src/main/resources/db/migration/*.sql"
                    }
                    property {
                        key = "sort"
                        value = "flyway"
                    }
                    property {
                        key = "defaultNameCase"
                        value = "lower"
                    }
                }
            }
            target {
                packageName = "com.checkout.payment.gateway.infrastructure.jooq"
            }
        }
    }
}

sourceSets.main {
    java.srcDir(tasks.named("jooqCodegen"))
}

spotless {
    java {
        targetExclude("build/**")
        googleJavaFormat(libs.versions.google.java.format.get())
        removeUnusedImports()
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // The tests need no database of yours, whatever application.properties says.
    environment("PERSISTENCE_STORE", "in-memory")
}

tasks.bootRun {
    // For the dashboard. The console shows the same lines.
    environment("LOGGING_FILE_NAME", "logs/gateway.log")
}
