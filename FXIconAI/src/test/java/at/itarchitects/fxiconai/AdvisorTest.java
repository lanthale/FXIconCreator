package at.itarchitects.fxiconai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.itarchitects.fxiconai.Advisor.Advice;
import at.itarchitects.fxiconai.Advisor.Reason;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

class AdvisorTest {

    private static Advice advise(double total, double free, double bandwidth, boolean library) {
        return Advisor.advise(new Hardware((long) (total * 1e9), (long) (free * 1e9), bandwidth * 1e9, library));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "M1 with 16 GB,             17.2,  8,   60, QWEN_4B",
        "M1 Max with 32 GB,         34.4, 20,  300, QWEN_4B",
        "M1 with 8 GB,               8.6,  4,   60, QWEN_1_7B",
        "8 GB and hardly any free,   8.6,  1,   60, QWEN_0_8B",
        "8 GB minus graphics,        7.4,  4,   30, QWEN_1_7B",
        "old PC with 32 GB,         34.4, 25,   15, QWEN_1_7B",
        "very slow PC with 32 GB,   34.4, 25,    6, QWEN_0_8B"})
    void choosesTheLargestModelThatFitsAndIsFastEnough(String name, double total, double free, double bandwidth, Model expected) {
        assertEquals(Optional.of(expected), advise(total, free, bandwidth, true).model());
    }

    @Test
    void staysDisabledOnWeakMachines() {
        assertEquals(Reason.TOO_LITTLE_MEMORY, advise(4.3, 3, 60, true).reason());
        assertEquals(Reason.TOO_SLOW, advise(17.2, 10, 2, true).reason());
        assertEquals(Reason.NO_NATIVE_LIBRARY, advise(34.4, 20, 60, false).reason());
        assertTrue(advise(4.3, 3, 60, true).model().isEmpty());
    }
}
