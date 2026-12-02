package com.eventsphere.controllers;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.function.Function;

final class BookingUi {
    private BookingUi() {
    }

    static Label text(String value, String style) {
        Label label = new Label(value);
        label.getStyleClass().add(style);
        label.setWrapText(true);
        return label;
    }

    static VBox card(Node... children) {
        VBox card = new VBox(13, children);
        card.getStyleClass().addAll("card", "booking-card");
        card.setFillWidth(true);
        return card;
    }

    static Button action(String text, String style, Runnable handler) {
        Button button = Ui.button(text, style);
        button.setOnAction(event -> handler.run());
        return button;
    }

    static VBox field(String title, Region input) {
        Label label = text(title, "booking-field-label");
        label.setLabelFor(input);
        input.setMaxWidth(Double.MAX_VALUE);
        return new VBox(6, label, input);
    }

    static TextField input(String prompt) {
        TextField field = new TextField();
        field.setPromptText(prompt);
        return field;
    }

    static HBox row(double gap, Node... children) {
        HBox row = new HBox(gap, children);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    static Region spacer() {
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        return spacer;
    }

    static <T> ComboBox<T> choices(Function<T, String> display, String prompt) {
        ComboBox<T> box = new ComboBox<>();
        box.setPromptText(prompt);
        box.setCellFactory(list -> choiceCell(display));
        box.setButtonCell(choiceCell(display));
        box.setMaxWidth(Double.MAX_VALUE);
        if (prompt != null) {
            box.setAccessibleText(prompt);
        }
        return box;
    }

    private static <T> ListCell<T> choiceCell(Function<T, String> display) {
        return new ListCell<>() {
            @Override
            protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : display.apply(item));
            }
        };
    }

    static void tooltip(Node node, String value) {
        Tooltip.install(node, new Tooltip(value));
    }

    static String name(Enum<?> value) {
        String text = value.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    static long parsePeso(String value) {
        try {
            long cents = new BigDecimal(value.trim()).movePointRight(2).longValueExact();
            if (cents < 0) {
                throw new ArithmeticException();
            }
            return cents;
        } catch (ArithmeticException | NumberFormatException problem) {
            throw new IllegalArgumentException("Enter a budget in pesos with up to two decimal places.");
        }
    }

    record Option<T>(T value, String label) {
    }
}
