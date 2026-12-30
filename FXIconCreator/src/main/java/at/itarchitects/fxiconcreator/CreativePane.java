package at.itarchitects.fxiconcreator;

import at.itarchitects.fxiconcreator.ai.CreativeService;
import at.itarchitects.fxiconcreator.ai.CreativeService.Reason;
import at.itarchitects.fxiconcreator.ai.CreativeService.Status;
import at.itarchitects.fxiconcreator.ai.Drawing;
import at.itarchitects.fxiconcreator.ai.Drawing.Style;
import at.itarchitects.fxiconcreator.ai.Wish;
import at.itarchitects.fxiconcreator.design.ColorNames;
import at.itarchitects.fxiconcreator.design.DesignRenderer;
import at.itarchitects.fxiconcreator.design.IconDesign;
import at.itarchitects.fxiconcreator.design.IconDesign.Background;
import at.itarchitects.fxiconcreator.design.IconDesign.BackgroundShape;
import at.itarchitects.fxiconcreator.design.Palette;
import at.itarchitects.fxiconcreator.export.PngCodec;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.prefs.Preferences;
import java.util.stream.Stream;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.value.ObservableValue;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.util.StringConverter;

/**
 * The creative module. It is optional: it checks the computer when it is opened for the first time, asks
 * before it downloads the model, and shows why if it cannot be used.
 */
final class CreativePane extends VBox {

    private static final Logger LOG = Logger.getLogger(CreativePane.class.getName());
    private static final String TRY_ANYWAY = "AI_Try_Anyway";
    private static final String STYLE = "AI_Look";
    private static final String SHAPE = "AI_Shape";
    private static final String COLOR = "AI_Color";
    private static final int PROPOSALS = 3;
    private static final List<BackgroundShape> SHAPES =
            List.of(BackgroundShape.ROUNDED, BackgroundShape.SQUARE, BackgroundShape.CIRCLE);

    /**
     * @param background a color the user has asked for, or null for the one from the list
     * @param symbol likewise, or null for white, or dark on a light background
     */
    private record Proposal(Drawing drawing, Background background, Color symbol) {
    }

    private final Preferences preferences;
    private final Optional<CreativeService> service;
    private final Consumer<IconDesign> listener;
    private final ReadOnlyBooleanWrapper switchedOff = new ReadOnlyBooleanWrapper();

    private final VBox body = new VBox(10);
    private final Label message = new Label();
    private final TextArea requestField = new TextArea();
    /** What to draw for an idea that is not visible itself, one picture for each. The user can change them. */
    private final List<TextArea> motifFields = Stream.generate(TextArea::new).limit(PROPOSALS).toList();
    private final TextField changeField = new TextField();
    private final HBox proposals = new HBox(6);
    private final ToggleGroup selection = new ToggleGroup();
    private final ProgressBar progressBar = new ProgressBar();
    private final ComboBox<Style> styleBox;
    private final ComboBox<BackgroundShape> shapeBox;
    private final ComboBox<Palette> colorBox;
    private Status status;
    /** Answers that belong to an older task are ignored. */
    private int task;

    CreativePane(Path models, Preferences preferences, Consumer<IconDesign> listener, Runnable onClose) {
        this.preferences = preferences;
        this.listener = listener;
        this.service = CreativeService.find(models);
        switchedOff.set(service.isEmpty());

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
        prepare(requestField, this::draw);
        motifFields.forEach(field -> prepare(field, this::drawMotifs));
        changeField.setPromptText(Messages.get("ai.refine.prompt"));
        changeField.setOnAction(e -> change());
        progressBar.setMaxWidth(Double.MAX_VALUE);
        styleBox = choice(STYLE, List.of(Style.values()), "ai.style.");
        shapeBox = choice(SHAPE, SHAPES, "shape.");
        shapeBox.valueProperty().addListener((o, old, shape) -> showDrawings());
        colorBox = choice(COLOR, List.of(Palette.values()), "color.");
        colorBox.valueProperty().addListener((o, old, color) -> {
            proposals.getChildren().forEach(b -> b.setUserData(
                    new Proposal(proposal(b).drawing(), null, proposal(b).symbol())));
            showDrawings();
        });
        getChildren().addAll(header, message, body);
    }

