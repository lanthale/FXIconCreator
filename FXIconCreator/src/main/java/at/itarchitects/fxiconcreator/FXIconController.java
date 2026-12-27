package at.itarchitects.fxiconcreator;

import at.itarchitects.fxiconcreator.design.DesignRenderer;
import at.itarchitects.fxiconcreator.design.IconDesign;
import at.itarchitects.fxiconcreator.design.IconImport;
import at.itarchitects.fxiconcreator.design.IconImport.ImportException;
import at.itarchitects.fxiconcreator.export.AppIdentity;
import at.itarchitects.fxiconcreator.export.ExportService;
import java.io.File;
import java.net.URL;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.prefs.Preferences;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.concurrent.Task;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.DragEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import us.hebi.graalvm.reachability.annotations.ReachableFxResources;

@ReachableFxResources({"/fxml/fxiconform.fxml", "/fxml/style.css"})
public class FXIconController implements Initializable {

    private static final Logger LOG = Logger.getLogger(FXIconController.class.getName());
    private static final int PREVIEW = 1024;
    private static final String APP_NAME = "App_Name";
    private static final String APP_ID = "App_Id";
    private static final String DIRECTORY = "Output_Directory";
    private static final PseudoClass DRAG_TARGET = PseudoClass.getPseudoClass("drag-target");
    private static final PseudoClass ERROR = PseudoClass.getPseudoClass("error");
    private static final PseudoClass SWITCHED_OFF = PseudoClass.getPseudoClass("switched-off");

