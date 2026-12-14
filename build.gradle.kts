plugins {
	java
	id("org.springframework.boot") version "4.1.0"
	id("io.spring.dependency-management") version "1.1.7"
	id("org.springdoc.openapi-gradle-plugin") version "1.9.0"
}

group = "com.shuttlematch"
version = "0.0.1-SNAPSHOT"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(21)
	}
}

repositories {
	mavenCentral()
}

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-actuator")
	implementation("org.springframework.boot:spring-boot-starter-data-jpa")
	implementation("org.springframework.boot:spring-boot-starter-flyway")
	implementation("org.springframework.boot:spring-boot-starter-validation")
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.0.3")
	// パスワードのハッシュ化(BCrypt)のみ利用。フルの Security は Cognito 導入時に追加する。
	implementation("org.springframework.security:spring-security-crypto")
	implementation("org.flywaydb:flyway-database-postgresql")
	compileOnly("org.projectlombok:lombok")
	runtimeOnly("org.postgresql:postgresql")
	annotationProcessor("org.projectlombok:lombok")
	annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")
	testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
	testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
	testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")
	testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.springframework.boot:spring-boot-testcontainers")
	testImplementation("org.testcontainers:testcontainers-junit-jupiter")
	testImplementation("org.testcontainers:testcontainers-postgresql")
	testCompileOnly("org.projectlombok:lombok")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
	testAnnotationProcessor("org.projectlombok:lombok")
}

tasks.withType<Test> {
	useJUnitPlatform()
}

// 試合表生成の有界網羅検証(.claude/skills/verify-matching-fairness/SKILL.md)。
// 数千構成を回すので通常の test からは外し、`./gradlew verifyMatching` で走らせる。
tasks.named<Test>("test") {
	useJUnitPlatform { excludeTags("verification") }
}

tasks.register<Test>("verifyMatching") {
	description = "MatchingDomainService の約束を小さな構成すべてで確かめる"
	group = "verification"
	testClassesDirs = sourceSets["test"].output.classesDirs
	classpath = sourceSets["test"].runtimeClasspath
	useJUnitPlatform { includeTags("verification") }
	systemProperty("verify.seeds", providers.gradleProperty("verify.seeds").getOrElse("3"))
	systemProperty("verify.showKnown", providers.gradleProperty("verify.showKnown").getOrElse("false"))
	outputs.upToDateWhen { false }
	testLogging {
		showStandardStreams = true
		exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
	}
}

// `./gradlew generateOpenApiDocs` でアプリを一時起動し OpenAPI 定義を出力する。
// 生成先: build/openapi.yaml (VSCode の OpenAPI 拡張で開く想定)
// 実行時は PostgreSQL が起動している必要がある。
openApi {
	apiDocsUrl.set("http://localhost:8080/v3/api-docs.yaml")
	outputDir.set(layout.buildDirectory)
	outputFileName.set("openapi.yaml")
}
