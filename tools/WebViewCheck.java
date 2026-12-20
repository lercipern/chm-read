/*
 * CHM Reader
 * Author: Yolo Zhang
 * Copyright (c) 2026 Yolo Zhang
 * SPDX-License-Identifier: GPL-3.0-only OR LicenseRef-CHM-Reader-Commercial
 * License: https://www.gnu.org/licenses/gpl-3.0.html
 *
 * This software is dual-licensed under GPL-3.0-only or a commercial license.
 * Commercial use without GPL obligations requires a commercial license.
 * Contact: zylzyl2006@163.com
 *
 * See LICENSE and COMMERCIAL-LICENSE.md in the project root for details.
 */

import com.zyl.chmreader.ChmSession;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.concurrent.Worker;
import javafx.scene.Scene;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.StackPane;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import javafx.stage.Stage;
import javafx.util.Duration;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;

/**
 * Developer smoke test: loads the first page of a CHM in a real JavaFX WebView,
 * prints the page title/location and saves a PNG screenshot.
 *
 * Usage: WebViewCheck <file.chm> <screenshot.png>
 */
public final class WebViewCheck {

    public static void main(String[] args) {
        Application.launch(CheckApp.class, args);
    }

    public static final class CheckApp extends Application {
        @Override
        public void start(Stage stage) throws Exception {
            String[] args = getParameters().getRaw().toArray(new String[0]);
            ChmSession session = new ChmSession(Path.of(args[0]));
            WebView web = new WebView();
            WebEngine engine = web.getEngine();

            engine.getLoadWorker().stateProperty().addListener((obs, oldState, state) -> {
                if (state == Worker.State.SUCCEEDED) {
                    System.out.println("TITLE=" + engine.getTitle());
                    System.out.println("LOCATION=" + engine.getLocation());
                    PauseTransition pause = new PauseTransition(Duration.millis(1200));
                    pause.setOnFinished(event -> {
                        try {
                            WritableImage image = web.snapshot(null, null);
                            BufferedImage buffered = new BufferedImage(
                                    (int) image.getWidth(), (int) image.getHeight(),
                                    BufferedImage.TYPE_INT_ARGB);
                            PixelReader reader = image.getPixelReader();
                            for (int y = 0; y < buffered.getHeight(); y++) {
                                for (int x = 0; x < buffered.getWidth(); x++) {
                                    buffered.setRGB(x, y, reader.getArgb(x, y));
                                }
                            }
                            if (args.length > 1) {
                                ImageIO.write(buffered, "png", new File(args[1]));
                                System.out.println("SNAPSHOT=" + args[1] + " "
                                        + buffered.getWidth() + "x" + buffered.getHeight());
                            }
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                        session.close();
                        Platform.exit();
                    });
                    pause.play();
                } else if (state == Worker.State.FAILED) {
                    System.out.println("LOAD FAILED=" + engine.getLoadWorker().getException());
                    session.close();
                    Platform.exit();
                }
            });

            stage.setScene(new Scene(new StackPane(web), 1000, 760));
            stage.setTitle("WebView smoke test");
            stage.show();
            engine.load(session.getHomeUrl());
        }
    }
}
