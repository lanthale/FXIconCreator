package at.itarchitects.fxiconai;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import oshi.ffm.SystemInfo;
import oshi.hardware.GlobalMemory;

/**
 * What matters for the choice of a model.
 *
 * @param bandwidth measured memory bandwidth in bytes per second
 * @param nativeLibrary false if llama.cpp is not available for this platform
 */
record Hardware(long totalMemory, long freeMemory, double bandwidth, boolean nativeLibrary) {

    private static final int BLOCK = 2 * 1024 * 1024; // longs, 16 MB: two per thread do not fit into its cache
    private static final int ROUNDS = 4;
    private static final long ROUND_NANOS = 200_000_000;

    static Hardware probe(boolean nativeLibrary) {
        GlobalMemory memory = new SystemInfo().getHardware().getMemory();
        return new Hardware(memory.getTotal(), memory.getAvailable(), measureBandwidth(), nativeLibrary);
    }

    /**
     * Counts what all threads together read in a fixed time, because fast and slow cores differ a lot. The
     * best round counts, others may have been disturbed.
     */
    static double measureBandwidth() {
        int threads = Math.clamp(Runtime.getRuntime().availableProcessors(), 1, 8);
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Callable<Double>> readers = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                long[] a = new long[BLOCK];
                long[] b = new long[BLOCK];
                readers.add(() -> read(a, b));
            }
            double best = 0;
            for (int round = 0; round < ROUNDS; round++) {
                double total = 0;
                for (Future<Double> reader : pool.invokeAll(readers)) {
                    total += reader.get();
                }
                best = Math.max(best, total);
            }
            return best;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 0;
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        }
    }

    /** The JVM compares arrays with vector instructions, which reads faster than any plain Java loop. */
    private static double read(long[] a, long[] b) {
        long start = System.nanoTime();
        long bytes = 0;
        while (System.nanoTime() - start < ROUND_NANOS) {
            if (!Arrays.equals(a, b)) {
                throw new IllegalStateException("Equal blocks differ");
            }
            bytes += 2L * BLOCK * Long.BYTES;
        }
        return bytes / ((System.nanoTime() - start) / 1e9);
    }
}
