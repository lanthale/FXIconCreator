package at.itarchitects.fxiconcreator;

import java.util.concurrent.CountDownLatch;
import javafx.application.Platform;

/** Starts JavaFX once for all tests of a run. */
public final class FxToolkit {

    private FxToolkit() {
    }

    public static synchronized void start() throws InterruptedException {
        CountDownLatch started = new CountDownLatch(1);
        try {
            Platform.startup(started::countDown);
            Platform.setImplicitExit(false);
        } catch (IllegalStateException alreadyRunning) {
            return;
        }
        started.await();
    }
}
