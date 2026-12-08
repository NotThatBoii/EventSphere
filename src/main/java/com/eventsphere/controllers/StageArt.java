package com.eventsphere.controllers;

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;

/** Scalable, offline stage artwork shared by the event poster and admission pass. */
final class StageArt extends Region {
    private final Canvas canvas = new Canvas();

    StageArt() {
        getChildren().add(canvas);
        setMouseTransparent(true);
        setMinSize(0, 0);
    }

    static StackPane poster(Region content) {
        StackPane poster = new StackPane(new StageArt(), content);
        poster.setMinWidth(0);
        return poster;
    }

    @Override protected double computePrefWidth(double height) { return 0; }
    @Override protected double computePrefHeight(double width) { return 0; }

    @Override protected void layoutChildren() {
        double w = getWidth();
        double h = getHeight();
        if (w <= 0 || h <= 0) return;
        canvas.setWidth(w);
        canvas.setHeight(h);
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.save();
        g.setFill(new LinearGradient(0, 0, 1, 0.7, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#20192F")), new Stop(.55, Color.web("#2F2147")),
                new Stop(1, Color.web("#5A3886"))));
        g.fillRoundRect(0, 0, w, h, 24, 24);
        g.translate(w * .58, h * .11);
        g.scale(w * .41 / 220, h * .82 / 165);
        for (int i = 0; i < 4; i++) {
            double source = 28 + i * 49;
            double pool = 124 + i * 13;
            g.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                    new Stop(0, Color.web("#EED9FF", .24)), new Stop(1, Color.web("#C9A6FF", .025))));
            g.fillPolygon(new double[]{source, source + 3, pool + 12, pool - 12},
                    new double[]{0, 0, 131, 131}, 4);
        }
        for (int i = 0; i < 5; i++) {
            int x = 12 + i * 20;
            int top = 4 + i * 10;
            g.setLineWidth(6 - i * .65);
            g.setStroke(Color.web("#9C79C8", .75));
            g.beginPath();
            g.moveTo(x, 135 - i * 3);
            g.lineTo(x, 64 + i);
            g.bezierCurveTo(x, top, 140, top - 15, 192 + i * 4, 40 + i * 4);
            g.stroke();
            g.setLineWidth(1.3);
            g.setStroke(Color.web("#E4CCFF", .9));
            g.stroke();
        }
        for (int i = 0; i < 4; i++) {
            double y = 153 - i * 4;
            g.setFill(Color.web(i % 2 == 0 ? "#392C4D" : "#655079"));
            g.fillPolygon(new double[]{8 + i * 2, 128, 215, 80}, new double[]{y - 10, y - 40, y - 35, y}, 4);
            g.setStroke(Color.web("#BC9AD7", .65));
            g.setLineWidth(.8);
            g.strokeLine(80, y, 215, y - 35);
        }
        g.restore();
    }
}
