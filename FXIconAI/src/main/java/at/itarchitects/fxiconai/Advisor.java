package at.itarchitects.fxiconai;

import java.util.Optional;

/** Chooses the largest model that fits into memory and is fast enough. */
final class Advisor {

    enum Reason {
        OK, NO_NATIVE_LIBRARY, TOO_LITTLE_MEMORY, TOO_SLOW
    }

    /** @param model empty if the module should stay disabled */
    record Advice(Optional<Model> model, Reason reason) {
    }

    /** A design that takes longer than this is no fun to wait for. */
    static final double MAX_SECONDS = 30;
    private static final double GB = 1e9;
    /** PCs report a little less than the memory they have, because the graphics chip reserves some. */
    private static final double SMALLEST_TOTAL = 7 * GB;
    private static final double MEDIUM_TOTAL = 7 * GB;
    private static final double LARGE_TOTAL = 15 * GB;
    /** Beside the model there is the worker, the context and some room for other apps. */
    private static final double OVERHEAD = 1.5 * GB;
    /** Generated tokens per design, including the time for reading the request. */
    private static final double TOKENS = 100;
    /** Share of the measured bandwidth that llama.cpp reached on the processor alone (0.29 to 0.35 on an M5). */
    private static final double EFFICIENCY = 0.3;

    private Advisor() {
    }

    static Advice advise(Hardware hardware) {
        if (!hardware.nativeLibrary()) {
            return new Advice(Optional.empty(), Reason.NO_NATIVE_LIBRARY);
        }
        if (hardware.totalMemory() < SMALLEST_TOTAL) {
            return new Advice(Optional.empty(), Reason.TOO_LITTLE_MEMORY);
        }
        boolean fits = false;
        for (Model model : Model.largestFirst()) {
            if (!allowed(model, hardware)) {
                continue;
            }
            fits = true;
            if (estimateSeconds(model, hardware) <= MAX_SECONDS) {
                return new Advice(Optional.of(model), Reason.OK);
            }
        }
        return new Advice(Optional.empty(), fits ? Reason.TOO_SLOW : Reason.TOO_LITTLE_MEMORY);
    }

    private static boolean allowed(Model model, Hardware hardware) {
        double neededTotal = switch (model) {
            case QWEN_4B -> LARGE_TOTAL;
            case QWEN_1_7B -> MEDIUM_TOTAL;
            case QWEN_0_8B -> SMALLEST_TOTAL;
        };
        // The smallest model may push other apps into swap a little; it is the last resort.
        return hardware.totalMemory() >= neededTotal
                && (model == Model.QWEN_0_8B || hardware.freeMemory() >= model.bytes + OVERHEAD);
    }

    /** Every token needs the whole model to be read from memory once, so bandwidth sets the pace. */
    static double estimateSeconds(Model model, Hardware hardware) {
        return TOKENS * model.bytes / (hardware.bandwidth() * EFFICIENCY);
    }
}
