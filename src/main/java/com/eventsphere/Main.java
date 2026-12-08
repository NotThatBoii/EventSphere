package com.eventsphere;

import com.eventsphere.controllers.ShellController;
import com.eventsphere.controllers.Ui;
import com.eventsphere.database.Database;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.stage.Stage;

import java.nio.file.Path;
import javafx.stage.Screen;

public final class Main extends Application {
    @Override
    public void start(Stage stage) {
        try {
            Path path = Path.of(System.getProperty("eventsphere.database",
                    Path.of(System.getProperty("user.home"), ".eventsphere", "eventsphere.db").toString()));
            launchWindow(stage, path);
        } catch (Exception exception) {
            System.getLogger(Main.class.getName()).log(System.Logger.Level.ERROR,
                    "Application startup failed", exception);
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle("EventSphere");
            alert.setHeaderText("EventSphere could not start");
            alert.setContentText("Check that the local database folder is writable and try again.\n"
                    + exception.getMessage());
            Ui.styleDialog(alert);
            alert.showAndWait();
        }
    }

    public static AppContext launchWindow(Stage stage, Path path) throws Exception {
        Database database = new Database(path);
        database.initialize();
        AppContext app = new AppContext(database);
        app.demoData().initializeOnFirstRun();
        FXMLLoader loader = new FXMLLoader(Main.class.getResource("/fxml/shell.fxml"));
        Scene scene = new Scene(loader.load(), 1320, 740);
        Ui.style(scene);
        stage.setTitle("EventSphere · Organizer workspace");
        stage.setMinWidth(920);
        stage.setMinHeight(630);
        stage.setScene(scene);
        ShellController shell = loader.getController();
        app.attach(shell);
        shell.attach(app);
        stage.show();
        var bounds = Screen.getScreensForRectangle(stage.getX(), stage.getY(), stage.getWidth(), stage.getHeight())
                .stream().findFirst().orElse(Screen.getPrimary()).getVisualBounds();
        stage.setWidth(Math.min(stage.getWidth(), bounds.getWidth()));
        stage.setHeight(Math.min(stage.getHeight(), bounds.getHeight()));
        stage.setX(Math.clamp(stage.getX(), bounds.getMinX(), Math.max(bounds.getMinX(), bounds.getMaxX() - stage.getWidth())));
        stage.setY(Math.clamp(stage.getY(), bounds.getMinY(), Math.max(bounds.getMinY(), bounds.getMaxY() - stage.getHeight())));
        return app;
    }

    public static void main(String[] args) {
        launch(args);
    }
}
