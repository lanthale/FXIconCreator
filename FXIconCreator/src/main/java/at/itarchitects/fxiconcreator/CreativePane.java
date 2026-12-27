package at.itarchitects.fxiconcreator;

import at.itarchitects.fxiconcreator.ai.CreativeService;
import at.itarchitects.fxiconcreator.ai.CreativeService.Model;
import at.itarchitects.fxiconcreator.ai.CreativeService.Proposal;
import at.itarchitects.fxiconcreator.ai.CreativeService.Reason;
import at.itarchitects.fxiconcreator.ai.CreativeService.Status;
import at.itarchitects.fxiconcreator.ai.Variant;
import at.itarchitects.fxiconcreator.design.DesignRenderer;
import at.itarchitects.fxiconcreator.design.IconDesign;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.prefs.Preferences;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

/**
 * The creative module. It is optional: it checks the computer when it is opened for the first time, asks
 * before it downloads a model, and shows why if it cannot be used.
 */
final class CreativePane extends VBox {

    private static final Logger LOG = Logger.getLogger(CreativePane.class.getName());
    private static final String MODEL = "AI_Model";
    private static final String SWITCHED_OFF = "AI_Switched_Off";
    /** Above this many seconds per design the next smaller model is offered. */
    private static final double TOO_SLOW = 60;

    private final Preferences preferences;
    private final Optional<CreativeService> service;
    private final Consumer<IconDesign> listener;
    private final ReadOnlyBooleanWrapper switchedOff = new ReadOnlyBooleanWrapper();

    private final VBox body = new VBox(10);
    private final Label message = new Label();
    private final TextArea requestField = new TextArea();
    private final TextField refineField = new TextField();
    private final HBox variants = new HBox(6);
    private final ToggleGroup selection = new ToggleGroup();
    private final ProgressBar progressBar = new ProgressBar();
    private final ComboBox<Model> modelBox = new ComboBox<>();
    private Status status;
    private boolean updatingModels;
    /** Answers that belong to an older task are ignored. */
    private int task;

