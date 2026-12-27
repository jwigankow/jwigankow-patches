extension {
    name = "extensions/sync.mpe"
}

android {
    namespace = "dev.jwigankow.patches.extension"
}

dependencies {
    compileOnly(project(":extensions:extension:stub"))
}
