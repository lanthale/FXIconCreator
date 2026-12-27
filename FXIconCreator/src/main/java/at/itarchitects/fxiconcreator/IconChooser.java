package at.itarchitects.fxiconcreator;

import at.itarchitects.fxiconcreator.design.IconDesign;
import at.itarchitects.fxiconcreator.design.IconDesign.Background;
import at.itarchitects.fxiconcreator.design.IconDesign.BackgroundShape;
import at.itarchitects.fxiconcreator.design.IkonCatalog;
import at.itarchitects.fxiconcreator.design.IkonCatalog.Entry;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.util.Duration;
import javafx.util.StringConverter;
import org.controlsfx.control.GridCell;
import org.controlsfx.control.GridView;
import org.controlsfx.control.PopOver;
import org.controlsfx.control.SearchableComboBox;
import org.kordamp.ikonli.javafx.FontIcon;

/** A pop-over for picking a symbol from the icon fonts. Every change is shown in the main window at once. */
final class IconChooser {

    private static final int MAX_HITS = 400;
    private static final String START = "mdi2r-rocket";

    private final PopOver popOver = new PopOver();
    private final SearchableComboBox<String> packBox = new SearchableComboBox<>();
    private final TextField searchField = new TextField();
    private final GridView<Entry> grid = new GridView<>();
    private final Label countLabel = new Label();
    private final ColorPicker colorPicker = new ColorPicker(Color.WHITE);
    private final ColorPicker backgroundPicker = new ColorPicker(Color.web("#1E88E5"));
    private final ComboBox<BackgroundShape> shapeBox = new ComboBox<>();
    private final Executor executor;
    private final Consumer<IconDesign> listener;
    private String literal = START;
    private int query;

    /** @param executor runs the search, which is too slow for the FX thread */
    IconChooser(Executor executor, Consumer<IconDesign> listener) {
        this.executor = executor;
        this.listener = listener;

        packBox.setMaxWidth(Double.MAX_VALUE);
        packBox.getItems().add(Messages.get("icons.all"));
        packBox.getSelectionModel().selectFirst();
        packBox.valueProperty().addListener(o -> search());
        PauseTransition typing = new PauseTransition(Duration.millis(250));
        typing.setOnFinished(e -> search());
        searchField.setPromptText(Messages.get("icons.search"));
        searchField.textProperty().addListener(o -> typing.playFromStart());

        grid.setCellWidth(48);
        grid.setCellHeight(48);
        grid.setHorizontalCellSpacing(4);
        grid.setVerticalCellSpacing(4);
        grid.setPrefSize(420, 280);
        grid.getStyleClass().add("icon-grid");
        grid.setCellFactory(g -> new IconCell());

        shapeBox.getItems().setAll(BackgroundShape.values());
        shapeBox.setValue(BackgroundShape.ROUNDED);
        shapeBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(BackgroundShape shape) {
                return shape == null ? "" : Messages.get("shape." + shape.name().toLowerCase(Locale.ROOT));
            }

            @Override
            public BackgroundShape fromString(String text) {
                throw new UnsupportedOperationException();
            }
        });
        backgroundPicker.disableProperty().bind(shapeBox.valueProperty().isEqualTo(BackgroundShape.NONE));
        colorPicker.valueProperty().addListener(o -> publish());
        backgroundPicker.valueProperty().addListener(o -> publish());
        shapeBox.valueProperty().addListener(o -> publish());

        GridPane form = new GridPane(8, 8);
        ColumnConstraints labels = new ColumnConstraints();
        labels.setHalignment(HPos.RIGHT);
        form.getColumnConstraints().add(labels);
        form.addRow(0, new Label(Messages.get("icons.pack")), packBox);
        GridPane.setHgrow(packBox, javafx.scene.layout.Priority.ALWAYS);
        form.addRow(1, new Label(Messages.get("icons.color")), colorPicker);
        form.addRow(2, new Label(Messages.get("icons.background")), new HBox(8, backgroundPicker, shapeBox));
        VBox content = new VBox(10, searchField, grid, countLabel, form);
        content.setPadding(new Insets(12));
        content.getStylesheets().add(IconChooser.class.getResource("/fxml/style.css").toExternalForm());

        popOver.setContentNode(content);
        popOver.setTitle(Messages.get("icons.title"));
        popOver.setHeaderAlwaysVisible(true);
        popOver.setDetachable(true);
        popOver.setAutoHide(false);
        popOver.setArrowLocation(PopOver.ArrowLocation.BOTTOM_CENTER);
    }

    void show(javafx.scene.Node owner) {
        popOver.show(owner);
        publish();
        if (packBox.getItems().size() == 1) {
            executor.execute(() -> {
                List<String> packs = IkonCatalog.get().packs();
                Platform.runLater(() -> packBox.getItems().addAll(packs));
            });
            search();
        }
    }

    void hide() {
        popOver.hide();
    }

    private void search() {
        String text = searchField.getText().strip();
        String pack = packBox.getSelectionModel().getSelectedIndex() > 0 ? packBox.getValue() : null;
        int current = ++query;
        executor.execute(() -> {
            List<Entry> hits = find(text, pack);
            Platform.runLater(() -> {
                if (current == query) { // otherwise the user has typed on
                    grid.getItems().setAll(hits);
                    countLabel.setText(Messages.get("icons.count", hits.size()));
                }
            });
        });
    }

    private static List<Entry> find(String text, String pack) {
        IkonCatalog catalog = IkonCatalog.get();
        if (pack != null) {
            String[] words = text.toLowerCase(Locale.ROOT).split("\\s+");
            return catalog.entries(pack).stream().filter(e -> {
                for (String word : words) {
                    if (!e.literal().contains(word)) {
                        return false;
                    }
                }
                return true;
            }).toList();
        }
        return catalog.search(text.isEmpty() ? List.of("rocket", "star", "heart", "home", "camera", "music")
                : new ArrayList<>(List.of(text.split("\\s+"))), MAX_HITS);
    }

    private void publish() {
        BackgroundShape shape = shapeBox.getValue();
        IconDesign design = IconDesign.ofGlyph(literal, colorPicker.getValue(),
                shape == BackgroundShape.NONE ? null : backgroundPicker.getValue());
        listener.accept(shape == BackgroundShape.NONE ? design
                : design.withBackground(Background.plain(shape, backgroundPicker.getValue())));
    }

    private final class IconCell extends GridCell<Entry> {

        private final FontIcon icon = new FontIcon();
        private final Tooltip tooltip = new Tooltip();

        IconCell() {
            icon.setIconSize(28);
            setOnMouseClicked(e -> {
                if (getItem() != null) {
                    literal = getItem().literal();
                    publish();
                }
            });
        }

        @Override
        protected void updateItem(Entry entry, boolean empty) {
            super.updateItem(entry, empty);
            if (empty || entry == null) {
                setGraphic(null);
                setTooltip(null);
            } else {
                icon.setIconLiteral(entry.literal());
                tooltip.setText(entry.literal());
                setGraphic(icon);
                setTooltip(tooltip);
            }
        }
    }
}
