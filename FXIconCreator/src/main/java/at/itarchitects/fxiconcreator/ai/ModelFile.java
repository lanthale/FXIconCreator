package at.itarchitects.fxiconcreator.ai;

import java.net.URI;

/**
 * The parts of the image model FLUX.2 klein 4B, all under the Apache 2.0 license. Revision and hash are
 * fixed, so a download is always the tested file.
 */
enum ModelFile {

    /** Draws the image. */
    IMAGE("leejet/FLUX.2-klein-4B-GGUF", "3b1f5a9dc3abb32238b053aeb3d823c30afdacbd", "flux-2-klein-4b-Q4_0.gguf",
            2_460_378_560L, "d1023499ef3f2f82ff7c50e6778495195c1b6cc34835741778868428111f9ff4"),
    /** Reads the description. FLUX.2 klein was trained with exactly this language model. */
    TEXT("unsloth/Qwen3-4B-GGUF", "22c9fc8a8c7700b76a1789366280a6a5a1ad1120", "Qwen3-4B-Q4_0.gguf",
            2_375_773_472L, "92f4a83cdfe691b216a949f915e47f35f0ed85b833aa03490c719160ac5cdf7a"),
    /** Turns the result into pixels. */
    DECODER("black-forest-labs/FLUX.2-small-decoder", "a3efc24f613ef42d9428af62fdbd6f5fd8856c4a",
            "full_encoder_small_decoder.safetensors",
            249_519_092L, "ea4273f02d1fafbf8e1d1c2cf6018ed8748652eb0bf34f2dd91171f16f15ab62");

    final String file;
    final long bytes;
    final String sha256;
    final URI source;

    ModelFile(String repository, String revision, String file, long bytes, String sha256) {
        this.file = file;
        this.bytes = bytes;
        this.sha256 = sha256;
        this.source = URI.create("https://huggingface.co/" + repository + "/resolve/" + revision + "/" + file);
    }
}
