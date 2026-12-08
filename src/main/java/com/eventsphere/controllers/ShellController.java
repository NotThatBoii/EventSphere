package com.eventsphere.controllers;

import com.eventsphere.AppContext;
import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public final class ShellController {
    private static final System.Logger LOG = System.getLogger(ShellController.class.getName());
    private final Map<String, Button> buttons = new LinkedHashMap<>();
    private final PauseTransition toastTimer = new PauseTransition(Duration.seconds(4));
    private final FadeTransition toastFade = new FadeTransition(Duration.millis(150));
    @FXML private VBox sidebar;
    @FXML private VBox navigation;
    @FXML private VBox brandText;
    @FXML private HBox sidebarFooter;
    @FXML private StackPane brandMark;
    @FXML private Button sidebarToggle;
    @FXML private Label breadcrumb;
    @FXML private Label currentDate;
    @FXML private Label notice;
    @FXML private ScrollPane pageScroll;
    private AppContext app;
    private String page = "Dashboard";
    private boolean compact;

    public void attach(AppContext app) {
        this.app = app;
        brandMark.getChildren().add(icon("M2 5h20v4a3 3 0 0 0 0 6v4H2v-4a3 3 0 0 0 0-6V5z M14 8v1m0 3v1m0 3v1"));
        sidebarToggle.setGraphic(icon("M3 5h18v14H3z M9 5v14 M13 10l-2 2 2 2"));
        sidebarToggle.setTooltip(new Tooltip("Toggle compact navigation"));
        currentDate.setText(LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.ENGLISH)));
        StackPane.setMargin(notice, new Insets(0, 22, 22, 0));
        toastFade.setNode(notice);
        toastFade.setFromValue(0.45);
        toastFade.setToValue(1);
        toastTimer.setOnFinished(event -> notice.setVisible(false));

        addNav("Dashboard", "M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z");
        addNav("Events", "M3 6h18v15H3z M3 10h18 M8 3v5 M16 3v5 M8 14h3m2 0h3m-8 3h3");
        addNav("Venues", "M3 21h18 M5 21V7l7-4 7 4v14 M10 21v-5h4v5 M8 10h2m4 0h2m-8 3h2m4 0h2");
        addNav("Reservations", "M3 17v-5a2 2 0 0 1 4 0v2h10v-2a2 2 0 0 1 4 0v5H3z M6 17v3m12-3v3 M7 11V7a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v4");
        addNav("Bookings", "M3 6h18v3a3 3 0 0 0 0 6v3H3v-3a3 3 0 0 0 0-6z M14 8v1m0 3v1m0 3v1");
        addNav("Check-In", "M4 9V4h5 M15 4h5v5 M20 15v5h-5 M9 20H4v-5 M8 12l3 3 5-6");
        addNav("Reports", "M4 3v17h17 M8 16v-4 M13 16V8 M18 16V5");
        addNav("Settings", "M4 6h16 M4 12h16 M4 18h16 M9 3v6 M15 9v6 M9 15v6");
        setCompact(app.compactSidebar());
        navigate("Dashboard");
    }

    private void addNav(String title, String path) {
        Button button = Ui.button(title, "nav-button");
        button.setGraphic(icon(path));
        button.setAccessibleText(title);
        button.setTooltip(new Tooltip(title));
        button.setMaxWidth(Double.MAX_VALUE);
        button.setOnAction(event -> navigate(title));
        buttons.put(title, button);
        navigation.getChildren().add(button);
    }

    private SVGPath icon(String path) {
        SVGPath icon = new SVGPath();
        icon.setContent(path);
        icon.getStyleClass().add("line-icon");
        return icon;
    }

    @FXML
    private void toggleSidebar() {
        try {
            app.setCompactSidebar(!compact);
        } catch (RuntimeException exception) {
            toast(exception.getMessage(), true);
        }
    }

    public void setCompact(boolean value) {
        compact = value;
        sidebar.setPrefWidth(value ? 72 : 184);
        sidebar.setMinWidth(value ? 72 : 184);
        sidebar.setMaxWidth(value ? 72 : 184);
        brandText.setVisible(!value);
        brandText.setManaged(!value);
        sidebarFooter.setVisible(!value);
        sidebarFooter.setManaged(!value);
        buttons.forEach((title, button) -> {
            button.setText(value ? "" : title);
            button.setAlignment(value ? Pos.CENTER : Pos.CENTER_LEFT);
        });
    }

    public void navigate(String requested) {
        if (!buttons.containsKey(requested)) {
            throw new IllegalArgumentException("Unknown screen " + requested);
        }
        page = requested;
        breadcrumb.setText(page);
        buttons.forEach((name, button) -> {
            button.getStyleClass().remove("nav-active");
            if (name.equals(page)) {
                button.getStyleClass().add("nav-active");
            }
        });
        render();
        pageScroll.setVvalue(0);
        buttons.get(page).requestFocus();
    }

    public void refresh() {
        render();
    }

    private void render() {
        try {
            Node view = switch (page) {
                case "Events" -> new CatalogController(app).events();
                case "Venues" -> new CatalogController(app).venues();
                case "Settings" -> new CatalogController(app).settings();
                case "Reservations" -> new ReservationController(app).view();
                case "Bookings" -> new BookingController(app).view();
                case "Check-In" -> new CheckInController(app).view();
                case "Reports" -> new OverviewController(app).reports();
                default -> new OverviewController(app).dashboard();
            };
            pageScroll.setFitToHeight(page.equals("Reservations"));
            pageScroll.setContent(view);
        } catch (RuntimeException exception) {
            LOG.log(System.Logger.Level.ERROR, "Could not open " + page, exception);
            Button retry = Ui.button("Try again", "button-primary");
            retry.setOnAction(event -> refresh());
            pageScroll.setContent(Ui.page(page, "", Ui.empty("Screen unavailable",
                    exception.getMessage() == null ? "The local database operation failed." : exception.getMessage()),
                    retry));
        }
    }

    public void toast(String message, boolean error) {
        notice.setText(message == null ? "Something went wrong. Please try again." : message);
        notice.getStyleClass().removeAll("toast-success", "toast-error");
        notice.getStyleClass().add(error ? "toast-error" : "toast-success");
        notice.setVisible(true);
        toastFade.playFromStart();
        toastTimer.playFromStart();
    }
}
