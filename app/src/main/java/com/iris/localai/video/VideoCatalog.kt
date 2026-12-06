package com.iris.localai.video

/** Which part of a Wan pipeline a file is. */
enum class VideoPart { DIFFUSION, VAE, TEXT }

/**
 * One file of a video model on Hugging Face. The exact name is found at download time by listing [dir] of [repo]
 * and taking the first file with extension [ext] whose name contains every [match] word (case-insensitive).
 * Files with the same [saveAs] are shared between models (the text encoder), so they download once.
 */
data class VideoFile(
    val part: VideoPart,
    val repo: String,
    val dir: String,
    val match: List<String>,
    val ext: String,
    val saveAs: String,
    val approxGb: Double,
)

data class VideoModel(
    val id: String,
    val name: String,
    val files: List<VideoFile>,
    /** RAM the phone should have, GB. */
    val minRamGb: Int,
    /** Size step: Wan 2.1 works on multiples of 16 px, the Wan 2.2 5B VAE on multiples of 32. */
    val sizeStep: Int,
    val defaultSteps: Int,
    val license: String,
) {
    val approxGb: Double get() = files.sumOf { it.approxGb }
    fun file(part: VideoPart): VideoFile = files.first { it.part == part }
}

object VideoCatalog {
    const val REVISION = "main"

    /** umt5-xxl text encoder (Q4_K_M), shared by every Wan model. */
    val UMT5 = VideoFile(VideoPart.TEXT, "city96/umt5-xxl-encoder-gguf", "", listOf("umt5", "q4_k_m"), ".gguf", "umt5-xxl-encoder-q4_k_m.gguf", 3.7)

    val WAN21_1_3B = VideoModel(
        id = "wan2.1-t2v-1.3b", name = "Wan 2.1 · 1.3B",
        files = listOf(
            VideoFile(VideoPart.DIFFUSION, "Comfy-Org/Wan_2.1_ComfyUI_repackaged", "split_files/diffusion_models",
                listOf("wan2.1_t2v_1.3b", "fp16"), ".safetensors", "wan2.1-t2v-1.3b-fp16.safetensors", 2.8),
            VideoFile(VideoPart.VAE, "Comfy-Org/Wan_2.1_ComfyUI_repackaged", "split_files/vae",
                listOf("wan_2.1_vae"), ".safetensors", "wan2.1-vae.safetensors", 0.25),
            UMT5,
        ),
        minRamGb = 8, sizeStep = 16, defaultSteps = 20, license = "Apache-2.0",
    )
    val WAN22_5B = VideoModel(
        id = "wan2.2-ti2v-5b", name = "Wan 2.2 · 5B (Q4)",
        files = listOf(
            VideoFile(VideoPart.DIFFUSION, "QuantStack/Wan2.2-TI2V-5B-GGUF", "",
                listOf("ti2v", "5b", "q4_k_m"), ".gguf", "wan2.2-ti2v-5b-q4_k_m.gguf", 3.4),
            VideoFile(VideoPart.VAE, "Comfy-Org/Wan_2.2_ComfyUI_Repackaged", "split_files/vae",
                listOf("wan2.2_vae"), ".safetensors", "wan2.2-vae.safetensors", 1.4),
            UMT5,
        ),
        minRamGb = 12, sizeStep = 32, defaultSteps = 20, license = "Apache-2.0",
    )

    val all = listOf(WAN21_1_3B, WAN22_5B)

    fun byId(id: String?): VideoModel? = all.firstOrNull { it.id == id }
}
