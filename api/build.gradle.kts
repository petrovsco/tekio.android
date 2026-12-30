// The typed client, generated at build time from the API's own description, so
// the app can never call a route the API does not have. Plus the sign-in and
// the body map's figure. No Android in here. Both files in `spec/` are
// tekio.api's, at the commit `tekio.apiCommit` names; scripts/api-spec.sh
// moves them together.
import groovy.json.JsonOutput
import groovy.json.JsonSlurper

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.openapi.generator)
}

val spec = layout.projectDirectory.dir("spec")
val generated = layout.buildDirectory.dir("generated/openapi")
val sharedDir: File = layout.buildDirectory.dir("generated/shared").get().asFile

// The generator reads `"type": ["object", "null"]` as an object that is always
// there, so a view with nothing planned would not decode. The same thing said
// as `anyOf: [object, null]` it reads right.
val nullableObjects by tasks.registering {
    val from = spec.file("openapi.json").asFile
    val to = layout.buildDirectory.file("spec/openapi.json").get().asFile
    inputs.file(from)
    outputs.file(to)
    doLast {
        fun said(node: Any?): Any? = when (node) {
            is List<*> -> node.map(::said)
            is Map<*, *> -> {
                val it = node.mapValues { (_, v) -> said(v) }
                val type = it["type"] as? List<*>
                if (type == null || "null" !in type || type.none { t -> t == "object" || t == "array" }) it
                else mapOf(
                    "anyOf" to listOf(it - "description" + ("type" to type.first { t -> t != "null" }), mapOf("type" to "null")),
                ) + it.filterKeys { k -> k == "description" }
            }
            else -> node
        }
        to.parentFile.mkdirs()
        to.writeText(JsonOutput.toJson(said(JsonSlurper().parse(from))))
    }
}

openApiGenerate {
    generatorName.set("kotlin")
    inputSpec.set(layout.buildDirectory.file("spec/openapi.json").get().asFile.path)
    outputDir.set(generated.get().asFile.path)
    packageName.set("fyi.tekio.client")
    configOptions.set(
        mapOf(
            "library" to "jvm-okhttp4",
            "serializationLibrary" to "kotlinx_serialization",
            "omitGradleWrapper" to "true",
            "enumPropertyNaming" to "UPPERCASE",
        ),
    )
    // The API's numbers are measurements and counts, never money: plain doubles.
    typeMappings.set(mapOf("number" to "kotlin.Double", "decimal" to "kotlin.Double"))
    generateApiTests.set(false)
    generateModelTests.set(false)
    generateApiDocumentation.set(false)
    generateModelDocumentation.set(false)
}

// The body map every client draws (RFC 0096).
val copyBodyMap by tasks.registering(Copy::class) {
    from(spec.file("bodyMap.json"))
    into(sharedDir.resolve("fyi/tekio"))
}

sourceSets {
    main {
        kotlin.srcDir(generated.map { it.dir("src/main/kotlin") })
        resources.srcDir(sharedDir)
    }
}

// The views the tests and the test build's sample data draw.
sourceSets { test { resources.srcDir(rootDir.resolve("fixtures")) } }

tasks.openApiGenerate { dependsOn(nullableObjects) }
tasks.named("compileKotlin") { dependsOn(tasks.openApiGenerate) }
tasks.named("processResources") { dependsOn(copyBodyMap) }

// Bytecode the app's Java 17 target can take, whatever JDK runs the build.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        // Nothing newer than Java 17's library, which a newer JDK would let by.
        freeCompilerArgs.add("-Xjdk-release=17")
    }
}

dependencies {
    api(libs.okhttp)
    api(libs.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
}