    CreativePane(Path models, Preferences preferences, Consumer<IconDesign> listener, Runnable onClose) {
        this.preferences = preferences;
        this.listener = listener;
        this.service = CreativeService.find(models);
        switchedOff.set(service.isEmpty() || preferences.getBoolean(SWITCHED_OFF, false));

        setSpacing(12);
        setPrefWidth(340);
        setMinWidth(340);
        setMaxWidth(340);
        getStyleClass().add("creative-pane");
        Label title = new Label(Messages.get("ai.title"));
        title.getStyleClass().add("pane-title");
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        HBox header = new HBox(title, space, button("ai.close", onClose));

        message.setWrapText(true);
        message.getStyleClass().add("message");
        requestField.setPromptText(Messages.get("ai.prompt"));
        requestField.setWrapText(true);
        requestField.setPrefRowCount(3);
        requestField.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER && !e.isShiftDown()) {
                e.consume();
                design(requestField.getText(), null);
            }
        });
        refineField.setPromptText(Messages.get("ai.refine.prompt"));
        refineField.setOnAction(e -> design(refineField.getText(), selected()));
        progressBar.setMaxWidth(Double.MAX_VALUE);
        modelBox.setMaxWidth(Double.MAX_VALUE);
        modelBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(Model model) {
                if (model == null) {
                    return "";
                }
                String text = model.label() + ", " + gigabytes(model.bytes()) + " GB";
                return status.recommended().filter(model.id()::equals).isPresent()
                        ? Messages.get("ai.model.recommended", text) : text;
            }

            @Override
            public Model fromString(String text) {
                throw new UnsupportedOperationException();
            }
        });
        modelBox.valueProperty().addListener((o, old, model) -> {
            if (model != null && !updatingModels) {
                preferences.put(MODEL, model.id());
                showModel();
            }
        });
        getChildren().addAll(header, message, body);
    }

    /** True if the computer is too weak; the pane then explains why. */
    ReadOnlyBooleanProperty switchedOffProperty() {
        return switchedOff.getReadOnlyProperty();
    }

    void open() {
        if (service.isEmpty()) {
            show(Messages.get("ai.off.no_worker"));
            return;
        }
        if (status != null && !body.getChildren().isEmpty()) {
            return;
        }
        show(Messages.get("ai.checking"), progressBar);
        progressBar.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        run(service.get().probe(), this::checked);
    }

    /** Cancels what is running and frees the memory of the model. */
    void stop() {
        task++;
        service.ifPresent(CreativeService::stop);
        if (status != null) {
            showModel();
        } else {
            body.getChildren().clear();
        }
    }

    private void checked(Status result) {
        status = result;
        updatingModels = true;
        modelBox.getItems().setAll(result.models());
        updatingModels = false;
        String chosen = preferences.get(MODEL, null);
        boolean off = preferences.getBoolean(SWITCHED_OFF, false);
        if (!result.usable() || off || chosen == null && result.recommended().isEmpty()) {
            Reason reason = off && result.reason() == Reason.OK ? Reason.TOO_SLOW : result.reason();
            switchOff(Messages.get("ai.off." + reason.name().toLowerCase(Locale.ROOT)));
            return;
        }
        use(chosen != null ? chosen : result.recommended().orElseThrow());
    }

    private void switchOff(String reason) {
        switchedOff.set(true);
        preferences.putBoolean(SWITCHED_OFF, true);
        if (status.usable()) {
            show(reason, button("ai.try", () -> use(status.models().getLast().id())));
        } else {
            show(reason);
        }
    }

    private void use(String id) {
        switchedOff.set(false);
        preferences.putBoolean(SWITCHED_OFF, false);
        preferences.put(MODEL, id);
        updatingModels = true;
        modelBox.setValue(status.model(id));
        updatingModels = false;
        showModel();
    }

    /** Shows the input fields, or the download if the model is missing. */
    private void showModel() {
        Model model = modelBox.getValue();
        if (model == null) {
            return;
        }
        Label modelLabel = new Label(Messages.get("ai.model"));
        if (!model.installed()) {
            show(Messages.get("ai.consent", model.label(), gigabytes(model.bytes())),
                    button("ai.download", () -> download(model)), modelLabel, modelBox);
            return;
        }
        Button design = button("ai.design", () -> design(requestField.getText(), null));
        design.disableProperty().bind(requestField.textProperty().map(String::isBlank));
        Button refine = button("ai.refine", () -> design(refineField.getText(), selected()));
        refine.disableProperty().bind(refineField.textProperty().map(String::isBlank));
        HBox.setHgrow(refineField, Priority.ALWAYS);
        HBox refineRow = new HBox(6, refineField, refine);
        boolean proposed = !variants.getChildren().isEmpty();
        variants.setVisible(proposed);
        variants.setManaged(proposed);
        refineRow.setVisible(proposed);
        refineRow.setManaged(proposed);
        show("", requestField, design, variants, refineRow, modelLabel, modelBox,
                button("ai.delete", () -> run(service.orElseThrow().delete(model.id()), done -> reload())));
        requestField.requestFocus();
    }

    private void download(Model model) {
        Label text = new Label(Messages.get("ai.downloading", model.label(), 0));
        progressBar.setProgress(0);
        show("", text, progressBar, button("ai.cancel", this::stop));
        run(service.orElseThrow().download(model.id(), done -> Platform.runLater(() -> {
            progressBar.setProgress(done);
            text.setText(Messages.get("ai.downloading", model.label(), (int) (done * 100)));
        })), done -> reload());
    }

    private void reload() {
        run(service.orElseThrow().probe(), this::checked);
    }

    private void design(String text, Variant base) {
        Model model = modelBox.getValue();
        if (text.isBlank() || model == null) {
            return;
        }
        progressBar.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        show(Messages.get(variants.getChildren().isEmpty() ? "ai.working.first" : "ai.working"), progressBar, button("ai.cancel", this::stop));
        run(service.orElseThrow().design(model.id(), text.strip(), base), proposal -> {
            propose(proposal);
            refineField.clear();
            showModel();
            checkSpeed(model, proposal.seconds());
        });
    }

    private void propose(Proposal proposal) {
        variants.getChildren().clear();
        for (Variant variant : proposal.variants()) {
            ImageView view = new ImageView(DesignRenderer.renderImage(variant.design(), 176));
            view.setFitWidth(88);
            view.setFitHeight(88);
            ToggleButton button = new ToggleButton(null, view);
            button.setAccessibleText(variant.symbol());
            button.setUserData(variant);
            button.setToggleGroup(selection);
            button.getStyleClass().setAll("variant");
            button.setOnAction(e -> {
                button.setSelected(true); // a second click must not deselect
                listener.accept(variant.design());
            });
            variants.getChildren().add(button);
        }
        ((ToggleButton) variants.getChildren().getFirst()).fire();
    }

    private Variant selected() {
        return selection.getSelectedToggle() == null ? null : (Variant) selection.getSelectedToggle().getUserData();
    }

    private void checkSpeed(Model model, double seconds) {
        if (seconds <= TOO_SLOW) {
            return;
        }
        if (model.smaller() == null) {
            switchOff(Messages.get("ai.tooslow", Math.round(seconds)));
            return;
        }
        Model smaller = status.model(model.smaller());
        message.setText(Messages.get("ai.slow", Math.round(seconds), smaller.label()));
        Button change = new Button(Messages.get("ai.switch", smaller.label()));
        change.setOnAction(e -> use(smaller.id()));
        body.getChildren().addFirst(change);
    }

    private void show(String text, Node... content) {
        message.setText(text);
        message.setManaged(!text.isEmpty());
        body.getChildren().setAll(content);
    }

    /** Continues on the FX thread and shows errors, unless something else has been started since. */
    private <T> void run(CompletableFuture<T> future, Consumer<T> next) {
        int current = ++task;
        future.whenComplete((result, error) -> Platform.runLater(() -> {
            if (current != task) {
                return;
            }
            if (error == null) {
                next.accept(result);
                return;
            }
            Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
            LOG.log(Level.WARNING, "The creative module failed", cause);
            if (status == null) {
                body.getChildren().clear();
            } else {
                showModel();
            }
            message.setText(Messages.get("ai.failed", cause.getMessage()));
            message.setManaged(true);
        }));
    }

    private static Button button(String key, Runnable action) {
        Button button = new Button(Messages.get(key));
        button.setOnAction(e -> action.run());
        return button;
    }

    private static String gigabytes(long bytes) {
        return String.format("%.1f", bytes / 1e9);
    }
}