    private static void prepare(TextArea field, Runnable onEnter) {
        field.setWrapText(true);
        field.setPrefRowCount(3);
        field.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER && !e.isShiftDown()) {
                e.consume();
                onEnter.run();
            }
        });
    }

    /** True if the computer is not suitable; the pane then explains why. */
    ReadOnlyBooleanProperty switchedOffProperty() {
        return switchedOff.getReadOnlyProperty();
    }

    void open() {
        if (service.isEmpty()) {
            show(Messages.get("ai.off.no_runtime"));
        } else if (status == null || body.getChildren().isEmpty()) {
            check();
        }
    }

    /** Cancels what is running and frees the memory of the model. */
    void stop() {
        task++;
        service.ifPresent(CreativeService::stop);
        if (status != null) {
            checked(status);
        } else {
            body.getChildren().clear();
        }
    }

    private void check() {
        show(Messages.get("ai.checking"), progressBar);
        progressBar.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        run(service.orElseThrow().probe(), this::checked);
    }

    private void checked(Status result) {
        status = result;
        boolean off = result.reason() == Reason.NOT_STARTING
                || result.reason() != Reason.OK && !preferences.getBoolean(TRY_ANYWAY, false);
        switchedOff.set(off);
        if (!off) {
            showInput();
            return;
        }
        show(Messages.get("ai.off." + result.reason().name().toLowerCase(Locale.ROOT)));
        if (result.reason() != Reason.NOT_STARTING) {
            body.getChildren().add(button("ai.try", () -> {
                preferences.putBoolean(TRY_ANYWAY, true);
                checked(result);
            }));
        }
    }

    /** Shows the input fields, or the download if the model is missing. */
    private void showInput() {
        if (!status.installed()) {
            show(Messages.get("ai.consent", gigabytes(status.missingBytes())), button("ai.download", this::download));
            return;
        }
        Label hint = new Label(Messages.get("ai.hint"));
        hint.setWrapText(true);
        hint.getStyleClass().add("message");
        Button draw = button("ai.design", this::draw);
        draw.disableProperty().bind(requestField.textProperty().map(String::isBlank));
        HBox choices = new HBox(6, new VBox(4, new Label(Messages.get("ai.style")), styleBox),
                new VBox(4, new Label(Messages.get("icons.shape")), shapeBox));
        HBox actions = new HBox(6, draw);
        if (hasMotifs()) {
            actions.getChildren().add(button("ai.motifs.change", this::showMotifs));
        }
        VBox colors = new VBox(4, new Label(Messages.get("ai.color")), colorBox);
        colors.visibleProperty().bind(styleBox.valueProperty().map(Style::isSymbol));
        choices.getChildren().add(colors);
        show("", requestField, hint, choices, actions);
        Drawing selected = selected();
        if (selected != null) {
            Button change = button("ai.refine", this::change);
            change.disableProperty().bind(changeField.textProperty().map(String::isBlank));
            HBox.setHgrow(changeField, Priority.ALWAYS);
            body.getChildren().addAll(proposals, new HBox(6, changeField, change));
            if (selected.isDraft()) {
                Label draft = new Label(Messages.get("ai.full.hint"));
                draft.setWrapText(true);
                draft.getStyleClass().add("message");
                body.getChildren().addAll(draft, button("ai.full", this::drawFull));
            }
        }
        body.getChildren().add(button("ai.delete", () -> run(service.orElseThrow().delete(), done -> check())));
        requestField.requestFocus();
    }

    private void download() {
        Label text = new Label(Messages.get("ai.downloading", 0));
        progressBar.setProgress(0);
        show("", text, progressBar, button("ai.cancel", this::stop));
        run(service.orElseThrow().download(done -> Platform.runLater(() -> {
            progressBar.setProgress(done);
            text.setText(Messages.get("ai.downloading", (int) (done * 100)));
        })), done -> check());
    }

    /** Proposes motifs first, or shows the translation. Only an English description of a picture is drawn at once. */
    private void draw() {
        if (requestField.getText().isBlank()) {
            return;
        }
        String idea = requestField.getText().strip();
        work(Messages.get("ai.thinking"));
        run(service.orElseThrow().suggest(idea).exceptionally(e -> {
            LOG.log(Level.WARNING, "No motifs, so the text is drawn as it is", e);
            return List.of(idea);
        }), motifs -> {
            for (int i = 0; i < PROPOSALS; i++) {
                motifFields.get(i).setText(i < motifs.size() ? motifs.get(i) : "");
            }
            if (motifs.size() == 1 && plain(motifs.getFirst()).equals(plain(idea))) {
                drawMotifs();
            } else {
                showMotifs();
            }
        });
    }

    /** Without the differences that a translation from English to English makes. */
    private static String plain(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("^(an?|the) |[^\\p{L}\\d]", "");
    }

    private boolean hasMotifs() {
        return motifFields.stream().anyMatch(f -> !f.getText().isBlank());
    }

    private void showMotifs() {
        Button draw = button("ai.design", this::drawMotifs);
        draw.disableProperty().bind(motifFields.stream().map(f -> (ObservableValue<String>) f.textProperty())
                .reduce((a, b) -> a.flatMap(x -> b.map(y -> x + y))).orElseThrow().map(String::isBlank));
        show(Messages.get("ai.motifs"));
        body.getChildren().addAll(motifFields);
        body.getChildren().addAll(new HBox(6, draw, button("ai.motifs.other", this::draw)),
                new HBox(6, button("ai.motifs.own", this::drawIdea), button("ai.back", this::showInput)));
        motifFields.getFirst().requestFocus();
    }

    private void drawMotifs() {
        List<String> motifs = motifFields.stream().map(f -> f.getText().strip()).filter(t -> !t.isEmpty()).toList();
        if (!motifs.isEmpty()) {
            propose(motifs.size() == 1 ? Collections.nCopies(PROPOSALS, motifs.getFirst()) : motifs);
        }
    }

    private void drawIdea() {
        propose(Collections.nCopies(PROPOSALS, requestField.getText().strip()));
    }

    private void propose(List<String> descriptions) {
        proposals.getChildren().clear();
        propose(descriptions, 0);
    }

    /** One picture after the other needs less memory than all at once, and the first one shows up early. */
    private void propose(List<String> descriptions, int index) {
        work(Messages.get("ai.working", index + 1, descriptions.size()));
        run(service.orElseThrow().draw(descriptions.get(index), styleBox.getValue(), Map.of(), seed(), progress()), drawing -> {
            add(drawing);
            if (index + 1 < descriptions.size()) {
                propose(descriptions, index + 1);
            } else {
                showInput();
            }
        });
    }

    private void change() {
        Drawing base = selected();
        if (base != null && !changeField.getText().isBlank()) {
            work(Messages.get("ai.changing"));
            String wish = changeField.getText().strip();
            if (base.style().isSymbol()) {
                run(service.orElseThrow().understand(base, wish), this::fulfill);
                return;
            }
            run(service.orElseThrow().change(base, wish, seed(), progress()), drawing -> {
                changeField.clear();
                replace(drawing);
            });
        }
    }

    /** Sets the colors at once and has the symbol drawn again if it should look different. */
    private void fulfill(Wish wish) {
        Proposal old = selectedProposal();
        Drawing base = old.drawing();
        Optional<Background> background = wish.background().flatMap(w -> ColorNames.background(background(old), w));
        Optional<Color> symbol = wish.symbol().flatMap(ColorNames::find);
        String sign = wish.sign().orElse(base.description());
        Map<String, String> parts = parts(base.parts(), wish, sign);
        boolean redraw = wish.sign().isPresent() || !parts.equals(base.parts());
        if (background.isEmpty() && symbol.isEmpty() && !redraw) {
            showInput();
            message.setText(Messages.get("ai.unclear"));
            message.setManaged(true);
            return;
        }
        Proposal colored = new Proposal(base, background.orElse(old.background()), symbol.orElse(old.symbol()));
        replace(colored);
        changeField.clear();
        if (redraw) {
            work(Messages.get("ai.changing"));
            // The same seed keeps what the wish does not mention similar.
            run(service.orElseThrow().draw(sign, base.style(), parts, base.seed(), progress()),
                    drawing -> replace(new Proposal(drawing, colored.background(), colored.symbol())));
        }
    }

    /** The colored parts after the wish: without those that have disappeared or became white again. */
    private static Map<String, String> parts(Map<String, String> old, Wish wish, String sign) {
        Map<String, String> parts = new LinkedHashMap<>(old);
        parts.keySet().removeIf(part -> !sign.toLowerCase(Locale.ROOT).contains(part));
        wish.parts().forEach((part, words) -> ColorNames.find(words).ifPresent(color -> {
            parts.keySet().removeIf(p -> p.contains(part) || part.contains(p));
            if (color.getSaturation() > 0.15) { // the drawing itself is black and white
                parts.put(part, String.format("#%02x%02x%02x", Math.round(color.getRed() * 255),
                        Math.round(color.getGreen() * 255), Math.round(color.getBlue() * 255)));
            }
        }));
        return parts;
    }

    private void drawFull() {
        Drawing draft = selected();
        work(Messages.get("ai.full.working"));
        IconDesign picture = IconDesign.ofImage(image(draft));
        byte[] enlarged = PngCodec.encode(DesignRenderer.render(picture, Drawing.FULL));
        run(service.orElseThrow().refine(draft, enlarged, progress()), this::replace);
    }

    private void work(String text) {
        progressBar.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        show(text, progressBar, proposals, button("ai.cancel", this::stop));
        proposals.setDisable(true);
    }

    /** The bar only starts to move when the model has been loaded. */
    private DoubleConsumer progress() {
        int current = task + 1; // run() counts up
        return done -> Platform.runLater(() -> {
            if (current == task) {
                progressBar.setProgress(done);
            }
        });
    }

    private static long seed() {
        return ThreadLocalRandom.current().nextInt(Integer.MAX_VALUE);
    }

    private void add(Drawing drawing) {
        ToggleButton button = new ToggleButton();
        button.setToggleGroup(selection);
        button.getStyleClass().setAll("variant");
        button.setOnAction(e -> {
            button.setSelected(true); // a second click must not deselect
            listener.accept(design(proposal(button)));
            showInput();
        });
        proposals.getChildren().add(button);
        Proposal proposal = new Proposal(drawing, null, null);
        set(button, proposal);
        if (proposals.getChildren().size() == 1) {
            button.setSelected(true);
            listener.accept(design(proposal));
        }
    }

    private void replace(Drawing drawing) {
        Proposal old = selectedProposal();
        replace(new Proposal(drawing, old.background(), old.symbol()));
    }

    private void replace(Proposal proposal) {
        set((ToggleButton) selection.getSelectedToggle(), proposal);
        listener.accept(design(proposal));
        showInput();
    }

    private void set(ToggleButton button, Proposal proposal) {
        Drawing drawing = proposal.drawing();
        ImageView view = new ImageView(DesignRenderer.renderImage(design(proposal), 176));
        view.setFitWidth(88);
        view.setFitHeight(88);
        button.setGraphic(view);
        button.setAccessibleText(drawing.description());
        button.setTooltip(new Tooltip(drawing.description()));
        button.setUserData(proposal);
    }

    /** Applies another shape to the drawings that are already there. */
    private void showDrawings() {
        proposals.getChildren().forEach(b -> set((ToggleButton) b, proposal(b)));
        if (selected() != null) {
            listener.accept(design(selectedProposal()));
        }
    }

    private Drawing selected() {
        Proposal proposal = selectedProposal();
        return proposal == null ? null : proposal.drawing();
    }

    private Proposal selectedProposal() {
        return proposals.getChildren().stream().filter(b -> ((ToggleButton) b).isSelected())
                .map(CreativePane::proposal).findFirst().orElse(null);
    }

    private static Proposal proposal(Node button) {
        return (Proposal) button.getUserData();
    }

    private IconDesign design(Proposal proposal) {
        Drawing drawing = proposal.drawing();
        return drawing.style().isSymbol()
                ? IconDesign.ofSymbol(image(drawing), background(proposal), proposal.symbol(),
                        drawing.parts().values().stream().map(Color::web).toList())
                : IconDesign.ofPicture(image(drawing), shapeBox.getValue());
    }

    private Background background(Proposal proposal) {
        return proposal.background() == null ? colorBox.getValue().background(shapeBox.getValue())
                : proposal.background().withShape(shapeBox.getValue());
    }

    private static Image image(Drawing drawing) {
        return new Image(new ByteArrayInputStream(drawing.png()));
    }

    private void show(String text, Node... content) {
        proposals.setDisable(false);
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
                showInput();
            }
            message.setText(Messages.get("ai.failed", cause.getMessage()));
            message.setManaged(true);
        }));
    }

    /** A box that remembers its value. The labels are the messages with the prefix. */
    private <E extends Enum<E>> ComboBox<E> choice(String key, List<E> values, String prefix) {
        ComboBox<E> box = new ComboBox<>();
        box.getItems().setAll(values);
        box.setConverter(new StringConverter<>() {
            @Override
            public String toString(E value) {
                return value == null ? "" : Messages.get(prefix + value.name().toLowerCase(Locale.ROOT));
            }

            @Override
            public E fromString(String text) {
                throw new UnsupportedOperationException();
            }
        });
        String saved = preferences.get(key, "");
        box.setValue(values.stream().filter(v -> v.name().equals(saved)).findFirst().orElse(values.getFirst()));
        box.valueProperty().addListener((o, old, value) -> preferences.put(key, value.name()));
        return box;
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
