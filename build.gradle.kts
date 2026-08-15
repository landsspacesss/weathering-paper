plugins {
    java
}

group = "dev.servercontent.weathering"
version = "0.1.0"
description = "weathering 生态引擎 → Purpur 插件移植（植物扩散先行）"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.2.build.112-stable")
    testImplementation("io.papermc.paper:paper-api:26.2.build.112-stable")
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

tasks.test {
    useJUnitPlatform()
}

tasks.jar {
    archiveFileName.set("weathering-paper.jar")
}

tasks.register<Copy>("copyToServer") {
    group = "minecraft"
    description = "复制 jar 到 D:\\purpur-dev\\run\\plugins"
    from(tasks.jar)
    into("D:/purpur-dev/run/plugins")
}

tasks.register("buildAndDeploy") {
    group = "minecraft"
    description = "build + copyToServer"
    dependsOn("copyToServer")
}
