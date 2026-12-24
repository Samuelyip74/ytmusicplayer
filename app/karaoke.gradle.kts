import java.security.MessageDigest

val bundle = layout.buildDirectory.dir("karaoke")
val prepareKaraoke by tasks.registering {
    outputs.dir(bundle)
    inputs.file("karaoke.gradle.kts")
    doLast {
        val root = bundle.get().asFile.apply { mkdirs() }
        val assets = root.resolve("assets/karaoke").apply { mkdirs() }
        val releases = "https://github.com/k2-fsa/sherpa-onnx/releases/download/"
        fun fetch(url: String, name: String, hash: String): File {
            val file = root.resolve(name)
            val digest = MessageDigest.getInstance("SHA-256")
            file.parentFile.mkdirs()
            java.net.URL(url).openStream().use { input ->
                file.outputStream().use { java.security.DigestInputStream(input, digest).copyTo(it) }
            }
            check(digest.digest().joinToString("") { "%02x".format(it) } == hash) { "Invalid $name" }
            return file
        }
        fetch(releases + "v1.12.20/sherpa-onnx-static-link-onnxruntime-1.12.20.aar",
            "sherpa.aar", "c8a88a8390ea699b24c49a31c56e8b2e3515c5cd5a2a49f8555a3b3fd68d253a")
        fetch("https://raw.githubusercontent.com/BYVoid/OpenCC/ver.1.1.9/data/dictionary/TSCharacters.txt",
            "assets/karaoke/TSCharacters.txt", "6b5a0a799bea2bb22c001f635eaa3fc2904310f0c08addbff275477a80ecf09a")
        fun model(path: String, hash: String, prefix: String = "") {
            val archive = fetch(releases + path + ".tar.bz2", "model.tar.bz2", hash)
            tarTree(resources.bzip2(archive)).visit {
                if (name.endsWith(".onnx") || name == "tokens.txt") copyTo(assets.resolve(prefix + name))
                if (name == "zh.wav" && prefix.isEmpty()) copyTo(root.resolve("testAssets/zh.wav"))
            }
            archive.delete()
        }
        model("source-separation-models/sherpa-onnx-spleeter-2stems-fp16",
            "d54561979bd2e08a51e7dbd99ac36bb47564e089eefd403636dbca93e811bba2")
        model("asr-models/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17",
            "7d1efa2138a65b0b488df37f8b89e3d91a60676e416f515b952358d83dfd347e")
        model("asr-models/sherpa-onnx-paraformer-zh-2023-09-14",
            "9c49fd9c6fb63de8e18c1054cf3d100f804741b7e608e187923cd8ff09fa9f03", "paraformer-")
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(prepareKaraoke) }
dependencies.add("implementation", files(bundle.map { it.file("sherpa.aar") }).builtBy(prepareKaraoke))
