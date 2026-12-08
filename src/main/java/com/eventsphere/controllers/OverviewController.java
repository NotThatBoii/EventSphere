package com.eventsphere.controllers;

import com.eventsphere.AppContext;
import com.eventsphere.models.Booking;
import com.eventsphere.models.Event;
import com.eventsphere.models.EventStatus;
import com.eventsphere.models.TicketCategory;
import com.eventsphere.services.AnalyticsService.Day;
import com.eventsphere.services.AnalyticsService.EventPerformance;
import com.eventsphere.services.AnalyticsService.Snapshot;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import javafx.scene.layout.StackPane;

public final class OverviewController {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);
    private final AppContext app;

    public OverviewController(AppContext app) {
        this.app = app;
    }

    public Node dashboard() {
        List<Event> events = app.eventService().list();
        List<Event> upcoming = events.stream()
                .filter(event -> event.status() == EventStatus.ACTIVE && event.startsAt().isAfter(LocalDateTime.now()))
                .sorted(Comparator.comparing(Event::startsAt)).toList();
        List<Booking> bookings = app.bookingService().list().stream()
                .sorted(Comparator.comparing(Booking::bookedAt).reversed()).limit(5).toList();
        Snapshot all = app.analyticsService().read(0, null, null);
        LocalDate today = LocalDate.now();
        LocalDate first = today.minusDays(13);
        Map<LocalDate, Long> counts = all.days().stream().collect(Collectors.toMap(Day::date, Day::soldTickets));
        List<EventPerformance> highlighted = upcoming.stream().limit(5)
                .flatMap(event -> all.events().stream().filter(item -> item.id() == event.id())).toList();

        Button create = Ui.button("Create event", "button-secondary");
        create.setOnAction(action -> {
            var owner = create.getScene().getWindow();
            app.navigate("Events");
            new CatalogController(app).createEvent(owner);
        });
        Button reserve = Ui.button("New reservation", "");
        reserve.setOnAction(action -> app.navigate("Reservations"));
        HBox actions = new HBox(9, create, reserve);
        actions.setAlignment(Pos.CENTER_RIGHT);

        GridPane stats = stats(
                stat("Total events", events.size(), "All statuses"),
                stat("Upcoming events", upcoming.size(), "Active and scheduled"),
                stat("Confirmed bookings", all.confirmedBookings(), "Includes pending payment"),
                stat("Tickets sold", all.soldTickets(), "Paid tickets"),
                stat("Recorded revenue", Ui.money(all.revenueCentavos()), "Confirmed and paid"),
                stat("Average occupancy", percentage(all.averageOccupancy()), "Mean across events"));

        stats.getStyleClass().add("metric-strip");
        stats.setHgap(0);
        stats.setVgap(0);
        LineChart<Number, Number> salesChart = lineChart(first, today);
        XYChart.Series<Number, Number> sales = new XYChart.Series<>();
        for (LocalDate date = first; !date.isAfter(today); date = date.plusDays(1)) {
            sales.getData().add(point(date.toEpochDay(), counts.getOrDefault(date, 0L), " tickets"));
        }
        salesChart.getData().add(sales);
        Node occupancy = highlighted.isEmpty() ? Ui.empty("No upcoming events", "Active events will appear here.")
                : occupancyChart(highlighted, false);
        Node trend = panel("Ticket sales", "Paid tickets · last 14 days", salesChart);
        Node hero;
        if (upcoming.isEmpty()) {
            hero = Ui.empty("No upcoming events", "Create an active event to open reservations.");
        } else {
            Event next = upcoming.getFirst();
            Button open = Ui.button("Reserve seats", "button-primary");
            open.setOnAction(action -> {
                app.setSelectedEventId(next.id());
                app.navigate("Reservations");
            });
            Label eventName = BookingUi.text(next.name(), "poster-title");
            VBox copy = new VBox(9, BookingUi.text("NEXT EVENT", "poster-kicker"), eventName,
                    BookingUi.text(Ui.DATE_TIME.format(next.startsAt()) + "  ·  " + next.venueName(), "poster-meta"), open);
            copy.getStyleClass().add("poster-copy");
            eventName.maxWidthProperty().bind(copy.widthProperty().multiply(.62));
            hero = StageArt.poster(copy);
        }
        GridPane marquee = twoColumns(hero, upcomingEvents(upcoming.stream().skip(1).toList()));
        marquee.getColumnConstraints().get(0).setPercentWidth(62);
        marquee.getColumnConstraints().get(1).setPercentWidth(38);
        VBox page = Ui.page("Dashboard", "", marquee, stats, twoColumns(trend, recentBookings(bookings)),
                panel("Seat occupancy", "Upcoming events", occupancy));
        Node title = page.getChildren().removeFirst();
        HBox header = new HBox(10, title, spacer(), actions);
        header.setAlignment(Pos.CENTER_LEFT);
        page.getChildren().addFirst(header);
        return page;
    }

    public Node reports() {
        DatePicker from = new DatePicker();
        from.setPromptText("From date");
        from.setPrefWidth(135);
        DatePicker through = new DatePicker();
        through.setPromptText("Through date");
        through.setPrefWidth(135);
        record EventChoice(long id, String name) {
            @Override public String toString() { return name; }
        }
        ComboBox<EventChoice> event = new ComboBox<>();
        event.getItems().add(new EventChoice(0, "All events"));
        app.eventService().list().forEach(it -> event.getItems().add(new EventChoice(it.id(), it.name())));
        event.getSelectionModel().selectFirst();
        event.setPrefWidth(235);

        VBox results = new VBox(17);
        Runnable reload = () -> {
            try {
                if (from.getEditor().getText().isBlank()) {
                    from.setValue(null);
                } else {
                    from.commitValue();
                }
                if (through.getEditor().getText().isBlank()) {
                    through.setValue(null);
                } else {
                    through.commitValue();
                }
                Snapshot snapshot = app.analyticsService().read(event.getValue().id(), from.getValue(), through.getValue());
                results.getChildren().setAll(reportContent(snapshot));
            } catch (RuntimeException exception) {
                app.toast(exception.getMessage(), true);
            }
        };
        Button apply = Ui.button("Apply filters", "button-primary");
        apply.setOnAction(action -> reload.run());
        Button clear = Ui.button("Clear", "");
        clear.setOnAction(action -> {
            event.getSelectionModel().selectFirst();
            from.setValue(null);
            through.setValue(null);
            reload.run();
        });
        FlowPane filters = new FlowPane(9, 9, event, from, through, apply, clear);
        filters.getStyleClass().add("card");
        reload.run();
        return Ui.page("Reports", "Compare events, revenue, and attendance. Date filters apply to booking dates.",
                filters, results);
    }

    private List<Node> reportContent(Snapshot snapshot) {
        GridPane metrics = stats(
                stat("Recorded revenue", Ui.money(snapshot.revenueCentavos()), "Confirmed and paid"),
                stat("Tickets sold", snapshot.soldTickets(), "Paid tickets"),
                stat("Confirmed bookings", snapshot.confirmedBookings(), "Includes pending payment"),
                stat("Canceled bookings", snapshot.canceledBookings(), "Excluded from revenue"),
                stat("Average occupancy", percentage(snapshot.averageOccupancy()), "Mean across events"),
                stat("Attendance rate", percentage(snapshot.attendance()), "Check-ins / seats held"));

        metrics.getStyleClass().add("metric-strip");
        metrics.setHgap(0);
        metrics.setVgap(0);
        Node trendView = bookingTrend(snapshot.days());

        PieChart mix = new PieChart();
        mix.setAnimated(false);
        mix.setPrefHeight(255);
        mix.setMinHeight(220);
        mix.setLabelsVisible(false);
        VBox key = new VBox(7);
        key.setAlignment(Pos.CENTER_LEFT);
        for (TicketCategory category : TicketCategory.values()) {
            long count = snapshot.categorySales().getOrDefault(category.name(), 0L);
            if (count > 0) {
                PieChart.Data item = new PieChart.Data(humanize(category.name()) + " · " + count, count);
                String color = switch (category) {
                    case VIP -> "#C3AEFF";
                    case PREMIUM -> "#82ACE5";
                    case GENERAL_ADMISSION -> "#70DDBF";
                };
                Label entry = new Label(item.getName());
                entry.setStyle("-fx-text-fill: " + color);
                key.getChildren().add(entry);
                item.nodeProperty().addListener((property, before, node) -> {
                    if (node != null) {
                        node.setStyle("-fx-pie-color: " + color);
                        Tooltip.install(node, new Tooltip(item.getName()));
                    }
                });
                mix.getData().add(item);
            }
        }
        mix.setLegendVisible(false);
        var ring = new StackPane(mix);
        ring.getChildren().add(BookingUi.text(String.valueOf(snapshot.soldTickets()), "ring-count"));
        HBox mixPanel = new HBox(12, ring, key);
        mixPanel.setAlignment(Pos.CENTER);
        ring.setMinWidth(0);
        ring.setPrefWidth(185);
        Node mixView = mix.getData().isEmpty() ? Ui.empty("No paid tickets", "Ticket categories appear after a paid booking.") : mixPanel;
        GridPane trends = twoColumns(panel("Booking trends", "Confirmed bookings by day", trendView),
                panel("Ticket categories", "Distribution of paid tickets", mixView));

        TableView<EventPerformance> table = Ui.table();
        table.getItems().setAll(snapshot.events());
        table.setPrefHeight(Math.max(145, Math.min(305, 43 * snapshot.events().size() + 37)));
        Ui.column(table, "Event", EventPerformance::name, 225);
        Ui.column(table, "Revenue", row -> Ui.money(row.revenueCentavos()), 105);
        Ui.column(table, "Sold", EventPerformance::soldTickets, 55);
        Ui.column(table, "Occupancy", row -> percentage(row.occupancy()), 82);
        Ui.column(table, "Checked in", EventPerformance::checkedIn, 80);
        Ui.column(table, "Attendance", row -> percentage(row.attendance()), 84);
        Ui.column(table, "Canceled", EventPerformance::canceledBookings, 78);
        Node comparison = snapshot.events().isEmpty() ? Ui.empty("No events to compare", "Create an event to see comparisons.")
                : occupancyChart(snapshot.events().stream().limit(8).toList(), true);
        return List.of(metrics, trends, panel("Occupancy and attendance",
                "First 8 events by schedule · all matching events are listed below", comparison),
                panel("Event performance", "Paid sales, venue capacity utilization, and attendance by event", table));
    }

    private VBox recentBookings(List<Booking> bookings) {
        VBox rows = new VBox();
        for (Booking booking : bookings) {
            rows.getChildren().add(listRow(booking.customerName(),
                    booking.eventName() + " · " + booking.reference(), Ui.money(booking.totalCentavos())));
        }
        Button all = Ui.button("Open bookings", "");
        all.setOnAction(action -> app.navigate("Bookings"));
        return panel("Recent reservations", "", rows.getChildren().isEmpty()
                ? Ui.empty("No reservations yet", "New reservations will appear here.") : rows, all);
    }

    private VBox upcomingEvents(List<Event> events) {
        VBox rows = new VBox();
        for (Event event : events.stream().limit(5).toList()) {
            HBox row = listRow(event.name(), event.venueName(), event.startsAt().format(DAY));
            Button open = Ui.button("Reserve", "");
            open.setMinWidth(Region.USE_PREF_SIZE);
            open.setOnAction(action -> {
                app.setSelectedEventId(event.id());
                app.navigate("Reservations");
            });
            row.getChildren().add(open);
            rows.getChildren().add(row);
        }
        return panel("Upcoming events", "", rows.getChildren().isEmpty()
                ? Ui.empty("No upcoming events", "Create an event to start collecting reservations.") : rows);
    }

    private static HBox listRow(String title, String subtitle, String detail) {
        Label name = new Label(title);
        name.getStyleClass().add("list-main");
        Label small = Ui.muted(subtitle);
        VBox text = new VBox(2, name, small);
        text.setMinWidth(0);
        Label meta = Ui.muted(detail);
        meta.setMinWidth(Region.USE_PREF_SIZE);
        name.setTooltip(new Tooltip(title));
        HBox.setHgrow(text, Priority.ALWAYS);
        text.setMaxWidth(Double.MAX_VALUE);
        HBox row = new HBox(8, text, meta);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("list-row");
        return row;
    }

    private static GridPane stats(VBox... children) {
        GridPane grid = grid();
        for (int index = 0; index < children.length; index++) {
            grid.add(children[index], index % 3, index / 3);
        }
        columns(grid, 3);
        grid.widthProperty().addListener((property, oldWidth, newWidth) -> {
            int count = newWidth.doubleValue() >= 970 ? 6 : 3;
            if (count != grid.getColumnConstraints().size()) {
                grid.getColumnConstraints().clear();
                columns(grid, count);
                for (int index = 0; index < children.length; index++) {
                    GridPane.setColumnIndex(children[index], index % count);
                    GridPane.setRowIndex(children[index], index / count);
                }
            }
        });
        return grid;
    }

    private static VBox stat(String title, Object value, String detail) {
        Label name = new Label(title);
        name.getStyleClass().add("stat-label");
        Label metric = new Label(String.valueOf(value));
        metric.getStyleClass().add("stat-value");
        if (title.contains("revenue")) {
            metric.getStyleClass().add("accent");
        }
        Label caption = Ui.muted(detail);
        caption.setWrapText(true);
        name.setWrapText(true);
        VBox box = new VBox(3, name, metric, caption);
        box.getStyleClass().addAll("card", "dashboard-stat");
        box.setMinWidth(0);
        return box;
    }

    private static VBox panel(String title, String subtitle, Node... content) {
        VBox card = new VBox(9, Ui.heading(title));
        if (!subtitle.isBlank()) {
            Label label = Ui.muted(subtitle);
            label.setWrapText(true);
            card.getChildren().add(label);
        }
        card.getChildren().addAll(content);
        card.getStyleClass().add("card");
        card.setMinWidth(0);
        return card;
    }

    private static GridPane twoColumns(Node left, Node right) {
        GridPane grid = grid();
        columns(grid, 2);
        grid.add(left, 0, 0);
        grid.add(right, 1, 0);
        return grid;
    }

    private static GridPane grid() {
        GridPane grid = new GridPane(13, 13);
        grid.setMaxWidth(Double.MAX_VALUE);
        return grid;
    }

    private static void columns(GridPane grid, int count) {
        for (int i = 0; i < count; i++) {
            ColumnConstraints column = new ColumnConstraints();
            column.setPercentWidth(100d / count);
            column.setHgrow(Priority.ALWAYS);
            grid.getColumnConstraints().add(column);
        }
    }

    private static Region spacer() {
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        return gap;
    }

    private static Node bookingTrend(List<Day> days) {
        if (days.isEmpty()) {
            return Ui.empty("No booking activity", "Try a wider date range.");
        }
        var chart = lineChart(days.getFirst().date(), days.getLast().date());
        XYChart.Series<Number, Number> daily = new XYChart.Series<>();
        days.forEach(day -> daily.getData().add(point(day.date().toEpochDay(), day.bookings(), " bookings")));
        chart.getData().add(daily);
        return chart;
    }

    private static LineChart<Number, Number> lineChart(LocalDate from, LocalDate through) {
        long start = from.toEpochDay();
        long end = Math.max(start + 1, through.toEpochDay());
        NumberAxis x = new NumberAxis(start, end, Math.max(1, Math.ceil((end - start) / 6.0)));
        x.setMinorTickVisible(false);
        DateTimeFormatter axisDate = from.getYear() == through.getYear()
                ? DAY : DateTimeFormatter.ofPattern("MMM d, yy", Locale.ENGLISH);
        x.setTickLabelFormatter(new StringConverter<>() {
            @Override public String toString(Number value) {
                return LocalDate.ofEpochDay(value.longValue()).format(axisDate);
            }

            @Override public Number fromString(String value) {
                throw new UnsupportedOperationException("Chart labels are read-only.");
            }
        });
        NumberAxis y = new NumberAxis();
        y.setMinorTickVisible(false);
        LineChart<Number, Number> chart = new LineChart<>(x, y);
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setPrefHeight(220);
        chart.setMinHeight(190);
        chart.setVerticalGridLinesVisible(false);
        return chart;
    }

    private static BarChart<String, Number> occupancyChart(List<EventPerformance> events, boolean attendance) {
        BarChart<String, Number> chart = new BarChart<>(new CategoryAxis(), new NumberAxis(0, 100, 25));
        chart.setAnimated(false);
        chart.setLegendVisible(attendance);
        chart.setBarGap(2);
        chart.setCategoryGap(12);
        chart.setPrefHeight(220);
        chart.setMinHeight(190);
        chart.setVerticalGridLinesVisible(false);
        XYChart.Series<String, Number> occupied = new XYChart.Series<>();
        XYChart.Series<String, Number> checkedIn = new XYChart.Series<>();
        occupied.setName("Occupancy %");
        checkedIn.setName("Attendance %");
        for (EventPerformance event : events) {
            String name = event.name().length() > 13 ? event.name().substring(0, 12).stripTrailing() + "…" : event.name();
            String category = name + " #" + event.id();
            occupied.getData().add(point(category, Math.round(event.occupancy() * 100), "% occupancy · " + event.name()));
            checkedIn.getData().add(point(category, Math.round(event.attendance() * 100), "% attendance · " + event.name()));
        }
        chart.getData().add(occupied);
        if (attendance) {
            chart.getData().add(checkedIn);
        }
        return chart;
    }

    private static <X> XYChart.Data<X, Number> point(X label, Number value, String suffix) {
        XYChart.Data<X, Number> point = new XYChart.Data<>(label, value);
        point.nodeProperty().addListener((property, before, node) -> {
            if (node != null) {
                Tooltip.install(node, new Tooltip(value + suffix));
            }
        });
        return point;
    }

    private static String percentage(double proportion) {
        return String.format(Locale.ENGLISH, "%.1f%%", proportion * 100);
    }

    private static String humanize(String name) {
        return switch (name) {
            case "VIP" -> "VIP";
            case "PREMIUM" -> "Premium";
            case "GENERAL_ADMISSION" -> "General admission";
            default -> name;
        };
    }
}
