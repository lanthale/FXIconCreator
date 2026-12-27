package at.itarchitects.fxiconai;

import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** The Qwen variants, largest first. Revision and hash are fixed, so a download is always the tested file. */
enum Model {

    QWEN_4B("qwen3.5-4b", "Qwen3.5 4B", "Qwen3.5-4B-GGUF", "e87f176479d0855a907a41277aca2f8ee7a09523",
            "Qwen3.5-4B-Q4_0.gguf", 2_583_221_408L,
            "298fcb5fe7a77ccc79745ae24751560c5ac56874caff4bb39b1f2055bd72b8bb"),
    QWEN_1_7B("qwen3-1.7b", "Qwen3 1.7B", "Qwen3-1.7B-GGUF", "d7f544eead698dbd1f15126ef60b45a1e1933222",
            "Qwen3-1.7B-Q4_0.gguf", 1_056_782_912L,
            "c876f159707a4e4f70e045106c69db15bfc935a4981706fd4f65c6e7ea1e81c5"),
    QWEN_0_8B("qwen3.5-0.8b", "Qwen3.5 0.8B", "Qwen3.5-0.8B-GGUF", "6ab461498e2023f6e3c1baea90a8f0fe38ab64d0",
            "Qwen3.5-0.8B-Q4_0.gguf", 507_154_688L,
            "444406ddd926550c724ec18d5120a9d40ded44908a063b0e66e9a7e5464c652c");

    final String id;
    final String label;
    final String file;
    final long bytes;
    final String sha256;
    final URI source;

    Model(String id, String label, String repository, String revision, String file, long bytes, String sha256) {
        this.id = id;
        this.label = label;
        this.file = file;
        this.bytes = bytes;
        this.sha256 = sha256;
        this.source = URI.create("https://huggingface.co/unsloth/" + repository + "/resolve/" + revision + "/" + file);
    }

    static Model byId(String id) {
        return Arrays.stream(values()).filter(m -> m.id.equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown model: " + id));
    }

    static List<Model> largestFirst() {
        return List.of(values());
    }

    Optional<Model> nextSmaller() {
        return ordinal() + 1 < values().length ? Optional.of(values()[ordinal() + 1]) : Optional.empty();
    }
}
