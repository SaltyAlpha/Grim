@Suppress("PropertyName")
val minecraft_version: String by project

dependencies {
    minecraft("com.mojang:minecraft:$minecraft_version")

    // Cloud beta.17 in :fabric:official requires Minecraft 26.2. Nest beta.16 here
    // so Gradle does not evict it and Fabric can select it on 26.1.2 only.
    include("org.incendo:cloud-fabric:2.0.0-beta.16")
}