    @FXML
    private BorderPane pane;
    @FXML
    private StackPane dropArea;
    @FXML
    private Node placeholder;
    @FXML
    private ImageView imageView;
    @FXML
    private Node progressPane;
    @FXML
    private ProgressIndicator progress;
    @FXML
    private Label messageLabel;
    @FXML
    private Button openFileButton;
    @FXML
    private Button openIconsButton;
    @FXML
    private Button openCreativeButton;
    @FXML
    private Button generateButton;
    @FXML
    private CheckBox linuxCheckBox;
    @FXML
    private CheckBox windowsCheckBox;
    @FXML
    private CheckBox macosCheckBox;
    @FXML
    private CheckBox androidCheckBox;
    @FXML
    private CheckBox iosCheckBox;
    @FXML
    private TextField appNameField;
    @FXML
    private TextField appIdField;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("work").factory());
    private final ObjectProperty<IconDesign> design = new SimpleObjectProperty<>();
    private final Preferences preferences = App.preferences();
    private IconChooser iconChooser;
    private CreativePane creativePane;

    @Override
    public void initialize(URL url, ResourceBundle resources) {
        imageView.fitWidthProperty().bind(Bindings.min(dropArea.widthProperty(), dropArea.heightProperty()).subtract(24));
        imageView.fitHeightProperty().bind(imageView.fitWidthProperty());
        placeholder.visibleProperty().bind(design.isNull());
        generateButton.disableProperty().bind(design.isNull().or(progressPane.visibleProperty()));
        design.addListener((o, old, now) -> imageView.setImage(preview(now)));

        appNameField.setText(preferences.get(APP_NAME, "My App"));
        appIdField.setText(preferences.get(APP_ID, "org.example.myapp"));
        iconChooser = new IconChooser(executor, this::use);
        creativePane = new CreativePane(Path.of(App.getAppData(), "models"), preferences, this::use, this::closeCreative);
        creativePane.switchedOffProperty().subscribe(off -> openCreativeButton.pseudoClassStateChanged(SWITCHED_OFF, off));
    }

    private static Image preview(IconDesign design) {
        return design == null ? null : DesignRenderer.renderImage(design, PREVIEW);
    }

    /** Ends background work and the AI process. */
    void shutdown() {
        preferences.put(APP_NAME, appNameField.getText());
        preferences.put(APP_ID, appIdField.getText());
        creativePane.stop();
        executor.shutdownNow();
    }

    private void use(IconDesign newDesign) {
        design.set(newDesign);
        say("");
    }

    private void say(String text) {
        messageLabel.setText(text);
        messageLabel.pseudoClassStateChanged(ERROR, false);
    }

    private void complain(String text) {
        messageLabel.setText(text);
        messageLabel.pseudoClassStateChanged(ERROR, true);
    }

    @FXML
    private void dragOver(DragEvent event) {
        if (draggedFile(event) != null) {
            event.acceptTransferModes(TransferMode.COPY);
            dropArea.pseudoClassStateChanged(DRAG_TARGET, true);
        }
        event.consume();
    }

    @FXML
    private void dragLeft(DragEvent event) {
        dropArea.pseudoClassStateChanged(DRAG_TARGET, false);
        event.consume();
    }

    @FXML
    private void dropFile(DragEvent event) {
        File file = draggedFile(event);
        event.setDropCompleted(file != null);
        event.consume();
        if (file != null) {
            load(file);
        }
    }

    private static File draggedFile(DragEvent event) {
        List<File> files = event.getDragboard().getFiles();
        return files.size() == 1 && IconImport.isSupported(files.getFirst().toPath()) ? files.getFirst() : null;
    }

    @FXML
    private void openFile() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(Messages.get("choose.file"));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(Messages.get("images"), "*.png", "*.svg"));
        File file = chooser.showOpenDialog(pane.getScene().getWindow());
        if (file != null) {
            load(file);
        }
    }

    void load(File file) {
        iconChooser.hide();
        Task<IconImport.Result> task = new Task<>() {
            @Override
            protected IconImport.Result call() throws Exception {
                return IconImport.load(file.toPath());
            }
        };
        task.setOnSucceeded(e -> {
            use(task.getValue().design());
            if (task.getValue().upscaled()) {
                say(Messages.get("import.upscaled"));
            }
        });
        task.setOnFailed(e -> {
            LOG.log(Level.WARNING, "Could not load " + file, task.getException());
            String problem = task.getException() instanceof ImportException i
                    ? i.problem().name().toLowerCase(Locale.ROOT) : "unreadable";
            complain(Messages.get("import." + problem, task.getException().getMessage()));
        });
        executor.execute(task);
    }

    @FXML
    private void openIcons() {
        iconChooser.show(openIconsButton);
    }

    @FXML
    private void openCreative() {
        iconChooser.hide();
        if (pane.getRight() == null) {
            pane.setRight(creativePane);
            creativePane.open();
        } else {
            closeCreative();
        }
    }

    private void closeCreative() {
        pane.setRight(null);
        creativePane.stop();
    }

    @FXML
    private void generate() {
        Set<ExportService.Platform> platforms = platforms();
        if (platforms.isEmpty()) {
            complain(Messages.get("export.noplatform"));
            return;
        }
        String name = appNameField.getText().strip();
        String id = appIdField.getText().strip();
        if (name.isEmpty()) {
            complain(Messages.get("export.noname"));
            return;
        }
        if (!AppIdentity.isValidId(id)) {
            complain(Messages.get("export.badid"));
            return;
        }
        File directory = chooseDirectory();
        if (directory != null) {
            export(design.get(), new AppIdentity(name, id), platforms, directory);
        }
    }

    private Set<ExportService.Platform> platforms() {
        Set<ExportService.Platform> platforms = EnumSet.noneOf(ExportService.Platform.class);
        if (linuxCheckBox.isSelected()) {
            platforms.add(ExportService.Platform.LINUX);
        }
        if (windowsCheckBox.isSelected()) {
            platforms.add(ExportService.Platform.WINDOWS);
        }
        if (macosCheckBox.isSelected()) {
            platforms.add(ExportService.Platform.MACOS);
        }
        if (androidCheckBox.isSelected()) {
            platforms.add(ExportService.Platform.ANDROID);
        }
        if (iosCheckBox.isSelected()) {
            platforms.add(ExportService.Platform.IOS);
        }
        return platforms;
    }

    private File chooseDirectory() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle(Messages.get("choose.directory"));
        File last = new File(preferences.get(DIRECTORY, System.getProperty("user.home")));
        if (last.isDirectory()) {
            chooser.setInitialDirectory(last);
        }
        File directory = chooser.showDialog(pane.getScene().getWindow());
        if (directory != null) {
            preferences.put(DIRECTORY, directory.getPath());
        }
        return directory;
    }

    void export(IconDesign icon, AppIdentity app, Set<ExportService.Platform> platforms, File directory) {
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                ExportService.export(icon, app, platforms, directory.toPath(), done -> updateProgress(done, 1));
                return null;
            }
        };
        progress.progressProperty().bind(task.progressProperty());
        progressPane.setVisible(true);
        say("");
        task.setOnSucceeded(e -> {
            progressPane.setVisible(false);
            boolean noSvg = platforms.contains(ExportService.Platform.LINUX) && !icon.isVector();
            say(Messages.get("export.done", directory) + (noSvg ? "\n" + Messages.get("export.nosvg") : ""));
        });
        task.setOnFailed(e -> {
            progressPane.setVisible(false);
            LOG.log(Level.SEVERE, "Export failed", task.getException());
            UtilityTools.showError(Messages.get("export.failed"), task.getException());
        });
        executor.execute(task);
    }
}
