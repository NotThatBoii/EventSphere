package com.eventsphere.controllers;

import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.Currency;
import java.util.Locale;
import java.util.function.Function;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.QuadCurve;
import javafx.scene.layout.Pane;

public final class Ui {
    public static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a", Locale.ENGLISH);

    private Ui() {}

    public static void style(Scene scene) {
        var styles = scene.getStylesheets();
        for (String path : new String[]{"/css/app.css", "/css/booking.css"}) {
            var resource = Ui.class.getResource(path);
            if (resource != null && !styles.contains(resource.toExternalForm())) {
                styles.add(resource.toExternalForm());
            }
        }
    }

    public static void styleDialog(Dialog<?> dialog) {
        dialog.getDialogPane().getStylesheets().add(Ui.class.getResource("/css/app.css").toExternalForm());
        var booking = Ui.class.getResource("/css/booking.css");
        if (booking != null) {
            dialog.getDialogPane().getStylesheets().add(booking.toExternalForm());
        }
    }

    public static VBox page(String title, String description, Node... children) {
        Label top = new Label(title);
        top.getStyleClass().add("page-title");
        top.setWrapText(true);
        VBox heading = new VBox(4, top);
        if (description != null && !description.isBlank()) {
            Label subtitle = muted(description);
            subtitle.setWrapText(true);
            heading.getChildren().add(subtitle);
        }
        VBox page = new VBox(19, heading);
        page.getStyleClass().add("page");
        page.getChildren().addAll(children);
        return page;
    }

    static StackPane stageEdge() {
        Label title = new Label("STAGE");
        title.getStyleClass().add("stage-caption");
        var curve = new QuadCurve();
        curve.getStyleClass().add("stage-lip");
        var drawing = new Pane(curve);
        curve.startXProperty().bind(drawing.widthProperty().multiply(.16));
        curve.endXProperty().bind(drawing.widthProperty().multiply(.84));
        curve.controlXProperty().bind(drawing.widthProperty().multiply(.5));
        curve.setStartY(31);
        curve.setEndY(31);
        curve.setControlY(13);
        drawing.setMouseTransparent(true);
        var stage = new StackPane(drawing, title);
        stage.setAlignment(Pos.TOP_CENTER);
        stage.setMinHeight(35);
        stage.setPrefHeight(35);
        stage.setMaxHeight(35);
        return stage;
    }

    public static Label heading(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("section-title");
        return label;
    }

    public static Label muted(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("muted");
        return label;
    }

    public static Button button(String text, String styleClass) {
        Button button = new Button(text);
        if (styleClass != null && !styleClass.isBlank()) {
            button.getStyleClass().add(styleClass);
        }
        return button;
    }

    public static VBox empty(String title, String help) {
        Label description = muted(help);
        description.setWrapText(true);
        VBox box = new VBox(6, heading(title), description);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("empty-state");
        return box;
    }

    public static String money(long centavos) {
        NumberFormat format = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("en-PH"));
        format.setCurrency(Currency.getInstance("PHP"));
        return format.format(BigDecimal.valueOf(centavos, 2));
    }

    public static boolean confirm(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.CANCEL, ButtonType.OK);
        alert.setTitle("EventSphere");
        alert.setHeaderText(title);
        styleDialog(alert);
        return alert.showAndWait().filter(ButtonType.OK::equals).isPresent();
    }

    public static <T> TableView<T> table() {
        TableView<T> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(empty("No records", "Try changing your filters or adding a record."));
        table.setFixedCellSize(43);
        return table;
    }

    public static <T, V> void column(TableView<T> table, String title, Function<T, V> mapper, double width) {
        TableColumn<T, V> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(features -> new ReadOnlyObjectWrapper<>(
                mapper.apply(features.getValue())));
        table.getColumns().add(column);
    }
}
