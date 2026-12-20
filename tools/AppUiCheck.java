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

import com.zyl.chmreader.ChmReaderApp;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.web.WebView;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Developer smoke test for the whole UI: launches ChmReaderApp with a CHM,
 * waits for the home page, selects the second TOC entry, checks the WebView
 * location and saves a screenshot of the application window.
 *
 * Usage: AppUiCheck <file.chm> <screenshot.png>
 */
@SuppressWarnings({"unchecked", "rawtypes"})
public final class AppUiCheck {

    public static void main(String[] args) {
        Thread driver = new Thread(() -> {
            try {
                Thread.sleep(4500);
            } catch (InterruptedException ignored) {
            }
            Platform.runLater(() -> {
                Stage stage = primaryStage();
                if (stage == null) {
                    System.out.println("STAGE=null");
                    Platform.exit();
                    return;
                }
                Scene scene = stage.getScene();
                WebView web = (WebView) scene.lookup(".web-view");
                TreeView<?> tree = (TreeView<?>) scene.lookup("#tocTree");
                System.out.println("STAGE_TITLE=" + stage.getTitle());
                System.out.println("HOME_LOCATION=" + web.getEngine().getLocation());
                System.out.println("HOME_PAGE_TITLE=" + web.getEngine().getTitle());
                System.out.println("TOC_TOP_ITEMS=" + (tree == null || tree.getRoot() == null
                        ? -1 : tree.getRoot().getChildren().size()));

                if (tree != null && tree.getRoot() != null
                        && tree.getRoot().getChildren().size() > 1) {
                    TreeItem<?> second = tree.getRoot().getChildren().get(1);
                    // TreeView is raw here; selection model accepts TreeItem<?>.
                    @SuppressWarnings("unchecked")
                    TreeView<Object> raw = (TreeView<Object>) tree;
                    raw.getSelectionModel().select((TreeItem<Object>) second);
                    PauseTransition pause = new PauseTransition(Duration.millis(2500));
                    pause.setOnFinished(event -> {
                        System.out.println("SECOND_LOCATION=" + web.getEngine().getLocation());
                        System.out.println("SECOND_PAGE_TITLE=" + web.getEngine().getTitle());
                        save(stage, args);
                        Platform.exit();
                    });
                    pause.play();
                } else {
                    save(stage, args);
                    Platform.exit();
                }
            });
        }, "ui-check-driver");
        driver.setDaemon(true);
        driver.start();
        Application.launch(ChmReaderApp.class, args);
    }

    private static Stage primaryStage() {
        for (Window window : Window.getWindows()) {
            if (window instanceof Stage && window.isShowing()) {
                return (Stage) window;
            }
        }
        return null;
    }

    private static void save(Stage stage, String[] args) {
        try {
            WritableImage image = stage.getScene().snapshot(null);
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
                System.out.println("SCREENSHOT=" + args[1] + " "
                        + buffered.getWidth() + "x" + buffered.getHeight());
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
