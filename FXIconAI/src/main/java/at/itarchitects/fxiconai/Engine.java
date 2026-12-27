package at.itarchitects.fxiconai;

import java.nio.file.Path;
import java.util.Map;
import net.ladenthin.llama.LlamaModel;
import net.ladenthin.llama.langchain4j.JllamaChatModel;
import net.ladenthin.llama.parameters.ModelParameters;

/** A loaded model. */
final class Engine implements AutoCloseable {

    private static final int CONTEXT = 2048;
    private final LlamaModel model;

    Engine(Path file) {
        model = new LlamaModel(new ModelParameters().setModel(file.toString()).setCtxSize(CONTEXT)
                .setChatTemplateKwargs(Map.of("enable_thinking", "false")).disableLog());
    }

    Designer designer() {
        return new Designer(new JllamaChatModel(model));
    }

    /** Whether llama.cpp can be loaded on this platform. */
    static boolean isAvailable() {
        try {
            LlamaModel.getLlamaCppBuildInfo();
            return true;
        } catch (LinkageError | RuntimeException e) {
            System.err.println("llama.cpp is not available: " + e);
            return false;
        }
    }

    @Override
    public void close() {
        model.close();
    }
}
