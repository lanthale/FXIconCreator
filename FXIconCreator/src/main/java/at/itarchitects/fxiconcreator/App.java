package at.itarchitects.fxiconcreator;

import java.io.File;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.logging.FileHandler;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import java.util.prefs.BackingStoreException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.prefs.Preferences;
import static javafx.application.Application.launch;
import javafx.scene.image.Image;
import javafx.stage.WindowEvent;

/**
 * JavaFX App
 */
public class App extends Application {

    private static Scene scene;
    Parent root;

    private static final String WINDOW_POSITION_X = "Window_Position_X";
    private static final String WINDOW_POSITION_Y = "Window_Position_Y";
    private static final String WINDOW_WIDTH = "Window_Width";
    private static final String WINDOW_HEIGHT = "Window_Height";
    private static final String WINDOW_MAXIMIZED = "Window_Maximized";
    private static final double DEFAULT_X = 100;
    private static final double DEFAULT_Y = 200;
    private static final double DEFAULT_WIDTH = 760;
    private static final double DEFAULT_HEIGHT = 700;
    private static final boolean DEFAULT_MAXIMIZED = false;
    private static final String NODE_NAME = "FXIconCreator";
    private FXMLLoader fxmlLoader;
    private static File fileToLoad;
    private static FXIconController controller;

    public App() {
    }

    @Override
    public void start(Stage stage) throws IOException {
        // Pull the saved preferences and set the stage size and start location

        Preferences pref = preferences();
        double x = pref.getDouble(WINDOW_POSITION_X, DEFAULT_X);
        double y = pref.getDouble(WINDOW_POSITION_Y, DEFAULT_Y);
        double width = pref.getDouble(WINDOW_WIDTH, DEFAULT_WIDTH);
        double height = pref.getDouble(WINDOW_HEIGHT, DEFAULT_HEIGHT);
        boolean maximized = pref.getBoolean(WINDOW_MAXIMIZED, DEFAULT_MAXIMIZED);
        stage.setMaximized(true);
        stage.setX(x);
        stage.setY(y);
        stage.setWidth(width);
        stage.setHeight(height);
        stage.setMaximized(maximized);

        stage.setOnCloseRequest((final WindowEvent event) -> {
            saveSettings(stage, controller);
        });

        if (fxmlLoader == null) {
            fxmlLoader = new FXMLLoader(getClass().getResource("/fxml/fxiconform.fxml"), Messages.BUNDLE);
        }
        if (root == null) {
            root = (Parent) fxmlLoader.load();
        }
        if (scene == null) {
            scene = new Scene(root, DEFAULT_WIDTH, DEFAULT_HEIGHT);
        }
        scene.getStylesheets().add(getClass().getResource("/fxml/style.css").toExternalForm());

        if (controller == null) {
            controller = fxmlLoader.getController();
        }        

        stage.setScene(scene);
        // On macOS this would replace the icon of the app bundle in the Dock while the app is running.
        if (!System.getProperty("os.name").startsWith("Mac")) {
            for (int size : new int[]{16, 24, 32, 48, 64, 128, 256}) {
                stage.getIcons().add(new Image(getClass().getResourceAsStream("/img/icon" + size + ".png")));
            }
        }
        stage.show();        
    }

    static Preferences preferences() {
        return Preferences.userRoot().node(NODE_NAME);
    }

    public static void saveSettings(Stage stage, FXIconController controller) {
        Preferences preferences = preferences();
        preferences.putDouble(WINDOW_POSITION_X, stage.getX());
        preferences.putDouble(WINDOW_POSITION_Y, stage.getY());
        preferences.putDouble(WINDOW_WIDTH, stage.getWidth());
        preferences.putDouble(WINDOW_HEIGHT, stage.getHeight());
        preferences.putBoolean(WINDOW_MAXIMIZED, stage.isMaximized());
        controller.shutdown();
        try {
            preferences.flush();
        } catch (BackingStoreException ex) {
            Logger.getLogger(App.class.getName()).log(Level.SEVERE, null, ex);
        }
    }

    public static File getFileToLoad() {
        return fileToLoad;
    }

    /**
     * Returns the application data path, path is returned with ending /
     *
     * @return
     */
    public static String getAppData() {
        String path = "";
        String OS = System.getProperty("os.name").toUpperCase();
        if (OS.contains("WIN")) {
            path = System.getenv("APPDATA");
        } else if (OS.contains("MAC")) {
            path = System.getProperty("user.home") + "/Library/Application Support";
        } else if (OS.contains("NUX")) {
            path = System.getProperty("user.home");
        } else {
            path = System.getProperty("user.dir");
        }

        path = path + File.separator + "FXIconCreator";
        if (new File(path).exists() == false) {
            new File(path).mkdirs();
        }

        return path;
    }

    /** A native image on macOS only looks at LANG, which is not set for apps started from the Finder. */
    private static void useSystemLanguage() {
        if (System.getProperty("java.home") != null || !System.getProperty("os.name").startsWith("Mac")) {
            return;
        }
        try {
            Process process = new ProcessBuilder("/usr/bin/defaults", "read", "-g", "AppleLanguages").start();
            Matcher language = Pattern.compile("[a-z]{2,3}(-[A-Za-z0-9]+)*").matcher(
                    new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
            if (language.find()) {
                Locale.setDefault(Locale.forLanguageTag(language.group()));
            }
        } catch (IOException e) {
            Logger.getLogger(App.class.getName()).log(Level.WARNING, "Could not read the language", e);
        }
    }

    public static void main(String[] args) throws IOException {
        useSystemLanguage();
        try {
            String appData = getAppData();
            Logger logger = Logger.getLogger("at.itarchitects.fxiconcreator");
            File logFile = new File(appData + File.separator + "fxiconcreator.log");
            Handler handler = new FileHandler(logFile.getAbsolutePath(), 50000, 1, false);
            logger.addHandler(handler);
            logger.setLevel(Level.ALL);
            handler.setFormatter(new SimpleFormatter());
            Logger.getLogger(App.class.getName()).log(Level.SEVERE, "Starting app");
            launch(args);
            Logger.getLogger(App.class.getName()).log(Level.SEVERE, "finished");
        } catch (IOException | SecurityException ex) {
            Logger.getLogger(App.class.getName()).log(Level.SEVERE, null, ex);
        }
    }

}
